package com.tokyonight.hud.live;

import android.app.AlarmManager;
import android.app.Notification;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;

import java.util.ArrayList;
import java.util.Locale;

/**
 * Kitchen cues: the deck's timers, the dinner countdown's steps and the ferments' checks, each an exact alarm
 * (Kitchen.Rx) kept in pref kcCues ("id \t at \t kind \t label \t text" lines) so a reboot or a killed process loses
 * none (Boot re-arms them through rearm).
 *
 *   timer   a countdown notification per timer while it runs (Android's own chronometer, no updates needed); when it
 *           is up, the alarm sound on the alarm stream until STOP (an insistent notification on channel "kitchen",
 *           high importance), and a buzz.
 *   step    a dinner step: a buzz and a notification on the same channel without the looping sound.
 *   fer     a ferment's check ("feed it", "burp the jar"): a plain notification.
 */
final class Kitchen {
    private Kitchen() { }
    static final int RUN_ID = 4810, RING_ID = 4820, STEP_ID = 4830, FER_ID = 4831;
    static final String CH = "kitchen";

    static SharedPreferences sp(Context c) { return Prefs.of(c); }

    /** {id, at, kind, label, text} */
    static ArrayList<String[]> cues(Context c) {
        ArrayList<String[]> L = new ArrayList<String[]>();
        for (String ln : sp(c).getString("kcCues", "").split("\n")) { String[] f = ln.split("\t", -1); if (f.length >= 5) L.add(f); }
        return L;
    }

    static void save(Context c, ArrayList<String[]> L) {
        StringBuilder b = new StringBuilder();
        for (String[] f : L) b.append(f[0]).append('\t').append(f[1]).append('\t').append(f[2]).append('\t').append(f[3].replace('\t', ' ').replace('\n', ' '))
                .append('\t').append(f[4].replace('\t', ' ').replace('\n', ' ')).append('\n');
        sp(c).edit().putString("kcCues", b.toString()).apply();
    }

    static PendingIntent pi(Context c, int id) {
        return PendingIntent.getBroadcast(c, 9000 + id, new Intent(c, Rx.class).putExtra("id", id), PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    static void arm(Context c, int id, long at) {
        AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
        try { am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi(c, id)); }
        catch (Throwable t) { try { am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi(c, id)); } catch (Throwable ignored) { } }
    }

    /** a new cue; returns its id */
    static synchronized int add(Context c, long at, String kind, String label, String text) {
        ArrayList<String[]> L = cues(c);
        int id = 0;
        for (String[] f : L) id = Math.max(id, Integer.parseInt(f[0]));
        id = (id + 1) % 900;
        L.add(new String[]{String.valueOf(id), String.valueOf(at), kind, label, text == null ? "" : text});
        save(c, L);
        arm(c, id, at);
        if ("timer".equals(kind)) running(c);
        return id;
    }

    static synchronized boolean extend(Context c, int id, int addMin) {
        ArrayList<String[]> L = cues(c);
        boolean found = false;
        long now = System.currentTimeMillis();
        for (String[] f : L) if (Integer.parseInt(f[0]) == id) {
            long cur = Math.max(now, Long.parseLong(f[1])) + addMin * 60000L;
            f[1] = String.valueOf(cur);
            arm(c, id, cur);
            found = true;
        }
        if (found) { save(c, L); running(c); }
        return found;
    }

    static synchronized void cancel(Context c, int id) {
        ArrayList<String[]> L = cues(c);
        for (int i = L.size() - 1; i >= 0; i--) if (Integer.parseInt(L.get(i)[0]) == id) L.remove(i);
        save(c, L);
        try { ((AlarmManager) c.getSystemService(Context.ALARM_SERVICE)).cancel(pi(c, id)); } catch (Throwable ignored) { }
        running(c);
    }

    /** every cue of a kind (the dinner plan re-made, a ferment ended) */
    static synchronized void cancelKind(Context c, String kind, String labelPrefix) {
        for (String[] f : cues(c)) if (f[2].equals(kind) && (labelPrefix == null || f[3].startsWith(labelPrefix))) cancel(c, Integer.parseInt(f[0]));
    }

    static ArrayList<String[]> timers(Context c) {
        ArrayList<String[]> out = new ArrayList<String[]>();
        long now = System.currentTimeMillis();
        for (String[] f : cues(c)) if ("timer".equals(f[2]) && Long.parseLong(f[1]) > now - 1000) out.add(f);
        return out;
    }

    static int startTimer(Context c, String label, double minutes) {
        return add(c, System.currentTimeMillis() + Math.round(minutes * 60000), "timer", label, "");
    }

    static void rearm(Context c) {
        long now = System.currentTimeMillis();
        ArrayList<String[]> keep = new ArrayList<String[]>();
        for (String[] f : cues(c)) {
            long at = Long.parseLong(f[1]);
            if (at < now - 15 * 60000L) continue;                         // long past: dropped
            keep.add(f);
            arm(c, Integer.parseInt(f[0]), Math.max(at, now + 2000));
        }
        save(c, keep);
        running(c);
    }

