package com.tokyonight.hud.live;

import android.content.Context;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The music library on the phone (MediaStore's audio, what Samsung Music plays) and what the library doctor finds in
 * it (MusicAct):
 *
 *   covers     albums without a cover (no embedded picture or thumbnail); found by album and artist name on
 *              MusicBrainz and fetched from the Cover Art Archive (only those two names are sent), then written into
 *              each track (Tags).
 *   artists    one artist spelt more than one way ("AC/DC", "Ac/Dc", "The Beatles", "Beatles") put under the commonest
 *              spelling; "Artist feat. Someone" in the artist field moved into the title.
 *   duplicates the same artist, title and album at the same length (within 2 s) more than once: the extra copies can
 *              be deleted (Android asks first).
 *   gaps       albums with missing track numbers (1, 2, 4: track 3 missing); shown only.
 */
final class MusicLib {
    private MusicLib() { }

    static final class Track {
        long id, albumId, dur, size;
        String artist = "", title = "", album = "", path = "", name = "";
        int track;
        android.net.Uri uri() { return android.content.ContentUris.withAppendedId(android.provider.MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, id); }
    }

    static boolean can(Context c) {
        return c.checkSelfPermission(android.os.Build.VERSION.SDK_INT >= 33 ? "android.permission.READ_MEDIA_AUDIO" : "android.permission.READ_EXTERNAL_STORAGE") == 0;
    }

    @SuppressWarnings("deprecation")
    static ArrayList<Track> tracks(Context c) {
        ArrayList<Track> out = new ArrayList<Track>();
        if (!can(c)) return out;
        android.database.Cursor q = null;
        try {
            q = c.getContentResolver().query(android.provider.MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
                    new String[]{"_id", "artist", "title", "album", "album_id", "track", "duration", "_data", "_display_name", "_size"},
                    "is_music != 0", null, null);
            while (q != null && q.moveToNext()) {
                Track t = new Track();
                t.id = q.getLong(0); t.artist = nz(q.getString(1)); t.title = nz(q.getString(2)); t.album = nz(q.getString(3));
                t.albumId = q.getLong(4); t.track = q.getInt(5); t.dur = q.getLong(6); t.path = nz(q.getString(7)); t.name = nz(q.getString(8)); t.size = q.getLong(9);
                if (t.artist.equals("<unknown>")) t.artist = "";
                out.add(t);
            }
        } catch (Throwable ignored) { } finally { if (q != null) q.close(); }
        return out;
    }

    static String nz(String s) { return s == null ? "" : s.trim(); }

    // ---------------------------------------------------------------- artists
    /** the key two spellings of one artist share: lower case, no leading "the", "&" as "and", letters and digits only */
    static String key(String artist) {
        String s = artist.toLowerCase(Locale.ROOT).trim();
        s = s.replaceAll("^the\\s+", "").replaceAll(",\\s*the$", "").replace("&", " and ").replace("+", " and ");
        s = java.text.Normalizer.normalize(s, java.text.Normalizer.Form.NFD).replaceAll("\\p{M}", "");
        return s.replaceAll("[^\\p{L}\\p{N}]", "");
    }

    static final Pattern FEAT = Pattern.compile("(?i)^(.+?)\\s*(?:[(\\[]\\s*)?\\b(?:feat\\.?|ft\\.?|featuring|with)\\s+(.+?)[)\\]]?$");

    /** {main artist, guests} when the artist field carries a "feat."; null otherwise */
    static String[] feat(String artist) {
        Matcher m = FEAT.matcher(artist);
        if (!m.find()) return null;
        String main = m.group(1).trim(), who = m.group(2).trim();
        if (main.isEmpty() || who.isEmpty()) return null;
        if (artist.toLowerCase(Locale.ROOT).contains(" with ") && !artist.toLowerCase(Locale.ROOT).matches(".*\\b(feat|ft|featuring)\\b.*")) return null;   // "Nick Cave with ..." is a name
        return new String[]{main, who};
    }

    static boolean titleHasFeat(String title) { return title.toLowerCase(Locale.ROOT).matches(".*\\b(feat\\.?|ft\\.|featuring)\\s.*"); }

    /** spelling groups: key -> {spelling -> count}, only keys with two spellings or more */
    static LinkedHashMap<String, LinkedHashMap<String, Integer>> variants(ArrayList<Track> T) {
        HashMap<String, LinkedHashMap<String, Integer>> all = new HashMap<String, LinkedHashMap<String, Integer>>();
        for (Track t : T) {
            if (t.artist.isEmpty()) continue;
            String[] f = feat(t.artist);
            String a = f == null ? t.artist : f[0];
            String k = key(a);
            if (k.isEmpty()) continue;
            LinkedHashMap<String, Integer> m = all.get(k);
            if (m == null) { m = new LinkedHashMap<String, Integer>(); all.put(k, m); }
            Integer n = m.get(a); m.put(a, n == null ? 1 : n + 1);
        }
        LinkedHashMap<String, LinkedHashMap<String, Integer>> out = new LinkedHashMap<String, LinkedHashMap<String, Integer>>();
        for (java.util.Map.Entry<String, LinkedHashMap<String, Integer>> e : all.entrySet()) if (e.getValue().size() > 1) out.put(e.getKey(), e.getValue());
        return out;
    }

    static String commonest(java.util.Map<String, Integer> m) {
        String best = null; int n = -1;
        for (java.util.Map.Entry<String, Integer> e : m.entrySet()) if (e.getValue() > n) { n = e.getValue(); best = e.getKey(); }
        return best;
    }

    // ---------------------------------------------------------------- duplicates and gaps
    /** groups of the same track (artist, title, album, length within 2 s), two or more each; the first is kept */
    static ArrayList<ArrayList<Track>> duplicates(ArrayList<Track> T) {
        HashMap<String, ArrayList<Track>> by = new HashMap<String, ArrayList<Track>>();
        for (Track t : T) {
            if (t.title.isEmpty()) continue;
            String k = key(t.artist) + "|" + key(t.title) + "|" + key(t.album);
            ArrayList<Track> L = by.get(k);
            if (L == null) { L = new ArrayList<Track>(); by.put(k, L); }
            L.add(t);
        }
        ArrayList<ArrayList<Track>> out = new ArrayList<ArrayList<Track>>();
        for (ArrayList<Track> L : by.values()) {
            if (L.size() < 2) continue;
            java.util.Collections.sort(L, new java.util.Comparator<Track>() { public int compare(Track a, Track b) {
                int k = Long.compare(b.size, a.size);                       // the biggest file (the better copy) first
                return k != 0 ? k : Long.compare(a.id, b.id);
            } });
            ArrayList<Track> g = new ArrayList<Track>();
            g.add(L.get(0));
            for (int i = 1; i < L.size(); i++) if (Math.abs(L.get(i).dur - L.get(0).dur) <= 2000) g.add(L.get(i));
            if (g.size() > 1) out.add(g);
        }
        return out;
    }

    /** album -> the missing track numbers ("disc-track" for discs past the first), albums with 3 tracks or more */
    static LinkedHashMap<String, ArrayList<String>> gaps(ArrayList<Track> T) {
        LinkedHashMap<Long, ArrayList<Track>> by = new LinkedHashMap<Long, ArrayList<Track>>();
        for (Track t : T) { ArrayList<Track> L = by.get(t.albumId); if (L == null) { L = new ArrayList<Track>(); by.put(t.albumId, L); } L.add(t); }
        LinkedHashMap<String, ArrayList<String>> out = new LinkedHashMap<String, ArrayList<String>>();
        for (ArrayList<Track> L : by.values()) {
            if (L.size() < 3) continue;
            HashMap<Integer, java.util.TreeSet<Integer>> discs = new HashMap<Integer, java.util.TreeSet<Integer>>();
            for (Track t : L) {
                if (t.track <= 0) continue;
                int d = t.track / 1000, n = t.track % 1000;
                if (n <= 0) continue;
                java.util.TreeSet<Integer> s = discs.get(d); if (s == null) { s = new java.util.TreeSet<Integer>(); discs.put(d, s); }
                s.add(n);
            }
            ArrayList<String> miss = new ArrayList<String>();
            for (java.util.Map.Entry<Integer, java.util.TreeSet<Integer>> e : discs.entrySet()) {
                int max = e.getValue().last();
                if (max > 60) continue;                                     // a track number that isn't one
                for (int i = 1; i < max; i++) if (!e.getValue().contains(i)) miss.add((e.getKey() > 1 ? e.getKey() + "-" : "") + i);
            }
            if (!miss.isEmpty()) out.put(L.get(0).album + " · " + L.get(0).artist, miss);
        }
        return out;
    }

    // ---------------------------------------------------------------- covers
    /** albums ({first track} per album id) that have no cover */
    static ArrayList<Track> noCover(Context c, ArrayList<Track> T) {
        LinkedHashMap<Long, Track> first = new LinkedHashMap<Long, Track>();
        for (Track t : T) if (!first.containsKey(t.albumId)) first.put(t.albumId, t);
        ArrayList<Track> out = new ArrayList<Track>();
        for (Track t : first.values()) if (!hasCover(c, t)) out.add(t);
        return out;
    }

    static boolean hasCover(Context c, Track t) {
        try {
            java.lang.reflect.Method m = android.content.ContentResolver.class.getMethod("loadThumbnail", android.net.Uri.class, Class.forName("android.util.Size"), android.os.CancellationSignal.class);
            Object size = Class.forName("android.util.Size").getConstructor(int.class, int.class).newInstance(64, 64);
            Object bm = m.invoke(c.getContentResolver(), t.uri(), size, null);
            return bm != null;
        } catch (java.lang.reflect.InvocationTargetException e) { return false; }   // no picture: IOException
        catch (Throwable e) {
            android.media.MediaMetadataRetriever r = new android.media.MediaMetadataRetriever();
            try { r.setDataSource(c, t.uri()); return r.getEmbeddedPicture() != null; } catch (Throwable x) { return true; } finally { try { r.release(); } catch (Throwable ignored) { } }
        }
    }

    static long lastMb;

    /** the front cover (JPEG, 500 px) of an album, or null; at most one MusicBrainz request a second */
    static byte[] cover(String album, String artist) {
        try {
            String a = album.replaceAll("(?i)\\s*[(\\[](deluxe|remaster(ed)?|expanded|bonus)[^)\\]]*[)\\]]", "").replace("\"", "");
            String q = "releasegroup:\"" + a + "\"" + (artist.isEmpty() ? "" : " AND artist:\"" + artist.replace("\"", "") + "\"");
            long wait = 1100 - (System.currentTimeMillis() - lastMb);
            if (wait > 0) Thread.sleep(wait);
            lastMb = System.currentTimeMillis();
            java.net.HttpURLConnection h = (java.net.HttpURLConnection) new java.net.URL("https://musicbrainz.org/ws/2/release-group/?fmt=json&limit=1&query=" + java.net.URLEncoder.encode(q, "UTF-8")).openConnection();
            h.setRequestProperty("User-Agent", "tn-hud-android/1.0 ( https://github.com/v3rm1/tn-hud-android )");
            h.setConnectTimeout(10000); h.setReadTimeout(20000);
            org.json.JSONArray rg = new org.json.JSONObject(Sky.read(h)).optJSONArray("release-groups");
            if (rg == null || rg.length() == 0 || rg.getJSONObject(0).optInt("score") < 90) return null;
            String id = rg.getJSONObject(0).getString("id");
            java.net.HttpURLConnection g = (java.net.HttpURLConnection) new java.net.URL("https://coverartarchive.org/release-group/" + id + "/front-500").openConnection();
            g.setInstanceFollowRedirects(true); g.setConnectTimeout(10000); g.setReadTimeout(30000);
            g.setRequestProperty("User-Agent", "tn-hud-android/1.0 ( https://github.com/v3rm1/tn-hud-android )");
            if (g.getResponseCode() != 200) {
                String loc = g.getHeaderField("Location");                  // http -> https across hosts isn't followed
                if (loc == null) return null;
                g = (java.net.HttpURLConnection) new java.net.URL(loc).openConnection();
                g.setConnectTimeout(10000); g.setReadTimeout(30000);
                if (g.getResponseCode() != 200) return null;
            }
            java.io.InputStream in = g.getInputStream();
            java.io.ByteArrayOutputStream o = new java.io.ByteArrayOutputStream();
            Tags.copy(in, o); in.close();
            byte[] b = o.toByteArray();
            return b.length > 1000 && (b[0] & 0xff) == 0xFF && (b[1] & 0xff) == 0xD8 ? b : null;
        } catch (Throwable e) { return null; }
    }

    // ---------------------------------------------------------------- writing
    /** new tags into one track through the content resolver (write access granted first): to a cache file, then back
     *  over the original; false when the format isn't written or something failed (the original untouched then) */
    static boolean write(Context c, Track t, java.util.Map<String, String> text, byte[] jpeg) {
        if (!Tags.supported(t.name)) return false;
        java.io.File tmp = new java.io.File(c.getCacheDir(), "tag.tmp");
        try {
            java.io.InputStream in = c.getContentResolver().openInputStream(t.uri());
            java.io.OutputStream o = new java.io.BufferedOutputStream(new java.io.FileOutputStream(tmp));
            boolean ok = Tags.rewrite(new java.io.BufferedInputStream(in), o, t.name, text, jpeg);
            in.close(); o.close();
            if (!ok || tmp.length() < Math.min(t.size, 1024)) return false;
            java.io.OutputStream w = c.getContentResolver().openOutputStream(t.uri(), "wt");
            java.io.InputStream r = new java.io.FileInputStream(tmp);
            Tags.copy(r, w); r.close(); w.close();
            if (!t.path.isEmpty()) android.media.MediaScannerConnection.scanFile(c, new String[]{t.path}, null, null);
            return true;
        } catch (Throwable e) { return false; }
        finally { tmp.delete(); }
    }

    /** Android's "allow TN-HUD to modify these files" (API 30+): a PendingIntent, or null below or when it fails */
    static android.app.PendingIntent writeRequest(Context c, ArrayList<Track> T, boolean delete) {
        try {
            ArrayList<android.net.Uri> u = new ArrayList<android.net.Uri>();
            for (Track t : T) u.add(t.uri());
            return (android.app.PendingIntent) android.provider.MediaStore.class.getMethod(delete ? "createDeleteRequest" : "createWriteRequest", android.content.ContentResolver.class, java.util.Collection.class)
                    .invoke(null, c.getContentResolver(), u);
        } catch (Throwable e) { return null; }
    }
}
