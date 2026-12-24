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
 *   TICK   a tile or row press            SWEEP  a pull to refresh              SHEET  the sys sheet or an overlay opening
 */
final class MetroFx {
    static final int TICK = 0, SWEEP = 1, SHEET = 2;
    static final String[] EVENTS = {"Tap", "Page swipe", "Sheet opens"};
    static final String[] SOUNDS = {"Off", "Click", "Soft tick", "Droplet", "Fall", "Blip", "Whoosh", "Data chirp", "Thud",
            "Glass ping", "Bell", "Laser", "Key clack", "Bubble", "Arpeggio", "Static", "Power up", "Holo shimmer",
            "Hack confirm", "Sonar", "Heartbeat", "Relay", "Scanner", "Coin", "Drop down", "Tile"};
    static final int[] DEFAULTS = {25, 6, 7};                      // tile (405: made for the one home's chips and rows), whoosh, data chirp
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
        playPcm(c, samples(snd));
    }

    // ---- the motion cues: sounds made for the one home's animations and keys, each as long as what it goes with.
    //      They follow Sounds (msSound) and their own switch (msSndMotion, on), and stay quiet in silent and vibrate mode.
    static final int KEY = 30, SEEK = 31, WIPE = 32, PING = 33, WAKE = 34, FOLD = 35, UNFOLD = 36, TYPE = 37, TAPE = 38, TOUCH = 39, UNLOCK = 40;
    static final String[] CUES = {"Player key", "Seek", "View switch", "Alert ping", "Wake", "Fold", "Unfold", "Typing", "Tape loading", "Touch", "Unlock"};
    private static short[][] cuePcm;
    private static final long[] cueAt = new long[11];
    private static final long[] CUE_GAP = {60, 35, 300, 500, 1500, 200, 200, 40, 600, 70, 1500};   // the least time between two of a kind

    static boolean cuesOn(Context c) { SharedPreferences sp = Prefs.of(c); return sp.getBoolean("msSound", false) && sp.getBoolean("msSndMotion", true); }

    /** a motion cue (KEY .. TAPE), unless one of its kind just played */
    static void cue(Context c, int ev) {
        if (c == null || !cuesOn(c)) return;
        int i = ev - KEY;
        if (i < 0 || i >= CUES.length) return;
        long now = android.os.SystemClock.uptimeMillis();
        synchronized (cueAt) { if (now - cueAt[i] < CUE_GAP[i]) return; cueAt[i] = now; }
        playPcm(c, cueSamples(i));
    }

    /** a cue by its index, for the settings' preview (ignores the switches, not the ringer) */
    static void previewCue(Context c, int i) { playPcm(c, cueSamples(i)); }

    private static synchronized short[] cueSamples(int i) {
        if (cuePcm == null) {
            short[] tape = new short[0];
            for (int k = 0; k < 6; k++) tape = concat(tape, synth(0.012, 1400 + k * 260, 1450 + k * 260, 0.08), gap(0.088));
            cuePcm = new short[][]{
                concat(noise(0.005, 0.22, 1.0), mix(synth(0.055, 190, 120, 0.30), synth(0.018, 2300, 2150, 0.06))),   // key: a tape deck's button, a click then a soft clunk
                synth(0.008, 3400, 3250, 0.07),                                   // seek: a tiny tick for each segment of tape passed
                mix(noise(0.42, 0.10), synth(0.42, 520, 1700, 0.045)),              // view switch: air rising with the wipe's head, as long as it takes
                concat(noise(0.003, 0.18, 1.0), mix(synth(0.70, 1480, 1470, 0.11), synth(0.70, 1489, 1479, 0.06))),   // alert ping: a click, then a slow-beating ring as it spreads
                mix(spring(0.62, 280, 880, 0.12), synth(0.62, 3500, 3600, 0.02)),   // wake: a tone that rises past its note and settles, like the hand
                mix(synth(0.16, 1500, 480, 0.11), noise(0.16, 0.05)),               // fold: down into the prompt line
                mix(synth(0.22, 480, 1500, 0.10), noise(0.22, 0.04)),               // unfold: up out of it
                concat(noise(0.003, 0.14, 1.0), synth(0.006, 2050, 1950, 0.05)),    // typing: one key, light
                tape,                                                              // tape loading: six ticks climbing, over the 0.6 s count
                mix(noise(0.006, 0.05, 0.5), synth(0.012, 620, 540, 0.045)),        // touch: a finger landing on glass, barely there
                mix(concat(synth(0.045, 660, 660, 0.09), synth(0.11, 990, 1320, 0.10)), noise(0.16, 0.035)),   // unlock: two tones stepping up, access granted
            };
        }
        return cuePcm[Math.max(0, Math.min(cuePcm.length - 1, i))];
    }

    private static short[] gap(double sec) { return new short[(int) (sec * RATE)]; }

    /** a glide from f0 that swings past f1 and settles on it (the dial hand's spring), with a soft decay */
    private static short[] spring(double sec, double f0, double f1, double vol) {
        int n = (int) (sec * RATE);
        short[] out = new short[n];
        double ph = 0;
        for (int i = 0; i < n; i++) {
            double t = i / (double) n, q = 1 - Math.exp(-6 * t) * Math.cos(9 * t), f = f0 + (f1 - f0) * q;
            ph += 2 * Math.PI * f / RATE;
            double env = Math.min(1, i / (0.004 * RATE)) * Math.exp(-3.2 * t);
            out[i] = (short) (Math.sin(ph) * env * vol * Short.MAX_VALUE);
        }
        return out;
    }

    static void playPcm(Context c, final short[] s) {
        if (c == null || s == null || s.length < 2) return;
        AudioManager am = (AudioManager) c.getSystemService(Context.AUDIO_SERVICE);
        if (am == null || am.getRingerMode() != AudioManager.RINGER_MODE_NORMAL) return;
        try {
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
    static final int SENT = 10, HACK = 11, CALL = 12, RELIC = 13, BREACH = 14, GIG = 15, URGENT = 16, LEAVE = 17, ARRIVE = 18, VIP = 19, ANSWER = 20;

    static void pattern(Context c, int kind) {
        if (c == null || !Prefs.of(c).getBoolean("msHaptics", true)) return;
        Object[] sh = shape(kind);
        wave(c, (long[]) sh[0], (int[]) sh[1]);
    }

    /** {timings, strengths} of a kind's signature: pure, so a test can check that no two kinds feel the same */
    static Object[] shape(int kind) {
        long[] t; int[] a;
        switch (kind) {
            case LEAVE:  t = new long[]{0, 14, 40, 22, 40, 34, 70, 200};    a = new int[]{0, 90, 0, 150, 0, 210, 0, 255}; break;   // three rising taps, then a long push: go now
            case ARRIVE: t = new long[]{0, 140, 120, 30};                   a = new int[]{0, 120, 0, 200}; break;                  // one soft swell, one tap: you are there
            case ANSWER: t = new long[]{0, 16, 50, 16, 50, 16};             a = new int[]{0, 110, 0, 140, 0, 170}; break;          // three faint taps: Ask has answered, whispered
            case VIP:    t = new long[]{0, 70, 60, 20, 40, 20};             a = new int[]{0, 230, 0, 150, 0, 150}; break;          // a firm tap and two light: someone who matters
            case SENT:   t = new long[]{0, 18, 60, 18};                     a = new int[]{0, 160, 0, 220}; break;            // two light taps
            case HACK:   t = new long[]{0, 12, 30, 12, 30, 40};             a = new int[]{0, 120, 0, 160, 0, 255}; break;    // upload: rising
            case CALL:   t = new long[]{0, 90, 80, 90, 80, 220};            a = new int[]{0, 255, 0, 255, 0, 200}; break;    // short short long
            case RELIC:  t = new long[]{0, 30, 20, 8, 20, 8, 20, 30};       a = new int[]{0, 255, 0, 90, 0, 90, 0, 255}; break;   // a glitch stutter
            case BREACH: t = new long[]{0, 10, 25, 10, 25, 10, 25, 10, 80, 120}; a = new int[]{0, 90, 0, 120, 0, 150, 0, 180, 0, 255}; break;
            case URGENT: t = new long[]{0, 160, 90, 160, 90, 160};          a = new int[]{0, 255, 0, 255, 0, 255}; break;    // three long: let through while you focus
            default:     t = new long[]{0, 25, 90, 25};                     a = new int[]{0, 200, 0, 120}; break;            // GIG: a soft double
        }
        return new Object[]{t, a};
    }

    /** a waveform (ms on/off from an initial pause, with strengths 0..255), shaped on API 26+ */
    static void wave(Context c, long[] t, int[] a) {
        try {
            android.os.Vibrator v = (android.os.Vibrator) c.getSystemService(Context.VIBRATOR_SERVICE);
            if (v == null || !v.hasVibrator()) return;
            v.vibrate(android.os.VibrationEffect.createWaveform(t, a, -1));   // shaped amplitudes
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
            concat(noise(0.004, 0.16, 1.0), mix(synth(0.022, 1750, 1650, 0.13), synth(0.030, 3500, 3300, 0.03))),   // tile: a crisp cut-corner click with a glint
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
