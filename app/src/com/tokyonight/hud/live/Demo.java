package com.tokyonight.hud.live;

import android.content.Context;
import android.content.Intent;

import java.util.ArrayList;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Macro by demonstration, by label: say "learn this", use any app as usual, say "done, call it order coffee". Taps and typing are
 * noted by the control's label (not by screen position, so it survives a moved button, unlike Macro's raw touches, which stay for
 * swipes) and replayed by name ("replay order coffee", or just the name) through the accessibility service, waiting up to five seconds
 * for each control. Password fields and banking apps are never recorded. Steps live in pref dmList; "show demo X" lists them.
 * The phrases, step rules and storage are pure (DemoTest).
 */
final class Demo {
    private Demo() { }

    static final class Step {
        final String pkg, kind, label; String text;
        Step(String pkg, String kind, String label, String text) { this.pkg = pkg; this.kind = kind; this.label = label; this.text = text; }
    }

    static final Pattern LEARN = Pattern.compile("^(?:learn this|record(?: a)? demo|start recording|watch (?:me|this)|learn (?:what|how) i do)[.!]*$");
    static final Pattern DONE = Pattern.compile("^(?:done|finish(?:ed)?|stop recording|save (?:it|this))(?:,? (?:call it|name it|save (?:it )?as|as) (.+?))?[.!]*$");
    static final Pattern RUN = Pattern.compile("^(?:replay|redo|play back) (?:the )?(?:demo )?(.+?)[.!]*$");
    static final Pattern FORGET = Pattern.compile("^(?:forget|delete|remove) (?:the )?demo (.+?)[.!]*$");
    static final Pattern SHOW = Pattern.compile("^show (?:the )?demo (.+?)[.!?]*$");

    static String key(String n) { return n == null ? "" : n.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9\u00e4\u00f6\u00fc\u00df ]", " ").replaceAll("\\s+", " ").trim(); }
    static String low(String l) { return l == null ? "" : l.trim().toLowerCase(Locale.ROOT); }

    static boolean isLearn(String l) { return LEARN.matcher(low(l)).matches(); }
    static boolean isList(String l) { return low(l).matches("^(?:demos|my demos|list demos)\\??$"); }
    /** "" when saved without a name; null when not a "done" line */
    static String doneName(String l) { Matcher m = DONE.matcher(low(l)); return m.matches() ? (m.group(1) == null ? "" : key(m.group(1))) : null; }
    static String runName(String l) { Matcher m = RUN.matcher(low(l)); return m.matches() ? key(m.group(1)) : null; }
    static String forgetName(String l) { Matcher m = FORGET.matcher(low(l)); return m.matches() ? key(m.group(1)) : null; }
    static String showName(String l) { Matcher m = SHOW.matcher(low(l)); return m.matches() ? key(m.group(1)) : null; }

    /** a repeated tap on the same control is dropped; typing in the same control keeps the latest text; at most 60 steps */
    static void add(ArrayList<Step> L, String pkg, String kind, String label, String text) {
        if (label == null || label.trim().isEmpty()) return;
        Step last = L.isEmpty() ? null : L.get(L.size() - 1);
        if (last != null && last.kind.equals(kind) && last.label.equals(label)) { if (kind.equals("type")) last.text = text == null ? "" : text; return; }
        if (L.size() >= 60) return;
        L.add(new Step(pkg, kind, label.length() > 60 ? label.substring(0, 60) : label, text == null ? "" : text));
    }

    static String clean(String s) { return s.replace('\t', ' ').replace('\n', ' ').replace('|', '/').trim(); }

    static String encode(ArrayList<Step> L) {
        StringBuilder b = new StringBuilder();
        for (Step s : L) { if (b.length() > 0) b.append('|'); b.append(clean(s.pkg)).append('\t').append(s.kind).append('\t').append(clean(s.label)).append('\t').append(clean(s.text)); }
        return b.toString();
    }

    static ArrayList<Step> decode(String s) {
        ArrayList<Step> L = new ArrayList<Step>();
        if (s == null) return L;
        for (String p : s.split("\\|")) {
            String[] f = p.split("\t", -1);
            if (f.length == 4 && !f[2].isEmpty()) L.add(new Step(f[0], f[1], f[2], f[3]));
        }
        return L;
    }

    static String describe(ArrayList<Step> L) {
        StringBuilder b = new StringBuilder(); int i = 1;
        for (Step s : L) b.append(i++).append(". ").append(s.kind.equals("type") ? "type \"" + s.text + "\" in " + s.label : "tap " + s.label).append(" (").append(s.pkg.substring(s.pkg.lastIndexOf('.') + 1)).append(")\n");
        return b.toString().trim();
    }

    static String put(String store, String name, String steps) {
        StringBuilder b = new StringBuilder();
        for (String ln : (store == null ? "" : store).split("\n")) if (!ln.isEmpty() && !ln.startsWith(name + "\t")) b.append(ln).append('\n');
        return b.append(name).append('\t').append(steps).toString();
    }

    static String get(String store, String name) {
        for (String ln : (store == null ? "" : store).split("\n")) if (ln.startsWith(name + "\t")) return ln.substring(name.length() + 1);
        return null;
    }

    static String drop(String store, String name) {
        StringBuilder b = new StringBuilder();
        for (String ln : (store == null ? "" : store).split("\n")) if (!ln.isEmpty() && !ln.startsWith(name + "\t")) { if (b.length() > 0) b.append('\n'); b.append(ln); }
        return b.toString();
    }

