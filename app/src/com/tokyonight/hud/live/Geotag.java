package com.tokyonight.hud.live;

import android.content.ContentUris;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.location.Location;
import android.net.Uri;
import android.provider.MediaStore;

import java.io.File;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.TimeZone;

/**
 * Where each camera photo was taken (pref gtOn, with the Fujifilm camera on): the X-T50 has no GPS, so its JPEGs
 * (DSCF*.JPG) that arrive in the gallery get the position from the phone's own history at the moment the shutter
 * fired, written into the photo's EXIF, so Samsung Gallery shows them on its map.
 *
 *   history   the paths (files/tracks, every 4 s while walking, running or riding) and a light log of the phone's
 *             fix (files/fixes/<day>.txt, "time lat lon altitude accuracy": a line when the fix is new and 5 minutes
 *             old or 40 m away; the last 60 days); nothing leaves the phone
 *   matching  the shutter time from DateTimeOriginal and OffsetTimeOriginal (the phone's time zone on that day when
 *             the camera wrote no offset); between two points up to 30 minutes apart the position is interpolated;
 *             two points 200 m or less apart up to 6 hours apart mean you stayed; otherwise the nearest point
 *             within 10 minutes; photos that already carry a position are left as they are
 *   writing   Android asks once per batch ("Allow TN-HUD to modify these photos?") from a notification; the RAF
 *             files are left alone
 */
final class Geotag {
    static final int NOTE_ID = 4802;
    static final long MIN = 60000L;

    static boolean on(Context c) { return Fuji.on(c) && Prefs.of(c).getBoolean("gtOn", true); }

    // ---------------------------------------------------------------- the fix log

    static long lastT; static double lastLat = Double.NaN, lastLon;
    static int prunedDay;

    static File dir(Context c) { return new File(c.getFilesDir(), "fixes"); }

    /** each minute (ShadeService): the phone's fix, when it is new and has moved or aged */
    static void log(Context c) {
        if (!on(c)) return;
        Location f = Places.fix;
        if (f == null || f.getAccuracy() > 150 || f.getTime() <= lastT) return;
        long t = f.getTime();
        if (!Double.isNaN(lastLat) && t - lastT < 5 * MIN && meters(lastLat, lastLon, f.getLatitude(), f.getLongitude()) < 40) return;
        lastT = t; lastLat = f.getLatitude(); lastLon = f.getLongitude();
        File d = dir(c); d.mkdirs();
        String line = t + " " + f.getLatitude() + " " + f.getLongitude() + " " + (f.hasAltitude() ? f.getAltitude() : Double.NaN) + " " + Math.round(f.getAccuracy()) + "\n";
        try { java.io.FileOutputStream o = new java.io.FileOutputStream(new File(d, day(t) + ".txt"), true); o.write(line.getBytes("UTF-8")); o.close(); } catch (Throwable ignored) { }
        int today = day(System.currentTimeMillis());
        if (today != prunedDay) {
            prunedDay = today;
            File[] fs = d.listFiles();
            if (fs != null) for (File x : fs) if (System.currentTimeMillis() - x.lastModified() > 60 * 86400000L) x.delete();
        }
    }

    static int day(long t) {
        java.util.Calendar k = java.util.Calendar.getInstance(); k.setTimeInMillis(t);
        return k.get(java.util.Calendar.YEAR) * 10000 + (k.get(java.util.Calendar.MONTH) + 1) * 100 + k.get(java.util.Calendar.DAY_OF_MONTH);
    }

    static double meters(double la1, double lo1, double la2, double lo2) {
        double k = Math.PI / 180, x = (lo2 - lo1) * k * Math.cos((la1 + la2) / 2 * k), y = (la2 - la1) * k;
        return Math.sqrt(x * x + y * y) * 6371000;
    }

