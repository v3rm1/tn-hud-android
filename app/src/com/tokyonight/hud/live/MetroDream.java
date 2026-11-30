package com.tokyonight.hud.live;

import android.graphics.Canvas;
import android.graphics.DashPathEffect;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;

import java.util.Calendar;
import java.util.Locale;

/**
 * The charging screen saver in the Metro look (pref dmLook = 1), one page, outlines only (nothing solid that could
 * burn in): an outlined light clock with the date, a GNSS sky plot with the receiver's numbers beside it, a row of
 * outline tiles that flip slowly between two faces (charging, weather, night, next pass), and the Voyagers.
 * Everything drifts a few pixels every minute. Sizes are in units of a 390-wide screen.
 */
final class MetroDream {
    static final int TEXT = 0x99C0CAF5, DIM = 0x80737AA2, LINE = 0x803B4261, FAINT = 0x401F2335;
    static final int[] CONS = {0xFF7AA2F7, 0xFF7AA2F7, 0xFF9ECE6A, 0xFFF7768E, 0xFFE0AF68, 0xFFFF9E64, 0xFF7DCFFF, 0xFFBB9AF7};   // by GnssStatus constellation
    static final String[] CONS_NAME = {"?", "GPS", "SBAS", "GLO", "QZSS", "BDS", "GAL", "IRNSS"};

    final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    final RectF r = new RectF();
    final android.graphics.Path path = new android.graphics.Path();
    boolean nightCity = true;                                     // start's Night City tile shape (msTileStyle), set by HudDream
    Typeface light = Typeface.DEFAULT, mono = Typeface.MONOSPACE;
    float k = 1;

    void setTypefaces(Typeface l, Typeface m) { if (l != null) light = l; if (m != null) mono = m; }

    float u(float v) { return v * k; }

    static int a(int col, float f) { return (Math.round(((col >>> 24) & 255) * f) << 24) | (col & 0xFFFFFF); }

    void text(Canvas c, String s, float x, float y, float size, Typeface tf, int col, Paint.Align al, boolean stroke) {
        p.setTypeface(tf); p.setTextSize(u(size)); p.setColor(col); p.setTextAlign(al);
        p.setStyle(stroke ? Paint.Style.STROKE : Paint.Style.FILL); p.setStrokeWidth(u(1.1f));
        c.drawText(s, u(x), u(y), p);
        p.setStyle(Paint.Style.FILL); p.setTextAlign(Paint.Align.LEFT);
    }

    String fit(String s, float size, Typeface tf, float maxW) {
        p.setTypeface(tf); p.setTextSize(u(size));
        if (p.measureText(s) <= u(maxW)) return s;
        for (int i = s.length() - 1; i > 0; i--) { String t = s.substring(0, i) + "…"; if (p.measureText(t) <= u(maxW)) return t; }
        return "…";
    }

    String hm(boolean h24, long ms) {
        Calendar c = Calendar.getInstance(); c.setTimeInMillis(ms);
        return h24 ? String.format(Locale.US, "%02d:%02d", c.get(Calendar.HOUR_OF_DAY), c.get(Calendar.MINUTE))
                : String.format(Locale.US, "%d:%02d", (c.get(Calendar.HOUR) + 11) % 12 + 1, c.get(Calendar.MINUTE));
    }

    /** an outline tile with two faces, flipping every 20 s on its own beat (a quick fold, so pixels keep changing) */
    void tile(Canvas c, float x, float y, float s, int i, long now, String bigA, String labA, String bigB, String labB, int col) {
        long period = 20000, t = (now + i * 5000L) % period, flip = 600;
        boolean b = t >= period / 2;
        float v = (t % (period / 2)) > period / 2 - flip ? ((t % (period / 2)) - (period / 2 - flip)) / (float) flip : 0;
        float sc = Math.abs((float) Math.cos(v * Math.PI));
        boolean face = v < 0.5f ? b : !b;
        int n = c.save();
        c.scale(1, Math.max(0.02f, sc), u(x + s / 2), u(y + s / 2));
        p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(u(1)); p.setColor(a(col, 0.55f));
        if (nightCity) {                                          // cut corner, notch and a dim edge strip, like start's tiles
            c.drawPath(Metro.ncShape(path, u(x), u(y), u(x + s), u(y + s), u(10), u(5), u(Math.min(s * 0.3f, 24))), p);
            p.setStyle(Paint.Style.FILL); p.setColor(a(col, 0.5f));
            c.drawRect(u(x), u(y + s * 0.12f), u(x + 1.5f), u(y + s * 0.42f), p);
        } else { r.set(u(x), u(y), u(x + s), u(y + s)); c.drawRect(r, p); }
        p.setStyle(Paint.Style.FILL);
        String big = face ? bigB : bigA, lab = face ? labB : labA;
        float z = 28;
        p.setTypeface(light);
        while (z > 13) { p.setTextSize(u(z)); if (p.measureText(big) <= u(s - 14)) break; z -= 1; }
        text(c, big, x + 8, y + 32, z, light, a(col, 0.85f), Paint.Align.LEFT, false);
        text(c, fit(lab, 9, mono, s - 14), x + 8, y + s - 8, 9, mono, a(col, 0.7f), Paint.Align.LEFT, false);
        c.restoreToCount(n);
    }

