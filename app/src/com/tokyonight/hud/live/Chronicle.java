package com.tokyonight.hud.live;

import android.content.Context;
import android.database.Cursor;
import android.net.Uri;
import android.provider.CallLog;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.TimeZone;

/**
 * The chronicle of a day (ChronicleAct): the paths you walked, ran and rode, the calendar's events, who you talked
 * to (the call log, and who wrote, from the message log People keeps), the photos taken, the day's numbers (steps,
 * sleep, screen time, daylight from the 60-day history Body keeps) and the weather (Open-Meteo: the forecast API
 * for the last 90 days, its archive before that, for home's coordinates rounded to 2 decimals; kept once fetched).
 * Also the "a year ago" tile: from 6 to 12 in the morning, this date in the nearest earlier year with photos or
 * events (up to ten years back).
 * Days are epoch days in local time (People.day).
 */
final class Chronicle {
    private Chronicle() { }

    static long start(int day) {
        long utc = day * 86400000L;
        return utc - TimeZone.getDefault().getOffset(utc);
    }

    static int dayOf(Calendar k) { return People.day(k.getTimeInMillis()); }

    static final class Day {
        int day; String title, wx;
        ArrayList<String[]> numbers = new ArrayList<String[]>();   // {label, value}
        ArrayList<Tracker.Track> tracks = new ArrayList<Tracker.Track>();
        ArrayList<String[]> events = new ArrayList<String[]>();    // {time, title}
        ArrayList<String[]> people = new ArrayList<String[]>();    // {name, what}
        ArrayList<Long> photos = new ArrayList<Long>(); int photoCount;
        ArrayList<Object[]> moments = new ArrayList<Object[]>();   // {Long time, kind, text}, for playing the day back
        ArrayList<Long> photoTimes = new ArrayList<Long>();
    }

    /** the moments in time order */
    static void sortMoments(Day d) {
        java.util.Collections.sort(d.moments, new java.util.Comparator<Object[]>() { public int compare(Object[] x, Object[] y) { return Long.compare((Long) x[0], (Long) y[0]); } });
    }

    static Day load(Context c, int day) {
        Day d = new Day(); d.day = day;
        long a = start(day), b = start(day + 1);
        d.title = new java.text.SimpleDateFormat("EEEE d MMMM yyyy", Locale.UK).format(new java.util.Date(a + 3600000L));
        numbers(c, d);
        long fm = 0; int fs = 0;
        for (long[] s : FocusTimer.sessions(c)) if (s[0] >= a && s[0] < b) { fm += (s[1] - s[0]) / 60000; fs++; }
        if (fs > 0) d.numbers.add(new String[]{"FOCUS", (fm >= 60 ? fm / 60 + " h " + fm % 60 + " min" : fm + " min") + (fs > 1 ? " \u00b7 " + fs + "\u00d7" : "")});
        for (Tracker.Track t : Tracker.tracks(c)) if (t.start >= a && t.start < b) d.tracks.add(t);
        events(c, d, a, b);
        people(c, d, a, b);
        photos(c, d, a, b, 12);
        for (Long pt : d.photoTimes) d.moments.add(new Object[]{pt, "PHOTO", "photo"});
        for (Tracker.Track t : d.tracks) d.moments.add(new Object[]{t.start, t.kind, String.format(Locale.UK, "%.1f km", t.km)});
        sortMoments(d);
        d.wx = c.getSharedPreferences("hud", Context.MODE_PRIVATE).getString("chWx_" + day, null);
        return d;
    }

    /** the day's numbers from Body's history ("dayKey:bed:sleep:steps:screen:daylight", 60 days) */
    static void numbers(Context c, Day d) {
        Calendar k = Calendar.getInstance(); k.setTimeInMillis(start(d.day) + 3600000L);
        String key = Moments.dayKey(k) + ":";
        for (String row : c.getSharedPreferences("hud", Context.MODE_PRIVATE).getString("bdHist", "").split(";")) {
            if (!row.startsWith(key)) continue;
            String[] f = row.split(":");
            if (f.length < 6) return;
            float steps = Float.parseFloat(f[3]), sleep = Float.parseFloat(f[2]), screen = Float.parseFloat(f[4]);
            int light = Math.round(Float.parseFloat(f[5]));
            if (steps >= 0) d.numbers.add(new String[]{"STEPS", String.format(Locale.UK, "%,d", Math.round(steps))});
            if (sleep > 0) d.numbers.add(new String[]{"SLEEP", Body.mins(sleep).toLowerCase(Locale.ROOT)});
            if (screen > 0) d.numbers.add(new String[]{"SCREEN", Body.mins(screen).toLowerCase(Locale.ROOT)});
            if (light > 0) d.numbers.add(new String[]{"DAYLIGHT", light + " min"});
            return;
        }
    }

