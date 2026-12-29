package com.tokyonight.hud.live;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.ViewConfiguration;

import java.util.ArrayList;
import java.util.Locale;

/**
 * The home's ring: the whole day, noon on top and midnight at the foot, coloured by the hour as the day's thread is (DayThread), what
 * is over dim, the events thicker stretches, a mark at now; inside, the time and one line for the view (the next event; the weather;
 * the condition). Now and then a light runs round from now to the day's end and goes on down the thread (DayThread.glow).
 *
 * A drag along the ring scrubs the day, and the timeline and the rows follow; past midnight it is the next day or the one before. A tap
 * on an event opens it, a hold picks it up (near an end: that end), a hold on free time plans the gap. In WORLD the drag shows the sky
 * of that hour. Two fingers spread: the next six hours. The mark at now dragged round asks "what if I leave then" (Depart); an event
 * pulled inward, what comes before it (Backward); Fork: day B (all DialPlans). The centre: a tap opens what it says, a hold listens, a
 * sideways swipe steps the next three events, down dismisses the one shown, up asks what could be done now (Decide).
 */
final class HomeDial extends HomeView {
    final MetroStart ms;
    final float dp, sd;
    final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    final android.text.TextPaint tp = new android.text.TextPaint(Paint.ANTI_ALIAS_FLAG);   // a TextPaint, so ellipsizing needs no copy each frame
    final Path path = new Path();
    final RectF r = new RectF();
    HomeViews.Prof prof = new HomeViews.Prof();
    ArrayList<HomeData.Item> events = new ArrayList<HomeData.Item>();
    int mode;                                                    // the gesture: 0 none, 2 scrub, 4 centre, 5 none of them, 6 an event moved, 11 the sky, 12 the leave marker, 14 work back
    int shownView = -1;
    float x0, y0;
    long scrubAt = -1;                                           // the time scrubbed to (ms of the day), or -1 for now
    int scrubDay, lastQ = -1;                                    // past midnight on the ring: tomorrow (1), yesterday (-1), up to a week
    ArrayList<HomeData.Item> offEvents;                          // that day's events while scrubbing another day

    ArrayList<HomeData.Item> ringEvents() {
        if (zoom) { ArrayList<HomeData.Item> L = new ArrayList<HomeData.Item>(events); L.addAll(tomorrow); return L; }   // the next six hours may run into tomorrow
        return scrubDay != 0 && offEvents != null ? offEvents : events;
    }

    // ---- the day ring's clock: the whole day (or the scrubbed day), or zoomed into the next six hours
    long ringFrom() { float q = near(); return zoom ? zoomFrom : q > 0 ? Ripe.ring(q, HomeData.dayAt(0), hourTo, System.currentTimeMillis())[0] : HomeData.dayAt(scrubDay); }
    long ringSpan() { float q = near(); return zoom ? ZOOM : q > 0 ? Ripe.ring(q, HomeData.dayAt(0), hourTo, System.currentTimeMillis())[1] : 86400000L; }
    // ---- the last hour (Ripe.hour): the ring turns into the hour before something begins or you have to leave, that moment on top; a touch on it brings the day back for a minute
    private long hourTo, wholeUntil; private boolean hourLeave; private final Spring hour = new Spring(0, 60, 15);
    private float near() { return zoom || scrubAt >= 0 || moving != null || hourTo == 0 ? 0 : Math.max(0, Math.min(1, hour.v)); }
    private boolean wantHour(long now) { return hourTo > now && !zoom && day() && mode == 0 && scrubAt < 0 && moving == null && !Fork.on() && !plans.crowded() && plans.leaveAt < 0 && plans.beadEv == null && android.os.SystemClock.uptimeMillis() > wholeUntil; }
    private void readHour(long now) {
        long leave = 0; long[] starts = new long[events.size()];
        if (Prefs.of(ms.l).getBoolean("dlHour", true)) {
            for (int i = 0; i < starts.length; i++) if (!events.get(i).allDay) starts[i] = events.get(i).at;
            Moments.Leave lv = Moments.leave(ms.l, HudBus.data, false);
            if (lv != null) leave = lv.by;
        }
        long to = Ripe.hour(leave, starts, now);
        if (to != 0 || hour.v < 0.01f) hourTo = to;
        else if (hourTo > now) hourTo = now;                       // moved away: back to the day
        hourLeave = to != 0 && to == leave;
    }
    /** the angle of a time on the day ring (degrees clockwise from the top), or -1 when it isn't on it */
    float degAt(long t) { long d = t - ringFrom(); return d < 0 || d >= ringSpan() ? -1 : d * 360f / ringSpan(); }
    /** the time at an angle of the day ring */
    long timeAt(float a) { return ringFrom() + Math.round(a / 360.0 * ringSpan()); }
    /** an interval drawn on a ring (radius, width in dp), clipped to the ring's span and to how far the boot has swept */
    void arcT(Canvas c, float rad, float width, int col, long t0, long t1, float sweep) {
        long a = ringFrom(), b = a + ringSpan();
        t0 = Math.max(t0, a); t1 = Math.min(t1, b);
        if (t1 <= t0) return;
        float s0 = (t0 - a) * 360f / ringSpan(), s1 = Math.min(sweep, (t1 - a) * 360f / ringSpan());
        if (s1 > s0) arc(c, cx(), cy(), rad, width, col, s0, Math.max(1.5f, s1 - s0));
    }
    /** a tick across a ring at a time, from r0 to r1 (dp) */
    void tickT(Canvas c, long t, float r0, float r1, int col, float width, float sweep) {
        float a = degAt(t);
        if (a < 0 || a > sweep) return;
        p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(Math.max(1.5f, width * dp)); p.setColor(col);
        c.drawLine(px(a, r0 * dp), py(a, r0 * dp), px(a, r1 * dp), py(a, r1 * dp), p);
    }

    String dayWord() {
        if (scrubDay == 0) return "today";
        if (scrubDay == 1) return "tomorrow";
        if (scrubDay == -1) return "yesterday";
        return new java.text.SimpleDateFormat("EEE d MMM", Locale.UK).format(new java.util.Date(HomeData.dayAt(scrubDay)));
    }
    int lastTick = -1;
    boolean moved, longDone;                                      // longDone: a hold acted, the rest of the gesture is spent
    String sig = "";
    ArrayList<String[]> cooks = new ArrayList<String[]>();        // Kitchen's cues ahead (timers, dinner steps, ferment checks), read each second
    long cooksAt;
    long bootSeen = -1;

    interface Scrub {
        void at(long dayMs, int day);                            // the time scrubbed to (ms of the day, the day from today), or -1 on lifting
        void leave(Depart.In in, long at);                       // the leave marker at a time (in: null while it is read), or -1 when it is let go
        void lend(ArrayList<HomeData.Row> rows);                 // rows in place of the usual ones (null: the usual again)
    }
    Scrub scrubL;
    HomeData.Item moving; long moveBegin = -1, moveEnd = -1, grabOff;   // an event held on the day ring, dragged to moveBegin..moveEnd
    int moveEdge;                                                // what the drag changes: 0 the whole event, -1 its start, 1 its end
    boolean zoom; long zoomFrom;                                 // the day ring shows the next six hours (two fingers spread)
    static final long ZOOM = 6 * 3600000L;
    float spread0; boolean pinching; private long twoAt;
    ArrayList<HomeData.Item> tomorrow = new ArrayList<HomeData.Item>(); long tomorrowRead;
    long plugByC = -1;                                           // when to plug in by, if the charge runs out before bed
    int heroIdx;                                                  // which of the next three events the centre shows (sideways swipes)
    long clashRead;
    final java.util.HashSet<Long> conflictIds = new java.util.HashSet<Long>();
    final DialA11y a11y = new DialA11y(this);
    DialSky.Snap worldSnap;
    long schedAt = -1, schedUntil; final RectF schedPill = new RectF();
    final DialPlans plans = new DialPlans(this);                 // the leave marker, work back, day B

