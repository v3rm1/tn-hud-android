package com.tokyonight.hud.live;

import android.content.Context;

import java.util.ArrayList;

/**
 * The box right of the dial's rings, the spend box's partner on the other side, that picks what to show by the situation: the next departures when
 * a stop is within 450 m and something leaves in the next 45 minutes (the line, the minutes, the next few as ticks on a 45-minute axis; a drag across it reads
 * each departure), else the weather (now, the day's high and low, the next twelve hours as a temperature line with the chance of rain as bars under it;
 * a drag across it reads the hour). A tap opens Departures or the weather page. The choosing and the slicing are plain arithmetic (tested); read() takes
 * the data from the sampler and Transit.
 */
final class SideBox {
    private SideBox() { }

    static final int WEATHER = 0, DEPART = 1;
    static final long AHEAD = 45 * 60000L;

    static final class Data {
        int kind;
        // weather: the hours from now
        long[] t = new long[0]; float[] temp = new float[0], pop = new float[0]; float now = Float.NaN, hi = Float.NaN, lo = Float.NaN;
        // departures
        long[] at = new long[0]; String[] line = new String[0], dest = new String[0]; int[] delay = new int[0]; boolean[] live = new boolean[0]; String stop = "";
        long when;                                          // the time the minutes below are counted from

        int n() { return kind == WEATHER ? temp.length : at.length; }
        String sig() {
            StringBuilder b = new StringBuilder().append(kind).append(':');
            if (kind == WEATHER) { b.append(Math.round(now)).append(temp.length > 0 ? Math.round(temp[0]) : 0).append(pop.length > 0 ? Math.round(pop[0]) : 0); }
            else for (int i = 0; i < at.length; i++) b.append(at[i] / 60000).append(delay[i]);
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

    /** the index of the tick nearest a position (departures) or the column under it (weather); -1 with nothing */
    static int nearest(float[] xs, float x) {
        int b = -1; float bd = 1e9f;
        for (int i = 0; i < xs.length; i++) { float d = Math.abs(xs[i] - x); if (d < bd) { bd = d; b = i; } }
        return b;
    }

    static Data read(Context c, HudRenderer.Data d, long now) {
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
}
