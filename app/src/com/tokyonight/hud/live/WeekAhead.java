package com.tokyonight.hud.live;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Week ahead (pref waOn; WeekAheadAct, search "week ahead"). Sunday from 17:00, one notification and a page for the
 * seven days from Monday: each day's events (online meetings with a JOIN button: Teams, Zoom, Google Meet, Webex links
 * in the event), how busy it is, and the weather (Open-Meteo daily, your position rounded to ~1 km); then bins, bills
 * due, birthdays (contact cards), a trip, this week's side quest. With Ask on, the on-device model adds one line on the
 * week ("Wednesday is the heavy one"). Built when opened, and once on Sunday evening (kept as pref waWeek).
 */
final class WeekAhead {
    private WeekAhead() { }
    static final int NOTE_ID = 4797;
    static final Pattern JOIN = Pattern.compile("https://[\\w.-]*(teams\\.microsoft\\.com|teams\\.live\\.com|zoom\\.us|meet\\.google\\.com|webex\\.com|whereby\\.com|gotomeeting\\.com)/[^\\s\"'<>)\\]]+");

    static SharedPreferences sp(Context c) { return Prefs.of(c); }
    static boolean on(Context c) { return sp(c).getBoolean("waOn", true); }

    /** the Monday the page is about: the coming one from Friday evening on, else this week's */
    static int monday() {
        Calendar k = Calendar.getInstance();
        int dow = (k.get(Calendar.DAY_OF_WEEK) + 5) % 7;                  // Monday 0
        int today = Days.day(System.currentTimeMillis());
        boolean next = dow >= 5 || (dow == 4 && k.get(Calendar.HOUR_OF_DAY) >= 17);
        return today - dow + (next ? 7 : 0);
    }

    /** a meeting link in an event's text, or null */
    static String join(String s) {
        if (s == null) return null;
        Matcher m = JOIN.matcher(s);
        return m.find() ? m.group() : null;
    }

