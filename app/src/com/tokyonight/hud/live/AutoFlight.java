package com.tokyonight.hud.live;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;

import java.util.ArrayList;

/**
 * Flight mode by itself (pref afOn): on at take-off, off after landing, from the barometer.
 *
 *   take-off  an airliner's cabin is pressurised to about 1,800-2,400 m: the cabin's pressure altitude climbs 600 m
 *             or more within 20 minutes of the ground's. That alone could be a cable car, so it also needs a flight:
 *             one in an airline, travel or Wallet notification (Moments.flight), or 180 km/h or more in the last
 *             15 minutes (the take-off roll, before the GPS loses the sky)
 *   landing   the cabin has come down at least 75 % of the way from its highest to where it left from (or you are
 *             walking), and has held within 25 m for 4 minutes
 *   switching with Shizuku, "cmd connectivity airplane-mode enable/disable"; without it a notification taps through
 *             to the setting. It is only switched off again if TN-HUD switched it on and it is still on (you may
 *             have turned it off yourself, to use the plane's Wi-Fi, say). Android keeps Wi-Fi and Bluetooth as you
 *             last had them in flight mode
 */
final class AutoFlight {
    static final int NOTE_ID = 4804;
    static final long MIN = 60000L;
    static final float CLIMB = 600, HOLD = 25;

    /** the state, fed one sample a minute: pure, so it can be tested */
    static final class State {
        final ArrayList<float[]> s = new ArrayList<float[]>();     // {minutes, pressure altitude}
        boolean up; float base, max;
        long fastAt = -1;

        /** a minute's sample; returns +1 at take-off, -1 at landing, 0 otherwise */
        int feed(long t, float alt, float kmh, boolean flightKnown, boolean walking) {
            float m = t / (float) MIN;
            if (kmh >= 180) fastAt = t;
            s.add(new float[]{m, alt});
            while (!s.isEmpty() && s.get(0)[0] < m - 30) s.remove(0);
            if (!up) {
                float low = Float.MAX_VALUE;
                for (float[] q : s) if (q[0] >= m - 20) low = Math.min(low, q[1]);
                boolean flight = flightKnown || (fastAt >= 0 && t - fastAt <= 15 * MIN);
                if (alt - low >= CLIMB && flight) { up = true; base = low; max = alt; return 1; }
                return 0;
            }
            max = Math.max(max, alt);
            boolean down = alt <= max - 0.75f * (max - base) || walking;
            float lo = Float.MAX_VALUE, hi = -Float.MAX_VALUE; int n = 0;
            for (float[] q : s) if (q[0] >= m - 4) { lo = Math.min(lo, q[1]); hi = Math.max(hi, q[1]); n++; }
            if (down && n >= 4 && hi - lo <= HOLD) { up = false; s.clear(); fastAt = -1; return -1; }
            return 0;
        }
    }

    static final State st = new State();

    static boolean on(Context c) { return Prefs.of(c).getBoolean("afOn", true); }

    static boolean plane(Context c) {
        try { return android.provider.Settings.Global.getInt(c.getContentResolver(), android.provider.Settings.Global.AIRPLANE_MODE_ON, 0) == 1; }
        catch (Throwable t) { return false; }
    }

    /** each minute (ShadeService) */
    static void tick(Context c) {
        if (!on(c)) return;
        float alt = Tracker.alt;
        if (Float.isNaN(alt)) return;                                // no barometer, or paths and climbing off
        Moments.Flight fl = Moments.flight();
        long now = System.currentTimeMillis();
        long dep = fl == null ? 0 : fl.dep > 0 ? fl.dep : fl.board;
        boolean known = fl != null && (dep == 0 || Math.abs(now - dep) <= 3 * 3600000L);
        int ev = st.feed(now, alt, Habits.speed, known, Situ.cadence() >= 60);
        SharedPreferences p = Prefs.of(c);
        if (ev > 0 && !plane(c)) {
            if (Priv.ready()) {
                Priv.run("cmd connectivity airplane-mode enable");
                p.edit().putBoolean("afBy", true).apply();
                Alerts.notify(c, NOTE_ID, "Flight mode on", "Take-off: the cabin's pressure climbed " + Math.round(alt - st.base) + " m. It goes off again after landing.");
            } else Alerts.notify(c, NOTE_ID, "Take-off: switch on flight mode", "Tap for the setting (with Shizuku, TN-HUD does it itself)",
                    new Intent(android.provider.Settings.ACTION_AIRPLANE_MODE_SETTINGS));
        } else if (ev < 0) {
            boolean mine = p.getBoolean("afBy", false);
            p.edit().putBoolean("afBy", false).apply();
            if (mine && plane(c) && Priv.ready()) {
                Priv.run("cmd connectivity airplane-mode disable");
                Alerts.notify(c, NOTE_ID, "Landed: flight mode off", "The cabin is back on the ground's pressure.");
            } else if (plane(c)) Alerts.notify(c, NOTE_ID, "Landed: switch off flight mode", "Tap for the setting",
                    new Intent(android.provider.Settings.ACTION_AIRPLANE_MODE_SETTINGS));
        }
    }
}
