package com.tokyonight.hud.live;

import android.content.Context;
import android.content.SharedPreferences;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.DecelerateInterpolator;
import android.widget.FrameLayout;

/**
 * Holds the HUD panel (Shade, either look) for both hosts, the launcher and the system-wide overlay:
 * a dimming scrim plus the panel, placed on the side and at the size the prefs ask for.
 *   shSide: 0 top, 1 bottom, 2 left, 3 right      size: the sys sheet's (msSysSize: half, wide or full)
 * The panel slides in from its side; a tap on the scrim (outside a half-size panel) closes it.
 */
final class PanelBox {
    final FrameLayout box;
    final View scrim, panel;
    final SharedPreferences sp;
    final float dp;
    final boolean overlay;
    int side, size;

    PanelBox(Context c, View panel, final Runnable close, boolean overlay) {
        this.panel = panel; this.overlay = overlay;
        sp = c.getSharedPreferences("hud", Context.MODE_PRIVATE);
        dp = c.getResources().getDisplayMetrics().density;
        box = new FrameLayout(c);
        scrim = new View(c);
        scrim.setBackgroundColor(0xB3000000);                      // as behind the sys sheet
        scrim.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { close.run(); } });
        box.addView(scrim, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        box.addView(panel, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
    }

    float frac = 0.84f;
    boolean vertical() { return side <= 1; }

    /** read the prefs and lay the panel out on its side */
    void place() {
        side = Math.max(0, Math.min(3, sp.getInt("shSide", 0)));
        frac = MetroStart.SYS_FRAC[Math.max(0, Math.min(2, sp.getInt("msSysSize", 1)))];   // the same size as the sys sheet
        size = frac >= 1f ? 1 : 0;
        android.util.DisplayMetrics m = box.getResources().getDisplayMetrics();
        int full = vertical() ? m.heightPixels : m.widthPixels;
        int ext = size == 1 ? ViewGroup.LayoutParams.MATCH_PARENT : Math.round(full * frac);
        int g = side == 0 ? Gravity.TOP : side == 1 ? Gravity.BOTTOM : side == 2 ? Gravity.START : Gravity.END;
        FrameLayout.LayoutParams lp = vertical()
                ? new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ext, g)
                : new FrameLayout.LayoutParams(ext, ViewGroup.LayoutParams.MATCH_PARENT, g);
        panel.setLayoutParams(lp);
        if (android.os.Build.VERSION.SDK_INT >= 23) panel.setForeground(new Edge(side, dp));   // the sys sheet's neon line, on the inner side
        scrim.setVisibility(size == 1 ? View.GONE : View.VISIBLE);
        if (overlay && side == 1)                                  // a bottom panel keeps clear of the gesture bar
            panel.setPadding(panel.getPaddingLeft(), panel.getPaddingTop(), panel.getPaddingRight(), navBar());
    }

    int navBar() {
        int id = box.getResources().getIdentifier("navigation_bar_height", "dimen", "android");
        return id > 0 ? box.getResources().getDimensionPixelSize(id) : Math.round(24 * dp);
    }

    /** how far off-screen the panel starts: its whole size for a half panel, a short slide for a full one */
    float offset() {
        android.util.DisplayMetrics m = box.getResources().getDisplayMetrics();
        float d = size == 1 ? 80 * dp : (vertical() ? m.heightPixels : m.widthPixels) * frac;
        return side == 0 || side == 2 ? -d : d;
    }

    /** neon line along the panel's inner edge (the side facing the screen), with a soft glow, like the sys sheet */
    static final class Edge extends android.graphics.drawable.Drawable {
        final int side; final float dp;
        final android.graphics.Paint p = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
        Edge(int side, float dp) { this.side = side; this.dp = dp; }
        @Override public void draw(android.graphics.Canvas c) {
            android.graphics.Rect b = getBounds();
            float W = b.width(), H = b.height(), t = 1.5f * dp, g = 6 * dp;
            android.graphics.RectF line = new android.graphics.RectF(), glow = new android.graphics.RectF();
            if (side == 0) { line.set(0, H - t, W, H); glow.set(0, H - g, W, H); }            // top panel: its bottom edge
            else if (side == 1) { line.set(0, 0, W, t); glow.set(0, 0, W, g); }               // bottom panel: its top edge
            else if (side == 2) { line.set(W - t, 0, W, H); glow.set(W - g, 0, W, H); }       // left panel: its right edge
            else { line.set(0, 0, t, H); glow.set(0, 0, g, H); }                              // right panel: its left edge
            p.setStyle(android.graphics.Paint.Style.FILL);
            p.setColor(Metro.accent(0x40)); c.drawRect(glow, p);
            p.setColor(Metro.ACCENT); c.drawRect(line, p);
        }
        @Override public void setAlpha(int a) { p.setAlpha(a); }
        @Override public void setColorFilter(android.graphics.ColorFilter f) { p.setColorFilter(f); }
        @Override public int getOpacity() { return android.graphics.PixelFormat.TRANSLUCENT; }
    }

    void moveTo(float o) { if (vertical()) { panel.setTranslationY(o); panel.setTranslationX(0); } else { panel.setTranslationX(o); panel.setTranslationY(0); } }

    void slideIn() {
        place();
        box.setVisibility(View.VISIBLE);
        panel.animate().cancel(); scrim.animate().cancel();
        moveTo(offset());
        panel.setAlpha(size == 1 ? 0f : 1f);
        scrim.setAlpha(0f);
        long dur = size == 1 ? 160 : 230;
        DecelerateInterpolator ip = new DecelerateInterpolator(2f);
        (vertical() ? panel.animate().translationY(0) : panel.animate().translationX(0)).alpha(1f).setDuration(dur).setInterpolator(ip).start();
        scrim.animate().alpha(1f).setDuration(dur).start();
    }

    void slideOut(final Runnable end) {
        float o = size == 1 ? offset() * 0.75f : offset();
        long dur = size == 1 ? 120 : 170;
        (vertical() ? panel.animate().translationY(o) : panel.animate().translationX(o)).alpha(size == 1 ? 0f : 1f).setDuration(dur)
                .setInterpolator(new DecelerateInterpolator(1.4f)).withEndAction(end).start();
        scrim.animate().alpha(0f).setDuration(dur).start();
    }
}
