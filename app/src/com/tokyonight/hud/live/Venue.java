package com.tokyonight.hud.live;

import android.content.Context;
import android.content.SharedPreferences;
import android.location.Location;

import java.util.Locale;

/**
 * Venue quiet (pref vqOn). Staying in one spot (two location checks in the same ~150 m cell, about 5 minutes) within
 * 70 m of a cinema, theatre, concert hall, arts centre, place of worship or library switches the ringer to vibrate,
 * with one notification; leaving (more than 150 m away) puts it back, unless you changed it meanwhile. A ringer already
 * on vibrate or silent is left alone. Whether a spot is such a venue is asked of OpenStreetMap (Overpass) once per cell,
 * with that cell's position only, and kept (pref vq_<cell>).
 */
final class Venue {
    private Venue() { }
    static final int NOTE_ID = 4799;

    static SharedPreferences sp(Context c) { return Prefs.of(c); }
    static boolean on(Context c) { return sp(c).getBoolean("vqOn", true); }
    static boolean active(Context c) { return sp(c).getBoolean("vqActive", false); }

    static String lastCell;

    /** Places.track, every check with a fix */
    static void at(Context c, Location f) {
        if (f == null || !on(c)) return;
        SharedPreferences p = sp(c);
        if (active(c)) {                                               // in one: leaving?
            float[] d = new float[1];
            Location.distanceBetween(f.getLatitude(), f.getLongitude(), Double.longBitsToDouble(p.getLong("vqLat", 0)), Double.longBitsToDouble(p.getLong("vqLon", 0)), d);
            if (d[0] > 150 && f.getAccuracy() < 100) leave(c);
            return;
        }
        if (f.getAccuracy() > 80) { lastCell = null; return; }
        String cell = Places.cell(f);
        boolean stayed = cell.equals(lastCell);
        lastCell = cell;
        if (!stayed) return;
        String[] v = venue(c, cell, f);
        if (v == null) return;
        android.media.AudioManager am = (android.media.AudioManager) c.getSystemService(Context.AUDIO_SERVICE);
        if (am == null || am.getRingerMode() != android.media.AudioManager.RINGER_MODE_NORMAL) return;   // already quiet: yours
        try { am.setRingerMode(android.media.AudioManager.RINGER_MODE_VIBRATE); } catch (Throwable t) { return; }
        p.edit().putBoolean("vqActive", true).putLong("vqLat", Double.doubleToLongBits(Double.parseDouble(v[2]))).putLong("vqLon", Double.doubleToLongBits(Double.parseDouble(v[3]))).apply();
        Alerts.notify(c, NOTE_ID, "Vibrate at " + v[0], "A " + v[1] + ": the ringer is back when you leave.");
    }

    static void leave(Context c) {
        sp(c).edit().putBoolean("vqActive", false).apply();
        android.media.AudioManager am = (android.media.AudioManager) c.getSystemService(Context.AUDIO_SERVICE);
        try { if (am != null && am.getRingerMode() == android.media.AudioManager.RINGER_MODE_VIBRATE) am.setRingerMode(android.media.AudioManager.RINGER_MODE_NORMAL); } catch (Throwable ignored) { }
        android.app.NotificationManager nm = (android.app.NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm != null) nm.cancel(NOTE_ID);
    }

    /** {name, kind, lat, lon} of a quiet venue within 70 m of the cell, or null; asked once per cell */
    static String[] venue(Context c, String cell, Location f) {
        SharedPreferences p = sp(c);
        String k = "vq_" + cell, v = p.getString(k, null);
        if (v != null) return v.isEmpty() ? null : v.split("\t");
        try {
            String q = String.format(Locale.US, "[out:json][timeout:15];nwr(around:70,%.5f,%.5f)[amenity~\"^(cinema|theatre|place_of_worship|library|concert_hall|arts_centre)$\"];out center tags 1;",
                    f.getLatitude(), f.getLongitude());
            org.json.JSONArray el = new org.json.JSONObject(Bins.get("https://overpass-api.de/api/interpreter?data=" + Bins.enc(q))).optJSONArray("elements");
            String out = "";
            if (el != null && el.length() > 0) {
                org.json.JSONObject o = el.getJSONObject(0), t = o.optJSONObject("tags");
                double la = o.has("lat") ? o.optDouble("lat") : o.optJSONObject("center") != null ? o.optJSONObject("center").optDouble("lat") : f.getLatitude();
                double lo = o.has("lon") ? o.optDouble("lon") : o.optJSONObject("center") != null ? o.optJSONObject("center").optDouble("lon") : f.getLongitude();
                String kind = t == null ? "venue" : t.optString("amenity").replace("place_of_worship", "place of worship").replace("arts_centre", "arts centre").replace('_', ' ');
                String name = t == null ? kind : t.optString("name", kind);
                out = Bonds.clean(name) + "\t" + kind + "\t" + la + "\t" + lo;
            }
            p.edit().putString(k, out).apply();
            return out.isEmpty() ? null : out.split("\t");
        } catch (Throwable e) { return null; }
    }
}
