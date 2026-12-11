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
 * The dial home: three rings, the hero in the centre, five tiles round it and, below, the deck of the tile selected. What
 * they show is the view's (HomeViews.prof): NOW the cell, steps and day with the next event; WORLD the temperature, cloud
 * and daylight with the weather; FOCUS the tasks and events done with the next event; OPS the cell, memory and storage with
 * the condition. One thumb does it all: drag round the outer rings and a pointer follows your finger's angle, each tile
 * lighting (a haptic tick) as it passes, the deck below previewing the one pointed at; lift, and that tile stays. Drag
 * into the centre before lifting to cancel. Where the view has a day ring (NOW, FOCUS) the inner ring scrubs time instead;
 * lifting returns to now. A tap on a tile picks it, a tap on the centre opens the hero, a tap on a deck line opens it, a
 * swipe to the left clears it.
 *
 * In the one home (HomeOne) it is the hero only: the rings and the centre, with the four views (NOW, WORLD, FOCUS, OPS) as
 * chips in the corners, each with one live number, in place of the tiles and the deck. Dragging round the outer rings or
 * tapping a chip switches the whole home to that view; holding the centre starts Ask listening; scrubbing the day ring
 * tells the timeline and the dock (scrub), which follow the hand; the dock's filter dims the events on the ring that
 * don't match.
 */
