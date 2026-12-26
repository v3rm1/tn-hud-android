package com.tokyonight.hud.live;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.RectF;
import android.media.AudioManager;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;

/**
 * TN-HUD Volume Rail (pref "tkVol"): intercepts hardware volume keys in ShadeService to draw a slim
 * Tokyo Night vertical chamfered volume rail on the right edge (Media, Ring, Alarm, Call + mute toggle
 * + active Bluetooth device name) instead of One UI's rounded volume pill.
 */
final class VolumeRail extends View {
    static final int ASSISTANT = 11;                               // AudioManager.STREAM_ASSISTANT: Android 17 gave the assistant's voice its own volume
    static final int[] STREAMS = streams(android.os.Build.VERSION.SDK_INT);
    static final String[] LABELS = {"MED", "RNG", "ALM", "CAL", "ASK"};

    /** the volumes this Android has (pure) */
    static int[] streams(int sdk) {
        int[] s = {AudioManager.STREAM_MUSIC, AudioManager.STREAM_RING, AudioManager.STREAM_ALARM, AudioManager.STREAM_VOICE_CALL, ASSISTANT};
        return sdk >= 37 ? s : java.util.Arrays.copyOf(s, 4);
    }


    final WindowManager wm;
    final AudioManager am;
    final Handler h = new Handler(Looper.getMainLooper());
    final float dp, sd;
    final android.text.TextPaint p = new android.text.TextPaint(Paint.ANTI_ALIAS_FLAG);
    final Path path = new Path();
    final RectF r = new RectF();
    boolean shown, expanded;
    int activeStream = AudioManager.STREAM_MUSIC;
    int repeatDir;
    final Runnable autoHide = new Runnable() { public void run() { hide(); } };
    final Runnable repeatRun = new Runnable() { public void run() {
        if (repeatDir == 0) return;
        nudge(repeatDir);
        h.postDelayed(this, 105L);
    } };

    VolumeRail(Context c, WindowManager wm) {
        super(c);
        this.wm = wm;
        this.am = (AudioManager) c.getSystemService(Context.AUDIO_SERVICE);
        dp = c.getResources().getDisplayMetrics().density;
        sd = c.getResources().getDisplayMetrics().scaledDensity;
        p.setFontFeatureSettings("tnum");
    }

    /** handles VOLUME_UP / VOLUME_DOWN with hold-to-repeat; returns true when consumed */
    boolean onVolumeKey(int keyCode, int action) {
        if (am == null) return false;
        int dir = keyCode == KeyEvent.KEYCODE_VOLUME_UP ? 1 : -1;
        if (action == KeyEvent.ACTION_DOWN) {
            if (repeatDir != dir) {
                h.removeCallbacks(repeatRun);
                repeatDir = dir;
                activeStream = pickStream();
                nudge(dir);
                h.postDelayed(repeatRun, 360L);
            }
        } else if (action == KeyEvent.ACTION_UP) {
            repeatDir = 0;
            h.removeCallbacks(repeatRun);
        }
        return true;
    }

    /** steps volume cleanly: exact 5% jumps when max >= 20, else +-1 hardware step */
    static int nextIndex(int cur, int max, int dir) {
        if (max <= 0) return 0;
        if (max >= 20) {
            int curPct = Math.round(cur * 20f / max) * 5;
            int wantPct = Math.max(0, Math.min(100, curPct + dir * 5));
            int want = Math.round(wantPct * max / 100f);
            if (want == cur) want = Math.max(0, Math.min(max, cur + dir));
            return want;
        }
        return Math.max(0, Math.min(max, cur + dir));
    }

    static int displayPct5(int cur, int max) {
        if (cur <= 0 || max <= 0) return 0;
        if (cur >= max) return 100;
        return Math.max(5, Math.min(95, Math.round(cur * 20f / max) * 5));
    }

