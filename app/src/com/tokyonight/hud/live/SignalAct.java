package com.tokyonight.hud.live;

import android.app.Activity;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.os.Bundle;
import android.view.MotionEvent;
import android.view.View;

import java.util.ArrayList;
import java.util.Locale;

/** The signal map (search "signal map"; Signal): 3 km around you, kriged from what the phone logged; SIGNAL or
 *  UNCERTAINTY, the samples as dots (dead spots, under -110 dBm, ringed), the variogram's fit, and where near you the
 *  signal is best for a call. */
public class SignalAct extends Activity {
    V v;
    Signal.Map map;
    ArrayList<Signal.S> all;
    String status = "Locating…";
    boolean unc;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().setStatusBarColor(0xFF000000); getWindow().setNavigationBarColor(0xFF000000);
        Metro.loadAccent(Prefs.of(this));
        v = new V(this);
        setContentView(SubAppChrome.deckFrame(this, "SIGNAL MAP", Metro.ACCENT, v));
        Places.now(this, new Places.Got() { public void on(final android.location.Location l) {
            if (l == null) { status = "No location"; v.invalidate(); return; }
            status = "Kriging…"; v.invalidate();
            Bg.thread(new Runnable() { public void run() {
                final ArrayList<Signal.S> A = Signal.load(SignalAct.this);
                final Signal.Map M = Signal.map(A, l.getLatitude(), l.getLongitude(), 3000, 64);
                runOnUiThread(new Runnable() { public void run() { all = A; map = M; status = null; v.invalidate(); } });
            } }).start();
        } });
    }

    static int colour(double dbm) {                                    // -120 red .. -95 amber .. -75 green
        double t = Math.max(0, Math.min(1, (dbm + 120) / 45.0));
        int r, g, b;
        if (t < 0.55) { double u = t / 0.55; r = 0xF7; g = (int) (0x76 + u * (0xC0 - 0x76)); b = (int) (0x8E - u * 0x40); }
        else { double u = (t - 0.55) / 0.45; r = (int) (0xF7 - u * (0xF7 - 0x9E)); g = (int) (0xC0 + u * (0xCE - 0xC0)); b = (int) (0x4E + u * (0x6A - 0x4E)); }
        return (r << 16) | (g << 8) | b;
    }

    final class V extends View {
        final float dp; final Paint q = new Paint(Paint.ANTI_ALIAS_FLAG);
        V(Context c) { super(c); dp = c.getResources().getDisplayMetrics().density; setBackgroundColor(0xFF000000); MetroShade.fonts(c); }

        void text(Canvas c, String s, float x, float y, float sz, int col, Paint.Align al, boolean mono) { s = Calm.say(s); sz = Math.max(12, sz);
            q.setStyle(Paint.Style.FILL); q.setTypeface(mono ? MetroShade.mono(getContext()) : MetroShade.light); q.setTextSize(sz * dp); q.setColor(col); q.setTextAlign(al);
            c.drawText(s, x, y, q);
        }

        @Override protected void onDraw(Canvas c) {
            float w = getWidth(), h = getHeight(), m = 16 * dp;
            DeckCards.frame(c, 6 * dp, h - 8 * dp, w, m, dp, q);
            if (map == null) { DeckCards.state(c, q, dp, w, 60 * dp, "READING", status); return; }
            if (map.z == null) {
                text(c, map.pts.length + " samples here so far", m, 90 * dp, 18, Metro.BRIGHT, Paint.Align.LEFT, false);
                text(c, "The phone logs the signal as you move (good fixes only).", m, 116 * dp, 13, Metro.DIM, Paint.Align.LEFT, false);
                text(c, "The map needs 5 or more within 1.5 km.", m, 136 * dp, 13, Metro.DIM, Paint.Align.LEFT, false);
                return;
            }
            float top = 90 * dp, size = Math.min(w - 2 * m, h - top - 170 * dp), left = (w - size) / 2, cs = size / map.n;
            float vmax = 0; for (float x : map.var) vmax = Math.max(vmax, x);
            q.setStyle(Paint.Style.FILL);
            for (int j = 0; j < map.n; j++) for (int i = 0; i < map.n; i++) {
                float z = map.z[j * map.n + i], vr = map.var[j * map.n + i];
                double sure = 1 - Math.sqrt(vr / Math.max(1e-6, vmax));
                int col = unc ? (((int) (255 * Math.sqrt(vr / Math.max(1e-6, vmax)))) << 24) | 0xBB9AF7 : ((int) (40 + 190 * Math.max(0, sure)) << 24) | colour(z);
                q.setColor(col);
                c.drawRect(left + i * cs, top + j * cs, left + (i + 1) * cs + 0.5f, top + (j + 1) * cs + 0.5f, q);
            }
            float sc = (float) (size / map.span);
            int dead = 0;
            for (double[] p : map.pts) {
                float x = left + size / 2 + (float) p[0] * sc, y = top + size / 2 - (float) p[1] * sc;
                q.setStyle(Paint.Style.FILL); q.setColor(0xCC000000); c.drawCircle(x, y, 2.2f * dp, q);
                q.setColor(0xFF000000 | colour(p[2])); c.drawCircle(x, y, 1.5f * dp, q);
                if (p[2] < -110) { dead++; q.setStyle(Paint.Style.STROKE); q.setStrokeWidth(dp); q.setColor(0xFFFF7A93); c.drawCircle(x, y, 6 * dp, q); }
            }
            q.setStyle(Paint.Style.FILL); q.setColor(0xFFFFFFFF); c.drawCircle(left + size / 2, top + size / 2, 4 * dp, q);
            double[] best = Signal.best(map, 300);
            if (best != null) {
                float bx = left + size / 2 + (float) best[0] * sc, by = top + size / 2 - (float) best[1] * sc;
                q.setStyle(Paint.Style.STROKE); q.setStrokeWidth(2 * dp); q.setColor(0xFF9ECE6A);
                c.drawCircle(bx, by, 7 * dp, q); c.drawLine(left + size / 2, top + size / 2, bx, by, q);
            }
            // the toggle
            q.setTypeface(MetroShade.mono(getContext())); q.setTextSize(11 * dp);
            text(c, unc ? "[ UNCERTAINTY ]  SIGNAL" : "[ SIGNAL ]  UNCERTAINTY", m, 70 * dp, 11, 0xCCFFFFFF, Paint.Align.LEFT, true);
            float y = top + size + 26 * dp;
            Object[] now = Signal.now(getContext());
            text(c, now == null ? "—" : now[0] + " dBm", m, y, 22, Metro.BRIGHT, Paint.Align.LEFT, false);
            text(c, now == null ? "" : "NOW · " + now[1], m + 120 * dp, y, 10, Metro.DIM, Paint.Align.LEFT, true);
            y += 24 * dp;
            if (best != null) {
                double d = Math.hypot(best[0], best[1]);
                text(c, d < 30 ? String.format(Locale.ROOT, "BEST FOR A CALL: RIGHT HERE · %.0f dBm", best[2])
                        : String.format(Locale.ROOT, "BEST FOR A CALL: %d M %s · %.0f dBm", Math.round(d / 10) * 10, Signal.compass(best[0], best[1]), best[2]), m, y, 10, 0xFF9ECE6A, Paint.Align.LEFT, true);
                y += 18 * dp;
            }
            text(c, map.pts.length + " SAMPLES · " + dead + " DEAD SPOTS (< -110 dBm) · " + all.size() + " LOGGED IN ALL", m, y, 10, Metro.DIM, Paint.Align.LEFT, true);
            y += 16 * dp;
            text(c, String.format(Locale.ROOT, "VARIOGRAM: NUGGET %.1f · SILL %.1f · RANGE %.0f M (EXPONENTIAL)", map.v[0], map.v[1], map.v[2]), m, y, 10, Metro.SUB, Paint.Align.LEFT, true);
        }

        @Override public boolean onTouchEvent(MotionEvent e) {
            if (e.getActionMasked() == MotionEvent.ACTION_UP && e.getY() < 85 * dp) { unc = !unc; invalidate(); }
            return true;
        }
    }
}
