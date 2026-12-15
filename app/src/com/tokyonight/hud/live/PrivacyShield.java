package com.tokyonight.hud.live;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;

import java.util.ArrayList;
import java.util.Locale;

/**
 * Shizuku-enforced Privacy Shield:
 *   1. Social Media Tracking Kill Switch: strips location, clipboard, camera, mic, contacts,
 *      Bluetooth/Wi-Fi scanning, activity recognition, sensors, background execution and wake locks
 *      via `cmd appops` + `am set-standby-bucket restricted` + `am force-stop`.
 *   2. Timed per-app permission grants (e.g. allow Instagram camera for 10 min, auto-revoke after).
 *   3. System-Wide Targeted-Ad Blocker (Ad Shield): Private DNS ad/tracker blocking
 *      (dns.adguard-dns.com or base.dns.mullvad.net), Android Ad-ID & Privacy Sandbox
 *      (Topics / FLEDGE / Attribution) opt-out, and Samsung diagnostic telemetry off.
 */
final class PrivacyShield {
    private PrivacyShield() { }

    static final String DEFAULT_AD_DNS = "dns.adguard-dns.com";
    static final String MULLVAD_AD_DNS = "base.dns.mullvad.net";

    static final String[][] SOCIAL = {
            {"com.instagram.android", "Instagram"},
            {"com.facebook.katana", "Facebook"},
            {"com.instagram.barcelona", "Threads"},
            {"com.reddit.frontpage", "Reddit"},
            {"com.zhiliaoapp.musically", "TikTok"},
            {"com.ss.android.ugc.trill", "TikTok"},
            {"com.twitter.android", "X"},
            {"com.snapchat.android", "Snapchat"},
            {"org.joinmastodon.android", "Mastodon"},
            {"xyz.blueskyweb.app", "Bluesky"},
            {"so.cosmos.app", "Cosmos"},
            {"com.linkedin.android", "LinkedIn"}
    };

    /** Core 7 social apps whose camera, audio, and location are blocked by the default sensor rule */
    static final String[][] SENSOR_RULE_APPS = {
            {"com.instagram.android", "Instagram"},
            {"com.facebook.katana", "Facebook"},
            {"xyz.blueskyweb.app", "Bluesky"},
            {"so.cosmos.app", "Cosmos"},
            {"org.joinmastodon.android", "Mastodon"},
            {"com.reddit.frontpage", "Reddit"},
            {"com.instagram.barcelona", "Threads"}
    };

    static final String[] SENSOR_OPS = {
            "CAMERA", "RECORD_AUDIO",
            "FINE_LOCATION", "COARSE_LOCATION", "MONITOR_LOCATION", "MONITOR_HIGH_POWER_LOCATION"
    };

    private static volatile boolean sensorRuleApplied;

    static final String[] TRACK_OPS = {
            "FINE_LOCATION", "COARSE_LOCATION", "MONITOR_LOCATION", "MONITOR_HIGH_POWER_LOCATION",
            "READ_CLIPBOARD", "CAMERA", "RECORD_AUDIO", "READ_CONTACTS",
            "BLUETOOTH_SCAN", "NEARBY_WIFI_DEVICES", "ACTIVITY_RECOGNITION", "BODY_SENSORS",
            "RUN_IN_BACKGROUND", "RUN_ANY_IN_BACKGROUND", "WAKE_LOCK"
    };

    static boolean socialKilled(Context c) {
        return c != null && Prefs.of(c).getBoolean("privSocialKill", false);
    }

    static boolean adShieldOn(Context c) {
        return c != null && Prefs.of(c).getBoolean("adShieldOn", false);
    }

    static boolean sensorRuleOn(Context c) {
        return c != null && Prefs.of(c).getBoolean("privSensorRule", true);
    }

    /** Resolves installed packages for the 7-app sensor rule (with dynamic label fallback for Cosmos) */
    static ArrayList<String[]> installedSensorRuleApps(Context c) {
        ArrayList<String[]> out = new ArrayList<String[]>();
        if (c == null) return out;
        PackageManager pm = c.getPackageManager();
        boolean hasCosmos = false;
        for (String[] s : SENSOR_RULE_APPS) {
            try {
                pm.getPackageInfo(s[0], 0);
                out.add(s);
                if ("Cosmos".equals(s[1])) hasCosmos = true;
            } catch (Throwable ignored) { }
        }
        if (!hasCosmos) {
            String[] dyn = NetCut.app(c, "cosmos");
            if (dyn != null && NetCut.safe(dyn[0])) out.add(dyn);
        }
        return out;
    }

