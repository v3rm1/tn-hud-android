package com.tokyonight.hud.live;

/**
 * A track's key and tempo from its samples (mono, any rate from 8 to 48 kHz), for the music library's mixes (KeyLib). Key: the energy of every
 * pitch class (65 to 1500 Hz, from 4096-point frames), correlated with the Krumhansl-Schmuckler major and minor profiles at all twelve rotations;
 * the confidence is the gap between the best correlation and the best one in another key. Tempo: the spectral flux (what rises, per frame) is the
 * onset signal, its autocorrelation over the lags of 70 to 180 beats a minute is weighted by a broad preference for 120 (log-Gaussian, one
 * octave wide), and the peak is refined by a parabola. Pure arithmetic, no Android classes, so it is tested on synthetic chords and clicks.
 */
final class Analyse {
    private Analyse() { }

    static final String[] NOTES = {"C", "C#", "D", "D#", "E", "F", "F#", "G", "G#", "A", "A#", "B"};
    static final double[] MAJOR = {6.35, 2.23, 3.48, 2.33, 4.38, 4.09, 2.52, 5.19, 2.39, 3.66, 2.29, 2.88};
    static final double[] MINOR = {6.33, 2.68, 3.52, 5.38, 2.60, 3.53, 2.54, 4.75, 3.98, 2.69, 3.34, 3.17};

    static final class Result { int tonic; boolean major; double conf, bpm; }

    /** in place: the discrete Fourier transform of re + i im (the length a power of two) */
    static void fft(double[] re, double[] im) {
        int n = re.length;
        for (int i = 1, j = 0; i < n; i++) {
            int bit = n >> 1;
            for (; (j & bit) != 0; bit >>= 1) j ^= bit;
            j ^= bit;
            if (i < j) { double t = re[i]; re[i] = re[j]; re[j] = t; t = im[i]; im[i] = im[j]; im[j] = t; }
        }
        for (int len = 2; len <= n; len <<= 1) {
            double ang = -2 * Math.PI / len, wr = Math.cos(ang), wi = Math.sin(ang);
            for (int i = 0; i < n; i += len) {
                double cr = 1, ci = 0;
                for (int k = 0; k < len / 2; k++) {
                    int a = i + k, b = i + k + len / 2;
                    double xr = re[b] * cr - im[b] * ci, xi = re[b] * ci + im[b] * cr;
                    re[b] = re[a] - xr; im[b] = im[a] - xi; re[a] += xr; im[a] += xi;
                    double t = cr * wr - ci * wi; ci = cr * wi + ci * wr; cr = t;
                }
            }
        }
    }

    static double corr(double[] a, double[] b, int shift) {
        double ma = 0, mb = 0;
        for (int i = 0; i < 12; i++) { ma += a[i]; mb += b[(i - shift + 12) % 12]; }
        ma /= 12; mb /= 12;
        double sab = 0, saa = 0, sbb = 0;
        for (int i = 0; i < 12; i++) { double x = a[i] - ma, y = b[(i - shift + 12) % 12] - mb; sab += x * y; saa += x * x; sbb += y * y; }
        return saa <= 0 || sbb <= 0 ? 0 : sab / Math.sqrt(saa * sbb);
    }

    /** the pitch-class energy of the signal */
    static double[] chroma(short[] x, int rate) {
        final int N = 4096, H = 2048;
        double[] pc = new double[12], re = new double[N], im = new double[N], win = new double[N];
        for (int i = 0; i < N; i++) win[i] = 0.5 - 0.5 * Math.cos(2 * Math.PI * i / (N - 1));
        int lo = (int) Math.ceil(65.0 * N / rate), hi = Math.min(N / 2 - 1, (int) (1500.0 * N / rate));
        for (int s = 0; s + N <= x.length; s += H) {
            for (int i = 0; i < N; i++) { re[i] = x[s + i] / 32768.0 * win[i]; im[i] = 0; }
            fft(re, im);
            for (int k = lo; k <= hi; k++) {
                double f = (double) k * rate / N, midi = 69 + 12 * Math.log(f / 440.0) / Math.log(2);
                int p = (int) (((Math.round(midi) % 12) + 12) % 12);
                pc[p] += Math.log(1 + 50 * Math.sqrt(re[k] * re[k] + im[k] * im[k]));
            }
        }
        return pc;
    }

