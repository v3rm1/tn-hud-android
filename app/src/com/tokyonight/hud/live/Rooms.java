package com.tokyonight.hud.live;

import android.content.Context;
import android.content.SharedPreferences;

import java.io.File;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Locale;
import java.util.Map;

/**
 * Room sense (RoomsAct): which room of home you are in, from the Wi-Fi signals the phone hears there.
 *
 *   learning  "I'm in the kitchen": the scan's access points and their strengths (dBm) are a sample of that room,
 *             kept in files/rooms.tsv (only on the phone). A few samples a room, at different spots, teach it best.
 *   telling   k-nearest neighbours (k = 3): the distance between two scans is the root mean square of their strength
 *             differences over the access points either heard, one not heard counting as -100 dBm; the three nearest
 *             samples vote, the nearest breaking ties. A room is taken once two readings in a row agree with 2 of 3
 *             votes.
 *   accuracy  leave-one-out: each sample told by all the others; the share told right and each room's confusions.
 *   acting    a room can open an app when you unlock the phone there (once per visit), or start focus (50 min) as
 *             you come in. Only at home (its Wi-Fi or within its radius), while the screen is on, each minute
 *             (ShadeService). Pref rmOn; rooms' actions rmApp_<room>, rmFocus_<room>.
 */
final class Rooms {
    private Rooms() { }
    static final int K = 3;
    static final double MISSING = -100;

    static final class Sample { String room; long at; HashMap<String, Integer> ap = new HashMap<String, Integer>(); }

    static File file(Context c) { return new File(c.getFilesDir(), "rooms.tsv"); }

    static SharedPreferences sp(Context c) { return Prefs.of(c); }

    // ---------------------------------------------------------------- the maths
    static double distance(Map<String, Integer> a, Map<String, Integer> b) {
        HashSet<String> keys = new HashSet<String>(a.keySet()); keys.addAll(b.keySet());
        if (keys.isEmpty()) return Double.MAX_VALUE;
        double s = 0;
        for (String k : keys) {
            double x = a.containsKey(k) ? a.get(k) : MISSING, y = b.containsKey(k) ? b.get(k) : MISSING;
            s += (x - y) * (x - y);
        }
        return Math.sqrt(s / keys.size());
    }

    /** {room, votes for it} of a scan among samples (skip: one sample's index to leave out, -1 none) */
    static Object[] classify(ArrayList<Sample> S, Map<String, Integer> scan, int skip) {
        int n = S.size();
        final double[] d = new double[n];
        Integer[] idx = new Integer[n];
        for (int i = 0; i < n; i++) { idx[i] = i; d[i] = i == skip ? Double.MAX_VALUE : distance(S.get(i).ap, scan); }
        java.util.Arrays.sort(idx, new java.util.Comparator<Integer>() { public int compare(Integer a, Integer b) { return Double.compare(d[a], d[b]); } });
        HashMap<String, Integer> votes = new HashMap<String, Integer>();
        int k = 0;
        for (int i = 0; i < n && k < K; i++) { if (idx[i] == skip) continue; String r = S.get(idx[i]).room; Integer v = votes.get(r); votes.put(r, v == null ? 1 : v + 1); k++; }
        if (votes.isEmpty()) return null;
        String best = null; int bv = -1;
        String nearest = S.get(idx[0] == skip && n > 1 ? idx[1] : idx[0]).room;
        for (Map.Entry<String, Integer> e : votes.entrySet()) if (e.getValue() > bv || (e.getValue() == bv && e.getKey().equals(nearest))) { bv = e.getValue(); best = e.getKey(); }
        return new Object[]{best, bv};
    }

    /** leave-one-out: {right, total, confusion "true>told" -> n} */
    static Object[] crossCheck(ArrayList<Sample> S) {
        int right = 0, total = 0;
        HashMap<String, Integer> conf = new HashMap<String, Integer>();
        for (int i = 0; i < S.size(); i++) {
            Object[] r = classify(S, S.get(i).ap, i);
            if (r == null) continue;
            total++;
            if (r[0].equals(S.get(i).room)) right++;
            else { String k = S.get(i).room + ">" + r[0]; Integer v = conf.get(k); conf.put(k, v == null ? 1 : v + 1); }
        }
        return new Object[]{right, total, conf};
    }

    // ---------------------------------------------------------------- samples
    static ArrayList<Sample> samples(Context c) {
        ArrayList<Sample> out = new ArrayList<Sample>();
        File f = file(c);
        if (!f.exists()) return out;
        try {
            for (String ln : Disk.text(f).split("\n")) {
                String[] x = ln.split("\t");
                if (x.length < 3) continue;
                Sample s = new Sample(); s.room = x[0]; s.at = Long.parseLong(x[1]);
                for (int i = 2; i < x.length; i++) {
                    int e = x[i].lastIndexOf('=');
                    if (e > 0) try {
                        s.ap.put(x[i].substring(0, e), Integer.parseInt(x[i].substring(e + 1)));
                    } catch (NumberFormatException ignored) { }
                }
                if (!s.ap.isEmpty()) out.add(s);
            }
        } catch (Throwable ignored) { }
        return out;
    }

