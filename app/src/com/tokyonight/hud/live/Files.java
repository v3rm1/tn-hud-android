package com.tokyonight.hud.live;

import android.content.ContentUris;
import android.content.Context;
import android.content.Intent;
import android.database.Cursor;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.provider.MediaStore;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

/**
 * Files by name for the search bar, from Android's own index (MediaStore), the newest first: a few after the apps and people, all of
 * them after "file ". Without "All files access" Android shows TN-HUD only pictures, music and its own files; "file " then offers the
 * switch. Read on a worker thread, the last names kept. words(), like() and where() are pure (FilesTest).
 */
final class Files {
    private Files() { }

    static final class Found {
        final String name, mime, where;
        final long size, at;
        final Uri uri;
        Found(String name, String mime, String where, long size, long at, Uri uri) {
            this.name = name;
            this.mime = mime;
            this.where = where;
            this.size = size;
            this.at = at;
            this.uri = uri;
        }
    }

    private static final int FEW = 2, MANY = 7;
    private static final Map<String, ArrayList<Found>> known = new LinkedHashMap<String, ArrayList<Found>>(16, 0.75f, true) {
        @Override protected boolean removeEldestEntry(Map.Entry<String, ArrayList<Found>> e) { return size() > 20; }
    };
    private static String wanted; private static boolean busy;

    /** what is looked for: {name, "all" when only files are meant}, or null when it is too short for a name */
    static String[] words(String raw) {
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("(?i)^\\s*(?:files?|datei(?:en)?)\\s+(.+)$").matcher(raw); boolean all = m.find(); String s = (all ? m.group(1) : raw).trim();
        return s.length() < (all ? 2 : 3) || s.startsWith("$") || s.startsWith("=") ? null : new String[]{s, all ? "all" : null};
    }
    /** a pattern for LIKE with every word in any place after the one before; escaped with \ */
    static String like(String s) { return "%" + s.trim().replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_").replaceAll("\\s+", "%") + "%"; }
    /** the last folder of a path */
    static String where(String path) { if (path == null) return ""; String p = path.replaceAll("/+$", ""); return p.substring(p.lastIndexOf('/') + 1); }

    static boolean all() {
        try { return Build.VERSION.SDK_INT < 30 || Environment.isExternalStorageManager(); }
        catch (ArrayIndexOutOfBoundsException none) { return false; }                      // Android looks at the first storage there is, and just after a start there may be none
    }

    /** rows for what is typed; later runs when they have been read */
    static void rows(final Context c0, String raw, final Runnable later, ArrayList<Rofi.Row> out) {
        String[] w = words(raw); if (w == null) return; final Context c = c0.getApplicationContext(); final String q = w[0].toLowerCase(Locale.ROOT); ArrayList<Found> L;
        synchronized (known) {
            L = known.get(q);
            if (L == null) {
                wanted = q;
                if (!busy) { busy = true; Bg.thread(new Runnable() { public void run() { work(c, later); } }, "tnhud-files").start(); }
            }
        }
        int n = 0; java.text.SimpleDateFormat f = new java.text.SimpleDateFormat("d MMM yyyy", Locale.UK);
        if (L != null) for (Found x : L) {
            if (n++ == (w[1] != null ? MANY : FEW)) break;
            out.add(new Rofi.Row(Rofi.Row.FILE, x.name, (x.where.isEmpty() ? "" : x.where + ", ") + f.format(new java.util.Date(x.at)), null, x));
        }
        if (w[1] != null && !all()) out.add(new Rofi.Row(Rofi.Row.FILES, "let TN-HUD see every file", "Android shows it only pictures and music now", null, null));
    }
    /** the newest wish is read, not each letter on the way to it */
    private static void work(Context c, Runnable later) {
        while (true) {
            String q; synchronized (known) { q = wanted; wanted = null; if (q == null || known.containsKey(q)) { busy = false; return; } }
            ArrayList<Found> L = new ArrayList<Found>(); try { L = find(c, q); } catch (RuntimeException e) { Incidents.fail(c, "files by name", e); }
            synchronized (known) { known.put(q, L); } if (!L.isEmpty()) later.run();
        }
    }
    static void forget() { synchronized (known) { known.clear(); } }

    private static ArrayList<Found> find(Context c, String q) {
        ArrayList<Found> L = new ArrayList<Found>();
        Uri t = MediaStore.Files.getContentUri("external");
        String path = Build.VERSION.SDK_INT >= 29 ? MediaStore.MediaColumns.RELATIVE_PATH : MediaStore.MediaColumns.DATA;
        try (Cursor k = c.getContentResolver().query(t, new String[]{MediaStore.MediaColumns._ID, MediaStore.MediaColumns.DISPLAY_NAME, MediaStore.MediaColumns.MIME_TYPE, path, MediaStore.MediaColumns.SIZE, MediaStore.MediaColumns.DATE_MODIFIED},
                MediaStore.MediaColumns.DISPLAY_NAME + " LIKE ? ESCAPE '\\' AND " + MediaStore.MediaColumns.SIZE + " > 0", new String[]{like(q)}, MediaStore.MediaColumns.DATE_MODIFIED + " DESC")) {
            while (k != null && k.moveToNext() && L.size() < MANY) {
                String p = k.getString(3); if (Build.VERSION.SDK_INT < 29 && p != null) p = p.substring(0, Math.max(0, p.lastIndexOf('/')));
                if (k.getString(1) != null) L.add(new Found(k.getString(1), k.getString(2), where(p), k.getLong(4), k.getLong(5) * 1000L, ContentUris.withAppendedId(t, k.getLong(0))));
            }
        }
        return L;
    }

    static void open(Context c, Found x) { Options.go(c, new Intent(Intent.ACTION_VIEW).setDataAndType(x.uri, x.mime == null ? "*/*" : x.mime).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)); }
    static void share(Context c, Found x) {
        Intent i = new Intent(Intent.ACTION_SEND).setType(x.mime == null ? "*/*" : x.mime).putExtra(Intent.EXTRA_STREAM, x.uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION); i.setClipData(android.content.ClipData.newRawUri(x.name, x.uri));
        Options.go(c, Intent.createChooser(i, x.name).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION));
    }
    /** Android's page with the switch */
    static void allow(Context c) {
        forget(); if (Build.VERSION.SDK_INT < 30) return;
        Options.go(c, new Intent(android.provider.Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, Uri.fromParts("package", c.getPackageName(), null)));
    }
}
