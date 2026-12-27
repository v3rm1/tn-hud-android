package com.tokyonight.hud.live;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Locale;
import java.util.TreeSet;

/**
 * Security checks beyond Ops.security's settings, all on the phone, their findings added to the security row:
 *   wifi      the networks you join are remembered (name, the access points seen, the security); the same name with
 *             weaker security (an open twin of your WPA network) is flagged; a new access point is logged
 *   perms     every installed app's sensitive permissions are snapshotted every six hours; an app that gains one is
 *             flagged for three days (camera, microphone, location, contacts, SMS, call log, files, sensors)
 *   access    apps that can read the screen (accessibility), read every notification, act as device admin or draw
 *             over other apps: the first three are flagged until marked as known in the access audit (audit)
 *   usb       a USB data connection (file or photo transfer) is flagged while it lasts
 *   pwned     a password checked against Have I Been Pwned's range API: only the first five characters of its SHA-1
 *             leave the phone (k-anonymity), with padding, so the service never sees the password or its hash
 *   termux    every six hours, when Termux allows it: new devices on your Wi-Fi (nmap), the VPN leaking through your own
 *             provider (ifconfig.co), a site you pinned signed by another issuer (openssl), and files that start
 *             things in Termux changing (sha256sum); "ALERT:" lines become incidents and flags for a day
 */
final class Guard {
    private Guard() { }

    static SharedPreferences sp(Context c) { return Prefs.of(c); }

    /** everything Guard knows, into the security row */
    static void into(Context c, Ops.Sec s) {
        try { wifi(c, s); } catch (Throwable ignored) { }
        try { usb(c, s); } catch (Throwable ignored) { }
        long now = System.currentTimeMillis();
        String acc = sp(c).getString("gdAccess", "");
        HashSet<String> known = set(sp(c).getString("gdKnown", ""));
        HashSet<String> store = set(sp(c).getString("gdStore", ""));            // installed from the Play or Galaxy Store: listed in the audit, not flagged
        for (String ln : acc.split("\n")) {                                   // {pkg|kind|label}
            String[] f = ln.split("\\|", 3);
            if (f.length < 3 || "overlay".equals(f[1]) || store.contains(f[0])) continue;
            if (!known.contains(f[0] + "|" + f[1])) s.issues.add(f[2].toUpperCase(Locale.ROOT) + " " + what(f[1]));
        }
        for (String x : grouped(sp(c).getString("gdEvents", ""), now)) s.issues.add(x);   // gained permissions, Termux alerts
        // and once after 408's, 413's and 414's trust rules
        if (now - sp(c).getLong("gdScanAt", 0) > 6 * 3600000L || sp(c).getInt("gdScanV", 0) < 414) {
            sp(c).edit().putInt("gdScanV", 414).apply();
            kick(c);
        }
    }

    static String what(String kind) {
        return "access".equals(kind) ? "CAN READ YOUR SCREEN" : "listener".equals(kind) ? "READS EVERY NOTIFICATION" : "admin".equals(kind) ? "IS A DEVICE ADMIN" : "DRAWS OVER APPS";
    }

    static HashSet<String> set(String s) { HashSet<String> h = new HashSet<String>(); for (String x : s.split("\n")) if (!x.isEmpty()) h.add(x); return h; }

    /** the events of the last three days ({time|text} lines) as issues: each text once, and the Termux checks' per-file and
     *  per-device lines as one issue each ("FILES CHANGED IN TERMUX: ~/.ssh/config, ~/.bashrc +2"), so one Termux run or
     *  one evening of setting Termux up is one issue, not one per file */
    static ArrayList<String> grouped(String events, long now) {
        java.util.LinkedHashSet<String> one = new java.util.LinkedHashSet<String>(), files = new java.util.LinkedHashSet<String>(), devs = new java.util.LinkedHashSet<String>();
        for (String ln : events.split("\n")) {
            int b = ln.indexOf('|');
            if (b <= 0) continue;
            try { if (now - Long.parseLong(ln.substring(0, b)) >= 3 * 86400000L) continue; } catch (NumberFormatException e) { continue; }
            String t = ln.substring(b + 1).trim();
            if ((t.startsWith("changed in Termux: ") || t.startsWith("removed in Termux: ")) && SELF_CHANGING.matcher(t).find()) continue;   // flagged before 413 skipped them
            if (t.startsWith("changed in Termux: ") || t.startsWith("removed in Termux: ")) files.add(t.substring(t.indexOf(':') + 2).replaceFirst("^/data/data/com\\.termux/files/home/", "~/"));
            else if (t.startsWith("new device on your Wi-Fi: ")) devs.add(t.substring(t.indexOf(':') + 2));
            else if (t.startsWith("new devices on your Wi-Fi: ")) for (String d : t.substring(t.indexOf(':') + 2).split(", ")) devs.add(d);
            else one.add(t.toUpperCase(Locale.ROOT));
        }
        ArrayList<String> out = new ArrayList<String>(one);
        if (!files.isEmpty()) out.add(("FILES CHANGED IN TERMUX: " + few(files)));
        if (!devs.isEmpty()) out.add(("NEW " + (devs.size() == 1 ? "DEVICE" : "DEVICES") + " ON YOUR WI-FI: " + few(devs)).toUpperCase(Locale.ROOT));
        return out;
    }

