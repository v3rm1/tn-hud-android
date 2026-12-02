package com.tokyonight.hud.live;

import android.content.Context;

/**
 * Colour as a second layer of data on the elements that never move (the clocks, the date, the day name, the battery
 * figure): their text stays where it is and readable, and its colour (or an outline round it) says one more thing.
 *
 *   sun        the clocks' outline: the sun's height where you are (night, blue hour, twilight, golden hour, low sun, day)
 *   load       the date: today's calendar (free: green, a heavy day of 3 h or more or back-to-back meetings: orange)
 *   temp       the lock screen's day name: the temperature outside (ice, cold, mild, warm, hot)
 *   battery    the battery figure: yellow when, at the learnt pace, it won't last until your bedtime
 *
 * Each is cheap: the sun is computed, the calendar's load is read at most every 5 minutes, the rest is in hand.
 * Off with Wallpaper & display › Colour layers (pref lyOn).
 */
final class Layers {
    static final int NIGHT = 0xFF3D59A1, BLUE_HOUR = 0xFF7AA2F7, TWILIGHT = 0xFFBB9AF7, GOLDEN = 0xFFFF9E64, LOW = 0xFFE0AF68, DAY = 0xFF7DCFFF;
    static final int ICE = 0xFF7DCFFF, COLD = 0xFF7AA2F7, WARM = 0xFFE0AF68, HOT = 0xFFFF9E64, FREE = 0xFF9ECE6A, BUSY = 0xFFFF9E64;

    static boolean on(Context c) { return c == null || c.getSharedPreferences("hud", Context.MODE_PRIVATE).getBoolean("lyOn", true); }

    /** the sun's height as a colour: under -12 night, -12 to -6 blue hour, -6 to -1 twilight, -1 to 6 golden, 6 to 20 low, above day */
    static int sun(double alt) {
        return alt < -12 ? NIGHT : alt < -6 ? BLUE_HOUR : alt < -1 ? TWILIGHT : alt < 6 ? GOLDEN : alt < 20 ? LOW : DAY;
    }

    /** the sun's colour now where you are (the last fix, else the weather's place); 0 when neither is known */
    static int sunNow(HudRenderer.Data d) {
        double lat, lon;
        android.location.Location f = Places.fix;
        if (f != null) { lat = f.getLatitude(); lon = f.getLongitude(); }
        else if (d != null && !Double.isNaN(d.obsLat)) { lat = d.obsLat; lon = d.obsLon; }
        else return 0;
        return sun(Astro.pos(Astro.SUN, System.currentTimeMillis(), lat, lon)[0]);
    }

    static volatile int loadCol; static volatile long loadAt;

    /** today's calendar as a colour for the date: free, base, or busy */
    static int load(Context c, int base) {
        long now = System.currentTimeMillis();
        if (now - loadAt > 5 * 60000L) {
            loadAt = now;
            Life.Load L = null;
            try { L = Life.load(c); } catch (Throwable ignored) { }
            loadCol = L == null ? 0 : L.events == 0 ? FREE : L.hours >= 3 || L.backToBack >= 2 ? BUSY : 0;
        }
        return loadCol == 0 ? base : loadCol;
    }

    /** the temperature as a colour: -5 and under ice, to 5 cold, to 15 base, to 25 warm, above hot */
    static int temp(float t, int base) {
        if (Float.isNaN(t)) return base;
        return t <= -5 ? ICE : t <= 5 ? COLD : t <= 15 ? base : t <= 25 ? WARM : HOT;
    }

    /** true when, at the learnt drain, the battery runs out before tonight's bedtime (learnt, else 23:00) */
    static volatile boolean shortWas; static volatile long shortAt;

    static boolean shortOfBed(Context c, HudRenderer.Data d) {
        long now0 = System.currentTimeMillis();
        if (now0 - shortAt < 60000L) return shortWas;
        shortAt = now0;
        shortWas = shortOfBed0(c, d);
        return shortWas;
    }

    static boolean shortOfBed0(Context c, HudRenderer.Data d) {
        long until = Learn.batteryUntil(c, d);
        if (until < 0) return false;
        int[] s = Learn.sleep(c, System.currentTimeMillis());
        int bed = s == null ? 23 * 60 : s[0];
        java.util.Calendar k = java.util.Calendar.getInstance();
        int m = k.get(java.util.Calendar.HOUR_OF_DAY) * 60 + k.get(java.util.Calendar.MINUTE);
        if (m < 5 * 60) bed -= 24 * 60;                            // after midnight: tonight's bedtime was yesterday's evening
        k.set(java.util.Calendar.HOUR_OF_DAY, 0); k.set(java.util.Calendar.MINUTE, 0); k.set(java.util.Calendar.SECOND, 0);
        long bedMs = k.getTimeInMillis() + bed * 60000L;
        return bedMs > System.currentTimeMillis() && until < bedMs;
    }
}
