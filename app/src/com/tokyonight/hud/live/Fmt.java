package com.tokyonight.hud.live;

import java.text.SimpleDateFormat;
import java.util.HashMap;
import java.util.Locale;

/** Dates formatted for drawing: tiles redraw every frame while they move, and a new SimpleDateFormat costs a
 *  locale lookup and a pattern parse each time. Formatters are kept per pattern (per thread, as SimpleDateFormat
 *  isn't thread-safe) and dropped when the locale changes; results are kept per minute, which is the finest
 *  any of the patterns used on tiles show. */
final class Fmt {
    private Fmt() { }

    private static final class Cache {
        Locale loc;
        String tz;
        long tzAt;                                                 // 0: never read (a MIN_VALUE start overflowed the age check)
        final HashMap<String, SimpleDateFormat> fmts = new HashMap<String, SimpleDateFormat>();
        final HashMap<String, String> out = new HashMap<String, String>();
    }

    private static final ThreadLocal<Cache> CACHE = new ThreadLocal<Cache>() {
        @Override protected Cache initialValue() { return new Cache(); }
    };

    private static Cache cache() {
        Cache k = CACHE.get();
        Locale now = Locale.getDefault();
        long up = android.os.SystemClock.uptimeMillis();
        String tz = k.tz;
        if (k.tz == null || up - k.tzAt > 5000) { tz = java.util.TimeZone.getDefault().getID(); k.tzAt = up; }   // a formatter keeps the zone it was made in
        if (!now.equals(k.loc) || !tz.equals(k.tz)) { k.loc = now; k.tz = tz; k.fmts.clear(); k.out.clear(); }
        return k;
    }

    /** the cached formatter for a pattern in the default locale; callers must not change it (time zone, pattern) */
    static SimpleDateFormat of(String pattern) {
        Cache k = cache();
        SimpleDateFormat f = k.fmts.get(pattern);
        if (f == null) { f = new SimpleDateFormat(pattern, k.loc); k.fmts.put(pattern, f); }
        return f;
    }

    /** ms formatted with pattern in the default locale (and time zone), to the minute */
    static String date(String pattern, long ms) {
        Cache k = cache();
        long min = Math.floorDiv(ms, 60000L);
        String key = pattern + '\u0001' + min;
        String s = k.out.get(key);
        if (s == null) {
            s = of(pattern).format(new java.util.Date(min * 60000L));
            if (k.out.size() > 400) k.out.clear();
            k.out.put(key, s);
        }
        return s;
    }

    static String date(String pattern, java.util.Date d) { return date(pattern, d.getTime()); }

    private static long h24At;
    private static boolean h24;

    /** the 24-hour setting, read again at most every 5 s (it's a settings lookup) */
    static boolean h24(android.content.Context c) {
        long up = android.os.SystemClock.uptimeMillis();
        if (h24At == 0 || up - h24At > 5000) { h24 = android.text.format.DateFormat.is24HourFormat(c); h24At = up; }
        return h24;
    }

    /** hours and minutes in the phone's 12/24-hour style */
    static String hm(android.content.Context c, long ms) { return date(h24(c) ? "HH:mm" : "h:mm", ms); }
}
