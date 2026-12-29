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

/** Isochrones (search "isochrones"; Iso): the 15, 30 and 45 minute lines from where you are, filled by band, the
 *  streets you've mapped faintly behind, your places with their times; touch anywhere for the time there and how. */
public class IsoAct extends Activity {
    V v;
    Iso.Field f;
    ArrayList<Iso.Stop> stops;
    ArrayList<float[]>[] lines;
    String status = "Locating…";
    int[] touched;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().setStatusBarColor(0xFF000000); getWindow().setNavigationBarColor(0xFF000000);
        Metro.loadAccent(Prefs.of(this));
        v = new V(this);
        setContentView(SubAppChrome.deckFrame(this, "ISOCHRONES", Metro.ACCENT, v));
        Places.now(this, new Places.Got() { public void on(final android.location.Location l) {
            if (l == null) { status = "No location"; v.invalidate(); return; }
            status = "Asking Transitous…"; v.invalidate();
            Bg.thread(new Runnable() { @SuppressWarnings("unchecked") public void run() {
                try {
                    double la = Math.round(l.getLatitude() * 1000) / 1000.0, lo = Math.round(l.getLongitude() * 1000) / 1000.0;
                    ArrayList<Iso.Stop> S = Iso.fetch(la, lo, 45);
                    Iso.Field F = Iso.field(l.getLatitude(), l.getLongitude(), S, 45, 140);
                    ArrayList<float[]>[] Ls = new ArrayList[Iso.LEVELS.length];
                    for (int i = 0; i < Ls.length; i++) Ls[i] = Iso.contour(F, Iso.LEVELS[i]);
                    final Iso.Field FF = F; final ArrayList<Iso.Stop> SS = S; final ArrayList<float[]>[] LL = Ls;
                    runOnUiThread(new Runnable() { public void run() { f = FF; stops = SS; lines = LL; status = null; v.invalidate(); } });
                } catch (final Throwable e) { runOnUiThread(new Runnable() { public void run() { status = "Couldn't reach Transitous"; v.invalidate(); } }); }
            } }).start();
        } });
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
            if (f == null) { DeckCards.state(c, q, dp, w, 60 * dp, "READING", status); return; }
            float top = 70 * dp, size = Math.min(w, h - top - 150 * dp), left = (w - size) / 2, cs = size / f.n;
            int[] band = {0x553D59A1 | 0, 0x447AA2F7, 0x33BB9AF7};
            int[] col = {0xFF7DCFFF, 0xFF7AA2F7, 0xFFBB9AF7};
            q.setStyle(Paint.Style.FILL);
            for (int j = 0; j < f.n; j++) for (int i = 0; i < f.n; i++) {
                float t = f.at(i, j);
                int b = t < 15 ? 0 : t < 30 ? 1 : t < 45 ? 2 : -1;
                if (b < 0) continue;
                q.setColor(band[b]);
                c.drawRect(left + i * cs, top + j * cs, left + (i + 1) * cs + 0.5f, top + (j + 1) * cs + 0.5f, q);
            }
            HashSet<Long> st = Explore.streets(getContext(), f.oLat, f.oLon);      // mapped streets, faint: the city's texture
            if (st != null) {
                q.setColor(0x22FFFFFF);
                for (long k : st) {
                    double la = (Explore.cy(k) + 0.5) * Explore.DY, lo = (Explore.cx(k) + 0.5) * Explore.DX;
                    float x = (float) (left + (lo - f.lon0) / (f.lon1 - f.lon0) * size), y = (float) (top + (f.lat0 - la) / (f.lat0 - f.lat1) * size);
                    if (x >= left && x <= left + size && y >= top && y <= top + size) c.drawCircle(x, y, 1.2f * dp, q);
                }
            } else postInvalidateDelayed(1500);
            q.setStyle(Paint.Style.STROKE); q.setStrokeWidth(1.8f * dp);
            for (int l = 0; l < lines.length; l++) {
                q.setColor(col[l]);
                for (float[] s : lines[l]) c.drawLine(left + s[0] * cs, top + s[1] * cs, left + s[2] * cs, top + s[3] * cs, q);
            }
            q.setStyle(Paint.Style.FILL);
            int[] o = Iso.cell(f, f.oLat, f.oLon);
            if (o != null) { q.setColor(0xFFFFFFFF); c.drawCircle(left + (o[0] + 0.5f) * cs, top + (o[1] + 0.5f) * cs, 4 * dp, q); }
            ArrayList<Object[]> pl = new ArrayList<Object[]>();
            for (String wch : new String[]{"home", "work"}) { double[] p = Places.place(getContext(), wch); if (p != null) pl.add(new Object[]{wch.toUpperCase(Locale.ROOT), p[0], p[1]}); }
            for (Spots.Spot s0 : Spots.all(getContext())) if (!Double.isNaN(s0.lat)) pl.add(new Object[]{s0.name.toUpperCase(Locale.getDefault()), s0.lat, s0.lon});
            for (Object[] p : pl) {
                int[] k = Iso.cell(f, (Double) p[1], (Double) p[2]);
                if (k == null) continue;
                float x = left + (k[0] + 0.5f) * cs, y = top + (k[1] + 0.5f) * cs;
                q.setColor(0xFFE0AF68); c.drawCircle(x, y, 3 * dp, q);
                text(c, p[0] + " " + Math.round(f.at(k[0], k[1])) + "′", x + 5 * dp, y - 4 * dp, 10, 0xFFE0AF68, Paint.Align.LEFT, true);
            }
            float y = top + size + 26 * dp;
            for (int l = 0; l < 3; l++) text(c, "— " + Iso.LEVELS[l] + " MIN", m + l * 90 * dp, y, 10, col[l], Paint.Align.LEFT, true);
            text(c, stops.size() + " STOPS", w - m, y, 10, Metro.SUB, Paint.Align.RIGHT, true);
            y += 30 * dp;
            if (touched != null) {
                int i = touched[0], j = touched[1];
                float t = f.at(i, j);
                int via = f.via[j * f.n + i];
                q.setColor(0xFFFFFFFF); c.drawCircle(left + (i + 0.5f) * cs, top + (j + 0.5f) * cs, 5 * dp, q);
                text(c, t > 90 ? "BEYOND 45 MIN" : Math.round(t) + " MIN", m, y, 22, Metro.BRIGHT, Paint.Align.LEFT, false);
                if (via >= 0) {
                    Iso.Stop s = stops.get(via);
                    int walk = Math.round(t - s.min);
                    text(c, "TO " + s.name.toUpperCase(Locale.getDefault()) + " IN " + s.min + " MIN" + (s.k > 0 ? ", " + s.k + (s.k == 1 ? " CHANGE" : " CHANGES") : "") + " · THEN " + walk + " MIN ON FOOT",
                            m, y + 20 * dp, 9, Metro.DIM, Paint.Align.LEFT, true);
                } else text(c, "ON FOOT ALL THE WAY", m, y + 20 * dp, 10, Metro.DIM, Paint.Align.LEFT, true);
            } else text(c, "TOUCH THE MAP FOR THE TIME THERE", m, y, 10, Metro.SUB, Paint.Align.LEFT, true);
            text(c, "TIMETABLES: TRANSITOUS (MOTIS) · WALK 80 M/MIN", m, h - 20 * dp, 10, 0x55FFFFFF, Paint.Align.LEFT, true);
        }

        @Override public boolean onTouchEvent(MotionEvent e) {
            if (f == null) return true;
            float w = getWidth(), h = getHeight(), top = 70 * dp, size = Math.min(w, h - top - 150 * dp), left = (w - size) / 2;
            int i = (int) ((e.getX() - left) / size * f.n), j = (int) ((e.getY() - top) / size * f.n);
            if (i >= 0 && j >= 0 && i < f.n && j < f.n) { touched = new int[]{i, j}; invalidate(); }
            return true;
        }
    }
}
