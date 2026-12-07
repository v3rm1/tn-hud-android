package com.tokyonight.hud.live;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.Locale;

/**
 * Bin days (Settings › Lock screen › Bin days). For cities on Insert-IT's waste calendar (Mannheim, Offenbach, Kassel,
 * Krefeld, Lübeck, Herne, Hattingen): street and house number are looked up once (the address goes to insert-it.de, the
 * city's own calendar provider, and nowhere else), then the collection calendar (ICS) for this year and the next is
 * fetched once a week and kept (pref binDates "yyyyMMdd\tkind\n").
 * The evening before a collection (from 18:00) one notification says which bins go out; the lock
 * screen says it too from 15:00, and Ask knows the next collections.
 */
final class Bins {
    private Bins() { }
    static final int NOTE_ID = 4790;
    static final String[][] CITIES = {{"Mannheim", "BmsAbfallkalenderMannheim"}, {"Offenbach", "BmsAbfallkalenderOffenbach"},
            {"Kassel", "BmsAbfallkalenderKassel"}, {"Krefeld", "BmsAbfallkalenderKrefeld"}, {"Lübeck", "BmsAbfallkalenderLuebeck"},
            {"Herne", "BmsAbfallkalenderHerne"}, {"Hattingen", "BmsAbfallkalenderHattingen"}};

    static SharedPreferences sp(Context c) { return Prefs.of(c); }
    static boolean on(Context c) { return sp(c).getInt("binLoc", 0) > 0; }
    static String base(int city) { return "https://www.insert-it.de/" + CITIES[Math.max(0, Math.min(CITIES.length - 1, city))][1] + "/Main/"; }

    static String get(String url) throws Exception {
        java.net.HttpURLConnection h = (java.net.HttpURLConnection) new java.net.URL(url).openConnection();
        h.setRequestProperty("User-Agent", "tn-hud-android/1.0");
        h.setConnectTimeout(10000); h.setReadTimeout(20000);
        try {
            if (h.getResponseCode() != 200) throw new java.io.IOException("HTTP " + h.getResponseCode());
            java.io.InputStream in = h.getInputStream();
            java.io.ByteArrayOutputStream o = new java.io.ByteArrayOutputStream();
            byte[] b = new byte[8192]; int n;
            while ((n = in.read(b)) > 0) o.write(b, 0, n);
            Cost.net(o.size());
            return o.toString("UTF-8");
        } finally { h.disconnect(); }
    }

    static String enc(String s) { try { return java.net.URLEncoder.encode(s, "UTF-8"); } catch (Exception e) { return s; } }

    /** {id, name} of the streets matching what was typed */
    static ArrayList<String[]> streets(int city, String text) throws Exception {
        org.json.JSONArray a = new org.json.JSONArray(get(base(city) + "GetStreets?text=" + enc(text.trim())));
        ArrayList<String[]> L = new ArrayList<String[]>();
        for (int i = 0; i < a.length(); i++) L.add(new String[]{String.valueOf(a.getJSONObject(i).optInt("ID")), a.getJSONObject(i).optString("Name")});
        return L;
    }

    /** {location id, house number} on that street matching the number */
    static ArrayList<String[]> locations(int city, String streetId, String hnr) throws Exception {
        org.json.JSONArray a = new org.json.JSONArray(get(base(city) + "GetLocations?streetId=" + enc(streetId) + "&houseNumber=" + enc(hnr.trim())));
        ArrayList<String[]> L = new ArrayList<String[]>();
        for (int i = 0; i < a.length(); i++) {
            org.json.JSONObject o = a.getJSONObject(i);
            if (String.valueOf(o.optInt("StreetId")).equals(streetId)) L.add(new String[]{String.valueOf(o.optInt("ID")), o.optString("Text")});
        }
        return L;
    }

    static void set(Context c, int city, int loc, String addr) {
        sp(c).edit().putInt("binCity", city).putInt("binLoc", loc).putString("binAddr", addr).putLong("binFetched", 0).remove("binDates").apply();
    }

    static void off(Context c) { sp(c).edit().remove("binLoc").remove("binAddr").remove("binDates").remove("binFetched").apply(); }

    /** the calendar for this year and the next; at most once a week unless forced. Blocking. */
    static boolean refresh(Context c, boolean force) {
        SharedPreferences p = sp(c);
        int loc = p.getInt("binLoc", 0), city = p.getInt("binCity", 0);
        if (loc <= 0 || (!force && System.currentTimeMillis() - p.getLong("binFetched", 0) < 7 * 86400000L)) return false;
        int y = Calendar.getInstance().get(Calendar.YEAR);
        java.util.TreeSet<String> out = new java.util.TreeSet<String>();
        boolean any = false;
        for (int yr = y; yr <= y + 1; yr++) {
            try { out.addAll(parse(get(base(city) + "Calender?bmsLocationId=" + loc + "&year=" + yr))); any = true; } catch (Throwable ignored) { }
        }
        if (!any) return false;
        String today = new java.text.SimpleDateFormat("yyyyMMdd", Locale.US).format(new java.util.Date());
        StringBuilder b = new StringBuilder();
        for (String s : out) if (s.substring(0, 8).compareTo(today) >= 0) b.append(s).append('\n');
        p.edit().putString("binDates", b.toString()).putLong("binFetched", System.currentTimeMillis()).apply();
        cacheKey = null;
        return true;
    }

