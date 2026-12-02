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
 * frame it actually draws (Android 7's frame metrics, reached by reflection: compiled against android-23), so an idle
 * screen costs nothing. A frame over 50 ms (three missed vsyncs and more) counts as slow. Kept in memory for the
 * process's life; the screen is the activity, refined by Named (start's pivot, the app list).
 */
final class Jank {
    interface Named { String jankName(); }

    static final long SLOW_MS = 50;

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
                android.os.HandlerThread ht = new android.os.HandlerThread("tnhud-frames", android.os.Process.THREAD_PRIORITY_LOWEST);
                ht.start();
                handler = new android.os.Handler(ht.getLooper());
            }
            final Class<?> li = Class.forName("android.view.Window$OnFrameMetricsAvailableListener");
            final Class<?> fm = Class.forName("android.view.FrameMetrics");
            final java.lang.reflect.Method total = fm.getMethod("getMetric", int.class);
            final java.lang.ref.WeakReference<Activity> ref = new java.lang.ref.WeakReference<Activity>(a);
            Object l = java.lang.reflect.Proxy.newProxyInstance(li.getClassLoader(), new Class<?>[]{li}, new java.lang.reflect.InvocationHandler() {
                public Object invoke(Object proxy, java.lang.reflect.Method m, Object[] args) {
                    if (!"onFrameMetricsAvailable".equals(m.getName())) return "equals".equals(m.getName()) ? proxy == args[0] : "hashCode".equals(m.getName()) ? System.identityHashCode(proxy) : null;
                    try {
                        long ns = (Long) total.invoke(args[1], 8);         // FrameMetrics.TOTAL_DURATION
                        Activity act = ref.get();
                        if (act != null) frame(name(act), ns / 1000000L);
                    } catch (Throwable ignored) { }
                    return null;
                }
            });
            android.view.Window.class.getMethod("addOnFrameMetricsAvailableListener", li, android.os.Handler.class).invoke(a.getWindow(), l, handler);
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
        return b.toString();
    }

    static synchronized void reset() { seen.clear(); }
}
