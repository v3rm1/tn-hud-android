package com.tokyonight.hud.live;

import android.app.Activity;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.os.Bundle;
import android.view.MotionEvent;
import android.view.View;

import java.util.Locale;

/**
 * The smart alarm ringing (SmartAlarm): over the lock screen, the alarm sound on the alarm stream with vibration,
 * the time and why it rang early. Tap the top half to stop, the bottom half to snooze 5 minutes; it stops by itself
 * after 10 minutes.
 */
public class AlarmAct extends Activity {
    android.media.MediaPlayer mp;
    final android.os.Handler h = new android.os.Handler(android.os.Looper.getMainLooper());
    String why;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        if (android.os.Build.VERSION.SDK_INT >= 27) { setShowWhenLocked(true); setTurnScreenOn(true); }
        getWindow().addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON | android.view.WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED
                | android.view.WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON);   // the older flags too (the manifest is linked against API 23)
        getWindow().setStatusBarColor(0xFF000000); getWindow().setNavigationBarColor(0xFF000000);
        Metro.loadAccent(Prefs.of(this));
        why = getIntent().getStringExtra("why");
        Prefs.of(this).edit().putLong("saAt", 0).apply();
        setContentView(new V(this));
        ring();
        h.postDelayed(new Runnable() { public void run() { stop(); } }, 10 * 60000L);
    }

    void ring() {
        try {
            android.net.Uri u = android.media.RingtoneManager.getActualDefaultRingtoneUri(this, android.media.RingtoneManager.TYPE_ALARM);
            if (u == null) u = android.media.RingtoneManager.getDefaultUri(android.media.RingtoneManager.TYPE_ALARM);
            mp = new android.media.MediaPlayer();
            mp.setAudioAttributes(new android.media.AudioAttributes.Builder().setUsage(android.media.AudioAttributes.USAGE_ALARM)
                    .setContentType(android.media.AudioAttributes.CONTENT_TYPE_SONIFICATION).build());
            mp.setDataSource(this, u);
            mp.setLooping(true);
            mp.prepare();
            mp.setVolume(0.12f, 0.12f);
            mp.start();
            rise(0);
        } catch (Throwable ignored) { }
        MetroFx.wave(this, new long[]{0, 600, 400, 600, 400, 600, 400, 600, 400, 600}, new int[]{0, 255, 0, 255, 0, 255, 0, 255, 0, 255});
    }

    /** the alarm comes up over half a minute instead of starting at full */
    void rise(final int step) {
        if (mp == null) return;
        float v = Math.min(1f, 0.12f + 0.88f * step * step / 900f);
        mp.setVolume(v, v);
        if (step < 30) h.postDelayed(new Runnable() { public void run() { rise(step + 1); } }, 1000);
    }

    void stop() {
        h.removeCallbacksAndMessages(null);
        if (mp != null) { try { mp.stop(); mp.release(); } catch (Throwable ignored) { } mp = null; }
        try { ((android.os.Vibrator) getSystemService(VIBRATOR_SERVICE)).cancel(); } catch (Throwable ignored) { }
        finish();
    }

    void snooze() {
        android.app.AlarmManager am = (android.app.AlarmManager) getSystemService(ALARM_SERVICE);
        android.app.PendingIntent ring = android.app.PendingIntent.getActivity(this, SmartAlarm.REQ, new android.content.Intent(this, AlarmAct.class).putExtra("why", why)
                .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK), android.app.PendingIntent.FLAG_UPDATE_CURRENT | android.app.PendingIntent.FLAG_IMMUTABLE);
        long at = System.currentTimeMillis() + 5 * 60000L;
        try { am.setAlarmClock(new android.app.AlarmManager.AlarmClockInfo(at, ring), ring); } catch (Throwable ignored) { }
        stop();
    }

    @Override protected void onDestroy() { if (mp != null) { try { mp.release(); } catch (Throwable ignored) { } mp = null; } super.onDestroy(); }

    final class V extends View {
        final float dp; final Paint q = new Paint(Paint.ANTI_ALIAS_FLAG); final android.graphics.Path path = new android.graphics.Path();
        V(Context c) { super(c); dp = c.getResources().getDisplayMetrics().density; setBackgroundColor(0xFF000000); MetroShade.fonts(c); q.setFontFeatureSettings("tnum"); }

        void text(Canvas c, String s, float x, float y, float sz, int col, boolean mono) {
            q.setStyle(Paint.Style.FILL); q.setTypeface(mono ? MetroShade.mono(getContext()) : MetroShade.light); q.setTextSize(sz * dp); q.setColor(col); q.setTextAlign(Paint.Align.CENTER);
            q.setLetterSpacing(mono ? 0.14f : 0f);
            c.drawText(s, x, y, q);
            q.setLetterSpacing(0f);
        }

        void plate(Canvas c, float l, float t0, float r, float b, int col, String lbl, String sub) {
            Metro.ncShape(path, l, t0, r, b, 10 * dp, 2 * dp, (r - l) * 0.25f);
            q.setStyle(Paint.Style.FILL); q.setColor(0xFF000000); c.drawPath(path, q);
            q.setStyle(Paint.Style.STROKE); q.setStrokeWidth(Math.max(1.5f, 1.4f * dp)); q.setColor(col); c.drawPath(path, q);
            text(c, lbl, (l + r) / 2f, (t0 + b) / 2f - 2 * dp, 14, col, true);
            text(c, sub, (l + r) / 2f, (t0 + b) / 2f + 16 * dp, 10f, Metro.SUB, true);
        }

        @Override protected void onDraw(Canvas c) {
            float w = getWidth(), h0 = getHeight();
            int acc = SubAppChrome.nightTint(getContext(), Metro.ACCENT);
            float bm = 16 * dp, bl = 18 * dp;
            q.setStyle(Paint.Style.STROKE); q.setStrokeWidth(Math.max(1.5f, 1.5f * dp)); q.setColor((acc & 0xFFFFFF) | 0x88000000);
            c.drawLine(bm, bm + bl, bm, bm, q); c.drawLine(bm, bm, bm + bl, bm, q);
            c.drawLine(w - bm - bl, bm, w - bm, bm, q); c.drawLine(w - bm, bm, w - bm, bm + bl, q);
            c.drawLine(bm, h0 - bm - bl, bm, h0 - bm, q); c.drawLine(bm, h0 - bm, bm + bl, h0 - bm, q);
            c.drawLine(w - bm - bl, h0 - bm, w - bm, h0 - bm, q); c.drawLine(w - bm, h0 - bm - bl, w - bm, h0 - bm, q);

            text(c, "TN-HUD // EARLY ALARM", w / 2, 64 * dp, 11, acc, true);
            text(c, new java.text.SimpleDateFormat("HH:mm", Locale.UK).format(new java.util.Date()), w / 2, h0 * 0.30f, 76, 0xFFFFFFFF, false);
            if (why != null) text(c, why.toUpperCase(Locale.UK), w / 2, h0 * 0.30f + 40 * dp, 12, Metro.SUB, true);

            float px = 28 * dp, ph = 74 * dp;
            plate(c, px, h0 * 0.50f - ph - 14 * dp, w - px, h0 * 0.50f - 14 * dp, acc, "STOP ALARM", "TAP TOP HALF");
            plate(c, px, h0 * 0.50f + 14 * dp, w - px, h0 * 0.50f + 14 * dp + ph, Metro.SUB, "SNOOZE 5 MIN", "TAP BOTTOM HALF");
        }

        @Override public boolean onTouchEvent(MotionEvent e) {
            if (e.getActionMasked() == MotionEvent.ACTION_UP) { MetroFx.haptic(this, MetroFx.TICK); if (e.getY() < getHeight() / 2f) stop(); else snooze(); }
            return true;
        }
    }
}
