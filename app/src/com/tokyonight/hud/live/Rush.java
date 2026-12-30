package com.tokyonight.hud.live;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.text.Layout;
import android.text.StaticLayout;
import android.text.TextPaint;
import android.view.MotionEvent;
import android.view.VelocityTracker;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.accessibility.AccessibilityNodeInfo;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Fast scroll, big picture: a week of notifications that steps back as it is thrown. The faster it goes the smaller it is drawn (scale), so what
 * passes the eye in a second stays about the same: single messages, then the hours with how many and from where, then the days. As it slows it
 * comes back to full size at the hour it was passing. A tap opens a message in full with what can be done with it. With Reduce motion on it
 * scrolls as any list. scale, places and groups are pure (RushTest).
 */
final class Rush extends View {
    static final float ROW = 62, HEAD = 46, LEAST = 0.03f;

    /** how large it is drawn at a speed in dp a second */
    static float scale(float speed) { return Math.max(LEAST, (float) Math.exp(-Math.max(0, Math.abs(speed) - 900) / 2100)); }
    /** the top of each row in dp at full size, and where the list ends (the last). day: of each row, newest first; open: the one unfolded, by `more` dp */
    static float[] places(int[] day, int open, float more) {
        float[] y = new float[day.length + 1]; float at = 0;
        for (int i = 0; i < day.length; i++) { if (i == 0 || day[i] != day[i - 1]) at += HEAD; y[i] = at; at += ROW + (i == open ? more : 0); }
        y[day.length] = at; return y;
    }
    /** a stretch of rows that belong together: from, how many, the app most of them are from */
    static final class Group { int from, n; String most; }
    static ArrayList<Group> groups(long[] key, String[] app) {
        ArrayList<Group> R = new ArrayList<Group>();
        for (int i = 0; i < key.length; ) { Group g = new Group(); g.from = i; java.util.HashMap<String, Integer> m = new java.util.HashMap<String, Integer>(); while (i < key.length && key[i] == key[g.from]) { Integer k = m.get(app[i]); m.put(app[i], k == null ? 1 : k + 1); if (g.most == null || m.get(app[i]) > m.get(g.most)) g.most = app[i]; i++; } g.n = i - g.from; R.add(g); }
        return R;
    }

    interface Does { void copy(String[] row); void note(String[] row); void only(String app); }
    private final Does does; private final float dp, sd; private final TextPaint p = new TextPaint(Paint.ANTI_ALIAS_FLAG); private final CanvasA11y.Hits hits = new CanvasA11y.Hits();
    private List<String[]> rows = new ArrayList<String[]>(); private long[] at = new long[0]; private int[] day = new int[0]; private float[] y = {0}; private ArrayList<Group> hours = new ArrayList<Group>(), days = new ArrayList<Group>();
    private int open = -1; private float more, s, v, z = 1, x0, y0, ly; private boolean held, moved; private long last; private VelocityTracker track; private StaticLayout full;
    private final java.text.SimpleDateFormat hm = new java.text.SimpleDateFormat("HH:mm", Locale.UK), dm = new java.text.SimpleDateFormat("EEEE d MMMM", Locale.UK);

    Rush(Context c, Does does) { super(c); this.does = does; dp = c.getResources().getDisplayMetrics().density; sd = c.getResources().getDisplayMetrics().scaledDensity; p.setFontFeatureSettings("tnum"); MetroShade.fonts(c); CanvasA11y.attach(this, hits); }
    private float k() { return Math.max(1, sd / dp) * dp; }

    void show(List<String[]> L) {
        rows = L; int n = L.size(); at = new long[n]; day = new int[n]; long[] hk = new long[n], dk = new long[n]; String[] app = new String[n];
        for (int i = 0; i < n; i++) { at[i] = Long.parseLong(L.get(i)[0]); day[i] = Days.day(at[i]); dk[i] = day[i]; hk[i] = day[i] * 24L + Usual.minute(at[i]) / 60; app[i] = L.get(i)[1]; }
        hours = groups(hk, app); days = groups(dk, app); open = -1; more = 0; s = v = 0; z = 1; y = places(day, -1, 0); invalidate();
    }
    private boolean all, told;
    private void unfold(int i) { unfold(i, false); }
    private void unfold(int i, boolean whole) {
        all = whole; told = false; open = open == i && !whole ? -1 : i; more = 0; if (open >= 0) { p.setTypeface(MetroShade.regular); p.setTextSize(14 * sd); String t = rows.get(i)[3], b = all ? null : Gist.brief(t); told = b != null; if (told) t = b; full = StaticLayout.Builder.obtain(t, 0, t.length(), new TextPaint(p), Math.max(1, Math.round(getWidth() - 58 * k()))).setAlignment(Layout.Alignment.ALIGN_NORMAL).build(); more = Math.max(0, full.getHeight() / k() - 20) + 44; }
        y = places(day, open, more); clamp(); invalidate();
    }
    private void clamp() { float end = Math.max(0, y[y.length - 1] * k() + 40 * dp - getHeight()); if (s < 0 || s > end) { s = Math.max(0, Math.min(end, s)); if (!held) v = 0; } }
    /** where a place in the list lies on the screen: about a point two fifths down, at the scale of the moment */
    private float on(float dpY) { float f = getHeight() * 0.4f; return f + (dpY * k() - s - f) * z; }