    /** the week as JSON: {from, line, days: [{day, label, wx, events: [{t, at, all, join}], hours}], extras: [..]} */
    static org.json.JSONObject build(Context c) throws Exception {
        int mon = monday();
        org.json.JSONObject w = new org.json.JSONObject().put("from", mon);
        org.json.JSONArray days = new org.json.JSONArray();
        java.text.SimpleDateFormat lab = new java.text.SimpleDateFormat("EEE d", Locale.UK), hm = new java.text.SimpleDateFormat("HH:mm", Locale.UK);
        for (int d = 0; d < 7; d++) days.put(new org.json.JSONObject().put("day", mon + d).put("label", lab.format(new java.util.Date((mon + d) * 86400000L + 43200000L)).toUpperCase(Locale.UK))
                .put("events", new org.json.JSONArray()).put("hours", 0.0));
        // the calendar
        if (c.checkSelfPermission("android.permission.READ_CALENDAR") == 0) {
            android.database.Cursor k = null;
            try {
                long a = Weekend.at(mon, 0, 0).getTimeInMillis(), b = Weekend.at(mon + 7, 0, 0).getTimeInMillis();
                android.net.Uri.Builder u = android.provider.CalendarContract.Instances.CONTENT_URI.buildUpon();
                android.content.ContentUris.appendId(u, a); android.content.ContentUris.appendId(u, b);
                k = c.getContentResolver().query(u.build(), new String[]{android.provider.CalendarContract.Instances.TITLE, android.provider.CalendarContract.Instances.BEGIN,
                        android.provider.CalendarContract.Instances.END, android.provider.CalendarContract.Instances.ALL_DAY, android.provider.CalendarContract.Instances.EVENT_LOCATION,
                        android.provider.CalendarContract.Instances.DESCRIPTION}, null, null, android.provider.CalendarContract.Instances.BEGIN);
                while (k != null && k.moveToNext()) {
                    boolean all = k.getInt(3) != 0;
                    long bg = k.getLong(1), en = k.getLong(2);
                    int day = all ? (int) (bg / 86400000L) : Days.day(bg);
                    int i = day - mon;
                    if (i < 0 || i > 6) continue;
                    org.json.JSONObject dd = days.getJSONObject(i);
                    String j = join((k.getString(4) == null ? "" : k.getString(4)) + " " + (k.getString(5) == null ? "" : k.getString(5)));
                    org.json.JSONObject e = new org.json.JSONObject().put("t", k.getString(0) == null ? "(no title)" : k.getString(0)).put("at", all ? "all day" : hm.format(new java.util.Date(bg))).put("all", all);
                    if (j != null) e.put("join", j);
                    dd.getJSONArray("events").put(e);
                    if (!all) dd.put("hours", dd.optDouble("hours") + Math.max(0, Math.min(en, bg + 12 * 3600000L) - bg) / 3600000.0);
                }
            } catch (Throwable ignored) { } finally { if (k != null) k.close(); }
        }
        // the weather, daily
        android.location.Location f = Places.fix;
        if (f != null) try {
            java.text.SimpleDateFormat df = new java.text.SimpleDateFormat("yyyy-MM-dd", Locale.US);
            org.json.JSONObject r = new org.json.JSONObject(Bins.get(String.format(Locale.US, "https://api.open-meteo.com/v1/forecast?latitude=%.2f&longitude=%.2f"
                    + "&daily=temperature_2m_max,temperature_2m_min,precipitation_probability_max,weather_code&timezone=auto&start_date=%s&end_date=%s", f.getLatitude(), f.getLongitude(),
                    df.format(new java.util.Date(mon * 86400000L + 43200000L)), df.format(new java.util.Date((mon + 6) * 86400000L + 43200000L))))).optJSONObject("daily");
            if (r != null) for (int d = 0; d < 7; d++) {
                double hi = r.optJSONArray("temperature_2m_max").optDouble(d, Double.NaN), lo = r.optJSONArray("temperature_2m_min").optDouble(d, Double.NaN);
                int pp = r.optJSONArray("precipitation_probability_max") == null ? 0 : r.optJSONArray("precipitation_probability_max").optInt(d, 0);
                if (!Double.isNaN(hi)) days.getJSONObject(d).put("wx", String.format(Locale.US, "%.0f/%.0f° %s", hi, lo, MetroStart.wmo(r.optJSONArray("weather_code").optInt(d, -1)))
                        .replace('-', '−') + (pp >= 50 ? " · rain " + pp + "%" : ""));
            }
        } catch (Throwable ignored) { }
        w.put("days", days);
        // the rest of the week
        org.json.JSONArray ex = new org.json.JSONArray();
        java.text.SimpleDateFormat dmy = new java.text.SimpleDateFormat("yyyyMMdd", Locale.US), short0 = new java.text.SimpleDateFormat("EEE", Locale.UK);
        StringBuilder bins = new StringBuilder();
        for (String[] b : Bins.dates(c)) {
            try {
                int day = Days.day(dmy.parse(b[0]).getTime() + 43200000L);
                if (day >= mon && day < mon + 7) { if (bins.length() > 0) bins.append(" · "); bins.append(short0.format(dmy.parse(b[0]))).append(' ').append(b[1]); }
            } catch (Throwable ignored) { }
        }
        if (bins.length() > 0) ex.put("BINS · " + bins);
        for (String[] b : Bills.list(c)) {
            int day = Integer.parseInt(b[0]);
            if (day < mon + 7) ex.put("BILL · " + b[1] + (b[2].isEmpty() ? "" : " " + b[2]) + " due " + short0.format(new java.util.Date(day * 86400000L + 43200000L)));
        }
        for (String b : birthdays(c, mon)) ex.put("BIRTHDAY · " + b);
        Trips.Trip t = Trips.next(c);
        if (t != null && t.start < mon + 7) ex.put("TRIP · " + t.dest + " from " + short0.format(new java.util.Date(t.start * 86400000L + 43200000L)) + ", " + Trips.nights(t) + " nights");
        for (String[] r : Returns.list(c)) if (Integer.parseInt(r[0]) < mon + 7) ex.put("RETURN BY " + short0.format(new java.util.Date(Integer.parseInt(r[0]) * 86400000L + 43200000L)).toUpperCase(Locale.UK) + " · " + r[1]);
        Quests.Q q = Quests.current(c);
        if (q != null) ex.put("SIDE QUEST · " + q.name);
        w.put("extras", ex);
        w.put("line", line(c, w));
        return w;
    }

