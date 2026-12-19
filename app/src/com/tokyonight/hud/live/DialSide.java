package com.tokyonight.hud.live;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;

import java.util.Locale;

/**
 * Draws and hit-tests HomeDial's two side boxes: the spend box (left of the rings) and the view-aware SideBox
 * (right of the rings: departures, weather, focus bars/timer, or ops power sparkline).
 */
final class DialSide {
    private DialSide() { }

    /** left of the rings: Spend (NOW), wind/cloud/golden hour (WORLD), tasks & free gap (FOCUS), or activity buckets (OPS) */
    static void drawSpend(HomeDial d, Canvas c, float cx, float cy) {
        d.spBox.setEmpty(); d.spBw = 0;
        LeftBox.Data lb = d.left;
        float dp = d.dp, sd = d.sd;
        float bw = Math.min(d.tw(), cx - 114 * dp), bh = 66 * dp;
        if (lb == null || bw < 60 * dp) return;
        float bq = Motion.boot(500, 300);
        if (bq <= 0) return;
        int sc = bq < 1 ? c.saveLayerAlpha(0, cy - bh / 2 - 4 * dp, bw + 4 * dp, cy + bh / 2 + 4 * dp, Math.round(255 * bq)) : c.save();
        RectF r = d.r; Paint p = d.p; android.text.TextPaint tp = d.tp;
        r.set(0, cy - bh / 2, bw, cy + bh / 2);
        d.spBox.set(r);
        boolean down = d.mode == 9 && !d.moved;
        if (down) r.inset(-3 * dp, -3 * dp);
        d.cut(r, 8 * dp);
        p.setStyle(Paint.Style.FILL); p.setColor(0xFF000000); c.drawPath(d.path, p);
        if (down) { p.setColor(HomeTimeline.withA(Metro.ACCENT, 0x22)); c.drawPath(d.path, p); }
        p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(Math.max(1f, down ? 2 * dp : dp)); p.setColor(HomeTimeline.withA(down ? Metro.ACCENT : Metro.LINE, down ? 0xFF : 0xAA)); c.drawPath(d.path, p);
        float lx = r.left + 9 * dp, inner = r.width() - 14 * dp;
        tp.setTextAlign(Paint.Align.LEFT); tp.setTypeface(MetroShade.mono(d.ms.l));
        if (lb.kind == LeftBox.SPEND && lb.spend != null) {
            Object[] sp = lb.spend;
            tp.setTextSize(10 * sd); tp.setColor(Metro.DIM);
            String[] nt = sp.length > 3 ? (String[]) sp[3] : null;
            int bar = d.spBar >= 0 && d.spBar < 7 && nt != null ? d.spBar : -1;
            String dn = bar < 0 ? null : new java.text.SimpleDateFormat("EEE", Locale.getDefault()).format(new java.util.Date(Spend.weekStart(System.currentTimeMillis()) + bar * 86400000L + 43200000L)).toUpperCase(Locale.getDefault());
            c.drawText(dn != null ? dn : "SPENT", lx, r.top + 7 * dp + tp.getTextSize() * 0.73f, tp);
            tp.setTextSize(11 * sd); tp.setColor(dn != null ? HomeData.ORANGE : Metro.SUB);
            float vy = r.top + 7 * dp + 8 * sd * 0.73f + 6 * dp + 11 * sd * 0.73f;
            String big = dn != null ? nt[bar] : (String) sp[0];
            int dot = big.indexOf(" \u00b7 ");
            c.drawText(Metro.shrink(tp, dot > 0 ? big.substring(0, dot) : big, inner), lx, vy, tp);
            tp.setTextSize(10 * sd); tp.setColor(Metro.DIM);
            c.drawText(Metro.shrink(tp, (dn != null ? (dot > 0 ? big.substring(dot + 3) : "") : "today " + sp[1]).toUpperCase(Locale.getDefault()), inner), lx, vy + 5 * dp + 8 * sd * 0.73f, tp);
            long[] by = (long[]) sp[2];
            long max = 1; for (long v : by) max = Math.max(max, v);
            int today = (int) ((Spend.dayStart(System.currentTimeMillis()) - Spend.weekStart(System.currentTimeMillis())) / 86400000L);
            float top = vy + 9 * dp + 8 * sd * 0.73f, bot = r.bottom - 7 * dp, gap = 2 * dp, w1 = (inner - 6 * gap) / 7f;
            p.setStyle(Paint.Style.FILL);
            for (int i = 0; i < 7 && bot - top >= 4 * dp; i++) {
                float h = Math.max(dp, (bot - top) * by[i] / (float) max), x = lx + i * (w1 + gap);
                p.setColor(i == bar ? Metro.ACCENT : i == today ? HomeData.ORANGE : HomeTimeline.withA(i < today ? Metro.SUB : Metro.RULE, i < today ? 0x99 : 0xFF));
                c.drawRect(x, bot - h, x + w1, bot, p);
                d.spBx = lx; d.spBw = w1; d.spBg = gap;
            }
        } else {
            int n = lb.n(), ix = d.spBar >= 0 && d.spBar < n ? d.spBar : -1;
            String head, big, sub; int bigCol = Metro.SUB;
            if (lb.kind == LeftBox.WORLD) {
                head = ix >= 0 ? Day.hm(lb.wt[ix]) : "GOLDEN";
                big = ix >= 0 ? Math.round(lb.cloud[ix]) + "%" : (lb.goldAt > 0 ? Day.hm(lb.goldAt) : "--");
                bigCol = ix >= 0 ? HomeData.BLUE : HomeData.YELLOW;
                sub = worldSub(lb, ix);
            } else if (lb.kind == LeftBox.FOCUS) {
                head = ix >= 0 ? Day.hm(lb.gapStart[ix]) : "TASKS";
                big = ix >= 0 ? Ops.dur(lb.gapLen[ix]) : lb.done + "/" + lb.total;
                bigCol = ix >= 0 ? HomeData.GREEN : HomeData.CYAN;
                sub = ix >= 0 ? "FREE GAP" : (lb.nextGapLen > 0 ? "FREE " + Ops.dur(lb.nextGapLen).toUpperCase(Locale.ROOT) : "NO GAPS");
            } else {
                head = ix >= 0 ? String.format(Locale.US, "%02d-%02dH", ix * 3, ix * 3 + 3) : "TODAY";
                big = ix >= 0 ? lb.buckets[ix] + " ev" : (lb.screenMin > 0 ? Ops.dur(lb.screenMin * 60000L) : lb.totalUnlocks + " ev");
                bigCol = HomeData.ORANGE;
                sub = ix >= 0 ? "ACTIVITY" : lb.totalUnlocks + " EVENTS";
            }
            tp.setTextSize(10 * sd); tp.setColor(ix >= 0 ? Metro.ACCENT : Metro.DIM);
            c.drawText(Metro.shrink(tp, head.toUpperCase(Locale.getDefault()), inner), lx, r.top + 7 * dp + tp.getTextSize() * 0.73f, tp);
            tp.setTextSize(11 * sd); tp.setColor(bigCol);
            float vy = r.top + 7 * dp + 8 * sd * 0.73f + 6 * dp + 11 * sd * 0.73f;
            c.drawText(Metro.shrink(tp, big, inner), lx, vy, tp);
            tp.setTextSize(10 * sd); tp.setColor(Metro.DIM);
            c.drawText(Metro.shrink(tp, sub, inner), lx, vy + 5 * dp + 8 * sd * 0.73f, tp);
            float top = vy + 9 * dp + 8 * sd * 0.73f, bot = r.bottom - 7 * dp;
            if (bot - top >= 4 * dp && n > 0) {
                float gap = 2 * dp, w1 = (inner - (n - 1) * gap) / n;
                d.spBx = lx; d.spBw = w1; d.spBg = gap;
                p.setStyle(Paint.Style.FILL);
                float max = 1f;
                if (lb.kind == LeftBox.WORLD) max = 100f;
                else if (lb.kind == LeftBox.FOCUS) for (long v : lb.gapLen) max = Math.max(max, v);
                else for (int v : lb.buckets) max = Math.max(max, v);
                for (int i = 0; i < n; i++) {
                    float val = lb.kind == LeftBox.WORLD ? lb.cloud[i] : lb.kind == LeftBox.FOCUS ? lb.gapLen[i] : lb.buckets[i];
                    float h = Math.max(dp, (bot - top) * val / max), x = lx + i * (w1 + gap);
                    p.setColor(i == ix ? Metro.ACCENT : HomeTimeline.withA(bigCol, 0x99));
                    c.drawRect(x, bot - h, x + w1, bot, p);
                }
            }
        }
        c.restoreToCount(sc);
    }

