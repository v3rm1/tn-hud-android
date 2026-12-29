package com.tokyonight.hud.live;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;

import java.util.ArrayList;
import java.util.List;

/**
 * The figure under the last row, where there is room (pref hmFigure): one at a time, only when it has something to say, and it says it in
 * words above the lines. Nothing in it moves. Which one stands there is the one that tells most now (pick):
 *
 *   rain      the chance of rain over the next hours, when it is about to turn: until when it is dry, or when it stops
 *   pace      how often you took up the phone today against the middle half of your days like this one, when today lies outside it
 *   evening   where the rest of the day goes, each place as wide as it is likely (Ahead's plays), while it is open
 *   week      the coming seven days as hills, high where events lie close: which evening is free
 *
 * A tap opens what it is about; swiped to the left it does not come back here for a while (Adapt.unlike). turn, shares, band, hills and
 * free are pure (FigureTest).
 */
final class Figure {
    private Figure() { }
    private static final long M = 60000L, H = 3600000L, D = 86400000L;
    static final float ROOM = 150, HIGH = 104;                       // dp: what it needs under the rows, and how high the lines stand

    // ---------------------------------------------------------------- pure

    /** when the chance of rain crosses a half in the next eight hours: {the time, 1 it begins or 0 it stops}; null: it doesn't. t: the hours, pop: per cent */
    static long[] turn(long[] t, float[] pop, long now) {
        int n = Math.min(t.length, pop.length), at = -1;
        for (int i = 0; i < n; i++) if (t[i] <= now) at = i;
        if (at < 0) return null;
        boolean wet = pop[at] >= 50;
        for (int i = at + 1; i < n && t[i] <= now + 8 * H; i++) if (pop[i] >= 50 != wet) {
            float q = Math.max(0, Math.min(1, (50 - pop[i - 1]) / (pop[i] - pop[i - 1])));       // between the two hours
            return new long[]{t[i - 1] + Math.round(q * (t[i] - t[i - 1])), wet ? 0 : 1};
        }
        return null;
    }

    /** how likely each place is at each quarter of an hour from now on: [place][quarter] */
    static float[][] shares(Ahead.Plays p, List<String> places) {
        int n = p.at.isEmpty() ? 0 : p.at.get(0).length; float[][] r = new float[places.size()][n];
        for (String[] w : p.at) for (int q = 0; q < n; q++) { int i = w[q] == null ? -1 : places.indexOf(w[q]); if (i >= 0) r[i][q] += 1f / p.at.size(); }
        return r;
    }

    /** how many by each half hour of a day: {today, a quarter of the days, the middle, three quarters}[48], today only up to now (-1 after); null below six days of this sort. opens in order */
    static float[][] band(List<Long> opens, long now) {
        java.util.TreeMap<Long, int[]> days = new java.util.TreeMap<Long, int[]>(); long today = Spend.dayStart(now); boolean we = Usual.weekend(now);
        for (long t : opens) {
            if (t < now - 36 * D || t > now) continue;
            long d = Spend.dayStart(t); if (d != today && Usual.weekend(t) != we) continue;
            int[] c = days.get(d); if (c == null) days.put(d, c = new int[48]); c[Math.min(47, (int) ((t - d) / (30 * M)))]++;
        }
        int[] mine = days.remove(today); if (days.size() > 0) days.pollFirstEntry();                       // the first day is seldom whole
        if (mine == null || days.size() < 6) return null;
        float[][] r = new float[4][48]; int[] sum = new int[days.size()]; int own = 0, last = (int) ((now - today) / (30 * M));
        for (int h = 0; h < 48; h++) {
            int k = 0; for (int[] c : days.values()) sum[k++] += c[h];
            int[] s = sum.clone(); java.util.Arrays.sort(s); int n = s.length; own += mine[h];
            r[0][h] = h <= last ? own : -1; r[1][h] = s[(n - 1) / 4]; r[2][h] = s[n / 2]; r[3][h] = s[n - 1 - (n - 1) / 4];
        }
        return r;
    }

    /** how high the hill of a day stands at each quarter of an hour from seven to midnight, 0..1 of the highest: a bell on each stretch of its events. events: {start, end} */
    static float[][] hills(List<List<long[]>> days, long[] starts) {
        float[][] r = new float[days.size()][68]; float most = 0.001f;
        for (int d = 0; d < r.length; d++) for (int q = 0; q < 68; q++) {
            double t = starts[d] + 7 * H + (q + 0.5) * 15 * M;
            for (long[] e : days.get(d)) { double off = t < e[0] ? e[0] - t : t > e[1] ? t - e[1] : 0; r[d][q] += Math.exp(-off * off / (2.0 * (25 * M) * (25 * M))); }
            most = Math.max(most, r[d][q]);
        }
        for (float[] x : r) for (int q = 0; q < 68; q++) x[q] /= most;
        return r;
    }
    /** the first of the days whose evening (six to eleven) has least in it */
    static int free(List<List<long[]>> days, long[] starts) {
        int b = 0; long least = Long.MAX_VALUE;
        for (int d = 0; d < days.size(); d++) { long s = 0; for (long[] e : days.get(d)) s += Math.max(0, Math.min(e[1], starts[d] + 23 * H) - Math.max(e[0], starts[d] + 18 * H)); if (s < least) { least = s; b = d; } }
        return b;
    }

