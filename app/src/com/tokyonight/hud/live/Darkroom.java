package com.tokyonight.hud.live;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;

/**
 * The day developed, as a print comes up in its tray: photos, people and places of a day on one sheet, down the hours, and each spot shows
 * the sooner and the clearer the more was going on then. appears and column are pure (KnownTest). Saved, it goes to Pictures/TN-HUD and, when
 * Termux keeps the vault, into it as one picture.
 */
final class Darkroom {
    private Darkroom() { }
    static final int W = 620, H = 1060; static final long LASTS = 9000; private static final long HOUR = 3600000L;

    /** when each point comes up, 0..1: the lights of the picture first, the busy hours before the quiet ones, with the grain of the paper. px: the sheet; busy: 0..1 for each line of it */
    static float[] appears(int[] px, int w, float[] busy, long seed) {
        float[] r = new float[px.length]; long s = seed | 1;
        for (int i = 0; i < px.length; i++) { int c = px[i]; float l = (0.3f * (c >> 16 & 255) + 0.59f * (c >> 8 & 255) + 0.11f * (c & 255)) / 255; s ^= s << 13; s ^= s >>> 7; s ^= s << 17; float g = (s & 1023) / 1023f; r[i] = l < 0.02f ? 2 : Math.max(0.02f, Math.min(1, 0.12f + 0.45f * (1 - busy[i / w]) + 0.28f * (1 - l) + 0.15f * g)); }
        return r;
    }
    /** which of two columns a picture takes and where: as near its hour as there is room. high: its height, y: where its hour is, foot: where each column ends so far; {column, top} */
    static int[] column(int y, int high, int[] foot) { int a = Math.max(y, foot[0]), b = Math.max(y, foot[1]), c = a <= b ? 0 : 1; int t = Math.min(a, b); foot[c] = t + high + 10; return new int[]{c, t}; }

