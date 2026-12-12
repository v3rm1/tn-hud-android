package com.tokyonight.hud.live;

import android.content.Context;
import android.content.Intent;
import android.media.MediaCodec;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.net.Uri;

import java.io.File;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Locale;

/**
 * The music library's key and tempo, worked out on the phone (Analyse) and used for mixes: "analyse my music" decodes forty seconds from the middle
 * of each track that has no entry yet (one thread, while it runs a line in the SYS panel says how far; a stop on the way keeps what is done) and keeps
 * "id, key, bpm, confidence" in a file of its own (keylib.tsv). "what mixes with this" takes the track playing (by its title and artist) and writes
 * a playlist of the tracks whose key is a step away on the Camelot wheel and whose tempo is within 6 % (half or double time counts), the closest
 * tempo first, to Music/TN-HUD/ and hands it to Samsung Music like a mix (Mix.write). A key with a confidence below 0.05 is not trusted for a mix.
 */
final class KeyLib {
    private KeyLib() { }

    static final class E { long id; int tonic; boolean major; double bpm, conf; String cam() { return Analyse.camelot(tonic, major); } }

    static final HashMap<Long, E> db = new HashMap<Long, E>();
    static boolean loaded;
    static volatile boolean running, stop;
    static volatile int doneN, totalN;
    static volatile String status = "";

    static File file(Context c) { return new File(c.getFilesDir(), "keylib.tsv"); }

    static synchronized void load(Context c) {
        if (loaded) return;
        loaded = true;
        try {
            File f = file(c);
            if (!f.exists()) return;
            java.io.BufferedReader r = new java.io.BufferedReader(new java.io.InputStreamReader(new java.io.FileInputStream(f), "UTF-8"));
            try {
                for (String ln; (ln = r.readLine()) != null; ) {
                    String[] p = ln.split("\t");
                    if (p.length < 5) continue;
                    try { E e = new E(); e.id = Long.parseLong(p[0]); e.tonic = Integer.parseInt(p[1]); e.major = p[2].equals("1"); e.bpm = Double.parseDouble(p[3]); e.conf = Double.parseDouble(p[4]); db.put(e.id, e); } catch (NumberFormatException ignored) { }
                }
            } finally { r.close(); }
        } catch (Throwable ignored) { }
    }

    static synchronized void save(Context c) {
        try {
            StringBuilder b = new StringBuilder();
            for (E e : db.values()) b.append(e.id).append('\t').append(e.tonic).append('\t').append(e.major ? 1 : 0).append('\t').append(String.format(Locale.ROOT, "%.1f", e.bpm)).append('\t').append(String.format(Locale.ROOT, "%.3f", e.conf)).append('\n');
            java.io.FileOutputStream o = new java.io.FileOutputStream(file(c));
            try { o.write(b.toString().getBytes("UTF-8")); } finally { o.close(); }
        } catch (Throwable ignored) { }
    }

    // ---------------------------------------------------------------- decoding

