package com.tokyonight.hud.live;

import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothClass;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothManager;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.os.Handler;
import android.os.Looper;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.Locale;

/**
 * Bluetooth devices that travel with the phone: their batteries, where and when each was last seen, and the carry
 * check. Run by the pull-down service (ShadeService.onServiceConnected calls start).
 *
 * Batteries: Android's BATTERY_LEVEL_CHANGED broadcast (and BluetoothDevice.getBatteryLevel for devices already
 * connected); one level per device (earbuds report their lower bud).
 * Last seen: on disconnect, the time and the phone's last fix (HudBus), kept on the phone only.
 * Carry check: home is the Wi-Fi TN-HUD learns from where the phone spends the night (or the one set in settings).
 * A minute after leaving it, TN-HUD looks for its usual companions: connected, or found in a 12 s Bluetooth LE scan.
 * Usual means marked "carry" in settings, or with you on at least 60 % of the last departures (from the fourth on).
 * Missing ones show on the lock screen for 30 min, or until they turn up. Earbuds asleep in a closed case may not be
 * found; a watch, a car and most tags are.
 *
 * Persisted in pref dvList, one device per line: addr|name|kind|battery|lastSeen|lat|lon|carry|leaves|with.
 */
final class Devices {
    static final int K_OTHER = 0, K_EARBUDS = 1, K_WATCH = 2, K_CAR = 3, K_TAG = 4, K_INPUT = 5, K_COMPUTER = 6, K_HEADPHONES = 7, K_PHONE = 8, K_SPEAKER = 9;
    static final String[] KIND = {"DEVICE", "EARBUDS", "WATCH", "CAR", "TAG", "INPUT", "COMPUTER", "HEADPHONES", "PHONE", "SPEAKER"};

    /** something you listen with on your head: earbuds or headphones */
    static boolean ears(D d) { return d.kind == K_EARBUDS || d.kind == K_HEADPHONES; }

    static final class D {
        String addr, name; int kind, battery = -1; long lastSeen; double lat = Double.NaN, lon = Double.NaN;
        boolean carry, connected; int leaves, with;
        /** a usual companion: marked, or with you on most departures */
        boolean usual() { return carry || (leaves >= 4 && with >= 0.6f * leaves); }
    }

    static final LinkedHashMap<String, D> all = new LinkedHashMap<String, D>();
    static volatile ArrayList<D> missing = new ArrayList<D>();
    static volatile long missingAt;
    static volatile long changedAt;                               // the lock screen redraws on change
    static Context app;
    static final Handler h = new Handler(Looper.getMainLooper());
    static String wifiNow;                                        // the SSID the phone is on, or null

    static SharedPreferences sp(Context c) { return Prefs.of(c); }
    static boolean on(Context c) { return sp(c).getBoolean("dvOn", true); }
    static boolean granted(Context c) { return c.checkSelfPermission("android.permission.BLUETOOTH_CONNECT") == 0; }

    // ---------------------------------------------------------------- state
    static synchronized void load(Context c) {
        all.clear();
        for (String ln : sp(c).getString("dvList", "").split("\n")) {
            String[] f = ln.split("\\|", -1);
            if (f.length < 10) continue;
            D d = new D();
            try {
                d.addr = f[0]; d.name = f[1]; d.kind = Integer.parseInt(f[2]); d.battery = Integer.parseInt(f[3]); d.lastSeen = Long.parseLong(f[4]);
                d.lat = f[5].isEmpty() ? Double.NaN : Double.parseDouble(f[5]); d.lon = f[6].isEmpty() ? Double.NaN : Double.parseDouble(f[6]);
                d.carry = "1".equals(f[7]); d.leaves = Integer.parseInt(f[8]); d.with = Integer.parseInt(f[9]);
            } catch (NumberFormatException e) { continue; }
            all.put(d.addr, d);
        }
    }

