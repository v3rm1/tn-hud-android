package com.tokyonight.hud.live;

import android.content.Context;
import android.content.SharedPreferences;

import java.io.File;
import java.util.HashMap;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Mannheim's Quadrate: addresses like "Q7 12" or "N2, 4" (a block, A to U without J, 1 to 7, and a house number).
 *
 *   where      OpenStreetMap tags them as addr:place "Q7" with a house number, and each block as a city_block; asked
 *              for once (Overpass, the city centre's fixed box, nothing about you), kept in files/quadrate.txt for 180
 *              days, only while home or where you are is within 40 km of Mannheim.
 *   found      in a message in the pull-down (chips for the map and buzz guidance), in an event's place (when to leave,
 *              Moments.geocode, where the phone's geocoder doesn't know them), and in search ("Q7 12", or "Q7" for the
 *              block). In messages and places only an address that exists counts, so "A5 10 km" isn't one.
 */
final class Quadrate {
    private Quadrate() { }
    static final double LAT = 49.4875, LON = 8.4660;
    static final Pattern ADDR = Pattern.compile("(?<![\\p{L}\\p{N}])([A-IK-U])\\s?([1-7])(?:\\s*,\\s*|\\s+)(\\d{1,3})(?:\\s?([a-hA-H]))?(?![\\p{L}\\p{N}])");
    static final Pattern BLOCK = Pattern.compile("^\\s*([A-IK-Ua-ik-u])\\s?([1-7])\\s*$");

    static volatile HashMap<String, double[]> map;                 // "Q7" and "Q7 12" -> {lat, lon}

    static File file(Context c) { return new File(c.getFilesDir(), "quadrate.txt"); }

    static HashMap<String, double[]> load(Context c) {
        HashMap<String, double[]> m = map;
        if (m != null) return m;
        m = new HashMap<String, double[]>();
        File f = file(c);
        if (f.exists()) try { m = parse(new String(read(f), "UTF-8")); } catch (Throwable ignored) { }
        map = m;
        return m;
    }

    static byte[] read(File f) throws java.io.IOException {
        byte[] b = new byte[(int) f.length()];
        java.io.DataInputStream in = new java.io.DataInputStream(new java.io.FileInputStream(f)); in.readFully(b); in.close();
        return b;
    }

    /** lines "Q7\t12\tlat\tlon" (an address) or "Q7\t\tlat\tlon" (a block) */
    static HashMap<String, double[]> parse(String s) {
        HashMap<String, double[]> m = new HashMap<String, double[]>();
        for (String ln : s.split("\n")) {
            String[] x = ln.split("\t");
            if (x.length < 4) continue;
            try { m.put(x[1].isEmpty() ? x[0] : x[0] + " " + x[1], new double[]{Double.parseDouble(x[2]), Double.parseDouble(x[3])}); } catch (NumberFormatException ignored) { }
        }
        return m;
    }

    /** a house number's place in a block: the number itself, else a range that holds it ("1-10", "6-7") */
    static double[] house(HashMap<String, double[]> m, String block, int n) {
        double[] p = m.get(block + " " + n);
        if (p != null) return p;
        for (java.util.Map.Entry<String, double[]> e : m.entrySet()) {
            String k = e.getKey();
            if (!k.startsWith(block + " ")) continue;
            Matcher r = Pattern.compile("^(\\d+)\\s*[-–/]\\s*(\\d+)$").matcher(k.substring(block.length() + 1));
            if (r.find() && n >= Integer.parseInt(r.group(1)) && n <= Integer.parseInt(r.group(2))) return e.getValue();
        }
        return null;
    }

    /** the first Quadrate address in a text that exists: {label, lat, lon}; null when there is none */
    static Object[] find(Context c, String text) { return text == null ? null : find(load(c), text); }

    static Object[] find(HashMap<String, double[]> m, String text) {
        if (m.isEmpty()) return null;
        Matcher a = ADDR.matcher(text);
        while (a.find()) {
            String block = a.group(1) + a.group(2);
            int n; try { n = Integer.parseInt(a.group(3)); } catch (NumberFormatException e) { continue; }
            double[] p = house(m, block, n);
            if (p != null) return new Object[]{block + " " + n + (a.group(4) == null ? "" : a.group(4).toLowerCase(Locale.ROOT)), p[0], p[1]};
        }
        return null;
    }

    /** for search: an address, or a block alone ("q7") */
    static Object[] search(Context c, String q) {
        HashMap<String, double[]> m = load(c);
        String t = q.trim();
        if (t.length() < 2) return null;
        t = Character.toUpperCase(t.charAt(0)) + t.substring(1);
        Matcher b = BLOCK.matcher(t);
        if (b.find()) {
            String k = b.group(1).toUpperCase(Locale.ROOT) + b.group(2);
            double[] p = m.get(k);
            return p == null ? null : new Object[]{k, p[0], p[1]};
        }
        Matcher a = ADDR.matcher(t);
        if (!a.find() || a.start() > 0) return null;
        return find(m, t);
    }