    boolean nearHand(float a) {
        float h = degAt(System.currentTimeMillis()), df = Math.abs(a - h) % 360;
        return h >= 0 && !zoom && scrubDay == 0 && day() && Math.min(df, 360 - df) <= 12;
    }

    final Runnable dayHold = new Runnable() { public void run() {
        if (mode != 2 && mode != 12 || moved) return;
        longDone = true;
        float a = angleOf(x0, y0);
        HomeData.Item e = eventAt(a);
        performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
        if (e != null && e.id != 0) {                                  // picked up: drag it round the ring
            moving = e; moveBegin = e.at; moveEnd = e.end;
            long t = timeAt(a), len = e.end - e.at, edge = Math.max(8 * 60000L, len / 5);
            moveEdge = len >= 30 * 60000L && t - e.at < edge ? -1 : len >= 30 * 60000L && e.end - t < edge ? 1 : 0;   // near an end: that end
            grabOff = t - e.at;                                                  // the finger's place on it
            mode = 6; invalidate();
        } else planAt(a);
    } };
    boolean centreLong;
    final Runnable centreHold = new Runnable() { public void run() {
        if (mode != 4 || moved) return;
        centreLong = true; performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
        try { ms.l.startActivity(AskAct.open(ms.l, "listen", null)); } catch (Throwable ignored) { }
    } };

    HomeDial(MetroStart ms) {
        super(ms.l);
        this.ms = ms;
        last = new java.lang.ref.WeakReference<HomeDial>(this);
        dp = ms.dp; sd = ms.sd;
        tp.setTypeface(MetroShade.mono(ms.l));
        setClickable(true);
        refresh(true);
    }

    static final float TALL = 244, BIG = 1.52f, APART = 1.3f;     // its height; how much larger than reckoned (68 dp) the ring is drawn, and with the plans' own rings round it
    final Spring grown = new Spring(BIG, 190, 21);

    float cx() { return (getWidth() - (getParent() instanceof Threaded ? ((Threaded) getParent()).getPaddingLeft() : 0)) / 2f; }   // the middle of the page, not of what the thread leaves
    float cy() { return TALL / 2 * dp; }
    /** the ring is the day's (in WORLD the sky's) */
    boolean day() { return shownView != HomeViews.WORLD; }
    /** the ring stands with noon on top; zoomed, the six hours begin there */
    private float turn() { return zoom ? 0 : 180 * (1 - near()); }

