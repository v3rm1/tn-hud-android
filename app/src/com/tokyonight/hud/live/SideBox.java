package com.tokyonight.hud.live;

import android.content.Context;

import java.util.ArrayList;
import java.util.HashMap;

/**
 * The box right of the dial's rings, the spend box's partner on the other side, that adapts to the active home view:
 *   NOW / WORLD  next departures when a stop is within 450 m and something leaves in the next 45 minutes, else weather
 *                (12-hour temperature line + rain probability bars).
 *   FOCUS        live focus or kitchen timer countdown + 7-day focused-minutes bars and streak.
 *   OPS          live power draw (watts) sparkline + estimated empty/full tick.
 * Dragging across the box scrubs the bars/ticks/hours; tapping opens the relevant page.
 */
final class SideBox {
    private SideBox() { }

    static final int WEATHER = 0, DEPART = 1, FOCUS = 2, OPS = 3;
    static final long AHEAD = 45 * 60000L;

    // recent power-draw samples (watts, positive = discharging, negative = charging) for OPS sparkline
    static final int PWR_CAP = 12;
    static final float[] pwrBuf = new float[PWR_CAP];
    static final long[] pwrAt = new long[PWR_CAP];
    static int pwrN;

    static synchronized void recordPower(float w, boolean charging, long now) {
        if (Float.isNaN(w) || w < 0.01f) return;
        float v = charging ? -w : w;
        if (pwrN > 0 && now - pwrAt[pwrN - 1] < 45000L) { pwrBuf[pwrN - 1] = v; return; }
        if (pwrN < PWR_CAP) { pwrBuf[pwrN] = v; pwrAt[pwrN] = now; pwrN++; }
        else {
            System.arraycopy(pwrBuf, 1, pwrBuf, 0, PWR_CAP - 1);
            System.arraycopy(pwrAt, 1, pwrAt, 0, PWR_CAP - 1);
            pwrBuf[PWR_CAP - 1] = v; pwrAt[PWR_CAP - 1] = now;
        }
    }

    static final class Data {
        int kind;
        // weather: the hours from now
        long[] t = new long[0]; float[] temp = new float[0], pop = new float[0]; float now = Float.NaN, hi = Float.NaN, lo = Float.NaN;
        // departures
        long[] at = new long[0]; String[] line = new String[0], dest = new String[0]; int[] delay = new int[0]; boolean[] live = new boolean[0]; String stop = "";
        // focus: 7-day focus minutes ending today + active timer if any
        int[] fMin = new int[0]; String[] fDay = new String[0]; int fToday, fStreak; long fUntil; String fLabel = "";
        // ops: power sparkline (watts, negative = charging)
        float[] pwr = new float[0]; long[] pwrT = new long[0]; float pwrNow = Float.NaN; int batPct; boolean charging; long etaMs = -1;
        long when;

        int n() {
            if (kind == WEATHER) return temp.length;
            if (kind == DEPART) return at.length;
            if (kind == FOCUS) return fMin.length;
            return pwr.length;
        }

        String sig() {
            StringBuilder b = new StringBuilder().append(kind).append(':');
            if (kind == WEATHER) b.append(Math.round(now)).append(temp.length > 0 ? Math.round(temp[0]) : 0).append(pop.length > 0 ? Math.round(pop[0]) : 0);
            else if (kind == DEPART) for (int i = 0; i < at.length; i++) b.append(at[i] / 60000).append(delay[i]);
            else if (kind == FOCUS) b.append(fToday).append('/').append(fStreak).append('/').append(fUntil / 60000);
            else b.append(batPct).append('/').append(charging ? 1 : 0).append('/').append(Math.round(Float.isNaN(pwrNow) ? 0 : pwrNow * 10)).append('/').append(pwr.length);
            return b.toString();
        }
    }

    /** the index to start from and how many hours to take: from the hour that is under way, up to max, needing at least six */
    static int[] hours(long[] hrT, int len, long now, int max) {
        if (hrT == null || len < 6) return null;
        int i0 = 0;
        while (i0 < len && hrT[i0] + 3600000L <= now) i0++;
        int n = Math.min(max, len - i0);
        return n >= 6 ? new int[]{i0, n} : null;
    }

    /** the departures that leave within AHEAD (a minute late still counts), as indexes into at[], at most max, in order */
    static int[] soon(long[] at, long now, int max) {
        int[] tmp = new int[Math.min(max, at.length)]; int k = 0;
        for (int i = 0; i < at.length && k < tmp.length; i++) if (at[i] >= now - 60000L && at[i] <= now + AHEAD) tmp[k++] = i;
        return java.util.Arrays.copyOf(tmp, k);
    }

    /** where a departure sits along a width, by how far off it is (0 now, the width at AHEAD) */
    static float along(long at, long now, float width) { return Math.max(0f, Math.min(1f, (at - now) / (float) AHEAD)) * width; }

