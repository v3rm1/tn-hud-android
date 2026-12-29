package com.tokyonight.hud.live;

import android.content.Context;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Questions to the forecast: "chance I'm home by 18:00" counts the plays of the day (Ahead) that are there by then; "when do I have to leave
 * work to be home by 19:00, 90 % sure" takes your own trips between the two places, those at this hour counting most, and "to be in bed by
 * 23:00" your own evenings: how late you may come home so that it worked out that often. 80 % where you name none. parse and the sums are
 * pure (ReckonTest).
 */
final class Reckon {
    private Reckon() { }
    private static final long M = 60000L, D = 86400000L;
    static final int CHANCE = 1, LEAVE = 2;

    static final class Q { int kind, minute; String place, from; boolean by, bed; double sure = 0.8; }

    private static final String TIME = "(\\d{1,2})(?:[:.](\\d\\d))? ?(am|pm|o'?clock)?", AT = "(?:at |in )?(?:the )?([\\p{L}][\\p{L}0-9 .'-]{1,24}?)";
    private static final Pattern IS = Pattern.compile("^(?:what(?:'s| is| are) the |what )?(?:chances?|odds|probability|how likely)(?: is it)?(?: that| of| for| am| is)?(?: i am| i'm| i'll be| i'll| i will be| i will| i| me| my)(?: to be| being| be| am| get| getting)? " + AT + " (by|before|at|around) " + TIME + "$");
    private static final Pattern GO = Pattern.compile("^when (?:do|should|must|would|can) i (?:have to |need to |at the latest )?(?:leave|go|set off)(?: from)?(?: (?!to )" + AT + ")?(?: at the latest)? to (?:be|get|arrive|go)(?: back)? ?(?:at |in |to )?(?:the )?(bed|[\\p{L}][\\p{L}0-9 .'-]{1,24}?) (?:by|before|at) " + TIME + "(?:,? (?:to be |and be |with |at )?(\\d{2}) ?(?:%|per ?cent)(?: sure| certain(?:ty)?)?)?$");

    static Q parse(String line) {
        String l = line.trim().toLowerCase(Locale.ROOT).replace('\u2019', '\'').replaceAll("[?.!]+$", "").replaceAll("\\s+", " "); Q q = new Q(); Matcher m = IS.matcher(l);
        if (m.find()) {
            q.kind = CHANCE; q.place = Trigger.placeWord(m.group(1)); q.by = m.group(2).equals("by") || m.group(2).equals("before");
            q.minute = minute(m.group(3), m.group(4), m.group(5));
            return q.minute < 0 || q.place.matches("rain|snow|sun.*|it.*|late|on time|in time") ? null : q;
        }
        m = GO.matcher(l);
        if (!m.find()) return null;
        q.kind = LEAVE; q.by = true; q.from = m.group(1) == null ? null : Trigger.placeWord(m.group(1)); q.bed = m.group(2).equals("bed"); q.place = q.bed ? "home" : Trigger.placeWord(m.group(2));
        q.minute = minute(m.group(3), m.group(4), m.group(5));
        if (q.bed && q.minute >= 0 && q.minute < 6 * 60) q.minute += 1440;                       // half past midnight belongs to the evening before
        if (m.group(6) != null) q.sure = Math.max(0.5, Math.min(0.99, Integer.parseInt(m.group(6)) / 100.0));
        return q.minute < 0 ? null : q;
    }
    private static int minute(String h, String m, String half) {
        int a = Integer.parseInt(h), b = m == null ? 0 : Integer.parseInt(m);
        if (a > 23 || b > 59) return -1;
        if ("pm".equals(half) && a < 12) a += 12; else if ("am".equals(half) && a == 12) a = 0;
        return a * 60 + b;
    }