    static String worldSub(LeftBox.Data lb, int ix) {
        return ix >= 0 ? "RAIN CHANCE" : (lb != null && lb.wind.length > 0 ? String.format(Locale.US, "WIND %.0f M/S", lb.wind[0]) : "SKY");
    }

    /** right of the rings: departures, weather, focus bars/timer, or ops power sparkline */
    static void drawSide(HomeDial d, Canvas c, float cx, float cy) {
        d.sdBox.setEmpty(); d.sdX0 = 0; d.sdW = 0;
        SideBox.Data s = d.side;
        float dp = d.dp, sd = d.sd, W = d.getWidth(), bw = Math.min(d.tw(), cx - 114 * dp), bh = 66 * dp;
        if (s == null || bw < 60 * dp) return;
        float bq = Motion.boot(560, 300);
        if (bq <= 0) return;
        int sc = bq < 1 ? c.saveLayerAlpha(W - bw - 4 * dp, cy - bh / 2 - 4 * dp, W, cy + bh / 2 + 4 * dp, Math.round(255 * bq)) : c.save();
        RectF r = d.r; Paint p = d.p; android.text.TextPaint tp = d.tp;
        r.set(W - bw, cy - bh / 2, W, cy + bh / 2);
        d.sdBox.set(r);
        boolean down = d.mode == 10 && !d.moved;
        if (down) r.inset(-3 * dp, -3 * dp);
        d.cut(r, 8 * dp);
        p.setStyle(Paint.Style.FILL); p.setColor(0xFF000000); c.drawPath(d.path, p);
        if (down) { p.setColor(HomeTimeline.withA(Metro.ACCENT, 0x22)); c.drawPath(d.path, p); }
        p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(Math.max(1f, down ? 2 * dp : dp)); p.setColor(HomeTimeline.withA(down ? Metro.ACCENT : Metro.LINE, down ? 0xFF : 0xAA)); c.drawPath(d.path, p);
        float lx = r.left + 9 * dp, inner = r.width() - 14 * dp;
        int n = s.n(), ix = d.sdIdx >= 0 && d.sdIdx < n ? d.sdIdx : -1;
        String head, big, sub; int bigCol = Metro.SUB;
        long nowT = System.currentTimeMillis();
        if (s.kind == SideBox.WEATHER) {
            head = ix >= 0 ? Day.hm(s.t[ix]) : "WEATHER";
            big = ix >= 0 ? Math.round(s.temp[ix]) + "\u00b0" : Math.round(s.now) + "\u00b0";
            sub = ix >= 0 ? Math.round(s.pop[ix]) + " % RAIN" : (Float.isNaN(s.hi) ? "" : "H " + Math.round(s.hi) + "  L " + Math.round(s.lo));
        } else if (s.kind == SideBox.DEPART) {
            int k = ix >= 0 ? ix : 0;
            long min = Math.max(0, (s.at[k] - nowT + 30000) / 60000);
            head = (s.line[k] + " " + s.dest[k]).trim();
            big = ix >= 0 ? Day.hm(s.at[k]) : min == 0 ? "now" : min + " min";
            bigCol = s.delay[k] > 0 ? HomeData.RED : s.live[k] ? HomeData.GREEN : Metro.SUB;
            StringBuilder b2 = new StringBuilder();
            if (ix >= 0) b2.append(min == 0 ? "NOW" : "IN " + min + " MIN").append(s.delay[k] > 0 ? "  +" + s.delay[k] : "");
            else { b2.append("THEN"); for (int i = 1; i < n && i < 3; i++) b2.append(' ').append(Math.max(0, (s.at[i] - nowT + 30000) / 60000)); if (n == 1) b2.append(" \u2014"); }
            sub = b2.toString();
        } else if (s.kind == SideBox.FOCUS) {
            if (ix >= 0) {
                head = s.fDay[ix]; big = s.fMin[ix] + "m"; bigCol = s.fMin[ix] >= 15 ? HomeData.VIOLET : Metro.SUB;
                sub = ix == 6 ? "TODAY" : (6 - ix) + "D AGO";
            } else if (s.fUntil > nowT) {
                long left = Math.max(1, (s.fUntil - nowT + 30000) / 60000);
                head = s.fLabel.isEmpty() ? "TIMER" : s.fLabel; big = left + " min"; bigCol = HomeData.VIOLET;
                sub = "UNTIL " + Day.hm(s.fUntil);
            } else {
                head = "FOCUS"; big = s.fToday + "m"; bigCol = s.fToday >= 15 ? HomeData.VIOLET : Metro.SUB;
                sub = s.fStreak > 0 ? s.fStreak + "D STREAK" : "TAP: 25 MIN";
            }
        } else { // OPS power draw
            if (ix >= 0) {
                float wv = s.pwr[ix];
                head = Day.hm(s.pwrT[ix]);
                big = String.format(Locale.US, "%s%.1f W", wv < 0 ? "+" : "", Math.abs(wv));
                bigCol = wv < 0 ? HomeData.GREEN : Math.abs(wv) > 5f ? HomeData.RED : HomeData.ORANGE;
                sub = wv < 0 ? "CHARGING" : "DRAIN";
            } else {
                head = s.charging ? "CHARGE" : "POWER";
                big = Float.isNaN(s.pwrNow) ? s.batPct + "%" : String.format(Locale.US, "%.1f W", s.pwrNow);
                bigCol = s.charging ? HomeData.GREEN : s.batPct <= 20 ? HomeData.RED : HomeData.ORANGE;
                sub = s.etaMs > 0 ? (s.charging ? "FULL " : "FLAT ") + Ops.dur(s.etaMs).toUpperCase(Locale.ROOT) : s.batPct + "% CELL";
            }
        }
        tp.setTextAlign(Paint.Align.LEFT); tp.setTypeface(MetroShade.mono(d.ms.l));
        tp.setTextSize(10 * sd); tp.setColor(ix >= 0 ? Metro.ACCENT : Metro.DIM);
        c.drawText(Metro.shrink(tp, head.toUpperCase(Locale.getDefault()), inner), lx, r.top + 7 * dp + tp.getTextSize() * 0.73f, tp);
        tp.setTextSize(11 * sd); tp.setColor(bigCol);
        float vy = r.top + 7 * dp + 8 * sd * 0.73f + 6 * dp + 11 * sd * 0.73f;
        c.drawText(Metro.shrink(tp, big, inner), lx, vy, tp);
        tp.setTextSize(10 * sd); tp.setColor(Metro.DIM);
        c.drawText(Metro.shrink(tp, sub, inner), lx, vy + 5 * dp + 8 * sd * 0.73f, tp);
        float top = vy + 9 * dp + 8 * sd * 0.73f, bot = r.bottom - 7 * dp;
        if (bot - top >= 4 * dp && n > 0) {
            d.sdX0 = lx; d.sdW = inner;
            p.setStyle(Paint.Style.FILL);
            if (s.kind == SideBox.WEATHER) {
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
                d.path.reset();
                for (int i = 0; i < n; i++) {
                    float x = lx + i * col + col / 2, y = bot - (bot - top) * (s.temp[i] - lo) / (hi - lo);
                    if (i == 0) d.path.moveTo(x, y); else d.path.lineTo(x, y);
                }
                c.drawPath(d.path, p);
            } else if (s.kind == SideBox.DEPART) {
                p.setColor(HomeTimeline.withA(Metro.RULE, 0xFF)); c.drawRect(lx, bot - dp, lx + inner, bot, p);
                for (int i = 0; i < n; i++) {
                    float x = lx + SideBox.along(s.at[i], nowT, inner - 2 * dp);
                    p.setColor(i == ix ? Metro.ACCENT : s.delay[i] > 0 ? HomeData.RED : i == 0 ? HomeData.ORANGE : HomeTimeline.withA(Metro.SUB, 0xCC));
                    c.drawRect(x, top + (i == ix || i == 0 ? 0 : 4 * dp), x + 2 * dp, bot, p);
                }
            } else if (s.kind == SideBox.FOCUS) {
                int max = 15; for (int v : s.fMin) max = Math.max(max, v);
                float gap = 2 * dp, w1 = (inner - 6 * gap) / 7f;
                for (int i = 0; i < n; i++) {
                    float h = Math.max(dp, (bot - top) * s.fMin[i] / (float) max), x = lx + i * (w1 + gap);
                    p.setColor(i == ix ? Metro.ACCENT : i == 6 ? HomeData.VIOLET : HomeTimeline.withA(s.fMin[i] >= 15 ? HomeData.VIOLET : Metro.RULE, s.fMin[i] >= 15 ? 0x99 : 0xFF));
                    c.drawRect(x, bot - h, x + w1, bot, p);
                }
            } else { // OPS power sparkline
                float max = 2f; for (float v : s.pwr) max = Math.max(max, Math.abs(v));
                float col = inner / Math.max(1, n);
                for (int i = 0; i < n; i++) {
                    float v = s.pwr[i], h = Math.max(dp, (bot - top) * Math.abs(v) / max), x = lx + i * col;
                    int bc = v < 0 ? HomeData.GREEN : Math.abs(v) > 5f ? HomeData.RED : HomeData.ORANGE;
                    p.setColor(i == ix ? Metro.ACCENT : HomeTimeline.withA(bc, i == n - 1 ? 0xEE : 0x88));
                    c.drawRect(x + dp / 2, bot - h, x + col - dp / 2, bot, p);
                }
            }
        }
        c.restoreToCount(sc);
    }