    void nudge(int dir) {
        if (am == null) return;
        try {
            int max = Math.max(1, am.getStreamMaxVolume(activeStream));
            int cur = am.getStreamVolume(activeStream);
            int want = nextIndex(cur, max, dir);
            am.setStreamVolume(activeStream, want, 0);
        } catch (Throwable ignored) { }
        show();
    }

    int pickStream() {
        if (am == null) return AudioManager.STREAM_MUSIC;
        int mode = am.getMode();
        if (mode == AudioManager.MODE_IN_CALL || mode == AudioManager.MODE_IN_COMMUNICATION) return AudioManager.STREAM_VOICE_CALL;
        if (STREAMS.length > 4 && Voice.speaking()) return ASSISTANT;   // while Ask speaks the keys are its own
        return AudioManager.STREAM_MUSIC;
    }

    void show() {
        h.removeCallbacks(autoHide);
        h.postDelayed(autoHide, expanded ? 4500L : 2600L);
        animate().cancel();
        if (!shown) {
            WindowManager.LayoutParams lp = new WindowManager.LayoutParams(
                    Math.round((expanded ? 12 + 46 * STREAMS.length : 58) * dp), Math.round(230 * dp),
                    WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                    PixelFormat.TRANSLUCENT);
            lp.gravity = Gravity.END | Gravity.CENTER_VERTICAL;
            lp.x = Math.round(10 * dp);
            setAlpha(0f);
            setTranslationX(12 * dp);
            try { wm.addView(this, lp); shown = true; } catch (Throwable ignored) { }
            if (shown) animate().alpha(1f).translationX(0f).setDuration(110L).setInterpolator(new android.view.animation.DecelerateInterpolator(2f)).start();
        } else {
            setAlpha(1f);
            setTranslationX(0f);
            updateSize();
            invalidate();
        }
    }

    void updateSize() {
        if (!shown) return;
        try {
            WindowManager.LayoutParams lp = (WindowManager.LayoutParams) getLayoutParams();
            int wantW = Math.round((expanded ? 12 + 46 * STREAMS.length : 58) * dp);
            if (lp.width != wantW) { lp.width = wantW; wm.updateViewLayout(this, lp); }
        } catch (Throwable ignored) { }
    }

    void hide() {
        repeatDir = 0;
        h.removeCallbacks(repeatRun);
        h.removeCallbacks(autoHide);
        expanded = false;
        if (shown) {
            animate().cancel();
            animate().alpha(0f).translationX(10 * dp).setDuration(110L).withEndAction(new Runnable() {
                public void run() {
                    if (shown) {
                        shown = false;
                        try { wm.removeView(VolumeRail.this); } catch (Throwable ignored) { }
                    }
                }
            }).start();
        }
    }

