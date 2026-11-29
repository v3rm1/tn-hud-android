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
 *   shSide: 0 top, 1 bottom, 2 left, 3 right      shSize: 0 half the screen, 1 full screen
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
        scrim.setBackgroundColor(0x99000000);
        scrim.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { close.run(); } });
        box.addView(scrim, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        box.addView(panel, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
    }

    boolean vertical() { return side <= 1; }

    /** read the prefs and lay the panel out on its side */
    void place() {
        side = Math.max(0, Math.min(3, sp.getInt("shSide", 0)));
        size = Math.max(0, Math.min(1, sp.getInt("shSize", 1)));
        android.util.DisplayMetrics m = box.getResources().getDisplayMetrics();
        int full = vertical() ? m.heightPixels : m.widthPixels;
        int ext = size == 1 ? ViewGroup.LayoutParams.MATCH_PARENT : Math.round(full * (vertical() ? 0.55f : 0.75f));
        int g = side == 0 ? Gravity.TOP : side == 1 ? Gravity.BOTTOM : side == 2 ? Gravity.START : Gravity.END;
        FrameLayout.LayoutParams lp = vertical()
                ? new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ext, g)
                : new FrameLayout.LayoutParams(ext, ViewGroup.LayoutParams.MATCH_PARENT, g);
        panel.setLayoutParams(lp);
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
        float d = size == 1 ? 80 * dp : (vertical() ? m.heightPixels * 0.55f : m.widthPixels * 0.75f);
        return side == 0 || side == 2 ? -d : d;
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