    static void events(Context c, Day d, long a, long b) {
        if (c.checkSelfPermission("android.permission.READ_CALENDAR") != 0) return;
        Cursor q = null;
        try {
            Uri.Builder u = android.provider.CalendarContract.Instances.CONTENT_URI.buildUpon();
            android.content.ContentUris.appendId(u, a); android.content.ContentUris.appendId(u, b);
            q = c.getContentResolver().query(u.build(), new String[]{android.provider.CalendarContract.Instances.TITLE, android.provider.CalendarContract.Instances.BEGIN,
                    android.provider.CalendarContract.Instances.ALL_DAY}, null, null, android.provider.CalendarContract.Instances.BEGIN);
            java.text.SimpleDateFormat hm = new java.text.SimpleDateFormat("HH:mm", Locale.UK);
            while (q != null && q.moveToNext() && d.events.size() < 12) {
                String t = q.getString(0);
                if (t == null || t.trim().isEmpty()) continue;
                d.events.add(new String[]{q.getInt(2) == 1 ? "ALL DAY" : hm.format(new java.util.Date(q.getLong(1))), t.trim()});
                if (q.getInt(2) != 1) d.moments.add(new Object[]{q.getLong(1), "EVENT", t.trim()});
            }
        } catch (Throwable ignored) { } finally { if (q != null) q.close(); }
    }

    /** calls by name (how many, how long), then who wrote (from the message log) */
    static void people(Context c, Day d, long a, long b) {
        LinkedHashMap<String, long[]> calls = new LinkedHashMap<String, long[]>();   // name -> {calls, seconds}
        if (c.checkSelfPermission("android.permission.READ_CALL_LOG") == 0) {
            Cursor q = null;
            try {
                q = c.getContentResolver().query(CallLog.Calls.CONTENT_URI, new String[]{CallLog.Calls.CACHED_NAME, CallLog.Calls.NUMBER, CallLog.Calls.DURATION, CallLog.Calls.TYPE, CallLog.Calls.DATE},
                        CallLog.Calls.DATE + ">=? AND " + CallLog.Calls.DATE + "<?", new String[]{String.valueOf(a), String.valueOf(b)}, CallLog.Calls.DATE);
                while (q != null && q.moveToNext()) {
                    String n = q.getString(0) != null && !q.getString(0).isEmpty() ? q.getString(0) : q.getString(1);
                    if (n == null) continue;
                    long[] v = calls.get(n); if (v == null) { v = new long[3]; calls.put(n, v); }
                    v[0]++; v[1] += q.getLong(2); if (q.getInt(3) == CallLog.Calls.MISSED_TYPE) v[2]++;
                    d.moments.add(new Object[]{q.getLong(4), q.getInt(3) == CallLog.Calls.MISSED_TYPE ? "MISSED" : "CALL", n});
                }
            } catch (Throwable ignored) { } finally { if (q != null) q.close(); }
        }
        for (java.util.Map.Entry<String, long[]> e : calls.entrySet()) {
            long[] v = e.getValue();
            String what = v[0] + (v[0] == 1 ? " call" : " calls") + (v[1] > 0 ? " · " + People.mins(v[1]) : "") + (v[2] > 0 ? " · " + v[2] + " missed" : "");
            d.people.add(new String[]{e.getKey(), what});
        }
        LinkedHashMap<String, ArrayList<String>> wrote = new LinkedHashMap<String, ArrayList<String>>();
        synchronized (People.class) {
            for (java.util.Map.Entry<String, People.Seen> e : People.msgs(c).entrySet()) {
                if (!e.getValue().days.contains(d.day)) continue;
                String[] f = e.getKey().split("\u0001", 2);
                String n = cap(f[0]);
                ArrayList<String> apps = wrote.get(n); if (apps == null) { apps = new ArrayList<String>(); wrote.put(n, apps); }
                if (f.length > 1 && !f[1].isEmpty()) apps.add(f[1]);
            }
        }
        for (java.util.Map.Entry<String, ArrayList<String>> e : wrote.entrySet())
            d.people.add(new String[]{e.getKey(), "wrote" + (e.getValue().isEmpty() ? "" : " · " + android.text.TextUtils.join(", ", e.getValue()))});
    }

