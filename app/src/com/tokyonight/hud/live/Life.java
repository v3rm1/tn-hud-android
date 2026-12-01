package com.tokyonight.hud.live;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.HashMap;
import java.util.Locale;

/**
 * Patterns of the day, from Android's usage events, the calendar and the learnt places (all on the phone):
 *
 *   habit loops     a quick check: the screen on, one app, the screen off again within 90 s. Counted per app per day,
 *                   against your usual (the last 14 days)
 *   focus windows   for each weekday and hour, how much long uninterrupted use (sessions of 20 min or more) there was
 *                   and how many notifications interrupted, over 4 weeks: the next best two-hour window
 *   meeting load    today's timed events: hours in them, back-to-back pairs (under 10 min apart), the longest run
 *   places          time spent at each learnt place (arrival to departure), visits and the weekday rhythm
 *   commute         each trip between home and work with its departure and duration (the last 60): this week's total,
 *                   and the departure that is usually quickest
 *   trip            more than 50 km from home and from every learnt place: a trip, with the town's name
 *   parking         where the car's Bluetooth last disconnected (Devices keeps it), and how far it is now
 */
final class Life {
    static SharedPreferences sp(Context c) { return c.getSharedPreferences("hud", Context.MODE_PRIVATE); }

    // ================================================================ habit loops
    static final class Loops { HashMap<String, Integer> today = new HashMap<String, Integer>(); HashMap<String, Float> usual = new HashMap<String, Float>(); String top; int topN; float topUsual; }
    static volatile Loops loops; static volatile long loopsAt;

    /** worked out on a worker thread at most every 20 min */
    static Loops loops(final Context c) {
        if (System.currentTimeMillis() - loopsAt < 20 * 60000L) return loops;
        loopsAt = System.currentTimeMillis();
        new Thread(new Runnable() { public void run() {
            Loops L = new Loops();
            try {
                android.app.usage.UsageStatsManager um = (android.app.usage.UsageStatsManager) c.getSystemService(Context.USAGE_STATS_SERVICE);
                long now = System.currentTimeMillis();
                Calendar k = Calendar.getInstance(); k.set(Calendar.HOUR_OF_DAY, 0); k.set(Calendar.MINUTE, 0); k.set(Calendar.SECOND, 0);
                long today0 = k.getTimeInMillis();
                android.app.usage.UsageEvents ev = um.queryEvents(today0 - 14 * 86400000L, now);
                android.app.usage.UsageEvents.Event e = new android.app.usage.UsageEvents.Event();
                long on = 0; java.util.LinkedHashSet<String> apps = new java.util.LinkedHashSet<String>();
                HashMap<String, Integer> past = new HashMap<String, Integer>();
                while (ev.hasNextEvent()) {
                    ev.getNextEvent(e);
                    int t = e.getEventType();
                    if (t == 15) { on = e.getTimeStamp(); apps.clear(); }                 // SCREEN_INTERACTIVE
                    else if (t == 1 && on > 0) { String p = e.getPackageName(); if (!p.contains("launcher") && !p.equals(c.getPackageName()) && !p.contains("systemui")) apps.add(p); }
                    else if (t == 16 && on > 0) {                                            // SCREEN_NON_INTERACTIVE
                        if (apps.size() == 1 && e.getTimeStamp() - on < 90000L) {
                            String p = apps.iterator().next();
                            HashMap<String, Integer> m = e.getTimeStamp() >= today0 ? L.today : past;
                            m.put(p, (m.containsKey(p) ? m.get(p) : 0) + 1);
                        }
                        on = 0;
                    }
                }
                for (java.util.Map.Entry<String, Integer> x : past.entrySet()) L.usual.put(x.getKey(), x.getValue() / 14f);
                for (java.util.Map.Entry<String, Integer> x : L.today.entrySet()) if (L.top == null || x.getValue() > L.topN) { L.top = x.getKey(); L.topN = x.getValue(); }
                if (L.top != null) { Float u = L.usual.get(L.top); L.topUsual = u == null ? 0 : u; }
            } catch (Throwable ignored) { }
            loops = L;
        } }).start();
        return loops;
    }

