package com.tokyonight.hud.live;

import android.content.Context;

import java.util.ArrayList;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The vault as a two-way bus to the PC: "run on my pc: git pull" writes "- 2026-12-24 10:30 RUN k3f9 git pull" to phone/ToPC.md;
 * tools/pcbus/pcbus.py on the PC (git pull, then only commands in its allow file, no shell) answers in phone/FromPC.md as
 * "- ... RESULT k3f9 exit 0" with the output indented under it. The phone reads FromPC.md every 5 minutes while a request waits
 * and shows the answer as a row and a notification. "pc" or "what did my pc say" shows the latest. parse, line and results are pure (PcBusTest).
 */
final class PcBus {
    private PcBus() { }

    static final Pattern RUN = Pattern.compile("^(?:run|execute|start) (?:this )?on (?:my )?(?:pc|computer|laptop|desktop|mac)[:,]? (.{1,200})$|^(?:on|ask) (?:my )?(?:pc|computer|laptop|desktop|mac)[:,]? (?:to )?(?:run )?(.{1,200})$|^(?:pc|computer) run[:,]? (.{1,200})$");

    /** the command a line asks the PC to run, or null */
    static String parse(String q) {
        if (q == null) return null;
        Matcher m = RUN.matcher(q.trim().replaceAll("[.!]+$", ""));
        if (!m.matches()) return null;
        String c = m.group(1) != null ? m.group(1) : m.group(2) != null ? m.group(2) : m.group(3);
        c = c.trim();
        return c.isEmpty() || c.contains("\n") ? null : c;
    }

    static boolean isStatus(String q) {
        return q != null && q.trim().toLowerCase(Locale.ROOT).matches("^(?:pc|my pc|pc status|what did my (?:pc|computer|laptop) say|pc results?|results? from my pc)\\??$");
    }

    static String id(long t) { return Long.toString(t / 1000 % 1679616, 36); }

    static String line(String when, String id, String cmd) { return "- " + when + " RUN " + id + " " + cmd.replace('\r', ' ').replace('\n', ' ').trim(); }

    /** one answer read from FromPC.md */
    static final class Res { String id, when; int exit; final StringBuilder out = new StringBuilder(); }

    /** the results in a FromPC.md text: "- when RESULT id exit N" lines, each followed by "  | output" lines */
    static ArrayList<Res> results(String text) {
        ArrayList<Res> L = new ArrayList<Res>();
        Pattern head = Pattern.compile("^- (\\S+ \\S+) RESULT (\\S+) exit (-?\\d+)\\s*$");
        Res cur = null;
        for (String ln : (text == null ? "" : text).split("\n")) {
            Matcher m = head.matcher(ln);
            if (m.matches()) { cur = new Res(); cur.when = m.group(1); cur.id = m.group(2); cur.exit = Integer.parseInt(m.group(3)); L.add(cur); }
            else if (cur != null && ln.startsWith("  | ")) { if (cur.out.length() > 0) cur.out.append('\n'); cur.out.append(ln.substring(4)); }
            else if (!ln.startsWith("  |")) cur = null;
        }
        return L;
    }

    static String show(Res r) {
        return (r.exit == 0 ? "done" : "failed (exit " + r.exit + ")") + " \u00b7 " + r.when + (r.out.length() == 0 ? "" : "\n" + (r.out.length() > 1200 ? r.out.substring(0, 1200) + "\u2026" : r.out));
    }

    // ---------------------------------------------------------------------------------------------- the phone (glue)

    /** pending requests are "id\tcommand" lines in pref pcWait; the last answer is pcLast ("id\tcommand\texit\ttext") */
    static void request(Context c, String cmd, Extra.Out o) {
        if (!Vault.on(c)) { o.text("Termux and the vault are not set up (ask \"fix it\")."); return; }
        String id = id(System.currentTimeMillis());
        Vault.keep(c, "ToPC.md", line(Vault.now(), id, cmd));
        Vault.flush(c);
        Prefs.of(c).edit().putString("pcWait", Prefs.str(c, "pcWait", "") + id + "\t" + cmd + "\n").apply();
        o.text("Asked the PC to run: " + cmd + "\nrequest " + id + ". It answers after its next pull; you hear when it does.");
    }

    private static volatile long polledAt;

    /** every 5 minutes while a request waits: read the tail of FromPC.md and take the answers */
    static void poll(final Context c) {
        String wait = Prefs.str(c, "pcWait", "");
        if (wait.isEmpty() || !Vault.on(c) || System.currentTimeMillis() - polledAt < 300000L) return;
        polledAt = System.currentTimeMillis();
        Vault.read(c, "FromPC.md", 120, new Termux.Result() { public void on(String out, String err, int exit, String e) {
            if (out == null || exit != 0) return;
            take(c, out);
        } });
    }

    static synchronized void take(Context c, String text) {
        ArrayList<Res> R = results(text);
        StringBuilder left = new StringBuilder();
        for (String ln : Prefs.str(c, "pcWait", "").split("\n")) {
            String[] f = ln.split("\t", 2);
            if (f.length < 2) continue;
            Res hit = null;
            for (Res r : R) if (r.id.equals(f[0])) hit = r;
            if (hit == null) { left.append(ln).append('\n'); continue; }
            Prefs.of(c).edit().putString("pcLast", f[0] + "\t" + f[1] + "\t" + hit.exit + "\t" + hit.out.toString().replace("\n", "\\n")).putLong("pcLastAt", System.currentTimeMillis()).apply();
            Alerts.notify(c, 7600, "PC: " + f[1], show(hit));
        }
        Prefs.of(c).edit().putString("pcWait", left.toString()).apply();
    }

    static HomeData.Row row(Context c) {
        String l = Prefs.str(c, "pcLast", "");
        if (l.isEmpty() || System.currentTimeMillis() - Prefs.of(c).getLong("pcLastAt", 0) > 6 * 3600000L) return null;
        String[] f = l.split("\t", 4);
        if (f.length < 4) return null;
        HomeData.Row r = new HomeData.Row("pc");
        r.value = f[1] + " \u00b7 " + (f[2].equals("0") ? "done" : "failed " + f[2]); r.col = f[2].equals("0") ? HomeData.GREEN : HomeData.ORANGE;
        for (String s : f[3].split("\\\\n")) if (!s.isEmpty() && r.detail.size() < 6) r.detail.add(new Object[]{s, null});
        return r;
    }

    static void run(Context c, String q, Extra.Out o) {
        String cmd = parse(q);
        if (cmd != null) { request(c, cmd, o); return; }
        String l = Prefs.str(c, "pcLast", "");
        String w = Prefs.str(c, "pcWait", "").trim();
        if (l.isEmpty() && w.isEmpty()) { o.text("No requests yet. Say: run on my pc: git pull"); return; }
        StringBuilder b = new StringBuilder();
        if (!w.isEmpty()) b.append("waiting: ").append(w.replace('\t', ' ').replace("\n", ", ")).append('\n');
        String[] f = l.split("\t", 4);
        if (f.length == 4) b.append("last: ").append(f[1]).append(" \u00b7 ").append(f[2].equals("0") ? "done" : "failed (exit " + f[2] + ")").append('\n').append(f[3].replace("\\n", "\n"));
        o.text(b.toString().trim());
    }
}
