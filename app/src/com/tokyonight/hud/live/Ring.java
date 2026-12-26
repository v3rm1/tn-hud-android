package com.tokyonight.hud.live;

import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;

/**
 * A call or an alarm of another app brings its own screen. Android opens it by itself only while the phone is locked or its screen is off;
 * in use it shows a pop-up instead, and with "Notification pop-ups" taken over there is none, so a WhatsApp call rang without anything to
 * answer it on. TN-HUD Link passes such a notification on and its screen is opened here; should it not come, a card stands in for it,
 * whatever else holds cards back. opens() is pure (RingTest).
 */
final class Ring {
    private Ring() { }

    /** whether TN-HUD has to open it: not while Android's pop-ups are on or the screen is off, and on the lock only when the app may not open its screen itself */
    static boolean opens(boolean popUps, boolean awake, boolean locked, boolean denied) { return !popUps && awake && (!locked || denied); }

    static void on(final ShadeService s, final Intent i) {
        android.app.KeyguardManager km = (android.app.KeyguardManager) s.getSystemService(Context.KEYGUARD_SERVICE); android.os.PowerManager pm = (android.os.PowerManager) s.getSystemService(Context.POWER_SERVICE);
        boolean ups = android.provider.Settings.Global.getInt(s.getContentResolver(), "heads_up_notifications_enabled", 1) != 0; if (!opens(ups, pm == null || pm.isInteractive(), km != null && km.isKeyguardLocked(), i.getBooleanExtra("denied", false))) return;
        PendingIntent pi = i.getParcelableExtra("intent"); boolean sent = false; try { if (pi != null) { Shade.sendPending(s, pi); sent = true; } } catch (Exception e) { Incidents.fail(s, "call screen", e); }
        final String key = i.getStringExtra("key"), pkg = i.getStringExtra("pkg"); s.hh.postDelayed(new Runnable() { public void run() { if (Options.index(key) >= 0 && !front(s, pkg)) s.pop(i, true); } }, sent ? 1500 : 0);
    }

    private static boolean front(ShadeService s, String pkg) { android.view.accessibility.AccessibilityNodeInfo r = s.getRootInActiveWindow(); return r != null && pkg != null && pkg.contentEquals(r.getPackageName() == null ? "" : r.getPackageName()); }
}
