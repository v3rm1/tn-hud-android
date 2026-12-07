package com.tokyonight.hud.live;

import android.content.Context;
import android.content.SharedPreferences;
import android.location.Location;

import java.io.File;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Locale;

/**
 * In season and where: what grows in Germany this month (the field and greenhouse season of the
 * Bundeszentrum für Ernährung's calendar, stored produce left out), and the markets and Asian grocers near home.
 *
 *   where   OpenStreetMap's markets (amenity=marketplace) and Asian grocers (shop=supermarket/convenience/deli/
 *           greengrocer named Asia, Asian, Oriental, China, Thai, Vietnam, Korea, Japan or India, or tagged with
 *           such an origin) within 5 km of home, asked once (Overpass, home rounded to 0.05 degrees) and kept in
 *           files/markets.txt for 60 days.
 *   shown   on the kitchen page and the shopping list; near one (150 m) that is open with something on the shopping
 *           list, a nudge, once a day per place (Shopping.near).
 */
final class InSeason {
    private InSeason() { }

    /** month (0 = January) -> what is in season, vegetables first */
    static final String[][] MONTHS = {
            {"kale", "leeks", "Brussels sprouts", "lamb's lettuce", "savoy cabbage", "parsnips", "salsify"},
            {"kale", "leeks", "Brussels sprouts", "lamb's lettuce", "savoy cabbage", "parsnips"},
            {"leeks", "lamb's lettuce", "wild garlic", "spinach", "radishes"},
            {"wild garlic", "asparagus", "spinach", "radishes", "rhubarb", "spring onions", "lettuce"},
            {"asparagus", "rhubarb", "spinach", "radishes", "kohlrabi", "lettuce", "spring onions", "strawberries"},
            {"asparagus", "kohlrabi", "peas", "broad beans", "courgettes", "cauliflower", "strawberries", "cherries", "gooseberries"},
            {"courgettes", "green beans", "cucumbers", "tomatoes", "fennel", "cauliflower", "cherries", "raspberries", "blueberries", "apricots"},
            {"tomatoes", "courgettes", "aubergines", "peppers", "sweetcorn", "green beans", "chanterelles", "plums", "blackberries", "plums", "early apples"},
            {"pumpkin", "tomatoes", "peppers", "sweetcorn", "chanterelles", "porcini", "red cabbage", "plums", "pears", "apples", "grapes", "Federweißer"},
            {"pumpkin", "red cabbage", "celeriac", "beetroot", "fennel", "chard", "porcini", "apples", "pears", "quinces", "walnuts", "chestnuts"},
            {"kale", "Brussels sprouts", "leeks", "parsnips", "pumpkin", "celeriac", "beetroot", "salsify", "apples", "pears", "chestnuts"},
            {"kale", "Brussels sprouts", "leeks", "lamb's lettuce", "savoy cabbage", "parsnips", "salsify", "chestnuts"},
    };

    static String[] now(Calendar k) {
        String[] a = MONTHS[k.get(Calendar.MONTH)];
        java.util.LinkedHashSet<String> s = new java.util.LinkedHashSet<String>(java.util.Arrays.asList(a));
        return s.toArray(new String[0]);
    }

    /** the first time in the year this is in season, for "new this month" */
    static boolean isNew(String item, int month) {
        String[] prev = MONTHS[(month + 11) % 12];
        for (String p : prev) if (p.equals(item)) return false;
        return true;
    }

    static String line(Calendar k) {
        StringBuilder b = new StringBuilder();
        int mo = k.get(Calendar.MONTH);
        for (String s : now(k)) { if (b.length() > 0) b.append(", "); b.append(s).append(isNew(s, mo) ? " (new)" : ""); }
        return b.toString();
    }

    // ---------------------------------------------------------------- markets and Asian grocers
    static final java.util.regex.Pattern ASIAN = java.util.regex.Pattern.compile("(?i)asia|asian|orient|china|chinese|thai|viet|korea|japan|india|indian|nepal|sri lanka|bangla|philippin|tamil");

    static File file(Context c) { return new File(c.getFilesDir(), "markets.txt"); }

    /** {name, kind ("market"/"asian"), lat, lon, opening_hours} */
    static ArrayList<String[]> places(Context c) {
        ArrayList<String[]> out = new ArrayList<String[]>();
        File f = file(c);
        if (!f.exists()) return out;
        try { for (String ln : new String(Quadrate.read(f), "UTF-8").split("\n")) { String[] x = ln.split("\t", -1); if (x.length >= 5) out.add(x); } } catch (Throwable ignored) { }
        return out;
    }

