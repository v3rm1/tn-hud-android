package com.tokyonight.hud.live;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Trips: packing list and trip brief (pref trOn; TripAct, search "trip" or "packing").
 *
 *   finding     the calendar's next 21 days: multi-day all-day events, and events that look like travel (flight, train,
 *               hotel, "to Oslo", "nach Berlin"). With Ask on, the on-device model reads those titles for the
 *               destination and dates; without it, the event's place or the "to X" in its title. Once a day (AlertJob).
 *   where       Open-Meteo's geocoder (the city name only): coordinates, country, time zone.
 *   packing     rules from the nights, the forecast there (Open-Meteo, when the trip is within 16 days), the plug
 *               (a different socket than at home), leaving the Schengen area (passport), a work trip (laptop); with Ask
 *               on, up to five things the model adds for that place and season. What you added by hand comes again next
 *               trip; what you deleted doesn't (prefs packMine, packNever). Ticks are kept per trip (packCur).
 *   brief       Wikivoyage's summary of the place (its REST API), told as five short lines by the model (or the summary
 *               itself without it); public holidays there during the trip (Nager.Date); your travel apps for the trip.
 *   nudge       the day before it starts, from 17:00: "Pack for Oslo · 18 things".
 * Only city and country names and coordinates are sent (to Open-Meteo, Wikivoyage, Nager.Date); calendar text stays here.
 */
final class Trips {
    private Trips() { }
    static final int NOTE_ID = 4795;

    static SharedPreferences sp(Context c) { return Prefs.of(c); }
    static boolean on(Context c) { return sp(c).getBoolean("tpOn", true); }   // its own switch (it shared Paths and climbing's until 402)

    static final class Trip { String id, dest, cc, tz; int start, end; double lat = Double.NaN, lon = Double.NaN; boolean work; }

    static String line(Trip t) {
        return t.id + "\t" + t.dest + "\t" + (t.cc == null ? "" : t.cc) + "\t" + t.start + "\t" + t.end + "\t" + t.lat + "\t" + t.lon + "\t" + (t.work ? 1 : 0) + "\t" + (t.tz == null ? "" : t.tz);
    }

    static Trip parse(String s) {
        String[] f = s.split("\t", -1);
        if (f.length < 8) return null;
        try {
            Trip t = new Trip(); t.id = f[0]; t.dest = f[1]; t.cc = f[2].isEmpty() ? null : f[2]; t.start = Integer.parseInt(f[3]); t.end = Integer.parseInt(f[4]);
            t.lat = Double.parseDouble(f[5]); t.lon = Double.parseDouble(f[6]); t.work = "1".equals(f[7]); t.tz = f.length > 8 && !f[8].isEmpty() ? f[8] : null;
            return t;
        } catch (NumberFormatException e) { return null; }
    }

    /** the next trip, until it ends */
    static Trip next(Context c) {
        Trip t = parse(sp(c).getString("trNext", ""));
        return t != null && t.end >= Days.day(System.currentTimeMillis()) ? t : null;
    }

    // ---------------------------------------------------------------- finding it
    static final Pattern TRAVEL = Pattern.compile("(?i)(flight|flug|\\bfly\\b|train|zug|\\bice\\b|\\bic\\b|bahn|trip|reise|urlaub|holiday|vacation|ferie|hotel|airbnb|hostel|"
            + "conference|konferenz|workshop|retreat|→|->|\\bto [A-Z]|\\bnach [A-Z]|\\btil [A-Z]|\\bin [A-Z][a-z]+\\b)");
    static final Pattern TO = Pattern.compile("(?:→|->|\\bto|\\bnach|\\btil|\\bin)\\s+([A-ZÀ-Ž][\\p{L}.' -]{2,30}?)(?:\\s*(?:[,(/·-]|$|\\bfor\\b|\\bfür\\b))");