    /** the share of plays that are at a place at some time until t */
    static double by(Ahead.Plays p, String place, long t) {
        int n = 0, last = (int) ((t - p.now) / (15 * M));
        for (String[] w : p.at) for (int q = 0; q <= last && q < w.length; q++) if (place.equals(w[q])) { n++; break; }
        return p.at.isEmpty() ? 0 : n / (double) p.at.size();
    }
    /** when so many of the plays have come to a place, 0: they don't today */
    static long first(Ahead.Plays p, String place, double part) {
        ArrayList<Long> L = new ArrayList<Long>();
        for (String[] w : p.at) { long t = Long.MAX_VALUE; for (int q = 0; q < w.length; q++) if (place.equals(w[q])) { t = p.now + q * 15 * M; break; } L.add(t); }
        if (L.isEmpty()) return 0;
        Collections.sort(L);
        long v = L.get((int) Math.min(L.size() - 1, part * L.size()));
        return v == Long.MAX_VALUE ? 0 : v;
    }

    /** {minutes on the way, weight} of the trips from one place to another without a stop at a third; those that set off near a minute of the day count most */
    static ArrayList<double[]> trips(List<Ahead.Stay> L, String from, String to, int minute) {
        ArrayList<double[]> R = new ArrayList<double[]>();
        for (int i = 0; i + 1 < L.size(); i++) {
            if (!L.get(i).place.equals(from) || L.get(i).weight == 0) continue;
            int j = L.get(i + 1).place.equals("out") ? i + 2 : i + 1;
            if (j >= L.size() || !L.get(j).place.equals(to)) continue;
            long way = L.get(j).at - L.get(i).end;
            if (way > 4 * 3600000L) continue;
            double d = Math.abs(Usual.minute(L.get(i).end) - minute); d = Math.min(d, 1440 - d);
            R.add(new double[]{way / (double) M, 0.1 + Math.exp(-d * d / (2 * 120.0 * 120))});
        }
        return R;
    }
    /** the value under which so much of the weight lies */
    static double quantile(List<double[]> L, double part) {
        ArrayList<double[]> S = new ArrayList<double[]>(L); double all = 0, s = 0;
        Collections.sort(S, new Comparator<double[]>() { public int compare(double[] a, double[] b) { return Double.compare(a[0], b[0]); } });
        for (double[] v : S) all += v[1];
        for (double[] v : S) { s += v[1]; if (s >= part * all - 1e-9) return v[0]; }
        return S.isEmpty() ? Double.NaN : S.get(S.size() - 1)[0];
    }

    /** evenings {minute you came home, minute you were in bed}: {the latest minute to come home so that bed by then came true often enough, how often}; when it never does, the best there is; null: too few evenings */
    static double[] evening(List<double[]> nights, int bed, double sure) {
        double[] best = null;
        for (int h = bed - 15; h >= bed - 8 * 60; h -= 15) {
            double n = 0, ok = 0;
            for (double[] e : nights) { double d = e[0] - h, w = Math.exp(-d * d / (2 * 45.0 * 45)); n += w; if (e[1] <= bed) ok += w; }
            if (n < 3) continue;
            double p = ok / n;
            if (p >= sure) return new double[]{h, p};
            if (best == null || p > best[1] + 0.02) best = new double[]{h, p};
        }
        return best;
    }

    // ---------------------------------------------------------------- on the phone

    /** the midnight before the evening a night began in: it is noted on the morning after, as the year times 1000 and the day in it (Moments.dayKey) */
    static long evening(int key) { Calendar k = Calendar.getInstance(); k.clear(); k.set(Calendar.YEAR, key / 1000); k.set(Calendar.DAY_OF_YEAR, key % 1000); k.add(Calendar.DAY_OF_YEAR, -1); return k.getTimeInMillis(); }

