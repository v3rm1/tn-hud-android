package com.tokyonight.hud.live;

import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.location.LocationManager;

import java.util.ArrayList;

/**
 * Arrivals and departures as they happen, with nothing of TN-HUD on screen: Android's own proximity alerts
 * (LocationManager.addProximityAlert, no Play services) round home, work and each named place. Android wakes
 * FenceRx on crossing a circle; it asks for one fix and runs Places.track, so a place's profile, the commute and
 * "remember to take" fire on time. Re-armed whenever a place changes and when the pull-down service starts.
 * Needs fine location, and "Allow all the time" for crossings while the phone sleeps.
 */
final class Fences {
    static final String ACTION = "com.tokyonight.hud.live.FENCE";
    static final int MAX = 12;

    static SharedPreferences sp(Context c) { return c.getSharedPreferences("hud", Context.MODE_PRIVATE); }

    static PendingIntent pi(Context c, int i, String name, boolean create) {
        Intent in = new Intent(ACTION).setClass(c, FenceRx.class).putExtra("place", name == null ? "" : name);
        int fl = (create ? PendingIntent.FLAG_UPDATE_CURRENT : PendingIntent.FLAG_NO_CREATE) | (android.os.Build.VERSION.SDK_INT >= 31 ? 0x02000000 : 0);   // mutable: Android adds the entering extra
        return PendingIntent.getBroadcast(c, 7300 + i, in, fl);
    }

    /** {name, lat, lon} for every place with coordinates */
    static ArrayList<Object[]> places(Context c) {
        ArrayList<Object[]> L = new ArrayList<Object[]>();
        for (String w : new String[]{"home", "work"}) { double[] p = Places.place(c, w); if (p != null) L.add(new Object[]{w, p[0], p[1]}); }
        for (Spots.Spot s : Spots.all(c)) if (s.lat != 0 || s.lon != 0) L.add(new Object[]{s.name, s.lat, s.lon});
        return L;
    }

    static void arm(Context c) {
        c = c.getApplicationContext();
        LocationManager lm = (LocationManager) c.getSystemService(Context.LOCATION_SERVICE);
        if (lm == null) return;
        for (int i = 0; i < MAX; i++) { PendingIntent old = pi(c, i, null, false); if (old != null) { try { lm.removeProximityAlert(old); } catch (Throwable ignored) { } old.cancel(); } }
        if (!sp(c).getBoolean("gfOn", true) || c.checkSelfPermission("android.permission.ACCESS_FINE_LOCATION") != 0) return;
        ArrayList<Object[]> L = places(c);
        for (int i = 0; i < Math.min(MAX, L.size()); i++) {
            Object[] p = L.get(i);
            try { lm.addProximityAlert((Double) p[1], (Double) p[2], 200f, -1, pi(c, i, (String) p[0], true)); } catch (Throwable ignored) { }
        }
    }

    /** a line for settings */
    static String state(Context c) {
        if (c.checkSelfPermission("android.permission.ACCESS_FINE_LOCATION") != 0) return "needs precise location";
        boolean bg = c.checkSelfPermission("android.permission.ACCESS_BACKGROUND_LOCATION") == 0;
        int n = Math.min(MAX, places(c).size());
        return n == 0 ? "no places with a position yet" : n + (n == 1 ? " place" : " places") + " watched" + (bg ? "" : " · only while TN-HUD is in use (allow location all the time)");
    }
}
