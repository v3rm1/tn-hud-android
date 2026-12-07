package com.tokyonight.hud.live;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;

/**
 * The dinner countdown (KitchenAct's DINNER page): dishes from the saved recipes and a time to serve; each dish is
 * worked backwards from that time, its last step ending as it is served and each step before ending where the next
 * begins (Recipe.stepMinutes), and every step is a cue (Kitchen, kind "step") that buzzes when it is time.
 *
 *   guests     an event in the calendar around the time to serve (2 h either side) gives the dinner its name and
 *              the number of guests (its attendees, at least 2); the dishes are scaled to it.
 *   prefs      dnIds (recipe ids), dnServe (ms), dnGuests, dnEvent.
 */
final class Dinner {
    private Dinner() { }

    static SharedPreferences sp(Context c) { return Prefs.of(c); }

    static ArrayList<String> ids(Context c) {
        ArrayList<String> L = new ArrayList<String>();
        for (String s : sp(c).getString("dnIds", "").split(",")) if (!s.isEmpty()) L.add(s);
        return L;
    }

    static void setIds(Context c, ArrayList<String> L) {
        StringBuilder b = new StringBuilder();
        for (String s : L) { if (b.length() > 0) b.append(','); b.append(s); }
        sp(c).edit().putString("dnIds", b.toString()).apply();
    }

    static void toggle(Context c, String id) {
        ArrayList<String> L = ids(c);
        if (!L.remove(id)) L.add(id);
        setIds(c, L);
    }

    /** {start ms, dish name, step index, step text, minutes}, by time */
    static ArrayList<Object[]> plan(ArrayList<Recipe> dishes, long serve) {
        ArrayList<Object[]> out = new ArrayList<Object[]>();
        for (Recipe r : dishes) {
            int[] m = Recipe.stepMinutes(r);
            long end = serve;
            for (int i = r.steps.size() - 1; i >= 0; i--) {
                long start = end - m[i] * 60000L;
                out.add(new Object[]{start, r.name, i, r.steps.get(i), m[i]});
                end = start;
            }
        }
        Collections.sort(out, new Comparator<Object[]>() { public int compare(Object[] a, Object[] b) {
            int k = Long.compare((Long) a[0], (Long) b[0]);
            return k != 0 ? k : Integer.compare((Integer) a[2], (Integer) b[2]);
        } });
        return out;
    }

    /** the first sentence of a step, for a notification */
    static String gist(String step) {
        String s = step.split("(?<=[.!?])\\s")[0];
        return s.length() > 120 ? s.substring(0, 117) + "…" : s;
    }

    static ArrayList<Recipe> dishes(Context c) {
        ArrayList<Recipe> out = new ArrayList<Recipe>();
        for (String id : ids(c)) { Recipe r = Recipe.load(c, id); if (r != null) out.add(r); }
        return out;
    }

    /** every step from now on as a cue; the earlier plan's cues go */
    static int arm(Context c) {
        Kitchen.cancelKind(c, "step", null);
        long serve = sp(c).getLong("dnServe", 0), now = System.currentTimeMillis();
        if (serve <= now) return 0;
        int n = 0;
        long last = -1;
        for (Object[] p : plan(dishes(c), serve)) {
            long at = (Long) p[0];
            if (at <= now) continue;
            String title = "Now · " + p[1];
            if (at == last) title = "Now · " + p[1] + " (with the one before)";
            Kitchen.add(c, at, "step", title, gist((String) p[3]));
            last = at; n++;
        }
        Kitchen.add(c, serve, "step", "Serve", "Dinner is ready" + (sp(c).getString("dnEvent", "").isEmpty() ? "" : " · " + sp(c).getString("dnEvent", "")));
        return n;
    }

    /** {title, guests} of a calendar event within 2 h of t; null when there is none */
    static Object[] event(Context c, long t) {
        if (c.checkSelfPermission("android.permission.READ_CALENDAR") != 0) return null;
        android.database.Cursor q = null;
        try {
            android.net.Uri.Builder u = android.provider.CalendarContract.Instances.CONTENT_URI.buildUpon();
            android.content.ContentUris.appendId(u, t - 2 * 3600000L); android.content.ContentUris.appendId(u, t + 2 * 3600000L);
            q = c.getContentResolver().query(u.build(), new String[]{android.provider.CalendarContract.Instances.TITLE, android.provider.CalendarContract.Instances.EVENT_ID,
                    android.provider.CalendarContract.Instances.ALL_DAY}, null, null, android.provider.CalendarContract.Instances.BEGIN);
            while (q != null && q.moveToNext()) {
                if (q.getInt(2) != 0) continue;
                String title = q.getString(0);
                int n = attendees(c, q.getLong(1));
                return new Object[]{title == null ? "Dinner" : title, Math.max(2, n)};
            }
        } catch (Throwable ignored) { } finally { if (q != null) q.close(); }
        return null;
    }

    static int attendees(Context c, long eventId) {
        android.database.Cursor q = null;
        try {
            q = c.getContentResolver().query(android.provider.CalendarContract.Attendees.CONTENT_URI, new String[]{android.provider.CalendarContract.Attendees._ID},
                    android.provider.CalendarContract.Attendees.EVENT_ID + "=?", new String[]{String.valueOf(eventId)}, null);
            return q == null ? 0 : q.getCount();
        } catch (Throwable e) { return 0; } finally { if (q != null) q.close(); }
    }
}
