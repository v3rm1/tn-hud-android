package com.tokyonight.hud.live;

import android.content.Context;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.HashMap;
import java.util.Locale;
import java.util.TimeZone;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Live Web Search (DuckDuckGo Lite + Wikipedia fallback), Nearby Open Places (OSM Overpass),
 * and zero-LLM Unit / Timezone / Math calculator for Ask (GHOST).
 * Zero API keys, zero tracking, on-demand only.
 */
final class AskWeb {
    private AskWeb() { }

    // ---------------------------------------------------------------- 1. Web Search (DuckDuckGo Lite + Wikipedia)

    /** Returns {digestText, firstUrlOrNull} for Gemma synthesis */
    static String[] webSearch(String query) {
        if (query == null || query.trim().isEmpty()) return new String[]{"Empty search query.", null};
        String q = query.trim();
        StringBuilder sb = new StringBuilder();
        String firstUrl = null;
        try {
            String html = httpGet("https://lite.duckduckgo.com/lite/?q=" + URLEncoder.encode(q, "UTF-8"), 8000);
            if (html != null && !html.isEmpty()) {
                Pattern linkP = Pattern.compile("(?is)<a[^>]+class=['\"]result-link['\"][^>]+href=['\"]([^'\"]+)['\"][^>]*>(.*?)</a>");
                Pattern snipP = Pattern.compile("(?is)<td[^>]+class=['\"]result-snippet['\"][^>]*>(.*?)</td>");
                Matcher lm = linkP.matcher(html);
                Matcher sm = snipP.matcher(html);
                int count = 0;
                while (lm.find() && count < 5) {
                    String url = cleanUrl(lm.group(1));
                    String title = cleanHtml(lm.group(2));
                    String snip = sm.find() ? cleanHtml(sm.group(1)) : "";
                    if (title.isEmpty()) continue;
                    if (firstUrl == null && url.startsWith("http")) firstUrl = url;
                    count++;
                    sb.append(count).append(". ").append(title);
                    if (!snip.isEmpty()) sb.append(" — ").append(snip);
                    if (url.startsWith("http")) sb.append(" [").append(hostOf(url)).append(']');
                    sb.append('\n');
                }
            }
        } catch (Throwable ignored) { }

        // Wikipedia opensearch fallback / enrichment when DDG returns nothing or is rate-limited
        if (sb.length() == 0) {
            try {
                String json = httpGet("https://en.wikipedia.org/w/api.php?action=opensearch&limit=4&namespace=0&format=json&search="
                        + URLEncoder.encode(q, "UTF-8"), 7000);
                if (json != null && json.startsWith("[")) {
                    org.json.JSONArray arr = new org.json.JSONArray(json);
                    org.json.JSONArray titles = arr.optJSONArray(1);
                    org.json.JSONArray descs = arr.optJSONArray(2);
                    org.json.JSONArray urls = arr.optJSONArray(3);
                    if (titles != null) {
                        for (int i = 0; i < titles.length(); i++) {
                            String t = titles.optString(i, "").trim();
                            String d = descs != null ? descs.optString(i, "").trim() : "";
                            String u = urls != null ? urls.optString(i, "").trim() : "";
                            if (t.isEmpty()) continue;
                            if (firstUrl == null && u.startsWith("http")) firstUrl = u;
                            sb.append(i + 1).append(". ").append(t);
                            if (!d.isEmpty()) sb.append(" — ").append(d);
                            sb.append(" [wikipedia.org]\n");
                        }
                    }
                }
            } catch (Throwable ignored) { }
        }
        if (sb.length() == 0) return new String[]{"Web search returned no results (check connection or try a shorter query).", null};
        String out = sb.toString().trim();
        if (out.length() > 2200) out = out.substring(0, 2200) + "\u2026";
        return new String[]{out, firstUrl};
    }

    // ---------------------------------------------------------------- 2. Nearby Open Places (OSM Overpass)

