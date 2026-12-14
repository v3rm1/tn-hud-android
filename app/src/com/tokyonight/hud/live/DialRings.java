package com.tokyonight.hud.live;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.HashMap;

/**
 * Specialized segmented & spatial radial rings for HomeDial on pure #000000 OLED:
 *   - NOW   outer: Month Horizon (day-of-month progress + bill due-date ticks)
 *   - WORLD outer: Compass & Sun/Moon/Home Azimuth ticks
 *   - WORLD mid:   60-Minute Rain Radar (12 five-minute wedges)
 *   - WORLD inner: 30-Minute Transit Countdown ticks (falls back to Daylight arc when no departures)
 *   - FOCUS outer: 7-Day Weekly Focus Cadence (Mon-Sun segmented arcs)
 *   - OPS   outer: Battery-Until-Bedtime 24h runtime arc (Teal to empty, Rose shortfall to bedtime)
 */
final class DialRings {
    private DialRings() { }

    /** returns the expanded stroke width for ring idx when touched/scrubbed within the last 2.2 s */
    static float strokeWidth(float dp, int idx, int touchedIdx, long touchUntil, long nowUptime) {
        float base = 4.5f * dp;
        if (idx != touchedIdx) return base;
        long left = touchUntil - nowUptime;
        if (left <= 0) return base;
        float q = Math.min(1f, left / 400f);   // smooth ease back over the last 400 ms
        return base + 5f * dp * q;
    }

    /** bearing in degrees (0=N, 90=E) from (lat1,lon1) to (lat2,lon2) */
    static float bearing(double lat1, double lon1, double lat2, double lon2) {
        double p1 = Math.toRadians(lat1), p2 = Math.toRadians(lat2), dl = Math.toRadians(lon2 - lon1);
        double y = Math.sin(dl) * Math.cos(p2);
        double x = Math.cos(p1) * Math.sin(p2) - Math.sin(p1) * Math.cos(p2) * Math.cos(dl);
        return (float) ((Math.toDegrees(Math.atan2(y, x)) + 360.0) % 360.0);
    }

    /** 1. NOW outer: Month Horizon ring + ticks for upcoming bill due dates this month */
    static void drawMonthHorizon(Canvas c, Paint p, RectF r, float cx, float cy, float rad, float sw, Context ctx, long now, float sweep) {
        Calendar k = Calendar.getInstance(); k.setTimeInMillis(now);
        int dom = k.get(Calendar.DAY_OF_MONTH), maxD = k.getActualMaximum(Calendar.DAY_OF_MONTH);
        float frac = Math.min(1f, dom / (float) Math.max(1, maxD));
        p.setStyle(Paint.Style.STROKE); p.setStrokeCap(Paint.Cap.BUTT); p.setStrokeWidth(sw);
        p.setColor(Metro.RULE); c.drawOval(r, p);
        p.setColor(HomeData.CYAN); c.drawArc(r, -90f, Math.min(sweep, 360f * frac), false, p);
        int today = Days.day(now);
        for (String[] b : Bills.list(ctx)) {
            try {
                int bd = Integer.parseInt(b[0]);
                int dOff = bd - today;
                if (dOff < 0 || dOff > maxD) continue;
                int targetDom = ((dom - 1 + dOff) % maxD) + 1;
                float deg = (targetDom / (float) maxD) * 360f;
                if (deg <= sweep) drawTick(c, p, cx, cy, rad, sw, deg, HomeData.RED);
            } catch (NumberFormatException ignored) { }
        }
    }

    /** 2. WORLD outer: Compass ring with Sun, Moon, and Home azimuth ticks */
    static void drawCompass(Canvas c, Paint p, RectF r, float cx, float cy, float rad, float sw, Context ctx, HudRenderer.Data d, long now) {
        p.setStyle(Paint.Style.STROKE); p.setStrokeCap(Paint.Cap.BUTT); p.setStrokeWidth(sw);
        p.setColor(Metro.RULE); c.drawOval(r, p);
        // N/E/S/W cardinal ticks
        for (int deg = 0; deg < 360; deg += 90) drawTick(c, p, cx, cy, rad, sw, deg, deg == 0 ? HomeData.RED : Metro.LINE);
        if (d != null && !Double.isNaN(d.obsLat) && !Double.isNaN(d.obsLon)) {
            try {
                double[] sun = Astro.pos(Astro.SUN, now, d.obsLat, d.obsLon);
                drawRadarDot(c, p, cx, cy, rad, sw, (float) sun[1], HomeData.YELLOW);
                double[] moon = Astro.pos(Astro.MOON, now, d.obsLat, d.obsLon);
                drawRadarDot(c, p, cx, cy, rad, sw, (float) moon[1], HomeData.BLUE);
            } catch (Throwable ignored) { }
            try {
                double[] home = Places.place(ctx, "home");
                if (home != null) drawRadarDot(c, p, cx, cy, rad, sw, bearing(d.obsLat, d.obsLon, home[0], home[1]), HomeData.GREEN);
                double[] work = Places.place(ctx, "work");
                if (work != null) drawRadarDot(c, p, cx, cy, rad, sw, bearing(d.obsLat, d.obsLon, work[0], work[1]), HomeData.VIOLET);
            } catch (Throwable ignored) { }
        }
    }

    private static void drawRadarDot(Canvas c, Paint p, float cx, float cy, float rad, float sw, float deg, int col) {
        double a = Math.toRadians(deg - 90.0);
        float px = cx + (float) (rad * Math.cos(a)), py = cy + (float) (rad * Math.sin(a));
        p.setStyle(Paint.Style.FILL);
        p.setColor(HomeTimeline.withA(col, 0x44));
        c.drawCircle(px, py, sw * 1.15f, p);
        p.setColor(col);
        c.drawCircle(px, py, Math.max(2.5f, sw * 0.62f), p);
    }