    /** files that change by themselves or are TN-HUD's own: TAMPER leaves them out (keep the two in step) */
    static final java.util.regex.Pattern SELF_CHANGING = java.util.regex.Pattern.compile("(/known_hosts(\\.old)?|_history|\\.log|/tnhud-[^/]*)$");

    static String few(java.util.Collection<String> L) {
        StringBuilder b = new StringBuilder(); int n = 0;
        for (String x : L) { if (n == 3) break; if (n++ > 0) b.append(", "); b.append(x); }
        return L.size() > 3 ? b + " +" + (L.size() - 3) : b.toString();
    }

    static synchronized void event(Context c, String text) {
        long now = System.currentTimeMillis();
        text = text.replace('\n', ' ');
        StringBuilder b = new StringBuilder();
        for (String ln : sp(c).getString("gdEvents", "").split("\n")) {     // the same text again: kept once, at its new time
            int i = ln.indexOf('|');
            try { if (i > 0 && now - Long.parseLong(ln.substring(0, i)) < 7 * 86400000L && !ln.substring(i + 1).equals(text)) b.append(ln).append('\n'); } catch (NumberFormatException ignored) { }
        }
        b.append(now).append('|').append(text.replace('\n', ' ')).append('\n');
        sp(c).edit().putString("gdEvents", b.toString()).apply();
        Incidents.log(c, "sec", text);
        Ops.sec = null;                                                         // the row reads again
    }

    // ================================================================ Wi-Fi

    /** the same network name with weaker security than remembered: flagged; a new access point: logged once */
    static void wifi(Context c, Ops.Sec s) {
        android.net.wifi.WifiManager wm = (android.net.wifi.WifiManager) c.getApplicationContext().getSystemService(Context.WIFI_SERVICE);
        if (wm == null) return;
        @SuppressWarnings("deprecation") android.net.wifi.WifiInfo wi = wm.getConnectionInfo();
        if (wi == null || wi.getNetworkId() == -1) return;
        String ssid = wi.getSSID(), bssid = wi.getBSSID();
        if (ssid == null || ssid.contains("<unknown") || bssid == null || bssid.startsWith("02:00:00")) return;   // no location access: nothing to go on
        ssid = ssid.replace("\"", "");
        int sec = android.os.Build.VERSION.SDK_INT >= 31 ? rank(wi.getCurrentSecurityType()) : -1;
        String key = "gdWifi_" + Integer.toHexString(ssid.hashCode());
        String[] was = sp(c).getString(key, "").split("\\|", 2);               // {best security|bssids}
        int best = -1; try { best = Integer.parseInt(was[0]); } catch (Throwable ignored) { }
        String aps = was.length > 1 ? was[1] : "";
        if (sec >= 0 && best > 0 && sec < best) { s.issues.add("WI-FI " + ssid.toUpperCase(Locale.ROOT) + ": WEAKER SECURITY THAN BEFORE"); return; }   // don't learn a downgrade
        if (!aps.isEmpty() && !("," + aps + ",").contains("," + bssid + ",")) Incidents.log(c, "sec", "new access point for " + ssid + " (" + bssid + ")");
        if (!("," + aps + ",").contains("," + bssid + ",")) aps = aps.isEmpty() ? bssid : aps + "," + bssid;
        if (aps.length() > 600) aps = aps.substring(aps.length() - 600);
        sp(c).edit().putString(key, Math.max(best, sec) + "|" + aps).apply();
        if (sec >= 2) s.fine.add("WI-FI " + (sec >= 3 ? "WPA3" : "WPA2"));
    }

    /** a security type as strength: open 0, OWE / WEP 1, PSK 2, SAE / EAP 3 */
    static int rank(int t) {
        switch (t) { case 0: return 0; case 1: case 6: return 1; case 2: return 2; case 3: case 4: case 5: case 7: case 8: case 9: return 3; default: return -1; }
    }

