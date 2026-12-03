package com.tokyonight.hud.live;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/**
 * The focus timer tile (K_FTIMER, on the focus pivot and pinnable anywhere): drag sideways to set the minutes (5 to
 * 180, in fives), tap to start. Focus is Moments.focus: Do Not Disturb (priority only, so starred people and alarms
 * still get through) and the feeds hidden on now. When the time is up (or on a second tap) focus ends and the place
 * you are at applies its rules again (Spots.arrived: its ringer, Do Not Disturb, look and pivot), as if you had just
 * arrived; somewhere without a profile, the phone is simply as it was before. Ended by an exact handler in TN-HUD's
 * process and, should that process be gone, an alarm (pref ftUntil).
 * The focus log: every session (start, end, minutes planned, unlocks during it) in files/focus.tsv, a year at most;
 * the tile shows the week's focused hours and the streak of days, year in pixels has a FOCUS layer and the chronicle
 * the day's focus.
 */
final class FocusTimer {
    private FocusTimer() { }

    static long until(Context c) { return c.getSharedPreferences("hud", Context.MODE_PRIVATE).getLong("ftUntil", 0); }

    static boolean running(Context c) { return until(c) > System.currentTimeMillis() && Moments.focusing(c); }

    static android.os.Handler h;

    static boolean start(Context c0, int minutes) {
        final Context c = c0.getApplicationContext();
        long end = System.currentTimeMillis() + minutes * 60000L;
        if (!Moments.focus(c, end)) return false;
        c.getSharedPreferences("hud", Context.MODE_PRIVATE).edit().putLong("ftUntil", end).putLong("ftStart", System.currentTimeMillis()).putInt("ftPlan", minutes).putInt("ftUnlocks", 0).apply();
        if (h == null) h = new android.os.Handler(android.os.Looper.getMainLooper());
        h.removeCallbacksAndMessages(null);
        h.postDelayed(new Runnable() { public void run() { finish(c, true); } }, minutes * 60000L);
        AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
        try { am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, end + 1000, pi(c)); } catch (Throwable t) { am.set(AlarmManager.RTC_WAKEUP, end + 1000, pi(c)); }
        return true;
    }

    static PendingIntent pi(Context c) {
        return PendingIntent.getBroadcast(c, 7950, new Intent(c, Rx.class), PendingIntent.FLAG_UPDATE_CURRENT | 0x04000000 /* FLAG_IMMUTABLE */);
    }

    /** focus over: Do Not Disturb off, then the place's own rules; timedOut: the time ran out (a quiet note says so) */
    static void finish(Context c, boolean timedOut) {
        long u = until(c);
        if (u == 0) return;                                        // already ended (the other of handler and alarm)
        android.content.SharedPreferences p = c.getSharedPreferences("hud", Context.MODE_PRIVATE);
        long st = p.getLong("ftStart", 0), now = Math.min(System.currentTimeMillis(), u);
        if (st > 0 && now - st >= 60000L) log(c, st, now, p.getInt("ftPlan", 0), p.getInt("ftUnlocks", 0));
        p.edit().remove("ftUntil").remove("ftStart").apply();
        if (h != null) h.removeCallbacksAndMessages(null);
        try { ((AlarmManager) c.getSystemService(Context.ALARM_SERVICE)).cancel(pi(c)); } catch (Throwable ignored) { }
        Moments.focus(c, 0);
        String at = Places.nowAt;
        if (at != null && !at.isEmpty()) try { Spots.arrived(c, at); } catch (Throwable ignored) { }   // where you are decides again
        if (timedOut) Alerts.notify(c, 7951, "Focus done", at != null && !at.isEmpty() ? "Back to " + at + "'s settings" : "Do Not Disturb is off again");
        MetroStart ms = MetroStart.self;
        if (ms != null && ms.grid != null) ms.grid.postInvalidate();
    }

    public static class Rx extends BroadcastReceiver {
        @Override public void onReceive(Context c, Intent i) { if (until(c) > 0 && System.currentTimeMillis() >= until(c) - 2000) finish(c, true); }
    }

    /** an unlock while focus runs (ShadeService's user-present) */
    static void unlocked(Context c) {
        if (!running(c)) return;
        android.content.SharedPreferences p = c.getSharedPreferences("hud", Context.MODE_PRIVATE);
        p.edit().putInt("ftUnlocks", p.getInt("ftUnlocks", 0) + 1).apply();
    }

    static int unlocks(Context c) { return c.getSharedPreferences("hud", Context.MODE_PRIVATE).getInt("ftUnlocks", 0); }

    // ---------------------------------------------------------------- the log
    /** {start, end, planned min, unlocks} per session, oldest first */
    static java.util.ArrayList<long[]> sessions(Context c) {
        java.util.ArrayList<long[]> L = new java.util.ArrayList<long[]>();
        try {
            java.io.BufferedReader r = new java.io.BufferedReader(new java.io.FileReader(new java.io.File(c.getFilesDir(), "focus.tsv")));
            for (String l; (l = r.readLine()) != null; ) {
                String[] f = l.split("\t");
                if (f.length >= 4) L.add(new long[]{Long.parseLong(f[0]), Long.parseLong(f[1]), Long.parseLong(f[2]), Long.parseLong(f[3])});
            }
            r.close();
        } catch (Throwable ignored) { }
        return L;
    }

    static synchronized void log(Context c, long start, long end, int plan, int unlocks) {
        java.util.ArrayList<long[]> L = sessions(c);
        L.add(new long[]{start, end, plan, unlocks});
        long old = System.currentTimeMillis() - 366 * 86400000L;
        StringBuilder b = new StringBuilder();
        for (long[] s : L) if (s[0] >= old) b.append(s[0]).append('\t').append(s[1]).append('\t').append(s[2]).append('\t').append(s[3]).append('\n');
        try { java.io.FileWriter w = new java.io.FileWriter(new java.io.File(c.getFilesDir(), "focus.tsv")); w.write(b.toString()); w.close(); } catch (Throwable ignored) { }
        weekCache = null;
    }

    /** focused minutes per epoch day */
    static java.util.HashMap<Integer, Long> perDay(java.util.List<long[]> L) {
        java.util.HashMap<Integer, Long> m = new java.util.HashMap<Integer, Long>();
        for (long[] s : L) { int d = People.day(s[0]); Long v = m.get(d); m.put(d, (v == null ? 0 : v) + (s[1] - s[0]) / 60000); }
        return m;
    }

    /** the days in a row, up to today (or yesterday, when today has none yet), with 15 focused minutes or more */
    static int streak(java.util.Map<Integer, Long> perDay, int today) {
        int d = today;
        Long t = perDay.get(d);
        if (t == null || t < 15) d--;
        int n = 0;
        for (; ; d--) { Long v = perDay.get(d); if (v == null || v < 15) break; n++; }
        return n;
    }

    static String weekCache; static long weekAt;

    /** "WEEK 4.3 H · 3-DAY STREAK" (read again at most every minute, and after a session) */
    static String weekLine(Context c) {
        if (weekCache != null && System.currentTimeMillis() - weekAt < 60000L) return weekCache;
        weekAt = System.currentTimeMillis();
        return weekCache = weekLine0(c);
    }

    static String weekLine0(Context c) {
        java.util.HashMap<Integer, Long> m = perDay(sessions(c));
        int today = People.day(System.currentTimeMillis());
        long wk = 0; for (int d = today - 6; d <= today; d++) { Long v = m.get(d); if (v != null) wk += v; }
        int st = streak(m, today);
        if (wk == 0) return "NO FOCUS THIS WEEK YET";
        return "WEEK " + (wk < 60 ? wk + " MIN" : String.format(java.util.Locale.UK, "%.1f H", wk / 60.0)) + (st >= 2 ? " \u00b7 " + st + "-DAY STREAK" : "");
    }

    /** the tile's minutes: 5 to 180, in fives */
    static int minutes(String key) {
        try { return Math.max(5, Math.min(180, Integer.parseInt(key))); } catch (Exception e) { return 25; }
    }
}
