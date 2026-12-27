package com.tokyonight.hud.live;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * "The phone lasts until 22:00": while the charge would run out before that, TN-HUD's own parts rest one after another, the dearest first
 * (by the working time Cost counted for each today), looked at every ten minutes; when there is an hour to spare the last one wakes again,
 * and on the charger all do. Some rest wholly, some work every quarter of an hour instead of every minute. What must go on is not among
 * them: notifications, calls, alarms, routines, the commute, a walk being recorded. Kept in lsUntil, lsDaily, lsRest (what rests, in the
 * order it went), lsKeep (what you said stays awake), lsAt. next(), order(), flat() and parse() are pure (LastUntilTest).
 */
final class LastUntil {
    private LastUntil() { }
    private static final long MIN = 60000L, SPARE = 60 * MIN, PACE = 10 * MIN;
    static final String MOVE = "the thread's movement", MAP = "the map following you", MODEL = "messages read by the model";
    /** what may rest: the name its work is counted under (Cost), how it is said, whether it works on every quarter of an hour. Without figures yet the first is the dearest */
    static final String[][] PARTS = {{MODEL, MODEL, ""}, {"rain, warnings, planes", "rain, warnings and planes", "slow"}, {"paths and climbing", "paths of your walks", "slow"}, {MOVE, MOVE, ""}, {"explorer, stories, gigs", "explorer, stories and gigs", ""}, {MAP, MAP, ""}, {"places", "time at places", "slow"},
            {"daylight, floors, rhythm", "daylight and floors", "slow"}, {"arrivals", "arrivals without the home open", ""}, {"cell towers", "cell towers", ""}, {"Wi-Fi places", "Wi-Fi places", ""}, {"Health Connect", "Health Connect", "slow"}, {"signal", "signal map", ""}};

    // ================================================================ deciding (pure)

    /** the parts, dearest first by what each cost; those without a figure keep their order behind the others */
    static ArrayList<String> order(final HashMap<String, Long> cost) {
        ArrayList<String> L = new ArrayList<String>(); for (String[] p : PARTS) L.add(p[0]);
        Collections.sort(L, new Comparator<String>() {
            public int compare(String a, String b) {
                Long x = cost.get(a), y = cost.get(b);
                return Long.compare(y == null ? -1 : y, x == null ? -1 : x);
            }
        });
        return L;
    }

    /** what rests from now on: one more while it falls short, one fewer when there is an hour to spare, none on the charger or once the time is reached */
    static ArrayList<String> next(ArrayList<String> rest, ArrayList<String> order, java.util.Set<String> keep, long flat, long until, long now, boolean charging) {
        ArrayList<String> L = new ArrayList<String>(); if (charging || until <= now) return L; for (String s : rest) if (!keep.contains(s) && order.contains(s)) L.add(s); if (flat <= 0) return L;
        if (flat < until) { for (String s : order) if (!keep.contains(s) && !L.contains(s)) { L.add(s); break; } } else if (flat > until + SPARE && !L.isEmpty()) L.remove(L.size() - 1); return L;
    }

    /** when the charge is down to three percent at so many percent an hour; 0 when the pace isn't known */
    static long flat(int percent, double perHour, long now) { return perHour <= 0 || percent < 0 ? 0 : now + Math.round(Math.max(0, percent - 3) / perHour * 3600000.0); }

    private static final Pattern P = Pattern.compile("^(?:the )?(?:phone |battery |charge |it )?(?:must |should |has to |needs to |make it |to )?(?:last|lasts|hold|holds|make it)(?: (?:the )?(?:phone|battery|charge))? (?:until|till|to|bis) (?:(\\d{1,2})(?:[:.](\\d{2}))?(?: ?(am|pm|uhr|o'?clock))?|(bed ?time|midnight|tonight|the evening))$", Pattern.CASE_INSENSITIVE);
    /** minutes into the day of "last until 22:00", 1440 for midnight, -2 for bedtime, -3 for "stop resting", or -1 */
    static int parse(String s) {
        s = s.trim().replaceAll("[.!?]+$", "");
        if (s.toLowerCase(Locale.ROOT).matches("(?:stop resting|wake (?:everything|all parts)|no longer last.*)")) return -3;
        Matcher m = P.matcher(s);
        if (!m.matches()) return -1;
        if (m.group(4) != null) return m.group(4).toLowerCase(Locale.ROOT).startsWith("mid") ? 1440 : -2;
        int h = Integer.parseInt(m.group(1)), i = m.group(2) == null ? 0 : Integer.parseInt(m.group(2));
        String ap = m.group(3) == null ? "" : m.group(3).toLowerCase(Locale.ROOT);
        if (ap.equals("pm") && h < 12) h += 12;
        if (ap.equals("am") && h == 12) h = 0;
        return h > 24 || i > 59 ? -1 : h * 60 + i;
    }

