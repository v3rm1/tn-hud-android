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
 * widened and narrowed over the last weeks. lanes, widths and river are pure (PicturesTest).
 */
public class PicturesAct extends Activity {
    static final int WEAVE = 0, RINGS = 1, RIVER = 2;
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
            float m = 16 * dp, y = header(c, which == WEAVE ? "THE WEEK" : which == RINGS ? "GROWTH RINGS" : "THE RIVER") + 22 * dp; Forecast.Model f = Forecast.model;
            if (!read) return wrap(c, "Looking\u2026", m, y, w - 2 * m, 15, Metro.SUB, false);
            if (which == RINGS) return rings(c, w, m, y);
            if (f == null || f.stays.size() < 6) return wrap(c, "Too little is known yet: this needs a few days of places visited.", m, y, w - 2 * m, 15, Metro.SUB, false);
            return which == WEAVE ? weave(c, w, m, y, f.stays) : river(c, w, m, y, f.stays);
        }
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
