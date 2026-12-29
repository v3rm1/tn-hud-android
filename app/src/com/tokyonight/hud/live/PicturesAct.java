package com.tokyonight.hud.live;

import android.app.Activity;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.os.Bundle;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;

/**
 * Three pictures of your days, in lines only. The week as a weave (search "weave"): a thread for each day, running through the hours; where two
 * days were at the same place at the same hour they lie together, elsewhere they part. Growth rings (search "rings"): every day of the last
 * year a ring round the ones before, wide for a full day, narrow for a quiet one. The river (search "river"): how the time at each place
 * widened and narrowed over the last weeks. Works has four more: the delta of your walks, the orbit of your sleep, a figure for each focus
 * session, and the contact sheet of a day's photos. lanes, widths and river are pure (PicturesTest).
 */
public class PicturesAct extends Activity {
    static final int WEAVE = 0, RINGS = 1, RIVER = 2, DELTA = 3, ORBIT = 4, FIGURES = 5, CONTACT = 6, SUNDIAL = 7, SCORE = 8;
    private static final long M = 60000L, H = 3600000L, D = 86400000L;

    // ---------------------------------------------------------------- pure

    /** the place at each half hour of a day, an index into places, -1 where nothing is known */
    static int[] lanes(List<Ahead.Stay> L, List<String> places, long day) {
        int[] r = new int[48]; java.util.Arrays.fill(r, -1);
        for (Ahead.Stay s : L) for (int i = 0; i < 48; i++) { long t = day + i * 30 * M + 15 * M; if (s.at <= t && t < s.end) r[i] = places.indexOf(s.place); }
        return r;
    }
    /** the places by the time spent there, the most first */
    static ArrayList<String> places(List<Ahead.Stay> L, long from, long to, int most) {
        final HashMap<String, Long> n = new HashMap<String, Long>();
        for (Ahead.Stay s : L) { long d = Math.min(s.end, to) - Math.max(s.at, from); if (d > 0) { Long v = n.get(s.place); n.put(s.place, (v == null ? 0 : v) + d); } }
        ArrayList<String> K = new ArrayList<String>(n.keySet());
        java.util.Collections.sort(K, new java.util.Comparator<String>() { public int compare(String a, String b) { int c = Long.compare(n.get(b), n.get(a)); return c != 0 ? c : a.compareTo(b); } });
        return new ArrayList<String>(K.subList(0, Math.min(most, K.size())));
    }
    /** how wide each ring is, all together one: by the root of how full a day was; a day nothing is known of is thin */
    static float[] widths(float[] full) {
        float[] w = new float[full.length]; float most = 0.001f, all = 0;
        for (float f : full) if (!Float.isNaN(f)) most = Math.max(most, f);
        for (int i = 0; i < w.length; i++) { w[i] = 0.25f + (Float.isNaN(full[i]) ? 0 : (float) Math.sqrt(full[i] / most)); all += w[i]; }
        for (int i = 0; i < w.length; i++) w[i] /= all;
        return w;
    }
    /** the shares of the places in each of n weeks before now, smoothed: [week][place], oldest first; a week nothing is known of is null */
    static float[][] river(List<Ahead.Stay> L, List<String> places, long now, int n) {
        float[][] r = new float[n][];
        for (int k = 0; k < n; k++) {
            long a = now - (n - k) * 7 * D, b = a + 7 * D; float[] v = new float[places.size()]; float all = 0;
            for (Ahead.Stay s : L) { long d = Math.min(s.end, b) - Math.max(s.at, a); int i = places.indexOf(s.place); if (d > 0 && i >= 0) { v[i] += d; all += d; } }
            if (all < 24 * H) continue;
            for (int i = 0; i < v.length; i++) v[i] /= all;
            r[k] = v;
        }
        return r;
    }

