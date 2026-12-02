package com.tokyonight.hud.live;

import android.content.Context;
import android.content.Intent;
import android.database.Cursor;
import android.net.Uri;
import android.provider.CallLog;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Locale;

/**
 * Social battery: time with people over the last 7 days against your usual week (the 4 weeks before). Time with
 * people is call minutes, calendar events with other people on them (2 or more attendees, under 8 hours, not
 * all-day), and 5 minutes for each person who wrote to you on a day (the message log People keeps). At your usual
 * week the battery reads 60 %; a week 60 % heavier empties it, a quiet one fills it. When it is at 35 % or less,
 * now shows it with the next evening that is still free (18:00 to 22:00, in the next three days): a tap blocks it in
 * the calendar as "Recharge" (the calendar app's new-event screen, so you confirm it).
 */
final class Social {
    private Social() { }

    static final class Read { int battery; long weekMin, usualMin; long freeFrom; }
    static volatile Read last; static volatile long lastAt; static volatile boolean busy;

    /** minutes with people per day, for the days [today - n + 1, today], oldest first */
    static long[] minutes(Context c, int n) {
        long[] m = new long[n];
        int today = People.day(System.currentTimeMillis());
        long a = Chronicle.start(today - n + 1), b = Chronicle.start(today + 1);
        if (c.checkSelfPermission("android.permission.READ_CALL_LOG") == 0) {
            Cursor q = null;
            try {
                q = c.getContentResolver().query(CallLog.Calls.CONTENT_URI, new String[]{CallLog.Calls.DATE, CallLog.Calls.DURATION},
                        CallLog.Calls.DATE + ">=? AND " + CallLog.Calls.DURATION + ">0", new String[]{String.valueOf(a)}, null);
                while (q != null && q.moveToNext()) { int i = People.day(q.getLong(0)) - (today - n + 1); if (i >= 0 && i < n) m[i] += q.getLong(1) / 60; }
            } catch (Throwable ignored) { } finally { if (q != null) q.close(); }
        }
        if (c.checkSelfPermission("android.permission.READ_CALENDAR") == 0) {
            Cursor q = null;
            HashMap<Long, long[]> ev = new HashMap<Long, long[]>();
            try {
                Uri.Builder u = android.provider.CalendarContract.Instances.CONTENT_URI.buildUpon();
                android.content.ContentUris.appendId(u, a); android.content.ContentUris.appendId(u, b);
                q = c.getContentResolver().query(u.build(), new String[]{android.provider.CalendarContract.Instances.EVENT_ID, android.provider.CalendarContract.Instances.BEGIN,
                        android.provider.CalendarContract.Instances.END, android.provider.CalendarContract.Instances.ALL_DAY}, null, null, null);
                while (q != null && q.moveToNext()) {
                    long s = q.getLong(1), e = q.getLong(2);
                    if (q.getInt(3) != 0 || e - s > 8 * 3600000L || e <= s || s > System.currentTimeMillis()) continue;
                    ev.put(q.getLong(0) * 1000 + (s / 60000) % 1000, new long[]{q.getLong(0), s, Math.min(e, System.currentTimeMillis())});
                }
            } catch (Throwable ignored) { } finally { if (q != null) q.close(); q = null; }
            if (!ev.isEmpty()) {
                HashMap<Long, Integer> people = new HashMap<Long, Integer>();
                HashSet<Long> ids = new HashSet<Long>();
                for (long[] e : ev.values()) ids.add(e[0]);
                StringBuilder in = new StringBuilder();
                for (Long id : ids) { if (in.length() > 0) in.append(','); in.append(id); }
                try {
                    q = c.getContentResolver().query(android.provider.CalendarContract.Attendees.CONTENT_URI, new String[]{android.provider.CalendarContract.Attendees.EVENT_ID,
                            android.provider.CalendarContract.Attendees.ATTENDEE_STATUS}, android.provider.CalendarContract.Attendees.EVENT_ID + " IN (" + in + ")", null, null);
                    while (q != null && q.moveToNext()) {
                        if (q.getInt(1) == android.provider.CalendarContract.Attendees.ATTENDEE_STATUS_DECLINED) continue;
                        Integer k = people.get(q.getLong(0)); people.put(q.getLong(0), k == null ? 1 : k + 1);
                    }
                } catch (Throwable ignored) { } finally { if (q != null) q.close(); }
                for (long[] e : ev.values()) {
                    Integer k = people.get(e[0]);
                    if (k == null || k < 2) continue;
                    int i = People.day(e[1]) - (today - n + 1);
                    if (i >= 0 && i < n) m[i] += (e[2] - e[1]) / 60000;
                }
            }
        }
        synchronized (People.class) {
            for (People.Seen s : People.msgs(c).values()) for (int d : s.days) { int i = d - (today - n + 1); if (i >= 0 && i < n) m[i] += 5; }
        }
        return m;
    }

