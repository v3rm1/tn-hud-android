package com.tokyonight.hud.live;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;

/**
 * The Movement face of the screen saver: the going train of a mechanical watch with the right number of teeth, keeping the phone's time. Six
 * beats a second; the escape wheel turns in five seconds, the fourth wheel in a minute, the third in seven and a half, the centre wheel in
 * an hour, the barrel in eight; its spring is as tightly wound as the battery is full. A tap puts the escapement into a tourbillon: the fourth
 * wheel stands still, and the escape wheel rolls round it once a minute in a cage with the balance in the middle. period and place are pure
 * (InventTest), rolls too (WatchworksTest).
 */
final class MovementFace {
    /** teeth of each wheel, and of the pinion on its axle: barrel, centre, third, fourth, escape */
    static final int[] TEETH = {80, 80, 75, 96, 15}, LEAVES = {0, 10, 10, 10, 8}; static final double BEAT = 1 / 6.0; private static final double[] LEAN = {-62, 28, 118, 62};           // which way each goes on to the next, degrees
    private static final String[] NAME = {"8 h", "1 h", "7 min 30", "1 min", "5 s"};

    /** how many seconds a wheel takes to turn once, from the escape wheel's thirty beats back through the teeth */
    static double period(int i) { double s = 30 * BEAT; for (int k = 4; k > i; k--) s *= TEETH[k - 1] / (double) LEAVES[k]; return s; }
    /** where the axles stand, so that each wheel's teeth reach the next one's pinion: {x, y, radius, pinion's radius}, in modules */
    static double[][] place() {
        double[][] r = new double[5][]; double x = 0, y = 0; double[] mod = {1, 0.86, 0.74, 0.55, 0.55};
        for (int i = 0; i < 5; i++) {
            double wheel = i == 4 ? 15 * 1.15 * 0.55 : TEETH[i] * mod[i] / 2, pin = i == 0 ? 0 : LEAVES[i] * mod[i - 1] / 2;
            if (i > 0) { double d = TEETH[i - 1] * mod[i - 1] / 2 + pin, a = Math.toRadians(LEAN[i - 1]); x += d * Math.cos(a); y += d * Math.sin(a); }
            r[i] = new double[]{x, y, wheel, pin};
        }
        return r;
    }

