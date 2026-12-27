package com.tokyonight.hud.live;

import android.content.ContentUris;
import android.content.Context;
import android.content.Intent;
import android.database.Cursor;
import android.net.Uri;
import android.provider.MediaStore;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * The moment around a photo: the home's thread turns to the hour it was taken, with where you were, the event that was on, who called
 * and wrote, what played, what you paid, the walk before or after and the day's weather. Opened by sharing a photo to "TN-HUD moment",
 * by holding a picture in the search bar, or with "the moment of my last photo" to Ask. It is shown as "all about it" is (Gather), so
 * back closes it. pick is pure (JoinedTest).
 */
final class Around {
    private Around() { }
    static final String IS = "photo";
    private static final long WIDE = 90 * Trace.M;

    static boolean asked(String line) { return line.trim().toLowerCase(Locale.ROOT).matches("(?:show |what was )?(?:the )?(?:moment|hour) (?:of|around) (?:my |the )?(?:last|latest|newest) (?:photo|picture)\\??|what was around (?:my |the )?(?:last|latest) (?:photo|picture)\\??"); }

    /** what belongs to the moment: everything that touches the hour and a half either side; of messages one a person, of plays the two nearest, no photo */
    static ArrayList<Trace.Bit> pick(List<Trace.Bit> L, long at) {
        ArrayList<Trace.Bit> R = new ArrayList<Trace.Bit>(), plays = new ArrayList<Trace.Bit>(); java.util.HashSet<String> had = new java.util.HashSet<String>();
        for (Trace.Bit x : Trace.in(L, ~(Trace.PHOTO | Trace.NOTE), at - WIDE, at + WIDE)) {
            if (x.kind == Trace.PLAY) { plays.add(x); continue; }
            if (x.kind == Trace.WROTE && !had.add(x.what)) continue;
            R.add(x);
        }
        for (int k = 0; k < 2 && !plays.isEmpty(); k++) {
            Trace.Bit b = plays.get(0);
            for (Trace.Bit x : plays) if (off(x, at) < off(b, at)) b = x;
            plays.remove(b);
            R.add(b);
        }
        Trace.sort(R);
        return R;
    }
    private static long off(Trace.Bit x, long at) { return at < x.at ? x.at - at : at > x.end ? at - x.end : 0; }

    // ---------------------------------------------------------------- on the phone

    /** when a picture was taken; 0 when it doesn't say */
    static long taken(Context c, Uri u) {
        try (Cursor q = c.getContentResolver().query(u, new String[]{MediaStore.Images.Media.DATE_TAKEN}, null, null, null)) {
            if (q != null && q.moveToFirst() && q.getLong(0) > 0) return q.getLong(0);
        } catch (RuntimeException other) { android.util.Log.i("TN-HUD", "a picture from another app has no date column: " + other); }
        try (java.io.InputStream in = c.getContentResolver().openInputStream(u)) {
            android.media.ExifInterface x = new android.media.ExifInterface(in);
            return Geotag.takenAt(x.getAttribute("DateTimeOriginal"), x.getAttribute("OffsetTimeOriginal"), java.util.TimeZone.getDefault());
        } catch (Exception e) { Incidents.fail(c, "a picture's time", e); return 0; }
    }

    static Uri last(Context c) {
        try (Cursor q = c.getContentResolver().query(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, new String[]{MediaStore.Images.Media._ID}, MediaStore.Images.Media.RELATIVE_PATH + " LIKE 'DCIM/%' AND " + MediaStore.Images.Media.RELATIVE_PATH + " NOT LIKE '%Screenshots%'",
                null, MediaStore.Images.Media.DATE_TAKEN + " DESC")) {
            return q != null && q.moveToFirst() ? ContentUris.withAppendedId(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, q.getLong(0)) : null;
        } catch (RuntimeException e) { Incidents.fail(c, "the last picture", e); return null; }
    }

