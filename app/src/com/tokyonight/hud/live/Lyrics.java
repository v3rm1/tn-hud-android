package com.tokyonight.hud.live;

import android.content.Context;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Time-synced lyrics for the lock screen deck, from LRCLIB (lrclib.net, no key): the playing track's title, artist,
 * album and length are sent once per track, only while the lock screen shows it playing. Lyrics without timings and
 * instrumentals show nothing. The last 30 tracks are kept for the session. Switch: Lock screen › Lyrics (lkLyrics).
 */
final class Lyrics {
    private Lyrics() { }

    static final class Lrc { long[] at; String[] line; }

    static final Lrc NONE = new Lrc();
    static final Map<String, Lrc> cache = new LinkedHashMap<String, Lrc>(32, 0.75f, true) {
        @Override protected boolean removeEldestEntry(Map.Entry<String, Lrc> e) { return size() > 30; }
    };
    static volatile String busy;

    static String key() { return Link.mArtist + "\u0001" + Link.mTitle + "\u0001" + (Link.mDur / 1000); }

    /** the synced lyrics of what is playing; null while being fetched or when there are none */
    static Lrc now(Context c) {
        if (c == null || Link.mTitle == null || Link.mDur <= 0 || !Prefs.of(c).getBoolean("lkLyrics", true)) return null;
        final String k = key();
        Lrc l;
        synchronized (cache) { l = cache.get(k); }
        if (l != null) return l == NONE ? null : l;
        if (Link.mState != 3 || k.equals(busy)) return null;               // fetched only for a track that plays
        busy = k;
        final String artist = Link.mArtist, title = Link.mTitle, album = Link.mAlbum;
        final long dur = Link.mDur;
        new Thread(new Runnable() { public void run() {
            Lrc got = fetch(artist, title, album, dur);
            if (got != null) synchronized (cache) { cache.put(k, got); }
            if (k.equals(busy)) busy = null;
        } }).start();
        return null;
    }

    /** NONE when LRCLIB has no synced lyrics; null when it couldn't be reached (tried again on the next track) */
    static Lrc fetch(String artist, String title, String album, long dur) {
        try {
            String u = "https://lrclib.net/api/get?track_name=" + enc(clean(title)) + (artist != null ? "&artist_name=" + enc(artist) : "")
                    + (album != null && !album.isEmpty() ? "&album_name=" + enc(album) : "") + "&duration=" + Math.round(dur / 1000.0);
            org.json.JSONObject o = get(u);
            if (o == null && album != null) o = get(u.replaceAll("&album_name=[^&]*", ""));   // the album as the player names it may differ
            if (o == null) return NONE;
            return parse(o.optBoolean("instrumental") ? "" : o.optString("syncedLyrics", ""));
        } catch (java.io.IOException e) { return null; }
        catch (Throwable t) { return NONE; }
    }

    static org.json.JSONObject get(String url) throws Exception {
        java.net.HttpURLConnection h = (java.net.HttpURLConnection) new java.net.URL(url).openConnection();
        h.setRequestProperty("User-Agent", "tn-hud-android/1.0 (https://github.com/v3rm1/tn-hud-android)");
        h.setRequestProperty("Accept-Encoding", "gzip");
        h.setConnectTimeout(8000); h.setReadTimeout(12000);
        if (h.getResponseCode() == 404) return null;
        return new org.json.JSONObject(Sky.read(h));
    }

    static String enc(String s) throws java.io.UnsupportedEncodingException { return java.net.URLEncoder.encode(s, "UTF-8").replace("+", "%20"); }

    /** "Song (Remastered 2011)" and "Song - 2011 Remaster" look the track up as "Song" */
    static String clean(String t) {
        return t.replaceAll("(?i)\\s*[(\\[][^)\\]]*(?:remaster|live|version|edit|mono|stereo|deluxe)[^)\\]]*[)\\]]", "")
                .replaceAll("(?i)\\s+-\\s+[^-]*(?:remaster|live|version|edit|mono|stereo).*$", "").trim();
    }

    static final Pattern TAG = Pattern.compile("\\[(\\d+):(\\d+)(?:[.:](\\d+))?\\]");

    static Lrc parse(String lrc) {
        ArrayList<long[]> at = new ArrayList<long[]>();
        ArrayList<String> text = new ArrayList<String>();
        for (String raw : lrc.split("\n")) {
            Matcher m = TAG.matcher(raw);
            ArrayList<Long> ts = new ArrayList<Long>();
            int end = 0;
            while (m.find() && m.start() == end) {                        // "[00:12.30][01:40.00] the same line twice"
                String fr = m.group(3) == null ? "0" : m.group(3);
                long ms = Long.parseLong(m.group(1)) * 60000 + Long.parseLong(m.group(2)) * 1000 + Math.round(Long.parseLong(fr) * Math.pow(10, 3 - fr.length()));
                ts.add(ms); end = m.end();
            }
            if (ts.isEmpty()) continue;
            String s = raw.substring(end).trim();
            for (Long t : ts) { at.add(new long[]{t, text.size()}); text.add(s); }
        }
        if (at.size() < 3) return NONE;
        java.util.Collections.sort(at, new java.util.Comparator<long[]>() { public int compare(long[] a, long[] b) { return Long.compare(a[0], b[0]); } });
        Lrc l = new Lrc();
        l.at = new long[at.size()]; l.line = new String[at.size()];
        for (int i = 0; i < at.size(); i++) { l.at[i] = at.get(i)[0]; l.line[i] = text.get((int) at.get(i)[1]); }
        return l;
    }

    /** the index of the line sung at pos (ms), -1 before the first */
    static int index(Lrc l, long pos) {
        int lo = 0, hi = l.at.length - 1, r = -1;
        while (lo <= hi) { int mid = (lo + hi) >>> 1; if (l.at[mid] <= pos) { r = mid; lo = mid + 1; } else hi = mid - 1; }
        return r;
    }
}