    // ================================================================ focus windows
    static volatile float[][] focus; static volatile long focusAt;         // [weekday 1..7][hour 0..23] score

    static float[][] focusMap(final Context c) {
        if (focus != null && System.currentTimeMillis() - focusAt < 6 * 3600000L) return focus;
        focusAt = System.currentTimeMillis();
        new Thread(new Runnable() { public void run() {
            float[][] deep = new float[8][24], intr = new float[8][24];
            try {
                android.app.usage.UsageStatsManager um = (android.app.usage.UsageStatsManager) c.getSystemService(Context.USAGE_STATS_SERVICE);
                long now = System.currentTimeMillis();
                android.app.usage.UsageEvents ev = um.queryEvents(now - 28 * 86400000L, now);
                android.app.usage.UsageEvents.Event e = new android.app.usage.UsageEvents.Event();
                String fg = null; long since = 0;
                Calendar k = Calendar.getInstance();
                while (ev.hasNextEvent()) {
                    ev.getNextEvent(e);
                    int t = e.getEventType();
                    k.setTimeInMillis(e.getTimeStamp());
                    int d = k.get(Calendar.DAY_OF_WEEK), h = k.get(Calendar.HOUR_OF_DAY);
                    if (t == 12) intr[d][h] += 1;                                       // NOTIFICATION_INTERRUPTION
                    else if (t == 1) {
                        if (fg != null && e.getTimeStamp() - since >= 20 * 60000L) { k.setTimeInMillis(since); deep[k.get(Calendar.DAY_OF_WEEK)][k.get(Calendar.HOUR_OF_DAY)] += (e.getTimeStamp() - since) / 60000f; }
                        fg = e.getPackageName(); since = e.getTimeStamp();
                    } else if (t == 16) fg = null;
                }
            } catch (Throwable ignored) { }
            float[][] s = new float[8][24];
            for (int d = 1; d < 8; d++) for (int h = 0; h < 24; h++) s[d][h] = deep[d][h] / 4f - intr[d][h] / 4f * 3;   // per week: deep minutes, less 3 per interruption
            focus = s;
        } }).start();
        return focus;
    }

    /** {start ms, end ms} of the best two-hour window in the next 24 h within waking hours, or null */
    static long[] nextFocus(Context c) {
        float[][] m = focusMap(c);
        if (m == null) return null;
        int[] sl = Learn.sleep(c, System.currentTimeMillis());
        int wake = sl != null ? sl[1] / 60 : 8, bed = sl != null ? Math.min(23, sl[0] / 60 - 1) : 21;
        Calendar k = Calendar.getInstance(); k.set(Calendar.MINUTE, 0); k.set(Calendar.SECOND, 0); k.set(Calendar.MILLISECOND, 0);
        long best = 0; float bs = 5;
        for (int i = 1; i < 24; i++) {
            k.add(Calendar.HOUR_OF_DAY, 1);
            int d = k.get(Calendar.DAY_OF_WEEK), h = k.get(Calendar.HOUR_OF_DAY);
            if (h < wake || h + 2 > bed) continue;
            float s = m[d][h] + m[d][(h + 1) % 24];
            if (s > bs) { bs = s; best = k.getTimeInMillis(); }
        }
        return best == 0 ? null : new long[]{best, best + 2 * 3600000L};
    }

    // ================================================================ meeting load
    static final class Load { float hours; int backToBack, events; long longestRun; }

