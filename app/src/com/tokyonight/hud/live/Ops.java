package com.tokyonight.hud.live;

import android.content.Context;

import java.util.ArrayList;
import java.util.Locale;

/**
 * The command centre's readouts: the security posture, the conversations waiting, the data used today and the sun.
 * All from data TN-HUD already has; nothing here asks the network.
 *
 *   security   open issues, worst first: an app using the camera, microphone or location in the background today; on a
 *              Wi-Fi that is not home or work without a VPN; private DNS off; no screen lock; USB or wireless
 *              debugging on; a security patch older than 90 days. With none: SECURE, and what is in force.
 *   waiting    conversations in the notifications, oldest first, with how long each has waited
 *   data today bytes over Wi-Fi and mobile since midnight (NetworkStatsManager, needs usage access), read on a worker
 *              at most every 5 minutes
 *   sun        today's sunrise and sunset where you are (the Sun's altitude crossing -0.833°), once a day
 *   age        how long ago something came in; "LIVE" under 2 minutes
 */
final class Ops {
    private Ops() { }

    // ---------------------------------------------------------------- security
    static final class Sec { final ArrayList<String> issues = new ArrayList<String>(), fine = new ArrayList<String>(); }
    static Sec sec; static long secAt;

    static Sec security(Context c, HudRenderer.Data d) {
        long now = System.currentTimeMillis();
        if (sec != null && now - secAt < 30000L) return sec;
        Sec s = new Sec();
        try {
            int sn = Privacy.snooping(c).size();
            if (sn > 0) s.issues.add(sn + (sn == 1 ? " APP" : " APPS") + " SENSING IN BACKGROUND");
        } catch (Throwable ignored) { }
        String at = null;
        try { at = Places.fix == null ? null : Places.at(c, Places.fix); } catch (Throwable ignored) { }
        if (d != null && "WIFI".equals(d.net) && !d.vpn && at == null && !Trust.wifi(c, Devices.wifiNow)) s.issues.add("OPEN WI-FI WITHOUT VPN");
        else if (d != null && d.vpn) s.fine.add("VPN ON");
        try {
            String mode = android.provider.Settings.Global.getString(c.getContentResolver(), "private_dns_mode");
            String host = android.provider.Settings.Global.getString(c.getContentResolver(), "private_dns_specifier");
            if ("hostname".equals(mode) && host != null) s.fine.add("DNS " + host.replaceFirst("^dns\\.", "").replaceFirst("\\..*$", "").toUpperCase(Locale.ROOT));
            else s.issues.add("PRIVATE DNS OFF");
        } catch (Throwable ignored) { }
        try {
            android.app.KeyguardManager km = (android.app.KeyguardManager) c.getSystemService(Context.KEYGUARD_SERVICE);
            if (km != null && !km.isDeviceSecure()) s.issues.add("NO SCREEN LOCK");
        } catch (Throwable ignored) { }
        try {
            boolean usb = android.provider.Settings.Global.getInt(c.getContentResolver(), "adb_enabled", 0) == 1;
            boolean wifi = android.provider.Settings.Global.getInt(c.getContentResolver(), "adb_wifi_enabled", 0) == 1;
            if (wifi) s.issues.add("WIRELESS DEBUGGING ON"); else if (usb) s.issues.add("USB DEBUGGING ON");
        } catch (Throwable ignored) { }
        try {
            String p = android.os.Build.VERSION.SECURITY_PATCH;     // "2026-11-01"
            java.util.Date pd = new java.text.SimpleDateFormat("yyyy-MM-dd", Locale.ROOT).parse(p);
            long days = (now - pd.getTime()) / 86400000L;
            if (days > 90) s.issues.add("PATCH " + days + " DAYS OLD"); else s.fine.add("PATCH " + p.substring(0, 7));
        } catch (Throwable ignored) { }
        Guard.into(c, s);                                         // Wi-Fi trust, USB, apps' access and new permissions, Termux's alerts
        java.util.HashSet<String> ack = acks(c, now);              // what you marked as known from the OPS row: out of the count for 30 days
        for (int i = s.issues.size() - 1; i >= 0; i--) if (ack.contains(s.issues.get(i))) { s.fine.add("KNOWN: " + s.issues.get(i)); s.issues.remove(i); }
        sec = s; secAt = now;
        return s;
    }

