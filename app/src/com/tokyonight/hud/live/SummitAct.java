package com.tokyonight.hud.live;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.os.Bundle;
import android.view.MotionEvent;
import android.view.View;

import java.util.ArrayList;
import java.util.Locale;

/** The summit log (Summits): the peaks your paths reached, highest first, how often and when last; then the near
 *  misses, closest first. Tap a peak for it on the map. */
public class SummitAct extends Activity {
    ArrayList<Object[]> rows = new ArrayList<Object[]>();

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().setStatusBarColor(0xFF000000); getWindow().setNavigationBarColor(0xFF000000);
        Metro.loadAccent(Prefs.of(this));
        final V v = new V(this);
        android.widget.ScrollView sv = new android.widget.ScrollView(this);
        sv.setFillViewport(true); sv.setBackgroundColor(0xFF000000);
        sv.addView(v);
        setContentView(SubAppChrome.deckFrame(this, "SUMMIT LOG", Metro.ACCENT, sv));
        Bg.thread(new Runnable() { public void run() {
            final ArrayList<Object[]> L = Summits.table(SummitAct.this);
            runOnUiThread(new Runnable() { public void run() { rows = L; v.requestLayout(); v.invalidate(); } });
        } }).start();
    }

    final class V extends View {
        final float dp; final Paint q = new Paint(Paint.ANTI_ALIAS_FLAG); final DeckCards cards = new DeckCards();
        final ArrayList<Object[]> hits = new ArrayList<Object[]>();

        V(Context c) { super(c); dp = c.getResources().getDisplayMetrics().density; setBackgroundColor(0xFF000000); MetroShade.fonts(c); }

        void text(Canvas c, String s, float x, float y, float sz, int col, Paint.Align al, boolean mono) { s = Calm.say(s); sz = Math.max(12, sz);
            q.setTypeface(mono ? MetroShade.mono(getContext()) : MetroShade.light); q.setTextSize(sz * dp); q.setColor(col); q.setTextAlign(al);
            c.drawText(s, x, y, q);
        }

        @Override protected void onMeasure(int w, int h) {
            setMeasuredDimension(MeasureSpec.getSize(w), (int) Math.max(MeasureSpec.getSize(h), (150 + rows.size() * 56 + 80) * dp));
        }

        @Override protected void onDraw(Canvas c) {
            hits.clear();
            float w = getWidth(), m = 16 * dp, y = 18 * dp;
            int acc = Metro.ACCENT, dim = Metro.DIM;
            y = cards.next(c, y - 12 * dp, w, m, dp, q) - 16 * dp;
            int reached = 0, near = 0, top = 0;
            for (Object[] r : rows) { if ((Integer) r[2] > 0) { reached++; top = Math.max(top, (Integer) r[1]); } else near++; }
            y += 46 * dp;
            text(c, String.valueOf(reached), m, y, 44, Metro.BRIGHT, Paint.Align.LEFT, false);
            text(c, (reached == 1 ? "PEAK" : "PEAKS") + (top > 0 ? String.format(Locale.ROOT, " · HIGHEST %,d M", top) : ""), m + 70 * dp, y, 11, dim, Paint.Align.LEFT, true);
            y += 34 * dp;
            if (rows.isEmpty()) {
                text(c, "No peaks yet. Walks recorded as paths are", m, y, 16, dim, Paint.Align.LEFT, false); y += 22 * dp;
                text(c, "checked against OpenStreetMap's peaks.", m, y, 16, dim, Paint.Align.LEFT, false);
                return;
            }
            boolean nearHead = false;
            java.text.SimpleDateFormat df = new java.text.SimpleDateFormat("d MMM yyyy", Locale.UK);
            for (Object[] r : rows) {
                int times = (Integer) r[2];
                if (times == 0 && !nearHead) {
                    nearHead = true; y += 18 * dp;
                    text(c, "NEAR MISSES · " + near, m, y, 11, acc, Paint.Align.LEFT, true); y += 26 * dp;
                }
                String name = (String) r[0]; int ele = (Integer) r[1];
                text(c, name, m, y, 18, times > 0 ? Metro.BRIGHT : 0xCCFFFFFF, Paint.Align.LEFT, false);
                if (ele > 0) text(c, String.format(Locale.ROOT, "%,d m", ele), w - m, y, 14, times > 0 ? acc : dim, Paint.Align.RIGHT, true);
                String sub = times > 0 ? (times == 1 ? "ONCE" : times + " TIMES") + " · LAST " + df.format(new java.util.Date((Long) r[3])).toUpperCase(Locale.UK)
                        : "CLOSEST " + r[4] + " M · " + df.format(new java.util.Date((Long) r[3])).toUpperCase(Locale.UK);
                text(c, sub, m, y + 18 * dp, 10, dim, Paint.Align.LEFT, true);
                hits.add(new Object[]{new RectF(0, y - 24 * dp, w, y + 28 * dp), r});
                y += 56 * dp;
            }
            cards.end(c, y, dp, q);
        }

        @Override public boolean onTouchEvent(MotionEvent e) {
            if (e.getActionMasked() != MotionEvent.ACTION_UP) return true;
            for (Object[] h : hits) {
                if (!((RectF) h[0]).contains(e.getX(), e.getY())) continue;
                Object[] r = (Object[]) h[1];
                double la = (Double) r[5], lo = (Double) r[6];
                try {
                    startActivity(new Intent(Intent.ACTION_VIEW, android.net.Uri.parse(String.format(Locale.US, "geo:%.6f,%.6f?q=%.6f,%.6f(%s)", la, lo, la, lo, android.net.Uri.encode((String) r[0])))));
                }
                catch (Throwable t) { Metro.toast(getContext(), "No maps app"); }
                break;
            }
            return true;
        }
    }
}
