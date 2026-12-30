package com.tokyonight.hud.live;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.view.MotionEvent;
import android.view.ViewConfiguration;

import java.util.ArrayList;
import java.util.Locale;

/**
 * The timeline home: the day on a vertical axis, in time order (HomeData.day). Past items are dim above the NOW line, what
 * is ahead is below it, each card at the time it happens: the calendar, tasks and bills, sunrise, sunset and rain, the
 * conversations waiting where they arrived, the day's calls. It is as tall as its content and scrolls with the start
 * page. A tap opens an item (a task is ticked), a swipe to the left clears it, a tap on NOW scrolls back to now. Time is a
 * fisheye (gap): wide around now, tight far from it. DayPlan adds the checks: a gap too short to get there in red, when
 * to leave, and the open tasks as ghost cards where they fit.
 */
final class HomeTimeline extends HomeView {
    final MetroStart ms;
    final float dp;
    float sd;                                                     // larger for the few lines of a shape (Density)
    final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    final android.text.TextPaint tp = new android.text.TextPaint(Paint.ANTI_ALIAS_FLAG);   // a TextPaint, so ellipsizing needs no copy each frame
    final Path path = new Path();
    final android.graphics.DashPathEffect ghost;
    ArrayList<HomeData.Item> items = new ArrayList<HomeData.Item>();
    float[] tops = new float[0], hs = new float[0];
    float nowY, total;
    String sig = "";
    float x0, y0;
    // the one home (HomeOne): the timeline scrolls in its own window, follows the dial's scrub; its refresh refreshes the dial and the dock too
    android.widget.ScrollView own;
    HomeView[] peers;
    long marker = -1;                                             // the time the dial is scrubbed to (ms), drawn as a dashed line
    int scrubbedDay;
    // motion: what appeared since the last read pulses for a moment (not on a change of view or day)
    boolean onNow;                                                // the thumb went down on the NOW line: a sideways swipe steps the day
    Object[] swipeOwn;                                            // what a swipe does because you usually do it (TimelineSwipe.own)
    boolean sliding; private int slideFrom;                       // a guess slid sideways: how sure one must be to be shown
    int swipeIdx = -1; float swipeX;                              // card being swiped right for a quick action (only when x0 >= 32 dp)
    final TimelinePlain plain;                                    // the day as plain rows (HomeClean)
    final TimelinePush push;                                      // a card dragged to another time, and what it pushes
    int zoomLvl;                                                  // 0 the day, 1 the week, 2 the month (a hold on the NOW line steps through them; a tap on the header of the week or month steps on; ZoomData)
    final RectF[] zoomHit = new RectF[42]; final int[] zoomHitDay = new int[42]; int zoomHits;   // where each day was drawn, for a tap
    int dayOff;                                                   // the day shown: 0 today, 1 tomorrow, -1 yesterday (up to a week either way)
    java.util.HashSet<String> seenKeys;                           // what the timeline showed when you last looked (HomeSeen)
    int view;
    // the FOCUS view's week strip: 7 days by 24 hours, busy (an event), focus (an event called focus, or the focus timer), free
    byte[][] week;                                                // [day][hour]: 0 free, 1 busy, 2 focus, 3 past
    String[][] weekWhat;                                          // what fills a busy hour
    float stripH() { return (week == null ? 0 : (22 + 7 * 12 + 10) * dp); }

    /** the week from the sampler's month grid (HudSampler.calRange: the 6 weeks around this month) */
    void readWeek(HudRenderer.Data d) {
        if (view != HomeViews.FOCUS || dayOff != 0 || about != null || d == null) { week = null; return; }
        long a = HomeData.dayStart(), now = System.currentTimeMillis();
        byte[][] w = new byte[7][24]; String[][] what = new String[7][24];
        for (int day = 0; day < 7; day++) for (int h = 0; h < 24; h++) if (a + day * 86400000L + (h + 1) * 3600000L <= now) w[day][h] = 3;
        int n = Math.min(d.evN, d.evT.length);
        for (int i = 0; i < n; i++) {
            if (d.evAll[i]) continue;
            boolean focus = d.evT[i] != null && d.evT[i].toLowerCase(Locale.ROOT).contains("focus");
            for (long t = Math.max(d.evB[i], a); t < d.evE[i] && t < a + 7 * 86400000L; t += 3600000L) {
                int day = (int) ((t - a) / 86400000L), h = (int) ((t - a) % 86400000L / 3600000L);
                if (day < 0 || day > 6) continue;
                if (w[day][h] != 3) w[day][h] = (byte) (focus ? 2 : Math.max(w[day][h], (byte) 1));
                what[day][h] = d.evT[i];
            }
        }
        if (FocusTimer.running(ms.l)) for (long t = now; t < FocusTimer.until(ms.l); t += 3600000L) {
            int day = (int) ((t - a) / 86400000L), h = (int) ((t - a) % 86400000L / 3600000L);
            if (day >= 0 && day < 7) { w[day][h] = 2; what[day][h] = "focus"; }
        }
        week = w; weekWhat = what;
    }

