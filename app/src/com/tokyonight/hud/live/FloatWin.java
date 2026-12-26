package com.tokyonight.hud.live;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;

/**
 * Floating Window Launcher: opens any app directly in a freeform floating window via Shizuku
 * (`am start --windowingMode 5 -n <pkg>/<cls>`), with ActivityOptions reflection fallback.
 */
final class FloatWin {
    private FloatWin() { }

    static String open(final Context c, ComponentName cn, String label) {
        if (cn == null) return "App not found";
        final String comp = cn.flattenToShortString();
        if (Priv.ready()) {
            Bg.thread(new Runnable() { public void run() {
                Priv.run("am start --windowingMode 5 -n " + comp + " 2>&1");
            } }).start();
            return "Floating " + (label == null || label.isEmpty() ? cn.getPackageName() : label);
        }
        try {
            Intent i = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER).setComponent(cn).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            android.app.ActivityOptions ao = android.app.ActivityOptions.makeBasic();
            try { android.app.ActivityOptions.class.getMethod("setLaunchWindowingMode", int.class).invoke(ao, 5); } catch (Throwable ignored) { }
            c.startActivity(i, ao.toBundle());
            return "Floating " + (label == null ? "" : label);
        } catch (Throwable t) {
            return "Floating needs Shizuku running";
        }
    }

    static String openByName(HudLauncher l, String query) {
        if (l == null || query == null || query.trim().isEmpty()) return "Usage: float <app>";
        String q = query.trim().toLowerCase(java.util.Locale.ROOT);
        HudLauncher.App best = null;
        for (HudLauncher.App a : l.apps) if (a.pin == null) {
            String lb = a.label.toLowerCase(java.util.Locale.ROOT);
            if (lb.equals(q)) { best = a; break; }
            if (best == null && lb.startsWith(q)) best = a;
        }
        if (best == null) for (HudLauncher.App a : l.apps) if (a.pin == null) {
            if (a.label.toLowerCase(java.util.Locale.ROOT).contains(q)) { best = a; break; }
        }
        if (best == null) return "No app matching " + query;
        return open(l, best.cn, best.label);
    }
}
