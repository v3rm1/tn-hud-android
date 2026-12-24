package com.tokyonight.hud.live;

/** A shake: three hard jolts (over 23.5 m/s2 of acceleration) within 1.2 seconds, 120 ms or more apart; then 2 seconds of quiet. Pure (ChordTest). */
final class Shake {
    static final float HARD = 23.5f;
    private long j0, j1, last, quietUntil;

    /** feed an acceleration magnitude (m/s2, gravity included) and the time in ms; true when a shake completes */
    boolean feed(long t, float m) {
        if (t < quietUntil || m < HARD || t - last < 120) return false;
        last = t;
        long first = j0;
        j0 = j1; j1 = t;
        if (first != 0 && t - first <= 1200) { quietUntil = t + 2000; j0 = j1 = 0; return true; }
        return false;
    }
}
