package com.tokyonight.hud.live;

/** A value on a spring: to() moves it towards its target by the time gone since the last call; k how stiff, d how damped (under 2 sqrt(k) it overshoots). */
final class Spring {
    float v, s; final float k, d; private long at = -1;

    Spring(float v, float k, float d) { this.v = v; this.k = k; this.d = d; }

    void set(float to) { v = to; s = 0; at = -1; }

    /** now in ms; a gap longer than a dropped frame or two counts as one, so a paused view doesn't leap */
    float to(float target, long now) {
        float dt = at < 0 ? 0 : Math.min(0.034f, (now - at) / 1000f); at = now;
        for (int i = 0; i < 4; i++) { float h = dt / 4; s += ((target - v) * k - s * d) * h; v += s * h; }
        if (still(target)) { v = target; s = 0; }
        return v;
    }

    boolean still(float target) { return Math.abs(target - v) < 0.002f && Math.abs(s) < 0.02f; }
}
