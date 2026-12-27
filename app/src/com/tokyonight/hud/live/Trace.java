package com.tokyonight.hud.live;

import android.app.usage.UsageEvents;
import android.app.usage.UsageStatsManager;
import android.content.ContentUris;
import android.content.Context;
import android.database.Cursor;
import android.net.Uri;
import android.provider.CalendarContract;
import android.provider.CallLog;
import android.provider.MediaStore;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;

/**
 * One timeline of everything the phone keeps with a time: events, calls, messages, payments, photos, plays, walks and the places you
 * were at, each a stretch with a kind, read for a span of days from where it is kept already. Nothing is copied or stored by it. What
 * joins them is built on this: questions across sources (Joined), what an evening costs (Toll), days like today (Alike), what started a
 * long scroll (Pulled), settings tried on the past (Hindsight) and the hour around a photo (Around). All reading is blocking.
 */
final class Trace {
    private Trace() { }

    static final int EVENT = 1, CALL = 2, WROTE = 4, PAY = 8, PHOTO = 16, PLAY = 32, WALK = 64, AT = 128, NOTE = 256;
    static final long M = 60000L, H = 3600000L, D = 86400000L;

    /** what: the title, the name, the shop, the track, the place; more: where, which app, the text; n: euros, kilometres or seconds */
    static final class Bit {
        int kind; long at, end, id; String what = "", more = ""; double n;
        Bit(int kind, long at, long end, String what, String more) { this.kind = kind; this.at = at; this.end = Math.max(at, end); this.what = what == null ? "" : what; this.more = more == null ? "" : more; }
    }

    // ---------------------------------------------------------------- pure

    /** those of some kinds that touch a span, in order of time */
    static ArrayList<Bit> in(List<Bit> L, int kinds, long a, long b) {
        ArrayList<Bit> R = new ArrayList<Bit>();
        for (Bit x : L) if ((x.kind & kinds) != 0 && x.at <= b && x.end >= a) R.add(x);
        return R;
    }

    static void sort(List<Bit> L) {
        Collections.sort(L, new Comparator<Bit>() { public int compare(Bit x, Bit y) { return Long.compare(x.at, y.at); } });
    }

    /** the place log ("minute|place|..." at each change) as stays; an unnamed place is no stay */
    static ArrayList<Bit> stays(String log, long now) {
        ArrayList<Bit> R = new ArrayList<Bit>();
        Bit open = null;
        for (String l : log.split("\n")) {
            String[] f = l.split("\\|", -1);
            if (f.length < 2 || !f[0].matches("\\d+")) continue;
            long at = Long.parseLong(f[0]) * M;
            if (open != null) open.end = at;
            open = f[1].isEmpty() ? null : new Bit(AT, at, now, f[1], "");
            if (open != null) R.add(open);
        }
        return R;
    }

    /** when you were back within 200 m of a point, having been away from it at or after a time; 0 when the fixes don't say */
    static long back(List<double[]> fixes, double la, double lo, long after, long until) {
        boolean out = false;
        for (double[] f : fixes) {
            if (f[0] < after - 90 * M || f[0] > until) continue;
            boolean there = Geotag.meters(la, lo, f[1], f[2]) <= 200;
            if (!there) out = true;
            else if (out && f[0] >= after) return (long) f[0];
        }
        return 0;
    }

    /** the stretches of 20 minutes or more spent over 300 m from a point; fixes in order, a gap of three hours ends one */
    static ArrayList<long[]> away(List<double[]> fixes, double la, double lo) {
        ArrayList<long[]> R = new ArrayList<long[]>();
        long from = 0, last = 0;
        for (double[] f : fixes) {
            boolean out = Geotag.meters(la, lo, f[1], f[2]) > 300;
            if (from > 0 && (!out || f[0] - last > 3 * H)) { if (last - from >= 20 * M) R.add(new long[]{from, last}); from = 0; }
            if (out) { if (from == 0) from = (long) f[0]; last = (long) f[0]; }
        }
        if (from > 0 && last - from >= 20 * M) R.add(new long[]{from, last});
        return R;
    }

    static double median(List<Double> v) {
        if (v.isEmpty()) return Double.NaN;
        ArrayList<Double> s = new ArrayList<Double>(v); Collections.sort(s); int n = s.size();
        return n % 2 == 1 ? s.get(n / 2) : (s.get(n / 2 - 1) + s.get(n / 2)) / 2;
    }

    /** minutes after midnight, running on past 24 h, as a clock time */
    static String clock(double min) { int m = (int) Math.round(min); return String.format(Locale.UK, "%d:%02d", m / 60 % 24, m % 60); }

    // ---------------------------------------------------------------- on the phone

