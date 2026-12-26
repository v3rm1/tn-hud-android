package com.tokyonight.hud.live;

import android.app.Notification;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/**
 * What TN-HUD itself counts down to, as Android's Live Updates (Android 16; Samsung's Now Bar and status bar): kitchen
 * timers, a focus session, and the way to the next event from half an hour before you have to leave. Android counts by itself,
 * so a notification is only sent when something starts, changes or ends. Pref luOn; without it they stay ordinary, or don't come.
 */
final class LiveUp {
    private LiveUp() { }

    static final int FOCUS = 4840, LEAVE = 4841;
    static final long AHEAD = 30 * 60000L, AFTER = 5 * 60000L;
    private static volatile String leaving = "";

    static boolean on(Context c) { return Prefs.of(c).getBoolean("luOn", true); }

    /** the way to an event is shown from AHEAD before it until AFTER (pure) */
    static boolean near(long by, long now) { return now >= by - AHEAD && now < by + AFTER; }

    /** a running notification that counts down to until, asked to be a Live Update */
    static Notification.Builder live(Notification.Builder b, Context c, long until) {
        b.setOngoing(true).setOnlyAlertOnce(true).setWhen(until).setShowWhen(true).setUsesChronometer(true).setChronometerCountDown(true);
        if (on(c)) { android.os.Bundle x = new android.os.Bundle(); x.putBoolean("android.requestPromotedOngoing", true); b.addExtras(x); }   // Notification.EXTRA_REQUEST_PROMOTED_ONGOING
        return b;
    }

    private static void show(Context c, int id, String title, String text, long until, String entry, Intent open, String stop, PendingIntent stops) {
        try {
            if (android.os.Build.VERSION.SDK_INT >= 33 && c.checkSelfPermission("android.permission.POST_NOTIFICATIONS") != 0) return;
            Alerts.liveChannel(c);
            Notification.Builder b = live(Kitchen.builder(c, Alerts.LIVE).setContentTitle(title).setContentText(text), c, until);
            b.setContentIntent(PendingIntent.getActivity(c, id, open.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE));
            if (stops != null) b.addAction(new Notification.Action.Builder(null, stop, stops).build());
            c.getSystemService(android.app.NotificationManager.class).notify(id, Subs.tag(b.build(), entry));
        } catch (Throwable t) { Incidents.fail(c, "live update", t); }
    }

    /** a focus session or its break started or ended */
    static void focus(Context c) {
        long end = FocusTimer.until(c);
        if (!on(c) || end <= System.currentTimeMillis()) { Alerts.cancel(c, FOCUS); return; }
        boolean rest = Prefs.of(c).getBoolean("ftInBreak", false);
        show(c, FOCUS, rest ? "Break" : "Focus", "until " + Day.hm(end), end, Subs.MAIN, new Intent(c, HudLauncher.class), "End", PendingIntent.getBroadcast(c, FOCUS, new Intent(c, End.class), PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE));
    }

    /** each minute, off the main thread: the way to the next event */
    static void tick(Context c) {
        Moments.Leave l = on(c) ? Moments.leave(c, HudBus.data, false) : null; long now = System.currentTimeMillis();
        if (l == null || !near(l.by, now)) { if (!leaving.isEmpty()) { leaving = ""; Alerts.cancel(c, LEAVE); } return; }
        String is = l.by / 60000L + "|" + l.title + "|" + l.mode + "|" + (now >= l.by);
        if (is.equals(leaving)) return;
        leaving = is;
        show(c, LEAVE, now >= l.by ? "Leave now" : "Leave by " + Day.hm(l.by), l.title + ", " + l.mode + " about " + l.min + " min", l.by, Subs.MAIN, Moments.navigate(l.place, l.ll, l.mode), null, null);
    }

    public static class End extends BroadcastReceiver {
        @Override public void onReceive(Context c, Intent i) { FocusTimer.finish(c, false); }
    }
}