    /** Blocks camera, audio (microphone), and location for Instagram, Facebook, Bluesky, Cosmos, Mastodon, Reddit, Threads */
    static String applySensorRule(Context c, boolean block) {
        if (!Priv.ready()) return "Sensor privacy rule needs Shizuku running.";
        ArrayList<String[]> apps = installedSensorRuleApps(c);
        Prefs.of(c).edit().putBoolean("privSensorRule", block).apply();
        if (apps.isEmpty()) return "None of the 7 target social apps are installed.";
        String mode = block ? "ignore" : "default";
        StringBuilder sh = new StringBuilder();
        StringBuilder names = new StringBuilder();
        for (String[] a : apps) {
            for (String op : SENSOR_OPS) {
                sh.append("cmd appops set ").append(a[0]).append(' ').append(op).append(' ').append(mode).append("; ");
            }
            if (names.length() > 0) names.append(", ");
            names.append(a[1]);
        }
        Priv.run(sh.toString());
        sensorRuleApplied = block;
        return (block ? "Blocked camera, audio & location for " : "Restored camera, audio & location for ")
                + apps.size() + " apps: " + names + ".";
    }

    /** Runs once per process lifetime as soon as Shizuku is online when privSensorRule is enabled */
    static void enforceIfEnabled(final Context c) {
        if (sensorRuleApplied || !sensorRuleOn(c) || !Priv.ready()) return;
        sensorRuleApplied = true;
        new Thread(new Runnable() { public void run() { applySensorRule(c, true); } }, "priv-sensors").start();
    }

    static ArrayList<String[]> installedSocial(Context c) {
        ArrayList<String[]> out = new ArrayList<String[]>();
        if (c == null) return out;
        PackageManager pm = c.getPackageManager();
        for (String[] s : SOCIAL) {
            try {
                pm.getPackageInfo(s[0], 0);
                out.add(s);
            } catch (Throwable ignored) { }
        }
        return out;
    }

    static String[] findSocial(Context c, String name) {
        if (name == null || name.trim().isEmpty()) return null;
        String q = name.trim().toLowerCase(Locale.ROOT);
        for (String[] s : SOCIAL) {
            if (s[1].toLowerCase(Locale.ROOT).indexOf(q) >= 0 || s[0].toLowerCase(Locale.ROOT).indexOf(q) >= 0) {
                return s;
            }
        }
        return NetCut.app(c, name);
    }

    static final java.util.regex.Pattern SAFE_PKG = java.util.regex.Pattern.compile("^[a-zA-Z0-9._]{3,120}$");
    static final java.util.regex.Pattern SAFE_HOST = java.util.regex.Pattern.compile("^[a-zA-Z0-9.-]{3,100}$");

    /** builds one shell batch to lock or restore a single package */
    static String appCmd(String pkg, boolean lock) {
        if (pkg == null || !SAFE_PKG.matcher(pkg).matches()) return "";
        String mode = lock ? "ignore" : "default";
        StringBuilder sh = new StringBuilder();
        for (String op : TRACK_OPS) {
            sh.append("cmd appops set ").append(pkg).append(' ').append(op).append(' ').append(mode).append("; ");
        }
        sh.append("am set-standby-bucket ").append(pkg).append(lock ? " restricted" : " active").append("; ");
        if (lock) sh.append("am force-stop ").append(pkg).append("; ");
        return sh.toString();
    }

    /** Social Media Tracking Kill Switch: lock down all installed social apps via Shizuku */
    static String killSocial(Context c) {
        if (!Priv.ready()) return "Social kill switch needs Shizuku running.";
        ArrayList<String[]> apps = installedSocial(c);
        if (apps.isEmpty()) return "No social media apps found installed.";
        StringBuilder sh = new StringBuilder();
        StringBuilder names = new StringBuilder();
        for (String[] a : apps) {
            sh.append(appCmd(a[0], true));
            if (names.length() > 0) names.append(", ");
            names.append(a[1]);
        }
        Priv.run(sh.toString());
        Prefs.of(c).edit().putBoolean("privSocialKill", true).apply();
        return "Social privacy kill switch ON (" + apps.size() + " apps): " + names
                + ".\nStripped: location, clipboard, camera, mic, contacts, BT/Wi-Fi scan, sensors, background & wake locks; standby restricted.";
    }