    // ---------------------------------------------------------------- bookings in notifications (Booking, Airbnb, Skyscanner, airlines, Flixbus)
    static final String[] BOOK_PKGS = {"com.booking", "com.airbnb.android", "net.skyscanner.android.main", "de.flixbus.app", "com.norwegian.travelassistant", "com.lufthansa",
            "com.afklm", "com.ryanair", "com.wizzair", "se.sas", "com.emirates", "in.goindigo", "com.wideroeas", "pl.lot", "com.google.android.gm", "com.microsoft.office.outlook"};
    static final Pattern BOOKING = Pattern.compile("(?iu)(booking|buchung|reservation|reservierung|confirm|best\u00e4tig|check-in|einchecken|itinerary|reiseplan|your trip|deine reise|ihre reise|flight|flug|boarding pass|bordkarte|hotel|stay at|aufenthalt)");

    /** LinkRx: a booking in a travel app's or a mail notification is kept 30 days (pref trNotes) for the trip finder */
    static void seen(Context c) {
        if (!on(c) || !Ask.on(c)) return;                                // only the model reads these for a destination and dates
        SharedPreferences p = sp(c);
        String kept = p.getString("trNotes", "");
        StringBuilder add = new StringBuilder();
        for (int i = 0; i < Link.nKey.length; i++) {
            String pkg = i < Link.nPkg.length ? Link.nPkg[i] : "";
            boolean travel = false;
            for (String s : BOOK_PKGS) if (pkg.startsWith(s)) travel = true;
            for (String s : Moments.AIR_PKGS) if (pkg.startsWith(s)) travel = true;
            if (!travel || (i < Link.nVis.length && Link.nVis[i] < 0) || Link.hiddenOnLock(c, i)) continue;
            String t = Bonds.clean((i < Link.nTitle.length ? Link.nTitle[i] : "") + " \u2014 " + (i < Link.nText.length ? Link.nText[i] : ""));
            if (!BOOKING.matcher(t).find() || kept.contains(t) || add.indexOf(t) >= 0) continue;
            add.append(System.currentTimeMillis()).append('\t').append(i < Link.nApp.length ? Bonds.clean(Link.nApp[i]) : pkg).append('\t').append(t.length() > 300 ? t.substring(0, 300) : t).append('\n');
        }
        if (add.length() == 0) return;
        StringBuilder b = new StringBuilder();
        long cut = System.currentTimeMillis() - 30 * 86400000L;
        for (String ln : (kept + add).split("\n")) {
            String[] f = ln.split("\t", 3);
            try { if (f.length == 3 && Long.parseLong(f[0]) > cut) b.append(ln).append('\n'); } catch (NumberFormatException ignored) { }
        }
        String s = b.toString();
        while (s.length() > 4000) s = s.substring(s.indexOf('\n') + 1);
        p.edit().putString("trNotes", s).putInt("trDay", -1).apply();   // look again today
    }

    /** AlertJob, once a day: look at the calendar, keep the next trip and its brief's facts */
    static void daily(Context c) {
        if (!on(c) || c.checkSelfPermission("android.permission.READ_CALENDAR") != 0) return;
        SharedPreferences p = sp(c);
        int today = Days.day(System.currentTimeMillis());
        if (p.getInt("trDay", -1) != today) {
            Trip t = find(c);
            Trip ended = parse(p.getString("trNext", ""));
            if (t != null && ended != null && ended.end < today && !ended.id.equals(t.id)) p.edit().putString("trLast", line(ended)).apply();   // for its postcard
            if (t != null) {
                Trip old = next(c);
                if (old != null && old.id.equals(t.id) && !Double.isNaN(old.lat)) { t.lat = old.lat; t.lon = old.lon; t.cc = old.cc; t.tz = old.tz; }
                else where(t);
                p.edit().putString("trNext", line(t)).apply();
                if (old == null || !old.id.equals(t.id)) p.edit().remove("trBrief").remove("trWx").remove("trExtra").apply();
            }
            p.edit().putInt("trDay", today).apply();
        }
        Trip t = next(c);
        if (t == null) return;
        if (t.start - today <= 16 && System.currentTimeMillis() - p.getLong("trWxAt", 0) > 6 * 3600000L) weather(c, t);
        // the day before, from 17:00
        if (t.start - today == 1 && Calendar.getInstance().get(Calendar.HOUR_OF_DAY) >= 17 && !t.id.equals(p.getString("trTold", ""))) {
            p.edit().putString("trTold", t.id).apply();
            ArrayList<String[]> L = packing(c, t);
            int left = 0; for (String[] i : L) if (!"1".equals(i[1])) left++;
            Alerts.notify(c, NOTE_ID, "Pack for " + t.dest + " · " + left + (left == 1 ? " thing" : " things"),
                    nights(t) + " nights" + (wxLine(c) == null ? "" : " · " + wxLine(c)), new android.content.Intent(c, TripAct.class));
        }
    }