    /** Returns {formattedText, topLatStr, topLonStr, topName} for nearby shops/cafes/pharmacies/etc. */
    static String[] nearbyPlaces(Context c, String kindRaw) {
        double lat = Double.NaN, lon = Double.NaN;
        try {
            android.location.LocationManager lm = (android.location.LocationManager) c.getSystemService(Context.LOCATION_SERVICE);
            if (lm != null && (c.checkSelfPermission("android.permission.ACCESS_FINE_LOCATION") == 0 || c.checkSelfPermission("android.permission.ACCESS_COARSE_LOCATION") == 0)) {
                android.location.Location best = null;
                for (String prov : new String[]{android.location.LocationManager.GPS_PROVIDER, android.location.LocationManager.NETWORK_PROVIDER, android.location.LocationManager.PASSIVE_PROVIDER}) {
                    try {
                        android.location.Location loc = lm.getLastKnownLocation(prov);
                        if (loc != null && (best == null || loc.getTime() > best.getTime())) best = loc;
                    } catch (Throwable ignored) { }
                }
                if (best != null) { lat = best.getLatitude(); lon = best.getLongitude(); }
            }
        } catch (Throwable ignored) { }
        if (Double.isNaN(lat)) {
            double[] home = Places.place(c, "home");
            if (home != null) { lat = home[0]; lon = home[1]; }
        }
        if (Double.isNaN(lat)) return new String[]{"No GPS fix or saved home location yet.", null, null, null};

        String k = kindRaw == null ? "shop" : kindRaw.toLowerCase(Locale.ROOT).trim();
        String filter;
        String label;
        if (k.indexOf("pharm") >= 0 || k.indexOf("apothe") >= 0) { filter = "[\"amenity\"=\"pharmacy\"]"; label = "PHARMACIES"; }
        else if (k.indexOf("cafe") >= 0 || k.indexOf("coffee") >= 0) { filter = "[\"amenity\"=\"cafe\"]"; label = "CAFES"; }
        else if (k.indexOf("restaur") >= 0 || k.indexOf("food") >= 0 || k.indexOf("eat") >= 0) { filter = "[\"amenity\"~\"restaurant|fast_food\"]"; label = "RESTAURANTS"; }
        else if (k.indexOf("bak") >= 0) { filter = "[\"shop\"=\"bakery\"]"; label = "BAKERIES"; }
        else if (k.indexOf("super") >= 0 || k.indexOf("grocer") >= 0 || k.indexOf("market") >= 0) { filter = "[\"shop\"~\"supermarket|convenience|greengrocer\"]"; label = "GROCERIES"; }
        else if (k.indexOf("atm") >= 0 || k.indexOf("bank") >= 0) { filter = "[\"amenity\"~\"atm|bank\"]"; label = "ATMS & BANKS"; }
        else { filter = "[\"shop\"~\"supermarket|convenience|bakery|chemist|kiosk|greengrocer|department_store\"]"; label = "SHOPS"; }

        String oq = String.format(Locale.US, "[out:json][timeout:10];(node%s(around:1500,%.5f,%.5f);way%s(around:1500,%.5f,%.5f););out center 25;",
                filter, lat, lon, filter, lat, lon);
        try {
            String raw = httpPost("https://overpass-api.de/api/interpreter", "data=" + URLEncoder.encode(oq, "UTF-8"), 10000);
            if (raw == null || !raw.startsWith("{")) return new String[]{"Could not reach OpenStreetMap Overpass right now.", null, null, null};
            org.json.JSONArray els = new org.json.JSONObject(raw).optJSONArray("elements");
            if (els == null || els.length() == 0) return new String[]{"No " + label.toLowerCase(Locale.ROOT) + " found within 1.5 km.", null, null, null};

            Calendar nowCal = Calendar.getInstance();
            ArrayList<Object[]> hits = new ArrayList<Object[]>();   // {name, distM, openState (1 open, 0 unknown, -1 closed), hoursLine, lat, lon}
            java.util.HashSet<String> seen = new java.util.HashSet<String>();
            for (int i = 0; i < els.length(); i++) {
                org.json.JSONObject el = els.optJSONObject(i);
                if (el == null) continue;
                org.json.JSONObject tags = el.optJSONObject("tags");
                if (tags == null) continue;
                String name = tags.optString("name", "").trim();
                if (name.isEmpty()) continue;
                double elat = el.has("lat") ? el.optDouble("lat", Double.NaN) : (el.optJSONObject("center") != null ? el.optJSONObject("center").optDouble("lat", Double.NaN) : Double.NaN);
                double elon = el.has("lon") ? el.optDouble("lon", Double.NaN) : (el.optJSONObject("center") != null ? el.optJSONObject("center").optDouble("lon", Double.NaN) : Double.NaN);
                if (Double.isNaN(elat) || Double.isNaN(elon)) continue;
                String dedup = name.toLowerCase(Locale.ROOT);
                if (!seen.add(dedup)) continue;
                double dist = Places.metres(lat, lon, elat, elon);
                String oh = tags.optString("opening_hours", "").trim();
                int open = 0; String until = "";
                if (!oh.isEmpty()) {
                    String u = Moods.until(oh, nowCal);
                    if (u != null && !u.isEmpty()) { open = 1; until = u; }
                    else { open = -1; until = oh.length() > 32 ? oh.substring(0, 31) + "\u2026" : oh; }
                }
                hits.add(new Object[]{name, dist, open, until, elat, elon});
            }
            if (hits.isEmpty()) return new String[]{"No named " + label.toLowerCase(Locale.ROOT) + " found within 1.5 km.", null, null, null};
            Collections.sort(hits, new Comparator<Object[]>() {
                public int compare(Object[] a, Object[] b) {
                    int oa = (Integer) a[2], ob = (Integer) b[2];
                    if (oa != ob) return Integer.compare(ob, oa);   // open (1) first, unknown (0), closed (-1)
                    return Double.compare((Double) a[1], (Double) b[1]);
                }
            });
            StringBuilder sb = new StringBuilder(label).append(" NEAR YOU (OSM live):\n");
            for (int i = 0; i < hits.size() && i < 8; i++) {
                Object[] h = hits.get(i);
                int st = (Integer) h[2];
                String badge = st == 1 ? "OPEN" : st == -1 ? "CLOSED" : "HOURS?";
                String hrs = (String) h[3];
                sb.append("\u2022 ").append(h[0]).append(" (").append(Buzz.dist((Double) h[1])).append(") — ")
                        .append(badge).append(hrs.isEmpty() ? "" : " \u00b7 " + hrs).append('\n');
            }
            Object[] top = hits.get(0);
            return new String[]{sb.toString().trim(), String.valueOf(top[4]), String.valueOf(top[5]), (String) top[0]};
        } catch (Throwable t) {
            return new String[]{"Nearby lookup failed: " + t.getMessage(), null, null, null};
        }
    }