    // ================================================================ USB

    static void usb(Context c, Ops.Sec s) {
        Intent u = c.registerReceiver(null, new android.content.IntentFilter("android.hardware.usb.action.USB_STATE"));
        if (u == null || !u.getBooleanExtra("connected", false)) return;
        if (u.getBooleanExtra("mtp", false) || u.getBooleanExtra("ptp", false)) s.issues.add("USB DATA CONNECTION (FILE TRANSFER ON)");
        else s.fine.add("USB: CHARGING ONLY");
    }

    // ================================================================ apps: permissions and access (a worker, every six hours)

    static final String[] SENSITIVE = {"CAMERA", "RECORD_AUDIO", "ACCESS_FINE_LOCATION", "ACCESS_BACKGROUND_LOCATION", "READ_CONTACTS",
            "READ_SMS", "RECEIVE_SMS", "SEND_SMS", "READ_CALL_LOG", "BODY_SENSORS", "READ_MEDIA_IMAGES", "READ_MEDIA_VIDEO", "READ_EXTERNAL_STORAGE", "READ_CALENDAR"};
    static volatile boolean scanning;

    static void kick(final Context c) {
        if (scanning) return;
        scanning = true;
        Bg.thread(new Runnable() {
            public void run() {
                try {
                    scan(c.getApplicationContext());
                } catch (Throwable t) {
                    android.util.Log.w("tnhud", "guard scan", t);
                } finally {
                    scanning = false;
                }
            }
        }, "tnhud-guard").start();
    }

    static void scan(Context c) {
        PackageManager pm = c.getPackageManager();
        String me = c.getPackageName();
        HashMap<String, String> now = new HashMap<String, String>();
        HashMap<String, String> label = new HashMap<String, String>();
        android.app.AppOpsManager ops = (android.app.AppOpsManager) c.getSystemService(Context.APP_OPS_SERVICE);
        StringBuilder access = new StringBuilder();
        for (PackageInfo pi : pm.getInstalledPackages(PackageManager.GET_PERMISSIONS)) {
            ApplicationInfo ai = pi.applicationInfo;
            if (ai == null || pi.packageName.equals(me) || pi.packageName.equals(Link.PKG)) continue;
            if ((ai.flags & ApplicationInfo.FLAG_SYSTEM) != 0 && (ai.flags & ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) == 0) continue;   // the phone's own apps
            String lb; try { lb = String.valueOf(pm.getApplicationLabel(ai)); } catch (Throwable t) { lb = pi.packageName; }
            label.put(pi.packageName, lb);
            TreeSet<String> got = new TreeSet<String>();
            if (pi.requestedPermissions != null && pi.requestedPermissionsFlags != null)
                for (int i = 0; i < pi.requestedPermissions.length && i < pi.requestedPermissionsFlags.length; i++) {
                    if ((pi.requestedPermissionsFlags[i] & PackageInfo.REQUESTED_PERMISSION_GRANTED) == 0) continue;
                    String p = pi.requestedPermissions[i];
                    for (String x : SENSITIVE) if (p.equals("android.permission." + x)) got.add(x);
                }
            now.put(pi.packageName, android.text.TextUtils.join(",", got));
            try {                                                               // drawing over other apps
                if (ops != null && ops.unsafeCheckOpNoThrow("android:system_alert_window", ai.uid, pi.packageName) == android.app.AppOpsManager.MODE_ALLOWED)
                    access.append(pi.packageName).append("|overlay|").append(lb).append('\n');
            } catch (Throwable ignored) { }
        }
        // what was granted since the last snapshot
        String old = sp(c).getString("gdPerm", "");
        if (!old.isEmpty()) {
            HashMap<String, String> was = new HashMap<String, String>();
            for (String ln : old.split("\n")) { int t = ln.indexOf('\t'); if (t > 0) was.put(ln.substring(0, t), ln.substring(t + 1)); }
            for (java.util.Map.Entry<String, String> e : now.entrySet()) {
                String w = was.get(e.getKey());
                if (w == null) continue;                                        // new apps are learnt, not flagged
                HashSet<String> before = new HashSet<String>(java.util.Arrays.asList(w.split(",")));
                ArrayList<String> gained = new ArrayList<String>();
                for (String p : e.getValue().split(",")) if (!p.isEmpty() && !before.contains(p)) gained.add(nice(p));
                if (gained.isEmpty()) continue;
                String msg = label.get(e.getKey()) + " gained " + android.text.TextUtils.join(", ", gained);
                String by = null;                                                // a store app gaining one is you answering its prompt: logged, not flagged
                try {
                    by = android.os.Build.VERSION.SDK_INT >= 30 ? pm.getInstallSourceInfo(e.getKey()).getInstallingPackageName() : pm.getInstallerPackageName(e.getKey());
                } catch (Throwable ignored) { }
                if (trustedInstaller(pm, by)) Incidents.log(c, "sec", msg); else event(c, msg);
            }
        }
        pruneGained(c, pm, label);
        StringBuilder snap = new StringBuilder();
        for (java.util.Map.Entry<String, String> e : now.entrySet()) snap.append(e.getKey()).append('\t').append(e.getValue()).append('\n');
        // screen readers, notification readers, device admins
        android.content.ContentResolver cr = c.getContentResolver();
        for (String[] k : new String[][]{{"enabled_accessibility_services", "access"}, {"enabled_notification_listeners", "listener"}}) {
            String v = android.provider.Settings.Secure.getString(cr, k[0]);
            if (v == null) continue;
            for (String comp : v.split(":")) {
                android.content.ComponentName cn = android.content.ComponentName.unflattenFromString(comp);
                if (cn == null || cn.getPackageName().equals(me) || cn.getPackageName().equals(Link.PKG) || system(pm, cn.getPackageName())) continue;
                access.append(cn.getPackageName()).append('|').append(k[1]).append('|').append(labelOf(pm, cn.getPackageName())).append('\n');
            }
        }
        try {
            android.app.admin.DevicePolicyManager dpm = (android.app.admin.DevicePolicyManager) c.getSystemService(Context.DEVICE_POLICY_SERVICE);
            java.util.List<android.content.ComponentName> ad = dpm == null ? null : dpm.getActiveAdmins();
            if (ad != null) for (android.content.ComponentName cn : ad) if (!cn.getPackageName().equals(me) && !system(pm, cn.getPackageName()))
                access.append(cn.getPackageName()).append("|admin|").append(labelOf(pm, cn.getPackageName())).append('\n');
        } catch (Throwable ignored) { }
        StringBuilder store = new StringBuilder();                            // which of those came from a store (stalkerware is sideloaded)
        for (String ln : access.toString().split("\n")) {
            int b = ln.indexOf('|'); if (b <= 0) continue;
            String pkg = ln.substring(0, b), by = null;
            try { by = android.os.Build.VERSION.SDK_INT >= 30 ? pm.getInstallSourceInfo(pkg).getInstallingPackageName() : pm.getInstallerPackageName(pkg); } catch (Throwable ignored) { }
            if (trustedInstaller(pm, by)) store.append(pkg).append('\n');   // a store, or the phone's own app (Galaxy Wearable installing its watch plugin)
        }
        sp(c).edit().putString("gdStore", store.toString()).putString("gdPerm", snap.toString()).putString("gdAccess", access.toString()).putLong("gdScanAt", System.currentTimeMillis()).apply();
        Ops.sec = null;
    }

