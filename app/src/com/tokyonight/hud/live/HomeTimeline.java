package com.tokyonight.hud.live;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.view.MotionEvent;
import android.view.View;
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
    final float dp, sd;
    final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    final android.text.TextPaint tp = new android.text.TextPaint(Paint.ANTI_ALIAS_FLAG);   // a TextPaint, so ellipsizing needs no copy each frame
    final Path path = new Path();
    final RectF r = new RectF();
    final android.graphics.DashPathEffect ghost;
    ArrayList<HomeData.Item> items = new ArrayList<HomeData.Item>();
    float[] tops = new float[0], hs = new float[0];
    float nowY, total;
    String sig = "";
    float x0, y0;
    // the one home (HomeOne): the timeline scrolls in its own window, follows the dial's scrub and dims what the dock's
    // filter leaves out; its refresh refreshes the dial and the dock too
    android.widget.ScrollView own;
    HomeView[] peers;
    String filter = "";
    long marker = -1;                                             // the time the dial is scrubbed to (ms), drawn as a dashed line
    int scrubbedDay;
    // motion: what appeared since the last read pulses for a moment (not on a change of view or day)
    java.util.HashSet<String> prevKeys; String prevWhere = "";
    final java.util.HashMap<String, Long> newAt = new java.util.HashMap<String, Long>();                                              // the day the scrub moved the timeline to (back to today on lifting)
    boolean onNow;                                                // the thumb went down on the NOW line: a sideways swipe steps the day
    int zoomLvl;                                                  // 0 the day, 1 the week, 2 the month (pinch together to zoom out, spread to go back; ZoomData)
    android.view.ScaleGestureDetector sgd; float zoomAcc = 1f; boolean pinched;
    final RectF[] zoomHit = new RectF[42]; final int[] zoomHitDay = new int[42]; int zoomHits;   // where each day was drawn, for a tap
    int dayOff;                                                   // the day shown: 0 today, 1 tomorrow, -1 yesterday (up to a week either way)
    java.util.HashSet<String> seenKeys;                           // what the timeline showed when you last looked (HomeSeen)
    int view;
    // the FOCUS view's week strip: 7 days by 24 hours, busy (an event), focus (an event called focus, or the focus timer), free
    byte[][] week;                                                // [day][hour]: 0 free, 1 busy, 2 focus, 3 past
    String[][] weekWhat;                                          // what fills a busy hour
    float stripH() { return (week == null ? 0 : (22 + 7 * 12 + 10) * dp) + (glance == null ? 0 : 30 * dp); }
    String glance;                                                // the NOW view's day at a glance (TimelineFill), on top

    /** the week from the sampler's month grid (HudSampler.calRange: the 6 weeks around this month) */
    void readWeek(HudRenderer.Data d) {
        if (view != HomeViews.FOCUS || dayOff != 0 || d == null) { week = null; return; }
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
        tp.setTextAlign(Paint.Align.LEFT); tp.setTypeface(MetroShade.mono(ms.l)); tp.setTextSize(9 * sd); tp.setColor(Metro.DIM);
        c.drawText("WEEK \u00b7 TAP A FREE HOUR TO BLOCK IT", 2 * dp, 10 * dp, tp);
        java.text.SimpleDateFormat f = new java.text.SimpleDateFormat("EEE", Locale.UK);
        p.setStyle(Paint.Style.FILL);
        for (int day = 0; day < 7; day++) {
            float y = y0 + day * ch;
            tp.setColor(day == 0 ? Metro.ACCENT : Metro.DIM);
            c.drawText(f.format(new java.util.Date(HomeData.dayStart() + day * 86400000L + 43200000L)).toUpperCase(Locale.ROOT), 2 * dp, y + 9 * dp, tp);
            for (int h = 0; h < 24; h++) {
                byte v = week[day][h];
                p.setColor(v == 1 ? withA(HomeData.ORANGE, 0xCC) : v == 2 ? withA(HomeData.VIOLET, 0xEE) : v == 3 ? 0xFF0D0E14 : (h >= 8 && h < 20 ? 0xFF1F2335 : 0xFF161824));
                c.drawRect(lx + h * cw + 0.5f * dp, y + 0.5f * dp, lx + (h + 1) * cw - 0.5f * dp, y + ch - 1.5f * dp, p);
            }
        }
        tp.setColor(Metro.DIM);
        for (int h = 0; h <= 24; h += 6) { tp.setTextAlign(h == 24 ? Paint.Align.RIGHT : Paint.Align.LEFT); c.drawText(String.valueOf(h), lx + h * cw, y0 + 7 * ch + 9 * dp, tp); }
        tp.setTextAlign(Paint.Align.LEFT);
    }

    /** a tap on the strip: a free hour is blocked in the calendar (Google Calendar's new event, filled in); a busy one says what */
    boolean tapWeek(float x, float y) {
        if (week == null || y > stripH()) return false;
        float lx = 34 * dp, cw = (getWidth() - lx - 4 * dp) / 24f, ch = 12 * dp, y0 = 18 * dp;
        int day = (int) ((y - y0) / ch), h = (int) ((x - lx) / cw);
        if (day < 0 || day > 6 || h < 0 || h > 23 || x < lx) return true;
        byte v = week[day][h];
        long t = HomeData.dayStart() + day * 86400000L + h * 3600000L;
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
        setClickable(true);
        refresh(true);
    }

    /** the font scale beyond the default (Android's text size setting): rows grow with it so text never overlaps */
    float k() { return Math.max(1f, sd / dp); }

    float mw;                                                     // the width being laid out (for titles that need two lines)

    float cardH(HomeData.Item it) { return ((HomeData.slim(it.kind) ? 40 : 56) + (twoLines(it) ? 18 : 0)) * dp * k(); }

    /** the room a card's title has */
    float titleW() { return (mw > 0 ? mw : getWidth()) - (axisX() + 18 * dp) - 2 * dp - 24 * dp; }

    /** a card title too long even at its smallest size gets a second line, not an ellipsis */
    boolean twoLines(HomeData.Item it) {
        if (HomeData.slim(it.kind) || it.title == null) return false;
        tp.setTypeface(MetroShade.semi); tp.setTextSize(14 * sd);
        return tp.measureText(it.title) * 0.75f > titleW();
    }

    /** the title in two lines, broken at a word; the second shrinks or is cut short if it must */
    String[] wrap2(String s, float room) {
        String[] w = s.split(" ");
        StringBuilder a = new StringBuilder();
        int i = 0;
        for (; i < w.length; i++) { String t = a.length() == 0 ? w[i] : a + " " + w[i]; if (a.length() > 0 && tp.measureText(t) > room) break; a.setLength(0); a.append(t); }
        StringBuilder b = new StringBuilder();
        for (; i < w.length; i++) b.append(b.length() == 0 ? "" : " ").append(w[i]);
        return new String[]{a.toString(), b.toString()};
    }

    /** the centre of an item's first line: the marker, the time and the title all sit on it */
    float lineC(HomeData.Item it, float top) { return top + (HomeData.slim(it.kind) ? 15.5f : 19f) * dp * k(); }

    float dens = 1f;

    /** positions of every card and the NOW line; the height they need */
    float layout() {
        int n = items.size();
        tops = new float[n]; hs = new float[n];
        long now = ref();
        float y = 10 * dp + stripH();
        int dn = Prefs.of(ms.l).getInt("hmDensity", 1);
        dens = dn == 0 ? 0.6f : dn == 2 ? 1.5f : 1f;               // the density setting: the space between cards
        boolean placed = false;
        for (int i = 0; i < n; i++) {
            HomeData.Item it = items.get(i);
            if (!placed && it.at >= now) { nowY = y + 14 * dp; y += 40 * dp; placed = true; }
            tops[i] = y; hs[i] = cardH(it);
            y += hs[i];
            if (i + 1 < n) y += gap(it.at, items.get(i + 1).at, now) * dens;
        }
        if (!placed) { nowY = y + 14 * dp; y += 40 * dp; }
        return y + 28 * dp;
    }

    /** Fisheye time: the space between two items grows with the time between them (saturating, so a long gap doesn't
     *  run off the screen) and with how close they are to now, so the next two hours are spread out and the evening and
     *  the morning behind you are drawn tight. focus = 1 / (1 + (distance from now / 90 min)^2). */
    float gap(long a, long b, long now) {
        float min = Math.max(0, (b - a) / 60000f);
        float dist = Math.abs((a + b) / 2f - now) / 60000f / 90f;
        float focus = 1f / (1f + dist * dist);
        float span = (float) (1 - Math.exp(-min / 40.0));          // 0..1: 40 minutes is two thirds of the way
        return 8 * dp + span * (14 + 90 * focus) * dp;
    }

    /** read the day again; the view relays out only when something changed */
    void refresh(boolean force) {
        if (peers != null) for (HomeView v : peers) v.refresh(force);
        HudRenderer.Data d = HudBus.data;
        view = HomeViews.of(ms.l);
        readWeek(d);
        ArrayList<HomeData.Item> L = dayOff == 0 ? HomeMenu.arrangeItems(ms.l, HomeViews.items(ms.l, ms, d, view)) : HomeData.dayOff(ms.l, dayOff);
        glance = null;
        if (dayOff == 0 && view == HomeViews.NOW) {                    // the day so far, your rhythm, the hours, the glance
            L = new ArrayList<HomeData.Item>(L);
            glance = TimelineFill.glance(d, L);
            TimelineFill.add(ms.l, d, L);
        }
        long now = System.currentTimeMillis();
        seenKeys = dayOff == 0 ? HomeSeen.items(ms.l, view) : null;
        StringBuilder b = new StringBuilder();
        for (HomeData.Item it : L) b.append(it.at / 60000).append('|').append(it.title).append('|').append(it.sub).append('|').append(it.done).append(';');
        b.append(glance);
        b.append(now / 60000).append('#').append(view).append('#').append(dayOff);
        String s = b.toString();
        if (!force && s.equals(sig)) return;
        sig = s; items = L;
        java.util.HashSet<String> keys = new java.util.HashSet<String>();
        for (HomeData.Item it : L) keys.add(HomeSeen.key(it));
        String where = view + "#" + dayOff;
        if (prevKeys != null && where.equals(prevWhere)) for (String k : keys) if (!prevKeys.contains(k)) newAt.put(k, Motion.now());
        prevKeys = keys; prevWhere = where;
        requestLayout(); invalidate();
    }

    @Override protected void onMeasure(int ws, int hs0) {
        mw = MeasureSpec.getSize(ws);
        total = layout();
        if (zoomLvl > 0) { setMeasuredDimension(MeasureSpec.getSize(ws), Math.round(zoomLvl == 1 ? (34 + 7 * 56 + 16) * dp : (40 + 6 * 52 + 16) * dp)); return; }
        setMeasuredDimension(MeasureSpec.getSize(ws), Math.round(Math.max(total, 120 * dp)));
    }

    float axisX() { return 70 * dp; }

    @Override protected void onDraw(Canvas c) {
        if (zoomLvl > 0) { drawZoom(c); return; }
        float w = getWidth(), ax = axisX(), cl = ax + 18 * dp, cr = w - 2 * dp;
        long now = ref();
        if (Motion.booting() || !newAt.isEmpty()) postInvalidateOnAnimation();
        int nowIdx = items.size();
        for (int i = 0; i < items.size(); i++) if (items.get(i).at >= now) { nowIdx = i; break; }
        drawWeek(c, w);
        if (glance != null) {                                                    // the day at a glance
            tp.setTextAlign(Paint.Align.LEFT); tp.setTypeface(MetroShade.mono(ms.l)); tp.setTextSize(10 * sd); tp.setColor(Metro.ACCENT);
            c.drawText(fit(glance, w - 4 * dp), 2 * dp, Metro.mid(tp, 11 * dp), tp);
            p.setStyle(Paint.Style.FILL); p.setColor(Metro.RULE); c.drawRect(0, 22 * dp, w, 22 * dp + dp, p);
        }
        p.setStyle(Paint.Style.FILL); p.setColor(Metro.RULE); c.drawRect(ax, stripH(), ax + dp, getHeight(), p);
        for (int i = 0; i < items.size(); i++) {
            HomeData.Item it = items.get(i);
            boolean past = it.at < now - 15 * 60000L;
            float top = tops[i], h = hs[i];
            int col = it.col;
            int a = past ? 0x66 : 0xFF;
            boolean dim = !filter.isEmpty() && !(it.title + " " + it.sub).toLowerCase(Locale.getDefault()).contains(filter);
            float bq = Motion.boot(60 + Math.min(12, Math.abs(i - nowIdx)) * 40L, 320);   // the boot: cards slide in outwards from NOW
            int al = Math.round((dim ? 0x38 : 0xFF) * bq);                     // (the dock's filter leaves it dim)
            int sc = c.save();
            if (al < 255) c.saveLayerAlpha(0, top - 6 * dp, w, top + h + 6 * dp, al);
            c.translate((1 - bq) * 28 * dp + Motion.jitter(bq, 3 * dp, i), 0);
            try {
            // the marker on the axis and the time, centred on the first line's centre (lc)
            float lc = lineC(it, top);
            p.setStyle(Paint.Style.FILL); p.setColor(withA(col, past ? 0x55 : 0xFF));
            if (it.kind == HomeData.HOUR) c.drawRect(ax - 5 * dp, lc - dp / 2, ax + 6 * dp, lc + dp / 2, p);   // an hour: a tick
            else if (it.kind == HomeData.HIST || it.kind == HomeData.RHYTHM) c.drawCircle(ax + dp / 2, lc, 2.5f * dp, p);
            else c.drawRect(ax - 3 * dp, lc - 3.5f * dp, ax + 4 * dp, lc + 3.5f * dp, p);
            tp.setTypeface(MetroShade.mono(ms.l)); tp.setTextSize(10 * sd); tp.setTextAlign(Paint.Align.RIGHT);   // always mono: the times line up in one column
            tp.setColor(withA(past ? Metro.DIM : col, past ? 0x99 : 0xFF));
            c.drawText(Day.hm(it.at), ax - 10 * dp, Metro.mid(tp, lc), tp);
            if (seenKeys != null && !past && it.kind < HomeData.HIST && !seenKeys.isEmpty() && !seenKeys.contains(HomeSeen.flat(HomeSeen.key(it)))) {   // new since you last looked
                p.setStyle(Paint.Style.FILL); p.setColor(Metro.ACCENT); c.drawCircle(w - 8 * dp, lc, 3 * dp, p);
            }
            if (it.kind == HomeData.HOUR) {                                     // an hour: a tick on the axis and its weather, quietly
                tp.setTextAlign(Paint.Align.LEFT); tp.setTextSize(10 * sd); tp.setTypeface(MetroShade.mono(ms.l)); tp.setColor(Metro.DIM);
                c.drawText(fit(it.title, w - cl - 8 * dp), cl + 4 * dp, Metro.mid(tp, lc), tp);
                continue;
            }
            if (HomeData.slim(it.kind)) {                                       // a slim line: no card
                boolean quiet = it.kind == HomeData.HIST || it.kind == HomeData.RHYTHM;   // what happened, what you usually do: smaller and fainter
                tp.setTextAlign(Paint.Align.LEFT); tp.setTextSize((quiet ? 12 : 13) * sd); tp.setTypeface(quiet ? MetroShade.mono(ms.l) : MetroShade.semi);
                tp.setColor(withA(col, it.kind == HomeData.RHYTHM ? 0xAA : past ? 0x99 : 0xFF));
                c.drawText(fit(it.title, w - cl - 20 * dp), cl + 4 * dp, Metro.mid(tp, lc), tp);
                if (!it.sub.isEmpty()) { tp.setTypeface(MetroShade.mono(ms.l)); tp.setTextSize(10 * sd); tp.setColor(Metro.DIM); c.drawText(fit(it.sub, w - cl - 8 * dp), cl + 4 * dp, Metro.mid(tp, lc + 15 * dp * k()), tp); }
                tp.setTypeface(MetroShade.mono(ms.l));
                continue;
            }
            r.set(cl, top, cr, top + h);
            cut(r, 9 * dp);
            p.setStyle(Paint.Style.FILL); p.setColor(0xFF000000); c.drawPath(path, p);
            p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(Math.max(1f, dp)); p.setColor(withA(it.due && !past ? col : (past ? Metro.LINE : col), it.due && !past ? 0xFF : past ? 0x99 : 0xA0));
            if (it.kind == HomeData.PLAN) { p.setPathEffect(ghost); p.setColor(withA(col, 0x80)); }   // a task fitted into free time: a ghost card
            c.drawPath(path, p);
            p.setPathEffect(null);
            tp.setTextAlign(Paint.Align.LEFT); tp.setTypeface(MetroShade.semi); tp.setTextSize(14 * sd);
            tp.setColor(withA(it.done || it.kind == HomeData.PLAN ? Metro.SUB : Metro.TEXT, past ? 0x99 : 0xFF));
            tp.setStrikeThruText(it.done);
            boolean two = twoLines(it);
            tp.setTypeface(MetroShade.semi); tp.setTextSize(14 * sd);
            if (two) {                                                           // two lines rather than cut short
                String[] tt = wrap2(it.title, cr - cl - 24 * dp);
                c.drawText(tt[0], cl + 12 * dp, Metro.mid(tp, lc), tp);
                c.drawText(fit(tt[1], cr - cl - 24 * dp), cl + 12 * dp, Metro.mid(tp, lc + 18 * dp * k()), tp);
            } else c.drawText(fit(it.title, cr - cl - 24 * dp), cl + 12 * dp, Metro.mid(tp, lc), tp);
            tp.setStrikeThruText(false);
            tp.setTypeface(MetroShade.mono(ms.l)); tp.setTextSize(10 * sd); tp.setColor(it.due && !past && it.kind == HomeData.EVENT ? HomeData.RED : Metro.DIM);   // can't make it: says why
            if (!it.sub.isEmpty()) c.drawText(fit(it.sub, cr - cl - 24 * dp), cl + 12 * dp, Metro.mid(tp, lc + (two ? 36 : 18) * dp * k()), tp);
            Long na = HomeData.slim(it.kind) ? null : newAt.get(HomeSeen.key(it));
            if (na != null) {                                                    // new since the last read: an accent pulse round its card
                float q = (Motion.now() - na) / 1200f;
                if (q >= 1) newAt.remove(HomeSeen.key(it));
                else {
                    r.set(cl, top, cr, top + h); r.inset(-(1 - q) * 4 * dp, -(1 - q) * 4 * dp); cut(r, 9 * dp);
                    p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(Math.max(1f, 2 * dp)); p.setColor(withA(Metro.ACCENT, Math.round(255 * (1 - q)))); c.drawPath(path, p);
                }
            }
            } finally { c.restoreToCount(sc); }
        }
        if (marker >= 0) {                                                      // the dial's hand, scrubbed: a dashed line at that time
            float my = yAt(marker);
            p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(Math.max(1f, dp)); p.setColor(HomeData.ORANGE); p.setPathEffect(ghost);
            c.drawLine(cl, my, w, my, p); p.setPathEffect(null);
            p.setStyle(Paint.Style.FILL);
            c.save(); c.rotate(45, ax + dp / 2, my); c.drawRect(ax - 4 * dp, my - 4 * dp, ax + 5 * dp, my + 5 * dp, p); c.restore();
            tp.setTextAlign(Paint.Align.RIGHT); tp.setTextSize(12 * sd); tp.setTypeface(MetroShade.semi); tp.setColor(HomeData.ORANGE);
            c.drawText(Day.hm(marker), ax - 10 * dp, Metro.mid(tp, my), tp);
            tp.setTypeface(MetroShade.mono(ms.l));
        }
        // NOW
        p.setStyle(Paint.Style.FILL); p.setColor(Metro.ACCENT);
        c.save(); c.rotate(45, ax + dp / 2, nowY); c.drawRect(ax - 5 * dp, nowY - 5 * dp, ax + 6 * dp, nowY + 6 * dp, p); c.restore();
        p.setColor(withA(Metro.ACCENT, 0x80)); c.drawRect(cl, nowY, cl + (w - cl) * Motion.boot(0, 520), nowY + dp, p);   // the NOW line draws out
        tp.setTextAlign(Paint.Align.RIGHT); tp.setTextSize(12 * sd); tp.setTypeface(MetroShade.semi); tp.setColor(Metro.ACCENT);
        c.drawText(Day.hm(now), ax - 10 * dp, Metro.mid(tp, nowY), tp);
        tp.setTextAlign(Paint.Align.LEFT); tp.setTypeface(MetroShade.mono(ms.l)); tp.setTextSize(10 * sd);
        c.drawText(dayLabel(), cl + 4 * dp, nowY - 6 * dp, tp);     // the temperature and the cell are the ticker's (or the view's)
        tp.setTextAlign(Paint.Align.RIGHT); tp.setColor(Metro.DIM);
        c.drawText(dayOff == 0 ? "\u2039 swipe \u203a" : "tap: today", w - 4 * dp, nowY - 6 * dp, tp);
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

    /** a card's outline: a rectangle with two cut corners */
    void cut(RectF q, float k) {
        path.reset();
        path.moveTo(q.left, q.top); path.lineTo(q.right - k, q.top); path.lineTo(q.right, q.top + k);
        path.lineTo(q.right, q.bottom); path.lineTo(q.left + k, q.bottom); path.lineTo(q.left, q.bottom - k); path.close();
    }

    int hit(float y) {
        for (int i = 0; i < items.size(); i++) if (y >= tops[i] - 4 * dp && y < tops[i] + hs[i] + 4 * dp) return i;
        return -1;
    }

    // ================================================================ zoom: the week and the month

    ZoomData.Day[] zoomDays(long gs) {
        HudRenderer.Data d = HudBus.data;
        if (d == null || d.evB == null) return ZoomData.compute(new long[0], new long[0], new boolean[0], new String[0], 0, gs, 42);
        return ZoomData.compute(d.evB, d.evE, d.evAll, d.evT, Math.min(d.evN, d.evB.length), gs, 42);
    }

    void drawZoom(Canvas c) {
        float w = getWidth();
        long now = System.currentTimeMillis(), today = HomeData.dayStart(), gs = ZoomData.gridStart(now);
        ZoomData.Day[] D = zoomDays(gs);
        zoomHits = 0;
        tp.setTypeface(MetroShade.mono(ms.l)); tp.setTextAlign(Paint.Align.LEFT);
        java.text.SimpleDateFormat dn = new java.text.SimpleDateFormat("EEE", Locale.UK), mn = new java.text.SimpleDateFormat("MMMM yyyy", Locale.UK);
        if (zoomLvl == 1) {                                                         // the week: a row for each day, a bar for how busy, the first two events
            long ws0 = ZoomData.weekStart(now);
            tp.setTextSize(11 * sd); tp.setColor(Metro.ACCENT);
            c.drawText("WEEK \u00b7 " + new java.text.SimpleDateFormat("d MMM", Locale.UK).format(new java.util.Date(ws0)).toUpperCase(Locale.UK) + "  \u00b7  PINCH: MONTH  \u00b7  SPREAD: DAY", 4 * dp, 20 * dp, tp);
            for (int i = 0; i < 7; i++) {
                float top = 34 * dp + i * 56 * dp;
                long day = ws0 + i * 86400000L;
                int di = ZoomData.daysBetween(gs, day);
                ZoomData.Day x = di >= 0 && di < D.length ? D[di] : new ZoomData.Day();
                boolean isToday = ZoomData.daysBetween(today, day) == 0;
                p.setStyle(Paint.Style.FILL); p.setColor(isToday ? HomeTimeline.withA(Metro.ACCENT, 0x22) : 0x00000000); c.drawRect(0, top, w, top + 52 * dp, p);
                if (isToday) { p.setColor(Metro.ACCENT); c.drawRect(0, top, 3 * dp, top + 52 * dp, p); }
                tp.setTextSize(12 * sd); tp.setColor(isToday ? Metro.ACCENT : Metro.TEXT);
                c.drawText(dn.format(new java.util.Date(day)).toUpperCase(Locale.UK), 10 * dp, top + 20 * dp, tp);
                tp.setTextSize(10 * sd); tp.setColor(Metro.DIM);
                c.drawText(new java.text.SimpleDateFormat("d MMM", Locale.UK).format(new java.util.Date(day)), 10 * dp, top + 36 * dp, tp);
                float bx = 72 * dp, bw = w - bx - 10 * dp;
                p.setColor(Metro.RULE); c.drawRect(bx, top + 10 * dp, bx + bw, top + 16 * dp, p);
                float f = ZoomData.heat(x);
                p.setColor(HomeData.ORANGE); if (f > 0) c.drawRect(bx, top + 10 * dp, bx + bw * Math.min(1f, x.minutes / 600f > 0 ? x.minutes / 600f : 0.04f), top + 16 * dp, p);
                tp.setTextSize(10 * sd); tp.setColor(Metro.SUB);
                String line = x.events == 0 ? "free" : (x.minutes > 0 ? Math.round(x.minutes / 6f) / 10f + " h" : "all day") + " \u00b7 " + x.events + (x.events == 1 ? " event" : " events");
                c.drawText(line, bx, top + 32 * dp, tp);
                tp.setColor(Metro.DIM);
                StringBuilder t = new StringBuilder(); for (String s0 : x.titles) t.append(t.length() > 0 ? "  \u00b7  " : "").append(s0);
                c.drawText(fit(t.toString(), bw), bx, top + 46 * dp, tp);
                if (zoomHits < 42) { zoomHit[zoomHits] = new RectF(0, top, w, top + 52 * dp); zoomHitDay[zoomHits++] = di; }
            }
        } else {                                                                     // the month: a heat map, a cell for each day
            tp.setTextSize(11 * sd); tp.setColor(Metro.ACCENT);
            c.drawText(mn.format(new java.util.Date(now)).toUpperCase(Locale.UK) + "  \u00b7  SPREAD: WEEK", 4 * dp, 20 * dp, tp);
            float cw = w / 7f, ch = 52 * dp, top0 = 40 * dp;
            String[] wd = {"M", "T", "W", "T", "F", "S", "S"};
            tp.setTextSize(9 * sd); tp.setColor(Metro.DIM); tp.setTextAlign(Paint.Align.CENTER);
            for (int i = 0; i < 7; i++) c.drawText(wd[i], i * cw + cw / 2, 36 * dp, tp);
            java.util.Calendar mk = java.util.Calendar.getInstance(); int thisMonth = mk.get(java.util.Calendar.MONTH);
            for (int i = 0; i < 42; i++) {
                long day = gs + i * 86400000L + 3600000L;
                float cx0 = (i % 7) * cw, cy0 = top0 + (i / 7) * ch;
                mk.setTimeInMillis(day);
                boolean inMonth = mk.get(java.util.Calendar.MONTH) == thisMonth, isToday = ZoomData.daysBetween(today, Spend.dayStart(day)) == 0;
                float f = ZoomData.heat(D[i]);
                RectF q = new RectF(cx0 + 2 * dp, cy0 + 2 * dp, cx0 + cw - 2 * dp, cy0 + ch - 2 * dp);
                p.setStyle(Paint.Style.FILL); p.setColor(HomeTimeline.withA(HomeData.ORANGE, Math.round((inMonth ? 0.10f + 0.7f * f : 0.04f + 0.3f * f) * 255))); if (f > 0 || inMonth) c.drawRect(q, p);
                p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(Math.max(1f, isToday ? 2 * dp : dp)); p.setColor(isToday ? Metro.ACCENT : Metro.RULE); c.drawRect(q, p);
                tp.setTextAlign(Paint.Align.CENTER); tp.setTextSize(12 * sd); tp.setColor(inMonth ? (f > 0.5f ? 0xFF000000 : Metro.TEXT) : Metro.DIM);
                c.drawText(String.valueOf(mk.get(java.util.Calendar.DAY_OF_MONTH)), cx0 + cw / 2, cy0 + 22 * dp, tp);
                if (D[i].events > 0) { tp.setTextSize(9 * sd); tp.setColor(f > 0.5f ? 0xFF000000 : Metro.SUB); c.drawText(D[i].events + (D[i].events == 1 ? " ev" : " ev"), cx0 + cw / 2, cy0 + 38 * dp, tp); }
                if (zoomHits < 42) { zoomHit[zoomHits] = new RectF(cx0, cy0, cx0 + cw, cy0 + ch); zoomHitDay[zoomHits++] = i; }
            }
            tp.setTextAlign(Paint.Align.LEFT);
        }
    }

    /** a tap on a day while zoomed: that day on the timeline when it is within a week of today, else the calendar app at it */
    void zoomTap(float x, float y) {
        long gs = ZoomData.gridStart(System.currentTimeMillis()), today = HomeData.dayStart();
        for (int i = 0; i < zoomHits; i++) if (zoomHit[i] != null && zoomHit[i].contains(x, y)) {
            long day = gs + zoomHitDay[i] * 86400000L;
            int diff = ZoomData.daysBetween(today, Spend.dayStart(day + 3600000L));
            performHapticFeedback(1);
            if (Math.abs(diff) <= 7) { zoomLvl = 0; dayOff = diff; requestLayout(); refresh(true); post(new Runnable() { public void run() { scrollToNow(); } }); }
            else { try { ms.l.startActivity(new android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse("content://com.android.calendar/time/" + (day + 12 * 3600000L))).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)); } catch (Throwable t) { Metro.toast(ms.l, "No calendar app"); } }
            return;
        }
    }

    void setZoom(int lvl) {
        lvl = Math.max(0, Math.min(2, lvl));
        if (lvl == zoomLvl) return;
        zoomLvl = lvl; performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS);
        if (own != null) own.scrollTo(0, 0);
        requestLayout(); invalidate();
        if (lvl == 0) { refresh(true); post(new Runnable() { public void run() { scrollToNow(); } }); }
    }

    boolean held;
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
        HomeMenu.card(ms, HomeTimeline.this, items.get(i));
    } };

    /** the time at a height on the axis (the inverse of yAt): between the cards either side of it, in proportion; past the last card a minute for each dp */
    long timeAtY(float y) {
        long day0 = HomeData.dayStart() + dayOff * 86400000L;
        float prevY = 10 * dp + stripH(); long prevT = day0;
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
        return Math.min(t, day0 + 86400000L - 15 * 60000L);
    }

    @Override public boolean onTouchEvent(MotionEvent e) {
        if (sgd == null) sgd = new android.view.ScaleGestureDetector(ms.l, new android.view.ScaleGestureDetector.SimpleOnScaleGestureListener() {
            @Override public boolean onScale(android.view.ScaleGestureDetector d) { zoomAcc *= d.getScaleFactor(); return true; }
            @Override public boolean onScaleBegin(android.view.ScaleGestureDetector d) { zoomAcc = 1f; return true; }
            @Override public void onScaleEnd(android.view.ScaleGestureDetector d) {
                if (zoomAcc < 0.78f) setZoom(zoomLvl + 1);                         // fingers together: out, to the week and the month
                else if (zoomAcc > 1.28f) setZoom(zoomLvl - 1);                    // apart: back in
                zoomAcc = 1f;
            }
        });
        sgd.onTouchEvent(e);
        if (e.getPointerCount() > 1 || sgd.isInProgress()) {                       // a pinch is not a tap, a hold or a swipe
            pinched = true; removeCallbacks(hold); onNow = false; ms.homeBusy = true;
            if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(true);
            return true;
        }
        if (pinched) { if (e.getActionMasked() == MotionEvent.ACTION_UP || e.getActionMasked() == MotionEvent.ACTION_CANCEL) { pinched = false; ms.homeBusy = false; } return true; }
        if (zoomLvl > 0) {                                                          // zoomed out: a tap on a day
            if (e.getActionMasked() == MotionEvent.ACTION_DOWN) { x0 = e.getX(); y0 = e.getY(); }
            else if (e.getActionMasked() == MotionEvent.ACTION_UP && Math.hypot(e.getX() - x0, e.getY() - y0) <= ViewConfiguration.get(getContext()).getScaledTouchSlop()) zoomTap(e.getX(), e.getY());
            return true;
        }
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                x0 = e.getX(); y0 = e.getY(); held = false;
                onNow = Math.abs(y0 - nowY) < 22 * dp;
                if (!onNow) postDelayed(hold, ViewConfiguration.getLongPressTimeout());
                if (onNow) { ms.homeBusy = true; if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(true); }   // the page leaves this swipe alone
                return true;
            case MotionEvent.ACTION_MOVE:
                if (Math.hypot(e.getX() - x0, e.getY() - y0) > ViewConfiguration.get(getContext()).getScaledTouchSlop()) removeCallbacks(hold);
                return true;
            case MotionEvent.ACTION_CANCEL: removeCallbacks(hold); onNow = false; ms.homeBusy = false; return true;
            case MotionEvent.ACTION_UP: {
                removeCallbacks(hold);
                if (held) return true;
                float dx = e.getX() - x0, dy = e.getY() - y0, slop = ViewConfiguration.get(getContext()).getScaledTouchSlop();
                if (!onNow && Math.hypot(dx, dy) <= slop && tapWeek(x0, y0)) return true;   // the FOCUS view's week strip
                if (onNow) {                                                              // the NOW line: a swipe steps the day, a tap comes back to now
                    onNow = false; ms.homeBusy = false;
                    if (Math.abs(dx) > 50 * dp && Math.abs(dx) > 1.5f * Math.abs(dy)) { stepDay(dx < 0 ? 1 : -1); return true; }
                    if (Math.hypot(dx, dy) <= slop) { if (dayOff != 0) { dayOff = 0; refresh(true); } scrollToNow(); }
                    return true;
                }
                int i = hit(y0);
                if (dx < -60 * dp && Math.abs(dx) > 1.5f * Math.abs(dy)) {                 // swiped to the left: clear it
                    if (i >= 0 && items.get(i).clear != null) { items.get(i).clear.run(); performHapticFeedback(1); postDelayed(new Runnable() { public void run() { refresh(true); } }, 500); }
                    return true;
                }
                if (Math.hypot(dx, dy) > slop) return true;
                if (i >= 0 && items.get(i).open != null) { performHapticFeedback(1); MetroFx.sound(getContext(), MetroFx.TICK); items.get(i).open.run(); }
                return true;
            }
            default: return true;
        }
    }

    @Override boolean emptyAt(float x, float y) { return y >= stripH() && hit(y) < 0 && Math.abs(y - nowY) > 22 * dp; }

    /** where a time falls on the axis: between the cards either side of it, in proportion */
    float yAt(long t) {
        int n = items.size();
        float prevY = 10 * dp + stripH(); long prevT = n > 0 ? Math.min(items.get(0).at, t) : t;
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
        marker = HomeData.dayStart() + day * 86400000L + dayMs;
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