    // ---------------------------------------------------------------- 3. Instant Unit / Timezone / Math Calculator

    private static final HashMap<String, String> ZONES = new HashMap<String, String>();
    static {
        ZONES.put("tokyo", "Asia/Tokyo"); ZONES.put("japan", "Asia/Tokyo");
        ZONES.put("london", "Europe/London"); ZONES.put("uk", "Europe/London");
        ZONES.put("berlin", "Europe/Berlin"); ZONES.put("germany", "Europe/Berlin"); ZONES.put("oslo", "Europe/Oslo"); ZONES.put("norway", "Europe/Oslo");
        ZONES.put("paris", "Europe/Paris"); ZONES.put("zurich", "Europe/Zurich"); ZONES.put("amsterdam", "Europe/Amsterdam");
        ZONES.put("new york", "America/New_York"); ZONES.put("nyc", "America/New_York"); ZONES.put("est", "America/New_York");
        ZONES.put("chicago", "America/Chicago"); ZONES.put("cst", "America/Chicago");
        ZONES.put("san francisco", "America/Los_Angeles"); ZONES.put("california", "America/Los_Angeles"); ZONES.put("la", "America/Los_Angeles"); ZONES.put("pst", "America/Los_Angeles");
        ZONES.put("india", "Asia/Kolkata");
        ZONES.put("delhi", "Asia/Kolkata");
        ZONES.put("mumbai", "Asia/Kolkata");
        ZONES.put("bengaluru", "Asia/Kolkata");
        ZONES.put("bangalore", "Asia/Kolkata");
        ZONES.put("ist", "Asia/Kolkata");
        ZONES.put("dubai", "Asia/Dubai"); ZONES.put("singapore", "Asia/Singapore"); ZONES.put("hong kong", "Asia/Hong_Kong"); ZONES.put("seoul", "Asia/Seoul");
        ZONES.put("sydney", "Australia/Sydney"); ZONES.put("melbourne", "Australia/Melbourne"); ZONES.put("auckland", "Pacific/Auckland");
        ZONES.put("utc", "UTC"); ZONES.put("gmt", "GMT");
    }