    @Override protected void onDraw(Canvas c) {
        long now = Motion.now(); float dt = last == 0 ? 0 : Math.min(0.05f, (now - last) / 1000f); last = now; float to = Motion.on(getContext()) ? scale(v / dp) : 1; if (dt > 0) z = (float) Math.exp(Math.log(z) + (Math.log(to) - Math.log(z)) * Math.min(1, dt * 7));
        if (!held && v != 0) { s += v * dt / z; v *= Math.exp(-dt * 1.7f); if (Math.abs(v) < 30 * dp) v = 0; clamp(); }
        hits.clear(); int n = rows.size(); float W = getWidth(), H = getHeight(), u = k(), col = 58 * u, near = Math.max(0, Math.min(1, (z - 0.5f) / 0.3f)), mid = Math.max(0, Math.min(1, (0.62f - z) / 0.2f)), foot = -1e9f; p.setTextAlign(Paint.Align.LEFT);
        java.util.HashSet<Integer> taken = new java.util.HashSet<Integer>();
        for (Group g : days) {
            float Y = on(y[g.from] - HEAD) + 26 * u * Math.max(0.6f, z), next = on(y[Math.min(n, g.from + g.n)]); if (Y < -20 * u && next > 60 * u && z > 0.9f) Y = -1e6f; if (Y < -30 * u || Y > H + 30 * u) continue;
            boolean room = Y - foot > 27 * u; if (!room) continue; foot = Y; taken.add(Math.round(Y / (27 * u)));
            p.setTypeface(MetroShade.light); p.setTextSize(19 * sd); p.setColor(Metro.TEXT); String d = name(at[g.from]); c.drawText(d, 0, Y, p); float w = p.measureText(d); if (mid > 0) { p.setTypeface(MetroShade.regular); p.setTextSize(12 * sd); p.setColor(HomeTimeline.withA(Metro.DIM, Math.round(255 * mid))); String q = g.n + ", most " + g.most; if (w + 12 * u + p.measureText(q) < W) c.drawText(q, w + 12 * u, Y, p); }
            days0[Math.min(days0.length - 1, count++)] = Y;
        }
        if (mid > 0) {
            float before = -1e9f; for (Group g : hours) {
                float Y = on(y[g.from]) + 14 * u * z; if (Y < -20 * u || Y > H + 20 * u || Y - before < 24 * u) continue; boolean clear = true; for (int i = 0; i < count; i++) if (Math.abs(days0[i] - Y) < 25 * u) clear = false; if (!clear) continue; before = Y;
                int a = Math.round(255 * mid); p.setTypeface(MetroShade.regular); p.setTextSize(13 * sd); p.setColor(HomeTimeline.withA(Metro.SUB, a)); c.drawText(String.format(Locale.UK, "%02d:00", Usual.minute(at[g.from]) / 60), 0, Y, p); p.setTextSize(14 * sd); p.setColor(HomeTimeline.withA(Metro.TEXT, a)); c.drawText(Metro.shrink(p, g.n + (g.n == 1 ? " message, " : " messages, most ") + g.most, W - col), col, Y, p);
            }
        }
        if (near > 0) for (int i = first(); i < n; i++) {
            float Y = on(y[i]); if (Y > H) break; String[] r = rows.get(i); boolean o = i == open; int a = Math.round(255 * near); if (Y + (ROW + (o ? more : 0)) * u * z < 0) continue;
            p.setTypeface(MetroShade.regular); p.setTextSize(13 * sd); p.setColor(HomeTimeline.withA(Metro.SUB, a)); c.drawText(hm.format(new java.util.Date(at[i])), 0, Y + 18 * u, p);
            p.setTextSize(12 * sd); p.setColor(HomeTimeline.withA(Metro.DIM, a)); p.setTextAlign(Paint.Align.RIGHT); String app = Metro.shrink(p, r[1], W * 0.28f); c.drawText(app, W, Y + 18 * u, p); float aw = r[2].isEmpty() ? 0 : p.measureText(app); p.setTextAlign(Paint.Align.LEFT);
            String head = !r[2].isEmpty() ? r[2] : o ? r[1] : r[3]; p.setTextSize(16 * sd); p.setColor(HomeTimeline.withA(Metro.TEXT, a)); c.drawText(Metro.shrink(p, head, W - col - p.measureText("  ") - Math.max(aw, W * 0.2f)), col, Y + 18 * u, p); hits.say(col + 1, Y + 18 * u, hm.format(new java.util.Date(at[i])) + ", " + r[1] + ", " + head + (r[2].isEmpty() ? "" : ": " + r[3]));
            if (o) { c.save(); c.translate(col, Y + 26 * u); full.getPaint().setColor(HomeTimeline.withA(Metro.SUB, a)); full.draw(c); c.restore(); }
            else if (!r[2].isEmpty()) { p.setTextSize(13 * sd); p.setColor(HomeTimeline.withA(Metro.DIM, a)); c.drawText(Metro.shrink(p, r[3], W - col), col, Y + 39 * u, p); }
            final int k = i; if (z > 0.95f) { hits.add(new Object[]{new RectF(0, Y - 4 * u, W, Y + (ROW - 6) * u), new Runnable() { public void run() { unfold(k); } }}); if (o) words(c, i, col, Y + (ROW + more - 22) * u, u); }
        }
        count = 0; if (held || v != 0 || Math.abs(z - to) > 0.004f) postInvalidateOnAnimation(); else { z = to; last = 0; }
    }
    private final float[] days0 = new float[64]; private int count;
    private int first() { int a = 0, b = rows.size(); while (a < b) { int m = (a + b) / 2; if (on(y[m] + ROW + (m == open ? more : 0)) < 0) a = m + 1; else b = m; } return a; }
    private String name(long t) { int d = Days.day(System.currentTimeMillis()) - Days.day(t); return d == 0 ? "today" : d == 1 ? "yesterday" : dm.format(new java.util.Date(t)); }
    private void words(Canvas c, final int i, float x, float Y, float u) {
        final String[] r = rows.get(i); String[] w = {told ? "all of it" : "copy", "to today's note", "only " + r[1]}; p.setTypeface(MetroShade.regular); p.setTextSize(14 * sd);
        for (int k = 0; k < 3; k++) { final int q = k; String t = Metro.shrink(p, w[k], getWidth() - x); p.setColor(k == 0 ? Metro.ACCENT : Metro.SUB); c.drawText(t, x, Y, p); float b = p.measureText(t); hits.say(x + 1, Y, t); hits.add(0, new Object[]{new RectF(x - 8 * u, Y - 26 * u, x + b + 8 * u, Y + 18 * u), new Runnable() { public void run() { if (q == 0 && told) unfold(i, true); else if (q == 0) does.copy(r); else if (q == 1) does.note(r); else does.only(r[1]); } }}); x += b + 20 * u; }
    }

