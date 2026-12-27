package com.tokyonight.hud.live;

import android.content.Context;
import android.content.SharedPreferences;
import android.location.Location;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.Locale;

/**
 * Weekend plan (pref wkOn; WeekendAct, search "weekend"). Friday from 14:00 (or when you open it) one plan for Saturday
 * and Sunday, from:
 *   weather   Open-Meteo's hourly forecast at your position (rounded to ~1 km) for both days
 *   free time the calendar's busy times (Plan.busy, 30 minutes either side)
 *   a walk    the driest free two hours between 10:00 and 17:00, mildest first, to a walk side quest (Quests.moodPick)
 *   dinner    Saturday 19:30, or Sunday 19:00 if Saturday's evening is taken, at a romantic-dinner side quest open then
 *   someone   the person the reconnect suggestion picks (Bonds), offered for the dinner with a message ready
 * Each part has three options to swap between. With Ask on, the on-device model writes the headline.
 * Kept as pref wkPlan (JSON) for the weekend it is for (wkFor, the Saturday's epoch day).
 */
final class Weekend {
    private Weekend() { }
    static final int NOTE_ID = 4796;

    static SharedPreferences sp(Context c) { return Prefs.of(c); }
    static boolean on(Context c) { return sp(c).getBoolean("wkOn", true); }

    /** the coming (or current) Saturday's epoch day */
    static int saturday() {
        Calendar k = Calendar.getInstance();
        int dow = k.get(Calendar.DAY_OF_WEEK);
        int add = dow == Calendar.SUNDAY ? -1 : (Calendar.SATURDAY - dow);
        return Days.day(System.currentTimeMillis()) + add;
    }

    static Calendar at(int day, int h, int m) {
        Calendar k = Calendar.getInstance();
        k.setTimeInMillis(day * 86400000L + 43200000L);
        k.set(Calendar.HOUR_OF_DAY, h); k.set(Calendar.MINUTE, m); k.set(Calendar.SECOND, 0); k.set(Calendar.MILLISECOND, 0);
        return k;
    }

    static org.json.JSONObject plan(Context c) {
        SharedPreferences p = sp(c);
        if (p.getInt("wkFor", -1) != saturday()) return null;
        try { return new org.json.JSONObject(p.getString("wkPlan", "")); } catch (Throwable t) { return null; }
    }

    /** AlertJob: Friday 14:00 to 20:00, once */
    static void friday(Context c) {
        if (!on(c)) return;
        Calendar k = Calendar.getInstance();
        if (k.get(Calendar.DAY_OF_WEEK) != Calendar.FRIDAY || k.get(Calendar.HOUR_OF_DAY) < 14 || k.get(Calendar.HOUR_OF_DAY) >= 20) return;
        SharedPreferences p = sp(c);
        if (p.getInt("wkTold", -1) == saturday()) return;
        if (System.currentTimeMillis() - p.getLong("wkTried", 0) < 2 * 3600000L) return;
        p.edit().putLong("wkTried", System.currentTimeMillis()).apply();
        org.json.JSONObject pl = plan(c);
        if (pl == null) pl = make(c);
        if (pl == null) return;
        p.edit().putInt("wkTold", saturday()).apply();
        Alerts.notify(c, NOTE_ID, pl.optString("headline", "Your weekend plan"), summary(pl), new android.content.Intent(c, WeekendAct.class));
    }

    static String summary(org.json.JSONObject pl) {
        StringBuilder b = new StringBuilder();
        org.json.JSONArray it = pl.optJSONArray("items");
        for (int i = 0; it != null && i < it.length(); i++) {
            org.json.JSONObject o = cur(it.optJSONObject(i));
            if (o == null) continue;
            if (b.length() > 0) b.append(" · ");
            b.append(when(it.optJSONObject(i).optLong("at"))).append(' ').append(it.optJSONObject(i).optString("what")).append(' ').append(o.optString("name"));
        }
        return b.toString();
    }

