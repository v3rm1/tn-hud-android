package com.tokyonight.hud.live;

import android.appwidget.AppWidgetHostView;
import android.appwidget.AppWidgetProviderInfo;
import android.content.Context;
import android.content.res.Configuration;
import android.graphics.ColorMatrix;
import android.graphics.ColorMatrixColorFilter;
import android.graphics.Paint;
import android.os.SystemClock;
import android.util.SparseIntArray;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import android.widget.FrameLayout;

import java.util.ArrayList;
import java.util.HashMap;

/**
 * Android app widgets as Metro tiles (tile kind K_WIDGET, key "appWidgetId:look").
 * The widget views sit in a layer over the tile grid, each over its tile's square, and follow the grid while it slides.
 * To make other apps' widgets fit the Metro look:
 *   - they are inflated in a dark (night) configuration, so DayNight widgets come up black;
 *   - on Android 12+ the system palette they draw with (system_accent / system_neutral colours) is replaced, for
 *     this host only, by shades of the Metro accent and of black (AppWidgetHostView.setColorResources);
 *   - each tile can also be shown in mono (greyscale) or tinted with the accent.
 * Hold a widget for the tile menu (size, look, move, unpin).
 */
final class MetroWidgets {
    static final String[] LOOKS = {"original", "mono", "accent", "dark (inverted)"};

    final MetroStart s;
    final HudLauncher l;
    final FrameLayout layer;
    final HashMap<Integer, Cell> cells = new HashMap<Integer, Cell>();
    Context dark;

