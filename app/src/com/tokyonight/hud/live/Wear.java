package com.tokyonight.hud.live;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;

import java.util.HashMap;
import java.util.Map;
import java.util.Random;

/**
 * Tile wear: an app you used much more this week than usual looks worn on start, and heals as the week calms down.
 * This week is the last 7 days of foreground time (UsageStats); usual is the 3 weeks before, per week, at least an
 * hour. Wear starts at 1.25 times usual with 3 hours or more in the week, and is full at 2.25 times: scratches at the
 * edges, then a hairline crack from a corner, then a chipped corner, two thin torn slices and an uneven flicker of the
 * crack. Each app's marks are always the same (seeded by its package). Only a look: the app opens as usual, and
 * holding the tile says why (Settings › Tiles › Tile wear turns it off; pref msWear).
 */
final class Wear {
    private Wear() { }

    static volatile Map<String, long[]> use = new HashMap<String, long[]>();   // pkg -> {this week, usual week} in ms
    static volatile long at; static volatile boolean busy;

    static boolean on(Context c) { return c.getSharedPreferences("hud", Context.MODE_PRIVATE).getBoolean("msWear", true); }

    /** 0 (fine) .. 1 (worn through) for this week against usual */
    static float level(long week, long usual) {
        if (week < 3 * 3600000L) return 0;
        double r = week / (double) Math.max(3600000L, usual);
        return (float) Math.max(0, Math.min(1, (r - 1.25) / 1.0));
    }

    static float of(Context c, String pkg) {
        refresh(c);
        long[] u = use.get(pkg);
        return u == null ? 0 : level(u[0], u[1]);
    }

    static long[] usage(String pkg) { return use.get(pkg); }

    /** foreground time per app, read again at most every 3 hours, in the background */
    static void refresh(final Context c) {
        if (busy || System.currentTimeMillis() - at < 3 * 3600000L) return;
        busy = true;
        new Thread(new Runnable() { public void run() {
            try {
                android.app.usage.UsageStatsManager um = (android.app.usage.UsageStatsManager) c.getSystemService(Context.USAGE_STATS_SERVICE);
                long now = System.currentTimeMillis(), wk = 7 * 86400000L;
                Map<String, android.app.usage.UsageStats> a = um.queryAndAggregateUsageStats(now - wk, now);
                Map<String, android.app.usage.UsageStats> b = um.queryAndAggregateUsageStats(now - 4 * wk, now - wk);
                HashMap<String, long[]> out = new HashMap<String, long[]>();
                for (Map.Entry<String, android.app.usage.UsageStats> e : a.entrySet()) {
                    long w = e.getValue().getTotalTimeInForeground();
                    if (w < 3 * 3600000L) continue;
                    android.app.usage.UsageStats o = b.get(e.getKey());
                    out.put(e.getKey(), new long[]{w, o == null ? 0 : o.getTotalTimeInForeground() / 3});
                }
                use = out;
            } catch (Throwable ignored) { }
            at = System.currentTimeMillis(); busy = false;
        } }).start();
    }

    /** "9 h this week · usually 4 h" */
    static String why(String pkg) {
        long[] u = use.get(pkg);
        if (u == null) return null;
        return Math.round(u[0] / 3600000.0) + " h this week · usually " + Math.round(u[1] / 3600000.0) + " h";
    }

    static Paint p; static Path path;                              // made on first draw (not in tests)

    /** the marks over a tile already drawn; bg is the tile's own colour (for the chip) */
    static void draw(Canvas c, RectF r, String pkg, float lv, int bg, float dp, long now) {
        if (lv <= 0) return;
        if (p == null) { p = new Paint(Paint.ANTI_ALIAS_FLAG); path = new Path(); }
        Random rnd = new Random(pkg.hashCode() * 31L + 7);
        p.setStyle(Paint.Style.STROKE); p.setStrokeCap(Paint.Cap.ROUND);
        // scratches: short strokes near the edges
        int n = 2 + Math.round(lv * 6);
        p.setStrokeWidth(Math.max(1, 0.8f * dp)); p.setColor(0x66C0CAF5);
        for (int i = 0; i < n; i++) {
            boolean top = rnd.nextBoolean();
            float x = r.left + rnd.nextFloat() * r.width(), y = top ? r.top + rnd.nextFloat() * r.height() * 0.25f : r.bottom - rnd.nextFloat() * r.height() * 0.25f;
            float len = (6 + rnd.nextFloat() * 14) * dp, ang = (float) (rnd.nextFloat() * Math.PI);
            c.drawLine(x, y, clampX(r, x + (float) Math.cos(ang) * len), clampY(r, y + (float) Math.sin(ang) * len), p);
        }
        if (lv < 0.4f) return;
        // the crack: a jagged hairline from a corner, with a branch; it flickers unevenly when deep
        int corner = rnd.nextInt(4);
        float cx = corner % 2 == 0 ? r.left : r.right, cy = corner < 2 ? r.top : r.bottom;
        float dx = corner % 2 == 0 ? 1 : -1, dy = corner < 2 ? 1 : -1;
        float reach = Math.min(r.width(), r.height()) * (0.35f + 0.45f * lv);
        path.reset(); path.moveTo(cx, cy);
        float px = cx, py = cy, bx = 0, by = 0;
        int segs = 6;
        for (int i = 1; i <= segs; i++) {
            float t = i / (float) segs;
            px = cx + dx * reach * t + (rnd.nextFloat() - 0.5f) * 10 * dp;
            py = cy + dy * reach * t * (0.6f + rnd.nextFloat() * 0.8f) + (rnd.nextFloat() - 0.5f) * 10 * dp;
            path.lineTo(clampX(r, px), clampY(r, py));
            if (i == 3) { bx = px; by = py; }
        }
        path.moveTo(bx, by);
        path.lineTo(clampX(r, bx + dx * reach * 0.3f), clampY(r, by - dy * reach * 0.15f));
        int flick = lv > 0.7f && ((now / 90) * 2654435761L + pkg.hashCode()) % 9 == 0 ? 0x55 : 0xCC;
        p.setStrokeWidth(Math.max(1, 1.1f * dp)); p.setColor((flick << 24) | 0xE0E6FF);
        c.drawPath(path, p);
        if (lv < 0.7f) return;
        // a chipped corner and two torn slices
        float k = 10 * dp;
        float ox = corner % 2 == 0 ? r.right : r.left, oy = corner < 2 ? r.bottom : r.top;
        float ex = -dx, ey = -dy;
        path.reset(); path.moveTo(ox, oy); path.lineTo(ox + ex * k * 1.6f, oy); path.lineTo(ox, oy + ey * k); path.close();
        p.setStyle(Paint.Style.FILL); p.setColor(0xFF000000); c.drawPath(path, p);
        for (int i = 0; i < 3; i++) {
            float y = r.top + rnd.nextFloat() * r.height(), h = (1 + rnd.nextFloat() * 2) * dp, off = (rnd.nextFloat() - 0.5f) * 12 * dp;
            p.setColor(i == 0 ? 0x55F7768E : 0x337DCFFF);
            c.drawRect(Math.max(r.left, r.left + off), y, Math.min(r.right, r.right + off), Math.min(r.bottom, y + h), p);
        }
    }

    static float clampX(RectF r, float x) { return Math.max(r.left, Math.min(r.right, x)); }
    static float clampY(RectF r, float y) { return Math.max(r.top, Math.min(r.bottom, y)); }
}