final class HomeDial extends HomeView {
    final MetroStart ms;
    final float dp, sd;
    final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG), tp = new Paint(Paint.ANTI_ALIAS_FLAG);
    final Path path = new Path();
    final RectF r = new RectF();
    HomeViews.Prof prof = new HomeViews.Prof();
    ArrayList<HomeData.Item> events = new ArrayList<HomeData.Item>();
    int sel, point = -1, mode;                                    // selected tile, the one pointed at, the gesture (0 none, 1 select, 2 scrub, 3 tile, 4 centre, 5 deck)
    int shownView = -1;
    float ptr, x0, y0;
    long scrubAt = -1;                                           // the time scrubbed to (ms of the day), or -1 for now
    int scrubDay, lastQ = -1;                                    // past midnight on the ring: tomorrow (1), yesterday (-1), up to a week
    ArrayList<HomeData.Item> offEvents;                          // that day's events while scrubbing another day

    ArrayList<HomeData.Item> ringEvents() { return scrubDay != 0 && offEvents != null ? offEvents : events; }

    String dayWord() {
        if (scrubDay == 0) return "SCRUB";
        if (scrubDay == 1) return "TOMORROW";
        if (scrubDay == -1) return "YESTERDAY";
        return new java.text.SimpleDateFormat("EEE d MMM", Locale.UK).format(new java.util.Date(HomeData.dayStart() + scrubDay * 86400000L)).toUpperCase(Locale.ROOT);
    }
    int lastTick = -1;
    boolean moved, cancelled;
    String sig = "";
    final ArrayList<float[]> lines = new ArrayList<float[]>();   // deck lines: {top, bottom, index}
    final float[] tx = new float[5], ty = new float[5];
    final boolean one;                                           // the one home's hero: four view chips, no deck
    String[] lens = new String[4];                               // the chips' live numbers (one home)
    String filter = "";                                          // the dock's filter (one home): events not matching are dimmed
    interface Scrub { void at(long dayMs, int day); }            // the time scrubbed to (ms of the day, the day from today), or -1 on lifting
    Scrub scrubL;
    final Motion.Ease[] ringE = {new Motion.Ease(600), new Motion.Ease(600), new Motion.Ease(600)};   // the rings ease to new values
    final Motion.Changes chg = new Motion.Changes();             // a tile's value that changed decodes and flashes
    boolean centreLong;
    final Runnable centreHold = new Runnable() { public void run() {
        if (mode != 4 || moved) return;
        centreLong = true; performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
        try { ms.l.startActivity(AskAct.open(ms.l, "listen", null)); } catch (Throwable ignored) { }
    } };

    HomeDial(MetroStart ms) { this(ms, false); }

    HomeDial(MetroStart ms, boolean one) {
        super(ms.l);
        this.ms = ms;
        this.one = one;
        dp = ms.dp; sd = ms.sd;
        tp.setTypeface(MetroShade.mono(ms.l));
        sel = Math.max(0, Math.min(4, Prefs.of(ms.l).getInt("dialSel", 1)));
        setClickable(true);
        refresh(true);
    }

    float cx() { return getWidth() / 2f; }
    float cy() { return (one ? 128 : 160) * dp; }
    float tw() { return (one ? 88 : 84) * dp; }
    float th() { return 40 * dp; }
    float dialH() { return (one ? 256 : 284) * dp; }
    int n() { return one ? 4 : 5; }

    /** the tiles' positions: the first above the dial, the second and fourth on the left, the third and fifth on the right */
    void place() {
        float w = getWidth(), tw = tw();
        if (one) {                                               // the four views in the corners: NOW, WORLD above, FOCUS, OPS below
            tx[0] = 0; ty[0] = 4 * dp; tx[1] = w - tw; ty[1] = 4 * dp;
            tx[2] = 0; ty[2] = dialH() - th() - 4 * dp; tx[3] = w - tw; ty[3] = ty[2];
            return;
        }
        tx[0] = (w - tw) / 2; ty[0] = 4 * dp;
        tx[1] = 0; ty[1] = 54 * dp;
        tx[2] = w - tw; ty[2] = 54 * dp;
        tx[3] = 0; ty[3] = 188 * dp;
        tx[4] = w - tw; ty[4] = 188 * dp;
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
        String[] lv = one ? HomeOne.lensVals(ms.l, ms, d) : lens;
        if (one) { sel = view; for (String x : lv) b.append(x).append('|'); }
        b.append(System.currentTimeMillis() / 60000).append(sel);
        String s = b.toString();
        if (!force && s.equals(sig)) return;
        sig = s; prof = pr; events = E; lens = lv;
        for (int i = 0; i < n(); i++) chg.see("t" + i, one ? lv[i] : pr.vals[i]);
        chg.done();
        if (view != shownView) { shownView = view; scrubAt = -1; }
        requestLayout(); invalidate();
    }

    int shownSector() { return mode == 1 && point >= 0 ? point : sel; }

    // ================================================================ drawing

    @Override protected void onMeasure(int ws, int hs0) {
        if (one) { setMeasuredDimension(MeasureSpec.getSize(ws), Math.round(dialH())); return; }
        int most = 1;
        for (ArrayList<Object[]> dk : prof.decks) most = Math.max(most, Math.min(6, dk.size()));
        setMeasuredDimension(MeasureSpec.getSize(ws), Math.round(dialH() + 34 * dp + most * 34 * dp + 24 * dp));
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
        for (int i = 0; i < 5 && !one; i++) {
            p.setColor(i == pick ? HomeTimeline.withA(f.edges[i], 0xE0) : Metro.LINE);
            float tcx = tx[i] + tw() / 2, tcy = ty[i] + th() / 2;
            float a = (float) Math.toDegrees(Math.atan2(tcx - cx, -(tcy - cy)));
            c.drawLine(px(a, 104 * dp), py(a, 104 * dp), i == 0 ? tcx : (i % 2 == 1 ? tx[i] + tw() : tx[i]), i == 0 ? ty[i] + th() : tcy, p);
        }
        // the rings
        // (the boot: each ring sweeps in from midnight, a little after the one outside it)
        ring(c, 100 * dp, Metro.RULE, f.ringCol[0], 360 * ringE[0].get(f.ring[0]) * Motion.boot(0, 650), 8 * dp);
        ring(c, 84 * dp, Metro.RULE, f.ringCol[1], 360 * ringE[1].get(f.ring[1]) * Motion.boot(80, 650), 8 * dp);
        ring(c, 68 * dp, Metro.RULE, f.ringCol[2], 360 * ringE[2].get(f.ring[2]) * Motion.boot(160, 650), 8 * dp);
        float sweep = Motion.boot(160, 650) * 360f;
        if (f.scrub) {
            for (HomeData.Item e : scrubAt >= 0 ? ringEvents() : events) {    // the events on the day ring (the scrubbed day's)
                float a = dayMinutes(e.at) / 1440f * 360f;
                if (a > sweep) continue;                                           // not swept in yet
                r.set(cx - 68 * dp, cy - 68 * dp, cx + 68 * dp, cy + 68 * dp);
                p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(8 * dp); p.setColor(HomeData.ORANGE);
                if (!filter.isEmpty() && !(e.title + " " + e.sub).toLowerCase(Locale.getDefault()).contains(filter)) p.setColor(HomeTimeline.withA(HomeData.ORANGE, 0x40));   // the dock's filter
                c.drawArc(r, a - 90, 4f, false, p);
            }
            if (scrubAt >= 0) {                                                    // the scrubbed time on the day ring
                float a = scrubAt / 60000f / 1440f * 360f;
                p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(Math.max(2f, 2 * dp)); p.setColor(Metro.TEXT);
                c.drawLine(px(a, 60 * dp), py(a, 60 * dp), px(a, 76 * dp), py(a, 76 * dp), p);
            }
        }
        if (mode == 1 && !cancelled) {                                         // the pointer on the outer rings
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
        }
        tp.setTypeface(MetroShade.mono(ms.l)); tp.setTextSize(9 * sd); tp.setColor(scrubAt >= 0 && f.scrub ? Metro.ACCENT : f.scrub ? HomeData.ORANGE : f.ringCol[0]);
        c.drawText(android.text.TextUtils.ellipsize(label.toUpperCase(Locale.getDefault()), new android.text.TextPaint(tp), 100 * dp, android.text.TextUtils.TruncateAt.END).toString(), cx, cy - 24 * dp, tp);
        tp.setTypeface(MetroShade.light); tp.setTextSize((big.length() > 5 ? 26 : 34) * sd); tp.setColor(Metro.TEXT);
        c.drawText(scrubAt >= 0 ? big : Motion.decode(big, Motion.boot(120, 520)), cx, cy + 12 * dp, tp);
        tp.setTypeface(MetroShade.mono(ms.l)); tp.setTextSize(9 * sd); tp.setColor(Metro.DIM);
        c.drawText(android.text.TextUtils.ellipsize(sub.toUpperCase(Locale.getDefault()), new android.text.TextPaint(tp), 100 * dp, android.text.TextUtils.TruncateAt.END).toString(), cx, cy + 30 * dp, tp);
        // the five tiles (the one home: the four view chips)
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
            int edge = one ? (on || pointed ? Metro.ACCENT : Metro.LINE) : f.edges[i];
            p.setStyle(Paint.Style.FILL); p.setColor(on || pointed ? HomeTimeline.withA(edge, 0x22) : 0xFF000000); c.drawPath(path, p);
            p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(Math.max(1f, on || pointed ? 2 * dp : dp)); p.setColor(HomeTimeline.withA(edge, on || pointed ? 0xFF : mode == 1 ? 0x55 : 0xAA)); c.drawPath(path, p);
            tp.setTextAlign(Paint.Align.LEFT); tp.setTypeface(MetroShade.mono(ms.l)); tp.setTextSize(8 * sd); tp.setColor(HomeTimeline.withA(edge, 0xFF));
            if (one && !on && !pointed) tp.setColor(Metro.DIM);
            c.drawText(one ? HomeViews.NAMES[i] : f.keys[i], r.left + 9 * dp, r.top + 15 * dp, tp);
            String val = one ? lens[i] : f.vals[i];
            tp.setTypeface(one ? MetroShade.mono(ms.l) : MetroShade.light); tp.setTextSize((one ? 11 : 14) * sd);
            tp.setColor(one ? (on ? Metro.ACCENT : Metro.SUB) : f.cols[i] == 0 ? Metro.TEXT : f.cols[i]);
            c.drawText(android.text.TextUtils.ellipsize(val == null ? "--" : Motion.decode(val, Math.min(bq, cq)), new android.text.TextPaint(tp), tw() - 14 * dp, android.text.TextUtils.TruncateAt.END).toString(), r.left + 9 * dp, r.top + 33 * dp, tp);
            c.restoreToCount(tsc);
        }
        if (one) return;
        // the deck of the tile selected (or pointed at)
        float y = dialH() + 6 * dp;
        int dkc = HomeTimeline.withA(f.edges[pick], 0xFF);
        p.setStyle(Paint.Style.FILL); p.setColor(dkc); c.drawRect(0, y, 3 * dp, y + 18 * dp, p);
        tp.setTextAlign(Paint.Align.LEFT); tp.setTypeface(MetroShade.mono(ms.l)); tp.setTextSize(10 * sd); tp.setColor(dkc);
        c.drawText(f.heads[pick] == null ? "" : f.heads[pick], 12 * dp, y + 13 * dp, tp);
        y += 30 * dp;
        lines.clear();
        ArrayList<Object[]> dk = f.decks.get(pick);
        for (int i = 0; i < dk.size() && i < 6; i++, y += 34 * dp) {
            Object[] ln = dk.get(i);
            float lq = Motion.boot(380 + i * 50, 260);                              // the deck's lines slide in, one after another
            int dsc = c.saveLayerAlpha(0, y, w, y + 34 * dp, Math.round(255 * lq));
            c.translate((1 - lq) * 18 * dp, 0);
            p.setStyle(Paint.Style.FILL); p.setColor(0xFF12141F); c.drawRect(0, y + 33 * dp, w, y + 34 * dp, p);
            tp.setTextSize(12 * sd); tp.setColor(ln[1] != null ? Metro.TEXT : Metro.SUB);
            c.drawText(android.text.TextUtils.ellipsize((String) ln[0], new android.text.TextPaint(tp), w - 24 * dp, android.text.TextUtils.TruncateAt.END).toString(), 12 * dp, y + 21 * dp, tp);
            c.restoreToCount(dsc);
            lines.add(new float[]{y, y + 34 * dp, i});
        }
    }

    static float dayMinutes(long ms) {
        java.util.Calendar k = java.util.Calendar.getInstance(); k.setTimeInMillis(ms);
        return k.get(java.util.Calendar.HOUR_OF_DAY) * 60 + k.get(java.util.Calendar.MINUTE);
    }

    // ================================================================ touch

    @Override boolean emptyAt(float x, float y) {
        if (y < 0) return false;
        place();
        if (y < dialH()) return tileAt(x, y) < 0 && Math.hypot(x - cx(), y - cy()) > 128 * dp;
        for (float[] z : lines) if (y >= z[0] && y < z[1]) return false;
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
        if (one) { performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK); ms.setHomeView(i); return; }   // the whole home takes that view
        sel = i;
        Prefs.of(ms.l).edit().putInt("dialSel", i).apply();
        performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK);
        requestLayout(); invalidate();
    }

    @Override protected void onDetachedFromWindow() { ms.homeBusy = false; super.onDetachedFromWindow(); }

    void busy(boolean on) { ms.homeBusy = on; if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(on); }

    @Override public boolean onTouchEvent(MotionEvent e) {
        place();
        float x = e.getX(), y = e.getY(), slop = ViewConfiguration.get(getContext()).getScaledTouchSlop();
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN: {
                x0 = x; y0 = y; moved = false; cancelled = false; point = -1; scrubAt = -1; lastTick = -1;
                float rad = (float) Math.hypot(x - cx(), y - cy());
                int ti = y < dialH() ? tileAt(x, y) : -1;
                if (ti >= 0) mode = 3;
                else if (y < dialH() && rad >= (prof.scrub ? 76 : 56) * dp && rad <= 128 * dp) { mode = 1; ptr = angleOf(x, y); point = sectorAt(ptr); busy(true); }
                else if (y < dialH() && prof.scrub && rad >= 52 * dp && rad < 76 * dp) { mode = 2; busy(true); }
                else if (y < dialH() && rad < (prof.scrub ? 52 : 56) * dp) { mode = 4; centreLong = false; if (one) postDelayed(centreHold, ViewConfiguration.getLongPressTimeout()); }
                else mode = 5;
                invalidate();
                return true;
            }
            case MotionEvent.ACTION_MOVE: {
                if (Math.hypot(x - x0, y - y0) > slop) { moved = true; removeCallbacks(centreHold); }
                if (mode == 1) {
                    ptr = angleOf(x, y);
                    float rad = (float) Math.hypot(x - cx(), y - cy());
                    cancelled = rad < (prof.scrub ? 52 : 40) * dp;                  // dragged into the centre: a cancel
                    int pt = cancelled ? -1 : sectorAt(ptr);
                    if (pt != point) { point = pt; if (pt >= 0) performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK); }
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
                removeCallbacks(centreHold);
                if (mode == 2 && scrubL != null) scrubL.at(-1, 0);
                mode = 0; point = -1; scrubAt = -1; scrubDay = 0; lastQ = -1; offEvents = null; busy(false); invalidate();
                return true;
            }
            case MotionEvent.ACTION_UP: {
                int m = mode;
                mode = 0;
                removeCallbacks(centreHold);
                float dx = x - x0, dy = y - y0;
                if (m == 1) {
                    busy(false);
                    int pt = point; boolean can = cancelled; point = -1;
                    if (moved && !can && pt >= 0) pick(pt);
                    else if (!moved) pick(sectorAt(ptr));                          // a tap on the ring: the tile nearest it
                    invalidate();
                } else if (m == 2) {
                    busy(false); scrubAt = -1; scrubDay = 0; lastQ = -1; offEvents = null; invalidate();   // lifting returns to now
                    if (scrubL != null) scrubL.at(-1, 0);
                } else if (m == 3 && !moved) {
                    pick(tileAt(x0, y0));
                } else if (m == 4 && !moved && !centreLong) {
                    if (prof.open != null) { performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK); prof.open.run(); }
                } else if (m == 5) {
                    float[] z = null;
                    for (float[] zz : lines) if (y0 >= zz[0] && y0 < zz[1]) z = zz;
                    if (z != null) {
                        Object[] ln = prof.decks.get(sel).get((int) z[2]);
                        if (dx < -60 * dp && Math.abs(dx) > 1.5f * Math.abs(dy)) {
                            if (ln[2] != null) { ((Runnable) ln[2]).run(); performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK); postDelayed(new Runnable() { public void run() { refresh(true); } }, 500); }
                        } else if (Math.hypot(dx, dy) <= slop && ln[1] != null) { performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK); ((Runnable) ln[1]).run(); }
                    }
                }
                return true;
            }
            default: return true;
        }
    }
}
