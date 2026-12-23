package com.tokyonight.hud.live;

import android.content.Context;
import android.provider.CallLog;

import java.io.File;
import java.util.ArrayList;
import java.util.Locale;

/**
 * The incident log: a short ring of what happened to the phone, one line each ("ms TAB kind TAB text" in files/incidents,
 * trimmed to the newest 200 when it passes 24 KB): unlocks, the charger in and out, apps installed, updated and removed,
 * failed unlock attempts (BreachAdmin). The sys sheet's LOG row lists the newest with today's calls from the call log.
 */
final class Incidents {
    private Incidents() { }

    static final int KEEP = 200;

    static synchronized void log(Context c, String kind, String text) {
        try {
            File f = new File(c.getFilesDir(), "incidents");
            if (f.length() > 24 * 1024) {                          // keep the newest KEEP lines
                String[] L = Disk.text(f).split("\n");
                StringBuilder b = new StringBuilder();
                for (int i = Math.max(0, L.length - KEEP); i < L.length; i++) b.append(L[i]).append('\n');
                Disk.write(f, b.toString());
            }
            java.io.FileOutputStream o = new java.io.FileOutputStream(f, true);
            try { o.write((System.currentTimeMillis() + "\t" + kind + "\t" + (text == null ? "" : text.replace('\t', ' ').replace('\n', ' ')) + "\n").getBytes("UTF-8")); } finally { o.close(); }
        } catch (Throwable ignored) { }
    }

    /** a failed user action (a vault write, a Termux command), told in the LOG row instead of vanishing */
    static void fail(Context c, String where, Throwable t) {
        if (c != null) log(c, "FAIL", where + ": " + (t == null ? "?" : t.getClass().getSimpleName() + (t.getMessage() == null ? "" : " " + t.getMessage())));
    }

    /** the newest first, as "HH:MM  KIND  text" (today's, "D HH:MM" for older ones), with today's calls merged in */
    static ArrayList<String> lines(Context c, int max) {
        ArrayList<long[]> keys = new ArrayList<long[]>();
        ArrayList<String> txt = new ArrayList<String>();
        try {
            File f = new File(c.getFilesDir(), "incidents");
            if (f.exists()) for (String ln : Disk.text(f).split("\n")) {
                String[] v = ln.split("\t", 3);
                if (v.length < 2) continue;
                try { keys.add(new long[]{Long.parseLong(v[0]), txt.size()}); txt.add(v[1] + (v.length > 2 && !v[2].isEmpty() ? "  " + v[2] : "")); } catch (NumberFormatException ignored) { }
            }
        } catch (Throwable ignored) { }
        if (c.checkSelfPermission("android.permission.READ_CALL_LOG") == 0) {
            android.database.Cursor q = null;
            try {
                java.util.Calendar k = java.util.Calendar.getInstance(); k.set(java.util.Calendar.HOUR_OF_DAY, 0); k.set(java.util.Calendar.MINUTE, 0); k.set(java.util.Calendar.SECOND, 0);
                q = c.getContentResolver().query(CallLog.Calls.CONTENT_URI, new String[]{CallLog.Calls.DATE, CallLog.Calls.TYPE, CallLog.Calls.CACHED_NAME, CallLog.Calls.NUMBER},
                        CallLog.Calls.DATE + ">=?", new String[]{String.valueOf(k.getTimeInMillis())}, CallLog.Calls.DATE + " DESC LIMIT 20");
                while (q != null && q.moveToNext()) {
                    int ty = q.getInt(1);
                    String who = q.getString(2) != null && !q.getString(2).isEmpty() ? q.getString(2) : q.getString(3);
                    keys.add(new long[]{q.getLong(0), txt.size()});
                    txt.add((ty == CallLog.Calls.MISSED_TYPE ? "MISSED CALL" : ty == CallLog.Calls.OUTGOING_TYPE ? "CALL OUT" : "CALL IN") + "  " + (who == null ? "" : who));
                }
            } catch (Throwable ignored) { } finally { if (q != null) q.close(); }
        }
        java.util.Collections.sort(keys, new java.util.Comparator<long[]>() { public int compare(long[] a, long[] b) { return Long.compare(b[0], a[0]); } });
        ArrayList<String> out = new ArrayList<String>();
        java.text.SimpleDateFormat hm = new java.text.SimpleDateFormat("HH:mm", Locale.UK), dhm = new java.text.SimpleDateFormat("EEE HH:mm", Locale.UK);
        int today = Days.day(System.currentTimeMillis());
        for (int i = 0; i < keys.size() && out.size() < max; i++) {
            java.util.Date at = new java.util.Date(keys.get(i)[0]);
            out.add((Days.day(keys.get(i)[0]) == today ? hm.format(at) : dhm.format(at)) + "  " + txt.get((int) keys.get(i)[1]));
        }
        return out;
    }

    /** the newest of the day's own incidents first, as {time ms, "KIND  text"} */
    static ArrayList<Object[]> recent(Context c, int max) {
        ArrayList<Object[]> out = new ArrayList<Object[]>();
        try {
            File f = new File(c.getFilesDir(), "incidents");
            if (!f.exists()) return out;
            String[] L = Disk.text(f).split("\n");
            long a = HomeData.dayStart();
            for (int i = L.length - 1; i >= 0 && out.size() < max; i--) {
                String[] v = L[i].split("\t", 3);
                if (v.length < 2) continue;
                try {
                    long at = Long.parseLong(v[0]);
                    if (at < a) break;
                    out.add(new Object[]{at, v[1] + (v.length > 2 && !v[2].isEmpty() ? "  " + v[2] : "")});
                } catch (NumberFormatException ignored) { }
            }
        } catch (Throwable ignored) { }
        return out;
    }

    /** how many incidents today (own events and calls) */
    static int today(Context c) {
        int n = 0, today = Days.day(System.currentTimeMillis());
        for (String ln : lines(c, 400)) if (ln.length() > 5 && ln.charAt(2) == ':') n++;
        return n;
    }
}