    static int nights(Trip t) { return Math.max(0, t.end - t.start); }

    /** the next trip in 21 days from the calendar, or null */
    static Trip find(Context c) {
        ArrayList<String[]> ev = new ArrayList<String[]>();                 // {title, location, beginDay, endDay, allDay}
        android.database.Cursor k = null;
        try {
            long now = System.currentTimeMillis();
            android.net.Uri.Builder u = android.provider.CalendarContract.Instances.CONTENT_URI.buildUpon();
            android.content.ContentUris.appendId(u, now - 86400000L); android.content.ContentUris.appendId(u, now + 21 * 86400000L);
            k = c.getContentResolver().query(u.build(), new String[]{android.provider.CalendarContract.Instances.TITLE, android.provider.CalendarContract.Instances.EVENT_LOCATION,
                    android.provider.CalendarContract.Instances.BEGIN, android.provider.CalendarContract.Instances.END, android.provider.CalendarContract.Instances.ALL_DAY},
                    null, null, android.provider.CalendarContract.Instances.BEGIN);
            while (k != null && k.moveToNext() && ev.size() < 30) {
                String title = k.getString(0) == null ? "" : k.getString(0), loc = k.getString(1) == null ? "" : k.getString(1);
                boolean all = k.getInt(4) != 0;
                long b = k.getLong(2), e = k.getLong(3);
                // all-day events are stored in UTC midnights
                int bd = all ? (int) (b / 86400000L) : Days.day(b), ed = all ? (int) ((e - 1) / 86400000L) : Days.day(e - 1);
                boolean multi = all && ed > bd;
                if (multi || TRAVEL.matcher(title + " " + loc).find()) ev.add(new String[]{title, loc, String.valueOf(bd), String.valueOf(ed), all ? "1" : "0"});
            }
        } catch (Throwable ignored) { } finally { if (k != null) k.close(); }
        boolean notes = Ask.on(c) && !sp(c).getString("trNotes", "").isEmpty();
        if (ev.isEmpty() && !notes) return null;
        Trip t = Ask.on(c) ? model(c, ev) : null;
        if (t == null) t = rules(ev);
        return t;
    }

    static Trip rules(ArrayList<String[]> ev) {
        for (String[] e : ev) {
            String dest = null;
            Matcher m = TO.matcher(e[0] + " ");
            if (m.find()) dest = m.group(1).trim();
            else if (!e[1].isEmpty()) dest = e[1].split(",")[e[1].split(",").length > 1 ? e[1].split(",").length - 1 : 0].replaceAll("\\d", "").trim();
            if (dest == null || dest.length() < 3) continue;
            Trip t = new Trip();
            t.dest = dest; t.start = Integer.parseInt(e[2]); t.end = Integer.parseInt(e[3]);
            for (String[] f : ev) if (f != e && Integer.parseInt(f[2]) > t.start && Integer.parseInt(f[2]) <= t.start + 14 && (f[0] + f[1]).contains(dest)) t.end = Math.max(t.end, Integer.parseInt(f[3]));   // the way back
            t.work = (e[0]).matches("(?i).*(conference|konferenz|workshop|meeting|business|dienstreise|summit|symposium).*");
            t.id = dest.toLowerCase(Locale.ROOT) + "@" + t.start;
            return t;
        }
        return null;
    }

