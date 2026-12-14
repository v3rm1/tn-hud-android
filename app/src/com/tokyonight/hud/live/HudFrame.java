package com.tokyonight.hud.live;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;

import java.util.Locale;

/**
 * Pure-#000000 AMOLED Tokyo Night HUD palette & framing helpers:
 *   - Per-view signature hues: NOW Cyan, WORLD Blue, FOCUS Violet, OPS Teal
 *   - Corner-bracket ticks (zero tinted fill, 100% #000000 background)
 *   - Syntax-highlighted dock command chip colours by domain
 */
final class HudFrame {
    private HudFrame() { }

    static final int TEAL = 0xFF73DACA;
    static final int[] VIEW_COL = {HomeData.CYAN, HomeData.BLUE, HomeData.VIOLET, TEAL};

    static int viewCol(int view) {
        return view >= 0 && view < VIEW_COL.length ? VIEW_COL[view] : Metro.ACCENT;
    }

    /** draws crisp 4-corner accent brackets around r with zero background fill */
    static void drawBrackets(Canvas c, Paint p, RectF r, float len, float sw, int col) {
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(Math.max(1f, sw));
        p.setColor(col);
        float l = Math.min(len, Math.min(r.width(), r.height()) * 0.25f);
        // top-left
        c.drawLine(r.left, r.top + l, r.left, r.top, p);
        c.drawLine(r.left, r.top, r.left + l, r.top, p);
        // top-right
        c.drawLine(r.right - l, r.top, r.right, r.top, p);
        c.drawLine(r.right, r.top, r.right, r.top + l, p);
        // bottom-left
        c.drawLine(r.left, r.bottom - l, r.left, r.bottom, p);
        c.drawLine(r.left, r.bottom, r.left + l, r.bottom, p);
        // bottom-right
        c.drawLine(r.right - l, r.bottom, r.right, r.bottom, p);
        c.drawLine(r.right, r.bottom - l, r.right, r.bottom, p);
    }

    /** Tokyo Night hue for an AppGroups index (comms Green, work Blue, media Violet, tools Cyan, finance Yellow, etc.) */
    static final int[] GROUP_COLS = {
        HomeData.GREEN, HomeData.BLUE, HomeData.VIOLET, HomeData.CYAN,
        HomeData.YELLOW, HomeData.ORANGE, TEAL, HomeData.RED
    };

    static int groupCol(int g) {
        if (g == AppGroups.TNHUD) return HomeData.CYAN;
        return GROUP_COLS[Math.abs(g) % GROUP_COLS.length];
    }

    static boolean isMissedCall(String pkg, String title, String text) {
        String s = ((title == null ? "" : title) + " " + (text == null ? "" : text)).toLowerCase(Locale.ROOT);
        return s.contains("missed call") || s.contains("verpasster anruf") || s.contains("tapte anrop");
    }

    /** syntax-highlighted Tokyo Night hue for a terminal dock command chip */
    static int cmdChipCol(String cmd) {
        if (cmd == null) return Metro.SUB;
        String w = cmd.trim().toLowerCase(Locale.ROOT);
        if (w.startsWith("claude") || w.startsWith("gem") || w.startsWith("obs") || w.startsWith("daily") || w.startsWith("focus")) return HomeData.VIOLET;
        if (w.startsWith("next") || w.startsWith("free") || w.startsWith("slots") || w.startsWith("cal") || w.startsWith("timer") || w.startsWith("alarm") || w.startsWith("leave")) return HomeData.ORANGE;
        if (w.startsWith("watch") || w.startsWith("dl") || w.startsWith("routines") || w.startsWith("history") || w.startsWith("cell") || w.startsWith("macro")) return TEAL;
        if (w.startsWith("mail") || w.startsWith("wa") || w.startsWith("tg") || w.startsWith("who")) return HomeData.GREEN;
        if (w.startsWith("tz") || w.startsWith("drive") || w.startsWith("last")) return HomeData.BLUE;
        return HomeData.CYAN;
    }
}
