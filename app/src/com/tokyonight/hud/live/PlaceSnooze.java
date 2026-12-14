package com.tokyonight.hud.live;

import android.content.Context;

import java.util.ArrayList;
import java.util.Locale;

/**
 * Location-based notification snooze: hold any notification in MetroShade -> "AT HOME" or "AT WORK"
 * to dismiss it now and resurface it automatically when Spots.arrived(c, place) fires.
 */
final class PlaceSnooze {
    private PlaceSnooze() { }

    static final String PREF = "psSnoozed";

    static String encodeLine(String place, String app, String title, String text) {
        return clean(place) + "\t" + clean(app) + "\t" + clean(title) + "\t" + clean(text);
    }

    private static String clean(String s) {
        return s == null ? "" : s.replace('\t', ' ').replace('\n', ' ').trim();
    }

    static void snooze(Context c, String place, String key, String app, String title, String text) {
        if (place == null || place.trim().isEmpty()) return;
        String cur = Prefs.str(c, PREF, "");
        String line = encodeLine(place, app, title, text);
        String next = cur.isEmpty() ? line : cur + "\n" + line;
        Prefs.of(c).edit().putString(PREF, next).apply();
        if (key != null && !key.isEmpty()) Link.send(c, "dismiss", key, 0);
    }

    /** called from Spots.arrived: pops and notifies all items snoozed for this place */
    static int onArrive(Context c, String place) {
        if (place == null || place.trim().isEmpty()) return 0;
        String cur = Prefs.str(c, PREF, "");
        if (cur.isEmpty()) return 0;
        String needle = place.trim().toLowerCase(Locale.ROOT);
        ArrayList<String> keep = new ArrayList<String>();
        int fired = 0;
        for (String ln : cur.split("\n")) {
            if (ln.trim().isEmpty()) continue;
            String[] f = ln.split("\t", 4);
            if (f.length >= 3 && f[0].trim().toLowerCase(Locale.ROOT).equals(needle)) {
                String head = (f[1].isEmpty() ? "" : f[1] + " \u00b7 ") + f[2];
                String body = f.length >= 4 && !f[3].isEmpty() ? f[3] : "Arrived at " + place;
                Alerts.notify(c, 7970 + (fired % 20), head, body);
                fired++;
            } else {
                keep.add(ln);
            }
        }
        if (fired > 0) {
            StringBuilder b = new StringBuilder();
            for (String k : keep) { if (b.length() > 0) b.append('\n'); b.append(k); }
            if (b.length() == 0) Prefs.of(c).edit().remove(PREF).apply();
            else Prefs.of(c).edit().putString(PREF, b.toString()).apply();
        }
        return fired;
    }
}
