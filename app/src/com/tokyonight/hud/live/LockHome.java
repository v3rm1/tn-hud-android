package com.tokyonight.hud.live;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;

import java.util.ArrayList;
import java.util.Locale;

/**
 * Home-like Lock Screen layout helpers for MetroLock:
 *   1. Four cut-corner view chips (NOW, WORLD, FOCUS, OPS) in the 4 corners around the lock dial,
 *      tappable without unlocking (H_NOW) to switch the lock screen's live rows & dial context.
 *   2. Left and right cut-corner side boxes flanking the lock dial (view-aware, privacy-safe).
 *   3. Privacy mask helper for lkPrivate (redacting event titles & messages to "BUSY" / "N MESSAGES").
 */
final class LockHome {
    private LockHome() { }

    /** OLED burn-in micro-orbit: imperceptible +/-1.8 dp Lissajous shift every 15 min (pure Java) */
    static float[] orbitPx(long nowMs, float unit) {
        long step = nowMs / (15 * 60000L);
        return new float[]{(float) Math.sin(step * 0.7) * 1.8f * unit, (float) Math.cos(step * 1.1) * 1.5f * unit};
    }

    /** live charging curve ETA: wattage + estimated 80% and 100% clock times (pure Java, testable) */
    static String chargeEta(int pct, boolean charging, float pwrW, long fullInMs, long nowMs) {
        if (!charging || pct < 0) return "";
        StringBuilder b = new StringBuilder();
        float w = Float.isNaN(pwrW) ? 0f : Math.abs(pwrW);
        if (w >= 0.2f) b.append(String.format(Locale.US, "%.1fW", w));
        long msToFull = fullInMs;
        if (msToFull <= 0 && w >= 1.5f && pct < 100) {
            // estimate from ~19.4 Wh S24 Ultra pack with gentle taper above 80%
            double remWh = 19.4 * (100 - pct) / 100.0;
            msToFull = Math.round((remWh / w) * 3600000.0 * (pct < 80 ? 1.15 : 1.35));
        }
        if (msToFull > 0 && pct < 100) {
            if (pct < 80) {
                long ms80 = Math.round(msToFull * ((80.0 - pct) / (100.0 - pct)) * 0.78);
                if (b.length() > 0) b.append(" \u00b7 ");
                b.append("80% ").append(Day.hm(nowMs + ms80));
            }
            if (b.length() > 0) b.append(" \u00b7 ");
            b.append("100% ").append(Day.hm(nowMs + msToFull));
        } else if (pct >= 100) {
            if (b.length() > 0) b.append(" \u00b7 ");
            b.append("FULL");
        }
        return b.toString();
    }

    static String maskRow(String key, String value, boolean priv) {
        if (!priv || value == null) return value;
        if ("chats".equals(key)) return "LOCKED MESSAGES";
        if ("next".equals(key) || "due".equals(key) || "leave".equals(key)) return "BUSY";
        return value;
    }

    static String[] chipValues(Context c, HudRenderer.Data d, ArrayList<HomeData.Item> all, long now) {
        String nowV = "--";
        if (all != null) for (HomeData.Item e : all) {
            if (e.kind == HomeData.EVENT && !e.allDay && e.end > now) { nowV = Day.hm(e.at); break; }
        }
        String worldV = d == null || Float.isNaN(d.wxTemp) ? "--" : Math.round(d.wxTemp) + "\u00b0";
        int openT = 0;
        try { for (String[] g : Tasks.all(c)) if (!"1".equals(g[0])) openT++; } catch (Throwable ignored) { }
        String focusV = FocusTimer.running(c) ? Ops.dur(Math.max(60000L, FocusTimer.until(c) - now)) : openT + " open";
        String opsV = d == null ? "--" : d.battery + "%" + (d.charging ? "+" : "");
        return new String[]{nowV, worldV, focusV, opsV};
    }

