package com.tokyonight.hud.live;

import android.app.Activity;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.os.Bundle;

import java.util.ArrayList;
import java.util.Locale;

/** The errand solver (search "errands"; Errands): pick the kinds of errand, PLAN finds the quickest open order and
 *  branches (exact up to 10 kinds), drawn as a route with times; BUZZ ME walks it. */
public class ErrandAct extends Activity {
    V v;
    String status;
    ArrayList<Errands.Stop> route;
    double finish, oLat, oLon;
    long startMs;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        v = new V(this);
        PageView.host(this, v);
        if (Prefs.of(this).getString("erKinds", "").isEmpty() && !Shopping.list(this).isEmpty()) Prefs.of(this).edit().putString("erKinds", "0").apply();   // something to buy: the supermarket
    }

    java.util.TreeSet<Integer> kinds() {
        java.util.TreeSet<Integer> s = new java.util.TreeSet<Integer>();
        for (String k : Prefs.of(this).getString("erKinds", "").split(",")) if (!k.isEmpty()) try { s.add(Integer.parseInt(k)); } catch (NumberFormatException ignored) { }
        return s;
    }

    void toggle(int k) {
        java.util.TreeSet<Integer> s = kinds();
        if (!s.remove(k)) s.add(k);
        StringBuilder b = new StringBuilder();
        for (int x : s) { if (b.length() > 0) b.append(','); b.append(x); }
        Prefs.of(this).edit().putString("erKinds", b.toString()).apply();
        route = null;
    }

    void plan() {
        final java.util.TreeSet<Integer> K = kinds();
        if (K.isEmpty()) { Metro.toast(this, "Pick an errand or more"); return; }
        status = "Finding the places…"; route = null; v.invalidate();
        Places.now(this, new Places.Got() { public void on(final android.location.Location l) {
            if (l == null) { status = "No location"; v.invalidate(); return; }
            new Thread(new Runnable() { public void run() {
                String s = null; Object[] r = null;
                try {
                    int[] ks = new int[K.size()]; int i = 0; for (int k : K) ks[i++] = k;
                    ArrayList<Errands.Stop> S = Errands.fetch(l.getLatitude(), l.getLongitude(), ks);
                    java.util.HashSet<Integer> found = new java.util.HashSet<Integer>(); for (Errands.Stop st : S) found.add(st.kind);
                    for (int k : ks) if (!found.contains(k)) s = "No " + Errands.KINDS[k][0].toLowerCase(Locale.UK) + " within 2 km";
                    long t0 = System.currentTimeMillis();
                    if (s == null) {
                        r = Errands.plan(l.getLatitude(), l.getLongitude(), S, ks, Prefs.of(ErrandAct.this).getBoolean("erBack", true), t0);
                        if (r == null) s = "No order gets them all done while they're open";
                    }
                    startMs = t0;
                } catch (Throwable e) { s = "Couldn't reach OpenStreetMap"; }
                final String said = s; final Object[] rr = r;
                runOnUiThread(new Runnable() { @SuppressWarnings("unchecked") public void run() {
                    status = said; oLat = l.getLatitude(); oLon = l.getLongitude();
                    if (rr != null) { route = (ArrayList<Errands.Stop>) rr[0]; finish = (Double) rr[1]; }
                    v.invalidate();
                } });
            } }).start();
        } });
    }

    final class V extends PageView {
        V(Context c) { super(c); settingsGroup = "Days & notes"; }

        @Override float draw(Canvas c, float w) {
            final android.content.SharedPreferences p = Prefs.of(getContext());
            float m = 16 * dp, y = header(c, "ERRANDS");
            java.util.TreeSet<Integer> K = kinds();
            y += 24 * dp;
            float bx = m;
            for (int i = 0; i < Errands.KINDS.length; i++) {
                final int k = i;
                String lab = Errands.KINDS[i][0].toUpperCase(Locale.UK);
                q.setTypeface(MetroShade.mono(getContext())); q.setTextSize(12 * dp);
                if (bx + q.measureText(lab) + 24 * dp > w - m) { bx = m; y += 42 * dp; }
                Runnable r = new Runnable() { public void run() { toggle(k); } };
                bx = (K.contains(i) ? solid(c, lab, bx, y, r) : button(c, lab, bx, y, 0x77FFFFFF, r)) + 6 * dp;
            }
            y += 52 * dp;
            final boolean back = p.getBoolean("erBack", true);
            float b2 = solid(c, "PLAN", m, y, new Runnable() { public void run() { plan(); } });
            button(c, back ? "THERE AND BACK" : "END AT THE LAST", b2 + 8 * dp, y, Metro.ACCENT, new Runnable() { public void run() { p.edit().putBoolean("erBack", !back).apply(); route = null; } });
            y += 40 * dp;
            if (status != null) { y += 24 * dp; y = wrap(c, status, m, y, w - 2 * m, 15, 0x99FFFFFF, false) - 15 * 1.3f * dp; }
            if (route == null) return y + 20 * dp;
            // the route, drawn
            y += 24 * dp;
            double minLa = oLat, maxLa = oLat, minLo = oLon, maxLo = oLon;
            for (Errands.Stop s : route) { minLa = Math.min(minLa, s.lat); maxLa = Math.max(maxLa, s.lat); minLo = Math.min(minLo, s.lon); maxLo = Math.max(maxLo, s.lon); }
            double kx = Math.cos(Math.toRadians(oLat));
            double sw = Math.max((maxLo - minLo) * kx, maxLa - minLa) * 1.15 + 1e-4;
            float side = w - 2 * m, cx0 = m + side / 2, cy0 = y + side / 2;
            double mla = (minLa + maxLa) / 2, mlo = (minLo + maxLo) / 2;
            float px = cx0 + (float) ((oLon - mlo) * kx / sw * side), py = cy0 - (float) ((oLat - mla) / sw * side);
            q.setStyle(Paint.Style.STROKE); q.setStrokeWidth(2 * dp); q.setColor(0x887AA2F7);
            float lx = px, ly = py;
            for (Errands.Stop s : route) {
                float x = cx0 + (float) ((s.lon - mlo) * kx / sw * side), yy = cy0 - (float) ((s.lat - mla) / sw * side);
                c.drawLine(lx, ly, x, yy, q); lx = x; ly = yy;
            }
            if (back) { q.setColor(0x447AA2F7); c.drawLine(lx, ly, px, py, q); }
            q.setStyle(Paint.Style.FILL); q.setColor(0xFFFFFFFF); c.drawCircle(px, py, 4 * dp, q);
            int i = 1;
            for (Errands.Stop s : route) {
                float x = cx0 + (float) ((s.lon - mlo) * kx / sw * side), yy = cy0 - (float) ((s.lat - mla) / sw * side);
                q.setStyle(Paint.Style.FILL); q.setColor(Metro.ACCENT); c.drawCircle(x, yy, 9 * dp, q);
                text(c, String.valueOf(i++), x, yy + 4 * dp, 11, 0xFF000000, Paint.Align.CENTER, true);
            }
            y += side + 30 * dp;
            text(c, Math.round(finish) + " MIN", m, y, 28, 0xFFFFFFFF, Paint.Align.LEFT, false);
            text(c, "BACK BY " + Days.hm(startMs + Math.round(finish * 60000)), m + 110 * dp, y, 10, 0x99FFFFFF, Paint.Align.LEFT, true);
            double t = 0, la = oLat, lo = oLon;
            i = 1;
            for (Errands.Stop s : route) {
                t += Errands.minutes(la, lo, s.lat, s.lon);
                y += 30 * dp;
                text(c, i++ + "  " + s.name, m, y, 16, 0xFFFFFFFF, Paint.Align.LEFT, false);
                java.util.Calendar k = java.util.Calendar.getInstance(); k.setTimeInMillis(startMs + Math.round(t * 60000));
                String until = Moods.until(s.oh, k);
                text(c, Days.hm(startMs + Math.round(t * 60000)) + " · " + Errands.KINDS[s.kind][0].toUpperCase(Locale.UK) + (until.isEmpty() ? (s.oh.isEmpty() ? " · HOURS UNKNOWN" : "") : " · " + until.toUpperCase(Locale.ROOT)),
                        m + 22 * dp, y + 15 * dp, 9, 0x99FFFFFF, Paint.Align.LEFT, true);
                y += 8 * dp;
                t += Errands.DWELL; la = s.lat; lo = s.lon;
            }
            y += 30 * dp;
            final ArrayList<Errands.Stop> R = route;
            solid(c, "BUZZ ME THROUGH IT", m, y, new Runnable() { public void run() { Errands.walk(getContext(), R); Metro.toast(getContext(), "Buzz guidance to " + R.get(0).name); } });
            y += 50 * dp;
            y = wrap(c, route.size() <= 10 ? "Exact: every order and branch weighed (dynamic programming)." : "Simulated annealing: more than 10 kinds.", m, y, w - 2 * m, 11, 0x66FFFFFF, false);
            return y;
        }
    }
}