    /** the evenings kept: when you came home to stay and when you were in bed (Body, 60 days) */
    static ArrayList<double[]> nights(Context c, List<Ahead.Stay> stays) {
        ArrayList<double[]> R = new ArrayList<double[]>();
        for (String x : Prefs.str(c, "bdHist", "").split(";")) {
            String[] f = x.split(":");
            if (f.length < 3) continue;
            double bed = Double.parseDouble(f[1]);
            if (bed < 18 * 60) continue;                                   // none kept
            long day = evening((int) Double.parseDouble(f[0]));
            for (Ahead.Stay s : stays) if (s.place.equals("home") && s.at < day + (long) bed * M && s.end > day + 20 * 3600000L) { R.add(new double[]{Math.max(0, (s.at - day) / (double) M), bed}); break; }
        }
        return R;
    }

    private static String named(List<Ahead.Stay> L, String place) { for (Ahead.Stay s : L) if (s.place.equalsIgnoreCase(place)) return s.place; return place; }

    static String answer(Context c, Q q, Ahead.Plays p, List<Ahead.Stay> stays, String here) {
        Calendar k = Calendar.getInstance(); long now = k.getTimeInMillis();
        k.set(Calendar.HOUR_OF_DAY, q.minute / 60 % 24); k.set(Calendar.MINUTE, q.minute % 60); k.set(Calendar.SECOND, 0);
        long t = k.getTimeInMillis() + (q.minute >= 1440 ? D : 0);
        q.place = named(stays, q.place);
        if (q.kind == CHANCE) {
            boolean known = q.place.equals("out");
            for (Ahead.Stay s : stays) known |= s.place.equals(q.place);
            if (!known) return "You haven't been at a place called \u201c" + q.place + "\u201d since this is kept.";
            if (t < now) return "That is over for today, and only the rest of today can be played.";
            if (q.by && q.place.equals(here)) return "You are there now.";
            double s = 0;
            if (q.by) s = by(p, q.place, t); else for (Object[] w : p.where(t)) if (w[0].equals(q.place)) s = (Double) w[1];
            String at = q.place.equals("home") ? "Home" : q.place.equals("out") ? "Out" : "At " + q.place, r = at + (q.by ? " by " : " at ") + Day.hm(t) + ": " + Math.round(s * 100) + " %.";
            long a = first(p, q.place, 0.1), m = first(p, q.place, 0.5), z = first(p, q.place, 0.9);
            if (q.by && m > 0) r += " Half of the plays are there by " + Day.hm(m) + (a > 0 && z > 0 && z > a ? ", nearly all between " + Day.hm(a) + " and " + Day.hm(z) : "") + ".";
            return r + " From " + p.at.size() + " plays of the day.";
        }
        String from = q.from != null ? named(stays, q.from) : here; StringBuilder b = new StringBuilder(); double home = q.minute;
        if (q.bed) {
            double[] e = evening(nights(c, stays), q.minute, q.sure);
            if (e == null) return "Too few evenings are known: this needs about ten nights with the time you were in bed.";
            home = e[0];
            if (e[1] < q.sure) b.append("You were rarely in bed by ").append(Trace.clock(q.minute)).append(" that surely. The best your evenings show is ").append(Math.round(e[1] * 100)).append(" %, home by ").append(Trace.clock(home)).append(".");
            else b.append("Home by ").append(Trace.clock(home)).append(": on ").append(Math.round(e[1] * 100)).append(" % of such evenings you were in bed by ").append(Trace.clock(q.minute)).append(".");
            if (from.equals("home")) return b.toString();
            b.append(' ');
        }
        ArrayList<double[]> T = trips(stays, from, q.place, (int) home - 30);
        if (from.equals(q.place)) return "You are there already.";
        if (T.size() < 4) return b + "Only " + T.size() + " trips from " + from + " to " + q.place + " are known; this needs four.";
        double way = quantile(T, q.sure), half = quantile(T, 0.5);
        b.append(from.equals("out") ? "Set off by " : "Leave " + from + " by ").append(Trace.clock(home - way)).append(": ").append(Math.round(q.sure * 100)).append(" % of your ").append(T.size()).append(" trips took ").append(Math.round(way)).append(" min or less, half of them ").append(Math.round(half)).append('.');
        if (home - way < Usual.minute(now)) b.append(" That is over for today.");
        return b.toString();
    }
}
