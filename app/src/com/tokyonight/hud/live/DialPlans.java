package com.tokyonight.hud.live;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.HapticFeedbackConstants;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;

/**
 * What the dial lets you try with the day, and how it moves (HomeDial draws the rest and hands the touch on):
 *
 *   the leave marker   on the hand at now; dragged round (a turn is six hours) it asks "what if I leave then" (Depart). It is under
 *                      tension: at each departure, and at the last minute for an event, it catches and holds against the finger until
 *                      it lets go with a snap; released it flies home and the ring rings like a struck wire
 *   work back          an event pulled inward comes on a string, and what has to happen before it (Backward) comes out of it a bead
 *                      at a time, each dropping onto the ring at its hour; let go, the string twangs back and the beads stay a while
 *   day B              the ring in two while the day is forked (Fork): the day as it is inside, the one you try under the finger, a
 *                      thread from each moved event to where it was. Kept, it closes with a ripple; dropped, the events run home
 */
final class DialPlans {
    static final float LEAVE_MS = 6 * 3600000f / 360;            // of time for a degree of the leave ring
    static final float CATCH = 6, GIVE = 0.16f;                  // degrees either side of a stop that it holds; how much it yields there
    static final float BEAD0 = 12, BEAD = 11;                    // dp pulled before the first bead, and for each

    final HomeDial d; private final float dp;
    DialPlans(HomeDial d) { this.d = d; dp = d.getResources().getDisplayMetrics().density; }   // (made before the dial's own dp is set)

    // ================================================================ the leave marker

    Depart.In dep; long leaveAt = -1; private float grab, turn, raw, lastA;   // where it was picked up; how far it was turned, how far the finger went (degrees)
    private final Spring back = new Spring(0, 190, 9); private float rung; private long rangAt = -1;
    private float[] stops = {}; private long[] stopMs = {}; private String[] stopName = {}; int caught = -1;

    /** where the marker is for a finger at `raw` degrees: {degrees, the stop that holds it or -1} */
    static float[] hold(float raw, float[] stops) {
        int c = -1; float bd = CATCH;
        for (int i = 0; i < stops.length; i++) { float o = Math.abs(raw - stops[i]); if (o <= bd) { bd = o; c = i; } }
        return new float[]{c < 0 ? raw : stops[c] + (raw - stops[c]) * GIVE, c};
    }

    /** the moments to stop at, soonest first: {when to leave (ms), index of the departure, or of the event with -1 - i}; none closer than 12 minutes to the one before */
    static ArrayList<long[]> stops(Depart.In in, long now) {
        ArrayList<long[]> L = new ArrayList<long[]>();
        for (int i = 0; i < in.depAt.length; i++) L.add(new long[]{in.depAt[i] - in.walk * 60000L, i});
        if (L.isEmpty() && in.sure != Sure.GUESS) for (int i = 0; i < in.evAt.length; i++) L.add(new long[]{in.evAt[i] - in.travel * 60000L, -1 - i});
        java.util.Collections.sort(L, new java.util.Comparator<long[]>() { public int compare(long[] a, long[] b) { return Long.compare(a[0], b[0]); } });
        ArrayList<long[]> R = new ArrayList<long[]>();
        for (long[] s : L) if (s[0] > now + 120000L && s[0] < now + 345 * LEAVE_MS && (R.isEmpty() || s[0] - R.get(R.size() - 1)[0] >= 12 * 60000L)) R.add(s);
        return R;
    }

    void pickUp(float a) { grab = d.degAt(System.currentTimeMillis()); turn = raw = 0; lastA = a; leaveAt = -1; caught = -1; back.set(0); rangAt = -1; stops = new float[0]; }