    void drawWeek(Canvas c, float w) {
        if (week == null) return;
        float lx = 34 * dp, cw = (w - lx - 4 * dp) / 24f, ch = 12 * dp, y0 = 18 * dp;
        tp.setTextAlign(Paint.Align.LEFT); tp.setTypeface(MetroShade.mono(ms.l)); tp.setTextSize(10 * sd); tp.setColor(Metro.DIM);
        c.drawText("the week, tap a free hour to block it", 2 * dp, 10 * dp, tp);
        java.text.SimpleDateFormat f = new java.text.SimpleDateFormat("EEE", Locale.UK);
        p.setStyle(Paint.Style.FILL);
        for (int day = 0; day < 7; day++) {
            float y = y0 + day * ch;
            tp.setColor(day == 0 ? Metro.ACCENT : Metro.DIM);
            c.drawText(f.format(new java.util.Date(HomeData.dayAt(day) + 43200000L)).toLowerCase(Locale.ROOT), 2 * dp, y + 9 * dp, tp);
            for (int h = 0; h < 24; h++) {
                byte v = week[day][h];
                p.setColor(v == 1 ? withA(HomeData.ORANGE, 0xCC) : v == 2 ? withA(HomeData.VIOLET, 0xEE) : v == 3 ? 0xFF0D0E14 : (h >= 8 && h < 20 ? 0xFF1F2335 : 0xFF161824));
                c.drawRect(lx + h * cw + 0.5f * dp, y + 0.5f * dp, lx + (h + 1) * cw - 0.5f * dp, y + ch - 1.5f * dp, p);
            }
        }
        tp.setColor(Metro.DIM);
        for (int h = 0; h <= 24; h += 6) { tp.setTextAlign(h == 24 ? Paint.Align.RIGHT : Paint.Align.LEFT); c.drawText(Calm.say(String.valueOf(h)), lx + h * cw, y0 + 7 * ch + 9 * dp, tp); }
        tp.setTextAlign(Paint.Align.LEFT);
    }

    /** a tap on the strip: a free hour is blocked in the calendar (Google Calendar's new event, filled in); a busy one says what */
    boolean tapWeek(float x, float y) {
        if (week == null || y > stripH()) return false;
        float lx = 34 * dp, cw = (getWidth() - lx - 4 * dp) / 24f, ch = 12 * dp, y0 = 18 * dp;
        int day = (int) ((y - y0) / ch), h = (int) ((x - lx) / cw);
        if (day < 0 || day > 6 || h < 0 || h > 23 || x < lx) return true;
        byte v = week[day][h];
        long t = HomeData.dayAt(day) + h * 3600000L;
        if (v == 3) return true;
        performHapticFeedback(1);
        if (v == 0) DayPlan.block(ms.l, "Focus", Math.max(t, DayPlan.roundUp(System.currentTimeMillis())), t + 3600000L);
        else Metro.toast(ms.l, Day.hm(t) + " \u00b7 " + (weekWhat[day][h] == null ? "busy" : weekWhat[day][h]));
        return true;
    }

    /** now, moved by the days shown: the NOW line and the fisheye sit at this time of that day */
    long ref() { return System.currentTimeMillis() + dayOff * 86400000L; }

    HomeTimeline(MetroStart ms) {
        super(ms.l);
        this.ms = ms;
        dp = ms.dp; sd = ms.sd;
        tp.setTypeface(MetroShade.mono(ms.l));
        ghost = new android.graphics.DashPathEffect(new float[]{5 * dp, 4 * dp}, 0);
        push = new TimelinePush(this);
        plain = new TimelinePlain(this);
        setClickable(true);
        refresh(true);
    }

    /** the font scale beyond the default (Android's text size setting): rows grow with it so text never overlaps */
    float k() { return Math.max(1f, sd / dp); }

