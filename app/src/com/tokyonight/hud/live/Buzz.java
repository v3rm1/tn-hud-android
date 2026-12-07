package com.tokyonight.hud.live;

import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.location.Location;
import android.location.LocationManager;

import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Buzz guidance: walk to a place with the phone in your pocket. It points at the place itself (as the crow flies), so
 * at a corner take the street that goes most its way. The GPS every 2 seconds; your course from it while you walk.
 *
 *   two short     turn left (the place is 40 degrees or more to your left)
 *   one long      turn right
 *   three short   it is behind you
 *   three long    you are there (within 25 m); guidance ends
 * A turn buzzes after two fixes in a row agree, and again at most every 15 seconds while you stay off course; on course
 * it is quiet. A quiet notification shows the place and the distance, with STOP. It ends by itself after 3 hours.
 * Started from search ("buzz me home", "buzz me to work"), a geo: link, or Share › Buzz me there from a maps app.
 */
final class Buzz {
    private Buzz() { }
    static final int NOTE_ID = 4808;
    static final long[] LEFT = {0, 70, 110, 70}, RIGHT = {0, 380}, BACK = {0, 60, 90, 60, 90, 60}, THERE = {0, 400, 160, 400, 160, 400};

    static volatile double tLat = Double.NaN, tLon;
    static volatile String tName;
    static long startedAt, lastBuzz, lastNote;
    static int pending;                                             // the side of the last fix that was off course (-1, 1, 2)
    static Location prev;
    static android.location.LocationListener gps;

    static boolean running() { return gps != null; }

    // ---------------------------------------------------------------- pure, tested

    /** what to signal for a course and the bearing to the place: 0 on course, -1 left, 1 right, 2 behind */
    static int side(double course, double toPlace) {
        double r = Below.rel(course, toPlace);
        if (Math.abs(r) >= 140) return 2;
        if (Math.abs(r) < 40) return 0;
        return r < 0 ? -1 : 1;
    }

    static final Pattern AT = Pattern.compile("(?:@|[?&](?:q|ll|query|destination|daddr)=|geo:|!3d)(-?\\d{1,2}\\.\\d+)(?:,|%2C|!4d)\\s*(-?\\d{1,3}\\.\\d+)");
    static final Pattern PAIR = Pattern.compile("(-?\\d{1,2}\\.\\d{3,})\\s*,\\s*(-?\\d{1,3}\\.\\d{3,})");

    /** {lat, lon} in a geo: link, a maps URL or text with coordinates; null when there are none */
    static double[] coords(String s) { return coords(s, false); }

    /** strict: only coordinates marked as such (@, q=, geo:, !3d), for whole pages */
    static double[] coords(String s, boolean strict) {
        if (s == null) return null;
        Matcher m = AT.matcher(s);
        if (!m.find()) { if (strict) return null; m = PAIR.matcher(s); if (!m.find()) return null; }
        double a = Double.parseDouble(m.group(1)), o = Double.parseDouble(m.group(2));
        if (Math.abs(a) > 90 || Math.abs(o) > 180 || (a == 0 && o == 0)) return null;
        return new double[]{a, o};
    }

    // ---------------------------------------------------------------- running
    static void start(Context c0, double lat, double lon, String name) {
        final Context c = c0.getApplicationContext();
        stop(c, false);
        if (c.checkSelfPermission("android.permission.ACCESS_FINE_LOCATION") != 0) { Metro.toast(c, "Buzz guidance needs the location permission"); return; }
        LocationManager lm = (LocationManager) c.getSystemService(Context.LOCATION_SERVICE);
        if (lm == null) return;
        tLat = lat; tLon = lon; tName = name; startedAt = System.currentTimeMillis(); lastBuzz = 0; lastNote = 0; pending = 0; prev = null;
        gps = new android.location.LocationListener() {
            public void onLocationChanged(Location l) { fix(c, l); }
            public void onStatusChanged(String p, int s, android.os.Bundle b) { }
            public void onProviderEnabled(String p) { }
            public void onProviderDisabled(String p) { }
        };
        try { lm.requestLocationUpdates(LocationManager.GPS_PROVIDER, 2000, 0, gps, android.os.Looper.getMainLooper()); }
        catch (Throwable t) { gps = null; return; }
        MetroFx.wave(c, new long[]{0, 40, 60, 40}, new int[]{0, 200, 0, 200});
        note(c, "Waiting for the GPS…");
    }

    static void stop(Context c, boolean tell) {
        LocationManager lm = (LocationManager) c.getSystemService(Context.LOCATION_SERVICE);
        if (gps != null && lm != null) try { lm.removeUpdates(gps); } catch (Throwable ignored) { }
        gps = null; prev = null;
        Alerts.cancel(c, NOTE_ID);
        if (tell) { Metro.toast(c, "Buzz guidance off"); Prefs.of(c).edit().remove("erStops").apply(); }   // STOP ends an errand route too
    }

    static void fix(Context c, Location l) {
        if (gps == null) return;
        long now = System.currentTimeMillis();
        if (now - startedAt > 3 * 3600000L) { stop(c, false); return; }
        if (l.hasAccuracy() && l.getAccuracy() > 30) return;
        double d = Transit.metres(l.getLatitude(), l.getLongitude(), tLat, tLon);
        if (d <= 25) {
            buzz(c, THERE);
            stop(c, false);
            String here = tName;
            if (Errands.arrived(c)) Metro.toast(c, "At " + here + " · next: " + tName);   // the errand route goes on
            else Alerts.notify(c, NOTE_ID, "You're there", here);
            return;
        }
        double course = Double.NaN;
        if (l.hasBearing() && l.hasSpeed() && l.getSpeed() > 0.6f) course = l.getBearing();
        else if (prev != null && Transit.metres(prev.getLatitude(), prev.getLongitude(), l.getLatitude(), l.getLongitude()) >= 8)
            course = Below.bearing(prev.getLatitude(), prev.getLongitude(), l.getLatitude(), l.getLongitude());
        if (prev == null || Transit.metres(prev.getLatitude(), prev.getLongitude(), l.getLatitude(), l.getLongitude()) >= 8) prev = l;
        if (now - lastNote > 10000) { lastNote = now; note(c, dist(d) + " to go"); }
        if (Double.isNaN(course)) return;                             // standing still: no course to correct
        int s = side(course, Below.bearing(l.getLatitude(), l.getLongitude(), tLat, tLon));
        if (s == 0) { pending = 0; return; }
        if (s != pending) { pending = s; return; }                    // wait for a second fix to agree
        if (now - lastBuzz < 15000) return;
        lastBuzz = now;
        buzz(c, s == -1 ? LEFT : s == 1 ? RIGHT : BACK);
    }

    static void buzz(Context c, long[] t) {
        int[] a = new int[t.length];
        for (int i = 1; i < t.length; i += 2) a[i] = 255;
        MetroFx.wave(c, t, a);
    }

    static String dist(double m) { return m < 1000 ? Math.round(m / 10) * 10 + " m" : String.format(Locale.ROOT, "%.1f km", m / 1000); }

    static void note(Context c, String text) {
        PendingIntent stop = PendingIntent.getActivity(c, NOTE_ID, new Intent(c, BuzzAct.class).putExtra("stop", true).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        Alerts.live(c, NOTE_ID, "Buzzing you to " + tName, text + " · two short: left, one long: right, three short: behind you", null, stop);
    }
}
