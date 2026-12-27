package com.tokyonight.hud.live;

import android.content.Context;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * What a yes costs: an evening event against the evenings like it in the last sixty days, or against all your evenings out while there
 * are fewer than three of its kind. When they ended (the position log), when you were home, what you paid, how much less you slept than
 * usual; the middle one of each, with the range for the money, and how many evenings it rests on. Shown under "all about it" of an
 * evening to come and by Ask ("what would dinner on friday cost me"). alike, sum and say are pure (HindsightTest).
 */
final class Toll {
    private Toll() { }
    private static final long M = Trace.M, H = Trace.H; private static final int BACK = 60, LEAST = 3;

    /** one evening: minutes after its midnight (past 24 h allowed), euros, minutes of sleep less than usual; NaN where it isn't known */
    static final class Eve { double end = Double.NaN, home = Double.NaN, eur = Double.NaN, less = Double.NaN; }

    static final class Sum { int n; boolean kind; double end, home, eur, eurMin, eurMax, less; }

    // ---------------------------------------------------------------- pure

    static boolean evening(int startMin, int endMin) { return startMin >= 17 * 60 || endMin >= 20 * 60 && startMin >= 12 * 60; }

    /** the same kind of evening: a word of the title in common, or the same place */
    static boolean alike(String title, String loc, String t2, String loc2) {
        if (loc != null && loc2 != null && loc.trim().length() > 3 && loc.trim().equalsIgnoreCase(loc2.trim())) return true;
        ArrayList<String> a = Joined.words(title), b = Joined.words(t2);
        a.retainAll(b);
        return !a.isEmpty();
    }

    static Sum sum(List<Eve> L, boolean kind) {
        ArrayList<Double> end = new ArrayList<Double>(), home = new ArrayList<Double>(), eur = new ArrayList<Double>(), less = new ArrayList<Double>();
        for (Eve e : L) {
            if (!Double.isNaN(e.end)) end.add(e.end);
            if (!Double.isNaN(e.home)) home.add(e.home);
            if (!Double.isNaN(e.eur)) eur.add(e.eur);
            if (!Double.isNaN(e.less)) less.add(e.less);
        }
        Sum s = new Sum();
        s.n = L.size();
        s.kind = kind;
        s.end = end.size() < LEAST ? Double.NaN : Trace.median(end);
        s.home = home.size() < LEAST ? Double.NaN : Trace.median(home);
        s.eur = eur.size() < LEAST ? Double.NaN : Trace.median(eur);
        if (!eur.isEmpty()) { s.eurMin = Collections.min(eur); s.eurMax = Collections.max(eur); }
        s.less = less.size() < LEAST ? Double.NaN : Trace.median(less);
        return s;
    }

    /** {the line, what it rests on, how the next day begins or ""}; null when too little is known to say anything */
    static String[] say(Sum s, String tomorrow) {
        if (s == null || s.n < LEAST || Double.isNaN(s.end) && Double.isNaN(s.home) && Double.isNaN(s.eur) && Double.isNaN(s.less)) return null;
        ArrayList<String> a = new ArrayList<String>(), b = new ArrayList<String>();
        if (!Double.isNaN(s.end)) a.add("over about " + Trace.clock(s.end));
        if (!Double.isNaN(s.home)) a.add("home " + Trace.clock(s.home));
        if (!Double.isNaN(s.eur) && s.eurMax > 0) a.add(Math.round(s.eur) + " \u20ac");
        if (!Double.isNaN(s.less) && Math.abs(s.less) >= 10) a.add(Depart.span(Math.round(Math.abs(s.less))) + (s.less > 0 ? " less sleep" : " more sleep"));
        if (a.isEmpty()) a.add("costs you nothing out of the ordinary");
        b.add("from " + s.n + (s.kind ? " evenings like it" : " evenings out"));
        if (!Double.isNaN(s.eur) && s.eurMax - s.eurMin >= 5) b.add("between " + Math.round(s.eurMin) + " and " + Math.round(s.eurMax) + " \u20ac");
        return new String[]{join(a), join(b), tomorrow == null ? "" : tomorrow};
    }
    private static String join(List<String> L) { StringBuilder b = new StringBuilder(); for (String s : L) b.append(b.length() == 0 ? "" : ", ").append(s); return b.toString(); }

    private static final Pattern ASK = Pattern.compile("^(?:what (?:would|will|does|do) (?:a yes to |saying yes to |going to )?(.{2,60}?) cost me|what does (?:a yes|it) cost to go to (.{2,60}))$");
    /** what is asked about, or null */
    static String parse(String line) {
        Matcher m = ASK.matcher(line.trim().toLowerCase(Locale.ROOT).replaceAll("[?!.]+$", ""));
        return !m.matches() ? null : m.group(1) != null ? m.group(1) : m.group(2);
    }

    // ---------------------------------------------------------------- on the phone

    private static int minute(long t) { Calendar k = Calendar.getInstance(); k.setTimeInMillis(t); return k.get(Calendar.HOUR_OF_DAY) * 60 + k.get(Calendar.MINUTE); }