    /** the sheet of a day; blocking. null: nothing is known of it */
    static Bitmap sheet(Context c, long day) {
        long next = Spend.dayStart(day + 26 * HOUR); List<Trace.Bit> L = Trace.read(c, Trace.PHOTO | Trace.AT | Trace.WROTE | Trace.CALL | Trace.EVENT | Trace.WALK, day, next); if (L.isEmpty()) return null;
        Bitmap b = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888); Canvas cv = new Canvas(b); cv.drawColor(0xFF000000); Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG); MetroShade.fonts(c); p.setTypeface(MetroShade.light);
        p.setTextSize(34); p.setColor(Metro.TEXT); cv.drawText(new java.text.SimpleDateFormat("EEEE d MMMM", java.util.Locale.UK).format(new java.util.Date(day + 12 * HOUR)), 16, 44, p);
        int[] foot = {84, 84}; ArrayList<Trace.Bit> photos = new ArrayList<Trace.Bit>(); for (Trace.Bit x : L) if (x.kind == Trace.PHOTO) photos.add(x); int step = Math.max(1, (photos.size() + 9) / 10);
        for (int i = 0; i < photos.size(); i += step) { Bitmap t = Chronicle.thumb(c, photos.get(i).id, 320); if (t == null) continue; int w = 214, h = Math.min(250, t.getHeight() * w / Math.max(1, t.getWidth())); int[] at = column(y(photos.get(i).at, day) - h / 2, h, foot); if (at[1] + h > H - 8) continue; int x = 180 + at[0] * 224; cv.drawBitmap(t.getConfig() == Bitmap.Config.HARDWARE ? t.copy(Bitmap.Config.ARGB_8888, false) : t, null, new Rect(x, at[1], x + w, at[1] + h), p); }
        int free = 84; HashSet<String> had = new HashSet<String>(); java.util.HashMap<String, Integer> n = new java.util.HashMap<String, Integer>(); for (Trace.Bit x : L) if (x.kind == Trace.WROTE || x.kind == Trace.CALL) { Integer v = n.get(x.what); n.put(x.what, v == null ? 1 : v + 1); }
        for (Trace.Bit x : L) {
            if (x.kind == Trace.PHOTO || x.kind == Trace.AT && x.at < day || (x.kind == Trace.WROTE || x.kind == Trace.CALL) && !had.add(x.what)) continue; int y = Math.max(free, y(x.at, day)); if (y > H - 14) break; boolean who = x.kind == Trace.WROTE || x.kind == Trace.CALL;
            p.setTextSize(who ? Math.min(26, 17 + 2 * n.get(x.what)) : 19); p.setColor(who ? HomeData.VIOLET : x.kind == Trace.AT ? HomeData.BLUE : x.kind == Trace.WALK ? HomeData.GREEN : HomeData.ORANGE); String s = x.kind == Trace.WALK ? String.format(java.util.Locale.UK, "%s %.1f km", x.what, x.n) : x.what; int k = p.breakText(s, true, 156, null); cv.drawText(k < s.length() ? s.substring(0, Math.max(1, k - 1)) + "\u2026" : s, 16, y + 16, p); free = y + 28;
        }
        return b;
    }
    /** seven in the morning at the top, midnight at the foot */
    static int y(long t, long day) { return 84 + (int) (Math.max(0, Math.min(1, (t - day - 7 * HOUR) / (17.0 * HOUR))) * (H - 120)); }
    /** how much went on beside each line of the sheet */
    static float[] busy(List<Trace.Bit> L, long day) {
        float[] r = new float[H]; float most = 0.001f; for (Trace.Bit x : L) { if (x.kind == Trace.AT) continue; int y = y(x.at, day); for (int i = Math.max(0, y - 90); i < Math.min(H, y + 90); i++) r[i] += Math.exp(-(i - y) * (i - y) / 2400.0); }
        for (float v : r) most = Math.max(most, v); for (int i = 0; i < H; i++) r[i] = i < 60 ? 1 : (float) Math.sqrt(r[i] / most); return r;
    }

    /** to Pictures/TN-HUD and, where Termux keeps the vault, into it; said on the main thread */
    static void save(final Context c, final Bitmap b, final long day) {
        Bg.run(new Runnable() { public void run() {
            final String name = "day_" + new java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.ROOT).format(new java.util.Date(day + 12 * HOUR)) + ".png"; android.net.Uri u = null;
            try {
                android.content.ContentValues v = new android.content.ContentValues(); v.put(android.provider.MediaStore.Images.Media.DISPLAY_NAME, name); v.put(android.provider.MediaStore.Images.Media.MIME_TYPE, "image/png"); if (android.os.Build.VERSION.SDK_INT >= 29) v.put("relative_path", "Pictures/TN-HUD");
                u = c.getContentResolver().insert(android.provider.MediaStore.Images.Media.EXTERNAL_CONTENT_URI, v); if (u != null) try (java.io.OutputStream o = c.getContentResolver().openOutputStream(u)) { b.compress(Bitmap.CompressFormat.PNG, 100, o); }
            } catch (Exception e) { Incidents.fail(c, "the day's picture", e); u = null; }
            if (u == null) { Metro.toast(c, "It could not be saved"); return; }
            if (!Vault.on(c)) { Metro.toast(c, "In Pictures/TN-HUD"); return; }
            String dir = Vault.ROOT + "/phone/pictures", cmd = "s=" + Vault.q("/sdcard/Pictures/TN-HUD/" + name) + "; mkdir -p " + Vault.q(dir) + " && cp \"$s\" " + Vault.q(dir + "/" + name) + " && " + Vault.appendCmd(Vault.ROOT, "Days.md", "## " + name.substring(4, 14) + "\n![[" + name + "]]") + " && (nohup ~/bin/obsync >/dev/null 2>&1 &)";
            try { Termux.run(c, cmd, new Termux.Result() { public void on(String out, String err, int exit, String e) { Metro.toast(c, exit == 0 ? "In the vault, phone/Days.md" : "In Pictures/TN-HUD. Termux can't read it for the vault: run termux-setup-storage there once"); } }); }
            catch (Exception e) { Incidents.fail(c, "the day's picture to the vault", e); Metro.toast(c, "In Pictures/TN-HUD"); }
        } });
    }
    static RectF fit(float w, float y) { return new RectF(0, y, w, y + w * H / W); }
}
