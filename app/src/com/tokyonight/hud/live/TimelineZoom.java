package com.tokyonight.hud.live;

import android.content.Intent;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.net.Uri;

import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Date;
import java.util.Locale;

/**
 * Week and month zoom views for HomeTimeline (stepped by holding the NOW line or tapping the zoom header).
 */
final class TimelineZoom {
    private TimelineZoom() { }

    static ZoomData.Day[] days(long gs) {
        HudRenderer.Data d = HudBus.data;
        if (d == null || d.evB == null) return ZoomData.compute(new long[0], new long[0], new boolean[0], new String[0], 0, gs, 42);
        return ZoomData.compute(d.evB, d.evE, d.evAll, d.evT, Math.min(d.evN, d.evB.length), gs, 42);
    }

    static void draw(HomeTimeline tl, Canvas c) {
        float w = tl.getWidth(), dp = tl.dp, sd = tl.sd;
        Paint p = tl.p; android.text.TextPaint tp = tl.tp;
        long now = System.currentTimeMillis(), today = HomeData.dayStart(), gs = ZoomData.gridStart(now);
        ZoomData.Day[] D = days(gs);
        tl.zoomHits = 0;
        tp.setTypeface(MetroShade.mono(tl.ms.l)); tp.setTextAlign(Paint.Align.LEFT);
        SimpleDateFormat dn = new SimpleDateFormat("EEE", Locale.UK), mn = new SimpleDateFormat("MMMM yyyy", Locale.UK);
        if (tl.zoomLvl == 1) {
            long ws0 = ZoomData.weekStart(now);
            tp.setTextSize(11 * sd); tp.setColor(Metro.ACCENT);
            c.drawText("WEEK \u00b7 " + new SimpleDateFormat("d MMM", Locale.UK).format(new Date(ws0)).toUpperCase(Locale.UK) + "  \u00b7  TAP HERE: MONTH", 4 * dp, 20 * dp, tp);
            for (int i = 0; i < 7; i++) {
                float top = 34 * dp + i * 56 * dp;
                long day = ws0 + i * 86400000L;
                int di = ZoomData.daysBetween(gs, day);
                ZoomData.Day x = di >= 0 && di < D.length ? D[di] : new ZoomData.Day();
                boolean isToday = ZoomData.daysBetween(today, day) == 0;
                p.setStyle(Paint.Style.FILL);
                if (isToday) { p.setColor(Metro.ACCENT); c.drawRect(0, top, 3 * dp, top + 52 * dp, p); }
                tp.setTextSize(12 * sd); tp.setColor(isToday ? Metro.ACCENT : Metro.TEXT);
                c.drawText(dn.format(new Date(day)).toUpperCase(Locale.UK), 10 * dp, top + 20 * dp, tp);
                tp.setTextSize(10 * sd); tp.setColor(Metro.DIM);
                c.drawText(new SimpleDateFormat("d MMM", Locale.UK).format(new Date(day)), 10 * dp, top + 36 * dp, tp);
                float bx = 72 * dp, bw = w - bx - 10 * dp;
                p.setColor(Metro.RULE); c.drawRect(bx, top + 10 * dp, bx + bw, top + 16 * dp, p);
                float f = ZoomData.heat(x);
                p.setColor(HomeData.ORANGE); if (f > 0) c.drawRect(bx, top + 10 * dp, bx + bw * Math.min(1f, x.minutes / 600f > 0 ? x.minutes / 600f : 0.04f), top + 16 * dp, p);
                tp.setTextSize(10 * sd); tp.setColor(Metro.SUB);
                String line = x.events == 0 ? "free" : (x.minutes > 0 ? Math.round(x.minutes / 6f) / 10f + " h" : "all day") + " \u00b7 " + x.events + (x.events == 1 ? " event" : " events");
                c.drawText(Calm.say(line), bx, top + 32 * dp, tp);
                tp.setColor(Metro.DIM);
                StringBuilder t = new StringBuilder(); for (String s0 : x.titles) t.append(t.length() > 0 ? "  \u00b7  " : "").append(s0);
                c.drawText(Calm.say(tl.fit(t.toString(), bw)), bx, top + 46 * dp, tp);
                if (tl.zoomHits < 42) { tl.zoomHit[tl.zoomHits] = new RectF(0, top, w, top + 52 * dp); tl.zoomHitDay[tl.zoomHits++] = di; }
            }
        } else {
            tp.setTextSize(11 * sd); tp.setColor(Metro.ACCENT);
            c.drawText(mn.format(new Date(now)).toUpperCase(Locale.UK) + "  \u00b7  TAP HERE: DAY", 4 * dp, 20 * dp, tp);
            float cw = w / 7f, ch = 52 * dp, top0 = 40 * dp;
            String[] wd = {"M", "T", "W", "T", "F", "S", "S"};
            tp.setTextSize(10 * sd); tp.setColor(Metro.DIM); tp.setTextAlign(Paint.Align.CENTER);
            for (int i = 0; i < 7; i++) c.drawText(Calm.say(wd[i]), i * cw + cw / 2, 36 * dp, tp);
            Calendar mk = Calendar.getInstance(); int thisMonth = mk.get(Calendar.MONTH);
            for (int i = 0; i < 42; i++) {
                long day = gs + i * 86400000L + 3600000L;
                float cx0 = (i % 7) * cw, cy0 = top0 + (i / 7) * ch;
                mk.setTimeInMillis(day);
                boolean inMonth = mk.get(Calendar.MONTH) == thisMonth, isToday = ZoomData.daysBetween(today, Spend.dayStart(day)) == 0;
                float f = ZoomData.heat(D[i]);
                RectF q = new RectF(cx0 + 2 * dp, cy0 + 2 * dp, cx0 + cw - 2 * dp, cy0 + ch - 2 * dp);
                p.setStyle(Paint.Style.FILL);
                p.setColor(HomeTimeline.withA(HomeData.ORANGE, Math.round((inMonth ? 0.10f + 0.7f * f : 0.04f + 0.3f * f) * 255)));
                if (f > 0 || inMonth) c.drawRect(q, p);
                p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(Math.max(1f, isToday ? 2 * dp : dp)); p.setColor(isToday ? Metro.ACCENT : Metro.RULE); c.drawRect(q, p);
                tp.setTextAlign(Paint.Align.CENTER); tp.setTextSize(12 * sd); tp.setColor(inMonth ? (f > 0.5f ? 0xFF000000 : Metro.TEXT) : Metro.SUB);
                c.drawText(Calm.say(String.valueOf(mk.get(Calendar.DAY_OF_MONTH))), cx0 + cw / 2, cy0 + 22 * dp, tp);
                if (D[i].events > 0) { tp.setTextSize(10 * sd); tp.setColor(f > 0.5f ? 0xFF000000 : Metro.SUB); c.drawText(Calm.say(D[i].events + " ev"), cx0 + cw / 2, cy0 + 38 * dp, tp); }
                if (tl.zoomHits < 42) { tl.zoomHit[tl.zoomHits] = new RectF(cx0, cy0, cx0 + cw, cy0 + ch); tl.zoomHitDay[tl.zoomHits++] = i; }
            }
            tp.setTextAlign(Paint.Align.LEFT);
        }
    }

    static void tap(final HomeTimeline tl, float x, float y) {
        if (y < 34 * tl.dp) { tl.setZoom((tl.zoomLvl + 1) % 3); return; }
        long gs = ZoomData.gridStart(System.currentTimeMillis()), today = HomeData.dayStart();
        for (int i = 0; i < tl.zoomHits; i++) if (tl.zoomHit[i] != null && tl.zoomHit[i].contains(x, y)) {
            long day = gs + tl.zoomHitDay[i] * 86400000L;
            int diff = ZoomData.daysBetween(today, Spend.dayStart(day + 3600000L));
            tl.performHapticFeedback(1);
            if (Math.abs(diff) <= 7) { tl.zoomLvl = 0; tl.dayOff = diff; tl.requestLayout(); tl.refresh(true); tl.post(new Runnable() { public void run() { tl.scrollToNow(); } }); }
            else {
                try {
                    tl.ms.l.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse("content://com.android.calendar/time/" + (day + 12 * 3600000L))).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                } catch (Throwable t) {
                    Metro.toast(tl.ms.l, "No calendar app");
                }
            }
            return;
        }
    }
}
