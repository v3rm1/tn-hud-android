package com.tokyonight.hud.live;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;

/**
 * Focus Distraction Shield: while FocusTimer or DEEP WORK mode is active, intercepts doomscroll
 * apps with a calm pure-#000000 chamfered overlay (BACK TO WORK + optional 5M PASS) and logs
 * blocked distraction attempts for the session telemetry.
 */
final class FocusShield {
    private FocusShield() { }

    private static volatile long lastShownAt;

    static boolean active(Context c) {
        if (c == null) return false;
        return FocusTimer.running(c) || "DEEP WORK".equals(ModeEngine.active(c));
    }

    static boolean isDistraction(String pkg) {
        if (pkg == null || pkg.isEmpty()) return false;
        return AppCap.isDefaultDoomscroll(pkg)
                || "com.twitter.android".equals(pkg)
                || "com.zhiliaoapp.musically".equals(pkg);
    }

    static boolean shouldBlock(Context c, String pkg) {
        if (!active(c) || !isDistraction(pkg)) return false;
        long passUntil = Prefs.lng(Prefs.of(c), "fsPassUntil", 0L);
        return System.currentTimeMillis() >= passUntil;
    }

    static int blockedToday(Context c) {
        if (c == null) return 0;
        SharedPreferences sp = Prefs.of(c);
        if (!Vault.today().equals(sp.getString("fsDay", ""))) return 0;
        return Prefs.num(sp, "fsCount", 0);
    }

    static void recordBlock(Context c) {
        if (c == null) return;
        SharedPreferences sp = Prefs.of(c);
        String today = Vault.today();
        int n = today.equals(sp.getString("fsDay", "")) ? Prefs.num(sp, "fsCount", 0) + 1 : 1;
        sp.edit().putString("fsDay", today).putInt("fsCount", n).apply();
    }

    static void grantPass(Context c, int minutes) {
        if (c == null) return;
        Prefs.of(c).edit().putLong("fsPassUntil", System.currentTimeMillis() + minutes * 60_000L).apply();
    }

    /** intercepts a foreground distraction app (rate-limited to avoid loops) */
    static void intercept(final Context c, final String pkg) {
        if (c == null || !shouldBlock(c, pkg)) return;
        long now = System.currentTimeMillis();
        if (now - lastShownAt < 3500L) return;
        lastShownAt = now;
        recordBlock(c);

        String rem = FocusTimer.running(c)
                ? Math.max(1, (FocusTimer.until(c) - now + 30000L) / 60000L) + " min remaining"
                : "DEEP WORK mode active";
        int n = blockedToday(c);
        String msg = rem + "  \u00b7  " + n + (n == 1 ? " distraction" : " distractions") + " shielded today.\n\nStay on the thread you started.";
        new Glass(c, true, null).message("Focus Shield", msg, new String[]{"5m pass", "Back to work"}, new Glass.Pick() {
            public void on(int w) {
                if (w == 0) {
                    grantPass(c, 5);
                    Metro.toast(c, "5-minute pass granted");
                } else {
                    try {
                        Intent home = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                        c.startActivity(home);
                    } catch (Throwable ignored) { }
                }
            }
        }).show();
    }
}
