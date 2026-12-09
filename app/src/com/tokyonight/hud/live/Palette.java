package com.tokyonight.hud.live;

import android.content.Context;

/**
 * The colours the maps and tiles share.
 *
 *   map ramps   (pref mapPal) low ground to high, five stops each: Night (storm blue to pale moonlight), Moss (deep
 *               teal through green to sand), Dusk (violet through rose to amber), Accent (the accent, dark to light), Mono (slate, one hue; the default).
 *               Contours, relief, the halftone dots and the lock screen's ridgelines take their colour from the
 *               height on the ramp, so valleys and summits read apart at a glance.
 *   tiles       (pref msTilePal) Tokyo Night: an app's icon colour moved to the nearest palette colour by hue, greys
 *               to slate or pale, so a screen of tiles is one family instead of every brand's own shade; App colours:
 *               the icon's colour as it is.
 */
final class Palette {
    private Palette() { }

    static final int NIGHT = 0, MOSS = 1, DUSK = 2, ACCENT = 3, MONO = 4;
    static final String[] MAP_NAMES = {"Night", "Moss", "Dusk", "Accent", "Mono"};
    static final int[][] RAMPS = {
            {0xFF1F2335, 0xFF3D59A1, 0xFF7AA2F7, 0xFF7DCFFF, 0xFFC0CAF5},
            {0xFF1A2B32, 0xFF41A6B5, 0xFF73DACA, 0xFF9ECE6A, 0xFFE0AF68},
            {0xFF24203A, 0xFF9D7CD8, 0xFFF7768E, 0xFFFF9E64, 0xFFE0AF68},
            null,
            {0xFF3B4261, 0xFF565F89, 0xFF737AA2, 0xFFA9B1D6, 0xFFC0CAF5},   // Mono: Tokyo Night's slate, one hue from dark to pale
    };

    static int mapPal(Context c) { int p = Prefs.of(c).getInt("mapPal", MONO); return p < 0 || p >= RAMPS.length ? MONO : p; }

    /** the ramp's colour at t (0 the lowest ground, 1 the highest), opaque */
    static int ramp(int pal, float t, int accent) {
        int[] st = pal >= 0 && pal < RAMPS.length && RAMPS[pal] != null ? RAMPS[pal] : accentRamp(accent);
        float x = Math.max(0, Math.min(1, t)) * (st.length - 1);
        int i = Math.min(st.length - 2, (int) x);
        return mix(st[i], st[i + 1], x - i);
    }

    static int[] accentRamp(int a) { return new int[]{mix(0xFF000000, a, 0.25f), mix(0xFF000000, a, 0.6f), a | 0xFF000000, mix(a, 0xFFFFFFFF, 0.3f), mix(a, 0xFFFFFFFF, 0.6f)}; }

    /** a to b by f (0..1), opaque */
    static int mix(int a, int b, float f) {
        f = Math.max(0, Math.min(1, f));
        int r = Math.round(((a >> 16) & 0xFF) + (((b >> 16) & 0xFF) - ((a >> 16) & 0xFF)) * f);
        int g = Math.round(((a >> 8) & 0xFF) + (((b >> 8) & 0xFF) - ((a >> 8) & 0xFF)) * f);
        int bl = Math.round((a & 0xFF) + ((b & 0xFF) - (a & 0xFF)) * f);
        return 0xFF000000 | (r << 16) | (g << 8) | bl;
    }

    /** a colour with its alpha set (0..255) */
    static int alpha(int col, int a) { return (col & 0x00FFFFFF) | (Math.max(0, Math.min(255, a)) << 24); }

    // ---- tiles
    /** the colours a tile can take: red, orange, yellow, green, teal, cyan, blue, violet */
    static final int[] TILE = {0xFFF7768E, 0xFFFF9E64, 0xFFE0AF68, 0xFF9ECE6A, 0xFF73DACA, 0xFF7DCFFF, 0xFF7AA2F7, 0xFFBB9AF7};
    static final int SLATE = 0xFF565F89, PALE = 0xFFA9B1D6, DEEP = 0xFF3D59A1;

    static boolean harmonise(Context c) { return Prefs.of(c).getInt("msTilePal", 0) == 0; }

    /** an app's colour for its tile: the nearest palette colour (pref msTilePal 0), or as it is (1); 0 stays 0 */
    static int tile(Context c, int col) { return col == 0 || col == Metro.TILE_BG || !harmonise(c) ? col : nearest(col); }

    /** {hue 0..360, saturation 0..1, value 0..1} (android.graphics.Color's, without the framework) */
    static void hsv(int col, float[] o) {
        float r = ((col >> 16) & 0xFF) / 255f, g = ((col >> 8) & 0xFF) / 255f, b = (col & 0xFF) / 255f;
        float mx = Math.max(r, Math.max(g, b)), mn = Math.min(r, Math.min(g, b)), d = mx - mn, hu;
        if (d == 0) hu = 0;
        else if (mx == r) hu = 60 * (((g - b) / d) % 6);
        else if (mx == g) hu = 60 * ((b - r) / d + 2);
        else hu = 60 * ((r - g) / d + 4);
        o[0] = hu < 0 ? hu + 360 : hu; o[1] = mx == 0 ? 0 : d / mx; o[2] = mx;
    }

    /** the hue in OKLab, 0..360: unlike HSV's hue it is even to the eye, so a brand green lands on green, not teal */
    static float okHue(int col) {
        double r = lin(((col >> 16) & 0xFF) / 255.0), g = lin(((col >> 8) & 0xFF) / 255.0), b = lin((col & 0xFF) / 255.0);
        double l = Math.cbrt(0.4122214708 * r + 0.5363325363 * g + 0.0514459929 * b);
        double m = Math.cbrt(0.2119034982 * r + 0.6806995451 * g + 0.1073969566 * b);
        double s = Math.cbrt(0.0883024619 * r + 0.2817188376 * g + 0.6299787005 * b);
        double A = 1.9779984951 * l - 2.4285922050 * m + 0.4505937099 * s, B = 0.0259040371 * l + 0.7827717662 * m - 0.8086757660 * s;
        double h = Math.toDegrees(Math.atan2(B, A));
        return (float) (h < 0 ? h + 360 : h);
    }

    static double lin(double x) { return x <= 0.04045 ? x / 12.92 : Math.pow((x + 0.055) / 1.055, 2.4); }

    static final java.util.Map<Integer, Integer> near = new java.util.concurrent.ConcurrentHashMap<Integer, Integer>();

    /** the palette colour nearest by OKLab hue; greys to slate (dark) or pale (light); dark colours to the palette's deep
     *  blue when bluish, else their hue darkened a third so a near-black icon doesn't come out a bright tile */
    static int nearest(int col) {
        Integer k = near.get(col);
        if (k != null) return k;
        float[] h = new float[3];
        hsv(col, h);
        int out;
        if (h[1] < 0.18f) out = h[2] > 0.6f ? PALE : SLATE;
        else {
            int best = TILE[0]; float bd = 999, hu = okHue(col);
            for (int t : TILE) {
                float d = Math.abs(okHue(t) - hu); d = Math.min(d, 360 - d);
                if (d < bd) { bd = d; best = t; }
            }
            out = h[2] >= 0.4f ? best : best == 0xFF7AA2F7 || best == 0xFF7DCFFF ? DEEP : mix(best, 0xFF000000, 0.33f);
        }
        if (near.size() < 512) near.put(col, out);
        return out;
    }
}
