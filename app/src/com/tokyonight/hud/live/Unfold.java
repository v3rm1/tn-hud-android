package com.tokyonight.hud.live;

import android.app.Activity;
import android.app.ActivityOptions;
import android.content.Context;
import android.content.Intent;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.os.Build;
import android.os.Bundle;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;

/**
 * A home row or card grows into the TN-HUD page it opens, its name and value travelling to the page's top, and the page
 * folds back into it on leaving. The home draws both over itself (Sheet): arm() notes what was tapped, open() plays it
 * when that tap starts one of TN-HUD's own pages (HudLauncher.startActivity), page() makes that page leave without a
 * slide of its own, and back() folds when the home returns. Other apps, and a phone with calmed motion, open as before.
 */
final class Unfold {
    private Unfold() { }

    static final long GROW = 260, FOLD = 230, FRESH = 700;

    static final class From { final RectF at = new RectF(); String label = "", value = ""; int col; }

    private static From armed, shown; private static long armedAt;
    private static String page; private static boolean leaving;
    private static Sheet sheet;

    /** what was tapped: its place in v, what it is called and says */
    static void arm(View v, float l, float t, float r, float b, String label, String value, int col) {
        int[] o = new int[2]; v.getLocationOnScreen(o);
        android.graphics.Rect vis = new android.graphics.Rect();
        if (!v.getGlobalVisibleRect(vis)) return;
        From f = new From(); f.at.set(l + o[0], Math.max(t + o[1], vis.top), r + o[0], Math.min(b + o[1], vis.bottom));
        f.label = label; f.value = value; f.col = col;
        armed = f; armedAt = Motion.now();
    }

    static boolean own(Context c, Intent i) {
        return i != null && i.getComponent() != null && c.getPackageName().equals(i.getComponent().getPackageName());
    }

    /** a page over the home (a sheet, a passing action) has nothing to grow into */
    static boolean seeThrough(HudLauncher l, Intent i) {
        try {
            android.content.res.Resources.Theme t = l.getResources().newTheme();
            t.applyStyle(l.getPackageManager().getActivityInfo(i.getComponent(), 0).getThemeResource(), true);
            android.content.res.TypedArray a = t.obtainStyledAttributes(new int[]{android.R.attr.windowIsTranslucent, android.R.attr.windowNoDisplay});
            try { return a.getBoolean(0, false) || a.getBoolean(1, false); } finally { a.recycle(); }
        } catch (android.content.pm.PackageManager.NameNotFoundException e) { return true; }
    }

    /** a start from the home: the growing sheet and the page's way in, or null when nothing was tapped just now or it isn't a page of TN-HUD's */
    static Bundle open(HudLauncher l, Intent i) {
        From f = armed; armed = null;
        if (f == null || Motion.now() - armedAt > FRESH || !own(l, i) || !Motion.on(l) || f.at.isEmpty() || seeThrough(l, i)) return null;
        int in = l.getResources().getIdentifier("unfold_in", "anim", l.getPackageName()), hold = l.getResources().getIdentifier("unfold_hold", "anim", l.getPackageName());
        if (in == 0 || hold == 0) return null;
        shown = f; page = i.getComponent().getClassName(); leaving = false;
        play(l, f, true);
        return ActivityOptions.makeCustomAnimation(l, in, hold).toBundle();
    }

    /** a page was created: when it unfolded, it leaves by fading at once, so the fold under it is what you see */
    static void page(final Activity a) {
        if (page == null || !a.getClass().getName().equals(page) || Build.VERSION.SDK_INT < 34) return;
        a.overrideActivityTransition(Activity.OVERRIDE_TRANSITION_CLOSE, 0, a.getResources().getIdentifier("unfold_out", "anim", a.getPackageName()));
        try {
            if (a.getClass().getMethod("onBackPressed").getDeclaringClass() == Activity.class)   // its own back otherwise (App.back); without one the system would shrink the page itself
                a.getOnBackInvokedDispatcher().registerOnBackInvokedCallback(android.window.OnBackInvokedDispatcher.PRIORITY_DEFAULT,
                        new android.window.OnBackInvokedCallback() { public void onBackInvoked() { a.finish(); } });
        } catch (NoSuchMethodException e) { page = null; }
    }

