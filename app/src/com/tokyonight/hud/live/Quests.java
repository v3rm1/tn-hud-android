package com.tokyonight.hud.live;

import android.content.Context;
import android.content.SharedPreferences;
import android.location.Location;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.Locale;
import java.util.Random;

/**
 * Side quests (pref sqOn; search "side quests"). Every Saturday from 09:00 (or right away the first time) a named place
 * within 1.5 km that you have never been to becomes the week's quest: a café, park, viewpoint, museum, artwork, historic
 * site, bookshop, market or beer garden from OpenStreetMap (Overpass, asked once a week with your position rounded to
 * ~100 m). Places you have visited (Places' visit cells), earlier quests and anything under 300 m away are left out, and
 * the kind changes from last week's. Being within 60 m of it completes it: a buzz, a notification, and it is unlocked
 * on your map of the city (QuestAct). One reroll a week. With Ask on, the on-device model writes the brief.
 * Kept: sqCur "id\tname\tkind\tlat\tlon\tgiven\tbrief", sqDone "id\tname\tkind\tlat\tlon\tdone\n", sqSeen ",id,id,".
 */
final class Quests {
    private Quests() { }
    static final int NOTE_ID = 4794;

    static SharedPreferences sp(Context c) { return Prefs.of(c); }
    static boolean on(Context c) { return sp(c).getBoolean("sqOn", true); }

    static final class Q { String id, name, kind, brief; double lat, lon; long at; }

    static Q parse(String ln) {
        String[] f = ln.split("\t", -1);
        if (f.length < 6) return null;
        try {
            Q q = new Q(); q.id = f[0]; q.name = f[1]; q.kind = f[2]; q.lat = Double.parseDouble(f[3]); q.lon = Double.parseDouble(f[4]); q.at = Long.parseLong(f[5]);
            q.brief = f.length > 6 ? f[6] : "";
            return q;
        } catch (NumberFormatException e) { return null; }
    }

    static String line(Q q) { return q.id + "\t" + Bonds.clean(q.name) + "\t" + q.kind + "\t" + String.format(Locale.US, "%.6f\t%.6f", q.lat, q.lon) + "\t" + q.at + "\t" + Bonds.clean(q.brief == null ? "" : q.brief); }

    static Q current(Context c) { String s = sp(c).getString("sqCur", ""); return s.isEmpty() ? null : parse(s); }

    static ArrayList<Q> done(Context c) {
        ArrayList<Q> L = new ArrayList<Q>();
        for (String ln : sp(c).getString("sqDone", "").split("\n")) { Q q = parse(ln); if (q != null) L.add(q); }
        return L;
    }

    // ---------------------------------------------------------------- the kinds, from OSM tags
    static String kind(org.json.JSONObject t) {
        String a = t.optString("amenity"), tu = t.optString("tourism"), le = t.optString("leisure"), sh = t.optString("shop");
        if (a.equals("cafe")) return "café";
        if (a.equals("ice_cream")) return "ice cream";
        if (a.equals("biergarten")) return "beer garden";
        if (a.equals("library")) return "library";
        if (a.equals("marketplace")) return "market";
        if (tu.equals("viewpoint")) return "viewpoint";
        if (tu.equals("museum") || tu.equals("gallery")) return "museum";
        if (tu.equals("artwork")) return "artwork";
        if (tu.equals("attraction")) return "sight";
        if (le.equals("park") || le.equals("garden") || le.equals("nature_reserve")) return "park";
        if (!t.optString("historic").isEmpty() && !t.optString("historic").equals("memorial")) return "historic site";
        if (sh.equals("books") || sh.equals("second_hand") || sh.equals("antiques") || sh.equals("music")) return sh.equals("books") ? "bookshop" : "curio shop";
        return null;
    }

