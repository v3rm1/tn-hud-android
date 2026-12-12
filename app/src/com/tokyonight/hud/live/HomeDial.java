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
 * The one home's hero (HomeOne): three rings and the centre, with the four views (NOW, WORLD, FOCUS, OPS) as chips in the
 * corners, each with one live number. What the rings show is the view's (HomeViews.prof): NOW the cell, steps and day
 * with the next event; WORLD the temperature, cloud and daylight with the weather; FOCUS the tasks and events done with
 * the next event; OPS the cell, memory and storage with the condition. Dragging round the outer rings or tapping a chip
 * switches the whole home to that view; drag into the centre before lifting to cancel. Where the view has a day ring
 * (NOW, FOCUS) the inner ring scrubs time instead, and the timeline and the dock (scrub) follow the hand; lifting returns
 * to now. A tap on the centre opens the hero, holding it starts Ask listening. The dock's filter dims the events on the
 * ring that don't match. The fullest screen-time budget (Budget.worst) is a thin arc inside the day ring. Left of the
 * rings, between the two left chips, the spending tracker (Spend.dial): this week, today and the week's days as bars.
 *
 * The rings do more: a tap on a ring shows its reading in the centre for a few seconds (the cell and how long it lasts,
 * the steps and the pace, the free time left; each view its own), a hold opens its page. On the day ring a tap on an
 * event's arc opens it, a hold on it picks it up to drag to another time (snapping to quarter hours; lifting asks
 * before moving it, Cal.move), and a hold on free time plans that gap (block it as Focus, or a task into it). The day
 * ring also shows daylight, the usual focus window (violet), rain bands from the hourly forecast, your usual sleep, the
 * alarm, when to leave and when the notifications came in. A hold near an event's start or end changes that end
 * instead of moving it. Tomorrow's morning is a faint arc outside the rings; spreading two fingers on the dial zooms the
 * day ring into the next six hours (pinching back shows the day). The cell ring marks when the charge runs out at the
 * power drawn now, and when to plug in by if that is before your usual bedtime; the steps ring marks where you usually
 * are by this time. The centre takes a sideways swipe to step through the next three events and a swipe down to
 * dismiss the one shown for today. While the home is idle the hand at now pulses gently (not on battery saver).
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
    int sel, point = -1, mode;                                    // selected tile, the one pointed at, the gesture (0 none, 1 select, 2 scrub, 3 tile, 4 centre, 5 deck, 9 the spend box)
    int shownView = -1;
    float ptr, x0, y0;
    long scrubAt = -1;                                           // the time scrubbed to (ms of the day), or -1 for now
    int scrubDay, lastQ = -1;                                    // past midnight on the ring: tomorrow (1), yesterday (-1), up to a week
    ArrayList<HomeData.Item> offEvents;                          // that day's events while scrubbing another day

    ArrayList<HomeData.Item> ringEvents() {
        if (zoom) { ArrayList<HomeData.Item> L = new ArrayList<HomeData.Item>(events); L.addAll(tomorrow); return L; }   // the next six hours may run into tomorrow
        return scrubDay != 0 && offEvents != null ? offEvents : events;
    }

    // ---- the day ring's clock: the whole day (or the scrubbed day), or zoomed into the next six hours
    long ringFrom() { return zoom ? zoomFrom : HomeData.dayStart() + scrubDay * 86400000L; }
    long ringSpan() { return zoom ? ZOOM : 86400000L; }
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
        if (scrubDay == 0) return "SCRUB";
        if (scrubDay == 1) return "TOMORROW";
        if (scrubDay == -1) return "YESTERDAY";
        return new java.text.SimpleDateFormat("EEE d MMM", Locale.UK).format(new java.util.Date(HomeData.dayStart() + scrubDay * 86400000L)).toUpperCase(Locale.ROOT);
    }
    int lastTick = -1;
    boolean moved, cancelled;
    String sig = "";
    final float[] tx = new float[5], ty = new float[5];
    String[] lens = new String[4];                               // the chips' live numbers (one home)
    Object[] spend;                                              // the spend box left of the rings (Spend.dial), or null
    SideBox.Data side;                                           // the box right of the rings: departures at a stop, else the weather (SideBox), or null
    final RectF sdBox = new RectF();                             // where it was drawn; empty when it wasn't
    int sdIdx = -1; float sdX0, sdW;                             // the hour or departure under a finger dragged across it; the axis it was drawn on
    ArrayList<String[]> cooks = new ArrayList<String[]>();        // Kitchen's cues ahead (timers, dinner steps, ferment checks), read each second
    long cooksAt;
    int spBar = -1;                                              // the spend bar under a finger dragged across the box, or -1
    float spBx, spBw, spBg;                                      // the bars' first left edge, width and gap as last drawn (spBw 0: none)
    final RectF spBox = new RectF();                             // where it was drawn; empty when it wasn't
    Stage stage; long stageAt;
    long wipeAt = -1, pingAt = -1, bigAt = -1, tapeAt = -1;       // a view switch's wipe, an alert's ping, the counter's roll, a track's tape loading
    String bigNow = "", bigWas, tapeTitle;
    int seekSeg = -1; long bootSeen = -1;
    int pingCol;

    /** a new alert: one thin ring outward from the centre, and one tick */
    void ping(int col) {
        if (!Motion.on(ms.l)) return;
        pingAt = Motion.now(); pingCol = col;
        performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
        MetroFx.cue(ms.l, MetroFx.PING);
        invalidate();
    }

    /** how far a view switch's wipe has come round the dial (1 when none is running) */
    float wipeQ() { if (wipeAt < 0) return 1; float q = Motion.clamp((Motion.now() - wipeAt) / 450f); if (q < 1) postInvalidateOnAnimation(); return q; }                                   // what the phone is doing (Stage), read at most twice a second
    float musicF = -1;
    RectF[] musicBtn;                                            // the player's keys on the ring (null when the dial isn't the player)
    int btnIdx = -1, keyIdx = -1; long keyAt;                    // the key under the finger; the last pressed (it flashes)                                           // dragging the outer ring while a track plays: where it seeks to
    java.util.ArrayList<long[]> darkC = new java.util.ArrayList<long[]>(); long darkAt;   // WORLD: tonight's dark (sun below -18 degrees)
    String filter = "";                                          // the dock's filter (one home): events not matching are dimmed
    interface Scrub { void at(long dayMs, int day); }            // the time scrubbed to (ms of the day, the day from today), or -1 on lifting
    Scrub scrubL;
    // the rings' own functions
    int readIdx = -1; long readUntil;                            // a ring tapped: its reading in the centre until then
    int ringHit = -1; boolean longDone;                          // the ring under the finger; a hold already acted
    HomeData.Item moving; long moveBegin = -1, moveEnd = -1, grabOff;   // an event held on the day ring, dragged to moveBegin..moveEnd
    int moveEdge;                                                // what the drag changes: 0 the whole event, -1 its start, 1 its end
    boolean zoom; long zoomFrom;                                 // the day ring shows the next six hours (two fingers spread)
    static final long ZOOM = 6 * 3600000L;
    float spread0; boolean pinching;
    ArrayList<HomeData.Item> tomorrow = new ArrayList<HomeData.Item>(); long tomorrowRead;
    long emptyAtC = -1, plugByC = -1; float usualStepsC = -1;    // the cell ring's marks; the steps ring's usual-by-now (of 10,000)
    int heroIdx;                                                  // which of the next three events the centre shows (sideways swipes)
    boolean saverC; long saverAt;
    boolean layers = true, pulseOn = true;                        // Settings: the day ring's extra layers and marks; the idle pulse
    long[] sunC, focusC; int[] sleepC;                           // the day ring's extras
    final ArrayList<Long> leaveC = new ArrayList<Long>(); long leaveRead;
    final Runnable ringHold = new Runnable() { public void run() {
        if (mode != 1 || moved || ringHit < 0 || prof.ringOpen[ringHit] == null) return;
        longDone = true; busy(false); point = -1; invalidate();
        performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
        prof.ringOpen[ringHit].run();
    } };
    final Runnable dayHold = new Runnable() { public void run() {
        if (mode != 2 || moved) return;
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
    final Motion.Ease[] ringE = {new Motion.Ease(600), new Motion.Ease(600), new Motion.Ease(600)};   // the rings ease to new values
    final Motion.Changes chg = new Motion.Changes();             // a tile's value that changed decodes and flashes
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

    float cx() { return getWidth() / 2f; }
    float cy() { return 128 * dp; }
    float tw() { return 88 * dp; }
    float th() { return Math.max(40, 22 + 19 * 0.73f * sd / dp) * dp; }   // 40 dp, taller at large font sizes: the key and the value stack
    float dialH() { return 256 * dp; }
    int n() { return 4; }

    /** the view chips' positions: the four views in the corners, NOW and WORLD above, FOCUS and OPS below */
    void place() {
        float w = getWidth(), tw = tw();
        tx[0] = 0; ty[0] = 4 * dp; tx[1] = w - tw; ty[1] = 4 * dp;
        tx[2] = 0; ty[2] = dialH() - th() - 4 * dp; tx[3] = w - tw; ty[3] = ty[2];
    }

    // ================================================================ data

    @Override void refresh(boolean force) {
        HudRenderer.Data d = HudBus.data;
        int view = HomeViews.of(ms.l);
        HomeViews.Prof pr = HomeViews.prof(ms.l, ms, d, view);
        ArrayList<HomeData.Item> E = new ArrayList<HomeData.Item>(HomeData.events(ms.l));
        StringBuilder b = new StringBuilder();
        b.append(view).append('#').append(pr.big).append(pr.label).append(pr.sub);
        for (int i = 0; i < 5; i++) { b.append(pr.keys[i]).append(pr.vals[i]).append(pr.decks.get(i).size()); for (Object[] ln : pr.decks.get(i)) b.append(ln[0]); }
        for (int i = 0; i < 3; i++) b.append(Math.round(pr.ring[i] * 100));
        for (HomeData.Item e : E) b.append(e.at / 60000).append(e.title).append(';');
        String[] lv = HomeOne.lensVals(ms.l, ms, d);
        sel = view; for (String x : lv) b.append(x).append('|');
        Object[] spN = null;
        try { spN = Spend.dial(ms.l); } catch (Throwable t) { spN = null; }
        if (spN != null) b.append(spN[0]).append('/').append(spN[1]);
        SideBox.Data sdN = null;
        try { sdN = SideBox.read(ms.l, d, System.currentTimeMillis()); } catch (Throwable t) { sdN = null; }
        if (sdN != null) b.append(sdN.sig());
        b.append(System.currentTimeMillis() / 60000).append(sel);
        String s = b.toString();
        if (!force && s.equals(sig)) return;
        sig = s; prof = pr; events = E; lens = lv; spend = spN; side = sdN;
        layers = Prefs.of(ms.l).getBoolean("dlLayers", true); pulseOn = Prefs.of(ms.l).getBoolean("dlPulse", true);
        if (view != shownView) { zoom = false; heroIdx = 0; }
        {                                                              // the cell ring's marks: run-out, plug in by
            long now = System.currentTimeMillis(), e = d == null || d.charging ? -1 : HomeOne.emptyIn(ms.l, d);
            emptyAtC = e > 0 ? now + e : -1;
            long bed = TimelineFill.bedtime(ms.l, HomeData.dayStart());
            plugByC = emptyAtC > 0 && emptyAtC < bed ? emptyAtC - 30 * 60000L : -1;
            usualStepsC = HomeViews.usualSteps(ms.l, d);
        }
        if (pr.scrub) {                                                // the day ring's extras
            long now = System.currentTimeMillis();
            zoomFrom = now / 900000L * 900000L;
            if (now - tomorrowRead > 300000L) { tomorrowRead = now; try { tomorrow = HomeData.eventsOn(ms.l, HomeData.dayStart() + 86400000L); } catch (Throwable t) { tomorrow = new ArrayList<HomeData.Item>(); } }
            try { sunC = Ops.sun(d); } catch (Throwable t) { sunC = null; }
            try { sleepC = Learn.sleep(ms.l, now); } catch (Throwable t) { sleepC = null; }
            try { focusC = Life.nextFocus(ms.l); } catch (Throwable t) { focusC = null; }
            if (now - leaveRead > 120000L) {
                leaveRead = now; leaveC.clear();
                try { for (HomeData.Item it : HomeData.day(ms.l, ms, d)) if (it.kind == HomeData.LEAVE) leaveC.add(it.at); } catch (Throwable ignored) { }
            }
        }
        boolean ch = false;
        for (int i = 0; i < n(); i++) ch |= chg.see("t" + i, lv[i]);
        chg.done();
        if (ch) Motion.chirp(ms.l);
        if (view != shownView) { if (shownView >= 0 && Motion.on(ms.l)) { wipeAt = Motion.now(); MetroFx.cue(ms.l, MetroFx.WIPE); } shownView = view; scrubAt = -1; }
        requestLayout(); invalidate();
    }

    int shownSector() { return mode == 1 && point >= 0 ? point : sel; }

    // ================================================================ drawing

    @Override protected void onMeasure(int ws, int hs0) {
        setMeasuredDimension(MeasureSpec.getSize(ws), Math.round(dialH()));
    }

    /** a position on a ring: angle in degrees from 12 o'clock, clockwise */
    float px(float a, float rad) { return cx() + rad * (float) Math.sin(Math.toRadians(a)); }
    float py(float a, float rad) { return cy() - rad * (float) Math.cos(Math.toRadians(a)); }

    void ring(Canvas c, float rad, int track, int col, float sweepDeg, float stroke) {
        r.set(cx() - rad, cy() - rad, cx() + rad, cy() + rad);
        p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(stroke); p.setColor(track); c.drawArc(r, 0, 360, false, p);
        if (sweepDeg > 0) { p.setColor(col); c.drawArc(r, -90, sweepDeg, false, p); }
    }

    void cut(RectF q, float k) {
        path.reset();
        path.moveTo(q.left, q.top); path.lineTo(q.right - k, q.top); path.lineTo(q.right, q.top + k);
        path.lineTo(q.right, q.bottom); path.lineTo(q.left + k, q.bottom); path.lineTo(q.left, q.bottom - k); path.close();
    }

    @Override protected void onDraw(Canvas c) {
        place();
        if (Motion.booting() || chg.live() || ringE[0].moving() || ringE[1].moving() || ringE[2].moving()) postInvalidateOnAnimation();
        float cx = cx(), cy = cy(), w = getWidth();
        int pick = shownSector();
        HomeViews.Prof f = prof;
        // the spokes
        p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(Math.max(1f, dp * 0.8f));
        // the rings
        // (the boot: each ring sweeps in from midnight, a little after the one outside it)
        float wq = wipeQ();
        if (Motion.bootAt >= 0 && Motion.bootAt != bootSeen && Motion.booting()) { bootSeen = Motion.bootAt; MetroFx.cue(ms.l, MetroFx.WAKE); }   // the hand's spring, heard
        long upS = android.os.SystemClock.uptimeMillis();
        if (upS - stageAt > 500) { stageAt = upS; try { stage = Stage.now(ms.l, HudBus.data); } catch (Throwable t) { stage = null; } }
        Stage st = stage;
        if (st != null) postInvalidateDelayed(st.kind == Stage.TIMER || st.kind == Stage.MUSIC || st.kind == Stage.MOVING ? 1000 : 5000);
        if (st != null && (st.ring >= 0 || mode == 7))                          // the stage's progress on the outer ring
            ring(c, 100 * dp, Metro.RULE, st.col, 360 * (mode == 7 && musicF >= 0 ? musicF : st.ring) * Motion.boot(0, 650), 8 * dp);
        else ring(c, 100 * dp, Metro.RULE, f.ringCol[0], Math.min(360 * wq, 360 * ringE[0].get(f.ring[0]) * Motion.boot(0, 650)), 8 * dp);
        ring(c, 84 * dp, Metro.RULE, f.ringCol[1], Math.min(360 * wq, 360 * ringE[1].get(f.ring[1]) * Motion.boot(80, 650)), 8 * dp);
        ring(c, 68 * dp, Metro.RULE, f.ringCol[2], zoom ? 0 : Math.min(360 * wq, 360 * ringE[2].get(f.ring[2]) * Motion.boot(160, 650)), 8 * dp);
        if (wq < 1) {                                                              // the wipe's head: a bright arc running round, the new values filling in behind it
            r.set(cx - 100 * dp, cy - 100 * dp, cx + 100 * dp, cy + 100 * dp);
            p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(10 * dp);
            for (int k = 0; k < 4; k++) { p.setColor(HomeTimeline.withA(Metro.ACCENT, 0xFF - k * 0x40)); c.drawArc(r, wq * 360 - 90 - k * 6, 6, false, p); }
        }
        if (pingAt >= 0) {                                                         // a new alert: one ring outward
            float pq = Motion.clamp((Motion.now() - pingAt) / 700f);
            if (pq >= 1) pingAt = -1;
            else {
                p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(Math.max(1f, 1.5f * dp)); p.setColor(HomeTimeline.withA(pingCol, Math.round(255 * (1 - pq))));
                c.drawCircle(cx, cy, (20 + 112 * Motion.out(pq)) * dp, p);
                postInvalidateOnAnimation();
            }
        }
        musicBtn = null;
        if (st != null && st.kind == Stage.MUSIC) player(c, cx, cy, st);   // the dial is the player
        float sweep = Motion.boot(160, 650) * 360f;
        long nowT = System.currentTimeMillis();
        boolean cellRing = f.ringRead[0] != null && "CELL".equals(f.ringRead[0][0]), stepRing = f.ringRead[1] != null && "STEPS".equals(f.ringRead[1][0]);
        if (st != null && st.ring >= 0) cellRing = false;                     // the outer ring is the stage's
        if (st != null && st.kind == Stage.MUSIC) stepRing = false;           // the middle ring is the player's reel
        if (cellRing && emptyAtC > 0 && layers) {                                          // the cell ring: when it runs out, when to plug in by
            tickT(c, emptyAtC, 94, 106, HomeData.RED, 2.5f, sweep);
            if (plugByC > nowT) tickT(c, plugByC, 94, 106, HomeData.ORANGE, 2.5f, sweep);
        }
        if (stepRing && usualStepsC > 0 && layers) {                                        // the steps ring: where you usually are by now
            float a = Math.min(1f, usualStepsC / 10000f) * 360f;
            p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(Math.max(1.5f, 2 * dp)); p.setColor(Metro.TEXT);
            c.drawLine(px(a, 78 * dp), py(a, 78 * dp), px(a, 90 * dp), py(a, 90 * dp), p);
        }
        if (f.scrub && !zoom && scrubDay == 0 && layers) for (HomeData.Item e : tomorrow) {   // tomorrow morning, faint, outside the rings
            if (e.allDay || e.at >= HomeData.dayStart() + 86400000L + 12 * 3600000L) continue;
            float a0 = (e.at - HomeData.dayStart() - 86400000L) / 240000f;
            if (a0 > sweep) continue;
            arc(c, cx, cy, 111, 2, HomeTimeline.withA(HomeData.ORANGE, 0x66), a0, Math.max(3f, (e.end - e.at) / 240000f));
        }
        if (f.scrub && (scrubDay == 0 || zoom) && layers) dayExtras(c, cx, cy, sweep);
        if (HomeViews.of(ms.l) == HomeViews.WORLD && layers) sky(c, cx, cy, sweep);
        float bw = Budget.worst;                                                    // the fullest screen-time budget, inside the day ring
        if (bw >= 0.25f && f.scrub && !zoom && scrubDay == 0) {
            r.set(cx - 61 * dp, cy - 61 * dp, cx + 61 * dp, cy + 61 * dp);
            p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(2 * dp);
            p.setColor(bw >= 1 ? HomeData.RED : bw >= 0.8f ? HomeData.ORANGE : HomeTimeline.withA(Metro.SUB, 0x80));
            c.drawArc(r, -90, Math.min(1f, bw) * sweep, false, p);
        }
        if (f.scrub) {
            ArrayList<HomeData.Item> shownEv = scrubAt >= 0 || zoom ? ringEvents() : events;
            for (HomeData.Item e : shownEv) {                                      // the events on the day ring (the scrubbed day's), their length
                if (e.allDay) continue;
                int col = HomeData.ORANGE;
                if (!filter.isEmpty() && !(e.title + " " + e.sub).toLowerCase(Locale.getDefault()).contains(filter)) col = HomeTimeline.withA(HomeData.ORANGE, 0x40);   // the dock's filter
                if (e == moving) col = HomeTimeline.withA(HomeData.ORANGE, 0x55);
                arcT(c, 68, 8, col, e.at, Math.max(e.end, e.at + 16 * 60000L * ringSpan() / 86400000L), sweep);
            }
            if (scrubAt >= 0) tickT(c, HomeData.dayStart() + scrubDay * 86400000L + scrubAt, 60, 76, Metro.TEXT, 2, 360);   // the scrubbed time
            else if (moving == null) {                                               // the hand at now; it pulses gently while the home is idle
                float pulse = idlePulse();
                float hq = Motion.bootRaw(160, 900);
                if (hq < 1 && !zoom) {                                               // waking: the hand swings past now and settles on it
                    float ha = degAt(nowT) * Motion.spring(hq);
                    p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(2 * dp); p.setColor(Metro.ACCENT);
                    c.drawLine(px(ha, 58 * dp), py(ha, 58 * dp), px(ha, 78 * dp), py(ha, 78 * dp), p);
                    postInvalidateOnAnimation();
                } else tickT(c, zoom ? zoomFrom : nowT, 58, 78, HomeTimeline.withA(Metro.ACCENT, Math.round(255 * (0.55f + 0.45f * pulse))), 2 + pulse, sweep);
            }
            if (!zoom && scrubAt < 0) {                                              // the hours: faint ticks that light up one after another on waking
                p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(Math.max(1f, dp));
                for (int hh = 0; hh < 24; hh++) {
                    float tq = Motion.boot(200 + hh * 28L, 160);
                    if (tq <= 0) continue;
                    float a0 = hh * 15;
                    p.setColor(tq < 1 ? HomeTimeline.withA(Metro.ACCENT, Math.round(255 * tq)) : HomeTimeline.withA(Metro.DIM, hh % 6 == 0 ? 0x88 : 0x44));
                    c.drawLine(px(a0, 73 * dp), py(a0, 73 * dp), px(a0, (hh % 6 == 0 ? 78 : 76) * dp), py(a0, (hh % 6 == 0 ? 78 : 76) * dp), p);
                }
            }
            if (zoom) {                                                              // the zoomed ring's hours
                tp.setTextAlign(Paint.Align.CENTER); tp.setTypeface(MetroShade.mono(ms.l)); tp.setTextSize(8 * sd); tp.setColor(Metro.DIM);
                for (long h = (zoomFrom / 3600000L + 1) * 3600000L; h < zoomFrom + ZOOM; h += 3600000L) {
                    float a = degAt(h);
                    tickT(c, h, 73, 78, Metro.DIM, 1, 360);
                    c.drawText(Day.hm(h).substring(0, 2), px(a, 54 * dp), py(a, 54 * dp) + 3 * dp, tp);
                }
                tp.setColor(Metro.ACCENT); c.drawText("NEXT 6 H \u00b7 PINCH IN", cx, cy + 46 * dp, tp);
            }
        }
        if (moving != null) {                                                  // the event being moved or stretched: where it would go
            arcT(c, 68, 12, HomeTimeline.withA(Metro.ACCENT, 0x90), moveBegin, moveEnd, 360);
        }
        boolean reading = readIdx >= 0 && System.currentTimeMillis() < readUntil && scrubAt < 0 && moving == null && f.ringRead[readIdx] != null;
        if (reading) {                                                         // the ring being read: a thin bracket either side
            float rr = readIdx == 0 ? 100 : readIdx == 1 ? 84 : 68;
            p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(Math.max(1f, dp)); p.setColor(Metro.ACCENT);
            c.drawCircle(cx, cy, (rr + 6) * dp, p); c.drawCircle(cx, cy, (rr - 6) * dp, p);
        }
        if (mode == 1 && !cancelled && ringHit < 0) {                          // the pointer on the outer rings
            r.set(cx - 100 * dp, cy - 100 * dp, cx + 100 * dp, cy + 100 * dp);
            p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(12 * dp); p.setColor(Metro.TEXT); c.drawArc(r, ptr - 90 - 5, 10, false, p);
        }
        // the hero in the centre
        tp.setTextAlign(Paint.Align.CENTER);
        String label = f.label, big = f.big, sub = f.sub;
        if (f.scrub && scrubAt >= 0) {
            HomeData.Item hero = null;
            long base = HomeData.dayStart() + scrubDay * 86400000L;
            for (HomeData.Item e : ringEvents()) if (e.at >= base + scrubAt) { hero = e; break; }
            label = dayWord(); big = Day.hm(base + scrubAt);
            sub = hero == null ? "NOTHING AFTER" : Day.hm(hero.at) + " " + hero.title.toUpperCase(Locale.getDefault());
        } else if (moving != null) {
            label = (moveEdge == 0 ? "MOVE" : moveEdge < 0 ? "START" : "END") + " \u00b7 LIFT TO CONFIRM"; big = Day.hm(moveEdge > 0 ? moveEnd : moveBegin);
            sub = (moveEdge > 0 ? "FROM " + Day.hm(moveBegin) : "UNTIL " + Day.hm(moveEnd)) + " " + moving.title.toUpperCase(Locale.getDefault());
        } else if (reading) {
            String[] rd = f.ringRead[readIdx];
            label = rd[0]; big = rd[1]; sub = rd[2];
        } else if (f.scrub) {                                                  // the next three events (a sideways swipe steps), minus the dismissed
            ArrayList<HomeData.Item> up = upcoming();
            long now0 = System.currentTimeMillis();
            HomeData.Item first = up.isEmpty() ? null : up.get(0);
            if (heroIdx == 0 && (first == null || first.at - now0 > 30 * 60000L)) {   // nothing in the next half hour: the time now
                label = "NOW"; big = Day.hm(now0);
                sub = first == null ? "NOTHING NEXT" : "NEXT " + Day.hm(first.at) + " " + first.title.toUpperCase(Locale.getDefault());
            } else {
                HomeData.Item e = up.get(Math.min(heroIdx, up.size() - 1));
                long now = System.currentTimeMillis();
                label = e.title; big = Day.hm(e.at);
                sub = (e.at > now ? "IN " + Ops.dur(e.at - now).toUpperCase(Locale.ROOT) : "ON NOW") + (up.size() > 1 ? " \u00b7 " + (Math.min(heroIdx, up.size() - 1) + 1) + "/" + up.size() : "");
            }
        }
        boolean staged = st != null && !(f.scrub && scrubAt >= 0) && moving == null && !reading;
        if (staged) {                                                          // what the phone is doing takes the centre
            label = st.label; big = st.kind == Stage.MUSIC && mode == 7 && musicF >= 0 ? Stage.mmss((long) (musicF * Link.mDur)) : st.big; sub = st.sub;
        } else if (f.scrub && scrubAt < 0 && moving == null && !reading && "NOTHING NEXT".equals(sub) && HomeData.topMoment != null) sub = HomeData.topMoment;   // the moment that fits now
        heard = (label + ". " + big + ". " + sub).toLowerCase(Locale.getDefault());   // what TalkBack reads for the centre
        tp.setTypeface(MetroShade.mono(ms.l)); tp.setTextSize(9 * sd); tp.setColor(staged ? st.col : reading || moving != null || (scrubAt >= 0 && f.scrub) ? Metro.ACCENT : f.scrub ? HomeData.ORANGE : f.ringCol[0]);
        // the centre's three lines, stacked on the big one's capitals so they stay centred at any text size
        int labelCol = tp.getColor();
        boolean deck = staged && st.kind == Stage.MUSIC;                         // the player's time: mono, a counter
        tp.setTypeface(deck ? MetroShade.mono(ms.l) : MetroShade.light); tp.setTextSize((deck ? 24 : big.length() > 5 ? 26 : 34) * sd);
        while (tp.measureText(big) > 104 * dp && tp.getTextSize() > 14 * dp) tp.setTextSize(tp.getTextSize() * 0.9f);   // inside the day ring
        float capB = tp.getTextSize() * 0.73f, bigBase = cy + capB / 2 - 2 * dp, small = 9 * sd * 0.73f;
        tp.setColor(Metro.TEXT);
        if (staged && Motion.on(ms.l)) {                                         // a counter (a timer, the track, a walk): its digits roll
            if (!big.equals(bigNow)) { bigWas = bigNow; bigNow = big; bigAt = Motion.now(); }
            float oq = Motion.clamp((Motion.now() - bigAt) / 260f);
            if (oq < 1) postInvalidateOnAnimation();
            Motion.odometer(c, tp, big, bigWas, oq, cx, bigBase);
        } else c.drawText(scrubAt >= 0 ? big : Motion.decode(big, Motion.boot(120, 520)), cx, bigBase, tp);
        tp.setTypeface(MetroShade.mono(ms.l)); tp.setTextSize(9 * sd); tp.setColor(labelCol);
        c.drawText(Metro.shrink(tp, label.toUpperCase(Locale.getDefault()), 100 * dp), cx, bigBase - capB - 8 * dp, tp);
        tp.setColor(Metro.DIM); tp.setTextSize(9 * sd);             // the label may have shrunk the paint
        c.drawText(Metro.shrink(tp, sub.toUpperCase(Locale.getDefault()), 100 * dp), cx, bigBase + 8 * dp + small, tp);
        if (!staged && HomeViews.of(ms.l) == HomeViews.WORLD && !reading) moon(c, cx, bigBase + 8 * dp + small + 14 * dp, 6 * dp);
        // the four view chips
        for (int i = 0; i < n(); i++) {
            boolean on = i == pick;
            boolean pointed = mode == 1 && i == point && !cancelled;
            float bq = Motion.boot(220 + i * 70, 300), cq = chg.q("t" + i, 450);   // arriving; its value just changed
            if (bq <= 0) continue;
            int tsc = bq < 1 ? c.saveLayerAlpha(tx[i] - 8 * dp, ty[i] - 8 * dp, tx[i] + tw() + 8 * dp, ty[i] + th() + 8 * dp, Math.round(255 * bq)) : c.save();
            c.translate(Motion.jitter(bq, 4 * dp, i), 0);
            if (cq < 1) pointed = true;                                             // a change flashes the tile
            r.set(tx[i], ty[i], tx[i] + tw(), ty[i] + th());
            if (pointed) r.inset(-3 * dp, -3 * dp);
            cut(r, 8 * dp);
            int edge = on || pointed ? Metro.ACCENT : Metro.LINE;
            p.setStyle(Paint.Style.FILL); p.setColor(0xFF000000); c.drawPath(path, p);   // solid: the map never shows through a tile's text
            if (on || pointed) { p.setColor(HomeTimeline.withA(edge, 0x22)); c.drawPath(path, p); }
            p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(Math.max(1f, on || pointed ? 2 * dp : dp)); p.setColor(HomeTimeline.withA(edge, on || pointed ? 0xFF : mode == 1 ? 0x55 : 0xAA)); c.drawPath(path, p);
            tp.setTextAlign(Paint.Align.LEFT); tp.setTypeface(MetroShade.mono(ms.l)); tp.setTextSize(8 * sd); tp.setColor(HomeTimeline.withA(edge, 0xFF));
            if (!on && !pointed) tp.setColor(Metro.DIM);
            c.drawText(HomeViews.NAMES[i], r.left + 9 * dp, r.top + 7 * dp + tp.getTextSize() * 0.73f, tp);   // the key's capitals 7 dp from the top
            String val = lens[i];
            tp.setTypeface(MetroShade.mono(ms.l)); tp.setTextSize(11 * sd);
            tp.setColor(HomeOne.lensAlert[i] ? HomeData.RED : on ? Metro.ACCENT : Metro.SUB);
            c.drawText(Metro.shrink(tp, val == null ? "--" : Motion.decode(val, Math.min(bq, cq)), tw() - 14 * dp), r.left + 9 * dp, r.bottom - 8 * dp, tp);   // the value sits 8 dp off the bottom
            c.restoreToCount(tsc);
        }
        spendBox(c, cx, cy);
        sideBox(c, cx, cy);
        guide(c, cx, cy);
    }

    /** the spending tracker, left of the rings between the two left chips: this week, today, and the week as seven bars
     *  from Monday (today at full strength); a tap opens the week by shop and each payment (MetroStart.K_SPEND) */
    void spendBox(Canvas c, float cx, float cy) {
        spBox.setEmpty(); spBw = 0;
        Object[] sp = spend;
        float bw = Math.min(tw(), cx - 114 * dp), bh = 66 * dp;      // clear of the outer ring and its marks
        if (sp == null || bw < 60 * dp) return;
        float bq = Motion.boot(500, 300);
        if (bq <= 0) return;
        int sc = bq < 1 ? c.saveLayerAlpha(0, cy - bh / 2 - 4 * dp, bw + 4 * dp, cy + bh / 2 + 4 * dp, Math.round(255 * bq)) : c.save();
        r.set(0, cy - bh / 2, bw, cy + bh / 2);
        spBox.set(r);
        boolean down = mode == 9 && !moved;
        if (down) r.inset(-3 * dp, -3 * dp);
        cut(r, 8 * dp);
        p.setStyle(Paint.Style.FILL); p.setColor(0xFF000000); c.drawPath(path, p);
        if (down) { p.setColor(HomeTimeline.withA(Metro.ACCENT, 0x22)); c.drawPath(path, p); }
        p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(Math.max(1f, down ? 2 * dp : dp)); p.setColor(HomeTimeline.withA(down ? Metro.ACCENT : Metro.LINE, down ? 0xFF : 0xAA)); c.drawPath(path, p);
        float lx = r.left + 9 * dp, inner = r.width() - 14 * dp;
        tp.setTextAlign(Paint.Align.LEFT); tp.setTypeface(MetroShade.mono(ms.l));
        tp.setTextSize(8 * sd); tp.setColor(Metro.DIM);
        String[] nt = sp.length > 3 ? (String[]) sp[3] : null;
        int bar = spBar >= 0 && spBar < 7 && nt != null ? spBar : -1;
        String dn = bar < 0 ? null : new java.text.SimpleDateFormat("EEE", Locale.getDefault()).format(new java.util.Date(Spend.weekStart(System.currentTimeMillis()) + bar * 86400000L + 43200000L)).toUpperCase(Locale.getDefault());
        c.drawText(dn != null ? dn : "SPENT", lx, r.top + 7 * dp + tp.getTextSize() * 0.73f, tp);
        tp.setTextSize(11 * sd); tp.setColor(dn != null ? HomeData.ORANGE : Metro.SUB);
        float vy = r.top + 7 * dp + 8 * sd * 0.73f + 6 * dp + 11 * sd * 0.73f;
        String big = dn != null ? nt[bar] : (String) sp[0];
        int dot = big.indexOf(" \u00b7 ");
        c.drawText(Metro.shrink(tp, dot > 0 ? big.substring(0, dot) : big, inner), lx, vy, tp);
        tp.setTextSize(8 * sd); tp.setColor(Metro.DIM);
        c.drawText(Metro.shrink(tp, (dn != null ? (dot > 0 ? big.substring(dot + 3) : "") : "today " + sp[1]).toUpperCase(Locale.getDefault()), inner), lx, vy + 5 * dp + 8 * sd * 0.73f, tp);
        long[] by = (long[]) sp[2];
        long max = 1; for (long v : by) max = Math.max(max, v);
        int today = (int) ((Spend.dayStart(System.currentTimeMillis()) - Spend.weekStart(System.currentTimeMillis())) / 86400000L);
        float top = vy + 9 * dp + 8 * sd * 0.73f, bot = r.bottom - 7 * dp, gap = 2 * dp, w1 = (inner - 6 * gap) / 7f;
        p.setStyle(Paint.Style.FILL);
        for (int i = 0; i < 7 && bot - top >= 4 * dp; i++) {           // no room at the largest font sizes: no bars
            float h = Math.max(dp, (bot - top) * by[i] / (float) max), x = lx + i * (w1 + gap);
            p.setColor(i == bar ? Metro.ACCENT : i == today ? HomeData.ORANGE : HomeTimeline.withA(i < today ? Metro.SUB : Metro.RULE, i < today ? 0x99 : 0xFF));
            c.drawRect(x, bot - h, x + w1, bot, p);
            spBx = lx; spBw = w1; spBg = gap;
        }
        c.restoreToCount(sc);
    }

    /** the box right of the rings, the spend box's partner: departures while you are at a stop, else the weather; a drag across it reads one departure or hour,
     *  a tap opens Departures or the weather page (SideBox) */
    void sideBox(Canvas c, float cx, float cy) {
        sdBox.setEmpty(); sdX0 = 0; sdW = 0;
        SideBox.Data s = side;
        float W = getWidth(), bw = Math.min(tw(), cx - 114 * dp), bh = 66 * dp;
        if (s == null || bw < 60 * dp) return;
        float bq = Motion.boot(560, 300);
        if (bq <= 0) return;
        int sc = bq < 1 ? c.saveLayerAlpha(W - bw - 4 * dp, cy - bh / 2 - 4 * dp, W, cy + bh / 2 + 4 * dp, Math.round(255 * bq)) : c.save();
        r.set(W - bw, cy - bh / 2, W, cy + bh / 2);
        sdBox.set(r);
        boolean down = mode == 10 && !moved;
        if (down) r.inset(-3 * dp, -3 * dp);
        cut(r, 8 * dp);
        p.setStyle(Paint.Style.FILL); p.setColor(0xFF000000); c.drawPath(path, p);
        if (down) { p.setColor(HomeTimeline.withA(Metro.ACCENT, 0x22)); c.drawPath(path, p); }
        p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(Math.max(1f, down ? 2 * dp : dp)); p.setColor(HomeTimeline.withA(down ? Metro.ACCENT : Metro.LINE, down ? 0xFF : 0xAA)); c.drawPath(path, p);
        float lx = r.left + 9 * dp, inner = r.width() - 14 * dp;
        int n = s.n(), ix = sdIdx >= 0 && sdIdx < n ? sdIdx : -1;
        String head, big, sub; int bigCol = Metro.SUB;
        long nowT = System.currentTimeMillis();
        if (s.kind == SideBox.WEATHER) {
            head = ix >= 0 ? Day.hm(s.t[ix]) : "WEATHER";
            big = ix >= 0 ? Math.round(s.temp[ix]) + "\u00b0" : Math.round(s.now) + "\u00b0";
            sub = ix >= 0 ? Math.round(s.pop[ix]) + " % RAIN" : (Float.isNaN(s.hi) ? "" : "H " + Math.round(s.hi) + "  L " + Math.round(s.lo));
        } else {
            int k = ix >= 0 ? ix : 0;
            long min = Math.max(0, (s.at[k] - nowT + 30000) / 60000);
            head = (s.line[k] + " " + s.dest[k]).trim();
            big = ix >= 0 ? Day.hm(s.at[k]) : min == 0 ? "now" : min + " min";
            bigCol = s.delay[k] > 0 ? HomeData.RED : s.live[k] ? HomeData.GREEN : Metro.SUB;
            StringBuilder b2 = new StringBuilder();
            if (ix >= 0) b2.append(min == 0 ? "NOW" : "IN " + min + " MIN").append(s.delay[k] > 0 ? "  +" + s.delay[k] : "");
            else { b2.append("THEN"); for (int i = 1; i < n && i < 3; i++) b2.append(' ').append(Math.max(0, (s.at[i] - nowT + 30000) / 60000)); if (n == 1) b2.append(" \u2014"); }
            sub = b2.toString();
        }
        tp.setTextAlign(Paint.Align.LEFT); tp.setTypeface(MetroShade.mono(ms.l));
        tp.setTextSize(8 * sd); tp.setColor(ix >= 0 ? Metro.ACCENT : Metro.DIM);
        c.drawText(Metro.shrink(tp, head.toUpperCase(Locale.getDefault()), inner), lx, r.top + 7 * dp + tp.getTextSize() * 0.73f, tp);
        tp.setTextSize(11 * sd); tp.setColor(bigCol);
        float vy = r.top + 7 * dp + 8 * sd * 0.73f + 6 * dp + 11 * sd * 0.73f;
        c.drawText(Metro.shrink(tp, big, inner), lx, vy, tp);
        tp.setTextSize(8 * sd); tp.setColor(Metro.DIM);
        c.drawText(Metro.shrink(tp, sub, inner), lx, vy + 5 * dp + 8 * sd * 0.73f, tp);
        float top = vy + 9 * dp + 8 * sd * 0.73f, bot = r.bottom - 7 * dp;
        if (bot - top >= 4 * dp) {
            sdX0 = lx; sdW = inner;
            p.setStyle(Paint.Style.FILL);
            if (s.kind == SideBox.WEATHER) {                                               // rain as bars, the temperature as a line over them
                float col = inner / n, lo = 1e9f, hi = -1e9f;
                for (float v : s.temp) { lo = Math.min(lo, v); hi = Math.max(hi, v); }
                if (hi - lo < 2) { hi += 1; lo -= 1; }
                for (int i = 0; i < n; i++) {
                    float x = lx + i * col;
                    float ph = Math.max(0f, (bot - top) * Math.min(100f, s.pop[i]) / 100f);
                    if (ph > 0.5f) { p.setColor(HomeTimeline.withA(i == ix ? Metro.ACCENT : HomeData.BLUE, i == ix ? 0xCC : 0x80)); c.drawRect(x + dp / 2, bot - ph, x + col - dp / 2, bot, p); }
                    else if (i == ix) { p.setColor(HomeTimeline.withA(Metro.ACCENT, 0x80)); c.drawRect(x + dp / 2, bot - dp, x + col - dp / 2, bot, p); }
                }
                p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(Math.max(1.2f, 1.5f * dp)); p.setColor(HomeData.ORANGE);
                path.reset();
                for (int i = 0; i < n; i++) {
                    float x = lx + i * col + col / 2, y = bot - (bot - top) * (s.temp[i] - lo) / (hi - lo);
                    if (i == 0) path.moveTo(x, y); else path.lineTo(x, y);
                }
                c.drawPath(path, p);
            } else {                                                                      // departures as ticks along the next 45 minutes
                p.setColor(HomeTimeline.withA(Metro.RULE, 0xFF)); c.drawRect(lx, bot - dp, lx + inner, bot, p);
                for (int i = 0; i < n; i++) {
                    float x = lx + SideBox.along(s.at[i], nowT, inner - 2 * dp);
                    p.setColor(i == ix ? Metro.ACCENT : s.delay[i] > 0 ? HomeData.RED : i == 0 ? HomeData.ORANGE : HomeTimeline.withA(Metro.SUB, 0xCC));
                    c.drawRect(x, top + (i == ix || i == 0 ? 0 : 4 * dp), x + 2 * dp, bot, p);
                }
            }
        }
        c.restoreToCount(sc);
    }

    /** the hour or departure under a finger at x: weather by the column, departures by the nearest tick */
    int sideIdxAt(float x) {
        SideBox.Data s = side;
        if (s == null || sdW <= 0) return -1;
        int n = s.n();
        if (n == 0) return -1;
        if (s.kind == SideBox.WEATHER) return Math.max(0, Math.min(n - 1, (int) ((x - sdX0) / (sdW / n))));
        float[] xs = new float[n];
        for (int i = 0; i < n; i++) xs[i] = sdX0 + SideBox.along(s.at[i], System.currentTimeMillis(), sdW - 2 * dp);
        return SideBox.nearest(xs, x);
    }

    // ================================================================ the gesture guide

    /** until when the guide shows (uptime); shown once on first use, again with "help" in the terminal or from Settings */
    static long guideUntil;
    static final String[][] GUIDE = {
        {"centre", "hold: Ask  \u00b7  swipe: what's next  \u00b7  up: what now"},
        {"day ring", "tap: open  \u00b7  hold: move it"},
        {"", "hold an end: stretch  \u00b7  hold a gap: plan"},
        {"", "two fingers: zoom the day"},
        {"rings", "tap: reading  \u00b7  hold: open"},
        {"outer", "drag round: scrub the day"},
        {"tiles", "tap: switch"},
    };

    static java.lang.ref.WeakReference<HomeDial> last;
    static void showGuide() {
        guideUntil = android.os.SystemClock.uptimeMillis() + 9000;
        HomeDial d = last == null ? null : last.get();
        if (d != null) d.postInvalidate();
    }

    void guide(Canvas c, float cx, float cy) {
        long up = android.os.SystemClock.uptimeMillis();
        if (guideUntil == 0 && !Prefs.of(ms.l).getBoolean("dlGuide", false)) { Prefs.of(ms.l).edit().putBoolean("dlGuide", true).apply(); showGuide(); }
        if (up >= guideUntil) return;
        postInvalidateDelayed(guideUntil - up);
        float h = (GUIDE.length * 20 + 44) * dp, top = cy - h / 2, l = 14 * dp, r = getWidth() - 14 * dp;
        p.setStyle(Paint.Style.FILL); p.setColor(0xF0000000);
        c.drawRect(l, top, r, top + h, p);
        p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(Math.max(1f, dp)); p.setColor(Metro.ACCENT);
        c.drawRect(l, top, r, top + h, p);
        tp.setTypeface(MetroShade.mono(ms.l)); tp.setTextAlign(Paint.Align.LEFT);
        tp.setTextSize(10 * sd); tp.setColor(Metro.ACCENT);
        c.drawText("// GESTURES  \u00b7  TAP TO CLOSE", l + 12 * dp, top + 22 * dp, tp);
        tp.setTextSize(11 * sd);
        float kw = 0; for (String[] g : GUIDE) kw = Math.max(kw, tp.measureText(g[0]));   // the key column as wide as its longest key
        float kx = l + 12 * dp, vx = kx + kw + 10 * dp;
        for (int i = 0; i < GUIDE.length; i++) {
            float y = top + (44 + i * 20) * dp;
            tp.setTextSize(11 * sd); tp.setColor(HomeData.ORANGE);
            c.drawText(GUIDE[i][0], kx, y, tp);
            tp.setColor(Metro.TEXT);
            c.drawText(Metro.shrink(tp, GUIDE[i][1], r - vx - 8 * dp), vx, y, tp);
        }
    }

    static float dayMinutes(long ms) {
        java.util.Calendar k = java.util.Calendar.getInstance(); k.setTimeInMillis(ms);
        return k.get(java.util.Calendar.HOUR_OF_DAY) * 60 + k.get(java.util.Calendar.MINUTE);
    }

    /** the day ring's extras (today): daylight, the usual focus window, rain bands, the usual sleep, the alarm, when to
     *  leave, the notifications' arrival; only as far as the boot has swept */
    /** WORLD: tonight's darkness as a violet band and the visible passes (ISS, Tiangong, a Starlink train) as ticks, outside
     *  the rings on the day's clock */
    void sky(Canvas c, float cx, float cy, float sweep) {
        HudRenderer.Data d = HudBus.data;
        if (d == null || Double.isNaN(d.obsLat)) return;
        long now = System.currentTimeMillis(), a = HomeData.dayStart();
        if (now - darkAt > 600000L) {
            darkAt = now;
            java.util.ArrayList<long[]> L = new java.util.ArrayList<long[]>();
            long s0 = -1;
            for (long t = a; t <= a + 86400000L; t += 600000L) {
                boolean dark;
                try { dark = Astro.pos(Astro.SUN, t, d.obsLat, d.obsLon)[0] < -18; } catch (Throwable e) { return; }
                if (dark && s0 < 0) s0 = t;
                if ((!dark || t + 600000L > a + 86400000L) && s0 >= 0) { L.add(new long[]{s0, t}); s0 = -1; }
            }
            darkC = L;
        }
        for (long[] g : darkC) arcT(c, 112, 3, HomeTimeline.withA(HomeData.VIOLET, 0xAA), g[0], g[1], sweep);
        for (int i = 0; i < d.pass.length; i++) {
            Sat.Pass ps = d.pass[i];
            if (ps == null || ps.visStart <= 0 || ps.visStart < a || ps.visStart >= a + 86400000L) continue;
            tickT(c, ps.peak > 0 ? ps.peak : ps.visStart, 106, 120, HomeData.CYAN, 2.5f, sweep);
        }
    }

    /** The player: the outer ring as a tape of 72 segments lit up to the position, a playhead with a split red and cyan
     *  copy either side of it, the middle ring as a reel of dashes turning while it plays, and previous, play/pause and
     *  next as chamfered keys set into the bottom of the tape (a tap acts; a drag elsewhere on the tape seeks). */
    void player(Canvas c, float cx, float cy, Stage st) {
        boolean playing = Link.mState == 3;
        float f = mode == 7 && musicF >= 0 ? musicF : Math.max(0, st.ring);
        if (Link.mTitle != null && !Link.mTitle.equals(tapeTitle)) {
            boolean was = tapeTitle != null;
            tapeTitle = Link.mTitle; tapeAt = Motion.on(ms.l) ? Motion.now() : -1;
            if (was && tapeAt >= 0) MetroFx.cue(ms.l, MetroFx.TAPE);              // a new track (not the first sight of one)
        }
        if (tapeAt >= 0 && mode != 7) {                                            // a new track: the tape counts up to where it is
            float lq = Motion.clamp((Motion.now() - tapeAt) / 600f);
            if (lq < 1) { f = f * Motion.out(lq); postInvalidateOnAnimation(); } else tapeAt = -1;
        }
        float sw = Motion.boot(0, 650);
        r.set(cx - 100 * dp, cy - 100 * dp, cx + 100 * dp, cy + 100 * dp);
        p.setStyle(Paint.Style.STROKE); p.setStrokeCap(Paint.Cap.BUTT);
        p.setStrokeWidth(11 * dp); p.setColor(0xFF000000); c.drawArc(r, 0, 360, false, p);   // the tape replaces the ring
        p.setStrokeWidth(8 * dp);
        for (int i = 0; i < 72; i++) {
            float a = i * 5;
            if (a > 360 * sw) break;
            boolean lit = a / 360f < f;
            p.setColor(lit ? HomeTimeline.withA(st.col, i % 6 == 0 ? 0xFF : 0xCC) : Metro.RULE);
            c.drawArc(r, a - 90 + 0.8f, 3.4f, false, p);
        }
        float ha = f * 360;                                                       // the playhead, a split copy either side
        p.setStrokeWidth(Math.max(1.5f, 2 * dp));
        p.setColor(HomeTimeline.withA(HomeData.RED, 0x99)); c.drawLine(px(ha - 1.4f, 92 * dp), py(ha - 1.4f, 92 * dp), px(ha - 1.4f, 108 * dp), py(ha - 1.4f, 108 * dp), p);
        p.setColor(HomeTimeline.withA(HomeData.CYAN, 0x99)); c.drawLine(px(ha + 1.4f, 92 * dp), py(ha + 1.4f, 92 * dp), px(ha + 1.4f, 108 * dp), py(ha + 1.4f, 108 * dp), p);
        p.setColor(Metro.TEXT); c.drawLine(px(ha, 90 * dp), py(ha, 90 * dp), px(ha, 110 * dp), py(ha, 110 * dp), p);
        // the reel: twelve dashes on the middle ring, turning while it plays (still on Reduce motion)
        r.set(cx - 84 * dp, cy - 84 * dp, cx + 84 * dp, cy + 84 * dp);
        p.setStrokeWidth(11 * dp); p.setColor(0xFF000000); c.drawArc(r, 0, 360, false, p);
        float rot = playing && !Metro.calm && (HudBus.data == null || !HudBus.data.saver) ? (android.os.SystemClock.uptimeMillis() % 30000L) / 30000f * 360f : 0;
        p.setStrokeWidth(6 * dp); p.setColor(HomeTimeline.withA(st.col, playing ? 0x88 : 0x44));
        for (int i = 0; i < 12; i++) c.drawArc(r, rot + i * 30 - 90, 18, false, p);
        HudRenderer.Data bd = HudBus.data;                                         // the reel turns at 8 frames a second, only on screen and not on battery saver
        if (playing && !Metro.calm && isShown() && hasWindowFocus() && (bd == null || !bd.saver)) postInvalidateDelayed(125);
        // the keys, set into the tape's bottom arc
        RectF[] bs = new RectF[3];
        float ks = 26 * dp;
        boolean flash = android.os.SystemClock.uptimeMillis() - keyAt < 250;
        if (flash) postInvalidateDelayed(260);
        for (int k = 0; k < 3; k++) {
            float a = Stage.KEY_DEG[k], kx = px(a, 100 * dp), ky = py(a, 100 * dp);
            RectF q = new RectF(kx - ks / 2, ky - ks / 2, kx + ks / 2, ky + ks / 2);
            bs[k] = q;
            boolean hot = (mode == 8 && btnIdx == k) || (flash && keyIdx == k);
            cut(q, 6 * dp);
            p.setStyle(Paint.Style.FILL); p.setColor(hot ? HomeTimeline.withA(st.col, 0x55) : 0xFF000000); c.drawPath(path, p);
            p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(Math.max(1f, (k == 1 || hot ? 1.6f : 1f) * dp)); p.setColor(k == 1 || hot ? st.col : Metro.LINE); c.drawPath(path, p);
            glyph(c, k, kx, ky, 6 * dp, playing, k == 1 ? st.col : Metro.TEXT);
        }
        musicBtn = bs;
        p.setStrokeCap(Paint.Cap.BUTT);
    }

    /** a transport glyph centred on (x, y), g its half height: 0 previous, 1 play or pause, 2 next */
    void glyph(Canvas c, int kind, float x, float y, float g, boolean playing, int col) {
        p.setStyle(Paint.Style.FILL); p.setColor(col);
        Path t = new Path();
        if (kind == 1 && playing) { c.drawRect(x - g * 0.8f, y - g, x - g * 0.25f, y + g, p); c.drawRect(x + g * 0.25f, y - g, x + g * 0.8f, y + g, p); return; }
        if (kind == 1) { t.moveTo(x - g * 0.6f, y - g); t.lineTo(x + g, y); t.lineTo(x - g * 0.6f, y + g); t.close(); c.drawPath(t, p); return; }
        float dir = kind == 2 ? 1 : -1;
        t.moveTo(x - dir * g * 0.7f, y - g); t.lineTo(x + dir * g * 0.45f, y); t.lineTo(x - dir * g * 0.7f, y + g); t.close(); c.drawPath(t, p);
        float bx = x + dir * g * 0.55f;
        c.drawRect(Math.min(bx, bx + dir * g * 0.3f), y - g, Math.max(bx, bx + dir * g * 0.3f), y + g, p);
    }

    /** the moon tonight as a small disc, lit as much as it is */
    void moon(Canvas c, float x, float y, float r) {
        double[] ph;
        try { ph = Astro.moonPhase(System.currentTimeMillis()); } catch (Throwable t) { return; }
        float lit = (float) ph[0];
        p.setStyle(Paint.Style.FILL); p.setColor(Metro.TEXT); c.drawCircle(x, y, r, p);
        p.setColor(0xFF000000); c.drawCircle(x + (ph[1] > 0.5 ? -1 : 1) * 2 * r * lit, y, r, p);
        p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(Math.max(1f, dp * 0.8f)); p.setColor(Metro.LINE); c.drawCircle(x, y, r, p);
    }

    void dayExtras(Canvas c, float cx, float cy, float sweep) {
        HudRenderer.Data d = HudBus.data;
        long a = HomeData.dayStart(), D = 86400000L;
        if (sunC != null && sunC[0] > 0 && sunC[1] > sunC[0]) {                // daylight: a warm tint on the track (today's, and tomorrow's in a zoom)
            arcT(c, 68, 8, HomeTimeline.withA(HomeData.YELLOW, 0x26), sunC[0], sunC[1], sweep);
            if (zoom) arcT(c, 68, 8, HomeTimeline.withA(HomeData.YELLOW, 0x26), sunC[0] + D, sunC[1] + D, sweep);
        }
        if (focusC != null && focusC[1] > focusC[0]) arcT(c, 68, 8, HomeTimeline.withA(HomeData.VIOLET, 0x8C), focusC[0], focusC[1], sweep);   // the usual focus window
        if (d != null && d.hrT != null && d.hrPop != null) for (int i = 0; i < d.hrT.length && i < d.hrPop.length; i++) {   // rain bands
            if (d.hrPop[i] < 30) continue;
            arcT(c, 76.5f, 2, HomeTimeline.withA(HomeData.BLUE, Math.round(Math.min(100, d.hrPop[i]) * 2.4f)), d.hrT[i], d.hrT[i] + 3600000L, sweep);
        }
        if (sleepC != null) {                                                    // the usual sleep, just inside: last night's end and tonight's start
            long bed = sleepC[0] * 60000L, up = (sleepC[1] % 1440) * 60000L;
            long bedT = a + bed, upT = a + up + (up < bed % D ? D : 0);
            int col = HomeTimeline.withA(HomeData.VIOLET, 0x88);
            arcT(c, 59, 2, col, bedT - D, upT - D, sweep);
            arcT(c, 59, 2, col, bedT, upT, sweep);
        }
        cookClock(c, sweep);
        if (d != null && d.alarmAt > 0) tickT(c, d.alarmAt, 56, 79, HomeData.YELLOW, 2, sweep);   // the alarm
        for (long t : leaveC) tickT(c, t, 73, 80, HomeData.ORANGE, 2, sweep);   // when to leave
        p.setStyle(Paint.Style.FILL); p.setColor(HomeTimeline.withA(Metro.ACCENT, 0xC0));
        long[] nw = Link.nWhen;
        for (int i = 0; nw != null && i < nw.length && i < 40; i++) {          // the notifications' arrival
            float s0 = degAt(nw[i]);
            if (s0 >= 0 && s0 <= sweep) c.drawCircle(px(s0, 54 * dp), py(s0, 54 * dp), 1.6f * dp, p);
        }
    }

    /** the kitchen on the day ring: each running timer, dinner step and ferment check is an arc from now to when it rings, just inside the
     *  day track, with a tick at the end (a timer cyan, a dinner step green, a ferment violet), so the oven, the rice and the rest read as
     *  one picture next to the day; a tap on the ring near one says what it is */
    void cookClock(Canvas c, float sweep) {
        long now = System.currentTimeMillis();
        if (now - cooksAt > 900) {
            cooksAt = now;
            ArrayList<String[]> L = new ArrayList<String[]>();
            try { for (String[] f : Kitchen.cues(ms.l)) { long at = Long.parseLong(f[1]); if (at > now - 1000 && at < ringFrom() + ringSpan()) L.add(f); } } catch (Throwable ignored) { }
            cooks = L;
        }
        if (cooks.isEmpty()) return;
        for (String[] f : cooks) {
            long at = Long.parseLong(f[1]);
            int col = "timer".equals(f[2]) ? HomeData.CYAN : "step".equals(f[2]) ? HomeData.GREEN : HomeData.VIOLET;
            arcT(c, 62, 3, HomeTimeline.withA(col, 0xAA), now, at, sweep);
            tickT(c, at, 57, 67, col, 2.5f, sweep);
        }
        postInvalidateDelayed(1000);                                              // the arcs shorten as they run down
    }

    /** the cue near an angle of the day ring, as "label \u00b7 in 12 min", or null */
    String cookAt(float a) {
        long now = System.currentTimeMillis(); String best = null; float bd = 9f;
        for (String[] f : cooks) {
            long at = Long.parseLong(f[1]);
            float da = Math.abs(degAt(at) - a); if (da > 180) da = 360 - da;
            if (degAt(at) >= 0 && da < bd) { bd = da; long m = Math.max(0, (at - now + 30000) / 60000); best = f[3].replaceFirst("^fer#\\d+ ", "") + " \u00b7 " + (m < 1 ? "now" : m < 60 ? "in " + m + " min" : "at " + Day.hm(at)); }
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

    /** 0..1: the idle pulse of the hand at now (after 8 s without a touch, motion on, not on battery saver); 0 otherwise */
    float idlePulse() {
        long up = Motion.now();
        if (!pulseOn || !isShown() || up - ms.touchAt < 8000 || !Motion.on(ms.l)) return 0;
        if (up - saverAt > 10000) {
            saverAt = up;
            try { saverC = ((android.os.PowerManager) ms.l.getSystemService(android.content.Context.POWER_SERVICE)).isPowerSaveMode(); } catch (Throwable t) { saverC = false; }
        }
        if (saverC) return 0;
        postInvalidateDelayed(66);                                             // about 15 frames a second while it pulses
        return 0.5f + 0.5f * (float) Math.sin(up / 2200.0 * 2 * Math.PI);
    }

    /** an arc on a ring of radius rad (dp), from start degrees (clockwise from midnight) for sweep degrees */
    void arc(Canvas c, float cx, float cy, float rad, float width, int col, float start, float sweep) {
        r.set(cx - rad * dp, cy - rad * dp, cx + rad * dp, cy + rad * dp);
        p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(width * dp); p.setColor(col);
        c.drawArc(r, start - 90, sweep, false, p);
    }

    /** which ring a distance from the centre is on (0 outer, 1 middle, 2 inner / day), or -1 */
    int ringAt(float rad) {
        float d = rad / dp;
        return Math.abs(d - 100) <= 7 ? 0 : Math.abs(d - 84) <= 7 ? 1 : Math.abs(d - 68) <= 7 ? 2 : -1;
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

    /** a ring's reading in the centre for four seconds */
    void readout(int i) {
        if (i < 0 || prof.ringRead[i] == null) return;
        readIdx = i; readUntil = System.currentTimeMillis() + 4000;
        performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK);
        invalidate();
        postDelayed(new Runnable() { public void run() { invalidate(); } }, 4100);
    }

    private int showTok;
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
    void confirmMove() {
        final HomeData.Item e = moving; final long nb = moveBegin, ne = moveEnd;
        moving = null; moveBegin = moveEnd = -1; invalidate();
        if (nb == e.at && ne == e.end) return;
        final android.content.Context c = ms.l;
        new Glass(c, true, null).list((ne - nb == e.end - e.at ? "Move " : "Change ") + e.title, "MOVE", new String[]{"To " + Day.hm(nb) + "-" + Day.hm(ne), "Leave it at " + Day.hm(e.at)}, -1, new Glass.Pick() { public void on(int w) {
            if (w != 0) return;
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
        } }).show();
    }

    // ================================================================ touch

    @Override boolean emptyAt(float x, float y) {
        if (y < 0) return false;
        place();
        if (y < dialH()) return tileAt(x, y) < 0 && !spBox.contains(x, y) && !sdBox.contains(x, y) && Math.hypot(x - cx(), y - cy()) > 128 * dp;
        return true;
    }

    float angleOf(float x, float y) {
        float a = (float) Math.toDegrees(Math.atan2(x - cx(), -(y - cy())));
        return a < 0 ? a + 360 : a;
    }

    /** the tile nearest the pointer's angle (within 38 degrees), or -1 */
    int sectorAt(float a) {
        int best = -1; float bd = 38;
        for (int i = 0; i < n(); i++) {
            float ta = (float) Math.toDegrees(Math.atan2(tx[i] + tw() / 2 - cx(), -(ty[i] + th() / 2 - cy())));
            if (ta < 0) ta += 360;
            float df = Math.abs(((a - ta + 540) % 360) - 180);
            if (df < bd) { bd = df; best = i; }
        }
        return best;
    }

    int tileAt(float x, float y) {
        for (int i = 0; i < n(); i++) if (x >= tx[i] && x < tx[i] + tw() && y >= ty[i] && y < ty[i] + th()) return i;
        return -1;
    }

    void pick(int i) {
        if (i < 0) return;
        performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK); MetroFx.sound(ms.l, MetroFx.TICK); ms.setHomeView(i);   // the whole home takes that view
    }

    @Override protected void onDetachedFromWindow() { ms.homeBusy = false; super.onDetachedFromWindow(); }

    void busy(boolean on) { ms.homeBusy = on; if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(on); }

    @Override public boolean onTouchEvent(MotionEvent e) {
        place();
        float x = e.getX(), y = e.getY(), slop = ViewConfiguration.get(getContext()).getScaledTouchSlop();
        // two fingers spread on the dial: the day ring zooms into the next six hours; pinched back: the whole day
        if (e.getActionMasked() == MotionEvent.ACTION_POINTER_DOWN && e.getPointerCount() == 2 && prof.scrub) {
            removeCallbacks(centreHold); removeCallbacks(ringHold); removeCallbacks(dayHold);
            if (mode == 2 && scrubL != null) scrubL.at(-1, 0);
            mode = 0; scrubAt = -1; scrubDay = 0; lastQ = -1; offEvents = null; moving = null; point = -1;
            pinching = true; spread0 = MetroStart.spread(e); busy(true); invalidate();
            return true;
        }
        if (pinching) {
            int act = e.getActionMasked();
            if (act == MotionEvent.ACTION_MOVE && e.getPointerCount() >= 2) {
                float sp = MetroStart.spread(e);
                if (!zoom && sp - spread0 > 60 * dp) { zoom = true; spread0 = sp; performHapticFeedback(HapticFeedbackConstants.LONG_PRESS); invalidate(); }
                else if (zoom && spread0 - sp > 60 * dp) { zoom = false; spread0 = sp; performHapticFeedback(HapticFeedbackConstants.LONG_PRESS); invalidate(); }
            }
            if (act == MotionEvent.ACTION_UP || act == MotionEvent.ACTION_CANCEL) { pinching = false; busy(false); }
            return true;
        }
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN: {
                if (scrubAt >= 0 && mode == 0) {                                    // a scrub that Ask put there (Show): a touch ends it, as lifting from a scrub does
                    showTok++; scrubAt = -1; scrubDay = 0; lastQ = -1; offEvents = null; if (scrubL != null) scrubL.at(-1, 0);
                }
                if (android.os.SystemClock.uptimeMillis() < guideUntil) { guideUntil = 0; longDone = true; mode = 0; invalidate(); return true; }   // a tap closes the guide; the rest of the gesture is spent
                x0 = x; y0 = y; moved = false; cancelled = false; point = -1; scrubAt = -1; lastTick = -1; longDone = false; ringHit = -1;
                float rad = (float) Math.hypot(x - cx(), y - cy());
                if (y < dialH() && rad <= 128 * dp) ms.homeBusy = true;          // a second finger here zooms the dial, not the map
                int ti = y < dialH() ? tileAt(x, y) : -1;
                if (ti < 0 && !spBox.isEmpty() && spBox.contains(x, y)) { mode = 9; invalidate(); return true; }   // the spend box
                if (ti < 0 && !sdBox.isEmpty() && sdBox.contains(x, y)) { mode = 10; invalidate(); return true; }   // the box on the right
                Stage sg = stage;
                RectF[] mb = musicBtn;
                if (ti < 0 && mb != null) for (int k = 0; k < mb.length; k++) if (mb[k] != null && x >= mb[k].left - 6 * dp && x <= mb[k].right + 6 * dp && y >= mb[k].top - 6 * dp && y <= mb[k].bottom + 6 * dp) {
                    mode = 8; btnIdx = k; busy(true); invalidate(); return true;   // previous, play/pause, next
                }
                if (ti < 0 && sg != null && sg.kind == Stage.MUSIC && Link.mDur > 0 && rad >= 90 * dp && rad <= 112 * dp) {   // the track's ring: drag to seek
                    mode = 7; musicF = angleOf(x, y) / 360f; busy(true); performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK); invalidate(); return true;
                }
                if (ti >= 0) mode = 3;
                else if (y < dialH() && rad >= (prof.scrub ? 76 : 56) * dp && rad <= 128 * dp) {
                    mode = 1; ptr = angleOf(x, y); ringHit = ringAt(rad); point = ringHit >= 0 ? -1 : sectorAt(ptr); busy(true);
                    if (ringHit >= 0) postDelayed(ringHold, ViewConfiguration.getLongPressTimeout());
                }
                else if (y < dialH() && prof.scrub && rad >= 52 * dp && rad < 76 * dp) { mode = 2; busy(true); postDelayed(dayHold, ViewConfiguration.getLongPressTimeout()); }
                else if (y < dialH() && rad < (prof.scrub ? 52 : 56) * dp) { mode = 4; centreLong = false; busy(true); postDelayed(centreHold, ViewConfiguration.getLongPressTimeout()); }
                else mode = 5;
                invalidate();
                return true;
            }
            case MotionEvent.ACTION_MOVE: {
                if (Math.hypot(x - x0, y - y0) > slop) { moved = true; removeCallbacks(centreHold); removeCallbacks(ringHold); removeCallbacks(dayHold); }
                if (longDone && mode != 6) return true;                         // a hold acted: the rest of the gesture is spent
                if (mode == 9 && moved && spBw > 0) {                               // dragged across the spend box: the day's total and top shop
                    int b = Math.max(0, Math.min(6, (int) ((x - spBx) / (spBw + spBg))));
                    if (b != spBar) { spBar = b; performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK); invalidate(); }
                    return true;
                }
                if (mode == 10 && moved && sdW > 0) {                              // dragged across the right box: that hour, or that departure
                    int b = sideIdxAt(x);
                    if (b != sdIdx && b >= 0) { sdIdx = b; performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK); invalidate(); }
                    return true;
                }
                if (mode == 1 && moved && ringHit >= 0) { ringHit = -1; }          // a drag from a ring picks a view as before
                if (mode == 7) {
                    musicF = angleOf(x, y) / 360f;
                    int sg0 = (int) (musicF * 72);                                    // a tick for each segment of tape passed
                    if (sg0 != seekSeg) { seekSeg = sg0; MetroFx.cue(ms.l, MetroFx.SEEK); }
                    invalidate(); return true;
                }
                if (mode == 6) {                                                    // moving an event
                    long t = timeAt(angleOf(x, y)), q = zoom ? 300000L : 900000L;      // quarter hours (five minutes zoomed)
                    long len = moving.end - moving.at, nb = moveBegin, ne = moveEnd;
                    if (moveEdge == 0) { nb = Math.round((t - grabOff) / (double) q) * q; ne = nb + len; }   // the finger keeps its place on it
                    else if (moveEdge < 0) nb = Math.min(moving.end - q, Math.round(t / (double) q) * q);
                    else ne = Math.max(moving.at + q, Math.round(t / (double) q) * q);
                    if (nb != moveBegin || ne != moveEnd) { moveBegin = nb; moveEnd = ne; performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK); invalidate(); }
                    return true;
                }
                if (mode == 1) {
                    ptr = angleOf(x, y);
                    float rad = (float) Math.hypot(x - cx(), y - cy());
                    cancelled = rad < (prof.scrub ? 52 : 40) * dp;                  // dragged into the centre: a cancel
                    int pt = cancelled ? -1 : sectorAt(ptr);
                    if (pt != point) { point = pt; if (pt >= 0) performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK); }
                    invalidate();
                } else if (mode == 2 && zoom) {                                    // zoomed: five-minute steps through the next six hours
                    long t = timeAt(angleOf(x, y)) / 300000L * 300000L;
                    int day = (int) Math.floor((t - HomeData.dayStart()) / 86400000.0);
                    scrubDay = day; scrubAt = t - (HomeData.dayStart() + day * 86400000L);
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
                removeCallbacks(centreHold); removeCallbacks(ringHold); removeCallbacks(dayHold);
                ms.homeBusy = false;
                if (mode == 6) { moving = null; moveBegin = -1; }
                musicF = -1; btnIdx = -1;
                if (mode == 2 && scrubL != null) scrubL.at(-1, 0);
                mode = 0; spBar = -1; sdIdx = -1; point = -1; scrubAt = -1; scrubDay = 0; lastQ = -1; offEvents = null; busy(false); invalidate();
                return true;
            }
            case MotionEvent.ACTION_UP: {
                int m = mode;
                mode = 0;
                removeCallbacks(centreHold); removeCallbacks(ringHold); removeCallbacks(dayHold);
                if (m == 6) { busy(false); confirmMove(); return true; }
                if (m == 8) {
                    busy(false); ms.homeBusy = false;
                    if (!moved && btnIdx >= 0) { performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK); MetroFx.cue(ms.l, MetroFx.KEY); Stage.media(ms.l, Stage.KEY_CMD[btnIdx]).run(); keyAt = android.os.SystemClock.uptimeMillis(); keyIdx = btnIdx; }
                    btnIdx = -1; invalidate(); return true;
                }
                if (m == 7) { busy(false); ms.homeBusy = false; Stage.seek(ms.l, musicF); musicF = -1; performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK); invalidate(); return true; }
                if (longDone) { busy(false); if (m == 2) { scrubAt = -1; scrubDay = 0; lastQ = -1; offEvents = null; } invalidate(); return true; }
                float dx = x - x0, dy = y - y0;
                if (m == 1) {
                    busy(false);
                    int pt = point; boolean can = cancelled; point = -1;
                    if (moved && !can && pt >= 0) pick(pt);
                    else if (!moved && ringHit >= 0) readout(ringHit);             // a tap on a ring: its reading
                    else if (!moved) pick(sectorAt(ptr));                          // a tap beside the rings: the tile nearest it
                    invalidate();
                } else if (m == 2) {
                    if (!moved) {                                                   // a tap on the day ring: the event there, else the day's reading
                        HomeData.Item ev = eventAt(angleOf(x0, y0));
                        String ck = cookAt(angleOf(x0, y0));
                        if (ck != null) { performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK); Metro.toast(ms.l, ck); }
                        else if (ev != null && ev.open != null) { performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK); ev.open.run(); }
                        else readout(2);
                    }
                    busy(false); scrubAt = -1; scrubDay = 0; lastQ = -1; offEvents = null; invalidate();   // lifting returns to now
                    if (scrubL != null) scrubL.at(-1, 0);
                } else if (m == 3 && !moved) {
                    pick(tileAt(x0, y0));
                } else if (m == 10) {
                    sdIdx = -1;
                    SideBox.Data sd0 = side;
                    if (!moved && sd0 != null) { performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK); MetroFx.sound(ms.l, MetroFx.TICK); ms.tap(sd0.kind == SideBox.DEPART ? MetroStart.K_DEPART : MetroStart.K_WX, null); }
                    invalidate();
                } else if (m == 9) {
                    spBar = -1;
                    if (!moved) { performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK); MetroFx.sound(ms.l, MetroFx.TICK); ms.tap(MetroStart.K_SPEND, null); }
                    invalidate();
                } else if (m == 4 && moved && prof.scrub && !centreLong && Math.abs(dx) > 48 * dp && Math.abs(dx) > 1.5f * Math.abs(dy)) {   // sideways: the next or previous event
                    int n = upcoming().size();
                    int ni = Math.max(0, Math.min(Math.max(0, n - 1), heroIdx + (dx < 0 ? 1 : -1)));
                    if (ni != heroIdx) { heroIdx = ni; performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK); invalidate(); }
                } else if (m == 4 && moved && prof.scrub && !centreLong && dy > 48 * dp && dy > 1.5f * Math.abs(dx)) {   // down: dismiss the one shown, for today
                    ArrayList<HomeData.Item> up = upcoming();
                    if (!up.isEmpty()) { dismiss(up.get(Math.min(heroIdx, up.size() - 1))); heroIdx = 0; performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK); Metro.toast(ms.l, "Dismissed for today"); invalidate(); }
                } else if (m == 4 && moved && !centreLong && dy < -48 * dp && -dy > 1.5f * Math.abs(dx)) {   // up: what could be done in the time that is free now
                    performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK); MetroFx.sound(ms.l, MetroFx.TICK); Decide.show(ms);
                } else if (m == 4 && !moved && !centreLong) {
                    Runnable op = prof.open;
                    Stage st0 = stage;
                    if (st0 != null && st0.open != null) { performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK); st0.open.run(); if (m == 4) busy(false); ms.homeBusy = false; return true; }
                    if (prof.scrub) { ArrayList<HomeData.Item> up = upcoming(); op = up.isEmpty() ? null : up.get(Math.min(heroIdx, up.size() - 1)).open; }
                    if (op != null) { performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK); op.run(); }
                }
                if (m == 4) busy(false);
                ms.homeBusy = false;
                return true;
            }
            default: return true;
        }
    }

    // ================================================================ TalkBack
    // The dial is one canvas, so TalkBack gets its parts as virtual views: the four view chips, the centre, the three
    // rings, the spend box, and the player's keys while the dial is the player. Each says what it shows and acts on a double tap as a
    // tap would (a chip switches the view, the centre opens what it shows, a ring reads out, a key plays or skips).
    String heard = "";
    static final int A_CHIP = 0, A_CENTRE = 10, A_RING = 20, A_KEY = 30, A_SPEND = 40, A_SIDE = 41;
    int a11yFocus = -1;

    android.graphics.Rect vBounds(int id) {
        float cx = cx(), cy = cy();
        RectF q = null;
        if (id >= A_CHIP && id < A_CHIP + 4) q = new RectF(tx[id], ty[id], tx[id] + tw(), ty[id] + th());
        else if (id == A_CENTRE) q = new RectF(cx - 52 * dp, cy - 52 * dp, cx + 52 * dp, cy + 52 * dp);
        else if (id >= A_RING && id < A_RING + 3) { float rr = (id == A_RING ? 100 : id == A_RING + 1 ? 84 : 68) * dp + 6 * dp; q = new RectF(cx - rr, cy - rr, cx + rr, cy + rr); }
        else if (id >= A_KEY && id < A_KEY + 3 && musicBtn != null) q = musicBtn[id - A_KEY];
        else if (id == A_SPEND && !spBox.isEmpty()) q = spBox;
        else if (id == A_SIDE && !sdBox.isEmpty()) q = sdBox;
        if (q == null) return null;
        return new android.graphics.Rect(Math.round(q.left), Math.round(q.top), Math.round(q.right), Math.round(q.bottom));
    }

    String vText(int id) {
        if (id >= A_CHIP && id < A_CHIP + 4) return HomeViews.NAMES[id].toLowerCase(Locale.ROOT) + " view, " + (lens[id] == null ? "" : lens[id]) + (id == HomeViews.of(ms.l) ? ", showing" : "");
        if (id == A_CENTRE) return heard;
        if (id >= A_RING && id < A_RING + 3) { String[] rd = prof == null ? null : prof.ringRead[id - A_RING]; return rd == null ? "ring" : (rd[0] + " " + rd[1] + " " + rd[2]).toLowerCase(Locale.getDefault()); }
        if (id == A_SPEND) { Object[] sp = spend; return sp == null ? "" : "spent this week " + sp[0] + ", today " + sp[1]; }
        if (id == A_SIDE) { SideBox.Data s0 = side; if (s0 == null) return ""; return s0.kind == SideBox.WEATHER ? "weather, " + Math.round(s0.now) + " degrees, rain chance " + (s0.pop.length > 0 ? Math.round(s0.pop[0]) : 0) + " percent" : "next departure " + (s0.line.length > 0 ? s0.line[0] + " " + s0.dest[0] + " at " + Day.hm(s0.at[0]) : ""); }
        if (id >= A_KEY && id < A_KEY + 3) return id == A_KEY ? "previous track" : id == A_KEY + 2 ? "next track" : Link.mState == 3 ? "pause" : "play";
        return "";
    }

    int[] vIds() {
        java.util.ArrayList<Integer> L = new java.util.ArrayList<Integer>();
        for (int i = 0; i < 4; i++) L.add(A_CHIP + i);
        L.add(A_CENTRE);
        for (int i = 0; i < 3; i++) L.add(A_RING + i);
        if (spend != null && !spBox.isEmpty()) L.add(A_SPEND);
        if (side != null && !sdBox.isEmpty()) L.add(A_SIDE);
        if (musicBtn != null) for (int i = 0; i < 3; i++) L.add(A_KEY + i);
        int[] o = new int[L.size()]; for (int i = 0; i < o.length; i++) o[i] = L.get(i); return o;
    }

    boolean vClick(int id) {
        if (id >= A_CHIP && id < A_CHIP + 4) { pick(id - A_CHIP); return true; }
        if (id >= A_RING && id < A_RING + 3) { readout(id - A_RING); return true; }
        if (id >= A_KEY && id < A_KEY + 3) { Stage.media(ms.l, Stage.KEY_CMD[id - A_KEY]).run(); return true; }
        if (id == A_SPEND) { ms.tap(MetroStart.K_SPEND, null); return true; }
        if (id == A_SIDE) { SideBox.Data s0 = side; if (s0 != null) { ms.tap(s0.kind == SideBox.DEPART ? MetroStart.K_DEPART : MetroStart.K_WX, null); return true; } }
        if (id == A_CENTRE) {
            Stage st0 = stage;
            if (st0 != null && st0.open != null) { st0.open.run(); return true; }
            Runnable op = prof == null ? null : prof.open;
            if (prof != null && prof.scrub) { ArrayList<HomeData.Item> up = upcoming(); op = up.isEmpty() ? null : up.get(Math.min(heroIdx, up.size() - 1)).open; }
            if (op != null) { op.run(); return true; }
        }
        return false;
    }

    /** the part under a point, for explore by touch (keys first: they sit on the ring) */
    int vAt(float x, float y) {
        int[] ids = vIds();
        for (int k = ids.length - 1; k >= 0; k--) {
            int id = ids[k];
            if (id >= A_RING && id < A_RING + 3) continue;
            android.graphics.Rect b = vBounds(id);
            if (b != null && b.contains(Math.round(x), Math.round(y))) return id;
        }
        float rad = (float) Math.hypot(x - cx(), y - cy());
        if (rad >= 92 * dp && rad <= 108 * dp) return A_RING;
        if (rad >= 76 * dp && rad < 92 * dp) return A_RING + 1;
        if (rad >= 60 * dp && rad < 76 * dp) return A_RING + 2;
        return -1;
    }

    void vEvent(int id, int type) {
        if (getParent() == null) return;
        android.view.accessibility.AccessibilityEvent e = android.view.accessibility.AccessibilityEvent.obtain(type);
        e.setPackageName(getContext().getPackageName()); e.setClassName("android.widget.Button");
        e.setSource(this, id); e.setContentDescription(vText(id)); e.setEnabled(true);
        getParent().requestSendAccessibilityEvent(this, e);
    }

    int hoverId = -1;

    @Override public boolean dispatchHoverEvent(MotionEvent e) {
        android.view.accessibility.AccessibilityManager am = (android.view.accessibility.AccessibilityManager) getContext().getSystemService(android.content.Context.ACCESSIBILITY_SERVICE);
        if (am == null || !am.isTouchExplorationEnabled()) return super.dispatchHoverEvent(e);
        int id = e.getActionMasked() == MotionEvent.ACTION_HOVER_EXIT ? -1 : vAt(e.getX(), e.getY());
        if (id != hoverId) {
            if (id >= 0) vEvent(id, android.view.accessibility.AccessibilityEvent.TYPE_VIEW_HOVER_ENTER);
            if (hoverId >= 0) vEvent(hoverId, android.view.accessibility.AccessibilityEvent.TYPE_VIEW_HOVER_EXIT);
            hoverId = id;
        }
        return id >= 0 || super.dispatchHoverEvent(e);
    }

    @Override public android.view.accessibility.AccessibilityNodeProvider getAccessibilityNodeProvider() {
        return new android.view.accessibility.AccessibilityNodeProvider() {
            @Override public android.view.accessibility.AccessibilityNodeInfo createAccessibilityNodeInfo(int id) {
                android.view.accessibility.AccessibilityNodeInfo n;
                if (id == android.view.accessibility.AccessibilityNodeProvider.HOST_VIEW_ID) {
                    n = android.view.accessibility.AccessibilityNodeInfo.obtain(HomeDial.this);
                    onInitializeAccessibilityNodeInfo(n);
                    for (int v : vIds()) n.addChild(HomeDial.this, v);
                    n.setContentDescription("dial");
                    return n;
                }
                android.graphics.Rect b = vBounds(id);
                if (b == null) return null;
                n = android.view.accessibility.AccessibilityNodeInfo.obtain(HomeDial.this, id);
                n.setParent(HomeDial.this);
                n.setPackageName(getContext().getPackageName());
                n.setClassName("android.widget.Button");
                n.setContentDescription(vText(id));
                n.setBoundsInParent(b);
                int[] loc = new int[2]; getLocationOnScreen(loc);
                n.setBoundsInScreen(new android.graphics.Rect(b.left + loc[0], b.top + loc[1], b.right + loc[0], b.bottom + loc[1]));
                n.setEnabled(true); n.setVisibleToUser(true); n.setClickable(true); n.setFocusable(true);
                n.addAction(android.view.accessibility.AccessibilityNodeInfo.ACTION_CLICK);
                n.addAction(a11yFocus == id ? android.view.accessibility.AccessibilityNodeInfo.ACTION_CLEAR_ACCESSIBILITY_FOCUS : android.view.accessibility.AccessibilityNodeInfo.ACTION_ACCESSIBILITY_FOCUS);
                n.setAccessibilityFocused(a11yFocus == id);
                return n;
            }

            @Override public boolean performAction(int id, int action, android.os.Bundle args) {
                if (id == android.view.accessibility.AccessibilityNodeProvider.HOST_VIEW_ID) return performAccessibilityAction(action, args);
                switch (action) {
                    case android.view.accessibility.AccessibilityNodeInfo.ACTION_CLICK: {
                        boolean ok = vClick(id);
                        if (ok) vEvent(id, android.view.accessibility.AccessibilityEvent.TYPE_VIEW_CLICKED);
                        invalidate(); return ok;
                    }
                    case android.view.accessibility.AccessibilityNodeInfo.ACTION_ACCESSIBILITY_FOCUS:
                        if (a11yFocus == id) return false;
                        a11yFocus = id; invalidate(); vEvent(id, android.view.accessibility.AccessibilityEvent.TYPE_VIEW_ACCESSIBILITY_FOCUSED); return true;
                    case android.view.accessibility.AccessibilityNodeInfo.ACTION_CLEAR_ACCESSIBILITY_FOCUS:
                        if (a11yFocus != id) return false;
                        a11yFocus = -1; invalidate(); vEvent(id, android.view.accessibility.AccessibilityEvent.TYPE_VIEW_ACCESSIBILITY_FOCUS_CLEARED); return true;
                    default: return false;
                }
            }
        };
    }

}