    @Override public boolean onTouchEvent(MotionEvent e) {
        if (track == null) track = VelocityTracker.obtain(); track.addMovement(e);
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN: moved = v != 0; held = true; v = 0; x0 = e.getX(); y0 = ly = e.getY(); getParent().requestDisallowInterceptTouchEvent(true); invalidate(); return true;
            case MotionEvent.ACTION_MOVE:
                if (!moved && Math.abs(e.getY() - y0) > ViewConfiguration.get(getContext()).getScaledTouchSlop()) { moved = true; ly = e.getY(); }
                if (moved) { track.computeCurrentVelocity(1000); v = -track.getYVelocity(); s += (ly - e.getY()) / z; ly = e.getY(); clamp(); invalidate(); }
                return true;
            case MotionEvent.ACTION_UP: held = false; track.computeCurrentVelocity(1000, 9000 * dp); v = moved ? -track.getYVelocity() : 0; if (Math.abs(v) < 80 * dp) v = 0; track.recycle(); track = null; if (!moved) performClick(); invalidate(); return true;
            case MotionEvent.ACTION_CANCEL: held = false; v = 0; track.recycle(); track = null; invalidate(); return true;
            default: return true;
        }
    }
    @Override public boolean performClick() { super.performClick(); for (Object[] h : new ArrayList<Object[]>(hits)) if (((RectF) h[0]).contains(x0, y0)) { performHapticFeedback(1); ((Runnable) h[1]).run(); return true; } return true; }

    @Override public void onInitializeAccessibilityNodeInfo(AccessibilityNodeInfo i) { super.onInitializeAccessibilityNodeInfo(i); i.setScrollable(true); i.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_FORWARD); i.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_BACKWARD); }
    @Override public boolean performAccessibilityAction(int a, android.os.Bundle b) { if (a != AccessibilityNodeInfo.ACTION_SCROLL_FORWARD && a != AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD) return super.performAccessibilityAction(a, b); s += (a == AccessibilityNodeInfo.ACTION_SCROLL_FORWARD ? 0.8f : -0.8f) * getHeight(); clamp(); invalidate(); return true; }
}
