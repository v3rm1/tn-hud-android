package com.tokyonight.hud.live;

import android.app.admin.DeviceAdminReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;

/**
 * Breach log (pref lkBreach): a device admin that only watches logins. Each failed PIN, pattern or password attempt
 * is counted (brN, last at brAt) and shown on the lock screen; the next successful unlock hands the count to start
 * (brPendN, brPendAt), which shows it once as a red data shard. Fingerprint and face misses never reach this callback.
 * Activate in Settings, or over adb: dpm set-active-admin com.tokyonight.hud.live/.BreachAdmin
 */
public final class BreachAdmin extends DeviceAdminReceiver {
    static SharedPreferences sp(Context c) { return Prefs.of(c); }

    static android.content.ComponentName name(Context c) { return new android.content.ComponentName(c, BreachAdmin.class); }

    static boolean active(Context c) {
        try { return ((android.app.admin.DevicePolicyManager) c.getSystemService(Context.DEVICE_POLICY_SERVICE)).isAdminActive(name(c)); }
        catch (Throwable t) { return false; }
    }

    @Override public void onEnabled(Context c, Intent i) { sp(c).edit().putBoolean("lkBreach", true).apply(); }      // also when set over adb

    @Override public void onDisabled(Context c, Intent i) { sp(c).edit().putBoolean("lkBreach", false).remove("brN").remove("brPendN").apply(); }

    @Override public void onPasswordFailed(Context c, Intent i) {
        SharedPreferences p = sp(c);
        if (!p.getBoolean("lkBreach", true)) return;
        p.edit().putInt("brN", p.getInt("brN", 0) + 1).putLong("brAt", System.currentTimeMillis()).apply();
        Incidents.log(c, "FAILED UNLOCK", "attempt " + p.getInt("brN", 1));
        MetroLock.kickNow();
    }

    @Override public void onPasswordSucceeded(Context c, Intent i) {
        SharedPreferences p = sp(c);
        int n = p.getInt("brN", 0);
        if (n == 0) return;
        p.edit().putInt("brPendN", n).putLong("brPendAt", p.getLong("brAt", 0)).putInt("brN", 0).apply();
    }
}