    static String when(long ms) { return new java.text.SimpleDateFormat("EEE HH:mm", Locale.UK).format(new java.util.Date(ms)); }

    /** the option shown for an item */
    static org.json.JSONObject cur(org.json.JSONObject item) {
        if (item == null) return null;
        org.json.JSONArray o = item.optJSONArray("opts");
        return o == null || o.length() == 0 ? null : o.optJSONObject(item.optInt("sel") % o.length());
    }

    /** build and keep the plan; blocking (network, maybe the model) */
    static org.json.JSONObject make(Context c) {
        Location f = Places.fix;
        if (f == null) return null;
        try {
            int sat = saturday();
            org.json.JSONObject pl = new org.json.JSONObject();
            // weather, hourly, both days
            java.text.SimpleDateFormat df = new java.text.SimpleDateFormat("yyyy-MM-dd", Locale.US);
            String d0 = df.format(new java.util.Date(sat * 86400000L + 43200000L)), d1 = df.format(new java.util.Date((sat + 1) * 86400000L + 43200000L));
            org.json.JSONObject h = new org.json.JSONObject(Bins.get(String.format(Locale.US, "https://api.open-meteo.com/v1/forecast?latitude=%.2f&longitude=%.2f"
                    + "&hourly=temperature_2m,precipitation_probability&timezone=auto&start_date=%s&end_date=%s", f.getLatitude(), f.getLongitude(), d0, d1))).optJSONObject("hourly");
            float[] temp = new float[48]; int[] pop = new int[48];
            for (int i = 0; i < 48; i++) { temp[i] = Float.NaN; pop[i] = 100; }
            if (h != null) {
                org.json.JSONArray tt = h.optJSONArray("temperature_2m"), pp = h.optJSONArray("precipitation_probability");
                for (int i = 0; i < 48 && tt != null && i < tt.length(); i++) { temp[i] = (float) tt.optDouble(i, Double.NaN); pop[i] = pp == null ? 0 : pp.optInt(i, 0); }
            }
            pl.put("wx", new org.json.JSONArray().put(dayLine("Sat", temp, pop, 0)).put(dayLine("Sun", temp, pop, 24)));
            ArrayList<long[]> busy = Plan.busy(c, at(sat, 0, 0).getTimeInMillis(), at(sat + 2, 0, 0).getTimeInMillis());
            org.json.JSONArray items = new org.json.JSONArray();

            // a walk: the driest free two hours between 10 and 17, milder first
            int bestDay = -1, bestH = -1; double bestS = -1e9;
            for (int d = 0; d < 2; d++) for (int hh = 10; hh <= 15; hh++) {
                long a = at(sat + d, hh, 0).getTimeInMillis(), b = a + 2 * 3600000L;
                if (a < System.currentTimeMillis() || overlaps(busy, a, b)) continue;
                int rain = Math.max(pop[d * 24 + hh], pop[d * 24 + hh + 1]);
                float t = Float.isNaN(temp[d * 24 + hh]) ? 10 : temp[d * 24 + hh];
                double s = -rain + Math.min(t, 22) * 0.8 - (d == 0 ? 0 : 0.5);
                if (s > bestS) { bestS = s; bestDay = d; bestH = hh; }
            }
            if (bestDay >= 0) {
                int dryTo = bestH; while (dryTo < 21 && pop[bestDay * 24 + dryTo] < 40) dryTo++;
                ArrayList<Quests.Opt> o = Quests.moodPick(c, f, Moods.WALK, null, at(sat + bestDay, bestH, 0), 3);
                if (!o.isEmpty()) items.put(item("walk", at(sat + bestDay, bestH, 0).getTimeInMillis(), 120,
                        pop[bestDay * 24 + bestH] >= 40 ? "rain likely, take a jacket" : dryTo > bestH + 2 ? "dry until " + dryTo + ":00" : "dry for it", o, null));
            }
            // dinner: Saturday 19:30, else Sunday 19:00
            long dn = at(sat, 19, 30).getTimeInMillis();
            if (overlaps(busy, dn, dn + 2 * 3600000L)) dn = at(sat + 1, 19, 0).getTimeInMillis();
            if (!overlaps(busy, dn, dn + 2 * 3600000L) && dn > System.currentTimeMillis()) {
                Calendar k = Calendar.getInstance(); k.setTimeInMillis(dn);
                ArrayList<Quests.Opt> o = Quests.moodPick(c, f, Moods.DINNER, null, k, 3);
                String[] who = null;
                try {
                    Bonds.Pick bp = Bonds.compute(c, Days.day(System.currentTimeMillis()), false);
                    if (bp != null && !bp.drift && bp.key != null) who = new String[]{bp.key, bp.name};
                } catch (Throwable ignored) { }
                if (!o.isEmpty()) items.put(item("dinner", dn, 120, null, o, who));
            }
            pl.put("items", items);
            pl.put("headline", headline(c, pl));
            sp(c).edit().putString("wkPlan", pl.toString()).putInt("wkFor", sat).apply();
            return pl;
        } catch (Throwable t) { return null; }
    }

