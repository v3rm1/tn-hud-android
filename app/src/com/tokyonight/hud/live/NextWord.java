package com.tokyonight.hud.live;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.MotionEvent;
import android.view.View;

/**
 * The next step, a word above the keys at the foot, on the side your thumb was: back home from an app, the one you most likely open next
 * (Forecast.sure: its mix has proved itself, and this one is clearly ahead). Unsure, there is nothing. It goes after ten seconds. The line
 * is always kept free for it, so it never lies on anything and nothing moves when it comes.
 */
final class NextWord extends View {
    private final MetroStart ms; private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG); private HudLauncher.App app; private long at; private float x;

    NextWord(MetroStart ms) { super(ms.l); this.ms = ms; p.setTextSize(15 * ms.sd); p.setTypeface(MetroShade.regular); }

    private final Runnable gone = new Runnable() { public void run() { show(null); } };

    private void show(HudLauncher.App a) {
        app = a;
        at = Motion.now();
        removeCallbacks(gone);
        if (a != null) postDelayed(gone, 10000);
        setContentDescription(a == null ? null : "Next: " + a.label);
        setImportantForAccessibility(a == null ? IMPORTANT_FOR_ACCESSIBILITY_NO : IMPORTANT_FOR_ACCESSIBILITY_YES);
        invalidate();
    }

    /** the forecast was read again after coming home; main thread */
    static void read() {
        MetroStart ms = MetroStart.self;
        if (ms == null || ms.nextWord == null || !ms.l.back) return;
        ms.l.back = false;
        String pkg = Forecast.sure(Math.max(0.3, Ghosts.least(ms.l))); HudLauncher.App a = pkg == null || AppCap.isDefaultDoomscroll(pkg) ? null : ms.byPkg(pkg);
        for (int i = 0; i < 3 && a != null; i++) if (a.key.equals(ms.tray(i))) a = null;
        if (Keep.out(ms.l, "next")) a = null;
        if (a != null) { double n = Rue.n(ms.l, "a:" + a.key); if (n >= 0.3 && !pkg.equals(Forecast.sure(Rue.needs(0.3, n)))) a = null; }                       // taken back here before: it must be surer
        if (a != null) Keep.shown(ms.l, "next");
        ms.nextWord.x = Metro.touchX;
        ms.nextWord.show(a);
    }

    void clear() { if (app != null) show(null); }

    @Override protected void onDraw(Canvas c) {
        if (app == null) return;
        float q = Motion.on(ms.l) ? Math.min(1, (Motion.now() - at) / 260f) : 1; String s = app.label.toLowerCase(java.util.Locale.getDefault());
        float w = p.measureText(s), l = Math.max(0, Math.min(getWidth() - w, x - getLeft() - w / 2));
        p.setColor(HomeTimeline.withA(MetroIcons.app(ms.l, app.cn.getPackageName()), Math.round(255 * q)));
        c.drawText(s, l, getHeight() / 2f + p.getTextSize() * 0.36f, p);
        if (q < 1) postInvalidateOnAnimation();
    }

    @Override public boolean onTouchEvent(MotionEvent e) {
        if (app == null) return false;
        if (e.getActionMasked() == MotionEvent.ACTION_UP) performClick();
        return true;
    }
    @Override public boolean performClick() {
        super.performClick();
        HudLauncher.App a = app;
        if (a == null) return true;
        Keep.used(ms.l, "next"); Rue.took("a:" + a.key, a.label);
        MetroFx.both(this, MetroFx.TICK);
        show(null);
        Morph.record(ms.l, "a:" + a.key);
        ms.l.launch(a);
        return true;
    }
}
