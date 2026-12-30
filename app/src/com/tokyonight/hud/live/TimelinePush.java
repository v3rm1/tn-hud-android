package com.tokyonight.hud.live;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.HapticFeedbackConstants;

import java.util.ArrayList;

/**
 * A card of the timeline held and dragged to another time: it pushes the events after it. The free time between two is a spring
 * down the axis: it takes the push until it is flat, then the next card moves, and is late by what is left over (Knock's sums).
 * The first one with enough room stops the wave. Let go, the dial's question comes up (move it, leave it, try it in day B) with
 * the cards held where they are, and they run to wherever that leaves them. The tasks laid into the free time flow round it meanwhile (flow):
 * each says the hour it would have, as DayPlan will lay it, or that it gives way. HomeTimeline draws the cards, this says where.
 */
final class TimelinePush {
    static final float SCALE = 1.5f;                              // dp a minute, once a gap is flat or there is none
    static final long M = 60000L;

    final HomeTimeline t; private final float dp;
    int from = -1; boolean dragging, asking;                       // the held card's index; it moves; let go, and the question is up
    private int[] chain = {}; private int[] way = {}; private float dy; private Out now;
    private final java.util.HashMap<String, Spring> off = new java.util.HashMap<String, Spring>(); private final java.util.HashMap<String, Long> hit = new java.util.HashMap<String, Long>();

    TimelinePush(HomeTimeline t) { this.t = t; dp = t.getResources().getDisplayMetrics().density; }

    /** minutes the held one is moved; each card's offset (px); how late each is (minutes); how much of the gap before each is used up (0..1) */
    static final class Out { float moved; float[] px, late, flat; }

    /** card 0 dragged by dy px. at, end (ms) and way (minutes from the one before) of it and the events after; top, h: where the cards lie */
    static Out push(long[] at, long[] end, int[] way, float[] top, float[] h, float dy, float dp) {
        int n = at.length; Out o = new Out(); o.px = new float[n]; o.late = new float[n]; o.flat = new float[n];
        float slack = n < 2 ? 0 : Math.max(0, (at[1] - end[0]) / (float) M - way[1]), room = n < 2 ? 0 : Math.max(0, top[1] - top[0] - h[0] - 3 * dp);
        // up to the next card a pixel is worth what makes the spring flat just as the free time runs out
        o.moved = dy <= 0 || slack <= 0 || room <= 0 ? dy / (SCALE * dp) : dy <= room ? slack * dy / room : slack + (dy - room) / (SCALE * dp);
        o.px[0] = dy; float over = Math.max(0, o.moved);
        for (int i = 1; i < n; i++) {
            float s = Math.max(0, (at[i] - end[i - 1]) / (float) M - way[i]), g = Math.max(0, top[i] - top[i - 1] - h[i - 1] - 3 * dp);
            o.flat[i] = over <= 0 ? 0 : s <= 0 ? 1 : Math.min(1, over / s);
            o.late[i] = Math.max(0, over - s);
            o.px[i] = Math.max(0, Math.max(o.px[i - 1] - g, o.late[i] > 0 ? o.late[i] * SCALE * dp : 0));
            over = o.late[i];
        }
        return o;
    }

    /** a card that can be dragged: an event of today still to come */
    boolean can(int i) {
        if (i < 0 || i >= t.items.size() || t.dayOff != 0) return false;
        HomeData.Item e = t.items.get(i);
        return e.kind == HomeData.EVENT && e.id != 0 && !e.allDay && e.at > System.currentTimeMillis();
    }

    void hold(int i) { from = i; dragging = false; dy = 0; }

    void start() {
        ArrayList<Integer> L = new ArrayList<Integer>(); ArrayList<HomeData.Item> E = new ArrayList<HomeData.Item>();
        for (int i = from; i < t.items.size(); i++) { HomeData.Item e = t.items.get(i); if (e.kind == HomeData.EVENT && !e.allDay && e.end > e.at) { L.add(i); E.add(e); } }
        chain = new int[L.size()]; for (int i = 0; i < chain.length; i++) chain[i] = L.get(i);
        way = Knock.ways(t.getContext(), E); dragging = true; hit.clear(); off.clear();
        MetroFx.cue(t.getContext(), MetroFx.KEY);
    }