    /** draws the 4 corner view chips (NOW, WORLD, FOCUS, OPS) around the lock dial and registers H_NOW tap rects */
    static void drawCornerChips(final MetroLock m, Canvas c, HudRenderer.Data d, float x, float wd, float cy, float R,
                                ArrayList<HomeData.Item> all, long now,
                                ArrayList<RectF> rs, ArrayList<Runnable> op, ArrayList<Integer> ks, ArrayList<String> ky) {
        final Context ctx = m.ctx;
        if (ctx == null) return;
        int cur = HomeViews.of(ctx);
        String[] vals = chipValues(ctx, d, all, now);
        float cw = Math.min(82, (wd - 2 * R) / 2f + 22), ch = 36;
        if (cw < 54) return;
        float[] xs = {x, x + wd - cw, x, x + wd - cw};
        float[] ys = {cy - R - 18, cy - R - 18, cy + R - ch + 18, cy + R - ch + 18};
        Path path = m.path; Paint p = m.p;
        for (int i = 0; i < 4; i++) {
            final int view = i;
            boolean on = i == cur;
            int vCol = HudFrame.viewCol(i);
            float rx = xs[i], ry = ys[i];
            RectF boxR = new RectF(m.u(rx), m.u(ry), m.u(rx + cw), m.u(ry + ch));
            Metro.ncShape(path, boxR.left, boxR.top, boxR.right, boxR.bottom, m.u(6), m.u(2), m.u(8));
            p.setStyle(Paint.Style.FILL);
            p.setColor(0xFF000000); c.drawPath(path, p);
            p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(Math.max(1f, m.u(1f)));
            p.setColor(on ? vCol : MetroLock.LINE); c.drawPath(path, p);
            if (on) HudFrame.drawBrackets(c, p, boxR, m.u(5), m.u(1.6f), vCol);
            p.setStyle(Paint.Style.FILL);
            m.text(c, HomeViews.NAMES[i], rx + 7, ry + 13, 10, m.mono, on ? vCol : MetroLock.DIM, Paint.Align.LEFT, true);
            m.text(c, m.fit(vals[i], 10, m.mono, cw - 12), rx + 7, ry + ch - 7, 10, m.mono, on ? MetroLock.TEXT : MetroLock.SUB, Paint.Align.LEFT, false);
            rs.add(new RectF(m.u(rx), m.u(ry), m.u(rx + cw), m.u(ry + ch)));
            op.add(new Runnable() { public void run() {
                Prefs.of(ctx).edit().putInt("homeSector", view).apply();
                MetroLock.lockWipeAt = android.os.SystemClock.uptimeMillis();
                MetroLock.kickNow();
            } });
            ks.add(MetroLock.H_NOW); ky.add("lv" + i);
        }
    }

    static volatile String sidePeekHead, sidePeekBody;
    static volatile long sidePeekUntil;

    static boolean sidePeekActive() { return sidePeekBody != null && android.os.SystemClock.uptimeMillis() < sidePeekUntil; }

    /** active timed mode tag above lock dial, or "" when none active */
    static String activeModeTag(Context c, long now) {
        if (c == null) return "";
        if (FocusTimer.running(c)) return "FOCUS " + Ops.dur(Math.max(60000L, FocusTimer.until(c) - now)).toUpperCase(Locale.ROOT);
        if (QuietSheet.active(c)) return "QUIET \u2192 " + Day.hm(QuietSheet.until(c));
        if (TravelMode.active(c)) return "TRAVEL MODE";
        if (AwakeTimer.active(c)) return "AWAKE \u2192 " + Day.hm(AwakeTimer.until(c));
        String mode = ModeEngine.active(c);
        if (!mode.isEmpty()) return "MODE \u00b7 " + mode;
        return "";
    }

    /** pre-alarm countdown within 90 min of next alarm, else "" (pure Java, testable) */
    static String preAlarmTag(long alarmAt, long nowMs) {
        if (alarmAt <= nowMs) return "";
        long remMin = (alarmAt - nowMs) / 60000L;
        if (remMin <= 0 || remMin > 90) return "";
        return "ALARM IN " + remMin + "M";
    }