    // ================================================================ on the phone

    private static volatile HashSet<String> now0; private static volatile long until;
    private static SharedPreferences sp(Context c) { return Prefs.of(c); }
    private static ArrayList<String> list(String s) { ArrayList<String> L = new ArrayList<String>(); for (String x : s.split("\n")) if (!x.isEmpty()) L.add(x); return L; }
    private static void read(Context c) { until = sp(c).getLong("lsUntil", 0); now0 = until == 0 ? new HashSet<String>() : new HashSet<String>(list(sp(c).getString("lsRest", ""))); }

    /** whether a part rests now */
    static boolean rests(Context c, String part) {
        if (now0 == null) { if (c == null) return false; read(c); }
        return !now0.isEmpty() && now0.contains(part) && !(part.startsWith("paths") && Tracker.rec != null);
    }
    /** a minute task may run: it doesn't rest, or it is one that still works on the quarter hour, and this is one */
    static boolean turn(Context c, String part) {
        if (!rests(c, part)) return true;
        for (String[] p : PARTS) if (p[0].equals(part)) return p[2].equals("slow") && System.currentTimeMillis() / MIN % 15 == 0;
        return true;
    }

    static boolean on(Context c) { if (now0 == null) read(c); return until > System.currentTimeMillis(); }

    static void set(Context c, long t, boolean daily) {
        sp(c).edit().putLong("lsUntil", t).putBoolean("lsDaily", daily).putString("lsRest", "").putLong("lsAt", 0).apply();
        read(c);
        if (t > 0) {
            final Context a = c.getApplicationContext();
            Bg.thread(new Runnable() { public void run() { tick(a); } }, "tnhud-last").start();
        }
    }

    /** when the charge runs out at the pace of the last hours, else at the pace learnt for these hours; 0 unknown */
    static long flat(Context c, HudRenderer.Data d) {
        if (d == null || d.battery <= 0 || d.charging) return 0;
        long f = flat(d.battery, Smart.drain(sp(c).getString("smBat", "")), System.currentTimeMillis());
        return f > 0 ? f : Math.max(0, Learn.batteryUntil(c, d));
    }

    /** from the minute's round */
    static synchronized void tick(Context c) {
        SharedPreferences p = sp(c); long t = p.getLong("lsUntil", 0), now = System.currentTimeMillis(); if (t == 0) return; HudRenderer.Data d = HudBus.data; if (d == null) return;
        if (t <= now) {
            if (!p.getBoolean("lsDaily", false)) { set(c, 0, false); return; } while (t <= now) t += 86400000L;
            p.edit().putLong("lsUntil", t).putString("lsRest", "").apply();
            read(c);
            return;
        }
        if (!d.charging && now - p.getLong("lsAt", 0) < PACE) return; ArrayList<String> was = list(p.getString("lsRest", "")), is = next(was, order(cost(c)), keep(c), flat(c, d), t, now, d.charging);
        p.edit().putLong("lsAt", now).putString("lsRest", join(is)).apply(); read(c);
    }
    private static String join(java.util.Collection<String> L) { StringBuilder b = new StringBuilder(); for (String s : L) b.append(s).append('\n'); return b.toString(); }
    private static HashMap<String, Long> cost(Context c) { HashMap<String, Long> m = new HashMap<String, Long>(); for (String[] x : Cost.today(c)) m.put(x[0], Long.parseLong(x[1])); return m; }
    private static HashSet<String> keep(Context c) { return new HashSet<String>(list(sp(c).getString("lsKeep", ""))); }
    private static void keep(Context c, String part, boolean on) {
        HashSet<String> k = keep(c);
        if (on) k.add(part);
        else k.remove(part);
        ArrayList<String> r = list(sp(c).getString("lsRest", ""));
        if (on) r.remove(part);
        sp(c).edit().putString("lsKeep", join(k)).putString("lsRest", join(r)).apply();
        read(c);
    }

