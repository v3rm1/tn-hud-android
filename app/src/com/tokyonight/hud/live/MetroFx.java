package com.tokyonight.hud.live;

import android.content.Context;
import android.content.SharedPreferences;
import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioTrack;
import android.view.View;

/**
 * Feedback for the Metro look: haptic ticks (pref msHaptics, on by default) and short synthesised UI sounds
 * (pref msSound, off by default; never in silent or vibrate mode). Sfx makes the sounds, one family in one key; they are made
 * once, off the main thread, and played from a thread of their own.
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
    private static final short[][] pcm = new short[SOUNDS.length][];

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
        if (!audible(c)) return;
        final Context a = c.getApplicationContext(); final int i = Math.min(SOUNDS.length - 1, snd);
        H.S.post(new Runnable() { public void run() { if (pcm[i] == null) pcm[i] = Sfx.sound(i); playPcm(a, Sfx.again(pcm[i], turn++)); } });
    }

    /** the sounds' own thread: making and starting one never holds up a frame */
    private static final class H {
        static final android.os.Handler S;
        static {
            android.os.HandlerThread t = new android.os.HandlerThread("tnhud-sound", android.os.Process.THREAD_PRIORITY_AUDIO);
            t.start();
            S = new android.os.Handler(t.getLooper());
        }
    }
    private static int turn;                                      // each strike a little unlike the last (Sfx.again)

    // ---- the motion cues: sounds made for the one home's animations and keys, each as long as what it goes with.
    //      They follow Sounds (msSound) and their own switch (msSndMotion, on), and stay quiet in silent and vibrate mode.
    static final int KEY = 30, SEEK = 31, WIPE = 32, PING = 33, WAKE = 34, FOLD = 35, UNFOLD = 36, TYPE = 37, TAPE = 38, TOUCH = 39, UNLOCK = 40;
    static final String[] CUES = {"Player key", "Seek", "View switch", "Alert ping", "Wake", "Fold", "Unfold", "Typing", "Tape loading", "Touch", "Unlock"};
    private static long unlockOf;                                 // the day and how full it was, of the unlock's tone (Sfx.unlock)
    private static final short[][] cuePcm = new short[CUES.length][];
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
        previewCue(c, i);
    }

    /** a tick for a segment of tape, higher further into the track (0..1) */
    static void seek(Context c, final float at) {
        if (c == null || !cuesOn(c) || !audible(c)) return;
        long now = android.os.SystemClock.uptimeMillis();
        synchronized (cueAt) { if (now - cueAt[SEEK - KEY] < CUE_GAP[SEEK - KEY]) return; cueAt[SEEK - KEY] = now; }
        final Context a = c.getApplicationContext();
        H.S.post(new Runnable() { public void run() { playPcm(a, Sfx.seek(at)); } });
    }

    /** a cue by its index, for the settings' preview (ignores the switches, not the ringer) */
    static void previewCue(Context c, final int i) {
        if (!audible(c)) return;
        final Context a = c.getApplicationContext(); final boolean often = i == KEY - KEY || i == TYPE - KEY || i == TOUCH - KEY;
        H.S.post(new Runnable() { public void run() { if (i == UNLOCK - KEY) { long d = Days.day(System.currentTimeMillis()); int f = Math.round(3 * Look.calm); if (cuePcm[i] == null || unlockOf != d * 10 + f) { cuePcm[i] = Sfx.unlock(d, f / 3f); unlockOf = d * 10 + f; } }
            if (cuePcm[i] == null) cuePcm[i] = Sfx.cue(i); playPcm(a, often ? Sfx.again(cuePcm[i], turn++) : cuePcm[i]); } });
    }

    /** a note of the ladder (0 low .. 7 high), for a step that lies somewhere: a stop on the dial, a bead, five per cent */
    static void note(Context c, final int i) { step(c, Sfx.LADDER.length + i, new Maker() { public short[] make() { return Sfx.seek((i + 0.5f) / Sfx.LADDER.length); } }); }
    /** a soft knock: something came to rest against something */
    static void knock(Context c) { step(c, 0, new Maker() { public short[] make() { return Sfx.sound(8); } }); }
    /** two things that belong together closed */
    static void joined(Context c) { step(c, 1, new Maker() { public short[] make() { return Sfx.sound(18); } }); }

    private interface Maker { short[] make(); }
    private static final short[][] steps = new short[2 * Sfx.LADDER.length][];
    private static void step(Context c, final int i, final Maker m) {
        if (c == null || !cuesOn(c) || !audible(c)) return;
        final Context a = c.getApplicationContext();
        H.S.post(new Runnable() { public void run() { if (steps[i] == null) steps[i] = m.make(); playPcm(a, steps[i]); } });
    }

    static boolean audible(Context c) {
        AudioManager am = c == null ? null : (AudioManager) c.getSystemService(Context.AUDIO_SERVICE);
        return am != null && am.getRingerMode() == AudioManager.RINGER_MODE_NORMAL;
    }

    private static volatile int striking;
    /** the time struck, as a minute repeater does; again: stop. Without sound (vibrate, silent) hours and quarters are felt (Watch) */
    static String repeat(final Context c) {
        final java.util.Calendar k = java.util.Calendar.getInstance(); final int h = k.get(java.util.Calendar.HOUR_OF_DAY), m = k.get(java.util.Calendar.MINUTE);
        if (striking > 0) { striking = 0; return "Stopped"; }
        if (!audible(c)) { Watch.buzz(c, k); return "Felt: long for the hours, short for the quarters"; }
        final int mine = striking = 1 + (int) (System.currentTimeMillis() % 100000);
        H.S.post(new Runnable() { public void run() {
            AudioTrack t = null;
            try {
                short[] s = Sfx.repeater(h, m); int piece = Sfx.RATE / 10;
                t = new AudioTrack.Builder().setAudioAttributes(new android.media.AudioAttributes.Builder().setUsage(android.media.AudioAttributes.USAGE_ASSISTANCE_SONIFICATION).setContentType(android.media.AudioAttributes.CONTENT_TYPE_SONIFICATION).build())
                        .setAudioFormat(new AudioFormat.Builder().setSampleRate(Sfx.RATE).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).setEncoding(AudioFormat.ENCODING_PCM_16BIT).build()).setBufferSizeInBytes(4 * piece).setTransferMode(AudioTrack.MODE_STREAM).build();
                t.play();
                for (int i = 0; i < s.length && striking == mine; i += piece) t.write(s, i, Math.min(piece, s.length - i));
                if (striking == mine) t.stop(); else { t.pause(); t.flush(); }
                android.os.SystemClock.sleep(250);                                        // what is still in the buffer
            } catch (RuntimeException e) { Incidents.fail(c, "repeater", e); } finally { if (t != null) t.release(); if (striking == mine) striking = 0; }
        } });
        int[] n = Sfx.strokes(h, m); return n[0] + (n[0] == 1 ? " hour, " : " hours, ") + n[1] + (n[1] == 1 ? " quarter, " : " quarters, ") + n[2] + (n[2] == 1 ? " minute" : " minutes");
    }

    static void playPcm(Context c, final short[] s) {
        if (c == null || s == null || s.length < 2) return;
        try {
            final AudioTrack t = new AudioTrack.Builder()                 // a UI sound by its use, not the deprecated system stream
                    .setAudioAttributes(new android.media.AudioAttributes.Builder().setUsage(android.media.AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
                            .setContentType(android.media.AudioAttributes.CONTENT_TYPE_SONIFICATION).build())
                    .setAudioFormat(new AudioFormat.Builder().setSampleRate(Sfx.RATE).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).setEncoding(AudioFormat.ENCODING_PCM_16BIT).build())
                    .setPerformanceMode(AudioTrack.PERFORMANCE_MODE_LOW_LATENCY).setBufferSizeInBytes(s.length * 2).setTransferMode(AudioTrack.MODE_STATIC).build();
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
}