    /** a new quest near f: blocking (network), on a worker thread; null when nothing fits */
    static Q pick(Context c, Location f) throws Exception {
        double lat = Math.round(f.getLatitude() * 1000) / 1000.0, lon = Math.round(f.getLongitude() * 1000) / 1000.0;   // ~100 m
        String ar = String.format(Locale.US, "(around:1500,%.3f,%.3f)", lat, lon);
        String q = "[out:json][timeout:25];("
                + "nwr" + ar + "[amenity~\"^(cafe|ice_cream|biergarten|library|marketplace)$\"][name];"
                + "nwr" + ar + "[tourism~\"^(viewpoint|museum|gallery|artwork|attraction)$\"][name];"
                + "nwr" + ar + "[leisure~\"^(park|garden|nature_reserve)$\"][name];"
                + "nwr" + ar + "[historic~\"^(castle|monument|ruins|city_gate|tower|fort|manor|archaeological_site|building)$\"][name];"   // not memorials (Stolpersteine)
                + "nwr" + ar + "[shop~\"^(books|second_hand|antiques|music)$\"][name];"
                + ");out center tags 1500;";
        org.json.JSONArray el = new org.json.JSONObject(Bins.get("https://overpass-api.de/api/interpreter?data=" + Bins.enc(q))).optJSONArray("elements");
        if (el == null) return null;
        SharedPreferences p = sp(c);
        String seen = p.getString("sqSeen", ","), visits = p.getString("plVisits", "");
        Q last = current(c);
        ArrayList<Q> fresh = new ArrayList<Q>(), any = new ArrayList<Q>();
        for (int i = 0; i < el.length(); i++) {
            org.json.JSONObject o = el.getJSONObject(i), t = o.optJSONObject("tags");
            if (t == null || t.optString("name").isEmpty()) continue;
            String k = kind(t);
            if (k == null) continue;
            double la = o.has("lat") ? o.optDouble("lat") : o.optJSONObject("center") != null ? o.optJSONObject("center").optDouble("lat") : Double.NaN;
            double lo = o.has("lon") ? o.optDouble("lon") : o.optJSONObject("center") != null ? o.optJSONObject("center").optDouble("lon") : Double.NaN;
            if (Double.isNaN(la) || Double.isNaN(lo)) continue;
            String id = o.optString("type") + o.optLong("id");
            if (seen.contains("," + id + ",")) continue;
            float[] d = new float[1];
            Location.distanceBetween(f.getLatitude(), f.getLongitude(), la, lo, d);
            if (d[0] < 300) continue;
            Location at = new Location("q"); at.setLatitude(la); at.setLongitude(lo);
            if (visits.contains(Places.cell(at) + "|")) continue;   // you've been around there
            Q x = new Q(); x.id = id; x.name = t.optString("name"); x.kind = k; x.lat = la; x.lon = lo; x.at = System.currentTimeMillis(); x.brief = "";
            any.add(x);
            if (last == null || !k.equals(last.kind)) fresh.add(x);
        }
        ArrayList<Q> from = fresh.isEmpty() ? any : fresh;
        if (from.isEmpty()) return null;
        // every kind is equally likely, whatever the map is full of (parks and artworks would win otherwise)
        ArrayList<String> kinds = new ArrayList<String>();
        for (Q x : from) if (!kinds.contains(x.kind)) kinds.add(x.kind);
        Random r = new Random();
        String kk = kinds.get(r.nextInt(kinds.size()));
        ArrayList<Q> of = new ArrayList<Q>();
        for (Q x : from) if (x.kind.equals(kk)) of.add(x);
        return of.get(r.nextInt(of.size()));
    }

    /** set q as this week's quest, remember it was offered, and write its brief */
    static void give(Context c, Q q, boolean tell) {
        SharedPreferences p = sp(c);
        String seen = p.getString("sqSeen", ",");
        if (seen.length() > 6000) seen = "," + seen.substring(seen.length() - 4000).replaceFirst("^[^,]*,", "");
        p.edit().putString("sqCur", line(q)).putString("sqSeen", seen + q.id + ",").putLong("sqGiven", System.currentTimeMillis()).apply();
        q.brief = brief(c, q);
        p.edit().putString("sqCur", line(q)).apply();
        if (tell) Alerts.notify(c, NOTE_ID, "SIDE QUEST // " + q.name, q.brief + " · " + far(q, Places.fix), new android.content.Intent(c, QuestAct.class));
    }

