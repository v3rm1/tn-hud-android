package com.tokyonight.hud.live;

import android.content.SharedPreferences;

import java.util.Calendar;
import java.util.Locale;

/**
 * Situational lock screen (pref lkSitu, on by default): what the phone is doing decides what the lock screen is.
 *   NAVIGATING  a turn-by-turn notification is up (Google Maps, Waze, OsmAnd, Organic Maps): the whole screen is the
 *               next turn, a huge arrow with the distance and the street; tap opens the navigation
 *   DRIVING     a car's Bluetooth is connected: the track and the next event, notifications as one line, no message text
 *   LISTENING   headphones are on (Bluetooth or wired) and something is playing: the screen is three huge transport
 *               bands (previous, play / pause, next) to hit without looking; drag up or down on it for volume
 *   MEETING     a timed calendar event is on now: its title and the time left, as a countdown
 *   AMBIENT     on home Wi-Fi late (lkAmbFrom..lkAmbTo, 21 to 7): a quiet paper-grey clock and the one notification
 *               that matters (a message or a high-importance one), nothing else
 *   NIGHT       elsewhere between lkNightFrom and lkNightTo (23 to 6): the lock screen turns dim red
 *   NORMAL      otherwise
 * The first that applies wins. Nothing changes the ringer or Do Not Disturb by itself.
 */
final class Situ {
    static final int NORMAL = 0, NAVIGATING = 1, DRIVING = 2, MEETING = 3, NIGHT = 4, LISTENING = 5, AMBIENT = 6;
    static final String[] NAME = {"", "NAVIGATING", "DRIVING", "IN A MEETING", "NIGHT", "LISTENING", "AMBIENT"};
    static final String[] NAV_PKGS = {"com.google.android.apps.maps", "com.waze", "net.osmand", "net.osmand.plus", "app.organicmaps", "com.here.app.maps"};

    static boolean on(SharedPreferences p) { return p == null || p.getBoolean("lkSitu", true); }

    static int mode(SharedPreferences p, HudRenderer.Data d, long now) {
        if (!on(p)) return NORMAL;
        if (nav() >= 0) return NAVIGATING;
        if (p == null || p.getBoolean("lkSituCar", true)) for (Devices.D dv : Devices.connected()) if (dv.kind == Devices.K_CAR) return DRIVING;
        if ((p == null || p.getBoolean("lkSituListen", true)) && Link.mediaActive() && headphones()) return LISTENING;
        if (meeting(d, now) >= 0) return MEETING;
        if ((p == null || p.getBoolean("lkSituAmbient", true)) && atHome() && between(now, p == null ? 21 : p.getInt("lkAmbFrom", 21), p == null ? 7 : p.getInt("lkAmbTo", 7))) return AMBIENT;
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
        return between(now, p == null ? 23 : p.getInt("lkNightFrom", 23), p == null ? 6 : p.getInt("lkNightTo", 6));
    }

    static boolean between(long now, int from, int to) {
        Calendar k = Calendar.getInstance(); k.setTimeInMillis(now);
        int hr = k.get(Calendar.HOUR_OF_DAY);
        return from > to ? (hr >= from || hr < to) : (hr >= from && hr < to);
    }

    /** on the Wi-Fi the carry check knows as home */
    static boolean atHome() {
        android.content.Context c = Devices.app;
        if (c == null) return false;
        String h = Devices.home(c), w = Devices.wifiNow;
        return h != null && h.equals(w);
    }

    /** Bluetooth earbuds or headphones connected, or a wired headset */
    static boolean headphones() {
        for (Devices.D dv : Devices.connected()) if (dv.kind == Devices.K_EARBUDS) return true;
        try {
            android.media.AudioManager am = (android.media.AudioManager) Devices.app.getSystemService(android.content.Context.AUDIO_SERVICE);
            return am != null && am.isWiredHeadsetOn();
        } catch (Throwable e) { return false; }
    }

    // ---- the next turn, read from the navigation notification's words
    static final int T_STRAIGHT = 0, T_LEFT = 1, T_RIGHT = 2, T_SLIGHT_L = 3, T_SLIGHT_R = 4, T_SHARP_L = 5, T_SHARP_R = 6, T_UTURN = 7, T_ROUND = 8, T_ARRIVE = 9;

    static int turn(String s) {
        String t = s == null ? "" : s.toLowerCase(Locale.ROOT);
        if (t.contains("u-turn") || t.contains("make a u")) return T_UTURN;
        if (t.contains("roundabout") || t.contains("rotary") || t.contains("traffic circle")) return T_ROUND;
        if (t.contains("arrive") || t.contains("destination") || t.contains("you have arrived")) return T_ARRIVE;
        boolean l = t.contains("left"), r = t.contains("right");
        if (t.contains("sharp")) return l ? T_SHARP_L : r ? T_SHARP_R : T_STRAIGHT;
        if (t.contains("slight") || t.contains("keep") || t.contains("bear") || t.contains("fork")) return l ? T_SLIGHT_L : r ? T_SLIGHT_R : T_STRAIGHT;
        if (l && !r) return T_LEFT;
        if (r && !l) return T_RIGHT;
        return T_STRAIGHT;
    }

    /** "250 m" / "1.2 km" / "0.3 mi" in the text, or "" */
    static String distance(String s) {
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("(\\d+(?:[.,]\\d+)?)\\s?(km|m|mi|ft|yd)\\b").matcher(s == null ? "" : s);
        return m.find() ? m.group(1) + " " + m.group(2) : "";
    }

    /** "32 MIN LEFT" / "1 H 05 LEFT" */
    static String left(long ms) {
        long m = Math.max(0, (ms + 59999) / 60000);
        return m < 60 ? m + " MIN LEFT" : (m / 60) + " H " + String.format(Locale.US, "%02d", m % 60) + " LEFT";
    }
}
