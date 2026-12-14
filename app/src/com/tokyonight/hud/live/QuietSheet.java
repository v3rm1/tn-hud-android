package com.tokyonight.hud.live;

import android.app.AlarmManager;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.media.AudioManager;

/**
 * Timed Silence & DND Sheet (replaces One UI's "Mute for 1h/2h/3h" popup):
 *   30 min, 1 h, 2 h, Until next alarm, or Cancel timed silence.
 * Saves the previous ringer mode / DND filter and restores it automatically via an exact alarm (QuietSheet$Rx).
 */
final class QuietSheet {
    private QuietSheet() { }

    static long until(Context c) { return Prefs.lng(c, "qtUntil", 0); }

    static boolean active(Context c) { return until(c) > System.currentTimeMillis(); }

    static PendingIntent pi(Context c) {
        return PendingIntent.getBroadcast(c, 7960, new Intent(c, Rx.class), PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    static void show(final Context c) {
        final boolean on = active(c);
        HudRenderer.Data d = HudBus.data;
        final long alarmAt = d != null && d.alarmAt > System.currentTimeMillis() + 60000L ? d.alarmAt : -1;
        java.util.ArrayList<String> L = new java.util.ArrayList<String>();
        final java.util.ArrayList<Long> dur = new java.util.ArrayList<Long>();
        if (on) { L.add("Restore sound now (ends " + Day.hm(until(c)) + ")"); dur.add(-1L); }
        L.add("Quiet for 30 min"); dur.add(30 * 60000L);
        L.add("Quiet for 1 hour"); dur.add(60 * 60000L);
        L.add("Quiet for 2 hours"); dur.add(120 * 60000L);
        if (alarmAt > 0) { L.add("Until next alarm (" + Day.hm(alarmAt) + ")"); dur.add(alarmAt - System.currentTimeMillis()); }
        new Glass(c, true, null).list("Timed silence", "QUIET", L.toArray(new String[0]), -1, new Glass.Pick() { public void on(int w) {
            if (w < 0 || w >= dur.size()) return;
            long ms = dur.get(w);
            if (ms < 0) { restore(c); Metro.toast(c, "Sound restored"); }
            else { start(c, System.currentTimeMillis() + ms); Metro.toast(c, "Quiet until " + Day.hm(System.currentTimeMillis() + ms)); }
        } }).show();
    }

    static void start(Context c, long endAt) {
        SharedPreferences sp = Prefs.of(c);
        AudioManager am = (AudioManager) c.getSystemService(Context.AUDIO_SERVICE);
        NotificationManager nm = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
        if (!active(c)) {
            int r0 = am != null ? am.getRingerMode() : AudioManager.RINGER_MODE_NORMAL;
            int d0 = nm != null ? nm.getCurrentInterruptionFilter() : NotificationManager.INTERRUPTION_FILTER_ALL;
            sp.edit().putInt("qtPrevRinger", r0).putInt("qtPrevDnd", d0).apply();
        }
        sp.edit().putLong("qtUntil", endAt).apply();
        QuietDigest.markStart(c);
        try { if (am != null) am.setRingerMode(AudioManager.RINGER_MODE_VIBRATE); } catch (Throwable ignored) { }
        try { if (nm != null && nm.isNotificationPolicyAccessGranted()) nm.setInterruptionFilter(NotificationManager.INTERRUPTION_FILTER_PRIORITY); } catch (Throwable ignored) { }
        AlarmManager alm = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
        if (alm != null) {
            try { alm.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, endAt, pi(c)); }
            catch (Throwable t) { try { alm.set(AlarmManager.RTC_WAKEUP, endAt, pi(c)); } catch (Throwable ignored) { } }
        }
    }

    static void restore(Context c) {
        SharedPreferences sp = Prefs.of(c);
        int r0 = Prefs.num(sp, "qtPrevRinger", AudioManager.RINGER_MODE_NORMAL);
        int d0 = Prefs.num(sp, "qtPrevDnd", NotificationManager.INTERRUPTION_FILTER_ALL);
        sp.edit().remove("qtUntil").apply();
        QuietDigest.markEnd(c);
        try { ((AlarmManager) c.getSystemService(Context.ALARM_SERVICE)).cancel(pi(c)); } catch (Throwable ignored) { }
        try {
            NotificationManager nm = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
            if (nm != null && nm.isNotificationPolicyAccessGranted()) nm.setInterruptionFilter(d0);
        } catch (Throwable ignored) { }
        try {
            AudioManager am = (AudioManager) c.getSystemService(Context.AUDIO_SERVICE);
            if (am != null) am.setRingerMode(r0);
        } catch (Throwable ignored) { }
    }

    public static class Rx extends BroadcastReceiver {
        @Override public void onReceive(Context c, Intent i) {
            if (until(c) > 0 && System.currentTimeMillis() >= until(c) - 2000L) restore(c);
        }
    }
}
