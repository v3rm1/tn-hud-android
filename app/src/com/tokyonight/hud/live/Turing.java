package com.tokyonight.hud.live;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;

/**
 * The charge as a pattern: while the phone charges, two substances that react and spread (Gray and Scott, after Turing) grow from the foot of
 * the lock upwards, a coat like a leopard's or a coral's, another each day. As much of it stands there as the battery is full. Worked out
 * once a day off the main thread; drawn as its outlines only, faint. Pref lkCoat. grow is pure (InventTest).
 */
final class Turing {
    private Turing() { }
    static final int W = 64, H = 132, STEPS = 5200;

    /** the pattern when it is done, and when each cell was reached, as a share of all, 0..1 (2: never) */
    static final class Coat { float[] v; float[] when; }

    static Coat grow(long seed) {
        java.util.Random r = new java.util.Random(seed); float[][] KIND = {{0.037f, 0.060f}, {0.030f, 0.057f}, {0.054f, 0.062f}, {0.029f, 0.057f}}; float[] k = KIND[r.nextInt(KIND.length)]; int n = W * H;
        float[] a = new float[n], b = new float[n], a1 = new float[n], b1 = new float[n]; int[] hit = new int[n]; java.util.Arrays.fill(a, 1);
        for (int i = 0; i < 7; i++) { int x = 3 + r.nextInt(W - 6), y = H - 3 - r.nextInt(6); for (int dx = -2; dx <= 2; dx++) for (int dy = -2; dy <= 2; dy++) { int q = Math.min(H - 1, Math.max(0, y + dy)) * W + (x + dx); a[q] = 0.5f; b[q] = 0.25f + 0.05f * r.nextFloat(); } }
        for (int s = 1; s <= STEPS; s++) {
            for (int y = 0; y < H; y++) for (int x = 0; x < W; x++) {
                int q = y * W + x, l = x == 0 ? q + W - 1 : q - 1, m = x == W - 1 ? q - W + 1 : q + 1, u = y == 0 ? q : q - W, d = y == H - 1 ? q : q + W; float c = a[q], e = b[q], f = c * e * e;
                a1[q] = c + 0.2097f * (a[l] + a[m] + a[u] + a[d] - 4 * c) - f + k[0] * (1 - c);
                b1[q] = e + 0.105f * (b[l] + b[m] + b[u] + b[d] - 4 * e) + f - (k[0] + k[1]) * e;
                if (hit[q] == 0 && b1[q] > 0.12f) hit[q] = s;
            }
            float[] t = a; a = a1; a1 = t; t = b; b = b1; b1 = t;
        }
        Coat c = new Coat(); c.v = b; c.when = new float[n]; int[] S = hit.clone(); java.util.Arrays.sort(S); int z = 0; while (z < n && S[z] == 0) z++;
        for (int i = 0; i < n; i++) { if (hit[i] == 0) { c.when[i] = 2; continue; } int p = java.util.Arrays.binarySearch(S, hit[i]); c.when[i] = (p - z) / (float) Math.max(1, n - z); }
        return c;
    }

    private static volatile Coat coat; private static volatile long of; private static volatile boolean busy; private static float[] lines; private static int linesOf = -1;
    static boolean on(Context c) { return Prefs.of(c).getBoolean("lkCoat", true); }
    static void draw(Canvas c, int w, int h, int pct, int col) {
        final long day = Days.day(System.currentTimeMillis());
        if ((coat == null || of != day) && !busy) { busy = true; Bg.run(new Runnable() { public void run() { try { coat = grow(day * 131L); of = day; linesOf = -1; } finally { busy = false; } } }); }
        Coat k = coat; if (k == null) return;
        if (linesOf != pct || lines == null) { lines = outline(k, pct / 100f); linesOf = pct; }
        float[] o = new float[lines.length]; float sx = w / (float) (W - 1), sy = h / (float) (H - 1); for (int i = 0; i < o.length; i++) o[i] = lines[i] * (i % 2 == 0 ? sx : sy);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG); p.setStyle(Paint.Style.STROKE); p.setStrokeCap(Paint.Cap.ROUND); p.setStrokeWidth(Math.max(1.5f, w / 700f)); p.setColor(HomeTimeline.withA(col, 0x26)); c.drawLines(o, p);
    }
    /** the outlines of what is reached by a share, in cells: x0 y0 x1 y1 */
    static float[] outline(Coat k, float part) {
        float[] v = new float[W * H]; for (int i = 0; i < v.length; i++) v[i] = (k.when[i] <= part ? k.v[i] : 0) - 0.13f;
        float[] o = new float[W * H * 8]; int n = 0;
        for (int y = 0; y + 1 < H; y++) for (int x = 0; x + 1 < W; x++) {
            float[] c = {v[y * W + x], v[y * W + x + 1], v[(y + 1) * W + x + 1], v[(y + 1) * W + x]}; int[][] at = {{x, y}, {x + 1, y}, {x + 1, y + 1}, {x, y + 1}}; float[] p = new float[8]; int q = 0;
            for (int e = 0; e < 4; e++) { float a = c[e], b = c[(e + 1) % 4]; if (a > 0 != b > 0) { float t = a / (a - b); p[q++] = at[e][0] + (at[(e + 1) % 4][0] - at[e][0]) * t; p[q++] = at[e][1] + (at[(e + 1) % 4][1] - at[e][1]) * t; } }
            for (int s = 0; s + 3 < q; s += 4) for (int z = 0; z < 4; z++) o[n++] = p[s + z];
        }
        return java.util.Arrays.copyOf(o, n);
    }
}
