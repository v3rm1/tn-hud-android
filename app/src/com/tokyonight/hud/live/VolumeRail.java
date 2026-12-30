package com.tokyonight.hud.live;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Shader;
import android.media.AudioManager;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.WindowManager;

/**
 * The volume on the thread (pref tkVol), in place of One UI's: the volume keys bring a piece of the thread at the right edge, lit up to
 * how loud it is, a leaf at that height with the number, what it is and where it plays. A finger along it sets it; a tap on the words
 * (it is drawn to where you usually stop, Notch) brings every volume there is, a line each, and a tap on one of those names silences it or brings it back.
 */
final class VolumeRail extends View {
    static final int ASSISTANT = 11;                               // AudioManager.STREAM_ASSISTANT: Android 17 gave the assistant's voice its own volume
    static final int[] STREAMS = streams(android.os.Build.VERSION.SDK_INT);
    static final String[] NAMES = {"music", "ringing", "alarm", "call", "ask"};
    private static final int WIDE = 150, TALL = 280, ROW = 56, ALL_WIDE = 280, EDGE = 14, TOP = 26;   // dp

    /** the volumes this Android has (pure) */
    static int[] streams(int sdk) {
        int[] s = {AudioManager.STREAM_MUSIC, AudioManager.STREAM_RING, AudioManager.STREAM_ALARM, AudioManager.STREAM_VOICE_CALL, ASSISTANT};
        return sdk >= 37 ? s : java.util.Arrays.copyOf(s, 4);
    }

    private final android.graphics.PathEffect round;
    private final WindowManager wm; private final AudioManager am; private final Handler h = new Handler(Looper.getMainLooper()); private final float dp, sd;
    private final android.text.TextPaint p = new android.text.TextPaint(Paint.ANTI_ALIAS_FLAG); private final android.graphics.Path way = new android.graphics.Path();
    private boolean shown, all, moved; private int now = AudioManager.STREAM_MUSIC, held, on = -1; private float x0, y0;
    private final int[] was = new int[STREAMS.length];              // how loud each was before it was silenced here
    private final java.util.HashMap<Integer, java.util.ArrayList<double[]>> notches = new java.util.HashMap<Integer, java.util.ArrayList<double[]>>(); private final int[] from = new int[STREAMS.length]; private boolean ticked;      // what each was as this came up
    private java.util.ArrayList<double[]> notches(int stream) { java.util.ArrayList<double[]> L = notches.get(stream); if (L == null) notches.put(stream, L = Notch.here(getContext(), "volume " + NAMES[at(stream)])); return L; }
    private final Runnable away = new Runnable() { public void run() { hide(); } };
    private final Runnable again = new Runnable() { public void run() { if (held == 0) return; nudge(held); h.postDelayed(this, 105L); } };

    VolumeRail(Context c, WindowManager wm) {
        super(c);
        this.wm = wm;
        am = (AudioManager) c.getSystemService(Context.AUDIO_SERVICE);
        dp = c.getResources().getDisplayMetrics().density;
        sd = c.getResources().getDisplayMetrics().scaledDensity;
        MetroShade.fonts(c);
        round = new android.graphics.CornerPathEffect(6 * dp);
        p.setFontFeatureSettings("tnum");
    }

    // ---- the keys

    /** the volume keys, a hold repeats; true when taken */
    boolean onVolumeKey(int key, int action) {
        if (am == null) return false; int dir = key == KeyEvent.KEYCODE_VOLUME_UP ? 1 : -1;
        if (action == KeyEvent.ACTION_DOWN && held != dir) { h.removeCallbacks(again); held = dir; now = pick(); nudge(dir); h.postDelayed(again, 360L); }
        else if (action == KeyEvent.ACTION_UP) { held = 0; h.removeCallbacks(again); }
        return true;
    }
    private int pick() {
        int m = am.getMode(); if (m == AudioManager.MODE_IN_CALL || m == AudioManager.MODE_IN_COMMUNICATION) return AudioManager.STREAM_VOICE_CALL;
        return STREAMS.length > 4 && Voice.speaking() ? ASSISTANT : AudioManager.STREAM_MUSIC;      // while Ask speaks the keys are its own
    }
    private void nudge(int dir) { if (!shown) begin(); set(now, nextIndex(am.getStreamVolume(now), Math.max(1, am.getStreamMaxVolume(now)), dir)); show(); }

    /** a step: 5 % where the volume has twenty steps or more, else one of its own */
    static int nextIndex(int cur, int max, int dir) {
        if (max <= 0) return 0; if (max < 20) return Math.max(0, Math.min(max, cur + dir));
        int want = Math.round(Math.max(0, Math.min(100, Math.round(cur * 20f / max) * 5 + dir * 5)) * max / 100f); return want == cur ? Math.max(0, Math.min(max, cur + dir)) : want;
    }
    static int displayPct5(int cur, int max) { return cur <= 0 || max <= 0 ? 0 : cur >= max ? 100 : Math.max(5, Math.min(95, Math.round(cur * 20f / max) * 5)); }

