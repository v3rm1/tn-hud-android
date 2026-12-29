package com.tokyonight.hud.live;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;

import java.util.ArrayList;
import java.util.Random;

/**
 * The Plant face of the screen saver: a plant that grows through the night towards your alarm (space colonisation, after Runions and others).
 * Points of light hang where its crown will be; each branch grows towards those nearest to it, and a point that is reached goes out. The crown
 * is yesterday's: its left half the morning, its right half the evening, wide where much was going on. It is all there when the alarm rings,
 * or after eight hours. grow is pure (PicturesTest).
 */
final class PlantFace {
    static final int POINTS = 900, MOST = 3600; private static final float STEP = 0.0085f, KILL = 0.0135f, NEAR = 0.11f;

    /** x, y (0..1, from the top) and parent of every joint, in the order they grow, so that a part of the list is the plant at some time */
    static final class Tree { final ArrayList<float[]> at = new ArrayList<float[]>(); final ArrayList<Integer> from = new ArrayList<Integer>(); int[] load; }

    static Tree grow(float[] busy, long seed) {
        Random r = new Random(seed); Tree t = new Tree(); ArrayList<float[]> light = new ArrayList<float[]>(); float most = 0.001f; int n = busy == null ? 0 : busy.length;
        for (int i = 0; i < n; i++) most = Math.max(most, busy[i]);
        for (int guard = 0; light.size() < POINTS && guard < 40000; guard++) {
            double a = Math.PI * r.nextDouble(); int q = n == 0 ? 0 : Math.min(n - 1, (int) ((0.25 + 0.75 * (Math.PI - a) / Math.PI) * n));       // from six in the morning at the left to midnight at the right
            float s = 0; if (n > 0) for (int d = -3; d <= 3; d++) s += busy[Math.max(0, Math.min(n - 1, q + d))] / 7;
            float reach = n == 0 ? 0.36f : 0.22f + 0.2f * (float) Math.sqrt(Math.min(1, s / most * 2)), d = reach * (float) Math.sqrt(r.nextDouble());
            light.add(new float[]{0.5f + d * (float) Math.cos(a), 0.5f - d * 0.95f * (float) Math.sin(a) + 0.06f * (r.nextFloat() - 0.5f)});
        }
        t.at.add(new float[]{0.5f, 0.86f}); t.from.add(-1);
        while (t.at.get(t.at.size() - 1)[1] > 0.6f) { float[] l = t.at.get(t.at.size() - 1); t.at.add(new float[]{l[0] + 0.0022f * (r.nextFloat() - 0.5f), l[1] - STEP}); t.from.add(t.at.size() - 2); }        // the stem
        for (int round = 0; round < 400 && !light.isEmpty() && t.at.size() < MOST; round++) {
            int m = t.at.size(); float[][] pull = new float[m][]; boolean any = false;
            for (float[] p : light) {
                int b = -1; float best = NEAR * NEAR;
                for (int i = 0; i < m; i++) { float dx = p[0] - t.at.get(i)[0], dy = p[1] - t.at.get(i)[1], d = dx * dx + dy * dy; if (d < best) { best = d; b = i; } }
                if (b < 0) continue;
                float d = (float) Math.sqrt(best) + 1e-6f; if (pull[b] == null) pull[b] = new float[2];
                pull[b][0] += (p[0] - t.at.get(b)[0]) / d; pull[b][1] += (p[1] - t.at.get(b)[1]) / d; any = true;
            }
            if (!any) break;
            for (int i = 0; i < m && t.at.size() < MOST; i++) if (pull[i] != null) {
                float x = pull[i][0] + 0.12f * (r.nextFloat() - 0.5f), y = pull[i][1] + 0.12f * (r.nextFloat() - 0.5f), d = (float) Math.hypot(x, y);
                if (d < 1e-4f) continue;
                t.at.add(new float[]{t.at.get(i)[0] + x / d * STEP, t.at.get(i)[1] + y / d * STEP}); t.from.add(i);
            }
            for (int k = light.size() - 1; k >= 0; k--) { float[] p = light.get(k); for (int i = m; i < t.at.size(); i++) { float dx = p[0] - t.at.get(i)[0], dy = p[1] - t.at.get(i)[1]; if (dx * dx + dy * dy < KILL * KILL) { light.remove(k); break; } } }
        }
        t.load = new int[t.at.size()];
        for (int i = t.load.length - 1; i >= 0; i--) { t.load[i]++; if (t.from.get(i) >= 0) t.load[t.from.get(i)] += t.load[i]; }
        return t;
    }

    /** how much of it is there: from when it began to the alarm, or eight hours */
    static float part(long began, long alarm, long now) { long end = alarm > began && alarm - began < 14 * 3600000L ? alarm : began + 8 * 3600000L; return Math.max(0.03f, Math.min(1, (now - began) / (float) Math.max(1, end - began))); }

    // ---------------------------------------------------------------- drawn

    private final Context c; private final float dp; private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG); private final long began; private volatile Tree tree;
    PlantFace(final Context c) {
        this.c = c; dp = c.getResources().getDisplayMetrics().density;
        long now = System.currentTimeMillis(), had = Prefs.of(c).getLong("dsPlant", 0);
        began = now - had < 12 * 3600000L ? had : now;                                      // taken off the charger for a moment: it goes on
        if (began == now) Prefs.of(c).edit().putLong("dsPlant", now).apply();
        final float[] busy = Look.busy; final long seed = Spend.dayStart(began) / 60000L;
        Bg.run(new Runnable() { public void run() { tree = grow(busy, seed); } });
    }
    /** ms until the next frame */
    long draw(Canvas cv, int W, int H, boolean dark) {
        long now = System.currentTimeMillis(); Tree t = tree; java.util.Calendar k = java.util.Calendar.getInstance(); float jx = (k.get(java.util.Calendar.MINUTE) % 5 - 2) * 2 * dp;
        if (t != null) {
            int n = Math.max(2, Math.round(part(began, Moments.nextAlarm(c), now) * t.at.size())), day = Math.max(1, t.load[0]); float s = Math.min(W, H * 0.8f), x0 = (W - s) / 2 + jx, y0 = (H - s) / 2 - 0.02f * H;
            p.setStyle(Paint.Style.STROKE); p.setStrokeCap(Paint.Cap.ROUND);
            for (int i = 1; i < n; i++) {
                float[] a = t.at.get(t.from.get(i)), b = t.at.get(i); float thick = (float) Math.pow(t.load[i] / (float) day, 0.45);
                int col = SkyTint.blend(SkyTint.blend(HomeData.GREEN, HomeData.CYAN, (b[0] - 0.52f) / 0.2f), HomeData.VIOLET, Math.max(0, Math.min(1, (0.6f - b[1]) / 0.4f)));
                p.setStrokeWidth((0.8f + 3.2f * thick) * dp); p.setColor(HomeTimeline.withA(i > n - 12 ? 0xFFFFFFFF : col, dark ? 0x50 : 0xD0));
                cv.drawLine(x0 + a[0] * s, y0 + a[1] * s, x0 + b[0] * s, y0 + b[1] * s, p);
            }
        }
        p.setStyle(Paint.Style.FILL); p.setTextAlign(Paint.Align.CENTER); p.setTypeface(MetroShade.light); p.setTextSize(40 * dp); p.setColor(dark ? 0x88A9B1D6 : 0xFFC0CAF5);
        cv.drawText(Day.hm(now), W / 2f + jx, H * 0.9f, p);
        return t == null ? 500 : 20000;
    }
    void again() { Prefs.of(c).edit().putLong("dsPlant", 0).apply(); }
}