    /** drops flags for store apps' gained permissions (flagged before 413, when every gain was) */
    static synchronized void pruneGained(Context c, PackageManager pm, HashMap<String, String> label) {
        HashSet<String> trusted = new HashSet<String>();
        String ev = sp(c).getString("gdEvents", "");
        if (!ev.contains(" gained ")) return;
        for (java.util.Map.Entry<String, String> e : label.entrySet()) {
            if (!ev.contains(e.getValue() + " gained ")) continue;
            String by = null;
            try { by = android.os.Build.VERSION.SDK_INT >= 30 ? pm.getInstallSourceInfo(e.getKey()).getInstallingPackageName() : pm.getInstallerPackageName(e.getKey()); } catch (Throwable ignored) { }
            if (trustedInstaller(pm, by)) trusted.add(e.getValue() + " gained ");
        }
        if (trusted.isEmpty()) return;
        StringBuilder b = new StringBuilder();
        for (String ln : ev.split("\n")) {
            int i = ln.indexOf('|');
            boolean drop = false;
            if (i > 0) for (String t : trusted) if (ln.startsWith(t, i + 1)) { drop = true; break; }
            if (!drop && !ln.isEmpty()) b.append(ln).append('\n');
        }
        sp(c).edit().putString("gdEvents", b.toString()).apply();
    }

    /** the phone's own app: shipped in the system image (an update from a store keeps it the phone's own) */
    static boolean system(PackageManager pm, String pkg) {
        try { ApplicationInfo ai = pm.getApplicationInfo(pkg, 0); return (ai.flags & ApplicationInfo.FLAG_SYSTEM) != 0; }
        catch (Throwable t) { return false; }                                  // hidden from the package list: not the phone's own
    }

