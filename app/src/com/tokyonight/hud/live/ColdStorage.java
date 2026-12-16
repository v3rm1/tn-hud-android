package com.tokyonight.hud.live;

import android.content.Context;
import android.content.Intent;
import android.os.Handler;
import android.os.Looper;

import java.util.ArrayList;

/**
 * Shizuku Cold-Storage App Freezer:
 *   - Quarantine rarely used battery-hog apps (airlines, banking, shopping) with `pm disable-user --user 0 <pkg>`
 *   - Tapping an app in Cold Storage unfreezes (`pm enable`), launches it, and auto-re-freezes after 10 minutes
 */
final class ColdStorage {
    private ColdStorage() { }

    static final String PREF = "coldStorageApps";

    /** Returns {pkg, label} list of quarantined apps */
    static ArrayList<String[]> list(Context c) {
        ArrayList<String[]> out = new ArrayList<String[]>();
        String raw = Prefs.of(c).getString(PREF, "");
        for (String ln : raw.split("\n")) {
            int sep = ln.indexOf('|');
            if (sep <= 0) continue;
            String pkg = ln.substring(0, sep).trim(), lbl = ln.substring(sep + 1).trim();
            if (!pkg.isEmpty() && PrivacyShield.SAFE_PKG.matcher(pkg).matches()) {
                out.add(new String[]{pkg, lbl.isEmpty() ? pkg : lbl});
            }
        }
        return out;
    }

    static String addAndFreeze(Context c, String pkg, String label) {
        if (!Priv.ready()) return "Cold Storage needs Shizuku running.";
        if (pkg == null || !PrivacyShield.SAFE_PKG.matcher(pkg).matches() || !NetCut.safe(pkg)) return "Cannot freeze system package.";
        String raw = Prefs.of(c).getString(PREF, "");
        String clean = (label == null || label.trim().isEmpty() ? pkg : label.trim()).replace('|', ' ').replace('\n', ' ');
        if (raw.indexOf(pkg + "|") < 0) {
            Prefs.of(c).edit().putString(PREF, (raw.isEmpty() ? "" : raw + "\n") + pkg + "|" + clean).apply();
        }
        Priv.runAsync("pm disable-user --user 0 " + pkg, null);
        return "Frozen in Cold Storage: " + clean;
    }

    static String removeAndThaw(Context c, String pkg, String label) {
        if (pkg == null || !PrivacyShield.SAFE_PKG.matcher(pkg).matches()) return "Invalid package.";
        StringBuilder sb = new StringBuilder();
        for (String[] a : list(c)) {
            if (pkg.equals(a[0])) continue;
            if (sb.length() > 0) sb.append('\n');
            sb.append(a[0]).append('|').append(a[1]);
        }
        Prefs.of(c).edit().putString(PREF, sb.toString()).apply();
        if (Priv.ready()) Priv.runAsync("pm enable " + pkg, null);
        return "Removed & unfrozen: " + label;
    }

    /** Temporarily unfreezes, launches the app, and schedules an auto-re-freeze after 10 minutes */
    static void launchThawed(final Context c, final String pkg, final String label) {
        if (!Priv.ready()) { Metro.toast(c, "Needs Shizuku to thaw " + label); return; }
        if (pkg == null || !PrivacyShield.SAFE_PKG.matcher(pkg).matches()) return;
        Metro.toast(c, "Thawing " + label + " (auto-refreezes in 10m)\u2026");
        new Thread(new Runnable() {
            public void run() {
                Priv.run("pm enable " + pkg);
                new Handler(Looper.getMainLooper()).postDelayed(new Runnable() {
                    public void run() {
                        try {
                            Intent i = c.getPackageManager().getLaunchIntentForPackage(pkg);
                            if (i != null) { i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK); c.startActivity(i); }
                            else Metro.toast(c, "Could not launch " + label);
                        } catch (Throwable ignored) { }
                    }
                }, 350L);
                new Handler(Looper.getMainLooper()).postDelayed(new Runnable() {
                    public void run() {
                        if (!Priv.ready()) return;
                        boolean stillIn = false;
                        for (String[] a : list(c)) if (pkg.equals(a[0])) { stillIn = true; break; }
                        if (stillIn) {
                            Priv.runAsync("am force-stop " + pkg + "; pm disable-user --user 0 " + pkg, null);
                            Metro.toast(c, "Cold Storage re-froze " + label);
                        }
                    }
                }, 10 * 60_000L);
            }
        }, "cold-thaw").start();
    }
}
