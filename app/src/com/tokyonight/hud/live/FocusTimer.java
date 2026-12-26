package com.tokyonight.hud.live;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/**
 * The focus timer (the home's FOCUS view, the K_FTIMER moment): a session of so many minutes (key: the minutes, 5 to
 * 180). Focus is Moments.focus: Do Not Disturb (priority only, so starred people and alarms
 * still get through) and the feeds hidden on now. When the time is up (or on a second tap) focus ends and the place
 * you are at applies its rules again (Spots.arrived: its ringer, Do Not Disturb, look and home view), as if you had just
 * arrived; somewhere without a profile, the phone is simply as it was before. Ended by an exact handler in TN-HUD's
 * process and, should that process be gone, an alarm (pref ftUntil).
 * The focus log: every session (start, end, minutes planned, unlocks during it) in files/focus.tsv, a year at most;
 * the tile shows the week's focused hours and the streak of days, year in pixels has a FOCUS layer and the chronicle
 * the day's focus.
 */
final class FocusTimer {
    private FocusTimer() { }

    static long until(Context c) { return Prefs.of(c).getLong("ftUntil", 0); }

    static boolean running(Context c) { return until(c) > System.currentTimeMillis() && Moments.focusing(c); }

    static android.os.Handler h;

    static boolean start(Context c0, int minutes) {
        final Context c = c0.getApplicationContext();
        long end = System.currentTimeMillis() + minutes * 60000L;
        if (!Moments.focus(c, end)) return false;
        Prefs.of(c).edit().putLong("ftUntil", end).putLong("ftStart", System.currentTimeMillis()).putInt("ftPlan", minutes).putInt("ftUnlocks", 0).putInt("ftBreak", 0).putBoolean("ftInBreak", false).apply();
        QuietDigest.markStart(c); LiveUp.focus(c);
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
        android.content.SharedPreferences p = Prefs.of(c);
        long st = p.getLong("ftStart", 0), now = Math.min(System.currentTimeMillis(), u);
        int unl = p.getInt("ftUnlocks", 0);
        boolean wasBreak = Prefs.bool(p, "ftInBreak", false);
        if (st > 0 && now - st >= 60000L && !wasBreak) {
            log(c, st, now, p.getInt("ftPlan", 0), unl);
            int mins = (int) Math.max(1, (now - st) / 60000L);
            int held = QuietDigest.counts(c)[3];
            p.edit().putLong("ftDoneAt", System.currentTimeMillis()).putInt("ftDoneMin", mins).putInt("ftDoneUnlocks", unl).putInt("ftDoneHeld", held).apply();
        }
        int brk = timedOut ? Prefs.num(p, "ftBreak", 0) : 0;
        p.edit().remove("ftUntil").remove("ftStart").putInt("ftBreak", 0).putBoolean("ftInBreak", false).apply();
        if (h != null) h.removeCallbacksAndMessages(null);
        try { ((AlarmManager) c.getSystemService(Context.ALARM_SERVICE)).cancel(pi(c)); } catch (Throwable ignored) { }
        Moments.focus(c, 0);
        if (!wasBreak) QuietDigest.markEnd(c);
        String at = Places.nowAt;
        if (at != null && !at.isEmpty()) try { Spots.arrived(c, at); } catch (Throwable ignored) { }   // where you are decides again
        if (timedOut && brk > 0 && !wasBreak) {
            long bend = System.currentTimeMillis() + brk * 60000L;
            p.edit().putLong("ftUntil", bend).putLong("ftStart", System.currentTimeMillis()).putBoolean("ftInBreak", true).apply();
            if (h == null) h = new android.os.Handler(android.os.Looper.getMainLooper());
            h.postDelayed(new Runnable() { public void run() { finish(c, true); } }, brk * 60000L);
            AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
            try { am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, bend + 1000, pi(c)); } catch (Throwable t) { am.set(AlarmManager.RTC_WAKEUP, bend + 1000, pi(c)); }
            Alerts.notify(c, 7951, "Break · " + brk + " min", "Focus block done — take " + brk + " minutes");
        } else if (timedOut) Alerts.notify(c, 7951, wasBreak ? "Break over" : "Focus done", wasBreak ? "Ready for the next focus block" : (at != null && !at.isEmpty() ? "Back to " + at + "'s settings" : "Do Not Disturb is off again"));
        LiveUp.focus(c);
        final MetroStart ms = MetroStart.self;
        if (ms != null) ms.view.post(new Runnable() { public void run() { ms.refresh(); } });   // the home's focus timer ends
    }

    public static class Rx extends BroadcastReceiver {
        @Override public void onReceive(Context c, Intent i) { if (until(c) > 0 && System.currentTimeMillis() >= until(c) - 2000) finish(c, true); }
    }

    /** an unlock while focus runs (ShadeService's user-present) */
    static void unlocked(Context c) {
        if (!running(c)) return;
        android.content.SharedPreferences p = Prefs.of(c);
        p.edit().putInt("ftUnlocks", p.getInt("ftUnlocks", 0) + 1).apply();
    }

    static int unlocks(Context c) { return Prefs.of(c).getInt("ftUnlocks", 0); }

    /** crisp 1-line post-session summary shown in FOCUS for 10 min after finishing */
    static String recentSummary(Context c) {
        android.content.SharedPreferences p = Prefs.of(c);
        long at = p.getLong("ftDoneAt", 0);
        if (at <= 0 || System.currentTimeMillis() - at > 10 * 60000L) return "";
        int m = Prefs.num(p, "ftDoneMin", 0), u = Prefs.num(p, "ftDoneUnlocks", 0), h0 = Prefs.num(p, "ftDoneHeld", 0);
        return "DONE " + m + "M \u00b7 " + u + " UNLOCK" + (u == 1 ? "" : "S") + " \u00b7 " + h0 + " HELD";
    }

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
        try { java.io.FileWriter w = new java.io.FileWriter(new java.io.File(c.getFilesDir(), "focus.tsv")); w.write(b.toString()); w.close(); } catch (Throwable e) { Incidents.fail(c, "FocusTimer write", e); }
    }

    /** focused minutes per epoch day */
    static java.util.HashMap<Integer, Long> perDay(java.util.List<long[]> L) {
        java.util.HashMap<Integer, Long> m = new java.util.HashMap<Integer, Long>();
        for (long[] s : L) { int d = Days.day(s[0]); Long v = m.get(d); m.put(d, (v == null ? 0 : v) + (s[1] - s[0]) / 60000); }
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

    /** starts a work + auto-break Pomodoro cycle (e.g. 25 + 5 min) */
    static boolean startCycle(Context c, int workMin, int breakMin) {
        if (!start(c, Math.max(5, Math.min(180, workMin)))) return false;
        if (breakMin > 0) Prefs.of(c).edit().putInt("ftBreak", Math.min(30, breakMin)).apply();
        return true;
    }

    static boolean inBreak(Context c) { return until(c) > System.currentTimeMillis() && Prefs.bool(c, "ftInBreak", false); }

    /** preset picker sheet (focus, in the terminal) */
    static void presets(final MetroStart ms) {
        final Context c = ms.l;
        final boolean on = running(c) || inBreak(c);
        String[] opts = on
                ? new String[]{"End now", "15 min", "25 min", "50 min", "90 min", "25 + 5 break cycle", "50 + 10 break cycle"}
                : new String[]{"15 min", "25 min", "50 min", "90 min", "25 + 5 break cycle", "50 + 10 break cycle"};
        new Glass(c, true, null).list("Focus timer", "FOCUS", opts, -1, new Glass.Pick() { public void on(int w) {
            if (w < 0) return;
            if (on && w == 0) { finish(c, false); Metro.toast(c, "Focus off"); if (ms.homeView != null) ms.homeView.refresh(true); return; }
            int idx = on ? w - 1 : w;
            int[] wm = {15, 25, 50, 90, 25, 50}, bm = {0, 0, 0, 0, 5, 10};
            if (idx >= 0 && idx < wm.length) {
                startCycle(c, wm[idx], bm[idx]);
                Metro.toast(c, bm[idx] > 0 ? "Focus " + wm[idx] + " + " + bm[idx] + " min" : "Focus " + wm[idx] + " min");
                if (ms.homeView != null) ms.homeView.refresh(true);
            }
        } }).show();
    }

    /** a focus moment's minutes (its key): 5 to 180 */
    static int minutes(String key) {
        try { return Math.max(5, Math.min(180, Integer.parseInt(key))); } catch (Exception e) { return 25; }
    }
}
