package com.tokyonight.hud.live;

/**
 * How large an event stands on the thread: three hours ahead it is a line like the others, then its place shows, an hour and a half ahead
 * what can be done about it, and in the last twenty minutes it is the largest thing there. It grows by itself, a little with each minute,
 * and folds away once it is over. Also the ring's last hour: when something begins or you have to leave within the hour, the ring turns from
 * the whole day into that hour, with the moment itself on top (pref dlHour). Pure (RipeTest).
 */
final class Ripe {
    private Ripe() { }
    private static final long M = 60000L, H = 3600000L;
    static final int LINE = 0, PLACE = 1, WAYS = 2, NOW = 3;

    static int stage(long at, long now) { long d = at - now; return d > 3 * H ? LINE : d > 90 * M ? PLACE : d > 20 * M || d < 0 ? WAYS : NOW; }

    /** the size of its name, in sp */
    static float size(long at, long now) {
        float m = (at - now) / (float) M;
        return m >= 180 ? 16 : m >= 90 ? 18 + (180 - m) / 90 * 6 : m > 20 || m < 0 ? 24 : 24 + (20 - m) / 20 * 6;
    }

    /** what the ring's hour runs up to: leaving, or the next beginning, within the hour; 0: the whole day. starts: of the timed events */
    static long hour(long leave, long[] starts, long now) {
        long b = 0;
        if (leave > now && leave - now <= H) b = leave;
        for (long s : starts) if (s > now && s - now <= H && (b == 0 || s < b)) b = s;
        return b;
    }

    /** the ring between the day (q 0) and the hour (1): {from, span}, so that now stays where the eye has it on the way */
    static long[] ring(float q, long day, long hour, long now) {
        double s0 = 86400000.0, s1 = H, span = Math.exp(Math.log(s0) * (1 - q) + Math.log(s1) * q), f0 = (now - day) / s0, f1 = (now - (hour - H)) / s1;
        return new long[]{now - Math.round(((1 - q) * f0 + q * f1) * span), Math.round(span)};
    }
}
