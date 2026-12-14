package com.tokyonight.hud.live;

import android.content.Context;
import android.content.SharedPreferences;
import android.provider.Settings;

/**
 * Shizuku One-Tap Travel Mode: flips Private DNS OFF (captive portals), drops display to 60 Hz,
 * and enables Battery Saver; toggling off restores previous DNS mode, 120 Hz, and Battery Saver off.
 */
final class TravelMode {
    private TravelMode() { }

    static boolean active(Context c) { return Prefs.bool(c, "trvOn", false); }

    static String shellCommand(boolean enable, String restoreDns) {
        if (enable) {
            return "settings put global private_dns_mode off"
                    + " && settings put system peak_refresh_rate 60.0"
                    + " && settings put system min_refresh_rate 60.0"
                    + " && settings put global low_power 1";
        }
        String dns = restoreDns == null || restoreDns.isEmpty() ? "opportunistic" : restoreDns;
        return "settings put global private_dns_mode " + dns
                + " && settings put system peak_refresh_rate 120.0"
                + " && settings put system min_refresh_rate 24.0"
                + " && settings put global low_power 0";
    }

    static String toggle(Context c) {
        if (!Priv.ready()) return "Needs Shizuku for Travel Mode.";
        SharedPreferences sp = Prefs.of(c);
        boolean next = !active(c);
        if (next) {
            String prevDns = "opportunistic";
            try {
                String cur = Settings.Global.getString(c.getContentResolver(), "private_dns_mode");
                if (cur != null && !cur.isEmpty() && !"off".equals(cur)) prevDns = cur;
            } catch (Throwable ignored) { }
            sp.edit().putBoolean("trvOn", true).putString("trvPrevDns", prevDns).apply();
            Priv.runAsync(shellCommand(true, prevDns), null);
            return "Travel mode ON (DNS off \u00b7 60 Hz \u00b7 Battery Saver)";
        } else {
            String prevDns = Prefs.str(sp, "trvPrevDns", "opportunistic");
            sp.edit().putBoolean("trvOn", false).apply();
            Priv.runAsync(shellCommand(false, prevDns), null);
            return "Travel mode OFF (restored DNS \u00b7 120 Hz \u00b7 Saver off)";
        }
    }
}
