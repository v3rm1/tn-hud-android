package com.tokyonight.hud.live;

import java.util.Calendar;
import java.util.TimeZone;

/**
 * Days and times, one way everywhere: an epoch day in local time (the index the people, chronicle, focus and year
 * features key their data by), where a day starts, and the "HH:mm" clock time. Kept here so a time-zone edge is
 * fixed once.
 */
final class Days {
    private Days() { }

    /** the epoch day (days since 1 Jan 1970) of a moment, in local time */
    static int day(long t) {
        long l = t + TimeZone.getDefault().getOffset(t);
        return (int) (l >= 0 ? l / 86400000L : -((-l + 86400000L - 1) / 86400000L));   // floor, before 1970 too (API 23 has no floorDiv)
    }

    /** the epoch day of a calendar's moment */
    static int of(Calendar k) { return day(k.getTimeInMillis()); }

    /** local midnight at the start of an epoch day */
    static long start(int day) {
        long utc = day * 86400000L;
        return utc - TimeZone.getDefault().getOffset(utc);
    }

    private static final ThreadLocal<java.text.SimpleDateFormat> HM = new ThreadLocal<java.text.SimpleDateFormat>() {
        @Override protected java.text.SimpleDateFormat initialValue() { return new java.text.SimpleDateFormat("HH:mm", java.util.Locale.getDefault()); }
    };

    /** "07:30" */
    /** moves k back to 00:00:00.000 of its day */
    static void midnight(java.util.Calendar k) {
        k.set(java.util.Calendar.HOUR_OF_DAY, 0); k.set(java.util.Calendar.MINUTE, 0); k.set(java.util.Calendar.SECOND, 0); k.set(java.util.Calendar.MILLISECOND, 0);
    }

    static String hm(long t) { return HM.get().format(new java.util.Date(t)); }
}
