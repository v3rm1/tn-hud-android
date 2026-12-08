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
    static final String[] SOUNDS = {"Off", "Click", "Soft tick", "Droplet", "Fall", "Blip", "Whoosh", "Data chirp", "Thud",
            "Glass ping", "Bell", "Laser", "Key clack", "Bubble", "Arpeggio", "Static", "Power up", "Holo shimmer",
            "Hack confirm", "Sonar", "Heartbeat", "Relay", "Scanner", "Coin", "Drop down"};
    static final int[] DEFAULTS = {1, 6, 7};                       // click, whoosh, data chirp (the old rising droplet is opt-in)
    private static short[][] pcm;
    private static final int RATE = 44100;

    private MetroFx() { }

    static void haptic(View v, int kind) {
        if (v == null) return;
        SharedPreferences sp = Prefs.of(v.getContext());
        if (!sp.getBoolean("msHaptics", true)) return;
        try { v.performHapticFeedback(kind == TICK ? 1 /* VIRTUAL_KEY */ : 4 /* CLOCK_TICK */); } catch (Throwable ignored) { }
    }

    static int choice(SharedPreferences sp, int kind) { return Math.max(0, Math.min(SOUNDS.length - 1, sp.getInt("msSnd" + kind, DEFAULTS[kind]))); }

    static void sound(Context c, int kind) {
        SharedPreferences sp = Prefs.of(c);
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
            final AudioTrack t = new AudioTrack.Builder()                 // a UI sound by its use, not the deprecated system stream
                    .setAudioAttributes(new android.media.AudioAttributes.Builder().setUsage(android.media.AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
                            .setContentType(android.media.AudioAttributes.CONTENT_TYPE_SONIFICATION).build())
                    .setAudioFormat(new AudioFormat.Builder().setSampleRate(RATE).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).setEncoding(AudioFormat.ENCODING_PCM_16BIT).build())
                    .setBufferSizeInBytes(s.length * 2).setTransferMode(AudioTrack.MODE_STATIC).build();
            t.write(s, 0, s.length);
            t.setNotificationMarkerPosition(s.length);
            t.setPlaybackPositionUpdateListener(new AudioTrack.OnPlaybackPositionUpdateListener() {
                public void onMarkerReached(AudioTrack a) { try { a.release(); } catch (Throwable ignored) { } }
                public void onPeriodicNotification(AudioTrack a) { }
            });
            t.play();
        } catch (Throwable ignored) { }
    }

    // ---- haptic signatures: each event has its own pattern (ms on/off with strengths), so the phone in a pocket says what happened
    static final int SENT = 10, HACK = 11, CALL = 12, RELIC = 13, BREACH = 14, GIG = 15, URGENT = 16;

    static void pattern(Context c, int kind) {
        if (c == null || !Prefs.of(c).getBoolean("msHaptics", true)) return;
        long[] t; int[] a;
        switch (kind) {
            case SENT:   t = new long[]{0, 18, 60, 18};                     a = new int[]{0, 160, 0, 220}; break;            // two light taps
            case HACK:   t = new long[]{0, 12, 30, 12, 30, 40};             a = new int[]{0, 120, 0, 160, 0, 255}; break;    // upload: rising
            case CALL:   t = new long[]{0, 90, 80, 90, 80, 220};            a = new int[]{0, 255, 0, 255, 0, 200}; break;    // short short long
            case RELIC:  t = new long[]{0, 30, 20, 8, 20, 8, 20, 30};       a = new int[]{0, 255, 0, 90, 0, 90, 0, 255}; break;   // a glitch stutter
            case BREACH: t = new long[]{0, 10, 25, 10, 25, 10, 25, 10, 80, 120}; a = new int[]{0, 90, 0, 120, 0, 150, 0, 180, 0, 255}; break;
            case URGENT: t = new long[]{0, 160, 90, 160, 90, 160};          a = new int[]{0, 255, 0, 255, 0, 255}; break;    // three long: let through while you focus
            default:     t = new long[]{0, 25, 90, 25};                     a = new int[]{0, 200, 0, 120}; break;            // GIG: a soft double
        }
        wave(c, t, a);
    }

    /** a waveform (ms on/off from an initial pause, with strengths 0..255), shaped on API 26+ */
    static void wave(Context c, long[] t, int[] a) {
        try {
            android.os.Vibrator v = (android.os.Vibrator) c.getSystemService(Context.VIBRATOR_SERVICE);
            if (v == null || !v.hasVibrator()) return;
            try {                                                   // API 26: shaped amplitudes
                Class<?> ve = Class.forName("android.os.VibrationEffect");
                Object eff = ve.getMethod("createWaveform", long[].class, int[].class, int.class).invoke(null, t, a, -1);
                android.os.Vibrator.class.getMethod("vibrate", ve).invoke(v, eff);
            } catch (Throwable e) { v.vibrate(t, -1); }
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
            synth(0.300, 4200, 4200, 0.10),                          // glass ping: high and ringing
            mix(synth(0.350, 880, 880, 0.14), synth(0.350, 2210, 2210, 0.06), synth(0.250, 3520, 3520, 0.03)),   // bell: inharmonic partials
            synth(0.120, 3200, 300, 0.15),                           // laser: fast fall
            concat(noise(0.008, 0.20, 1.0), synth(0.010, 1800, 1700, 0.12)),   // key clack
            synth(0.050, 400, 1400, 0.24),                           // bubble: quick rise from low
            concat(synth(0.035, 1320, 1320, 0.15), synth(0.035, 1660, 1660, 0.15), synth(0.050, 1980, 1980, 0.15)),   // arpeggio
            noise(0.060, 0.10, 1.0),                                 // static: bright noise burst
            synth(0.180, 300, 1800, 0.15),                           // power up: long rise
            mix(synth(0.200, 2600, 2700, 0.07), synth(0.200, 3300, 3400, 0.06), synth(0.200, 3900, 4000, 0.05)),   // holo shimmer
            concat(synth(0.030, 2000, 2000, 0.14), new short[(int) (0.030 * RATE)], synth(0.060, 2600, 2600, 0.14)),   // hack confirm
            synth(0.400, 1100, 1060, 0.13),                          // sonar: long ping
            concat(synth(0.045, 120, 80, 0.45), new short[(int) (0.090 * RATE)], synth(0.045, 110, 75, 0.38)),   // heartbeat
            concat(noise(0.004, 0.25, 1.0), new short[(int) (0.030 * RATE)], noise(0.004, 0.20, 1.0)),   // relay: two dry clicks
            concat(synth(0.040, 1800, 2600, 0.12), synth(0.040, 2600, 1800, 0.12), synth(0.040, 1800, 2600, 0.12)),   // scanner: wobble
            concat(synth(0.040, 1975, 1975, 0.14), synth(0.120, 2637, 2637, 0.14)),   // coin: two-note up
            synth(0.090, 1400, 500, 0.18),                           // drop down: short fall
        };
        return pcm[Math.max(0, Math.min(pcm.length - 1, snd))];
    }

    private static short[] concat(short[]... parts) {
        int n = 0; for (short[] p : parts) n += p.length;
        short[] out = new short[n]; int k = 0;
        for (short[] p : parts) { System.arraycopy(p, 0, out, k, p.length); k += p.length; }
        return out;
    }

    private static short[] mix(short[]... parts) {
        int n = 0; for (short[] p : parts) n = Math.max(n, p.length);
        short[] out = new short[n];
        for (int i = 0; i < n; i++) {
            int v = 0; for (short[] p : parts) if (i < p.length) v += p[i];
            out[i] = (short) Math.max(Short.MIN_VALUE, Math.min(Short.MAX_VALUE, v));
        }
        return out;
    }

    private static short[] noise(double sec, double vol) { return noise(sec, vol, 0); }

    /** white noise through a one-pole low-pass (bright 1 = no filter), swelling in then fading */
    private static short[] noise(double sec, double vol, double bright) {
        int n = (int) (sec * RATE);
        short[] out = new short[n];
        java.util.Random r = new java.util.Random(7);
        double y = 0;
        for (int i = 0; i < n; i++) {
            double t = i / (double) n, a = bright > 0 ? bright : 0.08 + 0.25 * t;   // the filter opens as it plays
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
