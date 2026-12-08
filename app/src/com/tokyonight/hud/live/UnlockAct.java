package com.tokyonight.hud.live;

import android.app.Activity;
import android.app.KeyguardManager;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;

/**
 * Invisible trampoline for actions started from the Metro lock screen (a tapped notification, the weather app):
 * it shows over the keyguard, asks Android to bring up the unlock prompt, and runs the action once the phone is
 * unlocked (USER_PRESENT), then finishes. If the user backs out of the prompt, it gives up after a minute.
 */
public class UnlockAct extends Activity {
    static Runnable pending;
    static long pendingAt;

    static void run(Context c, Runnable r) {
        KeyguardManager km = (KeyguardManager) c.getSystemService(Context.KEYGUARD_SERVICE);
        if (km == null || !km.isKeyguardLocked()) { r.run(); return; }
        pending = r; pendingAt = android.os.SystemClock.uptimeMillis();
        try { c.startActivity(new Intent(c, UnlockAct.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_NO_ANIMATION)); }
        catch (Throwable t) { pending = null; }
    }

    final Handler h = new Handler(Looper.getMainLooper());
    final BroadcastReceiver present = new BroadcastReceiver() { public void onReceive(Context c, Intent i) { done(true); } };
    boolean finished;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        try { Activity.class.getMethod("setShowWhenLocked", boolean.class).invoke(this, true); } catch (Throwable ignored) { }   // API 27
        registerReceiver(present, new IntentFilter(Intent.ACTION_USER_PRESENT));
        KeyguardManager km = (KeyguardManager) getSystemService(Context.KEYGUARD_SERVICE);
        try {
            Class<?> cb = Class.forName("android.app.KeyguardManager$KeyguardDismissCallback");
            KeyguardManager.class.getMethod("requestDismissKeyguard", Activity.class, cb).invoke(km, this, null);   // API 26
        } catch (Throwable ignored) { }
        h.postDelayed(new Runnable() { public void run() { done(false); } }, 60000);
    }

    /** closed without done (the system took it, or its task went): the receiver and the timeout go with it */
    @Override protected void onDestroy() {
        if (!finished) { finished = true; pending = null; try { unregisterReceiver(present); } catch (Throwable ignored) { } h.removeCallbacksAndMessages(null); }
        super.onDestroy();
    }

    @Override protected void onResume() {
        super.onResume();
        KeyguardManager km = (KeyguardManager) getSystemService(Context.KEYGUARD_SERVICE);
        if (km != null && !km.isKeyguardLocked()) done(true);
    }

    void done(boolean run) {
        if (finished) return;
        finished = true;
        Runnable r = android.os.SystemClock.uptimeMillis() - pendingAt < 60000 ? pending : null;   // never a stale action
        pending = null;
        try { unregisterReceiver(present); } catch (Throwable ignored) { }
        h.removeCallbacksAndMessages(null);
        // run it while this activity is still in front: Android lets an app start another app's activity (a notification's
        // PendingIntent) only while it has a visible activity; once finished, TN-HUD is a background app and the start is
        // dropped without a word
        if (run && r != null) try { r.run(); } catch (Throwable ignored) { }
        finish();
        overridePendingTransition(0, 0);
    }
}
