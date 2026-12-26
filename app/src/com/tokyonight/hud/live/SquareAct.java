package com.tokyonight.hud.live;

import android.app.Activity;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.os.Bundle;
import android.view.MotionEvent;
import android.view.View;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.Locale;

/** Max square (search "max square"; Squares): the explored cells around your largest full square, the square, the
 *  largest cluster, and the cells that would make it one bigger; tap one to be buzzed there. */
public class SquareAct extends Activity {
    V v;
    HashSet<Long> cells, cluster;
    long[] best;
    ArrayList<long[]> next, miss;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().setStatusBarColor(0xFF000000); getWindow().setNavigationBarColor(0xFF000000);
        Metro.loadAccent(Prefs.of(this));
        v = new V(this);
        setContentView(SubAppChrome.deckFrame(this, "MAX SQUARE", Metro.ACCENT, v));
        Bg.thread(new Runnable() { public void run() {
            final HashSet<Long> C = new HashSet<Long>(Explore.seen(SquareAct.this));
            final long[] B = Squares.max(C);
            final ArrayList<long[]> N = B[0] > 0 ? Squares.next(C, B) : new ArrayList<long[]>();
            final ArrayList<long[]> M = N.isEmpty() ? new ArrayList<long[]>() : Squares.missing(C, N.get(0)[1], N.get(0)[2], (int) B[0] + 1);
            final HashSet<Long> K = Squares.cluster(C);
            runOnUiThread(new Runnable() { public void run() { cells = C; best = B; next = N; miss = M; cluster = K; v.invalidate(); } });
        } }).start();
    }

    final class V extends View {
        final float dp; final Paint q = new Paint(Paint.ANTI_ALIAS_FLAG);
        long wx0, wy0; int wn; float left, top, cs;

        V(Context c) { super(c); dp = c.getResources().getDisplayMetrics().density; setBackgroundColor(0xFF000000); MetroShade.fonts(c); }

        void text(Canvas c, String s, float x, float y, float sz, int col, Paint.Align al, boolean mono) { s = Calm.say(s); sz = Math.max(12, sz);
            q.setStyle(Paint.Style.FILL); q.setTypeface(mono ? MetroShade.mono(getContext()) : MetroShade.light); q.setTextSize(sz * dp); q.setColor(col); q.setTextAlign(al);
            c.drawText(s, x, y, q);
        }

        float sx(long x) { return left + (x - wx0) * cs; }
        float sy(long y) { return top + (wy0 + wn - 1 - y) * cs; }                 // north up

        @Override protected void onDraw(Canvas c) {
            float w = getWidth(), h = getHeight(), m = 16 * dp;
            DeckCards.frame(c, 6 * dp, h - 8 * dp, w, m, dp, q);
            if (cells == null) { DeckCards.state(c, q, dp, w, 60 * dp, "READING", "Reading the map\u2026"); return; }
            if (best[0] == 0) { DeckCards.state(c, q, dp, w, 60 * dp, "NOTHING YET", "Nothing explored yet. Walk somewhere new and it fills in."); return; }
            int s = (int) best[0];
            text(c, s + " × " + s, m, 96 * dp, 44, Metro.BRIGHT, Paint.Align.LEFT, false);
            double km = s * Explore.DY * 110.54;
            text(c, String.format(Locale.ROOT, "MAX SQUARE · %.1f KM A SIDE · CLUSTER %d CELLS · %d EXPLORED", km, cluster.size(), cells.size()), m, 118 * dp, 10, Metro.DIM, Paint.Align.LEFT, true);
            wn = Math.max(24, 3 * (s + 1));
            wx0 = best[1] + s / 2 - wn / 2; wy0 = best[2] + s / 2 - wn / 2;
            top = 140 * dp; float size = Math.min(w - 2 * m, h - top - 110 * dp); left = (w - size) / 2; cs = size / wn;
            q.setStyle(Paint.Style.FILL);
            for (long y = wy0; y < wy0 + wn; y++) for (long x = wx0; x < wx0 + wn; x++) {
                long k = Squares.key(x, y);
                if (!cells.contains(k)) continue;
                q.setColor(cluster.contains(k) ? 0x667AA2F7 : 0x337DCFFF);
                c.drawRect(sx(x) + 0.5f, sy(y) + 0.5f, sx(x) + cs - 0.5f, sy(y) + cs - 0.5f, q);
            }
            float pulse = (float) (0.5 + 0.5 * Math.sin(System.currentTimeMillis() / 300.0));
            for (long[] t : miss) {
                q.setColor(((int) (90 + 120 * pulse) << 24) | 0xE0AF68);
                c.drawRect(sx(t[0]) + 1, sy(t[1]) + 1, sx(t[0]) + cs - 1, sy(t[1]) + cs - 1, q);
            }
            q.setStyle(Paint.Style.STROKE); q.setStrokeWidth(2 * dp); q.setColor(Metro.ACCENT);
            c.drawRect(sx(best[1]), sy(best[2] + s - 1), sx(best[1] + s), sy(best[2] - 1), q);
            if (!next.isEmpty()) {
                long[] n = next.get(0);
                q.setStrokeWidth(dp); q.setColor(0xAAE0AF68);
                c.drawRect(sx(n[1]), sy(n[2] + s), sx(n[1] + s + 1), sy(n[2] - 1), q);
            }
            android.location.Location f = Places.fix;
            if (f != null) {
                long k = Explore.cell(f.getLatitude(), f.getLongitude());
                long x = Explore.cx(k), y = Explore.cy(k);
                if (x >= wx0 && x < wx0 + wn && y >= wy0 && y < wy0 + wn) { q.setStyle(Paint.Style.FILL); q.setColor(0xFFFFFFFF); c.drawCircle(sx(x) + cs / 2, sy(y) + cs / 2, 3 * dp, q); }
            }
            float y = top + size + 26 * dp;
            if (!next.isEmpty()) {
                text(c, next.get(0)[0] + (next.get(0)[0] == 1 ? " CELL" : " CELLS") + " TO " + (s + 1) + " × " + (s + 1), m, y, 14, 0xFFE0AF68, Paint.Align.LEFT, true);
                y += 20 * dp;
                text(c, "TAP AN AMBER CELL TO BE BUZZED TO IT", m, y, 10, Metro.SUB, Paint.Align.LEFT, true);
            }
            if (!miss.isEmpty()) postInvalidateDelayed(60);
        }

        @Override public boolean onTouchEvent(MotionEvent e) {
            if (e.getActionMasked() != MotionEvent.ACTION_UP || miss == null || cs == 0) return true;
            long x = wx0 + (long) Math.floor((e.getX() - left) / cs), y = wy0 + wn - 1 - (long) Math.floor((e.getY() - top) / cs);
            for (long[] t : miss) if (t[0] == x && t[1] == y) {
                double[] p = Squares.centre(x, y);
                Buzz.start(getContext(), p[0], p[1], "the next square's cell");
                Metro.toast(getContext(), "Buzz guidance to that cell");
                break;
            }
            return true;
        }
    }
}