    /**
     * @param g      receiver state (the screen saver's own Data: gN, gCons, gEl, gAz, gCn0, gUsed, fix)
     * @param sky    the wallpaper's last data for weather, darkness, moon and passes (may be null)
     * @param gpsAge ms since the receiver last ran (0 = running now)
     */
    void draw(Canvas c, HudRenderer.Data g, HudRenderer.Data sky, long gpsAge, String chg, String chgSub) {
        int w = c.getWidth(), h = c.getHeight();
        k = Math.min(w, h) / 390f;
        float W = w / k, H = h / k;
        long now = System.currentTimeMillis();
        // burn-in: the whole page drifts a few units on a slow figure-eight
        double m = now / 60000.0;
        int save = c.save();
        c.translate(u((float) (6 * Math.sin(m / 3.0))), u((float) (6 * Math.sin(m / 5.0))));
        float x = 20, wd = W - 40;
        boolean land = W > H;

        // ---- clock (outlined) and date
        float cy = land ? 96 : H * 0.20f;
        String time = hm(g.h24, now);
        text(c, time, x - 4, cy, land ? 92 : 104, light, TEXT, Paint.Align.LEFT, true);
        Calendar cal = Calendar.getInstance();
        String date = new java.text.SimpleDateFormat("EEEE d MMMM", Locale.getDefault()).format(cal.getTime()).toLowerCase(Locale.getDefault());
        text(c, date, x, cy + 30, 18, light, DIM, Paint.Align.LEFT, false);

        // ---- GNSS sky plot and the receiver's numbers
        float pr = land ? 70 : Math.min(84, wd * 0.24f);
        float pcx = x + pr, pcy = (land ? 96 + 70 : cy + 60) + pr;
        if (land) { pcx = W - 20 - pr - 160; pcy = 24 + pr; }
        p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(u(0.8f)); p.setColor(LINE);
        c.drawCircle(u(pcx), u(pcy), u(pr), p);
        p.setPathEffect(new DashPathEffect(new float[]{u(2), u(4)}, 0));
        c.drawCircle(u(pcx), u(pcy), u(pr * 2 / 3f), p);
        c.drawCircle(u(pcx), u(pcy), u(pr / 3f), p);
        p.setPathEffect(null);
        c.drawLine(u(pcx - pr), u(pcy), u(pcx + pr), u(pcy), p);
        c.drawLine(u(pcx), u(pcy - pr), u(pcx), u(pcy + pr), p);
        p.setStyle(Paint.Style.FILL);
        text(c, "N", pcx, pcy - pr - 4, 9, mono, DIM, Paint.Align.CENTER, false);
        int used = 0;
        int[] perCons = new int[8];
        for (int i = 0; i < g.gN; i++) {
            float rr = pr * (90 - Math.max(0, g.gEl[i])) / 90f;
            double az = Math.toRadians(g.gAz[i]);
            float sx = pcx + rr * (float) Math.sin(az), sy = pcy - rr * (float) Math.cos(az);
            int ci = g.gCons[i] < 0 || g.gCons[i] > 7 ? 0 : g.gCons[i];
            perCons[ci]++;
            float dot = 1.6f + Math.max(0, Math.min(1, (g.gCn0[i] - 15) / 30f)) * 2.4f;   // stronger signal, bigger dot
            p.setColor(a(CONS[ci], gpsAge > 0 ? 0.45f : 0.85f));
            if (g.gUsed[i]) { used++; c.drawCircle(u(sx), u(sy), u(dot), p); }
            else { p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(u(0.9f)); c.drawCircle(u(sx), u(sy), u(dot), p); p.setStyle(Paint.Style.FILL); }
        }
        float tx = land ? pcx + pr + 18 : pcx + pr + 22, ty = pcy - pr + 14;
        text(c, "GNSS", tx, ty, 9, mono, DIM, Paint.Align.LEFT, false);
        text(c, g.gN + " in view · " + used + " used", tx, ty + 20, 15, light, TEXT, Paint.Align.LEFT, false);
        StringBuilder cs = new StringBuilder();
        for (int ci = 1; ci < 8; ci++) if (perCons[ci] > 0) { if (cs.length() > 0) cs.append("  "); cs.append(CONS_NAME[ci]).append(' ').append(perCons[ci]); }
        text(c, fit(cs.toString(), 10, mono, W - tx - 20), tx, ty + 38, 10, mono, DIM, Paint.Align.LEFT, false);
        String fix = g.gState != null ? g.gState.toLowerCase(Locale.getDefault())
                : !Double.isNaN(g.gLat) ? String.format(Locale.US, "%.4f, %.4f", g.gLat, g.gLon) + (Float.isNaN(g.gAcc) ? "" : String.format(Locale.US, " ±%.0f m", g.gAcc)) : "searching";
        text(c, fit(fix, 10, mono, W - tx - 20), tx, ty + 56, 10, mono, DIM, Paint.Align.LEFT, false);
        String run = gpsAge <= 0 ? "receiver on" : "updated " + Math.max(1, gpsAge / 60000) + " min ago";
        text(c, run, tx, ty + 74, 10, mono, gpsAge <= 0 ? a(0xFF7DCFFF, 0.6f) : DIM, Paint.Align.LEFT, false);

        // ---- outline tiles: charging, weather, night, next pass
        float ts = (wd - 3 * 8) / 4f;
        float tyT = land ? H - 24 - ts - 30 : pcy + pr + 30;
        String wx = sky == null || Float.isNaN(sky.wxTemp) ? "--°" : String.format(Locale.US, "%.0f°", sky.wxTemp).replace('-', '−');
        String wxl = sky == null || Float.isNaN(sky.wxTemp) ? "WEATHER" : MetroStart.wmo(sky.wxCode).toUpperCase(Locale.getDefault());
        String cl = sky == null || Double.isNaN(sky.cloud) ? "--" : String.format(Locale.US, "%.0f%%", sky.cloud);
        String[] dk = night(sky, g.h24);
        String[] ps = pass(sky, g.h24);
        tile(c, x, tyT, ts, 0, now, chg, "CHARGING", chgSub, "UNTIL FULL", 0xFF9ECE6A);
        tile(c, x + ts + 8, tyT, ts, 1, now, wx, wxl, cl, "CLOUD", 0xFF7AA2F7);
        tile(c, x + 2 * (ts + 8), tyT, ts, 2, now, dk[0], dk[1], dk[2], dk[3], 0xFFBB9AF7);
        tile(c, x + 3 * (ts + 8), tyT, ts, 3, now, ps[0], ps[1], ps[2], ps[3], 0xFF7DCFFF);

        // ---- the Voyagers
        float vy = tyT + ts + 28;
        for (int v = 0; v < 2; v++) {
            double km = Astro.voyagerKm(v, now);
            double lh = km / 299792.458 / 3600.0;
            text(c, String.format(Locale.US, "voyager %d · %.2f bn km · light %dh %02dm", v + 1, km / 1e9, (int) lh, (int) ((lh - (int) lh) * 60)),
                    x, vy + v * 16, 10, mono, DIM, Paint.Align.LEFT, false);
        }
        c.restoreToCount(save);
    }

