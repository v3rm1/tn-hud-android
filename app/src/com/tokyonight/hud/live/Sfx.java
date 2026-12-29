package com.tokyonight.hud.live;

import java.util.Random;

/**
 * The interface's sounds, made here (MetroFx plays them). One family instead of a drawer of beeps: every pitch is a note of D
 * minor pentatonic, the key of the ringtones, so two sounds that fall together agree; three materials, glass (struck, a quick
 * shimmer over a pure tone), wood (a short knock) and air (noise moving through a filter). Each is levelled by what a phone's
 * speaker lets through (loud()), not by its peak, starts and ends in silence, and a cue lasts as long as the motion it goes with.
 * Pure: samples in, samples out.
 */
final class Sfx {
    private Sfx() { }

    static final int RATE = 48000;                                // the phone's own, so nothing is resampled on the way out
    static final int D3 = 50, A3 = 57, D4 = 62, F4 = 65, G4 = 67, A4 = 69, C5 = 72, D5 = 74, F5 = 77, G5 = 79, A5 = 81, C6 = 84, D6 = 86, F6 = 89, G6 = 91, A6 = 93, C7 = 96, D7 = 98;
    static final int[] LADDER = {A5, C6, D6, F6, G6, A6, C7, D7};    // seeking climbs it with the track
    static final double FAINT = 0.012, LOW = 0.022, MID = 0.038, CLEAR = 0.055;   // how loud, at the ear

    static double hz(double midi) { return 440 * Math.pow(2, (midi - 69) / 12); }

    static int n(double sec) { return (int) Math.round(sec * RATE); }

    /** fast in, then dying away, and nothing left at the end */
    static double env(int i, int n, double attack, double decay) {
        double t = i / (double) RATE, left = (n - i) / (double) RATE;
        return Math.min(1, t / attack) * Math.exp(-t / decay) * Math.min(1, left / 0.006);
    }

    /** struck glass; bend: semitones it slides in from */
    static double[] glass(double sec, double midi, double bright, double bend) {
        int n = n(sec); double[] x = new double[n]; double ph = 0, m = 0, h = 0, f0 = hz(midi);
        for (int i = 0; i < n; i++) {
            double t = i / (double) RATE, f = f0 * Math.pow(2, bend * Math.exp(-t / 0.02) / 12);
            ph += 2 * Math.PI * f / RATE; m += 2 * Math.PI * f * 3.01 / RATE; h += 2 * Math.PI * f * 2.76 / RATE;
            x[i] = (Math.sin(ph + 1.2 * bright * Math.exp(-t / 0.018) * Math.sin(m)) + 0.2 * bright * Math.exp(-t / (sec * 0.08)) * Math.sin(h)) * env(i, n, 0.0012, sec * 0.27);
        }
        return x;
    }

    /** a knock on wood: a short low tone, its overtone gone sooner, a grain of noise on the front */
    static double[] wood(double sec, double midi, double hard) {
        int n = n(sec); double[] x = new double[n]; Random r = new Random(5); double a = 0, b = 0, y = 0, f = hz(midi);
        for (int i = 0; i < n; i++) {
            double t = i / (double) RATE, g = f * (1 + 0.5 * Math.exp(-t / 0.004));
            a += 2 * Math.PI * g / RATE; b += 2 * Math.PI * g * 2.9 / RATE; y += 0.5 * (r.nextDouble() * 2 - 1 - y);
            x[i] = (Math.sin(a) + hard * (0.6 * Math.sin(b) * Math.exp(-t / 0.006) + 1.6 * y * Math.exp(-t / 0.0025))) * env(i, n, 0.0006, sec * 0.2);
        }
        return x;
    }

    /** air through a moving band, from f0 to f1 Hz, swelling to `top` of its length */
    static double[] air(double sec, double f0, double f1, double top) {
        int n = n(sec); double[] x = new double[n]; Random r = new Random(7); double lo = 0, band = 0;
        for (int i = 0; i < n; i++) {
            double q = i / (double) n, f = f0 * Math.pow(f1 / f0, q), g = 2 * Math.sin(Math.PI * Math.min(f, RATE / 6.5) / RATE), in = r.nextDouble() * 2 - 1;
            lo += g * band; double hi = in - lo - 0.55 * band; band += g * hi;
            double e = q < top ? q / top : (1 - q) / (1 - top);
            x[i] = band * e * e * (3 - 2 * e);
        }
        return x;
    }

