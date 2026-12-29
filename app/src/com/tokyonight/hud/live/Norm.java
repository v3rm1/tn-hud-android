package com.tokyonight.hud.live;

import android.content.Context;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;

/**
 * Is this normal: steps, charge, screen time and spending noted once an hour for eight weeks (pref nmLog), so that the number now can be
 * laid beside your own days at this hour. Also when a habit shifted (Ties' figures of each day): the day from which on it lay elsewhere, if
 * days dealt at random would hardly give such a step, and what else moved in the same week. Also the cost of a yes: the day with one more
 * event in it. All pure but the last part (KnownTest).
 */
final class Norm {
    private Norm() { }
    private static final long M = 60000L, H = 3600000L, D = 86400000L; static final int STEPS = 0, CHARGE = 1, SCREEN = 2, SPENT = 3; static final String[] NAME = {"steps", "charge", "screen time", "spent"};

    /** {time, steps, per cent, minutes, cents}, -1 where not known */
    static ArrayList<long[]> list(String s) { ArrayList<long[]> L = new ArrayList<long[]>(); for (String l : s.split("\n")) { String[] f = l.split("\\|"); if (f.length != 5) continue; long[] v = new long[5]; for (int i = 0; i < 5; i++) v[i] = Long.parseLong(f[i]); v[0] *= M; L.add(v); } return L; }

    /** for each hour of the day what lies in the middle of your days of this sort before today: {a quarter, the middle, three quarters}, -1 where under six days are known; and today's, -1 where none: [4][24] */
    static float[][] range(List<long[]> log, int what, long now) {
        float[][] r = new float[4][24]; long today = Spend.dayStart(now); boolean we = Usual.weekend(now);
        for (int h = 0; h < 24; h++) {
            ArrayList<Long> v = new ArrayList<Long>(); r[3][h] = -1;
            for (long[] l : log) { if (l[1 + what] < 0 || Usual.minute(l[0]) / 60 != h) continue; if (l[0] >= today) r[3][h] = l[1 + what]; else if (Usual.weekend(l[0]) == we) v.add(l[1 + what]); }
            java.util.Collections.sort(v); int n = v.size(); r[0][h] = n < 6 ? -1 : v.get((n - 1) / 4); r[1][h] = n < 6 ? -1 : v.get(n / 2); r[2][h] = n < 6 ? -1 : v.get(n - 1 - (n - 1) / 4);
        }
        return r;
    }
    static String say(int what, float now, float[][] r, int hour) {
        if (r[1][hour] < 0) return "not enough days known yet"; float lo = r[0][hour], hi = r[2][hour];
        return (now < lo ? "less than usual" : now > hi ? "more than usual" : "as usual") + ": most days " + (word(what, lo).equals(word(what, hi)) ? word(what, lo) : word(what, lo) + " to " + word(what, hi)) + " by now";
    }
    static String word(int what, float v) { return what == CHARGE ? Math.round(v) + " %" : what == SCREEN ? Depart.span(Math.round(v)) : what == SPENT ? String.format(java.util.Locale.UK, "%.0f \u20ac", v / 100) : String.format(java.util.Locale.UK, "%,d", Math.round(v)); }

    // ---------------------------------------------------------------- when did that change