    void leaveTo(float a) {
        float da = a - lastA; if (da > 180) da -= 360; if (da < -180) da += 360;
        lastA = a; raw = Math.max(0, Math.min(350, raw + da));
        if (leaveAt < 0) {                                              // the first move: what the answer needs, read once
            final HudRenderer.Data hd = HudBus.data;
            dep = null; d.performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK);
            Bg.run(new Runnable() { public void run() {
                Depart.In in;
                try { in = Depart.read(d.ms.l, hd); } catch (Throwable t) { Incidents.fail(d.ms.l, "leave marker", t); in = new Depart.In(); }
                final Depart.In got = in;
                d.post(new Runnable() { public void run() { if (d.mode != 12 || leaveAt < 0) return; dep = got; setStops(); if (d.scrubL != null) d.scrubL.leave(dep, leaveAt); d.invalidate(); } });
            } });
        }
        float[] h = hold(raw, stops); int c = (int) h[1]; turn = h[0];
        long now = System.currentTimeMillis(), t = c >= 0 ? stopMs[c] : raw < 2 ? now : Math.round((now + raw * LEAVE_MS) / 300000.0) * 300000L;   // a stop's own minute, else five-minute steps
        if (c != caught) {
            caught = c;
            d.performHapticFeedback(c >= 0 ? HapticFeedbackConstants.CONTEXT_CLICK : HapticFeedbackConstants.CLOCK_TICK);
            if (c >= 0) MetroFx.note(d.ms.l, Math.min(7, 1 + c * 2)); else MetroFx.cue(d.ms.l, MetroFx.TOUCH);
        }
        if (t / 60000L != leaveAt / 60000L || leaveAt < 0) {
            if (leaveAt >= 0 && c < 0) d.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
            leaveAt = t;
            if (d.scrubL != null) d.scrubL.leave(dep, leaveAt);
        }
        d.invalidate();
    }

    private void setStops() {
        long now = System.currentTimeMillis(); ArrayList<long[]> S = stops(dep, now); int n = S.size();
        stops = new float[n]; stopMs = new long[n]; stopName = new String[n];
        for (int i = 0; i < n; i++) {
            long[] s = S.get(i);
            int k = (int) s[1];
            stopMs[i] = s[0];
            stops[i] = (s[0] - now) / LEAVE_MS;
            stopName[i] = k >= 0 ? dep.depLine[k] + " at " + Day.hm(dep.depAt[k]) : "last for " + dep.evTitle[-1 - k];
        }
    }

    String stopName() { return caught < 0 ? "" : stopName[caught].toUpperCase(Locale.getDefault()); }

    void leaveEnd() {
        if (leaveAt < 0) return;
        leaveAt = -1; dep = null; caught = -1;
        if (Motion.on(d.ms.l) && turn > 3) { back.set(turn); rung = Math.min(1, turn / 200); rangAt = Motion.now(); MetroFx.cue(d.ms.l, MetroFx.WAKE); }
        if (d.scrubL != null) d.scrubL.leave(null, -1);
        d.invalidate();
    }

    /** the angle of a time on the leave ring, or -1 when it is off it */
    private float leaveDeg(long t) { float x = (t - System.currentTimeMillis()) / LEAVE_MS; return x < 0 || x > 350 ? -1 : grab + x; }

    private void triangle(Canvas c, float a, float tip, float base, int col) {
        d.path.reset();
        d.path.moveTo(d.px(a, tip * dp), d.py(a, tip * dp));
        d.path.lineTo(d.px(a - 5, base * dp), d.py(a - 5, base * dp));
        d.path.lineTo(d.px(a + 5, base * dp), d.py(a + 5, base * dp));
        d.path.close();
        d.p.setStyle(Paint.Style.FILL); d.p.setColor(col); c.drawPath(d.path, d.p);
    }

    /** the ring as a wire: waves of `amp` dp running round it */
    private void wire(Canvas c, float r, float amp, float t, int col) {
        d.path.reset();
        for (int i = 0; i <= 120; i++) {
            float a = i * 3, x = (float) Math.toRadians(a), rr = (r + amp * (float) (Math.sin(x * 7 - t * 46) * (0.6 + 0.4 * Math.cos(x - Math.toRadians(grab))))) * dp;
            if (i == 0) d.path.moveTo(d.px(a, rr), d.py(a, rr));
            else d.path.lineTo(d.px(a, rr), d.py(a, rr));
        }
        d.p.setStyle(Paint.Style.STROKE); d.p.setStrokeWidth(Math.max(1f, 1.5f * dp)); d.p.setColor(col); c.drawPath(d.path, d.p);
    }

    private void drawLeave(Canvas c, float cx, float cy) {
        Paint p = d.p; long now = System.currentTimeMillis();
        if (leaveAt < 0) {
            if (rangAt >= 0) {
                float t = (Motion.now() - rangAt) / 1000f;
                if (t > 0.8f) rangAt = -1;
                else {
                    wire(c, 76, 6 * rung * (float) Math.exp(-t * 4.2f), t, HomeTimeline.withA(Metro.ACCENT, Math.round(150 * (1 - t / 0.8f))));
                    d.postInvalidateOnAnimation();
                }
            }
            boolean flying = !back.still(0);
            if (flying) { back.to(0, Motion.now()); d.postInvalidateOnAnimation(); }
            if (flying && d.day() && !d.zoom && d.scrubAt < 0 && d.moving == null && beadEv == null) triangle(c, d.degAt(now) + back.v, 57, 50, Metro.ACCENT);
            return;
        }
        p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(34 * dp); p.setColor(0xFF000000); c.drawCircle(cx, cy, 75 * dp, p);
        p.setStrokeWidth(Math.max(1f, dp)); p.setColor(Metro.RULE); c.drawCircle(cx, cy, 76 * dp, p);
        for (int h = 0; h < 6; h++) { float a = grab + h * 60; p.setColor(Metro.DIM); c.drawLine(d.px(a, 72 * dp), d.py(a, 72 * dp), d.px(a, 80 * dp), d.py(a, 80 * dp), p); }
        Depart.In in = dep;
        if (in != null) for (int i = 0; i < in.hrT.length && i < in.hrPop.length; i++) {      // rain: the likelier, the stronger
            long t0 = Math.max(in.hrT[i], now);
            if (in.hrPop[i] < 20 || in.hrT[i] + 3600000L <= t0) continue;
            float a = leaveDeg(t0); if (a < 0) continue;
            d.arc(c, cx, cy, 87, 3, HomeTimeline.withA(HomeData.BLUE, Math.round(Math.min(100, in.hrPop[i]) * 2.4f)), a, Math.min(grab + 350 - a, (in.hrT[i] + 3600000L - t0) / LEAVE_MS));
        }
        for (HomeData.Item e : d.events) {
            if (e.allDay || e.end <= now) continue;
            float a = leaveDeg(Math.max(e.at, now)); if (a < 0) continue;
            d.arc(c, cx, cy, 67, 5, e.col != 0 ? e.col : HomeData.ORANGE, a, Math.min(grab + 350 - a, Math.max(3, (e.end - Math.max(e.at, now)) / LEAVE_MS)));
        }
        d.arc(c, cx, cy, 76, 5, Metro.ACCENT, grab, Math.max(0.5f, turn));                   // the time still here: certain
        if (in != null) {                                                                  // the way: broken, or dots when its length is assumed
            Depart.Out o = Depart.at(in, leaveAt, now);
            float a0 = grab + turn, span = Math.min(350 - turn, (o.arrive - leaveAt) / LEAVE_MS);
            boolean guess = !o.lines.isEmpty() && o.lines.get(0).sure == Sure.GUESS;
            for (float a = 0; a < span; a += guess ? 3 : 5) d.arc(c, cx, cy, 76, 5, HomeTimeline.withA(HomeData.CYAN, guess ? Math.round(200 * (1 - a / span)) + 40 : 0xFF), a0 + a, Math.min(span - a, guess ? 1 : 3));
        }
        for (int i = 0; i < stops.length; i++) {
            float a = grab + stops[i], x = d.px(a, 76 * dp), y = d.py(a, 76 * dp); boolean on = i == caught;
            p.setStyle(Paint.Style.FILL); p.setColor(HomeTimeline.withA(HomeData.ORANGE, on ? 0xFF : 0x99)); c.drawCircle(x, y, (on ? 5.5f : 3) * dp, p);
            if (on) { p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(1.5f * dp); c.drawCircle(x, y, 9 * dp, p); }
        }
        if (caught >= 0) {                                                                  // it holds: the string from the marker to the finger
            p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(1.5f * dp); p.setColor(HomeTimeline.withA(Metro.TEXT, 0x99));
            c.drawLine(d.px(grab + turn, 82 * dp), d.py(grab + turn, 82 * dp), d.px(grab + raw, 96 * dp), d.py(grab + raw, 96 * dp), p);
        }
        triangle(c, grab + turn, 81, 91, caught >= 0 ? HomeData.ORANGE : Metro.ACCENT);
    }

    // ================================================================ an event pulled inward

    HomeData.Item beadEv; ArrayList<Backward.Step> steps; int out; boolean pulling;      // out: how many beads have come
    private Backward.In beadIn; private int tok; private float fx, fy, pulled, away; private long twangAt = -1;
    private final ArrayList<Spring> beads = new ArrayList<Spring>();

    /** the beads out for a pull of so many dp, of n there are */
    static int beads(float dpPulled, int n) { return Math.max(0, Math.min(n, 1 + (int) Math.floor((dpPulled - BEAD0 - BEAD) / BEAD))); }

    void pull(final HomeData.Item e) {
        beadEv = e; steps = null; beadIn = null; out = 0; pulling = true; twangAt = -1; beads.clear();
        final int t0 = ++tok; final HudRenderer.Data hd = HudBus.data;
        d.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS); MetroFx.cue(d.ms.l, MetroFx.KEY);
        Bg.run(new Runnable() { public void run() {
            final Backward.In in;
            try { in = Backward.read(d.ms.l, hd, e); } catch (Throwable t) { Incidents.fail(d.ms.l, "work back", t); return; }
            d.post(new Runnable() { public void run() {
                if (t0 != tok || beadEv == null) return;
                beadIn = in; steps = Backward.steps(in); beads.clear(); for (int i = 0; i < steps.size(); i++) beads.add(new Spring(0, 210, 15));
                come(); d.invalidate();
            } });
        } });
    }

    void pullTo(float x, float y) { fx = x; fy = y; float ex = d.px(mid(), 68 * dp), ey = d.py(mid(), 68 * dp); pulled = (float) Math.hypot(x - ex, y - ey) / dp; come(); d.invalidate(); }

    private float mid() { return (d.degAt(beadEv.at) + d.degAt(Math.max(beadEv.at + 1, Math.min(beadEv.end, d.ringFrom() + d.ringSpan() - 1)))) / 2; }

    /** beads come out, or go back in, with the pull */
    private void come() {
        if (steps == null || !pulling) return;
        int n = beads(pulled, steps.size()); if (n == out) return;
        if (n > out) { d.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK); MetroFx.note(d.ms.l, Math.max(0, 6 - n)); }
        out = n; lend();
    }

    /** the rows for the beads that are out: the last steps before the event */
    private void lend() {
        if (d.scrubL == null || beadIn == null) return;
        ArrayList<HomeData.Row> R = Backward.rows(beadIn, beadEv);
        d.scrubL.lend(new ArrayList<HomeData.Row>(R.subList(steps.size() - out, R.size())));
    }

    void letGo() {
        if (!pulling) return;
        pulling = false; away = pulled; twangAt = Motion.now(); MetroFx.cue(d.ms.l, MetroFx.FOLD);
        if (steps != null && !steps.isEmpty() && out == 0) { done(); return; }                    // hardly pulled: nothing meant
        final int t0 = tok;
        d.postDelayed(new Runnable() { public void run() { if (t0 == tok) done(); } }, 25000);
        lend(); d.invalidate();
    }

    void done() {
        if (beadEv == null) return;
        tok++; beadEv = null; steps = null; beadIn = null; pulling = false; out = 0;
        if (d.scrubL != null) d.scrubL.lend(null);
        if (Fork.on()) forkRows();
        d.invalidate();
    }

    /** the earliest step that is out, or null */
    Backward.Step first() { return steps == null || out == 0 ? null : steps.get(steps.size() - out); }

    private void drawBeads(Canvas c) {
        if (beadEv == null) return;
        Paint p = d.p; long now = Motion.now(); boolean on = Motion.on(d.ms.l);
        float m = mid(), half = Math.max(7, (d.degAt(Math.min(beadEv.end, d.ringFrom() + d.ringSpan() - 1)) - d.degAt(beadEv.at)) / 2 + 6), ex = d.px(m, 68 * dp), ey = d.py(m, 68 * dp), qx = fx, qy = fy;
        boolean string = pulling;
        if (!pulling && twangAt >= 0) {
            float t = (now - twangAt) / 1000f, k = on ? away * 0.5f * (float) (Math.exp(-t * 7) * Math.cos(t * 55)) : 0; string = t < 0.7f && on;
            if (string) {
                float cx = d.cx() - ex, cy = d.cy() - ey, l = (float) Math.hypot(cx, cy);
                qx = ex + cx / l * k * dp;
                qy = ey + cy / l * k * dp;
                d.postInvalidateOnAnimation();
            } else twangAt = -1;
        }
        float ax = d.px(m - half, 68 * dp), ay = d.py(m - half, 68 * dp), bx = d.px(m + half, 68 * dp), by = d.py(m + half, 68 * dp), kx = (ax + bx) / 4 + qx / 2, ky = (ay + by) / 4 + qy / 2;   // the string's own middle
        if (string) {
            d.path.reset(); d.path.moveTo(ax, ay); d.path.quadTo(qx, qy, bx, by); p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(1.8f * dp); p.setColor(HomeData.ORANGE); c.drawPath(d.path, p);
            if (pulling) { p.setStyle(Paint.Style.FILL); c.drawCircle(kx, ky, 5.5f * dp, p); }
        }
        if (steps == null) return;
        for (int i = 0; i < beads.size(); i++) {
            Backward.Step s = steps.get(i); Spring b = beads.get(i); float to = i >= steps.size() - out ? 1 : 0;
            if (on) b.to(to, now); else b.set(to);
            if (!b.still(to)) d.postInvalidateOnAnimation();
            float z = b.v; if (z < 0.02f) continue;
            float a = d.degAt(s.at); if (a < 0) continue;                                    // before the ring's day: in the rows only
            boolean bad = s.wrong != null; int col = bad ? HomeData.RED : s.name.equals("plug in") ? HomeData.GREEN : HomeData.CYAN;
            float r = (59 - Math.max(0, 1 - z) * 30) * dp, q = Math.max(0, Math.min(1, z)), x = kx + (d.px(m + (a - m) * z, r) - kx) * q, y = ky + (d.py(m + (a - m) * z, r) - ky) * q;
            if (bad && to == 1 && on && now - lastPull() < 1500) { x += (float) Math.sin(now / 38.0) * 1.4f * dp; d.postInvalidateOnAnimation(); }   // it won't sit
            if (z > 0.7f) d.arcT(c, 59, 3, HomeTimeline.withA(col, 0x70), s.at, s.end, 360);
            p.setStyle(Paint.Style.FILL); p.setColor(col); c.drawCircle(x, y, 4.2f * Math.min(1.2f, z) * dp, p);
        }
    }
    private long lastPull() { return pulling ? Motion.now() : twangAt >= 0 ? twangAt : 0; }

    // ================================================================ day B

    private boolean lent; private final Spring apart = new Spring(0, 240, 20); private long rippleAt = -1;
    private final HashMap<Long, Spring> places = new HashMap<Long, Spring>();   // where each event is drawn (minutes of the day), on its way to where it is

    void forkRows() {
        if (!Fork.on()) { if (lent && beadEv == null && d.scrubL != null) d.scrubL.lend(null); lent = false; return; }
        final HudRenderer.Data hd = HudBus.data;
        Bg.run(new Runnable() { public void run() {
            final ArrayList<HomeData.Row> R;
            try { R = Fork.rows(d.ms, hd); } catch (Throwable t) { Incidents.fail(d.ms.l, "day b", t); return; }
            d.post(new Runnable() { public void run() { if (Fork.on() && beadEv == null && d.scrubL != null) { lent = true; d.scrubL.lend(R); } } });
        } });
    }
    boolean lent() { return lent; }

    /** a dragged event is let go there: it is drawn from there on, without a jump */
    void put(long id, long at) { place(id, at).set(minute(at)); if (apart.v < 0.1f) MetroFx.joined(d.ms.l); else MetroFx.cue(d.ms.l, MetroFx.TOUCH); }

    /** the fork ended: kept, the ring closes with a ripple; dropped, the events run home by themselves (their places are springs) */
    void ended(boolean kept) { if (kept && Motion.on(d.ms.l)) rippleAt = Motion.now(); if (kept) MetroFx.knock(d.ms.l); else MetroFx.cue(d.ms.l, MetroFx.FOLD); d.invalidate(); }

    private static float minute(long at) { return (at - HomeData.dayStart()) / 60000f; }
    private Spring place(long id, long at) { Spring s = places.get(id); if (s == null) places.put(id, s = new Spring(minute(at), 170, 17)); return s; }

    /** how far an event is drawn from where it is (ms): it runs there when the day changes under it */
    long lag(HomeData.Item e) {
        if (!Fork.on() && places.isEmpty() || e.id == 0 || !Motion.on(d.ms.l)) return 0;
        Spring s = place(e.id, e.at); float to = minute(e.at); s.to(to, Motion.now());
        if (!s.still(to)) { d.postInvalidateOnAnimation(); return Math.round((s.v - to) * 60000.0); }
        if (!Fork.on()) places.remove(e.id);
        return 0;
    }

    /** the inner ring: the day as it is, and the threads to what was moved */
    private void drawApart(Canvas c, float cx, float cy, float sweep) {
        float to = Fork.on() && d.day() ? 1 : 0;
        if (Motion.on(d.ms.l)) apart.to(to, Motion.now()); else apart.set(to);
        if (!apart.still(to)) d.postInvalidateOnAnimation();
        Paint p = d.p; float z = Math.max(0, apart.v);
        if (rippleAt >= 0) {
            float t = (Motion.now() - rippleAt) / 1000f;
            if (t > 0.8f) rippleAt = -1;
            else {
                for (int i = 0; i < 2; i++) {
                    float u = t - i * 0.12f;
                    if (u > 0) {
                        p.setStyle(Paint.Style.STROKE);
                        p.setStrokeWidth(1.5f * dp);
                        p.setColor(HomeTimeline.withA(HomeData.GREEN, Math.round(150 * (1 - t / 0.8f))));
                        c.drawCircle(cx, cy, (68 + u * 80) * dp, p);
                    }
                }
                d.postInvalidateOnAnimation();
            }
        }
        if (z < 0.02f || leaveAt >= 0) return;
        float r = 68 - 11 * z;
        p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(Math.max(1f, dp)); p.setColor(HomeTimeline.withA(Metro.DIM, Math.round(0x66 * Math.min(1, z)))); c.drawCircle(cx, cy, r * dp, p);
        List<HomeData.Item> A = HomeData.events(d.ms.l);
        for (HomeData.Item a : A) {
            if (a.allDay) continue;
            d.arcT(c, r, 3, HomeTimeline.withA(Metro.DIM, Math.round(0xAA * Math.min(1, z))), a.at, a.end, sweep);
            if (!Fork.has(a.id)) continue;
            for (HomeData.Item b : d.events) if (b.id == a.id) {
                float m1 = d.degAt((a.at + a.end) / 2), m2 = d.degAt((b.at + b.end) / 2 + lag(b)); if (m1 < 0 || m2 < 0) break;
                p.setColor(HomeTimeline.withA(b.col != 0 ? b.col : HomeData.ORANGE, 0xB0)); p.setStyle(Paint.Style.FILL);
                int n = Math.max(6, Math.round(Math.abs(m2 - m1) / 3));                         // a dotted thread
                for (int i = 1; i < n; i++) { float u = i / (float) n, an = m1 + (m2 - m1) * u, rr = (r + 2 + (64 - r - 2) * u) * dp; c.drawCircle(d.px(an, rr), d.py(an, rr), 0.9f * dp, p); }
            }
        }
    }

    /** the day ring's other layers make room for the inner ring */
    boolean crowded() { return Fork.on() && d.day(); }

    void draw(Canvas c, float cx, float cy, float sweep) { drawApart(c, cx, cy, sweep); drawLeave(c, cx, cy); drawBeads(c); }
}
