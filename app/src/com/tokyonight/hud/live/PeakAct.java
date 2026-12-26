package com.tokyonight.hud.live;

import android.app.Activity;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.os.Bundle;
import android.view.View;

import java.util.ArrayList;
import java.util.Locale;

/**
 * Peak finder: hold the phone up and look along it. The skyline in that direction is drawn from the elevation
 * tiles (Terrain.horizon) with the named peaks on it, their height and distance; the sun's place when it is in view.
 * The direction comes from the rotation vector (true north via the magnetic declination), smoothed.
 */
public class PeakAct extends Activity implements SensorEventListener {
    V v; SensorManager sm;
    float az = Float.NaN, pitch;
    float decl;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().setStatusBarColor(0xFF000000); getWindow().setNavigationBarColor(0xFF000000);
        getWindow().addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        Metro.loadAccent(Prefs.of(this));
        v = new V(this);
        setContentView(SubAppChrome.deckFrame(this, "PEAKS", Metro.ACCENT, v));
        sm = (SensorManager) getSystemService(SENSOR_SERVICE);
        android.location.Location f = Places.fix;
        if (f != null) decl = new android.hardware.GeomagneticField((float) f.getLatitude(), (float) f.getLongitude(), (float) f.getAltitude(), System.currentTimeMillis()).getDeclination();
        Terrain.peaks(this);
    }

    @Override protected void onResume() {
        super.onResume();
        Sensor s = sm == null ? null : sm.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR);
        if (s != null) sm.registerListener(this, s, SensorManager.SENSOR_DELAY_GAME);
    }

    @Override protected void onPause() { super.onPause(); if (sm != null) sm.unregisterListener(this); }

    final float[] rm = new float[9], rr = new float[9], o = new float[3];

    @Override public void onSensorChanged(SensorEvent e) {
        SensorManager.getRotationMatrixFromVector(rm, e.values);
        SensorManager.remapCoordinateSystem(rm, SensorManager.AXIS_X, SensorManager.AXIS_Z, rr);   // upright, looking out of the back
        SensorManager.getOrientation(rr, o);
        float a = (float) ((Math.toDegrees(o[0]) + decl + 360) % 360), p = (float) -Math.toDegrees(o[1]);
        if (Float.isNaN(az)) az = a;
        else { float d = ((a - az + 540) % 360) - 180; az = (az + 0.12f * d + 360) % 360; }
        pitch += 0.12f * (p - pitch);
        v.invalidate();
    }

    @Override public void onAccuracyChanged(Sensor s, int a) { }

    static final String[] DIRS = {"N", "NNE", "NE", "ENE", "E", "ESE", "SE", "SSE", "S", "SSW", "SW", "WSW", "W", "WNW", "NW", "NNW"};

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
            int acc = Metro.ACCENT;
            Terrain.Horizon hz = Terrain.horizon(getContext());
            if (hz == null || Float.isNaN(az)) {
                text(c, Places.fix == null ? "waiting for a location fix" : "reading the terrain…", w / 2, h / 2, 14, Metro.SUB, Paint.Align.CENTER, false);
                postInvalidateDelayed(500);
                return;
            }
            float fov = 50f, ppd = w / fov, cy = h * 0.55f;
            text(c, String.format(Locale.US, "%03.0f° %s", az, DIRS[Math.round(az / 22.5f) % 16]), m, 72 * dp, 28, Metro.TEXT, Paint.Align.LEFT, false);
            text(c, "HOLD THE PHONE UP AND LOOK ALONG IT", m, 92 * dp, 10, Metro.SUB, Paint.Align.LEFT, true);
            // the skyline
            Path sky = new Path(), fill = new Path();
            for (int x = 0; x <= (int) w; x += 2) {
                float a = az - fov / 2 + x / ppd, y = cy - (Terrain.at(hz, a) - pitch) * ppd;
                if (x == 0) { sky.moveTo(x, y); fill.moveTo(x, y); } else { sky.lineTo(x, y); fill.lineTo(x, y); }
            }
            fill.lineTo(w, h); fill.lineTo(0, h); fill.close();
            q.setStyle(Paint.Style.FILL); q.setColor(0xFF000000); c.drawPath(fill, q);
            q.setStyle(Paint.Style.STROKE); q.setStrokeWidth(1.6f * dp); q.setColor(acc); c.drawPath(sky, q);
            // the flat horizon, faint
            q.setStrokeWidth(Math.max(1, dp * 0.6f)); q.setColor(0x40FFFFFF);
            float y0 = cy + pitch * ppd; c.drawLine(0, y0, w, y0, q);
            // compass ticks
            for (int d = (int) Math.floor((az - fov / 2) / 10) * 10; d <= az + fov / 2; d += 10) {
                float x = (d - (az - fov / 2)) * ppd;
                q.setColor(0x60FFFFFF); c.drawLine(x, h - 64 * dp, x, h - 56 * dp, q);
                int dd = ((d % 360) + 360) % 360;
                text(c, dd % 45 == 0 ? DIRS[dd / 45 * 2] : String.valueOf(dd), x, h - 40 * dp, 10, dd % 45 == 0 ? acc : Metro.SUB, Paint.Align.CENTER, true);
            }
            // the peaks in view: the one you point at (nearest the centre line, within 4 degrees) first, then the most
            // prominent (highest above the eye: Terrain sorts by apparent angle). Each label
            // takes the lowest of four rows above its peak where it overlaps no label placed before it, kept on screen;
            // a peak with no free row keeps only its dot, so labels never cover each other
            ArrayList<Terrain.Peak> P0 = Terrain.peaks(getContext()), P = null;
            if (P0 != null) {
                P = new ArrayList<Terrain.Peak>(P0);
                Terrain.Peak aim = null; float best = 4f;
                for (Terrain.Peak p : P) if (p.visible) { float d = Math.abs(((p.az - az + 540) % 360) - 180); if (d < best) { best = d; aim = p; } }
                if (aim != null) { P.remove(aim); P.add(0, aim); }
                // the centre line, so you see what you point at
                q.setStyle(Paint.Style.STROKE); q.setStrokeWidth(Math.max(1, dp * 0.6f)); q.setColor(0x30FFFFFF); c.drawLine(w / 2, 120 * dp, w / 2, h - 70 * dp, q);
            }
            ArrayList<android.graphics.RectF> taken = new ArrayList<android.graphics.RectF>();
            int inView = 0, labelled = 0;
            float pad = 6 * dp, top = 116 * dp;
            if (P != null) for (Terrain.Peak p : P) {
                if (!p.visible) continue;
                float da = ((p.az - az + 540) % 360) - 180;
                if (Math.abs(da) > fov / 2) continue;
                inView++;
                float x = w / 2 + da * ppd, y = cy - (p.ang - pitch) * ppd;
                q.setStyle(Paint.Style.FILL); q.setColor(acc); c.drawCircle(x, y, 2.5f * dp, q);
                if (labelled >= 10) continue;
                String nm = p.name.toUpperCase(Locale.getDefault()), sub = String.format(Locale.US, "%d M · %.1f KM", Math.round(p.ele), p.dist / 1000f);
                q.setTypeface(MetroShade.mono(getContext())); q.setTextSize(12 * dp); float bw = q.measureText(nm);
                q.setTextSize(10 * dp); bw = Math.max(bw, q.measureText(sub));
                float bh = 28 * dp, left = Math.max(m, Math.min(w - m - bw, x - bw / 2));
                android.graphics.RectF box = null;
                for (int row = 0; row < 4 && box == null; row++) {
                    float by = y - 44 * dp - row * (bh + pad);         // the label's baseline (its distance line)
                    if (by - bh < top) break;
                    android.graphics.RectF r = new android.graphics.RectF(left - pad, by - bh - pad / 2, left + bw + pad, by + pad);
                    boolean free = true;
                    for (android.graphics.RectF t : taken) if (android.graphics.RectF.intersects(t, r)) { free = false; break; }
                    if (free) box = r;
                }
                if (box == null) continue;
                taken.add(box);
                float by = box.bottom - pad;
                q.setStyle(Paint.Style.STROKE); q.setColor(acc); q.setStrokeWidth(Math.max(1, dp)); c.drawLine(x, y - 4 * dp, x, by + 4 * dp, q);
                text(c, nm, left, by - 12 * dp, 12, Metro.TEXT, Paint.Align.LEFT, true);
                text(c, sub, left, by, 10, Metro.SUB, Paint.Align.LEFT, true);
                labelled++;
            }
            if (inView > labelled) text(c, inView + " PEAKS IN VIEW \u00b7 " + labelled + " NAMED · POINT AT ONE FOR ITS NAME", m, 106 * dp, 10, Metro.SUB, Paint.Align.LEFT, true);
            // today's path of the sun over the skyline: golden below 6 degrees
            android.graphics.Paint sp = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
            java.util.Calendar k0 = java.util.Calendar.getInstance(); k0.set(java.util.Calendar.HOUR_OF_DAY, 0); k0.set(java.util.Calendar.MINUTE, 0);
            for (long tt = k0.getTimeInMillis(); tt < k0.getTimeInMillis() + 86400000L; tt += 6 * 60000L) {
                double[] ps = Astro.pos(Astro.SUN, tt, hz.lat, hz.lon);
                if (ps[0] < -6) continue;
                float da = (float) (((ps[1] - az + 540) % 360) - 180);
                if (Math.abs(da) > fov / 2 + 2) continue;
                sp.setColor(ps[0] < Terrain.at(hz, ps[1]) ? 0x30FF9E64 : ps[0] < 6 ? 0xCCFF9E64 : 0x66E0AF68);
                c.drawCircle(w / 2 + da * ppd, cy - ((float) ps[0] - pitch) * ppd, 1.6f * dp, sp);
            }
            // the sun, when it is in view
            double[] s = Astro.pos(Astro.SUN, System.currentTimeMillis(), hz.lat, hz.lon);
            float ds = (float) (((s[1] - az + 540) % 360) - 180);
            if (Math.abs(ds) < fov / 2 && s[0] > -5) {
                q.setStyle(Paint.Style.FILL); q.setColor(0xFFFF9E64);
                c.drawCircle(w / 2 + ds * ppd, cy - ((float) s[0] - pitch) * ppd, 7 * dp, q);
            }
            long[] sun = Terrain.sun(getContext());
            if (sun != null && sun[1] > 0) {
                java.text.SimpleDateFormat hm = new java.text.SimpleDateFormat("HH:mm", Locale.getDefault());
                String bh = Terrain.setBehind;
                text(c, "SUN BEHIND " + (bh == null ? "THE SKYLINE" : bh.toUpperCase(Locale.getDefault())) + " " + hm.format(new java.util.Date(sun[1]))
                        + (sun[3] > 0 ? String.format(Locale.US, " · %d MIN BEFORE THE FLAT SUNSET", Math.max(0, (sun[3] - sun[1]) / 60000)) : ""), m, h - 16 * dp, 10, 0xFFFF9E64, Paint.Align.LEFT, true);
            }
        }
    }
}
