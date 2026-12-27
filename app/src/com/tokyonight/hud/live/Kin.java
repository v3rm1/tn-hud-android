package com.tokyonight.hud.live;

import android.content.Context;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;

/**
 * Which apps belong together: what you usually open straight after an app, and what you used during a stretch of time. From Android's
 * own record of what was in front (usage access; it keeps about ten days), read on a worker thread every three hours at most, when asked; only the few
 * names that recur are kept in memory. pairs() is pure (KinTest).
 */
final class Kin {
    private Kin() { }
    private static final long SOON = 5 * 60000L; private static final int OFTEN = 3, MOST = 3;
    private static volatile HashMap<String, String[]> after = new HashMap<String, String[]>(); private static volatile long at; private static volatile boolean busy;
    private static volatile HashMap<String, Float> ties = new HashMap<String, Float>();

    /** for each app, those opened within five minutes after it at least three times, the most often first. pkg, t: what came to the front and when, oldest first */
    static HashMap<String, String[]> pairs(ArrayList<String> pkg, ArrayList<Long> t) {
        HashMap<String, HashMap<String, Integer>> n = new HashMap<String, HashMap<String, Integer>>();
        for (int i = 1; i < pkg.size(); i++) {
            String a = pkg.get(i - 1), b = pkg.get(i); if (a.equals(b) || t.get(i) - t.get(i - 1) > SOON) continue;
            HashMap<String, Integer> m = n.get(a); if (m == null) n.put(a, m = new HashMap<String, Integer>()); Integer k = m.get(b); m.put(b, k == null ? 1 : k + 1);
        }
        HashMap<String, String[]> out = new HashMap<String, String[]>();
        for (Map.Entry<String, HashMap<String, Integer>> e : n.entrySet()) { ArrayList<String> L = most(e.getValue(), OFTEN); if (!L.isEmpty()) out.put(e.getKey(), L.toArray(new String[0])); }
        return out;
    }
    private static ArrayList<String> most(final HashMap<String, Integer> m, int least) {
        ArrayList<String> L = new ArrayList<String>(); for (Map.Entry<String, Integer> e : m.entrySet()) if (e.getValue() >= least) L.add(e.getKey());
        Collections.sort(L, new Comparator<String>() { public int compare(String x, String y) { int d = m.get(y) - m.get(x); return d != 0 ? d : x.compareTo(y); } });
        return L.size() > MOST ? new ArrayList<String>(L.subList(0, MOST)) : L;
    }

    /** what usually follows this app; empty until it has been read once, or without usage access */
    static String[] after(Context c, String pkg) { read(c); String[] s = after.get(pkg); return s == null ? new String[0] : s; }

    /** how close two apps are (Spaces.ties); empty until it has been read once */
    static HashMap<String, Float> ties(Context c) { read(c); return ties; }

    private static void read(Context c) {
        long now = System.currentTimeMillis(); if (busy || now - at < 3 * 3600000L) return; busy = true; at = now; final Context ac = c.getApplicationContext();
        Bg.thread(new Runnable() { public void run() {
            try {
                ArrayList<String> p = new ArrayList<String>();
                ArrayList<Long> t = new ArrayList<Long>();
                front(ac, System.currentTimeMillis() - 10 * 86400000L, System.currentTimeMillis(), p, t);
                after = pairs(p, t);
                ties = Spaces.ties(p, t);
            }
            catch (Throwable e) { Incidents.fail(ac, "kin", e); } finally { busy = false; }
        } }, "tnhud-kin").start();
    }

    /** the apps used most often between two times, TN-HUD and the system's own aside. Blocking */
    static ArrayList<String> during(Context c, long from, long to) {
        ArrayList<String> p = new ArrayList<String>();
        front(c, from, to, p, new ArrayList<Long>());
        HashMap<String, Integer> n = new HashMap<String, Integer>();
        for (String s : p) { Integer k = n.get(s); n.put(s, k == null ? 1 : k + 1); }
        return most(n, 1);
    }

    private static void front(Context c, long from, long to, ArrayList<String> p, ArrayList<Long> t) {
        android.app.AppOpsManager ao = (android.app.AppOpsManager) c.getSystemService(Context.APP_OPS_SERVICE);
        if (ao.checkOpNoThrow("android:get_usage_stats", android.os.Process.myUid(), c.getPackageName()) != android.app.AppOpsManager.MODE_ALLOWED) return;
        HashSet<String> no = new HashSet<String>(), yes = new HashSet<String>(); no.add(c.getPackageName()); no.add("com.android.systemui"); no.add("android"); String was = "";
        android.app.usage.UsageEvents ev = ((android.app.usage.UsageStatsManager) c.getSystemService(Context.USAGE_STATS_SERVICE)).queryEvents(from, to);
        android.app.usage.UsageEvents.Event e = new android.app.usage.UsageEvents.Event();
        while (ev != null && ev.getNextEvent(e)) {
            if (e.getEventType() != android.app.usage.UsageEvents.Event.MOVE_TO_FOREGROUND) continue; String k = e.getPackageName(); if (k.equals(was) || no.contains(k)) continue;
            if (!yes.contains(k)) { if (c.getPackageManager().getLaunchIntentForPackage(k) == null) { no.add(k); continue; } yes.add(k); }
            p.add(k); t.add(e.getTimeStamp()); was = k;
        }
    }
}
