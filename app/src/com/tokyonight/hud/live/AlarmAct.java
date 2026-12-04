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
        try { Activity.class.getMethod("setShowWhenLocked", boolean.class).invoke(this, true); Activity.class.getMethod("setTurnScreenOn", boolean.class).invoke(this, true); } catch (Throwable ignored) { }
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
            mp.start();
        } catch (Throwable ignored) { }
        MetroFx.wave(this, new long[]{0, 600, 400, 600, 400, 600, 400, 600, 400, 600}, new int[]{0, 255, 0, 255, 0, 255, 0, 255, 0, 255});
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
        final float dp; final Paint q = new Paint(Paint.ANTI_ALIAS_FLAG);
        V(Context c) { super(c); dp = c.getResources().getDisplayMetrics().density; setBackgroundColor(0xFF000000); MetroShade.fonts(c); }

        void text(Canvas c, String s, float x, float y, float sz, int col, boolean mono) {
            q.setStyle(Paint.Style.FILL); q.setTypeface(mono ? MetroShade.mono(getContext()) : MetroShade.light); q.setTextSize(sz * dp); q.setColor(col); q.setTextAlign(Paint.Align.CENTER);
            c.drawText(s, x, y, q);
        }

        @Override protected void onDraw(Canvas c) {
            float w = getWidth(), h0 = getHeight();
            text(c, "TN-HUD // EARLY ALARM", w / 2, 60 * dp, 11, Metro.ACCENT, true);
            text(c, new java.text.SimpleDateFormat("HH:mm", Locale.UK).format(new java.util.Date()), w / 2, h0 * 0.3f, 72, 0xFFFFFFFF, false);
            if (why != null) text(c, why.toUpperCase(Locale.UK), w / 2, h0 * 0.3f + 40 * dp, 13, 0xCCFFFFFF, true);
            q.setColor(0x33FFFFFF); c.drawLine(32 * dp, h0 / 2, w - 32 * dp, h0 / 2, q);
            text(c, "TAP ABOVE TO STOP", w / 2, h0 / 2 - 24 * dp, 12, Metro.ACCENT, true);
            text(c, "TAP BELOW TO SNOOZE 5 MIN", w / 2, h0 / 2 + 40 * dp, 12, 0x99FFFFFF, true);
        }

        @Override public boolean onTouchEvent(MotionEvent e) {
            if (e.getActionMasked() == MotionEvent.ACTION_UP) { if (e.getY() < getHeight() / 2f) stop(); else snooze(); }
            return true;
        }
    }
}
