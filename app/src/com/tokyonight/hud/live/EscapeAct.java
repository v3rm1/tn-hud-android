package com.tokyonight.hud.live;

import android.app.Activity;
import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.media.AudioManager;
import android.os.Bundle;
import android.os.SystemClock;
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
public class EscapeAct extends Activity implements App.FullBleed {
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
        getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_LAYOUT_STABLE | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION);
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
        v.changed();
    }

    void end() { finish(); }

    @Override protected void onDestroy() {
        quiet();
        h.removeCallbacksAndMessages(null);
        try { if (ear != null && ear.isHeld()) ear.release(); } catch (Throwable ignored) { }
        super.onDestroy();
    }

    @Override public void onBackPressed() { if (!answered) end(); }

    /** the real call screen's look; mute and speaker only look pressed */
    final class V extends CallView {
        private boolean mute, loud;
        V(Context c) { super(c); }
        @Override Now read() {
            Now n = new Now();
            n.who = name;
            n.ringing = !answered;
            n.talking = answered;
            n.seconds = answered ? (SystemClock.uptimeMillis() - answeredAt) / 1000 : 0;
            n.when = answered ? length(n.seconds) : Day.hm(System.currentTimeMillis());
            n.known.add("mobile");
            if (!answered) return n;
            n.words.add(new Word("mute", mute ? "on" : "", mute ? HomeData.ORANGE : Metro.TEXT, false, new Runnable() { public void run() { mute = !mute; } }));
            n.words.add(new Word("speaker", loud ? "on" : "", loud ? HomeData.GREEN : Metro.TEXT, false, new Runnable() { public void run() { loud = !loud; } })); return n;
        }
        @Override void answer() { EscapeAct.this.answer(); }
        @Override void decline() { EscapeAct.this.end(); }
        @Override void end() { EscapeAct.this.end(); }
    }
}
