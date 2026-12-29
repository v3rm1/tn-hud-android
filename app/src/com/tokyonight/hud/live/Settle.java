package com.tokyonight.hud.live;

/**
 * Where the rows of the day stand, and how they get there. glue: as a typesetter fills a page, the room that is left goes between the rows,
 * more where more time lies between them, so that free hours open up; when not all fit, it is shared out so that the last row in sight ends
 * at the foot of the window instead of being cut. Settling: as the home opens they begin where their times would put them, push each other
 * apart and come to rest at their places. Pure (SettleTest).
 */
final class Settle {
    static final long M = 60000L;

    /** how much a gap between two times may stretch, in dp: none under half an hour, most from four hours on */
    static float stretch(long gap) { float h = gap / (60 * M * 1f); return h <= 0.5f ? 1 : 1 + 15 * (float) Math.min(1, Math.log(h * 2) / Math.log(8)); }

    /** the tops of the rows. h: their heights, may: how much the gap after each may stretch, gap: what it is by nature, room: the window's height from top on; 0: not known */
    static float[] glue(float[] h, float[] may, float gap, float top, float room, float foot) {
        int n = h.length, m = 0; float[] y = new float[n]; float need = 0, soft = 0, r = 0;
        for (int i = 0; i < n; i++) { float a = need + h[i] + (i > 0 ? gap : 0); if (room > 0 && a > room - foot && i > 0) break; need = a; m = i + 1; }
        for (int i = 0; i + 1 < m; i++) soft += may[i];
        if (room > 0 && soft > 0) r = Math.max(0, Math.min(1, (room - foot - need) / soft));
        float at = top;
        for (int i = 0; i < n; i++) { y[i] = at; at += h[i] + gap + (i + 1 < m ? r * may[i] : 0); }
        return y;
    }

    // ---------------------------------------------------------------- coming to rest

    final float[] y, v; private final float[] to, h; private long at = -1;
    /** times: where the rows begin, between the first and the last place */
    Settle(float[] to, float[] h, long[] times) {
        int n = to.length; this.to = to; this.h = h; y = new float[n]; v = new float[n];
        long a = Long.MAX_VALUE, b = Long.MIN_VALUE; for (long t : times) { a = Math.min(a, t); b = Math.max(b, t); }
        for (int i = 0; i < n; i++) y[i] = b == a ? to[i] : to[0] + (to[n - 1] - to[0]) * (times[i] - a) / (float) (b - a);
        for (int i = 0; i < n; i++) y[i] = to[i] + (y[i] - to[i]) * 0.45f;                       // half the way there already: it is a hint, no show
    }
    boolean of(float[] places) { return places == to; }

    /** on to now (ms); false when all are at rest */
    boolean step(long now) {
        float dt = at < 0 ? 0.016f : Math.min(0.034f, (now - at) / 1000f); at = now;
        for (int s = 0; s < 4; s++) {
            float q = dt / 4; float[] f = new float[y.length];
            for (int i = 0; i < y.length; i++) f[i] = 210 * (to[i] - y[i]) - 24 * v[i];
            for (int i = 0; i + 1 < y.length; i++) { float over = y[i] + h[i] * 0.8f - y[i + 1]; if (over > 0) { f[i] -= 260 * over; f[i + 1] += 260 * over; } }
            for (int i = 0; i < y.length; i++) { v[i] += f[i] * q; y[i] += v[i] * q; }
        }
        boolean moving = false;
        for (int i = 0; i < y.length; i++) moving |= Math.abs(y[i] - to[i]) > 0.5f || Math.abs(v[i]) > 4;
        if (!moving) System.arraycopy(to, 0, y, 0, y.length);
        return moving;
    }
}