    static Trip model(Context c, ArrayList<String[]> ev) {
        try {
            if (!Mind.ready(c)) return null;
            StringBuilder b = new StringBuilder();
            java.text.SimpleDateFormat f = new java.text.SimpleDateFormat("yyyy-MM-dd", Locale.US);
            for (String[] e : ev) b.append(f.format(new java.util.Date(Long.parseLong(e[2]) * 86400000L + 43200000L))).append(" to ")
                    .append(f.format(new java.util.Date(Long.parseLong(e[3]) * 86400000L + 43200000L))).append(": ").append(e[0]).append(e[1].isEmpty() ? "" : " @ " + e[1]).append('\n');
            for (String ln : sp(c).getString("trNotes", "").split("\n")) {       // bookings from travel apps and mail
                String[] nf = ln.split("\t", 3);
                if (nf.length == 3) b.append("Notification from ").append(nf[1]).append(" on ").append(f.format(new java.util.Date(Long.parseLong(nf[0])))).append(": ").append(nf[2]).append('\n');
            }
            String sys = "These are calendar events and booking notifications of the user, who lives in " + homeCity(c) + ". Is there a trip away from home in the next three weeks (travel, holiday, conference, visit)? "
                    + "Output JSON only: trip (true/false), destination (city in English), country (ISO 3166 two-letter code), start and end (ISO dates of the first and last day away), work (true if a work trip).";
            org.json.JSONObject p = new org.json.JSONObject()
                    .put("trip", new org.json.JSONObject().put("type", "boolean")).put("destination", new org.json.JSONObject().put("type", "string"))
                    .put("country", new org.json.JSONObject().put("type", "string")).put("start", new org.json.JSONObject().put("type", "string"))
                    .put("end", new org.json.JSONObject().put("type", "string")).put("work", new org.json.JSONObject().put("type", "boolean"));
            org.json.JSONObject schema = new org.json.JSONObject().put("type", "object").put("properties", p).put("required", new org.json.JSONArray().put("trip"));
            org.json.JSONArray m = new org.json.JSONArray()
                    .put(new org.json.JSONObject().put("role", "system").put("content", sys))
                    .put(new org.json.JSONObject().put("role", "user").put("content", b.toString()));
            org.json.JSONObject r = new org.json.JSONObject(Ask.complete(c, m, schema, 90));
            String dest = r.optString("destination", "").trim();
            if (!r.optBoolean("trip", false) || dest.isEmpty()) return null;
            Trip t = new Trip();
            t.dest = dest; t.cc = r.optString("country", "").trim().toUpperCase(Locale.ROOT);
            if (!t.cc.matches("[A-Z]{2}")) t.cc = null;
            t.start = Bills.isoDay(r.optString("start", "")); t.end = Bills.isoDay(r.optString("end", ""));
            if (t.start < 0) return null;
            if (t.end < t.start) t.end = t.start;
            t.work = r.optBoolean("work", false);
            t.id = dest.toLowerCase(Locale.ROOT) + "@" + t.start;
            return t;
        } catch (Throwable e) { return null; }
    }

    static String homeCity(Context c) { HudRenderer.Data d = HudBus.data; return d != null && d.wxCity != null ? d.wxCity : "their home town"; }

    /** Open-Meteo's geocoder: coordinates, country, time zone */
    static void where(Trip t) {
        try {
            org.json.JSONObject r = new org.json.JSONObject(Bins.get("https://geocoding-api.open-meteo.com/v1/search?count=1&language=en&name=" + Bins.enc(t.dest)));
            org.json.JSONArray a = r.optJSONArray("results");
            if (a == null || a.length() == 0) return;
            org.json.JSONObject o = a.getJSONObject(0);
            t.lat = o.optDouble("latitude"); t.lon = o.optDouble("longitude");
            if (t.cc == null) t.cc = o.optString("country_code", "").toUpperCase(Locale.ROOT);
            t.tz = o.optString("timezone", null);
        } catch (Throwable ignored) { }
    }