    private void set(int stream, int v) {
        if (v == am.getStreamVolume(stream)) return;
        try { am.setStreamVolume(stream, v, 0); } catch (SecurityException no) { Metro.toast(getContext(), "Do Not Disturb keeps that volume"); }   // ringing to or from silence needs its access
        invalidate();
    }
    private void mute(int i) {
        int v = am.getStreamVolume(STREAMS[i]), mx = Math.max(1, am.getStreamMaxVolume(STREAMS[i]));
        if (v > 0) was[i] = v;
        set(STREAMS[i], v > 0 ? 0 : was[i] > 0 ? was[i] : Math.max(1, mx / 3));
    }

    private void begin() { for (int i = 0; i < STREAMS.length; i++) from[i] = am.getStreamVolume(STREAMS[i]); }

    // ---- there and gone

    private int wide() { return Math.round((all ? ALL_WIDE : WIDE) * dp); }
    private int tall() { return Math.round((all ? STREAMS.length * ROW * Math.max(1, sd / dp) + 24 : TALL) * dp); }
    private void stay() { h.removeCallbacks(away); h.postDelayed(away, all ? 4500L : 2600L); }

    private void show() {
        stay(); animate().cancel(); setTranslationX(0); setAlpha(1);
        if (shown) {
            WindowManager.LayoutParams lp = (WindowManager.LayoutParams) getLayoutParams();
            if (lp.width != wide()) { lp.width = wide(); lp.height = tall(); wm.updateViewLayout(this, lp); }
            invalidate();
            return;
        }
        notches.clear();
        WindowManager.LayoutParams lp = new WindowManager.LayoutParams(wide(), tall(), WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY, WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN, PixelFormat.TRANSLUCENT);
        lp.gravity = Gravity.END | Gravity.CENTER_VERTICAL;
        try { wm.addView(this, lp); shown = true; } catch (RuntimeException t) { Incidents.fail(getContext(), "the volume", t); return; }
        if (Motion.on(getContext())) { setTranslationX(24 * dp); setAlpha(0); animate().alpha(1).translationX(0).setDuration(140); }
    }
    void hide() {
        held = 0; h.removeCallbacks(again); h.removeCallbacks(away); if (!shown) return; animate().cancel();
        for (int i = 0; i < STREAMS.length; i++) { int v = am.getStreamVolume(STREAMS[i]); if (v != from[i]) Notch.stopped(getContext(), "volume " + NAMES[i], part(STREAMS[i])); from[i] = v; }        // where it was left
        animate().alpha(0).translationX(24 * dp).setDuration(140).withEndAction(new Runnable() { public void run() { if (!shown) return; shown = all = false; wm.removeView(VolumeRail.this); } });
    }

    // ---- what it looks like

    private float foot() { return getHeight() - TOP * dp; }
    private static int colour(int i) { return new int[]{HomeData.VIOLET, HomeData.CYAN, HomeData.ORANGE, HomeData.GREEN, HomeData.BLUE}[i]; }
    private static int at(int stream) { for (int i = 0; i < STREAMS.length; i++) if (STREAMS[i] == stream) return i; return 0; }
    private float part(int stream) { return Math.max(0, Math.min(1, am.getStreamVolume(stream) / (float) Math.max(1, am.getStreamMaxVolume(stream)))); }
    private String says(int stream) { int v = am.getStreamVolume(stream); return v == 0 ? "off" : String.valueOf(displayPct5(v, am.getStreamMaxVolume(stream))); }

    private void line(Canvas c, float xa, float ya, float xb, float yb, int col, float w) {
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(w * dp);
        p.setColor(col);
        c.drawLine(xa, ya, xb, yb, p);
        p.setStyle(Paint.Style.FILL);
    }
    private void word(Canvas c, String s, float x, float y, float size, int col, android.graphics.Typeface f, Paint.Align a) {
        p.setTypeface(f);
        p.setTextSize(size * sd);
        p.setColor(col);
        p.setTextAlign(a);
        c.drawText(s, x, Metro.mid(p, y), p);
    }