    static synchronized void save(Context c) {
        StringBuilder b = new StringBuilder();
        for (D d : all.values()) {
            if (b.length() > 0) b.append('\n');
            b.append(d.addr).append('|').append(d.name.replace('|', ' ').replace('\n', ' ')).append('|').append(d.kind).append('|').append(d.battery).append('|')
                    .append(d.lastSeen).append('|').append(Double.isNaN(d.lat) ? "" : String.valueOf(d.lat)).append('|').append(Double.isNaN(d.lon) ? "" : String.valueOf(d.lon))
                    .append('|').append(d.carry ? 1 : 0).append('|').append(d.leaves).append('|').append(d.with);
        }
        sp(c).edit().putString("dvList", b.toString()).apply();
        changedAt = System.currentTimeMillis();
        MetroLock.kickNow();
    }

    /** connected devices first, then the rest by when they were last seen */
    static synchronized ArrayList<D> list() {
        ArrayList<D> L = new ArrayList<D>(all.values());
        java.util.Collections.sort(L, new java.util.Comparator<D>() { public int compare(D a, D b) {
            if (a.connected != b.connected) return a.connected ? -1 : 1;
            return Long.compare(b.lastSeen, a.lastSeen);
        } });
        return L;
    }

    static synchronized ArrayList<D> connected() {
        ArrayList<D> L = new ArrayList<D>();
        for (D d : all.values()) if (d.connected) L.add(d);
        return L;
    }

    static int kindOf(BluetoothDevice bd) {
        try {
            BluetoothClass bc = bd.getBluetoothClass();
            int dc = bc == null ? 0 : bc.getDeviceClass(), mj = bc == null ? 0 : bc.getMajorDeviceClass();
            if (dc == BluetoothClass.Device.AUDIO_VIDEO_CAR_AUDIO) return K_CAR;
            if (dc == BluetoothClass.Device.AUDIO_VIDEO_HANDSFREE && bd.getName() != null && bd.getName().toLowerCase(Locale.ROOT).matches(".*(car|auto|sync|uconnect|mylink|media ?nav).*")) return K_CAR;
            String nm = bd.getName() == null ? "" : bd.getName().toLowerCase(Locale.ROOT);
            if (mj == BluetoothClass.Device.Major.PHONE) return K_PHONE;
            if (mj == BluetoothClass.Device.Major.AUDIO_VIDEO) {
                if (dc == BluetoothClass.Device.AUDIO_VIDEO_LOUDSPEAKER || dc == BluetoothClass.Device.AUDIO_VIDEO_HIFI_AUDIO || dc == BluetoothClass.Device.AUDIO_VIDEO_PORTABLE_AUDIO) return K_SPEAKER;
                if (nm.matches(".*(buds|pods|\\bear|wf-|tws|freebuds|beats).*")) return K_EARBUDS;
                if (dc == BluetoothClass.Device.AUDIO_VIDEO_HEADPHONES || nm.matches(".*(wh-|headphone|qc ?[0-9]|bose|momentum|xm[0-9]|max).*")) return K_HEADPHONES;
                return K_EARBUDS;
            }
            if (mj == BluetoothClass.Device.Major.WEARABLE) return K_WATCH;
            if (mj == BluetoothClass.Device.Major.PERIPHERAL) return K_INPUT;
            if (mj == BluetoothClass.Device.Major.COMPUTER) return K_COMPUTER;
            String n = bd.getName() == null ? "" : bd.getName().toLowerCase(Locale.ROOT);
            if (n.contains("watch")) return K_WATCH;
            if (n.contains("tag") || n.contains("tile") || n.contains("airtag")) return K_TAG;
            if (n.contains("buds") || n.contains("pods") || n.contains("ear")) return K_EARBUDS;
        } catch (Throwable ignored) { }
        return K_OTHER;
    }

    static synchronized D get(BluetoothDevice bd) {
        String a = bd.getAddress();
        D d = all.get(a);
        if (d == null) { d = new D(); d.addr = a; all.put(a, d); }
        try { String n = null; try { n = (String) bd.getClass().getMethod("getAlias").invoke(bd); } catch (Throwable ignored) { } if (n == null) n = bd.getName(); if (n != null) d.name = n; } catch (Throwable e) { try { if (bd.getName() != null) d.name = bd.getName(); } catch (Throwable ignored) { } }
        if (d.name == null) d.name = a;
        int k = kindOf(bd);
        if (k != K_OTHER || d.kind == K_OTHER) d.kind = k;
        return d;
    }

