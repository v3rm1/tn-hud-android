package com.tokyonight.hud.live;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;

import java.util.Calendar;
import java.util.Locale;

/**
 * Dynamic live drawer icons rendered in TN-HUD's chamfered Tokyo Night line-art style:
 *   Calendar  today's day number + month header bar
 *   Clock     live hour and minute hands inside a dial
 *   Weather   current temperature (when HudBus.data has a reading)
 *   Settings  live battery percentage inside a chamfered plate
 */
final class LiveIcons {
    private LiveIcons() { }

    static final int NONE = 0, CALENDAR = 1, CLOCK = 2, WEATHER = 3, SETTINGS = 4;

    static int kindOf(String pkg) {
        if (pkg == null) return NONE;
        String p = pkg.toLowerCase(Locale.ROOT);
        if (p.contains("calendar")) return CALENDAR;
        if (p.contains("deskclock") || p.contains("clockpackage") || p.contains("alarmclock")) return CLOCK;
        if (p.contains("weather")) return WEATHER;
        if ("com.android.settings".equals(p)) return SETTINGS;
        return NONE;
    }

    /** ensures icon foreground colour has strong contrast on #000000 */
    static int readable(int col, int kind) {
        if (col != 0 && MetroIcons.lum(col) >= 0.38f) return col | 0xFF000000;
        switch (kind) {
            case CLOCK: return HomeData.CYAN;
            case CALENDAR: return HomeData.BLUE;
            case WEATHER: return HomeData.YELLOW;
            default: return Metro.ACCENT;
        }
    }

    static Bitmap draw(Context c, String pkg, int size, int col) {
        int kind = kindOf(pkg);
        if (kind == NONE) return null;
        HudRenderer.Data d = HudBus.data;
        if (kind == WEATHER && (d == null || Float.isNaN(d.wxTemp))) return null;
        if (kind == SETTINGS && (d == null || d.battery < 0)) return null;

        int ink = readable(col, kind);
        Bitmap out = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
        Canvas cv = new Canvas(out);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        float pad = size * 0.08f, sw = Math.max(2f, size / 24f);
        Path ch = IconStyle.chamfer(size, pad);
        p.setStyle(Paint.Style.FILL); p.setColor(0xFF000000); cv.drawPath(ch, p);
        p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(sw); p.setColor(ink); cv.drawPath(ch, p);

        if (kind == CALENDAR) {
            Calendar k = Calendar.getInstance();
            float barY = pad + (size - 2 * pad) * 0.30f;
            p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(Math.max(1.5f, size / 36f)); p.setColor(HomeTimeline.withA(ink, 0xCC));
            cv.drawLine(pad + size * 0.04f, barY, size - pad - size * 0.04f, barY, p);
            p.setStyle(Paint.Style.FILL); p.setTypeface(MetroShade.mono(c)); p.setTextAlign(Paint.Align.CENTER);
            p.setTextSize(size * 0.15f); p.setColor(ink);
            cv.drawText(new java.text.SimpleDateFormat("MMM", Locale.UK).format(k.getTime()).toUpperCase(Locale.UK), size / 2f, Metro.mid(p, (pad + barY) / 2f), p);
            p.setTypeface(MetroShade.semi); p.setTextSize(size * 0.38f); p.setColor(Metro.TEXT);
            cv.drawText(String.valueOf(k.get(Calendar.DAY_OF_MONTH)), size / 2f, Metro.mid(p, (barY + size - pad) / 2f), p);
        } else if (kind == CLOCK) {
            Calendar k = Calendar.getInstance();
            float cx = size / 2f, cy = size / 2f, rad = size * 0.33f;
            p.setStyle(Paint.Style.STROKE); p.setStrokeCap(Paint.Cap.ROUND);
            p.setStrokeWidth(Math.max(2f, size / 28f)); p.setColor(ink);
            cv.drawCircle(cx, cy, rad, p);
            p.setStrokeWidth(Math.max(1.8f, size / 32f)); p.setColor(HomeTimeline.withA(Metro.TEXT, 0xCC));
            for (int q = 0; q < 4; q++) {
                double a = Math.toRadians(q * 90.0 - 90.0);
                cv.drawLine(cx + (float) Math.cos(a) * rad * 0.76f, cy + (float) Math.sin(a) * rad * 0.76f,
                            cx + (float) Math.cos(a) * rad * 0.96f, cy + (float) Math.sin(a) * rad * 0.96f, p);
            }
            double ha = Math.toRadians(((k.get(Calendar.HOUR) + k.get(Calendar.MINUTE) / 60.0) * 30.0) - 90.0);
            double ma = Math.toRadians((k.get(Calendar.MINUTE) * 6.0) - 90.0);
            p.setStrokeWidth(Math.max(2.8f, size / 17f)); p.setColor(Metro.TEXT);
            cv.drawLine(cx, cy, cx + (float) Math.cos(ha) * rad * 0.54f, cy + (float) Math.sin(ha) * rad * 0.54f, p);
            p.setStrokeWidth(Math.max(2.2f, size / 22f)); p.setColor(ink);
            cv.drawLine(cx, cy, cx + (float) Math.cos(ma) * rad * 0.80f, cy + (float) Math.sin(ma) * rad * 0.80f, p);
            p.setStyle(Paint.Style.FILL); p.setColor(Metro.TEXT);
            cv.drawCircle(cx, cy, Math.max(2f, size * 0.055f), p);
        } else if (kind == WEATHER) {
            p.setStyle(Paint.Style.FILL); p.setTypeface(MetroShade.semi); p.setTextAlign(Paint.Align.CENTER);
            p.setTextSize(size * 0.36f); p.setColor(Metro.TEXT);
            cv.drawText(Math.round(d.wxTemp) + "\u00b0", size / 2f, Metro.mid(p, size * 0.50f), p);
        } else if (kind == SETTINGS) {
            float cx = size / 2f, cy = size / 2f, rIn = size * 0.28f, rOut = size * 0.36f;
            p.setStyle(Paint.Style.STROKE); p.setStrokeCap(Paint.Cap.ROUND);
            p.setStrokeWidth(Math.max(2.2f, size / 22f)); p.setColor(HomeTimeline.withA(ink, 0xCC));
            for (int t = 0; t < 8; t++) {
                double a = Math.toRadians(t * 45.0);
                cv.drawLine(cx + (float) Math.cos(a) * rIn, cy + (float) Math.sin(a) * rIn,
                            cx + (float) Math.cos(a) * rOut, cy + (float) Math.sin(a) * rOut, p);
            }
            p.setStyle(Paint.Style.FILL); p.setTypeface(MetroShade.semi); p.setTextAlign(Paint.Align.CENTER);
            p.setTextSize(size * 0.26f);
            p.setColor(d.battery <= 20 ? HomeData.RED : d.charging ? HomeData.GREEN : Metro.TEXT);
            cv.drawText(d.battery + "%", cx, Metro.mid(p, cy), p);
        }
        return out;
    }
}
