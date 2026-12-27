package com.tokyonight.hud.live;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.SocketTimeoutException;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;

/**
 * The line between scripts in Termux and TN-HUD (assets/tnhud.sh is the other end): a port on the phone itself, never on a network.
 * TN-HUD says "TNHUD1" and a number used once; the script answers with sha256(key sha256(key number request)) and the request, its
 * words parted by tabs; TN-HUD answers "ok" or "no" and then text. A wrong signature gets nothing, and twenty of them shut the door
 * for a minute, since any app on the phone can reach the port. What is asked is answered by CtlDo. No android here (CtlTest runs both ends).
 */
final class Ctl {
    private Ctl() { }

    static final int PORT = 8744;
    private static final int LINES = 8, LONGEST = 8192;
    private static final SecureRandom RND = new SecureRandom();

    /** answers one request */
    interface Desk {
        /** the answer in words; throws No with the reason why not */
        String ask(String[] words) throws No;
    }
    static final class No extends Exception { No(String why) { super(why); } }

    static String hex(byte[] b) { StringBuilder s = new StringBuilder(); for (byte x : b) s.append(Character.forDigit(x >> 4 & 15, 16)).append(Character.forDigit(x & 15, 16)); return s.toString(); }

    private static String sum(byte[]... parts) {
        try { MessageDigest d = MessageDigest.getInstance("SHA-256"); for (byte[] p : parts) d.update(p); return hex(d.digest()); }
        catch (GeneralSecurityException e) { throw new IllegalStateException(e); }
    }
    private static byte[] utf(String s) { return s.getBytes(StandardCharsets.UTF_8); }

    static String sign(String key, String once, byte[] ask) { return sum(utf(key), utf(sum(utf(key), utf(once), ask))); }

    // ---------------------------------------------------------------- what happens on the phone, for "wait" and "listen"
    private static final CopyOnWriteArrayList<LinkedBlockingQueue<String>> ears = new CopyOnWriteArrayList<LinkedBlockingQueue<String>>();

    /** something happened ("arrive:home", "app:org.videolan.vlc", "song:Artist - Title") */
    static void event(String what) { for (LinkedBlockingQueue<String> q : ears) if (q.size() < 100) q.add(what.replaceAll("[\\t\\r\\n]", " ")); }

    /** a pattern with * for anything, big and small letters alike */
    static boolean fits(String pattern, String what) {
        StringBuilder b = new StringBuilder(); for (String p : pattern.split("\\*", -1)) { if (b.length() > 0) b.append(".*"); b.append(java.util.regex.Pattern.quote(p)); }
        return java.util.regex.Pattern.compile(b.toString(), java.util.regex.Pattern.CASE_INSENSITIVE | java.util.regex.Pattern.UNICODE_CASE).matcher(what).matches();
    }

    // ---------------------------------------------------------------- the line
    static final class Line {
        private final ServerSocket sock; private final String key; private final Desk desk; private final Semaphore free = new Semaphore(LINES); private int wrong; private long shutUntil;

        /** open on the phone's own address; port 0: any that is free */
        Line(int port, String key, Desk desk) throws IOException {
            this.key = key; this.desk = desk; sock = new ServerSocket(port, LINES, InetAddress.getByName("127.0.0.1"));
            Bg.thread(new Runnable() { public void run() { take(); } }, "tnhud-ctl").start();
        }
        int port() { return sock.getLocalPort(); }
        void close() { try { sock.close(); } catch (IOException gone) { return; } }

        private void take() {
            while (!sock.isClosed()) {
                final Socket k;
                try { k = sock.accept(); } catch (IOException e) { if (sock.isClosed()) return; continue; }
                if (shut() || !free.tryAcquire()) { hang(k); continue; }
                Bg.thread(new Runnable() { public void run() { try { serve(k); } finally { free.release(); hang(k); } } }, "tnhud-ctl-line").start();
            }
        }
        private synchronized boolean shut() { return System.currentTimeMillis() < shutUntil; }
        private synchronized void wrong() { if (++wrong >= 20) { wrong = 0; shutUntil = System.currentTimeMillis() + 60000L; } }
        private synchronized void right() { wrong = 0; }

        private void serve(Socket k) {
            try {
                k.setSoTimeout(5000); OutputStream o = k.getOutputStream(); byte[] r = new byte[16]; RND.nextBytes(r); String once = hex(r);
                o.write(utf("TNHUD1 " + once + "\n")); o.flush();
                byte[] l = line(k.getInputStream());
                if (l == null || l.length < 66 || l[64] != ' ') { wrong(); return; }
                byte[] ask = java.util.Arrays.copyOfRange(l, 65, l.length);
                if (!MessageDigest.isEqual(utf(sign(key, once, ask)), java.util.Arrays.copyOf(l, 64))) { wrong(); return; }
                right(); String[] w = new String(ask, StandardCharsets.UTF_8).split("\t", -1);
                if (w[0].equals("wait") || w[0].equals("listen")) { hear(k, o, w); return; }
                String a, how = "ok";
                try { a = desk.ask(w); } catch (No e) { how = "no"; a = e.getMessage(); }
                o.write(utf(how + "\n" + (a.isEmpty() || a.endsWith("\n") ? a : a + "\n"))); o.flush();
            } catch (IOException left) { return; }                        // the script is gone
        }

