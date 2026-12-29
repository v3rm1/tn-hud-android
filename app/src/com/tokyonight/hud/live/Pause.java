package com.tokyonight.hud.live;

import android.content.Context;
import android.content.Intent;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Random;

/**
 * Pop-ups that wait for a pause (pref popPause): while you are in the middle of something in an app, one that isn't urgent waits until you go
 * to another app or home, unlock, get up, or ten minutes have passed. Whether it waits is learnt from what you do with such pop-ups when they
 * break in (pref psSeen): an app's and a person's own record, leaning on all of them until there is enough. Messages wait only from people
 * whose pop-ups you mostly let go. Never held: calls, alarms, codes, people marked as important, what the model found urgent. One in twelve
 * comes through all the same, so that a wrong guess can be seen to be wrong. The notification itself is in the panel at once. waits, chance
 * and the list are pure (PauseTest).
 */
final class Pause {
    private Pause() { }
    private static final long M = 60000L; static final long LONGEST = 10 * M, SETTLED = 15000;

    /** what became of the pop-ups of one sender: {acted on, all} when they broke in, and at a pause */
    static final class Rec { double in, inAll, at, atAll; }

    static HashMap<String, Rec> list(String s) {
        HashMap<String, Rec> m = new HashMap<String, Rec>();
        for (String l : s.split("\n")) {
            String[] f = l.split("\t", -1);
            if (f.length != 5) continue;
            Rec r = new Rec(); r.in = Double.parseDouble(f[1]); r.inAll = Double.parseDouble(f[2]); r.at = Double.parseDouble(f[3]); r.atAll = Double.parseDouble(f[4]);
            m.put(f[0], r);
        }
        return m;
    }
    static String keep(HashMap<String, Rec> m) {
        ArrayList<String> k = new ArrayList<String>(m.keySet()); final HashMap<String, Rec> n = m; StringBuilder b = new StringBuilder();
        java.util.Collections.sort(k, new java.util.Comparator<String>() { public int compare(String x, String y) { return Double.compare(n.get(y).inAll + n.get(y).atAll, n.get(x).inAll + n.get(x).atAll); } });
        for (int i = 0; i < k.size() && i < 120; i++) { Rec r = m.get(k.get(i)); b.append(k.get(i)).append('\t').append(r2(r.in)).append('\t').append(r2(r.inAll)).append('\t').append(r2(r.at)).append('\t').append(r2(r.atAll)).append('\n'); }
        return b.toString();
    }
    private static double r2(double v) { return Math.round(v * 1000) / 1000.0; }

    /** one more: the old ones count a little less each time */
    static void note(HashMap<String, Rec> m, String[] keys, boolean broke, boolean acted) {
        for (String k : keys) {
            Rec r = m.get(k);
            if (r == null) m.put(k, r = new Rec());
            if (broke) { r.in = r.in * 0.97 + (acted ? 1 : 0); r.inAll = r.inAll * 0.97 + 1; }
            else { r.at = r.at * 0.97 + (acted ? 1 : 0); r.atAll = r.atAll * 0.97 + 1; }
        }
    }
    /** the records one belongs to, the broadest first */
    static String[] keys(String pkg, String who, boolean message) { String k = message ? "*m" : "*"; return who == null || !message ? new String[]{k, pkg} : new String[]{k, pkg, pkg + "/" + who.replace('\t', ' ').replace('\n', ' ')}; }

    /** how likely one that breaks in is acted on; {chance, how much was seen of this sender} */
    static double[] chance(HashMap<String, Rec> m, String[] keys, boolean message) {
        double p = message ? 0.6 : 0.3, n = 0;
        for (String k : keys) { Rec r = m.get(k); if (r == null) { n = 0; continue; } p = (r.in + 4 * p) / (r.inAll + 4); n = r.inAll; }
        return new double[]{p, n};
    }
    static boolean waits(double[] chance, boolean message) { return message ? chance[0] < 0.35 && chance[1] >= 4 : chance[0] < 0.55; }

    // ---------------------------------------------------------------- on the phone

    static final class Held { Intent i; long at; Held(Intent i, long at) { this.i = i; this.at = at; } }
    private static final ArrayList<Held> held = new ArrayList<Held>(); private static final Random dice = new Random();
    private static HashMap<String, Rec> rec; private static volatile long changed; private static boolean walking;
    private static String shown; private static String[] of; private static boolean broke, did;                     // the pop-up that stands there

    static boolean on(Context c) { return Prefs.of(c).getBoolean("popPause", true); }
    private static synchronized HashMap<String, Rec> rec(Context c) { if (rec == null) rec = list(Prefs.str(c, "psSeen", "")); return rec; }
    private static String[] keys(Intent i) { String t = i.getStringExtra("title"); return keys(String.valueOf(i.getStringExtra("pkg")), t == null ? null : People.sender(t), i.getBooleanExtra("reply", false)); }
    private static boolean middle(long now) { return !Carry.home && now - changed >= SETTLED; }

    /** a pop-up that waits for a pause: true, and it is kept */
    static synchronized boolean hold(Context c, Intent i) {
        long now = System.currentTimeMillis(); String title = i.getStringExtra("title"), who = title == null ? null : People.sender(title); boolean msg = i.getBooleanExtra("reply", false);
        if (!on(c) || !middle(now) || i.getBooleanExtra("tnUrgent", false) || i.getBooleanExtra("locked", false)) return false;
        if (who != null && Vip.is(c, who) || OtpHelper.extract(title, i.getStringExtra("text")) != null) return false;
        if (!waits(chance(rec(c), keys(i), msg), msg) || dice.nextInt(12) == 0) return false;
        String key = i.getStringExtra("key");
        for (int k = held.size() - 1; k >= 0; k--) if (key.equals(held.get(k).i.getStringExtra("key"))) { now = held.get(k).at; held.remove(k); }          // the same one again: it doesn't wait anew
        held.add(new Held(i, now));
        if (held.size() > 30) held.remove(0);
        return true;
    }