    /** Zero-LLM instant calculator for timezones, unit conversions, percentages, and basic arithmetic; null if not matched */
    static String calc(String raw) {
        if (raw == null) return null;
        String l = raw.toLowerCase(Locale.ROOT).trim().replaceAll("[?!]+$", "").replaceAll("\\s+", " ");

        // Time in <city>
        Matcher tm = Pattern.compile("^(?:what(?:'s| is) the )?time in ([a-z ]{2,24})$").matcher(l);
        if (tm.find()) {
            String city = tm.group(1).trim();
            String tzId = ZONES.get(city);
            if (tzId != null) {
                TimeZone tz = TimeZone.getTimeZone(tzId);
                SimpleDateFormat df = new SimpleDateFormat("HH:mm (EEE d MMM)", Locale.UK);
                df.setTimeZone(tz);
                return city.toUpperCase(Locale.ROOT) + ": " + df.format(new Date()) + " [" + tz.getID() + "]";
            }
        }

        // Percentage: "23% of 480"
        Matcher pm = Pattern.compile("^(-?\\d+(?:\\.\\d+)?) ?% of (-?\\d+(?:\\.\\d+)?)$").matcher(l);
        if (pm.find()) {
            double pct = Double.parseDouble(pm.group(1)), val = Double.parseDouble(pm.group(2));
            return String.format(Locale.US, "%s%% of %s = %.2f", pm.group(1), pm.group(2), pct * val / 100.0);
        }

        // Unit conversion: "185 cm in ft", "72 kg to lbs", "22 c in f"
        Matcher um = Pattern.compile("^(-?\\d+(?:\\.\\d+)?) ?(mm|cm|m|km|in|inch|inches|ft|feet|mi|miles|g|kg|lb|lbs|oz|c|f|l|ml|gal|cups?) (?:in|to) (mm|cm|m|km|in|inch|inches|ft|feet|mi|miles|g|kg|lb|lbs|oz|c|f|l|ml|gal|cups?)$").matcher(l);
        if (um.find()) {
            double v = Double.parseDouble(um.group(1));
            String a = normUnit(um.group(2)), b = normUnit(um.group(3));
            Double res = convertUnit(v, a, b);
            if (res != null) {
                if ("ft".equals(b) && ("cm".equals(a) || "m".equals(a))) {
                    int ft = (int) Math.floor(res);
                    double remIn = (res - ft) * 12.0;
                    return String.format(Locale.US, "%s %s = %.2f ft (%d'%02.0f\")", um.group(1), a, res, ft, remIn);
                }
                return String.format(Locale.US, "%s %s = %.2f %s", um.group(1), a, res, b);
            }
        }

        // Simple binary arithmetic: "145 * 1.19", "320 / 4", "1850 - 420"
        Matcher am = Pattern.compile("^(-?\\d+(?:\\.\\d+)?) ?([+\\-*/x]) ?(-?\\d+(?:\\.\\d+)?)$").matcher(l);
        if (am.find()) {
            double x = Double.parseDouble(am.group(1)), y = Double.parseDouble(am.group(3));
            String op = am.group(2);
            double r = "+".equals(op) ? x + y : "-".equals(op) ? x - y : ("*".equals(op) || "x".equals(op)) ? x * y : (y == 0 ? Double.NaN : x / y);
            if (!Double.isNaN(r)) return String.format(Locale.US, "%s %s %s = %s", am.group(1), op, am.group(3), r == Math.rint(r) ? String.valueOf((long) r) : String.format(Locale.US, "%.4f", r).replaceAll("0+$", "").replaceAll("\\.$", ""));
        }
        return null;
    }