    /** 3. WORLD mid: 60-minute rain radar (12 five-minute wedges around the ring) */
    static void drawRainRadar(Canvas c, Paint p, RectF r, float sw, HudRenderer.Data d, long now) {
        p.setStyle(Paint.Style.STROKE); p.setStrokeCap(Paint.Cap.BUTT); p.setStrokeWidth(sw);
        long[] rn = Sky.rain;
        int basePop = d == null ? 0 : Math.max(0, HomeOne.popAt(d, now));
        for (int i = 0; i < 12; i++) {
            long t0 = now + i * 5 * 60000L, t1 = t0 + 5 * 60000L;
            boolean wet = rn != null && rn[0] > 0 && t1 >= rn[0] && t0 <= rn[1];
            int col = wet ? HomeData.BLUE : basePop >= 50 ? HomeTimeline.withA(HomeData.CYAN, 0x88) : Metro.RULE;
            p.setColor(col);
            c.drawArc(r, i * 30f - 90f + 1.5f, 27f, false, p);
        }
    }

    /** 4. WORLD inner: 30-minute transit countdown ring; returns true if departures were drawn */
    static boolean drawTransit30(Canvas c, Paint p, RectF r, float cx, float cy, float rad, float sw, long now) {
        int hits = 0;
        for (Transit.Dep dep : Transit.deps) {
            long dt = dep.at - now;
            if (dt >= 0 && dt <= 30 * 60000L) hits++;
        }
        if (hits == 0) return false;
        p.setStyle(Paint.Style.STROKE); p.setStrokeCap(Paint.Cap.BUTT); p.setStrokeWidth(sw);
        p.setColor(Metro.RULE); c.drawOval(r, p);
        for (Transit.Dep dep : Transit.deps) {
            long dt = dep.at - now;
            if (dt < 0 || dt > 30 * 60000L) continue;
            float deg = (dt / (30f * 60000f)) * 360f;
            drawTick(c, p, cx, cy, rad, sw * 1.3f, deg, dep.delay > 0 ? HomeData.ORANGE : HomeData.GREEN);
        }
        return true;
    }

    /** 5. FOCUS outer: 7-day Mon-Sun weekly focus cadence ring */
    static void drawWeeklyCadence(Canvas c, Paint p, RectF r, float sw, Context ctx, long now) {
        p.setStyle(Paint.Style.STROKE); p.setStrokeCap(Paint.Cap.BUTT); p.setStrokeWidth(sw);
        int today = Days.day(now);
        Calendar k = Calendar.getInstance(); k.setTimeInMillis(now);
        int dow = k.get(Calendar.DAY_OF_WEEK);
        int monOff = dow == Calendar.SUNDAY ? 6 : dow - Calendar.MONDAY;
        int monDay = today - monOff;
        HashMap<Integer, Long> perDay = FocusTimer.perDay(FocusTimer.sessions(ctx));
        for (int i = 0; i < 7; i++) {
            int dayKey = monDay + i;
            Long ms = perDay.get(dayKey);
            boolean hit = ms != null && ms >= 15 * 60000L;
            boolean isToday = dayKey == today;
            p.setColor(hit ? HomeData.VIOLET : isToday ? HomeTimeline.withA(HomeData.CYAN, 0x99) : Metro.RULE);
            c.drawArc(r, i * (360f / 7f) - 90f + 2.5f, (360f / 7f) - 5f, false, p);
        }
    }

    /** 6. OPS outer: 24h Battery-Until-Bedtime runtime arc */
    static void drawBatteryBedtime(Canvas c, Paint p, RectF r, float sw, Context ctx, HudRenderer.Data d, long now, float sweep) {
        p.setStyle(Paint.Style.STROKE); p.setStrokeCap(Paint.Cap.BUTT); p.setStrokeWidth(sw);
        p.setColor(Metro.RULE); c.drawOval(r, p);
        if (d == null) return;
        float nowDeg = (HomeDial.dayMinutes(now) / 1440f) * 360f;
        long emptyMs = d.charging ? (d.fullInMs > 0 ? d.fullInMs : 4 * 3600000L) : HomeOne.emptyIn(ctx, d);
        if (emptyMs <= 0) {
            p.setColor(HudFrame.TEAL);
            c.drawArc(r, -90f, Math.min(sweep, 360f * Math.max(0f, Math.min(1f, d.battery / 100f))), false, p);
            return;
        }
        float runDeg = Math.min(360f, (emptyMs / 86400000f) * 360f);
        p.setColor(d.charging ? HomeData.GREEN : HudFrame.TEAL);
        c.drawArc(r, nowDeg - 90f, Math.min(sweep, runDeg), false, p);
        if (!d.charging) {
            long bed = TimelineFill.bedtime(ctx, HomeData.dayStart());
            if (now + emptyMs < bed) {
                float gapDeg = Math.min(360f - runDeg, ((bed - (now + emptyMs)) / 86400000f) * 360f);
                if (gapDeg > 2f) {
                    p.setColor(HomeData.RED);
                    c.drawArc(r, nowDeg + runDeg - 90f, gapDeg, false, p);
                }
            }
        }
    }

    private static void drawTick(Canvas c, Paint p, float cx, float cy, float rad, float sw, float deg, int col) {
        double a = Math.toRadians(deg - 90.0);
        float half = Math.max(sw * 0.85f, 4f);
        p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(Math.max(2f, sw * 0.45f)); p.setColor(col);
        c.drawLine(cx + (rad - half) * (float) Math.cos(a), cy + (rad - half) * (float) Math.sin(a),
                   cx + (rad + half) * (float) Math.cos(a), cy + (rad + half) * (float) Math.sin(a), p);
    }
}