    /** beats a minute, or 0 when the signal is too short or flat */
    static double tempo(short[] x, int rate) {
        final int N = 1024, H = 256;
        int frames = (x.length - N) / H;
        if (frames < 64) return 0;
        double[] re = new double[N], im = new double[N], prev = new double[N / 2], flux = new double[frames], win = new double[N];
        for (int i = 0; i < N; i++) win[i] = 0.5 - 0.5 * Math.cos(2 * Math.PI * i / (N - 1));
        for (int t = 0; t < frames; t++) {
            for (int i = 0; i < N; i++) { re[i] = x[t * H + i] / 32768.0 * win[i]; im[i] = 0; }
            fft(re, im);
            double f = 0;
            for (int k = 1; k < N / 2; k++) { double m = Math.log(1 + 100 * Math.sqrt(re[k] * re[k] + im[k] * im[k])); f += Math.max(0, m - prev[k]); prev[k] = m; }
            flux[t] = f;
        }
        double mean = 0; for (double v : flux) mean += v; mean /= frames;
        for (int t = 0; t < frames; t++) flux[t] = Math.max(0, flux[t] - mean);
        double fr = (double) rate / H;
        int l0 = (int) Math.floor(fr * 60 / 180), l1 = (int) Math.ceil(fr * 60 / 70);
        double best = 0, bl = 0; double[] ac = new double[l1 + 2];
        for (int lag = Math.max(2, l0 - 1); lag <= l1 + 1 && lag < frames / 2; lag++) {
            double s = 0; for (int t = lag; t < frames; t++) s += flux[t] * flux[t - lag];
            ac[lag] = s / (frames - lag);
        }
        for (int lag = Math.max(2, l0); lag <= l1 && lag < frames / 2 - 1; lag++) {
            double bpm = fr * 60 / lag, w = Math.exp(-0.5 * Math.pow(Math.log(bpm / 120.0) / Math.log(2) / 0.8, 2));
            double v = ac[lag] * w;
            if (v > best && ac[lag] >= ac[lag - 1] && ac[lag] >= ac[lag + 1]) { best = v; bl = lag; }
        }
        if (best <= 0) return 0;
        int L = (int) bl;
        double a = ac[L - 1], b = ac[L], c = ac[L + 1], d = a - 2 * b + c, off = d == 0 ? 0 : 0.5 * (a - c) / d;
        return fr * 60 / (bl + Math.max(-0.5, Math.min(0.5, off)));
    }

    static Result of(short[] x, int rate) {
        Result r = new Result();
        double[] pc = chroma(x, rate);
        double best = -2, other = -2; int bt = 0; boolean bm = true;
        for (int k = 0; k < 24; k++) {
            boolean maj = k < 12; int t = k % 12;
            double c = corr(pc, maj ? MAJOR : MINOR, t);
            if (c > best) { if (t != bt || maj != bm) other = Math.max(other, best); best = c; bt = t; bm = maj; }
            else other = Math.max(other, c);
        }
        r.tonic = bt; r.major = bm; r.conf = best - other;
        r.bpm = tempo(x, rate);
        return r;
    }

    /** "8B" for C major, "5A" for C minor (the Camelot wheel DJs mix by) */
    static String camelot(int tonic, boolean major) {
        int n = major ? new int[]{8, 3, 10, 5, 12, 7, 2, 9, 4, 11, 6, 1}[tonic] : new int[]{5, 12, 7, 2, 9, 4, 11, 6, 1, 8, 3, 10}[tonic];
        return n + (major ? "B" : "A");
    }

    /** two keys that mix cleanly: the same, a step either way round the wheel, or the same number's other mode */
    static boolean compatible(String a, String b) {
        if (a == null || b == null || a.length() < 2 || b.length() < 2) return false;
        int na = Integer.parseInt(a.substring(0, a.length() - 1)), nb = Integer.parseInt(b.substring(0, b.length() - 1));
        boolean sa = a.endsWith("A"), sb = b.endsWith("A");
        if (sa == sb) { int d = Math.abs(na - nb); return d == 0 || d == 1 || d == 11; }
        return na == nb;
    }

    /** two tempos that mix: within 6 %, counting half and double time */
    static boolean tempoNear(double a, double b) {
        if (a <= 0 || b <= 0) return false;
        for (double m : new double[]{1, 2, 0.5}) if (Math.abs(a - b * m) / a <= 0.06) return true;
        return false;
    }

    static String name(int tonic, boolean major) { return NOTES[tonic] + (major ? " major" : " minor"); }

}