    /** {big, label, big2, label2}: tonight's darkness window, then the Moon */
    String[] night(HudRenderer.Data d, boolean h24) {
        String[] out = {"--", "DARKNESS", "--", "MOON"};
        if (d == null) return out;
        long now = d.wallMs;
        outer:
        for (long[] tw : new long[][]{d.tw0, d.tw1}) {
            if (tw == null) continue;
            for (int q = 0; q < 3; q++) {
                long a0 = tw[3 - q], b0 = tw[4 + q];
                if (a0 <= 0 || b0 <= 0 || now >= b0) continue;
                out[0] = now >= a0 ? "now" : hm(h24, a0);
                out[1] = (q == 0 ? "ASTRO DARK" : "NAUTICAL") + (now >= a0 ? " UNTIL " + hm(h24, b0) : "");
                break outer;
            }
        }
        if (d.phK >= 0 && d.phT > 0) {
            String[] nm = {"NEW MOON", "FIRST QUARTER", "FULL MOON", "LAST QUARTER"};
            out[2] = Math.max(0, (d.phT - now) / 86400000L) + "d";
            out[3] = nm[d.phK];
        }
        return out;
    }

    /** {big, label, big2, label2}: the next ISS pass, then Tiangong's */
    String[] pass(HudRenderer.Data d, boolean h24) {
        String[] out = {"--", "ISS", "--", "TIANGONG"};
        if (d == null) return out;
        for (int i = 0; i < 2; i++) {
            Sat.Pass ps = d.pass[i];
            if (ps == null || ps.visEnd < d.wallMs) continue;
            out[i * 2] = hm(h24, ps.visStart);
            out[i * 2 + 1] = (i == 0 ? "ISS" : "TIANGONG") + String.format(Locale.US, " · %.0f°", ps.maxEl);
        }
        return out;
    }
}
