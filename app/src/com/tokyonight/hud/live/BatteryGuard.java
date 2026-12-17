package com.tokyonight.hud.live;

import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.BatteryManager;
import android.os.Build;
import android.provider.Settings;

import java.util.Locale;

/**
 * Battery Guard & Charging Telemetry (Samsung One UI 6.1–8 / S24 Ultra):
 *   - Live wattage (V * I) and battery temperature telemetry.
 *   - 1-tap Shizuku toggle between Samsung 80% Max Battery Protection and 100% Full (trip charge).
 *   - Charging thermal guardrail: alerts if charging temperature exceeds 39.0 C (15-min cooldown).
 */
final class BatteryGuard {
    private BatteryGuard() { }

    static final String PREF_THERMAL = "battThermalGuard";
    static final float THERMAL_WARN_C = 39.0f;
    private static final long THERMAL_COOLDOWN_MS = 15L * 60_000L;
    private static long lastThermalAlertAt;

    static final class Telemetry {
        int level = -1;
        int mv;
        float tempC = Float.NaN;
        float watts = Float.NaN;
        boolean charging;
        String plug = "On battery";
    }

    static Telemetry read(Context c) {
        Telemetry t = new Telemetry();
        try {
            Intent b = c.registerReceiver(null, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
            if (b == null) return t;
            int lv = b.getIntExtra(BatteryManager.EXTRA_LEVEL, -1);
            int sc = Math.max(1, b.getIntExtra(BatteryManager.EXTRA_SCALE, 100));
            if (lv >= 0) t.level = Math.round(lv * 100f / sc);
            t.mv = b.getIntExtra(BatteryManager.EXTRA_VOLTAGE, 0);
            int temp10 = b.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, -1);
            if (temp10 > 0) t.tempC = temp10 / 10f;
            int pl = b.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0);
            int st = b.getIntExtra(BatteryManager.EXTRA_STATUS, -1);
            t.charging = pl != 0 || st == BatteryManager.BATTERY_STATUS_CHARGING || st == BatteryManager.BATTERY_STATUS_FULL;
            t.plug = pl == BatteryManager.BATTERY_PLUGGED_AC ? "AC"
                    : pl == BatteryManager.BATTERY_PLUGGED_USB ? "USB"
                    : pl == BatteryManager.BATTERY_PLUGGED_WIRELESS ? "Wireless" : "Battery";
            BatteryManager bm = (BatteryManager) c.getSystemService(Context.BATTERY_SERVICE);
            if (bm != null && t.mv > 0) {
                int cur = bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CURRENT_NOW);
                if (cur != Integer.MIN_VALUE && cur != 0) {
                    float ma = Math.abs(cur) > 20000 ? cur / 1000f : cur;
                    t.watts = (t.mv / 1000f) * (ma / 1000f);
                }
            }
        } catch (Throwable ignored) { }
        return t;
    }

    /** True when Samsung 80% / Max Battery Protection is enabled */
    static boolean isProtect80(Context c) {
        try {
            int p = Settings.Global.getInt(c.getContentResolver(), "protect_battery", -1);
            if (p > 0) return true;
            int m = Settings.Global.getInt(c.getContentResolver(), "battery_protection_mode", -1);
            if (m > 0) return true;
        } catch (Throwable ignored) { }
        return false;
    }

    /** 1-tap Shizuku toggle between 80% Protect and 100% Full (trip charge) */
    static String toggleProtect80(Context c) {
        if (!Priv.ready()) return "Battery Protect toggle needs Shizuku running";
        boolean next80 = !isProtect80(c);
        // Samsung One UI 6.1–8: protect_battery=1 & battery_protection_mode=3 (Maximum 80%); 0/0 = Off (100% Full)
        String cmd = next80
                ? "settings put global protect_battery 1 && settings put global battery_protection_mode 3"
                : "settings put global protect_battery 0 && settings put global battery_protection_mode 0";
        Priv.run(cmd);
        return next80 ? "Battery Protect: 80% CAP" : "Battery Protect: 100% FULL (trip charge)";
    }

    static String summary(Context c) {
        Telemetry t = read(c);
        boolean cap80 = isProtect80(c);
        StringBuilder sb = new StringBuilder();
        sb.append(cap80 ? "80% CAP" : "100% FULL");
        if (t.charging && !Float.isNaN(t.watts)) {
            sb.append(" \u00b7 ").append(String.format(Locale.US, "%.1fW %s", Math.abs(t.watts), t.plug));
        } else if (t.level >= 0) {
            sb.append(" \u00b7 ").append(t.level).append('%');
        }
        if (!Float.isNaN(t.tempC)) {
            sb.append(" \u00b7 ").append(String.format(Locale.US, "%.1f\u00b0C", t.tempC));
        }
        return sb.toString();
    }

    /** Called on ACTION_BATTERY_CHANGED: alerts when charging temperature >= 39.0 C (15-min cooldown) */
    static void checkThermal(Context c, Intent bi) {
        if (bi == null || !Prefs.of(c).getBoolean(PREF_THERMAL, true)) return;
        int pl = bi.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0);
        if (pl == 0) return;
        int temp10 = bi.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, -1);
        float tempC = temp10 > 0 ? temp10 / 10f : 0f;
        if (tempC < THERMAL_WARN_C) return;
        long now = System.currentTimeMillis();
        if (now - lastThermalAlertAt < THERMAL_COOLDOWN_MS) return;
        lastThermalAlertAt = now;
        try {
            NotificationManager nm = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
            if (nm == null) return;
            String ch = "tnhud_thermal";
            if (Build.VERSION.SDK_INT >= 26 && nm.getNotificationChannel(ch) == null) {
                nm.createNotificationChannel(new NotificationChannel(ch, "Thermal guard", NotificationManager.IMPORTANCE_HIGH));
            }
            int ic = c.getResources().getIdentifier("ic_stat", "drawable", c.getPackageName());
            if (ic == 0) ic = android.R.drawable.stat_sys_warning;
            android.app.Notification.Builder nb = Build.VERSION.SDK_INT >= 26
                    ? new android.app.Notification.Builder(c, ch)
                    : new android.app.Notification.Builder(c);
            nb.setSmallIcon(ic)
              .setContentTitle(String.format(Locale.US, "Battery warm: %.1f\u00b0C while charging", tempC))
              .setContentText("Consider pausing fast charge or removing case to protect cell health.")
              .setAutoCancel(true);
            nm.notify(9439, nb.build());
        } catch (Throwable ignored) { }
    }
}
