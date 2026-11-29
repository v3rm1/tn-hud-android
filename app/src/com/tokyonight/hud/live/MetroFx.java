package com.tokyonight.hud.live;

import android.content.Context;
import android.content.SharedPreferences;
import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioTrack;
import android.view.View;

/**
 * Feedback for the Metro look: haptic ticks (pref msHaptics, on by default) and short synthesised UI sounds
 * (pref msSound, off by default; never in silent or vibrate mode). Sounds are made once in code, no audio files.
 * Three events, each with its own sound or none (prefs msSnd0..2, an index into SOUNDS, 0 = off):
 *   TICK   a tile or row press            SWEEP  a pivot page change            SHEET  the sys sheet or an overlay opening
 */
final class MetroFx {
    static final int TICK = 0, SWEEP = 1, SHEET = 2;
    static final String[] EVENTS = {"Tap", "Page swipe", "Sheet opens"};
    static final String[] SOUNDS = {"Off", "Click", "Soft tick", "Droplet", "Fall", "Blip", "Whoosh", "Data chirp", "Thud"};
    static final int[] DEFAULTS = {1, 6, 7};                       // click, whoosh, data chirp (the old rising droplet is opt-in)
    private static short[][] pcm;
    private static final int RATE = 44100;

    private MetroFx() { }

    static void haptic(View v, int kind) {
        if (v == null) return;
        SharedPreferences sp = v.getContext().getSharedPreferences("hud", Context.MODE_PRIVATE);
        if (!sp.getBoolean("msHaptics", true)) return;
        try { v.performHapticFeedback(kind == TICK ? 1 /* VIRTUAL_KEY */ : 4 /* CLOCK_TICK */); } catch (Throwable ignored) { }
    }

    static int choice(SharedPreferences sp, int kind) { return Math.max(0, Math.min(SOUNDS.length - 1, sp.getInt("msSnd" + kind, DEFAULTS[kind]))); }

    static void sound(Context c, int kind) {
        SharedPreferences sp = c.getSharedPreferences("hud", Context.MODE_PRIVATE);
        if (!sp.getBoolean("msSound", false)) return;
        play(c, choice(sp, kind));
    }

    /** play one of SOUNDS (settings preview too); never in silent or vibrate mode */
    static void play(Context c, int snd) {
        if (snd <= 0) return;
        AudioManager am = (AudioManager) c.getSystemService(Context.AUDIO_SERVICE);
        if (am == null || am.getRingerMode() != AudioManager.RINGER_MODE_NORMAL) return;
        try {
            final short[] s = samples(snd);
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

    private static synchronized short[] samples(int snd) {
        if (pcm == null) pcm = new short[][]{
            new short[1],
            synth(0.018, 2600, 2600, 0.22),                          // click
            synth(0.028, 900, 820, 0.26),                            // soft tick
            synth(0.070, 1200, 2400, 0.18),                          // droplet (rising glide)
            synth(0.080, 2200, 900, 0.18),                           // fall (falling glide)
            concat(synth(0.022, 1500, 1500, 0.18), synth(0.030, 2250, 2250, 0.16)),   // blip: two notes
            noise(0.090, 0.16),                                      // whoosh: soft filtered noise
            concat(synth(0.012, 3100, 3100, 0.14), new short[(int) (0.018 * RATE)], synth(0.012, 3100, 3100, 0.14),
                   new short[(int) (0.018 * RATE)], synth(0.016, 3600, 3600, 0.14)),   // data chirp: three pulses
            synth(0.060, 140, 90, 0.45),                             // thud: low knock
        };
        return pcm[Math.max(0, Math.min(pcm.length - 1, snd))];
    }

    private static short[] concat(short[]... parts) {
        int n = 0; for (short[] p : parts) n += p.length;
        short[] out = new short[n]; int k = 0;
        for (short[] p : parts) { System.arraycopy(p, 0, out, k, p.length); k += p.length; }
        return out;
    }

    /** white noise through a one-pole low-pass, swelling in then fading */
    private static short[] noise(double sec, double vol) {
        int n = (int) (sec * RATE);
        short[] out = new short[n];
        java.util.Random r = new java.util.Random(7);
        double y = 0;
        for (int i = 0; i < n; i++) {
            double t = i / (double) n, a = 0.08 + 0.25 * t;     // the filter opens as it plays
            y += a * ((r.nextDouble() * 2 - 1) - y);
            double env = Math.sin(Math.PI * Math.min(1, t * 1.6)) * (1 - t * 0.5);
            out[i] = (short) (Math.max(-1, Math.min(1, y * 2.2)) * env * vol * Short.MAX_VALUE);
        }
        return out;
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
