package com.tokyonight.hud.live;

import android.content.Context;

import java.util.ArrayList;
import java.util.Locale;

/**
 * The box left of HomeDial's rings, mirroring SideBox on the right by adapting to the active home view:
 *   NOW    this week's spending (Spend.dial: total, today, 7 daily bars)
 *   WORLD  12-hour wind speed & cloud cover bars + golden-hour countdown
 *   FOCUS  today's task completion bar + next free-gap length (DayPlan.gaps)
 *   OPS    today's hourly unlocks / screen-time bars (from Habits/Incidents)
 * Dragging across the box scrubs its bars; tapping opens the corresponding page.
 */
final class LeftBox {
    private LeftBox() { }

    static final int SPEND = 0, WORLD = 1, FOCUS = 2, OPS = 3;

    static final class Data {
        int kind;
        // SPEND (wraps Spend.dial)
        Object[] spend;
        // WORLD: 12h wind/cloud
        long[] wt = new long[0]; float[] wind = new float[0]; float[] cloud = new float[0]; long goldAt = -1;
        // FOCUS: done/open tasks + free gaps
        int done, total; long nextGapStart = -1, nextGapLen; long[] gapStart = new long[0], gapLen = new long[0];
        // OPS: 8x3h buckets of unlocks/incidents today
        int[] buckets = new int[0]; int totalUnlocks; long screenMin;

        int n() {
            if (kind == SPEND) return 7;
            if (kind == WORLD) return wind.length;
            if (kind == FOCUS) return gapStart.length;
            return buckets.length;
        }

        String sig() {
            if (kind == SPEND && spend != null) return "0:" + spend[0] + "/" + spend[1];
            if (kind == WORLD) return "1:" + wind.length + "/" + (wind.length > 0 ? Math.round(wind[0]) : 0) + "/" + (goldAt / 60000);
            if (kind == FOCUS) return "2:" + done + "/" + total + "/" + (nextGapLen / 60000);
            return "3:" + totalUnlocks + "/" + screenMin;
        }
    }

    static Data read(Context c, HudRenderer.Data d, long now, int view) {
        if (view == HomeViews.WORLD) return readWorld(d, now);
        if (view == HomeViews.FOCUS) return readFocus(c, now);
        if (view == HomeViews.OPS) return readOps(c, now);
        try {
            Object[] sp = Spend.dial(c);
            if (sp == null) return null;
            Data x = new Data(); x.kind = SPEND; x.spend = sp; return x;
        } catch (Throwable t) { return null; }
    }

    static Data readWorld(HudRenderer.Data d, long now) {
        if (d == null) return null;
        Data x = new Data(); x.kind = WORLD;
        long[] sn = Ops.sun(d);
        if (sn != null && sn[1] > now) x.goldAt = sn[1] - 50 * 60000L;
        if (d.hrT != null && d.hrPop != null) {
            int[] w = SideBox.hours(d.hrT, Math.min(d.hrT.length, d.hrPop.length), now, 8);
            if (w != null) {
                x.wt = new long[w[1]]; x.wind = new float[w[1]]; x.cloud = new float[w[1]];
                float baseW = Float.isNaN(d.wxWind) ? 0f : d.wxWind;
                for (int i = 0; i < w[1]; i++) {
                    x.wt[i] = d.hrT[w[0] + i];
                    x.cloud[i] = d.hrPop[w[0] + i];
                    x.wind[i] = baseW;
                }
            }
        }
        return x;
    }

    static Data readFocus(Context c, long now) {
        Data x = new Data(); x.kind = FOCUS;
        try {
            for (String[] g : Tasks.all(c)) {
                x.total++;
                if ("1".equals(g[0])) x.done++;
            }
        } catch (Throwable ignored) { }
        try {
            long end = HomeData.dayStart() + 22 * 3600000L;
            if (now < end) {
                ArrayList<HomeData.Item> ev = new ArrayList<HomeData.Item>();
                for (HomeData.Item e : HomeData.events(c)) if (!e.allDay && e.end > e.at) ev.add(e);
                ArrayList<long[]> gs = DayPlan.gaps(ev, now, end);
                int k = Math.min(6, gs.size());
                x.gapStart = new long[k]; x.gapLen = new long[k];
                for (int i = 0; i < k; i++) {
                    x.gapStart[i] = gs.get(i)[0];
                    x.gapLen[i] = gs.get(i)[1] - gs.get(i)[0];
                }
                if (k > 0) { x.nextGapStart = x.gapStart[0]; x.nextGapLen = x.gapLen[0]; }
            }
        } catch (Throwable ignored) { }
        return x;
    }

    static Data readOps(Context c, long now) {
        Data x = new Data(); x.kind = OPS;
        x.buckets = new int[8];                                       // 8 three-hour blocks (00..24)
        long day0 = HomeData.dayStart();
        try {
            for (Object[] o : Incidents.recent(c, 80)) {
                long t = (Long) o[0];
                if (t < day0 || t >= day0 + 86400000L) continue;
                int bi = Math.max(0, Math.min(7, (int) ((t - day0) / (3 * 3600000L))));
                x.buckets[bi]++;
                x.totalUnlocks++;
            }
        } catch (Throwable ignored) { }
        x.screenMin = screenMinToday(c);
        return x;
    }

    static long screenMinToday(Context c) {
        try {
            android.app.usage.UsageStatsManager usm = (android.app.usage.UsageStatsManager) c.getSystemService(Context.USAGE_STATS_SERVICE);
            if (usm == null) return 0;
            long day0 = HomeData.dayStart(), now = System.currentTimeMillis();
            java.util.List<android.app.usage.UsageStats> list = usm.queryUsageStats(android.app.usage.UsageStatsManager.INTERVAL_DAILY, day0, now);
            if (list == null) return 0;
            long sum = 0;
            for (android.app.usage.UsageStats u : list) if (u.getLastTimeUsed() >= day0) sum += u.getTotalTimeInForeground();
            return sum / 60000L;
        } catch (Throwable t) { return 0; }
    }

    static String describe(Data s) {
        if (s == null) return "";
        if (s.kind == SPEND && s.spend != null) return "spent this week " + s.spend[0] + ", today " + s.spend[1];
        if (s.kind == WORLD) return s.goldAt > 0 ? "golden hour at " + Day.hm(s.goldAt) : "sky conditions";
        if (s.kind == FOCUS) return "tasks " + s.done + " of " + s.total + (s.nextGapLen > 0 ? ", next free " + Ops.dur(s.nextGapLen) : "");
        return "activity today, " + s.totalUnlocks + " events" + (s.screenMin > 0 ? ", " + s.screenMin + " minutes screen" : "");
    }

    static boolean open(MetroStart ms, Data s) {
        if (s == null) return false;
        if (s.kind == SPEND) { ms.tap(MetroStart.K_SPEND, null); return true; }
        if (s.kind == WORLD) { ms.tap(MetroStart.K_WX, null); return true; }
        if (s.kind == FOCUS) { Decide.show(ms); return true; }
        if (s.kind == OPS) { try { ms.l.startActivity(new android.content.Intent(ms.l, InsightAct.class)); } catch (Throwable ignored) { } return true; }
        return false;
    }
}
