package com.tokyonight.hud.live;

import android.content.Context;

/**
 * The phone's quiet states as a few mono words by the date, on the lock and the home (in place of the old status line):
 * DND (Do Not Disturb in any form), FOCUS (a focus session), VPN, and the alarm when one is set within 12 hours.
 * Read at most every 5 seconds.
 */
final class Glyphs {
    private Glyphs() { }

    static volatile String last = ""; static volatile long at;

    static String line(Context c, HudRenderer.Data d) {
        long now = System.currentTimeMillis();
        if (now - at < 5000L) return last;
        at = now;
        StringBuilder b = new StringBuilder();
        try {
            android.app.NotificationManager nm = (android.app.NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
            if (nm != null && nm.getCurrentInterruptionFilter() > android.app.NotificationManager.INTERRUPTION_FILTER_ALL) add(b, "DND");
        } catch (Throwable ignored) { }
        try { if (FocusTimer.running(c) || Moments.focusing(c)) add(b, "FOCUS"); } catch (Throwable ignored) { }
        if (d != null && d.vpn) add(b, "VPN");
        try {
            long al = Moments.nextAlarm(c);
            if (al > now && al - now < 12 * 3600000L) add(b, "ALARM " + Day.hm(al));
        } catch (Throwable ignored) { }
        last = b.toString();
        return last;
    }

    static void add(StringBuilder b, String s) { if (b.length() > 0) b.append(" · "); b.append(s); }
}
