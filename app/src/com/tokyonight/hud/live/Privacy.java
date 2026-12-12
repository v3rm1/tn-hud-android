package com.tokyonight.hud.live;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * A privacy audit from Android's own records, read through Shizuku:
 *
 *   access timeline   for each app, when it last used location, camera, microphone, contacts, calendar, call log or
 *                     SMS, and how: while open ("top"), in the foreground, from a foreground service, or in the
 *                     background (dumpsys appops keeps the last access per state)
 *   snooping          a camera, microphone or location access in the background in the last 24 h by an app that isn't a
 *                     navigation, fitness or ride app: a card
 *   unused            runtime permissions an app holds but hasn't used in 60 days (or ever, by Android's record): one
 *                     tap revokes them (pm revoke)
 *   night traffic     apps that sent and received the most data between 00:00 and 06:00 over the last week, from
 *                     Android's network stats (usage access, no Shizuku needed)
 */
final class Privacy {
    static final String[] OPS = {"FINE_LOCATION", "COARSE_LOCATION", "CAMERA", "RECORD_AUDIO", "READ_CONTACTS", "READ_CALENDAR", "READ_CALL_LOG", "READ_SMS", "BODY_SENSORS", "ACTIVITY_RECOGNITION"};
    static final String[] OP_NAME = {"location", "location", "camera", "microphone", "contacts", "calendar", "call log", "SMS", "body sensors", "activity"};
    static final String[] SENSITIVE = {"CAMERA", "RECORD_AUDIO", "FINE_LOCATION"};
    static final String[] OK_BG = {"com.google.android.apps.maps", "com.waze", "net.osmand", "app.organicmaps", "com.strava", "com.sec.android.app.shealth", "com.ubercab", "com.bolt",
            "com.tokyonight.", "com.samsung.android.", "com.google.android.gms", "com.android.", "com.sec.android.", "android"};

    static final class Access { String pkg, op, state; long at; }
    static volatile ArrayList<Access> last = new ArrayList<Access>(); static volatile long readAt;

    static final Pattern PKG = Pattern.compile("^    Package (\\S+):$"), OP = Pattern.compile("^      ([A-Z_]+) \\("), ACC = Pattern.compile("Access: \\[([a-z]+)-s\\] (\\d{4}-\\d\\d-\\d\\d \\d\\d:\\d\\d:\\d\\d)");

    /** the last accesses of the sensitive ops, per app and state; refreshed every 15 min on a worker thread */
    static ArrayList<Access> accesses(final Context c) {
        if (System.currentTimeMillis() - readAt > 15 * 60000L && Priv.ready()) {
            readAt = System.currentTimeMillis();
            new Thread(new Runnable() { public void run() {
                String o = Priv.run("dumpsys appops | grep -E '^    Package |^      [A-Z_]+ \\(|Access: \\['");
                if (o == null) return;
                ArrayList<Access> L = parse(o);
                java.util.Collections.sort(L, new java.util.Comparator<Access>() { public int compare(Access a, Access b) { return Long.compare(b.at, a.at); } });
                last = L;
            } }).start();
        }
        return last;
    }