    /** "yyyyMMdd\tkind" lines from the ICS: DTSTART;VALUE=DATE:20261208 and SUMMARY:Leerung: Papier (…) */
    static ArrayList<String> parse(String ics) {
        ArrayList<String> L = new ArrayList<String>();
        String day = null;
        for (String ln : ics.replace("\r", "").split("\n")) {
            if (ln.startsWith("BEGIN:VEVENT")) day = null;
            else if (ln.startsWith("DTSTART")) { String v = ln.substring(ln.indexOf(':') + 1).trim(); if (v.length() >= 8) day = v.substring(0, 8); }
            else if (ln.startsWith("SUMMARY:") && day != null) {
                String k = ln.substring(8).trim().replaceFirst("^Leerung:\\s*", "").replaceFirst("\\s*\\(.*\\)$", "").trim();
                if (!k.isEmpty()) L.add(day + "\t" + kind(k));
            }
        }
        return L;
    }

    /** the bin in English */
    static String kind(String k) {
        String l = k.toLowerCase(Locale.GERMAN);
        if (l.startsWith("rest")) return "general waste";
        if (l.startsWith("bio")) return "organic";
        if (l.contains("papier") || l.contains("pappe")) return "paper";
        if (l.startsWith("wertstoff") || l.contains("gelb") || l.equals("dsd") || l.contains("verpackung")) return "yellow";
        if (l.contains("grün") || l.contains("gruen") || l.contains("baum")) return "garden waste";
        if (l.contains("sperr")) return "bulky waste";
        if (l.contains("schadstoff")) return "hazardous waste";
        return k;
    }

    /** {yyyyMMdd, kind} from today on */
    static ArrayList<String[]> dates(Context c) {
        ArrayList<String[]> L = new ArrayList<String[]>();
        String today = new java.text.SimpleDateFormat("yyyyMMdd", Locale.US).format(new java.util.Date());
        for (String ln : sp(c).getString("binDates", "").split("\n")) {
            int t = ln.indexOf('\t');
            if (t == 8 && ln.substring(0, 8).compareTo(today) >= 0) L.add(new String[]{ln.substring(0, 8), ln.substring(9)});
        }
        return L;
    }

    static String day(int plus) {
        Calendar k = Calendar.getInstance(); k.add(Calendar.DAY_OF_YEAR, plus);
        return new java.text.SimpleDateFormat("yyyyMMdd", Locale.US).format(k.getTime());
    }

    /** "paper, organic" going out on that day, or null */
    static String on(Context c, String ymd) {
        StringBuilder b = new StringBuilder();
        for (String[] d : dates(c)) if (d[0].equals(ymd) && b.indexOf(d[1]) < 0) { if (b.length() > 0) b.append(", "); b.append(d[1]); }
        return b.length() == 0 ? null : b.toString();
    }

    static String cacheKey, cacheVal; static long cacheAt;

    /** the lock screen's evening line: "bins tomorrow: paper", from 15:00; null otherwise. Cached for a minute. */
    static String tonight(Context c) {
        if (c == null) return null;
        int h = Calendar.getInstance().get(Calendar.HOUR_OF_DAY);
        if (h < 15) return null;
        String k = day(1);
        long t = System.currentTimeMillis();
        if (k.equals(cacheKey) && t - cacheAt < 60000) return cacheVal;
        String b = on(c, k);
        cacheVal = b == null ? null : "bins tomorrow: " + b; cacheKey = k; cacheAt = t;
        return cacheVal;
    }

    /** AlertJob: the evening notification, once per collection day */
    static void evening(Context c) {
        SharedPreferences p = sp(c);
        if (!on(c)) return;
        try { refresh(c, false); } catch (Throwable ignored) { }
        Calendar now = Calendar.getInstance();
        int h = now.get(Calendar.HOUR_OF_DAY);
        if (h < 18 || h >= 23) return;
        String k = day(1), b = on(c, k);
        if (b == null || k.equals(p.getString("binTold", ""))) return;
        p.edit().putString("binTold", k).apply();
        Alerts.notify(c, NOTE_ID, "Bins out tonight: " + b, "Collection tomorrow" + (p.getString("binAddr", "").isEmpty() ? "" : " at " + p.getString("binAddr", "")) + ".");
    }

    /** for Ask: the next collections */
    static String facts(Context c) {
        ArrayList<String[]> L = dates(c);
        if (L.isEmpty()) return null;
        StringBuilder b = new StringBuilder("Bin collections:");
        java.text.SimpleDateFormat in = new java.text.SimpleDateFormat("yyyyMMdd", Locale.US), out = new java.text.SimpleDateFormat("EEE d MMM", Locale.UK);
        for (int i = 0; i < L.size() && i < 6; i++) {
            try { b.append(i == 0 ? " " : "; ").append(L.get(i)[1]).append(' ').append(out.format(in.parse(L.get(i)[0]))); } catch (Exception ignored) { }
        }
        return b.toString();
    }
}