    static String cap(String s) {
        StringBuilder b = new StringBuilder();
        for (String w : s.split(" ")) { if (w.isEmpty()) continue; if (b.length() > 0) b.append(' '); b.append(Character.toUpperCase(w.charAt(0))).append(w.substring(1)); }
        return b.toString();
    }

    static void photos(Context c, Day d, long a, long b, int max) {
        String perm = android.os.Build.VERSION.SDK_INT >= 33 ? "android.permission.READ_MEDIA_IMAGES" : "android.permission.READ_EXTERNAL_STORAGE";
        if (c.checkSelfPermission(perm) != 0) return;
        Cursor q = null;
        try {
            q = c.getContentResolver().query(android.provider.MediaStore.Images.Media.EXTERNAL_CONTENT_URI, new String[]{android.provider.MediaStore.Images.Media._ID, android.provider.MediaStore.Images.Media.DATE_TAKEN},
                    android.provider.MediaStore.Images.Media.DATE_TAKEN + ">=? AND " + android.provider.MediaStore.Images.Media.DATE_TAKEN + "<?",
                    new String[]{String.valueOf(a), String.valueOf(b)}, android.provider.MediaStore.Images.Media.DATE_TAKEN);
            if (q == null) return;
            d.photoCount = q.getCount();
            while (q.moveToNext()) {
                if (d.photos.size() < max) d.photos.add(q.getLong(0));
                if (max > 0 && d.photoTimes.size() < 200) d.photoTimes.add(q.getLong(1));
            }
        } catch (Throwable ignored) { } finally { if (q != null) q.close(); }
    }

    static android.graphics.Bitmap thumb(Context c, long id, int px) {
        Uri u = android.content.ContentUris.withAppendedId(android.provider.MediaStore.Images.Media.EXTERNAL_CONTENT_URI, id);
        try {                                                          // API 29: loadThumbnail
            return (android.graphics.Bitmap) android.content.ContentResolver.class.getMethod("loadThumbnail", Uri.class, android.util.Size.class, android.os.CancellationSignal.class)
                    .invoke(c.getContentResolver(), u, new android.util.Size(px, px), null);
        } catch (Throwable t) {
            try { return android.provider.MediaStore.Images.Thumbnails.getThumbnail(c.getContentResolver(), id, android.provider.MediaStore.Images.Thumbnails.MINI_KIND, null); }
            catch (Throwable e) { return null; }
        }
    }

    /** the day's weather from Open-Meteo, kept once fetched; null when there is no place or no network */
    static String weather(Context c, int day) {
        android.content.SharedPreferences p = c.getSharedPreferences("hud", Context.MODE_PRIVATE);
        String got = p.getString("chWx_" + day, null);
        if (got != null) return got;
        int today = People.day(System.currentTimeMillis());
        if (day >= today) return null;
        double[] at = Places.place(c, "home");
        if (at == null && Places.fix != null) at = new double[]{Places.fix.getLatitude(), Places.fix.getLongitude()};
        if (at == null) return null;
        String date = new java.text.SimpleDateFormat("yyyy-MM-dd", Locale.US).format(new java.util.Date(start(day) + 3600000L));
        String host = today - day <= 90 ? "https://api.open-meteo.com/v1/forecast" : "https://archive-api.open-meteo.com/v1/archive";
        try {
            String js = SetWallpaper.get(new java.net.URL(String.format(Locale.US, "%s?latitude=%.2f&longitude=%.2f&daily=weather_code,temperature_2m_max,temperature_2m_min,precipitation_sum&timezone=auto&start_date=%s&end_date=%s",
                    host, at[0], at[1], date, date)));
            org.json.JSONObject dl = new org.json.JSONObject(js).getJSONObject("daily");
            int code = dl.getJSONArray("weather_code").getInt(0);
            double hi = dl.getJSONArray("temperature_2m_max").getDouble(0), lo = dl.getJSONArray("temperature_2m_min").getDouble(0);
            double rain = dl.getJSONArray("precipitation_sum").optDouble(0, 0);
            String s = Math.round(lo) + "–" + Math.round(hi) + "° · " + MetroStart.wmo(code).toLowerCase(Locale.ROOT) + (rain >= 0.5 ? String.format(Locale.UK, " · %.0f mm", rain) : "");
            if (today - day > 6) p.edit().putString("chWx_" + day, s).apply();   // recent days may still be corrected
            return s;
        } catch (Throwable t) { return null; }
    }