    /** everything of these kinds between two times, in order */
    static ArrayList<Bit> read(Context c, int kinds, long a, long b) {
        ArrayList<Bit> L = new ArrayList<Bit>(); long now = System.currentTimeMillis();
        if ((kinds & EVENT) != 0) events(c, L, a, b);
        if ((kinds & CALL) != 0) calls(c, L, a, b);
        if ((kinds & (WROTE | NOTE)) != 0) notes(c, L, kinds, a, b);
        if ((kinds & PAY) != 0) pays(c, L, a, b);
        if ((kinds & PHOTO) != 0) photos(c, L, a, b);
        if ((kinds & PLAY) != 0) for (String[] p : Plays.all(c)) {
            long end = Long.parseLong(p[0]);
            if (end >= a && end - Long.parseLong(p[6]) <= b) L.add(new Bit(PLAY, end - Long.parseLong(p[6]), end, p[3], p[2]));
        }
        if ((kinds & WALK) != 0) for (Tracker.Track t : Tracker.tracks(c)) if (t.end >= a && t.start <= b) {
            Bit x = new Bit(WALK, t.start, t.end, t.kind.toLowerCase(Locale.ROOT), "");
            x.n = t.km;
            L.add(x);
        }
        if ((kinds & AT) != 0) L.addAll(in(stays(Prefs.str(c, "plLog", ""), now), AT, a, b));
        sort(L);
        return L;
    }

    private static void events(Context c, ArrayList<Bit> L, long a, long b) {
        if (c.checkSelfPermission("android.permission.READ_CALENDAR") != 0) return;
        Uri.Builder u = CalendarContract.Instances.CONTENT_URI.buildUpon();
        ContentUris.appendId(u, a);
        ContentUris.appendId(u, b);
        HashSet<String> had = new HashSet<String>();                    // the same event in two calendars
        try (Cursor q = c.getContentResolver().query(u.build(), new String[]{CalendarContract.Instances.EVENT_ID, CalendarContract.Instances.TITLE, CalendarContract.Instances.BEGIN, CalendarContract.Instances.END,
                CalendarContract.Instances.EVENT_LOCATION}, CalendarContract.Instances.ALL_DAY + "=0", null, CalendarContract.Instances.BEGIN)) {
            while (q != null && q.moveToNext()) {
                if (q.getString(1) == null || !had.add(q.getString(1) + q.getLong(2))) continue;
                Bit x = new Bit(EVENT, q.getLong(2), q.getLong(3), q.getString(1).trim(), q.getString(4));
                x.id = q.getLong(0);
                L.add(x);
            }
        } catch (RuntimeException e) { Incidents.fail(c, "trace events", e); }
    }

    private static void calls(Context c, ArrayList<Bit> L, long a, long b) {
        if (c.checkSelfPermission("android.permission.READ_CALL_LOG") != 0) return;
        try (Cursor q = c.getContentResolver().query(CallLog.Calls.CONTENT_URI, new String[]{CallLog.Calls.CACHED_NAME, CallLog.Calls.NUMBER, CallLog.Calls.DATE, CallLog.Calls.DURATION, CallLog.Calls.TYPE},
                CallLog.Calls.DATE + ">=? AND " + CallLog.Calls.DATE + "<=?", new String[]{String.valueOf(a), String.valueOf(b)}, CallLog.Calls.DATE)) {
            while (q != null && q.moveToNext()) {
                String who = q.getString(0) == null || q.getString(0).isEmpty() ? q.getString(1) : q.getString(0);
                if (who == null) continue;
                int t = q.getInt(4); long s = q.getLong(3);
                Bit x = new Bit(CALL, q.getLong(2), q.getLong(2) + s * 1000L, who, t == CallLog.Calls.OUTGOING_TYPE ? "you called" : t == CallLog.Calls.INCOMING_TYPE ? "called you" : "missed");
                x.n = s;
                L.add(x);
            }
        } catch (RuntimeException e) { Incidents.fail(c, "trace calls", e); }
    }

    /** notifications: from someone who writes to you a message, else a note */
    private static void notes(Context c, ArrayList<Bit> L, int kinds, long a, long b) {
        HashSet<String> people = new HashSet<String>();
        synchronized (People.class) { for (String k : People.msgs(c).keySet()) people.add(k.substring(0, Math.max(0, k.indexOf('\u0001'))).toLowerCase(Locale.ROOT)); }
        for (String[] n : NoteLog.since(c, a)) {
            long t = Long.parseLong(n[0]);
            if (t > b) continue;
            String who = People.sender(n[2]);
            boolean wrote = who != null && people.contains(who.toLowerCase(Locale.ROOT));
            if ((kinds & (wrote ? WROTE : NOTE)) == 0) continue;
            L.add(wrote ? new Bit(WROTE, t, t, who, n[1]) : new Bit(NOTE, t, t, n[2], n[1] + ": " + n[3]));
        }
    }