    // ---------------------------------------------------------------- notifications
    @SuppressWarnings("deprecation")
    static void channel(Context c) {
        try {
            NotificationManager nm = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
            android.app.NotificationChannel ch = new android.app.NotificationChannel(CH, "Kitchen timers", 4 /* IMPORTANCE_HIGH */);
            ch.setDescription("Cooking timers ringing, the dinner countdown's steps");
            android.net.Uri u = android.media.RingtoneManager.getDefaultUri(android.media.RingtoneManager.TYPE_ALARM);
            ch.setSound(u,
                    new android.media.AudioAttributes.Builder().setUsage(android.media.AudioAttributes.USAGE_ALARM).setContentType(android.media.AudioAttributes.CONTENT_TYPE_SONIFICATION).build());
            ch.enableVibration(true);
            ch.setBypassDnd(true);
            nm.createNotificationChannel(ch);
        } catch (Throwable ignored) { }
    }

    @SuppressWarnings("deprecation")
    static Notification.Builder builder(Context c, String channel) {
        Notification.Builder b;
        try { b = new android.app.Notification.Builder(c, channel); }
        catch (Throwable t) { b = new Notification.Builder(c); }
        return b.setSmallIcon(c.getResources().getIdentifier("ic_stat", "drawable", c.getPackageName())).setColor(0xFF7AA2F7);
    }

    /** the running timers' countdowns: one ongoing notification each (up to 10) */
    static void running(Context c) {
        try {
            if (c.checkSelfPermission("android.permission.POST_NOTIFICATIONS") != 0 && android.os.Build.VERSION.SDK_INT >= 33) return;
            NotificationManager nm = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
            ArrayList<String[]> T = timers(c);
            long now = System.currentTimeMillis();
            for (int k = 0; k < 10; k++) {
                if (k >= T.size() || Long.parseLong(T.get(k)[1]) <= now) { nm.cancel(RUN_ID + k); continue; }
                String[] f = T.get(k);
                Alerts.live(c, RUN_ID + k, f[3], "", null, null);      // makes the live channel; replaced at once below
                Notification.Builder b = builder(c, Alerts.LIVE).setContentTitle(f[3]).setContentText("Ends " + Days.hm(Long.parseLong(f[1])))
                        .setOngoing(true).setOnlyAlertOnce(true).setWhen(Long.parseLong(f[1])).setShowWhen(true).setUsesChronometer(true)
                        .setContentIntent(PendingIntent.getActivity(c, RUN_ID + k, new Intent(c, KitchenAct.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE))
                        .addAction(0, "CANCEL", stopPi(c, Integer.parseInt(f[0])));
                if (android.os.Build.VERSION.SDK_INT >= 24) b.setChronometerCountDown(true);
                nm.notify(RUN_ID + k, Subs.tag(b.build(), "Kitchen"));
            }
        } catch (Throwable ignored) { }
    }

    static PendingIntent stopPi(Context c, int id) {
        return PendingIntent.getBroadcast(c, 9500 + id, new Intent(c, Rx.class).putExtra("id", id).putExtra("stop", true), PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    static void ring(Context c, int id, String title, String text, boolean loud) {
        try {
            if (c.checkSelfPermission("android.permission.POST_NOTIFICATIONS") != 0 && android.os.Build.VERSION.SDK_INT >= 33) return;
            channel(c);
            Notification.Builder b = builder(c, CH).setContentTitle(title).setContentText(text).setStyle(new Notification.BigTextStyle().bigText(text))
                    .setAutoCancel(true).setCategory(loud ? Notification.CATEGORY_ALARM : Notification.CATEGORY_REMINDER)
                    .setContentIntent(PendingIntent.getActivity(c, RING_ID + id % 10, new Intent(c, KitchenAct.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE));
            if (loud) b.addAction(0, "STOP", PendingIntent.getBroadcast(c, 9800 + id % 10, new Intent(c, Rx.class).putExtra("hush", RING_ID + id % 10), PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE));
            Notification n = b.build();
            if (loud) n.flags |= Notification.FLAG_INSISTENT;
            ((NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE)).notify(loud ? RING_ID + id % 10 : STEP_ID, Subs.tag(n, "Kitchen"));
        } catch (Throwable ignored) { }
        MetroFx.wave(c, new long[]{0, 400, 200, 400, 200, 400}, new int[]{0, 255, 0, 255, 0, 255});
    }

    public static class Rx extends BroadcastReceiver {
        @Override public void onReceive(Context c, Intent i) {
            int hush = i.getIntExtra("hush", 0);
            if (hush > 0) { Alerts.cancel(c, hush); return; }
            int id = i.getIntExtra("id", -1);
            String[] cue = null;
            for (String[] f : cues(c)) if (Integer.parseInt(f[0]) == id) cue = f;
            if (i.getBooleanExtra("stop", false)) { cancel(c, id); return; }
            if (cue == null) return;
            cancel(c, id);
            if ("timer".equals(cue[2])) ring(c, id, cue[3] + " · done", "Timer up at " + Days.hm(System.currentTimeMillis()), true);
            else if ("step".equals(cue[2])) ring(c, id, cue[3], cue[4], false);
            else Alerts.notify(c, FER_ID, cue[3], cue[4], new Intent(c, FermentAct.class));
        }
    }

    static String left(long ms) {
        long s = Math.max(0, ms / 1000);
        return s >= 3600 ? String.format(Locale.ROOT, "%d:%02d:%02d", s / 3600, s / 60 % 60, s % 60) : String.format(Locale.ROOT, "%d:%02d", s / 60, s % 60);
    }
}