    /** a tone gliding between two notes over its whole length; over: how far past the second it swings before it settles */
    static double[] glide(double sec, double from, double to, double over) {
        int n = n(sec); double[] x = new double[n]; double ph = 0, m = 0;
        for (int i = 0; i < n; i++) {
            double q = i / (double) n, p = over > 0 ? 1 - Math.exp(-6 * q) * Math.cos(9 * q * over) : q * q * (3 - 2 * q), f = hz(from + (to - from) * p);
            ph += 2 * Math.PI * f / RATE; m += 2 * Math.PI * f * 2 / RATE;
            x[i] = (Math.sin(ph) + 0.12 * Math.sin(m)) * Math.min(1, q / 0.08) * Math.pow(1 - q, 1.4);
        }
        return x;
    }

    static double[] mix(double[] a, double va, double[] b, double vb) {
        double[] x = new double[Math.max(a.length, b.length)];
        for (int i = 0; i < x.length; i++) x[i] = (i < a.length ? a[i] * va : 0) + (i < b.length ? b[i] * vb : 0);
        return x;
    }

    /** b laid in from `sec` on: tails ring over each other, not cut */
    static double[] then(double[] a, double sec, double[] b, double vb) {
        int at = n(sec); double[] x = java.util.Arrays.copyOf(a, Math.max(a.length, at + b.length));
        for (int i = 0; i < b.length; i++) x[at + i] += b[i] * vb;
        return x;
    }

    /** a small room: three early reflections and a breath of tail, for the sounds that stand alone */
    static double[] room(double[] a, double much) {
        double[] x = java.util.Arrays.copyOf(a, a.length + n(0.16)); double lp = 0;
        int[] d = {n(0.013), n(0.029), n(0.047)}; double[] g = {0.34, 0.24, 0.17};
        double[] src = x.clone();
        for (int i = 0; i < x.length; i++) {
            double s = 0;
            for (int k = 0; k < 3; k++) if (i >= d[k]) s += g[k] * src[i - d[k]];
            lp += 0.35 * (s - lp);
            src[i] += lp * 0.55;
            x[i] += lp * much * Math.min(1, (x.length - i) / (double) n(0.02));
        }
        return x;
    }

    /** the loudest 20 ms after what a small speaker drops (a third-octave-soft high-pass at 400 Hz) */
    static double loud(double[] x) {
        double k = Math.exp(-2 * Math.PI * 400 / RATE), y1 = 0, x1 = 0, y2 = 0, z1 = 0, sum = 0, best = 0; int w = n(0.02); double[] p = new double[x.length];
        for (int i = 0; i < x.length; i++) {
            double y = k * (y1 + x[i] - x1); x1 = x[i]; double z = k * (y2 + y - z1); z1 = y; y1 = y; y2 = z;
            p[i] = z * z; sum += p[i]; if (i >= w) sum -= p[i - w];
            best = Math.max(best, sum / w);
        }
        return Math.sqrt(best);
    }

    static short[] at(double[] x, double level) {
        double g = level / Math.max(1e-9, loud(x)), pk = 0; for (double v : x) pk = Math.max(pk, Math.abs(v));
        g = Math.min(g, 0.7 / Math.max(1e-9, pk));                     // a low knock would need more than there is: its peak decides
        short[] s = new short[x.length]; for (int i = 0; i < s.length; i++) s[i] = (short) Math.round(x[i] * g * Short.MAX_VALUE);
        if (s.length > 0) { s[0] = 0; s[s.length - 1] = 0; }
        return s;
    }

    /** the same sound struck a little differently: k 0 as it is, 1 and 2 a hair lower and higher, so that a row of taps isn't a machine */
    static short[] again(short[] s, int k) {
        if (k % 3 == 0) return s;
        double step = Math.pow(2, (k % 3 == 1 ? -0.22 : 0.18) / 12), v = k % 3 == 1 ? 0.88 : 0.95; short[] o = new short[(int) ((s.length - 1) / step)];
        for (int i = 0; i < o.length; i++) { double p = i * step; int j = (int) p; o[i] = (short) Math.round((s[j] + (s[Math.min(s.length - 1, j + 1)] - s[j]) * (p - j)) * v); }
        if (o.length > 0) o[o.length - 1] = 0;
        return o;
    }

    // ---------------------------------------------------------------------------------------------- the sounds

