package com.tokyonight.hud.live;

import android.content.ContentValues;
import android.content.Context;
import android.provider.CalendarContract;

/**
 * Writing to your calendar directly (WRITE_CALENDAR, asked once when you first add an event this way): your default
 * Google Calendar account's primary calendar (an account of type com.google, the primary or the first one you can
 * write to). Without the permission, the calendar's own new-event screen opens instead.
 */
final class Cal {
    private Cal() { }

    static boolean can(Context c) { return c.checkSelfPermission("android.permission.WRITE_CALENDAR") == 0; }

    /** the calendar to write to, or -1 */
    static long target(Context c) {
        android.database.Cursor k = null;
        long best = -1; int bs = -1;
        try {
            k = c.getContentResolver().query(CalendarContract.Calendars.CONTENT_URI, new String[]{CalendarContract.Calendars._ID, CalendarContract.Calendars.ACCOUNT_TYPE,
                    CalendarContract.Calendars.IS_PRIMARY, CalendarContract.Calendars.CALENDAR_ACCESS_LEVEL, CalendarContract.Calendars.VISIBLE}, null, null, null);
            while (k != null && k.moveToNext()) {
                if (k.getInt(3) < CalendarContract.Calendars.CAL_ACCESS_CONTRIBUTOR) continue;
                int s = ("com.google".equals(k.getString(1)) ? 4 : 0) + (k.getInt(2) != 0 ? 2 : 0) + (k.getInt(4) != 0 ? 1 : 0);
                if (s > bs) { bs = s; best = k.getLong(0); }
            }
        } catch (Throwable ignored) { } finally { if (k != null) k.close(); }
        return best;
    }

    /** the new event's id, or -1 */
    static long insert(Context c, String title, long start, int minutes, String location) {
        if (!can(c)) return -1;
        long cal = target(c);
        if (cal < 0) return -1;
        try {
            ContentValues v = new ContentValues();
            v.put(CalendarContract.Events.CALENDAR_ID, cal);
            v.put(CalendarContract.Events.TITLE, title);
            v.put(CalendarContract.Events.DTSTART, start);
            v.put(CalendarContract.Events.DTEND, start + Math.max(5, minutes) * 60000L);
            v.put(CalendarContract.Events.EVENT_TIMEZONE, java.util.TimeZone.getDefault().getID());
            if (location != null && !location.isEmpty()) v.put(CalendarContract.Events.EVENT_LOCATION, location);
            android.net.Uri u = c.getContentResolver().insert(CalendarContract.Events.CONTENT_URI, v);
            return u == null ? -1 : Long.parseLong(u.getLastPathSegment());
        } catch (Throwable t) { return -1; }
    }

    /** the calendar's own new-event screen, filled in */
    static android.content.Intent screen(String title, long start, int minutes, String location) {
        android.content.Intent i = new android.content.Intent(android.content.Intent.ACTION_INSERT, CalendarContract.Events.CONTENT_URI)
                .putExtra(CalendarContract.Events.TITLE, title).putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, start)
                .putExtra(CalendarContract.EXTRA_EVENT_END_TIME, start + minutes * 60000L).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK);
        if (location != null && !location.isEmpty()) i.putExtra(CalendarContract.Events.EVENT_LOCATION, location);
        return i;
    }
}
