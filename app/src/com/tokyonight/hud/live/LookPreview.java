package com.tokyonight.hud.live;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.view.View;

import java.util.Locale;

/**
 * The top of Settings › Look: a small start screen and lock screen drawn from the look settings as they are now, and
 * redrawn as they change (the settings page calls refresh on every pref change). Start: a hero tile, medium and
 * small app tiles in sample colours, in the chosen tile colours (solid, outline, mono), shape (cut or square), neon
 * glow, accent and compact spacing. Lock: the clock, the day name and a notification tile, deep red when red night
 * mode is set to always. Only a sketch of the look: the real screens draw their live content.
 */
final class LookPreview extends View {
    static final int[] SAMPLE = {0xFF7AA2F7, 0xFF9ECE6A, 0xFFBB9AF7, 0xFFE0AF68, 0xFFF7768E, 0xFF7DCFFF, 0xFF2AC3DE};
    final SharedPreferences sp;
    final float dp;
    final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG), glow = new Paint(Paint.ANTI_ALIAS_FLAG);
    final Path path = new Path();
    final RectF r = new RectF();

    LookPreview(Context c) {
        super(c);
        sp = c.getSharedPreferences("hud", Context.MODE_PRIVATE);
        dp = c.getResources().getDisplayMetrics().density;
        setLayerType(LAYER_TYPE_SOFTWARE, null);                  // the glow's blur mask
        setContentDescription("Preview of start and the lock screen with these settings");
        MetroShade.fonts(c);
    }

    void refresh() { Metro.loadAccent(sp); invalidate(); }

    @Override protected void onMeasure(int w, int h) { setMeasuredDimension(MeasureSpec.getSize(w), Math.round(200 * dp)); }

    @Override protected void onDraw(Canvas c) {
        float W = getWidth(), H = getHeight(), gap = 10 * dp, half = (W - gap) / 2;
        p.setStyle(Paint.Style.FILL); p.setColor(0xFF000000);
        c.drawRect(0, 0, W, H, p);
        start(c, 0, 0, half, H);
        lock(c, half + gap, 0, W, H);
    }

    void start(Canvas c, float l, float t, float rr, float b) {
        int mode = sp.getInt("msTileMode", 0);
        boolean cut = sp.getInt("msTileStyle", 1) == 1, neon = sp.getBoolean("msCyber", true), compact = sp.getBoolean("msCompact", false);
        float pad = 8 * dp, gap = (compact ? 3 : 5) * dp, w = rr - l - 2 * pad, cell = (w - 3 * gap) / 4, row = cell * (compact ? 0.8f : 1f);
        label(c, "START", l + pad, t + 14 * dp);
        float y = t + 22 * dp;
        tile(c, l + pad, y, l + pad + w, y + 2 * row + gap, Metro.ACCENT, mode, cut, neon, "NOW");
        y += 2 * row + 2 * gap;
        tile(c, l + pad, y, l + pad + 2 * cell + gap, y + 2 * row + gap, SAMPLE[0], mode, cut, neon, "Mail");
        for (int i = 0; i < 4; i++) {
            float x = l + pad + (2 + i % 2) * (cell + gap), yy = y + (i / 2) * (row + gap);
            tile(c, x, yy, x + cell, yy + row, SAMPLE[1 + i], mode, cut, neon, null);
        }
    }

    void tile(Canvas c, float l, float t, float rr, float b, int col, int mode, boolean cut, boolean neon, String name) {
        if (b > getHeight() - 2 * dp) return;
        int bg = mode == 0 ? col : Metro.TILE_BG, bd = mode == 1 ? col : mode == 2 ? Metro.LINE : col, fg = mode == 0 ? MetroIcons.on(col) : mode == 1 ? col : Metro.TEXT;
        if (cut) Metro.ncShape(path, l, t, rr, b, Math.min(rr - l, b - t) * 0.22f, 2 * dp, (rr - l) * 0.3f);
        else { path.reset(); path.addRect(l, t, rr, b, Path.Direction.CW); }
        if (neon) {
            glow.setMaskFilter(new android.graphics.BlurMaskFilter(5 * dp, android.graphics.BlurMaskFilter.Blur.OUTER));
            int gc = mode == 0 ? col : bd == Metro.LINE ? Metro.ACCENT : bd;
            glow.setColor((gc & 0xFFFFFF) | (Math.min(255, Math.round((mode == 0 ? 0x8C : 0x40) * Metro.GLOW)) << 24));
            c.drawPath(path, glow);
        }
        p.setStyle(Paint.Style.FILL); p.setColor(bg); c.drawPath(path, p);
        p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(Math.max(1, dp)); p.setColor(bd); c.drawPath(path, p);
        if (name != null) {
            p.setStyle(Paint.Style.FILL); p.setColor(fg); p.setTypeface(MetroShade.semi); p.setTextSize(11 * dp); p.setTextAlign(Paint.Align.LEFT);
            c.drawText(name.toUpperCase(Locale.getDefault()), l + 6 * dp, b - 6 * dp, p);
        }
    }

    void lock(Canvas c, float l, float t, float rr, float b) {
        boolean red = sp.getInt("redMode", 0) == 3;
        int text = red ? 0xFFB0203A : Metro.TEXT, acc = red ? 0xFF8C1A2E : Metro.ACCENT, sub = red ? 0xFF6E1424 : Metro.SUB;
        label(c, "LOCK", l + 8 * dp, t + 14 * dp);
        p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(Math.max(1, dp)); p.setColor(Metro.LINE);
        c.drawRect(l, t + 22 * dp, rr, b - 2 * dp, p);
        p.setStyle(Paint.Style.FILL); p.setTextAlign(Paint.Align.LEFT);
        p.setTypeface(MetroShade.light); p.setTextSize(42 * dp); p.setColor(text);
        c.drawText("21:40", l + 10 * dp, t + 74 * dp, p);
        p.setTypeface(MetroShade.mono(getContext())); p.setTextSize(9 * dp); p.setColor(sub);
        c.drawText("WEDNESDAY 2 DEC", l + 12 * dp, t + 90 * dp, p);
        boolean notes = sp.getBoolean("lkNotes", true);
        if (notes) {
            float y0 = t + 104 * dp, y1 = Math.min(b - 10 * dp, y0 + 52 * dp);
            int col = SAMPLE[2];
            p.setStyle(Paint.Style.FILL); p.setColor(red ? 0xFF2A0A10 : (col & 0xFFFFFF) | 0x33000000); c.drawRect(l + 10 * dp, y0, rr - 10 * dp, y1, p);
            p.setColor(red ? acc : col); c.drawRect(l + 10 * dp, y0, l + 13 * dp, y1, p);
            p.setColor(text); p.setTypeface(MetroShade.semi); p.setTextSize(11 * dp);
            c.drawText(sp.getBoolean("lkNoteTitle", true) ? "Anna" : "Messages", l + 20 * dp, y0 + 18 * dp, p);
            if (sp.getBoolean("lkNoteTitle", true) && sp.getBoolean("lkNoteText", true)) {
                p.setTypeface(MetroShade.regular); p.setTextSize(10 * dp); p.setColor(sub);
                c.drawText("on my way, 10 min", l + 20 * dp, y0 + 34 * dp, p);
            }
        }
        p.setColor(acc); p.setStyle(Paint.Style.FILL);
        c.drawRect(l + 10 * dp, b - 16 * dp, l + 40 * dp, b - 13 * dp, p);
    }

    void label(Canvas c, String s, float x, float y) {
        p.setStyle(Paint.Style.FILL); p.setTypeface(MetroShade.mono(getContext())); p.setTextSize(9 * dp); p.setColor(Metro.DIM); p.setTextAlign(Paint.Align.LEFT);
        p.setLetterSpacing(0.12f); c.drawText(s, x, y, p); p.setLetterSpacing(0);
    }
}