    void to(float d) {
        dy = Math.max(t.stripH() - t.tops[from], d);
        int n = chain.length; long[] at = new long[n], end = new long[n]; float[] top = new float[n], h = new float[n];
        for (int i = 0; i < n; i++) { HomeData.Item e = t.items.get(chain[i]); at[i] = e.at; end[i] = e.end; top[i] = t.tops[chain[i]]; h[i] = t.hs[chain[i]]; }
        Out was = now; now = push(at, end, way, top, h, dy, dp);
        for (int i = 1; i < n; i++) if (now.late[i] >= 1 && (was == null || was.late.length <= i || was.late[i] < 1)) {
            hit.put(key(chain[i]), Motion.now());
            t.performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK);
            MetroFx.knock(t.getContext());
        }
        if (was != null && step(was.moved) != step(now.moved)) t.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
        HomeDial dl = HomeDial.last == null ? null : HomeDial.last.get(); if (dl != null) dl.shift(t.items.get(from), t.items.get(from).at + step(now.moved) * M);
        t.invalidate();
    }

    static int step(float minutes) { return Math.round(minutes / 5) * 5; }   // five-minute steps

    /** let go: asked what to do with it; the cards stay until that is answered */
    void drop() {
        if (from < 0) return;
        final HomeData.Item e = t.items.get(from); int m = now == null ? 0 : step(now.moved);
        HomeDial dl = HomeDial.last == null ? null : HomeDial.last.get(); long nb = e.at + m * M;
        if (m == 0 || dl == null || nb < System.currentTimeMillis()) { end(); return; }
        dragging = false; asking = true;
        dl.askMove(e, nb, nb + (e.end - e.at), new Runnable() { public void run() { end(); } });
    }

    void end() {
        HomeDial d0 = HomeDial.last == null ? null : HomeDial.last.get();
        if (d0 != null && from >= 0 && from < t.items.size()) d0.shift(t.items.get(from), 0);
        from = -1;
        dragging = asking = false;
        now = null; still();
        MetroFx.cue(t.getContext(), MetroFx.FOLD);
        t.invalidate();
        t.post(new Runnable() { public void run() { t.refresh(true); } });
    }

    // ---- the day gives way
    private long[] flows; private String flowOf = ""; private ArrayList<Doing.Done> did; private Doing.Where where;
    /** when each row would be once the events stand at at[] (their new starts; the others' as they are): tasks laid anew, 0: it gives way */
    long[] flow(long[] at) {
        int n = t.items.size(); StringBuilder k = new StringBuilder(); for (int i = 0; i < n; i++) k.append(t.items.get(i).kind == HomeData.PLAN ? "p" + t.items.get(i).title : at[i] / (5 * M)).append(','); String key = k.toString(); if (key.equals(flowOf) && flows != null && flows.length == n) { long[] r = at.clone(); for (int i = 0; i < n; i++) if (t.items.get(i).kind == HomeData.PLAN) r[i] = flows[i]; return r; }
        ArrayList<HomeData.Item> ev = new ArrayList<HomeData.Item>(); ArrayList<Doing.Want> W = new ArrayList<Doing.Want>(); ArrayList<Integer> who = new ArrayList<Integer>();
        ArrayList<HomeData.Item> P = new ArrayList<HomeData.Item>(); for (HomeData.Item e : t.items) if (e.kind == HomeData.PLAN) P.add(e); for (HomeData.Item e : t.plain.waits) if (e.kind == HomeData.PLAN) P.add(e);                 // those that wait for room take their hours too
        java.util.Collections.sort(P, new java.util.Comparator<HomeData.Item>() { public int compare(HomeData.Item x, HomeData.Item y) { return x.by != y.by ? Long.compare(x.by, y.by) : Long.compare(x.end - x.at, y.end - y.at); } });      // as DayPlan does
        for (HomeData.Item e : P) { W.add(new Doing.Want(e.title, e.end - e.at, e.by > 0 ? e.by : HomeData.dayStart() + 22 * 3600000L)); who.add(t.items.indexOf(e)); }
        for (int i = 0; i < n; i++) { HomeData.Item e = t.items.get(i); if (e.kind == HomeData.EVENT && !e.allDay && e.end > e.at) { HomeData.Item x = new HomeData.Item(); x.at = at[i]; x.end = at[i] + e.till() - e.at; ev.add(x); } }
        if (did == null) { did = Doing.all(t.getContext()); where = did.size() < Doing.LEAST ? null : Doing.where(); }
        long[] s = Doing.pack(DayPlan.gaps(ev, System.currentTimeMillis(), HomeData.dayStart() + 22 * 3600000L), W, did, where), r = at.clone(); for (int i = 0; i < s.length; i++) if (who.get(i) >= 0) r[who.get(i)] = s[i];
        flows = r; flowOf = key; return r;
    }
    void still() { flows = null; flowOf = ""; did = null; where = null; }
    /** what a task says while something is moved: {text, colour, time}, null when it stays */
    static Object[] gives(HomeData.Item e, long at) { return at == e.at ? null : at == 0 ? new Object[]{"gives way", HomeData.RED, e.at} : new Object[]{Depart.span(Math.abs(at - e.at) / M) + (at > e.at ? " later" : " earlier"), HomeData.CYAN, at}; }
    private long[] shifted() { long[] a = new long[t.items.size()]; for (int i = 0; i < a.length; i++) { int c = at(i); a[i] = t.items.get(i).at + (c < 0 || now == null ? 0 : c == 0 ? step(now.moved) * M : Math.round(now.late[c]) * M); } return a; }

    boolean busy() { return from >= 0 && (dragging || asking); }

    private String key(int i) { HomeData.Item e = t.items.get(i); return e.id + ":" + e.title; }
    private int at(int i) { for (int k = 0; k < chain.length; k++) if (chain[k] == i) return k; return -1; }

    /** how far card i is drawn from its place (px) */
    float offset(int i) {
        String k = i < t.items.size() ? key(i) : ""; int c = busy() && now != null ? at(i) : -1; Spring s = off.get(k);
        if (c < 0 && s == null) return 0;
        if (s == null) off.put(k, s = new Spring(0, 300, 25));
        float to = c < 0 ? 0 : now.px[c];
        if (c == 0 && dragging || !Motion.on(t.getContext())) s.set(to); else s.to(to, Motion.now());
        if (!s.still(to)) t.postInvalidateOnAnimation(); else if (c < 0) off.remove(k);
        return s.v;
    }

    /** what card i says while the wave runs: {text, colour, time}, or null for its usual words */
    Object[] says(int i) {
        if (busy() && now != null && i < t.items.size() && t.items.get(i).kind == HomeData.PLAN) return gives(t.items.get(i), flow(shifted())[i]);
        int c = busy() && now != null ? at(i) : -1; if (c < 0) return null;
        HomeData.Item e = t.items.get(i); int m = step(now.moved);
        if (c == 0) return new Object[]{m == 0 ? "where it was" : "moved " + Depart.span(Math.abs(m)) + (m > 0 ? " later" : " earlier"), Metro.ACCENT, e.at + m * M};
        if (now.late[c] >= 1) return new Object[]{"late by " + Depart.span(Math.round(now.late[c])), HomeData.RED, e.at + Math.round(now.late[c]) * M};
        return now.moved > 0 && now.flat[c] > 0 ? new Object[]{"holds", HomeData.GREEN, e.at} : null;
    }

    /** a knocked card's shiver (px) */
    float shiver(int i) {
        if (hit.isEmpty() || i >= t.items.size()) return 0; Long h = hit.get(key(i)); if (h == null) return 0; float q = (Motion.now() - h) / 420f;
        if (q >= 1 || !Motion.on(t.getContext())) return 0;
        t.postInvalidateOnAnimation(); return (float) Math.sin(q * 26) * (1 - q) * 3 * dp;
    }

    /** the springs between the cards, on the axis */
    void springs(Canvas c, float ax, Paint p) {
        if (!busy() || now == null) return;
        for (int k = 1; k < chain.length; k++) {
            float a = t.tops[chain[k - 1]] + t.hs[chain[k - 1]] + offset(chain[k - 1]) + 2 * dp, b = t.tops[chain[k]] + offset(chain[k]) - 2 * dp, f = now.flat[k]; if (b - a < 3 * dp) continue;
            t.path.reset(); int n = 8;
            for (int i = 0; i <= n; i++) {
                float y = a + (b - a) * i / n, x = ax + (i == 0 || i == n ? 0 : (i % 2 == 0 ? -1 : 1) * (4 + 6 * f) * dp);
                if (i == 0) t.path.moveTo(x, y);
                else t.path.lineTo(x, y);
            }
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(1.5f * dp);
            p.setColor(f >= 1 ? HomeData.RED : f > 0.5f ? HomeData.ORANGE : HomeTimeline.withA(HomeData.GREEN, 0xCC));
            c.drawPath(t.path, p);
        }
    }
}