    // ---------------------------------------------------------------- on the phone

    static final class F { String key, says; int col; long at; float[][] v; List<String> names; long[] t; float[] pop; int best; long turn; Runnable open; }

    private static volatile List<Long> opens = new ArrayList<Long>(); private static volatile List<List<long[]>> week; private static volatile long[] starts; private static volatile long weekAt; private static F now; private static long pickedAt;
    static boolean on(Context c) { return Prefs.of(c).getBoolean("hmFigure", true); }
    /** from Forecast.refresh: when apps were opened, in order */
    static void opened(List<Long> L) { opens = L; }

    /** the one to show, or null. It stays for half an hour, so that it doesn't change while you look */
    static F now(final MetroStart ms) {
        final Context c = ms.l; long t = System.currentTimeMillis();
        if (!on(c)) return now = null;
        if (now != null && t - pickedAt < 30 * M && !Adapt.unliked(c, "figure " + now.key)) return now;
        if (now == null && t - pickedAt < M) return null;
        pickedAt = t; now = null;
        F f = rain(ms, t); if (ok(c, f)) return now = f;
        f = pace(ms, t); if (ok(c, f)) return now = f;
        f = evening(ms, t); if (ok(c, f)) return now = f;
        f = week(ms, t); return now = ok(c, f) ? f : null;
    }
    private static boolean ok(Context c, F f) { return f != null && !Adapt.unliked(c, "figure " + f.key); }
    static void again() { pickedAt = 0; now = null; }

    private static F rain(final MetroStart ms, long t) {
        HudRenderer.Data d = HudBus.data; if (d == null || d.hrT == null || d.hrPop == null) return null;
        long[] w = turn(d.hrT, d.hrPop, t); if (w == null) return null;
        F f = new F(); f.key = "rain"; f.t = d.hrT; f.pop = d.hrPop; f.turn = w[0]; f.at = t; f.col = HomeData.BLUE;
        String q = Day.hm((w[0] + 15 * M / 2) / (15 * M) * (15 * M)); f.says = w[1] == 1 ? "dry until about " + q : "rain until about " + q;
        f.open = new Runnable() { public void run() { ms.setHomeView(HomeViews.WORLD); } };
        return f;
    }
    private static F pace(final MetroStart ms, long t) {
        if (Usual.minute(t) < 11 * 60) return null;
        float[][] b = band(opens, t); if (b == null) return null;
        int h = Math.min(47, Usual.minute(t) / 30); float mine = b[0][h]; if (mine >= b[1][h] && mine <= b[3][h] || b[2][h] < 6) return null;
        F f = new F(); f.key = "pace"; f.v = b; f.at = t; f.col = mine > b[3][h] ? HomeData.ORANGE : HudFrame.TEAL;
        f.says = Math.round(mine) + " apps opened, usually " + Math.round(b[2][h]) + " by now";
        f.open = new Runnable() { public void run() { Actions.run(ms.l, "phases"); } };
        return f;
    }
    private static F evening(final MetroStart ms, long t) {
        Ahead.Plays p = Forecast.plays(); int m = Usual.minute(t); if (p == null || m < 10 * 60 || m > 21 * 60 || !Ghosts.on(ms.l)) return null;
        long eight = Math.max(t + H, HomeData.dayStart() + 20 * H); ArrayList<Object[]> w = p.where(eight); if (w.isEmpty() || (Double) w.get(0)[1] >= 0.85) return null;      // as good as sure: the rows say it
        F f = new F(); f.key = "evening"; f.at = p.now; f.names = new ArrayList<String>(); for (Object[] x : w) if ((Double) x[1] >= 0.08 && f.names.size() < 3) f.names.add((String) x[0]);
        if (Forecast.here() != null && !f.names.contains(Forecast.here())) f.names.add(0, Forecast.here());
        f.v = shares(p, f.names); f.says = "at " + Day.hm(eight) + " " + w.get(0)[0] + " " + Math.round((Double) w.get(0)[1] * 100) + " %" + (w.size() > 1 ? ", " + w.get(1)[0] + " " + Math.round((Double) w.get(1)[1] * 100) + " %" : "");
        f.open = new Runnable() { public void run() { ms.l.startActivity(AskAct.open(ms.l, "text", "how does my day go")); } };
        return f;
    }
    private static F week(final MetroStart ms, long t) {
        final Context c = ms.l.getApplicationContext();
        if (t - weekAt > H) {
            weekAt = t;
            Bg.run(new Runnable() { public void run() {
                List<List<long[]>> W = new ArrayList<List<long[]>>(); long[] s = new long[7];
                for (int i = 0; i < 7; i++) { s[i] = HomeData.dayAt(i + 1); ArrayList<long[]> L = new ArrayList<long[]>(); for (HomeData.Item e : HomeData.eventsOn(c, s[i])) if (!e.allDay && e.end > e.at) L.add(new long[]{e.at, e.end}); W.add(L); }
                starts = s; week = W;
            } });
        }
        List<List<long[]>> W = week; long[] s = starts; if (W == null || s == null) return null;
        int n = 0; for (List<long[]> d : W) n += d.size(); if (n < 3) return null;
        F f = new F(); f.key = "week"; f.v = hills(W, s); f.t = s; f.best = free(W, s); f.at = t; f.col = HomeData.VIOLET;
        f.says = "freest evening: " + new java.text.SimpleDateFormat("EEEE", java.util.Locale.UK).format(new java.util.Date(s[f.best] + 12 * H));
        f.open = new Runnable() { public void run() { Actions.run(ms.l, "weekahead"); } };
        return f;
    }

