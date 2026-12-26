package com.tokyonight.hud.live;

import android.content.Context;

import java.io.File;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Locale;
import java.util.Map;

/**
 * Rewind: what you play, logged on the phone (files/plays.tsv, never sent), for stats any day (RewindAct) and for
 * bringing back what you haven't heard in a while.
 *
 *   a play     the track TN-HUD Link reports (any player, Samsung Music too) counted once it played for half its
 *              length or 4 minutes, whichever comes first; tracks under 30 s or over 15 min (podcasts, mixes) and
 *              those without an artist aren't music here. Time playing is summed between Link's pushes, so pauses
 *              don't count.
 *   rediscover albums in the library played 5 times or more and not for 6 months; while the log is younger than
 *              that, albums not heard since the log began (once it is 30 days old). One a week, Friday from 18:00,
 *              as a notification that plays it (pref rwOn).
 */
final class Plays {
    private Plays() { }
    static final int NOTE_ID = 4832;

    static String curKey, curPkg, curArtist, curTitle, curAlbum;
    static long curDur, playedMs, lastAt;
    static int lastState;

    static File file(Context c) { return new File(c.getFilesDir(), "plays.tsv"); }

    /** LinkRx, after each push */
    static synchronized void onLink(Context c) {
        if (!Prefs.of(c).getBoolean("rwOn", true)) return;
        long now = System.currentTimeMillis();
        if (lastState == 3 && lastAt > 0) playedMs += Math.min(now - lastAt, 20 * 60000L);
        lastAt = now;
        String title = Link.live() ? Link.mTitle : null;
        String key = title == null ? null : Link.mPkg + "\u0001" + Link.mArtist + "\u0001" + title;
        if (key == null || !key.equals(curKey)) {
            finish(c);
            curKey = key; curPkg = Link.mPkg; curArtist = Link.mArtist; curTitle = title; curAlbum = Link.mAlbum; curDur = Link.mDur; playedMs = 0;
            if (title != null) Ctl.event("song:" + CtlDo.song());
        }
        lastState = title == null ? 0 : Link.mState;
    }

    static boolean counts(long dur, long played, String artist) {
        if (artist == null || artist.trim().isEmpty() || dur < 30000 || dur > 15 * 60000L) return false;
        return played >= Math.min(dur / 2, 4 * 60000L);
    }

    static void finish(Context c) {
        if (curKey == null || !counts(curDur, playedMs, curArtist)) return;
        String ln = System.currentTimeMillis() + "\t" + clean(curPkg) + "\t" + clean(curArtist) + "\t" + clean(curTitle) + "\t" + clean(curAlbum) + "\t" + curDur + "\t" + playedMs + "\n";
        try { java.io.FileOutputStream o = new java.io.FileOutputStream(file(c), true); o.write(ln.getBytes("UTF-8")); o.close(); } catch (Throwable e) { Incidents.fail(c, "Plays write", e); }
        curKey = null;
    }

    static String clean(String s) { return s == null ? "" : s.replace('\t', ' ').replace('\n', ' ').trim(); }

    /** {ms, pkg, artist, title, album, dur, played} oldest first */
    static ArrayList<String[]> all(Context c) {
        ArrayList<String[]> out = new ArrayList<String[]>();
        File f = file(c);
        if (!f.exists()) return out;
        try { for (String ln : Disk.text(f).split("\n")) { String[] x = ln.split("\t", -1); if (x.length >= 7) out.add(x); } } catch (Throwable ignored) { }
        return out;
    }

    // ---------------------------------------------------------------- stats
    static final class Stats {
        int plays; long ms;
        final ArrayList<Object[]> artists = new ArrayList<Object[]>(), albums = new ArrayList<Object[]>(), tracks = new ArrayList<Object[]>();   // {name, count}
        final int[] hours = new int[24];
        final ArrayList<String> newArtists = new ArrayList<String>();
        final ArrayList<Object[]> rising = new ArrayList<Object[]>();     // {artist, rank now, rank before (0 = not in it)}
    }

    /** stats of [from, to); before is the same length just before, for what is new and what rose */
    static Stats stats(ArrayList<String[]> P, long from, long to) {
        Stats s = new Stats();
        HashMap<String, Integer> ar = new HashMap<String, Integer>(), al = new HashMap<String, Integer>(), tr = new HashMap<String, Integer>(), before = new HashMap<String, Integer>();
        HashSet<String> seenBefore = new HashSet<String>();
        long len = to - from;
        Calendar k = Calendar.getInstance();
        for (String[] p : P) {
            long t = Long.parseLong(p[0]);
            if (t < from) {
                seenBefore.add(p[2].toLowerCase(Locale.ROOT));
                if (t >= from - len) inc(before, p[2]);
                continue;
            }
            if (t >= to) continue;
            s.plays++; s.ms += Long.parseLong(p[6]);
            inc(ar, p[2]);
            if (!p[4].isEmpty()) inc(al, p[4] + "\u0001" + p[2]);
            inc(tr, p[3] + "\u0001" + p[2]);
            k.setTimeInMillis(t); s.hours[k.get(Calendar.HOUR_OF_DAY)]++;
        }
        top(ar, s.artists); top(al, s.albums); top(tr, s.tracks);
        for (Object[] a : s.artists) if (!seenBefore.contains(((String) a[0]).toLowerCase(Locale.ROOT)) && !P.isEmpty() && Long.parseLong(P.get(0)[0]) < from) s.newArtists.add((String) a[0]);
        ArrayList<Object[]> bt = new ArrayList<Object[]>(); top(before, bt);
        HashMap<String, Integer> rankBefore = new HashMap<String, Integer>();
        for (int i = 0; i < bt.size(); i++) rankBefore.put((String) bt.get(i)[0], i + 1);
        for (int i = 0; i < Math.min(10, s.artists.size()); i++) {
            String a = (String) s.artists.get(i)[0];
            Integer rb = rankBefore.get(a);
            if (bt.isEmpty()) break;
            if (rb == null || rb > i + 3) s.rising.add(new Object[]{a, i + 1, rb == null ? 0 : rb});
        }
        return s;
    }

