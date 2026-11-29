package com.tokyonight.hud.live;

import android.app.Activity;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.media.AudioAttributes;
import android.media.MediaPlayer;
import android.media.RingtoneManager;
import android.os.Bundle;
import android.os.SystemClock;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;

import java.util.Calendar;
import java.util.Locale;

/**
 * The wake-up screen for TN-HUD alarms and the timer: full screen over the lock screen, the alarm sound rising over
 * 30 s with a vibration, "WAKE-UP PROTOCOL", the time decoding in, the label, weather and the first event of the day,
 * and two Night City plates that act on a hold: SNOOZE (9 min) and DISMISS. Left alone for 10 minutes it snoozes.
 */
public class WakeAct extends Activity {
    long kind, id; String label;
    MediaPlayer mp; android.os.Vibrator vib;
    final android.os.Handler h = new android.os.Handler();
    boolean done;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED | WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON
                | WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        try { Activity.class.getMethod("setShowWhenLocked", boolean.class).invoke(this, true); Activity.class.getMethod("setTurnScreenOn", boolean.class).invoke(this, true); } catch (Throwable ignored) { }
        getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_LAYOUT_STABLE | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION);
        long[] due = Alarms.due(this);
        Alarms.schedule(this);                                    // the next one, whatever happens here
        if (due == null) { finish(); return; }                    // a stale launch (nothing is due)
        kind = due[0]; id = due[1];
        Alarms.A a = kind == 1 ? null : Alarms.byId(this, id);
        label = kind == 1 ? "timer" : a != null && a.label != null && !a.label.isEmpty() ? a.label : kind == 2 ? "snoozed" : "alarm";
        setContentView(new Face(this));
        ring();
        h.postDelayed(new Runnable() { public void run() { if (!done) act(0); } }, 600000);   // nobody there: snooze
    }

    void ring() {
        try {
            mp = new MediaPlayer();
            android.net.Uri u = RingtoneManager.getActualDefaultRingtoneUri(this, RingtoneManager.TYPE_ALARM);
            if (u == null) u = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE);
            mp.setDataSource(this, u);
            mp.setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build());
            mp.setLooping(true);
            mp.prepare();
            mp.setVolume(0.15f, 0.15f);
            mp.start();
            final long t0 = SystemClock.uptimeMillis();
            h.post(new Runnable() { public void run() {               // rises to full over 30 s
                if (mp == null) return;
                float v = Math.min(1f, 0.15f + 0.85f * (SystemClock.uptimeMillis() - t0) / 30000f);
                try { mp.setVolume(v, v); } catch (Throwable ignored) { }
                if (v < 1f) h.postDelayed(this, 500);
            } });
        } catch (Throwable ignored) { }
        try {
            vib = (android.os.Vibrator) getSystemService(Context.VIBRATOR_SERVICE);
            vib.vibrate(new long[]{0, 120, 90, 120, 90, 380, 900}, 0, new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).build());
        } catch (Throwable ignored) { }
    }

    void stop() {
        if (mp != null) { try { mp.stop(); mp.release(); } catch (Throwable ignored) { } mp = null; }
        if (vib != null) { try { vib.cancel(); } catch (Throwable ignored) { } }
    }

    /** 0 snooze 9 min, 1 dismiss */
    void act(int which) {
        if (done) return;
        done = true;
        stop();
        if (which == 0) { Alarms.snooze(this, id, 9 * 60000L); Metro.toast(this, "Snoozed · 9 min"); }
        MetroFx.pattern(this, which == 0 ? MetroFx.HACK : MetroFx.GIG);
        h.postDelayed(new Runnable() { public void run() { finish(); } }, 250);
    }

    @Override protected void onDestroy() { stop(); h.removeCallbacksAndMessages(null); super.onDestroy(); }

    @Override public void onBackPressed() { }                    // only the plates end it

    final class Face extends View {
        final NcPlate np;
        final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        final long t0 = SystemClock.uptimeMillis();
        final float dp;
        final RectF[] plates = {new RectF(), new RectF()};
        int holdBar = -1; long holdAt; boolean fired;

        Face(Context c) { super(c); np = new NcPlate(c); dp = c.getResources().getDisplayMetrics().density; setBackgroundColor(0xFF000000); }

        @Override protected void onDraw(Canvas c) {
            float W = getWidth(), H = getHeight(), x = 24 * dp;
            long t = SystemClock.uptimeMillis() - t0;
            int col = kind == 1 ? Metro.ORANGE : Metro.ACCENT;
            float by = (t % 2600) / 2600f * H;
            p.setShader(new LinearGradient(0, by - 140 * dp, 0, by, 0, (0x30 << 24) | (col & 0xFFFFFF), Shader.TileMode.CLAMP));
            c.drawRect(0, by - 140 * dp, W, by, p);
            p.setShader(null);
            np.text(c, kind == 1 ? "timer" : "wake", x - 6 * dp, 160 * dp, 72, MetroShade.light, 0xFF1A1C26);
            np.text(c, kind == 1 ? "TIMER · COMPLETE" : "WAKE-UP PROTOCOL", x, 204 * dp, 13, MetroShade.semi, col);
            Calendar k = Calendar.getInstance();
            boolean h24 = android.text.format.DateFormat.is24HourFormat(getContext());
            String time = new java.text.SimpleDateFormat(h24 ? "HH:mm" : "h:mm", Locale.getDefault()).format(k.getTime());
            String shown = NcPlate.decode(time, t);
            float off = (float) (2.4 * dp * (0.5 + 0.5 * Math.sin(t / 240.0)));
            np.text(c, shown, x - off, 330 * dp, 112, MetroShade.light, 0x9900E5FF);
            np.text(c, shown, x + off, 330 * dp, 112, MetroShade.light, 0x99FF2A6D);
            np.text(c, shown, x, 330 * dp, 112, MetroShade.light, Metro.TEXT);
            np.text(c, NcPlate.decode(label.toLowerCase(Locale.getDefault()), Math.max(0, t - 300)), x, 378 * dp, 30, MetroShade.light, Metro.TEXT);
            HudRenderer.Data d = HudBus.data;
            float y = 420 * dp;
            if (d != null && !Float.isNaN(d.wxTemp)) {
                np.text(c, String.format(Locale.US, "%.0f° · ", d.wxTemp).replace('-', '−') + MetroStart.wmo(d.wxCode).toUpperCase(Locale.getDefault()), x, y, 13, null, Metro.SUB);
                y += 22 * dp;
            }
            if (d != null && d.calN > 0 && d.calT[0] != null) np.text(c, "FIRST JOB · " + d.calT[0].toUpperCase(Locale.getDefault()), x, y, 13, null, Metro.ORANGE);
            float ph = 92 * dp, gap = 14 * dp, bottom = H - 72 * dp;
            plates[1].set(x - 4 * dp, bottom - ph, W - x + 4 * dp, bottom);
            plates[0].set(x - 4 * dp, bottom - 2 * ph - gap, W - x + 4 * dp, bottom - ph - gap);
            float prog = holdBar < 0 ? 0 : Math.min(1, (SystemClock.uptimeMillis() - holdAt) / 450f);
            np.draw(c, plates[0], Metro.ORANGE, "SNOOZE", "HOLD · 9 MIN COOLDOWN", holdBar == 0 ? prog : 0, t, 2);
            np.draw(c, plates[1], Metro.GREEN, "DISMISS", "HOLD · SYSTEMS ONLINE", holdBar == 1 ? prog : 0, t, 0);
            np.text(c, "HOLD A PLATE TO EXECUTE", x, H - 40 * dp, 10, null, Metro.DIM);
            if (prog >= 1 && !fired) { fired = true; act(holdBar); }
            postInvalidateDelayed(holdBar >= 0 ? 16 : 33);
        }

        @Override public boolean onTouchEvent(MotionEvent e) {
            float x = e.getX(), y = e.getY();
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    holdBar = plates[0].contains(x, y) ? 0 : plates[1].contains(x, y) ? 1 : -1;
                    if (holdBar >= 0) { holdAt = SystemClock.uptimeMillis(); fired = false; performHapticFeedback(1); }
                    return true;
                case MotionEvent.ACTION_MOVE:
                    if (holdBar >= 0 && !plates[holdBar].contains(x, y)) holdBar = -1;
                    return true;
                default:
                    if (!fired) holdBar = -1;
                    return true;
            }
        }
    }
}
