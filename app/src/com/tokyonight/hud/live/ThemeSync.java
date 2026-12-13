package com.tokyonight.hud.live;

import android.content.ContentValues;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.net.Uri;
import android.os.Environment;
import android.provider.MediaStore;

import java.io.OutputStream;
import java.util.Locale;

/**
 * System-wide Tokyo Night theming helpers (without root):
 *   1. Monet accent sync via Shizuku: writes Android's theme_customization_overlay_packages secure setting
 *      so Material You apps (Google Calendar, Gmail, Chrome, Tasks, Keep, Settings) follow TN-HUD's accent.
 *   2. Theme Park palette exporter: writes a pure-black + Tokyo Night accent swatch PNG to
 *      Pictures/TN-HUD/ThemePark-Palette.png ready for 1-tap import in Good Lock > Theme Park.
 */
final class ThemeSync {
    private ThemeSync() { }

    static String hex6(int col) { return String.format(Locale.US, "%06x", col & 0xFFFFFF); }

    static String monetJson(int accentCol) {
        String h = hex6(accentCol);
        return "{\"android.theme.customization.system_palette\":\"" + h + "\","
                + "\"android.theme.customization.accent_color\":\"" + h + "\","
                + "\"android.theme.customization.color_source\":\"preset\","
                + "\"android.theme.customization.theme_style\":\"TONAL_SPOT\"}";
    }

    /** pushes TN-HUD's current accent into Android's Material You (Monet) palette through Shizuku */
    static String syncMonet(Context c) {
        if (!Priv.ready()) return "Needs Shizuku running";
        int col = Metro.ACCENT;
        String json = monetJson(col).replace("'", "'\\''");
        String out = Priv.run("settings put secure theme_customization_overlay_packages '" + json + "'");
        return out == null ? "Shizuku command failed" : "Monet accent synced (#" + hex6(col).toUpperCase(Locale.US) + ")";
    }

    /** exports a pure-black + Tokyo Night swatch PNG to Pictures/TN-HUD/ThemePark-Palette.png for Good Lock Theme Park */
    static String exportThemeParkPalette(Context c) {
        try {
            int w = 1080, h = 1920;
            Bitmap bm = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
            Canvas cv = new Canvas(bm);
            Paint p = new Paint();
            // 80% pure black so Theme Park chooses #000000 dark/black background, 20% accent & Tokyo Night bands
            p.setColor(0xFF000000); cv.drawRect(0, 0, w, h, p);
            p.setColor(0xFF0A0C12); cv.drawRect(0, h * 0.72f, w, h * 0.80f, p);
            p.setColor(Metro.ACCENT); cv.drawRect(0, h * 0.80f, w, h * 0.92f, p);
            p.setColor(0xFFC0CAF5); cv.drawRect(0, h * 0.92f, w, h, p);

            ContentValues v = new ContentValues();
            v.put(MediaStore.Images.Media.DISPLAY_NAME, "ThemePark-Palette-" + hex6(Metro.ACCENT) + ".png");
            v.put(MediaStore.Images.Media.MIME_TYPE, "image/png");
            v.put(MediaStore.Images.Media.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/TN-HUD");
            Uri uri = c.getContentResolver().insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, v);
            if (uri == null) return "Could not create image";
            OutputStream os = c.getContentResolver().openOutputStream(uri);
            if (os == null) return "Could not write image";
            bm.compress(Bitmap.CompressFormat.PNG, 100, os);
            os.close();
            bm.recycle();
            return "Saved to Pictures/TN-HUD — import in Good Lock \u203a Theme Park";
        } catch (Throwable t) {
            return "Export failed: " + t.getMessage();
        }
    }
}