    static void save(Context c, ArrayList<Sample> S) {
        StringBuilder b = new StringBuilder();
        for (Sample s : S) {
            b.append(s.room.replace('\t', ' ')).append('\t').append(s.at);
            for (Map.Entry<String, Integer> e : s.ap.entrySet()) b.append('\t').append(e.getKey()).append('=').append(e.getValue());
            b.append('\n');
        }
        try { java.io.FileOutputStream o = new java.io.FileOutputStream(file(c)); o.write(b.toString().getBytes("UTF-8")); o.close(); } catch (Throwable e) { Incidents.fail(c, "Rooms write", e); }
    }

    static ArrayList<String> rooms(ArrayList<Sample> S) {
        ArrayList<String> out = new ArrayList<String>();
        for (Sample s : S) if (!out.contains(s.room)) out.add(s.room);
        return out;
    }

    /** the latest scan, fresh within 2 minutes: BSSID -> dBm; null when none (a new scan is asked for) */
    @SuppressWarnings("deprecation")
    static HashMap<String, Integer> scan(Context c, boolean ask) {
        try {
            android.net.wifi.WifiManager wm = (android.net.wifi.WifiManager) c.getApplicationContext().getSystemService(Context.WIFI_SERVICE);
            if (wm == null || !wm.isWifiEnabled()) return null;
            java.util.List<android.net.wifi.ScanResult> R = wm.getScanResults();
            long nowUs = android.os.SystemClock.elapsedRealtime() * 1000L;
            HashMap<String, Integer> out = new HashMap<String, Integer>();
            for (android.net.wifi.ScanResult r : R) if (nowUs - r.timestamp < 120_000_000L && r.level > -95) out.put(r.BSSID, r.level);
            if (out.size() < 3) { if (ask) wm.startScan(); return null; }
            return out;
        } catch (Throwable e) { return null; }
    }

    static void learn(Context c, String room, HashMap<String, Integer> scan) {
        ArrayList<Sample> S = samples(c);
        Sample s = new Sample(); s.room = room; s.at = System.currentTimeMillis(); s.ap.putAll(scan);
        S.add(s);
        save(c, S);
    }

    // ---------------------------------------------------------------- live
    static volatile String room, pendingRoom;
    static volatile boolean appDone;

    static boolean atHome(Context c) {
        android.location.Location f = Places.fix;
        if (f != null && "home".equals(Places.at(c, f))) return true;
        String ssid = Places.wifiOf(c, "home");
        if (ssid == null) return false;
        try {
            @SuppressWarnings("deprecation") String cur = ((android.net.wifi.WifiManager) c.getApplicationContext().getSystemService(Context.WIFI_SERVICE)).getConnectionInfo().getSSID();
            return cur != null && cur.replace("\"", "").equals(ssid);
        } catch (Throwable e) { return false; }
    }

    /** ShadeService, each minute with the screen on */
    static void tick(Context c) {
        if (!sp(c).getBoolean("rmOn", true)) return;
        ArrayList<Sample> S = samples(c);
        if (rooms(S).size() < 2 || !atHome(c)) { room = null; return; }
        HashMap<String, Integer> scan = scan(c, true);
        if (scan == null) return;
        Object[] r = classify(S, scan, -1);
        if (r == null || (Integer) r[1] < 2) return;
        String told = (String) r[0];
        if (told.equals(room)) { pendingRoom = null; return; }
        if (!told.equals(pendingRoom)) { pendingRoom = told; return; }   // two readings in a row
        pendingRoom = null;
        room = told; appDone = false;
        if (sp(c).getBoolean("rmFocus_" + told, false) && !FocusTimer.running(c)) FocusTimer.start(c, 50);
    }

    /** ShadeService, on unlock: the room's app, once per visit */
    static void unlocked(Context c) {
        String r = room;
        if (r == null || appDone) return;
        String pkg = sp(c).getString("rmApp_" + r, "");
        if (pkg.isEmpty()) return;
        appDone = true;
        try {
            android.content.Intent i = pkg.equals("kitchen") ? new android.content.Intent(c, KitchenAct.class) : c.getPackageManager().getLaunchIntentForPackage(pkg);
            if (i != null) c.startActivity(i.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK));
        } catch (Throwable ignored) { }
    }

    static String pretty(String room) { return room.isEmpty() ? room : room.substring(0, 1).toUpperCase(Locale.getDefault()) + room.substring(1); }
}