    /** the forecast for the trip's days there: pref trWx "minLo,maxHi,maxRain%,days" */
    static void weather(Context c, Trip t) {
        if (Double.isNaN(t.lat)) return;
        try {
            java.text.SimpleDateFormat f = new java.text.SimpleDateFormat("yyyy-MM-dd", Locale.US);
            int today = Days.day(System.currentTimeMillis());
            String a = f.format(new java.util.Date(Math.max(t.start, today) * 86400000L + 43200000L)), b = f.format(new java.util.Date(Math.min(t.end, today + 15) * 86400000L + 43200000L));
            org.json.JSONObject r = new org.json.JSONObject(Bins.get(String.format(Locale.US, "https://api.open-meteo.com/v1/forecast?latitude=%.3f&longitude=%.3f"
                    + "&daily=temperature_2m_max,temperature_2m_min,precipitation_probability_max&timezone=auto&start_date=%s&end_date=%s", t.lat, t.lon, a, b))).optJSONObject("daily");
            if (r == null) return;
            org.json.JSONArray hi = r.optJSONArray("temperature_2m_max"), lo = r.optJSONArray("temperature_2m_min"), pr = r.optJSONArray("precipitation_probability_max");
            double mn = 99, mx = -99; int rain = 0, n = hi == null ? 0 : hi.length();
            for (int i = 0; i < n; i++) {
                mx = Math.max(mx, hi.optDouble(i, -99)); mn = Math.min(mn, lo.optDouble(i, 99));
                if (pr != null) rain = Math.max(rain, pr.optInt(i, 0));
            }
            if (n > 0) sp(c).edit().putString("trWx", String.format(Locale.US, "%.0f,%.0f,%d,%d", mn, mx, rain, n)).putLong("trWxAt", System.currentTimeMillis()).apply();
        } catch (Throwable ignored) { }
    }

    /** {lo, hi, rain%, days} or null */
    static double[] wx(Context c) {
        String[] f = sp(c).getString("trWx", "").split(",");
        if (f.length < 4) return null;
        try { return new double[]{Double.parseDouble(f[0]), Double.parseDouble(f[1]), Double.parseDouble(f[2]), Double.parseDouble(f[3])}; } catch (NumberFormatException e) { return null; }
    }

    static String wxLine(Context c) {
        double[] w = wx(c);
        if (w == null) return null;
        return String.format(Locale.US, "%.0f–%.0f°", w[0], w[1]).replace('-', '−').replace('–', '–') + (w[2] >= 50 ? " · rain likely" : "");
    }

    // ---------------------------------------------------------------- the packing list
    // plug types by country (IEC): A/B, C, F, G, I, J, K, L, D/M; most of Europe is C/F
    static final String PLUG_G = ",GB,IE,MT,CY,HK,SG,MY,AE,QA,SA,KE,UG,TZ,NG,GH,", PLUG_AB = ",US,CA,MX,JP,TW,PH,TH,CO,EC,VE,PE,CR,PA,GT,DO,CU,",
            PLUG_I = ",AU,NZ,CN,AR,FJ,PG,", PLUG_J = ",CH,LI,", PLUG_L = ",IT,SM,VA,", PLUG_K = ",DK,GL,", PLUG_D = ",IN,LK,NP,BD,PK,ZA,", PLUG_N = ",BR,";
    static final String SCHENGEN = ",AT,BE,BG,HR,CZ,DK,EE,FI,FR,DE,GR,HU,IS,IT,LV,LI,LT,LU,MT,NL,NO,PL,PT,RO,SK,SI,ES,SE,CH,";

    static String plug(String cc) {
        if (cc == null) return null;
        String k = "," + cc + ",";
        return PLUG_G.contains(k) ? "G" : PLUG_AB.contains(k) ? "A/B" : PLUG_I.contains(k) ? "I" : PLUG_J.contains(k) ? "J" : PLUG_L.contains(k) ? "L"
                : PLUG_K.contains(k) ? "K" : PLUG_D.contains(k) ? "D/M" : PLUG_N.contains(k) ? "N" : "C/F";
    }

