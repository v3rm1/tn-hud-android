package com.tokyonight.hud.live;

import android.app.Activity;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.os.Bundle;
import android.view.MotionEvent;
import android.view.View;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.Locale;

/**
 * Watch accuracy (search "watch accuracy"): tap as the wrist watch's second hand reaches 12. The tap's time against
 * network time gives the watch's offset (to the nearest minute; ±1 min corrects a watch more than 30 s out), kept with
 * how the watch rested since the last check. The rate since it was last set, per resting position, and when it passes
 * ±30 s. See Watch.
 */
public class WatchAct extends Activity {
    V v;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().setStatusBarColor(0xFF000000); getWindow().setNavigationBarColor(0xFF000000);
        getWindow().addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        Metro.loadAccent(Prefs.of(this));
        v = new V(this);
        setContentView(SubAppChrome.deckFrame(this, "WATCH", Metro.ACCENT, v));
    }

    @Override protected void onResume() {
        super.onResume();
        v.syncing = true;
        Bg.thread(new Runnable() { public void run() {
            final boolean ok = Watch.sync();
            v.post(new Runnable() { public void run() { v.syncing = false; v.failed = !ok; v.invalidate(); } });
        } }).start();
    }

    final class V extends View {
        final float dp; final Paint q = new Paint(Paint.ANTI_ALIAS_FLAG);
        volatile boolean syncing, failed;
        boolean pending; long tapAt; double tapOff; int minAdj;
        int pos;
        final ArrayList<Object[]> hits = new ArrayList<Object[]>();   // {RectF, String action}
        RectF tapZone = new RectF();

        final android.graphics.Path path = new android.graphics.Path();

        V(Context c) {
            super(c); dp = c.getResources().getDisplayMetrics().density; setBackgroundColor(0xFF000000); MetroShade.fonts(c);
            q.setFontFeatureSettings("tnum");
            pos = Prefs.of(c).getInt("wtPos", 0);
        }

        void text(Canvas c, String s, float x, float y, float sz, int col, Paint.Align al, boolean mono) { s = Calm.say(s); sz = Math.max(12, sz);
            q.setStyle(Paint.Style.FILL); q.setTypeface(mono ? MetroShade.mono(getContext()) : MetroShade.light); q.setTextSize(sz * dp); q.setColor(col); q.setTextAlign(al);
            c.drawText(s, x, y, q);
        }

        /** a boxed chip; returns its right edge */
        float chip(Canvas c, String s, float x, float y, boolean on, String act) { s = Calm.say(s);
            q.setTypeface(MetroShade.mono(getContext())); q.setTextSize(12 * dp);
            float w = q.measureText(s) + 20 * dp, h = 30 * dp;
            RectF r = new RectF(x, y, x + w, y + h);
            int acc = Metro.ACCENT;
            Metro.under(path, r.left, r.right, r.bottom);
            q.setStyle(Paint.Style.FILL); q.setColor(on ? acc : 0xFF000000); c.drawPath(path, q);
            if (!on) { q.setStyle(Paint.Style.STROKE); q.setStrokeWidth(Math.max(1f, dp)); q.setColor(0xFF242B42); c.drawPath(path, q); }
            text(c, s, x + 10 * dp, y + 20 * dp, 12, on ? Metro.ACCENT : Metro.BRIGHT, Paint.Align.LEFT, true);
            hits.add(new Object[]{r, act});
            return r.right + 8 * dp;
        }

        @Override protected void onDraw(Canvas c) {
            hits.clear();
            float w = getWidth(), h = getHeight(), m = 16 * dp;
            DeckCards.frame(c, 6 * dp, h - 8 * dp, w, m, dp, q);
            int acc = Metro.ACCENT, dim = Metro.DIM;

            // the true time, to the tenth
            long t = Watch.now();
            Calendar k = Calendar.getInstance(); k.setTimeInMillis(t);
            String hm = String.format(Locale.US, "%02d:%02d:%02d", k.get(Calendar.HOUR_OF_DAY), k.get(Calendar.MINUTE), k.get(Calendar.SECOND));
            text(c, hm, m, 112 * dp, 56, Metro.BRIGHT, Paint.Align.LEFT, false);
            q.setTypeface(MetroShade.light); q.setTextSize(56 * dp);
            text(c, "." + (t % 1000) / 100, m + q.measureText(hm), 112 * dp, 28, dim, Paint.Align.LEFT, false);
            String src = syncing ? "ASKING NETWORK TIME…" : Watch.synced() ? String.format(Locale.US, "NETWORK TIME · ±%d MS", Math.max(1, Watch.ntpRtt / 2))
                    : "PHONE CLOCK · NO NETWORK TIME";
            text(c, src, m, 134 * dp, 11, failed ? 0xFFFF6E6E : dim, Paint.Align.LEFT, true);
            float sy = 150 * dp, frac = (t % 60000) / 60000f;                 // the seconds sweep
            q.setStyle(Paint.Style.FILL); q.setColor(0x33FFFFFF); c.drawRect(m, sy, w - m, sy + 2 * dp, q);
            q.setColor(acc); c.drawRect(m, sy, m + (w - 2 * m) * frac, sy + 2 * dp, q);

            float y = 180 * dp;
            if (!pending) {
                tapZone.set(m, y, w - m, y + 150 * dp);
                q.setStyle(Paint.Style.STROKE); q.setStrokeWidth(1.5f * dp); q.setColor(acc); c.drawRect(tapZone, q);
                text(c, "TAP AS THE SECOND HAND", w / 2, tapZone.centerY() - 4 * dp, 14, Metro.BRIGHT, Paint.Align.CENTER, true);
                text(c, "REACHES 12", w / 2, tapZone.centerY() + 18 * dp, 14, Metro.BRIGHT, Paint.Align.CENTER, true);
                y = tapZone.bottom + 28 * dp;
            } else {
                tapZone.setEmpty();
                double off = tapOff + minAdj * 60;
                text(c, "WATCH " + Watch.signed(off, 1) + " s", m, y + 36 * dp, 34, Metro.BRIGHT, Paint.Align.LEFT, false);
                float cx = chip(c, "−1 MIN", m, y + 50 * dp, false, "min-");
                chip(c, "+1 MIN", cx, y + 50 * dp, false, "min+");
                y += 104 * dp;
                text(c, "SINCE THE LAST CHECK IT WAS", m, y, 11, dim, Paint.Align.LEFT, true);
                float px = m, py = y + 10 * dp;
                for (int i = 0; i < Watch.POS.length; i++) {
                    String s = Watch.POS[i].toUpperCase(Locale.ROOT);
                    q.setTypeface(MetroShade.mono(getContext())); q.setTextSize(12 * dp);
                    if (px + q.measureText(s) + 20 * dp > w - m) { px = m; py += 38 * dp; }
                    px = chip(c, s, px, py, i == pos, "pos" + i);
                }
                y = py + 46 * dp;
                float sx = chip(c, "SAVE", m, y, true, "save");
                chip(c, "DISCARD", sx, y, false, "discard");
                y += 64 * dp;
            }

            // the run so far
            ArrayList<Watch.Check> R = Watch.run(getContext());
            double rate = Watch.rate(R);
            if (R.isEmpty()) text(c, "NO CHECKS SINCE IT WAS SET", m, y, 12, dim, Paint.Align.LEFT, true);
            else {
                double days = (R.get(R.size() - 1).t - R.get(0).t) / (double) Watch.DAY;
                text(c, Double.isNaN(rate) ? "RATE: CHECK AGAIN IN 12 H OR MORE" : "RATE " + Watch.signed(rate, 1) + " S/DAY", m, y, 14, Double.isNaN(rate) ? dim : Metro.BRIGHT, Paint.Align.LEFT, true);
                if (!Double.isNaN(rate)) {
                    boolean cosc = rate >= -4.0 && rate <= 6.0;
                    text(c, cosc ? "COSC OK (\u22124/+6)" : "OUT OF COSC", w - m, y, 10, cosc ? HomeData.GREEN : HomeData.ORANGE, Paint.Align.RIGHT, true);
                }
                y += 20 * dp;
                text(c, String.format(Locale.US, "%d CHECKS OVER %.1f DAYS · NOW %s S", R.size(), days, Watch.signed(R.get(R.size() - 1).off, 1)), m, y, 11, dim, Paint.Align.LEFT, true);
                long due = Watch.dueAt(R, rate);
                if (due > 0) {
                    y += 18 * dp;
                    String when = due <= System.currentTimeMillis() ? "NOW" : new java.text.SimpleDateFormat("EEE d MMM", Locale.getDefault()).format(new java.util.Date(due)).toUpperCase(Locale.getDefault());
                    text(c, String.format(Locale.US, "±%.0f S BY %s", Watch.LIMIT, when), m, y, 11, acc, Paint.Align.LEFT, true);
                }
                double[][] bp = Watch.byPos(R);
                for (int i = 0; i < bp.length; i++) {
                    if (bp[i] == null) continue;
                    y += 18 * dp;
                    text(c, String.format(Locale.US, "%-11s %s S/DAY  (%.1f D)", Watch.POS[i].toUpperCase(Locale.ROOT), Watch.signed(bp[i][0], 1), bp[i][1]), m, y, 11, 0xCCE2E8FF, Paint.Align.LEFT, true);
                }
            }
            y += 30 * dp;
            if (!pending && y < h - 40 * dp) {
                float bx = chip(c, "I JUST SET IT", m, y, false, "set");
                if (!R.isEmpty()) chip(c, "DELETE LAST CHECK", bx, y, false, "undo");
            }
            postInvalidateOnAnimation();
        }

        @Override public boolean onTouchEvent(MotionEvent e) {
            if (e.getActionMasked() == MotionEvent.ACTION_DOWN && !pending && tapZone.contains(e.getX(), e.getY())) {
                // the moment of the touch, not of this frame
                tapAt = Watch.now() - (android.os.SystemClock.uptimeMillis() - e.getEventTime());
                long nearest = Math.round(tapAt / 60000.0) * 60000L;
                tapOff = (nearest - tapAt) / 1000.0; minAdj = 0; pending = true;
                MetroFx.haptic(this, 0);
                invalidate();
                return true;
            }
            if (e.getActionMasked() != MotionEvent.ACTION_UP) return true;
            for (Object[] hx : hits) {
                if (!((RectF) hx[0]).contains(e.getX(), e.getY())) continue;
                String a = (String) hx[1];
                Context cx = getContext();
                if (a.equals("min-")) minAdj--;
                else if (a.equals("min+")) minAdj++;
                else if (a.startsWith("pos")) { pos = Integer.parseInt(a.substring(3)); Prefs.of(cx).edit().putInt("wtPos", pos).apply(); }
                else if (a.equals("save")) { Watch.add(cx, tapAt, tapOff + minAdj * 60, pos); pending = false; }
                else if (a.equals("discard")) pending = false;
                else if (a.equals("set")) { Watch.markSet(cx); Metro.toast(cx, "New run: tap once with the watch running"); }
                else if (a.equals("undo")) { ArrayList<Watch.Check> L = Watch.log(cx); if (!L.isEmpty()) { L.remove(L.size() - 1); Watch.save(cx, L); } }
                MetroFx.haptic(this, 0);
                invalidate();
                break;
            }
            return true;
        }
    }
}
