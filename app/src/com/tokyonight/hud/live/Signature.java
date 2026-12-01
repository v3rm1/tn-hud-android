package com.tokyonight.hud.live;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;

import java.util.Calendar;
import java.util.Random;

/**
 * The day's signature (pref lkSignature): a flow field drawn behind the lock screen, different every day and growing
 * through it. The day seeds the field; the steps so far set how many strands there are, the events today how wild the
 * field turns, the wind how far the strands drift, the temperature their warmth, and the share of the day gone by how
 * long they have grown. Rendered at a quarter of the screen's size every 15 minutes, drawn faintly over black.
 */
final class Signature {
    static Bitmap bmp; static long at; static int forDay, forW;

    static void draw(Canvas c, HudRenderer.Data d, int w, int h, int accent) {
        if (w <= 0 || h <= 0) return;
        long now = System.currentTimeMillis();
        Calendar k = Calendar.getInstance();
        int day = k.get(Calendar.YEAR) * 1000 + k.get(Calendar.DAY_OF_YEAR);
        if (bmp == null || day != forDay || w != forW || now - at > 15 * 60000L) {
            try { render(d, w / 4, h / 4, day, accent, k); forDay = day; forW = w; at = now; } catch (Throwable t) { return; }
        }
        Paint p = new Paint(Paint.FILTER_BITMAP_FLAG);
        p.setAlpha(110);
        c.drawBitmap(bmp, null, new android.graphics.Rect(0, 0, w, h), p);
    }

    static void render(HudRenderer.Data d, int w, int h, int day, int accent, Calendar k) {
        Bitmap b = bmp != null && bmp.getWidth() == w && bmp.getHeight() == h ? bmp : Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        b.eraseColor(0);
        Canvas c = new Canvas(b);
        Random r = new Random(day * 7919L);
        double[] ph = new double[8];
        for (int i = 0; i < ph.length; i++) ph[i] = r.nextDouble() * Math.PI * 2;
        int steps = d == null ? 0 : Math.max(0, d.steps);
        int strands = 40 + Math.min(200, steps / 60);
        float wild = 1f + (d == null ? 0 : Math.min(3, d.calN)) * 0.6f;
        float drift = d == null || Float.isNaN(d.wxWind) ? 1f : 1f + Math.min(2f, d.wxWind / 8f);
        float frac = (k.get(Calendar.HOUR_OF_DAY) * 60 + k.get(Calendar.MINUTE)) / 1440f;
        int len = 20 + Math.round(frac * 160);
        float warm = d == null || Float.isNaN(d.tempC) ? 0.3f : Math.max(0, Math.min(1, (d.tempC + 5) / 35f));
        int col = Metro.blend(Metro.blend(accent, 0xFF7AA2F7, 0.3f), 0xFFFF9E64, warm * 0.5f);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(1f); p.setStrokeCap(Paint.Cap.ROUND);
        double sc = 3.0 / Math.max(w, h) * wild;
        for (int s = 0; s < strands; s++) {
            float x = r.nextFloat() * w, y = r.nextFloat() * h;
            p.setColor((col & 0x00FFFFFF) | ((40 + r.nextInt(90)) << 24));
            android.graphics.Path path = new android.graphics.Path();
            path.moveTo(x, y);
            for (int i = 0; i < len; i++) {
                double a = Math.sin(x * sc + ph[0]) * Math.cos(y * sc * 1.3 + ph[1]) * Math.PI * 2
                        + Math.sin((x + y) * sc * 0.7 + ph[2]) * 1.5 + Math.cos(x * sc * 2.1 - ph[3]) * 0.6;
                x += Math.cos(a) * drift; y += Math.sin(a) * drift;
                if (x < 0 || y < 0 || x > w || y > h) break;
                path.lineTo(x, y);
            }
            c.drawPath(path, p);
        }
        bmp = b;
    }
}