    /** up to len ms of mono 16-bit samples from start ms, brought down to about 11 kHz; {samples, rate} or null */
    static Object[] decode(Context c, Uri uri, long startMs, long lenMs) {
        MediaExtractor ex = new MediaExtractor();
        MediaCodec codec = null;
        try {
            ex.setDataSource(c, uri, null);
            int ti = -1; MediaFormat fmt = null;
            for (int i = 0; i < ex.getTrackCount(); i++) { MediaFormat f = ex.getTrackFormat(i); String m = f.getString(MediaFormat.KEY_MIME); if (m != null && m.startsWith("audio/")) { ti = i; fmt = f; break; } }
            if (ti < 0) return null;
            ex.selectTrack(ti);
            ex.seekTo(startMs * 1000L, MediaExtractor.SEEK_TO_CLOSEST_SYNC);
            codec = MediaCodec.createDecoderByType(fmt.getString(MediaFormat.KEY_MIME));
            codec.configure(fmt, null, null, 0);
            codec.start();
            int ch = fmt.containsKey(MediaFormat.KEY_CHANNEL_COUNT) ? fmt.getInteger(MediaFormat.KEY_CHANNEL_COUNT) : 2, sr = fmt.getInteger(MediaFormat.KEY_SAMPLE_RATE);
            int step = Math.max(1, Math.round(sr / 11025f));
            short[] out = new short[(int) (lenMs / 1000L * (sr / step + 100))];
            int n = 0; long acc = 0; int accN = 0;
            MediaCodec.BufferInfo bi = new MediaCodec.BufferInfo();
            boolean inDone = false, outDone = false;
            long endUs = (startMs + lenMs) * 1000L, t0 = System.currentTimeMillis();
            while (!outDone && n < out.length && System.currentTimeMillis() - t0 < 20000L) {
                if (!inDone) {
                    int ib = codec.dequeueInputBuffer(5000);
                    if (ib >= 0) {
                        ByteBuffer buf = codec.getInputBuffer(ib);
                        int sz = ex.readSampleData(buf, 0);
                        long ts = ex.getSampleTime();
                        if (sz < 0 || ts > endUs) { codec.queueInputBuffer(ib, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM); inDone = true; }
                        else { codec.queueInputBuffer(ib, 0, sz, ts, 0); ex.advance(); }
                    }
                }
                int ob = codec.dequeueOutputBuffer(bi, 5000);
                if (ob >= 0) {
                    ByteBuffer buf = codec.getOutputBuffer(ob);
                    buf.position(bi.offset); buf.limit(bi.offset + bi.size);
                    java.nio.ShortBuffer sb = buf.order(ByteOrder.nativeOrder()).asShortBuffer();
                    while (sb.remaining() >= ch && n < out.length) {
                        int m = 0; for (int k = 0; k < ch; k++) m += sb.get();
                        acc += m / ch; accN++;
                        if (accN == step) { out[n++] = (short) (acc / step); acc = 0; accN = 0; }
                    }
                    codec.releaseOutputBuffer(ob, false);
                    if ((bi.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) outDone = true;
                } else if (ob == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    MediaFormat nf = codec.getOutputFormat();
                    if (nf.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) ch = nf.getInteger(MediaFormat.KEY_CHANNEL_COUNT);
                }
            }
            return n < 11025 * 8 ? null : new Object[]{java.util.Arrays.copyOf(out, n), Math.round(sr / (float) step)};
        } catch (Throwable t) {
            return null;
        } finally {
            try { if (codec != null) { codec.stop(); codec.release(); } } catch (Throwable ignored) { }
            ex.release();
        }
    }

    // ---------------------------------------------------------------- the scan

    static String line() {
        return running ? "analysing " + doneN + " of " + totalN : status;
    }

    /** starts the scan of the tracks with no entry; the answer says what it will do */
    static synchronized String start(final Context c0) {
        final Context c = c0.getApplicationContext();
        if (running) return "Already analysing: " + doneN + " of " + totalN + " done.";
        if (!MusicLib.can(c)) return "TN-HUD has no access to your music (Settings › Permissions).";
        load(c);
        final ArrayList<MusicLib.Track> todo = new ArrayList<MusicLib.Track>();
        for (MusicLib.Track t : MusicLib.tracks(c)) if (!db.containsKey(t.id) && t.dur >= 60000L) todo.add(t);
        if (todo.isEmpty()) return "Every track is already analysed (" + db.size() + ").";
        running = true; stop = false; doneN = 0; totalN = todo.size();
        new Thread(new Runnable() { public void run() {
            try {
                android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_BACKGROUND);
                for (MusicLib.Track t : todo) {
                    if (stop) break;
                    Object[] pcm = decode(c, t.uri(), Math.max(0, t.dur / 2 - 20000L), 40000L);
                    if (pcm != null) {
                        Analyse.Result r = Analyse.of((short[]) pcm[0], (Integer) pcm[1]);
                        E e = new E(); e.id = t.id; e.tonic = r.tonic; e.major = r.major; e.bpm = r.bpm; e.conf = r.conf;
                        synchronized (KeyLib.class) { db.put(t.id, e); }
                    }
                    if (++doneN % 10 == 0) save(c);
                }
                save(c);
                status = (stop ? "stopped at " : "analysed ") + doneN + " of " + totalN + " tracks";
            } catch (Throwable t) { status = "analysis failed: " + t.getClass().getSimpleName(); }
            finally { running = false; }
        } }, "tnhud-keylib").start();
        return "Analysing " + todo.size() + " tracks in the background, about 40 s of each. Ask “analysis status”, or “stop analysing”.";
    }

