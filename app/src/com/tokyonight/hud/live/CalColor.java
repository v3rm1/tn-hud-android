package com.tokyonight.hud.live;

/**
 * Maps any Google Calendar DISPLAY_COLOR ARGB integer to the nearest WCAG-safe Tokyo Night hue
 * so multi-calendar events on the 24h day ring stay distinct and cohesive on pure #000000 OLED.
 */
final class CalColor {
    private CalColor() { }

    static final int[] PALETTE = {
        HomeData.BLUE,    // #7AA2F7
        HomeData.CYAN,    // #7DCFFF
        HomeData.GREEN,   // #9ECE6A
        HomeData.VIOLET,  // #BB9AF7
        HomeData.RED,     // #F7768E
        HomeData.ORANGE,  // #FF9E64
        HomeData.YELLOW,  // #E0AF68
        HudFrame.TEAL     // #73DACA
    };

    static int nearest(int argb) {
        if (argb == 0) return HomeData.ORANGE;
        int r = (argb >> 16) & 0xFF, g = (argb >> 8) & 0xFF, b = argb & 0xFF;
        // neutral gray/white calendar defaults to Tokyo Night Orange
        int mx = Math.max(r, Math.max(g, b)), mn = Math.min(r, Math.min(g, b));
        if (mx - mn < 24) return HomeData.ORANGE;
        int best = HomeData.ORANGE;
        long bestD = Long.MAX_VALUE;
        for (int c : PALETTE) {
            int cr = (c >> 16) & 0xFF, cg = (c >> 8) & 0xFF, cb = c & 0xFF;
            long dr = r - cr, dg = g - cg, db = b - cb;
            long d = dr * dr + dg * dg + db * db;
            if (d < bestD) { bestD = d; best = c; }
        }
        return best;
    }
}