    // ---------------------------------------------------------------- the pages

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        final V v = new V(this, getIntent().getIntExtra("which", WEAVE)); PageView.host(this, v);
        final android.os.Handler h = new android.os.Handler(android.os.Looper.getMainLooper());
        Bg.run(new Runnable() { public void run() {
            if (v.which >= DELTA) { v.load(); return; }
            if (Forecast.model == null) Forecast.build(PicturesAct.this);
            final float[] f = v.which == RINGS ? year(PicturesAct.this) : null;
            h.post(new Runnable() { public void run() { v.read = true; v.full = f; v.invalidate(); } });
        } });
    }
    /** how full each day of the last year was: events, and apps opened as far back as they are kept */
    private static float[] year(Context c) {
        float[] r = new float[365]; long now = System.currentTimeMillis(); int first = Days.day(now) - 364; java.util.Arrays.fill(r, Float.NaN);
        for (Trace.Bit b : Trace.read(c, Trace.EVENT | Trace.WALK | Trace.CALL, now - 364 * D, now)) { int i = Days.day(b.at) - first; if (i >= 0 && i < 365) r[i] = (Float.isNaN(r[i]) ? 0 : r[i]) + 1; }
        Forecast.Model m = Forecast.model;
        if (m != null) for (Forecast.Open o : m.opens) { int i = Days.day(o.at) - first; if (i >= 0 && i < 365) r[i] = (Float.isNaN(r[i]) ? 0 : r[i]) + 0.05f; }
        return r;
    }

    static final class V extends PageView {
        final int which; boolean read; float[] full; private int back;
        V(Context c, int which) { super(c); this.which = which; }

        @Override float draw(Canvas c, float w) {
            float m = 16 * dp, y = header(c, which == WEAVE ? "THE WEEK" : which == RINGS ? "GROWTH RINGS" : which == DELTA ? "THE DELTA" : which == ORBIT ? "THE ORBIT" : which == FIGURES ? "FOCUS FIGURES" : which == CONTACT ? "CONTACT SHEET" : which == SUNDIAL ? "THE TRUE SUN" : which == SCORE ? "THE MONTH" : "THE RIVER") + 22 * dp; Forecast.Model f = Forecast.model;
            if (!read) return wrap(c, "Looking\u2026", m, y, w - 2 * m, 15, Metro.SUB, false);
            if (which == RINGS) return rings(c, w, m, y);
            if (which == DELTA) return delta(c, w, m, y);
            if (which == ORBIT) return orbit(c, w, m, y);
            if (which == FIGURES) return figures(c, w, m, y);
            if (which == CONTACT) return contact(c, w, m, y);
            if (which == SUNDIAL) return sundial(c, w, m, y);
            if (which == SCORE) return score(c, w, m, y);
            if (f == null || f.stays.size() < 6) return wrap(c, "Too little is known yet: this needs a few days of places visited.", m, y, w - 2 * m, 15, Metro.SUB, false);
            return which == WEAVE ? weave(c, w, m, y, f.stays) : river(c, w, m, y, f.stays);
        }
        // ---- the later ones: what they need is read off the main thread
        private ArrayList<float[]> ways = new ArrayList<float[]>(), nights = new ArrayList<float[]>(); private ArrayList<long[]> focus = new ArrayList<long[]>(); private ArrayList<float[]> drawn = new ArrayList<float[]>(); private ArrayList<Trace.Bit> photos = new ArrayList<Trace.Bit>(); private ArrayList<android.graphics.Bitmap> small = new ArrayList<android.graphics.Bitmap>(); private int walks, asked; private Ties.Table table; private ArrayList<Ties.Tie> ties;
        /** on a worker thread */
        void load() {
            final Context c = getContext(); final long now = System.currentTimeMillis(); final int mine = ++asked;
            final ArrayList<float[]> W = new ArrayList<float[]>(), N = new ArrayList<float[]>(), F = new ArrayList<float[]>(); final ArrayList<long[]> S = new ArrayList<long[]>(); final ArrayList<Trace.Bit> P = new ArrayList<Trace.Bit>(); final ArrayList<android.graphics.Bitmap> T = new ArrayList<android.graphics.Bitmap>(); int n = 0;
            if (which == DELTA) { ArrayList<ArrayList<double[]>> L = new ArrayList<ArrayList<double[]>>(); for (Tracker.Track t : Tracker.tracks(c)) if (now - t.start < 366 * D && !"RIDE".equals(t.kind)) L.add(t.pts); n = L.size(); W.addAll(Works.delta(L, 30)); java.util.Collections.sort(W, new java.util.Comparator<float[]>() { public int compare(float[] a, float[] b) { return Float.compare(a[4], b[4]); } }); }
            if (which == ORBIT) for (String x : Prefs.str(c, "bdHist", "").split(";")) { String[] f = x.split(":"); if (f.length < 3) continue; float bed = Float.parseFloat(f[1]), len = Float.parseFloat(f[2]); if (bed >= 18 * 60 && len > 120 && len < 960) N.add(new float[]{bed, bed + len - 1440}); }
            if (which == FIGURES) { ArrayList<long[]> L = FocusTimer.sessions(c); for (int i = L.size() - 1; i >= 0 && S.size() < 40; i--) { long[] s = L.get(i); S.add(s); F.add(Works.figure(s[0], (int) ((s[1] - s[0]) / M), (int) s[3])); } }
            if (which == CONTACT) { long a = HomeData.dayAt(-back); ArrayList<Trace.Bit> L = Trace.read(c, Trace.PHOTO, a, HomeData.dayAt(1 - back)); for (int i = 0; i < L.size() && i < 36; i++) { P.add(L.get(i)); T.add(Chronicle.thumb(c, L.get(i).id, Math.round(110 * dp))); } }
            Ties.Table tb = null; ArrayList<Ties.Tie> ti = null; if (which == SCORE) { tb = Ties.table(c); ti = Ties.find(tb.day, tb.weekend, tb.next); } final Ties.Table T0 = tb; final ArrayList<Ties.Tie> T1 = ti;
            final int k = n;
            post(new Runnable() { public void run() { if (mine != asked) return; ways = W; nights = N; focus = S; drawn = F; photos = P; small = T; walks = k; table = T0; ties = T1; read = true; invalidate(); } });
        }

        private float delta(Canvas c, float w, float m, float y) {
            if (ways.isEmpty()) return wrap(c, "No walk is kept yet. Paths are recorded by themselves: Settings, Places, Paths.", m, y, w - 2 * m, 15, Metro.SUB, false);
            y = wrap(c, walks + (walks == 1 ? " walk" : " walks") + " of the last year as one river system. The more often you went a way, the wider it is.", m, y, w - 2 * m, 13, Metro.SUB, false) + 18 * dp;
            float half = (w - 2 * m) / 2, cx = w / 2, cy = y + half * 1.25f, r = Works.reach(ways), s = half / r, most = ways.get(ways.size() - 1)[4];
            c.save(); c.clipRect(m, y, w - m, y + half * 2.5f); q.setStyle(Paint.Style.STROKE); q.setStrokeCap(Paint.Cap.ROUND);
            for (float[] e : ways) { float k = (float) (Math.log(e[4]) / Math.log(Math.max(2, most))); q.setStrokeWidth((0.8f + 4.2f * k) * dp); q.setColor(HomeTimeline.withA(SkyTint.blend(Look.SLEEP, Metro.blend(HomeData.CYAN, 0xFFFFFFFF, 0.25f), k), 0x90 + Math.round(0x6F * k))); c.drawLine(cx + e[0] * s, cy + e[1] * s, cx + e[2] * s, cy + e[3] * s, q); }
            q.setStrokeCap(Paint.Cap.BUTT); c.restore();
            return wrap(c, String.format(java.util.Locale.UK, "%.1f km across. The most walked stretch: %d times.", 2 * r / 1000, Math.round(most)), m, y + half * 2.5f + 28 * dp, w - 2 * m, 14, Metro.TEXT, false);
        }

        private float orbit(Canvas c, float w, float m, float y) {
            int n = nights.size(); if (n < 5) return wrap(c, "This needs five nights with the time you were in bed.", m, y, w - 2 * m, 15, Metro.SUB, false);
            float[] mid = Works.middle(nights); y = wrap(c, "Each night by when you went to bed and got up, joined in order, the last ones bright. A steady rhythm circles tightly.", m, y, w - 2 * m, 13, Metro.SUB, false) + 20 * dp;
            float side = w - 2 * m - 44 * dp, x0 = m + 44 * dp, far = 60; for (float[] a : nights) far = Math.max(far, Math.max(Math.abs(a[0] - mid[0]), Math.abs(a[1] - mid[1]))); far = Math.min(240, far * 1.1f); float s = side / 2 / far, cx = x0 + side / 2, cy = y + side / 2;
            q.setStyle(Paint.Style.STROKE); q.setStrokeWidth(Math.max(1, 0.7f * dp)); q.setColor(Metro.LINE); c.drawLine(x0, cy, x0 + side, cy, q); c.drawLine(cx, y, cx, y + side, q);
            for (int i = 0; i + 1 < n; i++) {                                                  // through every night, round the corners (Catmull and Rom)
                float[] a = nights.get(Math.max(0, i - 1)), b = nights.get(i), d = nights.get(i + 1), e = nights.get(Math.min(n - 1, i + 2)); Path p = new Path(); p.moveTo(cx + (b[0] - mid[0]) * s, cy + (b[1] - mid[1]) * s);
                p.cubicTo(cx + (b[0] + (d[0] - a[0]) / 6 - mid[0]) * s, cy + (b[1] + (d[1] - a[1]) / 6 - mid[1]) * s, cx + (d[0] - (e[0] - b[0]) / 6 - mid[0]) * s, cy + (d[1] - (e[1] - b[1]) / 6 - mid[1]) * s, cx + (d[0] - mid[0]) * s, cy + (d[1] - mid[1]) * s);
                float u = (i + 1) / (float) (n - 1); q.setStyle(Paint.Style.STROKE); q.setStrokeWidth((0.8f + 1.2f * u) * dp); q.setColor(HomeTimeline.withA(SkyTint.blend(Look.SLEEP, HomeData.VIOLET, u), 0x30 + Math.round(0xCF * u * u))); c.drawPath(p, q);
            }
            float[] z = nights.get(n - 1); q.setStrokeWidth(1.6f * dp); q.setColor(Metro.TEXT); c.drawCircle(cx + (z[0] - mid[0]) * s, cy + (z[1] - mid[1]) * s, 4 * dp, q);
            text(c, Trace.clock((mid[1] + 1440) % 1440), m, cy + 4 * dp, 12, Metro.DIM, Paint.Align.LEFT, false); text(c, "up", m, cy - 12 * dp, 12, Metro.DIM, Paint.Align.LEFT, false); text(c, "to bed " + Trace.clock(mid[0]), cx, y + side + 18 * dp, 12, Metro.DIM, Paint.Align.CENTER, false);
            return wrap(c, "In the middle: to bed at " + Trace.clock(mid[0]) + ", up at " + Trace.clock((mid[1] + 1440) % 1440) + ". Your nights lie " + Math.round(mid[2]) + " min from it on average.", m, y + side + 50 * dp, w - 2 * m, 14, Metro.TEXT, false);
        }

        private float figures(Canvas c, float w, float m, float y) {
            if (focus.isEmpty()) return wrap(c, "Each focus session leaves a figure here. Start one with \u201cfocus 25\u201d.", m, y, w - 2 * m, 15, Metro.SUB, false);
            y = wrap(c, "What two pendulums draw while you focus: the longer, the finer; broken where you unlocked the phone.", m, y, w - 2 * m, 13, Metro.SUB, false) + 16 * dp;
            int cols = 2; float cell = (w - 2 * m) / cols; java.text.SimpleDateFormat f = new java.text.SimpleDateFormat("d MMM", java.util.Locale.UK); int[] col = {HomeData.CYAN, HomeData.VIOLET, HomeData.BLUE, HudFrame.TEAL, HomeData.ORANGE};
            for (int i = 0; i < focus.size(); i++) {
                float cx = m + (i % cols + 0.5f) * cell, cy = y + (i / cols) * (cell + 34 * dp) + cell / 2, s = cell * 0.9f; float[] o = drawn.get(i); Path p = new Path(); boolean on = false;
                for (int k = 0; k + 1 < o.length; k += 2) { if (Float.isNaN(o[k])) { on = false; continue; } if (on) p.lineTo(cx + o[k] * s, cy + o[k + 1] * s); else p.moveTo(cx + o[k] * s, cy + o[k + 1] * s); on = true; }
                q.setStyle(Paint.Style.STROKE); q.setStrokeWidth(Math.max(1, 0.7f * dp)); q.setColor(HomeTimeline.withA(col[(int) (focus.get(i)[0] / 60000 % col.length)], 0xC0)); c.drawPath(p, q);
                text(c, f.format(new java.util.Date(focus.get(i)[0])) + ", " + (focus.get(i)[1] - focus.get(i)[0]) / M + " min", cx, cy + cell / 2 + 14 * dp, 12, Metro.SUB, Paint.Align.CENTER, false);
            }
            return y + ((focus.size() + cols - 1) / cols) * (cell + 34 * dp);
        }

        /** the last thirty days as a score: a line for each figure, and a bracket where two move together (Ties) */
        private float score(Canvas c, float w, float m, float y) {
            int n = table == null ? 0 : table.day.length; if (n < 7) return wrap(c, "This needs a week of days; there are " + n + " so far.", m, y, w - 2 * m, 15, Metro.SUB, false);
            int a = Math.max(0, n - 30); int[] all = {1, 2, 5, 7, 3, 6, 4}, col = {HomeData.VIOLET, HomeData.GREEN, HomeData.CYAN, HomeData.BLUE, HomeData.ORANGE, HomeData.RED, HomeData.YELLOW}; ArrayList<Integer> L = new ArrayList<Integer>();
            for (int k = 0; k < all.length; k++) { int have = 0; for (int i = a; i < n; i++) if (!Double.isNaN(table.day[i][all[k]]) && table.day[i][all[k]] > 0) have++; if (have >= 5) L.add(k); }
            y = wrap(c, "Your last " + (n - a) + " days, a line for each figure. A bracket joins two that move together.", m, y, w - 2 * m, 13, Metro.SUB, false) + 22 * dp; float left = m + 86 * dp, right = w - m - 40 * dp, lane = 58 * dp, top = y; HashMap<Integer, Integer> at = new HashMap<Integer, Integer>();
            q.setStyle(Paint.Style.STROKE); q.setStrokeWidth(Math.max(1, 0.6f * dp)); q.setColor(Metro.RULE); for (int i = a; i < n; i++) if (table.weekend[i] && (i == a || !table.weekend[i - 1])) { float x = left + (right - left) * (i - a) / (n - a - 1f); c.drawLine(x, top, x, top + L.size() * lane, q); }       // a bar line at each weekend
            for (int j = 0; j < L.size(); j++) {
                int k = L.get(j), f = all[k]; at.put(f, j); double lo = 1e18, hi = -1e18; for (int i = a; i < n; i++) { double v = table.day[i][f]; if (!Double.isNaN(v)) { lo = Math.min(lo, v); hi = Math.max(hi, v); } } Path p = new Path(); boolean on = false; float base = top + (j + 1) * lane - 14 * dp;
                for (int i = a; i < n; i++) { double v = table.day[i][f]; if (Double.isNaN(v)) { on = false; continue; } float x = left + (right - left) * (i - a) / (n - a - 1f), z = base - (hi > lo ? (float) ((v - lo) / (hi - lo)) : 0.5f) * (lane - 24 * dp); if (on) p.lineTo(x, z); else p.moveTo(x, z); on = true; }
                q.setStyle(Paint.Style.STROKE); q.setStrokeWidth(1.6f * dp); q.setStrokeJoin(Paint.Join.ROUND); q.setColor(col[k]); c.drawPath(p, q); text(c, Ties.NAME[f], m, base - 8 * dp, 13, Metro.SUB, Paint.Align.LEFT, false);
            }
            y = top + L.size() * lane + 22 * dp; int d = 0; StringBuilder s = new StringBuilder();
            if (ties != null) for (Ties.Tie t : ties) { if (!at.containsKey(t.x) || !at.containsKey(t.y) || d >= 4) continue; float x = right + (8 + 8 * d) * dp, y0 = top + (at.get(t.x) + 0.55f) * lane, y1 = top + (at.get(t.y) + 0.55f) * lane; Path p = new Path(); p.moveTo(x - 4 * dp, y0); p.lineTo(x, y0); p.lineTo(x, y1); p.lineTo(x - 4 * dp, y1); q.setStyle(Paint.Style.STROKE); q.setStrokeWidth((Math.abs(t.rho) >= 0.6 ? 2.2f : 1.3f) * dp); q.setColor(Metro.TEXT); c.drawPath(p, q); s.append(s.length() == 0 ? "" : "\n").append(Ties.say(t)).append('.'); d++; }
            if (d == 0) return wrap(c, n < Ties.ENOUGH ? "Links show from " + Ties.ENOUGH + " days on." : "No two of them move together more than chance would have it.", m, y, w - 2 * m, 14, Metro.TEXT, false);
            for (String l : s.toString().split("\n")) y = wrap(c, l, m, y, w - 2 * m, 14, Metro.TEXT, false) + 6 * dp;
            return wrap(c, "Linked, not proven to cause.", m, y + 4 * dp, w - 2 * m, 13, Metro.DIM, false);
        }

        /** the figure of eight the sun draws over a year at noon by the clock */
        private float sundial(Canvas c, float w, float m, float y) {
            long now = System.currentTimeMillis(); double e = Astro.eotMin(now); HudRenderer.Data d = HudBus.data; int off = (int) Math.round(e);
            y = wrap(c, "A sundial and a clock agree on four days a year. This is where the sun stands at noon by the clock, through the year: up in summer, to the right when it is ahead.", m, y, w - 2 * m, 13, Metro.SUB, false) + 26 * dp;
            float high = 420 * dp, cx = w / 2, cy = y + high / 2, sx = (w - 2 * m) / 2 / 19, sy = high / 2 / 25; q.setStyle(Paint.Style.STROKE); q.setStrokeWidth(Math.max(1, 0.7f * dp)); q.setColor(Metro.LINE); c.drawLine(m, cy, w - m, cy, q); c.drawLine(cx, y, cx, y + high, q);
            java.util.Calendar k = java.util.Calendar.getInstance(); int year = k.get(java.util.Calendar.YEAR); float px = 0, py = 0; String[] mon = new java.text.DateFormatSymbols(java.util.Locale.UK).getShortMonths();
            for (int i = 0; i <= 365; i++) {
                k.clear(); k.set(year, 0, 1, 12, 0); k.add(java.util.Calendar.DAY_OF_YEAR, i); long t = k.getTimeInMillis(); float x = cx + (float) Astro.eotMin(t) * sx, v = cy - (float) Astro.sun(Astro.jd(t))[1] * sy;
                if (i > 0) { q.setStyle(Paint.Style.STROKE); q.setStrokeWidth(1.8f * dp); q.setColor(SkyTint.blend(HomeData.BLUE, HomeData.ORANGE, (float) ((Astro.sun(Astro.jd(t))[1] + 23.5) / 47))); c.drawLine(px, py, x, v, q); }
                if (k.get(java.util.Calendar.DAY_OF_MONTH) == 1 && i < 365) { boolean right = x > cx; q.setStyle(Paint.Style.STROKE); q.setColor(Metro.SUB); c.drawLine(x - 3 * dp, v, x + 3 * dp, v, q); int mo = k.get(java.util.Calendar.MONTH); if (mo == 6) text(c, mon[mo], x - 6 * dp, v - 12 * dp, 12, Metro.DIM, Paint.Align.CENTER, false); else if (mo == 0 || mo == 11) text(c, mon[mo], x + (mo == 0 ? 0 : 6 * dp), v + 20 * dp, 12, Metro.DIM, Paint.Align.CENTER, false); else if (mo == 8) text(c, mon[mo], x + 20 * dp, v + 2 * dp, 12, Metro.DIM, Paint.Align.LEFT, false); else text(c, mon[k.get(java.util.Calendar.MONTH)], x + (right ? 10 : -10) * dp, v + 4 * dp, 12, Metro.DIM, right ? Paint.Align.LEFT : Paint.Align.RIGHT, false); }
                px = x; py = v;
            }
            q.setStyle(Paint.Style.STROKE); q.setStrokeWidth(2 * dp); q.setColor(Metro.TEXT); c.drawCircle(cx + (float) e * sx, cy - (float) Astro.sun(Astro.jd(now))[1] * sy, 7 * dp, q); y += high + 34 * dp;
            String s = off == 0 ? "Today the true sun and the mean one agree." : "Today the true sun is " + Math.abs(off) + (Math.abs(off) == 1 ? " minute " : " minutes ") + (off > 0 ? "ahead of" : "behind") + " the mean one.";
            if (d != null && !Double.isNaN(d.obsLat) && !Double.isNaN(d.obsLon)) { long a = HomeData.dayStart(); s += " It stands highest here at " + Day.hm((long) Astro.culmination(a + 9 * H, a + 16 * H, d.obsLat, d.obsLon)[0]) + "."; }
            return wrap(c, s, m, y, w - 2 * m, 15, Metro.TEXT, false);
        }

        private float contact(Canvas c, float w, float m, float y) {
            if (photos.size() >= LEAK) leak(c, w, y);
            java.util.Set<String> marks = HomeMenu.set(Prefs.of(getContext()), "ctMarks"); String day = back == 0 ? "today" : back == 1 ? "yesterday" : new java.text.SimpleDateFormat("EEEE d MMMM", java.util.Locale.UK).format(new java.util.Date(HomeData.dayAt(-back)));
            text(c, "the day before", m, y + 8 * dp, 15, Metro.ACCENT, Paint.Align.LEFT, false); tap(m, y - 18 * dp, m + 140 * dp, y + 26 * dp, new Runnable() { public void run() { turn(1); } });
            if (back > 0) { text(c, "the day after", w - m, y + 8 * dp, 15, Metro.ACCENT, Paint.Align.RIGHT, false); tap(w - m - 130 * dp, y - 18 * dp, w - m, y + 26 * dp, new Runnable() { public void run() { turn(-1); } }); }
            y += 50 * dp; text(c, day, m, y, 17, Metro.TEXT, Paint.Align.LEFT, false); if (photos.isEmpty()) return wrap(c, "No photos.", m, y + 34 * dp, w - 2 * m, 15, Metro.SUB, false);
            text(c, photos.size() + (photos.size() == 1 ? " frame" : " frames"), w - m, y, 13, Metro.DIM, Paint.Align.RIGHT, false); y += 18 * dp; int cols = 4; float gap = 5 * dp, cell = (w - 2 * m - gap * (cols - 1)) / cols, high = cell * 2 / 3, step = high + 34 * dp;
            for (int i = 0; i < photos.size(); i++) {
                final Trace.Bit b = photos.get(i); float x = m + (i % cols) * (cell + gap), v = y + (i / cols) * step; android.graphics.Bitmap t = small.get(i); boolean marked = marks.contains(String.valueOf(b.id));
                if (t != null) { float k = Math.min(cell / t.getWidth(), high / t.getHeight()), a = t.getWidth() * k, h = t.getHeight() * k; q.setColor(0xFFFFFFFF); q.setStyle(Paint.Style.FILL); q.setFilterBitmap(true); c.drawBitmap(t, null, new android.graphics.RectF(x + (cell - a) / 2, v + (high - h) / 2, x + (cell + a) / 2, v + (high + h) / 2), q); }
                text(c, String.valueOf(i + 1), x + 2 * dp, v + high + 15 * dp, 12, marked ? HomeData.RED : HomeData.ORANGE, Paint.Align.LEFT, false); text(c, Day.hm(b.at), x + cell - 2 * dp, v + high + 15 * dp, 12, Metro.DIM, Paint.Align.RIGHT, false);
                if (marked) {                                                                // a red pencil round it, never quite closed, each a little unlike
                    Path p = new Path(); java.util.Random r = new java.util.Random(b.id); float ph = r.nextFloat() * 6; for (int k = 0; k <= 60; k++) { double a = ph + k * 2 * Math.PI * 1.06 / 60; float g = 1 + 0.03f * (float) Math.sin(3 * a + ph) - 0.05f * k / 60, X = x + cell / 2 + (float) Math.cos(a) * cell * 0.47f * g, Y = v + high / 2 + (float) Math.sin(a) * high * 0.47f * g; if (k == 0) p.moveTo(X, Y); else p.lineTo(X, Y); }
                    q.setStyle(Paint.Style.STROKE); q.setStrokeWidth(2.2f * dp); q.setStrokeCap(Paint.Cap.ROUND); q.setColor(HomeData.RED); c.drawPath(p, q); q.setStrokeCap(Paint.Cap.BUTT);
                }
                tap(x, v, x + cell, v + high, new Runnable() { public void run() { Options.go(getContext(), new android.content.Intent(android.content.Intent.ACTION_VIEW, android.content.ContentUris.withAppendedId(android.provider.MediaStore.Images.Media.EXTERNAL_CONTENT_URI, b.id))); } });
                tap(x, v + high, x + cell, v + step, new Runnable() { public void run() { java.util.Set<String> s = new java.util.HashSet<String>(HomeMenu.set(Prefs.of(getContext()), "ctMarks")); String id = String.valueOf(b.id); if (!s.remove(id)) s.add(id); HomeMenu.put(Prefs.of(getContext()), "ctMarks", s); performHapticFeedback(1); invalidate(); } });
            }
            return wrap(c, "Tap a picture to open it, its number to mark it.", m, y + ((photos.size() + cols - 1) / cols) * step + 20 * dp, w - 2 * m, 13, Metro.DIM, false);
        }
        static final int LEAK = 15;
        /** a day of many pictures: light got in at the edge of the film */
        private void leak(Canvas c, float w, float y) {
            java.util.Random r = new java.util.Random(photos.get(0).id); boolean right = r.nextBoolean(); float at = y + (0.15f + 0.6f * r.nextFloat()) * 520 * dp, wide = (90 + 60 * r.nextFloat()) * dp, high = (150 + 120 * r.nextFloat()) * dp;
            for (int i = 0; i < 2; i++) {
                int col = i == 0 ? HomeData.RED : HomeData.ORANGE; float k = i == 0 ? 1 : 0.55f; c.save(); c.translate(right ? w : 0, at + i * 14 * dp); c.scale(wide * k / 100, high * k / 100);
                q.setStyle(Paint.Style.FILL); q.setColor(0xFFFFFFFF); q.setShader(new android.graphics.RadialGradient(0, 0, 100, new int[]{HomeTimeline.withA(col, i == 0 ? 0x58 : 0x60), HomeTimeline.withA(col, 0x20), HomeTimeline.withA(col, 0)}, new float[]{0, 0.45f, 1}, android.graphics.Shader.TileMode.CLAMP)); c.drawCircle(0, 0, 100, q); q.setShader(null); c.restore();
            }
        }
        private void turn(int by) { back = Math.max(0, back + by); Bg.run(new Runnable() { public void run() { load(); } }); }

        private int day(int i) { return new int[]{HomeData.BLUE, HomeData.CYAN, 0xFF73DACA, HomeData.GREEN, HomeData.YELLOW, HomeData.ORANGE, HomeData.VIOLET}[i % 7]; }

        private float weave(Canvas c, float w, float m, float y, List<Ahead.Stay> L) {
            long to = HomeData.dayAt(1 - 7 * back); ArrayList<String> P = places(L, to - 7 * D, to, 5); int n = P.size(), known = 0; float left = m + 74 * dp, wide = w - left - m, lane = 86 * dp, top = y + 34 * dp;
            y = wrap(c, "A thread for each day through the hours. Together: the same place at the same time.", m, y, w - 2 * m, 13, Metro.SUB, false) + 34 * dp; top = y;
            for (int i = 0; i < n; i++) text(c, P.get(i), m, top + (i + 0.5f) * lane + 5 * dp, 14, Metro.TEXT, Paint.Align.LEFT, false);
            for (int d = 0; d < 7; d++) {
                long a = Spend.dayStart(to - (7 - d) * D + 12 * H); int[] at = lanes(L, P, a); Path p = new Path(); boolean on = false; float was = 0, off = (d - 3) * 4.2f * dp; int past = 0;
                for (int i = 0; i < 48; i++) {
                    if (at[i] < 0) { on = false; continue; }
                    float x = left + (i + 0.5f) * wide / 48, v = top + (at[i] + 0.5f) * lane + off;
                    if (!on) p.moveTo(x, v); else if (Math.abs(v - was) < 1) p.lineTo(x, v); else { float s = wide / 48; p.cubicTo(x - s * 0.5f, was, x - s * 0.5f, v, x, v); }
                    on = true; was = v; past++;
                }
                if (past == 0) continue;
                known++;
                q.setStyle(Paint.Style.STROKE); q.setStrokeWidth(1.7f * dp); q.setStrokeJoin(Paint.Join.ROUND); q.setColor(HomeTimeline.withA(day(d), 0xE0)); c.drawPath(p, q);
            }
            y = top + n * lane + 18 * dp;
            for (int h = 0; h <= 24; h += 6) text(c, String.valueOf(h), left + h * wide / 24, y, 12, Metro.DIM, h == 24 ? Paint.Align.RIGHT : h == 0 ? Paint.Align.LEFT : Paint.Align.CENTER, false);
            y += 34 * dp; float x = m; java.text.SimpleDateFormat e = new java.text.SimpleDateFormat("EEE", java.util.Locale.UK);
            for (int d = 0; d < 7; d++) { String s = e.format(new java.util.Date(to - (7 - d) * D + 12 * H)); text(c, s, x, y, 14, day(d), Paint.Align.LEFT, false); x += (w - 2 * m) / 7; }
            y += 44 * dp;
            if (known == 0) y = wrap(c, "Nothing is known of this week.", m, y, w - 2 * m, 14, Metro.SUB, false) + 10 * dp;
            text(c, "the week before", m, y, 15, Metro.ACCENT, Paint.Align.LEFT, false); tap(m, y - 26 * dp, m + 150 * dp, y + 18 * dp, new Runnable() { public void run() { back++; invalidate(); } });
            if (back > 0) { text(c, "this week", w - m, y, 15, Metro.ACCENT, Paint.Align.RIGHT, false); tap(w - m - 110 * dp, y - 26 * dp, w - m, y + 18 * dp, new Runnable() { public void run() { back = 0; invalidate(); } }); }
            return y + 10 * dp;
        }

        private float rings(Canvas c, float w, float m, float y) {
            y = wrap(c, "Each day of the last year is a ring, today outermost: wide when much was going on, narrow when little. The colour is the season's.", m, y, w - 2 * m, 13, Metro.SUB, false) + 20 * dp;
            if (full == null) return y;
            float R = (w - 2 * m) / 2 - 4 * dp, r0 = 10 * dp, r = r0, cx = w / 2, cy = y + R; float[] W = widths(full); long now = System.currentTimeMillis(); java.util.Calendar k = java.util.Calendar.getInstance(); Path p = new Path(); int month = -1;
            q.setStyle(Paint.Style.STROKE);
            for (int i = 0; i < W.length; i++) {
                float d = W[i] * (R - r0); r += d; k.setTimeInMillis(now - (W.length - 1 - i) * D); float u = k.get(java.util.Calendar.DAY_OF_YEAR) / 366f; p.reset();
                for (int s = 0; s <= 90; s++) {                                             // a trunk is never quite round, and its rings follow each other
                    double a = s * 2 * Math.PI / 90; float q0 = r * (1 + 0.018f * (float) Math.sin(3 * a + 1.1) + 0.011f * (float) Math.sin(5 * a + i * 0.012)), x = cx + q0 * (float) Math.cos(a), v = cy + q0 * (float) Math.sin(a);
                    if (s == 0) p.moveTo(x, v); else p.lineTo(x, v);
                }
                boolean year = k.get(java.util.Calendar.DAY_OF_YEAR) == 1; int[] S = {HomeData.BLUE, HomeData.GREEN, HomeData.YELLOW, HomeData.ORANGE, HomeData.BLUE}; int z = Math.min(3, (int) (u * 4)); int col = SkyTint.blend(S[z], S[z + 1], u * 4 - z);
                q.setStrokeWidth(year ? 1.6f * dp : Math.max(0.6f, Math.min(1.1f * dp, d * 0.55f))); q.setColor(year ? Metro.TEXT : HomeTimeline.withA(col, Float.isNaN(full[i]) ? 0x40 : 0xB8)); c.drawPath(p, q);
            }
            y = cy + R + 34 * dp; int best = -1; for (int i = 0; i < full.length; i++) if (!Float.isNaN(full[i]) && (best < 0 || full[i] > full[best])) best = i;
            return best < 0 ? y : wrap(c, "The widest: " + new java.text.SimpleDateFormat("EEEE d MMMM", java.util.Locale.UK).format(new java.util.Date(now - (full.length - 1 - best) * D)) + ". The bright ring is New Year.", m, y, w - 2 * m, 14, Metro.TEXT, false);
        }

        private float river(Canvas c, float w, float m, float y, List<Ahead.Stay> L) {
            long now = System.currentTimeMillis(); int n = 13; ArrayList<String> P = places(L, now - 7 * n * D, now, 6); float[][] S = PicturesAct.river(L, P, now, n); int a = 0; while (a < n && S[a] == null) a++;
            y = wrap(c, "Your time at each place, week by week, today at the foot. A stream is as wide as its share.", m, y, w - 2 * m, 13, Metro.SUB, false) + 26 * dp;
            if (n - a < 2) return wrap(c, "The river needs two weeks of places visited; it goes on for thirteen.", m, y, w - 2 * m, 15, Metro.SUB, false);
            float wide = w - 2 * m, step = Math.min(64 * dp, 560 * dp / (n - a)), gap = 7 * dp, room = wide - gap * (P.size() - 1); int[] col = {HomeData.VIOLET, HomeData.BLUE, HomeData.ORANGE, HomeData.GREEN, HomeData.RED, HomeData.YELLOW};
            q.setStyle(Paint.Style.STROKE);
            for (int i = 0; i < P.size(); i++) for (int s = 0; s <= 5; s++) {                                 // six lines to a stream, from bank to bank
                Path p = new Path(); float px = 0, py = 0; boolean on = false; float[] last = null;
                for (int k = a; k < n; k++) {
                    float[] v = S[k] != null ? S[k] : last; if (v == null) continue; last = v;
                    float x = m; for (int j = 0; j < i; j++) x += v[j] * room + gap;
                    x += v[i] * room * s / 5; float at = y + (k - a) * step;
                    if (!on) p.moveTo(x, at); else p.cubicTo(px, py + step / 2, x, at - step / 2, x, at);
                    on = true; px = x; py = at;
                }
                q.setStrokeWidth((s == 0 || s == 5 ? 1.5f : 0.7f) * dp); q.setColor(HomeTimeline.withA(col[i], s == 0 || s == 5 ? 0xE0 : 0x78)); c.drawPath(p, q);
            }
            y += (n - a - 1) * step + 30 * dp; float x = m; q.setTypeface(MetroShade.light); q.setTextSize(14 * dp);
            for (int i = 0; i < P.size(); i++) { float s = q.measureText(P.get(i)); if (x + s > w - m) { x = m; y += 26 * dp; } text(c, P.get(i), x, y, 14, col[i], Paint.Align.LEFT, false); x += s + 20 * dp; }
            return y + 10 * dp;
        }
    }
}
