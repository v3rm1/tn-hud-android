package com.tokyonight.hud.live;

import android.app.Activity;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.os.Bundle;
import android.view.MotionEvent;
import android.view.View;

import java.util.ArrayList;
import java.util.Locale;

/**
 * Light meter (Fuji): the phone's light sensor, by the screen, read as an incident meter (hold the phone at the
 * subject, screen towards the camera). Pick the aperture and ISO; the shutter time follows, and with an ND filter the
 * long exposure. HOLD freezes the reading.
 */
public class MeterAct extends Activity implements SensorEventListener {
    static final double[] APERTURES = {1.4, 2, 2.8, 4, 5.6, 8, 11, 16, 22};
    static final int[] ISOS = {125, 200, 400, 800, 1600, 3200, 6400, 12800};
    static final int[] NDS = {0, 3, 6, 10};

    V v;
    SensorManager sm;
    Sensor light;
    double lux = Double.NaN, shown = Double.NaN;
    boolean hold;
    int ap = 4, iso = 0, nd = 0;                                       // f/5.6, ISO 125, no filter

    @Override public void onBackPressed() { if (!Deck.back(this)) super.onBackPressed(); }

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().setStatusBarColor(0xFF000000); getWindow().setNavigationBarColor(0xFF000000);
        getWindow().addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        Metro.loadAccent(Prefs.of(this));
        android.content.SharedPreferences p = Prefs.of(this);
        ap = Math.max(0, Math.min(APERTURES.length - 1, p.getInt("mtAp", 4)));
        iso = Math.max(0, Math.min(ISOS.length - 1, p.getInt("mtIso", 0)));
        sm = (SensorManager) getSystemService(SENSOR_SERVICE);
        light = sm == null ? null : sm.getDefaultSensor(Sensor.TYPE_LIGHT);
        v = new V(this);
        setContentView(SubAppChrome.withCameraTabs(this, v, 2));
    }

    @Override protected void onResume() { super.onResume(); if (light != null) sm.registerListener(this, light, SensorManager.SENSOR_DELAY_UI); }
    @Override protected void onPause() {
        super.onPause();
        if (light != null) sm.unregisterListener(this);
        Prefs.of(this).edit().putInt("mtAp", ap).putInt("mtIso", iso).apply();
    }

    @Override public void onSensorChanged(SensorEvent e) {
        lux = e.values[0];
        if (!hold) shown = Double.isNaN(shown) ? lux : shown * 0.6 + lux * 0.4;   // a little smoothing
        v.invalidate();
    }

    @Override public void onAccuracyChanged(Sensor s, int a) { }

    final class V extends View {
        final float dp; final Paint q = new Paint(Paint.ANTI_ALIAS_FLAG); final android.graphics.Path path = new android.graphics.Path();
        final ArrayList<Object[]> hits = new ArrayList<Object[]>();

        V(Context c) { super(c); dp = c.getResources().getDisplayMetrics().density; setBackgroundColor(0xFF000000); MetroShade.fonts(c); q.setFontFeatureSettings("tnum"); }

        void text(Canvas c, String s, float x, float y, float sz, int col, Paint.Align al, boolean mono) { s = Calm.say(s); sz = Math.max(12, sz);
            q.setStyle(Paint.Style.FILL); q.setTypeface(mono ? MetroShade.mono(getContext()) : MetroShade.light); q.setTextSize(sz * dp); q.setColor(col); q.setTextAlign(al);
            c.drawText(s, x, y, q);
        }

        float chip(Canvas c, String s, float x, float y, boolean on, Object act) { s = Calm.say(s);
            q.setTypeface(MetroShade.mono(getContext())); q.setTextSize(12 * dp);
            RectF r = new RectF(x, y, x + q.measureText(s) + 20 * dp, y + 34 * dp);
            Metro.under(path, r.left, r.right, r.bottom);
            q.setStyle(Paint.Style.FILL); q.setColor(on ? Metro.ACCENT : 0xFF000000); c.drawPath(path, q);
            if (!on) { q.setStyle(Paint.Style.STROKE); q.setStrokeWidth(Math.max(1f, dp)); q.setColor(0xFF242B42); c.drawPath(path, q); }
            text(c, s, x + 10 * dp, y + 22 * dp, 12, on ? Metro.ACCENT : Metro.BRIGHT, Paint.Align.LEFT, true);
            hits.add(new Object[]{r, act});
            return r.right + 6 * dp;
        }

        /** a row of chips, wrapping; returns the y under it */
        float row(Canvas c, String[] labels, int sel, String key, float y) {
            float m = 16 * dp, x = m;
            for (int i = 0; i < labels.length; i++) {
                q.setTypeface(MetroShade.mono(getContext())); q.setTextSize(12 * dp);
                if (x + q.measureText(labels[i]) + 20 * dp > getWidth() - m) { x = m; y += 40 * dp; }
                x = chip(c, labels[i], x, y, i == sel, new Object[]{key, i});
            }
            return y + 48 * dp;
        }

        @Override protected void onDraw(Canvas c) {
            hits.clear();
            float w = getWidth(), m = 16 * dp, y = 18 * dp;
            int acc = Metro.ACCENT, dim = Metro.DIM;
            y += 22 * dp;
            text(c, "INCIDENT: AT THE SUBJECT, SCREEN TOWARDS THE CAMERA", m, y, 10, dim, Paint.Align.LEFT, true);
            y += 80 * dp;
            if (light == null) { text(c, "This phone has no light sensor.", m, y, 20, Metro.BRIGHT, Paint.Align.LEFT, false); return; }
            if (Double.isNaN(shown)) { text(c, "reading…", m, y, 26, dim, Paint.Align.LEFT, false); return; }
            double ev = Fuji.ev100(shown);
            double t = Fuji.shutter(ev, APERTURES[ap], ISOS[iso], NDS[nd]);
            text(c, Fuji.speed(t), w / 2, y, 72, Metro.BRIGHT, Paint.Align.CENTER, false);
            y += 34 * dp;
            String fs = APERTURES[ap] == Math.rint(APERTURES[ap]) ? String.valueOf((int) APERTURES[ap]) : String.valueOf(APERTURES[ap]);
            text(c, "f/" + fs + " · ISO " + ISOS[iso] + (NDS[nd] > 0 ? " · ND " + NDS[nd] + " STOPS" : "") + (hold ? " · HELD" : ""), w / 2, y, 12, acc, Paint.Align.CENTER, true);
            y += 24 * dp;
            text(c, String.format(Locale.US, "EV100 %.1f · %.0f LUX", ev, shown), w / 2, y, 11, dim, Paint.Align.CENTER, true);
            y += 22 * dp;
            if (NDS[nd] == 0 && t > 1 / 30.0) { text(c, "SLOWER THAN 1/30: TRIPOD, OR OPEN UP / RAISE ISO", w / 2, y, 10, 0xFFE0AF68, Paint.Align.CENTER, true); }
            else if (NDS[nd] == 0 && t < 1 / 4000.0) { text(c, "FASTER THAN 1/4000: ELECTRONIC SHUTTER, OR STOP DOWN", w / 2, y, 10, 0xFFE0AF68, Paint.Align.CENTER, true); }
            else if (NDS[nd] > 0 && t > 900) { text(c, "LONGER THAN 15′: BULB MODE", w / 2, y, 10, 0xFFE0AF68, Paint.Align.CENTER, true); }
            y += 40 * dp;
            text(c, "APERTURE", m, y, 10, dim, Paint.Align.LEFT, true); y += 10 * dp;
            String[] A = new String[APERTURES.length];
            for (int i = 0; i < A.length; i++) A[i] = "f/" + (APERTURES[i] == Math.rint(APERTURES[i]) ? String.valueOf((int) APERTURES[i]) : String.valueOf(APERTURES[i]));
            y = row(c, A, ap, "ap", y);
            text(c, "ISO", m, y, 10, dim, Paint.Align.LEFT, true); y += 10 * dp;
            String[] I = new String[ISOS.length]; for (int i = 0; i < I.length; i++) I[i] = String.valueOf(ISOS[i]);
            y = row(c, I, iso, "iso", y);
            text(c, "ND FILTER", m, y, 10, dim, Paint.Align.LEFT, true); y += 10 * dp;
            y = row(c, new String[]{"NONE", "ND8", "ND64", "ND1000"}, nd, "nd", y);
            float hx = chip(c, hold ? "RELEASE" : "HOLD READING", m, y, hold, "hold");
            if (t >= 3.0) chip(c, "\u25b6 BULB " + PhotoTools.fmtDuration(t).toUpperCase(Locale.US), hx, y, false, new Object[]{"bulb", (int) Math.round(t * 1000.0)});
        }

        @Override public boolean onTouchEvent(MotionEvent e) {
            if (e.getActionMasked() != MotionEvent.ACTION_UP) return true;
            for (Object[] h : hits) {
                if (!((RectF) h[0]).contains(e.getX(), e.getY())) continue;
                if ("hold".equals(h[1])) { hold = !hold; if (!hold && !Double.isNaN(lux)) shown = lux; }
                else {
                    Object[] a = (Object[]) h[1]; int i = (Integer) a[1];
                    if ("bulb".equals(a[0])) PhotoTools.startBulbTimer(MeterAct.this, i);
                    else if ("ap".equals(a[0])) ap = i; else if ("iso".equals(a[0])) iso = i; else nd = i;
                }
                MetroFx.haptic(this, 0);
                invalidate();
                break;
            }
            return true;
        }
    }
}
