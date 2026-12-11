package com.tokyonight.hud.live;

import android.app.Activity;
import android.app.Application;
import android.content.res.TypedArray;
import android.graphics.Insets;
import android.os.Build;
import android.os.Bundle;
import android.view.View;
import android.view.WindowInsets;

/**
 * The process's Application: what every screen needs since targeting Android 17 (API 37), done once for all 45
 * activities instead of in each.
 *
 *   edge to edge   from Android 15 a window always lays out behind the status and navigation bars (and from 16 an app
 *                  can't opt out), and setStatusBarColor does nothing. So each activity's content is padded by the
 *                  bars, the display cutout and the keyboard (adjustResize no longer resizes behind the bars), the
 *                  window behind them black, as the bars were before. Activities that already lay out under the bars
 *                  themselves (home, settings, the call screen) implement FullBleed and are left alone, as are
 *                  translucent ones. The insets stop at the content, so a view inside that pads by them itself
 *                  (Metro.insetPadding) doesn't pad twice.
 *   back bar       every page gets "‹ back" and "apps" above its content (backBar).
 *   back           from Android 16, with predictive back, onBackPressed is no longer called and KEYCODE_BACK no longer
 *                  reaches the window. An activity that overrides onBackPressed gets an OnBackInvokedCallback that
 *                  calls it, so its own back behaviour (close a tab first, keep a call going) stays.
 */
public class App extends Application {
    /** an activity that handles the system bars itself */
    interface FullBleed { }

    @Override public void onCreate() {
        super.onCreate();
        final Application app = this;
        new Thread(new Runnable() { public void run() { Cache.moveOut(app, "shopCell_", "vq_", "chWx_", "cs_"); } }, "tnhud-cache").start();   // once
        registerActivityLifecycleCallbacks(new ActivityLifecycleCallbacks() {
            public void onActivityCreated(Activity a, Bundle b) { back(a); }
            public void onActivityStarted(Activity a) { edge(a); }
            public void onActivityResumed(Activity a) { }
            public void onActivityPaused(Activity a) { }
            public void onActivityStopped(Activity a) { }
            public void onActivitySaveInstanceState(Activity a, Bundle b) { }
            public void onActivityDestroyed(Activity a) { }
        });
    }

    static boolean translucent(Activity a) {
        TypedArray t = a.getTheme().obtainStyledAttributes(new int[]{android.R.attr.windowIsTranslucent, android.R.attr.windowNoDisplay});
        try { return t.getBoolean(0, false) || t.getBoolean(1, false); } finally { t.recycle(); }
    }

    static final java.util.Set<View> padded = java.util.Collections.newSetFromMap(new java.util.WeakHashMap<View, Boolean>());

    /** pad the content by the bars, the cutout and the keyboard (once per activity; Android 15 and later) */
    static void edge(Activity a) {
        if (Build.VERSION.SDK_INT < 35 || a instanceof FullBleed || translucent(a)) return;
        final View content = a.findViewById(android.R.id.content);
        if (content == null || !padded.add(content)) return;
        a.getWindow().getDecorView().setBackgroundColor(0xFF000000);
        final View bar = backBar(a);
        content.setOnApplyWindowInsetsListener(new View.OnApplyWindowInsetsListener() {
            public WindowInsets onApplyWindowInsets(View v, WindowInsets in) {
                Insets s = in.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
                Insets k = in.getInsets(WindowInsets.Type.ime());
                int h = 0;
                if (bar != null) {
                    android.widget.FrameLayout.LayoutParams lp = (android.widget.FrameLayout.LayoutParams) bar.getLayoutParams();
                    lp.topMargin = s.top; lp.leftMargin = s.left; lp.rightMargin = s.right; bar.setLayoutParams(lp);
                    h = lp.height;
                }
                v.setPadding(s.left, s.top + h, s.right, Math.max(s.bottom, k.bottom));
                return WindowInsets.CONSUMED;
            }
        });
        content.requestApplyInsets();
    }