    /** {time, lat, lon, alt} from the fix log and the paths around t, sorted by time */
    static ArrayList<double[]> history(Context c, long t) {
        ArrayList<double[]> L = new ArrayList<double[]>();
        for (int k = -1; k <= 1; k++) {
            File f = new File(dir(c), day(t + k * 86400000L) + ".txt");
            if (!f.exists()) continue;
            try {
                java.io.BufferedReader r = new java.io.BufferedReader(new java.io.FileReader(f));
                for (String l; (l = r.readLine()) != null; ) {
                    String[] x = l.split(" ");
                    if (x.length >= 4) L.add(new double[]{Long.parseLong(x[0]), Double.parseDouble(x[1]), Double.parseDouble(x[2]), Double.parseDouble(x[3])});
                }
                r.close();
            } catch (Throwable ignored) { }
        }
        for (Tracker.Track tr : Tracker.tracks(c)) {
            if (tr.end < t - 7 * 3600000L || tr.start > t + 7 * 3600000L) continue;
            L.addAll(tr.pts);
        }
        Collections.sort(L, new Comparator<double[]>() { public int compare(double[] a, double[] b) { return Double.compare(a[0], b[0]); } });
        return L;
    }

    /** where you were at t: {lat, lon, alt (NaN when unknown)}, or null (see the class comment) */
    static double[] locate(List<double[]> pts, long t) {
        double[] b = null, a = null;
        for (double[] p : pts) {
            if (p[0] <= t) b = p;
            else { a = p; break; }
        }
        if (b != null && a != null) {
            double gap = a[0] - b[0];
            if (gap <= 30 * MIN) {
                double k = gap <= 0 ? 0 : (t - b[0]) / gap;
                double alt = Double.isNaN(b[3]) ? a[3] : Double.isNaN(a[3]) ? b[3] : b[3] + k * (a[3] - b[3]);
                return new double[]{b[1] + k * (a[1] - b[1]), b[2] + k * (a[2] - b[2]), alt};
            }
            if (gap <= 6 * 60 * MIN && meters(b[1], b[2], a[1], a[2]) <= 200) return new double[]{b[1], b[2], b[3]};
        }
        double[] n = null;
        if (b != null && t - b[0] <= 10 * MIN) n = b;
        if (a != null && a[0] - t <= 10 * MIN && (n == null || a[0] - t < t - n[0])) n = a;
        return n == null ? null : new double[]{n[1], n[2], n[3]};
    }

    /** the shutter time in ms from EXIF "yyyy:MM:dd HH:mm:ss" and "+01:00" (or the zone's offset then); -1 if unreadable */
    static long takenAt(String dt, String off, TimeZone tz) {
        if (dt == null || dt.trim().length() < 19) return -1;
        try {
            SimpleDateFormat f = new SimpleDateFormat("yyyy:MM:dd HH:mm:ss", Locale.US);
            f.setTimeZone(TimeZone.getTimeZone("UTC"));
            long local = f.parse(dt.trim().substring(0, 19)).getTime();
            if (off != null && off.trim().matches("[+-]\\d\\d:\\d\\d")) {
                String o = off.trim();
                int m = Integer.parseInt(o.substring(1, 3)) * 60 + Integer.parseInt(o.substring(4, 6));
                return local - (o.charAt(0) == '-' ? -m : m) * MIN;
            }
            return local - tz.getOffset(local - tz.getRawOffset());
        } catch (Throwable t) { return -1; }
    }

    /** a degree value as an EXIF rational triple: "49/1,29/1,12345/1000" */
    static String dms(double v) {
        v = Math.abs(v);
        int d = (int) Math.floor(v); double mf = (v - d) * 60; int m = (int) Math.floor(mf);
        long s = Math.round((mf - m) * 60 * 1000);
        if (s >= 60000) { s -= 60000; m++; }
        if (m >= 60) { m -= 60; d++; }
        return d + "/1," + m + "/1," + s + "/1000";
    }

    // ---------------------------------------------------------------- the photos

    static Uri uri(long id) { return ContentUris.withAppendedId(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, id); }

    static android.media.ExifInterface exif(Context c, Uri u) throws Exception {
        java.io.InputStream in = c.getContentResolver().openInputStream(u);
        try { return (android.media.ExifInterface) android.media.ExifInterface.class.getConstructor(java.io.InputStream.class).newInstance(in); }
        finally { if (in != null) in.close(); }
    }

