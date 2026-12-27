package com.tokyonight.hud.live;

import android.content.Context;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.LinkedHashSet;
import java.util.Locale;

/**
 * The home rows on your PC: tools/tnhome asks for them over your own Wi-Fi. Off until switched on (Settings), served only while the
 * phone is at home, only on the Wi-Fi's own address, and read only: there is nothing to send but the question.
 *
 * Both ends hold one key (160 random bits, typed or pasted once). A question carries the time, a random number used once and their
 * HMAC-SHA256 under the key; one that is old, repeated or wrong gets no answer at all, and twenty wrong ones close the door for
 * a minute. The answer is encrypted and signed: the rows as JSON, XORed with HMAC-SHA256(K1, iv | counter), then HMAC-SHA256(K2,
 * iv | the question's number | the text), K1 and K2 made from the key. So others on the Wi-Fi can neither read the rows nor pass
 * off their own. Sign-in codes, the clipboard and the messages' own words (the night's, the newest) stay on the phone.
 */
final class PcHome {
    private PcHome() { }

    static final int PORT = 8743;
    static final long WINDOW = 120000L;
    static final String ALPHABET = "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567";

    // ---------------------------------------------------------------------------------------------- the protocol

    static byte[] mac(byte[] key, byte[]... parts) {
        try {
            javax.crypto.Mac m = javax.crypto.Mac.getInstance("HmacSHA256"); m.init(new javax.crypto.spec.SecretKeySpec(key, "HmacSHA256"));
            for (byte[] p : parts) m.update(p);
            return m.doFinal();
        } catch (GeneralSecurityException e) { throw new IllegalStateException(e); }
    }

    static byte[] ascii(String s) { return s.getBytes(java.nio.charset.StandardCharsets.UTF_8); }

    static String hex(byte[] b) { StringBuilder s = new StringBuilder(); for (byte x : b) s.append(String.format(Locale.ROOT, "%02x", x)); return s.toString(); }

    static String sign(byte[] key, long time, String nonce) { return hex(mac(key, ascii("GET /rows\n" + time + "\n" + nonce))); }

    static byte[] stream(byte[] key, byte[] iv, byte[] text) {
        byte[] k = mac(key, ascii("enc")), out = new byte[text.length];
        for (int i = 0; i < text.length; i += 32) {
            int n = i / 32; byte[] b = mac(k, iv, new byte[]{(byte) (n >> 24), (byte) (n >> 16), (byte) (n >> 8), (byte) n});
            for (int j = i; j < Math.min(text.length, i + 32); j++) out[j] = (byte) (text[j] ^ b[j - i]);
        }
        return out;
    }

    static byte[] seal(byte[] key, byte[] iv, String nonce, String text) {
        byte[] ct = stream(key, iv, ascii(text)), tag = mac(mac(key, ascii("mac")), iv, ascii(nonce), ct), out = new byte[iv.length + ct.length + tag.length];
        System.arraycopy(iv, 0, out, 0, iv.length); System.arraycopy(ct, 0, out, iv.length, ct.length); System.arraycopy(tag, 0, out, iv.length + ct.length, tag.length);
        return out;
    }

    /** the door: which questions get an answer */
    static final class Door {
        final byte[] key; final LinkedHashSet<String> seen = new LinkedHashSet<String>(); int wrong; long shutUntil;
        Door(byte[] key) { this.key = key; }

        synchronized boolean open(long now, String time, String nonce, String auth) {
            if (now < shutUntil) return false;
            boolean ok = false;
            if (time != null && time.matches("\\d{1,15}") && nonce != null && nonce.matches("[0-9a-f]{32}") && auth != null) {
                long t = Long.parseLong(time);
                ok = MessageDigest.isEqual(ascii(sign(key, t, nonce)), ascii(auth)) && Math.abs(now - t) <= WINDOW && !seen.contains(nonce);
            }
            if (!ok) { if (++wrong >= 20) { wrong = 0; shutUntil = now + 60000L; } return false; }
            wrong = 0; seen.add(nonce);
            if (seen.size() > 4096) seen.remove(seen.iterator().next());     // more than two minutes hold, asked every second
            return true;
        }
    }

    static String write32(byte[] b) {
        StringBuilder s = new StringBuilder(); int v = 0, n = 0;
        for (byte x : b) { v = v << 8 | x & 255; n += 8; while (n >= 5) { n -= 5; s.append(ALPHABET.charAt(v >> n & 31)); } }
        if (n > 0) s.append(ALPHABET.charAt(v << 5 - n & 31));
        return s.toString();
    }

    static byte[] read32(String s) {
        ByteArrayOutputStream o = new ByteArrayOutputStream(); int v = 0, n = 0;
        for (char c : s.toUpperCase(Locale.ROOT).toCharArray()) { int i = ALPHABET.indexOf(c); if (i < 0) continue; v = v << 5 | i; n += 5; if (n >= 8) { n -= 8; o.write(v >> n & 255); } }
        return o.toByteArray();
    }

    /** ABCD EFGH ...: easier to type */
    static String shown(String key) { return key.replaceAll("(.{4})(?=.)", "$1 "); }

    /** rows that never leave the phone */
    static boolean secret(String key) { String k = key.replaceFirst("~\\d+$", ""); return k.equals("sign-in-code") || k.equals("clip") || k.equals("new") || k.equals("night"); }

    // ---------------------------------------------------------------------------------------------- on the phone

