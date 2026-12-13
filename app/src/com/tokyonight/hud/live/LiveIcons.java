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

    static Bitmap draw(Context c, String pkg, int size, int col) {
        int kind = kindOf(pkg);
        if (kind == NONE) return null;
        HudRenderer.Data d = HudBus.data;
        if (kind == WEATHER && (d == null || Float.isNaN(d.wxTemp))) return null;
        if (kind == SETTINGS && (d == null || d.battery < 0)) return null;

        Bitmap out = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
        Canvas cv = new Canvas(out);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        float pad = size * 0.08f, sw = Math.max(1.5f, size / 36f);
        Path ch = IconStyle.chamfer(size, pad);
        p.setStyle(Paint.Style.FILL); p.setColor(0xFF06080D); cv.drawPath(ch, p);
        p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(sw); p.setColor(col); cv.drawPath(ch, p);

        if (kind == CALENDAR) {
            Calendar k = Calendar.getInstance();
            float barY = pad + (size - 2 * pad) * 0.28f;
            p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(Math.max(1f, size / 48f)); p.setColor(HomeTimeline.withA(col, 0x99));
            cv.drawLine(pad + size * 0.04f, barY, size - pad - size * 0.04f, barY, p);
            p.setStyle(Paint.Style.FILL); p.setTypeface(MetroShade.mono(c)); p.setTextAlign(Paint.Align.CENTER);
            p.setTextSize(size * 0.14f); p.setColor(HomeTimeline.withA(col, 0xCC));
            cv.drawText(new java.text.SimpleDateFormat("MMM", Locale.UK).format(k.getTime()).toUpperCase(Locale.UK), size / 2f, Metro.mid(p, (pad + barY) / 2f), p);
            p.setTypeface(MetroShade.semi); p.setTextSize(size * 0.38f); p.setColor(col);
            cv.drawText(String.valueOf(k.get(Calendar.DAY_OF_MONTH)), size / 2f, Metro.mid(p, (barY + size - pad) / 2f), p);
        } else if (kind == CLOCK) {
            Calendar k = Calendar.getInstance();
            float cx = size / 2f, cy = size / 2f, rad = size * 0.30f;
            p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(Math.max(1f, size / 48f)); p.setColor(HomeTimeline.withA(col, 0x88));
            cv.drawCircle(cx, cy, rad, p);
            double ha = Math.toRadians(((k.get(Calendar.HOUR) + k.get(Calendar.MINUTE) / 60.0) * 30.0) - 90.0);
            double ma = Math.toRadians((k.get(Calendar.MINUTE) * 6.0) - 90.0);
            p.setStrokeWidth(Math.max(1.5f, size / 32f)); p.setColor(col);
            cv.drawLine(cx, cy, cx + (float) Math.cos(ha) * rad * 0.56f, cy + (float) Math.sin(ha) * rad * 0.56f, p);
            p.setStrokeWidth(Math.max(1.2f, size / 42f)); p.setColor(Metro.TEXT);
            cv.drawLine(cx, cy, cx + (float) Math.cos(ma) * rad * 0.82f, cy + (float) Math.sin(ma) * rad * 0.82f, p);
        } else if (kind == WEATHER) {
            p.setStyle(Paint.Style.FILL); p.setTypeface(MetroShade.semi); p.setTextAlign(Paint.Align.CENTER);
            p.setTextSize(size * 0.34f); p.setColor(col);
            cv.drawText(Math.round(d.wxTemp) + "\u00b0", size / 2f, Metro.mid(p, size * 0.50f), p);
        } else if (kind == SETTINGS) {
            p.setStyle(Paint.Style.FILL); p.setTypeface(MetroShade.mono(c)); p.setTextAlign(Paint.Align.CENTER);
            p.setTextSize(size * 0.28f); p.setColor(d.battery <= 20 ? HomeData.RED : col);
            cv.drawText(d.battery + "%", size / 2f, Metro.mid(p, size * 0.50f), p);
        }
        return out;
    }
}
