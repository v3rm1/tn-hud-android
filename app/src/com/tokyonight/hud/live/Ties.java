package com.tokyonight.hud.live;

import android.content.Context;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Calendar;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Random;
import java.util.TreeMap;

/**
 * What moves with what: links across the last 60 days of your own figures (bedtime, sleep, steps, screen time, daylight, focus,
 * music, meetings, the day's warmth and rain), on the same day and into the night after. Built to say little: each figure is
 * first taken against its own weekday or weekend usual, the link is a rank correlation of 0.35 or more over 21 days or more, it
 * has the same sign in both halves of the time, and it survives a permutation test with the false finds among all pairs tried
 * held to one in ten (Benjamini and Hochberg). What is linked by its making (bedtime and sleep) is left out. A link is not a
 * cause; Trial is there to test one. table() reads the phone, the rest is pure.
 */
final class Ties {
    private Ties() { }

    static final String[] NAME = {"bedtime", "sleep", "steps", "screen time", "daylight", "focus", "music", "meetings", "warmth", "rain"};
    static final String[] MORE = {"a later bedtime", "longer sleep", "more steps", "more screen time", "more daylight", "more focus time", "more music", "more meetings", "a warmer day", "more rain"};
    static final String[] LESS = {"an earlier bedtime", "shorter sleep", "fewer steps", "less screen time", "less daylight", "less focus time", "less music", "fewer meetings", "a cooler day", "less rain"};
    static final int BED = 0, SLEEP = 1, WARM = 8, RAIN = 9, ENOUGH = 21, SHUFFLES = 4000;
    static final double STRONG = 0.35, FALSE = 0.1;

    /** a found link: figure x with figure y (night: y is the night after x's day), its correlation and the days it rests on */
    static final class Tie { int x, y, days; boolean night; double rho, p; }

    /** by its making, not a finding; weather isn't moved by you, so it only ever stands first */
    static boolean silly(int x, int y) { return x == y || x == BED && y == SLEEP || x == SLEEP && y == BED || y == WARM || y == RAIN || x == RAIN && y == WARM; }

    static double[] ranks(double[] v) {
        final double[] a = v; Integer[] o = new Integer[a.length]; for (int i = 0; i < o.length; i++) o[i] = i;
        Arrays.sort(o, new Comparator<Integer>() { public int compare(Integer p, Integer q) { return Double.compare(a[p], a[q]); } });
        double[] r = new double[a.length];
        for (int i = 0; i < o.length; ) { int j = i; while (j + 1 < o.length && a[o[j + 1]] == a[o[i]]) j++; for (int k = i; k <= j; k++) r[o[k]] = (i + j) / 2.0; i = j + 1; }
        return r;
    }

    static double corr(double[] a, double[] b) {
        int n = a.length; double ma = 0, mb = 0; for (int i = 0; i < n; i++) { ma += a[i]; mb += b[i]; } ma /= n; mb /= n;
        double ab = 0, aa = 0, bb = 0; for (int i = 0; i < n; i++) { ab += (a[i] - ma) * (b[i] - mb); aa += (a[i] - ma) * (a[i] - ma); bb += (b[i] - mb) * (b[i] - mb); }
        return aa == 0 || bb == 0 ? 0 : ab / Math.sqrt(aa * bb);
    }

    /** each value less the mean of its kind of day (weekend or not), so a weekend alone links nothing */
    static double[] fair(double[] v, boolean[] weekend) {
        double[] s = new double[2]; int[] n = new int[2]; double[] r = new double[v.length];
        for (int i = 0; i < v.length; i++) { int k = weekend[i] ? 1 : 0; s[k] += v[i]; n[k]++; }
        for (int i = 0; i < v.length; i++) { int k = weekend[i] ? 1 : 0; r[i] = v[i] - s[k] / n[k]; }
        return r;
    }

    /** the chance of a rank correlation this strong when the days are dealt at random */
    static double chance(double[] rx, double[] ry, double rho, Random rnd) {
        double[] y = ry.clone(); int hit = 0;
        for (int k = 0; k < SHUFFLES; k++) {
            for (int i = y.length - 1; i > 0; i--) { int j = rnd.nextInt(i + 1); double t = y[i]; y[i] = y[j]; y[j] = t; }
            if (Math.abs(corr(rx, y)) >= Math.abs(rho) - 1e-12) hit++;
        }
        return (hit + 1) / (double) (SHUFFLES + 1);
    }