    private static ServerSocket sock; private static String at; private static byte[] iv() { byte[] b = new byte[16]; RND.nextBytes(b); return b; }
    private static final SecureRandom RND = new SecureRandom();
    static volatile long askedAt;

    static boolean on(Context c) { return Prefs.of(c).getBoolean("pcHome", false); }

    static synchronized String key(Context c) {
        String k = Prefs.str(c, "pcHomeKey", "");
        if (k.length() == 32) return k;
        return newKey(c);
    }

    static synchronized String newKey(Context c) { byte[] b = new byte[20]; RND.nextBytes(b); String k = write32(b); Prefs.of(c).edit().putString("pcHomeKey", k).apply(); stop(); return k; }

    /** the phone's address on the Wi-Fi, or null */
    static InetAddress wifi(Context c) {
        android.net.ConnectivityManager cm = (android.net.ConnectivityManager) c.getSystemService(Context.CONNECTIVITY_SERVICE);
        for (android.net.Network n : cm.getAllNetworks()) {
            android.net.NetworkCapabilities nc = cm.getNetworkCapabilities(n); android.net.LinkProperties lp = cm.getLinkProperties(n);
            if (nc == null || lp == null || !nc.hasTransport(android.net.NetworkCapabilities.TRANSPORT_WIFI) || nc.hasTransport(android.net.NetworkCapabilities.TRANSPORT_VPN)) continue;
            for (android.net.LinkAddress a : lp.getLinkAddresses()) if (a.getAddress() instanceof java.net.Inet4Address) return a.getAddress();
        }
        return null;
    }

    /** each minute: open at home on the Wi-Fi, shut anywhere else */
    static synchronized void tick(Context c) {
        InetAddress a = on(c) && "home".equals(Places.nowAt) ? wifi(c) : null; String want = a == null ? null : a.getHostAddress();
        if (sock != null && !sock.isClosed() && want != null && want.equals(at)) return;
        stop();
        if (a == null) return;
        try {
            final ServerSocket s = new ServerSocket(); s.setReuseAddress(true); s.bind(new InetSocketAddress(a, PORT), 4);
            sock = s; at = want;
            final Context app = c.getApplicationContext(); final Door door = new Door(read32(key(c)));
            Bg.thread(new Runnable() { public void run() {
                while (!s.isClosed()) try { answer(app, door, s.accept()); } catch (IOException e) { if (s.isClosed()) return; }   // one at a time: it is one PC
            } }, "tnhud-pchome").start();
        } catch (IOException e) { Incidents.fail(c, "home on the PC", e); stop(); }
    }

    static synchronized void stop() { if (sock != null) try { sock.close(); } catch (IOException e) { at = null; } sock = null; at = null; }

    static synchronized String address() { return sock == null ? null : at + ":" + PORT; }

    private static void answer(Context c, Door door, Socket k) {
        try {
            k.setSoTimeout(4000);
            String q = head(k.getInputStream()), time = field(q, "X-Time"), nonce = field(q, "X-Nonce"), auth = field(q, "X-Auth");
            if (!q.startsWith("GET /rows ") || !door.open(System.currentTimeMillis(), time, nonce, auth)) return;   // not a word to strangers
            askedAt = System.currentTimeMillis();
            byte[] b = seal(door.key, iv(), nonce, json(c));
            java.io.OutputStream o = k.getOutputStream();
            o.write(ascii("HTTP/1.1 200 OK\r\nContent-Type: application/octet-stream\r\nContent-Length: " + b.length + "\r\nConnection: close\r\n\r\n")); o.write(b); o.flush();
        } catch (IOException e) { android.util.Log.i("TN-HUD", "pc home: " + e);
        } catch (org.json.JSONException e) { Incidents.fail(c, "home on the PC", e);
        } finally { try { k.close(); } catch (IOException e) { android.util.Log.i("TN-HUD", "pc home: " + e); } }
    }

    /** the question's head, 4 KB at most */
    static String head(InputStream in) throws IOException {
        StringBuilder b = new StringBuilder(); int c;
        while (b.length() < 4096 && (c = in.read()) >= 0) { b.append((char) c); if (c == '\n' && b.toString().endsWith("\r\n\r\n")) break; }
        return b.toString();
    }

    static String field(String head, String name) {
        for (String l : head.split("\r\n")) if (l.regionMatches(true, 0, name + ":", 0, name.length() + 1)) return l.substring(name.length() + 1).trim();
        return null;
    }

    private static String json(Context c) throws org.json.JSONException {
        int v = HomeViews.of(c); org.json.JSONArray R = new org.json.JSONArray(), E = new org.json.JSONArray();
        for (HomeData.Row r : HomeViews.rows(c, MetroStart.self, HudBus.data, v)) if (!secret(r.key))
            R.put(new org.json.JSONArray().put(r.label()).put(r.value).put(r.right).put(Sure.of(r)).put(r.alert ? 1 : 0));
        long now = System.currentTimeMillis();
        for (HomeData.Item e : HomeData.events(c)) if (!e.allDay && e.end > now) {
            Double p = Odds.today.get(e.id);
            E.put(new org.json.JSONArray().put(e.at).put(e.end).put(e.title).put(p == null ? "" : Odds.say(p)));
        }
        return new org.json.JSONObject().put("at", now).put("view", HomeViews.NAMES[v]).put("rows", R).put("events", E).toString();
    }
}