    static String report(Context c) {
        load(c);
        if (running) return "Analysing: " + doneN + " of " + totalN + " tracks.";
        return db.isEmpty() ? "No track analysed yet. Say “analyse my music”." : db.size() + " tracks have a key and tempo. " + status;
    }

    // ---------------------------------------------------------------- mixes

    static E of(MusicLib.Track t) { return db.get(t.id); }

    static String label(E e) { return e == null ? "" : e.cam() + " " + Analyse.NOTES[e.tonic] + (e.major ? "" : "m") + " " + Math.round(e.bpm) + " bpm"; }

    /** the library track that is playing (by title, and artist when the player gives one), or null */
    static MusicLib.Track playing(Context c) {
        if (Link.mTitle == null || Link.mTitle.isEmpty()) return null;
        String ti = MusicLib.key(Link.mTitle), ar = MusicLib.key(Link.mArtist == null ? "" : Link.mArtist);
        MusicLib.Track best = null;
        for (MusicLib.Track t : MusicLib.tracks(c)) if (MusicLib.key(t.title).equals(ti)) { if (ar.isEmpty() || MusicLib.key(t.artist).equals(ar)) return t; if (best == null) best = t; }
        return best;
    }

    /** the tracks that mix with t: a compatible key, a near tempo, the nearest tempo first; the key is only trusted from conf 0.05 */
    static ArrayList<MusicLib.Track> mixes(Context c, MusicLib.Track t, int max) {
        load(c);
        final E me = of(t);
        ArrayList<MusicLib.Track> L = new ArrayList<MusicLib.Track>();
        if (me == null || me.conf < 0.05) return L;
        for (MusicLib.Track o : MusicLib.tracks(c)) {
            E e = of(o);
            if (o.id == t.id || e == null || e.conf < 0.05) continue;
            if (Analyse.compatible(me.cam(), e.cam()) && Analyse.tempoNear(me.bpm, e.bpm)) L.add(o);
        }
        final HashMap<Long, Double> gap = new HashMap<Long, Double>();
        for (MusicLib.Track o : L) { E e = of(o); double d = Math.min(Math.abs(e.bpm - me.bpm), Math.min(Math.abs(e.bpm * 2 - me.bpm), Math.abs(e.bpm / 2 - me.bpm))); gap.put(o.id, d); }
        java.util.Collections.sort(L, new java.util.Comparator<MusicLib.Track>() { public int compare(MusicLib.Track a, MusicLib.Track b) { return Double.compare(gap.get(a.id), gap.get(b.id)); } });
        return new ArrayList<MusicLib.Track>(L.subList(0, Math.min(max, L.size())));
    }

    /** "what mixes with this": writes the playlist and hands it to the player; the answer lists the first few */
    static String mixWith(Context c) {
        load(c);
        MusicLib.Track t = playing(c);
        if (t == null) return "Nothing from your library is playing.";
        E e = of(t);
        if (e == null) return "“" + t.title + "” isn't analysed yet. Say “analyse my music”.";
        if (e.conf < 0.05) return "“" + t.title + "” has no clear key (" + label(e) + ").";
        ArrayList<MusicLib.Track> L = mixes(c, t, 25);
        if (L.isEmpty()) return "Nothing analysed mixes with “" + t.title + "” (" + label(e) + ") yet.";
        ArrayList<MusicLib.Track> q = new ArrayList<MusicLib.Track>(L);
        Uri u = Mix.write(c, "Mixes with " + t.title.replaceAll("[\\\\/:*?\"<>|]", " ").trim(), q);
        if (u != null) {
            Intent i = new Intent(Intent.ACTION_VIEW).setDataAndType(u, "audio/x-mpegurl").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_GRANT_READ_URI_PERMISSION);
            try { c.startActivity(new Intent(i).setPackage(Assist.MUSIC)); } catch (Throwable x) { try { c.startActivity(i); } catch (Throwable ignored) { } }
        }
        StringBuilder b = new StringBuilder("“" + t.title + "” is " + label(e) + ". Mixes with it:");
        for (int i = 0; i < L.size() && i < 4; i++) b.append("\n").append(i + 1).append(". ").append(L.get(i).artist).append(" – ").append(L.get(i).title).append(" (").append(label(of(L.get(i)))).append(")");
        return b.append(u == null ? "" : "\nA playlist of " + L.size() + " is in Samsung Music.").toString();
    }
}
