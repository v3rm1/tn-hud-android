package com.tokyonight.hud.live;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.MotionEvent;
import android.view.View;

/**
 * The odds taken apart: the thousand plays of the day behind an event's percentage (Odds), a dot each, piled up where they would
 * have you arrive. The line is the event's start. The slider leaves earlier or later and the crowd moves across it: the same
 * thousand, so each dot is the same afternoon. Opened from the percentage on the event's card or the odds row.
 */
final class OddsView extends View {
    static final int BEFORE = 45, AFTER = 40, REACH = 30;          // minutes shown either side of the start; how far the slider goes
    final Odds.Day day; final int i; final float dp, sd; final HomeData.Item e;
    private int shift;
    private double[] late;
    private final float[] x = new float[Odds.PLAYS], y = new float[Odds.PLAYS];
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final android.text.TextPaint tp = new android.text.TextPaint(Paint.ANTI_ALIAS_FLAG);
    private long born = -1, last; private int step = -1;

    OddsView(Context c, Odds.Day day, int i, HomeData.Item e) {
        super(c);
        this.day = day;
        this.i = i;
        this.e = e;
        dp = c.getResources().getDisplayMetrics().density;
        sd = c.getResources().getDisplayMetrics().scaledDensity;
        tp.setTypeface(MetroShade.mono(c));
        set(0); java.util.Random r = new java.util.Random(3); for (int k = 0; k < y.length; k++) y[k] = -(20 + 170 * r.nextFloat()) * dp;
    }

    static void show(HomeData.Item e) {
        MetroStart ms = MetroStart.self; Odds.Day d = Odds.day; if (ms == null || d == null) return;
        for (int k = 0; k < d.id.length; k++) if (d.id[k] == e.id) {
            ms.l.glass().sheet(e.title + ", on time?", "A THOUSAND PLAYS OF TODAY", new OddsView(ms.l, d, k, e), new String[]{"OK"}, null).show();
            return;
        }
        Metro.toast(ms.l, "Nothing to play out for it now");
    }

