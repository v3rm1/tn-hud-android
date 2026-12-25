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
 *
 * The hand at now carries the leave marker (a small triangle): dragged round, it asks "what if I leave then" (Depart). A
 * whole turn is six hours; the way there is a broken arc from the marker, the events ahead lie on the same ring, and the
 * rows under the dial say what follows. Let go and it springs back.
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
    long ringFrom() { return zoom ? zoomFrom : HomeData.dayAt(scrubDay); }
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
        return new java.text.SimpleDateFormat("EEE d MMM", Locale.UK).format(new java.util.Date(HomeData.dayAt(scrubDay))).toUpperCase(Locale.ROOT);
    }
    int lastTick = -1;
    boolean moved, cancelled;
    String sig = "";
    final float[] tx = new float[5], ty = new float[5];
    String[] lens = new String[4];                               // the chips' live numbers (one home)
    LeftBox.Data left;                                           // the view-aware box left of the rings (LeftBox), or null
    SideBox.Data side;                                           // the box right of the rings: departures/weather/focus/ops (SideBox), or null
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
    interface Scrub {
        void at(long dayMs, int day);                            // the time scrubbed to (ms of the day, the day from today), or -1 on lifting
        void leave(Depart.In in, long at);                       // the leave marker at a time (in: null while it is read), or -1 when it is let go
        void lend(String cmd, ArrayList<HomeData.Row> rows);     // rows in place of the usual ones (null: the usual again)
    }
    Scrub scrubL;
    // the rings' own functions
    int readIdx = -1; long readUntil;                            // a ring tapped: its reading in the centre until then
    int ringHit = -1, touchRing = -1; long touchUntil; boolean longDone;   // the ring under the finger; expanded ring after touch/scrub
    HomeData.Item moving; long moveBegin = -1, moveEnd = -1, grabOff;   // an event held on the day ring, dragged to moveBegin..moveEnd
    int moveEdge;                                                // what the drag changes: 0 the whole event, -1 its start, 1 its end
    boolean zoom; long zoomFrom;                                 // the day ring shows the next six hours (two fingers spread)
    static final long ZOOM = 6 * 3600000L;
    float spread0; boolean pinching;
    ArrayList<HomeData.Item> tomorrow = new ArrayList<HomeData.Item>(); long tomorrowRead;
    long[] emptyBandC;                                           // the earliest and latest likely run-out
    long emptyAtC = -1, plugByC = -1; float usualStepsC = -1;    // the cell ring's marks; the steps ring's usual-by-now (of 10,000)
    int heroIdx;                                                  // which of the next three events the centre shows (sideways swipes)
    boolean saverC; long saverAt;
    boolean layers = true, pulseOn = true;                        // Settings: the day ring's extra layers and marks; the idle pulse
    long[] sunC, focusC; int[] sleepC;                           // the day ring's extras
    final ArrayList<Long> leaveC = new ArrayList<Long>(); long leaveRead;
    final java.util.HashSet<Long> conflictIds = new java.util.HashSet<Long>();
    final DialA11y a11y = new DialA11y(this);
    long worldScrubT = -1; DialSky.Snap worldSnap;
    long schedAt = -1, schedUntil; final RectF schedPill = new RectF();
    final Runnable ringHold = new Runnable() { public void run() {
        if (mode != 1 || moved || ringHit < 0 || prof.ringOpen[ringHit] == null) return;
        longDone = true; busy(false); point = -1; invalidate();
        performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
        prof.ringOpen[ringHit].run();
    } };
    final DialPlans plans = new DialPlans(this);                 // the leave marker, work back, day B

    boolean nearHand(float a) {
        float h = degAt(System.currentTimeMillis()), df = Math.abs(a - h) % 360;
        return h >= 0 && !zoom && scrubDay == 0 && prof.scrub && Math.min(df, 360 - df) <= 12;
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
    final Motion.Ease[] ringE = {new Motion.Ease(600), new Motion.Ease(600), new Motion.Ease(600)};   // the rings ease to new values
    final Motion.Changes chg = new Motion.Changes();             // a tile's value that changed decodes and flashes
    boolean centreLong;
    final Runnable sideHold = new Runnable() { public void run() {
        if (mode != 10 || moved) return;
        longDone = true; performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
        if (side != null && side.kind == SideBox.FOCUS) FocusTimer.presets(ms);
    } };
    final Runnable centreHold = new Runnable() { public void run() {
        if (mode != 4 || moved) return;
        centreLong = true; performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
        try { ms.l.startActivity(AskAct.open(ms.l, "listen", null)); } catch (Throwable ignored) { }
    } };

    HomeDial(MetroStart ms) {
        super(ms.l);
        this.ms = ms;
        last = new java.lang.ref.WeakReference<HomeDial>(this);
        dp = ms.dp; sd = ms.sd; clean = HomeClean.on(ms.l);
        tp.setTypeface(MetroShade.mono(ms.l));
        setClickable(true);
        refresh(true);
    }

    float cx() { return getWidth() / 2f; }
    float cy() { return 128 * dp; }
    float tw() { return 88 * dp; }
    float th() { return Math.max(40, 22 + 19 * 0.73f * sd / dp) * dp; }   // 40 dp, taller at large font sizes: the key and the value stack
    float dialH() { return clean ? lineH() + (256 * dp - lineH()) * tall.v : 256 * dp; }

    // ---- the clean home (HomeClean): one ring, no boxes, a line when nothing is near
    static final float BIG = 1.35f;                               // the one ring is the day ring, drawn this much larger
    static final long OPEN_MS = 45000, RINGS_MS = 6000;
    final boolean clean;
    final Spring tall = new Spring(1, 190, 21), grown = new Spring(BIG, 240, 20);   // 0 a line, 1 the whole dial; the drawing's scale
    long openUntil, ringsUntil; private boolean sizedOnce; private float touchS = 1;
    interface Sized { void by(int px); }                          // the dial grew by so many pixels
    Sized sized;

    float lineH() { return Math.max(52 * dp, 46 * sd); }

    /** the one ring, not the three: they come for a while on a tap, and with a player or a timer in the dial */
    boolean one() { return clean && prof.scrub && stage == null && android.os.SystemClock.uptimeMillis() >= Math.max(ringsUntil, DialPlayer.guideUntil); }

    /** the whole dial is wanted: something is near, or being done with it */
    boolean whole() {
        if (!clean || !prof.scrub || stage != null || mode != 0 || zoom || scrubAt >= 0 || moving != null || Fork.on() || plans.leaveAt >= 0 || plans.beadEv != null || android.os.SystemClock.uptimeMillis() < Math.max(Math.max(openUntil, ringsUntil), Math.max(schedUntil, DialPlayer.guideUntil))) return true;
        int n = 0; for (HomeData.Item e : events) if (!e.allDay) n++;
        long[] at = new long[n], end = new long[n], lv = new long[leaveC.size()]; n = 0;
        for (HomeData.Item e : events) if (!e.allDay) { at[n] = e.at; end[n++] = Math.max(e.end, e.at + 60000L); }
        for (int i = 0; i < lv.length; i++) lv[i] = leaveC.get(i);
        return HomeClean.near(System.currentTimeMillis(), at, end, lv);
    }

    private final Runnable size = new Runnable() { public void run() { size(); } };

    /** towards the size wanted, a step a frame; the windows under the dial take or give the difference (Sized) */
    void size() {
        if (!clean) return;
        removeCallbacks(size);
        float to = whole() ? 1 : 0; int was = Math.round(dialH());
        if (!sizedOnce || !Motion.on(ms.l) || !isShown()) tall.set(to); else tall.to(to, Motion.now());
        sizedOnce = true; int by = Math.round(dialH()) - was;
        if (by != 0) { requestLayout(); if (sized != null) sized.by(by); }
        if (!tall.still(to)) { invalidate(); postOnAnimation(size); }
        else { tall.set(to); if (to == 1 && isAttachedToWindow()) postDelayed(size, 5000); }              // still wanted?
    }

    void openUp(boolean rings) {
        long up = android.os.SystemClock.uptimeMillis(); if (rings) ringsUntil = up + RINGS_MS;
        openUntil = up + OPEN_MS; performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK); MetroFx.cue(ms.l, MetroFx.UNFOLD);
        size(); invalidate(); if (rings) postInvalidateDelayed(RINGS_MS + 30);
    }

    /** the closed dial: the time, and what comes next */
    private void drawLine(Canvas c, float al) {
        long now = System.currentTimeMillis(); HomeData.Item nx = null; for (HomeData.Item e : events) if (!e.allDay && e.at > now) { nx = e; break; }
        String t = Day.hm(now), s = nx == null ? "nothing more today" : "next " + Day.hm(nx.at) + " " + nx.title; int a = Math.round(255 * al); float w = getWidth(), base = lineH() / 2 + 34 * sd * 0.365f;
        heard = t + ". " + s;
        tp.setTextAlign(Paint.Align.LEFT); tp.setTypeface(MetroShade.light); tp.setTextSize(34 * sd); tp.setColor(HomeTimeline.withA(Metro.TEXT, a)); c.drawText(t, 0, base, tp); float tw = tp.measureText(t);
        tp.setTypeface(MetroShade.mono(ms.l)); tp.setTextAlign(Paint.Align.RIGHT); tp.setTextSize(12 * sd); tp.setColor(HomeTimeline.withA(Metro.DIM, a)); c.drawText(Metro.shrink(tp, s, w - tw - 20 * dp), w, base, tp);
        postInvalidateDelayed(60000L - now % 60000L + 50);
    }

    /** the one ring: the hours left thin, their events on it, a dot at now */
    private void drawOne(Canvas c, long now, float sweep) {
        ring(c, 68 * dp, Metro.RULE, 0, 0, 2 * dp);
        long night = HomeData.dayStart() + 22 * 3600000L; boolean scrubbed = scrubAt >= 0 || zoom;
        if (!scrubbed) arcT(c, 68, 2, Metro.LINE, now, night, sweep);
        for (HomeData.Item e : scrubbed ? ringEvents() : events) {
            long lag = scrubbed ? 0 : plans.lag(e), end = Math.max(e.end, e.at + 16 * 60000L * ringSpan() / 86400000L);
            if (e.allDay || !scrubbed && end + lag <= now) continue;
            int col = conflictIds.contains(e.id) ? HomeData.RED : e.col != 0 ? e.col : HomeData.ORANGE;
            if (e == moving || !filter.isEmpty() && !(e.title + " " + e.sub).toLowerCase(Locale.getDefault()).contains(filter)) col = HomeTimeline.withA(col, 0x50);
            arcT(c, 68, 5, col, scrubbed ? e.at : Math.max(now, e.at + lag), end + lag, sweep);
        }
        if (scrubAt >= 0) tickT(c, HomeData.dayAt(scrubDay) + scrubAt, 60, 76, Metro.TEXT, 2, 360);
        else if (moving == null) { float a = degAt(zoom ? zoomFrom : now); p.setStyle(Paint.Style.FILL); p.setColor(Metro.ACCENT); if (a >= 0 && a <= sweep) c.drawCircle(px(a, 68 * dp), py(a, 68 * dp), 4.5f * dp, p); }
        if (zoom) { tp.setTypeface(MetroShade.mono(ms.l)); tp.setTextAlign(Paint.Align.CENTER); tp.setTextSize(10 * sd); tp.setColor(Metro.DIM); for (long h = (zoomFrom / 3600000L + 1) * 3600000L; h < zoomFrom + ZOOM; h += 3600000L) { tickT(c, h, 72, 77, Metro.DIM, 1, 360); c.drawText(Day.hm(h).substring(0, 2), px(degAt(h), 57 * dp), py(degAt(h), 57 * dp) + 3 * dp, tp); } }
    }
    int n() { return 4; }

    /** the view chips' positions: the four views in the corners, NOW and WORLD above, FOCUS and OPS below */
    void place() {
        float w = getWidth(), tw = tw();
        if (clean) { for (int i = 0; i < 4; i++) tx[i] = ty[i] = -9999 * dp; return; }      // the views are words in the header
        tx[0] = 0; ty[0] = 4 * dp; tx[1] = w - tw; ty[1] = 4 * dp;
        tx[2] = 0; ty[2] = dialH() - th() - 4 * dp; tx[3] = w - tw; ty[3] = ty[2];
    }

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
        for (int i = 0; i < 3; i++) b.append(Math.round(pr.ring[i] * 100));
        for (HomeData.Item e : E) b.append(e.at / 60000).append(e.title).append(';');
        String[] lv = HomeOne.lensVals(ms.l, ms, d);
        sel = view; for (String x : lv) b.append(x).append('|');
        LeftBox.Data lbN = null;
        try { lbN = LeftBox.read(ms.l, d, System.currentTimeMillis(), view); } catch (Throwable t) { lbN = null; }
        if (lbN != null) b.append(lbN.sig());
        SideBox.Data sdN = null;
        try { sdN = SideBox.read(ms.l, d, System.currentTimeMillis(), view); } catch (Throwable t) { sdN = null; }
        if (sdN != null) b.append(sdN.sig());
        b.append(System.currentTimeMillis() / 60000).append(sel);
        String s = b.toString();
        if (clean) { try { stage = Stage.now(ms.l, d); } catch (Throwable t) { stage = null; } }   // (closed, the drawing doesn't ask)
        if (!force && s.equals(sig)) { size(); return; }
        sig = s; prof = pr; events = E; lens = lv; left = lbN; side = sdN;
        if (Fork.on() || plans.lent()) plans.forkRows();
        layers = Prefs.of(ms.l).getBoolean("dlLayers", true); pulseOn = Prefs.of(ms.l).getBoolean("dlPulse", true);
        if (view != shownView) { zoom = false; heroIdx = 0; }
        {                                                              // the cell ring's marks: run-out, plug in by
            long now = System.currentTimeMillis(), e = d == null || d.charging ? -1 : HomeOne.emptyIn(ms.l, d);
            emptyAtC = e > 0 ? now + e : -1;
            double[] bd = e > 0 ? Sure.band(d.battery, e / 3600000.0, Smart.parse(Prefs.str(ms.l, "smBat", ""))) : null;
            emptyBandC = bd == null ? null : new long[]{now + Math.round(bd[0] * 3600000), now + Math.round(bd[1] * 3600000)};
            long bed = TimelineFill.bedtime(ms.l, HomeData.dayStart());
            plugByC = emptyAtC > 0 && emptyAtC < bed ? emptyAtC - 30 * 60000L : -1;
            usualStepsC = HomeViews.usualSteps(ms.l, d);
        }
        if (pr.scrub) {                                                // the day ring's extras
            long now = System.currentTimeMillis();
            zoomFrom = now / 900000L * 900000L;
            if (now - tomorrowRead > 300000L) { tomorrowRead = now; try { tomorrow = HomeData.eventsOn(ms.l, HomeData.dayAt(1)); } catch (Throwable t) { tomorrow = new ArrayList<HomeData.Item>(); } }
            try { sunC = Ops.sun(d); } catch (Throwable t) { sunC = null; }
            try { sleepC = Learn.sleep(ms.l, now); } catch (Throwable t) { sleepC = null; }
            try { focusC = Life.nextFocus(ms.l); } catch (Throwable t) { focusC = null; }
            if (now - leaveRead > 120000L) {
                leaveRead = now; leaveC.clear(); conflictIds.clear();
                try {
                    for (HomeData.Item it : HomeData.day(ms.l, ms, d)) {
                        if (it.kind == HomeData.LEAVE) leaveC.add(it.at);
                        if (it.kind == HomeData.EVENT && it.due && it.col == HomeData.RED && it.id != 0) conflictIds.add(it.id);
                    }
                } catch (Throwable ignored) { }
            }
        }
        boolean ch = false;
        for (int i = 0; i < n(); i++) ch |= chg.see("t" + i, lv[i]);
        chg.done();
        if (ch) Motion.chirp(ms.l);
        if (view != shownView) { if (shownView >= 0 && Motion.on(ms.l)) { wipeAt = Motion.now(); MetroFx.cue(ms.l, MetroFx.WIPE); } shownView = view; scrubAt = -1; }
        size(); requestLayout(); invalidate();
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

    /** a thin ring outside the dial that drains toward the next event (the last hour); amber in the last 10 minutes. In NOW, a tick on the steps ring where yesterday was by this hour */
    void ambient(Canvas c, int curV, long now) {
        if (!Prefs.of(ms.l).getBoolean("dlAmbient", true)) return;
        try {
            long at = Smart.nextAt(HomeData.events(ms.l), now, 60);
            float cd = at == 0 ? -1 : Smart.countdown(now, at, 60);
            float cx = cx(), cy = cy();
            if (cd >= 0) {
                boolean soon = at - now <= 10 * 60000L;
                int col = soon ? HomeData.ORANGE : Metro.ACCENT;
                float rad = 112 * dp;
                r.set(cx - rad, cy - rad, cx + rad, cy + rad);
                p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(Math.max(1f, dp * 1.2f)); p.setStrokeCap(Paint.Cap.ROUND);
                p.setColor(HomeTimeline.withA(Metro.RULE, 0x80)); c.drawArc(r, 0, 360, false, p);
                p.setColor(col); c.drawArc(r, -90, 360 * cd, false, p);
                float a = (float) Math.toRadians(360 * cd - 90);
                p.setStyle(Paint.Style.FILL); c.drawCircle(cx + rad * (float) Math.cos(a), cy + rad * (float) Math.sin(a), 2.4f * dp, p);
                p.setStrokeCap(Paint.Cap.BUTT);
                postInvalidateDelayed(soon ? 5000 : 15000);
            }
            for (Object[] g : Smart.ghostRings(curV)) {                         // the same figure yesterday by this hour: a tick across the ring
                long gv = Smart.ghost(ms.l, (String) g[1]);
                if (gv < 0) continue;
                float rad = (Integer) g[0] == 1 ? 84 * dp : 68 * dp;
                float ang = 360 * Math.max(0, Math.min(1, gv / (Float) g[2]));
                p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(Math.max(1.5f, dp * 1.5f)); p.setColor(HomeTimeline.withA(Metro.TEXT, 0xA0));
                c.drawLine(px(ang, rad - 6 * dp), py(ang, rad - 6 * dp), px(ang, rad + 6 * dp), py(ang, rad + 6 * dp), p);
            }
        } catch (Throwable e) { Incidents.fail(ms.l, "dial ambient", e); }
    }

    void cut(RectF q, float k) { Metro.cutRect(path, q, k); }

    @Override protected void onDraw(Canvas c) {
        place();
        if (clean) {                                                            // opening or closing: the line gives way to the dial
            float v = Math.max(0, Math.min(1, tall.v)), dial = Math.max(0, Math.min(1, v * 1.8f - 0.8f));
            if (v < 0.5f) drawLine(c, 1 - 2 * v);
            if (dial <= 0) return;
            float to = one() ? BIG : 1; if (Motion.on(ms.l)) grown.to(to, Motion.now()); else grown.set(to);
            if (!grown.still(to)) postInvalidateOnAnimation();
            int sc = dial < 1 ? c.saveLayerAlpha(0, 0, getWidth(), getHeight(), Math.round(255 * dial)) : c.save();
            c.translate(0, dialH() / 2 - cy()); float s = grown.v * (0.6f + 0.4f * Math.min(1.05f, tall.v)); c.scale(s, s, cx(), cy());
            drawDial(c); c.restoreToCount(sc); return;
        }
        drawDial(c);
    }

    private void drawDial(Canvas c) {
        boolean one = one();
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
        if (upS < touchUntil) postInvalidateOnAnimation();
        float sw0 = DialRings.strokeWidth(dp, 0, touchRing, touchUntil, upS);
        float sw1 = DialRings.strokeWidth(dp, 1, touchRing, touchUntil, upS);
        float sw2 = DialRings.strokeWidth(dp, 2, touchRing, touchUntil, upS);
        if (upS - stageAt > 500) { stageAt = upS; try { stage = Stage.now(ms.l, HudBus.data); } catch (Throwable t) { stage = null; } }
        Stage st = stage;
        if (st != null) postInvalidateDelayed(st.kind == Stage.TIMER || st.kind == Stage.MUSIC || st.kind == Stage.MOVING ? 1000 : 5000);
        int curV = HomeViews.of(ms.l);
        long nowDraw = System.currentTimeMillis();
        float boot0 = Math.min(360 * wq, 360 * Motion.boot(0, 650));
        if (!one) {
        // Outer ring (100 dp)
        if (st != null && (st.ring >= 0 || mode == 7)) {
            ring(c, 100 * dp, Metro.RULE, st.col, 360 * (mode == 7 && musicF >= 0 ? musicF : st.ring) * Motion.boot(0, 650), sw0);
        } else {
            r.set(cx - 100 * dp, cy - 100 * dp, cx + 100 * dp, cy + 100 * dp);
            if (curV == HomeViews.NOW) DialRings.drawMonthHorizon(c, p, r, cx, cy, 100 * dp, sw0, ms.l, nowDraw, boot0);
            else if (curV == HomeViews.WORLD) DialRings.drawCompass(c, p, r, cx, cy, 100 * dp, sw0, ms.l, HudBus.data, nowDraw);
            else if (curV == HomeViews.FOCUS) DialRings.drawWeeklyCadence(c, p, r, sw0, ms.l, nowDraw);
            else DialRings.drawBatteryBedtime(c, p, r, sw0, ms.l, HudBus.data, nowDraw, boot0);
        }
        // Middle ring (84 dp)
        if (curV == HomeViews.WORLD) {
            r.set(cx - 84 * dp, cy - 84 * dp, cx + 84 * dp, cy + 84 * dp);
            DialRings.drawRainRadar(c, p, r, sw1, HudBus.data, nowDraw);
        } else {
            ring(c, 84 * dp, Metro.RULE, f.ringCol[1], Math.min(360 * wq, 360 * ringE[1].get(f.ring[1]) * Motion.boot(80, 650)), sw1);
        }
        // Inner ring (68 dp)
        if (curV == HomeViews.WORLD) {
            r.set(cx - 68 * dp, cy - 68 * dp, cx + 68 * dp, cy + 68 * dp);
            if (!DialRings.drawTransit30(c, p, r, cx, cy, 68 * dp, sw2, nowDraw)) {
                ring(c, 68 * dp, Metro.RULE, f.ringCol[2], Math.min(360 * wq, 360 * ringE[2].get(f.ring[2]) * Motion.boot(160, 650)), sw2);
            }
        } else {
            ring(c, 68 * dp, Metro.RULE, f.ringCol[2], zoom ? 0 : Math.min(360 * wq, 360 * ringE[2].get(f.ring[2]) * Motion.boot(160, 650)), sw2);
        }
        ambient(c, curV, nowDraw);
        }
        if (wq < 1 && !one) {                                                              // the wipe's head: a bright arc running round, the new values filling in behind it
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
        if (st != null && st.kind == Stage.MUSIC) DialPlayer.drawPlayer(this, c, cx, cy, st);   // the dial is the player
        float sweep = Motion.boot(160, 650) * 360f;
        long nowT = System.currentTimeMillis();
        boolean cellRing = f.ringRead[0] != null && "CELL".equals(f.ringRead[0][0]);
        boolean stepRing0 = f.ringRead[0] != null && "STEPS".equals(f.ringRead[0][0]);
        boolean stepRing1 = f.ringRead[1] != null && "STEPS".equals(f.ringRead[1][0]);
        if (st != null && st.ring >= 0) { cellRing = false; stepRing0 = false; }
        if (st != null && st.kind == Stage.MUSIC) stepRing1 = false;
        if (one) cellRing = stepRing0 = stepRing1 = false;
        if (cellRing && emptyAtC > 0 && layers) {                                          // the cell ring: when it runs out, when to plug in by
            if (emptyBandC != null) {                                                      // as wide as the run-out is unsure, fading to its ends
                for (int k = 0; k < 4; k++) arcT(c, 100, 8, HomeTimeline.withA(HomeData.RED, 0x20), emptyAtC - Math.round((emptyAtC - emptyBandC[0]) * (1 - k / 4.0)), emptyAtC + Math.round((emptyBandC[1] - emptyAtC) * (1 - k / 4.0)), sweep);
            }
            tickT(c, emptyAtC, 94, 98, HomeData.RED, 2.5f, sweep); tickT(c, emptyAtC, 102, 106, HomeData.RED, 2.5f, sweep);   // broken: a forecast
            if (plugByC > nowT) tickT(c, plugByC, 94, 106, HomeData.ORANGE, 2.5f, sweep);
        }
        if ((stepRing0 || stepRing1) && usualStepsC > 0 && layers) {                        // the steps ring: where you usually are by now
            float a = Math.min(1f, usualStepsC / 10000f) * 360f;
            float rIn = stepRing0 ? 94 * dp : 78 * dp, rOut = stepRing0 ? 106 * dp : 90 * dp;
            p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(Math.max(1.5f, 2 * dp)); p.setColor(Metro.TEXT);
            c.drawLine(px(a, rIn), py(a, rIn), px(a, rOut), py(a, rOut), p);
        }
        long legLeft = legendUntil - android.os.SystemClock.uptimeMillis();
        if (legLeft > 0 && !one) {                                                                 // 2.5s 3-letter ring labels on view switch
            int la = Math.round(255 * Math.min(1f, legLeft / 500f));
            tp.setTypeface(MetroShade.mono(ms.l)); tp.setTextSize(10 * sd); tp.setTextAlign(Paint.Align.CENTER);
            float[] rr = {100 * dp, 84 * dp, 68 * dp};
            for (int ri = 0; ri < 3; ri++) {
                if (f.ringTag[ri] == null || f.ringTag[ri].isEmpty()) continue;
                tp.setColor(HomeTimeline.withA(f.ringCol[ri], la));
                c.drawText(f.ringTag[ri], cx, cy - rr[ri] + 2.5f * dp, tp);
            }
            postInvalidateOnAnimation();
        }
        if (one) drawOne(c, nowT, sweep);
        if (!one && f.scrub && !zoom && scrubDay == 0 && layers) for (HomeData.Item e : tomorrow) {   // tomorrow morning, faint, outside the rings
            if (e.allDay || e.at >= HomeData.dayAt(1) + 12 * 3600000L) continue;
            float a0 = (e.at - HomeData.dayAt(1)) / 240000f;
            if (a0 > sweep) continue;
            arc(c, cx, cy, 111, 2, HomeTimeline.withA(HomeData.ORANGE, 0x66), a0, Math.max(3f, (e.end - e.at) / 240000f));
        }
        if (!one && f.scrub && (scrubDay == 0 || zoom) && layers && !plans.crowded()) dayExtras(c, cx, cy, sweep);
        if (HomeViews.of(ms.l) == HomeViews.WORLD && layers) sky(c, cx, cy, sweep);
        float bw = Budget.worst;                                                    // the fullest screen-time budget, inside the day ring
        if (!one && bw >= 0.25f && f.scrub && !zoom && scrubDay == 0) {
            r.set(cx - 61 * dp, cy - 61 * dp, cx + 61 * dp, cy + 61 * dp);
            p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(2 * dp);
            p.setColor(bw >= 1 ? HomeData.RED : bw >= 0.8f ? HomeData.ORANGE : HomeTimeline.withA(Metro.SUB, 0x80));
            c.drawArc(r, -90, Math.min(1f, bw) * sweep, false, p);
        }
        if (f.scrub && !one) {
            r.set(cx - 68 * dp, cy - 68 * dp, cx + 68 * dp, cy + 68 * dp);
            SolarTrack.draw(c, p, r, 2 * dp, sweep);
            ArrayList<HomeData.Item> shownEv = scrubAt >= 0 || zoom ? ringEvents() : events;
            for (HomeData.Item e : shownEv) {                                      // the events on the day ring (the scrubbed day's), their length
                if (e.allDay) continue;
                boolean clash = conflictIds.contains(e.id);
                int col = clash ? HomeData.RED : (e.col != 0 ? e.col : HomeData.ORANGE);
                if (!filter.isEmpty() && !(e.title + " " + e.sub).toLowerCase(Locale.getDefault()).contains(filter)) col = HomeTimeline.withA(col, 0x40);   // the dock's filter
                if (e == moving) col = HomeTimeline.withA(col, 0x55);
                long lag = scrubAt >= 0 || zoom ? 0 : plans.lag(e);                     // in day B it runs to its new place
                arcT(c, 68, clash ? 7 : 5, col, e.at + lag, lag + Math.max(e.end, e.at + 16 * 60000L * ringSpan() / 86400000L), sweep);
                if (clash) tickT(c, e.at, 60, 77, HomeData.RED, 2.5f, sweep);
            }
            if (scrubAt >= 0) tickT(c, HomeData.dayAt(scrubDay) + scrubAt, 60, 76, Metro.TEXT, 2, 360);   // the scrubbed time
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
                tp.setTextAlign(Paint.Align.CENTER); tp.setTypeface(MetroShade.mono(ms.l)); tp.setTextSize(10 * sd); tp.setColor(Metro.DIM);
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
        plans.draw(c, cx, cy, sweep);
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
        if (worldSnap != null) {                                                   // WORLD 24h sky scrub: live SkyTint halo + tick on inner ring
            float wa = ((worldSnap.at - System.currentTimeMillis()) / 86400000f) * 360f;
            if (wa < 0) wa += 360f;
            p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(3 * dp); p.setColor(HomeTimeline.withA(worldSnap.tint, 0xCC));
            c.drawCircle(cx, cy, 108 * dp, p);
            p.setStrokeWidth(2.5f * dp); p.setColor(worldSnap.tint);
            c.drawLine(px(wa, 58 * dp), py(wa, 58 * dp), px(wa, 78 * dp), py(wa, 78 * dp), p);
        }
        // the hero in the centre
        tp.setTextAlign(Paint.Align.CENTER);
        String label = f.label, big = f.big, sub = f.sub; boolean plainSub = false;
        if (plans.leaveAt >= 0) {
            long in = (plans.leaveAt - System.currentTimeMillis() + 30000L) / 60000L;
            label = in <= 0 ? "LEAVE NOW" : "LEAVE IN " + Depart.span(in); big = Day.hm(plans.leaveAt);
            sub = plans.dep == null ? "\u2026" : plans.caught >= 0 ? plans.stopName() : "THERE " + Day.hm(Depart.at(plans.dep, plans.leaveAt, System.currentTimeMillis()).arrive);
        } else if (plans.beadEv != null) {
            Backward.Step b = plans.first();
            label = plans.steps == null ? "WORKING BACK" : plans.steps.isEmpty() ? "NOTHING BEFORE" : b == null ? "PULL" : b.wrong != null ? b.name + " DOESN'T FIT" : b.name + " BY";
            big = Day.hm(b == null ? plans.beadEv.at : b.at); sub = "FOR " + plans.beadEv.title.toUpperCase(Locale.getDefault());
        } else if (worldSnap != null) {
            label = worldSnap.phase; big = Day.hm(worldSnap.at); sub = worldSnap.detail();
        } else if (f.scrub && scrubAt >= 0) {
            HomeData.Item hero = null;
            long base = HomeData.dayAt(scrubDay);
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
            HomeData.Item mg = MeetingGuard.imminent(events, now0);
            HomeData.Item first = up.isEmpty() ? null : up.get(0);
            if (mg != null) {
                label = mg.title; big = Day.hm(mg.at); sub = "TAP: JOIN + QUIET";
            } else if (heroIdx == 0 && (first == null || first.at - now0 > 30 * 60000L)) {   // nothing in the next half hour: the time now
                label = one ? "" : "NOW"; big = Day.hm(now0);
                sub = first == null ? "NOTHING NEXT" : (one ? "next " : "NEXT ") + Day.hm(first.at) + " " + (one ? first.title : first.title.toUpperCase(Locale.getDefault()));
                plainSub = one && first != null;
            } else {
                HomeData.Item e = up.get(Math.min(heroIdx, up.size() - 1));
                long now = System.currentTimeMillis();
                label = e.title; big = Day.hm(e.at);
                sub = (e.at > now ? "IN " + Ops.dur(e.at - now).toUpperCase(Locale.ROOT) : "ON NOW") + (up.size() > 1 ? " \u00b7 " + (Math.min(heroIdx, up.size() - 1) + 1) + "/" + up.size() : "");
            }
        }
        boolean dayB = Fork.on() && f.scrub && plans.leaveAt < 0 && plans.beadEv == null && scrubAt < 0 && moving == null && !reading && worldSnap == null;
        if (dayB) { label = "DAY B"; big = Day.hm(System.currentTimeMillis()); int n = Fork.count(); sub = n == 0 ? "DRAG AN EVENT" : n + (n == 1 ? " EVENT MOVED" : " EVENTS MOVED"); }
        boolean staged = st != null && !dayB && plans.leaveAt < 0 && plans.beadEv == null && worldSnap == null && !(f.scrub && scrubAt >= 0) && moving == null && !reading;
        if (staged) {                                                          // what the phone is doing takes the centre
            label = st.label; big = st.kind == Stage.MUSIC && mode == 7 && musicF >= 0 ? Stage.mmss((long) (musicF * Link.mDur)) : st.big; sub = st.sub;
        } else if (f.scrub && plans.leaveAt < 0 && plans.beadEv == null && scrubAt < 0 && moving == null && !reading && "NOTHING NEXT".equals(sub) && HomeData.topMoment != null) sub = HomeData.topMoment;   // the moment that fits now
        heard = (label + ". " + big + ". " + sub).toLowerCase(Locale.getDefault());   // what TalkBack reads for the centre
        tp.setTypeface(MetroShade.mono(ms.l)); tp.setTextSize(10 * sd); tp.setColor(worldSnap != null ? worldSnap.tint : staged ? st.col : reading || plans.leaveAt >= 0 || plans.beadEv != null || moving != null || (scrubAt >= 0 && f.scrub) ? Metro.ACCENT : f.scrub ? HomeData.ORANGE : f.ringCol[0]);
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
        } else c.drawText(scrubAt >= 0 || plans.leaveAt >= 0 || plans.beadEv != null ? big : Motion.decode(big, Motion.boot(120, 520)), cx, bigBase, tp);
        tp.setTypeface(MetroShade.mono(ms.l)); tp.setTextSize(10 * sd); tp.setColor(labelCol);
        c.drawText(Metro.shrink(tp, label.toUpperCase(Locale.getDefault()), 100 * dp), cx, bigBase - capB - 8 * dp, tp);
        tp.setColor(Metro.DIM); tp.setTextSize(10 * sd);             // the label may have shrunk the paint
        c.drawText(Metro.shrink(tp, plainSub ? sub : sub.toUpperCase(Locale.getDefault()), 100 * dp), cx, bigBase + 8 * dp + small, tp);
        if (!staged && HomeViews.of(ms.l) == HomeViews.WORLD && !reading) moon(c, cx, bigBase + 8 * dp + small + 14 * dp, 6 * dp);
        // the four view chips
        if (!clean) for (int i = 0; i < n(); i++) {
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
            int vCol = HudFrame.viewCol(i);
            int edge = on || pointed ? vCol : Metro.LINE;
            p.setStyle(Paint.Style.FILL); p.setColor(0xFF000000); c.drawPath(path, p);   // pure #000000 AMOLED
            p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(Math.max(1f, dp)); p.setColor(HomeTimeline.withA(on || pointed ? vCol : Metro.LINE, on || pointed ? 0xCC : mode == 1 ? 0x55 : 0x88)); c.drawPath(path, p);
            if (on || pointed) HudFrame.drawBrackets(c, p, r, 5 * dp, 1.8f * dp, vCol);
            tp.setTextAlign(Paint.Align.LEFT); tp.setTypeface(MetroShade.mono(ms.l)); tp.setTextSize(10 * sd); tp.setColor(on || pointed ? vCol : Metro.DIM);
            c.drawText(HomeViews.NAMES[i], r.left + 9 * dp, r.top + 7 * dp + tp.getTextSize() * 0.73f, tp);   // the key's capitals 7 dp from the top
            String val = lens[i];
            tp.setTypeface(MetroShade.mono(ms.l)); tp.setTextSize(11 * sd);
            tp.setColor(HomeOne.lensAlert[i] ? HomeData.RED : on ? vCol : Metro.SUB);
            c.drawText(Metro.shrink(tp, val == null ? "--" : Motion.decode(val, Math.min(bq, cq)), tw() - 14 * dp), r.left + 9 * dp, r.bottom - 8 * dp, tp);   // the value sits 8 dp off the bottom
            c.restoreToCount(tsc);
        }
        if (!clean) { DialSide.drawSpend(this, c, cx, cy); DialSide.drawSide(this, c, cx, cy); }
        drawSchedPill(c, cx, cy);
        DialPlayer.drawGuide(this, c, cx, cy);
    }

    /** one-tap "+ AT HH:MM" pill shown for 4.5 s after lifting from a day-ring scrub */
    void drawSchedPill(Canvas c, float cx, float cy) {
        schedPill.setEmpty();
        long up = android.os.SystemClock.uptimeMillis();
        if (schedAt <= 0 || up >= schedUntil || scrubAt >= 0 || mode != 0) return;
        postInvalidateDelayed(Math.min(500L, schedUntil - up + 20));
        String txt = "+ AT " + Day.hm(schedAt);
        tp.setTypeface(MetroShade.mono(ms.l)); tp.setTextSize(10 * sd); tp.setTextAlign(Paint.Align.CENTER);
        float pw = Math.max(82 * dp, tp.measureText(txt) + 20 * dp), ph = 24 * dp;
        float py = dialH() - ph - 4 * dp;
        schedPill.set(cx - pw / 2, py, cx + pw / 2, py + ph);
        cut(schedPill, 6 * dp);
        p.setStyle(Paint.Style.FILL); p.setColor(0xF0000000); c.drawPath(path, p);
        p.setColor(HomeTimeline.withA(Metro.ACCENT, 0x28)); c.drawPath(path, p);
        p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(Math.max(1f, 1.5f * dp)); p.setColor(Metro.ACCENT); c.drawPath(path, p);
        tp.setColor(Metro.ACCENT);
        c.drawText(txt, cx, Metro.mid(tp, schedPill.centerY()), tp);
    }

    /** quick schedule menu at the scrubbed time: event, task, or alarm */
    void openSchedAt(final long t) {
        final android.content.Context c = ms.l;
        String hm = Day.hm(t);
        new Glass(c, true, null).list("Schedule at " + hm, "DIAL", new String[]{"New event at " + hm, "Add task due " + hm, "Set alarm for " + hm}, -1, new Glass.Pick() { public void on(int w) {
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
            } else if (w == 2) {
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
    static void showGuide() { DialPlayer.showGuide(); }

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
        for (long t : leaveC) { tickT(c, t, 72, 75, HomeData.ORANGE, 2, sweep); tickT(c, t, 78, 81, HomeData.ORANGE, 2, sweep); }   // when to leave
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
        touchRing = i; touchUntil = android.os.SystemClock.uptimeMillis() + 2200L;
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

    long legendUntil;

    void pick(int i) {
        if (i < 0) return;
        legendUntil = android.os.SystemClock.uptimeMillis() + 2500L;
        performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK); MetroFx.sound(ms.l, MetroFx.TICK); ms.setHomeView(i);   // the whole home takes that view
    }

    @Override protected void onDetachedFromWindow() { ms.homeBusy = false; super.onDetachedFromWindow(); }

    private boolean shut;                                         // the finger went down on the closed dial
    private final Runnable lineHold = new Runnable() { public void run() { centreLong = true; performHapticFeedback(HapticFeedbackConstants.LONG_PRESS); ms.l.startActivity(AskAct.open(ms.l, "listen", null)); } };

    void busy(boolean on) { ms.homeBusy = on; if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(on); }

    @Override public boolean onTouchEvent(MotionEvent e) {
        place();
        float x = e.getX(), y = e.getY(), slop = ViewConfiguration.get(getContext()).getScaledTouchSlop();
        if (clean) {
            int act = e.getActionMasked();
            if (act == MotionEvent.ACTION_DOWN) { touchS = one() ? BIG : 1; shut = tall.v < 0.9f; }
            if (shut) {                                                         // the line: a tap opens it, a hold listens
                if (act == MotionEvent.ACTION_DOWN) { x0 = x; y0 = y; moved = false; centreLong = false; postDelayed(lineHold, ViewConfiguration.getLongPressTimeout()); }
                else if (act == MotionEvent.ACTION_MOVE && Math.hypot(x - x0, y - y0) > slop) { moved = true; removeCallbacks(lineHold); }
                else if (act == MotionEvent.ACTION_UP || act == MotionEvent.ACTION_CANCEL) { removeCallbacks(lineHold); if (act == MotionEvent.ACTION_UP && !moved && !centreLong) openUp(false); }
                return true;
            }
            x = cx() + (x - cx()) / touchS; y = cy() + (y - cy()) / touchS;              // the ring is drawn larger than it is reckoned
            if (act == MotionEvent.ACTION_UP || act == MotionEvent.ACTION_CANCEL) { openUntil = android.os.SystemClock.uptimeMillis() + OPEN_MS; post(size); }
        }
        // two fingers spread on the dial: the day ring zooms into the next six hours; pinched back: the whole day
        if (e.getActionMasked() == MotionEvent.ACTION_POINTER_DOWN && e.getPointerCount() == 2 && prof.scrub) {
            removeCallbacks(centreHold); removeCallbacks(ringHold); removeCallbacks(dayHold);
            if (mode == 2 && scrubL != null) scrubL.at(-1, 0);
            plans.leaveEnd(); plans.letGo();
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
                if (!schedPill.isEmpty() && schedPill.contains(x, y) && android.os.SystemClock.uptimeMillis() < schedUntil) {
                    long t0 = schedAt; schedAt = -1; schedUntil = 0; schedPill.setEmpty();
                    performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK);
                    openSchedAt(t0); invalidate(); return true;
                }
                schedAt = -1; schedUntil = 0;
                plans.done();
                if (scrubAt >= 0 && mode == 0) {                                    // a scrub that Ask put there (Show): a touch ends it, as lifting from a scrub does
                    showTok++; scrubAt = -1; scrubDay = 0; lastQ = -1; offEvents = null; if (scrubL != null) scrubL.at(-1, 0);
                }
                if (android.os.SystemClock.uptimeMillis() < DialPlayer.guideUntil) { DialPlayer.guideUntil = 0; longDone = true; mode = 0; invalidate(); return true; }   // a tap closes the guide; the rest of the gesture is spent
                x0 = x; y0 = y; moved = false; cancelled = false; point = -1; scrubAt = -1; lastTick = -1; longDone = false; ringHit = -1;
                float rad = (float) Math.hypot(x - cx(), y - cy());
                if (y < dialH() && rad <= 128 * dp) ms.homeBusy = true;          // a second finger here zooms the dial, not the map
                int ti = y < dialH() ? tileAt(x, y) : -1;
                if (ti < 0 && !spBox.isEmpty() && spBox.contains(x, y)) { mode = 9; invalidate(); return true; }   // the left box
                if (ti < 0 && !sdBox.isEmpty() && sdBox.contains(x, y)) { mode = 10; if (side != null && side.kind == SideBox.FOCUS) postDelayed(sideHold, ViewConfiguration.getLongPressTimeout()); invalidate(); return true; }   // the right box
                Stage sg = stage;
                RectF[] mb = musicBtn;
                if (ti < 0 && mb != null) for (int k = 0; k < mb.length; k++) if (mb[k] != null && x >= mb[k].left - 6 * dp && x <= mb[k].right + 6 * dp && y >= mb[k].top - 6 * dp && y <= mb[k].bottom + 6 * dp) {
                    mode = 8; btnIdx = k; busy(true); invalidate(); return true;   // previous, play/pause, next
                }
                if (ti < 0 && sg != null && sg.kind == Stage.MUSIC && Link.mDur > 0 && rad >= 90 * dp && rad <= 112 * dp) {   // the track's ring: drag to seek
                    mode = 7; musicF = angleOf(x, y) / 360f; busy(true); performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK); invalidate(); return true;
                }
                boolean worldScrub = HomeViews.of(ms.l) == HomeViews.WORLD;
                if (ti >= 0) mode = 3;
                else if (touchS > 1 && rad >= 76 * dp) mode = 13;                 // beside the one ring: a tap brings the three
                else if (y < dialH() && rad >= (prof.scrub || worldScrub ? 76 : 56) * dp && rad <= 128 * dp) {
                    mode = 1; ptr = angleOf(x, y); ringHit = ringAt(rad); point = ringHit >= 0 || clean ? -1 : sectorAt(ptr); busy(true);
                    if (ringHit >= 0) { touchRing = ringHit; touchUntil = android.os.SystemClock.uptimeMillis() + 2200L; postDelayed(ringHold, ViewConfiguration.getLongPressTimeout()); }
                }
                else if (y < dialH() && prof.scrub && rad >= 52 * dp && rad < 76 * dp) {
                    float a = angleOf(x, y);
                    mode = nearHand(a) ? 12 : 2;                                   // on the hand: the leave marker
                    if (mode == 12) plans.pickUp(a);
                    busy(true); postDelayed(dayHold, ViewConfiguration.getLongPressTimeout()); }
                else if (y < dialH() && worldScrub && rad >= 52 * dp && rad < 76 * dp) { mode = 11; busy(true); updateWorldScrub(angleOf(x, y)); }
                else if (y < dialH() && rad < (prof.scrub || worldScrub ? 52 : 56) * dp) { mode = 4; centreLong = false; busy(true); postDelayed(centreHold, ViewConfiguration.getLongPressTimeout()); }
                else mode = 5;
                invalidate();
                return true;
            }
            case MotionEvent.ACTION_MOVE: {
                if (Math.hypot(x - x0, y - y0) > slop) { moved = true; removeCallbacks(centreHold); removeCallbacks(ringHold); removeCallbacks(dayHold); removeCallbacks(sideHold); }
                if (longDone && mode != 6) return true;                         // a hold acted: the rest of the gesture is spent
                if (mode == 9 && moved && spBw > 0 && left != null && left.n() > 0) {
                    int b = Math.max(0, Math.min(left.n() - 1, (int) ((x - spBx) / (spBw + spBg))));
                    if (b != spBar) { spBar = b; performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK); invalidate(); }
                    return true;
                }
                if (mode == 10 && moved && sdW > 0) {                              // dragged across the right box: that hour, or that departure
                    int b = DialSide.sideIdxAt(this, x);
                    if (b != sdIdx && b >= 0) { sdIdx = b; performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK); invalidate(); }
                    return true;
                }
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
                if (mode == 1 && moved && ringHit >= 0) { ringHit = -1; }          // a drag from a ring picks a view as before
                if (mode == 7) {
                    musicF = angleOf(x, y) / 360f;
                    int sg0 = (int) (musicF * 72);                                    // a tick for each segment of tape passed
                    if (sg0 != seekSeg) { seekSeg = sg0; MetroFx.seek(ms.l, musicF); }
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
                    int pt = cancelled || clean ? -1 : sectorAt(ptr);
                    if (pt != point) { point = pt; if (pt >= 0) performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK); }
                    invalidate();
                } else if (mode == 2 && zoom) {                                    // zoomed: five-minute steps through the next six hours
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
                removeCallbacks(centreHold); removeCallbacks(ringHold); removeCallbacks(dayHold); removeCallbacks(sideHold);
                ms.homeBusy = false;
                if (mode == 6) { moving = null; moveBegin = -1; }
                musicF = -1; btnIdx = -1;
                if (mode == 2 && scrubL != null) scrubL.at(-1, 0);
                plans.leaveEnd(); plans.letGo();
                if (mode == 11) { worldScrubT = -1; worldSnap = null; SkyTint.preview = 0; }
                mode = 0; spBar = -1; sdIdx = -1; point = -1; scrubAt = -1; scrubDay = 0; lastQ = -1; offEvents = null; busy(false); invalidate();
                return true;
            }
            case MotionEvent.ACTION_UP: {
                int m = mode;
                mode = 0;
                removeCallbacks(centreHold); removeCallbacks(ringHold); removeCallbacks(dayHold); removeCallbacks(sideHold);
                if (m == 6) { busy(false); confirmMove(); return true; }
                if (m == 8) {
                    busy(false); ms.homeBusy = false;
                    if (!moved && btnIdx >= 0) { performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK); MetroFx.cue(ms.l, MetroFx.KEY); Stage.media(ms.l, Stage.KEY_CMD[btnIdx]).run(); keyAt = android.os.SystemClock.uptimeMillis(); keyIdx = btnIdx; }
                    btnIdx = -1; invalidate(); return true;
                }
                if (m == 7) { busy(false); ms.homeBusy = false; Stage.seek(ms.l, musicF); musicF = -1; performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK); invalidate(); return true; }
                if (longDone) { busy(false); if (m == 2) { scrubAt = -1; scrubDay = 0; lastQ = -1; offEvents = null; } invalidate(); return true; }
                float dx = x - x0, dy = y - y0;
                if (m == 13) { if (!moved) openUp(true); }
                else if (m == 1) {
                    busy(false);
                    int pt = point; boolean can = cancelled; point = -1;
                    if (moved && !can && pt >= 0) pick(pt);
                    else if (!moved && ringHit >= 0) readout(ringHit);             // a tap on a ring: its reading
                    else if (!moved && !clean) pick(sectorAt(ptr));                          // a tap beside the rings: the tile nearest it
                    invalidate();
                } else if (m == 12 && moved) {
                    plans.leaveEnd(); busy(false);
                } else if (m == 14) {
                    plans.letGo(); busy(false);
                } else if (m == 2 || m == 12) {
                    if (!moved) {                                                   // a tap on the day ring: the event there, else the day's reading
                        HomeData.Item ev = eventAt(angleOf(x0, y0));
                        String ck = cookAt(angleOf(x0, y0));
                        if (ck != null) { performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK); Metro.toast(ms.l, ck); }
                        else if (ev != null && ev.open != null) { performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK); ev.open.run(); }
                        else if (touchS > 1) openUp(true);
                        else readout(2);
                    } else if (scrubAt >= 0) {                                      // lifted from a scrub: offer one-tap "+ AT HH:MM" pill for 4.5 s
                        touchRing = 2; touchUntil = android.os.SystemClock.uptimeMillis() + 2200L;
                        schedAt = HomeData.dayAt(scrubDay) + scrubAt;
                        schedUntil = android.os.SystemClock.uptimeMillis() + 4500L;
                    }
                    busy(false); scrubAt = -1; scrubDay = 0; lastQ = -1; offEvents = null; invalidate();   // lifting returns to now
                    if (scrubL != null) scrubL.at(-1, 0);
                } else if (m == 11) {
                    if (!moved) readout(2);
                    touchRing = 2; touchUntil = android.os.SystemClock.uptimeMillis() + 2200L;
                    worldScrubT = -1; worldSnap = null; SkyTint.preview = 0;
                    busy(false); invalidate();
                } else if (m == 3 && !moved) {
                    pick(tileAt(x0, y0));
                } else if (m == 10) {
                    sdIdx = -1;
                    SideBox.Data sd0 = side;
                    if (!moved && sd0 != null) { performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK); MetroFx.sound(ms.l, MetroFx.TICK); DialSide.open(ms, sd0); }
                    invalidate();
                } else if (m == 9) {
                    spBar = -1;
                    if (!moved && left != null) { performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK); MetroFx.sound(ms.l, MetroFx.TICK); LeftBox.open(ms, left); }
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
                    HomeData.Item mg = prof.scrub ? MeetingGuard.imminent(events, System.currentTimeMillis()) : null;
                    if (mg != null) { performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK); MeetingGuard.joinAndQuiet(ms.l, mg); if (m == 4) busy(false); ms.homeBusy = false; return true; }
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

    void updateWorldScrub(float deg) {
        long t = DialSky.timeForAngle(System.currentTimeMillis(), deg);
        int tick = (int) (t / 900000L);
        if (tick != lastTick || worldSnap == null) {
            lastTick = tick; worldScrubT = t;
            worldSnap = DialSky.at(HudBus.data, t);
            SkyTint.preview = worldSnap.tint;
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