    /** a page is going out of sight; left for good (not for another app or page) it folds */
    static void paused(Activity a) { if (page != null && a.getClass().getName().equals(page)) leaving = a.isFinishing(); }

    /** the home is back in front */
    static void back(HudLauncher l) {
        From f = shown; boolean fold = leaving;
        shown = null; page = null; leaving = false;
        if (f != null && fold && Build.VERSION.SDK_INT >= 34 && Motion.on(l)) play(l, f, false); else clear();
    }

    /** the home is out of sight: the grown sheet has done its work */
    static void clear() {
        Sheet s = sheet; sheet = null;
        if (s != null && s.getParent() instanceof ViewGroup) ((ViewGroup) s.getParent()).removeView(s);
    }

    private static void play(HudLauncher l, From f, boolean grow) {
        clear();
        ViewGroup root = (ViewGroup) l.getWindow().getDecorView();
        sheet = new Sheet(l, f, grow);
        root.addView(sheet, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        MetroFx.cue(l, grow ? MetroFx.UNFOLD : MetroFx.FOLD);
    }

    /** a rectangle between the row and the whole screen: q 0 the row, 1 the screen */
    static RectF between(RectF row, float w, float h, float q) {
        return new RectF(row.left * (1 - q), row.top * (1 - q), row.right + (w - row.right) * q, row.bottom + (h - row.bottom) * q);
    }

    static final class Sheet extends View {
        final From f; final boolean grow; final long at = Motion.now();
        final android.text.TextPaint p = new android.text.TextPaint(Paint.ANTI_ALIAS_FLAG);
        final float dp, sd;

        Sheet(Context c, From f, boolean grow) {
            super(c); this.f = f; this.grow = grow;
            dp = c.getResources().getDisplayMetrics().density; sd = c.getResources().getDisplayMetrics().scaledDensity;
            p.setTypeface(MetroShade.mono(c));
            setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        }

        @Override protected void onDraw(Canvas c) {
            long t = Motion.now() - at;
            float q = grow ? Motion.out(t / (float) GROW) : 1 - Motion.out(t / (float) FOLD);
            if (t > (grow ? 1500 : FOLD)) {                             // folded, or a page that never came
                post(new Runnable() { public void run() { if (sheet == Sheet.this) clear(); } });
                return;
            }
            RectF r = between(f.at, getWidth(), getHeight(), q);
            p.setStyle(Paint.Style.FILL); p.setColor(0xFF000000); c.drawRect(r, p);
            // two lines part, the page between them
            if (q < 1) {
                p.setStrokeCap(Paint.Cap.ROUND);
                p.setStrokeWidth(1.8f * dp);
                p.setColor(f.col);
                c.drawLine(r.left, r.top, r.right, r.top, p);
                c.drawLine(r.left, r.bottom, r.right, r.bottom, p);
            }
            // the name goes to where a page has its title, the value under it and out
            float lx = f.at.left + 16 * dp + 4 * dp * q, ly = f.at.top + 24 * dp + (96 * dp - f.at.top - 24 * dp) * q;
            c.save(); c.clipRect(r);
            p.setStyle(Paint.Style.FILL); p.setTextSize(13 * sd); p.setColor(f.col); c.drawText(Calm.say(f.label), lx, ly, p);
            float vx = f.at.left + 110 * dp * (1 - q) + 20 * dp * q;
            p.setColor((Metro.TEXT & 0x00FFFFFF) | (Math.round(255 * (grow ? 1 - 0.6f * q : 1 - q)) << 24));
            c.drawText(Calm.say(Metro.shrink(p, f.value, getWidth() - vx - 16 * dp)), vx, ly + 24 * dp * q, p);
            c.restore();
            if (!grow || t < GROW) postInvalidateOnAnimation(); else postInvalidateDelayed(1500 - t + 20);
        }

        @Override public boolean onTouchEvent(MotionEvent e) { return true; }   // a second tap while it grows opens nothing else
    }
}