    static final class Shift { int figure, at; double before, after, p; }
    /** the one day a row of days steps from one level to another, if it does: the split with the largest gap for its spread, a week at least to either side, against the days dealt at random */
    static Shift shift(double[] v, int figure) {
        ArrayList<Integer> at = new ArrayList<Integer>(); for (int i = 0; i < v.length; i++) if (!Double.isNaN(v[i])) at.add(i); int n = at.size(); if (n < 18) return null;
        double[] x = new double[n]; for (int i = 0; i < n; i++) x[i] = v[at.get(i)];
        double[] b = split(x); if (b[0] < 3) return null;
        java.util.Random r = new java.util.Random(7 + figure); double[] y = x.clone(); int hit = 0; for (int k = 0; k < 600; k++) { for (int i = n - 1; i > 0; i--) { int j = r.nextInt(i + 1); double t = y[i]; y[i] = y[j]; y[j] = t; } if (split(y)[0] >= b[0]) hit++; }
        Shift s = new Shift(); s.p = (hit + 1) / 601.0; if (s.p > 0.01) return null;
        s.figure = figure; s.at = at.get((int) b[1]); s.before = b[2]; s.after = b[3]; return s;
    }
    private static double[] split(double[] x) {
        int n = x.length; double[] c = new double[n + 1], q = new double[n + 1]; for (int i = 0; i < n; i++) { c[i + 1] = c[i] + x[i]; q[i + 1] = q[i] + x[i] * x[i]; } double[] best = {0, 0, 0, 0};
        for (int k = 7; k <= n - 7; k++) { double a = c[k] / k, b = (c[n] - c[k]) / (n - k), s = (q[k] - k * a * a + q[n] - q[k] - (n - k) * b * b) / (n - 2), t = Math.abs(a - b) / Math.sqrt(Math.max(1e-9, s) * (1.0 / k + 1.0 / (n - k))); if (t > best[0]) best = new double[]{t, k, a, b}; }
        return best;
    }

    // ---------------------------------------------------------------- the cost of a yes

    static final class Cost { long free0, free1, long0, long1; int travel; double next = -1; int clash = -1; }
    /** the day with one more event: at, end, way (minutes to get there, 0: none), over, in order; the new one with its way there and on to the next. spread: how your ways vary */
    static Cost cost(long[] at, long[] end, int[] way, int[] over, long now, long until, long a, long b, int there, int on, double[] spread) {
        Cost c = new Cost(); for (long[] g : Answers.usable(at, end, way, over, now, until)) { c.free0 += g[1] - g[0]; c.long0 = Math.max(c.long0, g[1] - g[0]); }
        int n = at.length, k = 0; while (k < n && at[k] < a) k++; long[] A = new long[n + 1], E = new long[n + 1]; int[] W = new int[n + 1], O = new int[n + 1];
        for (int i = 0; i <= n; i++) { if (i == k) { A[i] = a; E[i] = b; W[i] = there; } else { int j = i < k ? i : i - 1; A[i] = at[j]; E[i] = end[j]; W[i] = j == k && on >= 0 ? on : way[j]; O[i] = over[j]; } }
        for (long[] g : Answers.usable(A, E, W, O, now, until)) { c.free1 += g[1] - g[0]; c.long1 = Math.max(c.long1, g[1] - g[0]); }
        for (int i = 0; i < n; i++) if (at[i] < b && end[i] > a) { c.clash = i; break; }
        c.travel = Math.max(0, there) + (k < n && on >= 0 ? on - way[k] : 0);
        if (k < n && at[k] - b < 3 * H && c.clash < 0 && W[k + 1] > 0) c.next = Answers.caught((at[k] - b) / (double) M, W[k + 1], spread);
        return c;
    }
    private static String about(long ms) { return Depart.span(Math.round(ms / (5.0 * M)) * 5); }
    static String say(Cost c, String clash, String next) {
        StringBuilder s = new StringBuilder(); if (c.clash >= 0) s.append("At the same time as ").append(clash).append(". ");
        s.append(about(c.free1)).append(" free instead of ").append(about(c.free0)); if (c.long1 < c.long0 - 20 * M) s.append(", the longest stretch ").append(about(c.long1)).append(" instead of ").append(about(c.long0));
        if (c.travel >= 5) s.append(", ").append(c.travel).append(" min more on the way"); if (c.next >= 0 && c.next < 0.95) s.append("; ").append(next).append(" on time ").append(Math.round(c.next * 100)).append(" %"); return s.append('.').toString();
    }

    // ---------------------------------------------------------------- on the phone