    /** the battery: 60 % at your usual week, 0 at 60 % more, 100 at 40 % less; usual at least an hour a week */
    static int battery(long week, long usual) {
        double r = week / (double) Math.max(60, usual);
        return (int) Math.max(0, Math.min(100, Math.round(60 - (r - 1) * 100)));
    }

    /** the reading, worked out in the background at most every 30 minutes; null until the first one */
    static Read read(final Context c) {
        if (System.currentTimeMillis() - lastAt < 30 * 60000L || busy) return last;
        busy = true;
        new Thread(new Runnable() { public void run() {
            try {
                long[] m = minutes(c, 35);
                long week = 0, before = 0;
                for (int i = 28; i < 35; i++) week += m[i];
                for (int i = 0; i < 28; i++) before += m[i];
                Read r = new Read(); r.weekMin = week; r.usualMin = before / 4; r.battery = battery(week, r.usualMin);
                r.freeFrom = freeEvening(c);
                last = r;
            } catch (Throwable ignored) { }
            lastAt = System.currentTimeMillis(); busy = false;
        } }).start();
        return last;
    }

    /** the start of the next evening (18:00 to 22:00, from tonight on, three days) with nothing in the calendar; 0 when none */
    static long freeEvening(Context c) {
        Calendar k = Calendar.getInstance();
        long now = System.currentTimeMillis();
        k.set(Calendar.HOUR_OF_DAY, 18); k.set(Calendar.MINUTE, 0); k.set(Calendar.SECOND, 0); k.set(Calendar.MILLISECOND, 0);
        ArrayList<long[]> busy = Plan.busy(c, k.getTimeInMillis(), k.getTimeInMillis() + 4 * 86400000L);
        for (int d = 0; d < 4; d++, k.add(Calendar.DAY_OF_YEAR, 1)) {
            long s = k.getTimeInMillis(), e = s + 4 * 3600000L;
            if (s < now) continue;
            boolean free = true;
            for (long[] b : busy) if (b[0] + 30 * 60000L < e && b[1] - 30 * 60000L > s) { free = false; break; }   // Plan pads by 30 min
            if (free) return s;
        }
        return 0;
    }

    static boolean doneToday(Context c) { return c.getSharedPreferences("hud", Context.MODE_PRIVATE).getInt("soDone", -1) == People.day(System.currentTimeMillis()); }

    /** the tap: block the free evening (the calendar's new-event screen), and the tile folds for the day */
    static Intent block(Context c, Read r) {
        c.getSharedPreferences("hud", Context.MODE_PRIVATE).edit().putInt("soDone", People.day(System.currentTimeMillis())).apply();
        if (r == null || r.freeFrom <= 0) return null;
        return new Intent(Intent.ACTION_INSERT, android.provider.CalendarContract.Events.CONTENT_URI)
                .putExtra(android.provider.CalendarContract.Events.TITLE, "Recharge")
                .putExtra(android.provider.CalendarContract.Events.DESCRIPTION, "Kept free by TN-HUD: a heavy week with people.")
                .putExtra(android.provider.CalendarContract.EXTRA_EVENT_BEGIN_TIME, r.freeFrom)
                .putExtra(android.provider.CalendarContract.EXTRA_EVENT_END_TIME, r.freeFrom + 4 * 3600000L)
                .putExtra(android.provider.CalendarContract.Events.AVAILABILITY, android.provider.CalendarContract.Events.AVAILABILITY_BUSY);
    }

    static String hours(long min) { return min < 60 ? min + " MIN" : min < 600 ? String.format(Locale.UK, "%.1f H", min / 60.0) : min / 60 + " H"; }

    static String evening(long t) {
        Calendar a = Calendar.getInstance(); a.setTimeInMillis(t);
        Calendar n = Calendar.getInstance();
        if (a.get(Calendar.DAY_OF_YEAR) == n.get(Calendar.DAY_OF_YEAR)) return "TONIGHT";
        n.add(Calendar.DAY_OF_YEAR, 1);
        if (a.get(Calendar.DAY_OF_YEAR) == n.get(Calendar.DAY_OF_YEAR)) return "TOMORROW EVENING";
        return new java.text.SimpleDateFormat("EEE", Locale.UK).format(new java.util.Date(t)).toUpperCase(Locale.UK) + " EVENING";
    }
}