    /** MetroFx.SOUNDS by index, 1.. */
    static short[] sound(int i) {
        switch (i) {
            case 1: return at(wood(0.03, D6, 0.6), LOW);                                                   // click
            case 2: return at(wood(0.045, A4, 0.3), LOW);                                                  // soft tick
            case 3: return at(glass(0.12, D6, 0.2, -7), LOW);                                              // droplet: slides up into its note
            case 4: return at(glide(0.13, D6, F5, 0), LOW);                                                // fall
            case 5: return at(then(glass(0.07, A5, 0.5, 0), 0.035, glass(0.10, D6, 0.5, 0), 1), LOW);          // blip
            case 6: return at(air(0.16, 700, 2600, 0.55), LOW);                                            // whoosh
            case 7: return at(then(then(glass(0.05, D6, 1, 0), 0.04, glass(0.05, D6, 1, 0), 0.8), 0.08, glass(0.12, A6, 1, 0), 1), LOW);   // data chirp: Shard, in small
            case 8: return at(wood(0.11, D3, 0.5), MID);                                                   // thud
            case 9: return at(room(glass(0.42, D7, 0.4, 0), 0.5), LOW);                                    // glass ping
            case 10: return at(room(mix(glass(0.6, D5, 0.9, 0), 1, glass(0.5, A5, 0.6, 0), 0.4), 0.5), MID);  // bell
            case 11: return at(glide(0.16, D7, D5, 0), LOW);                                               // laser
            case 12: return at(mix(wood(0.03, G5, 1.4), 1, wood(0.05, D4, 0.4), 0.7), LOW);                    // key clack
            case 13: return at(glide(0.07, D4, D6, 0), LOW);                                               // bubble
            case 14: return at(room(then(then(glass(0.12, D6, 0.4, 0), 0.055, glass(0.12, F6, 0.4, 0), 0.9), 0.11, glass(0.22, A6, 0.4, 0), 0.9), 0.3), LOW);   // arpeggio
            case 15: return at(air(0.08, 3000, 5200, 0.15), LOW);                                          // static
            case 16: return at(mix(glide(0.26, D4, A5, 0), 1, air(0.26, 400, 3000, 0.8), 0.6), LOW);         // power up
            case 17: return at(room(mix(glass(0.3, F6, 0.2, 0.3), 1, mix(glass(0.3, A6, 0.2, -0.3), 1, glass(0.3, C7, 0.2, 0), 0.7), 0.8), 0.6), LOW);   // holo shimmer
            case 18: return at(then(glass(0.06, A5, 0.8, 0), 0.06, glass(0.16, D6, 0.8, 0), 1), MID);          // hack confirm: up a fourth
            case 19: return at(room(glass(0.55, A5, 0.1, 0.4), 0.8), LOW);                                 // sonar
            case 20: return at(then(wood(0.09, D3, 0.2), 0.14, wood(0.09, D3 - 2, 0.2), 0.75), MID);         // heartbeat
            case 21: return at(then(wood(0.02, C6, 1.5), 0.035, wood(0.025, G5, 1.5), 0.8), LOW);            // relay
            case 22: return at(then(then(glide(0.05, G5, D6, 0), 0.045, glide(0.05, D6, G5, 0), 1), 0.09, glide(0.06, G5, D6, 0), 1), LOW);   // scanner
            case 23: return at(then(glass(0.06, C6, 0.6, 0), 0.05, glass(0.24, F6, 0.6, 0), 1), LOW);          // coin
            case 24: return at(glide(0.10, A5, D5, 0), LOW);                                               // drop down
            default: return at(mix(wood(0.035, A5, 0.8), 1, glass(0.05, D7, 0.3, 0), 0.22), LOW);              // tile: a crisp edge with a glint
        }
    }

    /** MetroFx.CUES by index, each as long as its motion */
    static short[] cue(int i) {
        switch (i) {
            case 0: return at(then(wood(0.02, C6, 1.6), 0.012, wood(0.07, D4, 0.5), 1), MID);                // player key: the click, then the clunk
            case 1: return seek(0.4f);
            case 2: return at(mix(air(0.45, 500, 3400, 0.7), 1, glide(0.45, D4, D5, 0), 0.35), LOW);         // view switch: air rising with the wipe's head
            case 3: return at(room(mix(glass(0.7, A5, 0.7, 0), 1, glass(0.7, A5 + 0.08, 0.2, 0), 0.6), 0.6), CLEAR);   // alert ping: glass that beats slowly as its ring spreads
            case 4: return at(mix(glide(0.62, D4, D5, 1), 1, glass(0.62, A6, 0.1, 0), 0.10), LOW);           // wake: past its note and back, like the hand
            case 5: return at(mix(glide(0.16, A5, D5, 0), 1, air(0.16, 2600, 700, 0.25), 0.8), LOW);         // fold
            case 6: return at(mix(glide(0.24, D5, A5, 0), 1, air(0.24, 700, 2800, 0.7), 0.8), LOW);          // unfold: the way back up
            case 7: return at(wood(0.016, F6, 1.0), FAINT);                                                // typing
            // tape loading: six ticks up the scale
            case 8: {
                double[] x = new double[0];
                for (int k = 0; k < 6; k++) x = then(x, k * 0.1, mix(wood(0.03, A5, 1), 1, glass(0.05, LADDER[k], 0.3, 0), 0.5), 0.6 + 0.08 * k);
                return at(x, LOW);
            }
            case 9: return at(wood(0.022, D5, 0.25), FAINT);                                               // touch: a finger on glass
            default: return at(room(then(glass(0.10, D5, 0.6, 0), 0.05, mix(glass(0.34, A5, 0.6, 0), 1, glass(0.30, D6, 0.4, 0), 0.5), 1), 0.4), MID);   // unlock: a fifth, opening
        }
    }

