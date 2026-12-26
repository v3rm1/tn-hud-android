package com.tokyonight.hud.live;

import android.app.Activity;
import android.content.ContentValues;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.net.Uri;
import android.provider.MediaStore;
import android.view.View;

import java.io.OutputStream;
import java.util.Locale;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/**
 * One file for reporting a fault: Settings › Backup & about › Diagnostics › Save debug bundle writes
 * Downloads/tnhud-debug-<time>.zip with
 *   diagnostics.txt  the Diagnostics report, the last crash (Care), the version and Android
 *   log.txt          TN-HUD's own log (logcat for this process only, the last 3000 lines)
 *   prefs.txt        every setting's name and type; numbers and switches as they are, text only as its length, so
 *                    no message, name, place or key leaves the phone in it
 *   home.png         the home as it is drawn now (the window behind Settings), for when a screen capture comes back
 *                    black; it shows what the home shows, so look at it before sending it on
 */
final class DebugBundle {
    private DebugBundle() { }

    static void save(final Activity a, final String diag) {
        Bg.thread(new Runnable() { public void run() {
            String msg;
            try { msg = "Saved to Downloads: " + write(a, diag); }
            catch (Throwable t) { msg = "Couldn't save the bundle: " + t.getMessage(); }
            final String m = msg;
            a.runOnUiThread(new Runnable() { public void run() { Metro.toast(a, m); } });
        } }, "tnhud-debug").start();
    }

    static String write(Activity a, String diag) throws Exception {
        if (android.os.Build.VERSION.SDK_INT < 29) throw new Exception("needs Android 10");
        String name = "tnhud-debug-" + new java.text.SimpleDateFormat("yyyyMMdd-HHmm", Locale.ROOT).format(new java.util.Date()) + ".zip";
        ContentValues v = new ContentValues();
        v.put(MediaStore.MediaColumns.DISPLAY_NAME, name);
        v.put(MediaStore.MediaColumns.MIME_TYPE, "application/zip");
        Uri u = a.getContentResolver().insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, v);
        if (u == null) throw new Exception("Downloads refused the file");
        OutputStream os = a.getContentResolver().openOutputStream(u);
        ZipOutputStream z = new ZipOutputStream(os);
        try {
            SharedPreferences sp = Prefs.of(a);
            StringBuilder d = new StringBuilder(diag).append("\n\n");
            long cr = sp.getLong("crAt", 0);
            d.append("Crashes    ").append(sp.getInt("crN", 0)).append(cr == 0 ? "" : ", last " + new java.util.Date(cr) + ": " + sp.getString("crWhat", "?")).append('\n');
            d.append("Closed     ").append(Exits.told(sp)).append('\n');
            d.append("Device     ").append(android.os.Build.MODEL).append(" · Android ").append(android.os.Build.VERSION.RELEASE).append(" (API ").append(android.os.Build.VERSION.SDK_INT).append(")\n");
            d.append("Font scale ").append(a.getResources().getConfiguration().fontScale).append('\n');
            put(z, "diagnostics.txt", d.toString().getBytes("UTF-8"));
            put(z, "log.txt", log());
            put(z, "prefs.txt", prefs(sp).getBytes("UTF-8"));
            byte[] png = home();
            if (png != null) put(z, "home.png", png);
        } finally { z.close(); }
        return name;
    }

    static void put(ZipOutputStream z, String name, byte[] b) throws Exception { z.putNextEntry(new ZipEntry(name)); z.write(b); z.closeEntry(); }

    static byte[] log() {
        try {
            Process p = Runtime.getRuntime().exec(new String[]{"logcat", "-d", "-t", "3000", "--pid=" + android.os.Process.myPid()});
            java.io.ByteArrayOutputStream o = new java.io.ByteArrayOutputStream(); byte[] b = new byte[8192]; int n;
            java.io.InputStream in = p.getInputStream();
            while ((n = in.read(b)) > 0) o.write(b, 0, n);
            in.close();
            return o.toByteArray();
        } catch (Throwable t) { return ("no log: " + t).getBytes(); }
    }

    /** names and types; text as its length only */
    static String prefs(SharedPreferences sp) {
        java.util.TreeMap<String, Object> all = new java.util.TreeMap<String, Object>(sp.getAll());
        StringBuilder b = new StringBuilder();
        for (Map.Entry<String, ?> e : all.entrySet()) {
            Object o = e.getValue();
            b.append(e.getKey()).append(" = ");
            if (o instanceof Boolean || o instanceof Integer || o instanceof Long || o instanceof Float) b.append(o);
            else if (o instanceof String) b.append("<text, ").append(((String) o).length()).append(" chars>");
            else if (o instanceof java.util.Set) b.append("<set of ").append(((java.util.Set<?>) o).size()).append('>');
            else b.append("<?>");
            b.append('\n');
        }
        return b.toString();
    }

    /** the home's view drawn into a bitmap (it stays laid out behind Settings) */
    static byte[] home() {
        try {
            MetroStart ms = MetroStart.self;
            final View v = ms == null ? null : ms.view;
            if (v == null || v.getWidth() == 0 || v.getHeight() == 0) return null;
            final Bitmap bm = Bitmap.createBitmap(v.getWidth(), v.getHeight(), Bitmap.Config.ARGB_8888);
            final java.util.concurrent.CountDownLatch done = new java.util.concurrent.CountDownLatch(1);
            v.post(new Runnable() { public void run() {
                try { Canvas c = new Canvas(bm); c.drawColor(0xFF000000); v.draw(c); } catch (Throwable ignored) { }
                done.countDown();
            } });
            if (!done.await(3, java.util.concurrent.TimeUnit.SECONDS)) return null;
            java.io.ByteArrayOutputStream o = new java.io.ByteArrayOutputStream();
            bm.compress(Bitmap.CompressFormat.PNG, 100, o);
            bm.recycle();
            return o.toByteArray();
        } catch (Throwable t) { return null; }
    }
}
