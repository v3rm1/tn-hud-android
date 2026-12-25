package com.tokyonight.hud.live;

import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Shader;

/**
 * A line that leaves the day's thread and runs under what it belongs to (NowBlocks): the waves of a track, the slope of a charge
 * running out or coming in, a straight one for a timer or a way. It is a bundle of fine strands, each point on a spring and each
 * strand softer than the one before, so a change fans them out and they close up as they settle. The bright part says how far
 * things are. form() is pure (StrandsTest).
 */
final class Strands {
    static final int N = 96, MANY = 4, LEAD = 9, EVEN = 0, WAVE = 1, FALL = 2, RISE = 3;

    private final float[][] x = new float[MANY][N], y = new float[MANY][N], v = new float[MANY][N]; private final float[] to = new float[2 * N];
    private final Path path = new Path(); private final Spring lit = new Spring(0, 70, 13); private long at = -1; private boolean made; private Shader shade; private int shadeCol; private float shadeW;

    /** the line of a form in a box w by h, from the thread, lead to its left: x, y, x, y ...; t: ms; beat: how much it plays; j: which strand (they part a little) */
    static void form(int kind, float w, float h, float lead, double t, float beat, int j, float[] o) {
        float part = 1 - 0.13f * j;
        for (int i = 0; i < N; i++) {
            float u = Math.max(0, (i - LEAD) / (float) (N - 1 - LEAD)), px = u * w, py = 0.5f * h; double env = Math.sin(Math.PI * u);
            if (kind == WAVE) py += (float) (0.46 * h * beat * env * part * (0.6 * Math.sin(u * 23 + t / 230 + 0.5 * j) + 0.4 * Math.sin(u * 41 - t / 170)));
            else if (kind == FALL || kind == RISE) py = h * (0.14f + 0.72f * (float) Math.pow(kind == FALL ? u : 1 - u, 1.5 + 0.25 * j));
            if (i < LEAD) { float s = i / (float) LEAD; px = -lead * (1 - s * s); py = Math.max(0, py - lead * (1 - s) * (1 - s)); }
            o[2 * i] = px; o[2 * i + 1] = py;
        }
    }

    /** the second colour a line runs into */
    static int second(int col) { return col == HomeData.ORANGE ? HomeData.RED : col == HomeData.BLUE || col == HomeData.GREEN ? HomeData.CYAN : col == HomeData.VIOLET ? HomeData.BLUE : col == HomeData.RED ? HomeData.ORANGE : HomeData.VIOLET; }

    /** at 0, 0 in a box w by h; amount: how much of it is bright. True while it still moves. */
    boolean draw(Canvas c, Paint p, int kind, float w, float h, float lead, float amount, float beat, int col, boolean fx, float dp, long now) {
        float dt = at < 0 ? 0.016f : Math.min(0.034f, Math.max(0, now - at) / 1000f), move = 0; at = now;
        if (fx && made) lit.to(amount, now); else lit.set(amount);
        if (shade == null || shadeCol != col || shadeW != w) { shadeCol = col; shadeW = w; shade = new LinearGradient(0, 0, w, 0, col, second(col), Shader.TileMode.CLAMP); }
        p.setStyle(Paint.Style.STROKE); p.setStrokeCap(Paint.Cap.ROUND); p.setStrokeJoin(Paint.Join.ROUND); int upTo = LEAD + Math.round(Math.max(0, Math.min(1, lit.v)) * (N - 1 - LEAD));
        for (int j = MANY - 1; j >= 0; j--) {
            form(kind, w, h, lead, fx ? now : 0, beat, j, to); float[] X = x[j], Y = y[j], V = v[j]; float k = 170 - 34 * j, d = 15 - 2.2f * j;
            for (int i = 0; i < N; i++) {
                X[i] = to[2 * i]; float want = to[2 * i + 1]; if (!fx) { Y[i] = want; V[i] = 0; continue; } if (!made) { Y[i] = 0.5f * h; V[i] = 0; }
                for (int s = 0; s < 2; s++) { V[i] += (k * (want - Y[i]) - d * V[i]) * dt / 2; Y[i] += V[i] * dt / 2; } move = Math.max(move, Math.abs(V[i]));
            }
            int a = new int[]{255, 128, 76, 46}[j]; p.setStrokeWidth((j == 0 ? 2.2f : 1.2f) * dp);
            if (upTo < N - 1) { p.setShader(null); p.setColor(HomeTimeline.withA(Metro.LINE, a)); line(X, Y, upTo, N - 1); c.drawPath(path, p); }
            p.setShader(shade); p.setColor(0xFFFFFFFF); p.setAlpha(a); line(X, Y, 0, upTo); c.drawPath(path, p);
        }
        made = true; p.setShader(null); p.setAlpha(255); p.setStrokeCap(Paint.Cap.BUTT);
        return fx && (move > 1.6f * dp || !lit.still(amount) || flows(kind, beat));
    }

    /** a track that plays runs on by itself */
    static boolean flows(int kind, float beat) { return kind == WAVE && beat > 0.5f; }

    private void line(float[] X, float[] Y, int a, int b) { path.rewind(); path.moveTo(X[a], Y[a]); for (int i = a + 1; i < b; i++) path.quadTo(X[i], Y[i], (X[i] + X[i + 1]) / 2, (Y[i] + Y[i + 1]) / 2); path.lineTo(X[b], Y[b]); }
}