    /** draws left & right telemetry side boxes flanking the lock dial (tappable for 4s centre peek) */
    static void drawSideBoxes(MetroLock m, Canvas c, HudRenderer.Data d, float x, float wd, float cy, float R, long now,
                              ArrayList<RectF> rs, ArrayList<Runnable> op, ArrayList<Integer> ks, ArrayList<String> ky) {
        if (m.ctx == null) return;
        float cx = x + wd / 2f;
        float bw = Math.min(76, (cx - R - 10) - x), bh = 44;
        if (bw < 52) return;
        int v = HomeViews.of(m.ctx);
        String lHead, lVal, rHead, rVal, lDetail, rDetail;
        int lCol = MetroLock.SUB, rCol = MetroLock.SUB;
        if (v == HomeViews.WORLD) {
            long[] sn = Ops.sun(d);
            lHead = "GOLDEN"; lVal = sn != null && sn[1] > now ? Day.hm(sn[1] - 50 * 60000L) : "--"; lCol = HomeData.YELLOW;
            rHead = "WIND"; rVal = d != null && !Float.isNaN(d.wxWind) ? String.format(Locale.US, "%.0f m/s", d.wxWind) : "--"; rCol = HomeData.CYAN;
            lDetail = sn != null ? "SUNSET " + Day.hm(sn[1]) : "NO SOLAR DATA";
            rDetail = d != null && !Float.isNaN(d.wxTemp) ? Math.round(d.wxTemp) + "\u00b0 \u00b7 " + rVal : rVal;
        } else if (v == HomeViews.FOCUS) {
            int done = 0, tot = 0;
            try { for (String[] g : Tasks.all(m.ctx)) { tot++; if ("1".equals(g[0])) done++; } } catch (Throwable ignored) { }
            lHead = "TASKS"; lVal = done + "/" + tot; lCol = HomeData.CYAN;
            rHead = "FOCUS"; rVal = FocusTimer.running(m.ctx) ? Ops.dur(Math.max(60000L, FocusTimer.until(m.ctx) - now)) : "OFF"; rCol = FocusTimer.running(m.ctx) ? HomeData.VIOLET : MetroLock.DIM;
            lDetail = (tot - done) + " OPEN TASKS TODAY";
            rDetail = FocusTimer.running(m.ctx) ? "UNTIL " + Day.hm(FocusTimer.until(m.ctx)) : "FOCUS INACTIVE";
        } else if (v == HomeViews.OPS) {
            lHead = "CELL"; lVal = d == null ? "--" : d.battery + "%"; lCol = d != null && d.charging ? Metro.ACCENT : MetroLock.TEXT;
            rHead = "POWER"; rVal = d != null && !Float.isNaN(d.pwrW) && Math.abs(d.pwrW) >= 0.1f ? String.format(Locale.US, "%.1fW", Math.abs(d.pwrW)) : "--"; rCol = HomeData.ORANGE;
            lDetail = d != null ? chargeEta(d.battery, d.charging, d.pwrW, d.fullInMs, now) : lVal;
            if (lDetail.isEmpty()) lDetail = lVal + " ON BATTERY";
            rDetail = d != null && !Float.isNaN(d.tempC) ? rVal + " \u00b7 " + String.format(Locale.US, "%.0f\u00b0C", d.tempC) : rVal;
        } else {
            lHead = "SKY"; lVal = d != null && !Float.isNaN(d.wxTemp) ? Math.round(d.wxTemp) + "\u00b0" : "--"; lCol = HomeData.BLUE;
            rHead = "CELL"; rVal = d == null ? "--" : d.battery + "%" + (d.charging ? "+" : ""); rCol = d != null && d.charging ? Metro.ACCENT : MetroLock.TEXT;
            lDetail = d != null && !Float.isNaN(d.wxTemp) ? Math.round(d.wxTemp) + "\u00b0 \u00b7 WIND " + (Float.isNaN(d.wxWind) ? "--" : Math.round(d.wxWind) + "m/s") : "NO WEATHER";
            rDetail = d != null && d.charging ? chargeEta(d.battery, true, d.pwrW, d.fullInMs, now) : rVal + " ON BATTERY";
            if (rDetail.isEmpty()) rDetail = rVal;
        }
        drawBox(m, c, x, cy - bh / 2f, bw, bh, lHead, lVal, lCol);
        drawBox(m, c, x + wd - bw, cy - bh / 2f, bw, bh, rHead, rVal, rCol);
        if (rs != null) {
            final String lh = lHead, ld = lDetail, rh = rHead, rd = rDetail;
            rs.add(new RectF(m.u(x), m.u(cy - bh / 2f), m.u(x + bw), m.u(cy + bh / 2f)));
            op.add(new Runnable() { public void run() { sidePeekHead = lh; sidePeekBody = ld; sidePeekUntil = android.os.SystemClock.uptimeMillis() + 4000L; MetroLock.kickNow(); } });
            ks.add(MetroLock.H_NOW); ky.add("sbl");
            rs.add(new RectF(m.u(x + wd - bw), m.u(cy - bh / 2f), m.u(x + wd), m.u(cy + bh / 2f)));
            op.add(new Runnable() { public void run() { sidePeekHead = rh; sidePeekBody = rd; sidePeekUntil = android.os.SystemClock.uptimeMillis() + 4000L; MetroLock.kickNow(); } });
            ks.add(MetroLock.H_NOW); ky.add("sbr");
        }
    }

    private static void drawBox(MetroLock m, Canvas c, float rx, float ry, float bw, float bh, String head, String val, int col) {
        Path path = m.path; Paint p = m.p;
        RectF br = new RectF(m.u(rx), m.u(ry), m.u(rx + bw), m.u(ry + bh));
        Metro.ncShape(path, br.left, br.top, br.right, br.bottom, m.u(6), m.u(2), m.u(8));
        p.setStyle(Paint.Style.FILL); p.setColor(0xFF000000); c.drawPath(path, p);
        p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(Math.max(1f, m.u(1f))); p.setColor(MetroLock.LINE); c.drawPath(path, p);
        HudFrame.drawBrackets(c, p, br, m.u(4), m.u(1.2f), col);
        p.setStyle(Paint.Style.FILL);
        m.text(c, head, rx + 7, ry + 14, 10, m.mono, MetroLock.DIM, Paint.Align.LEFT, true);
        m.text(c, m.fit(val, 11, m.mono, bw - 12), rx + 7, ry + bh - 9, 11, m.mono, col, Paint.Align.LEFT, false);
    }
}