    /** the links that hold, strongest first. day: consecutive day numbers' rows {figures}, NaN where unknown; weekend per row; next[i]: row i+1 is the day after */
    static ArrayList<Tie> find(double[][] day, boolean[] weekend, boolean[] next) {
        ArrayList<Tie> tried = new ArrayList<Tie>(); ArrayList<Boolean> halves = new ArrayList<Boolean>();
        Random rnd = new Random(11);
        for (int x = 0; x < NAME.length; x++) for (int y = 0; y < NAME.length; y++) for (int lag = 0; lag < 2; lag++) {
            if (silly(x, y) || lag == 1 && y > SLEEP || lag == 0 && x > y && x < WARM) continue;   // the same day once each pair; the night after only for bed and sleep
            if (lag == 0 && y <= SLEEP && x >= WARM) continue;           // last night came before today's weather
            ArrayList<double[]> P = new ArrayList<double[]>(); ArrayList<Boolean> W = new ArrayList<Boolean>();
            for (int i = 0; i + lag < day.length; i++) {
                if (lag == 1 && !next[i]) continue;
                double a = day[i][x], b = day[i + lag][y];
                if (Double.isNaN(a) || Double.isNaN(b)) continue;
                P.add(new double[]{a, b}); W.add(weekend[i]);
            }
            int n = P.size(); if (n < ENOUGH) continue;
            double[] a = new double[n], b = new double[n]; boolean[] w = new boolean[n];
            for (int i = 0; i < n; i++) { a[i] = P.get(i)[0]; b[i] = P.get(i)[1]; w[i] = W.get(i); }
            double[] fa = fair(a, w), fb = fair(b, w), ra = ranks(fa), rb = ranks(fb);
            Tie t = new Tie(); t.x = x; t.y = y; t.night = lag == 1; t.days = n; t.rho = corr(ra, rb); t.p = chance(ra, rb, t.rho, rnd);
            int h = n / 2;
            double r1 = corr(ranks(Arrays.copyOfRange(fa, 0, h)), ranks(Arrays.copyOfRange(fb, 0, h))), r2 = corr(ranks(Arrays.copyOfRange(fa, h, n)), ranks(Arrays.copyOfRange(fb, h, n)));
            tried.add(t); halves.add(r1 * t.rho > 0 && r2 * t.rho > 0);
        }
        ArrayList<Double> ps = new ArrayList<Double>(); for (Tie t : tried) ps.add(t.p); Collections.sort(ps);
        double cut = 0; for (int i = 0; i < ps.size(); i++) if (ps.get(i) <= FALSE * (i + 1) / ps.size()) cut = ps.get(i);
        ArrayList<Tie> out = new ArrayList<Tie>();
        for (int i = 0; i < tried.size(); i++) { Tie t = tried.get(i); if (t.p <= cut && halves.get(i) && Math.abs(t.rho) >= STRONG) out.add(t); }
        Collections.sort(out, new Comparator<Tie>() { public int compare(Tie p, Tie q) { return Double.compare(Math.abs(q.rho), Math.abs(p.rho)); } });
        return out;
    }

    static String say(Tie t) {
        String y = (t.rho > 0 ? MORE : LESS)[t.y];
        return "With " + MORE[t.x] + " comes " + y + (t.night ? " the night after" : "") + " (" + t.days + " days, " + (Math.abs(t.rho) >= 0.6 ? "strong" : "moderate") + ")";
    }

    static boolean asked(String line) {
        return line != null && line.trim().toLowerCase(Locale.ROOT).matches("what (?:moves|goes|is linked|changes) with what[?.!]*|(?:find |show )?(?:my )?(?:links|patterns) in my (?:days|figures|data|habits)[?.!]*");
    }

    // ---------------------------------------------------------------------------------------------- on the phone

    static final class Table { double[][] day; boolean[] weekend, next; int[] key; }