    /** birthdays in the week, from the contact cards: "Wed: Anna (34)" */
    static ArrayList<String> birthdays(Context c, int mon) {
        ArrayList<String> L = new ArrayList<String>();
        if (c.checkSelfPermission("android.permission.READ_CONTACTS") != 0) return L;
        android.database.Cursor k = null;
        try {
            k = c.getContentResolver().query(android.provider.ContactsContract.Data.CONTENT_URI,
                    new String[]{android.provider.ContactsContract.Data.DISPLAY_NAME, android.provider.ContactsContract.CommonDataKinds.Event.START_DATE},
                    android.provider.ContactsContract.Data.MIMETYPE + "=? AND " + android.provider.ContactsContract.CommonDataKinds.Event.TYPE + "=?",
                    new String[]{android.provider.ContactsContract.CommonDataKinds.Event.CONTENT_ITEM_TYPE, String.valueOf(android.provider.ContactsContract.CommonDataKinds.Event.TYPE_BIRTHDAY)}, null);
            Calendar now = Calendar.getInstance();
            int today = Days.day(System.currentTimeMillis());
            java.util.HashSet<String> seen = new java.util.HashSet<String>();
            while (k != null && k.moveToNext()) {
                String name = k.getString(0), v = k.getString(1);
                if (name == null || !seen.add(name)) continue;
                int in = Gifts.daysTo(v, now);
                if (in < 0) continue;
                int day = today + in;
                if (day >= mon && day < mon + 7) L.add(new java.text.SimpleDateFormat("EEE", Locale.UK).format(new java.util.Date(day * 86400000L + 43200000L)) + ": " + name);
            }
        } catch (Throwable ignored) { } finally { if (k != null) k.close(); }
        return L;
    }

    /** the model's one line on the week; a plain one without it */
    static String line(Context c, org.json.JSONObject w) {
        org.json.JSONArray days = w.optJSONArray("days");
        int heavy = -1; double most = 0; int total = 0;
        for (int i = 0; days != null && i < days.length(); i++) {
            org.json.JSONObject d = days.optJSONObject(i);
            int n = d.optJSONArray("events").length(); total += n;
            double s = d.optDouble("hours") + n * 0.5;
            if (s > most) { most = s; heavy = i; }
        }
        String plain = total == 0 ? "An open week." : heavy >= 0 ? days.optJSONObject(heavy).optString("label").split(" ")[0].charAt(0) + days.optJSONObject(heavy).optString("label").split(" ")[0].substring(1).toLowerCase(Locale.UK) + " is the heavy one." : "";
        if (!Ask.on(c)) return plain;
        try {
            if (!Mind.ready(c)) return plain;
            StringBuilder b = new StringBuilder();
            for (int i = 0; i < days.length(); i++) {
                org.json.JSONObject d = days.optJSONObject(i);
                b.append(d.optString("label")).append(": ").append(d.optJSONArray("events").length()).append(" events, ").append(String.format(Locale.US, "%.1f", d.optDouble("hours"))).append(" h busy, ").append(d.optString("wx", "")).append('\n');
            }
            org.json.JSONArray ex = w.optJSONArray("extras");
            for (int i = 0; ex != null && i < ex.length(); i++) b.append(ex.optString(i)).append('\n');
            org.json.JSONObject schema = new org.json.JSONObject().put("type", "object").put("properties", new org.json.JSONObject()
                    .put("line", new org.json.JSONObject().put("type", "string"))).put("required", new org.json.JSONArray().put("line"));
            org.json.JSONArray m = new org.json.JSONArray()
                    .put(new org.json.JSONObject().put("role", "system").put("content", Ask.voice(c) + "Sum up the user's coming week in one short sentence (at most 16 words): the heavy day, anything to plan for. Use only these facts. Output JSON only: line."))
                    .put(new org.json.JSONObject().put("role", "user").put("content", b.toString()));
            String s = new org.json.JSONObject(Ask.complete(c, m, schema, 60)).optString("line", "").trim();
            return s.isEmpty() || s.length() > 140 ? plain : s;
        } catch (Throwable t) { return plain; }
    }

    /** AlertJob: Sunday 17:00-21:00, once */
    static void sunday(Context c) {
        if (!on(c)) return;
        Calendar k = Calendar.getInstance();
        if (k.get(Calendar.DAY_OF_WEEK) != Calendar.SUNDAY || k.get(Calendar.HOUR_OF_DAY) < 17 || k.get(Calendar.HOUR_OF_DAY) >= 21) return;
        SharedPreferences p = sp(c);
        if (p.getInt("waTold", -1) == monday()) return;
        try {
            org.json.JSONObject w = build(c);
            p.edit().putString("waWeek", w.toString()).putInt("waTold", monday()).apply();
            Alerts.notify(c, NOTE_ID, "Week ahead", w.optString("line"), new android.content.Intent(c, WeekAheadAct.class));
        } catch (Throwable ignored) { }
    }

    static org.json.JSONObject kept(Context c) {
        try { org.json.JSONObject w = new org.json.JSONObject(sp(c).getString("waWeek", "")); return w.optInt("from") == monday() ? w : null; } catch (Throwable t) { return null; }
    }
}
