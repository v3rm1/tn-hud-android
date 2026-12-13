package com.tokyonight.hud.live;

import android.content.ContentUris;
import android.content.Context;
import android.content.Intent;
import android.database.Cursor;
import android.net.Uri;
import android.os.Build;
import android.provider.MediaStore;

import java.util.ArrayList;
import java.util.Locale;

/**
 * Recent Downloads & Screenshots quick bridge ("dl" / "dl <q>" in terminal dock & Rofi search):
 * lists the 5 newest files with human sizes, opens them directly or jumps to Samsung My Files.
 */
final class Downloads {
    private Downloads() { }

    static final class Entry {
        final String name, mime; final long size, modified; final Uri uri;
        Entry(String name, String mime, long size, long modified, Uri uri) {
            this.name = name; this.mime = mime; this.size = size; this.modified = modified; this.uri = uri;
        }
    }

    static ArrayList<Entry> recent(Context c, String query, int max) {
        ArrayList<Entry> out = new ArrayList<Entry>();
        String q = query == null ? "" : query.trim().toLowerCase(Locale.ROOT);
        if (Build.VERSION.SDK_INT >= 29) {
            queryStore(c, MediaStore.Downloads.EXTERNAL_CONTENT_URI, q, max, out);
        }
        if (out.size() < max) {
            queryStore(c, MediaStore.Images.Media.EXTERNAL_CONTENT_URI, q.isEmpty() ? "screenshot" : q, max - out.size(), out);
        }
        return out;
    }

    static void queryStore(Context c, Uri table, String q, int limit, ArrayList<Entry> out) {
        try {
            String[] cols = {MediaStore.MediaColumns._ID, MediaStore.MediaColumns.DISPLAY_NAME, MediaStore.MediaColumns.MIME_TYPE, MediaStore.MediaColumns.SIZE, MediaStore.MediaColumns.DATE_MODIFIED};
            Cursor cur = c.getContentResolver().query(table, cols, null, null, MediaStore.MediaColumns.DATE_MODIFIED + " DESC");
            if (cur == null) return;
            try {
                while (cur.moveToNext() && out.size() < limit) {
                    String name = cur.getString(1);
                    if (name == null) continue;
                    if (!q.isEmpty() && !name.toLowerCase(Locale.ROOT).contains(q)) continue;
                    Uri u = ContentUris.withAppendedId(table, cur.getLong(0));
                    out.add(new Entry(name, cur.getString(2), cur.getLong(3), cur.getLong(4) * 1000L, u));
                }
            } finally { cur.close(); }
        } catch (Throwable ignored) { }
    }

    static String humanSize(long b) {
        if (b >= 1024L * 1024L) return String.format(Locale.US, "%.1f MB", b / (1024.0 * 1024.0));
        if (b >= 1024L) return String.format(Locale.US, "%.0f KB", b / 1024.0);
        return b + " B";
    }

    static String dockSummary(Context c, String q) {
        ArrayList<Entry> L = recent(c, q, 5);
        if (L.isEmpty()) return q == null || q.isEmpty() ? "No recent downloads found." : "No downloads matching " + q;
        StringBuilder b = new StringBuilder();
        for (Entry e : L) {
            if (b.length() > 0) b.append('\n');
            b.append(e.name).append("  ").append(humanSize(e.size));
        }
        return b.toString();
    }

    static void open(Context c, Entry e) {
        if (e == null) return;
        try {
            Intent i = new Intent(Intent.ACTION_VIEW).setDataAndType(e.uri, e.mime == null ? "*/*" : e.mime)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_GRANT_READ_URI_PERMISSION);
            c.startActivity(i);
        } catch (Throwable t) { openMyFiles(c); }
    }

    static void openMyFiles(Context c) {
        try {
            Intent i = c.getPackageManager().getLaunchIntentForPackage("com.sec.android.app.myfiles");
            if (i != null) { i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK); c.startActivity(i); return; }
        } catch (Throwable ignored) { }
        try { c.startActivity(new Intent(android.app.DownloadManager.ACTION_VIEW_DOWNLOADS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); }
        catch (Throwable ignored) { }
    }
}