    @Override protected void onDraw(Canvas c) {
        float W = getWidth(), H = getHeight(), X = W - EDGE * dp;
        // black that fades into the app
        p.setStyle(Paint.Style.FILL);
        p.setShader(new LinearGradient(0, 0, all ? 34 * dp : W * 0.5f, 0, 0, 0xFF000000, Shader.TileMode.CLAMP));
        c.drawRect(0, 0, W, H, p);
        p.setShader(null);
        if (all) { every(c, X); return; }
        int i = at(now), col = colour(i); float top = TOP * dp, y = foot() - (foot() - top) * part(now), end = X - 30 * dp;
        line(c, X, top, X, foot(), 0xFF2A2E42, 1.5f); if (y < foot()) line(c, X, y, X, foot(), col, 3);
        for (double[] n : notches(now)) { float ny = foot() - (foot() - top) * (float) n[0]; line(c, X + 5 * dp, ny, X + 11 * dp, ny, Metro.SUB, 1.4f); }
        float ly = Math.max(top + 14 * dp, Math.min(foot() - 34 * sd, y));
        way.reset();
        way.moveTo(X, y);
        way.lineTo(X - 15 * dp, y);
        way.lineTo(X - 15 * dp, ly);
        way.lineTo(end, ly);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(1.5f * dp);
        p.setColor(col);
        p.setPathEffect(round);
        c.drawPath(way, p);
        p.setPathEffect(null);
        p.setStyle(Paint.Style.FILL);
        word(c, says(now), end - 10 * dp, ly, 30, col, MetroShade.light, Paint.Align.RIGHT); word(c, NAMES[i], end - 10 * dp, ly + 24 * sd, 13, Metro.SUB, MetroShade.regular, Paint.Align.RIGHT);
        String b = where(); if (!b.isEmpty()) { p.setTextSize(13 * sd); word(c, Metro.shrink(p, b, end - 14 * dp), end - 10 * dp, ly + 42 * sd, 13, Metro.DIM, MetroShade.regular, Paint.Align.RIGHT); }
    }
    /** a row each: its name against the thread, how loud at the left, the line under both */
    private void every(Canvas c, float X) {
        float step = (getHeight() - 24 * dp) / STREAMS.length, a = 40 * dp, b = X - 30 * dp; line(c, X, 8 * dp, X, getHeight() - 8 * dp, 0xFF565F89, 1.5f);
        for (int i = 0; i < STREAMS.length; i++) {
            float y = 12 * dp + i * step, ny = y + step * 0.36f, ly = y + step * 0.76f; boolean off = am.getStreamVolume(STREAMS[i]) == 0; int col = colour(i);
            line(c, X, ny, b + 8 * dp, ny, col, 1.5f);
            word(c, NAMES[i], b, ny, 16, off ? Metro.DIM : Metro.TEXT, MetroShade.regular, Paint.Align.RIGHT);
            word(c, says(STREAMS[i]), a, ny, 16, off ? Metro.DIM : col, MetroShade.light, Paint.Align.LEFT);
            line(c, a, ly, b, ly, 0xFF2A2E42, 1.5f); if (!off) line(c, a, ly, a + (b - a) * part(STREAMS[i]), ly, col, 3); for (double[] n : notches(STREAMS[i])) { float nx = a + (b - a) * (float) n[0]; line(c, nx, ly + 5 * dp, nx, ly + 10 * dp, Metro.SUB, 1.4f); }
        }
    }
    private String where() { for (Devices.D d : Devices.connected()) if (Devices.ears(d)) return Devices.shortName(d.name).toLowerCase(java.util.Locale.getDefault()); return ""; }

    // ---- a finger

    @Override public boolean onTouchEvent(MotionEvent e) {
        stay(); float x = e.getX(), y = e.getY();
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN: x0 = x;
            y0 = y;
            moved = false;
            on = all ? Math.max(0, Math.min(STREAMS.length - 1, (int) ((y - 12 * dp) / ((getHeight() - 24 * dp) / STREAMS.length)))) : -1;
            return true;
            case MotionEvent.ACTION_MOVE:
                if (!moved && Math.hypot(x - x0, y - y0) > ViewConfiguration.get(getContext()).getScaledTouchSlop()) moved = true;
                if (moved) slide(x, y); return true;
            case MotionEvent.ACTION_UP:
                if (moved) return true;
                if (all) {
                    float a = 40 * dp, b = getWidth() - (EDGE + 30) * dp, step = (getHeight() - 24 * dp) / STREAMS.length;
                    if (y - 12 * dp - on * step > step * 0.58f && x > a - 8 * dp && x < b + 8 * dp) slide(x, y);
                    else mute(on);
                }
                else if (x > getWidth() - 40 * dp) slide(x, y); else { all = true; show(); }
                return true;
            default: return true;
        }
    }
    private void slide(float x, float y) {
        int s = all ? STREAMS[on] : now; float a = 40 * dp, b = getWidth() - (EDGE + 30) * dp, q = all ? (x - a) / (b - a) : (foot() - y) / (foot() - TOP * dp);
        q = (float) Notch.pull(notches(s), Math.max(0, Math.min(1, q))); boolean t = Notch.on(notches(s), q); if (t && !ticked) performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK); ticked = t;
        set(s, Math.round(Math.max(0, Math.min(1, q)) * Math.max(1, am.getStreamMaxVolume(s))));
    }
}
