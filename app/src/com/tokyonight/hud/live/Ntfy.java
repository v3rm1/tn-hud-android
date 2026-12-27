package com.tokyonight.hud.live;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.net.Uri;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * ntfy (ntfy.sh), the open push service: what a script or the PC sends to a topic you subscribed to in the ntfy app stands on the thread,
 * one row to a topic, and can start a rule ("when ntfy backup says failed, tell me"). The app hands every message on as a broadcast
 * (MESSAGE_RECEIVED). "Send this to my pc" is posted to the PC's topic by TN-HUD itself, and is there at once instead of with the vault's
 * next pull, and says whether the server took it; the app would send one when asked by a broadcast but doesn't tell what became of it.
 * What comes in goes through Google's push and arrives also where the VPN's address is refused by ntfy.sh.
 *
 * Android does not say who sent a broadcast, so any app on the phone could make one up: a message can only show a row and run what a rule
 * of yours names, and a rule needs its topic's name. A message of low priority shows no row. Prefs nfOn, nfPc (the PC's topic), nfPhone (the phone's), nfBase
 * (the server), nfLog (the last 200 messages, for the rows and for trying a rule on the past). parse, lines, log and rows are pure (NtfyTest).
 */
final class Ntfy {
    private Ntfy() { }

    static final String PKG = "io.heckel.ntfy", BASE = "https://ntfy.sh";
    private static final int MOST = 200;
    private static final long KEEP = 14L * 86400000L;

    static boolean on(Context c) { return Prefs.of(c).getBoolean("nfOn", true); }
    static String pc(Context c) { return Prefs.str(c, "nfPc", ""); }
    static String base(Context c) { return Prefs.str(c, "nfBase", BASE); }

    static final class Msg { long at; String topic = "", title = "", text = "", click = ""; int priority = 3; boolean gone; }

    // ---------------------------------------------------------------- what you say

    /** {"status"}, {"setup"}, {"off"}, {"on"}, {"pc", topic} or {"server", address}; null when it is none of these */
    static String[] parse(String line) {
        String s = line.trim(), l = s.toLowerCase(Locale.ROOT);
        if (l.matches("ntfy(?: status)?\\??")) return new String[]{"status"};
        if (l.matches("(?:ntfy set ?up|set up ntfy)")) return new String[]{"setup"};
        if (l.matches("ntfy (?:on|off)")) return new String[]{l.substring(5)};
        Matcher m = Pattern.compile("(?i)^ntfy pc topic ([-_A-Za-z0-9]{1,64})$").matcher(s);
        if (m.find()) return new String[]{"pc", m.group(1)};
        m = Pattern.compile("(?i)^ntfy server (https?://[^\\s/]+)/?$").matcher(s);
        return m.find() ? new String[]{"server", m.group(1)} : null;
    }

    // ---------------------------------------------------------------- what came, as lines

    private static String clean(String s, int most) {
        String t = s == null ? "" : s.replaceAll("[\\t\\r\\n]+", " ").trim();
        return t.length() > most ? t.substring(0, most) : t;
    }

    static String lines(List<Msg> L) {
        StringBuilder b = new StringBuilder();
        for (Msg m : L) b.append(m.at).append('\t').append(clean(m.topic, 64)).append('\t').append(m.priority).append('\t').append(m.gone ? 1 : 0)
                .append('\t').append(clean(m.click, 500)).append('\t').append(clean(m.title, 100)).append('\t').append(clean(m.text, 300)).append('\n');
        return b.toString();
    }

    /** the messages kept, oldest first */
    static ArrayList<Msg> log(String s, long now) {
        ArrayList<Msg> L = new ArrayList<Msg>();
        for (String l : s.split("\n")) {
            String[] f = l.split("\t", -1);
            if (f.length != 7) continue;
            Msg m = new Msg();
            m.at = Long.parseLong(f[0]);
            m.topic = f[1];
            m.priority = Integer.parseInt(f[2]);
            m.gone = f[3].equals("1");
            m.click = f[4];
            m.title = f[5];
            m.text = f[6];
            if (now - m.at < KEEP) L.add(m);
        }
        while (L.size() > MOST) L.remove(0);
        return L;
    }

    /** today's newest message of each topic that has a row */
    static ArrayList<Msg> rows(List<Msg> L, long since) {
        Map<String, Msg> R = new LinkedHashMap<String, Msg>();
        for (Msg m : L) if (m.at >= since && !m.gone && m.priority >= 3) R.put(m.topic, m);
        return new ArrayList<Msg>(R.values());
    }

    /** a message as the event a rule waits for: "ntfy:topic|its words" */
    static String event(Msg m) { return "ntfy:" + m.topic + "|" + clean(m.title + " " + m.text, 400); }

    // ---------------------------------------------------------------- on the phone

    private static ArrayList<Msg> read(Context c) { return log(Prefs.str(c, "nfLog", ""), System.currentTimeMillis()); }

    static final class Rx extends BroadcastReceiver {
        @Override public void onReceive(Context c, Intent i) {
            try { got(c, i); } catch (Throwable e) { Incidents.fail(c, "ntfy message", e); }
        }
    }
    private static Rx rx;

    static void stop(Context c) { if (rx != null) c.unregisterReceiver(rx); rx = null; }

    static void start(Context c) {
        if (rx == null) c.registerReceiver(rx = new Rx(), new IntentFilter(PKG + ".MESSAGE_RECEIVED"), Context.RECEIVER_EXPORTED);
    }

    static synchronized void got(Context c, Intent i) {
        String topic = i.getStringExtra("topic");
        if (!on(c) || topic == null || !topic.matches("[-_A-Za-z0-9]{1,64}") || topic.equals(pc(c))) return;
        Msg m = new Msg();
        m.at = System.currentTimeMillis();
        m.topic = topic;
        m.title = clean(i.getStringExtra("title"), 100);
        m.text = clean(i.getStringExtra("message"), 300);
        m.click = clean(i.getStringExtra("click"), 500);
        m.priority = i.getIntExtra("priority", 3);
        if (m.priority == 0) m.priority = 3;
        ArrayList<Msg> L = read(c);
        L.add(m);
        Prefs.of(c).edit().putString("nfLog", lines(L)).apply();
        Trigger.fire(c, event(m));
        Link.changed();
    }

    /** sends to a topic; "" when the server took it, else why not. Blocking */
    static String send(Context c, String topic, String text) {
        java.net.HttpURLConnection h = null;
        try {
            h = (java.net.HttpURLConnection) new java.net.URL(base(c) + "/" + topic).openConnection();
            h.setConnectTimeout(4000);                                  // tried for each address of the server
            h.setReadTimeout(10000);
            h.setRequestMethod("POST");
            h.setDoOutput(true);
            h.setRequestProperty("Content-Type", "text/plain; charset=utf-8");
            java.io.OutputStream o = h.getOutputStream();
            try { o.write(text.getBytes("UTF-8")); } finally { o.close(); }
            int code = h.getResponseCode();
            return code / 100 == 2 ? "" : "the server answered " + code;
        } catch (java.io.IOException e) { return base(c).replaceFirst("^https?://", "") + " doesn't answer" + (vpn(c) ? " through your VPN (another VPN server may do)" : ""); } finally { if (h != null) h.disconnect(); }
    }

    private static boolean vpn(Context c) {
        android.net.ConnectivityManager m = (android.net.ConnectivityManager) c.getSystemService(Context.CONNECTIVITY_SERVICE);
        android.net.NetworkCapabilities n = m == null ? null : m.getNetworkCapabilities(m.getActiveNetwork());
        return n != null && n.hasTransport(android.net.NetworkCapabilities.TRANSPORT_VPN);
    }

    /** "send this to my pc" goes this way */
    static boolean toPc(Context c) { return on(c) && !pc(c).isEmpty(); }

    private static synchronized void done(Context c, String topic) {
        ArrayList<Msg> L = read(c);
        for (Msg m : L) if (m.topic.equals(topic)) m.gone = true;
        Prefs.of(c).edit().putString("nfLog", lines(L)).apply();
        Link.changed();
    }

    static ArrayList<HomeData.Item> items(final Context c) {
        ArrayList<HomeData.Item> R = new ArrayList<HomeData.Item>();
        if (!on(c)) return R;
        for (final Msg m : rows(read(c), HomeData.dayStart())) {
            HomeData.Item e = new HomeData.Item();
            e.kind = HomeData.SCRIPT;
            e.script = "ntfy " + m.topic;
            e.at = m.at;
            e.end = HomeData.dayAt(1) - 1;
            e.title = m.text.isEmpty() ? m.title : m.text;                          // what it says; its heading once the row is open
            e.sub = m.text.isEmpty() ? "" : m.title;
            e.side = m.topic.length() > 20 ? "ntfy" : m.topic;
            e.col = m.priority >= 4 ? HomeData.RED : DayThread.ink(DayThread.hour(e.at));
            final boolean link = m.click.matches("(?i)https?://.+");
            e.open = new Runnable() { public void run() {
                Intent i = link ? new Intent(Intent.ACTION_VIEW, Uri.parse(m.click)) : c.getPackageManager().getLaunchIntentForPackage(PKG);
                if (i == null) Metro.toast(c, "ntfy isn't installed"); else Options.go(c, i);
            } };
            e.clear = new Runnable() { public void run() { done(c, m.topic); } };
            e.own = new Options.Opts();
            e.own.add(link ? "open the link" : "open ntfy", e.open);
            e.own.add("copy", Options.copy(c, (m.title + " " + m.text).trim()));
            e.own.add("remove", e.clear);
            R.add(e);
        }
        return R;
    }

    // ---------------------------------------------------------------- Ask

    /** a topic's name is all that keeps it private, so one made here can't be guessed: 80 random bits */
    private static String fresh(String head) {
        java.security.SecureRandom r = new java.security.SecureRandom();
        StringBuilder b = new StringBuilder(head);
        for (int i = 0; i < 16; i++) b.append("abcdefghijkmnpqrstuvwxyz23456789".charAt(r.nextInt(32)));
        return b.toString();
    }

    static void run(final Context c, String line, Extra.Out o) {
        String[] p = parse(line);
        if (p[0].equals("on") || p[0].equals("off")) {
            Prefs.of(c).edit().putBoolean("nfOn", p[0].equals("on")).apply();
            o.text(p[0].equals("on") ? "ntfy messages show on the thread and can start rules." : "ntfy messages are ignored; \"to my pc\" goes through the vault.");
            return;
        }
        if (p[0].equals("pc")) { Prefs.of(c).edit().putString("nfPc", p[1]).apply(); o.text("\"Send this to my pc\" goes to the ntfy topic " + p[1] + "."); return; }
        if (p[0].equals("server")) { Prefs.of(c).edit().putString("nfBase", p[1]).apply(); o.text("ntfy's server is " + p[1] + " now."); return; }
        if (!Assist.installed(c, PKG)) {
            o.text("The ntfy app isn't installed. Get it from F-Droid or the Play Store, then say \"ntfy setup\".");
            o.plate("FIND IT", new Runnable() { public void run() { Options.go(c, new Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=" + PKG))); } });
            return;
        }
        if (p[0].equals("setup")) { setup(c, o); return; }
        StringBuilder b = new StringBuilder(on(c) ? "ntfy is on." : "ntfy is off here; \"ntfy on\" brings it back.");
        b.append(pc(c).isEmpty() ? " The PC has no topic yet: \"ntfy setup\"." : " The PC's topic: " + pc(c) + ".");
        ArrayList<Msg> L = read(c);
        b.append(L.isEmpty() ? "\nNo message yet. In the ntfy app, Settings, \"Broadcast messages\" has to be on." : "\nLast messages:");
        for (int i = L.size() - 1; i >= 0 && i >= L.size() - 5; i--) {
            Msg m = L.get(i);
            b.append('\n').append(new java.text.SimpleDateFormat("EEE HH:mm", Locale.UK).format(new java.util.Date(m.at))).append("  ").append(m.topic).append(": ").append((m.title + " " + m.text).trim());
        }
        o.text(b.toString());
    }

    /** two topics nobody can guess, one each way; the PC's side goes on the clipboard */
    private static void setup(final Context c, Extra.Out o) {
        final String was = Prefs.str(c, "nfPhone", ""), phone = was.isEmpty() ? fresh("phone-") : was, pc = pc(c).isEmpty() ? fresh("pc-") : pc(c), base = base(c);   // asked again: the same two
        Prefs.of(c).edit().putString("nfPc", pc).putString("nfPhone", phone).putBoolean("nfOn", true).apply();
        String side = "# to the phone\ncurl -d \"backup done\" " + base + "/" + phone + "\n# from the phone, as it comes\ncurl -sN " + base + "/" + pc + "/raw\n";
        Options.copy(c, side).run();
        o.text("Two topics, one each way. The PC's two commands are on the clipboard:\n" + side
                + "Tap SUBSCRIBE and confirm in ntfy, so the phone hears the first one. Whoever knows a topic's name can read it and write to it, and the server keeps messages for some hours: no passwords.");
        o.plate("SUBSCRIBE", new Runnable() { public void run() { Options.go(c, new Intent(Intent.ACTION_VIEW, Uri.parse(base.replaceFirst("^https?", "ntfy") + "/" + phone + (base.startsWith("http:") ? "?secure=false" : ""))).setPackage(PKG)); } });
    }
}