    float dens = 1f;

    /** positions of every card and the NOW line; the height they need */
    float layout() {
        int dn = Prefs.of(ms.l).getInt("hmDensity", 1);
        dens = dn == 0 ? 0.6f : dn == 2 ? 1.5f : Taste.space(ms.l);               // the density setting: the space between cards
        return plain.layout();
    }

    // ---- the home about one thing (Gather), in place of the day
    Gather.About about;
    void about(final HomeData.Item e) {
        final HomeThread th = ms.homeBox instanceof HomeThread ? (HomeThread) ms.homeBox : null; performHapticFeedback(1); final Runnable in = new Runnable() { public void run() {
            about = e == null ? null : Gather.start(ms, HomeTimeline.this, e, new Runnable() { public void run() { if (about != null) refresh(true); } });
            HomeDial d = HomeDial.last == null ? null : HomeDial.last.get();
            if (d != null) d.glance(e == null ? 0 : e.id);
            if (own != null) own.scrollTo(0, 0);
            refresh(true);
            if (ms.term != null) ms.term.beside(e == null);
        } }; if (th != null && Motion.on(ms.l) && isShown()) th.away(in); else in.run();
    }
    /** the ring's line while the home is about something */
    private void tellAbout() {
        HomeThread th = HomeThread.of(ms); if (th == null || th.listing()) return; if (about == null) { th.told(null); return; } HomeData.Item e = about.of; long now = System.currentTimeMillis();
        if (e.kind == HomeData.EVENT && !e.allDay && now > e.end + 30 * 60000L) { about(null); return; }
        th.told(e.kind != HomeData.EVENT || e.allDay ? TimelinePlain.calm(e.title) : e.at > now ? e.title + " in " + Depart.span((e.at - now + 59999L) / 60000L) : e.title + " until " + Day.hm(e.end));
    }

    /** less than the whole day is shown, for the moment's sake (Density) */
    boolean shaped() { return Density.level != Density.FULL && dayOff == 0 && about == null && (view == HomeViews.NOW || view == HomeViews.WORLD); }

    /** read the day again; the view relays out only when something changed */
    void refresh(boolean force) {
        if (push != null && push.busy()) return;                    // the cards hold still under a dragged one
        if (peers != null) for (HomeView v : peers) v.refresh(force);
        HudRenderer.Data d = HudBus.data;
        view = HomeViews.of(ms.l);
        readWeek(d);
        tellAbout();
        if (about != null && !about.looking && (Link.nKey.length != about.links || System.currentTimeMillis() - about.at > 10 * 60000L)) {
            final HomeData.Item of = about.of;
            about = Gather.start(ms, this, of, new Runnable() { public void run() { if (about != null) refresh(true); } });
        }
        ArrayList<HomeData.Item> L = about != null ? new ArrayList<HomeData.Item>(about.rows) : dayOff == 0 ? HomeMenu.arrangeItems(ms.l, HomeViews.items(ms.l, ms, d, view)) : HomeData.dayOff(ms.l, dayOff);
        if (dayOff < 0 && about == null) L = Yester.items(ms.l, this, HomeData.dayAt(dayOff), L);
        if (dayOff == 0 && about == null) {
            if (view == HomeViews.NOW) L = After.among(ms, this, Ghosts.among(ms, this, L));
            if (view == HomeViews.NOW || view == HomeViews.WORLD) L = Density.shape(ms.l, L);
        }
        sd = ms.sd * (shaped() ? Density.scale() : 1);
        if (dayOff == 0 && about == null) { int things = 0; long n = System.currentTimeMillis(); for (HomeData.Item it : L) if (!it.done && !it.allDay && !TimelinePlain.over(it, n) && !HomeData.slim(it.kind) && it.kind != HomeData.GUESS) things++; Look.calm = Look.calms ? Look.load(things) : 0; }
        Figure.F had = figure; figure = dayOff == 0 && about == null && view == HomeViews.NOW ? Figure.now(ms) : null;
        L = plain.items(L);
        long now = System.currentTimeMillis();
        seenKeys = dayOff == 0 ? HomeSeen.items(ms.l, view) : null;
        StringBuilder b = new StringBuilder();
        for (HomeData.Item it : L) b.append(it.at / 60000).append('|').append(it.side).append('|').append(it.title).append('|').append(it.line()).append('|').append(Odds.today.get(it.id)).append('|').append(it.done).append(';');
        b.append(about == null ? 0 : about.looking ? 1 : 2).append(now / 60000).append('#').append(view).append('#').append(dayOff).append('#').append(Density.level).append(Forecast.differs(ms.l)).append(figure == null ? "" : figure.says).append(figure == had);
        String s = b.toString();
        if (!force && s.equals(sig)) return;
        sig = s; items = L;
        requestLayout(); invalidate();
    }