    static boolean near(Context c) {
        double[] h = Places.place(c, "home");
        android.location.Location f = Places.fix;
        return (h != null && Transit.metres(h[0], h[1], LAT, LON) < 40000) || (f != null && Transit.metres(f.getLatitude(), f.getLongitude(), LAT, LON) < 40000);
    }

    /** AlertJob */
    static void fetch(Context c) {
        File f = file(c);
        if (f.exists() && System.currentTimeMillis() - f.lastModified() < 180 * 86400000L) return;
        if (!near(c)) return;
        SharedPreferences p = Prefs.of(c);
        if (System.currentTimeMillis() - p.getLong("qdTry", 0) < 6 * 3600000L) return;
        p.edit().putLong("qdTry", System.currentTimeMillis()).apply();
        try {
            String bb = "(49.474,8.452,49.498,8.484)";
            String q = "[out:json][timeout:90];(nwr[\"addr:place\"~\"^[A-IK-U] ?[1-7]$\"][\"addr:housenumber\"]" + bb + ";nwr[\"addr:street\"~\"^[A-IK-U] ?[1-7]$\"][\"addr:housenumber\"]" + bb
                    + ";way[\"place\"=\"city_block\"][\"name\"~\"^[A-IK-U] ?[1-7]$\"]" + bb + ";);out center;";
            java.net.HttpURLConnection h = (java.net.HttpURLConnection) new java.net.URL("https://overpass-api.de/api/interpreter").openConnection();
            h.setRequestProperty("User-Agent", "tn-hud-android/1.0"); h.setConnectTimeout(15000); h.setReadTimeout(100000); h.setDoOutput(true);
            h.getOutputStream().write(("data=" + java.net.URLEncoder.encode(q, "UTF-8")).getBytes("UTF-8"));
            org.json.JSONArray el = new org.json.JSONObject(Sky.read(h)).getJSONArray("elements");
            StringBuilder b = new StringBuilder();
            HashMap<String, double[]> sum = new HashMap<String, double[]>();     // block -> {lat sum, lon sum, n}, when it has no outline
            java.util.HashSet<String> outlined = new java.util.HashSet<String>();
            for (int i = 0; i < el.length(); i++) {
                org.json.JSONObject e = el.getJSONObject(i), tg = e.optJSONObject("tags");
                if (tg == null) continue;
                org.json.JSONObject ce = e.optJSONObject("center");
                double a = ce != null ? ce.optDouble("lat") : e.optDouble("lat"), o = ce != null ? ce.optDouble("lon") : e.optDouble("lon");
                if (Double.isNaN(a) || Double.isNaN(o)) continue;
                if ("city_block".equals(tg.optString("place"))) {
                    String k = tg.optString("name").replace(" ", "");
                    outlined.add(k);
                    b.append(k).append("\t\t").append(String.format(Locale.ROOT, "%.6f\t%.6f", a, o)).append('\n');
                    continue;
                }
                String k = tg.optString("addr:place", tg.optString("addr:street", "")).replace(" ", "");
                String n = tg.optString("addr:housenumber", "").replace(" ", "");
                if (k.isEmpty() || n.isEmpty()) continue;
                b.append(k).append('\t').append(n).append('\t').append(String.format(Locale.ROOT, "%.6f\t%.6f", a, o)).append('\n');
                double[] s = sum.get(k); if (s == null) { s = new double[3]; sum.put(k, s); }
                s[0] += a; s[1] += o; s[2]++;
            }
            for (java.util.Map.Entry<String, double[]> e : sum.entrySet())
                if (!outlined.contains(e.getKey())) b.append(e.getKey()).append("\t\t").append(String.format(Locale.ROOT, "%.6f\t%.6f", e.getValue()[0] / e.getValue()[2], e.getValue()[1] / e.getValue()[2])).append('\n');
            if (b.length() < 200) return;
            java.io.FileOutputStream out = new java.io.FileOutputStream(f); out.write(b.toString().getBytes("UTF-8")); out.close();
            map = null;
        } catch (Throwable ignored) { }
    }

    static android.content.Intent mapIntent(Object[] q) {
        return new android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(String.format(Locale.US, "geo:%.6f,%.6f?q=%.6f,%.6f(%s)",
                (Double) q[1], (Double) q[2], (Double) q[1], (Double) q[2], android.net.Uri.encode(q[0] + ", Mannheim"))));
    }
}
