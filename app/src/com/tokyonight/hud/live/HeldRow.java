package com.tokyonight.hud.live;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.view.MotionEvent;
import android.view.VelocityTracker;
import android.view.View;
import android.view.ViewGroup;

/**
 * The terminal row under your finger, drawn over the whole home so that it can leave the list: a strip that bends behind the
 * finger as tape does, drawn in to a chip as it crosses the list's top edge. Let go, it closes onto another row, lands on the
 * nearer side of the screen with a bump (Carry), is flicked away upwards, or goes back to its place. HomeTerminal lifts it, feeds
 * it the finger and says what letting go means; the touch stays with the terminal.
 */
final class HeldRow extends View {
    static final int HELD = 0, CLOSING = 1, LANDING = 2, GONE = 3, BACK = 4;
    static final float EDGE = 12;                                 // dp kept from the screen's side once it has landed

    final HudLauncher l; final HomeData.Row row; final float dp, sd, wide;
    int state = HELD; private Runnable done; private long since;
    private float x, y, fx, fy, homeX, homeY, edgeY, vx, vy, toX, toY; private boolean bumped, on;
    private final Spring bend = new Spring(0, 120, 11), in = new Spring(1, 240, 24), squash = new Spring(0, 300, 14);
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG); private final android.text.TextPaint tp = new android.text.TextPaint(Paint.ANTI_ALIAS_FLAG); private final Path path = new Path();
    private final VelocityTracker vt = VelocityTracker.obtain(); private long last = -1; String asks;   // what the pair under the finger would answer

    private HeldRow(HudLauncher l, HomeData.Row row, float wide) {
        super(l); this.l = l; this.row = row; this.wide = wide;
        dp = l.getResources().getDisplayMetrics().density; sd = l.getResources().getDisplayMetrics().scaledDensity;
        tp.setTypeface(MetroShade.mono(l)); tp.setTextSize(13 * sd); on = Motion.on(l);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
    }

    /** lifted out of its place (cx, cy: the row's middle; edge: the list's top; all on the screen) */
    static HeldRow lift(HudLauncher l, HomeData.Row row, float wide, float cx, float cy, float edge) {
        HeldRow h = new HeldRow(l, row, wide); h.x = h.homeX = cx; h.y = h.homeY = cy; h.fx = cx; h.fy = cy; h.edgeY = edge;
        ((ViewGroup) l.getWindow().getDecorView()).addView(h, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        return h;
    }

    /** the finger, on the screen */
    void finger(MotionEvent e) {
        MotionEvent r = MotionEvent.obtain(e.getDownTime(), e.getEventTime(), e.getAction(), e.getRawX(), e.getRawY(), 0); vt.addMovement(r); r.recycle();
        vt.computeCurrentVelocity(1000); vx = vt.getXVelocity(); vy = vt.getYVelocity(); fx = e.getRawX(); fy = e.getRawY();
        invalidate();
    }

    /** how much of a chip it is: 0 a row, 1 (60 dp past the edge) a chip */
    static float chip(float y, float edge, float dp) { return Math.max(0, Math.min(1, (edge - y) / (60 * dp))); }

    /** thrown up and away */
    boolean flicked() { return Carry.flick(vx / dp, vy / dp); }

    /** onto the row whose middle is there; then runs once it has closed */
    void close(float cx, float cy, Runnable then) { toX = cx; toY = cy; go(CLOSING, then); }
    /** to the nearer side for the way it was thrown; then gets run as it touches, with landed() telling where */
    void land(Runnable then) { toX = side(x, vx, getWidth()) ? getWidth() - chipW() / 2 - EDGE * dp : chipW() / 2 + EDGE * dp; go(LANDING, then); }
    void away() { go(GONE, null); }
    void back() { toX = homeX; toY = homeY; go(BACK, null); }

    /** the side a chip at x thrown at vx ends on: true the right */
    static boolean side(float x, float vx, float width) { return x + vx * 0.12f > width / 2; }

    private void go(int s, Runnable then) { state = s; done = then; since = Motion.now(); vt.clear(); if (!on) { x = toX; if (s == CLOSING || s == BACK) y = toY; } invalidate(); }

    int[] landed() { return new int[]{Math.round(x - chipW() / 2), Math.round(y - 22 * dp)}; }

    float chipW() { return 28 * dp + tp.measureText(row.label() + "  " + Carry.words(row.value, row.right)); }

    private void finish() { if (getParent() instanceof ViewGroup) { final ViewGroup g = (ViewGroup) getParent(); g.post(new Runnable() { public void run() { g.removeView(HeldRow.this); } }); } }
    private void tell() { Runnable r = done; done = null; if (r != null) post(r); }

    @Override protected void onDraw(Canvas c) {
        long now = Motion.now(); float dt = last < 0 ? 0.016f : Math.min(0.034f, (now - last) / 1000f); last = now; long t = now - since;
        float w0 = wide, o = chip(y, edgeY, dp), fade = 1;
        switch (state) {
            case HELD: {
                float tx = mix(homeX + (fx - homeX) * 0.12f, fx, clamp((o - 0.1f) / 0.4f)), ty = fy - 26 * dp;   // just above the finger
                x += (tx - x) * (1 - (float) Math.exp(-dt * 28)); y += (ty - y) * (1 - (float) Math.exp(-dt * 34));
                bend.to(on ? clamp2(vy / dp * 0.03f, 34) : 0, now); in.to(1 - o, now); vy *= 1 - dt * 4; vx *= 1 - dt * 4;
                break;
            }
            case CLOSING: case BACK: {
                float q = on ? Motion.out(t / 220f) : 1; x += (toX - x) * q; y += (toY - y) * q; bend.to(0, now); in.to(1, now); fade = state == CLOSING ? 1 - q * q : 1;
                if (t > 220 || !on) { tell(); finish(); }
                break;
            }
            case LANDING: {
                vx += ((toX - x) * 210 - vx * 19) * dt; x += vx * dt; vy -= vy * 5 * dt; y += vy * dt; y = Math.max(60 * dp, Math.min(getHeight() - 120 * dp, y)); bend.to(0, now); in.to(0, now);
                if (!bumped && (Math.abs(x - toX) < 4 * dp || !on)) {
                    bumped = true;
                    if (!on) x = toX;
                    squash.s = 7;
                    performHapticFeedback(android.view.HapticFeedbackConstants.CONTEXT_CLICK);
                    MetroFx.knock(l);
                    tell();
                }
                squash.to(0, now); fade = 1 - clamp((t - 1300) / 300f);                 // on the home it says goodbye: the chip itself waits for an app
                if (t > 1600) finish();
                break;
            }
            default: vy -= 1800 * dp * dt; y += vy * dt; x += vx * dt; bend.to(on ? -20 : 0, now); in.to(0, now); fade = 1 - clamp(t / 260f); if (t > 260) finish();
        }
        float q = clamp(in.v), ww = mix(chipW(), w0, q) * (1 - 0.1f * squash.v), hh = mix(36, 40, q) * dp * (1 + 0.16f * squash.v), b = bend.v * dp; int n = 26;
        path.reset();
        for (int k = 0; k <= n; k++) { float u = k / (float) n - 0.5f, px = x + u * ww, py = y + b * u * u * 4 - hh / 2; if (k == 0) path.moveTo(px, py); else path.lineTo(px, py); }
        for (int k = n; k >= 0; k--) { float u = k / (float) n - 0.5f; path.lineTo(x + u * ww, y + b * u * u * 4 + hh / 2); }
        path.close();
        int a = Math.round(255 * fade);
        p.setStyle(Paint.Style.FILL); p.setColor(a << 24); c.drawPath(path, p);
        p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(5 * dp); p.setColor(HomeTimeline.withA(Metro.ACCENT, Math.round(0x22 * fade))); c.drawPath(path, p);
        p.setStrokeWidth(1.5f * dp); p.setColor(HomeTimeline.withA(Metro.ACCENT, a)); c.drawPath(path, p);
        float lx = x - ww / 2 + 14 * dp, lw = tp.measureText(row.label() + "  ");
        tp.setColor(HomeTimeline.withA(Metro.DIM, a)); c.drawText(Calm.say(row.label()), lx, Metro.mid(tp, bowed(lx + lw / 2, ww, b)), tp);
        String s = asks != null && state == HELD ? asks : q > 0.5f ? row.value : Carry.words(row.value, row.right);
        tp.setColor(HomeTimeline.withA(asks != null && state == HELD ? HomeData.ORANGE : Metro.role(row.col), a));
        c.drawText(Calm.say(Metro.shrink(tp, s, ww - lw - 24 * dp)), lx + lw, Metro.mid(tp, bowed(lx + lw + tp.measureText(s) / 2, ww, b)), tp);
        if (state != HELD || !bend.still(0) || Math.abs(y - (fy - 26 * dp)) > 1 || Math.abs(vx) + Math.abs(vy) > 8 * dp) postInvalidateOnAnimation();
    }

    /** the strip's middle line at px */
    private float bowed(float px, float ww, float b) { float u = clamp2((px - x) / ww, 0.5f); return y + b * u * u * 4; }

    @Override protected void onDetachedFromWindow() { super.onDetachedFromWindow(); vt.recycle(); if (state != HELD) tell(); }

    static float mix(float a, float b, float q) { return a + (b - a) * q; }
    static float clamp(float v) { return v < 0 ? 0 : v > 1 ? 1 : v; }
    static float clamp2(float v, float m) { return v < -m ? -m : v > m ? m : v; }
}
