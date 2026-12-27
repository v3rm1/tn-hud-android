package com.tokyonight.hud.live;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.Locale;

/**
 * Nearby stories: while you walk, the Wikipedia article about the place you're passing. Every 2 minutes and after
 * moving 120 m, Wikipedia's geosearch (English, else German) lists the articles within 200 m; the nearest one not
 * shown in the last 30 days becomes the story, with the first sentence of its introduction.
 */
final class Stories {
    static final class Story { String title, line, url; float dist; long at; }
    static volatile Story story;
    static volatile long lastAt; static volatile double lastLat, lastLon;

    static void tick(final Context c) {
        final SharedPreferences p = Prefs.of(c);
        if (!p.getBoolean("stOn", true)) return;
        Story s = story;
        if (s != null && System.currentTimeMillis() - s.at > 20 * 60000L) story = null;
        boolean walking = Tracker.rec != null || Habits.mode() == Habits.M_WALK;
        final android.location.Location f = Places.fix;
        if (!walking || f == null || f.getAccuracy() > 60 || System.currentTimeMillis() - lastAt < 2 * 60000L) return;
        if (lastAt > 0 && Transit.metres(lastLat, lastLon, f.getLatitude(), f.getLongitude()) < 120) return;
        lastAt = System.currentTimeMillis(); lastLat = f.getLatitude(); lastLon = f.getLongitude();
        Bg.thread(new Runnable() { public void run() {
            for (String lang : new String[]{"en", "de"}) {
                try {
                    String base = "https://" + lang + ".wikipedia.org/w/api.php?format=json&action=query";
                    org.json.JSONArray g = new org.json.JSONObject(Sky.get(base + String.format(Locale.US, "&list=geosearch&gsradius=300&gslimit=10&gscoord=%.3f|%.3f", f.getLatitude(), f.getLongitude())))
                            .getJSONObject("query").getJSONArray("geosearch");
                    String shown = p.getString("stShown", "");
                    for (int i = 0; i < g.length(); i++) {
                        org.json.JSONObject o = g.getJSONObject(i);
                        String id = lang + o.getLong("pageid");
                        int at = shown.indexOf(id + "@");
                        if (at >= 0) {
                            try {
                                long t = Long.parseLong(shown.substring(at + id.length() + 1).split(",")[0]);
                                if (System.currentTimeMillis() - t < 30 * 86400000L) continue;
                            } catch (Exception ignored) {
                                continue;
                            }
                        }
                        org.json.JSONObject pg = new org.json.JSONObject(Sky.get(base + "&prop=extracts&exintro=1&explaintext=1&exsentences=1&pageids=" + o.getLong("pageid")))
                                .getJSONObject("query").getJSONObject("pages").getJSONObject(String.valueOf(o.getLong("pageid")));
                        Story s = new Story();
                        s.title = o.getString("title"); s.dist = (float) o.getDouble("dist"); s.at = System.currentTimeMillis();
                        s.line = pg.optString("extract", "").replaceAll("\\s*\\([^)]*\\)", "").trim();
                        s.url = "https://" + lang + ".wikipedia.org/?curid=" + o.getLong("pageid");
                        story = s;
                        String sh = shown + id + "@" + s.at + ",";
                        if (sh.length() > 4000) sh = sh.substring(sh.length() - 4000);
                        p.edit().putString("stShown", sh).apply();
                        return;
                    }
                    if (g.length() > 0) return;                           // all seen lately: nothing new here
                } catch (Throwable ignored) { }
            }
        } }).start();
    }
}