    static ArrayList<String> names(String store) {
        ArrayList<String> L = new ArrayList<String>();
        for (String ln : (store == null ? "" : store).split("\n")) { int t = ln.indexOf('\t'); if (t > 0) L.add(ln.substring(0, t)); }
        return L;
    }

    // ---------------------------------------------------------------------------------------------- the phone (glue)

    static volatile boolean recording;
    static final ArrayList<Step> rec = new ArrayList<Step>();

    /** a line that is exactly a saved demo's name, or "replay <name>", or any line while recording that ends it */
    static boolean handles(String l) {
        if (isLearn(l) || isList(l) || forgetName(l) != null || showName(l) != null) return true;
        if (recording && doneName(l) != null) return true;
        String store = known;
        if (store.isEmpty()) return false;
        String rn = runName(l);
        return get(store, rn != null ? rn : key(l)) != null;
    }

    /** the saved demos, kept here so the router needs no Context (and no prefs read per keystroke) */
    static volatile String known = "";
    static void refresh(Context c) { known = Prefs.str(c, "dmList", ""); }

    /** from the accessibility service: a tap or typing while recording */
    static void event(String pkg, String kind, String label, String text) {
        if (!recording || pkg == null || pkg.equals("com.tokyonight.hud.live")) return;
        synchronized (rec) { add(rec, pkg, kind, label, text); }
    }

    static void run(final Context c, String q, Extra.Out o) {
        String store = Prefs.str(c, "dmList", "");
        if (isLearn(q)) {
            if (ShadeService.instance == null) { o.text("The accessibility service is off (ask \"fix it\"): nothing can be recorded without it."); return; }
            synchronized (rec) { rec.clear(); }
            recording = true;
            o.text("Recording. Open an app and do the task as usual: taps and typing are noted by label (not passwords). Then say: done, call it <name>."); return;
        }
        String dn = doneName(q);
        if (dn != null && recording) {
            ArrayList<Step> L; synchronized (rec) { L = new ArrayList<Step>(rec); }
            if (dn.isEmpty()) { o.text("Noted " + L.size() + " steps so far. Name it: done, call it <name>."); return; }
            recording = false; synchronized (rec) { rec.clear(); }
            if (L.isEmpty()) { o.text("Nothing was recorded: only taps on controls with a visible label are noted."); return; }
            Prefs.of(c).edit().putString("dmList", put(store, dn, encode(L))).apply(); refresh(c);
            o.text("Saved \"" + dn + "\" (" + L.size() + " steps). Say \"replay " + dn + "\" or just its name.\n" + describe(L)); return;
        }
        if (isList(q)) { ArrayList<String> n = names(store); o.text(n.isEmpty() ? "No demos. Say: learn this" : "Demos: " + join(n)); return; }
        String fn = forgetName(q);
        if (fn != null) {
            boolean had = get(store, fn) != null;
            Prefs.of(c).edit().putString("dmList", drop(store, fn)).apply();
            refresh(c);
            o.text(had ? "Forgot " + fn + "." : "No demo called " + fn + ".");
            return;
        }
        String sn = showName(q);
        if (sn != null) { String s = get(store, sn); o.text(s == null ? "No demo called " + sn + "." : describe(decode(s))); return; }
        String rn = runName(q);
        if (rn == null || get(store, rn) == null) rn = key(q);
        String steps = get(store, rn);
        if (steps == null) { o.text("No demo called " + rn + "."); return; }
        final ArrayList<Step> L = decode(steps);
        final String name = rn; final Extra.Out out = o;
        o.text("Replaying " + name + " (" + L.size() + " steps)\u2026");
        Bg.run(new Runnable() { public void run() { String res = play(c, L); out.text(res == null ? "Done: " + name + "." : "Stopped in " + name + ": " + res); } });
    }

    static String join(ArrayList<String> L) { StringBuilder b = new StringBuilder(); for (String s : L) { if (b.length() > 0) b.append(", "); b.append(s); } return b.toString(); }

    /** plays the steps; null when all went through, else what failed */
    static String play(Context c, ArrayList<Step> L) {
        String cur = ""; int n = 0;
        for (Step s : L) {
            n++;
            try {
                if (!s.pkg.equals(cur)) {
                    if (!s.pkg.equals(ShadeService.fgPkg)) {
                        Intent i = c.getPackageManager().getLaunchIntentForPackage(s.pkg);
                        if (i == null) return "step " + n + ": " + s.pkg + " is not installed";
                        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK); c.startActivity(i);
                        Thread.sleep(1800);
                    }
                    cur = s.pkg;
                }
                String r = "";
                for (int tries = 0; tries < 10; tries++) {
                    r = ShadeService.performUiAction(s.kind.equals("type") ? "type" : "tap", s.label, s.text);
                    if (r.startsWith("Tapped") || r.startsWith("Typed")) break;
                    Thread.sleep(500);
                }
                if (!(r.startsWith("Tapped") || r.startsWith("Typed"))) return "step " + n + " (" + s.label + "): " + r;
                Thread.sleep(700);
            } catch (InterruptedException e) { return "interrupted"; }
            catch (Throwable e) { Incidents.fail(c, "demo", e); return "step " + n + ": " + e.getClass().getSimpleName(); }
        }
        return null;
    }
}