    // ---------------------------------------------------------------- drawn

    /** from l to r, its words at y; returns what a finger can touch */
    static RectF draw(Canvas c, Paint p, android.text.TextPaint tp, F f, float l, float r, float y, float dp, float sd) {
        RectF box = new RectF(l, y - 8 * dp, r, y + (30 + HIGH + 26) * dp); float top = y + 34 * dp, foot = top + (HIGH - 18) * dp, w = r - l;
        tp.setTypeface(MetroShade.regular); tp.setTextAlign(Paint.Align.LEFT); tp.setTextSize(13 * sd); tp.setColor(Metro.SUB); c.drawText(Metro.shrink(tp, f.says, w), l, y + 13 * dp, tp);
        p.setShader(null); p.setPathEffect(null); p.setStyle(Paint.Style.STROKE); p.setStrokeJoin(Paint.Join.ROUND);
        if (f.key.equals("rain")) {
            long a = f.at, b = a + 9 * H; Path q = new Path(); boolean on = false; float half = foot - 0.5f * (foot - top);
            p.setStrokeWidth(Math.max(1, 0.7f * dp)); p.setColor(Metro.LINE); c.drawLine(l, foot, r, foot, p);
            for (int x = 0; x <= 90; x++) { long t = a + (b - a) * x / 90; float v = foot - at(f.t, f.pop, t) / 100 * (foot - top), X = l + w * x / 90; if (on) q.lineTo(X, v); else q.moveTo(X, v); on = true; }
            p.setStrokeWidth(1.8f * dp); p.setColor(f.col); c.drawPath(q, p);
            for (int x = 1; x < 90; x++) { long t = a + (b - a) * x / 90; float k = at(f.t, f.pop, t); if (k < 50) continue; float X = l + w * x / 90; p.setStrokeWidth(Math.max(1, 0.8f * dp)); p.setColor(HomeTimeline.withA(f.col, 0x60)); c.drawLine(X, foot - k / 100 * (foot - top) + 3 * dp, X, foot, p); }        // where it is likely, strokes as rain falls
            float X = l + w * (f.turn - a) / (float) (b - a); p.setStrokeWidth(1.4f * dp); p.setColor(Metro.TEXT); c.drawLine(X, half - 7 * dp, X, half + 7 * dp, p);
            hours(c, tp, a, b, l, w, foot, dp, sd);
        } else if (f.key.equals("pace")) {
            float most = 1; for (int h = 0; h < 48; h++) most = Math.max(most, Math.max(f.v[3][h], f.v[0][h])); int from = 12;
            for (int k = 1; k <= 3; k++) { p.setStrokeWidth((k == 2 ? 1 : 0.7f) * dp); p.setColor(k == 2 ? Metro.DIM : Metro.LINE); c.drawPath(line(f.v[k], from, 48, l, w, foot, top, most), p); }
            int last = from; while (last < 48 && f.v[0][last] >= 0) last++;
            p.setStrokeWidth(2 * dp); p.setColor(f.col); c.drawPath(line(f.v[0], from, last, l, w, foot, top, most), p);
            float X = l + w * (last - 1 - from) / 35f, v = foot - f.v[0][last - 1] / most * (foot - top); c.drawCircle(X, v, 3 * dp, p);
            tick(c, tp, "6", l, foot, Paint.Align.LEFT, dp, sd); tick(c, tp, "12", l + w * 12 / 35, foot, Paint.Align.CENTER, dp, sd); tick(c, tp, "18", l + w * 24 / 35, foot, Paint.Align.CENTER, dp, sd); tick(c, tp, "24", r, foot, Paint.Align.RIGHT, dp, sd);
        } else if (f.key.equals("evening")) {
            int n = f.v[0].length, k = f.v.length; float lane = (foot - top) / k; long b = f.at + n * 15 * M; float left = l;
            tp.setTextSize(12 * sd); for (String s : f.names) left = Math.max(left, l + tp.measureText(s) + 12 * dp);
            for (int i = 0; i < k; i++) {
                float mid = top + (i + 0.5f) * lane, half = lane * 0.42f; int col = Look.kind(f.names.get(i), 20 * 60, -1, -1); Path up = new Path(), down = new Path();
                tp.setColor(Metro.DIM); c.drawText(f.names.get(i), l, Metro.mid(tp, mid), tp);
                for (int s = -2; s <= 2; s++) { Path q = new Path(); for (int x = 0; x < n; x++) { float X = left + (r - left) * x / (n - 1f), v = mid + s / 2f * half * f.v[i][x]; if (x == 0) q.moveTo(X, v); else q.lineTo(X, v); } p.setStrokeWidth((Math.abs(s) == 2 ? 1.4f : 0.7f) * dp); p.setColor(HomeTimeline.withA(col, Math.abs(s) == 2 ? 0xE0 : 0x70)); c.drawPath(q, p); }
            }
            hours(c, tp, f.at, b, left, r - left, foot, dp, sd);
        } else {
            float left = l + 38 * dp, lane = (foot - top) / 7; java.text.SimpleDateFormat e = new java.text.SimpleDateFormat("EEE", java.util.Locale.UK);
            for (int d = 0; d < 7; d++) {
                float base = top + (d + 1) * lane; Path q = new Path(); for (int x = 0; x < 68; x++) { float X = left + (r - left) * x / 67f, v = base - f.v[d][x] * lane * 0.92f; if (x == 0) q.moveTo(X, v); else q.lineTo(X, v); }
                boolean best = d == f.best; p.setStrokeWidth((best ? 1.8f : 1.1f) * dp); p.setColor(best ? Metro.TEXT : HomeTimeline.withA(f.col, 0xB0)); c.drawPath(q, p);
                if (d % 2 == 0 || best) { if (best || Math.abs(d - f.best) > 1) { tp.setTextSize(11 * sd); tp.setTextAlign(Paint.Align.LEFT); tp.setColor(best ? Metro.TEXT : Metro.DIM); c.drawText(e.format(new java.util.Date(f.t[d] + 12 * H)), l, base, tp); } }
            }
            tick(c, tp, "7", left, foot, Paint.Align.LEFT, dp, sd); tick(c, tp, "12", left + (r - left) * 5 / 17, foot, Paint.Align.CENTER, dp, sd); tick(c, tp, "18", left + (r - left) * 11 / 17, foot, Paint.Align.CENTER, dp, sd); tick(c, tp, "24", r, foot, Paint.Align.RIGHT, dp, sd);
        }
        p.setStyle(Paint.Style.FILL);
        return box;
    }
    private static Path line(float[] v, int a, int b, float l, float w, float foot, float top, float most) { Path q = new Path(); for (int h = a; h < b; h++) { float x = l + w * (h - a) / (47f - a), y = foot - v[h] / most * (foot - top); if (h == a) q.moveTo(x, y); else q.lineTo(x, y); } return q; }
    /** between two hours, smoothly */
    static float at(long[] t, float[] v, long x) { int n = Math.min(t.length, v.length); for (int i = 0; i + 1 < n; i++) if (t[i] <= x && x < t[i + 1]) { float q = (x - t[i]) / (float) (t[i + 1] - t[i]); q = q * q * (3 - 2 * q); return v[i] + (v[i + 1] - v[i]) * q; } return n == 0 ? 0 : x < t[0] ? v[0] : v[n - 1]; }
    private static void tick(Canvas c, android.text.TextPaint tp, String s, float x, float foot, Paint.Align al, float dp, float sd) { tp.setTextSize(11 * sd); tp.setColor(Metro.DIM); tp.setTextAlign(al); c.drawText(s, x, foot + 16 * dp, tp); tp.setTextAlign(Paint.Align.LEFT); }
    private static void hours(Canvas c, android.text.TextPaint tp, long a, long b, float l, float w, float foot, float dp, float sd) {
        long step = (b - a) > 7 * H ? 3 * H : H * ((b - a) > 3 * H ? 2 : 1), day = Spend.dayStart(a);
        for (long t = day; t < b; t += step) { if (t < a + 12 * M || t > b - 12 * M) continue; tick(c, tp, String.valueOf(Usual.minute(t) / 60), l + w * (t - a) / (float) (b - a), foot, Paint.Align.CENTER, dp, sd); }
    }
}