    /** Restore social apps to default Android permissions */
    static String restoreSocial(Context c) {
        if (!Priv.ready()) return "Restoring social apps needs Shizuku running.";
        ArrayList<String[]> apps = installedSocial(c);
        if (apps.isEmpty()) {
            Prefs.of(c).edit().putBoolean("privSocialKill", false).apply();
            return "No social media apps found installed.";
        }
        StringBuilder sh = new StringBuilder();
        StringBuilder names = new StringBuilder();
        for (String[] a : apps) {
            sh.append(appCmd(a[0], false));
            if (names.length() > 0) names.append(", ");
            names.append(a[1]);
        }
        Priv.run(sh.toString());
        Prefs.of(c).edit().putBoolean("privSocialKill", false).apply();
        return "Social privacy kill switch OFF: restored default permissions for " + names + ".";
    }

    /** Lock or restore a single app */
    static String lockApp(Context c, String query, boolean lock) {
        if (!Priv.ready()) return "That needs Shizuku running.";
        String[] app = findSocial(c, query);
        if (app == null) return "No app found matching \"" + query + "\".";
        if (lock && !NetCut.safe(app[0])) return "TN-HUD won't lock down " + app[1] + ".";
        Priv.run(appCmd(app[0], lock));
        return (lock ? "Locked down " : "Restored ") + app[1] + (lock ? " (location, clipboard, mic/cam, scans & background stripped)." : " to default permissions.");
    }

    /** Map plain-English permission word to Android AppOp */
    static String mapOp(String word) {
        if (word == null) return null;
        String w = word.toLowerCase(Locale.ROOT).trim();
        if (w.indexOf("cam") >= 0) return "CAMERA";
        if (w.indexOf("mic") >= 0 || w.indexOf("audio") >= 0) return "RECORD_AUDIO";
        if (w.indexOf("loc") >= 0 || w.indexOf("gps") >= 0) return "FINE_LOCATION";
        if (w.indexOf("clip") >= 0) return "READ_CLIPBOARD";
        if (w.indexOf("contact") >= 0) return "READ_CONTACTS";
        if (w.indexOf("back") >= 0) return "RUN_ANY_IN_BACKGROUND";
        return null;
    }

    /** Temporarily allow one op for an app, then auto-revoke via Shizuku after N minutes */
    static String tempGrant(final Context c, String appQuery, String permWord, int minutes) {
        if (!Priv.ready()) return "Temporary grant needs Shizuku running.";
        final String[] app = findSocial(c, appQuery);
        if (app == null || !SAFE_PKG.matcher(app[0]).matches()) return "No app found matching \"" + appQuery + "\".";
        final String op = mapOp(permWord);
        if (op == null) return "Unknown permission \"" + permWord + "\" (try camera, mic, location, clipboard, contacts).";
        final int mins = Math.max(1, Math.min(120, minutes));
        String extra = "FINE_LOCATION".equals(op) ? "; cmd appops set " + app[0] + " COARSE_LOCATION allow" : "";
        Priv.run("cmd appops set " + app[0] + " " + op + " allow" + extra);
        new Handler(Looper.getMainLooper()).postDelayed(new Runnable() {
            public void run() {
                new Thread(new Runnable() { public void run() {
                    if (!Priv.ready()) return;
                    String ex = "FINE_LOCATION".equals(op) ? "; cmd appops set " + app[0] + " COARSE_LOCATION ignore" : "";
                    Priv.run("cmd appops set " + app[0] + " " + op + " ignore" + ex);
                    Metro.toast(c, "Auto-revoked " + op + " from " + app[1]);
                } }, "priv-revoke").start();
            }
        }, mins * 60_000L);
        return "Granted " + op + " to " + app[1] + " for " + mins + " min (will auto-revoke).";
    }

