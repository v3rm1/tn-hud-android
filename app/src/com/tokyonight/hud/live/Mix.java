package com.tokyonight.hud.live;

import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;

import java.io.OutputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Random;

/**
 * A mix from your own music for a phrase ("rainy Sunday cooking", "mix for a long drive"): the model picks up to six
 * artists from a catalogue of your library (each artist with its commonest genre and how often you've played it,
 * Plays) and names the mix; the queue takes their tracks in turn, never one artist twice in a row, the ones you play
 * more a little more often, to about 90 minutes. It is kept as a playlist file (Music/TN-HUD/<name>.m3u8, the same name
 * written over) and handed to Samsung Music, else to any player that opens playlists. Nothing leaves the phone.
 */
final class Mix {
    private Mix() { }

    static final int ARTISTS = 100, PICK = 6, MAX_TRACKS = 30;
    static final long LENGTH_MS = 90 * 60000L;

    /** what was played, or null when there is no library, no model or no fitting artist (the caller then plays as before) */
    static String make(Context c, String phrase) {
        try { if (!MusicLib.can(c) || !Ask.on(c) || !Mind.readyNow(c)) return null; } catch (Throwable t) { return null; }
        ArrayList<MusicLib.Track> lib = MusicLib.tracks(c);
        if (lib.isEmpty()) return null;
        HashMap<Long, String> genre = genres(c);
        // plays per artist and per track, from Rewind's log
        HashMap<String, Integer> artistPlays = new HashMap<String, Integer>(), trackPlays = new HashMap<String, Integer>();
        for (String[] p : Plays.all(c)) {
            inc(artistPlays, key(p[2]));
            inc(trackPlays, key(p[2]) + "\u0001" + key(p[3]));
        }
        // the catalogue: artists with their tracks, commonest genre and plays
        final LinkedHashMap<String, ArrayList<MusicLib.Track>> by = new LinkedHashMap<String, ArrayList<MusicLib.Track>>();
        HashMap<String, String> name = new HashMap<String, String>();
        HashMap<String, HashMap<String, Integer>> gen = new HashMap<String, HashMap<String, Integer>>();
        for (MusicLib.Track t : lib) {
            if (t.artist.isEmpty() || t.path.isEmpty() || t.dur < 30000 || t.dur > 15 * 60000L) continue;
            String k = key(t.artist);
            if (!by.containsKey(k)) { by.put(k, new ArrayList<MusicLib.Track>()); name.put(k, t.artist); gen.put(k, new HashMap<String, Integer>()); }
            by.get(k).add(t);
            String g = genre.get(t.id);
            if (g != null && !g.isEmpty() && !g.equalsIgnoreCase("unknown")) inc(gen.get(k), g);
        }
        if (by.isEmpty()) return null;
        ArrayList<String> keys = new ArrayList<String>(by.keySet());
        final HashMap<String, Integer> ap = artistPlays;
        Collections.sort(keys, new Comparator<String>() { public int compare(String a, String b) {
            int pa = ap.containsKey(a) ? ap.get(a) : 0, pb = ap.containsKey(b) ? ap.get(b) : 0;
            return pa != pb ? pb - pa : by.get(b).size() - by.get(a).size();
        } });
        if (keys.size() > ARTISTS) keys = new ArrayList<String>(keys.subList(0, ARTISTS));
        StringBuilder cat = new StringBuilder();
        org.json.JSONArray en = new org.json.JSONArray();
        for (String k : keys) {
            String g = top(gen.get(k));
            int pl = ap.containsKey(k) ? ap.get(k) : 0;
            cat.append(name.get(k)).append(" (").append(g == null ? "" : g + ", ").append(by.get(k).size()).append(" tracks")
                    .append(pl > 0 ? ", played " + pl + " times" : "").append(")\n");
            en.put(name.get(k));
        }
        // the model picks the artists and names the mix
        ArrayList<String> picked = new ArrayList<String>();
        String title;
        try {
            org.json.JSONObject schema = new org.json.JSONObject().put("type", "object").put("properties", new org.json.JSONObject()
                    .put("name", new org.json.JSONObject().put("type", "string"))
                    .put("artists", new org.json.JSONObject().put("type", "array").put("items", new org.json.JSONObject().put("type", "string").put("enum", en))))
                    .put("required", new org.json.JSONArray().put("name").put("artists"));
            org.json.JSONArray m = new org.json.JSONArray()
                    .put(new org.json.JSONObject().put("role", "system").put("content", Ask.voice(c)
                            + "From the user's own music library below, pick two to six artists that together fit what they asked for "
                            + "(the mood, the moment, the activity), and name the mix in at most four words. Only artists from the list; "
                            + "prefer ones they play, but mix in one they rarely play when it fits. Output JSON only: name, artists."))
                    .put(new org.json.JSONObject().put("role", "user").put("content", phrase.trim() + "\n\nLibrary:\n" + cat));
            org.json.JSONObject r = new org.json.JSONObject(Ask.complete(c, m, schema, 120));
            org.json.JSONArray a = r.optJSONArray("artists");
            for (int i = 0; a != null && i < a.length() && picked.size() < PICK; i++) {
                String k = key(a.optString(i));
                if (by.containsKey(k) && !picked.contains(k)) picked.add(k);
            }
            title = r.optString("name", "").replaceAll("[\\\\/:*?\"<>|\\n]", " ").trim();
        } catch (Throwable t) { return null; }
        if (picked.isEmpty()) return null;
        if (title.isEmpty() || title.length() > 40) title = phrase.trim().length() > 40 ? phrase.trim().substring(0, 40) : phrase.trim();
        // the queue: each artist's tracks, more-played ones a little earlier, in turn
        Random rnd = new Random();
        ArrayList<ArrayList<MusicLib.Track>> lanes = new ArrayList<ArrayList<MusicLib.Track>>();
        for (String k : picked) {
            final HashMap<Long, Double> w = new HashMap<Long, Double>();
            for (MusicLib.Track t : by.get(k)) {
                Integer p = trackPlays.get(k + "\u0001" + key(t.title));
                w.put(t.id, Math.pow(rnd.nextDouble(), 1.0 / (1 + (p == null ? 0 : Math.min(p, 10)))));   // weighted shuffle
            }
            ArrayList<MusicLib.Track> lane = new ArrayList<MusicLib.Track>(by.get(k));
            Collections.sort(lane, new Comparator<MusicLib.Track>() { public int compare(MusicLib.Track a, MusicLib.Track b) { return Double.compare(w.get(b.id), w.get(a.id)); } });
            lanes.add(lane);
        }
        ArrayList<MusicLib.Track> q = new ArrayList<MusicLib.Track>();
        long ms = 0;
        for (int round = 0; ms < LENGTH_MS && q.size() < MAX_TRACKS; round++) {
            boolean any = false;
            for (ArrayList<MusicLib.Track> lane : lanes) {
                if (round >= lane.size() || ms >= LENGTH_MS || q.size() >= MAX_TRACKS) continue;
                q.add(lane.get(round)); ms += lane.get(round).dur; any = true;
            }
            if (!any) break;
        }
        Uri u = write(c, title, q);
        if (u == null) return null;
        Intent i = new Intent(Intent.ACTION_VIEW).setDataAndType(u, "audio/x-mpegurl")
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_GRANT_READ_URI_PERMISSION);
        try { c.startActivity(new Intent(i).setPackage(Assist.MUSIC)); }
        catch (Throwable t) { try { c.startActivity(i); } catch (Throwable t2) { return null; } }
        StringBuilder who = new StringBuilder();
        for (String k : picked) who.append(who.length() > 0 ? ", " : "").append(name.get(k));
        return String.format(Locale.UK, "Mix “%s”: %d tracks, %d min · %s", title, q.size(), Math.round(ms / 60000.0), who);
    }

    /** the queue as Music/TN-HUD/<title>.m3u8 (one file per name, written over), or null when Android refuses */
    static Uri write(Context c, String title, ArrayList<MusicLib.Track> q) {
        StringBuilder b = new StringBuilder("#EXTM3U\n");
        for (MusicLib.Track t : q) b.append("#EXTINF:").append(t.dur / 1000).append(',').append(t.artist).append(" - ").append(t.title).append('\n').append(t.path).append('\n');
        String file = title + ".m3u8";
        Uri files = android.provider.MediaStore.Files.getContentUri("external");
        Uri u = null;
        android.database.Cursor k = null;
        try {
            k = c.getContentResolver().query(files, new String[]{"_id"}, "relative_path=? AND _display_name=?", new String[]{"Music/TN-HUD/", file}, null);
            if (k != null && k.moveToFirst()) u = android.content.ContentUris.withAppendedId(files, k.getLong(0));
        } catch (Throwable ignored) { } finally { if (k != null) k.close(); }
        try {
            if (u == null) {
                ContentValues v = new ContentValues();
                v.put("_display_name", file);
                v.put("mime_type", "audio/x-mpegurl");
                v.put("relative_path", "Music/TN-HUD/");
                u = c.getContentResolver().insert(files, v);
            }
            if (u == null) return null;
            OutputStream o = c.getContentResolver().openOutputStream(u, "wt");
            try { o.write(b.toString().getBytes("UTF-8")); } finally { o.close(); }
            return u;
        } catch (Throwable t) { android.util.Log.w("tnhud", "mix: the playlist couldn't be written", t); return null; }
    }

    /** each track's genre (Android 11+; earlier, none) */
    static HashMap<Long, String> genres(Context c) {
        HashMap<Long, String> g = new HashMap<Long, String>();
        if (android.os.Build.VERSION.SDK_INT < 30) return g;
        android.database.Cursor k = null;
        try {
            k = c.getContentResolver().query(android.provider.MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, new String[]{"_id", "genre"}, "is_music != 0", null, null);
            while (k != null && k.moveToNext()) g.put(k.getLong(0), k.getString(1));
        } catch (Throwable ignored) { } finally { if (k != null) k.close(); }
        return g;
    }

    static String key(String s) { return s == null ? "" : s.trim().toLowerCase(Locale.ROOT); }
    static void inc(HashMap<String, Integer> m, String k) { Integer n = m.get(k); m.put(k, n == null ? 1 : n + 1); }
    static String top(HashMap<String, Integer> m) {
        String best = null; int n = 0;
        if (m != null) for (java.util.Map.Entry<String, Integer> e : m.entrySet()) if (e.getValue() > n) { n = e.getValue(); best = e.getKey(); }
        return best;
    }
}