    /**
     * A bar above every TN-HUD page (not the home, settings or the call screen, which lay out under the bars themselves,
     * nor the passing screens kept out of recents: the alarm, the unlock, the switcher): "‹ back" on the left, which goes
     * back as the system's back does (to the page it was opened from, or the home), and "apps" on the right, which opens
     * TN-HUD apps. The page's content starts below it, so it never covers anything. Null when the page gets none.
     */
    static View backBar(final Activity a) {
        try {
            int fl = a.getPackageManager().getActivityInfo(a.getComponentName(), 0).flags;
            if ((fl & android.content.pm.ActivityInfo.FLAG_EXCLUDE_FROM_RECENTS) != 0) return null;
        } catch (Exception e) { return null; }
        if (!(a.getWindow().getDecorView() instanceof android.widget.FrameLayout)) return null;
        float dp = a.getResources().getDisplayMetrics().density;
        android.widget.LinearLayout bar = new android.widget.LinearLayout(a);
        bar.setGravity(android.view.Gravity.CENTER_VERTICAL);
        bar.setBackground(new Motion.Rule(Metro.LINE, Math.max(1, Math.round(dp))));
        bar.addView(barText(a, "\u2039 back", Metro.ACCENT, "Back", new View.OnClickListener() { public void onClick(View v) {
            MetroFx.both(v, MetroFx.TICK); a.onBackPressed(); } }));
        View gap = new View(a);
        bar.addView(gap, new android.widget.LinearLayout.LayoutParams(0, 1, 1f));
        if (!(a instanceof AppsAct)) bar.addView(barText(a, "apps", Metro.SUB, "TN-HUD apps", new View.OnClickListener() { public void onClick(View v) {
            MetroFx.both(v, MetroFx.TICK); a.startActivity(new android.content.Intent(a, AppsAct.class)); } }));
        android.widget.FrameLayout.LayoutParams lp = new android.widget.FrameLayout.LayoutParams(
                android.view.ViewGroup.LayoutParams.MATCH_PARENT, Math.round(44 * dp), android.view.Gravity.TOP);
        ((android.widget.FrameLayout) a.getWindow().getDecorView()).addView(bar, lp);
        return bar;
    }

    static android.widget.TextView barText(Activity a, String s, int col, String desc, View.OnClickListener l) {
        float dp = a.getResources().getDisplayMetrics().density;
        android.widget.TextView t = new android.widget.TextView(a);
        t.setText(s); t.setTextColor(col); t.setTypeface(MetroShade.mono(a)); t.setTextSize(13); t.setLetterSpacing(0.06f);
        t.setGravity(android.view.Gravity.CENTER_VERTICAL);
        t.setPadding(Math.round(16 * dp), 0, Math.round(16 * dp), 0);
        t.setMinWidth(Math.round(48 * dp));
        t.setContentDescription(desc);
        t.setOnClickListener(l);
        t.setLayoutParams(new android.widget.LinearLayout.LayoutParams(android.view.ViewGroup.LayoutParams.WRAP_CONTENT, android.view.ViewGroup.LayoutParams.MATCH_PARENT));
        return t;
    }

    /** an overlay window (the pull-down, the switcher) closed by back: its view's dispatcher once attached (Android 13 and
     *  later), since KEYCODE_BACK stops reaching the window once predictive back is on; dispatchKeyEvent covers older */
    static void backOn(final View v, final Runnable r) {
        if (Build.VERSION.SDK_INT < 33) return;
        final android.window.OnBackInvokedCallback cb = new android.window.OnBackInvokedCallback() { public void onBackInvoked() { r.run(); } };
        final Runnable reg = new Runnable() { public void run() {
            android.window.OnBackInvokedDispatcher d = v.findOnBackInvokedDispatcher();
            if (d != null) d.registerOnBackInvokedCallback(android.window.OnBackInvokedDispatcher.PRIORITY_OVERLAY, cb);
        } };
        if (v.isAttachedToWindow()) reg.run();
        else v.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
            public void onViewAttachedToWindow(View x) { x.removeOnAttachStateChangeListener(this); v.post(reg); }
            public void onViewDetachedFromWindow(View x) { }
        });
    }

    /** an activity with its own onBackPressed keeps it under predictive back (Android 13 and later) */
    static void back(final Activity a) {
        if (Build.VERSION.SDK_INT < 33) return;
        try { if (a.getClass().getMethod("onBackPressed").getDeclaringClass() == Activity.class) return; } catch (NoSuchMethodException e) { return; }
        a.getOnBackInvokedDispatcher().registerOnBackInvokedCallback(android.window.OnBackInvokedDispatcher.PRIORITY_DEFAULT,
                new android.window.OnBackInvokedCallback() { public void onBackInvoked() { a.onBackPressed(); } });
    }
}
