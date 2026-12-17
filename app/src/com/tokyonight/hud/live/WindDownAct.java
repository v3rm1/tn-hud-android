package com.tokyonight.hud.live;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.os.Bundle;
import android.os.SystemClock;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;

import java.util.Locale;

/**
 * Wind-down: a minute of slow breathing before bed, from the evening shutdown tile (or search "wind down"). A ring
 * grows for 4 seconds (breathe in) and shrinks for 6 (breathe out), six breaths, with a soft haptic at each turn and
 * the count; with reduce motion the ring stays still and only the words change. At the end the phone goes into
 * night mode for the night (the muted slate on the lock screen and the screen saver; the mode you had comes back at
 * the first unlock of the morning, Day.unlocked) and the screen goes back to start. A tap ends it early, without
 * the night mode.
 */
public class WindDownAct extends Activity {
    static final long IN = 4000, OUT = 6000, BREATH = IN + OUT;
    static final int BREATHS = 6;
    V v;
    long t0;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        getWindow().setStatusBarColor(0xFF000000); getWindow().setNavigationBarColor(0xFF000000);
        Metro.loadAccent(Prefs.of(this));
        Metro.calm(this);
        v = new V(this);
        setContentView(v);
        t0 = SystemClock.uptimeMillis();
    }

    /** the night mode for tonight: kept until the first unlock of the morning */
    static void night(Context c) {
        SharedPreferences p = Prefs.of(c);
        if (p.getInt("redMode", 0) == 3) return;
        p.edit().putInt("wdRedWas", p.getInt("redMode", 0)).putInt("redMode", 3).putBoolean("wdNight", true).apply();
    }

    /** the morning: the night mode set by wind-down goes back to what it was */
    static void morning(Context c) {
        SharedPreferences p = Prefs.of(c);
        if (!p.getBoolean("wdNight", false)) return;
        p.edit().putInt("redMode", p.getInt("wdRedWas", 0)).remove("wdNight").remove("wdRedWas").apply();
    }

    void done(boolean full) {
        if (full) { night(this); Metro.toast(this, "Night mode on until the morning"); }
        finish();
    }

    final class V extends View {
        final float dp; final Paint q = new Paint(Paint.ANTI_ALIAS_FLAG);
        int lastPhase = -1;
        V(Context c) { super(c); dp = c.getResources().getDisplayMetrics().density; setBackgroundColor(0xFF000000); MetroShade.fonts(c); q.setFontFeatureSettings("tnum"); }

        @Override protected void onDraw(Canvas c) {
            long t = SystemClock.uptimeMillis() - t0;
            if (t >= BREATHS * BREATH) { post(new Runnable() { public void run() { done(true); } }); return; }
            int n = (int) (t / BREATH);
            long in = t % BREATH;
            boolean inhale = in < IN;
            float f = inhale ? in / (float) IN : 1 - (in - IN) / (float) OUT;   // 0 small .. 1 full
            f = (float) (0.5 - 0.5 * Math.cos(Math.PI * f));                  // eased
            int phase = n * 2 + (inhale ? 0 : 1);
            if (phase != lastPhase) { lastPhase = phase; MetroFx.wave(getContext(), new long[]{0, inhale ? 25 : 45}, new int[]{0, inhale ? 90 : 60}); }
            float W = getWidth(), H = getHeight(), cx = W / 2, cy = H * 0.45f;
            float rMin = 46 * dp, rMax = Math.min(W, H) * 0.36f, r = Metro.calm ? (rMin + rMax) / 2 : rMin + (rMax - rMin) * f;
            int acc = SubAppChrome.nightTint(getContext(), Metro.ACCENT);
            float bm = 16 * dp, bl = 16 * dp;
            q.setStyle(Paint.Style.STROKE); q.setStrokeWidth(Math.max(1f, 1.2f * dp)); q.setColor((acc & 0xFFFFFF) | 0x55000000);
            c.drawLine(bm, bm + bl, bm, bm, q); c.drawLine(bm, bm, bm + bl, bm, q);
            c.drawLine(W - bm - bl, bm, W - bm, bm, q); c.drawLine(W - bm, bm, W - bm, bm + bl, q);
            c.drawLine(bm, H - bm - bl, bm, H - bm, q); c.drawLine(bm, H - bm, bm + bl, H - bm, q);
            c.drawLine(W - bm - bl, H - bm, W - bm, H - bm, q); c.drawLine(W - bm, H - bm - bl, W - bm, H - bm, q);

            q.setStyle(Paint.Style.STROKE); q.setStrokeWidth(Math.max(1.5f, 1.8f * dp)); q.setColor((acc & 0xFFFFFF) | 0xCC000000); c.drawCircle(cx, cy, r, q);
            q.setStrokeWidth(Math.max(1, dp)); q.setColor((acc & 0xFFFFFF) | 0x33000000); c.drawCircle(cx, cy, rMax + 10 * dp, q);
            // the minute going round the outer ring
            float sweep = 360f * t / (BREATHS * BREATH);
            q.setStrokeWidth(2 * dp); q.setColor((acc & 0xFFFFFF) | 0x99000000);
            c.drawArc(cx - rMax - 10 * dp, cy - rMax - 10 * dp, cx + rMax + 10 * dp, cy + rMax + 10 * dp, -90, sweep, false, q);
            q.setStyle(Paint.Style.FILL); q.setTextAlign(Paint.Align.CENTER);
            q.setTypeface(MetroShade.light); q.setTextSize(28 * dp); q.setColor(Metro.TEXT);
            c.drawText(inhale ? "breathe in" : "breathe out", cx, cy + 10 * dp, q);
            q.setTypeface(MetroShade.mono(getContext())); q.setTextSize(11 * dp); q.setColor(Metro.SUB); q.setLetterSpacing(0.12f);
            c.drawText("TN-HUD // WIND DOWN", cx, 64 * dp, q);
            long rem = Math.max(0, (BREATHS * BREATH - t + 999) / 1000);
            c.drawText(String.format(Locale.UK, "%d OF %d  \u00b7  %02ds", n + 1, BREATHS, rem), cx, cy + rMax + 50 * dp, q);
            q.setColor(Metro.DIM);
            c.drawText("TAP TO STOP", cx, H - 60 * dp, q);
            q.setLetterSpacing(0);
            postInvalidateOnAnimation();
        }

        @Override public boolean onTouchEvent(MotionEvent e) { if (e.getAction() == MotionEvent.ACTION_UP) done(false); return true; }
    }
}