    /** the rule-made list for a trip: nights, weather {lo, hi, rain%}, plug abroad, passport outside Schengen, work */
    static ArrayList<String> rules(int nights, double[] w, String cc, String homeCc, boolean work) {
        ArrayList<String> L = new ArrayList<String>();
        int n = Math.max(1, nights), days = n + 1;
        L.add("phone charger"); L.add("toothbrush & toiletries"); L.add("medication");
        if (n >= 1) { L.add(Math.min(days, 8) + "× underwear"); L.add(Math.min(days, 8) + "× socks"); L.add(Math.min(days, 6) + "× tops"); L.add("sleepwear"); }
        if (n >= 3) L.add(Math.min(1 + n / 4, 3) + "× trousers");
        if (w != null) {
            if (w[0] <= 0) { L.add("warm coat"); L.add("hat & gloves"); L.add("warm layer"); }
            else if (w[0] <= 8) { L.add("coat"); L.add("warm layer"); }
            else if (w[0] <= 14) L.add("jacket");
            if (w[1] >= 24) { L.add("shorts"); L.add("sunglasses"); L.add("sun cream"); }
            if (w[1] >= 27) L.add("swimwear");
            if (w[2] >= 50) L.add("umbrella or rain jacket");
        } else L.add("jacket");
        String hp = plug(homeCc), tp = plug(cc);
        if (cc != null && homeCc != null && !cc.equals(homeCc)) {
            if (tp != null && !tp.equals(hp)) L.add("plug adapter (type " + tp + ")");
            boolean out = !SCHENGEN.contains("," + cc + ",") || !SCHENGEN.contains("," + homeCc + ",");
            L.add(out ? "passport" : "ID card");
            L.add("bank card that works abroad");
        } else L.add("ID card");
        if (work) { L.add("laptop & charger"); L.add("smart outfit"); }
        if (n >= 4) L.add("laundry bag");
        L.add("headphones");
        return L;
    }

    /** the list for this trip: {item, ticked "1"/""}; built once per trip, then kept with your ticks */
    static synchronized ArrayList<String[]> packing(Context c, Trip t) {
        SharedPreferences p = sp(c);
        ArrayList<String[]> L = new ArrayList<String[]>();
        String cur = p.getString("packCur", "");
        if (cur.startsWith(t.id + "\n")) {
            for (String ln : cur.substring(t.id.length() + 1).split("\n")) { String[] f = ln.split("\t", -1); if (f.length >= 2 && !f[0].isEmpty()) L.add(f); }
            return L;
        }
        LinkedHashMap<String, String> m = new LinkedHashMap<String, String>();
        String never = p.getString("packNever", "\n");
        for (String s : rules(nights(t), wx(c), t.cc, Holidays.home(c), t.work)) if (!never.contains("\n" + s + "\n")) m.put(s.toLowerCase(Locale.ROOT), s);
        for (String s : Fuji.kit(c, nights(t))) if (!never.contains("\n" + s + "\n")) m.put(s.toLowerCase(Locale.ROOT), s);   // shot with the camera lately
        for (String s : p.getString("packMine", "").split("\n")) if (!s.isEmpty() && !never.contains("\n" + s + "\n")) m.put(s.toLowerCase(Locale.ROOT), s);
        for (String s : p.getString("trExtra", "").split("\n")) if (!s.isEmpty() && !never.contains("\n" + s + "\n")) m.put(s.toLowerCase(Locale.ROOT), s);
        for (String s : m.values()) L.add(new String[]{s, ""});
        save(c, t, L);
        return L;
    }

    static void save(Context c, Trip t, ArrayList<String[]> L) {
        StringBuilder b = new StringBuilder(t.id).append('\n');
        for (String[] f : L) b.append(f[0]).append('\t').append(f[1]).append('\n');
        sp(c).edit().putString("packCur", b.toString()).apply();
    }