    /** the bar/hour/tick index under a finger at x */
    static int sideIdxAt(HomeDial d, float x) {
        SideBox.Data s = d.side;
        if (s == null || d.sdW <= 0) return -1;
        int n = s.n();
        if (n == 0) return -1;
        if (s.kind == SideBox.DEPART) {
            float[] xs = new float[n];
            for (int i = 0; i < n; i++) xs[i] = d.sdX0 + SideBox.along(s.at[i], System.currentTimeMillis(), d.sdW - 2 * d.dp);
            return SideBox.nearest(xs, x);
        }
        return Math.max(0, Math.min(n - 1, (int) ((x - d.sdX0) / (d.sdW / n))));
    }

    static boolean open(MetroStart ms, SideBox.Data s) {
        if (s == null) return false;
        if (s.kind == SideBox.DEPART) { ms.tap(MetroStart.K_DEPART, null); return true; }
        if (s.kind == SideBox.WEATHER) { ms.tap(MetroStart.K_WX, null); return true; }
        if (s.kind == SideBox.FOCUS) {
            if (FocusTimer.running(ms.l)) { FocusTimer.finish(ms.l, false); Metro.toast(ms.l, "Focus off"); }
            else { FocusTimer.start(ms.l, 25); Metro.toast(ms.l, "Focus on \u00b7 25 min"); }
            if (ms.homeView != null) ms.homeView.refresh(true);
            return true;
        }
        if (s.kind == SideBox.OPS) { ms.openSys(); return true; }
        return false;
    }

    static String describe(SideBox.Data s) {
        if (s == null) return "";
        if (s.kind == SideBox.WEATHER) return "weather, " + Math.round(s.now) + " degrees, rain chance " + (s.pop.length > 0 ? Math.round(s.pop[0]) : 0) + " percent";
        if (s.kind == SideBox.DEPART) return "next departure " + (s.line.length > 0 ? s.line[0] + " " + s.dest[0] + " at " + Day.hm(s.at[0]) : "");
        if (s.kind == SideBox.FOCUS) return "focus " + s.fToday + " minutes today, streak " + s.fStreak + " days";
        return "power " + (Float.isNaN(s.pwrNow) ? s.batPct + " percent" : String.format(Locale.US, "%.1f watts", s.pwrNow));
    }
}