    /** turns the home to it; what is said when it can't */
    static String open(final Context c, Uri u) {
        long at = u == null ? 0 : taken(c, u);
        if (at <= 0) return u == null ? "No photo found." : "The picture doesn't say when it was taken.";
        final HomeData.Item e = Gather.row(new java.text.SimpleDateFormat("HH:mm", Locale.UK).format(new java.util.Date(at)), at, "photo, " + new java.text.SimpleDateFormat("EEE d MMM", Locale.UK).format(new java.util.Date(at)), new java.text.SimpleDateFormat("yyyy", Locale.UK).format(new java.util.Date(at)), 0);
        e.script = IS;
        e.own.add("open", OverThread.go(c.getApplicationContext(), new Intent(Intent.ACTION_VIEW).setDataAndType(u, "image/*").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)));
        final MetroStart ms = MetroStart.self;
        if (ms == null || !(ms.homeView instanceof HomeTimeline)) return "TN-HUD's home isn't up.";
        if (!(c instanceof HudLauncher)) c.startActivity(new Intent(c, HudLauncher.class).setAction(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        ms.view.postDelayed(new Runnable() { public void run() { if (ms.homeView instanceof HomeTimeline) ((HomeTimeline) ms.homeView).about(e); } }, c instanceof HudLauncher ? 0 : 400);
        return "The home shows the hour around it; back closes it.";
    }

    /** the rows: the photo among what was around it. Blocking */
    static ArrayList<HomeData.Item> rows(final Context c, HomeData.Item photo) {
        ArrayList<HomeData.Item> R = new ArrayList<HomeData.Item>(); final long at = photo.at; boolean placed = false;
        ArrayList<Trace.Bit> all = Trace.read(c, Trace.EVENT | Trace.CALL | Trace.WROTE | Trace.PAY | Trace.PHOTO | Trace.PLAY | Trace.WALK | Trace.AT, at - WIDE, at + WIDE);
        final double[] p = Geotag.locate(Geotag.history(c, at), at);
        for (Trace.Bit x : pick(all, at)) {
            if (!placed && x.at > at) { R.add(photo); where(c, R, p, at); placed = true; }
            R.add(row(c, x));
        }
        if (!placed) { R.add(photo); where(c, R, p, at); }
        int n = Trace.in(all, Trace.PHOTO, at - WIDE, at + WIDE).size();
        if (n > 1) R.add(Gather.row("", at + WIDE, n + " photos in these three hours", "", 0));
        String wx = Cache.get(c, "dayWx", String.valueOf(Days.day(at)));
        if (wx == null) wx = Chronicle.weather(c, Days.day(at));
        if (wx != null && !wx.isEmpty()) R.add(Gather.row("", at + WIDE, Calm.say(wx), "the day's weather at home", 0));
        return R;
    }

    private static void where(Context c, ArrayList<HomeData.Item> R, double[] p, long at) {
        if (p == null) return;
        HomeData.Item i = Gather.row("", at + 1, "where you were", "from the position log", 0);
        i.own.add("map", OverThread.go(c, new Intent(Intent.ACTION_VIEW, Uri.parse(String.format(Locale.US, "geo:%.5f,%.5f?q=%.5f,%.5f", p[0], p[1], p[0], p[1])))));
        R.add(i);
    }

    private static HomeData.Item row(final Context c, final Trace.Bit x) {
        String when = Day.hm(x.at), t = x.what, s = "";
        if (x.kind == Trace.EVENT) s = "until " + Day.hm(x.end) + (x.more.isEmpty() ? "" : ", " + x.more.replace('\n', ' '));
        else if (x.kind == Trace.CALL) s = x.more + (x.n > 0 ? ", " + People.mins((long) x.n) : "");
        else if (x.kind == Trace.WROTE) { t = x.what + " wrote"; s = x.more; }
        else if (x.kind == Trace.PAY) { t = String.format(Locale.UK, "%.2f %s", x.n, x.more.equals("EUR") ? "\u20ac" : x.more); s = x.what; }
        else if (x.kind == Trace.PLAY) s = x.more + ", playing";
        else if (x.kind == Trace.WALK) t = String.format(Locale.UK, "%s, %.1f km", x.what, x.n);
        else if (x.kind == Trace.AT) t = "at " + x.what;
        HomeData.Item i = Gather.row(when, x.at, t, s, 0);
        i.own.add("copy", new Runnable() { public void run() { Options.copy(c, (x.what + " " + x.more).trim()).run(); } });
        return i;
    }
}