    static void tick(Context c, Trip t, String item) {
        ArrayList<String[]> L = packing(c, t);
        for (String[] f : L) if (f[0].equals(item)) f[1] = "1".equals(f[1]) ? "" : "1";
        save(c, t, L);
    }

    /** added by hand: on this list, and on the next trips' */
    static void addMine(Context c, Trip t, String item) {
        item = Bonds.clean(item);
        if (item.isEmpty()) return;
        ArrayList<String[]> L = packing(c, t);
        for (String[] f : L) if (f[0].equalsIgnoreCase(item)) return;
        L.add(new String[]{item, ""}); save(c, t, L);
        SharedPreferences p = sp(c);
        p.edit().putString("packMine", p.getString("packMine", "") + item + "\n").putString("packNever", p.getString("packNever", "\n").replace("\n" + item + "\n", "\n")).apply();
    }

    /** deleted: off this list, and not suggested again */
    static void never(Context c, Trip t, String item) {
        ArrayList<String[]> L = packing(c, t);
        for (int i = L.size() - 1; i >= 0; i--) if (L.get(i)[0].equals(item)) L.remove(i);
        save(c, t, L);
        SharedPreferences p = sp(c);
        p.edit().putString("packNever", p.getString("packNever", "\n") + item + "\n").putString("packMine", ("\n" + p.getString("packMine", "")).replace("\n" + item + "\n", "\n").replaceFirst("^\n", "")).apply();
    }

    // ---------------------------------------------------------------- the brief (TripAct, on a worker thread)
    /** Wikivoyage's summary, told in five lines by the model; kept per trip (pref trBrief) */
    static String brief(Context c, Trip t) {
        SharedPreferences p = sp(c);
        String kept = p.getString("trBrief", "");
        if (kept.startsWith(t.id + "\n")) return kept.substring(t.id.length() + 1);
        String text = null;
        try {
            org.json.JSONObject r = new org.json.JSONObject(Bins.get("https://en.wikivoyage.org/api/rest_v1/page/summary/" + Bins.enc(t.dest.replace(' ', '_')).replace("+", "_")));
            text = r.optString("extract", null);
        } catch (Throwable ignored) { }
        String out = text == null ? "" : text;
        if (Ask.on(c)) try {
            if (Mind.readyNow(c)) {                                     // you opened the trip page
                double[] w = wx(c);
                String sys = "The user travels to " + t.dest + (t.cc == null ? "" : " (" + t.cc + ")") + " for " + nights(t) + " nights" + (t.work ? " for work" : "")
                        + (w == null ? "" : String.format(Locale.US, ", %.0f to %.0f °C", w[0], w[1])) + ". Write a brief: five short lines, each starting with a label: "
                        + "Vibe:, Getting around:, Money:, Say:, Pack:. Use the guide text if given; do not invent prices or names you are unsure of. "
                        + "Pack: at most five specific extra items for this place and season, comma separated. Output JSON only: lines (array of five strings).";
                org.json.JSONObject schema = new org.json.JSONObject().put("type", "object").put("properties", new org.json.JSONObject()
                        .put("lines", new org.json.JSONObject().put("type", "array").put("items", new org.json.JSONObject().put("type", "string")))).put("required", new org.json.JSONArray().put("lines"));
                org.json.JSONArray m = new org.json.JSONArray()
                        .put(new org.json.JSONObject().put("role", "system").put("content", sys))
                        .put(new org.json.JSONObject().put("role", "user").put("content", text == null ? "(no guide text)" : text));
                org.json.JSONArray lines = new org.json.JSONObject(Ask.complete(c, m, schema, 260)).optJSONArray("lines");
                if (lines != null && lines.length() > 0) {
                    StringBuilder b = new StringBuilder(), extra = new StringBuilder();
                    for (int i = 0; i < lines.length() && i < 6; i++) {
                        String s = lines.optString(i, "").trim();
                        if (s.isEmpty()) continue;
                        if (s.toLowerCase(Locale.ROOT).startsWith("pack:")) {
                            for (String it : s.substring(5).split(",")) {
                                String x = Bonds.clean(it).replaceAll("\\.$", "");
                                if (x.length() > 1 && x.length() < 40) extra.append(x.toLowerCase(Locale.getDefault())).append('\n');
                            }
                            continue;
                        }
                        b.append(s).append('\n');
                    }
                    if (b.length() > 0) out = b.toString().trim();
                    if (extra.length() > 0 && !p.getString("trExtra", "").equals(extra.toString())) {
                        p.edit().putString("trExtra", extra.toString()).apply();
                        ArrayList<String[]> L = packing(c, t);                     // the model's extras join the list
                        String never = p.getString("packNever", "\n");
                        for (String x : extra.toString().split("\n")) {
                            boolean has = false; for (String[] f : L) if (f[0].equalsIgnoreCase(x)) has = true;
                            if (!has && !never.contains("\n" + x + "\n")) L.add(new String[]{x, ""});
                        }
                        save(c, t, L);
                    }
                }
            }
        } catch (Throwable ignored) { }
        if (!out.isEmpty()) p.edit().putString("trBrief", t.id + "\n" + out).apply();
        return out;
    }

