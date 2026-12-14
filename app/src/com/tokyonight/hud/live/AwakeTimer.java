package com.tokyonight.hud.live;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;

import java.util.Locale;

/**
 * Timed Stay-Awake toggle via Shizuku: bumps screen_off_timeout (e.g. 10m or 30m for recipes,
 * papers, or boarding passes) and automatically restores the user's normal timeout when done.
 */
final class AwakeTimer {
    private AwakeTimer() { }

    private static Handler h;
    private static Runnable restoreRun;

    static boolean active(Context c) { return Prefs.lng(c, "awUntil", 0) > System.currentTimeMillis(); }

    static long until(Context c) { return Prefs.lng(c, "awUntil", 0); }

    static int parseMinutes(String arg) {
        if (arg == null || arg.trim().isEmpty()) return 10;
        String s = arg.trim().toLowerCase(Locale.ROOT).replace("min", "").replace("m", "").trim();
        try { return Math.max(2, Math.min(60, Integer.parseInt(s))); } catch (NumberFormatException e) { return -1; }
    }

    static String start(Context c0, int minutes) {
        if (!Priv.ready()) return "Needs Shizuku to change screen timeout.";
        final Context c = c0.getApplicationContext();
        SharedPreferences sp = Prefs.of(c);
        if (!active(c)) {
            int prev = 60000;
            try { prev = Settings.System.getInt(c.getContentResolver(), Settings.System.SCREEN_OFF_TIMEOUT, 60000); } catch (Throwable ignored) { }
            sp.edit().putInt("awPrevMs", Math.max(15000, prev)).apply();
        }
        long durMs = minutes * 60000L;
        long end = System.currentTimeMillis() + durMs;
        sp.edit().putLong("awUntil", end).apply();
        Priv.runAsync("settings put system screen_off_timeout " + durMs, null);
        if (h == null) h = new Handler(Looper.getMainLooper());
        if (restoreRun != null) h.removeCallbacks(restoreRun);
        restoreRun = new Runnable() { public void run() { stop(c); } };
        h.postDelayed(restoreRun, durMs);
        return "Screen stays awake for " + minutes + " min (until " + Day.hm(end) + ")";
    }

    static String stop(Context c) {
        SharedPreferences sp = Prefs.of(c);
        int prev = Prefs.num(sp, "awPrevMs", 60000);
        sp.edit().remove("awUntil").apply();
        if (h != null && restoreRun != null) h.removeCallbacks(restoreRun);
        if (Priv.ready()) Priv.runAsync("settings put system screen_off_timeout " + prev, null);
        return "Screen timeout restored (" + (prev / 1000) + "s)";
    }

    static String dock(Context c, String arg) {
        String a = arg == null ? "" : arg.trim().toLowerCase(Locale.ROOT);
        if ("off".equals(a) || "stop".equals(a)) return stop(c);
        int m = parseMinutes(a);
        if (m < 0) return "Usage: awake 10m | awake 30m | awake off";
        return start(c, m);
    }
}
