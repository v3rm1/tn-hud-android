package com.tokyonight.hud.live;

import android.app.Activity;
import android.app.Application;
import android.os.Bundle;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

/**
 * Slow frames, by screen, for Settings › Backup & about › Diagnostics. Every TN-HUD activity's window reports each
 * frame it actually draws (Android 7's frame metrics), so an idle
 * screen costs nothing. A frame over 50 ms (three missed vsyncs and more) counts as slow. Kept in memory for the
 * process's life; the screen is the activity, refined by Named (start's view, the app list).
 */
final class Jank {
    interface Named { String jankName(); }

    static final long SLOW_MS = 50;

    // ---- what held the main thread: while frames are drawn, and ten seconds on, an empty message is sent to it every 40 ms; one that
    //      isn't back after 80 has its stack read, once. Class and method names only, to the log (tag tnhud-stall) and Diagnostics
    static final long HELD_MS = 80, STEP_MS = 40, ON_MS = 10000;
    static final class Held { long n, sum, worst; }
    static final LinkedHashMap<String, Held> holds = new LinkedHashMap<String, Held>();
    private static volatile long sentAt, backAt; private static long lastFrame; private static boolean ticking; private static String who;
    private static android.os.Handler main;
    private static final Runnable back = new Runnable() { public void run() { backAt = android.os.SystemClock.uptimeMillis(); } };
    private static final Runnable tick = new Runnable() { public void run() {
        long now = android.os.SystemClock.uptimeMillis();
        if (backAt >= sentAt) {
            if (who != null) { long ms = backAt - sentAt; held(who, ms); android.util.Log.w("tnhud-stall", ms + " ms: " + who); who = null; }
            if (now - lastFrame > ON_MS) { ticking = false; return; }
            sentAt = now; main.post(back);
        } else if (who == null && now - sentAt > HELD_MS) who = culprit(android.os.Looper.getMainLooper().getThread().getStackTrace());
        handler.postDelayed(this, STEP_MS);
    } };
    /** a frame came: watched for a while (on the handler's thread) */
    private static void awake() {
        lastFrame = android.os.SystemClock.uptimeMillis(); if (ticking) return; ticking = true;
        if (main == null) main = new android.os.Handler(android.os.Looper.getMainLooper());
        sentAt = backAt = 0; handler.post(tick);
    }
    /** where the main thread was: what it was in, then TN-HUD's own methods on the way there, the innermost first (pure) */
    static String culprit(StackTraceElement[] s) {
        if (s == null || s.length == 0) return "?";
        StringBuilder b = new StringBuilder(); int n = 0;
        for (StackTraceElement e : s) {
            if (!e.getClassName().startsWith("com.tokyonight.") || n == 4) continue;
            b.append(n++ == 0 ? "" : " < ").append(e.getClassName().replaceAll("^.*\\.", "")).append('.').append(e.getMethodName()).append(':').append(e.getLineNumber());
        }
        String in = s[0].getClassName().replaceAll("^.*\\.", "") + "." + s[0].getMethodName();
        return n == 0 ? "Android: " + in : b + (s[0].getClassName().startsWith("com.tokyonight.") ? "" : " in " + in);
    }
    static synchronized void held(String by, long ms) {
        Held h = holds.get(by); if (h == null) { if (holds.size() >= 60) holds.remove(holds.keySet().iterator().next()); h = new Held(); holds.put(by, h); }
        h.n++; h.sum += ms; h.worst = Math.max(h.worst, ms);
    }
    /** the eight that held it longest in all */
    static synchronized String heldBy() {
        if (holds.isEmpty()) return "";
        ArrayList<Map.Entry<String, Held>> L = new ArrayList<Map.Entry<String, Held>>(holds.entrySet());
        java.util.Collections.sort(L, new java.util.Comparator<Map.Entry<String, Held>>() { public int compare(Map.Entry<String, Held> x, Map.Entry<String, Held> y) { return Long.compare(y.getValue().sum, x.getValue().sum); } });
        StringBuilder b = new StringBuilder("\nHeld up by (over " + HELD_MS + " ms)");
        for (int i = 0; i < L.size() && i < 8; i++) { Held h = L.get(i).getValue(); b.append("\n  ").append(h.n).append(" times, worst ").append(h.worst).append(" ms: ").append(L.get(i).getKey()); }
        return b.toString();
    }

    static final class Screen { long frames, slow, worstMs, lastSlowAt; }

    static final LinkedHashMap<String, Screen> seen = new LinkedHashMap<String, Screen>();
    static boolean installed;

