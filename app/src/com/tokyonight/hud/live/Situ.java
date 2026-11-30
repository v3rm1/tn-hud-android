package com.tokyonight.hud.live;

import android.content.SharedPreferences;

import java.util.Calendar;
import java.util.Locale;

/**
 * Situational lock screen (pref lkSitu, on by default): what the phone is doing decides what the lock screen leads with.
 *   NAVIGATING  a turn-by-turn notification is up (Google Maps, Waze, OsmAnd, Organic Maps): its next step, large
 *   DRIVING     a car's Bluetooth is connected: the track and the next event, notifications as one line, no message text
 *   MEETING     a timed calendar event is on now: its title and the time left, as a countdown
 *   NIGHT       between lkNightFrom and lkNightTo (23 and 6 by default): the lock screen turns dim red
 *   NORMAL      otherwise
 * The first that applies wins. Nothing changes the ringer or Do Not Disturb by itself.
 */
final class Situ {
    static final int NORMAL = 0, NAVIGATING = 1, DRIVING = 2, MEETING = 3, NIGHT = 4;
    static final String[] NAME = {"", "NAVIGATING", "DRIVING", "IN A MEETING", "NIGHT"};
    static final String[] NAV_PKGS = {"com.google.android.apps.maps", "com.waze", "net.osmand", "net.osmand.plus", "app.organicmaps", "com.here.app.maps"};

    static boolean on(SharedPreferences p) { return p == null || p.getBoolean("lkSitu", true); }

    static int mode(SharedPreferences p, HudRenderer.Data d, long now) {
        if (!on(p)) return NORMAL;
        if (nav() >= 0) return NAVIGATING;
        if (p == null || p.getBoolean("lkSituCar", true)) for (Devices.D dv : Devices.connected()) if (dv.kind == Devices.K_CAR) return DRIVING;
        if (meeting(d, now) >= 0) return MEETING;
        if (night(p, now)) return NIGHT;
        return NORMAL;
    }

    /** the notification index of a navigation app's ongoing guidance, or -1 */
    static int nav() {
        String[] pk = Link.nPkg;
        for (int i = 0; i < pk.length; i++) for (String n : NAV_PKGS) if (n.equals(pk[i]) && i < Link.nTitle.length && Link.nTitle[i] != null && !Link.nTitle[i].isEmpty()) return i;
        return -1;
    }

    /** the calendar slot (0 or 1) of a timed event happening now, or -1 */
    static int meeting(HudRenderer.Data d, long now) {
        if (d == null) return -1;
        for (int i = 0; i < Math.min(2, d.calN); i++)
            if (!d.calAll[i] && d.calB[i] <= now && now < d.calE[i]) return i;
        return -1;
    }

    static boolean night(SharedPreferences p, long now) {
        if (p != null && !p.getBoolean("lkSituNight", true)) return false;
        int from = p == null ? 23 : p.getInt("lkNightFrom", 23), to = p == null ? 6 : p.getInt("lkNightTo", 6);
        Calendar k = Calendar.getInstance(); k.setTimeInMillis(now);
        int hr = k.get(Calendar.HOUR_OF_DAY);
        return from > to ? (hr >= from || hr < to) : (hr >= from && hr < to);
    }

    /** "32 MIN LEFT" / "1 H 05 LEFT" */
    static String left(long ms) {
        long m = Math.max(0, (ms + 59999) / 60000);
        return m < 60 ? m + " MIN LEFT" : (m / 60) + " H " + String.format(Locale.US, "%02d", m % 60) + " LEFT";
    }
}