    /** today's timed, busy events (from the calendar provider). Blocking but quick */
    static Load load(Context c) {
        if (c.checkSelfPermission(android.Manifest.permission.READ_CALENDAR) != 0) return null;
        Calendar k = Calendar.getInstance(); k.set(Calendar.HOUR_OF_DAY, 0); k.set(Calendar.MINUTE, 0); k.set(Calendar.SECOND, 0); k.set(Calendar.MILLISECOND, 0);
        long t0 = k.getTimeInMillis();
        ArrayList<long[]> ev = new ArrayList<long[]>();
        android.database.Cursor q = null;
        try {
            android.net.Uri.Builder u = android.provider.CalendarContract.Instances.CONTENT_URI.buildUpon();
            android.content.ContentUris.appendId(u, t0); android.content.ContentUris.appendId(u, t0 + 86400000L);
            q = c.getContentResolver().query(u.build(), new String[]{android.provider.CalendarContract.Instances.BEGIN, android.provider.CalendarContract.Instances.END,
                    android.provider.CalendarContract.Instances.ALL_DAY, android.provider.CalendarContract.Instances.AVAILABILITY}, null, null, android.provider.CalendarContract.Instances.BEGIN);
            while (q != null && q.moveToNext()) if (q.getInt(2) == 0 && q.getInt(3) != android.provider.CalendarContract.Events.AVAILABILITY_FREE) ev.add(new long[]{q.getLong(0), q.getLong(1)});
        } catch (Throwable ignored) { } finally { if (q != null) q.close(); }
        Load L = new Load(); L.events = ev.size();
        long runStart = -1, runEnd = -1;
        for (int i = 0; i < ev.size(); i++) {
            long[] e = ev.get(i);
            L.hours += (e[1] - e[0]) / 3600000f;
            if (i > 0 && e[0] - ev.get(i - 1)[1] < 10 * 60000L) { L.backToBack++; runEnd = Math.max(runEnd, e[1]); }
            else { runStart = e[0]; runEnd = e[1]; }
            L.longestRun = Math.max(L.longestRun, runEnd - runStart);
        }
        return L;
    }

    // ================================================================ places: dwell
    static volatile String dwellAt; static volatile long dwellSince;

    /** every minute: arriving at and leaving learnt places, the time there added up (prefs lfDwell_<id> minutes, visits) */
    static void dwell(Context c) {
        android.location.Location f = Places.fix;
        String id = Places.nowAt;
        if (id == null) { Habits.Place pl = Habits.at(c, f); if (pl != null) id = Habits.id(pl); }
        if (id == null) id = Flow.wifiPlace(c);
        if (id == null) id = Senses.cellPlace(c);
        long now = System.currentTimeMillis();
        if (id != null && id.equals(dwellAt)) return;
        SharedPreferences p = sp(c);
        if (dwellAt != null && dwellSince > 0 && now - dwellSince > 5 * 60000L) {      // left: the stay counts
            int mins = (int) ((now - dwellSince) / 60000);
            Calendar k = Calendar.getInstance(); k.setTimeInMillis(dwellSince);
            String rh = p.getString("lfRhythm_" + dwellAt, "0,0,0,0,0,0,0");
            String[] r = rh.split(",");
            int dw = k.get(Calendar.DAY_OF_WEEK) - 1;
            try { r[dw] = String.valueOf(Integer.parseInt(r[dw]) + 1); } catch (Throwable ignored) { }
            java.util.Set<String> ids = new java.util.HashSet<String>(java.util.Arrays.asList(p.getString("lfPlaces", "").split("\n"))); ids.add(dwellAt); ids.remove("");
            p.edit().putInt("lfDwell_" + dwellAt, p.getInt("lfDwell_" + dwellAt, 0) + mins).putInt("lfVisits_" + dwellAt, p.getInt("lfVisits_" + dwellAt, 0) + 1)
                    .putLong("lfLast_" + dwellAt, now).putString("lfRhythm_" + dwellAt, android.text.TextUtils.join(",", r)).putString("lfPlaces", android.text.TextUtils.join("\n", ids)).apply();
        }
        dwellAt = id; dwellSince = id == null ? 0 : now;
    }

    static final class Stay { String id, name; int minutes, visits; long last; int[] rhythm = new int[7]; }