    /** AlertJob: once per 60 days, when home is known */
    static void fetch(Context c) {
        if (!Prefs.of(c).getBoolean("isOn", true)) return;
        double[] h = Places.place(c, "home");
        if (h == null) return;
        File f = file(c);
        SharedPreferences p = Prefs.of(c);
        String key = String.format(Locale.ROOT, "%.2f,%.2f", Math.round(h[0] * 20) / 20.0, Math.round(h[1] * 20) / 20.0);
        if (f.exists() && System.currentTimeMillis() - f.lastModified() < 60 * 86400000L && key.equals(p.getString("isKey", ""))) return;
        if (System.currentTimeMillis() - p.getLong("isTry", 0) < 6 * 3600000L) return;
        p.edit().putLong("isTry", System.currentTimeMillis()).apply();
        try {
            String[] ll = key.split(",");
            String around = "(around:5000," + ll[0] + "," + ll[1] + ")";
            String q = "[out:json][timeout:60];(nwr[amenity=marketplace]" + around + ";nwr[shop~\"^(supermarket|convenience|deli|greengrocer|grocery)$\"][name~\"" + ASIAN.pattern().replace("(?i)", "") + "\",i]" + around
                    + ";nwr[shop~\"^(supermarket|convenience|deli|greengrocer|grocery)$\"][origin~\"asia|china|thai|viet|korea|japan|india\",i]" + around + ";);out center tags;";
            String body = Bins.get("https://overpass-api.de/api/interpreter?data=" + Bins.enc(q));
            org.json.JSONArray el = new org.json.JSONObject(body).getJSONArray("elements");
            StringBuilder b = new StringBuilder();
            for (int i = 0; i < el.length(); i++) {
                org.json.JSONObject e = el.getJSONObject(i), t = e.optJSONObject("tags");
                if (t == null) continue;
                org.json.JSONObject ce = e.optJSONObject("center");
                double a = ce != null ? ce.optDouble("lat") : e.optDouble("lat"), o = ce != null ? ce.optDouble("lon") : e.optDouble("lon");
                if (Double.isNaN(a) || Double.isNaN(o)) continue;
                boolean market = "marketplace".equals(t.optString("amenity"));
                String name = t.optString("name", market ? "Market" : "Asian grocer").replace('\t', ' ');
                b.append(name).append('\t').append(market ? "market" : "asian").append('\t').append(String.format(Locale.ROOT, "%.6f\t%.6f", a, o))
                        .append('\t').append(t.optString("opening_hours", "").replace('\t', ' ')).append('\n');
            }
            java.io.FileOutputStream out = new java.io.FileOutputStream(f); out.write(b.toString().getBytes("UTF-8")); out.close();
            p.edit().putString("isKey", key).apply();
        } catch (Throwable ignored) { }
    }

    /** places with their distance from (lat, lon) and whether open now: {place, metres, open (1/0/-1)} sorted: open first, then near */
    static ArrayList<Object[]> near(Context c, double lat, double lon, Calendar k) {
        ArrayList<Object[]> out = new ArrayList<Object[]>();
        for (String[] p : places(c)) {
            double d = Transit.metres(lat, lon, Double.parseDouble(p[2]), Double.parseDouble(p[3]));
            out.add(new Object[]{p, d, Moods.open(p[4], k)});
        }
        java.util.Collections.sort(out, new java.util.Comparator<Object[]>() { public int compare(Object[] a, Object[] b) {
            int oa = (Integer) a[2] == 1 ? 0 : 1, ob = (Integer) b[2] == 1 ? 0 : 1;
            return oa != ob ? oa - ob : Double.compare((Double) a[1], (Double) b[1]);
        } });
        return out;
    }

    /** Shopping.near: an open market or Asian grocer within 150 m while the list has things on it */
    static void nudge(Context c, Location f) {
        if (f == null || !Prefs.of(c).getBoolean("isOn", true) || Shopping.list(c).isEmpty()) return;
        Calendar k = Calendar.getInstance();
        for (Object[] n : near(c, f.getLatitude(), f.getLongitude(), k)) {
            if ((Double) n[1] > 150) continue;
            if ((Integer) n[2] == -1) continue;
            String[] p = (String[]) n[0];
            SharedPreferences sp = Prefs.of(c);
            String key = "isTold_" + p[2] + p[3];
            if (Days.day(System.currentTimeMillis()) == sp.getInt(key, -1)) return;
            sp.edit().putInt(key, Days.day(System.currentTimeMillis())).apply();
            ArrayList<String[]> L = Shopping.list(c);
            StringBuilder sb = new StringBuilder();
            String[] ns = now(k);
            for (int i = 0; i < Math.min(5, ns.length); i++) { if (i > 0) sb.append(", "); sb.append(ns[i]); }
            String season = "market".equals(p[1]) ? " · In season: " + sb : "";
            Alerts.notify(c, Shopping.NOTE_ID, "At " + p[0] + ": " + L.size() + (L.size() == 1 ? " thing" : " things") + " to get", Shopping.joined(L, 20) + season,
                    new android.content.Intent(c, ShopAct.class));
            return;
        }
    }
}