    /** the sensitive ops' accesses in dumpsys appops output (its Package, op and Access lines), newest first */
    static ArrayList<Access> parse(String o) {
        ArrayList<Access> L = new ArrayList<Access>();
                java.text.SimpleDateFormat f = new java.text.SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US);
                java.util.Set<String> want = new java.util.HashSet<String>(java.util.Arrays.asList(OPS));
                String pkg = null, op = null;
                for (String l : o.split("\n")) {
                    Matcher m = PKG.matcher(l);
                    if (m.find()) { pkg = m.group(1); op = null; continue; }
                    m = OP.matcher(l);
                    if (m.find()) { op = want.contains(m.group(1)) ? m.group(1) : null; continue; }
                    if (pkg == null || op == null) continue;
                    m = ACC.matcher(l);
                    if (!m.find()) continue;
                    try {
                        Access a = new Access(); a.pkg = pkg; a.op = op; a.state = m.group(1); a.at = f.parse(m.group(2)).getTime();
                        L.add(a);
                    } catch (Throwable ignored) { }
                }
        java.util.Collections.sort(L, new java.util.Comparator<Access>() { public int compare(Access a, Access b) { return Long.compare(b.at, a.at); } });
        return L;
    }

    static String opName(String op) { for (int i = 0; i < OPS.length; i++) if (OPS[i].equals(op)) return OP_NAME[i]; return op.toLowerCase(Locale.ROOT); }

    /** "in use", "foreground", "foreground service", "background" */
    static String stateName(String s) { return "top".equals(s) ? "while open" : "fg".equals(s) ? "in the foreground" : "fgsvc".equals(s) ? "from a service" : "in the background"; }

    /** in the background and out of sight: not on screen, and not a foreground service (that shows its own notification,
     *  and the mic or camera dot: a call or a voice note in WhatsApp is no secret) */
    static boolean background(String s) { return !"top".equals(s) && !"fg".equals(s) && !"fgsvc".equals(s); }

    static boolean okBg(String pkg) { for (String p : OK_BG) if (pkg.equals(p) || pkg.startsWith(p)) return true; return false; }

    /** background camera, microphone or location use in the last 24 h by an app you might not expect; newest first */
    static ArrayList<Access> snooping(Context c) {
        ArrayList<Access> out = new ArrayList<Access>();
        long now = System.currentTimeMillis();
        java.util.Set<String> seen = new java.util.HashSet<String>();
        for (Access a : accesses(c)) {
            if (now - a.at > 86400000L || !background(a.state) || okBg(a.pkg) || a.at <= Ops.limitedAt(c, a.pkg, a.op)) continue;   // limited to the foreground since (Ops.fix)
            boolean sens = false; for (String s : SENSITIVE) if (s.equals(a.op)) sens = true;
            if (!sens || !seen.add(a.pkg + a.op)) continue;
            if (a.pkg.equals(c.getPackageName()) || a.pkg.equals(Link.PKG)) continue;
            if (Guard.system(c.getPackageManager(), a.pkg)) continue;   // the phone's own services (location, the watch link, Samsung's): expected (408)
            out.add(a);
        }
        return out;
    }

    // ================================================================ unused permissions
    static final class Unused { String pkg, label; ArrayList<String> perms = new ArrayList<String>(); long lastUse; }
    static final String[][] PERM_OP = {{"android.permission.ACCESS_FINE_LOCATION", "FINE_LOCATION"}, {"android.permission.ACCESS_COARSE_LOCATION", "COARSE_LOCATION"},
            {"android.permission.CAMERA", "CAMERA"}, {"android.permission.RECORD_AUDIO", "RECORD_AUDIO"}, {"android.permission.READ_CONTACTS", "READ_CONTACTS"},
            {"android.permission.READ_CALENDAR", "READ_CALENDAR"}, {"android.permission.READ_CALL_LOG", "READ_CALL_LOG"}, {"android.permission.READ_SMS", "READ_SMS"}};

    /** apps with launcher icons holding these permissions without a recorded use in 60 days. Blocking: off the main thread */
    static ArrayList<Unused> unused(Context c) {
        ArrayList<Unused> out = new ArrayList<Unused>();
        HashMap<String, Long> lastUse = new HashMap<String, Long>();
        for (Access a : accesses(c)) { String k = a.pkg + "|" + a.op; Long v = lastUse.get(k); if (v == null || a.at > v) lastUse.put(k, a.at); }
        long now = System.currentTimeMillis();
        android.content.pm.PackageManager pm = c.getPackageManager();
        android.content.Intent q = new android.content.Intent(android.content.Intent.ACTION_MAIN).addCategory(android.content.Intent.CATEGORY_LAUNCHER);
        java.util.Set<String> pkgs = new java.util.TreeSet<String>();
        for (android.content.pm.ResolveInfo ri : pm.queryIntentActivities(q, 0)) pkgs.add(ri.activityInfo.packageName);
        for (String pkg : pkgs) {
            if (okBg(pkg) || pkg.equals(c.getPackageName())) continue;
            try {
                android.content.pm.PackageInfo pi = pm.getPackageInfo(pkg, android.content.pm.PackageManager.GET_PERMISSIONS);
                if (pi.requestedPermissions == null) continue;
                if (now - pi.firstInstallTime < 60 * 86400000L) continue;   // new apps get time to use what they asked for
                Unused u = null;
                for (int i = 0; i < pi.requestedPermissions.length; i++) {
                    boolean granted = (pi.requestedPermissionsFlags[i] & android.content.pm.PackageInfo.REQUESTED_PERMISSION_GRANTED) != 0;
                    if (!granted) continue;
                    for (String[] po : PERM_OP) {
                        if (!po[0].equals(pi.requestedPermissions[i])) continue;
                        Long t = lastUse.get(pkg + "|" + po[1]);
                        if (t != null && now - t < 60 * 86400000L) continue;
                        if (u == null) { u = new Unused(); u.pkg = pkg; u.label = pm.getApplicationLabel(pi.applicationInfo).toString(); }
                        u.perms.add(po[0]);
                        if (t != null) u.lastUse = Math.max(u.lastUse, t);
                    }
                }
                if (u != null) out.add(u);
            } catch (Throwable ignored) { }
        }
        return out;
    }

    /** revoke through Shizuku (pm revoke); the app asks again the next time it needs it */
    static void revoke(Unused u, Runnable done) {
        final StringBuilder cmd = new StringBuilder();
        for (String p : u.perms) cmd.append("pm revoke ").append(u.pkg).append(' ').append(p).append("; ");
        Priv.runAsync(cmd.toString(), done);
    }

    // ================================================================ night traffic
    static final class Night { String pkg, label; long bytes; }

    /** apps' data between 00:00 and 06:00 over the last 7 nights (Wi-Fi and mobile), the most first. Blocking */
    static ArrayList<Night> night(Context c) {
        HashMap<Integer, Long> by = new HashMap<Integer, Long>();
        try {
            android.app.usage.NetworkStatsManager nsm = (android.app.usage.NetworkStatsManager) c.getSystemService(Context.NETWORK_STATS_SERVICE);
            java.util.Calendar k = java.util.Calendar.getInstance();
            k.set(java.util.Calendar.HOUR_OF_DAY, 0); k.set(java.util.Calendar.MINUTE, 0); k.set(java.util.Calendar.SECOND, 0); k.set(java.util.Calendar.MILLISECOND, 0);
            for (int d = 0; d < 7; d++) {
                long t0 = k.getTimeInMillis() - d * 86400000L, t1 = t0 + 6 * 3600000L;
                if (t0 > System.currentTimeMillis()) continue;
                for (int type : new int[]{android.net.ConnectivityManager.TYPE_WIFI, android.net.ConnectivityManager.TYPE_MOBILE}) {
                    android.app.usage.NetworkStats ns = null;
                    try {
                        ns = nsm.querySummary(type, null, t0, t1);
                        android.app.usage.NetworkStats.Bucket b = new android.app.usage.NetworkStats.Bucket();
                        while (ns.hasNextBucket()) { ns.getNextBucket(b); Long v = by.get(b.getUid()); by.put(b.getUid(), (v == null ? 0 : v) + b.getRxBytes() + b.getTxBytes()); }
                    } catch (Throwable ignored) { } finally { if (ns != null) ns.close(); }
                }
            }
        } catch (Throwable ignored) { }
        ArrayList<Night> out = new ArrayList<Night>();
        android.content.pm.PackageManager pm = c.getPackageManager();
        for (java.util.Map.Entry<Integer, Long> e : by.entrySet()) {
            if (e.getKey() < 10000 || e.getValue() < 1000000) continue;   // system uids, and under a megabyte
            String[] ps = pm.getPackagesForUid(e.getKey());
            if (ps == null || ps.length == 0) continue;
            Night n = new Night(); n.pkg = ps[0]; n.bytes = e.getValue();
            try { n.label = pm.getApplicationLabel(pm.getApplicationInfo(ps[0], 0)).toString(); } catch (Throwable t) { n.label = ps[0]; }
            out.add(n);
        }
        java.util.Collections.sort(out, new java.util.Comparator<Night>() { public int compare(Night a, Night b) { return Long.compare(b.bytes, a.bytes); } });
        return out;
    }

    static String label(Context c, String pkg) {
        try { return c.getPackageManager().getApplicationLabel(c.getPackageManager().getApplicationInfo(pkg, 0)).toString(); } catch (Throwable t) { return pkg; }
    }

    static SharedPreferences sp(Context c) { return Prefs.of(c); }
}
