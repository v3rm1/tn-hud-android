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
        c.getSharedPreferences("hud", Context.MODE_PRIVATE).edit().putLong("ftUntil", end).apply();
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
        c.getSharedPreferences("hud", Context.MODE_PRIVATE).edit().remove("ftUntil").apply();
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

    /** the tile's minutes: 5 to 180, in fives */
    static int minutes(String key) {
        try { return Math.max(5, Math.min(180, Integer.parseInt(key))); } catch (Exception e) { return 25; }
    }
}
