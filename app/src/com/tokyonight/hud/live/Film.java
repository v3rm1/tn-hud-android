package com.tokyonight.hud.live;

/**
 * The film of the hour (pref lkFilm): as you would load one for the light, the ring's and the thread's colours are graded a little by the
 * light outside. A warm portrait film while the sun is low, a slide film with strong colours in clear daylight, a soft one under cloud, a
 * tungsten one at night. The colours stay the palette's; only their weight shifts. pick and grade are pure (WatchworksTest).
 */
final class Film {
    private Film() { }
    static final int NONE = 0, PORTRAIT = 1, SLIDE = 2, SOFT = 3, TUNGSTEN = 4; static final String[] NAMES = {"no film", "portrait film", "slide film", "soft film", "tungsten film"};
    static volatile int now;

    /** by the sun's height and the cloud, in per cent (NaN: not known) */
    static int pick(double alt, double cloud) { return Double.isNaN(alt) ? NONE : alt < -6 ? TUNGSTEN : alt < 12 ? PORTRAIT : !Double.isNaN(cloud) && cloud > 70 ? SOFT : SLIDE; }

    static int grade(int c, int film) {
        switch (film) {
            case PORTRAIT: return SkyTint.blend(c, HomeData.ORANGE, 0.16f);
            case SOFT: return SkyTint.blend(c, Metro.SUB, 0.26f);
            case TUNGSTEN: return SkyTint.blend(c, HomeData.CYAN, 0.16f);
            case SLIDE: {                                                              // further from grey, no brighter
                int r = c >> 16 & 255, g = c >> 8 & 255, b = c & 255; float m = (r + g + b) / 3f, k = 1.22f, x = Math.max(m + (r - m) * k, Math.max(m + (g - m) * k, m + (b - m) * k)), f = x > 255 ? 255 / x : 1;
                return 0xFF000000 | v((m + (r - m) * k) * f) << 16 | v((m + (g - m) * k) * f) << 8 | v((m + (b - m) * k) * f);
            }
            default: return c;
        }
    }
    private static int v(float x) { return Math.max(0, Math.min(255, Math.round(x))); }

    /** each minute */
    static void tick(android.content.Context c) {
        HudRenderer.Data d = HudBus.data;
        now = !Look.pref(c, "lkFilm") || d == null || Double.isNaN(d.obsLat) || Double.isNaN(d.obsLon) ? NONE : pick(Astro.pos(Astro.SUN, System.currentTimeMillis(), d.obsLat, d.obsLon)[0], d.cloud);
    }
}
