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
    final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG), tp = new Paint(Paint.ANTI_ALIAS_FLAG);
    final Path path = new Path();
    final RectF r = new RectF();
    final android.graphics.DashPathEffect ghost;
    ArrayList<HomeData.Item> items = new ArrayList<HomeData.Item>();
    float[] tops = new float[0], hs = new float[0];
    float nowY, total;
    String sig = "";
    float x0, y0;

    HomeTimeline(MetroStart ms) {
        super(ms.l);
        this.ms = ms;
        dp = ms.dp; sd = ms.sd;
        tp.setTypeface(MetroShade.mono(ms.l));
        ghost = new android.graphics.DashPathEffect(new float[]{5 * dp, 4 * dp}, 0);
        setClickable(true);
        refresh(true);
    }

    float cardH(HomeData.Item it) { return (HomeData.slim(it.kind) ? 40 : 56) * dp; }

    /** positions of every card and the NOW line; the height they need */
    float layout() {
        int n = items.size();
        tops = new float[n]; hs = new float[n];
        long now = System.currentTimeMillis();
        float y = 10 * dp;
        boolean placed = false;
        for (int i = 0; i < n; i++) {
            HomeData.Item it = items.get(i);
            if (!placed && it.at >= now) { nowY = y + 14 * dp; y += 40 * dp; placed = true; }
            tops[i] = y; hs[i] = cardH(it);
            y += hs[i];
            if (i + 1 < n) y += gap(it.at, items.get(i + 1).at, now);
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
        HudRenderer.Data d = HudBus.data;
        int view = HomeViews.of(ms.l);
        ArrayList<HomeData.Item> L = HomeViews.items(ms.l, ms, d, view);
        long now = System.currentTimeMillis();
        StringBuilder b = new StringBuilder();
        for (HomeData.Item it : L) b.append(it.at / 60000).append('|').append(it.title).append('|').append(it.sub).append('|').append(it.done).append(';');
        b.append(now / 60000).append('#').append(view);
        String s = b.toString();
        if (!force && s.equals(sig)) return;
        sig = s; items = L;
        requestLayout(); invalidate();
    }

    @Override protected void onMeasure(int ws, int hs0) {
        total = layout();
        setMeasuredDimension(MeasureSpec.getSize(ws), Math.round(Math.max(total, 120 * dp)));
    }

    float axisX() { return 70 * dp; }

    @Override protected void onDraw(Canvas c) {
        float w = getWidth(), ax = axisX(), cl = ax + 18 * dp, cr = w - 2 * dp;
        long now = System.currentTimeMillis();
        p.setStyle(Paint.Style.FILL); p.setColor(Metro.RULE); c.drawRect(ax, 0, ax + dp, getHeight(), p);
        for (int i = 0; i < items.size(); i++) {
            HomeData.Item it = items.get(i);
            boolean past = it.at < now - 15 * 60000L;
            float top = tops[i], h = hs[i];
            int col = it.col;
            int a = past ? 0x66 : 0xFF;
            // the marker on the axis and the time
            p.setStyle(Paint.Style.FILL); p.setColor(withA(col, past ? 0x55 : 0xFF));
            c.drawRect(ax - 3 * dp, top + 12 * dp, ax + 4 * dp, top + 19 * dp, p);
            tp.setTextSize(10 * sd); tp.setTextAlign(Paint.Align.RIGHT);
            tp.setColor(withA(past ? Metro.DIM : col, past ? 0x99 : 0xFF));
            c.drawText(Day.hm(it.at), ax - 10 * dp, top + 19 * dp, tp);
            if (HomeData.slim(it.kind)) {                                       // a slim line: no card
                tp.setTextAlign(Paint.Align.LEFT); tp.setTextSize(13 * sd); tp.setTypeface(MetroShade.semi);
                tp.setColor(withA(col, past ? 0x99 : 0xFF));
                c.drawText(it.title, cl + 4 * dp, top + 19 * dp, tp);
                if (!it.sub.isEmpty()) { tp.setTypeface(MetroShade.mono(ms.l)); tp.setTextSize(10 * sd); tp.setColor(Metro.DIM); c.drawText(it.sub, cl + 4 * dp, top + 34 * dp, tp); }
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
            c.drawText(fit(it.title, cr - cl - 24 * dp), cl + 12 * dp, top + 24 * dp, tp);
            tp.setStrikeThruText(false);
            tp.setTypeface(MetroShade.mono(ms.l)); tp.setTextSize(10 * sd); tp.setColor(it.due && !past && it.kind == HomeData.EVENT ? HomeData.RED : Metro.DIM);   // can't make it: says why
            if (!it.sub.isEmpty()) c.drawText(fit(it.sub, cr - cl - 24 * dp), cl + 12 * dp, top + 42 * dp, tp);
        }
        // NOW
        p.setStyle(Paint.Style.FILL); p.setColor(Metro.ACCENT);
        c.save(); c.rotate(45, ax + dp / 2, nowY); c.drawRect(ax - 5 * dp, nowY - 5 * dp, ax + 6 * dp, nowY + 6 * dp, p); c.restore();
        p.setColor(withA(Metro.ACCENT, 0x80)); c.drawRect(cl, nowY, w, nowY + dp, p);
        tp.setTextAlign(Paint.Align.RIGHT); tp.setTextSize(12 * sd); tp.setTypeface(MetroShade.semi); tp.setColor(Metro.ACCENT);
        c.drawText(Day.hm(now), ax - 10 * dp, nowY + 4 * dp, tp);
        tp.setTextAlign(Paint.Align.LEFT); tp.setTypeface(MetroShade.mono(ms.l)); tp.setTextSize(10 * sd);
        HudRenderer.Data d = HudBus.data;
        String st = "NOW" + (d != null && !Float.isNaN(d.wxTemp) ? " · " + Math.round(d.wxTemp) + "°" : "") + (d != null ? " · CELL " + d.battery + "%" : "");
        c.drawText(st, cl + 4 * dp, nowY - 6 * dp, tp);
    }

    static int withA(int col, int a) { return (col & 0x00FFFFFF) | (a << 24); }

    String fit(String s, float w) { return android.text.TextUtils.ellipsize(s, new android.text.TextPaint(tp), w, android.text.TextUtils.TruncateAt.END).toString(); }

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

    @Override public boolean onTouchEvent(MotionEvent e) {
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN: x0 = e.getX(); y0 = e.getY(); return true;
            case MotionEvent.ACTION_UP: {
                float dx = e.getX() - x0, dy = e.getY() - y0, slop = ViewConfiguration.get(getContext()).getScaledTouchSlop();
                int i = hit(y0);
                if (dx < -60 * dp && Math.abs(dx) > 1.5f * Math.abs(dy)) {                 // swiped to the left: clear it
                    if (i >= 0 && items.get(i).clear != null) { items.get(i).clear.run(); performHapticFeedback(1); postDelayed(new Runnable() { public void run() { refresh(true); } }, 500); }
                    return true;
                }
                if (Math.hypot(dx, dy) > slop) return true;
                if (Math.abs(y0 - nowY) < 22 * dp) { scrollToNow(); return true; }
                if (i >= 0 && items.get(i).open != null) { performHapticFeedback(1); items.get(i).open.run(); }
                return true;
            }
            default: return true;
        }
    }

    @Override boolean emptyAt(float x, float y) { return y >= 0 && hit(y) < 0 && Math.abs(y - nowY) > 22 * dp; }

    /** the start page scrolls so that NOW sits a third of the way down */
    @Override void scrollToNow() {
        if (ms.scroll == null) return;
        int y = Math.max(0, Math.round(getTop() + nowY - ms.scroll.getHeight() * 0.28f));
        ms.scroll.smoothScrollTo(0, y);
    }
}
