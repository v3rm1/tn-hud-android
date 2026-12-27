package com.tokyonight.hud.live;

import android.content.Context;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Locale;

/**
 * How long events really take (pref evLen). Once a day the day before is looked at: an event with a call is over when its app was last
 * in front (Android's usage record), one at a place of its own when you left it (the position log, Geotag). An event whose end can't be
 * seen, a meeting in the office you stay in all day, is left out. After three times the median is what an event of that name usually
 * takes: the ring shows it past the planned end, free time and the way to the next one count with it, and the odds draw from what was
 * measured in place of an assumption. The names and minutes stay on the phone (pref evLens, a year). Everything but the reading is
 * pure (LengthsTest).
 */
final class Lengths {
    private Lengths() { }
    static final long M = 60000L; static final int TIMES = 3; private static final int BACK = 30, MOST = 600;
    private static final HashSet<String> CALLS = new HashSet<String>(Arrays.asList("com.microsoft.teams", "us.zoom.videomeetings", "com.google.android.apps.tachyon", "com.google.android.apps.meetings",
            "com.cisco.webex.meetings", "org.jitsi.meet", "com.skype.raider", "com.discord", "com.slack"));

    /** the name an event keeps from week to week: no dates, numbers or marks */
    static String name(String title) { return title == null ? "" : title.toLowerCase(Locale.ROOT).replaceAll("[^\\p{L} ]", " ").replaceAll("\\s+", " ").trim(); }

    static final class Seen { String name; int day, planned, took; }
    static ArrayList<Seen> list(String s) {
        ArrayList<Seen> L = new ArrayList<Seen>();
        for (String l : s.split("\n")) {
            String[] f = l.split("\t"); if (f.length != 4) continue;
            Seen x = new Seen(); x.name = f[0];
            try { x.day = Integer.parseInt(f[1]); x.planned = Integer.parseInt(f[2]); x.took = Integer.parseInt(f[3]); } catch (NumberFormatException bad) { continue; }
            L.add(x);
        }
        return L;
    }
    static String line(String name, int day, int planned, int took) { return name + "\t" + day + "\t" + planned + "\t" + took + "\n"; }

    /** by name: how many minutes past the planned end each one was over (before it: negative), for names seen three times or more */
    static HashMap<String, int[]> over(ArrayList<Seen> L) {
        HashMap<String, ArrayList<Integer>> by = new HashMap<String, ArrayList<Integer>>();
        for (Seen x : L) { ArrayList<Integer> v = by.get(x.name); if (v == null) by.put(x.name, v = new ArrayList<Integer>()); v.add(x.took - x.planned); }
        HashMap<String, int[]> R = new HashMap<String, int[]>();
        for (java.util.Map.Entry<String, ArrayList<Integer>> e : by.entrySet()) {
            if (e.getValue().size() < TIMES) continue;
            Collections.sort(e.getValue()); int[] a = new int[e.getValue().size()]; for (int i = 0; i < a.length; i++) a[i] = e.getValue().get(i);
            R.put(e.getKey(), a);
        }
        return R;
    }
    static int median(int[] sorted) { return sorted[sorted.length / 2]; }

    /** worth saying: five minutes and a seventh of the planned time */
    static boolean matters(int over, int planned) { return Math.abs(over) >= 5 && Math.abs(over) * 7 >= planned; }

    /** the last time a call's app went away, when it was open from about the start and closed near the end; spans: {from, to} in order; 0: not seen */
    static long callEnd(ArrayList<long[]> spans, long at, long end) {
        long last = 0; boolean from = false;
        for (long[] s : spans) {
            if (s[1] < at || s[0] > end + 90 * M) continue;
            if (!from) { if (s[0] > at + 15 * M) return 0; from = true; }
            else if (s[0] > end && s[0] - last > 10 * M) break;       // opened again later: another matter
            last = s[1];
        }
        return last > at + 3 * M ? last : 0;
    }

    /** when you left where the event was: fixes {time, lat, lon} of that day, in order; 0 when it can't be told */
    static long leftAt(ArrayList<double[]> fixes, long at, long end) {
        double la = 0, lo = 0; int n = 0;
        for (double[] f : fixes) if (f[0] >= at + (end - at) / 4 && f[0] <= end - (end - at) / 4) { la += f[1]; lo += f[2]; n++; }
        if (n == 0) return 0;
        la /= n; lo /= n; double[] in = null;
        for (double[] f : fixes) {
            if (f[0] < at + (end - at) / 3) continue;
            boolean here = Geotag.meters(la, lo, f[1], f[2]) <= 200;
            if (here) { in = f; continue; }
            if (in == null) return 0;                                  // on the move all through it
            if (f[0] - in[0] > 20 * M || f[0] > end + 180 * M) return 0;    // no fix near the moment, or you stayed on
            return (long) ((in[0] + f[0]) / 2);
        }
        return 0;
    }

    // ---------------------------------------------------------------- on the phone