    @Override protected void onMeasure(int ws, int hs0) {
        total = layout();
        if (zoomLvl > 0) { setMeasuredDimension(MeasureSpec.getSize(ws), Math.round(zoomLvl == 1 ? (34 + 7 * 56 + 16) * dp : (40 + 6 * 52 + 16) * dp)); return; }
        setMeasuredDimension(MeasureSpec.getSize(ws), roomy(MeasureSpec.getMode(hs0), MeasureSpec.getSize(hs0), Math.round(Math.max(total, 120 * dp)), total, Figure.ROOM * dp, wants()));
    }

    Figure.F figure; final RectF figureBox = new RectF();         // what stands in the room under the last row (Figure), and where
    private boolean wants() { return figure != null && dayOff == 0 && about == null && view == HomeViews.NOW && !shaped() && zoomLvl == 0; }
    /** it is drawn only in the room this view was given when it was measured, never by the window's height, which may have changed since */
    boolean figures() { return wants() && getHeight() - total >= Figure.ROOM * dp; }
    /** the height to take: the whole window's when a figure is wanted and fits under the rows, else what the rows need (pure) */
    static int roomy(int mode, int window, int rows, float total, float room, boolean wanted) { return wanted && mode == MeasureSpec.EXACTLY && window - total >= room ? Math.max(window, rows) : rows; }

    float axisX() { return 50 * k() * dp; }

    @Override protected void onDraw(Canvas c) {
        if (zoomLvl > 0) { drawZoom(c); return; }
        plain.draw(c);
    }

    /** NOW, or the day shown when it isn't today */
    String dayLabel() {
        if (dayOff == 0) return "NOW";
        String d = new java.text.SimpleDateFormat("EEE d MMM", Locale.UK).format(new java.util.Date(ref())).toUpperCase(Locale.ROOT);
        return (dayOff == 1 ? "TOMORROW \u00b7 " : dayOff == -1 ? "YESTERDAY \u00b7 " : "") + d;
    }

    void stepDay(int by) {
        int n = Math.max(-7, Math.min(7, dayOff + by));
        if (n == dayOff) return;
        dayOff = n; performHapticFeedback(1);
        refresh(true);
        post(new Runnable() { public void run() { scrollToNow(); } });
    }

    static int withA(int col, int a) { return (col & 0x00FFFFFF) | (a << 24); }

    String fit(String s, float w) { return Metro.shrink(tp, s, w); }

    /** a row's middle in the home's column (HomeThread) */
    float rowY(int i) { return (own == null ? getTop() : own.getTop() - own.getScrollY()) + tops[i] + 18 * dp; }

    int hit(float y) {
        for (int i = 0; i < items.size(); i++) if (y >= tops[i] - 4 * dp && y < tops[i] + hs[i] + 4 * dp) return i;
        return -1;
    }

    // ================================================================ zoom: the week and the month (TimelineZoom)

    void drawZoom(Canvas c) { TimelineZoom.draw(this, c); }
    void zoomTap(float x, float y) { TimelineZoom.tap(this, x, y); }