    /** blocking; null when it is no evening to come, or too few are known */
    static String[] of(Context c, String title, String loc, long at, long end) {
        long now = System.currentTimeMillis();
        if (at < now || !evening(minute(at), minute(at) + (int) ((end - at) / M))) return null;
        ArrayList<Trace.Bit> all = Trace.read(c, Trace.EVENT, now - BACK * Trace.D, now - 12 * H), same = new ArrayList<Trace.Bit>(), out = new ArrayList<Trace.Bit>();
        HashSet<Integer> had = new HashSet<Integer>();
        double[] home = Places.place(c, "home");
        for (Trace.Bit x : all) {
            if (x.end - x.at > 12 * H || !evening(minute(x.at), minute(x.at) + (int) ((x.end - x.at) / M))) continue;
            if (alike(title, loc, x.what, x.more)) same.add(x);
            if (had.add(Days.day(x.at)) && away(c, x, home)) out.add(x);
        }
        boolean kind = same.size() >= LEAST;
        ArrayList<Eve> L = new ArrayList<Eve>(); Ties.Table t = Ties.table(c); double usual = sleep(t);
        for (Trace.Bit x : kind ? same : out) L.add(eve(c, x, home, t, usual));
        return say(sum(L, kind), tomorrow(c, at));
    }

    private static boolean away(Context c, Trace.Bit x, double[] home) {
        if (home == null) return EventSheet.isPhysicalLoc(x.more);
        for (double[] f : Trace.fixes(c, Spend.dayStart(x.at))) if (f[0] >= x.at && f[0] <= x.end && Geotag.meters(home[0], home[1], f[1], f[2]) > 300) return true;
        return false;
    }

    private static double sleep(Ties.Table t) {
        ArrayList<Double> v = new ArrayList<Double>();
        for (double[] d : t.day) if (!Double.isNaN(d[Ties.SLEEP])) v.add(d[Ties.SLEEP]);
        return v.size() < 7 ? Double.NaN : Trace.median(v);
    }

    private static Eve eve(Context c, Trace.Bit x, double[] home, Ties.Table t, double usual) {
        Eve e = new Eve(); long day = Spend.dayStart(x.at), next = day + 30 * H;
        ArrayList<double[]> F = Trace.fixes(c, day);
        long left = Lengths.leftAt(F, x.at, x.end), back = home == null ? 0 : Trace.back(F, home[0], home[1], x.at + 20 * M, next);
        if (back == 0) for (Trace.Bit s : Trace.read(c, Trace.AT, x.at, next)) if (back == 0 && s.what.equals("home") && s.at > x.at + 20 * M) back = s.at;
        if (left > 0) e.end = (left - day) / (double) M;
        if (back > 0) e.home = (back - day) / (double) M;
        e.eur = 0;
        for (Trace.Bit p : Trace.read(c, Trace.PAY, x.at - H, back > 0 ? back : Math.max(x.end, x.at) + 2 * H)) if (p.more.equals("EUR")) e.eur += p.n;
        for (int i = 0; i < t.key.length; i++) if (t.key[i] == Days.day(x.at) + 1 && !Double.isNaN(usual) && !Double.isNaN(t.day[i][Ties.SLEEP])) e.less = usual - t.day[i][Ties.SLEEP];
        return e;
    }

    private static String tomorrow(Context c, long at) {
        for (HomeData.Item e : HomeData.eventsOn(c, Days.start(Days.day(at) + 1))) if (!e.allDay) return "next day begins " + Day.hm(e.at) + " with " + e.title;
        return null;
    }

    static void run(final Context c, final String line, Extra.Out o) {
        final String what = parse(line);
        Trace.later(c, o, new Trace.Work() { public String run() {
            long now = System.currentTimeMillis(); ArrayList<String> w = Joined.words(what); int day = -1;
            for (int i = 0; i < 7; i++) if (w.remove(Show.DAYS[i])) day = i + 1;
            boolean tomorrow = w.remove("tomorrow"), tonight = w.remove("tonight") | w.remove("today");
            for (Trace.Bit x : Trace.read(c, Trace.EVENT, now, now + 30 * Trace.D)) {
                Calendar k = Calendar.getInstance(); k.setTimeInMillis(x.at);
                int off = Days.day(x.at) - Days.day(now);
                if (x.at < now || day > 0 && (k.get(Calendar.DAY_OF_WEEK) != day || off > 7) || tomorrow && off != 1 || tonight && off != 0 || !Joined.has(x.what + " " + x.more, w)) continue;
                if (!evening(minute(x.at), minute(x.at) + (int) ((x.end - x.at) / M))) { if (w.isEmpty()) continue; return x.what + " isn't in the evening; only evenings are compared."; }
                String[] s = of(c, x.what, x.more, x.at, x.end);
                return x.what + ", " + Joined.when(x.at, Locale.UK) + (s == null ? ": fewer than three evenings out are known in the last sixty days." : ":\n" + s[0] + ".\n" + Character.toUpperCase(s[1].charAt(0)) + s[1].substring(1) + "." + (s[2].isEmpty() ? "" : "\nThe " + s[2] + "."));
            }
            return "No event to come matches \u201c" + what + "\u201d. Put it in the calendar first.";
        } });
    }
}
