package com.tokyonight.hud.live;

import android.app.Activity;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.os.Bundle;
import android.widget.ScrollView;

import java.util.ArrayList;
import java.util.Locale;

/**
 * The model's report card (Card has the numbers), drawn as a scanner readout: today's hit rate of the grid for now
 * with 14 days of bars, how often each rank held, a reliability diagram (predicted against observed, notifications and
 * now tiles) with its calibration error, and the habits that gained or lost weight this week. Search "model" or
 * "report card"; Settings › Learning & model › Learning.
 */
public class CardAct extends Activity {
    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().setStatusBarColor(0xFF000000); getWindow().setNavigationBarColor(0xFF000000);
        Metro.loadAccent(Prefs.of(this));
        Metro.calm(this);
        ScrollView sv = new ScrollView(this);
        sv.setBackgroundColor(0xFF000000);
        sv.addView(new V(this));
        setContentView(SubAppChrome.withHubTap(this, sv));
    }

    static String pct(float f) { return Math.round(f * 100) + " %"; }

    final class V extends HudView {
        final ArrayList<int[]> days = Card.days(Prefs.of(CardAct.this));
        final float[] rank = Card.rank(CardAct.this), calN = Card.cal(CardAct.this, "n"), calT = Card.cal(CardAct.this, "t");
        final ArrayList<Object[]> moves = Card.moves(CardAct.this);
        final float acc = Learn.accuracy(CardAct.this);

        V(Context c) { super(c); }

        void note(Canvas c, String s, float m, float y, float w) {
            q.setTypeface(MetroShade.regular); q.setTextSize(12 * dp); q.setColor(Metro.DIM); q.setTextAlign(Paint.Align.LEFT);
            for (String ln : wrap(s, w, 4)) { c.drawText(ln, m, y, q); y += 16 * dp; }
        }

        @Override protected void onDraw(Canvas c) {
            float W = getWidth(), m = 16 * dp, y = 40 * dp, iw = W - 2 * m;
            int acc0 = Metro.ACCENT, alt = 0xFFBB9AF7;
            text(c, "TN-HUD // MODEL REPORT CARD \u25be", m, y, 11, acc0, Paint.Align.LEFT, 0);
            y += 46 * dp;
            // ---- today's guesses
            int today = Days.day(System.currentTimeMillis());
            int[] t = !days.isEmpty() && days.get(days.size() - 1)[0] == today ? days.get(days.size() - 1) : new int[]{today, 0, 0};
            text(c, t[2] == 0 ? "--" : pct(t[1] / (float) t[2]), m, y, 44, Metro.TEXT, Paint.Align.LEFT, 1);
            text(c, "GRID FOR NOW · TODAY", W - m, y - 22 * dp, 10, Metro.SUB, Paint.Align.RIGHT, 0);
            text(c, t[1] + " OF " + t[2] + " LAUNCHES", W - m, y - 4 * dp, 10, Metro.DIM, Paint.Align.RIGHT, 0);
            y += 14 * dp;
            if (acc >= 0) { text(c, "ABOUT THE LAST 50 LAUNCHES: " + pct(acc), m, y + 6 * dp, 10, Metro.DIM, Paint.Align.LEFT, 0); y += 16 * dp; }
            // 14 days of bars
            float bh = 48 * dp, bw = iw / 14f;
            y += 10 * dp;
            for (int i = 0; i < 14; i++) {
                int d = today - 13 + i; int[] x = null;
                for (int[] e : days) if (e[0] == d) x = e;
                float f = x == null || x[2] == 0 ? 0 : x[1] / (float) x[2];
                float hgt = x == null || x[2] == 0 ? 2 * dp : Math.max(3 * dp, bh * f);
                q.setStyle(Paint.Style.FILL); q.setColor(x == null || x[2] == 0 ? Metro.LINE : i == 13 ? acc0 : (acc0 & 0xFFFFFF) | 0x99000000);
                c.drawRect(m + i * bw + 2 * dp, y + bh - hgt, m + (i + 1) * bw - 2 * dp, y + bh, q);
            }
            y += bh + 16 * dp;
            text(c, "14 DAYS AGO", m, y, 10, Metro.DIM, Paint.Align.LEFT, 0);
            text(c, "TODAY", W - m, y, 10, Metro.DIM, Paint.Align.RIGHT, 0);
            y += 10 * dp;
            // ---- by rank
            float all = 0; for (float v : rank) all += v;
            if (all >= 1) {
                y = section(c, "WHICH GUESS HELD", y, W, m);
                float top1 = rank[0] / all, top4 = (rank[0] + rank[1] + rank[2] + rank[3]) / all, grid = (all - rank[8]) / all;
                String[][] rows = {{"TOP GUESS", pct(top1)}, {"IN THE TOP FOUR", pct(top4)}, {"ANYWHERE IN THE GRID", pct(grid)}};
                float[] fs = {top1, top4, grid};
                for (int i = 0; i < 3; i++) {
                    text(c, rows[i][0], m, y, 10, Metro.SUB, Paint.Align.LEFT, 0);
                    text(c, rows[i][1], W - m, y, 10, Metro.TEXT, Paint.Align.RIGHT, 0);
                    y += 8 * dp;
                    q.setStyle(Paint.Style.FILL); q.setColor(Metro.RULE); c.drawRect(m, y, W - m, y + 4 * dp, q);
                    q.setColor(acc0); c.drawRect(m, y, m + iw * fs[i], y + 4 * dp, q);
                    y += 26 * dp;
                }
            }
            // ---- reliability diagram
            y = section(c, "CALIBRATION", y, W, m);
            float sz = Math.min(iw, 300 * dp), x0 = m, y0 = y, x1 = x0 + sz, y1 = y0 + sz;
            q.setStyle(Paint.Style.STROKE); q.setStrokeWidth(Math.max(1, dp)); q.setColor(Metro.LINE);
            c.drawRect(x0, y0, x1, y1, q);
            for (int g = 1; g < 4; g++) { float gx = x0 + sz * g / 4f, gy = y1 - sz * g / 4f; c.drawLine(gx, y0, gx, y1, q); c.drawLine(x0, gy, x1, gy, q); }
            q.setColor(Metro.SUB); c.drawLine(x0, y1, x1, y0, q);       // perfect calibration
            float[][] srcs = {calN, calT}; int[] cols = {acc0, alt};
            for (int s = 0; s < 2; s++) {
                float[] v = srcs[s]; float n = Card.total(v);
                if (n < 1) continue;
                path.reset(); boolean first = true;
                for (int i = 0; i < 10; i++) {
                    if (v[i] < 0.5f) continue;
                    float px = x0 + sz * (i + 0.5f) / 10f, py = y1 - sz * (v[10 + i] / v[i]);
                    if (first) path.moveTo(px, py); else path.lineTo(px, py);
                    first = false;
                    q.setStyle(Paint.Style.FILL); q.setColor(cols[s]);
                    c.drawCircle(px, py, (2.5f + 5f * (float) Math.sqrt(v[i] / n)) * dp, q);
                }
                q.setStyle(Paint.Style.STROKE); q.setStrokeWidth(1.5f * dp); q.setColor(cols[s]); c.drawPath(path, q);
            }
            text(c, "PREDICTED →", x1, y1 + 16 * dp, 10, Metro.DIM, Paint.Align.RIGHT, 0);
            text(c, "↑ OBSERVED", x0 + 4 * dp, y0 + 14 * dp, 10, Metro.DIM, Paint.Align.LEFT, 0);
            y = y1 + 36 * dp;
            String[] lab = {"NOTIFICATIONS OPENED", "NOW TILES TAPPED"};
            for (int s = 0; s < 2; s++) {
                float e = Card.ece(srcs[s]), n = Card.total(srcs[s]);
                q.setStyle(Paint.Style.FILL); q.setColor(cols[s]); c.drawRect(m, y - 8 * dp, m + 10 * dp, y, q);
                text(c, lab[s], m + 18 * dp, y, 10, Metro.SUB, Paint.Align.LEFT, 0);
                text(c, e < 0 ? "NO OUTCOMES YET" : String.format(Locale.US, "ECE %.2f · %d", e, Math.round(n)), W - m, y, 10, Metro.TEXT, Paint.Align.RIGHT, 0);
                y += 22 * dp;
            }
            note(c, "A dot on the diagonal means that when the model said 70 %, it happened 70 % of the time. Dot size: how many outcomes. ECE: the average gap, weighted by count (0 is perfect).", m, y, iw);
            y += 70 * dp;
            // ---- habits that moved
            y = section(c, "HABITS THAT MOVED THIS WEEK", y, W, m);
            if (moves.isEmpty()) { text(c, "NOTHING MOVED MUCH", m, y, 11, Metro.SUB, Paint.Align.LEFT, 0); y += 26 * dp; }
            for (Object[] mv : moves) {
                float m0 = (Float) mv[2], m1 = (Float) mv[3];
                boolean up = m1 > m0;
                text(c, (up ? "▲ " : "▼ ") + String.format(Locale.US, "%+d", Math.round((m1 - m0) * 100)) + " PTS", W - m, y, 10, up ? 0xFF9ECE6A : 0xFFF7768E, Paint.Align.RIGHT, 0);
                q.setTypeface(MetroShade.semi); q.setTextSize(16 * dp);
                text(c, fit((String) mv[0], iw - 90 * dp), m, y, 16, Metro.TEXT, Paint.Align.LEFT, 2);
                y += 18 * dp;
                text(c, ((String) mv[1]).toUpperCase(Locale.getDefault()) + " · " + pct(m0) + " → " + pct(m1), m, y, 10, Metro.DIM, Paint.Align.LEFT, 0);
                y += 24 * dp;
            }
            note(c, "Each now tile has a Beta(1 + taps, 1 + refusals) per place, part of day and weekday or weekend; its mean against the one kept a week earlier. Everything here is worked out and kept on this phone.", m, y + 6 * dp, iw);
            fitHeight(foldEnd(y) + 90 * dp);
        }
    }
}