    /** "until 22:00", when it would be flat, and each part with what it does: a tap keeps it awake, or lets it rest again */
    static HomeData.Row row(final Context c, HudRenderer.Data d) {
        if (!on(c)) return null;
        final MetroStart ms = MetroStart.self;
        HomeData.Row r = new HomeData.Row("lasts");
        long f = flat(c, d);
        boolean chg = d != null && d.charging;
        r.score = 1;
        int n = now0.size();
        r.value = "until " + Day.hm(until) + (chg ? ", charging" : n == 0 ? "" : ", " + n + (n == 1 ? " part rests" : " parts rest"));
        r.right = chg || f <= 0 ? "" : f > until + 24 * 3600000L ? "with ease" : "flat " + Day.hm(f);
        if (!chg && f > 0 && f < until && n >= PARTS.length - keep(c).size()) r.col = HomeData.RED;
        HashMap<String, Long> cost = cost(c); final HashSet<String> kept = keep(c);
        for (final String s : order(cost)) { String say = s, how = ""; for (String[] p : PARTS) if (p[0].equals(s)) { say = p[1]; how = p[2]; } boolean rest = now0.contains(s); final boolean k = kept.contains(s); Long ms0 = cost.get(s);
            r.detail.add(new Object[]{say + (k ? ", stays awake" : rest ? how.isEmpty() ? ", rests" : ", every quarter of an hour" : ", awake") + (ms0 == null || ms0 < 1000 ? "" : ", worked " + (ms0 < 120000 ? ms0 / 1000 + " s" : ms0 / 60000 + " min") + " today"), new Runnable() { public void run() { keep(c, s, !k); if (ms != null && ms.homeView != null) ms.homeView.refresh(true); } }}); }
        return r;
    }

    static Options.Opts options(final MetroStart ms, final HudRenderer.Data d) {
        final Options.Opts o = new Options.Opts(); final Context c = ms.l; final long f = flat(c, d); o.add("another time", new Runnable() { public void run() { ask(ms); } });
        if (f > 0 && f < until) o.add("battery saver", new Runnable() { public void run() { Options.go(c, new android.content.Intent(android.provider.Settings.ACTION_BATTERY_SAVER_SETTINGS)); } });
        o.add("no longer", new Runnable() { public void run() { set(c, 0, false); if (ms.homeView != null) ms.homeView.refresh(true); } }); return o;
    }

    /** until when */
    static void ask(final MetroStart ms) {
        final Context c = ms.l;
        final long now = System.currentTimeMillis(), bed = Learn.bedtime(c, HomeData.dayStart());
        final ArrayList<Long> T = new ArrayList<Long>();
        ArrayList<String> W = new ArrayList<String>();
        if (bed > now + 30 * MIN) { T.add(bed); W.add("until you go to bed, " + Day.hm(bed)); T.add(-bed); W.add("every day until then"); }
        for (long t = (now / 3600000L + 2) * 3600000L; T.size() < 9; t += 2 * 3600000L) { T.add(t); W.add("until " + (t >= HomeData.dayAt(1) ? "tomorrow, " : "") + Day.hm(t)); }
        ms.l.glass().list("The phone lasts", "TN-HUD'S PARTS REST UNTIL IT FITS", W.toArray(new String[0]), -1, new Glass.Pick() {
            public void on(int i) { if (i < 0) return; long t = T.get(i); say(ms, t); }
        }).show();
    }
    static void say(final MetroStart ms, long t) {
        set(ms.l, Math.abs(t), t < 0);
        Metro.toast(ms.l, "Lasts until " + Day.hm(Math.abs(t)) + ", as far as TN-HUD can help");
        if (ms.homeView != null) ms.homeView.refresh(true);
    }

    /** from Ask */
    static String answer(Context c, String q) {
        int m = parse(q);
        if (m == -3) { set(c, 0, false); return "Everything is awake again."; }
        long now = System.currentTimeMillis(), t = m == -2 ? Learn.bedtime(c, HomeData.dayStart()) : HomeData.dayStart() + m * MIN;
        if (t <= now) t += 86400000L;
        set(c, t, false);
        long f = flat(c, HudBus.data);
        return "Until " + Day.hm(t) + ". " + (f <= 0 ? "How long the charge lasts isn't known yet." : f >= t ? "At this pace it lasts until " + Day.hm(f) + "; nothing needs to rest." : "At this pace it is flat at " + Day.hm(f) + "; TN-HUD's parts rest one after another, the dearest first.");
    }
}