    /** OPS's state for adb (ShadeService.dump): the open issues, what is fine, the acks, Guard's raw events and access
     *  list, and the apps sensing in the background */
    static void dump(Context c, java.io.PrintWriter pw) {
        long now = System.currentTimeMillis();
        java.text.SimpleDateFormat f = new java.text.SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.ROOT);
        sec = null;
        Sec s = security(c, HudBus.data);
        pw.println("OPS " + f.format(new java.util.Date(now)) + "  " + s.issues.size() + " open");
        for (String x : s.issues) pw.println("  issue  " + x);
        for (String x : s.fine) pw.println("  fine   " + x);
        pw.println("acks (secAck, " + ACK_DAYS + " days each):");
        for (String ln : Prefs.of(c).getString("secAck", "").split("\n")) dumpLine(pw, f, ln);
        pw.println("guard events (gdEvents, flagged 3 days, kept 7):");
        for (String ln : Prefs.of(c).getString("gdEvents", "").split("\n")) dumpLine(pw, f, ln);
        pw.println("access (gdAccess pkg|kind|label; store-installed: not flagged):");
        java.util.HashSet<String> store = Guard.set(Prefs.of(c).getString("gdStore", ""));
        for (String ln : Prefs.of(c).getString("gdAccess", "").split("\n")) if (!ln.isEmpty()) pw.println("  " + ln + (store.contains(ln.split("\\|")[0]) ? "  [store]" : ""));
        pw.println("known (gdKnown): " + Prefs.of(c).getString("gdKnown", "").replace('\n', ' '));
        long scan = Prefs.of(c).getLong("gdScanAt", 0), tx = Prefs.of(c).getLong("gdTxAt", 0);
        pw.println("last app scan " + (scan == 0 ? "never" : f.format(new java.util.Date(scan))) + ", last Termux checks " + (tx == 0 ? "never" : f.format(new java.util.Date(tx))));
        pw.println("sensing in the background:");
        try {
            for (Privacy.Access a : Privacy.snooping(c)) pw.println("  " + a.pkg + " " + a.op + " " + a.state + " " + f.format(new java.util.Date(a.at)));
        } catch (Throwable t) {
            pw.println("  (unreadable: " + t + ")");
        }
    }

    private static void dumpLine(java.io.PrintWriter pw, java.text.SimpleDateFormat f, String ln) {
        int b = ln.indexOf('|');
        if (b <= 0) return;
        try { pw.println("  " + f.format(new java.util.Date(Long.parseLong(ln.substring(0, b)))) + "  " + ln.substring(b + 1)); } catch (NumberFormatException e) { pw.println("  " + ln); }
    }

    static final long ACK_DAYS = 30;

    /** issues marked as known (pref secAck: "time|text" lines), for ACK_DAYS; one past that shows again, and an issue that was known shows in the fine list as KNOWN meanwhile */
    static java.util.HashSet<String> acks(Context c, long now) {
        java.util.HashSet<String> h = new java.util.HashSet<String>();
        for (String ln : Prefs.of(c).getString("secAck", "").split("\n")) {
            int b = ln.indexOf('|');
            try { if (b > 0 && now - Long.parseLong(ln.substring(0, b)) < ACK_DAYS * 86400000L) h.add(ln.substring(b + 1)); } catch (NumberFormatException ignored) { }
        }
        return h;
    }

    static synchronized void ack(Context c, String issue) {
        long now = System.currentTimeMillis();
        StringBuilder b = new StringBuilder();
        for (String ln : Prefs.of(c).getString("secAck", "").split("\n")) {
            int i = ln.indexOf('|');
            try {
                if (i > 0 && now - Long.parseLong(ln.substring(0, i)) < ACK_DAYS * 86400000L && !ln.substring(i + 1).equals(issue)) b.append(ln).append('\n');
            } catch (NumberFormatException ignored) { }
        }
        b.append(now).append('|').append(issue).append('\n');
        Prefs.of(c).edit().putString("secAck", b.toString()).apply();
        sec = null;
    }

    /** where the sound goes now, as the SYS "out" line says it: a Bluetooth headset or speaker by name, wired, USB, or the phone */
    static String output(Context c) {
        try {
            android.media.AudioManager am = (android.media.AudioManager) c.getSystemService(Context.AUDIO_SERVICE);
            String best = "phone speaker"; int rank = 0;
            for (android.media.AudioDeviceInfo d : am.getDevices(android.media.AudioManager.GET_DEVICES_OUTPUTS)) {
                int t = d.getType(), r; String n;
                if (t == android.media.AudioDeviceInfo.TYPE_BLUETOOTH_A2DP || t == android.media.AudioDeviceInfo.TYPE_BLE_HEADSET || t == android.media.AudioDeviceInfo.TYPE_BLE_SPEAKER) {
                    r = 4;
                    n = String.valueOf(d.getProductName()).toLowerCase(Locale.ROOT);
                }
                else if (t == android.media.AudioDeviceInfo.TYPE_WIRED_HEADPHONES || t == android.media.AudioDeviceInfo.TYPE_WIRED_HEADSET) { r = 3; n = "wired headphones"; }
                else if (t == android.media.AudioDeviceInfo.TYPE_USB_HEADSET || t == android.media.AudioDeviceInfo.TYPE_USB_DEVICE || t == android.media.AudioDeviceInfo.TYPE_USB_ACCESSORY) {
                    r = 3;
                    n = "usb audio";
                }
                else if (t == android.media.AudioDeviceInfo.TYPE_HDMI || t == android.media.AudioDeviceInfo.TYPE_HDMI_ARC) { r = 2; n = "hdmi"; }
                else if (t == android.media.AudioDeviceInfo.TYPE_BUILTIN_EARPIECE) continue;
                else continue;
                if (r > rank) { rank = r; best = n; }
            }
            return best;
        } catch (Throwable t) { return "?"; }
    }

    static String mediaVol(Context c) {
        try {
            android.media.AudioManager am = (android.media.AudioManager) c.getSystemService(Context.AUDIO_SERVICE);
            int mx = am.getStreamMaxVolume(android.media.AudioManager.STREAM_MUSIC);
            return "media " + Math.round(100f * am.getStreamVolume(android.media.AudioManager.STREAM_MUSIC) / Math.max(1, mx)) + "% \u00b7 tap: output";
        } catch (Throwable t) { return ""; }
    }

    /** takes an ack back (the undo of marking it known): the issue is open again */
    static synchronized void unack(Context c, String issue) {
        StringBuilder b = new StringBuilder();
        for (String ln : Prefs.of(c).getString("secAck", "").split("\n")) {
            int i = ln.indexOf('|');
            if (i > 0 && !ln.substring(i + 1).equals(issue)) b.append(ln).append('\n');
        }
        Prefs.of(c).edit().putString("secAck", b.toString()).apply();
        sec = null;
    }

    /** a swipe on an issue: marked known, and the dock says so for a few seconds with an undo */
    static void ackWithUndo(final MetroStart ms, final Context c, final String issue) {
        ack(c, issue);
        if (ms != null) Undo.offer(ms, "known for " + ACK_DAYS + " days: " + issue.toLowerCase(Locale.ROOT), new Runnable() {
            public void run() { unack(c, issue); if (ms.homeView != null) ms.homeView.refresh(true); }
        });
    }

    /** a tap on an issue: with Shizuku, an issue it can repair offers the repair (with an undo); else, or on a second choice, it opens where it is
     *  fixed. OPS is read again after either (it would show the old count for its cache's minutes) */
    static void fix(final MetroStart ms, final Context c, final String issue) {
        sec = null;
        if (ms == null) return;
        if (!Priv.ready()) { ms.startIntent(fixFor(c, issue)); return; }
        Bg.thread(new Runnable() { public void run() {
            final Plan p = plan(c, issue);
            ms.l.runOnUiThread(new Runnable() { public void run() {
                if (p == null) { ms.startIntent(fixFor(c, issue)); return; }
                ms.l.glass().list(issue.toLowerCase(Locale.ROOT), "FIX IT", new String[]{p.what, "open the settings instead"}, -1, new Glass.Pick() { public void on(int w) {
                    if (w == 1) { ms.startIntent(fixFor(c, issue)); return; }
                    Bg.thread(new Runnable() { public void run() {
                        for (String cmd : p.run) Priv.run(cmd + " 2>&1");
                        if (!p.lim.isEmpty()) limit(c, p.lim, true);
                        sec = null; secAt = 0;
                        ms.l.runOnUiThread(new Runnable() { public void run() {
                            Undo.offer(ms, "fixed: " + p.what, new Runnable() { public void run() {
                                Bg.thread(new Runnable() {
                                    public void run() {
                                        for (String cmd : p.undo) Priv.run(cmd + " 2>&1");
                                        if (!p.lim.isEmpty()) limit(c, p.lim, false);
                                        sec = null;
                                        secAt = 0;
                                    }
                                }).start();
                                if (ms.homeView != null) ms.homeView.refresh(true);
                            } });
                            if (ms.homeView != null) ms.homeView.refresh(true);
                        } });
                    } }).start();
                } }).show();
            } });
        } }).start();
    }

    /** what a repair does, the shell commands for it and the ones that take it back */
    static final class Plan {
        String what;
        final java.util.ArrayList<String> run = new java.util.ArrayList<String>(), undo = new java.util.ArrayList<String>(), lim = new java.util.ArrayList<String>();
    }

    /** app and op pairs limited to the foreground (pref opsLim, "pkg|op|time" lines): their earlier background accesses no longer count as sensing */
    static long limitedAt(Context c, String pkg, String op) {
        for (String ln : Prefs.of(c).getString("opsLim", "").split("\n")) {
            String[] f = ln.split("\\|");
            if (f.length == 3 && f[0].equals(pkg) && f[1].equals(op)) try { return Long.parseLong(f[2]); } catch (NumberFormatException ignored) { }
        }
        return 0;
    }

    static synchronized void limit(Context c, java.util.List<String> pairs, boolean on) {
        StringBuilder b = new StringBuilder();
        for (String ln : Prefs.of(c).getString("opsLim", "").split("\n")) {
            String[] f = ln.split("\\|");
            if (f.length == 3 && !pairs.contains(f[0] + "|" + f[1])) b.append(ln).append('\n');
        }
        if (on) for (String pr : pairs) b.append(pr).append('|').append(System.currentTimeMillis()).append('\n');
        Prefs.of(c).edit().putString("opsLim", b.toString()).apply();
    }

    static String q(String s) { return "'" + s.replace("'", "") + "'"; }

    /** the repair for an issue, or null when there is none (blocking: reads settings through the shell) */
    static Plan plan(Context c, String issue) {
        String u = issue.toUpperCase(Locale.ROOT);
        Plan p = new Plan();
        if (u.contains("SENSING IN BACKGROUND")) {                 // camera, microphone, location only while the app is on screen
            java.util.HashSet<String> apps = new java.util.HashSet<String>();
            for (Privacy.Access a : Privacy.snooping(c)) {
                if (!a.op.matches("[A-Z_]+") || !a.pkg.matches("[A-Za-z0-9._]+")) continue;
                p.run.add("appops set --user 0 " + a.pkg + " " + a.op + " foreground");
                p.undo.add("appops set --user 0 " + a.pkg + " " + a.op + " default");
                p.lim.add(a.pkg + "|" + a.op);
                apps.add(a.pkg);
            }
            if (p.run.isEmpty()) return null;
            p.what = "limit " + apps.size() + (apps.size() == 1 ? " app" : " apps") + " to using camera, microphone and location only while on screen";
            return p;
        }
        for (String ln : Prefs.of(c).getString("gdAccess", "").split("\n")) {     // pkg|kind|label
            String[] f = ln.split("\\|", 3);
            if (f.length < 3 || !f[0].matches("[A-Za-z0-9._]+") || !u.equals(f[2].toUpperCase(Locale.ROOT) + " " + Guard.what(f[1]))) continue;
            if (f[1].equals("listener")) {
                String cur = Priv.run("settings get secure enabled_notification_listeners");
                if (cur == null) return null;
                for (String comp : cur.trim().split(":")) if (comp.startsWith(f[0] + "/")) {
                    p.run.add("cmd notification disallow_listener " + q(comp));
                    p.undo.add("cmd notification allow_listener " + q(comp));
                }
                if (p.run.isEmpty()) return null;
                p.what = "take notification access from " + f[2];
                return p;
            }
            if (f[1].equals("access")) {
                String cur = Priv.run("settings get secure enabled_accessibility_services");
                if (cur == null) return null;
                cur = cur.trim();
                StringBuilder keep = new StringBuilder(); boolean had = false;
                for (String comp : cur.split(":")) {
                    if (comp.isEmpty() || comp.equals("null")) continue;
                    if (comp.startsWith(f[0] + "/")) had = true;
                    else keep.append(keep.length() > 0 ? ":" : "").append(comp);
                }
                if (!had) return null;
                p.run.add(keep.length() == 0 ? "settings delete secure enabled_accessibility_services" : "settings put secure enabled_accessibility_services " + q(keep.toString()));
                p.undo.add("settings put secure enabled_accessibility_services " + q(cur));
                p.what = "turn off " + f[2] + "'s screen access";
                return p;
            }
        }
        return null;
    }

    /** where an issue is fixed: the settings screen for it, or the access audit */
    static android.content.Intent fixFor(Context c, String issue) {
        String u = issue.toUpperCase(Locale.ROOT);
        if (u.contains("TERMUX")) { android.content.Intent t = c.getPackageManager().getLaunchIntentForPackage("com.termux"); if (t != null) return t; }   // its files: look in Termux
        if (u.contains("DEBUGGING")) return new android.content.Intent(android.provider.Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS);
        if (u.contains("PRIVATE DNS") || u.contains("WI-FI") || u.contains("VPN")) return new android.content.Intent(android.provider.Settings.ACTION_WIRELESS_SETTINGS);
        if (u.contains("SCREEN LOCK")) return new android.content.Intent(android.app.admin.DevicePolicyManager.ACTION_SET_NEW_PASSWORD);
        if (u.startsWith("PATCH")) return new android.content.Intent("android.settings.SYSTEM_UPDATE_SETTINGS");
        if (u.contains("SENSING")) return new android.content.Intent("android.settings.PRIVACY_SETTINGS");
        if (u.contains("NOTIFICATION")) return new android.content.Intent("android.settings.ACTION_NOTIFICATION_LISTENER_SETTINGS");
        if (u.contains("SCREEN")) return new android.content.Intent(android.provider.Settings.ACTION_ACCESSIBILITY_SETTINGS);
        if (u.contains("ADMIN")) return new android.content.Intent(android.provider.Settings.ACTION_SECURITY_SETTINGS);
        if (u.contains("GAINED")) return new android.content.Intent(android.provider.Settings.ACTION_APPLICATION_SETTINGS);
        return new android.content.Intent(android.provider.Settings.ACTION_SECURITY_SETTINGS);
    }

    // ---------------------------------------------------------------- conversations waiting
    /** {name, how long it has waited ("2H", "25M")}, oldest first */
    private static ArrayList<String[]> waitC; private static long waitAt, waitLink = -1;   // kept while the notifications are the same, 30 s at most: asked on every frame of a State-coloured grid

    static synchronized ArrayList<String[]> waiting() {
        long t = System.currentTimeMillis();
        if (waitC != null && waitLink == Link.at && t - waitAt < 30000L) return waitC;
        ArrayList<String[]> w = waiting0();
        waitC = w; waitAt = t; waitLink = Link.at;
        return w;
    }

    private static ArrayList<String[]> waiting0() {
        ArrayList<long[]> idx = new ArrayList<long[]>();
        for (int i = 0; i < Link.nConv.length; i++) if (Link.nConv[i] && i < Link.nWhen.length && Link.nWhen[i] > 0) idx.add(new long[]{Link.nWhen[i], i});
        java.util.Collections.sort(idx, new java.util.Comparator<long[]>() { public int compare(long[] a, long[] b) { return Long.compare(a[0], b[0]); } });
        ArrayList<String[]> out = new ArrayList<String[]>();
        long now = System.currentTimeMillis();
        for (long[] e : idx) {
            int i = (int) e[1];
            String who = i < Link.nTitle.length && Link.nTitle[i] != null ? Link.nTitle[i].replaceAll("\\s*\\(\\d+.*\\)\\s*$", "").trim() : "";
            if (who.isEmpty()) continue;
            out.add(new String[]{who.split(" ")[0].toUpperCase(Locale.getDefault()), age(e[0], now)});
        }
        return out;
    }

    // ---------------------------------------------------------------- data used today
    static volatile long[] netToday; static volatile long netAt; static volatile boolean netBusy;

    /** {Wi-Fi bytes, mobile bytes} since midnight, or null (no usage access yet, or still reading) */
    static long[] netToday(final Context c) {
        long now = System.currentTimeMillis();
        if (!netBusy && now - netAt > 5 * 60000L && android.os.Build.VERSION.SDK_INT >= 23) {
            netBusy = true; netAt = now;
            final Context ac = c.getApplicationContext();
            Bg.thread(new Runnable() { public void run() {
                try {
                    android.app.usage.NetworkStatsManager nm = (android.app.usage.NetworkStatsManager) ac.getSystemService(Context.NETWORK_STATS_SERVICE);
                    java.util.Calendar k = java.util.Calendar.getInstance();
                    Days.midnight(k);
                    long from = k.getTimeInMillis(), to = System.currentTimeMillis();
                    long w = 0, m = 0;
                    try {
                        android.app.usage.NetworkStats.Bucket b = nm.querySummaryForDevice(android.net.ConnectivityManager.TYPE_WIFI, null, from, to);
                        w = b.getRxBytes() + b.getTxBytes();
                    } catch (Throwable ignored) { }
                    try {
                        android.app.usage.NetworkStats.Bucket b = nm.querySummaryForDevice(android.net.ConnectivityManager.TYPE_MOBILE, null, from, to);
                        m = b.getRxBytes() + b.getTxBytes();
                    } catch (Throwable ignored) { }
                    netToday = new long[]{w, m};
                } catch (Throwable ignored) { } finally { netBusy = false; }
            } }, "tnhud-netuse").start();
        }
        return netToday;
    }

    static String bytes(long b) {
        return b >= 1L << 30 ? String.format(Locale.US, "%.1f GB", b / 1073741824.0) : b >= 1L << 20 ? String.format(Locale.US, "%.0f MB", b / 1048576.0) : String.format(Locale.US, "%.0f KB", b / 1024.0);
    }

    // ---------------------------------------------------------------- the Sun today
    static long[] sun; static long sunDay; static double sunLat;

    /** {sunrise, sunset} today where you are (0 when it doesn't rise or set) */
    static long[] sun(HudRenderer.Data d) {
        if (d == null || Double.isNaN(d.obsLat)) return null;
        java.util.Calendar k = java.util.Calendar.getInstance();
        Days.midnight(k);
        long day = k.getTimeInMillis();
        if (sun != null && sunDay == day && Math.abs(sunLat - d.obsLat) < 0.5) return sun;
        long rise = 0, set = 0;
        double prev = Double.NaN;
        for (long t = day; t <= day + 86400000L; t += 300000L) {
            double alt = Astro.pos(Astro.SUN, t, d.obsLat, d.obsLon)[0];
            if (!Double.isNaN(prev)) {
                if (prev < -0.833 && alt >= -0.833 && rise == 0) rise = t;
                if (prev >= -0.833 && alt < -0.833 && set == 0) set = t;
            }
            prev = alt;
        }
        sun = new long[]{rise, set}; sunDay = day; sunLat = d.obsLat;
        return sun;
    }

    // ---------------------------------------------------------------- how old
    /** "LIVE" under 2 minutes, else how long ago */
    static String age(long at, long now) {
        long s = Math.max(0, now - at) / 1000;
        return s < 120 ? "LIVE" : s < 3600 ? (s / 60) + "M" : s < 86400 ? (s / 3600) + "H" : (s / 86400) + "D";
    }

    /** every duration on the tiles in one form: "41m", "2h05", "3d04h" (in caps: "41M", "2H05"; Ops.DUR) */
    static String dur(long ms) { return min(Math.max(0, ms) / 60000); }

    static String min(long m) {
        if (m >= 1440) return (m / 1440) + "d" + ((m / 60) % 24 < 10 ? "0" : "") + (m / 60) % 24 + "h";
        return m >= 60 ? (m / 60) + "h" + (m % 60 < 10 ? "0" : "") + (m % 60) : m + "m";
    }

    static String MIN(long m) { return min(m).toUpperCase(Locale.ROOT); }
}
