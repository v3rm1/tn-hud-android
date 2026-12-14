package com.tokyonight.hud.live;

import android.content.Context;
import android.media.AudioManager;
import android.os.Handler;
import android.os.Looper;
import android.view.KeyEvent;

import java.util.Locale;

/**
 * Media Sleep Fade-Out Timer ("sleep 20m"): smoothly steps STREAM_MUSIC volume down over the
 * final 2 minutes, pauses playback via KEYCODE_MEDIA_PAUSE, and restores original volume afterward.
 */
final class SleepFade {
    private SleepFade() { }

    static volatile long endAt;
    private static int origVol = -1;
    private static Handler h;
    private static Runnable tick;

    static boolean active() { return endAt > System.currentTimeMillis(); }

    /** computes target volume index during the final 120 s fade window (pure Java, testable) */
    static int fadeVol(int startVol, long remMs) {
        if (startVol <= 0 || remMs <= 0) return 0;
        if (remMs >= 120000L) return startVol;
        return Math.max(0, Math.round(startVol * (remMs / 120000f)));
    }

    static String start(Context c0, int minutes) {
        final Context c = c0.getApplicationContext();
        final AudioManager am = (AudioManager) c.getSystemService(Context.AUDIO_SERVICE);
        if (am == null) return "AudioManager unavailable.";
        int m = Math.max(2, Math.min(180, minutes));
        origVol = am.getStreamVolume(AudioManager.STREAM_MUSIC);
        endAt = System.currentTimeMillis() + m * 60000L;
        if (h == null) h = new Handler(Looper.getMainLooper());
        if (tick != null) h.removeCallbacks(tick);
        tick = new Runnable() {
            public void run() {
                long rem = endAt - System.currentTimeMillis();
                if (endAt == 0) return;
                if (rem <= 0) {
                    endAt = 0;
                    try {
                        am.setStreamVolume(AudioManager.STREAM_MUSIC, 0, 0);
                        am.dispatchMediaKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_MEDIA_PAUSE));
                        am.dispatchMediaKeyEvent(new KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_MEDIA_PAUSE));
                    } catch (Throwable ignored) { }
                    final int restore = origVol;
                    origVol = -1;
                    if (restore >= 0) h.postDelayed(new Runnable() { public void run() {
                        try { am.setStreamVolume(AudioManager.STREAM_MUSIC, restore, 0); } catch (Throwable ignored) { }
                    } }, 2000L);
                    return;
                }
                if (rem < 120000L && origVol > 0) {
                    int v = fadeVol(origVol, rem);
                    try { am.setStreamVolume(AudioManager.STREAM_MUSIC, v, 0); } catch (Throwable ignored) { }
                }
                h.postDelayed(this, rem < 130000L ? 10000L : 30000L);
            }
        };
        h.postDelayed(tick, 10000L);
        return "Sleep fade set for " + m + " min (pauses at " + Day.hm(endAt) + ")";
    }

    static String stop(Context c) {
        endAt = 0;
        if (h != null && tick != null) h.removeCallbacks(tick);
        if (origVol >= 0) {
            try {
                AudioManager am = (AudioManager) c.getSystemService(Context.AUDIO_SERVICE);
                if (am != null) am.setStreamVolume(AudioManager.STREAM_MUSIC, origVol, 0);
            } catch (Throwable ignored) { }
            origVol = -1;
        }
        return "Sleep fade cancelled.";
    }

    static String dock(Context c, String arg) {
        String a = arg == null ? "" : arg.trim().toLowerCase(Locale.ROOT);
        if ("off".equals(a) || "stop".equals(a)) return stop(c);
        int m = AwakeTimer.parseMinutes(a.isEmpty() ? "20" : a);
        if (m < 0) return "Usage: sleep 20m | sleep off";
        return start(c, m);
    }
}
