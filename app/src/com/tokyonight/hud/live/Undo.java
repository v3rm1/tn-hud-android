package com.tokyonight.hud.live;

import android.app.Activity;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * A strip near the bottom of the screen for five seconds after something done with one gesture that is hard to put
 * back by hand (an event moved on the dial, a row hidden, pinned or snoozed, a centre item dismissed, an app marked
 * as known): what was done and "undo". A new offer replaces the one showing; the action stays done unless undo is
 * tapped in time.
 */
final class Undo {
    private Undo() { }

    static final long SHOW = 5000;
    static View strip;

    static void offer(MetroStart ms, String what, Runnable undo) { if (ms != null) offer(ms.l, what, undo); }

    static void offer(final Activity a, String what, final Runnable undo) {
        if (a == null || a.isFinishing() || !(a.getWindow().getDecorView() instanceof FrameLayout)) return;
        final FrameLayout root = (FrameLayout) a.getWindow().getDecorView();
        if (strip != null && strip.getParent() instanceof ViewGroup) ((ViewGroup) strip.getParent()).removeView(strip);
        float dp = a.getResources().getDisplayMetrics().density;
        final LinearLayout s = new LinearLayout(a);
        s.setGravity(Gravity.CENTER_VERTICAL);
        s.setBackground(new Motion.Frame(0xFF000000, Metro.ACCENT, Math.max(1, Math.round(dp)), Math.round(8 * dp), 0));
        TextView t = new TextView(a);
        t.setText(what); t.setTextColor(Metro.TEXT); t.setTypeface(MetroShade.mono(a)); t.setTextSize(14);
        t.setSingleLine(true); t.setEllipsize(android.text.TextUtils.TruncateAt.END);
        t.setPadding(Math.round(14 * dp), 0, Math.round(8 * dp), 0);
        s.addView(t, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView u = new TextView(a);
        u.setText("undo"); u.setTextColor(Metro.ACCENT); u.setTypeface(MetroShade.mono(a)); u.setTextSize(14);
        u.setGravity(Gravity.CENTER); u.setMinWidth(Math.round(64 * dp));
        u.setPadding(Math.round(14 * dp), 0, Math.round(14 * dp), 0);
        u.setContentDescription("Undo: " + what);
        s.addView(u, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.MATCH_PARENT));
        final Runnable gone = new Runnable() { public void run() { if (s.getParent() != null) root.removeView(s); if (strip == s) strip = null; } };
        u.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
            MetroFx.both(v, MetroFx.TICK);
            s.removeCallbacks(gone); gone.run(); Rue.back(a);
            try { undo.run(); } catch (Throwable ignored) { }
        } });
        int bottom = 0;
        if (android.os.Build.VERSION.SDK_INT >= 30 && root.getRootWindowInsets() != null)
            bottom = root.getRootWindowInsets().getInsets(android.view.WindowInsets.Type.systemBars()).bottom;
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Math.round(48 * dp), Gravity.BOTTOM);
        lp.leftMargin = lp.rightMargin = Math.round(16 * dp); lp.bottomMargin = bottom + Math.round(72 * dp);   // above the home's bottom row
        root.addView(s, lp);
        strip = s;
        s.setAlpha(0f); s.animate().alpha(1f).setDuration(Motion.on(a) ? 160 : 0).start();
        s.postDelayed(gone, SHOW);
        s.announceForAccessibility(what + ". Undo available.");
    }
}
