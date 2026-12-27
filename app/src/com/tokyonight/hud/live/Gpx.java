package com.tokyonight.hud.live;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.provider.OpenableColumns;

import java.io.File;
import java.io.FileNotFoundException;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.Locale;
import java.util.TimeZone;

/**
 * Recorded paths as GPX 1.1 files, shared to Strava, Komoot, Google Fit or anything that takes a file. The files are
 * written to cache/out and served by this provider (not exported; the share grants read access to the one file), as are the
 * pieces of the screen taken with Region and a routine for Samsung's app (Routine).
 */
public final class Gpx extends ContentProvider {
    static final String AUTH = "com.tokyonight.hud.live.gpx", DIR = "out";

    static Uri uri(File f) { return Uri.parse("content://" + AUTH + "/" + Uri.encode(f.getName())); }

    /** writes the paths as one GPX file (one track each) and opens the share sheet */
    static void share(Context c, ArrayList<Tracker.Track> L, String name) {
        if (L.isEmpty()) { Metro.toast(c, "No paths to share"); return; }
        try {
            File d = new File(c.getCacheDir(), DIR); d.mkdirs();
            File[] old = d.listFiles(); if (old != null) for (File o : old) if (o.getName().endsWith(".gpx")) o.delete();
            File f = new File(d, name + ".gpx");
            SimpleDateFormat iso = new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US); iso.setTimeZone(TimeZone.getTimeZone("UTC"));
            StringBuilder b = new StringBuilder();
            b.append("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n<gpx version=\"1.1\" creator=\"TN-HUD\" xmlns=\"http://www.topografix.com/GPX/1/1\">\n");
            b.append("  <metadata><time>").append(iso.format(new Date(L.get(L.size() - 1).start))).append("</time></metadata>\n");
            for (int i = L.size() - 1; i >= 0; i--) {                 // oldest first
                Tracker.Track t = L.get(i);
                b.append("  <trk><name>").append(esc(t.kind + " " + new SimpleDateFormat("d MMM HH:mm", Locale.getDefault()).format(new Date(t.start))))
                        .append("</name><type>").append(esc(t.kind.toLowerCase(Locale.ROOT))).append("</type><trkseg>\n");
                for (double[] q : t.pts) {
                    b.append(String.format(Locale.US, "    <trkpt lat=\"%.6f\" lon=\"%.6f\">", q[1], q[2]));
                    if (q.length > 3 && !Double.isNaN(q[3])) b.append(String.format(Locale.US, "<ele>%.1f</ele>", q[3]));
                    b.append("<time>").append(iso.format(new Date((long) q[0]))).append("</time></trkpt>\n");
                }
                b.append("  </trkseg></trk>\n");
            }
            b.append("</gpx>\n");
            Disk.write(f, b.toString());
            Uri u = uri(f);
            Intent i = new Intent(Intent.ACTION_SEND).setType("application/gpx+xml").putExtra(Intent.EXTRA_STREAM, u)
                    .putExtra(Intent.EXTRA_SUBJECT, name).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            i.setClipData(android.content.ClipData.newRawUri(name, u));
            c.startActivity(Intent.createChooser(i, "Share " + name).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_GRANT_READ_URI_PERMISSION));
        } catch (Throwable e) { Metro.toast(c, "Couldn't write the GPX file"); }
    }

    static String esc(String s) { return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;"); }

    File file(Uri u) throws FileNotFoundException {
        String n = u.getLastPathSegment();
        if (n == null || n.contains("/") || n.contains("..")) throw new FileNotFoundException();
        File f = new File(new File(getContext().getCacheDir(), DIR), n);
        if (!f.exists()) throw new FileNotFoundException();
        return f;
    }

    @Override public boolean onCreate() { return true; }
    @Override public String getType(Uri u) { return String.valueOf(u.getLastPathSegment()).endsWith(".png") ? "image/png" : String.valueOf(u.getLastPathSegment()).endsWith(".rtn") ? Routine.TYPE : "application/gpx+xml"; }
    @Override public ParcelFileDescriptor openFile(Uri u, String mode) throws FileNotFoundException {
        return ParcelFileDescriptor.open(file(u), ParcelFileDescriptor.MODE_READ_ONLY);
    }
    @Override public Cursor query(Uri u, String[] proj, String sel, String[] args, String sort) {
        try {
            File f = file(u);
            MatrixCursor m = new MatrixCursor(new String[]{OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE});
            m.addRow(new Object[]{f.getName(), f.length()});
            return m;
        } catch (FileNotFoundException e) { return null; }
    }
    @Override public Uri insert(Uri u, ContentValues v) { return null; }
    @Override public int delete(Uri u, String s, String[] a) { return 0; }
    @Override public int update(Uri u, ContentValues v, String s, String[] a) { return 0; }
}
