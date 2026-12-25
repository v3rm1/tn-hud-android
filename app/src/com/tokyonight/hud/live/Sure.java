package com.tokyonight.hud.live;

import android.graphics.Canvas;
import android.graphics.Paint;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Drawn by certainty: what the phone measured has solid lines, a forecast broken ones, and a guess (what you usually do,
 * an assumed time) dots that fade out. A row says so itself (HomeData.Row.sure) or by its key. band() is how far to
 * trust the battery's run-out: from the quicker and the slower of the drains seen lately, so it narrows as it nears.
 */
final class Sure {
    private Sure() { }

    static final int MEASURED = 0, FORECAST = 1, GUESS = 2, PROVEN = 3;             // PROVEN: a forecast that keeps coming true (Proof)

    private static final Set<String> FORECASTS = new HashSet<String>(Arrays.asList("rain", "wx", "wear", "battery", "aurora", "pass", "leave", "leave-now",
            "dry-window", "dry-spell", "departures", "parcel", "parcels", "signal-ahead", "tomorrow", "season", "golden-hour", "delay", "flight"));
    private static final Set<String> GUESSES = new HashSet<String>(Arrays.asList("usual", "likely", "alertness", "habit-shift", "go-home-/-to-work", "bedtime"));

    /** how certain a row is, by its key (a repeated key's "~2" left out) */
    static int of(String key) {
        String k = key == null ? "" : key.replaceFirst("~\\d+$", "");
        return FORECASTS.contains(k) ? FORECAST : GUESSES.contains(k) ? GUESS : MEASURED;
    }

    static int of(HomeData.Row r) { return Proof.adjust(r.sure >= 0 ? r.sure : of(r.key), r.key); }

    /** the line under a value: nothing more than the row's own for what was measured, broken for a forecast (nearly whole once it is proven), fading dots for a guess */
    static void rule(Canvas c, Paint p, float x0, float x1, float y, int col, int sure, float dp) {
        if (sure == MEASURED || x1 <= x0) return;
        float on = sure == PROVEN ? 16 * dp : sure == FORECAST ? 6 * dp : 1.5f * dp, gap = sure == PROVEN ? 2 * dp : sure == FORECAST ? 4 * dp : 4.5f * dp;
        p.setStyle(Paint.Style.FILL);
        for (float x = x0; x < x1; x += on + gap) {
            int a = sure == PROVEN ? 0xCC : sure == FORECAST ? 0x99 : Math.round(0xB0 * (1 - (x - x0) / (x1 - x0)));
            p.setColor((col & 0x00FFFFFF) | (a << 24));
            c.drawRect(x, y, Math.min(x1, x + on), y + Math.max(1f, dp), p);
        }
    }

    // ---------------------------------------------------------------------------------------------- the battery's cone

    /** hours until empty at {the quicker, the slower} of the drains seen: samples {ms, percent} in time order; each stretch of
     *  20 minutes or more without a charge is one drain. With fewer than three, a third either side of `hours`. Null when hours is unknown */
    static double[] band(int pct, double hours, List<long[]> samples) {
        if (!(hours > 0) || pct <= 0) return null;
        ArrayList<Double> rates = new ArrayList<Double>();
        long[] from = null, last = null;
        for (long[] s : samples) {
            if (from == null || s[1] > last[1]) from = s;               // the first, or charged since
            else if (s[0] - from[0] >= 20 * 60000L) {
                if (from[1] > s[1]) rates.add((from[1] - s[1]) * 3600000.0 / (s[0] - from[0]));
                from = s;
            }
            last = s;
        }
        double quick, slow;
        if (rates.size() < 3) { quick = hours * 0.75; slow = hours * 1.33; }
        else {
            java.util.Collections.sort(rates);
            quick = pct / rates.get((int) Math.floor((rates.size() - 1) * 0.75)); slow = pct / rates.get((int) Math.floor((rates.size() - 1) * 0.25));
        }
        return new double[]{Math.min(quick, hours), Math.max(slow, hours)};   // the drain right now always lies in it
    }

    /** the percent left after h hours when it is empty after `empty` */
    static int left(int pct, double h, double empty) { return (int) Math.max(0, Math.round(pct * (1 - h / empty))); }

    /** the next 24 hours of the charge as a small cone from now (left, as high as the charge) down to empty: between the
     *  quicker and the slower drain, the likely one broken. cone: {percent, hours at the quicker, the likely, the slower} */
    static void cone(Canvas c, Paint p, android.graphics.Path path, float x0, float x1, float top, float bottom, float[] cone, int col, float dp) {
        float y = bottom - (bottom - top) * cone[0] / 100f, hour = (x1 - x0) / 24f;
        int sc = c.save();
        c.clipRect(x0, top, x1, bottom + dp);
        path.reset(); path.moveTo(x0, y); path.lineTo(x0 + hour * cone[1], bottom); path.lineTo(x0 + hour * cone[3], bottom); path.close();
        p.setStyle(Paint.Style.FILL); p.setColor((col & 0x00FFFFFF) | 0x48000000); c.drawPath(path, p);
        p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(Math.max(1f, 1.2f * dp)); p.setColor((col & 0x00FFFFFF) | 0xDD000000);
        float len = (float) Math.hypot(hour * cone[2], bottom - y), step = 7 * dp;
        for (float a = 0; a < len; a += step) {
            float q = a / len, r = Math.min(1, (a + 4 * dp) / len);
            c.drawLine(x0 + hour * cone[2] * q, y + (bottom - y) * q, x0 + hour * cone[2] * r, y + (bottom - y) * r, p);
        }
        c.restoreToCount(sc);
    }
}