    /** once per process: every activity's window from its first resume on */
    static void install(Application app) {
        if (installed || android.os.Build.VERSION.SDK_INT < 24) return;
        installed = true;
        app.registerActivityLifecycleCallbacks(new Application.ActivityLifecycleCallbacks() {
            public void onActivityCreated(Activity a, Bundle b) { }
            public void onActivityStarted(Activity a) { }
            public void onActivityResumed(Activity a) { watch(a); }
            public void onActivityPaused(Activity a) { }
            public void onActivityStopped(Activity a) { }
            public void onActivitySaveInstanceState(Activity a, Bundle b) { }
            public void onActivityDestroyed(Activity a) { }
        });
    }

    static final java.util.WeakHashMap<Activity, Boolean> watched = new java.util.WeakHashMap<Activity, Boolean>();
    static android.os.Handler handler;

    static void watch(final Activity a) {
        if (watched.containsKey(a)) return;
        watched.put(a, true);
        try {
            if (handler == null) {
                android.os.HandlerThread ht = new android.os.HandlerThread("tnhud-frames", android.os.Process.THREAD_PRIORITY_BACKGROUND);
                ht.start();
                handler = new android.os.Handler(ht.getLooper());
            }
            final java.lang.ref.WeakReference<Activity> ref = new java.lang.ref.WeakReference<Activity>(a);
            a.getWindow().addOnFrameMetricsAvailableListener(new android.view.Window.OnFrameMetricsAvailableListener() {   // every frame: no reflection
                public void onFrameMetricsAvailable(android.view.Window w, android.view.FrameMetrics fm, int dropped) {
                    awake(); Activity act = ref.get();
                    if (act != null) frame(name(act), fm.getMetric(android.view.FrameMetrics.TOTAL_DURATION) / 1000000L);
                }
            }, handler);
        } catch (Throwable ignored) { }
    }

    static String name(Activity a) {
        if (a instanceof Named) { try { String n = ((Named) a).jankName(); if (n != null) return n; } catch (Throwable ignored) { } }
        String s = a.getClass().getSimpleName();
        if (s.equals("SetWallpaper")) return "settings";
        if (s.endsWith("Act")) s = s.substring(0, s.length() - 3);
        return s.toLowerCase(Locale.ROOT);
    }

    static synchronized void frame(String screen, long ms) {
        Screen s = seen.get(screen);
        if (s == null) { s = new Screen(); seen.put(screen, s); }
        s.frames++;
        if (ms > SLOW_MS) { s.slow++; s.lastSlowAt = System.currentTimeMillis(); }
        if (ms > s.worstMs) s.worstMs = ms;
    }

    /** the Diagnostics lines: the screens with the most slow frames first */
    static synchronized String report() {
        if (android.os.Build.VERSION.SDK_INT < 24) return "Slow frames  needs Android 7";
        if (seen.isEmpty()) return "Slow frames  none counted yet";
        ArrayList<Map.Entry<String, Screen>> L = new ArrayList<Map.Entry<String, Screen>>(seen.entrySet());
        java.util.Collections.sort(L, new java.util.Comparator<Map.Entry<String, Screen>>() {
            public int compare(Map.Entry<String, Screen> x, Map.Entry<String, Screen> y) { return Long.compare(y.getValue().slow, x.getValue().slow); }
        });
        StringBuilder b = new StringBuilder("Slow frames (over " + SLOW_MS + " ms, since TN-HUD started)");
        long now = System.currentTimeMillis();
        for (Map.Entry<String, Screen> e : L) {
            Screen s = e.getValue();
            b.append("\n  ").append(String.format(Locale.US, "%-14s", e.getKey())).append(s.slow).append(" of ").append(s.frames)
                    .append(String.format(Locale.US, " (%.1f %%)", 100f * s.slow / Math.max(1, s.frames))).append(" · worst ").append(s.worstMs).append(" ms");
            if (s.lastSlowAt > 0) b.append(" · last ").append(Math.max(0, (now - s.lastSlowAt) / 60000)).append(" min ago");
        }
        return b + heldBy();
    }

    /** the home's frames ("start: <view>" screens together): {frames, slow, worst ms} */
    static synchronized long[] home() {
        long[] h = new long[3];
        for (Map.Entry<String, Screen> e : seen.entrySet()) if (e.getKey().startsWith("start")) {
            h[0] += e.getValue().frames; h[1] += e.getValue().slow; h[2] = Math.max(h[2], e.getValue().worstMs);
        }
        return h;
    }
}