    /** each minute; notes once an hour, in its first quarter or when it is next awake */
    static void tick(final Context c) {
        final long now = System.currentTimeMillis(), hour = now / H; if (Prefs.of(c).getLong("nmAt", 0) == hour) return;
        Prefs.of(c).edit().putLong("nmAt", hour).apply(); Bg.run(new Runnable() { public void run() {
            String s = Prefs.str(c, "nmLog", ""); int cut = s.length() > 48000 ? s.indexOf('\n', s.length() - 48000) + 1 : 0; long[] v = read(c, now); StringBuilder b = new StringBuilder(s.substring(cut)).append(now / M); for (int i = 0; i < 4; i++) b.append('|').append(v[i]); Prefs.of(c).edit().putString("nmLog", b.append('\n').toString()).apply();
        } });
    }
    /** the four numbers now; blocking */
    static long[] read(Context c, long now) {
        HudRenderer.Data d = HudBus.data; long day = Spend.dayStart(now); double eur = 0; for (Trace.Bit b : Trace.read(c, Trace.PAY, day, now)) eur += b.n; long scr = Moments.screen(c, day, now) / M;
        return new long[]{d == null || d.steps < 0 ? -1 : d.steps, d == null || d.battery < 0 || d.charging ? -1 : d.battery, scr, Math.round(eur * 100)};
    }

    /** what a yes to this event costs, in words; blocking calendar reads. loc: where, or null */
    static String of(Context c, long a, long b, String loc, long id) {
        long now = System.currentTimeMillis(), day = Spend.dayStart(a), next = Spend.dayStart(day + 26 * H); ArrayList<HomeData.Item> L = new ArrayList<HomeData.Item>(); for (HomeData.Item e : HomeData.eventsOn(c, day)) if (!e.allDay && e.end > e.at && !e.invited && (id == 0 || e.id != id)) L.add(e); Fork.sort(L);
        int n = L.size(), k = 0; long[] at = new long[n], end = new long[n]; int[] over = new int[n], way = Knock.ways(c, L); for (int i = 0; i < n; i++) { HomeData.Item e = L.get(i); at[i] = e.at; end[i] = e.end; over[i] = (int) Math.max(0, (e.likely - e.end) / M); if (e.at < a) k = i + 1; }
        int there = 0, on = -1; double[] here = loc != null && Moments.placeLike(loc) ? Moments.geocode(c, loc.trim()) : null, home = Places.place(c, "home");
        if (here != null) { double[] from = k > 0 && Moments.placeLike(L.get(k - 1).loc) ? Moments.geocode(c, L.get(k - 1).loc.trim()) : home; there = Math.max(0, DayPlan.travel(from, here, a)); if (k < n && Moments.placeLike(L.get(k).loc)) on = Math.max(0, DayPlan.travel(here, Moments.geocode(c, L.get(k).loc.trim()), at[k])); }
        long from = Math.max(now, day + 8 * H), until = Math.min(next, Learn.bedtime(c, day)); if (b <= from) return null;
        Cost r = cost(at, end, way, over, from, Math.max(until, b), a, b, there, on, Odds.spread); return say(r, r.clash < 0 ? "" : L.get(r.clash).title, k < n ? L.get(k).title : "");
    }
    /** "what would 19:00 for 2 h cost" */
    static final java.util.regex.Pattern ASK = java.util.regex.Pattern.compile("^what (?:would|does|will) (?:.{0,40}? )??(?:at |from )?(\\d{1,2})[:.](\\d\\d) (?:for )?(\\d{1,3}) ?(min|minutes|m|h|hours?|hr)(?: (tomorrow|today))? cost(?: me)?$");
    static long[] parse(String line, long now) {
        java.util.regex.Matcher m = ASK.matcher(line.trim().toLowerCase(java.util.Locale.ROOT).replaceAll("[?.!]+$", "")); if (!m.find()) return null; int h = Integer.parseInt(m.group(1)), mi = Integer.parseInt(m.group(2)), n = Integer.parseInt(m.group(3)) * (m.group(4).startsWith("h") ? 60 : 1); if (h > 23 || mi > 59 || n < 5 || n > 900) return null;
        Calendar k = Calendar.getInstance(); k.setTimeInMillis(now); k.set(Calendar.HOUR_OF_DAY, h); k.set(Calendar.MINUTE, mi); k.set(Calendar.SECOND, 0); k.set(Calendar.MILLISECOND, 0); if ("tomorrow".equals(m.group(5)) || m.group(5) == null && k.getTimeInMillis() < now) k.add(Calendar.DAY_OF_YEAR, 1); return new long[]{k.getTimeInMillis(), k.getTimeInMillis() + n * M};
    }
}
