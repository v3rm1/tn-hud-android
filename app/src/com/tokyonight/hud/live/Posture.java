package com.tokyonight.hud.live;

/**
 * How the phone is held, from gravity: flat on a desk, or on its side (landscape), reads as a "desk" posture where the home rows
 * tighten to 85 % so more fit; in the hand, upright, they keep their size. A posture is taken after it has held for 2 seconds, so a
 * tilt while reaching does not resize the rows. Pure (SituTest).
 */
final class Posture {
    boolean desk; private boolean cand; private long candAt;
    private float gx, gy, gz; private boolean seeded;

    /** feed a gravity (or accelerometer) reading in m/s2 and the time in ms; returns whether the posture is "desk" */
    boolean feed(float x, float y, float z, long t) {
        if (!seeded) { gx = x; gy = y; gz = z; seeded = true; } else { gx += 0.2f * (x - gx); gy += 0.2f * (y - gy); gz += 0.2f * (z - gz); }
        boolean flat = Math.abs(gz) > 8.8f, side = Math.abs(gx) > 7.5f;
        boolean want = flat || side;
        if (want == desk) { cand = want; candAt = t; return desk; }
        if (want != cand) { cand = want; candAt = t; }
        if (t - candAt >= 2000) { desk = want; }
        return desk;
    }

    /** the row scale for a posture */
    static float scale(boolean desk) { return desk ? 0.85f : 1f; }
}