    private static String normUnit(String u) {
        if (u.startsWith("inch")) return "in";
        if ("feet".equals(u)) return "ft";
        if ("miles".equals(u)) return "mi";
        if ("lbs".equals(u)) return "lb";
        if ("cups".equals(u)) return "cup";
        return u;
    }

    private static Double convertUnit(double v, String a, String b) {
        if (a.equals(b)) return v;
        if ("c".equals(a) && "f".equals(b)) return v * 9.0 / 5.0 + 32.0;
        if ("f".equals(a) && "c".equals(b)) return (v - 32.0) * 5.0 / 9.0;
        double mA = toMetres(a), mB = toMetres(b);
        if (mA > 0 && mB > 0) return v * mA / mB;
        double gA = toGrams(a), gB = toGrams(b);
        if (gA > 0 && gB > 0) return v * gA / gB;
        double lA = toMl(a), lB = toMl(b);
        if (lA > 0 && lB > 0) return v * lA / lB;
        return null;
    }

    private static double toMetres(String u) {
        switch (u) {
            case "mm": return 0.001; case "cm": return 0.01; case "m": return 1.0; case "km": return 1000.0;
            case "in": return 0.0254; case "ft": return 0.3048; case "mi": return 1609.344;
            default: return -1;
        }
    }

    private static double toGrams(String u) {
        switch (u) {
            case "g": return 1.0; case "kg": return 1000.0; case "oz": return 28.3495; case "lb": return 453.592;
            default: return -1;
        }
    }

    private static double toMl(String u) {
        switch (u) {
            case "ml": return 1.0; case "l": return 1000.0; case "cup": return 236.588; case "gal": return 3785.41;
            default: return -1;
        }
    }

    // ---------------------------------------------------------------- HTTP & HTML helpers

    private static String httpGet(String urlStr, int timeoutMs) throws Exception {
        HttpURLConnection h = (HttpURLConnection) new URL(urlStr).openConnection();
        h.setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 15) TN-HUD");
        h.setConnectTimeout(timeoutMs); h.setReadTimeout(timeoutMs); h.setInstanceFollowRedirects(true);
        return readStream(h.getInputStream());
    }

    private static String httpPost(String urlStr, String formBody, int timeoutMs) throws Exception {
        HttpURLConnection h = (HttpURLConnection) new URL(urlStr).openConnection();
        h.setRequestMethod("POST");
        h.setDoOutput(true);
        h.setRequestProperty("User-Agent", "TN-HUD/56 (Android; personal launcher)");
        h.setRequestProperty("Content-Type", "application/x-www-form-urlencoded");
        h.setConnectTimeout(timeoutMs); h.setReadTimeout(timeoutMs);
        byte[] bytes = formBody.getBytes("UTF-8");
        h.getOutputStream().write(bytes);
        h.getOutputStream().flush();
        return readStream(h.getInputStream());
    }

    private static String readStream(InputStream in) throws Exception {
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        byte[] b = new byte[8192]; int n;
        while ((n = in.read(b)) > 0 && o.size() < 512 * 1024) o.write(b, 0, n);
        in.close();
        return o.toString("UTF-8");
    }

    private static String cleanHtml(String s) {
        return s == null ? "" : s.replaceAll("(?s)<[^>]+>", " ")
                .replace("&amp;", "&").replace("&quot;", "\"").replace("&#39;", "'")
                .replace("&lt;", "<").replace("&gt;", ">").replace("&nbsp;", " ")
                .replaceAll("&#?\\w+;", " ").replaceAll("\\s+", " ").trim();
    }

    private static String cleanUrl(String u) {
        if (u == null) return "";
        int idx = u.indexOf("uddg=");
        if (idx >= 0) {
            String sub = u.substring(idx + 5);
            int amp = sub.indexOf('&');
            if (amp > 0) sub = sub.substring(0, amp);
            try { return java.net.URLDecoder.decode(sub, "UTF-8"); } catch (Throwable ignored) { }
        }
        return u.startsWith("//") ? "https:" + u : u;
    }

    private static String hostOf(String u) {
        try { String h = new URL(u).getHost(); return h == null ? "" : h.replaceFirst("^www\\.", ""); } catch (Throwable t) { return ""; }
    }
}
