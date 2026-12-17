package com.tokyonight.hud.live;

import android.app.Activity;
import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.media.AudioManager;
import android.os.Bundle;
import android.os.SystemClock;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;

import java.util.Locale;

/**
 * Escape call: a made-up incoming call, to get out of a conversation. Search "escape 5" (minutes; "escape 30 s",
 * "escape 5 mum" for the caller's name; the name is kept for next time, pref escName). When it is due the phone
 * rings with your ringtone (vibrates only in vibrate mode, stays silent in silent mode) and shows an incoming call
 * in the call screen's look, over the lock screen. Answer: a running call timer, the screen off at your ear, end
 * when you like. Nothing is dialled and nothing goes into the call log. Rings for 40 seconds at most.
 * Timed twice: a handler in TN-HUD's process (exact) and an inexact alarm in case the process was stopped; the
 * first one rings and the other finds nothing due (pref escAt).
 */
public class EscapeAct extends Activity {
    // ---------------------------------------------------------------- scheduling
    static android.os.Handler main;

    static void schedule(final Context c0, int seconds, String name) {
        final Context c = c0.getApplicationContext();
        String who = name == null || name.trim().isEmpty() ? Prefs.of(c).getString("escName", "Home") : name.trim();
        long at = System.currentTimeMillis() + seconds * 1000L;
        Prefs.of(c).edit().putString("escName", who).putLong("escAt", at).apply();
        if (main == null) main = new android.os.Handler(android.os.Looper.getMainLooper());
        main.removeCallbacksAndMessages(null);
        main.postDelayed(new Runnable() { public void run() { fire(c); } }, seconds * 1000L);
        AlarmManager am = (AlarmManager) c.getSystemService(ALARM_SERVICE);
        PendingIntent pi = PendingIntent.getBroadcast(c, 7700, new Intent(c, Rx.class), PendingIntent.FLAG_UPDATE_CURRENT | 0x04000000 /* FLAG_IMMUTABLE */);
        try { am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at + 2000, pi); } catch (Throwable t) { am.set(AlarmManager.RTC_WAKEUP, at + 2000, pi); }
    }

    static void cancel(Context c) {
        Prefs.of(c).edit().remove("escAt").apply();
        if (main != null) main.removeCallbacksAndMessages(null);
    }

    /** rings when one is due (and only once) */
    static void fire(Context c) {
        long at = Prefs.of(c).getLong("escAt", 0);
        if (at == 0 || System.currentTimeMillis() < at - 3000) return;
        Prefs.of(c).edit().remove("escAt").apply();
        if (System.currentTimeMillis() - at > 10 * 60000L) return;            // far too late to be any use
        try { c.startActivity(new Intent(c, EscapeAct.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_NO_USER_ACTION)); } catch (Throwable ignored) { }
    }

    public static class Rx extends BroadcastReceiver {
        @Override public void onReceive(Context c, Intent i) { fire(c); }
    }

    /** "5" minutes, "30 s", "1.5 m"; the rest of the words is the caller's name. {seconds, name} or null */
    static Object[] parse(String rest) {
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("(?i)^\\s*([0-9]+(?:[.,][0-9]+)?)?\\s*(?:(s|sec|secs|seconds|m|min|mins|minutes)(?=\\s|$))?\\s*(.*)$").matcher(rest == null ? "" : rest);
        if (!m.find()) return null;
        double v = m.group(1) == null ? 1 : Double.parseDouble(m.group(1).replace(',', '.'));
        boolean sec = m.group(2) != null && m.group(2).toLowerCase(Locale.ROOT).startsWith("s");
        int s = (int) Math.round(sec ? v : v * 60);
        if (s < 5 || s > 3 * 3600) return null;
        String name = m.group(3).trim();
        return new Object[]{s, name.isEmpty() ? null : Character.toUpperCase(name.charAt(0)) + name.substring(1)};
    }

    // ---------------------------------------------------------------- the call screen
    V v;
    String name;
    boolean answered;
    long answeredAt;
    android.media.Ringtone tone;
    android.os.Vibrator vib;
    android.os.PowerManager.WakeLock ear;
    final android.os.Handler h = new android.os.Handler();

    @SuppressWarnings("deprecation")
    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED | WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON | WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        if (android.os.Build.VERSION.SDK_INT >= 27) { setShowWhenLocked(true); setTurnScreenOn(true); }
        getWindow().setStatusBarColor(0xFF000000); getWindow().setNavigationBarColor(0xFF000000);
        Metro.loadAccent(Prefs.of(this));
        name = Prefs.of(this).getString("escName", "Home");
        v = new V(this);
        setContentView(v);
        ring();
        h.postDelayed(new Runnable() { public void run() { if (!answered) finish(); } }, 40000);
    }

    void ring() {
        AudioManager am = (AudioManager) getSystemService(AUDIO_SERVICE);
        int mode = am == null ? AudioManager.RINGER_MODE_NORMAL : am.getRingerMode();
        if (mode == AudioManager.RINGER_MODE_SILENT) return;
        if (mode == AudioManager.RINGER_MODE_NORMAL) try {
            tone = android.media.RingtoneManager.getRingtone(this, android.media.RingtoneManager.getActualDefaultRingtoneUri(this, android.media.RingtoneManager.TYPE_RINGTONE));
            if (tone != null) { tone.setStreamType(AudioManager.STREAM_RING); tone.play(); }
        } catch (Throwable ignored) { }
        try {
            vib = (android.os.Vibrator) getSystemService(VIBRATOR_SERVICE);
            if (vib != null && vib.hasVibrator()) vib.vibrate(new long[]{0, 800, 600, 800, 1400}, 0);
        } catch (Throwable ignored) { }
    }

    void quiet() {
        try { if (tone != null) tone.stop(); } catch (Throwable ignored) { }
        try { if (vib != null) vib.cancel(); } catch (Throwable ignored) { }
        tone = null; vib = null;
    }

    void answer() {
        quiet();
        answered = true; answeredAt = SystemClock.uptimeMillis();
        try {                                                      // the screen goes off at your ear, as in a real call
            android.os.PowerManager pm = (android.os.PowerManager) getSystemService(POWER_SERVICE);
            ear = pm.newWakeLock(32 /* PROXIMITY_SCREEN_OFF_WAKE_LOCK */, "tnhud:escape");
            ear.acquire(30 * 60000L);
        } catch (Throwable ignored) { }
        v.invalidate();
    }

    void end() { finish(); }

    @Override protected void onDestroy() {
        quiet();
        h.removeCallbacksAndMessages(null);
        try { if (ear != null && ear.isHeld()) ear.release(); } catch (Throwable ignored) { }
        super.onDestroy();
    }

    @Override public void onBackPressed() { if (!answered) end(); }

    final class V extends View {
        final float dp; final Paint q = new Paint(Paint.ANTI_ALIAS_FLAG); final Path path = new Path();
        RectF left = new RectF(), right = new RectF();

        V(Context c) { super(c); dp = c.getResources().getDisplayMetrics().density; setBackgroundColor(0xFF000000); MetroShade.fonts(c); q.setFontFeatureSettings("tnum"); }

        void text(Canvas c, String s, float x, float y, float sz, int col, boolean mono) {
            q.setStyle(Paint.Style.FILL); q.setColor(col); q.setTextAlign(Paint.Align.CENTER); q.setTextSize(sz * dp);
            q.setTypeface(mono ? MetroShade.mono(getContext()) : MetroShade.light); q.setLetterSpacing(mono ? 0.14f : 0);
            c.drawText(s, x, y, q); q.setLetterSpacing(0);
        }

        void plate(Canvas c, RectF r, int col, String s) {
            Metro.ncShape(path, r.left, r.top, r.right, r.bottom, r.height() * 0.25f, 2 * dp, r.width() * 0.3f);
            q.setStyle(Paint.Style.FILL); q.setColor(0xFF000000); c.drawPath(path, q);
            q.setStyle(Paint.Style.STROKE); q.setStrokeWidth(Math.max(1, 1.5f * dp)); q.setColor(col); c.drawPath(path, q);
            text(c, s, r.centerX(), r.centerY() + 5 * dp, 13, col, true);
        }

        @Override protected void onDraw(Canvas c) {
            float W = getWidth(), H = getHeight(), cx = W / 2;
            long t = SystemClock.uptimeMillis();
            int bc = answered ? Metro.GREEN : Metro.ACCENT;
            float bm = 16 * dp, bl = 18 * dp;
            q.setStyle(Paint.Style.STROKE); q.setStrokeWidth(Math.max(1.5f, 1.5f * dp)); q.setColor((bc & 0xFFFFFF) | 0x88000000);
            c.drawLine(bm, bm + bl, bm, bm, q); c.drawLine(bm, bm, bm + bl, bm, q);
            c.drawLine(W - bm - bl, bm, W - bm, bm, q); c.drawLine(W - bm, bm, W - bm, bm + bl, q);
            c.drawLine(bm, H - bm - bl, bm, H - bm, q); c.drawLine(bm, H - bm, bm + bl, H - bm, q);
            c.drawLine(W - bm - bl, H - bm, W - bm, H - bm, q); c.drawLine(W - bm, H - bm - bl, W - bm, H - bm, q);
            text(c, answered ? "TRANSMISSION OPEN" : "INCOMING TRANSMISSION", cx, H * 0.2f, 12, bc, true);
            String n = name.toUpperCase(Locale.getDefault());
            float sz = 44;
            q.setTypeface(MetroShade.light); q.setTextSize(sz * dp);
            while (sz > 22 && q.measureText(n) > W - 32 * dp) { sz -= 2; q.setTextSize(sz * dp); }
            text(c, n, cx, H * 0.32f, sz, Metro.TEXT, false);
            if (answered) {
                long s = (t - answeredAt) / 1000;
                text(c, String.format(Locale.ROOT, "%02d:%02d", s / 60, s % 60), cx, H * 0.38f, 14, Metro.SUB, true);
                float bw = W * 0.5f;
                right.set(cx - bw / 2, H * 0.78f, cx + bw / 2, H * 0.78f + 60 * dp); left.setEmpty();
                plate(c, right, 0xFFF7768E, "END");
                postInvalidateDelayed(1000 - (t - answeredAt) % 1000);
            } else {
                text(c, "MOBILE", cx, H * 0.38f, 12, Metro.SUB, true);
                float ph = 1f + 0.04f * (float) Math.sin(t / 180.0);   // the ring: a slow pulse
                q.setStyle(Paint.Style.STROKE); q.setStrokeWidth(Math.max(1, dp)); q.setColor((Metro.ACCENT & 0xFFFFFF) | 0x55000000);
                c.drawCircle(cx, H * 0.55f, 54 * dp * ph, q); c.drawCircle(cx, H * 0.55f, 72 * dp * ph, q);
                float bw = (W - 3 * 24 * dp) / 2;
                left.set(24 * dp, H * 0.78f, 24 * dp + bw, H * 0.78f + 60 * dp);
                right.set(W - 24 * dp - bw, H * 0.78f, W - 24 * dp, H * 0.78f + 60 * dp);
                plate(c, left, 0xFFF7768E, "DECLINE");
                plate(c, right, Metro.GREEN, "ANSWER");
                if (!Metro.calm) postInvalidateOnAnimation();
            }
        }

        @Override public boolean onTouchEvent(MotionEvent e) {
            if (e.getAction() != MotionEvent.ACTION_UP) return true;
            if (answered) { if (right.contains(e.getX(), e.getY())) end(); return true; }
            if (left.contains(e.getX(), e.getY())) end();
            else if (right.contains(e.getX(), e.getY())) answer();
            return true;
        }
    }
}