    /** the kept days as rows (off the main thread: files, the calendar, the weather once a day) */
    static Table table(Context c) {
        TreeMap<Integer, double[]> by = new TreeMap<Integer, double[]>();
        for (String x : Prefs.str(c, "bdHist", "").split(";")) {
            String[] f = x.split(":"); if (f.length < 6) continue;
            Calendar k = Calendar.getInstance(); int dk = Integer.parseInt(f[0]);
            k.set(Calendar.YEAR, dk / 1000); k.set(Calendar.DAY_OF_YEAR, dk % 1000); k.set(Calendar.HOUR_OF_DAY, 12);
            double[] v = new double[NAME.length]; Arrays.fill(v, Double.NaN);
            for (int i = 0; i < 5; i++) { double z = Double.parseDouble(f[i + 1]); if (z > 0) v[i] = z; }
            by.put(Days.day(k.getTimeInMillis()), v);
        }
        Table t = new Table(); int n = by.size();
        t.day = new double[n][]; t.weekend = new boolean[n]; t.next = new boolean[n]; t.key = new int[n];
        if (n == 0) return t;
        int first = by.firstKey();
        double[] focus = new double[by.lastKey() - first + 1], music = focus.clone(), meet = focus.clone();
        for (long[] s : FocusTimer.sessions(c)) { int d = Days.day(s[0]) - first; if (d >= 0 && d < focus.length) focus[d] += (s[1] - s[0]) / 60000.0; }
        ArrayList<String[]> P = Plays.all(c); int since = P.isEmpty() ? Integer.MAX_VALUE : Days.day(Long.parseLong(P.get(0)[0]));
        for (String[] p : P) { int d = Days.day(Long.parseLong(p[0])) - first; if (d >= 0 && d < music.length) music[d] += Long.parseLong(p[6]) / 60000.0; }
        TreeMap<Integer, double[]> wx = weather(c);
        int i = 0;
        for (java.util.Map.Entry<Integer, double[]> e : by.entrySet()) {
            int d = e.getKey(); double[] v = e.getValue();
            for (HomeData.Item ev : HomeData.eventsOn(c, Days.start(d))) if (!ev.allDay) meet[d - first]++;
            v[5] = focus[d - first]; v[6] = d >= since ? music[d - first] : Double.NaN; v[7] = meet[d - first];
            double[] w = wx.get(d); if (w != null) { v[WARM] = w[0]; v[RAIN] = w[1]; }
            t.day[i] = v; t.weekend[i] = Usual.weekend(Days.start(d) + 12 * 3600000L); t.next[i] = by.containsKey(d + 1); t.key[i] = d; i++;
        }
        return t;
    }

    /** day: {warmest, mm of rain} at home for the last 60 days, asked at most once a day; empty without a home or a network */
    private static TreeMap<Integer, double[]> weather(Context c) {
        TreeMap<Integer, double[]> m = new TreeMap<Integer, double[]>();
        double[] home = Places.place(c, "home"); if (home == null) return m;
        String today = String.valueOf(Days.day(System.currentTimeMillis())), js = Cache.get(c, "tieWx", today);
        try {
            if (js == null) {
                js = SetWallpaper.get(new java.net.URL(String.format(Locale.US, "https://api.open-meteo.com/v1/forecast?latitude=%.2f&longitude=%.2f&daily=temperature_2m_max,precipitation_sum&past_days=60&forecast_days=1&timezone=auto", home[0], home[1])));
                Cache.put(c, "tieWx", today, js.replace('\n', ' '), 1);
            }
            org.json.JSONObject d = new org.json.JSONObject(js).getJSONObject("daily");
            org.json.JSONArray a = d.getJSONArray("time"), hi = d.getJSONArray("temperature_2m_max"), mm = d.getJSONArray("precipitation_sum");
            java.text.SimpleDateFormat f = new java.text.SimpleDateFormat("yyyy-MM-dd", Locale.US);
            for (int i = 0; i < a.length(); i++) if (!hi.isNull(i) && !mm.isNull(i)) m.put(Days.day(f.parse(a.getString(i)).getTime() + 12 * 3600000L), new double[]{hi.getDouble(i), mm.getDouble(i)});
        } catch (Exception e) { android.util.Log.i("TN-HUD", "ties, weather: " + e); }   // without the weather, then
        return m;
    }

    static String answer(Context c) {
        Table t = table(c);
        if (t.day.length < ENOUGH) return "It takes " + ENOUGH + " days of figures; there are " + t.day.length + " so far.";
        List<Tie> L = find(t.day, t.weekend, t.next);
        if (L.isEmpty()) return "Nothing holds up in the last " + t.day.length + " days. Links that show in only half of them, or that chance would give, are left out.";
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < L.size() && i < 5; i++) b.append(say(L.get(i))).append(".\n");
        return b + "Linked, not proven to cause: about one in ten such finds is still chance. To test one, ask \"does an early walk help me sleep\".";
    }
}