    /** another app, or home */
    static void moved() { changed = System.currentTimeMillis(); ShadeService s = ShadeService.instance; if (s != null && waiting() > 0) s.pauseSoon(); }
    /** the panel is open: everything is seen there */
    static synchronized void seen() { held.clear(); }
    static synchronized int waiting() { return held.size(); }
    /** each minute: ten minutes are up, or you got up */
    static boolean over() {
        boolean w = Habits.mode() == Habits.M_WALK, up = w && !walking; walking = w;
        synchronized (Pause.class) { return !held.isEmpty() && (up || System.currentTimeMillis() - held.get(0).at >= LONGEST); }
    }

    /** what waited, those whose notification is still there; more than two as one card */
    static synchronized ArrayList<Intent> take(Context c) {
        ArrayList<Intent> R = new ArrayList<Intent>(); long now = System.currentTimeMillis(), sum = 0;
        for (Held h : held) if (Options.index(h.i.getStringExtra("key")) >= 0) { R.add(h.i); sum += now - h.at; }
        held.clear();
        if (R.isEmpty()) return R;
        long day = Spend.dayStart(now); boolean same = Prefs.of(c).getLong("psDay", 0) == day;
        Prefs.of(c).edit().putLong("psDay", day).putInt("psN", (same ? Prefs.of(c).getInt("psN", 0) : 0) + R.size()).putLong("psWait", (same ? Prefs.of(c).getLong("psWait", 0) : 0) + sum).apply();
        if (R.size() < 3) return R;
        LinkedHashSet<String> who = new LinkedHashSet<String>(); int n = R.size(), k = 0; StringBuilder b = new StringBuilder();
        for (Intent i : R) who.add(Pulled.name(String.valueOf(i.getStringExtra("app")), i.getBooleanExtra("reply", false) ? i.getStringExtra("title") : null));
        for (String w : who) if (k++ < 5) b.append(b.length() == 0 ? "" : ", ").append(w);
        R.clear();
        R.add(new Intent().putExtra("key", "tnhud:pause").putExtra("pkg", c.getPackageName()).putExtra("app", "TN-HUD").putExtra("title", n + " waited for a pause").putExtra("text", b + (k > 5 ? " and " + (k - 5) + " more" : ""))
                .putExtra("when", now).putExtra("clear", true).putExtra("reply", false));
        return R;
    }

    // what becomes of each pop-up, held before or not
    static synchronized void shown(Context c, Intent i) {
        String key = i.getStringExtra("key");
        if (key != null && key.equals(shown)) return;                    // the same one with new words
        gone(c);
        if (key == null || key.startsWith("tnhud:") || i.getBooleanExtra("locked", false)) return;
        shown = key; of = keys(i); broke = middle(System.currentTimeMillis()); did = false;
    }
    static synchronized void acted(String key) { if (key != null && key.equals(shown)) did = true; }
    static synchronized void gone(Context c) {
        if (shown == null) return;
        note(rec(c), of, broke, did);
        shown = null;
        Prefs.of(c).edit().putString("psSeen", keep(rec)).apply();
    }

    static synchronized void forget(Context c) { rec = null; shown = null; Prefs.of(c).edit().remove("psSeen").apply(); }

    static boolean asked(String line) { return line.trim().toLowerCase(java.util.Locale.ROOT).replaceAll("[?.!]+$", "").matches("(?:pop-?up )?pauses|what waited(?: for a pause)?(?: today)?|which pop-?ups wait"); }
    static synchronized String say(Context c) {
        if (!on(c)) return "\"Pop-ups at a pause\" is off in the settings.";
        boolean today = Prefs.of(c).getLong("psDay", 0) == Spend.dayStart(System.currentTimeMillis()); int n = today ? Prefs.of(c).getInt("psN", 0) : 0;
        StringBuilder b = new StringBuilder(n == 0 ? "No pop-up has waited today." : n + (n == 1 ? " pop-up" : " pop-ups") + " waited today, " + Math.max(1, Math.round(Prefs.of(c).getLong("psWait", 0) / (double) n / M)) + " min on average.");
        for (String k : new String[]{"*", "*m"}) {
            Rec r = rec(c).get(k);
            if (r == null || r.inAll + r.atAll < 5) continue;
            b.append(k.equals("*") ? "\nOthers" : "\nMessages").append(": you act on ").append(r.inAll < 3 ? "too few to say" : Math.round(100 * r.in / r.inAll) + " %").append(" when they break in, ").append(r.atAll < 3 ? "too few to say" : Math.round(100 * r.at / r.atAll) + " %").append(" at a pause.");
        }
        ArrayList<String> wait = new ArrayList<String>(); List<String> K = new ArrayList<String>(rec(c).keySet());
        for (String k : K) { int s = k.indexOf('/'); boolean msg = s > 0; if (k.startsWith("*")) continue; String pkg = msg ? k.substring(0, s) : k; if (msg && waits(chance(rec, new String[]{"*m", pkg, k}, true), true)) wait.add(k.substring(s + 1)); else if (!msg && rec.get(k).inAll >= 3 && !waits(chance(rec, new String[]{"*", k}, false), false)) wait.add(PlugIn.label(c, pkg) + " (comes at once)"); }
        if (!wait.isEmpty()) b.append("\nLearnt: ").append(android.text.TextUtils.join(", ", wait.subList(0, Math.min(8, wait.size())))).append('.');
        if (waiting() > 0) b.append("\nWaiting now: ").append(waiting()).append('.');
        return b.toString();
    }
}
