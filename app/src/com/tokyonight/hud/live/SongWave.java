package com.tokyonight.hud.live;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;

import java.io.File;

/**
 * How loud the playing track is from moment to moment, read once from its file when it is in the phone's own library (KeyLib decodes;
 * kept in the cache folder): drawn as its line, a finger along it seeks, and its beats go down the home's thread. A track that is only
 * streamed has none and keeps a straight line. loud(), bars() and onset() are pure (SongWaveTest).
 */
final class SongWave {
    private SongWave() { }

    static final int MS = 80; private static final long PIECE = 20000L, LONGEST = 20 * 60000L; private static final int KEEP = 40;
    private static String of = ""; private static volatile byte[] env; private static volatile boolean busy;

    /** the playing track's loudness, 0..100 for every 80 ms, or null: not read yet, or not to be had */
    static byte[] now(Context c) {
        final String k = Link.mTitle + "|" + Link.mArtist + "|" + Link.mDur; if (k.equals(of)) return env; if (busy || Link.mTitle == null || Link.mDur <= 0 || Link.mDur > LONGEST) return null;
        of = k; env = null; busy = true; final Context app = c.getApplicationContext();
        Bg.run(new Runnable() { public void run() { try { byte[] e = read(app, k); if (k.equals(of)) env = e; } finally { busy = false; } } }); return null;
    }

    private static byte[] read(Context c, String k) {
        MusicLib.Track t = KeyLib.playing(c); if (t == null || t.dur < 10000L) return null; File dir = new File(c.getCacheDir(), "waves"), f = new File(dir, t.id + "_" + t.dur);
        try {
            if (f.exists()) return java.nio.file.Files.readAllBytes(f.toPath());
            float[] all = new float[(int) (t.dur / MS) + 1];
            for (long at = 0; at < t.dur; at += PIECE) {
                if (!k.equals(of)) return null;                                             // another track by now
                long from = Math.max(0, Math.min(at, t.dur - PIECE)); Object[] d = KeyLib.decode(c, t.uri(), from, PIECE); if (d == null) { if (at == 0) return null; continue; }
                float[] r = loud((short[]) d[0], (Integer) d[1]); for (int i = 0; i < r.length; i++) { int x = (int) (from / MS) + i; if (x < all.length) all[x] = r[i]; }
            }
            byte[] e = level(all); if (!dir.isDirectory() && !dir.mkdirs()) return e; File[] old = dir.listFiles(); if (old != null && old.length >= KEEP) for (File o : old) if (!o.delete()) break;
            java.nio.file.Files.write(f.toPath(), e); return e;
        } catch (Throwable x) { Incidents.fail(c, "wave", x); return null; }
    }

    /** the loudness (root mean square) of every 80 ms of samples */
    static float[] loud(short[] s, int rate) {
        int w = Math.max(1, rate * MS / 1000), n = s.length / w; float[] o = new float[n];
        for (int i = 0; i < n; i++) { double q = 0; for (int j = 0; j < w; j++) { float v = s[i * w + j]; q += v * v; } o[i] = (float) Math.sqrt(q / w); } return o;
    }

    /** brought to 0..100, the loudest fiftieth cut off so that one knock doesn't flatten the rest */
    static byte[] level(float[] a) {
        float[] s = a.clone();
        java.util.Arrays.sort(s);
        float top = Math.max(1, s.length == 0 ? 1 : s[Math.min(s.length - 1, s.length * 49 / 50)]);
        byte[] o = new byte[a.length];
        for (int i = 0; i < a.length; i++) o[i] = (byte) Math.round(100 * Math.min(1, a[i] / top));
        return o;
    }

    /** in n bars: each the mean of its stretch, 0..1, the quietest of them still to be seen */
    static float[] bars(byte[] e, int n) {
        float[] o = new float[n];
        float lo = 1, hi = 0;
        for (int i = 0; i < n; i++) {
            int a = (int) ((long) i * e.length / n), b = Math.max(a + 1, (int) ((long) (i + 1) * e.length / n));
            float q = 0;
            for (int j = a; j < b && j < e.length; j++) q += e[j];
            o[i] = q / (b - a) / 100;
            lo = Math.min(lo, o[i]);
            hi = Math.max(hi, o[i]);
        }
        for (int i = 0; i < n; i++) o[i] = 0.1f + 0.9f * (hi - lo < 0.02f ? 0.5f : (o[i] - lo) / (hi - lo)); return o;
    }

    /** how hard a beat sets in at a moment, 0 (none) to 1 */
    static float onset(byte[] e, long ms) {
        int i = (int) (ms / MS);
        if (i < 2 || i >= e.length) return 0;
        float d = (e[i] - Math.min(e[i - 1], e[i - 2])) / 100f;
        return d < 0.14f ? 0 : Math.min(1, d * 1.8f);
    }

    private static byte[] barsOf; private static float[] bars;
    /** along y, from x, w wide and h high: bright up to level */
    static void draw(Canvas c, Paint p, byte[] e, float x, float y, float w, float h, float level, int col, float dp) {
        int n = Math.max(8, (int) (w / (3 * dp))); if (barsOf != e || bars == null || bars.length != n) { barsOf = e; bars = bars(e, n); }
        p.setShader(null); p.setStyle(Paint.Style.STROKE); p.setStrokeCap(Paint.Cap.ROUND); p.setStrokeWidth(1.4f * dp); float step = w / n;
        for (int i = 0; i < n; i++) {
            float at = x + (i + 0.5f) * step, k = bars[i] * h / 2;
            p.setColor((i + 0.5f) / n <= level ? col : Metro.LINE);
            c.drawLine(at, y - k, at, y + k, p);
        }
        p.setStrokeCap(Paint.Cap.BUTT);
    }
}