    static void inc(HashMap<String, Integer> m, String k) { Integer n = m.get(k); m.put(k, n == null ? 1 : n + 1); }

    static void top(HashMap<String, Integer> m, ArrayList<Object[]> out) {
        for (Map.Entry<String, Integer> e : m.entrySet()) out.add(new Object[]{e.getKey(), e.getValue()});
        Collections.sort(out, new Comparator<Object[]>() { public int compare(Object[] a, Object[] b) {
            int k = Integer.compare((Integer) b[1], (Integer) a[1]);
            return k != 0 ? k : ((String) a[0]).compareTo((String) b[0]);
        } });
    }

    // ---------------------------------------------------------------- rediscovery
    /** library albums to bring back, best first: {album, artist, first track id, plays, last ms (0 = never)} */
    static ArrayList<Object[]> rediscover(ArrayList<String[]> P, ArrayList<MusicLib.Track> lib, long now) {
        ArrayList<Object[]> out = new ArrayList<Object[]>();
        if (P.isEmpty()) return out;
        long since = Long.parseLong(P.get(0)[0]);
        HashMap<String, long[]> by = new HashMap<String, long[]>();     // album key -> {plays, last}
        for (String[] p : P) {
            String k = MusicLib.key(p[4]) + "|" + MusicLib.key(p[2]);
            long[] v = by.get(k); if (v == null) { v = new long[2]; by.put(k, v); }
            v[0]++; v[1] = Math.max(v[1], Long.parseLong(p[0]));
        }
        HashMap<Long, MusicLib.Track> albums = new HashMap<Long, MusicLib.Track>();
        HashMap<Long, Integer> sizes = new HashMap<Long, Integer>();
        for (MusicLib.Track t : lib) {
            if (t.album.isEmpty()) continue;
            MusicLib.Track a = albums.get(t.albumId);
            if (a == null || (t.track > 0 && (a.track <= 0 || t.track < a.track))) albums.put(t.albumId, t);
            Integer n = sizes.get(t.albumId); sizes.put(t.albumId, n == null ? 1 : n + 1);
        }
        boolean young = now - since < 183 * 86400000L;
        for (MusicLib.Track t : albums.values()) {
            if (sizes.get(t.albumId) < 4) continue;                          // singles and stray tracks aren't albums
            long[] v = by.get(MusicLib.key(t.album) + "|" + MusicLib.key(t.artist));
            if (!young) {
                if (v == null || v[0] < 5 || now - v[1] < 183 * 86400000L) continue;
                out.add(new Object[]{t.album, t.artist, t.id, (int) v[0], v[1]});
            } else {
                if (now - since < 30 * 86400000L || v != null) continue;
                out.add(new Object[]{t.album, t.artist, t.id, 0, 0L});
            }
        }
        Collections.sort(out, new Comparator<Object[]>() { public int compare(Object[] a, Object[] b) {
            int k = Integer.compare((Integer) b[3], (Integer) a[3]);
            return k != 0 ? k : Long.compare((Long) a[4], (Long) b[4]);
        } });
        return out;
    }

    /** AlertJob: Friday from 18:00, once a week; a different album each week (the week number picks among the top 10) */
    static void weekly(Context c) {
        android.content.SharedPreferences p = Prefs.of(c);
        if (!p.getBoolean("rwOn", true) || !MusicLib.can(c)) return;
        Calendar k = Calendar.getInstance();
        if (k.get(Calendar.DAY_OF_WEEK) != Calendar.FRIDAY || k.get(Calendar.HOUR_OF_DAY) < 18) return;
        int week = k.get(Calendar.YEAR) * 100 + k.get(Calendar.WEEK_OF_YEAR);
        if (p.getInt("rwWeek", 0) == week) return;
        p.edit().putInt("rwWeek", week).apply();
        ArrayList<Object[]> R = rediscover(all(c), MusicLib.tracks(c), System.currentTimeMillis());
        if (R.isEmpty()) return;
        Object[] a = R.get(k.get(Calendar.WEEK_OF_YEAR) % Math.min(10, R.size()));
        String why = (Integer) a[3] > 0 ? (Integer) a[3] + " plays, last " + new java.text.SimpleDateFormat("MMMM yyyy", Locale.UK).format(new java.util.Date((Long) a[4]))
                : "not played since the log began";
        Alerts.notify(c, NOTE_ID, "Rediscover: " + a[0], a[1] + " · " + why, playIntent((Long) a[2]));
    }

    static android.content.Intent playIntent(long trackId) {
        return new android.content.Intent(android.content.Intent.ACTION_VIEW).setDataAndType(
                android.content.ContentUris.withAppendedId(android.provider.MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, trackId), "audio/*")
                .addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION);
    }
}