    void setZoom(int lvl) {
        lvl = Math.max(0, Math.min(2, lvl));
        if (lvl == zoomLvl) return;
        zoomLvl = lvl; performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS);
        if (own != null) own.scrollTo(0, 0);
        requestLayout(); invalidate();
        if (lvl == 0) { refresh(true); post(new Runnable() { public void run() { scrollToNow(); } }); }
    }

    boolean held;
    /** a hold on the NOW line: the zoom steps from the day to the week, the month and back */
    final Runnable holdNow = new Runnable() { public void run() {
        if (about != null) return; held = true; onNow = false; ms.homeBusy = false;
        setZoom((zoomLvl + 1) % 3);
    } };

    /** a hold on a card: why it is there, and snooze it */
    final Runnable hold = new Runnable() { public void run() {
        int i = hit(y0);
        if (i < 0 && y0 >= stripH() && Math.abs(y0 - nowY) > 22 * dp) {                 // a hold on empty space: a new event at that time
            held = true; performHapticFeedback(0);
            NewEvent.show(ms, HomeTimeline.this, timeAtY(y0));
            return;
        }
        if (i < 0 || i >= items.size()) return;
        held = true; performHapticFeedback(0);
        push.hold(i);                                              // let go: its menu; dragged: to another time (TimelinePush)
        if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(true);
    } };

    /** the time at a height on the axis (the inverse of yAt): between the cards either side of it, in proportion; past the last card a minute for each dp */
    long timeAtY(float y) {
        long day0 = HomeData.dayAt(dayOff);
        float prevY = 34 * k() * dp + stripH(); long prevT = dayOff == 0 ? System.currentTimeMillis() : day0;
        for (int i = 0; i < items.size(); i++) {
            HomeData.Item it = items.get(i);
            if (y < tops[i]) {
                float span = tops[i] - prevY; long dt = it.at - prevT;
                if (span <= 0 || dt <= 0) return Math.max(prevT, day0);
                return prevT + Math.round(dt * Math.max(0f, Math.min(1f, (y - prevY) / span)));
            }
            prevY = tops[i] + hs[i]; prevT = Math.max(prevT, it.at);
        }
        long t = prevT + Math.round((y - prevY) / dp * 60000f);
        return Math.min(t, HomeData.dayAt(dayOff + 1) - 15 * 60000L);
    }

    private final Runnable unglance = new Runnable() { public void run() { HomeDial d = HomeDial.last == null ? null : HomeDial.last.get(); if (d != null) d.glance(0); } };
    @Override public boolean dispatchTouchEvent(MotionEvent e) {
        if (e.getActionMasked() == MotionEvent.ACTION_DOWN) removeCallbacks(unglance);
        else if (e.getActionMasked() == MotionEvent.ACTION_UP || e.getActionMasked() == MotionEvent.ACTION_CANCEL) postDelayed(unglance, 700);
        return super.dispatchTouchEvent(e);
    }

    /** how sure a guess must be, by the way the finger went: the whole width is nine tenths */
    private void slide(float dx) {
        int v = Math.max(0, Math.min(90, Math.round((slideFrom + dx / Math.max(1, getWidth()) * 110) / 5) * 5));
        if (v == Ghosts.trial) return;
        Ghosts.trial = v;
        performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK);
        refresh(true);
    }

    @Override public boolean onTouchEvent(MotionEvent e) {
        if (zoomLvl > 0) {                                                          // zoomed out: a tap on a day
            if (e.getActionMasked() == MotionEvent.ACTION_DOWN) { x0 = e.getX(); y0 = e.getY(); }
            else if (e.getActionMasked() == MotionEvent.ACTION_UP && Math.hypot(e.getX() - x0, e.getY() - y0) <= ViewConfiguration.get(getContext()).getScaledTouchSlop()) zoomTap(e.getX(), e.getY());
            return true;
        }
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                x0 = e.getX(); y0 = e.getY(); held = false; swipeIdx = -1; swipeX = 0;
                onNow = Math.abs(y0 - nowY) < 22 * dp;
                {
                    int hi = onNow ? -1 : hit(y0);
                    HomeDial dl = HomeDial.last == null ? null : HomeDial.last.get();
                    if (dl != null) dl.glance(hi < 0 ? 0 : items.get(hi).id);
                }
                if (!onNow) postDelayed(hold, Hold.wait(getContext()));
                // the page leaves this swipe alone; a hold zooms
                if (onNow) {
                    ms.homeBusy = true;
                    if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(true);
                    postDelayed(holdNow, Hold.wait(getContext()));
                }
                return true;
            case MotionEvent.ACTION_MOVE: {
                float dx = e.getX() - x0, dy = e.getY() - y0, slop = ViewConfiguration.get(getContext()).getScaledTouchSlop();
                if (Math.hypot(dx, dy) > slop) { removeCallbacks(hold); removeCallbacks(holdNow); }
                if (sliding) { slide(dx); return true; }
                if (!onNow && dayOff == 0 && Math.abs(dx) > 1.5f * slop && Math.abs(dx) > 1.8f * Math.abs(dy) && (push.from >= 0 || dx > 0 && !held && x0 >= 32 * dp)) {        // held or drawn to the right on a guess
                    int g = push.from >= 0 ? push.from : hit(y0);
                    if (g >= 0 && g < items.size() && items.get(g).kind == HomeData.GUESS) {
                        push.from = -1; swipeIdx = -1; sliding = true; slideFrom = Prefs.of(getContext()).getInt("gsSure", 0);
                        if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(true);
                        slide(dx);
                        return true;
                    }
                }
                if (push.from >= 0 && !push.asking && !push.dragging && Math.abs(dx) > 1.5f * slop && Math.abs(dx) > Math.abs(dy) && push.from < items.size()) {   // held, then sideways: out of the thread, into another app
                    HomeData.Item it = items.get(push.from);
                    if (Takeout.start(this, Takeout.of(it), it.note0 != null ? HomeThread.colourOf(getContext(), it) : DayThread.ink(DayThread.hour(it.at)))) {
                        push.from = -1;
                        invalidate();
                    }
                    return true;
                }
                if (push.from >= 0 && !push.asking) { if (!push.dragging && Math.abs(dy) > slop && push.can(push.from)) push.start(); if (push.dragging) push.to(dy); return true; }
                // gesture-safe swipe right: never capture touches starting within 32 dp of either screen edge (system Back / EdgeSwipe)
                if (!onNow && !held && swipeIdx < 0 && x0 >= 32 * dp && x0 <= getWidth() - 32 * dp && dx > slop && dx > 1.8f * Math.abs(dy)) {
                    int hi = hit(y0);
                    if (hi >= 0 && hi < items.size() && TimelineSwipe.label(items.get(hi), false) != null) {
                        swipeIdx = hi; swipeX = dx; swipeOwn = TimelineSwipe.own(ms, this, items.get(hi));
                        if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(true);
                        invalidate();
                    }
                } else if (swipeIdx >= 0) {
                    swipeX = Math.max(0, dx);
                    invalidate();
                }
                return true;
            }
            case MotionEvent.ACTION_CANCEL: removeCallbacks(hold);
            if (sliding) { sliding = false; Ghosts.trial = -1; refresh(true); }
            removeCallbacks(holdNow);
            onNow = false;
            swipeIdx = -1;
            swipeX = 0;
            ms.homeBusy = false;
            if (push.from >= 0 && !push.asking) push.end();
            invalidate();
            return true;
            case MotionEvent.ACTION_UP: {
                removeCallbacks(hold); removeCallbacks(holdNow);
                if (sliding) { sliding = false; Prefs.of(getContext()).edit().putInt("gsSure", Ghosts.trial).apply(); Ghosts.trial = -1; ms.homeBusy = false; refresh(true); return true; }
                if (push.from >= 0 && !push.asking) {
                    int c = push.from; swipeIdx = -1; swipeX = 0;
                    if (push.dragging) push.drop();
                    else {
                        push.from = -1;
                        if (c < items.size() && Math.hypot(e.getX() - x0, e.getY() - y0) < 24 * dp) HomeMenu.card(ms, HomeTimeline.this, items.get(c));
                    }
                    return true;
                }
                if (held) { swipeIdx = -1; swipeX = 0; return true; }
                float dx = e.getX() - x0, dy = e.getY() - y0, slop = ViewConfiguration.get(getContext()).getScaledTouchSlop();
                if (swipeIdx >= 0) {
                    int si = swipeIdx; float sx = swipeX;
                    swipeIdx = -1; swipeX = 0; invalidate();
                    float need = Hold.reach(getContext()), far = sx / dp; Hold.swipe(getContext(), far, far >= need);
                    if (far >= need && si < items.size()) {
                        performHapticFeedback(1); MetroFx.sound(getContext(), MetroFx.TICK);
                        if (swipeOwn != null && far < need * 110 / 60) ((Runnable) swipeOwn[1]).run();
                        else TimelineSwipe.run(ms, this, items.get(si), swipeOwn == null && far >= need * 76 / 60);
                    }
                    return true;
                }
                if (!onNow && Math.hypot(dx, dy) <= slop && tapWeek(x0, y0)) return true;   // the FOCUS view's week strip
                if (onNow) {                                                              // the NOW line: a swipe steps the day, a tap comes back to now
                    onNow = false; ms.homeBusy = false;
                    if (about == null && Math.abs(dx) > 50 * dp && Math.abs(dx) > 1.5f * Math.abs(dy)) { stepDay(dx < 0 ? 1 : -1); return true; }
                    if (Math.hypot(dx, dy) <= slop) {
                        if (about != null) { about(null); return true; }
                        if (shaped()) { performHapticFeedback(1); Density.full(); return true; }
                        if (dayOff != 0) {
                            dayOff = 0;
                            refresh(true);
                        } else if (plain.done > 0) {
                            plain.unfolded = !plain.unfolded;
                            performHapticFeedback(1);
                            refresh(true);
                        }
                        scrollToNow();
                    }
                    return true;
                }
                if (Math.hypot(dx, dy) <= slop && plain.tap(x0, y0)) return true;
                int i = hit(y0);
                if (i < 0 && figures() && figureBox.contains(x0, y0)) {                          // the figure: a tap opens what it is about, to the left it goes for a while
                    if (dx < -60 * dp && Math.abs(dx) > 1.5f * Math.abs(dy)) {
                        final String k = "figure " + figure.key; performHapticFeedback(1); Keep.away(getContext(), k); Adapt.unlike(ms.l, k, 1); Figure.again(); refresh(true);
                        Undo.offer(ms, "not shown here for a while", new Runnable() { public void run() { Adapt.unlike(ms.l, k, -1); Figure.again(); refresh(true); } });
                    } else if (Math.hypot(dx, dy) <= slop && figure.open != null) { performHapticFeedback(1); MetroFx.sound(getContext(), MetroFx.TICK); Keep.used(getContext(), "figure " + figure.key); figure.open.run(); }
                    return true;
                }
                if (dx < 0 && i >= 0 && Math.abs(dx) > slop && Math.abs(dx) > 1.5f * Math.abs(dy) && items.get(i).clear != null) Hold.swipe(getContext(), -dx / dp, -dx / dp >= Hold.reach(getContext()));
                if (dx < -Hold.reach(getContext()) * dp && Math.abs(dx) > 1.5f * Math.abs(dy)) {                 // swiped to the left: clear it
                    if (i >= 0 && items.get(i).clear != null) { items.get(i).clear.run(); performHapticFeedback(1); postDelayed(new Runnable() { public void run() { refresh(true); } }, 500); }
                    return true;
                }
                if (Math.hypot(dx, dy) > slop) return true;
                if (i >= 0) plain.row(i);
                return true;
            }
            default: return true;
        }
    }

    @Override boolean emptyAt(float x, float y) { return y >= stripH() && hit(y) < 0 && Math.abs(y - nowY) > 22 * dp && !(figures() && figureBox.contains(x, y)); }

    /** where a time falls on the axis: between the cards either side of it, in proportion */
    float yAt(long t) {
        int n = items.size();
        float prevY = 34 * k() * dp + stripH(); long prevT = n > 0 ? Math.min(items.get(0).at, t) : t;
        for (int i = 0; i < n; i++) {
            HomeData.Item it = items.get(i);
            if (it.at >= t) {
                float span = it.at - prevT;
                return span <= 0 ? tops[i] : prevY + (tops[i] - prevY) * ((t - prevT) / span);
            }
            prevY = tops[i] + hs[i]; prevT = it.at;
        }
        return Math.min(total - 20 * dp, prevY + 14 * dp);
    }

    /** the dial's scrub (one home): to that day and time, the line drawn there and scrolled into view; t < 0 lets go */
    void scrubTo(long dayMs, int day) {
        if (dayMs < 0) {
            marker = -1;
            if (scrubbedDay != 0 && dayOff == scrubbedDay) { dayOff = 0; scrubbedDay = 0; refresh(true); }
            scrubbedDay = 0;
            invalidate(); scrollToNow();
            return;
        }
        if (day != dayOff) { dayOff = day; scrubbedDay = day; refresh(true); total = layout(); }   // the positions now, for the scroll below
        marker = HomeData.dayAt(day) + dayMs;
        invalidate();
        if (own != null) own.smoothScrollTo(0, Math.max(0, Math.round(yAt(marker) - own.getHeight() * 0.35f)));
    }

    /** the start page scrolls so that NOW sits a third of the way down */
    @Override void scrollToNow() {
        if (own != null) { own.smoothScrollTo(0, Math.max(0, Math.round(nowY - own.getHeight() * 0.28f))); return; }
        if (ms.scroll == null) return;
        int y = Math.max(0, Math.round(getTop() + nowY - ms.scroll.getHeight() * 0.28f));
        ms.scroll.smoothScrollTo(0, y);
    }
}