    static ArrayList<Stay> stays(Context c) {
        SharedPreferences p = sp(c);
        ArrayList<Stay> out = new ArrayList<Stay>();
        for (String id : p.getString("lfPlaces", "").split("\n")) {
            if (id.isEmpty()) continue;
            Stay s = new Stay(); s.id = id; s.name = Flow.name(c, id); if (s.name == null) s.name = id.startsWith("p") ? "a place" : id;
            s.minutes = p.getInt("lfDwell_" + id, 0); s.visits = p.getInt("lfVisits_" + id, 0); s.last = p.getLong("lfLast_" + id, 0);
            String[] r = p.getString("lfRhythm_" + id, "0,0,0,0,0,0,0").split(",");
            for (int i = 0; i < 7 && i < r.length; i++) try { s.rhythm[i] = Integer.parseInt(r[i]); } catch (NumberFormatException ignored) { }
            out.add(s);
        }
        java.util.Collections.sort(out, new java.util.Comparator<Stay>() { public int compare(Stay a, Stay b) { return b.minutes - a.minutes; } });
        return out;
    }

    // ================================================================ commute
    /** a trip between home and work (Learn.arrived calls it): departure minute of day, duration, when (last 60 kept) */
    static void trip(Context c, String from, String to, long leftAt, long arrivedAt) {
        SharedPreferences p = sp(c);
        Calendar k = Calendar.getInstance(); k.setTimeInMillis(leftAt);
        String e = from + ">" + to + ":" + (k.get(Calendar.HOUR_OF_DAY) * 60 + k.get(Calendar.MINUTE)) + ":" + ((arrivedAt - leftAt) / 60000) + ":" + (leftAt / 60000);
        StringBuilder b = new StringBuilder(e);
        int n = 1;
        for (String x : p.getString("lfTrips", "").split(";")) if (!x.isEmpty() && n++ < 60) b.append(';').append(x);
        p.edit().putString("lfTrips", b.toString()).apply();
    }

    static final class Commute { int weekMinutes, trips; int bestDep = -1, saves; int usualDep = -1; }

    /** this week's commuting, and for the direction from where you are: the 10-minute departure slot that was quickest
     *  against your usual (at least two trips in it) */
    static Commute commute(Context c, String from) {
        Commute out = new Commute();
        long wk = Moments.weekStart() / 60000;
        HashMap<Integer, float[]> slot = new HashMap<Integer, float[]>();
        float all = 0; int alln = 0; ArrayList<Integer> deps = new ArrayList<Integer>();
        for (String x : sp(c).getString("lfTrips", "").split(";")) {
            String[] f = x.split(":");
            if (f.length != 4) continue;
            try {
                int dep = Integer.parseInt(f[1]), dur = Integer.parseInt(f[2]); long at = Long.parseLong(f[3]);
                if (at >= wk) { out.weekMinutes += dur; out.trips++; }
                if (from == null || !f[0].startsWith(from + ">")) continue;
                float[] s = slot.get(dep / 10); if (s == null) slot.put(dep / 10, s = new float[2]);
                s[0] += dur; s[1]++; all += dur; alln++; deps.add(dep);
            } catch (NumberFormatException ignored) { }
        }
        if (alln >= 4) {
            java.util.Collections.sort(deps); out.usualDep = deps.get(deps.size() / 2);
            float mean = all / alln, best = mean;
            for (java.util.Map.Entry<Integer, float[]> e : slot.entrySet()) if (e.getValue()[1] >= 2 && e.getValue()[0] / e.getValue()[1] < best) { best = e.getValue()[0] / e.getValue()[1]; out.bestDep = e.getKey() * 10 + 5; }
            out.saves = Math.round(mean - best);
        }
        return out;
    }

    static final java.util.regex.Pattern WHEN_HOME = java.util.regex.Pattern.compile(
            "(when|what time)\\b.{0,25}\\b(home|back)\\b|\\bwann\\b.{0,25}\\b(zu ?hause|daheim|da|zur\u00fcck)\\b", java.util.regex.Pattern.CASE_INSENSITIVE);