    /** who installed an app makes it trusted: the Play Store, the Galaxy Store, or one of the phone's own apps (Galaxy
     *  Wearable and the Buds manager install their plugins). Not the package installer or the shell: that is a sideload,
     *  which is how stalkerware arrives (408). */
    static boolean trustedInstaller(PackageManager pm, String by) {
        if (by == null || by.isEmpty()) return false;
        if ("com.android.vending".equals(by) || "com.sec.android.app.samsungapps".equals(by)) return true;
        if (by.equals("com.google.android.packageinstaller") || by.equals("com.android.packageinstaller") || by.equals("com.android.shell")) return false;
        return system(pm, by) || vendorSigned(pm, by);
    }

    static final HashMap<String, Boolean> vendorC = new HashMap<String, Boolean>();

    /** signed with the same key as one of the phone's own apps: Galaxy Wearable updates itself outside the store, so it isn't
     *  a system app any more, but it carries Samsung's key like its system stub (seen over adb: watchmanager,
     *  watchmanagerstub and the Watch6 plugin share one certificate), which a sideloaded app can't (414) */
    static synchronized boolean vendorSigned(PackageManager pm, String pkg) {
        Boolean v = vendorC.get(pkg);
        if (v != null) return v;
        boolean m = false;
        try {
            for (ApplicationInfo ai : pm.getInstalledApplications(0)) {
                if ((ai.flags & ApplicationInfo.FLAG_SYSTEM) == 0 || (ai.flags & ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) != 0 || ai.packageName.equals(pkg)) continue;
                if (pm.checkSignatures(pkg, ai.packageName) == PackageManager.SIGNATURE_MATCH) { m = true; break; }
            }
        } catch (Throwable ignored) { }
        vendorC.put(pkg, m);
        return m;
    }