        /** until one fits (wait), or each one until the script goes (listen) */
        private void hear(Socket k, OutputStream o, String[] w) throws IOException {
            boolean one = w[0].equals("wait"); String p = w.length > 1 ? w[1] : one ? null : "*";
            if (p == null) { o.write(utf("no\nwait for what? \"tnhud events\" lists them\n")); return; }
            LinkedBlockingQueue<String> q = new LinkedBlockingQueue<String>(); ears.add(q);
            try {
                o.write(utf("ok\n")); o.flush(); k.setSoTimeout(1);
                while (!sock.isClosed()) {
                    String e = q.poll(20, TimeUnit.SECONDS);
                    if (e == null) { if (gone(k)) return; continue; }
                    if (!fits(p, e)) continue;
                    o.write(utf(e + "\n")); o.flush(); if (one) return;
                }
            } catch (InterruptedException stop) { Thread.currentThread().interrupt(); } finally { ears.remove(q); }
        }
        private static boolean gone(Socket k) throws IOException { try { return k.getInputStream().read() < 0; } catch (SocketTimeoutException there) { return false; } }
        private static void hang(Socket k) { try { k.close(); } catch (IOException gone) { return; } }
    }

    /** bytes up to the end of the line; null when it is too long or cut off */
    private static byte[] line(InputStream in) throws IOException {
        ByteArrayOutputStream b = new ByteArrayOutputStream();
        for (int c; b.size() < LONGEST && (c = in.read()) >= 0; b.write(c)) if (c == '\n') return b.toByteArray();
        return null;
    }

    // ---------------------------------------------------------------- a script's own row
    static final class Put {
        String name = "", title = "", sub = "", side = "", color = "", tap = ""; long at, until;

        String keep() { return name + "\t" + title + "\t" + sub + "\t" + side + "\t" + color + "\t" + tap + "\t" + at + "\t" + until; }
        static Put read(String s) {
            String[] f = s.split("\t", -1); if (f.length != 8) return null;
            Put p = new Put(); p.name = f[0]; p.title = f[1]; p.sub = f[2]; p.side = f[3]; p.color = f[4]; p.tap = f[5];
            try { p.at = Long.parseLong(f[6]); p.until = Long.parseLong(f[7]); } catch (NumberFormatException e) { return null; }
            return p;
        }
    }
    static final String[] COLOURS = {"red", "orange", "yellow", "green", "cyan", "blue", "violet"};

    /** put NAME TITLE [MORE] [--side TEXT] [--at HH:MM] [--for MINUTES] [--color NAME] [--tap COMMAND]; was: the row of that name, or null; midnight: today's end */
    static Put put(String[] w, Put was, long now, long midnight) throws No {
        Put p = new Put(); ArrayList<String> say = new ArrayList<String>(); String at = null, dur = null;
        for (int i = 1; i < w.length; i++) {
            if (!w[i].startsWith("--")) { say.add(w[i].trim()); continue; }
            if (i + 1 >= w.length) throw new No(w[i] + " needs a value");
            String v = w[++i].trim();
            switch (w[i - 1]) {
                case "--side": p.side = cut(v, 24); break;
                case "--at": at = v; break;
                case "--for": dur = v; break;
                case "--color": case "--colour": if (!java.util.Arrays.asList(COLOURS).contains(v)) throw new No("colours: " + String.join(" ", COLOURS)); p.color = v; break;
                case "--tap": p.tap = v; break;
                default: throw new No("no option " + w[i - 1]);
            }
        }
        if (say.size() < 2 || say.get(0).isEmpty() || say.get(1).isEmpty()) throw new No("put NAME TITLE [MORE] [--side TEXT] [--at HH:MM] [--for MINUTES] [--color NAME] [--tap COMMAND]");
        p.name = cut(say.get(0), 40); p.title = cut(say.get(1), 80); p.sub = say.size() > 2 ? cut(say.get(2), 200) : "";
        p.at = was != null ? was.at : now;                              // told again it stays where it stood
        if (at != null) {
            if (!at.matches("([01]?\\d|2[0-3]):[0-5]\\d")) throw new No("--at needs a time such as 18:30");
            String[] hm = at.split(":"); java.util.Calendar k = java.util.Calendar.getInstance(); k.setTimeInMillis(now);
            k.set(java.util.Calendar.HOUR_OF_DAY, Integer.parseInt(hm[0]));
            k.set(java.util.Calendar.MINUTE, Integer.parseInt(hm[1]));
            k.set(java.util.Calendar.SECOND, 0);
            k.set(java.util.Calendar.MILLISECOND, 0);
            p.at = k.getTimeInMillis();
        }
        if (dur != null && !dur.matches("[1-9]\\d{0,3}")) throw new No("--for needs minutes");
        p.until = dur != null ? Math.max(now, p.at) + Integer.parseInt(dur) * 60000L : midnight;
        return p;
    }
    private static String cut(String s, int n) { return s.length() > n ? s.substring(0, n - 1) + "\u2026" : s; }
}