    /** a new alert: one thin ring outward from the centre, one tick, and the thread plucked where it begins */
    void ping(int col) {
        if (!Motion.on(ms.l)) return;
        pingAt = Motion.now(); pingCol = col; performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK); MetroFx.cue(ms.l, MetroFx.PING);
        if (getParent() instanceof Threaded) ((Threaded) getParent()).pluck(getBottom()); invalidate();
    }
    private long pingAt = -1; private int pingCol;

    // ================================================================ data

    @Override void refresh(boolean force) {
        HudRenderer.Data d = HudBus.data;
        int view = HomeViews.of(ms.l);
        HomeViews.Prof pr = HomeViews.prof(ms.l, ms, d, view);
        ArrayList<HomeData.Item> E = new ArrayList<HomeData.Item>(HomeData.events(ms.l));
        if (Fork.on()) E = Fork.day(E);
        StringBuilder b = new StringBuilder();
        b.append(Fork.on()).append(Fork.count());
        b.append(view).append('#').append(pr.big).append(pr.label).append(pr.sub);
        for (int i = 0; i < 5; i++) { b.append(pr.keys[i]).append(pr.vals[i]).append(pr.decks.get(i).size()); for (Object[] ln : pr.decks.get(i)) b.append(ln[0]); }
        for (HomeData.Item e : E) b.append(e.at / 60000).append(e.title).append(';');
        b.append(System.currentTimeMillis() / 60000);
        String s = b.toString();
        if (!force && s.equals(sig)) return;
        sig = s; prof = pr; events = E; ms.words();
        if (Fork.on() || plans.lent()) plans.forkRows();
        if (view != shownView) { zoom = false; heroIdx = 0; }
        readHour(System.currentTimeMillis());
        long now = System.currentTimeMillis(), left = d == null || d.charging ? -1 : HomeOne.emptyIn(ms.l, d);
        plugByC = left > 0 && now + left < Learn.bedtime(ms.l, HomeData.dayStart()) && NowPick.soon(d.battery, left) ? now + left - 30 * 60000L : -1;
        zoomFrom = now / 900000L * 900000L;
        if (now - tomorrowRead > 300000L) { tomorrowRead = now; try { tomorrow = HomeData.eventsOn(ms.l, HomeData.dayAt(1)); } catch (Throwable t) { tomorrow = new ArrayList<HomeData.Item>(); } }
        if (now - clashRead > 120000L) {
            clashRead = now; conflictIds.clear();
            try {
                for (HomeData.Item it : HomeData.day(ms.l, ms, d)) if (it.kind == HomeData.EVENT && it.due && it.col == HomeData.RED && it.id != 0) conflictIds.add(it.id);
            } catch (Throwable t) {
                Incidents.fail(ms.l, "dial", t);
            }
        }
        if (view != shownView) { if (shownView >= 0 && Motion.on(ms.l)) MetroFx.cue(ms.l, MetroFx.WIPE); shownView = view; scrubAt = -1; }
        invalidate();
    }

    // ================================================================ drawing

    @Override protected void onMeasure(int ws, int hs0) {
        setMeasuredDimension(MeasureSpec.getSize(ws), Math.round(TALL * dp));
    }

    /** a position on a ring: angle in degrees clockwise from midnight */
    float px(float a, float rad) { return cx() + rad * (float) Math.sin(Math.toRadians(a + turn())); }
    float py(float a, float rad) { return cy() - rad * (float) Math.cos(Math.toRadians(a + turn())); }

    private final DayRing ring = new DayRing(); private final Flowing flowing = new Flowing();
    private void stretch(Canvas c, float width, int alpha, int col, long t0, long t1, float sweep) { ring.stretch(c, p, width, alpha, col, t0, t1, sweep); }

    /** the ring at rest and scrubbed: the day, its events, now */
    private void drawDay(Canvas c, long now, float sweep) {
        boolean other = scrubAt >= 0 || zoom; long a = ringFrom(), b = a + ringSpan(); ring.at(cx(), cy(), 68 * dp, dp, a, b - a, turn());
        if (other) stretch(c, 1.2f, 0xC0, 0, a, b, sweep); else { boolean fine = near() == 0 && day() && ring.grain(c, p, now, sweep); stretch(c, 1, fine ? 0x28 : 0x50, 0, a, now, sweep); stretch(c, 1.2f, 0xFF, 0, now, b, sweep); }
        Ahead.Plays pl = other || !day() || plans.crowded() || shownView != HomeViews.NOW || !Ghosts.on(ms.l) ? null : Forecast.plays();
        if (pl != null) {                                                          // where the plays leave: narrow and bright for a habit, wide and faint when it is open
            float[] g = pl.glow();
            for (int i = 0; i < g.length * 5; i++) {                               // two minutes a piece, from the middle of one ten to the next: no steps
                int k = i / 5; float q = i % 5 / 5f, v = g[k] * (1 - q) + (k + 1 < g.length ? g[k + 1] : 0) * q; long t = pl.now + 300000L + i * 120000L;
                if (v >= 0.01f && t >= now && t < b) arcT(c, 73, 1.8f, HomeTimeline.withA(DayThread.ink(DayThread.hour(t)), Math.round(255 * Math.min(1, 2.4f * v))), t, t + 130000L, sweep);
            }
        }
        HomeData.Item next = LockClean.next(events, now);
        if (day() || plans.crowded()) for (HomeData.Item e : other ? ringEvents() : events) {
            if (e.allDay) continue;
            boolean mine = e.id != 0 && e.id == shiftId && shiftAt > 0;
            long lag = other ? 0 : mine ? shiftAt - e.at : plans.lag(e), end = lag + Math.max(e.end, e.at + 16 * 60000L * ringSpan() / 86400000L);
            int col = conflictIds.contains(e.id) ? HomeData.RED : Look.calm > 0.05f && !other && next != null && e != next && e.end > now ? Look.calm(DayThread.hue(DayThread.hour(e.at)), Look.calm) : 0;
            float g = e.id != 0 && e.id == glowId ? glow : 0;
            if (e == moving) stretch(c, 3.6f, 0x40, col, e.at, end, sweep);
            else if (other) stretch(c, 3.6f, 0xFF, col, e.at, end, sweep);
            else ring.event(c, p, 3.6f + 2.4f * g, e.at + lag, end, now, col, sweep);
            int[] over = e == moving || end <= now || other ? null : Lengths.of(ms.l, e.title);
            if (over != null && over[over.length - 1 - over.length / 5] - over[over.length / 5] >= 8) ring.fray(c, p, end, over, col, sweep);          // it varies: the end frays
            else if (e.likely > e.end && e.likely > now && e != moving) stretch(c, 1.4f, 0xC0, col == 0 ? Metro.TEXT : col, end, lag + e.likely, sweep);      // as long as it usually takes
            if (g > 0.02f) stretch(c, 1 + 1.4f * g, Math.round(200 * g), 0xFFFFFFFF, e.at + lag, end, sweep);
        }
        if (scrubAt >= 0 && scrubDay == 0 && !zoom && day() && HomeData.dayStart() + scrubAt > now) {      // into the hours to come: when you were out on the days most like this one
            java.util.ArrayList<java.util.ArrayList<long[]>> G = Alike.ghosts(ms.l, new Runnable() { public void run() { postInvalidate(); } });
            for (int i = 0; i < G.size(); i++) for (long[] s : G.get(i)) arcT(c, 63.5f - 2.5f * i, 1, HomeTimeline.withA(Metro.SUB, 0xB0 - 0x28 * i), a + s[0], a + s[1], 360);
        }
        if (!other && day() && near() == 0) for (long[] g : usable(now)) arcT(c, 63.5f, 1.3f, HomeTimeline.withA(HudFrame.TEAL, 0xB0), g[0], g[1], sweep);           // inside: the time that is really free
        if (may1 > may0 && day() && !other) for (long s = may0; s < may1; s += 12 * 60000L) arcT(c, 68, 5, Metro.TEXT, s, Math.min(may1, s + 7 * 60000L), sweep);
        if (scrubAt >= 0) tickT(c, HomeData.dayAt(scrubDay) + scrubAt, 61, 75, Metro.TEXT, 1.4f, 360);
        else if (moving == null) tickT(c, zoom ? zoomFrom : near() > 0.99f && Motion.on(ms.l) ? Travel.beat(now) : now, 62.5f, 73.5f, Metro.TEXT, 1.4f, sweep);
    }

    private static long may0, may1;
    /** an event you think about (NewEvent): broken on the ring while its sheet is open; 0: none */
    static void maybe(long a, long b) { may0 = a; may1 = b; HomeDial d = last == null ? null : last.get(); if (d != null) d.postInvalidate(); }
    private ArrayList<long[]> free = new ArrayList<long[]>(); private long freeAt;
    /** free time between the events ahead less the ways and what they usually run over (Answers.usable); none on a day without events ahead */
    private ArrayList<long[]> usable(long now) {
        if (now - freeAt < 30000L) return free;
        freeAt = now; free = new ArrayList<long[]>(); if (!Prefs.of(ms.l).getBoolean("dlFree", true)) return free;
        ArrayList<HomeData.Item> L = new ArrayList<HomeData.Item>(); for (HomeData.Item e : events) if (!e.allDay && e.end > e.at && e.end > now) L.add(e);
        boolean ahead = false; for (HomeData.Item e : L) ahead |= e.at > now; if (!ahead) return free;
        int n = L.size(); long[] at = new long[n], end = new long[n]; int[] way = new int[n], over = new int[n]; Odds.Day d = Odds.day;
        for (int i = 0; i < n; i++) { HomeData.Item e = L.get(i); at[i] = e.at; end[i] = e.end; over[i] = (int) Math.max(0, (e.likely - e.end) / 60000L); if (d != null) for (int k = 0; k < d.id.length; k++) if (d.id[k] == e.id && d.at[k] == e.at) way[i] = d.way[k]; }
        long bed = Math.min(Learn.bedtime(ms.l, HomeData.dayStart()), HomeData.dayAt(1)); return free = Answers.usable(at, end, way, over, now, bed);
    }

    // ---- the rows and the ring answer each other
    private long shiftId, shiftAt, glowId; private float glow; private boolean glowing, followed; private String shiftName = "";
    /** a row's event dragged to a time (0: let go) */
    void shift(HomeData.Item e, long at) { shiftId = e.id; shiftAt = at; shiftName = e.title; invalidate(); }
    /** a row touched (0: let go): its stretch lights up */
    void glance(long id) { if (id != 0) glowId = id; glowing = id != 0; invalidate(); }
    private HomeTimeline rows() { return ms.homeView instanceof HomeTimeline ? (HomeTimeline) ms.homeView : null; }
    private void answer() {
        float to = glowing ? 1 : 0; if (Math.abs(glow - to) > 0.02f) { glow += (to - glow) * 0.22f; postInvalidateOnAnimation(); } else glow = to;
        if (moving != null || followed) { followed = moving != null; HomeTimeline t = rows(); if (t != null) t.invalidate(); }        // the row goes along
    }

    /** the light that runs from now to the day's end, and on down the thread */
    private void drawLight(Canvas c, long now) {
        if (!(getParent() instanceof Threaded) || mode != 0 || scrubAt >= 0 || zoom || near() > 0 || !Motion.on(ms.l)) return;
        float alive = ((Threaded) getParent()).thread.alive(Motion.now()); if (alive <= 0) return;
        float g = DayThread.glow(Motion.now(), ((Threaded) getParent()).thread.near, true); if (g < 0) { postInvalidateDelayed(120); return; }
        ring.light(c, p, now, g, alive);
        postInvalidateDelayed(24);
    }

    @Override protected void onDraw(Canvas c) {
        if (DialGuide.draw(this, c, cy())) return;
        float cx = cx(), cy = cy(), sweep = Motion.bootAt == ms.switchedAt ? 360 : Motion.boot(160, 650) * 360f; long now = System.currentTimeMillis();
        if (Motion.booting()) postInvalidateOnAnimation();
        if (Motion.bootAt >= 0 && Motion.bootAt != bootSeen && Motion.booting()) { bootSeen = Motion.bootAt; MetroFx.cue(ms.l, MetroFx.WAKE); }
        float to = plans.leaveAt >= 0 || plans.beadEv != null || plans.crowded() ? APART : BIG; if (Motion.on(ms.l)) grown.to(to, Motion.now()); else grown.set(to);
        if (!grown.still(to)) postInvalidateOnAnimation();
        float wide = wantHour(now) ? 1 : 0; if (Motion.on(ms.l)) hour.to(wide, Motion.now()); else hour.set(wide);
        if (!hour.still(wide)) postInvalidateOnAnimation(); else if (wide == 0 && hourTo <= now) hourTo = 0;
        if (wide == 0 && hourTo > now) postInvalidateDelayed(Math.max(200, wholeUntil - android.os.SystemClock.uptimeMillis() + 50));
        c.save(); c.scale(grown.v, grown.v, cx, cy);
        if (pingAt >= 0) {                                                         // a new alert: one ring outward
            float pq = Motion.clamp((Motion.now() - pingAt) / 700f);
            if (pq >= 1) pingAt = -1;
            else {
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeWidth(Math.max(1f, dp));
                p.setColor(HomeTimeline.withA(pingCol, Math.round(255 * (1 - pq))));
                c.drawCircle(cx, cy, (20 + 58 * Motion.out(pq)) * dp, p);
                postInvalidateOnAnimation();
            }
        }
        if (near() > 0.99f && now % 60000L < 700 && Motion.on(ms.l)) postInvalidateOnAnimation();             // the mark steps on, as a hand does
        answer(); drawDay(c, now, sweep); drawLight(c, now);
        if (day() && !zoom && scrubDay == 0 && !plans.crowded()) cookClock(c, sweep);
        if (moving != null) arcT(c, 68, 7, HomeTimeline.withA(Metro.ACCENT, 0x90), moveBegin, moveEnd, 360);      // the event being moved or stretched: where it would go
        plans.draw(c, cx, cy, sweep);
        if (worldSnap != null) tickT(c, worldSnap.at >= HomeData.dayAt(1) ? worldSnap.at - 86400000L : worldSnap.at, 61, 75, worldSnap.tint, 1.4f, 360);      // the sky's hour, in its colour
        c.restore();
        if (zoom) {
            tp.setTypeface(MetroShade.regular);
            tp.setTextAlign(Paint.Align.CENTER);
            tp.setTextSize(12 * sd);
            tp.setColor(Metro.DIM);
            for (long h = (zoomFrom / 3600000L + 1) * 3600000L; h < zoomFrom + ZOOM; h += 3600000L) c.drawText(Day.hm(h).substring(0, 2), px(degAt(h), 58 * grown.v * dp), py(degAt(h), 58 * grown.v * dp) + 4 * dp, tp);
        }
        if (near() > 0.6f) {                                                        // how many minutes are left, at each quarter
            tp.setTypeface(MetroShade.regular);
            tp.setTextAlign(Paint.Align.CENTER);
            tp.setTextSize(12 * sd);
            tp.setColor(HomeTimeline.withA(Metro.DIM, Math.round(255 * (near() - 0.6f) / 0.4f)));
            for (int m = 15; m < 60; m += 15) { float a = degAt(hourTo - m * 60000L); if (a >= 0) c.drawText(String.valueOf(m), px(a, 58 * grown.v * dp), py(a, 58 * grown.v * dp) + 4 * dp, tp); }
        }
        drawCentre(c, cx, cy, now);
        Motion.pace(this, mode == 0 && !glowing && pingAt < 0 && grown.still(to) && hour.still(wide) && !Motion.booting() ? Motion.RUN : 0);
        postInvalidateDelayed(60000L - now % 60000L + 50);
    }

    /** what the ring holds: a word, the time, a line */
    private void drawCentre(Canvas c, float cx, float cy, long now) {
        String label = "", big = Day.hm(now), sub; boolean busy = true;
        if (plans.leaveAt >= 0) {
            long in = (plans.leaveAt - now + 30000L) / 60000L;
            label = in <= 0 ? "leave now" : "leave in " + Depart.span(in); big = Day.hm(plans.leaveAt);
            sub = plans.dep == null ? "\u2026" : plans.caught >= 0 ? Calm.say(plans.stopName()) : "there " + Day.hm(Depart.at(plans.dep, plans.leaveAt, now).arrive);
        } else if (plans.beadEv != null) {
            Backward.Step b = plans.first();
            label = plans.steps == null ? "working back" : plans.steps.isEmpty() ? "nothing before" : b == null ? "pull" : Calm.say(b.name) + (b.wrong != null ? " doesn't fit" : " by");
            big = Day.hm(b == null ? plans.beadEv.at : b.at); sub = "for " + plans.beadEv.title;
        } else if (worldSnap != null) { label = said != null ? said : Calm.say(worldSnap.phase); big = Day.hm(worldSnap.at); sub = Calm.say(worldSnap.detail()); }
        else if (scrubAt >= 0) {
            HomeData.Item next = null; long at = HomeData.dayAt(scrubDay) + scrubAt; for (HomeData.Item e : ringEvents()) if (!e.allDay && e.at >= at) { next = e; break; }
            label = said != null ? said : dayWord(); big = Day.hm(at); sub = next == null ? "nothing after" : next.title + " " + Day.hm(next.at);
        } else if (moving != null) {
            label = moveEdge == 0 ? "move" : moveEdge < 0 ? "start" : "end"; big = Day.hm(moveEdge > 0 ? moveEnd : moveBegin);
            sub = (moveEdge > 0 ? "from " + Day.hm(moveBegin) : "until " + Day.hm(moveEnd)) + ", " + moving.title;
        } else if (Fork.on() && day()) { int n = Fork.count(); label = "day B"; sub = n == 0 ? "drag an event" : n + (n == 1 ? " event moved" : " events moved"); }
        else if (told != null) sub = told;
        else if (shiftAt > 0) sub = shiftName + " " + Day.hm(shiftAt);
        else { busy = false; sub = zoom ? "the next six hours" : hourLeave && near() > 0.5f ? "leave in " + Depart.span((hourTo - now + 59999L) / 60000L) : says(now); }
        heard = (label.isEmpty() ? "" : label + ". ") + big + ". " + sub;                // what TalkBack reads for the centre
        float wide = 2 * 60 * grown.v * dp, k = Math.min(1, grown.v / BIG);
        tp.setTextAlign(Paint.Align.CENTER);
        tp.setTypeface(Look.clock(ms.l));
        tp.setTextSize(52 * sd * k);
        while (tp.measureText(big) > wide - 16 * dp && tp.getTextSize() > 24 * dp) tp.setTextSize(tp.getTextSize() * 0.94f);
        float cap = tp.getTextSize() * 0.71f, base = cy + cap / 2 - 6 * dp; tp.setColor(busy ? Metro.TEXT : DayThread.ink(DayThread.hour(now))); if (flowing.draw(c, tp, big, cx, base, busy || Motion.booting() || !Motion.on(ms.l))) postInvalidateOnAnimation();
        tp.setTypeface(MetroShade.regular);
        tp.setTextSize(13 * sd);
        if (!label.isEmpty()) { tp.setColor(Metro.ACCENT); c.drawText(Metro.shrink(tp, label, wide * 0.74f), cx, base - cap - 12 * dp, tp); }
        tp.setTextSize(13 * sd); tp.setColor(busy ? Metro.TEXT : Metro.SUB); c.drawText(Metro.shrink(tp, sub, wide * 0.82f), cx, base + 27 * dp, tp);
        drawAdd(c, cx, base + 54 * dp);
    }

    /** what a tap on the middle does: joins the meeting that is on, else opens what the line says */
    Runnable opens() {
        if (shownView == HomeViews.WORLD || shownView == HomeViews.OPS) return prof.open;
        final HomeData.Item mg = MeetingGuard.imminent(events, System.currentTimeMillis()); if (mg != null) return new Runnable() { public void run() { MeetingGuard.joinAndQuiet(ms.l, mg); } };
        ArrayList<HomeData.Item> up = upcoming(); return up.isEmpty() ? null : up.get(Math.min(heroIdx, up.size() - 1)).open;
    }

    String told;                                                  // the line while something else has the thread (HomeApps), or null

    /** the view's line, at rest */
    private String says(long now) {
        if (shownView == HomeViews.WORLD) return prof.big + (prof.label.isEmpty() || prof.label.equals("--") ? "" : " " + prof.label.toLowerCase(Locale.getDefault()));
        if (shownView == HomeViews.OPS) return "condition " + prof.sub.toLowerCase(Locale.getDefault());
        HomeData.Item mg = MeetingGuard.imminent(events, now); if (mg != null) return "join " + mg.title;
        ArrayList<HomeData.Item> up = upcoming(); if (up.isEmpty()) return HomeData.topMoment != null ? Calm.say(HomeData.topMoment) : "nothing next";
        HomeData.Item e = up.get(Math.min(heroIdx, up.size() - 1)); return e.at > now ? e.title + " in " + Depart.span((e.at - now + 59999L) / 60000L) : e.title + " until " + Day.hm(e.end);
    }

    /** for a few seconds after lifting from a scrub: "add at 15:30" */
    private void drawAdd(Canvas c, float cx, float base) {
        schedPill.setEmpty(); long up = android.os.SystemClock.uptimeMillis(); if (schedAt <= 0 || up >= schedUntil || scrubAt >= 0 || mode != 0) return;
        postInvalidateDelayed(Math.min(500L, schedUntil - up + 20)); String s = "add at " + Day.hm(schedAt); tp.setTextSize(14 * sd); tp.setColor(Metro.ACCENT); c.drawText(s, cx, base, tp);
        float w = tp.measureText(s) / 2 + 14 * dp; schedPill.set(cx - w, base - 24 * dp, cx + w, base + 16 * dp);
    }

    /** quick schedule menu at the scrubbed time: event, task, or alarm */
    void openSchedAt(final long t) {
        final android.content.Context c = ms.l;
        String hm = Day.hm(t);
        new Glass(c, true, null).list("Schedule at " + hm, "DIAL", new String[]{"New event at " + hm, "Add task due " + hm, "Set alarm for " + hm, "Something to see: say what", "The phone lasts until " + hm}, -1, new Glass.Pick() { public void on(int w) {
            if (w == 0) NewEvent.show(ms, HomeDial.this, t);
            else if (w == 1) {
                final android.widget.EditText et = ms.l.glass().field("");
                et.setHint("task"); et.setSingleLine(true); Metro.shrinkable(et);
                android.app.Dialog d = ms.l.glass().sheet("Task due " + Day.hm(t), "TASK", ms.l.glass().padded(et), new String[]{"Cancel", "Add"}, new Glass.Pick() { public void on(int k) {
                    String s = et.getText().toString().trim();
                    if (k == 1 && !s.isEmpty()) { Tasks.add(c, s, t); if (ms.homeView != null) ms.homeView.refresh(true); Metro.toast(c, "Task added"); }
                } });
                if (d.getWindow() != null) d.getWindow().setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE);
                d.show();
            } else if (w == 3) Said.ask(ms, null); else if (w == 4) { if (t > System.currentTimeMillis()) LastUntil.say(ms, t); }
            else if (w == 2) {
                java.util.Calendar cal = java.util.Calendar.getInstance(); cal.setTimeInMillis(t);
                android.content.Intent i = new android.content.Intent(android.provider.AlarmClock.ACTION_SET_ALARM)
                        .putExtra(android.provider.AlarmClock.EXTRA_HOUR, cal.get(java.util.Calendar.HOUR_OF_DAY))
                        .putExtra(android.provider.AlarmClock.EXTRA_MINUTES, cal.get(java.util.Calendar.MINUTE))
                        .putExtra(android.provider.AlarmClock.EXTRA_SKIP_UI, true)
                        .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK);
                try { c.startActivity(i); Metro.toast(c, "Alarm set for " + Day.hm(t)); } catch (Throwable x) { Metro.toast(c, "No clock app"); }
            }
        } }).show();
    }

    static java.lang.ref.WeakReference<HomeDial> last;
    static void showGuide() { DialGuide.show(); }

    /** the kitchen on the day ring: each running timer, dinner step and ferment check is an arc from now to when it rings, just inside the
     *  day track, with a tick at the end (a timer cyan, a dinner step green, a ferment violet), so the oven, the rice and the rest read as
     *  one picture next to the day; a tap on the ring near one says what it is */
    void cookClock(Canvas c, float sweep) {
        long now = System.currentTimeMillis();
        if (now - cooksAt > 900) {                                                 // and what is on its way (Live), in its app's colour, thinner
            cooksAt = now;
            ArrayList<String[]> L = new ArrayList<String[]>();
            try { for (String[] f : Kitchen.cues(ms.l)) { long at = Long.parseLong(f[1]); if (at > now - 1000 && at < ringFrom() + ringSpan()) L.add(f); } } catch (Throwable ignored) { }
            try {
                for (HomeData.Item e : Live.items(ms.l, ms)) if (e.at > now - 1000 && e.at < ringFrom() + ringSpan()) L.add(new String[]{"", String.valueOf(e.at), "live", e.title, String.valueOf(e.col)});
            } catch (Throwable t) {
                Incidents.fail(ms.l, "live", t);
            }
            cooks = L;
        }
        if (cooks.isEmpty()) return; boolean soon = false; int n = 0;
        for (String[] f : cooks) {
            long at = Long.parseLong(f[1]);
            int col = f.length > 4 ? Integer.parseInt(f[4]) : "timer".equals(f[2]) ? HomeData.CYAN : "step".equals(f[2]) ? HomeData.GREEN : HomeData.VIOLET;
            soon |= f.length < 5; boolean way = f.length > 4; float rad = way ? 64 - 3 * Math.min(3, n++) : 62; arcT(c, rad, way ? 1 : 3, HomeTimeline.withA(col, way ? 0xFF : 0xAA), now, at, sweep);
            tickT(c, at, way ? rad : 57, way ? 73.5f : 67, col, way ? 1.4f : 2.5f, sweep);
        }
        postInvalidateDelayed(soon ? 1000 : 15000);                               // the arcs shorten as they run down
    }

    /** the cue near an angle of the day ring, as "label \u00b7 in 12 min", or null */
    String cookAt(float a) {
        long now = System.currentTimeMillis(); String best = null; float bd = 9f;
        for (String[] f : cooks) {
            long at = Long.parseLong(f[1]);
            float da = Math.abs(degAt(at) - a); if (da > 180) da = 360 - da;
            if (degAt(at) >= 0 && da < bd) {
                bd = da;
                long m = Math.max(0, (at - now + 30000) / 60000);
                best = f[3].replaceFirst("^fer#\\d+ ", "") + " \u00b7 " + (m < 1 ? "now" : m < 60 ? "in " + m + " min" : "at " + Day.hm(at));
            }
        }
        return best;
    }

    /** today's events still ahead or on now, minus those dismissed from the centre today */
    ArrayList<HomeData.Item> upcoming() {
        ArrayList<HomeData.Item> L = new ArrayList<HomeData.Item>();
        long now = System.currentTimeMillis();
        String gone = gone();
        for (HomeData.Item e : events) if (!e.allDay && e.end > now && !gone.contains("|" + goneKey(e) + "|") && L.size() < 3) L.add(e);
        return L;
    }

    static String goneKey(HomeData.Item e) { return (e.at / 60000) + ":" + e.title.replace('|', ' '); }

    /** today's dismissed events (pref dialGone: "day|key|key|") */
    String goneC; long goneDay;                                   // read from the prefs once a day (the centre asks on every frame)

    String gone() {
        long a = HomeData.dayStart();
        if (goneC == null || goneDay != a) {
            String g = Prefs.of(ms.l).getString("dialGone", ""), day = String.valueOf(a);
            goneC = g.startsWith(day + "|") ? g.substring(day.length()) : "|"; goneDay = a;
        }
        return goneC;
    }

    void dismiss(final HomeData.Item e) {
        final String was = gone();
        goneC = was + goneKey(e) + "|";
        Prefs.of(ms.l).edit().putString("dialGone", goneDay + goneC).apply();
        Undo.offer(ms, e.title + " dismissed", new Runnable() { public void run() {
            goneC = gone().replace("|" + goneKey(e) + "|", "|");
            Prefs.of(ms.l).edit().putString("dialGone", goneDay + goneC).apply();
            invalidate();
        } });
    }

    /** an arc on a ring of radius rad (dp), from start degrees (clockwise from midnight) for sweep degrees */
    void arc(Canvas c, float cx, float cy, float rad, float width, int col, float start, float sweep) {
        r.set(cx - rad * dp, cy - rad * dp, cx + rad * dp, cy + rad * dp);
        p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(width * dp); p.setColor(col);
        c.drawArc(r, start + turn() - 90, sweep, false, p);
    }

    /** the day ring's event under an angle (today's), or null */
    HomeData.Item eventAt(float a) {
        long t = timeAt(a), tol = 6 * 60000L * ringSpan() / 86400000L;
        for (HomeData.Item e : zoom ? ringEvents() : events) {
            if (e.allDay) continue;
            if (t >= e.at - tol && t <= Math.max(e.end, e.at + 16 * 60000L * ringSpan() / 86400000L) + tol) return e;
        }
        return null;
    }

    private int showTok;
    /** the thread under a finger (HomeThread): the ring goes to that time of today; word: what letting go does, null for nothing; t below 0: back to now */
    void follow(long t, String word) {
        showTok++; said = word;
        if (t < 0) { scrubAt = -1; scrubDay = 0; worldSnap = null; }
        else if (day()) { scrubDay = 0; offEvents = null; scrubAt = Math.max(0, Math.min(86399000L, t - HomeData.dayStart())); }
        else updateWorldScrub(degAt(t));
        invalidate();
    }
    private String said;

    /** "show yesterday" (Show, from Ask): the scrub goes to a day and a time of it, the timeline and the dock follow, and it lets go after ten seconds
     *  unless a touch comes first (a touch on the dial ends it as any scrub's lifting does) */
    void showDay(int day, long atMs) {
        day = Math.max(-7, Math.min(7, day));
        mode = 0; scrubDay = day; scrubAt = Math.max(0, Math.min(86399000L, atMs)); lastQ = (int) ((scrubAt / 60000L / 15) % 96); lastTick = -1;
        offEvents = null;
        if (day != 0) { offEvents = new ArrayList<HomeData.Item>(); for (HomeData.Item it : HomeData.dayOff(ms.l, day)) if (it.kind == HomeData.EVENT) offEvents.add(it); }
        if (scrubL != null) scrubL.at(scrubAt, scrubDay);
        performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
        invalidate();
        final int tok = ++showTok;
        postDelayed(new Runnable() { public void run() {
            if (tok != showTok || mode != 0 || scrubAt < 0) return;
            scrubAt = -1; scrubDay = 0; lastQ = -1; offEvents = null;
            if (scrubL != null) scrubL.at(-1, 0);
            invalidate();
        } }, 10000);
    }

    /** a hold on free time on the day ring: plan that gap (block it as Focus, or a task into it) */
    void planAt(float a) {
        final android.content.Context c = ms.l;
        long base = HomeData.dayStart(), now = System.currentTimeMillis();
        long t = timeAt(a);
        if (t >= base + 86400000L) base += 86400000L;                    // a zoom past midnight: tomorrow's gaps
        ArrayList<HomeData.Item> timed = new ArrayList<HomeData.Item>();
        for (HomeData.Item e : zoom ? ringEvents() : events) if (!e.allDay) timed.add(e);
        long[] gap = null;
        for (long[] g : DayPlan.gaps(timed, base, base + 86400000L)) if (g[0] <= t && g[1] > t) { gap = g; break; }
        if (gap == null) { Metro.toast(c, "Busy then"); return; }
        if (gap[1] <= now) { Metro.toast(c, "That time has passed"); return; }
        final long g0 = Math.max(gap[0], DayPlan.roundUp(Math.max(now, gap[0]))), g1 = gap[1];
        final ArrayList<String> tasks = new ArrayList<String>();
        try { for (String[] g : Tasks.all(c)) if (!"1".equals(g[0]) && tasks.size() < 8) tasks.add(g[2]); } catch (Throwable ignored) { }
        String[] items = new String[1 + tasks.size()];
        items[0] = "Block it as Focus";
        for (int i = 0; i < tasks.size(); i++) items[i + 1] = "Do: " + tasks.get(i) + " (30 min)";
        new Glass(c, true, null).list("Free " + Day.hm(g0) + "-" + Day.hm(g1) + " \u00b7 " + Ops.dur(g1 - g0), "PLAN", items, -1, new Glass.Pick() { public void on(int w) {
            if (w == 0) DayPlan.block(c, "Focus", g0, g1);
            else if (w > 0) DayPlan.block(c, tasks.get(w - 1), g0, Math.min(g1, g0 + 30 * 60000L));
        } }).show();
    }

    /** lifting a moved event: ask, then move it */
    void tryIt(long id, long at, long end) {
        for (HomeData.Item a : HomeData.events(ms.l)) if (a.id == id) { plans.put(id, at); Fork.move(a, at, end); }
        refresh(true);
    }

    void confirmMove() {
        final HomeData.Item e = moving; final long nb = moveBegin, ne = moveEnd;
        moving = null; moveBegin = moveEnd = -1; invalidate();
        askMove(e, nb, ne, null);
    }

    /** move e in the calendar, leave it, or try it in day B first (day B asks nothing); done runs once that is decided */
    void askMove(final HomeData.Item e, final long nb, final long ne, final Runnable done) {
        if (nb == e.at && ne == e.end) { if (done != null) done.run(); return; }
        final android.content.Context c = ms.l;
        if (Fork.on()) { tryIt(e.id, nb, ne); if (done != null) done.run(); return; }
        android.app.Dialog dg = new Glass(c, true, null).list((ne - nb == e.end - e.at ? "Move " : "Change ") + e.title, "MOVE", new String[]{"To " + Day.hm(nb) + "-" + Day.hm(ne), "Leave it at " + Day.hm(e.at), "Try it in day B first"}, -1, new Glass.Pick() { public void on(int w) {
            if (w == 2) { Fork.open(); tryIt(e.id, nb, ne); return; }
            if (w == 0) doMove(e, nb, ne);
        } });
        if (done != null) dg.setOnDismissListener(new android.content.DialogInterface.OnDismissListener() { public void onDismiss(android.content.DialogInterface x) { done.run(); } });
        dg.show();
    }

    /** e to another time in the calendar, with an undo */
    void doMove(final HomeData.Item e, long nb, long ne) {
        final android.content.Context c = ms.l;
        final long ob = e.at, oe = e.end;
        String why = Cal.move(c, e.id, nb, ne);
        HomeData.eventsChanged();
        if (ms.homeView != null) ms.homeView.refresh(true);
        if (why != null) { Metro.toast(c, why); return; }
        Undo.offer(ms, e.title + " moved to " + Day.hm(nb), new Runnable() { public void run() {   // put it back where it was
            String w2 = Cal.move(c, e.id, ob, oe);
            if (w2 != null) Metro.toast(c, w2);
            HomeData.eventsChanged();
            if (ms.homeView != null) ms.homeView.refresh(true);
        } });
    }

    // ================================================================ touch

    @Override boolean emptyAt(float x, float y) {
        if (y < 0) return false;
        return Math.hypot(x - cx(), y - cy()) > 84 * grown.v * dp;
    }

    float angleOf(float x, float y) {
        float a = (float) Math.toDegrees(Math.atan2(x - cx(), -(y - cy()))) - turn();
        return ((a % 360) + 360) % 360;
    }

    @Override protected void onDetachedFromWindow() { ms.homeBusy = false; super.onDetachedFromWindow(); }

    void busy(boolean on) { ms.homeBusy = on; if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(on); }

    @Override public boolean onTouchEvent(MotionEvent e) {
        float x = e.getX(), y = e.getY(), slop = ViewConfiguration.get(getContext()).getScaledTouchSlop();
        if (e.getActionMasked() == MotionEvent.ACTION_DOWN && android.os.SystemClock.uptimeMillis() < schedUntil && schedPill.contains(x, y)) {
            long t0 = schedAt;
            schedAt = -1;
            schedUntil = 0;
            schedPill.setEmpty();
            mode = 0;
            longDone = true;
            performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK);
            openSchedAt(t0);
            invalidate();
            return true;
        }
        x = cx() + (x - cx()) / grown.v; y = cy() + (y - cy()) / grown.v;            // the ring is drawn larger than it is reckoned
        // two fingers spread on the dial: the day ring zooms into the next six hours; pinched back: the whole day
        if (e.getActionMasked() == MotionEvent.ACTION_POINTER_DOWN && e.getPointerCount() == 2 && day()) {
            removeCallbacks(centreHold); removeCallbacks(dayHold);
            if (mode == 2 && scrubL != null) scrubL.at(-1, 0);
            plans.leaveEnd(); plans.letGo();
            mode = 0; scrubAt = -1; scrubDay = 0; lastQ = -1; offEvents = null; moving = null;
            pinching = true; spread0 = MetroStart.spread(e); twoAt = android.os.SystemClock.uptimeMillis(); busy(true); invalidate();
            return true;
        }
        if (pinching) {
            int act = e.getActionMasked();
            if (act == MotionEvent.ACTION_MOVE && e.getPointerCount() >= 2) {
                float sp = MetroStart.spread(e);
                if (Math.abs(sp - spread0) > 2 * slop) twoAt = 0;
                if (!zoom && sp - spread0 > 60 * dp) { zoom = true; spread0 = sp; performHapticFeedback(HapticFeedbackConstants.LONG_PRESS); invalidate(); }
                else if (zoom && spread0 - sp > 60 * dp) { zoom = false; spread0 = sp; performHapticFeedback(HapticFeedbackConstants.LONG_PRESS); invalidate(); }
            }
            if (act == MotionEvent.ACTION_UP || act == MotionEvent.ACTION_CANCEL) {
                pinching = false; busy(false);
                if (act == MotionEvent.ACTION_UP && twoAt > 0 && android.os.SystemClock.uptimeMillis() - twoAt < 350) { performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK); Metro.toast(ms.l, MetroFx.repeat(ms.l)); }       // a tap with two fingers: the time is struck
            }
            return true;
        }
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN: {
                schedAt = -1; schedUntil = 0;
                plans.done();
                if (scrubAt >= 0 && mode == 0) {                                    // a scrub that Ask put there (Show): a touch ends it, as lifting from a scrub does
                    showTok++; scrubAt = -1; scrubDay = 0; lastQ = -1; offEvents = null; if (scrubL != null) scrubL.at(-1, 0);
                }
                // a tap closes the guide; the rest of the gesture is spent
                if (android.os.SystemClock.uptimeMillis() < DialGuide.until) {
                    DialGuide.until = 0;
                    longDone = true;
                    mode = 0;
                    invalidate();
                    return true;
                }
                if (near() > 0 && Math.hypot(x - cx(), y - cy()) >= 52 * dp && Math.hypot(x - cx(), y - cy()) < 84 * dp) {      // the hour is no map of the day: the first touch opens it
                    wholeUntil = android.os.SystemClock.uptimeMillis() + 60000L;
                    longDone = true; mode = 5; busy(true);
                    performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                    invalidate();
                    return true;
                }
                x0 = x; y0 = y; moved = false; scrubAt = -1; lastTick = -1; longDone = false;
                float rad = (float) Math.hypot(x - cx(), y - cy());
                if (rad <= 84 * dp) ms.homeBusy = true;                              // a second finger here zooms the ring, not the map
                if (rad >= 52 * dp && rad < 84 * dp) {
                    float a = angleOf(x, y); busy(true);
                    if (!day()) { mode = 11; updateWorldScrub(a); }
                    // on the mark at now: what if I leave then
                    else {
                        mode = nearHand(a) ? 12 : 2;
                        if (mode == 12) plans.pickUp(a);
                        HomeData.Item on = eventAt(a);
                        if (on != null && rows() != null) rows().plain.glance(on.id);
                        postDelayed(dayHold, ViewConfiguration.getLongPressTimeout());
                    }
                } else if (rad < 52 * dp) { mode = 4; centreLong = false; busy(true); postDelayed(centreHold, ViewConfiguration.getLongPressTimeout()); }
                else mode = 5;
                invalidate();
                return true;
            }
            case MotionEvent.ACTION_MOVE: {
                if (Math.hypot(x - x0, y - y0) > slop) { moved = true; removeCallbacks(centreHold); removeCallbacks(dayHold); }
                if (longDone && mode != 6) return true;                         // a hold acted: the rest of the gesture is spent
                if (mode == 11) { updateWorldScrub(angleOf(x, y)); return true; }
                if (mode == 14) { plans.pullTo(x, y); return true; }
                float inward = (float) (Math.hypot(x0 - cx(), y0 - cy()) - Math.hypot(x - cx(), y - cy()));
                if (mode == 2 && moved && !zoom && inward > 9 * dp && Math.hypot(x - x0, y - y0) < 1.35f * inward) {   // pulled inward, not along the ring
                    HomeData.Item ev = eventAt(angleOf(x0, y0));
                    if (ev != null && ev.at > System.currentTimeMillis() && scrubDay == 0) {
                        mode = 14; scrubAt = -1; lastQ = -1; offEvents = null;
                        if (scrubL != null) scrubL.at(-1, 0);
                        plans.pull(ev); plans.pullTo(x, y);
                        return true;
                    }
                }
                if (mode == 12) { if (moved) plans.leaveTo(angleOf(x, y)); return true; }
                if (mode == 6) {                                                    // moving an event
                    long t = timeAt(angleOf(x, y)), q = zoom ? 300000L : 900000L;      // quarter hours (five minutes zoomed)
                    long len = moving.end - moving.at, nb = moveBegin, ne = moveEnd;
                    if (moveEdge == 0) { nb = Math.round((t - grabOff) / (double) q) * q; ne = nb + len; }   // the finger keeps its place on it
                    else if (moveEdge < 0) nb = Math.min(moving.end - q, Math.round(t / (double) q) * q);
                    else ne = Math.max(moving.at + q, Math.round(t / (double) q) * q);
                    if (nb != moveBegin || ne != moveEnd) { moveBegin = nb; moveEnd = ne; performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK); invalidate(); }
                    return true;
                }
                if (mode == 2 && zoom) {                                    // zoomed: five-minute steps through the next six hours
                    long t = timeAt(angleOf(x, y)) / 300000L * 300000L;
                    int day = (int) Math.floor((t - HomeData.dayStart()) / 86400000.0);
                    scrubDay = day; scrubAt = t - (HomeData.dayAt(day));
                    int tick = (int) (t / 300000L);
                    if (tick != lastTick) { lastTick = tick; performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK); if (scrubL != null) scrubL.at(scrubAt, scrubDay); }
                    invalidate();
                } else if (mode == 2) {
                    float a = angleOf(x, y);
                    long m = Math.round(a / 360f * 1440f / 15f) * 15L;       // quarter hours
                    scrubAt = (m % 1440) * 60000L;
                    int q = (int) ((m / 15) % 96);                                  // past midnight: the next day, or back: the day before
                    if (lastQ >= 0 && ((lastQ >= 88 && q <= 7) || (lastQ <= 7 && q >= 88))) {
                        int nd = Math.max(-7, Math.min(7, scrubDay + (lastQ >= 88 ? 1 : -1)));
                        if (nd != scrubDay) {
                            scrubDay = nd; offEvents = null;
                            if (nd != 0) { offEvents = new ArrayList<HomeData.Item>(); for (HomeData.Item it : HomeData.dayOff(ms.l, nd)) if (it.kind == HomeData.EVENT) offEvents.add(it); }
                            performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
                        }
                    }
                    lastQ = q;
                    int tick = (int) (m / 15);
                    if (tick != lastTick) { lastTick = tick; performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK); if (scrubL != null) scrubL.at(scrubAt, scrubDay); }
                    invalidate();
                }
                return true;
            }
            case MotionEvent.ACTION_CANCEL: {
                removeCallbacks(centreHold); removeCallbacks(dayHold);
                ms.homeBusy = false;
                if (mode == 6) { moving = null; moveBegin = -1; }
                if (mode == 2 && scrubL != null) scrubL.at(-1, 0);
                plans.leaveEnd(); plans.letGo();
                if (mode == 11) { worldSnap = null; }
                mode = 0; scrubAt = -1; scrubDay = 0; lastQ = -1; offEvents = null; busy(false); invalidate();
                return true;
            }
            case MotionEvent.ACTION_UP: {
                int m = mode;
                mode = 0; if (rows() != null) rows().plain.glance(0);
                removeCallbacks(centreHold); removeCallbacks(dayHold);
                if (m == 6) { busy(false); confirmMove(); return true; }
                if (longDone) { busy(false); if (m == 2) { scrubAt = -1; scrubDay = 0; lastQ = -1; offEvents = null; } invalidate(); return true; }
                float dx = x - x0, dy = y - y0;
                if (m == 12 && moved) {
                    plans.leaveEnd(); busy(false);
                } else if (m == 14) {
                    plans.letGo(); busy(false);
                } else if (m == 2 || m == 12) {
                    if (!moved) {                                                   // a tap on the day ring: the event there, else the day's reading
                        HomeData.Item ev = eventAt(angleOf(x0, y0));
                        String ck = cookAt(angleOf(x0, y0));
                        if (ck != null) { performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK); Metro.toast(ms.l, ck); }
                        else if (ev != null && ev.open != null) { performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK); ev.open.run(); }
                    } else if (scrubAt >= 0) {                                      // lifted from a scrub: offer one-tap "+ AT HH:MM" pill for 4.5 s
                        schedAt = HomeData.dayAt(scrubDay) + scrubAt;
                        schedUntil = android.os.SystemClock.uptimeMillis() + 4500L;
                    }
                    busy(false); scrubAt = -1; scrubDay = 0; lastQ = -1; offEvents = null; invalidate();   // lifting returns to now
                    if (scrubL != null) scrubL.at(-1, 0);
                } else if (m == 11) {
                    worldSnap = null;
                    busy(false); invalidate();
                } else if (m == 4 && moved && day() && !centreLong && Math.abs(dx) > 48 * dp && Math.abs(dx) > 1.5f * Math.abs(dy)) {   // sideways: the next or previous event
                    int n = upcoming().size();
                    int ni = Math.max(0, Math.min(Math.max(0, n - 1), heroIdx + (dx < 0 ? 1 : -1)));
                    if (ni != heroIdx) { heroIdx = ni; performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK); invalidate(); }
                } else if (m == 4 && moved && day() && !centreLong && dy > 48 * dp && dy > 1.5f * Math.abs(dx)) {   // down: dismiss the one shown, for today
                    ArrayList<HomeData.Item> up = upcoming();
                    if (!up.isEmpty()) {
                        dismiss(up.get(Math.min(heroIdx, up.size() - 1)));
                        heroIdx = 0;
                        performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK);
                        Metro.toast(ms.l, "Dismissed for today");
                        invalidate();
                    }
                } else if (m == 4 && moved && !centreLong && dy < -48 * dp && -dy > 1.5f * Math.abs(dx)) {   // up: what could be done in the time that is free now
                    performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK); MetroFx.sound(ms.l, MetroFx.TICK); Decide.show(ms);
                } else if (m == 4 && !moved && !centreLong) {
                    Runnable op = opens();
                    if (op != null) { performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK); op.run(); }
                }
                if (m == 4) busy(false);
                ms.homeBusy = false;
                return true;
            }
            default: return true;
        }
    }

    void updateWorldScrub(float deg) {
        long t = DialSky.timeForAngle(System.currentTimeMillis(), deg);
        int tick = (int) (t / 900000L);
        if (tick != lastTick || worldSnap == null) {
            lastTick = tick; 
            worldSnap = DialSky.at(HudBus.data, t);
           
            performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
            invalidate();
        }
    }

    // ================================================================ TalkBack (delegated to DialA11y)
    String heard = "";

    @Override public boolean dispatchHoverEvent(MotionEvent e) {
        return a11y.hover(e) || super.dispatchHoverEvent(e);
    }

    @Override public android.view.accessibility.AccessibilityNodeProvider getAccessibilityNodeProvider() {
        return a11y.provider();
    }

}