    /** payments: what Money and Spend read from notifications, once where both have it */
    private static void pays(Context c, ArrayList<Bit> L, long a, long b) {
        ArrayList<Bit> P = new ArrayList<Bit>();
        for (Money.Pay p : Money.all(c)) if (p.at >= a && p.at <= b) { Bit x = new Bit(PAY, p.at, p.at, p.shop, "EUR"); x.n = p.eur; P.add(x); }
        int first = P.size();
        for (String[] f : Spend.log(c)) {
            long at = Long.parseLong(f[0]); double n = Long.parseLong(f[1]) / 100.0;
            if (at < a || at > b) continue;
            boolean had = false;
            for (int i = 0; i < first; i++) had |= Math.abs(P.get(i).at - at) < 10 * M && Math.abs(P.get(i).n - n) < 0.005;
            if (had) continue;
            Bit x = new Bit(PAY, at, at, f[3], f[2]);
            x.n = n;
            P.add(x);
        }
        L.addAll(P);
    }

    private static void photos(Context c, ArrayList<Bit> L, long a, long b) {
        if (c.checkSelfPermission(android.os.Build.VERSION.SDK_INT >= 33 ? "android.permission.READ_MEDIA_IMAGES" : "android.permission.READ_EXTERNAL_STORAGE") != 0) return;
        try (Cursor q = c.getContentResolver().query(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, new String[]{MediaStore.Images.Media._ID, MediaStore.Images.Media.DATE_TAKEN},
                MediaStore.Images.Media.DATE_TAKEN + ">=? AND " + MediaStore.Images.Media.DATE_TAKEN + "<=?", new String[]{String.valueOf(a), String.valueOf(b)}, MediaStore.Images.Media.DATE_TAKEN)) {
            while (q != null && q.moveToNext()) { Bit x = new Bit(PHOTO, q.getLong(1), q.getLong(1), "photo", ""); x.id = q.getLong(0); L.add(x); }
        } catch (RuntimeException e) { Incidents.fail(c, "trace photos", e); }
    }

    /** the position log of one day and the night after it, until noon: {time, lat, lon}; empty where none is kept */
    static ArrayList<double[]> fixes(Context c, long dayStart) {
        ArrayList<double[]> L = new ArrayList<double[]>();
        for (int k = 0; k < 2; k++) {
            File f = new File(Geotag.dir(c), Geotag.day(dayStart + 12 * H + k * D) + ".txt");
            if (!f.exists()) continue;
            try {
                for (String l : Disk.text(f).split("\n")) {
                    String[] x = l.split(" ");
                    if (x.length < 3) continue;
                    double t = Double.parseDouble(x[0]);
                    if (t >= dayStart && t < dayStart + 36 * H) L.add(new double[]{t, Double.parseDouble(x[1]), Double.parseDouble(x[2])});
                }
            } catch (IOException e) { Incidents.fail(c, "trace fixes", e); } catch (NumberFormatException e) { Incidents.fail(c, "trace fixes", e); }
        }
        return L;
    }

    /** an app in front */
    static final class Use { String pkg; long at, end; Use(String pkg, long at, long end) { this.pkg = pkg; this.at = at; this.end = end; } }

    /** the apps in front between two times, in order, without the home and the system; the screen going off ends one */
    static ArrayList<Use> uses(Context c, long a, long b) {
        ArrayList<Use> L = new ArrayList<Use>();
        UsageStatsManager um = (UsageStatsManager) c.getSystemService(Context.USAGE_STATS_SERVICE);
        UsageEvents ev = um == null ? null : um.queryEvents(a, b);
        if (ev == null) return L;
        UsageEvents.Event e = new UsageEvents.Event(); Use on = null;
        while (ev.hasNextEvent()) {
            ev.getNextEvent(e);
            int t = e.getEventType(); String p = e.getPackageName(); long at = e.getTimeStamp();
            boolean front = t == 1, off = t == 16 || t == 17 || t == 2 && on != null && on.pkg.equals(p);        // 1 to the front, 2 to the back, 16 the screen off, 17 the lock shown
            if (front && on != null && on.pkg.equals(p)) continue;
            if ((front || off) && on != null) { on.end = at; if (at - on.at >= 1000) L.add(on); on = null; }
            if (front && !p.equals(c.getPackageName()) && !p.equals("android") && !p.contains("launcher") && !p.contains("systemui") && !p.contains("inputmethod") && !p.contains("honeyboard")) on = new Use(p, at, at);
        }
        if (on != null) { on.end = b; L.add(on); }
        return L;
    }

    static String label(Context c, String pkg) { return PlugIn.label(c, pkg); }

    // ---------------------------------------------------------------- answers that take a moment

    interface Work { String run() throws Exception; }

    /** works something out and says it; asked on the main thread it does so on one of its own */
    static void later(final Context c, final Extra.Out o, final Work w) {
        if (android.os.Looper.myLooper() != android.os.Looper.getMainLooper()) { o.text(work(c, w)); return; }
        o.text("Looking\u2026");
        final android.os.Handler h = new android.os.Handler(android.os.Looper.getMainLooper());
        Bg.thread(new Runnable() { public void run() {
            final String said = work(c, w);
            h.post(new Runnable() { public void run() { o.text(said); } });
        } }, "tnhud-trace").start();
    }

    private static String work(Context c, Work w) {
        try { return w.run(); } catch (Exception e) { Incidents.fail(c, "trace answer", e); return "That failed: " + e.getClass().getSimpleName(); }
    }
}