    /** public holidays there during the trip: "Mon 22 Dec: Christmas" lines */
    static ArrayList<String> holidays(Context c, Trip t) {
        ArrayList<String> L = new ArrayList<String>();
        if (t.cc == null) return L;
        Calendar k = Calendar.getInstance();
        k.setTimeInMillis(t.start * 86400000L + 43200000L);
        Holidays.fetch(c, t.cc, k.get(Calendar.YEAR));
        for (int d = t.start; d <= t.end && d <= t.start + 30; d++) {
            k.setTimeInMillis(d * 86400000L + 43200000L);
            if (d > t.start && k.get(Calendar.DAY_OF_YEAR) == 1) Holidays.fetch(c, t.cc, k.get(Calendar.YEAR));
            String h = Holidays.here(c, t.cc, null, k);
            if (h != null) L.add(new java.text.SimpleDateFormat("EEE d MMM", Locale.UK).format(k.getTime()) + ": " + h);
        }
        return L;
    }

    /** your travel apps (airlines, rail, maps, booking), installed and launchable: {package, label} */
    static ArrayList<String[]> apps(Context c) {
        ArrayList<String[]> L = new ArrayList<String[]>();
        android.content.pm.PackageManager pm = c.getPackageManager();
        ArrayList<String> pre = new ArrayList<String>();
        for (String s : Moments.AIR_PKGS) pre.add(s);
        for (String s : AppGroups.KNOWN[AppGroups.MAPS]) if (s.indexOf('.') > 0) pre.add(s);
        try {
            for (android.content.pm.ApplicationInfo ai : pm.getInstalledApplications(0)) {
                boolean hit = false;
                for (String s : pre) if (ai.packageName.startsWith(s)) { hit = true; break; }
                if (!hit || pm.getLaunchIntentForPackage(ai.packageName) == null || ai.packageName.equals("com.google.android.apps.walletnfcrel")) continue;
                L.add(new String[]{ai.packageName, String.valueOf(pm.getApplicationLabel(ai))});
            }
        } catch (Throwable ignored) { }
        java.util.Collections.sort(L, new java.util.Comparator<String[]>() { public int compare(String[] a, String[] b) { return a[1].compareToIgnoreCase(b[1]); } });
        return L;
    }

    /** for Ask */
    static String facts(Context c) {
        Trip t = next(c);
        if (t == null) return null;
        int left = 0; for (String[] i : packing(c, t)) if (!"1".equals(i[1])) left++;
        return "Next trip: " + t.dest + " from " + new java.text.SimpleDateFormat("EEE d MMM", Locale.UK).format(new java.util.Date(t.start * 86400000L + 43200000L))
                + ", " + nights(t) + " nights" + (wxLine(c) == null ? "" : ", " + wxLine(c)) + "; " + left + " things left to pack.";
    }
}
