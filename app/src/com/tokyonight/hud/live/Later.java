package com.tokyonight.hud.live;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;

import java.util.ArrayList;

/**
 * Snooze to a place: hold a notification in the panel and pick a place; it is dismissed now and comes back as a
 * TN-HUD notification (a tap opens its app) when you next arrive there (Places.track, or a proximity alert).
 * Kept on the phone in pref ltList (left out of backups), twenty at most, for a week.
 * Reply later: or pick a time (in an hour, this evening, tomorrow morning): the notification itself is snoozed
 * (Android's own snooze, through TN-HUD Link) and comes back then, with its reply button and all.
 */
final class Later {
    /** the times on offer now: {label, minutes from now}; this evening only before 18:00, tomorrow 09:00 always */
    static ArrayList<Object[]> times(java.util.Calendar now) {
        ArrayList<Object[]> out = new ArrayList<Object[]>();
        out.add(new Object[]{"1 H", 60});
        int m = now.get(java.util.Calendar.HOUR_OF_DAY) * 60 + now.get(java.util.Calendar.MINUTE);
        if (m < 18 * 60) out.add(new Object[]{"19:00", 19 * 60 - m});
        else if (m < 20 * 60) out.add(new Object[]{"21:00", 21 * 60 - m});
        out.add(new Object[]{"TOMORROW 09:00", 24 * 60 - m + 9 * 60});
        return out;
    }

    /** notification i back in so many minutes (Android's snooze); false when it can't be snoozed */
    static boolean snooze(Context c, int i, int minutes) {
        String key = i < Link.nKey.length ? Link.nKey[i] : null;
        if (key == null) return false;
        Link.send(c, "snooze", key, minutes);
        return true;
    }

    static SharedPreferences sp(Context c) { return c.getSharedPreferences("hud", Context.MODE_PRIVATE); }

    static String clean(String s) { return s == null ? "" : s.replace('|', '/').replace('\n', ' '); }

    static void add(Context c, String place, String pkg, String app, String title, String text) {
        ArrayList<String> L = lines(c);
        L.add(0, clean(place) + "|" + clean(pkg) + "|" + clean(app) + "|" + clean(title) + "|" + clean(text) + "|" + System.currentTimeMillis());
        while (L.size() > 20) L.remove(L.size() - 1);
        save(c, L);
    }

    static ArrayList<String> lines(Context c) {
        ArrayList<String> L = new ArrayList<String>();
        for (String ln : sp(c).getString("ltList", "").split("\n")) if (!ln.isEmpty()) L.add(ln);
        return L;
    }

    static void save(Context c, ArrayList<String> L) { sp(c).edit().putString("ltList", android.text.TextUtils.join("\n", L)).apply(); }

    /** how many wait for this place */
    static int waiting(Context c, String place) { int n = 0; for (String ln : lines(c)) if (ln.startsWith(place + "|")) n++; return n; }

    /** arrived: everything kept for this place comes back (and anything older than a week goes) */
    static void arrived(Context c, String place) {
        ArrayList<String> L = lines(c), keep = new ArrayList<String>();
        long now = System.currentTimeMillis();
        int k = 0;
        for (String ln : L) {
            String[] f = ln.split("\\|", -1);
            if (f.length < 6) continue;
            long at = 0; try { at = Long.parseLong(f[5]); } catch (NumberFormatException ignored) { }
            if (now - at > 7 * 86400000L) continue;
            if (!f[0].equals(place)) { keep.add(ln); continue; }
            Intent open = c.getPackageManager().getLaunchIntentForPackage(f[1]);
            String head = (f[3].isEmpty() ? f[2] : f[3]);
            Alerts.notify(c, 7500 + (k++ % 20), head, (f[4].isEmpty() ? "" : f[4] + " · ") + "kept for " + place + (f[2].isEmpty() ? "" : " from " + f[2]), open);
        }
        if (keep.size() != L.size()) save(c, keep);
    }
}