    static int batteryOf(BluetoothDevice bd) {
        try { Object v = bd.getClass().getMethod("getBatteryLevel").invoke(bd); return v instanceof Integer ? (Integer) v : -1; } catch (Throwable e) { return -1; }
    }

    static boolean isConnected(BluetoothDevice bd) {
        try { Object v = bd.getClass().getMethod("isConnected").invoke(bd); return v instanceof Boolean && (Boolean) v; } catch (Throwable e) { return false; }
    }

    /** everything bonded: who's connected now, with its battery */
    static void refresh(Context c) {
        if (!granted(c)) return;
        BluetoothAdapter ba = BluetoothAdapter.getDefaultAdapter();
        if (ba == null || !ba.isEnabled()) { synchronized (Devices.class) { for (D d : all.values()) d.connected = false; } return; }
        try {
            for (BluetoothDevice bd : ba.getBondedDevices()) {
                boolean con = isConnected(bd);
                D d;
                synchronized (Devices.class) { d = con || all.containsKey(bd.getAddress()) ? get(bd) : null; }
                if (d == null) continue;
                d.connected = con;
                if (con) { int b = batteryOf(bd); if (b >= 0) d.battery = b; d.lastSeen = System.currentTimeMillis(); }
            }
        } catch (Throwable ignored) { }
        save(c);
    }

