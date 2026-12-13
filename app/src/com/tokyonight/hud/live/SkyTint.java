package com.tokyonight.hud.live;

import android.content.Context;

/**
 * The accent follows the real sky: pink at dawn, teal in the morning, Netwatch cyan at midday, amber in the golden hour, blue at dusk, violet at night,
 * and a flat grey-blue under a thick overcast by day. The colour comes from the sun's height and whether it is rising or setting (Astro) and the cloud
 * cover now (the weather read), blended between the key colours; Metro.loadAccent mixes it into the accent at 65 %, under the album colour and the
 * situation's colour (a low battery stays red). Setting msSky, default on, in Settings under Look. tick() is called with the other situation checks
 * (Compose.tick) and returns whether the colour moved enough to be worth a redraw. The colour arithmetic is plain (tested).
 */
final class SkyTint {
    private SkyTint() { }

    static volatile int cur;                                     // 0 until the first reading
    static volatile int preview;                                 // non-zero while scrubbing WORLD ring (24h sky preview)
    static final float MIX = 0.65f;

    // sun height (degrees) and the colour at that height: dawn side and dusk side differ round the horizon
    static final double[] ALT = {-18, -10, -4, 0, 6, 15, 30, 90};
    static final int[] MORNING = {0xFFBB9AF7, 0xFF9D7CD8, 0xFFF7768E, 0xFFFF9E64, 0xFF73DACA, 0xFF7DCFFF, 0xFF7DCFFF, 0xFF7DCFFF};
    static final int[] EVENING = {0xFFBB9AF7, 0xFF9D7CD8, 0xFF7AA2F7, 0xFFE0AF68, 0xFFFF9E64, 0xFFE0AF68, 0xFF7DCFFF, 0xFF7DCFFF};
    static final int OVERCAST = 0xFFA9B1D6;

    static int blend(int a, int b, float t) {
        t = Math.max(0f, Math.min(1f, t));
        int ar = (a >> 16) & 255, ag = (a >> 8) & 255, ab = a & 255, br = (b >> 16) & 255, bg = (b >> 8) & 255, bb = b & 255;
        return 0xFF000000 | (Math.round(ar + (br - ar) * t) << 16) | (Math.round(ag + (bg - ag) * t) << 8) | Math.round(ab + (bb - ab) * t);
    }

    /** the sky's colour for a sun height, side and cloud cover (percent, NaN for unknown) */
    static int colour(double alt, boolean rising, double cloud) {
        int[] K = rising ? MORNING : EVENING;
        int c;
        if (alt <= ALT[0]) c = K[0];
        else if (alt >= ALT[ALT.length - 1]) c = K[K.length - 1];
        else {
            int i = 0; while (alt > ALT[i + 1]) i++;
            c = blend(K[i], K[i + 1], (float) ((alt - ALT[i]) / (ALT[i + 1] - ALT[i])));
        }
        if (!Double.isNaN(cloud) && cloud > 60 && alt > 0) c = blend(c, OVERCAST, (float) Math.min(0.8, (cloud - 60) / 40.0 * 0.8));   // a thick overcast takes the colour out of the day
        return c;
    }

    static int distance(int a, int b) { return Math.abs(((a >> 16) & 255) - ((b >> 16) & 255)) + Math.abs(((a >> 8) & 255) - ((b >> 8) & 255)) + Math.abs((a & 255) - (b & 255)); }

    /** reads the sky; true when the colour moved by more than a few steps (or was switched off) */
    static boolean tick(Context c, HudRenderer.Data d) {
        if (!Prefs.of(c).getBoolean("skyTintOn", true)) { boolean was = cur != 0; cur = 0; return was; }
        if (d == null || Double.isNaN(d.obsLat) || Double.isNaN(d.obsLon)) return false;
        long now = System.currentTimeMillis();
        double alt = Astro.pos(Astro.SUN, now, d.obsLat, d.obsLon)[0], later = Astro.pos(Astro.SUN, now + 600000L, d.obsLat, d.obsLon)[0];
        int col = colour(alt, later > alt, d.cloud);
        if (cur != 0 && distance(col, cur) < 14) return false;
        cur = col;
        return true;
    }
}