    private static volatile HashMap<String, int[]> known = new HashMap<String, int[]>(); private static volatile String knownOf;

    static boolean on(Context c) { return Prefs.of(c).getBoolean("evLen", true); }

    /** minutes past its end an event of this name was over, each time; null when it isn't known (or this is off) */
    static int[] of(Context c, String title) {
        if (!on(c)) return null;
        String s = Prefs.str(c, "evLens", ""); if (!s.equals(knownOf)) { known = over(list(s)); knownOf = s; }
        return known.get(name(title));
    }

    /** an event as it is read from the calendar: when it is likely over, and in words */
    static void tell(Context c, HomeData.Item e) {
        int[] a = of(c, e.title); if (a == null || e.allDay) return;
        int by = median(a), planned = (int) ((e.end - e.at) / M); if (!matters(by, planned) || planned + by < 1) return;
        e.likely = e.end + by * M; e.sub += " \u00b7 usually " + Depart.span(planned + by);
    }

    /** once a day: yesterday, and the first time as far back as the records go */
    static void tick(Context c) {
        if (!on(c)) return; android.content.SharedPreferences p = Prefs.of(c); int today = Days.day(System.currentTimeMillis()), done = p.getInt("evLenDay", today - BACK);
        if (done >= today - 1) return;
        StringBuilder b = new StringBuilder(p.getString("evLens", ""));
        for (int d = Math.max(done + 1, today - BACK); d < today; d++) for (HomeData.Item e : HomeData.eventsOn(c, Days.start(d))) {
            long len = e.end - e.at; String nm = name(e.title); if (e.allDay || len < 10 * M || len > 240 * M || nm.length() < 3 || Days.day(e.at) != d) continue;
            long over = callEnd(calls(c, e.at, e.end), e.at, e.end);
            if (over == 0) { ArrayList<double[]> f = fixes(c, e.at, e.end); over = own(c, f, e) ? leftAt(f, e.at, e.end) : 0; }
            if (over > 0) b.append(line(nm, d, (int) (len / M), Math.max(1, (int) ((over - e.at) / M))));
        }
        String[] L = b.toString().split("\n"); StringBuilder k = new StringBuilder();
        for (int i = Math.max(0, L.length - MOST); i < L.length; i++) { String[] f = L[i].split("\t"); if (f.length == 4 && today - Integer.parseInt(f[1]) < 366) k.append(L[i]).append('\n'); }
        p.edit().putString("evLens", k.toString()).putInt("evLenDay", today - 1).apply();
    }

    /** a place of its own: not at home or at work, which you leave for other reasons */
    private static boolean own(Context c, ArrayList<double[]> fixes, HomeData.Item e) {
        for (String w : new String[]{"home", "work"}) {
            double[] p = Places.place(c, w); if (p == null) continue;
            for (double[] f : fixes) if (f[0] >= e.at && f[0] <= e.end && Geotag.meters(p[0], p[1], f[1], f[2]) < 250) return false;
        }
        return true;
    }

    private static ArrayList<long[]> calls(Context c, long at, long end) {
        ArrayList<long[]> L = new ArrayList<long[]>();
        android.app.usage.UsageStatsManager um = (android.app.usage.UsageStatsManager) c.getSystemService(Context.USAGE_STATS_SERVICE); if (um == null) return L;
        android.app.usage.UsageEvents ev = um.queryEvents(at - 15 * M, end + 120 * M); if (ev == null) return L;
        android.app.usage.UsageEvents.Event e = new android.app.usage.UsageEvents.Event(); long from = 0; String who = null;
        while (ev.hasNextEvent()) {
            ev.getNextEvent(e); String pk = e.getPackageName(); int t = e.getEventType();
            if (t == android.app.usage.UsageEvents.Event.MOVE_TO_FOREGROUND) { if (CALLS.contains(pk)) { if (who == null) { who = pk; from = e.getTimeStamp(); } } }
            else if (t == android.app.usage.UsageEvents.Event.MOVE_TO_BACKGROUND && pk.equals(who)) { L.add(new long[]{from, e.getTimeStamp()}); who = null; }
        }
        return L;
    }

    private static ArrayList<double[]> fixes(Context c, long at, long end) {
        ArrayList<double[]> L = new ArrayList<double[]>(); File f = new File(Geotag.dir(c), Geotag.day(at) + ".txt"); if (!f.exists()) return L;
        try {
            BufferedReader r = new BufferedReader(new InputStreamReader(new FileInputStream(f), "UTF-8"));
            try {
                for (String l; (l = r.readLine()) != null; ) {
                    String[] x = l.split(" "); if (x.length < 3) continue;
                    double t = Double.parseDouble(x[0]); if (t >= at && t <= end + 200 * M) L.add(new double[]{t, Double.parseDouble(x[1]), Double.parseDouble(x[2])});
                }
            } finally { r.close(); }
        } catch (IOException e) { Incidents.fail(c, "position log", e); } catch (NumberFormatException e) { Incidents.fail(c, "position log", e); }
        return L;
    }
}
