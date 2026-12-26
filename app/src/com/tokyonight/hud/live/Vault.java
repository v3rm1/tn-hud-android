package com.tokyonight.hud.live;

import android.content.Context;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.Locale;

/**
 * The phone folder of the Obsidian vault (Documents/obsidian-dashboard/phone, synced with GitHub by obsync in Termux):
 * what is captured on the phone lands there as Markdown, so it is in Obsidian on the phone and on the Mac.
 *   Notes.md      "note …" in the dock, a brain dump's notes          "- 2026-12-11 18:04 text"
 *   Todos.md      "todo …" in the dock, a brain dump's to-dos         "- [ ] text ➕ 2026-12-11" (the Tasks plugin's created date)
 *   Shopping.md   "buy …" in the dock (also on TN-HUD's own list)     "- [ ] text"
 *   Braindump.md  every brain dump: the words as said, then how it was sorted
 * TN-HUD has no storage access of its own: Termux writes the lines (RUN_COMMAND, the text passed as an argument, never
 * as code) and then runs obsync. TN-HUD also runs obsync after an unlock (at most every 2 minutes), and reads the open
 * to-dos in Todos.md and the sync status for the dock (todo rows under "due", a "vault" row in OPS).
 */
final class Vault {
    private Vault() { }

    static final String ROOT = "/storage/emulated/0/Documents/obsidian-dashboard", DIR = ROOT + "/phone/";

    static boolean on(Context c) { return Termux.installed(c) && Termux.allowed(c) && Prefs.of(c).getBoolean("vtOn", true); }