    /** the mission line: from the on-device model when Ask is on, else a template */
    static String brief(Context c, Q q) {
        String plain = TEMPLATES[(int) (Math.abs(q.id.hashCode()) % TEMPLATES.length)].replace("%k", q.kind);
        if (!Ask.on(c)) return plain;
        try {
            if (!Mind.ready(c)) return plain;
            org.json.JSONObject schema = new org.json.JSONObject().put("type", "object")
                    .put("properties", new org.json.JSONObject().put("brief", new org.json.JSONObject().put("type", "string")))
                    .put("required", new org.json.JSONArray().put("brief"));
            org.json.JSONArray m = new org.json.JSONArray()
                    .put(new org.json.JSONObject().put("role", "system").put("content", "Write one short, playful side-quest brief (at most 14 words) in a cyberpunk fixer's voice, "
                            + "sending the user to this real place. No invented facts about it. Output JSON only: brief."))
                    .put(new org.json.JSONObject().put("role", "user").put("content", q.name + " (" + q.kind + ")"));
            String b = new org.json.JSONObject(Ask.complete(c, m, schema, 60)).optString("brief", "").trim();
            return b.isEmpty() || b.length() > 120 ? plain : b;
        } catch (Throwable t) { return plain; }
    }

    static final String[] TEMPLATES = {"New %k on the grid. Go see it with your own eyes.", "Unmapped %k nearby. Recon it and report back.",
            "A %k you've never clocked. Walk in, look around, walk out.", "Fixer's tip: a %k off your usual routes. Worth the detour.",
            "Your map has a blank spot. There's a %k in it."};

    /** "900 m NE" from where you are, or "" */
    static String far(Q q, Location f) {
        if (q == null || f == null) return "";
        float[] d = new float[2];
        Location.distanceBetween(f.getLatitude(), f.getLongitude(), q.lat, q.lon, d);
        String dir = PeakAct.DIRS[(int) Math.round(((d[1] + 360) % 360) / 22.5) % 16];
        return (d[0] < 1000 ? Math.round(d[0] / 10) * 10 + " m " : String.format(Locale.US, "%.1f km ", d[0] / 1000)) + dir;
    }

    // ---------------------------------------------------------------- the week (AlertJob) and arriving (Places.track)
    static void weekly(Context c) {
        if (!on(c)) return;
        Location f = Places.fix;
        if (f == null) return;
        SharedPreferences p = sp(c);
        Calendar k = Calendar.getInstance();
        long given = p.getLong("sqGiven", 0);
        boolean first = given == 0;
        boolean saturday = k.get(Calendar.DAY_OF_WEEK) == Calendar.SATURDAY && k.get(Calendar.HOUR_OF_DAY) >= 9 && k.get(Calendar.HOUR_OF_DAY) < 20;
        if (!first && !(saturday && System.currentTimeMillis() - given > 3 * 86400000L)) return;
        if (System.currentTimeMillis() - p.getLong("sqTried", 0) < 3 * 3600000L) return;   // Overpass busy or nothing near: not every 15 min
        p.edit().putLong("sqTried", System.currentTimeMillis()).apply();
        try { Q q = pick(c, f); if (q != null) give(c, q, true); } catch (Throwable ignored) { }
    }

    /** one reroll a week: true when a new quest was given */
    static boolean reroll(Context c) {
        SharedPreferences p = sp(c);
        int wk = Days.day(System.currentTimeMillis()) / 7;
        Location f = Places.fix;
        if (p.getInt("sqReroll", -1) == wk || f == null) return false;
        try {
            Q q = pick(c, f);
            if (q == null) return false;
            p.edit().putInt("sqReroll", wk).apply();
            give(c, q, false);
            return true;
        } catch (Throwable t) { return false; }
    }

    static boolean canReroll(Context c) { return sp(c).getInt("sqReroll", -1) != Days.day(System.currentTimeMillis()) / 7; }

    /** each fix: within 60 m of the quest completes it */
    static void at(Context c, Location f) {
        if (f == null || f.getAccuracy() > 80 || !on(c)) return;
        Q q = current(c);
        if (q == null) return;
        float[] d = new float[1];
        Location.distanceBetween(f.getLatitude(), f.getLongitude(), q.lat, q.lon, d);
        if (d[0] > 60) return;
        SharedPreferences p = sp(c);
        q.at = System.currentTimeMillis();
        String L = p.getString("sqDone", "");
        p.edit().putString("sqDone", L + line(q).replaceAll("\t[^\t]*$", "") + "\n").remove("sqCur").apply();
        int n = done(c).size();
        MetroFx.pattern(c, MetroFx.HACK);
        Alerts.notify(c, NOTE_ID, "QUEST COMPLETE // " + q.name, n + (n == 1 ? " place" : " places") + " unlocked on your map. Next quest on Saturday.",
                new android.content.Intent(c, QuestAct.class));
    }
}
