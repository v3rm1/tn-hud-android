package com.tokyonight.hud.live;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.net.Uri;
import android.os.Bundle;
import android.widget.ScrollView;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.Locale;

/**
 * Area scan (search "scan", "nearby", "what's here"): Wikipedia's articles with coordinates around you, drawn like the
 * dossier's scanner readout: distance and direction, title, its one-line description and the first sentences. A tap
 * opens the article. 1, 5 or 10 km. Wikipedia in the phone's language first (more local places), English when that
 * has none. Only your position rounded to about 100 m is sent, and only when you open it.
 */
public class ScanAct extends Activity {
    static final class Hit { long id; String title, desc, text, lang; double dist, bearing; }

    V v;
    volatile ArrayList<Hit> found;
    volatile String state = "SCANNING…";
    double lat = Double.NaN, lon;
    int radius = 1000;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().setStatusBarColor(0xFF000000); getWindow().setNavigationBarColor(0xFF000000);
        Metro.loadAccent(Prefs.of(this));
        Metro.calm(this);
        v = new V(this);
        ScrollView sv = new ScrollView(this);
        sv.setBackgroundColor(0xFF000000);
        sv.addView(v);
        setContentView(sv);
        double[] at = here(this);
        if (at == null) { state = "NO POSITION YET · location is off or not found"; return; }
        lat = at[0]; lon = at[1];
        scan();
    }

    /** the newest last-known fix (GPS, network, fused), else where the HUD last saw you */
    @SuppressWarnings("MissingPermission")
    static double[] here(Context c) {
        android.location.Location best = null;
        if (c.checkSelfPermission("android.permission.ACCESS_FINE_LOCATION") == 0 || c.checkSelfPermission("android.permission.ACCESS_COARSE_LOCATION") == 0) {
            try {
                android.location.LocationManager lm = (android.location.LocationManager) c.getSystemService(Context.LOCATION_SERVICE);
                for (String p : lm.getProviders(true)) {
                    android.location.Location l = lm.getLastKnownLocation(p);
                    if (l != null && (best == null || l.getTime() > best.getTime())) best = l;
                }
            } catch (Throwable ignored) { }
        }
        if (best != null && System.currentTimeMillis() - best.getTime() < 6 * 3600000L) return new double[]{best.getLatitude(), best.getLongitude()};
        float la = Prefs.of(c).getFloat("obsLat", Float.NaN), lo = Prefs.of(c).getFloat("obsLon", Float.NaN);
        if (!Float.isNaN(la)) return new double[]{la, lo};
        return best != null ? new double[]{best.getLatitude(), best.getLongitude()} : null;
    }

    void scan() {
        found = null; state = "SCANNING " + (radius / 1000) + " KM…";
        v.t0 = -1; v.invalidate();
        final int r = radius;
        new Thread(new Runnable() { public void run() {
            String lang = Locale.getDefault().getLanguage();
            if (lang.equals("nb") || lang.equals("nn")) lang = "no";            // Norwegian Wikipedia is no.wikipedia.org
            ArrayList<Hit> L = null;
            if (lang.matches("[a-z]{2,3}") && !lang.equals("en")) L = nearby(lang, lat, lon, r);
            if (L == null || L.isEmpty()) { ArrayList<Hit> en = nearby("en", lat, lon, r); if (en != null) L = en; }
            final ArrayList<Hit> out = L;
            v.post(new Runnable() { public void run() {
                if (out == null) state = "NO SIGNAL · Wikipedia can't be reached";
                else if (out.isEmpty()) state = "NOTHING ON RECORD WITHIN " + (r / 1000) + " KM";
                found = out;
                v.t0 = -1; v.requestLayout(); v.invalidate();
            } });
        } }).start();
    }

    /** articles within r metres, nearest first; null when the network failed */
    static ArrayList<Hit> nearby(String lang, double lat, double lon, int r) {
        try {
            String at = String.format(Locale.US, "%.3f%%7C%.3f", lat, lon);   // ~100 m: enough for "what is around"
            String url = "https://" + lang + ".wikipedia.org/w/api.php?action=query&generator=geosearch&ggscoord=" + at + "&ggsradius=" + r
                    + "&ggslimit=20&prop=coordinates%7Cdescription%7Cextracts&exintro=1&explaintext=1&exsentences=2&exlimit=20&format=json&formatversion=2";
            org.json.JSONObject js = new org.json.JSONObject(Sky.get(url));
            ArrayList<Hit> L = new ArrayList<Hit>();
            org.json.JSONObject q = js.optJSONObject("query");
            org.json.JSONArray pages = q == null ? null : q.optJSONArray("pages");
            for (int i = 0; pages != null && i < pages.length(); i++) {
                org.json.JSONObject p = pages.getJSONObject(i);
                org.json.JSONArray co = p.optJSONArray("coordinates");
                if (co == null || co.length() == 0) continue;
                Hit h = new Hit();
                h.id = p.optLong("pageid"); h.title = p.optString("title"); h.lang = lang;
                h.desc = p.optString("description", "");
                h.text = p.optString("extract", "").replaceAll("\\s*\\([^()]*\\)", "").replaceAll("\\s+", " ").trim();   // drop pronunciations and asides
                double la = co.getJSONObject(0).optDouble("lat"), lo = co.getJSONObject(0).optDouble("lon");
                float[] res = new float[2];
                android.location.Location.distanceBetween(lat, lon, la, lo, res);
                h.dist = res[0]; h.bearing = (res[1] + 360) % 360;
                L.add(h);
            }
            Collections.sort(L, new Comparator<Hit>() { public int compare(Hit a, Hit b) { return Double.compare(a.dist, b.dist); } });
            return L;
        } catch (Throwable t) { return null; }
    }

    static String compass(double b) {
        String[] d = {"N", "NE", "E", "SE", "S", "SW", "W", "NW"};
        return d[(int) Math.round(b / 45) % 8];
    }

    static String dist(double m) { return m < 1000 ? Math.round(m / 10) * 10 + " M" : String.format(Locale.US, "%.1f KM", m / 1000); }

    void open(Hit h) {
        try { startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse("https://" + h.lang + ".wikipedia.org/?curid=" + h.id))); }
        catch (Throwable t) { Metro.toast(this, "No browser"); }
    }

    final class V extends HudView {
        long t0 = -1;

        V(Context c) { super(c); }

        @Override protected void onDraw(Canvas c) {
            float W = getWidth(), m = 16 * dp, y = 40 * dp;
            int acc = Metro.ACCENT;
            hits.clear();
            text(c, "TN-HUD // AREA SCAN", m, y, 11, acc, Paint.Align.LEFT, 0);
            y += 26 * dp;
            if (!Double.isNaN(lat)) {
                text(c, String.format(Locale.US, "%.3f° %s  %.3f° %s", Math.abs(lat), lat >= 0 ? "N" : "S", Math.abs(lon), lon >= 0 ? "E" : "W"), m, y, 10, Metro.DIM, Paint.Align.LEFT, 0);
                y += 22 * dp;
                // ---- the radius: 1, 5 or 10 km
                float cw = (W - 2 * m - 16 * dp) / 3, ch = 36 * dp;
                int[] rs = {1000, 5000, 10000};
                for (int i = 0; i < 3; i++) {
                    RectF r = new RectF(m + i * (cw + 8 * dp), y, m + i * (cw + 8 * dp) + cw, y + ch);
                    plateFilled(c, r, radius == rs[i], (rs[i] / 1000) + " km");
                    final int ri = rs[i];
                    hits.add(new Object[]{r, new Runnable() { public void run() { if (radius != ri) { radius = ri; scan(); } } }});
                }
                y += ch + 28 * dp;
            }
            ArrayList<Hit> L = found;
            if (L == null || L.isEmpty()) {
                text(c, state, m, y, 12, Metro.SUB, Paint.Align.LEFT, 0);
                fitHeight(y + 40 * dp);
                return;
            }
            if (t0 < 0) t0 = android.os.SystemClock.uptimeMillis();
            float reveal = Metro.calm ? 1f : Math.min(1f, (android.os.SystemClock.uptimeMillis() - t0) / 900f);
            text(c, L.size() + " ON RECORD · WIKIPEDIA (" + L.get(0).lang.toUpperCase(Locale.ROOT) + ")", m, y, 10, Metro.DIM, Paint.Align.LEFT, 0);
            y += 26 * dp;
            float top = y;
            for (final Hit h : L) {
                float y0 = y - 16 * dp;
                // the direction: a small arrow turned to its bearing (north up), then distance and compass point
                float ax = m + 6 * dp, ay = y - 4 * dp;
                c.save(); c.rotate((float) h.bearing, ax, ay);
                path.reset(); path.moveTo(ax, ay - 6 * dp); path.lineTo(ax + 4.5f * dp, ay + 5 * dp); path.lineTo(ax, ay + 2.5f * dp); path.lineTo(ax - 4.5f * dp, ay + 5 * dp); path.close();
                q.setStyle(Paint.Style.FILL); q.setColor(acc); c.drawPath(path, q);
                c.restore();
                text(c, dist(h.dist) + " · " + compass(h.bearing) + (h.desc.isEmpty() ? "" : " · " + h.desc.toUpperCase(Locale.getDefault())), m + 18 * dp, y, 10, acc, Paint.Align.LEFT, 0);
                y += 22 * dp;
                q.setTypeface(MetroShade.semi); q.setTextSize(18 * dp);
                for (String s : wrap(h.title, W - 2 * m, 2)) { text(c, s, m, y, 18, Metro.TEXT, Paint.Align.LEFT, 2); y += 23 * dp; }
                if (!h.text.isEmpty()) {
                    q.setTypeface(MetroShade.regular); q.setTextSize(14 * dp);
                    q.setStyle(Paint.Style.FILL); q.setColor(Metro.SUB); q.setTextAlign(Paint.Align.LEFT);
                    for (String s : wrap(h.text, W - 2 * m, 4)) { c.drawText(s, m, y, q); y += 19 * dp; }
                }
                hits.add(new Object[]{new RectF(0, y0, W, y), new Runnable() { public void run() { open(h); } }});
                y += 18 * dp;
            }
            float bottom = y;
            if (reveal < 1f) {                                        // the scan line sweeps down over what was found
                float line = top + (bottom - top) * reveal;
                q.setStyle(Paint.Style.FILL); q.setColor(0xFF000000); c.drawRect(0, line, W, bottom + 2 * dp, q);
                q.setColor(acc); c.drawRect(m, line, W - m, line + 2 * dp, q);
                q.setColor((acc & 0xFFFFFF) | 0x22000000); c.drawRect(m, line - 24 * dp, W - m, line, q);
                postInvalidateOnAnimation();
            }
            q.setTypeface(MetroShade.regular); q.setTextSize(11 * dp);
            y += 6 * dp;
            for (String s : wrap("Text from Wikipedia, CC BY-SA 4.0. Your position rounded to about 100 m was sent to Wikipedia for this scan.", W - 2 * m, 3)) {
                q.setColor(Metro.DIM); q.setTextAlign(Paint.Align.LEFT); c.drawText(s, m, y, q); y += 15 * dp;
            }
            fitHeight(y + 32 * dp);
        }
    }
}