    static String now() { return new SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.ROOT).format(new Date()); }
    static String today() { return new SimpleDateFormat("yyyy-MM-dd", Locale.ROOT).format(new Date()); }

    /** a single-quoted shell word: the text can't run as code */
    static String q(String s) { return "'" + s.replace("'", "'\\''") + "'"; }

    static String one(String s) { return s.replace('\r', ' ').replace('\n', ' ').trim(); }

    /** append lines to a file in the phone folder, then sync; done(null) when written, else why not */
    static void append(Context c, String file, String text, final Done done) {
        final Context app = c.getApplicationContext();
        final String f0 = file, t0 = text;
        if (!on(c)) { keep(app, f0, t0); if (done != null) done.on("Termux isn't set up for TN-HUD; kept, it will be written when it is"); return; }
        String cmd = appendCmd(ROOT, file, text) + " && (nohup ~/bin/obsync >/dev/null 2>&1 &)";
        try {
            Termux.run(c, cmd, new Termux.Result() { public void on(String out, String err, int exit, String e) {
                String why = exit == 0 ? null : e != null ? e : err.trim().isEmpty() ? "exit " + exit : err.trim();
                if (why != null) keep(app, f0, t0);                        // never lose a capture: it is tried again at the next sync
                if (done != null) done.on(why == null ? null : why + "; kept, it will be tried again");
            } });
            syncAt = System.currentTimeMillis();
        } catch (Throwable t) { keep(app, f0, t0); if (done != null) done.on("Termux refused: " + t.getMessage() + "; kept, it will be tried again"); }
    }

    // ---------------------------------------------------------------- captures that could not be written yet

    /** the queue as one string: a line per capture, "file TAB base64(text)", at most 200 (the oldest go first) */
    static String queueAdd(String q, String file, String text) {
        String line = file + "\t" + java.util.Base64.getEncoder().encodeToString(text.getBytes(java.nio.charset.Charset.forName("UTF-8")));
        String[] old = q == null || q.isEmpty() ? new String[0] : q.split("\n");
        StringBuilder b = new StringBuilder();
        for (int i = Math.max(0, old.length - 199); i < old.length; i++) b.append(old[i]).append('\n');
        return b.append(line).toString();
    }

    /** {file, text} of every queued capture, in order */
    static ArrayList<String[]> queueItems(String q) {
        ArrayList<String[]> out = new ArrayList<String[]>();
        if (q == null || q.isEmpty()) return out;
        for (String ln : q.split("\n")) {
            int k = ln.indexOf('\t');
            if (k <= 0) continue;
            try { out.add(new String[]{ln.substring(0, k), new String(java.util.Base64.getDecoder().decode(ln.substring(k + 1)), "UTF-8")}); } catch (Exception bad) { continue; }         // a damaged line is skipped
        }
        return out;
    }

    /** the queue without its first n captures */
    static String queueDrop(String q, int n) {
        String[] L = q == null || q.isEmpty() ? new String[0] : q.split("\n");
        StringBuilder b = new StringBuilder();
        for (int i = n; i < L.length; i++) { if (b.length() > 0) b.append('\n'); b.append(L[i]); }
        return b.toString();
    }

    static synchronized void keep(Context c, String file, String text) {
        Prefs.of(c).edit().putString("vtQueue", queueAdd(Prefs.of(c).getString("vtQueue", ""), file, text)).apply();
    }

    /** how many captures wait for Termux */
    static int waiting(Context c) { return queueItems(Prefs.of(c).getString("vtQueue", "")).size(); }

    /** write what was kept: one Termux call for the lot; the ones that were written leave the queue */
    static void flush(final Context c) {
        final String q = Prefs.of(c).getString("vtQueue", "");
        final ArrayList<String[]> items = queueItems(q);
        if (items.isEmpty() || !on(c)) return;
        StringBuilder cmd = new StringBuilder();
        for (String[] it : items) { if (cmd.length() > 0) cmd.append(" && "); cmd.append(appendCmd(ROOT, it[0], it[1])); }
        final int n = items.size();
        try { Termux.run(c, cmd.toString(), new Termux.Result() { public void on(String out, String err, int exit, String e) {
            if (exit == 0) synchronized (Vault.class) { Prefs.of(c).edit().putString("vtQueue", queueDrop(Prefs.of(c).getString("vtQueue", ""), n)).apply(); }
        } }); } catch (Throwable ex) { Incidents.fail(c, "vault queue", ex); }
    }

    /** the last n lines of a file in the phone folder, read through Termux; null on the callback when it can't be read */
    static void read(Context c, String file, int n, final Termux.Result r) {
        if (!on(c)) { r.on("", "", -1, "Termux isn't set up for TN-HUD"); return; }
        try { Termux.run(c, "tail -n " + n + " " + q(DIR + file) + " 2>/dev/null", r); } catch (Throwable ex) { r.on("", "", -1, "Termux refused: " + ex.getMessage()); }
    }

    /** the file as Obsidian names it: the phone folder's own files live under phone/ */
    static String vaultPath(String file) {
        String f = file == null ? "" : file.trim();
        if (f.contains("/")) return f;
        for (String k : new String[]{"Todos.md", "Notes.md", "Shopping.md", "Braindump.md"}) if (k.equalsIgnoreCase(f)) return "phone/" + k;
        return f;
    }

    interface Done { void on(String err); }

    /** the shell that appends text (a line or several) to root/phone/file */
    static String appendCmd(String root, String file, String text) {
        return "f=" + q(root + "/phone/" + file) + "; [ -d " + q(root) + " ] || { echo 'no vault' >&2; exit 2; }; mkdir -p " + q(root + "/phone")
                + " && printf '%s\\n' " + q(text) + " >> \"$f\"";
    }

    /** the shell that ticks the first open to-do with that text in root/phone/Todos.md */
    static String doneCmd(String root, String text, String day) {
        return "f=" + q(root + "/phone/Todos.md") + "; T=" + q(text) + " D=" + q(day)
                + " awk 'BEGIN{d=0} { if (!d && $0 ~ /^[[:space:]]*- \\[ \\]/) { s=$0; sub(/^[[:space:]]*- \\[ \\][[:space:]]*/, \"\", s); sub(/[[:space:]]*\u2795[[:space:]]*[0-9-]+/, \"\", s);"
                + " if (s == ENVIRON[\"T\"]) { sub(/- \\[ \\]/, \"- [x]\"); $0 = $0 \" \u2705 \" ENVIRON[\"D\"]; d=1 } } print }' \"$f\" > \"$f.tmp\" && mv \"$f.tmp\" \"$f\"";
    }

    static void note(Context c, String text, Done d) { append(c, "Notes.md", "- " + now() + " " + one(text), d); }
    static void todo(Context c, String text, Done d) { append(c, "Todos.md", "- [ ] " + one(text) + " \u2795 " + today(), d); todosAt = 0; }
    static void buy(Context c, String text, Done d) { append(c, "Shopping.md", "- [ ] " + one(text), d); }

    /** a brain dump: when, the words as said, and each sorted line */
    static void dump(Context c, String said, ArrayList<String> sorted) {
        StringBuilder b = new StringBuilder("\n## ").append(now()).append("\n\n> ").append(one(said)).append("\n");
        if (sorted != null && !sorted.isEmpty()) { b.append('\n'); for (String s : sorted) b.append("- ").append(one(s)).append('\n'); }
        append(c, "Braindump.md", b.toString(), null);
    }

    // ---------------------------------------------------------------- sync and reading back

    static volatile long syncAt;

    /** after an unlock: pull and push what changed (at most every 2 minutes) */
    static void sync(Context c) {
        final Context app = c.getApplicationContext();
        if (!on(c) || System.currentTimeMillis() - syncAt < 120000L) return;
        syncAt = System.currentTimeMillis();
        flush(c);
        try { Termux.run(c, "[ -x ~/bin/obsync ] && ~/bin/obsync; cat ~/.obsync/status 2>/dev/null", new Termux.Result() { public void on(String out, String err, int exit, String e) {
            if (out != null && !out.trim().isEmpty()) { status = out.trim(); statusAt = System.currentTimeMillis(); }
            todosAt = 0;
            RulesFile.sync(app);
        } }); } catch (Throwable ex) { Incidents.fail(c, "vault", ex); }
    }

    static volatile String status; static volatile long statusAt;
    static volatile String kept;                                  // the last "edited on both" copy obsync kept, from its log
    static volatile ArrayList<String> todos; static volatile long todosAt;

    /** the open to-dos in Todos.md, read through Termux at most every 5 minutes (empty until read, never null: callers loop over it) */
    static ArrayList<String> todos(Context c) {
        if (!on(c)) return new ArrayList<String>();
        if (System.currentTimeMillis() - todosAt > 300000L) {
            todosAt = System.currentTimeMillis();
            try { Termux.run(c, "grep -h '^[[:space:]]*- \\[ \\]' " + q(DIR + "Todos.md") + " 2>/dev/null | head -n 30; echo; cat ~/.obsync/status 2>/dev/null; grep 'conflict kept' ~/.obsync/log 2>/dev/null | tail -n 1", new Termux.Result() { public void on(String out, String err, int exit, String e) {
                if (out == null) return;
                ArrayList<String> L = new ArrayList<String>();
                String st = null;
                for (String ln : out.split("\n")) {
                    String t = ln.trim();
                    if (t.startsWith("- [ ]")) L.add(t.substring(5).replaceAll("\\s*\u2795\\s*\\d{4}-\\d{2}-\\d{2}", "").trim());
                    else if (t.matches("(ok|conflict|error) .*")) st = t;
                    else if (t.contains("conflict kept:")) kept = t;        // "2026-12-11 18:04:00 conflict kept: a (phone ...).md"
                }
                todos = L;
                if (st != null) { status = st; statusAt = System.currentTimeMillis(); }
            } }); } catch (Throwable ex) { Incidents.fail(c, "vault", ex); }
        }
        ArrayList<String> t = todos;
        return t == null ? new ArrayList<String>() : t;
    }

    /** tick a to-do in Todos.md: its first open line with that text becomes "- [x] … ✅ date" */
    static void done(Context c, final String text) {
        String cmd = doneCmd(ROOT, text, today())
                + " && (nohup ~/bin/obsync >/dev/null 2>&1 &)";
        ArrayList<String> L = todos;
        if (L != null) { ArrayList<String> n = new ArrayList<String>(L); n.remove(text); todos = n; }
        try { Termux.run(c, cmd, new Termux.Result() { public void on(String o, String e2, int x, String e) { todosAt = 0; } }); } catch (Throwable ex) { Incidents.fail(c, "vault", ex); }
    }

    /** the OPS row: when the vault last synced, or what stopped it */
    static HomeData.Row row(final Context c) {
        if (!on(c)) return null;
        todos(c);
        String st = status;
        HomeData.Row r = new HomeData.Row("vault");
        if (st == null) { r.value = "not synced yet"; r.col = Metro.DIM; }
        else {
            String[] f = st.split(" ", 4);
            boolean ok = f[0].equals("ok");
            r.value = ok ? "synced " + (f.length > 2 ? f[2].substring(0, Math.min(5, f[2].length())) : "") : f[0] + (f.length > 3 ? ": " + f[3] : "");
            r.col = ok ? Metro.TEXT : HomeData.RED; r.alert = !ok;
        }
        String kp = kept;
        if (kp != null && kp.length() > 19) {                     // a note edited on both: the phone's copy is beside it, for a day
            try {
                long at = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.ROOT).parse(kp.substring(0, 19)).getTime();
                if (System.currentTimeMillis() - at < 86400000L) {
                    String f = kp.substring(kp.indexOf("conflict kept:") + 14).trim();
                    if (r.col != HomeData.RED) { r.col = HomeData.ORANGE; r.right = "kept a copy"; }
                    r.detail.add(0, new Object[]{"edited on both: the phone's copy is " + f, null});
                }
            } catch (Exception ignored) { }
        }
        r.detail.add(new Object[]{"sync now", new Runnable() { public void run() { syncAt = 0; sync(c0(c)); } }});
        return r;
    }

    /** a line for Settings: when it last synced, or what stopped it */
    static String statusLine(Context c) {
        if (!on(c)) return "Needs Termux, with TN-HUD allowed to run commands." + (waiting(c) > 0 ? " " + waiting(c) + " capture(s) are kept until then." : "");
        todos(c);
        String st = status;
        if (st == null) return "Not synced yet (it reads the status every few minutes).";
        String[] f = st.split(" ", 4);
        return f[0].equals("ok") ? "Last synced " + (f.length > 2 ? f[1] + " " + f[2] : "") : "Stopped: " + f[0] + (f.length > 3 ? ", " + f[3] : "");
    }

    static Context c0(Context c) { return c.getApplicationContext(); }
}