    /** "", "today", "yesterday", "3 days ago", "3 dec", "3 december 2025", "2025-12-03" as an epoch day; MIN_VALUE when not a day */
    static int parseDay(String s, Calendar now) {
        String t = s == null ? "" : s.trim().toLowerCase(Locale.UK);
        int today = dayOf(now);
        if (t.isEmpty() || t.equals("today")) return today;
        if (t.equals("yesterday")) return today - 1;
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("^(\\d{1,4})\\s*(days?|weeks?|years?)\\s+ago$").matcher(t);
        if (m.find()) {
            int n = Integer.parseInt(m.group(1));
            if (m.group(2).startsWith("day")) return today - n;
            if (m.group(2).startsWith("week")) return today - 7 * n;
            Calendar k = (Calendar) now.clone(); k.add(Calendar.YEAR, -n); return dayOf(k);
        }
        String[][] F = {{"yyyy-MM-dd", "y"}, {"d MMM yyyy", "y"}, {"d MMMM yyyy", "y"}, {"MMM d yyyy", "y"}, {"d MMM", ""}, {"d MMMM", ""}, {"MMM d", ""}, {"MMMM d", ""}};
        for (String[] f : F) {
            try {
                java.text.SimpleDateFormat p = new java.text.SimpleDateFormat(f[0], Locale.UK); p.setLenient(false);
                java.text.ParsePosition pos = new java.text.ParsePosition(0);
                java.util.Date dt = p.parse(t, pos);
                if (dt == null || pos.getIndex() != t.length()) continue;
                Calendar k = Calendar.getInstance(); k.setTime(dt); k.set(Calendar.HOUR_OF_DAY, 12);
                if (f[1].isEmpty()) { k.set(Calendar.YEAR, now.get(Calendar.YEAR)); if (dayOf(k) > today) k.add(Calendar.YEAR, -1); }
                int d = dayOf(k);
                return d > today ? Integer.MIN_VALUE : d;
            } catch (Throwable ignored) { }
        }
        return Integer.MIN_VALUE;
    }

    // ---------------------------------------------------------------- a year ago
    static final class Year { int day; String big, label, line1, line2; }
    static volatile Year year; static volatile int yearFor = -1; static volatile boolean yearBusy;

    static boolean yearDone(Context c) { return c.getSharedPreferences("hud", Context.MODE_PRIVATE).getInt("chYearDone", -1) == People.day(System.currentTimeMillis()); }
    static void markYear(Context c) { c.getSharedPreferences("hud", Context.MODE_PRIVATE).edit().putInt("chYearDone", People.day(System.currentTimeMillis())).apply(); }

    /** this date in the nearest earlier year with photos or events; worked out once a day in the background */
    static Year yearAgo(final Context c) {
        final int today = People.day(System.currentTimeMillis());
        if (yearFor == today || yearBusy) return year;
        yearBusy = true;
        new Thread(new Runnable() { public void run() {
            Year found = null;
            try {
                for (int back = 1; back <= 10 && found == null; back++) {
                    Calendar k = Calendar.getInstance(); k.add(Calendar.YEAR, -back);
                    int day = dayOf(k);
                    Day d = new Day(); d.day = day;
                    long a = start(day), b = start(day + 1);
                    photos(c, d, a, b, 0);
                    events(c, d, a, b);
                    if (d.photoCount == 0 && d.events.isEmpty()) continue;
                    Year y = new Year(); y.day = day;
                    y.big = back == 1 ? "1 YEAR AGO" : back + " YEARS AGO";
                    y.label = new java.text.SimpleDateFormat("EEE d MMM yyyy", Locale.UK).format(new java.util.Date(a + 3600000L)).toUpperCase(Locale.UK) + " · TAP";
                    y.line1 = d.photoCount > 0 ? d.photoCount + (d.photoCount == 1 ? " PHOTO" : " PHOTOS") : d.events.get(0)[1].toUpperCase(Locale.getDefault());
                    y.line2 = d.photoCount > 0 && !d.events.isEmpty() ? d.events.get(0)[1].toUpperCase(Locale.getDefault()) : d.events.size() > 1 ? d.events.get(1)[1].toUpperCase(Locale.getDefault()) : "";
                    found = y;
                }
            } catch (Throwable ignored) { }
            year = found; yearFor = today; yearBusy = false;
        } }).start();
        return year;
    }
}
