package com.tokyonight.hud.live;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.PowerManager;

import java.util.ArrayList;
import java.util.Locale;

/**
 * Whether TN-HUD's background work still runs, and how fast the home is.
 *
 *   jobs    Samsung's battery manager can stop an app's background work without a word, and then the alerts, the
 *           security scans and the Termux checks just stop. Each records when it last ran (AlertJob: hjAlertAt; the
 *           Guard scan: gdScanAt; the Termux checks: gdTxAt); one overdue by more than twice its interval (at least an
 *           hour) is stalled. Whether TN-HUD is exempt from battery optimisation is read too, with a one-tap request.
 *   speed   the home's cold start (the launcher's onCreate to the home's first frame) beside Jank's slow frames for
 *           the home.
 * Both appear in OPS (jobs only when something is wrong), on Settings › Security and in Diagnostics.
 */
final class Jobs {
    private Jobs() { }

    static void ran(Context c, String key) { Prefs.of(c).edit().putLong(key, System.currentTimeMillis()).apply(); }

    static boolean exempt(Context c) {
        try { return ((PowerManager) c.getSystemService(Context.POWER_SERVICE)).isIgnoringBatteryOptimizations(c.getPackageName()); }
        catch (Throwable t) { return true; }
    }

    /** {name, last run, interval} for each background job that should be running */
    static ArrayList<Object[]> jobs(Context c) {
        SharedPreferences sp = Prefs.of(c);
        ArrayList<Object[]> L = new ArrayList<Object[]>();
        L.add(new Object[]{"alerts and nudges", sp.getLong("hjAlertAt", 0), 15 * 60000L});
        L.add(new Object[]{"security scan", sp.getLong("gdScanAt", 0), 6 * 3600000L});
        if (sp.getBoolean("gdTermux", false) && Termux.installed(c)) L.add(new Object[]{"Termux checks", sp.getLong("gdTxAt", 0), 6 * 3600000L});
        return L;
    }

    static boolean stalled(Object[] j) {
        long at = (Long) j[1], every = (Long) j[2];
        return at > 0 && System.currentTimeMillis() - at > Math.max(2 * every, 3600000L);   // AlertJob also waits for a network
    }

    /** one line per job ("security scan  2 h ago"), stalled ones marked, and the exemption */
    static ArrayList<String> lines(Context c) {
        ArrayList<String> out = new ArrayList<String>();
        long now = System.currentTimeMillis();
        for (Object[] j : jobs(c)) {
            long at = (Long) j[1];
            out.add(j[0] + "  " + (at == 0 ? "not run yet" : Ops.dur(now - at) + " ago") + (stalled(j) ? "  STALLED" : ""));
        }
        out.add(exempt(c) ? "battery optimisation  exempt" : "battery optimisation  on: Android may stop the jobs");
        return out;
    }

    static int stalledCount(Context c) { int n = 0; for (Object[] j : jobs(c)) if (stalled(j)) n++; return n; }

    /** ask Android to exempt TN-HUD from battery optimisation (one tap on the system's dialog) */
    static void askExempt(Activity a) {
        try { a.startActivity(new Intent(android.provider.Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, android.net.Uri.parse("package:" + a.getPackageName()))); }
        catch (Throwable t) { try { a.startActivity(new Intent(android.provider.Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)); } catch (Throwable ignored) { } }
    }

    /** the OPS row for the jobs: only when one has stalled or the exemption is missing */
    static HomeData.Row row(final Context c, final MetroStart ms) {
        int n = stalledCount(c); boolean ex = exempt(c);
        if (n == 0 && ex) return null;
        HomeData.Row r = new HomeData.Row("jobs");
        r.value = n > 0 ? n + " background job" + (n == 1 ? "" : "s") + " stalled" : "battery optimisation on";
        r.col = n > 0 ? HomeData.RED : HomeData.ORANGE; r.alert = n > 0;
        for (String s : lines(c)) r.detail.add(new Object[]{s, null});
        if (!ex) r.detail.add(new Object[]{"exempt TN-HUD from battery optimisation", new Runnable() { public void run() { if (ms != null) askExempt(ms.l); } }});
        return r;
    }

    // ---------------------------------------------------------------- speed

    static long createdAt, coldMs = -1;                     // uptime at the launcher's onCreate; how long to the first home frame

    static void created(Activity a) {
        createdAt = android.os.SystemClock.uptimeMillis(); coldMs = -1;
        final android.view.View d = a.getWindow().getDecorView();
        final android.view.ViewTreeObserver.OnDrawListener[] l = new android.view.ViewTreeObserver.OnDrawListener[1];
        l[0] = new android.view.ViewTreeObserver.OnDrawListener() { public void onDraw() {
            firstFrame();
            d.post(new Runnable() { public void run() { d.getViewTreeObserver().removeOnDrawListener(l[0]); } });   // not during the draw
        } };
        d.getViewTreeObserver().addOnDrawListener(l[0]);
    }

    static void firstFrame() { if (coldMs < 0 && createdAt > 0) coldMs = android.os.SystemClock.uptimeMillis() - createdAt; }

    static String cold() { return coldMs < 0 ? "Cold start   not measured yet" : "Cold start   " + coldMs + " ms to the home's first frame"; }

    /** the OPS speed row: the cold start, and the home's slow frames from Jank */
    static HomeData.Row speedRow() {
        HomeData.Row r = new HomeData.Row("speed");
        long[] h = Jank.home();
        r.value = coldMs < 0 ? "measuring" : "start " + coldMs + " ms";
        r.right = h[0] > 0 ? String.format(Locale.ROOT, "%.1f %% slow", 100f * h[1] / h[0]) : "";
        r.col = coldMs > 1500 || (h[0] > 0 && h[1] * 20 > h[0]) ? HomeData.ORANGE : Metro.TEXT;
        r.detail.add(new Object[]{h[0] == 0 ? "no frames counted yet" : h[1] + " of " + h[0] + " home frames over " + Jank.SLOW_MS + " ms, slowest " + h[2] + " ms", null});
        return r;
    }
}
