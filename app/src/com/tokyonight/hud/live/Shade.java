package com.tokyonight.hud.live;

import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.graphics.Typeface;
import android.view.View;
import android.widget.LinearLayout;

/**
 * The notification panel as a self-contained view (MetroShade), so the launcher (inside its own window) and ShadeService
 * (an accessibility overlay over any app) show the same thing; and how a notification is opened.
 */
final class Shade {
    interface Host {
        /** the panel asks to be closed (swipe up at the end, a notification opened, ...) */
        void closeShade();
    }

    final Context c;
    final LinearLayout view;
    final MetroShade metro;

    Shade(Context ctx, Host h, Typeface tf, boolean overlay) {
        c = ctx;
        float dp = c.getResources().getDisplayMetrics().density;
        metro = new MetroShade(ctx, h, tf, overlay, Math.round(12 * dp) + (overlay ? statusBarHeight(dp) : 0));
        view = metro.view;
    }

    private int statusBarHeight(float dp) {
        int id = c.getResources().getIdentifier("status_bar_height", "dimen", "android");
        return id > 0 ? c.getResources().getDimensionPixelSize(id) : Math.round(24 * dp);
    }

    void fill() { metro.fill(); }

    void hideKeyboard(View v) {
        android.view.inputmethod.InputMethodManager im = (android.view.inputmethod.InputMethodManager) c.getSystemService(Context.INPUT_METHOD_SERVICE);
        if (im != null) im.hideSoftInputFromWindow(v.getWindowToken(), 0);
    }

    /** a notification's content intent; on Android 14+ the sender has to opt in to lending its background-start rights */
    static final String[] PHONE_PKGS = {"com.samsung.android.dialer", "com.google.android.dialer", "com.android.dialer", "com.android.server.telecom", "com.samsung.android.incallui", "com.android.phone"};

    /** a notification opened: a phone app's missed-call or voicemail note (not an ongoing call) opens TN-HUD's dialler on
     *  its recent calls; anything else its own intent */
    static void open(Context c, String pkg, boolean clearable, PendingIntent pi) throws Exception {
        if (pkg != null && clearable && Prefs.of(c).getBoolean("dlCalls", true)) for (String p : PHONE_PKGS) if (p.equals(pkg)) {
            c.startActivity(new Intent(c, DialerAct.class).putExtra("tab", "recent").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP));
            return;
        }
        if (pi != null) sendPending(c, pi);
    }

    static boolean clear(int i) { return i < Link.nClear.length && Link.nClear[i]; }
    static String pkg(int i) { return i < Link.nPkg.length ? Link.nPkg[i] : null; }

    /** a broadcast or service PendingIntent (Chrome's "Close all Incognito tabs", many apps' trampolines) relies on
     *  the 30 s background allowance Android's notification service grants its receiver; sent by TN-HUD it arrives
     *  without it, the receiver can't start its service and the app falls back to opening itself. With Shizuku the
     *  same allowance is given first (cmd deviceidle tempwhitelist), then the intent is sent off the main thread. */
    static boolean needsAllowance(PendingIntent pi) {
        if (android.os.Build.VERSION.SDK_INT < 31) return false;
        return pi.isBroadcast() || pi.isService() || pi.isForegroundService();
    }

    static void sendPending(final Context c, final PendingIntent pi) throws Exception {
        if (needsAllowance(pi) && Priv.ready()) {
            final String pkg = pi.getCreatorPackage();
            if (pkg != null && pkg.matches("[A-Za-z0-9._]+")) {
                Bg.thread(new Runnable() { public void run() {
                    Priv.run("cmd deviceidle tempwhitelist -d 30000 " + pkg);
                    try { pi.send(); } catch (Throwable ignored) { }
                } }).start();
                return;
            }
        }
        android.os.Bundle opt = null;
        if (android.os.Build.VERSION.SDK_INT >= 34) {
            try {
                android.app.ActivityOptions o = android.app.ActivityOptions.makeBasic();
                // TN-HUD's start privilege lent to the tap. From targeting Android 16, ALLOWED only counts while a TN-HUD
                // activity is visible, and the pull-down is an overlay, not an activity: ALLOW_ALWAYS keeps taps working
                o.setPendingIntentBackgroundActivityStartMode(android.os.Build.VERSION.SDK_INT >= 36
                        ? android.app.ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOW_ALWAYS : android.app.ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED);
                opt = o.toBundle();
            } catch (Throwable ignored) { }
        }
        if (opt == null) pi.send();
        else pi.send(c, 0, null, null, null, null, opt);
    }

    static void statusBar(Context c, boolean qs) {
        try {
            Object sbm = c.getSystemService("statusbar");
            Class.forName("android.app.StatusBarManager").getMethod(qs ? "expandSettingsPanel" : "expandNotificationsPanel").invoke(sbm);
        } catch (Throwable t) { /* hidden API refused: the normal swipe from the status bar still works */ }
    }
}