    private final Context c; private final float dp; private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG); private final double[][] at = place(); private final Path[] wheel = new Path[5], pinion = new Path[5]; private float scale; private double mx, my;
    MovementFace(Context c) { this.c = c; dp = c.getResources().getDisplayMetrics().density; tourbillon = Prefs.of(c).getBoolean("dsTourb", false); }

    /** the tourbillon's escape wheel after so many seconds: {angle of the cage, turn of the wheel against the dial}, degrees: it rolls round the fixed wheel as the cage carries it */
    static double[] rolls(double sec) { double cage = 360 * sec / 60; return new double[]{cage, cage * (1 + TEETH[3] / (double) LEAVES[4])}; }
    boolean tourbillon;
    void tap() { tourbillon = !tourbillon; Prefs.of(c).edit().putBoolean("dsTourb", tourbillon).apply(); }

    private static Path teeth(int n, float r, float deep, boolean lean) {
        Path w = new Path();
        for (int i = 0; i < n; i++) {
            double a = 2 * Math.PI * i / n, s = 2 * Math.PI / n; double[][] k = lean ? new double[][]{{0, r - deep}, {0.1, r}, {0.2, r}, {0.75, r - deep}} : new double[][]{{0, r - deep}, {0.18, r}, {0.42, r}, {0.6, r - deep}};
            for (double[] v : k) { float x = (float) (v[1] * Math.cos(a + v[0] * s)), y = (float) (v[1] * Math.sin(a + v[0] * s)); if (w.isEmpty()) w.moveTo(x, y); else w.lineTo(x, y); }
        }
        w.close(); return w;
    }
    private void size(int W, int H) {
        double x0 = 1e9, x1 = -1e9, y0 = 1e9, y1 = -1e9; for (double[] a : at) { x0 = Math.min(x0, a[0] - a[2]); x1 = Math.max(x1, a[0] + a[2]); y0 = Math.min(y0, a[1] - a[2]); y1 = Math.max(y1, a[1] + a[2]); }
        x1 = Math.max(x1, at[4][0] + 30); y1 = Math.max(y1, at[4][1] + 34);
        scale = (float) Math.min(W * 0.9 / (x1 - x0), H * 0.74 / (y1 - y0)); mx = (x0 + x1) / 2; my = (y0 + y1) / 2;
        for (int i = 0; i < 5; i++) { wheel[i] = teeth(TEETH[i], (float) at[i][2] * scale, (i == 4 ? 3.2f : 1.7f) * scale, i == 4); if (i > 0) pinion[i] = teeth(LEAVES[i], (float) at[i][3] * scale, 1.5f * scale, false); }
    }
    long draw(Canvas cv, int W, int H, boolean dark) {
        if (scale == 0) size(W, H);
        long now = System.currentTimeMillis(); double sec = (now + java.util.TimeZone.getDefault().getOffset(now)) / 1000.0 % 86400, beat = dark ? Math.floor(sec) : Math.floor(sec / BEAT) * BEAT + BEAT * kick((sec % BEAT) / BEAT); int bat = HudBus.data == null ? 80 : HudBus.data.battery; float cx = W / 2f, cy = H * 0.41f; int a = dark ? 0x58 : 0xD8; int[] col = {HomeData.YELLOW, HomeData.BLUE, HudFrame.TEAL, HomeData.VIOLET, HomeData.ORANGE};
        p.setStyle(Paint.Style.STROKE); p.setStrokeJoin(Paint.Join.ROUND);
        for (int i = 0; i < (tourbillon ? 3 : 5); i++) {
            float x = cx + (float) (at[i][0] - mx) * scale, y = cy + (float) (at[i][1] - my) * scale, r = (float) at[i][2] * scale; double turn = 360 * beat / period(i) * (i % 2 == 0 ? 1 : -1);
            cv.save(); cv.translate(x, y); cv.rotate((float) (turn % 360));
            p.setStrokeWidth(1.1f * dp); p.setColor(HomeTimeline.withA(col[i], a)); cv.drawPath(wheel[i], p);
            if (i > 0) { cv.drawCircle(0, 0, r * 0.82f, p); for (int k = 0; k < 5; k++) { double q = k * 2 * Math.PI / 5; cv.drawLine((float) Math.cos(q) * r * 0.2f, (float) Math.sin(q) * r * 0.2f, (float) Math.cos(q) * r * 0.82f, (float) Math.sin(q) * r * 0.82f, p); } p.setColor(HomeTimeline.withA(Metro.TEXT, a)); cv.drawPath(pinion[i], p); }
            else {                                                                    // the mainspring: tight round the arbor when full, out at the wall when empty
                Path s = new Path(); float full = bat / 100f; int turns = 9; float in = r * 0.12f, wall = r * 0.86f;
                for (int k = 0; k <= turns * 40; k++) { float q = k / (turns * 40f), e = (float) Math.pow(q, 0.45 + 1.7 * full), rr = in + (wall - in) * e; double an = q * turns * 2 * Math.PI; if (k == 0) s.moveTo((float) Math.cos(an) * rr, (float) Math.sin(an) * rr); else s.lineTo((float) Math.cos(an) * rr, (float) Math.sin(an) * rr); }
                p.setStrokeWidth(0.9f * dp); p.setColor(HomeTimeline.withA(col[0], a * 2 / 3)); cv.drawPath(s, p);
            }
            cv.restore();
        }
        float ex = cx + (float) (at[4][0] - mx) * scale, ey = cy + (float) (at[4][1] + 21 - my) * scale;
        if (tourbillon) {
            ex = cx + (float) (at[3][0] - mx) * scale; ey = cy + (float) (at[3][1] - my) * scale; double[] t = rolls(beat); float way = (float) (at[3][2] + at[4][3]) * scale, out = way + (float) at[4][2] * scale * 1.12f;
            p.setStrokeWidth(1.1f * dp); p.setColor(HomeTimeline.withA(col[3], a)); cv.save(); cv.translate(ex, ey); cv.drawPath(wheel[3], p);                              // it stands still
            cv.rotate((float) (t[0] % 360)); p.setColor(HomeTimeline.withA(Metro.TEXT, a)); p.setStrokeWidth(1.4f * dp); cv.drawCircle(0, 0, out, p);
            for (int k = 0; k < 3; k++) { double q = k * 2 * Math.PI / 3 + Math.PI / 3; cv.drawLine((float) Math.cos(q) * 13.5f * scale, (float) Math.sin(q) * 13.5f * scale, (float) Math.cos(q) * out, (float) Math.sin(q) * out, p); }
            cv.translate(way, 0); cv.rotate((float) ((t[1] - t[0]) % 360)); p.setStrokeWidth(1.1f * dp); p.setColor(HomeTimeline.withA(col[4], a)); cv.drawPath(wheel[4], p); p.setColor(HomeTimeline.withA(Metro.TEXT, a)); cv.drawPath(pinion[4], p); cv.restore();
        }
        // the balance, three times there and back a second, and its hairspring
        float br = 12.5f * scale; double sw = dark ? 0 : 250 * Math.cos(Math.PI * sec / BEAT);
        cv.save(); cv.translate(ex, ey); cv.rotate((float) sw); p.setStrokeWidth(1.6f * dp); p.setColor(HomeTimeline.withA(Metro.TEXT, a)); cv.drawCircle(0, 0, br, p); p.setStrokeWidth(1.1f * dp); for (int k = 0; k < 3; k++) { double q = k * 2 * Math.PI / 3; cv.drawLine(0, 0, (float) Math.cos(q) * br, (float) Math.sin(q) * br, p); } cv.restore();
        Path s = new Path(); for (int k = 0; k <= 200; k++) { float q = k / 200f; double an = q * 5 * 2 * Math.PI + Math.toRadians(sw) * (1 - q) * 0.35; float rr = br * (0.12f + 0.5f * q); if (k == 0) s.moveTo(ex + (float) Math.cos(an) * rr, ey + (float) Math.sin(an) * rr); else s.lineTo(ex + (float) Math.cos(an) * rr, ey + (float) Math.sin(an) * rr); }
        p.setStrokeWidth(0.8f * dp); p.setColor(HomeTimeline.withA(HomeData.BLUE, a)); cv.drawPath(s, p);
        float jx = now / 60000 % 5 * dp; p.setStyle(Paint.Style.FILL); p.setTextAlign(Paint.Align.CENTER); p.setTypeface(MetroShade.light); p.setTextSize(40 * dp); p.setColor(dark ? 0x88A9B1D6 : 0xFFC0CAF5); cv.drawText(Day.hm(now), cx + jx, H * 0.9f, p);
        p.setTextSize(13 * dp); p.setColor(dark ? 0x66737AA2 : Metro.DIM); cv.drawText("reserve " + bat + " %", cx + jx, H * 0.9f + 24 * dp, p);
        return dark ? 1000 : 33;
    }
    /** a tooth lets go: most of the way at once, a little back, still until the next beat */
    static double kick(double q) { return q > 0.5 ? 1 : 1 - Math.exp(-q * 14) * Math.cos(q * 22); }
}