    static String labelOf(PackageManager pm, String pkg) {
        try { return String.valueOf(pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0))); } catch (Throwable t) { return pkg; }
    }

    static String nice(String p) {
        switch (p) {
            case "RECORD_AUDIO": return "the microphone"; case "CAMERA": return "the camera"; case "ACCESS_FINE_LOCATION": return "location";
            case "ACCESS_BACKGROUND_LOCATION": return "location all the time"; case "READ_CONTACTS": return "contacts"; case "READ_CALL_LOG": return "the call log";
            case "BODY_SENSORS": return "body sensors"; case "READ_CALENDAR": return "the calendar";
            default: return p.startsWith("READ_MEDIA") || p.equals("READ_EXTERNAL_STORAGE") ? "your photos and files" : p.contains("SMS") ? "SMS" : p.toLowerCase(Locale.ROOT).replace('_', ' ');
        }
    }

    /** the access audit: every app that can read the screen or notifications, is a device admin or draws over apps;
     *  a tap opens its settings, "Mark all as known" stops the flags until something new appears */
    static void audit(final android.app.Activity a) {
        final ArrayList<String[]> L = new ArrayList<String[]>();
        for (String ln : sp(a).getString("gdAccess", "").split("\n")) { String[] f = ln.split("\\|", 3); if (f.length == 3) L.add(f); }
        if (L.isEmpty()) { Metro.toast(a, sp(a).getLong("gdScanAt", 0) == 0 ? "Checking the apps, try again in a moment" : "No app has special access"); kick(a); return; }
        String[] items = new String[L.size() + 1];
        for (int i = 0; i < L.size(); i++) items[i] = L.get(i)[2] + " · " + what(L.get(i)[1]).toLowerCase(Locale.ROOT);
        items[L.size()] = "Mark all as known";
        new Glass(a, true, null).list("Special access", "SECURITY", items, -1, new Glass.Pick() { public void on(int w) {
            if (w == L.size()) {
                StringBuilder b = new StringBuilder();
                for (String[] f : L) b.append(f[0]).append('|').append(f[1]).append('\n');
                final String was = sp(a).getString("gdKnown", "");
                sp(a).edit().putString("gdKnown", b.toString()).apply(); Ops.sec = null;
                Undo.offer(a, L.size() + " apps marked as known", new Runnable() { public void run() { sp(a).edit().putString("gdKnown", was).apply(); Ops.sec = null; } });
            } else if (w >= 0) {
                try {
                    a.startActivity(new Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, android.net.Uri.fromParts("package", L.get(w)[0], null)));
                } catch (Throwable ignored) { }
            }
        } }).show();
    }

    // ================================================================ a breached password, by k-anonymity

    static void pwned(final android.app.Activity a) {
        final android.widget.EditText et = new android.widget.EditText(a);
        et.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD | android.text.InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        et.setTextColor(Metro.TEXT); et.setHintTextColor(Metro.DIM); et.setHint("password"); et.setTypeface(MetroShade.mono(a)); et.setBackground(null);
        int p = Math.round(18 * a.getResources().getDisplayMetrics().density);
        et.setPadding(p, 0, p, 0);
        android.app.Dialog d = new Glass(a, true, null).sheet("Breached password check", et, new String[]{"Check", "Cancel"}, new Glass.Pick() { public void on(int w) {
            final String pw = et.getText().toString();
            et.setText("");
            if (w != 0 || pw.isEmpty()) return;
            Bg.thread(new Runnable() { public void run() {
                final String msg = check(pw);
                a.runOnUiThread(new Runnable() { public void run() { new Glass(a, true, null).message("Breached password check", msg, new String[]{"OK"}, null).show(); } });
            } }, "tnhud-pwned").start();
        } });
        if (d.getWindow() != null) d.getWindow().setFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE, android.view.WindowManager.LayoutParams.FLAG_SECURE);   // no screenshots of it
        d.show();
    }

    static String check(String pw) {
        try {
            byte[] h = java.security.MessageDigest.getInstance("SHA-1").digest(pw.getBytes("UTF-8"));
            StringBuilder x = new StringBuilder();
            for (byte b : h) x.append(String.format(Locale.ROOT, "%02X", b));
            String pre = x.substring(0, 5), suf = x.substring(5);
            java.net.HttpURLConnection u = (java.net.HttpURLConnection) new java.net.URL("https://api.pwnedpasswords.com/range/" + pre).openConnection();
            u.setRequestProperty("Add-Padding", "true"); u.setRequestProperty("User-Agent", "tn-hud");
            u.setConnectTimeout(10000); u.setReadTimeout(10000);
            java.io.BufferedReader r = new java.io.BufferedReader(new java.io.InputStreamReader(u.getInputStream(), "UTF-8"));
            String ln; long n = 0;
            while ((ln = r.readLine()) != null) if (ln.regionMatches(true, 0, suf, 0, 35)) { try { n = Long.parseLong(ln.substring(36).trim()); } catch (Throwable ignored) { } break; }
            r.close(); u.disconnect();
            return n > 0 ? "Seen " + n + (n == 1 ? " time" : " times") + " in known breaches. Change it wherever you use it, and don't use it again."
                    : "Not found in known breaches. (Only the first five characters of its SHA-1 hash were sent.)";
        } catch (Throwable t) { return "Couldn't reach the breach list: " + t.getClass().getSimpleName(); }
    }

    // ================================================================ Termux checks

    // a device is its name when the router gives one, else its address; without root nmap can't see MACs, so an address alone
    // changes with every DHCP lease: an unnamed device is flagged only when more devices are up than ever before (413)
    static final String LAN = "d=~/.tnhud/sec; mkdir -p $d; command -v nmap >/dev/null || { echo 'needs nmap: run $ sectools'; exit 0; };"
            + " [ -z \"$NET\" ] && { echo 'not on Wi-Fi'; exit 0; }; f=$d/lan-${NETKEY:-x}.txt; touch $f;"
            + " nmap -sn -T4 \"$NET\" -oG - 2>/dev/null | awk '/Status: Up/{n=$3; gsub(/[()]/,\"\",n); print (n==\"\"?$2:n)}' | sort -u > $d/lan.now;"
            + " c=$(($(wc -l < $d/lan.now))); m=$(cat $f.max 2>/dev/null || echo 0); if [ ! -s $f ]; then cp $d/lan.now $f; echo $c > $f.max; echo \"baseline: $c devices on this network\"; exit 0; fi;"
            + " new=''; ips=0; while read k; do grep -qxF \"$k\" $f && continue; echo \"$k\" >> $f; case \"$k\" in *[a-zA-Z]*) new=\"$new${new:+, }$k\";; *) ips=$((ips+1));; esac; done < $d/lan.now;"
            + " if [ \"$c\" -gt \"$m\" ]; then echo $c > $f.max; [ $ips -gt 0 ] && new=\"$new${new:+, }$ips unnamed ($c up, $m before)\"; fi;"
            + " [ -n \"$new\" ] && echo \"ALERT: new devices on your Wi-Fi: $new\"; echo \"$c devices up\"";
    static final String LEAK = "d=~/.tnhud/sec; mkdir -p $d; j=$(curl -s --max-time 12 https://ifconfig.co/json) || { echo 'no answer'; exit 0; };"
            + " g(){ echo \"$j\" | grep -o \"\\\"$1\\\": *\\\"[^\\\"]*\\\"\" | head -1 | cut -d'\"' -f4; }; ip=$(g ip); co=$(g country); org=$(g asn_org);"
            + " echo \"$ip · $co · $org\"; if [ \"$VPN\" = 1 ]; then [ -s $d/isp ] && [ -n \"$org\" ] && [ \"$org\" = \"$(cat $d/isp)\" ] && echo \"ALERT: the VPN is on but traffic leaves through your own provider ($org)\";"
            + " else [ -n \"$org\" ] && echo \"$org\" > $d/isp; fi";
    // a host may be served by several public CAs (Wikimedia alternates Let's Encrypt and DigiCert; sites change CA on renewal):
    // a new issuer that is a public CA is learnt, and only an unknown issuer, the kind an interception proxy brings, is flagged (413)
    static final String CERTS = "d=~/.tnhud/sec; mkdir -p $d; command -v openssl >/dev/null || { echo 'needs openssl: run $ sectools'; exit 0; };"
            + " [ -s $d/hosts.txt ] || printf '%s\\n' www.google.com github.com en.wikipedia.org > $d/hosts.txt; touch $d/issuers.txt;"
            + " pub='Let.s Encrypt|Internet Security Research Group|Google Trust Services|DigiCert|Sectigo|COMODO|Comodo|GlobalSign|Amazon|Microsoft|Entrust|IdenTrust|GoDaddy|Starfield|Cloudflare|SSL Corporation|Buypass|Certum|Unizeto|Asseco|HARICA|QuoVadis|ZeroSSL|Actalis|Apple|Baltimore|Telia|SwissSign|T-Systems|Deutsche Telekom|D-Trust|Certainly';"
            + " for h in $(cat $d/hosts.txt); do o=$(echo | timeout 12 openssl s_client -connect \"$h:443\" -servername \"$h\" 2>/dev/null | openssl x509 -noout -issuer 2>/dev/null | sed -n 's/.*O *= *\\([^,]*\\).*/\\1/p');"
            + " [ -z \"$o\" ] && { echo \"$h: no answer\"; continue; }; w=$(grep \"^$h|\" $d/issuers.txt | cut -d'|' -f2 | paste -sd/ -);"
            + " if grep -qxF \"$h|$o\" $d/issuers.txt; then echo \"$h: ok ($o)\"; elif [ -z \"$w\" ] || echo \"$o\" | grep -qE \"$pub\"; then echo \"$h|$o\" >> $d/issuers.txt; echo \"$h: learnt $o\";"
            + " else echo \"ALERT: $h is signed by $o now (was $w): someone may be reading your traffic\"; fi; done";
    static final String TAMPER = "d=~/.tnhud/sec; mkdir -p $d; [ -s $d/watch.txt ] || printf '%s\\n' ~/.shortcuts ~/.termux ~/.bashrc ~/.profile ~/.ssh $PREFIX/etc/bash.bashrc > $d/watch.txt;"
            + " : > $d/sums.now; while read p; do [ -e \"$p\" ] && find \"$p\" -type f -exec sha256sum {} + 2>/dev/null >> $d/sums.now; done < $d/watch.txt; x='(/known_hosts(\\.old)?|_history|\\.log|/tnhud-[^/]*)$';"
            + " for q in sums.now sums.txt; do [ -f $d/$q ] && { grep -vE \"$x\" $d/$q | sort > $d/$q.f; mv $d/$q.f $d/$q; }; done;"   // what changes by itself (known_hosts, histories, logs) and TN-HUD's own files aren't watched (413)
            + " if [ ! -s $d/sums.txt ]; then mv $d/sums.now $d/sums.txt; echo \"baseline: $(wc -l < $d/sums.txt) files\"; exit 0; fi;"
            + " comm -13 $d/sums.txt $d/sums.now | while read h p; do echo \"ALERT: changed in Termux: $p\"; done;"
            + " comm -23 <(cut -c67- $d/sums.txt | sort) <(cut -c67- $d/sums.now | sort) | while read p; do echo \"ALERT: removed in Termux: $p\"; done;"
            + " n=$(comm -3 $d/sums.txt $d/sums.now | wc -l); mv $d/sums.now $d/sums.txt; [ \"$n\" = 0 ] && echo \"$(wc -l < $d/sums.txt) files unchanged\"";
    static final String VAULT = "termux-setup-storage >/dev/null 2>&1; d=~/.tnhud/sec; mkdir -p $d; command -v age >/dev/null || { echo 'needs age: run $ sectools'; read -n1 _; exit; };"
            + " [ -f $d/age.key ] || { age-keygen -o $d/age.key 2>/dev/null; echo 'new key: ~/.tnhud/sec/age.key. Copy it somewhere safe: without it the vault cannot be opened.'; };"
            + " v=~/storage/shared/Vault; o=~/storage/shared/Vault.tar.age; [ -d \"$v\" ] || { echo \"no folder $v: make it and put files in\"; read -n1 -p 'any key' _; exit; };"
            + " read -p 'encrypt Vault and remove the plain folder? (y/N) ' a; [ \"$a\" = y ] || exit; set -o pipefail;"
            + " if tar c -C ~/storage/shared Vault | age -r \"$(age-keygen -y $d/age.key)\" > \"$o.tmp\" && age -d -i $d/age.key \"$o.tmp\" | tar t >/dev/null; then mv \"$o.tmp\" \"$o\" && rm -rf \"$v\" && echo 'locked: Vault.tar.age'; else rm -f \"$o.tmp\"; echo 'failed: nothing removed'; fi; read -n1 -p 'any key' _";
    static final String UNVAULT = "termux-setup-storage >/dev/null 2>&1; d=~/.tnhud/sec; o=~/storage/shared/Vault.tar.age; [ -f \"$o\" ] || { echo 'no Vault.tar.age'; read -n1 _; exit; };"
            + " age -d -i $d/age.key \"$o\" | tar x -C ~/storage/shared && echo 'opened: Vault (the encrypted copy stays until you lock it again)' || echo 'failed'; read -n1 -p 'any key' _";
    static final String TOOLS = "pkg update -y && pkg install -y nmap openssl age; echo; read -n1 -p 'done, any key' _";

    /** the variables the checks read: the Wi-Fi subnet, a key for the network, whether a VPN is on */
    static String env(Context c) {
        String net = "", key = "x"; boolean vpn = false;
        try {
            android.net.ConnectivityManager cm = (android.net.ConnectivityManager) c.getSystemService(Context.CONNECTIVITY_SERVICE);
            for (android.net.Network n : cm.getAllNetworks()) {
                android.net.NetworkCapabilities nc = cm.getNetworkCapabilities(n);
                if (nc == null) continue;
                if (nc.hasTransport(android.net.NetworkCapabilities.TRANSPORT_VPN)) vpn = true;
                if (nc.hasTransport(android.net.NetworkCapabilities.TRANSPORT_WIFI)) {
                    android.net.LinkProperties lp = cm.getLinkProperties(n);
                    if (lp != null) for (android.net.LinkAddress la : lp.getLinkAddresses()) if (la.getAddress() instanceof java.net.Inet4Address) {
                        byte[] b = la.getAddress().getAddress();
                        int pl = Math.max(16, la.getPrefixLength());
                        long ip = ((b[0] & 255L) << 24) | ((b[1] & 255) << 16) | ((b[2] & 255) << 8) | (b[3] & 255);
                        long m = pl == 0 ? 0 : (0xFFFFFFFFL << (32 - pl)) & 0xFFFFFFFFL, nw = ip & m;
                        net = ((nw >> 24) & 255) + "." + ((nw >> 16) & 255) + "." + ((nw >> 8) & 255) + "." + (nw & 255) + "/" + pl;
                        key = Long.toHexString(nw) + (lp.getInterfaceName() == null ? "" : lp.getInterfaceName());
                    }
                }
            }
        } catch (Throwable ignored) { }
        return "NET='" + net + "'; NETKEY='" + key.replaceAll("[^A-Za-z0-9]", "") + "'; VPN=" + (vpn ? 1 : 0) + "; ";
    }

    /** every six hours (AlertJob), when Termux allows it: the four checks, quietly; their ALERT lines are flagged */
    static void termux(final Context c) {
        long now = System.currentTimeMillis();
        if (now - sp(c).getLong("gdTxAt", 0) < 6 * 3600000L || !Termux.installed(c) || !Termux.allowed(c) || !sp(c).getBoolean("gdTermux", true)) return;
        sp(c).edit().putLong("gdTxAt", now).apply();
        String cmd = env(c) + "(" + LAN + "); (" + LEAK + "); (" + CERTS + "); (" + TAMPER + ")";
        try {
            Termux.run(c, cmd, new Termux.Result() { public void on(String out, String err, int exit, String e2) {
                if (out == null) return;
                for (String ln : out.split("\n")) if (ln.startsWith("ALERT: ")) event(c, ln.substring(7));
            } });
        } catch (Throwable ignored) { }
    }
}