    /** the index of the tick nearest a position (departures) or the column under it; -1 with nothing */
    static int nearest(float[] xs, float x) {
        int b = -1; float bd = 1e9f;
        for (int i = 0; i < xs.length; i++) { float d = Math.abs(xs[i] - x); if (d < bd) { bd = d; b = i; } }
        return b;
    }

    static Data read(Context c, HudRenderer.Data d, long now) { return read(c, d, now, HomeViews.NOW); }

    static Data read(Context c, HudRenderer.Data d, long now, int view) {
        if (d != null && !Float.isNaN(d.pwrW)) recordPower(d.pwrW, d.charging, now);
        if (view == HomeViews.FOCUS) return readFocus(c, now);
        if (view == HomeViews.OPS) return readOps(c, d, now);
        try {
            if (Transit.stop != null && Transit.stopM <= 450 && Transit.deps != null && !Transit.deps.isEmpty()) {
                ArrayList<Transit.Dep> D = new ArrayList<Transit.Dep>(Transit.deps);
                long[] at = new long[D.size()];
                for (int i = 0; i < at.length; i++) at[i] = D.get(i).at;
                int[] ix = soon(at, now, 5);
                if (ix.length > 0) {
                    Data s = new Data(); s.kind = DEPART; s.stop = Transit.stop; s.when = now;
                    s.at = new long[ix.length]; s.line = new String[ix.length]; s.dest = new String[ix.length]; s.delay = new int[ix.length]; s.live = new boolean[ix.length];
                    for (int i = 0; i < ix.length; i++) { Transit.Dep x = D.get(ix[i]); s.at[i] = x.at; s.line[i] = x.line == null ? "" : x.line; s.dest[i] = x.dest == null ? "" : x.dest; s.delay[i] = x.delay; s.live[i] = x.live; }
                    return s;
                }
            }
        } catch (Throwable ignored) { }
        if (d == null || d.hrT == null || d.hrTemp == null) return null;
        int len = Math.min(d.hrT.length, d.hrTemp.length);
        int[] w = hours(d.hrT, len, now, 12);
        if (w == null) return null;
        Data s = new Data(); s.kind = WEATHER; s.when = now;
        s.t = new long[w[1]]; s.temp = new float[w[1]]; s.pop = new float[w[1]];
        for (int i = 0; i < w[1]; i++) { s.t[i] = d.hrT[w[0] + i]; s.temp[i] = d.hrTemp[w[0] + i]; s.pop[i] = d.hrPop != null && w[0] + i < d.hrPop.length ? d.hrPop[w[0] + i] : 0; }
        s.now = Float.isNaN(d.wxTemp) ? s.temp[0] : d.wxTemp; s.hi = d.wxHi; s.lo = d.wxLo;
        return s;
    }

    static Data readFocus(Context c, long now) {
        Data s = new Data(); s.kind = FOCUS; s.when = now;
        s.fMin = new int[7]; s.fDay = new String[7];
        int today = Days.day(now);
        HashMap<Integer, Long> per = FocusTimer.perDay(FocusTimer.sessions(c));
        s.fStreak = FocusTimer.streak(per, today);
        java.text.SimpleDateFormat df = new java.text.SimpleDateFormat("EEE", java.util.Locale.UK);
        long day0 = HomeData.dayStart();
        for (int i = 0; i < 7; i++) {
            int dOff = i - 6;
            Long v = per.get(today + dOff);
            s.fMin[i] = v == null ? 0 : (int) Math.min(999, v);
            s.fDay[i] = df.format(new java.util.Date(day0 + dOff * 86400000L + 43200000L)).toUpperCase(java.util.Locale.UK);
        }
        s.fToday = s.fMin[6];
        if (FocusTimer.running(c)) { s.fUntil = FocusTimer.until(c); s.fLabel = "FOCUS"; }
        else {
            try {
                for (String[] f : Kitchen.cues(c)) {
                    long at = Long.parseLong(f[1]);
                    if (at > now) { s.fUntil = at; s.fLabel = f[3].replaceFirst("^fer#\\d+ ", ""); break; }
                }
            } catch (Throwable ignored) { }
        }
        return s;
    }

    static Data readOps(Context c, HudRenderer.Data d, long now) {
        if (d == null) return null;
        Data s = new Data(); s.kind = OPS; s.when = now;
        s.batPct = d.battery; s.charging = d.charging; s.pwrNow = d.pwrW;
        s.etaMs = d.charging ? d.fullInMs : HomeOne.emptyIn(c, d);
        synchronized (SideBox.class) {
            s.pwr = java.util.Arrays.copyOf(pwrBuf, pwrN);
            s.pwrT = java.util.Arrays.copyOf(pwrAt, pwrN);
        }
        return s;
    }
}