    /** the unlock's tone of a day: a walk along the ringtones' five notes, each step drawn from where it stands (a Markov chain), home at the end; the fuller the day (0..1), the more notes */
    static int[] walk(long day, float full) {
        java.util.Random r = new java.util.Random(day * 6151L + 3); int n = 2 + Math.round(3 * Math.max(0, Math.min(1, full))), at = 1 + r.nextInt(3); int[] m = new int[n]; double[][] step = {{0.15, 0.55, 0.3}, {0.35, 0.4, 0.25}};       // on by one, by two, back
        boolean up = true;
        for (int i = 0; i < n - 1; i++) {
            m[i] = LADDER[at] - 12; double x = r.nextDouble(); double[] s = step[up ? 0 : 1];
            int by = x < s[0] ? 1 : x < s[0] + s[1] ? 2 : -1; up = by > 0;
            at = Math.max(0, Math.min(6, at + by));
        }
        m[n - 1] = m[Math.max(0, n - 2)] >= A5 ? D6 : A5;
        return m;
    }
    static short[] unlock(long day, float full) {
        int[] m = walk(day, full); double[] x = glass(0.10, m[0], 0.6, 0);
        for (int i = 1; i < m.length; i++) x = then(x, i * 0.055, glass(i == m.length - 1 ? 0.34 : 0.12, m[i], 0.5, 0), i == m.length - 1 ? 1 : 0.8);
        return at(room(x, 0.4), MID);
    }

    // ---- the minute repeater: a low stroke for each hour, high and low for each quarter, a high one for each minute after it
    static int[] strokes(int hour, int minute) { int h = hour % 12; return new int[]{h == 0 ? 12 : h, minute / 15, minute % 15}; }
    static short[] repeater(int hour, int minute) {
        int[] s = strokes(hour, minute); double[] low = gong(D5), high = gong(A5); double t = 0; int n = s[0] + 2 * s[1] + s[2]; double[] at = new double[n]; boolean[] up = new boolean[n]; int k = 0;
        for (int i = 0; i < s[0]; i++) { at[k++] = t; t += 0.62; }
        t += 0.35; for (int i = 0; i < s[1]; i++) { at[k] = t; up[k++] = true; at[k++] = t + 0.26; t += 0.82; }
        t += s[1] > 0 ? 0.35 : 0.1; for (int i = 0; i < s[2]; i++) { at[k] = t; up[k++] = true; t += 0.46; }
        double[] x = new double[n(at[n - 1]) + low.length + 1];
        for (int i = 0; i < n; i++) { double[] g = up[i] ? high : low; int o = n(at[i]); for (int j = 0; j < g.length && o + j < x.length; j++) x[o + j] += g[j]; }
        return at(x, MID);
    }
    /** a wire gong struck by a small hammer: tones that are no harmonics of each other, the upper ones gone sooner */
    private static double[] gong(double midi) {
        int n = n(1.5); double[] x = new double[n]; double f = hz(midi); double[][] part = {{1, 1, 0.55}, {2.41, 0.42, 0.3}, {3.9, 0.22, 0.16}, {5.83, 0.1, 0.08}};
        for (double[] p : part) for (int i = 0; i < n; i++) x[i] += p[1] * Math.sin(2 * Math.PI * f * p[0] * i / RATE) * env(i, n, 0.0008, p[2]);
        return x;
    }

    /** a tick for each segment of tape, higher further into the track (0..1) */
    static short[] seek(float at) { return at(glass(0.035, LADDER[Math.max(0, Math.min(LADDER.length - 1, (int) (at * LADDER.length)))], 0.5, 0), FAINT); }
}