    // ---------------------------------------------------------------- events
    static final BroadcastReceiver rx = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) {
            String a = i.getAction();
            if (a == null) return;
            if (ConnectivityManager.CONNECTIVITY_ACTION.equals(a)) { wifi(c); return; }
            BluetoothDevice bd = i.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE);
            if (bd == null || !granted(c)) return;
            D d;
            synchronized (Devices.class) { d = get(bd); }
            long now = System.currentTimeMillis();
            if (BluetoothDevice.ACTION_ACL_CONNECTED.equals(a)) {
                d.connected = true; d.lastSeen = now;
                int b = batteryOf(bd); if (b >= 0) d.battery = b;
                ArrayList<D> m = new ArrayList<D>(missing); if (m.remove(d)) missing = m;   // turned up
                Trigger.fire(c, "bt:" + (d.name == null ? "" : d.name));
                try { android.bluetooth.BluetoothClass bq = bd.getBluetoothClass(); if (bq != null && bq.getMajorDeviceClass() == android.bluetooth.BluetoothClass.Device.Major.AUDIO_VIDEO) HeadEq.connected(c, d.name); } catch (Throwable ignored) { }
                try {                                                  // headphones in the morning: the radio briefing
                    android.bluetooth.BluetoothClass bc = bd.getBluetoothClass();
                    if (bc != null && bc.getMajorDeviceClass() == android.bluetooth.BluetoothClass.Device.Major.AUDIO_VIDEO) Radio.connected(c);
                } catch (Throwable ignored) { }
            } else if (BluetoothDevice.ACTION_ACL_DISCONNECTED.equals(a)) {
                d.connected = false; d.lastSeen = now;
                Trigger.fire(c, "btoff:" + (d.name == null ? "" : d.name));
                HeadEq.disconnected(c);
                HudRenderer.Data hd = HudBus.data;                 // where it was last with the phone
                if (hd != null && !Double.isNaN(hd.obsLat)) { d.lat = hd.obsLat; d.lon = hd.obsLon; }
            } else if ("android.bluetooth.device.action.BATTERY_LEVEL_CHANGED".equals(a)) {
                int b = i.getIntExtra("android.bluetooth.device.extra.BATTERY_LEVEL", -1);
                if (b >= 0) { d.battery = b; d.connected = true; d.lastSeen = now; }
            }
            save(c);
        }
    };

    static void start(Context c) {
        app = c.getApplicationContext();
        load(app);
        IntentFilter f = new IntentFilter();
        f.addAction(BluetoothDevice.ACTION_ACL_CONNECTED);
        f.addAction(BluetoothDevice.ACTION_ACL_DISCONNECTED);
        f.addAction("android.bluetooth.device.action.BATTERY_LEVEL_CHANGED");
        f.addAction(ConnectivityManager.CONNECTIVITY_ACTION);
        try { c.registerReceiver(rx, f); } catch (Throwable ignored) { }
        new Thread(new Runnable() { public void run() { refresh(app); } }).start();
        watchWifi(app);
        wifi(app);
    }

    // ---------------------------------------------------------------- the Wi-Fi name without Shizuku (Android 12+)
    /** the SSID Android hands a callback asking for location info (FLAG_INCLUDE_LOCATION_INFO): the plain
     *  WifiManager answer is redacted behind a VPN or with some One UI builds, this one isn't (needs fine location) */
    static volatile String cbSsid;
    static ConnectivityManager.NetworkCallback wifiCb;

    static void watchWifi(final Context c) {
        if (android.os.Build.VERSION.SDK_INT < 31 || wifiCb != null) return;
        try {
            ConnectivityManager cm = (ConnectivityManager) c.getSystemService(Context.CONNECTIVITY_SERVICE);
            android.net.NetworkRequest rq = new android.net.NetworkRequest.Builder().addTransportType(android.net.NetworkCapabilities.TRANSPORT_WIFI).build();
            wifiCb = new ConnectivityManager.NetworkCallback(ConnectivityManager.NetworkCallback.FLAG_INCLUDE_LOCATION_INFO) {
                @Override public void onCapabilitiesChanged(android.net.Network n, android.net.NetworkCapabilities nc) {
                    String s = null;
                    try {
                        Object ti = android.os.Build.VERSION.SDK_INT >= 29 ? nc.getTransportInfo() : null;
                        if (ti instanceof android.net.wifi.WifiInfo) s = ((android.net.wifi.WifiInfo) ti).getSSID();
                    } catch (Throwable ignored) { }
                    if (s != null) s = s.replace("\"", "");
                    if (s == null || s.isEmpty() || s.equals("<unknown ssid>")) return;
                    if (!s.equals(cbSsid)) { cbSsid = s; h.post(new Runnable() { public void run() { wifi(c); } }); }
                }
                @Override public void onLost(android.net.Network n) { cbSsid = null; h.post(new Runnable() { public void run() { wifi(c); } }); }
            };
            cm.registerNetworkCallback(rq, wifiCb);
        } catch (Throwable t) { wifiCb = null; }
    }

    static void stop(Context c) { try { c.unregisterReceiver(rx); } catch (Throwable ignored) { } h.removeCallbacks(departure); }

    // ---------------------------------------------------------------- home and departures
    /** the Wi-Fi SSID the phone is on, or null */
    static String ssid(Context c) {
        if (cbSsid != null) return cbSsid;                        // the callback's (Android 12+), when it has one
        try {
            android.net.wifi.WifiManager wm = (android.net.wifi.WifiManager) c.getApplicationContext().getSystemService(Context.WIFI_SERVICE);
            android.net.wifi.WifiInfo wi = wm.getConnectionInfo();
            if (wi != null && wi.getSupplicantState() == android.net.wifi.SupplicantState.COMPLETED) {
                String s = wi.getSSID();
                if (s != null && !s.isEmpty() && !s.equals("<unknown ssid>") && !s.equals("\"\"")) return s.replace("\"", "");
            } else if (wi != null && wm.isWifiEnabled() && wi.getSupplicantState() != android.net.wifi.SupplicantState.COMPLETED && !Priv.ready()) return null;
        } catch (Throwable ignored) { }
        return shellSsid();                                       // Android hid the name (it can, behind a VPN): ask the shell
    }

    static volatile String shellSsid; static volatile long shellAt;
    static final java.util.regex.Pattern CONNECTED = java.util.regex.Pattern.compile("Wifi is connected to \"(.*?)\"");

    /** "cmd wifi status" through Shizuku, kept 30 s; null without Shizuku or off Wi-Fi */
    static String shellSsid() {
        if (!Priv.ready()) return null;
        long now = android.os.SystemClock.uptimeMillis();
        if (now - shellAt < 30000 && shellAt != 0) return shellSsid;
        shellAt = now;
        try {
            String o = Priv.run("cmd wifi status");
            java.util.regex.Matcher m = o == null ? null : CONNECTED.matcher(o);
            shellSsid = m != null && m.find() ? m.group(1) : null;
        } catch (Throwable t) { shellSsid = null; }
        return shellSsid;
    }

    /** home: the SSID set in settings, else the one most often joined at night (three nights or more) */
    static String home(Context c) {
        SharedPreferences p = sp(c);
        String set = p.getString("dvHome", "");
        if (!set.isEmpty()) return set;
        String best = null; int bn = 2;
        for (String ln : p.getString("dvNights", "").split("\n")) {
            int k = ln.lastIndexOf('|'); if (k <= 0) continue;
            try { int n = Integer.parseInt(ln.substring(k + 1)); if (n > bn) { bn = n; best = ln.substring(0, k); } } catch (NumberFormatException ignored) { }
        }
        return best;
    }

    /** one count per night per SSID the phone sits on between 23:00 and 05:00 */
    static void learnNight(Context c, String s) {
        java.util.Calendar k = java.util.Calendar.getInstance();
        int hr = k.get(java.util.Calendar.HOUR_OF_DAY);
        if (s == null || (hr >= 5 && hr < 23)) return;
        SharedPreferences p = sp(c);
        k.add(java.util.Calendar.HOUR_OF_DAY, -6);                // the night belongs to the evening it started
        String night = k.get(java.util.Calendar.YEAR) + "-" + k.get(java.util.Calendar.DAY_OF_YEAR);
        if (night.equals(p.getString("dvNightLast", "") + "")) return;
        LinkedHashMap<String, Integer> m = new LinkedHashMap<String, Integer>();
        for (String ln : p.getString("dvNights", "").split("\n")) {
            int i = ln.lastIndexOf('|'); if (i <= 0) continue;
            try { m.put(ln.substring(0, i), Integer.parseInt(ln.substring(i + 1))); } catch (NumberFormatException ignored) { }
        }
        m.put(s, (m.containsKey(s) ? m.get(s) : 0) + 1);
        StringBuilder b = new StringBuilder();
        for (java.util.Map.Entry<String, Integer> e : m.entrySet()) { if (b.length() > 0) b.append('\n'); b.append(e.getKey().replace('\n', ' ')).append('|').append(e.getValue()); }
        p.edit().putString("dvNights", b.toString()).putString("dvNightLast", night).apply();
    }

    static void wifi(Context c) {
        String s = ssid(c);
        String was = wifiNow;
        wifiNow = s;
        learnNight(c, s);
        if (s != null && s.equals(home(c))) Places.learnOnWifi(c, "home");   // home's coordinates, learnt while on its Wi-Fi
        Places.learnWorkWifi(c, s);
        if (s != null && s.equals(Places.wifiOf(c, "work"))) Places.learnOnWifi(c, "work");
        if (was != null ? !was.equals(s) : s != null) Places.loud(c);   // Wi-Fi changed: maybe just left work
        String home = home(c);
        if (home == null || !sp(c).getBoolean("dvCarry", true)) return;
        if (s != null && s.equals(home)) { h.removeCallbacks(departure); return; }   // back home (or never left)
        if (was != null && was.equals(home) && s == null) { h.removeCallbacks(departure); h.postDelayed(departure, 60000); }   // left: check in a minute
    }

    static final Runnable departure = new Runnable() { public void run() {
        final Context c = app;
        if (c == null || wifiNow != null && wifiNow.equals(home(c))) return;
        scan(c, new Runnable() { public void run() { check(c); } });
    } };

    static final java.util.HashSet<String> seen = new java.util.HashSet<String>();

    /** a 12 s Bluetooth LE scan for bonded devices nearby (needs BLUETOOTH_SCAN); done runs on the main thread */
    static void scan(Context c, final Runnable done) {
        seen.clear();
        refresh(c);
        final BluetoothManager bm = (BluetoothManager) c.getSystemService(Context.BLUETOOTH_SERVICE);
        final android.bluetooth.le.BluetoothLeScanner sc = bm == null || bm.getAdapter() == null ? null : bm.getAdapter().getBluetoothLeScanner();
        if (sc == null || c.checkSelfPermission("android.permission.BLUETOOTH_SCAN") != 0) { h.post(done); return; }
        final android.bluetooth.le.ScanCallback cb = new android.bluetooth.le.ScanCallback() {
            @Override public void onScanResult(int type, android.bluetooth.le.ScanResult r) { if (r.getDevice() != null) seen.add(r.getDevice().getAddress()); }
        };
        try { sc.startScan(cb); } catch (Throwable e) { h.post(done); return; }
        h.postDelayed(new Runnable() { public void run() { try { sc.stopScan(cb); } catch (Throwable ignored) { } done.run(); } }, 12000);
    }

    /** after a departure: who's with you, who's missing; and the learning */
    static void check(Context c) {
        ArrayList<D> miss = new ArrayList<D>();
        synchronized (Devices.class) {
            java.util.LinkedHashMap<String, ArrayList<D>> by = new java.util.LinkedHashMap<String, ArrayList<D>>();   // one name, one thing
            for (D d : all.values()) {
                if (d.kind == K_CAR || d.kind == K_COMPUTER || d.kind == K_SPEAKER) continue;   // these stay behind by design
                String k = d.name == null ? d.addr : d.name;
                if (!by.containsKey(k)) by.put(k, new ArrayList<D>());
                by.get(k).add(d);
            }
            for (ArrayList<D> g : by.values()) {
                boolean with = false, usual = false;
                for (D d : g) { if (d.connected || seen.contains(d.addr)) with = true; if (d.usual()) usual = true; }
                for (D d : g) { d.leaves++; if (with) { d.with++; d.lastSeen = System.currentTimeMillis(); } }
                if (usual && !with) miss.add(g.get(0));
            }
        }
        save(c);
        missing = miss; missingAt = System.currentTimeMillis();
        if (!miss.isEmpty()) {
            MetroFx.pattern(c, MetroFx.BREACH);
            StringBuilder b = new StringBuilder();
            for (D d : miss) { if (b.length() > 0) b.append(", "); b.append(d.name); }
            Metro.toast(c, "Not with you: " + b);
        }
    }

    /** the missing list while it's fresh (30 min) */
    static ArrayList<D> missingNow() {
        if (System.currentTimeMillis() - missingAt > 30 * 60000L) return new ArrayList<D>();
        return missing;
    }

    // ---------------------------------------------------------------- text
    static String ago(long t) {
        if (t <= 0) return "never";
        long m = (System.currentTimeMillis() - t) / 60000;
        return m < 1 ? "now" : m < 60 ? m + " min ago" : m < 1440 ? (m / 60) + " h ago" : (m / 1440) + " d ago";
    }

    /** "1.2 km away" from where the phone is now, or "" */
    static String away(D d) {
        HudRenderer.Data hd = HudBus.data;
        if (Double.isNaN(d.lat) || hd == null || Double.isNaN(hd.obsLat)) return "";
        double dl = Math.toRadians(hd.obsLat - d.lat), dn = Math.toRadians(hd.obsLon - d.lon);
        double a = Math.sin(dl / 2) * Math.sin(dl / 2) + Math.cos(Math.toRadians(d.lat)) * Math.cos(Math.toRadians(hd.obsLat)) * Math.sin(dn / 2) * Math.sin(dn / 2);
        double m = 6371000 * 2 * Math.atan2(Math.sqrt(a), Math.sqrt(1 - a));
        return m < 60 ? "here" : m < 1000 ? Math.round(m / 10) * 10 + " m away" : String.format(Locale.US, "%.1f km away", m / 1000);
    }

    static String shortName(String n) {
        String s = n == null ? "" : n.replaceAll("(?i)^(galaxy|samsung|my)\\s+", "").trim();
        return s.length() > 12 ? s.substring(0, 12) : s;
    }
}