    static boolean overlaps(ArrayList<long[]> busy, long a, long b) { for (long[] x : busy) if (x[0] < b && x[1] > a) return true; return false; }

    static String dayLine(String d, float[] t, int[] p, int o) {
        float mn = 99, mx = -99; int rainFrom = -1;
        for (int i = 9; i <= 21; i++) {
            if (!Float.isNaN(t[o + i])) { mn = Math.min(mn, t[o + i]); mx = Math.max(mx, t[o + i]); }
            if (rainFrom < 0 && p[o + i] >= 50) rainFrom = i;
        }
        if (mx < -90) return d + " · no forecast";
        return String.format(Locale.US, "%s %.0f–%.0f°", d, mn, mx).replace('-', '−').replace('–', '–') + (rainFrom < 0 ? " · dry" : rainFrom <= 9 ? " · rain" : " · rain from " + rainFrom);
    }

    static org.json.JSONObject item(String what, long at, int min, String note, ArrayList<Quests.Opt> o, String[] who) throws Exception {
        org.json.JSONObject it = new org.json.JSONObject().put("what", what).put("at", at).put("min", min).put("sel", 0);
        if (note != null) it.put("note", note);
        if (who != null) it.put("whoKey", who[0]).put("who", who[1]);
        org.json.JSONArray a = new org.json.JSONArray();
        for (Quests.Opt x : o) a.put(new org.json.JSONObject().put("name", x.q.name).put("sub", x.sub).put("lat", x.q.lat).put("lon", x.q.lon).put("id", x.q.id).put("kind", x.q.kind));
        it.put("opts", a);
        return it;
    }

    static String headline(Context c, org.json.JSONObject pl) {
        String plain = "Your weekend plan";
        if (!Ask.on(c)) return plain;
        try {
            if (!Mind.ready(c)) return plain;
            org.json.JSONObject schema = new org.json.JSONObject().put("type", "object").put("properties", new org.json.JSONObject()
                    .put("headline", new org.json.JSONObject().put("type", "string"))).put("required", new org.json.JSONArray().put("headline"));
            org.json.JSONArray m = new org.json.JSONArray()
                    .put(new org.json.JSONObject().put("role", "system").put("content", Ask.voice(c) + "Write one playful headline (at most 10 words) in a cyberpunk fixer's voice for this weekend plan. No invented facts. Output JSON only: headline."))
                    .put(new org.json.JSONObject().put("role", "user").put("content", pl.optJSONArray("wx") + "\n" + summary(pl)));
            String s = new org.json.JSONObject(Ask.complete(c, m, schema, 40)).optString("headline", "").trim();
            return s.isEmpty() || s.length() > 90 ? plain : s;
        } catch (Throwable t) { return plain; }
    }

    static void save(Context c, org.json.JSONObject pl) { sp(c).edit().putString("wkPlan", pl.toString()).apply(); }
}