    @Override protected void onDraw(Canvas c) {
        if (am == null) return;
        float W = getWidth(), H = getHeight();
        r.set(dp, dp, W - dp, H - dp);
        cut(r, 10 * dp);
        p.setStyle(Paint.Style.FILL); p.setColor(0xFA000000); c.drawPath(path, p);
        p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(Math.max(1f, 1.3f * dp)); p.setColor(Metro.ACCENT); c.drawPath(path, p);

        int count = expanded ? STREAMS.length : 1;
        float colW = (W - 12 * dp) / count;
        float top = 34 * dp, bot = H - 36 * dp;
        for (int i = 0; i < count; i++) {
            int st = expanded ? STREAMS[i] : activeStream;
            String lbl = expanded ? LABELS[i] : labelOf(st);
            int max = Math.max(1, am.getStreamMaxVolume(st));
            int cur = am.getStreamVolume(st);
            float f = Math.max(0f, Math.min(1f, cur / (float) max));
            float cx = 6 * dp + i * colW + colW / 2f;
            float bw = Math.min(16 * dp, colW * 0.44f);
            // label + active stream underline tick
            p.setStyle(Paint.Style.FILL); p.setTypeface(MetroShade.mono(getContext())); p.setTextAlign(Paint.Align.CENTER);
            p.setTextSize(10 * sd); p.setColor(st == activeStream ? Metro.ACCENT : Metro.DIM);
            c.drawText(Calm.say(lbl), cx, 22 * dp, p);
            if (st == activeStream) {
                p.setColor(Metro.ACCENT);
                c.drawRect(cx - bw * 0.45f, 26 * dp, cx + bw * 0.45f, 27.5f * dp, p);
            }
            // track
            p.setColor(Metro.RULE);
            c.drawRect(cx - bw / 2, top, cx + bw / 2, bot, p);
            // fill
            float fh = (bot - top) * f;
            p.setColor(cur == 0 ? HomeData.RED : st == activeStream ? Metro.ACCENT : HomeData.BLUE);
            c.drawRect(cx - bw / 2, bot - fh, cx + bw / 2, bot, p);
            // 25% / 50% / 75% scale ticks
            p.setColor(0xFF000000);
            for (int q = 1; q <= 3; q++) {
                float ty = bot - (bot - top) * (q * 0.25f);
                c.drawRect(cx - bw / 2, ty - 0.6f * dp, cx + bw / 2, ty + 0.6f * dp, p);
            }
            // percentage / mute (clean multiples of 5, tabular figures)
            p.setTextSize(10 * sd); p.setColor(cur == 0 ? HomeData.RED : Metro.TEXT);
            c.drawText(Calm.say(cur == 0 ? "MUTE" : String.valueOf(displayPct5(cur, max))), cx, H - 14 * dp, p);
        }
        // top-left expand/collapse dot hint
        p.setTextSize(10 * sd); p.setColor(Metro.DIM); p.setTextAlign(Paint.Align.CENTER);
        String bt = btName();
        if (!expanded && !bt.isEmpty()) c.drawText(Calm.say(Metro.shrink(p, bt, W - 8 * dp)), W / 2f, H - 4 * dp, p);
    }

    static String labelOf(int st) {
        for (int i = 0; i < STREAMS.length; i++) if (STREAMS[i] == st) return LABELS[i];
        return "MED";
    }

    String btName() {
        try {
            for (Devices.D dv : Devices.connected()) if (Devices.ears(dv)) return Devices.shortName(dv.name);
        } catch (Throwable ignored) { }
        return "";
    }

    void cut(RectF q, float k) { Metro.cutRect(path, q, k); }

    @Override public boolean onTouchEvent(MotionEvent e) {
        if (am == null) return true;
        h.removeCallbacks(autoHide);
        h.postDelayed(autoHide, expanded ? 4500L : 2600L);
        float x = e.getX(), y = e.getY(), W = getWidth(), H = getHeight();
        float top = 34 * dp, bot = H - 36 * dp;
        int act = e.getActionMasked();
        if (act == MotionEvent.ACTION_DOWN && y < top) {
            expanded = !expanded;
            updateSize();
            invalidate();
            return true;
        }
        int count = expanded ? STREAMS.length : 1;
        int col = Math.max(0, Math.min(count - 1, (int) ((x - 6 * dp) / ((W - 12 * dp) / count))));
        int st = expanded ? STREAMS[col] : activeStream;
        if (act == MotionEvent.ACTION_DOWN && y > bot) {
            int cur = am.getStreamVolume(st), max = Math.max(1, am.getStreamMaxVolume(st));
            try { am.setStreamVolume(st, cur == 0 ? Math.max(1, max / 3) : 0, 0); } catch (Throwable ignored) { }
            invalidate();
            return true;
        }
        if ((act == MotionEvent.ACTION_DOWN || act == MotionEvent.ACTION_MOVE) && y >= top && y <= bot) {
            float f = Math.max(0f, Math.min(1f, (bot - y) / (bot - top)));
            int max = Math.max(1, am.getStreamMaxVolume(st));
            int want = Math.round(f * max);
            if (want != am.getStreamVolume(st)) {
                try { am.setStreamVolume(st, want, 0); } catch (Throwable ignored) { }
                invalidate();
            }
        }
        return true;
    }
}