    /** System-wide Targeted-Ad Blocker (Ad Shield): Private DNS + Ad-ID / Privacy Sandbox opt-out + Samsung telemetry off */
    static String adShield(Context c, boolean on, String customHost) {
        if (!Priv.ready()) return "Ad Shield needs Shizuku running.";
        SharedPreferences sp = Prefs.of(c);
        String cand = (customHost != null && !customHost.trim().isEmpty()) ? customHost.trim() : sp.getString("adShieldDns", DEFAULT_AD_DNS);
        String host = cand != null && SAFE_HOST.matcher(cand).matches() ? cand : DEFAULT_AD_DNS;
        if (on) {
            String sh = "settings put global private_dns_mode hostname; "
                    + "settings put global private_dns_specifier " + host + "; "
                    + "settings put secure limit_ad_tracking 1; "
                    + "settings put global adservices_is_ad_id_enabled 0; "
                    + "device_config put adservices adservice_enabled false; "
                    + "device_config put adservices topics_api_enabled false; "
                    + "device_config put adservices fledge_select_ads_enabled false; "
                    + "device_config put adservices measurement_api_enabled false; "
                    + "settings put global samsung_errorlog_agree 0; "
                    + "settings put system samsung_errorlog_agree 0; "
                    + "settings put secure send_action_app_error 0";
            Priv.run(sh);
            sp.edit().putBoolean("adShieldOn", true).putString("adShieldDns", host).apply();
            return "Ad Shield ON: Private DNS set to " + host
                    + ", Android Ad-ID & Privacy Sandbox (Topics/FLEDGE/Attribution) disabled, Samsung diagnostic telemetry off.";
        } else {
            String sh = "settings put global private_dns_mode opportunistic; "
                    + "settings delete global private_dns_specifier; "
                    + "settings put secure limit_ad_tracking 0; "
                    + "settings put global adservices_is_ad_id_enabled 1; "
                    + "device_config put adservices adservice_enabled true";
            Priv.run(sh);
            sp.edit().putBoolean("adShieldOn", false).apply();
            return "Ad Shield OFF: Private DNS restored to automatic, Ad-ID / Privacy Sandbox re-enabled.";
        }
    }

    /** Current status of Social Kill Switch, Ad Shield, Private DNS and Ad-ID tracking */
    static String status(Context c) {
        String dnsMode = "?", dnsHost = "";
        int limitAd = -1;
        try {
            dnsMode = Settings.Global.getString(c.getContentResolver(), "private_dns_mode");
            dnsHost = Settings.Global.getString(c.getContentResolver(), "private_dns_specifier");
            limitAd = Settings.Secure.getInt(c.getContentResolver(), "limit_ad_tracking", -1);
        } catch (Throwable ignored) { }
        ArrayList<String[]> apps = installedSocial(c);
        StringBuilder sb = new StringBuilder("PRIVACY SHIELD\n");
        sb.append("Social kill switch: ").append(socialKilled(c) ? "ON" : "OFF").append(" (").append(apps.size()).append(" social apps installed)\n");
        sb.append("Sensor rule (cam/audio/loc on IG, FB, Bluesky, Cosmos, Mastodon, Reddit, Threads): ").append(sensorRuleOn(c) ? "ON" : "OFF").append('\n');
        sb.append("Ad Shield: ").append(adShieldOn(c) ? "ON" : "OFF")
                .append(" · DNS: ").append(dnsMode == null ? "auto" : dnsMode)
                .append(dnsHost != null && !dnsHost.isEmpty() ? " (" + dnsHost + ")" : "").append('\n');
        sb.append("Limit ad tracking: ").append(limitAd == 1 ? "ON" : limitAd == 0 ? "OFF" : "unknown")
                .append(" · Shizuku: ").append(Priv.ready() ? "ready" : "offline");
        return sb.toString();
    }

    /** Audit live AppOps for installed social apps (via Shizuku) */
    static String audit(Context c) {
        if (!Priv.ready()) return status(c) + "\n(Connect Shizuku for live per-app AppOps audit.)";
        ArrayList<String[]> apps = installedSocial(c);
        if (apps.isEmpty()) return status(c);
        StringBuilder sb = new StringBuilder(status(c)).append("\n\nLIVE APPOPS AUDIT:\n");
        for (String[] a : apps) {
            String out = Priv.run("cmd appops get " + a[0] + " FINE_LOCATION READ_CLIPBOARD RUN_ANY_IN_BACKGROUND 2>/dev/null");
            boolean loc = out != null && out.indexOf("FINE_LOCATION: ignore") < 0 && out.indexOf("FINE_LOCATION: deny") < 0;
            boolean clip = out != null && out.indexOf("READ_CLIPBOARD: ignore") < 0 && out.indexOf("READ_CLIPBOARD: deny") < 0;
            boolean bg = out != null && out.indexOf("RUN_ANY_IN_BACKGROUND: ignore") < 0 && out.indexOf("RUN_ANY_IN_BACKGROUND: deny") < 0;
            sb.append("\u2022 ").append(a[1]).append(": loc=").append(loc ? "ALLOW" : "BLOCKED")
                    .append(" · clip=").append(clip ? "ALLOW" : "BLOCKED")
                    .append(" · bg=").append(bg ? "ALLOW" : "BLOCKED").append('\n');
        }
        return sb.toString().trim();
    }
}