    /** a message asking when you'll be home: a draft from your trips ("Home around 18:40"), else null. Learnt from the
     *  trips you made to home: their median length from where you are (or left from), after your usual departure */
    static String homeReply(Context c, String msg) {
        if (msg == null || !WHEN_HOME.matcher(msg).find()) return null;
        SharedPreferences p = sp(c);
        boolean de = msg.matches("(?is).*\\b(wann|bist|du|zu ?hause|daheim)\\b.*");
        String at = p.getString("plNow", "");
        if ("home".equals(at)) return de ? "Bin schon zu Hause." : "Already home.";
        String from = at.isEmpty() ? p.getString("lnLeftFrom", null) : at;
        long leftAt = at.isEmpty() ? p.getLong("lnLeftAt", 0) : 0;
        ArrayList<Integer> durs = new ArrayList<Integer>();
        for (String x : p.getString("lfTrips", "").split(";")) {
            String[] f = x.split(":");
            if (f.length != 4 || !f[0].endsWith(">home") || from != null && !f[0].startsWith(from + ">")) continue;
            try { durs.add(Integer.parseInt(f[2])); } catch (NumberFormatException ignored) { }
        }
        if (durs.size() < 2) return null;
        java.util.Collections.sort(durs);
        long dur = durs.get(durs.size() / 2) * 60000L, now = System.currentTimeMillis(), go = now;
        if (leftAt > 0 && now - leftAt < 3 * 3600000L) go = leftAt;                     // on the way
        else if (from != null) {                                                        // still there: after the usual departure
            Commute cm = commute(c, from);
            java.util.Calendar k = java.util.Calendar.getInstance();
            int nowMin = k.get(java.util.Calendar.HOUR_OF_DAY) * 60 + k.get(java.util.Calendar.MINUTE);
            if (cm.usualDep > nowMin) go = now + (cm.usualDep - nowMin) * 60000L;
        }
        long eta = (go + dur + 4 * 60000L) / (5 * 60000L) * (5 * 60000L);              // to the next 5 minutes
        String hm = new java.text.SimpleDateFormat("HH:mm", java.util.Locale.getDefault()).format(new java.util.Date(eta));
        return de ? "Gegen " + hm + " zu Hause." : "Home around " + hm + ".";
    }

    // ================================================================ trip
    static volatile String town; static volatile long townAt;

    /** away from home and every learnt place by 50 km or more: the town's name (geocoder, once an hour), else null */
    static String trip(final Context c) {
        final android.location.Location f = Places.fix;
        double[] home = Places.place(c, "home");
        if (f == null || home == null || Places.metres(home[0], home[1], f.getLatitude(), f.getLongitude()) < 50000) return null;
        ArrayList<Habits.Place> L = Habits.places(c);
        if (L != null) for (Habits.Place pl : L) if (Places.metres(pl.lat, pl.lon, f.getLatitude(), f.getLongitude()) < 50000) return null;
        if (System.currentTimeMillis() - townAt > 3600000L) {
            townAt = System.currentTimeMillis();
            new Thread(new Runnable() { public void run() {
                try {
                    java.util.List<android.location.Address> a = new android.location.Geocoder(c, Locale.getDefault()).getFromLocation(f.getLatitude(), f.getLongitude(), 1);
                    if (a != null && !a.isEmpty()) town = a.get(0).getLocality() != null ? a.get(0).getLocality() : a.get(0).getAdminArea();
                } catch (Throwable ignored) { }
            } }).start();
        }
        return town != null ? town : "away";
    }

    // ================================================================ parking
    /** the car you last left: {lat, lon, when, metres from here}, while it is within 3 km and under 24 h; null otherwise */
    static double[] parked() {
        Devices.D car = null;
        try { for (Devices.D d : Devices.list()) if (d.kind == Devices.K_CAR && !d.connected && d.lastSeen > 0 && !Double.isNaN(d.lat) && (car == null || d.lastSeen > car.lastSeen)) car = d; } catch (Throwable ignored) { }
        android.location.Location f = Places.fix;
        if (car == null || f == null || System.currentTimeMillis() - car.lastSeen > 86400000L) return null;
        double m = Places.metres(car.lat, car.lon, f.getLatitude(), f.getLongitude());
        if (m > 3000 || m < 60) return null;
        return new double[]{car.lat, car.lon, car.lastSeen, m};
    }
}