    /** every 15 minutes (AlertJob): new camera JPEGs without a position get one from the history; asks to write them */
    static void scan(Context c) {
        if (!on(c)) return;
        SharedPreferences p = Prefs.of(c);
        long now = System.currentTimeMillis() / 1000;
        long since = p.getLong("gtSince", now - 30 * 86400L), newest = since;
        StringBuilder pend = new StringBuilder(p.getString("gtPend", ""));
        int found = 0;
        Cursor q = null;
        try {
            q = c.getContentResolver().query(MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                    new String[]{MediaStore.MediaColumns._ID, MediaStore.MediaColumns.DATE_ADDED},
                    MediaStore.MediaColumns.DISPLAY_NAME + " LIKE 'DSCF%' AND " + MediaStore.MediaColumns.MIME_TYPE + "='image/jpeg' AND "
                            + MediaStore.MediaColumns.DATE_ADDED + ">?",
                    new String[]{String.valueOf(since)}, MediaStore.MediaColumns.DATE_ADDED + " ASC");
            while (q != null && q.moveToNext()) {
                long id = q.getLong(0); newest = Math.max(newest, q.getLong(1));
                try {
                    android.media.ExifInterface x = exif(c, uri(id));
                    if (x.getLatLong(new float[2])) continue;
                    long t = takenAt(x.getAttribute("DateTimeOriginal"), x.getAttribute("OffsetTimeOriginal"), TimeZone.getDefault());
                    if (t < 0) continue;
                    double[] at = locate(history(c, t), t);
                    if (at == null) continue;
                    pend.append(id).append(' ').append(at[0]).append(' ').append(at[1]).append(' ').append(at[2]).append(';');
                    found++;
                } catch (Throwable ignored) { }
            }
        } catch (Throwable ignored) { }
        finally { if (q != null) q.close(); }
        p.edit().putLong("gtSince", newest).putString("gtPend", pend.toString()).apply();
        String[] all = pending(c);
        if (found > 0 && all.length > 0) {
            Intent i = new Intent(c, GeotagAct.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            Alerts.notify(c, NOTE_ID, "Where " + all.length + " " + Fuji.modelName(c) + (all.length == 1 ? " photo was" : " photos were") + " taken",
                    "From your paths and the phone's position at each shutter time; tap to write it into the photos (Samsung Gallery's map)", i);
        }
    }

    static String[] pending(Context c) {
        String s = Prefs.of(c).getString("gtPend", "");
        return s.isEmpty() ? new String[0] : s.split(";");
    }

    /** writes the pending positions (after Android's consent); returns how many photos got one */
    static int write(Context c) {
        int n = 0;
        StringBuilder left = new StringBuilder();
        for (String e : pending(c)) {
            String[] x = e.trim().split(" ");
            if (x.length < 4) continue;
            try {
                long id = Long.parseLong(x[0]);
                double lat = Double.parseDouble(x[1]), lon = Double.parseDouble(x[2]), alt = Double.parseDouble(x[3]);
                if (put(c, uri(id), lat, lon, alt)) n++;
            } catch (SecurityException se) { left.append(e).append(';'); }
            catch (Throwable ignored) { }                            // gone or unreadable: dropped
        }
        Prefs.of(c).edit().putString("gtPend", left.toString()).apply();
        return n;
    }

    static boolean put(Context c, Uri u, double lat, double lon, double alt) throws Exception {
        android.os.ParcelFileDescriptor fd = c.getContentResolver().openFileDescriptor(u, "rw");
        if (fd == null) return false;
        try {
            android.media.ExifInterface x = (android.media.ExifInterface) android.media.ExifInterface.class
                    .getConstructor(java.io.FileDescriptor.class).newInstance(fd.getFileDescriptor());
            if (x.getLatLong(new float[2])) return false;
            x.setAttribute(android.media.ExifInterface.TAG_GPS_LATITUDE, dms(lat));
            x.setAttribute(android.media.ExifInterface.TAG_GPS_LATITUDE_REF, lat >= 0 ? "N" : "S");
            x.setAttribute(android.media.ExifInterface.TAG_GPS_LONGITUDE, dms(lon));
            x.setAttribute(android.media.ExifInterface.TAG_GPS_LONGITUDE_REF, lon >= 0 ? "E" : "W");
            if (!Double.isNaN(alt)) {
                x.setAttribute(android.media.ExifInterface.TAG_GPS_ALTITUDE, Math.round(Math.abs(alt) * 10) + "/10");
                x.setAttribute(android.media.ExifInterface.TAG_GPS_ALTITUDE_REF, alt >= 0 ? "0" : "1");
            }
            x.saveAttributes();
            return true;
        } finally { fd.close(); }
    }
}