    private void set(int s) {
        shift = s; late = Odds.late(day, i, s); int pc = (int) Math.round(share() * 100);
        if (step >= 0 && pc / 5 != step) { performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK); MetroFx.note(getContext(), Math.min(7, pc / 13)); }
        step = pc / 5; setContentDescription(Odds.say(share()) + " on time" + (s == 0 ? "" : " leaving " + Math.abs(s) + " minutes " + (s < 0 ? "earlier" : "later")));
        invalidate();
    }

    double share() { int n = 0; for (double l : late) if (l <= Odds.GRACE) n++; return n / (double) late.length; }

    /** the pile a play falls on, a minute wide, the ends holding what lies beyond */
    static int bin(double late) { return (int) Math.max(0, Math.min(BEFORE + AFTER - 1, Math.floor(late + BEFORE))); }

    @Override protected void onMeasure(int w, int h) { setMeasuredDimension(MeasureSpec.getSize(w), Math.round(330 * dp)); }

    private float px(double m) { return 16 * dp + (getWidth() - 32 * dp) * (float) ((m + BEFORE) / (BEFORE + AFTER)); }
    private void text(Canvas c, String s, float x, float y, float sz, int col, Paint.Align al) {
        s = Calm.say(s);
        sz = Math.max(12, sz);
        tp.setTextSize(sz * sd);
        tp.setColor(col);
        tp.setTextAlign(al);
        c.drawText(Calm.say(s), x, y, tp);
    }

    @Override protected void onDraw(Canvas c) {
        long now = Motion.now(); if (born < 0) born = last = now;
        float t = (now - born) / 1000f, dt = Math.min(0.034f, (now - last) / 1000f), base = 236 * dp, w = getWidth(), pile = (px(1) - px(0));
        boolean on = Motion.on(getContext()), moving = false;
        last = now;
        int[] n = new int[BEFORE + AFTER]; int most = 1; for (double l : late) most = Math.max(most, ++n[bin(l)]);
        java.util.Arrays.fill(n, 0);
        float up = Math.min(2.6f * dp, 165 * dp / most), size = Math.max(1.4f * dp, Math.min(pile, up) * 0.8f); double pc = share();
        p.setStyle(Paint.Style.FILL);
        for (int k = 0; k < late.length; k++) {
            int b = bin(late[k]); float tx = px(b - BEFORE + 0.5), ty = base - (n[b]++ + 0.6f) * up; if (x[k] == 0) x[k] = tx;
            if (on) {
                float q = 1 - (float) Math.exp(-dt * (t < 1.2f ? 7 : 14));
                if (t > (k % 97) / 97f * 0.3f) { x[k] += (tx - x[k]) * q; y[k] += (ty - y[k]) * q; }
                moving |= Math.abs(tx - x[k]) + Math.abs(ty - y[k]) > 1;
            } else {
                x[k] = tx;
                y[k] = ty;
            }
            p.setColor(late[k] <= Odds.GRACE ? HomeTimeline.withA(HomeData.GREEN, 0xD8) : HomeData.RED);
            c.drawRect(x[k] - size / 2, y[k] - size / 2, x[k] + size / 2, y[k] + size / 2, p);
        }
        if (moving) postInvalidateOnAnimation();
        text(c, Odds.say(pc), 16 * dp, 34 * dp, 30, Odds.col(pc), Paint.Align.LEFT);
        text(c, String.format(java.util.Locale.UK, "%,d of 1,000", Math.round(pc * late.length)), w - 16 * dp, 30 * dp, 11, Metro.SUB, Paint.Align.RIGHT);
        p.setColor(Metro.LINE); c.drawRect(16 * dp, base, w - 16 * dp, base + Math.max(1, dp), p);
        float sx = px(0); p.setColor(HomeData.ORANGE); for (float yy = 48 * dp; yy < base; yy += 8 * dp) c.drawRect(sx - dp / 2, yy, sx + dp / 2, yy + 4 * dp, p);
        text(c, Day.hm(e.at), sx, base + 16 * dp, 11, HomeData.ORANGE, Paint.Align.CENTER);
        text(c, Day.hm(e.at - 30 * 60000L), px(-30), base + 16 * dp, 10, Metro.DIM, Paint.Align.CENTER); text(c, Day.hm(e.at + 30 * 60000L), px(30), base + 16 * dp, 10, Metro.DIM, Paint.Align.CENTER);
        if (day.way[i] == 0) { text(c, "it follows the event before: what decides is when that ends", w / 2, 286 * dp, 11, Metro.SUB, Paint.Align.CENTER); return; }
        float l = 28 * dp, r = w - 28 * dp, ty = 286 * dp, kx = l + (r - l) * (shift + REACH) / (2f * REACH);
        p.setColor(Metro.LINE);
        c.drawRect(l, ty, r, ty + 2 * dp, p);
        p.setColor(Metro.DIM);
        for (int m = -REACH; m <= REACH; m += 10) {
            float xx = l + (r - l) * (m + REACH) / (2f * REACH);
            c.drawRect(xx, ty - 4 * dp, xx + Math.max(1, dp), ty + 6 * dp, p);
        }
        android.graphics.Path q = new android.graphics.Path();
        q.moveTo(kx, ty - 3 * dp);
        q.lineTo(kx - 8 * dp, ty - 16 * dp);
        q.lineTo(kx + 8 * dp, ty - 16 * dp);
        q.close();
        p.setColor(Metro.ACCENT);
        c.drawPath(q, p);
        String s = shift == 0 ? day.leaveAt(i) > 0 ? "leave at " + Day.hm(day.leaveAt(i)) : "as planned" : "leave " + Math.abs(shift) + " min " + (shift < 0 ? "earlier" : "later");
        text(c, s, w / 2, ty + 26 * dp, 12, Metro.ACCENT, Paint.Align.CENTER);
    }

    @Override public boolean onTouchEvent(MotionEvent ev) {
        int a = ev.getActionMasked();
        if (a == MotionEvent.ACTION_DOWN) { if (ev.getY() < 250 * dp || day.way[i] == 0) return false; if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(true); }
        if (a == MotionEvent.ACTION_DOWN || a == MotionEvent.ACTION_MOVE) {
            float l = 28 * dp, r = getWidth() - 28 * dp;
            int s = Math.max(-REACH, Math.min(REACH, Math.round((ev.getX() - l) / (r - l) * 2 * REACH - REACH)));
            if (s != shift) set(s);
        }
        return true;
    }
}
