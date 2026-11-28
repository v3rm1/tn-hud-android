package com.tokyonight.hud.live;

import android.content.Context;
import android.content.SharedPreferences;
import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioTrack;
import android.view.View;

/**
 * Feedback for the Metro look: haptic ticks (pref msHaptics, on by default) and short synthesised UI sounds
 * (pref msSound, off by default; never in silent or vibrate mode). Sounds are made once in code, no audio files:
 *   tick   a 18 ms high click for a tile press
 *   sweep  a 70 ms rising glide for a page change or the sys sheet
 */
final class MetroFx {
    static final int TICK = 0, SWEEP = 1;
    private static short[][] pcm;
    private static final int RATE = 44100;

    private MetroFx() { }

    static void haptic(View v, int kind) {
        if (v == null) return;
        SharedPreferences sp = v.getContext().getSharedPreferences("hud", Context.MODE_PRIVATE);
        if (!sp.getBoolean("msHaptics", true)) return;
        try { v.performHapticFeedback(kind == TICK ? 1 /* VIRTUAL_KEY */ : 4 /* CLOCK_TICK */); } catch (Throwable ignored) { }
    }

    static void sound(Context c, int kind) {
        SharedPreferences sp = c.getSharedPreferences("hud", Context.MODE_PRIVATE);
        if (!sp.getBoolean("msSound", false)) return;
        AudioManager am = (AudioManager) c.getSystemService(Context.AUDIO_SERVICE);
        if (am == null || am.getRingerMode() != AudioManager.RINGER_MODE_NORMAL) return;
        try {
            final short[] s = samples(kind);
            final AudioTrack t = new AudioTrack(AudioManager.STREAM_SYSTEM, RATE, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT,
                    s.length * 2, AudioTrack.MODE_STATIC);
            t.write(s, 0, s.length);
            t.setNotificationMarkerPosition(s.length);
            t.setPlaybackPositionUpdateListener(new AudioTrack.OnPlaybackPositionUpdateListener() {
                public void onMarkerReached(AudioTrack a) { try { a.release(); } catch (Throwable ignored) { } }
                public void onPeriodicNotification(AudioTrack a) { }
            });
            t.play();
        } catch (Throwable ignored) { }
    }

    /** both feedbacks at once */
    static void both(View v, int kind) { haptic(v, kind); if (v != null) sound(v.getContext(), kind); }

    private static synchronized short[] samples(int kind) {
        if (pcm == null) pcm = new short[][]{synth(0.018, 2600, 2600, 0.22), synth(0.070, 1200, 2400, 0.18)};
        return pcm[kind == TICK ? 0 : 1];
    }

    /** a sine glide from f0 to f1 Hz with a fast attack and an exponential decay */
    private static short[] synth(double sec, double f0, double f1, double vol) {
        int n = (int) (sec * RATE);
        short[] out = new short[n];
        double ph = 0;
        for (int i = 0; i < n; i++) {
            double t = i / (double) n, f = f0 + (f1 - f0) * t;
            ph += 2 * Math.PI * f / RATE;
            double env = Math.min(1, i / (0.002 * RATE)) * Math.exp(-4.5 * t);
            out[i] = (short) (Math.sin(ph) * env * vol * Short.MAX_VALUE);
        }
        return out;
    }
}