    MetroWidgets(MetroStart s, FrameLayout gridBox) {
        this.s = s; this.l = s.l;
        layer = new FrameLayout(l);
        layer.setClipChildren(false);
        gridBox.addView(layer, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        s.grid.getViewTreeObserver().addOnPreDrawListener(new ViewTreeObserver.OnPreDrawListener() {
            public boolean onPreDraw() {                           // the layer slides and fades with the grid
                float tx = s.grid.getTranslationX() + s.grid.newX();   // finger drag, then the pivot slide
                if (layer.getTranslationX() != tx) layer.setTranslationX(tx);
                if (layer.getAlpha() != s.grid.getAlpha()) layer.setAlpha(s.grid.getAlpha());
                return true;
            }
        });
    }

    static int id(MetroStart.Tile t) {
        try { return Integer.parseInt(t.key.split(":")[0]); } catch (Throwable e) { return -1; }
    }

    static int look(MetroStart.Tile t) {
        try { String[] f = t.key.split(":"); return f.length > 1 ? Integer.parseInt(f[1]) : 0; } catch (Throwable e) { return 0; }
    }

    /** a dark configuration context: DayNight widgets inflate their night resources */
    Context darkContext() {
        if (dark == null) {
            Configuration cfg = new Configuration(l.getResources().getConfiguration());
            cfg.uiMode = (cfg.uiMode & ~Configuration.UI_MODE_NIGHT_MASK) | Configuration.UI_MODE_NIGHT_YES;
            dark = l.getApplicationContext().createConfigurationContext(cfg);
        }
        return dark;
    }

    /** place a view over every widget tile of the page on screen; drop the rest */
    void sync() {
        java.util.HashSet<Integer> want = new java.util.HashSet<Integer>();
        for (MetroStart.Tile t : s.cur()) {
            if (t.kind != MetroStart.K_WIDGET) continue;
            int id = id(t);
            if (id < 0 || t.r.width() <= 0) continue;
            AppWidgetProviderInfo info = l.awm.getAppWidgetInfo(id);
            if (info == null) continue;
            want.add(id);
            Cell c = cells.get(id);
            if (c == null) {
                c = new Cell(l);
                try {
                    c.w = l.host.createView(darkContext(), id, info);
                    c.w.setAppWidget(id, info);
                    metroColours(c.w);
                } catch (Throwable e) { continue; }
                c.addView(c.w, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
                c.face(info);
                cells.put(id, c);
                layer.addView(c);
            }
            c.t = t;
            int lw = Math.round(t.r.width()), lh = Math.round(t.r.height()), ll = Math.round(t.r.left), lt = Math.round(t.r.top);
            FrameLayout.LayoutParams old = (FrameLayout.LayoutParams) c.getLayoutParams();
            if (old == null || old.width != lw || old.height != lh || old.leftMargin != ll || old.topMargin != lt) {   // only when it moved: no layout loop
                FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(lw, lh);
                lp.leftMargin = ll; lp.topMargin = lt;
                c.setLayoutParams(lp);
            }
            c.setVisibility(View.VISIBLE);
            int wd = Math.round(t.r.width() / s.dp), hd = Math.round(t.r.height() / s.dp);
            if (wd != c.wd || hd != c.hd) {
                c.wd = wd; c.hd = hd;
                try { c.w.updateAppWidgetSize(null, wd, hd, wd, hd); } catch (Throwable ignored) { }
            }
            int lk = look(t), mode = s.tileMode();
            if (lk == 0 && mode == 2) lk = 1;                          // mono tiles: widgets go mono too unless given a look
            if (lk != c.look || c.acc != Metro.ACCENT) {
                if (c.acc != Metro.ACCENT) metroColours(c.w);          // accent changed (tab theme, faction): repaint its palette
                c.look = lk; c.acc = Metro.ACCENT; applyLook(c);
            }
            if (mode != c.mode || c.frameAcc != Metro.ACCENT) {          // outline tiles: the widget gets the same hairline frame
                c.mode = mode; c.frameAcc = Metro.ACCENT;
                if (mode == 1) {
                    android.graphics.drawable.GradientDrawable f = new android.graphics.drawable.GradientDrawable();
                    f.setColor(0); f.setStroke(Math.max(1, Math.round(1.5f * s.dp)), Metro.ACCENT);
                    c.setForeground(f);
                } else c.setForeground(null);
            }
        }
        for (java.util.Iterator<java.util.Map.Entry<Integer, Cell>> it = cells.entrySet().iterator(); it.hasNext(); ) {
            java.util.Map.Entry<Integer, Cell> e = it.next();
            if (!want.contains(e.getKey())) { layer.removeView(e.getValue()); it.remove(); }
        }
    }

    /** mono: greyscale with a little more contrast; accent: greyscale mapped onto the accent */
    void applyLook(Cell c) {
        if (c.look == 0) { c.w.setLayerType(View.LAYER_TYPE_NONE, null); return; }
        ColorMatrix m = new ColorMatrix();
        if (c.look == 3) {                                         // dark: invert, then turn the hues back (a "smart invert")
            m.set(new float[]{-1, 0, 0, 0, 255, 0, -1, 0, 0, 255, 0, 0, -1, 0, 255, 0, 0, 0, 1, 0});
            m.postConcat(new ColorMatrix(new float[]{-0.574f, 1.430f, 0.144f, 0, 0, 0.426f, 0.430f, 0.144f, 0, 0, 0.426f, 1.430f, -0.856f, 0, 0, 0, 0, 0, 1, 0}));
            Paint p = new Paint(); p.setColorFilter(new ColorMatrixColorFilter(m));
            c.w.setLayerType(View.LAYER_TYPE_HARDWARE, p);
            return;
        }
        m.setSaturation(0);
        if (c.look == 2) {
            int a = Metro.ACCENT;
            ColorMatrix tint = new ColorMatrix(new float[]{
                ((a >> 16) & 0xFF) / 255f, 0, 0, 0, 0,
                0, ((a >> 8) & 0xFF) / 255f, 0, 0, 0,
                0, 0, (a & 0xFF) / 255f, 0, 0,
                0, 0, 0, 1, 0});
            m.postConcat(tint);
        } else {
            m.postConcat(new ColorMatrix(new float[]{1.15f, 0, 0, 0, -12, 0, 1.15f, 0, 0, -12, 0, 0, 1.15f, 0, -12, 0, 0, 0, 1, 0}));
        }
        Paint p = new Paint();
        p.setColorFilter(new ColorMatrixColorFilter(m));
        c.w.setLayerType(View.LAYER_TYPE_HARDWARE, p);
    }

    /** Android 12+: the widget's Material You colours, for this host only, become the Metro accent over black */
    void metroColours(AppWidgetHostView w) {
        if (android.os.Build.VERSION.SDK_INT < 31) return;
        try {
            SparseIntArray map = new SparseIntArray();
            int[] shades = {0, 10, 50, 100, 200, 300, 400, 500, 600, 700, 800, 900, 1000};
            int acc = Metro.ACCENT;
            for (int sh : shades) {
                float t = sh / 1000f;                              // 0 = lightest, 1 = darkest
                int accent = t < 0.5f ? blend(0xFFFFFFFF, acc, t * 2) : blend(acc, 0xFF000000, (t - 0.5f) * 2);
                int neutral = t < 0.5f ? blend(0xFFFFFFFF, 0xFF9AA0B8, t * 2) : blend(0xFF2A2C38, 0xFF000000, (t - 0.5f) * 2);
                for (String name : new String[]{"accent1", "accent2", "accent3"}) put(map, "system_" + name + "_" + sh, accent);
                for (String name : new String[]{"neutral1", "neutral2"}) put(map, "system_" + name + "_" + sh, neutral);
            }
            AppWidgetHostView.class.getMethod("setColorResources", SparseIntArray.class).invoke(w, map);
        } catch (Throwable ignored) { }
    }

    void put(SparseIntArray map, String name, int col) {
        int id = l.getResources().getIdentifier(name, "color", "android");
        if (id != 0) map.put(id, col);
    }

    static int blend(int a, int b, float t) {
        t = Math.max(0, Math.min(1, t));
        int ar = (a >> 16) & 0xFF, ag = (a >> 8) & 0xFF, ab = a & 0xFF, br = (b >> 16) & 0xFF, bg = (b >> 8) & 0xFF, bb = b & 0xFF;
        return 0xFF000000 | (Math.round(ar + (br - ar) * t) << 16) | (Math.round(ag + (bg - ag) * t) << 8) | Math.round(ab + (bb - ab) * t);
    }

    void remove(MetroStart.Tile t) {
        int id = id(t);
        Cell c = cells.remove(id);
        if (c != null) layer.removeView(c);
        if (id >= 0) try { l.host.deleteAppWidgetId(id); } catch (Throwable ignored) { }
    }

    /** a widget's frame: passes touches to the widget, but a long hold opens the Metro tile menu instead */
    final class Cell extends FrameLayout {
        AppWidgetHostView w;
        MetroStart.Tile t;
        int wd, hd, look = -1, mode = -1, acc, frameAcc;
        float x0, y0; boolean held;
        android.widget.TextView face;                              // the back of the live tile: the app's name on its colour
        long touchedAt;
        final Runnable flip = new Runnable() { public void run() { flipOnce(); } };

        void face(AppWidgetProviderInfo info) {
            String pkg = info.provider.getPackageName(), name;
            try { name = String.valueOf(l.getPackageManager().getApplicationLabel(l.getPackageManager().getApplicationInfo(pkg, 0))); } catch (Throwable e) { name = pkg; }
            int col = Palette.tile(l, MetroIcons.colour(l, pkg));
            face = new android.widget.TextView(l);
            face.setText(name.toLowerCase(java.util.Locale.getDefault()));
            face.setTextColor(MetroIcons.on(col));
            face.setTypeface(MetroShade.light);
            face.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 22);
            face.setGravity(android.view.Gravity.BOTTOM | android.view.Gravity.START);
            face.setPadding(Math.round(12 * s.dp), 0, 0, Math.round(10 * s.dp));
            face.setBackgroundColor(col);
            face.setVisibility(View.GONE);
            addView(face, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            setCameraDistance(8000 * s.dp);
            postDelayed(flip, 18000 + (Math.abs(info.provider.hashCode()) % 9000));
        }

        /** pref msWidgetFlip (on): every half minute or so the widget turns over to its name for 3 s, like a live tile;
         *  never while you're using it */
        void flipOnce() {
            removeCallbacks(flip);
            postDelayed(flip, 28000 + (long) (Math.random() * 8000));
            if (face == null || !isShown() || !s.sp.getBoolean("msWidgetFlip", true) || SystemClock.uptimeMillis() - touchedAt < 15000) return;
            animate().rotationX(90).setDuration(160).setInterpolator(new android.view.animation.AccelerateInterpolator()).withEndAction(new Runnable() { public void run() {
                w.setVisibility(View.INVISIBLE); face.setVisibility(View.VISIBLE);
                setRotationX(-90);
                animate().rotationX(0).setDuration(200).setInterpolator(new android.view.animation.DecelerateInterpolator()).withEndAction(new Runnable() { public void run() {
                    postDelayed(new Runnable() { public void run() {
                        animate().rotationX(90).setDuration(160).setInterpolator(new android.view.animation.AccelerateInterpolator()).withEndAction(new Runnable() { public void run() {
                            face.setVisibility(View.GONE); w.setVisibility(View.VISIBLE);
                            setRotationX(-90);
                            animate().rotationX(0).setDuration(200).setInterpolator(new android.view.animation.DecelerateInterpolator()).start();
                        } }).start();
                    } }, 3000);
                } }).start();
            } }).start();
        }
        final Runnable hold = new Runnable() { public void run() {
            held = true;
            MetroFx.both(Cell.this, MetroFx.TICK);
            if (t != null) s.menus.tileMenu(t);
        } };

        Cell(Context c) { super(c); }

        @Override public boolean onInterceptTouchEvent(MotionEvent e) {
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN: touchedAt = SystemClock.uptimeMillis(); x0 = e.getX(); y0 = e.getY(); held = false; postDelayed(hold, ViewConfiguration.getLongPressTimeout() + 100); break;
                case MotionEvent.ACTION_MOVE:
                    if (Math.hypot(e.getX() - x0, e.getY() - y0) > ViewConfiguration.get(getContext()).getScaledTouchSlop()) removeCallbacks(hold);
                    break;
                case MotionEvent.ACTION_UP: case MotionEvent.ACTION_CANCEL: removeCallbacks(hold); break;
            }
            return held;                                           // after a hold the widget gets a cancel, not a click
        }

        @Override public boolean onTouchEvent(MotionEvent e) {
            if (e.getActionMasked() == MotionEvent.ACTION_UP || e.getActionMasked() == MotionEvent.ACTION_CANCEL) held = false;
            return held;                                           // untouched by the widget: the grid underneath gets it (swipes, holds)
        }
    }
}
