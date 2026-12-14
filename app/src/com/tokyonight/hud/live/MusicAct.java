package com.tokyonight.hud.live;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.os.Bundle;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

/**
 * The library doctor (search "music library"; MusicLib, Tags): covers, artist spellings, "feat." in the artist,
 * duplicates and gaps. A fix asks Android for write access to the tracks it touches (one dialog per fix), then
 * writes the tags in the background; deleting duplicates is Android's own delete dialog.
 */
public class MusicAct extends Activity {
    static final int REQ_WRITE = 41, REQ_DELETE = 42, REQ_PERM = 43;
    V v;
    ArrayList<MusicLib.Track> lib;
    ArrayList<MusicLib.Track> covers;
    LinkedHashMap<String, LinkedHashMap<String, Integer>> variants;
    ArrayList<MusicLib.Track> feats;
    ArrayList<ArrayList<MusicLib.Track>> dups;
    LinkedHashMap<String, ArrayList<String>> gaps;
    String status;
    Runnable pending;                       // the job that runs once write access is granted

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        v = new V(this);
        PageView.host(this, v);
        if (!MusicLib.can(this)) requestPermissions(new String[]{android.os.Build.VERSION.SDK_INT >= 33 ? "android.permission.READ_MEDIA_AUDIO" : "android.permission.READ_EXTERNAL_STORAGE"}, REQ_PERM);
        else scan();
    }

    @Override public void onRequestPermissionsResult(int rc, String[] p, int[] g) {
        if (rc == REQ_PERM && MusicLib.can(this)) scan(); else { status = "TN-HUD needs to read your music"; v.invalidate(); }
    }

    void scan() {
        status = "Reading the library…"; v.invalidate();
        new Thread(new Runnable() { public void run() {
            final ArrayList<MusicLib.Track> T = MusicLib.tracks(MusicAct.this);
            final LinkedHashMap<String, LinkedHashMap<String, Integer>> va = MusicLib.variants(T);
            final ArrayList<MusicLib.Track> fe = new ArrayList<MusicLib.Track>();
            for (MusicLib.Track t : T) if (MusicLib.feat(t.artist) != null) fe.add(t);
            final ArrayList<ArrayList<MusicLib.Track>> du = MusicLib.duplicates(T);
            final LinkedHashMap<String, ArrayList<String>> ga = MusicLib.gaps(T);
            runOnUiThread(new Runnable() { public void run() { lib = T; variants = va; feats = fe; dups = du; gaps = ga; status = "Checking covers…"; v.invalidate(); } });
            final ArrayList<MusicLib.Track> co = MusicLib.noCover(MusicAct.this, T);
            runOnUiThread(new Runnable() { public void run() { covers = co; status = null; v.invalidate(); } });
        } }).start();
    }

    /** ask for write access to T, then run job in the background */
    void withWrite(ArrayList<MusicLib.Track> T, final Runnable job) {
        android.app.PendingIntent pi = MusicLib.writeRequest(this, T, false);
        final Runnable bg = new Runnable() { public void run() { new Thread(new Runnable() { public void run() {
            job.run();
            runOnUiThread(new Runnable() { public void run() { scan(); } });
        } }).start(); } };
        if (pi == null) { bg.run(); return; }
        pending = bg;
        try { startIntentSenderForResult(pi.getIntentSender(), REQ_WRITE, null, 0, 0, 0); } catch (Throwable e) { pending = null; Metro.toast(this, "Android didn't allow writing"); }
    }

    @Override protected void onActivityResult(int rc, int res, Intent d) {
        if (rc == REQ_WRITE) { Runnable p = pending; pending = null; if (res == RESULT_OK && p != null) p.run(); }
        if (rc == REQ_DELETE && res == RESULT_OK) { Metro.toast(this, "Deleted"); scan(); }
    }

    void say(final String s) { runOnUiThread(new Runnable() { public void run() { status = s; v.invalidate(); } }); }

    void fixCovers() {
        if (covers == null || covers.isEmpty()) return;
        final ArrayList<MusicLib.Track> targets = new ArrayList<MusicLib.Track>();
        final HashMap<Long, ArrayList<MusicLib.Track>> byAlbum = new HashMap<Long, ArrayList<MusicLib.Track>>();
        for (MusicLib.Track c : covers) byAlbum.put(c.albumId, new ArrayList<MusicLib.Track>());
        for (MusicLib.Track t : lib) if (byAlbum.containsKey(t.albumId) && Tags.supported(t.name)) { byAlbum.get(t.albumId).add(t); targets.add(t); }
        if (targets.isEmpty()) { Metro.toast(this, "Those albums are M4A or Ogg: TN-HUD writes MP3 and FLAC only"); return; }
        final ArrayList<MusicLib.Track> albums = new ArrayList<MusicLib.Track>(covers);
        withWrite(targets, new Runnable() { public void run() {
            int found = 0, written = 0, i = 0;
            for (MusicLib.Track a : albums) {
                i++;
                ArrayList<MusicLib.Track> L = byAlbum.get(a.albumId);
                if (L == null || L.isEmpty()) continue;
                say("Covers " + i + " / " + albums.size() + " · " + a.album);
                byte[] jpg = MusicLib.cover(a.album, a.artist);
                if (jpg == null) continue;
                found++;
                for (MusicLib.Track t : L) if (MusicLib.write(MusicAct.this, t, null, jpg)) written++;
            }
            say(found + " covers found, " + written + " tracks written");
        } });
    }

    void fixArtist(final String to, final java.util.Set<String> from) {
        final ArrayList<MusicLib.Track> targets = new ArrayList<MusicLib.Track>();
        for (MusicLib.Track t : lib) {
            String[] f = MusicLib.feat(t.artist);
            String a = f == null ? t.artist : f[0];
            if (from.contains(a) && !a.equals(to) && Tags.supported(t.name)) targets.add(t);
        }
        if (targets.isEmpty()) { Metro.toast(this, "Nothing TN-HUD can write (MP3 and FLAC only)"); return; }
        withWrite(targets, new Runnable() { public void run() {
            int n = 0;
            for (MusicLib.Track t : targets) {
                String[] f = MusicLib.feat(t.artist);
                java.util.HashMap<String, String> m = new java.util.HashMap<String, String>();
                m.put("artist", f == null ? to : to + " feat. " + f[1]);
                if (MusicLib.write(MusicAct.this, t, m, null)) n++;
            }
            say(n + " tracks now say " + to);
        } });
    }

    void fixFeats() {
        final ArrayList<MusicLib.Track> targets = new ArrayList<MusicLib.Track>();
        for (MusicLib.Track t : feats) if (Tags.supported(t.name)) targets.add(t);
        if (targets.isEmpty()) { Metro.toast(this, "Nothing TN-HUD can write (MP3 and FLAC only)"); return; }
        withWrite(targets, new Runnable() { public void run() {
            int n = 0;
            for (MusicLib.Track t : targets) {
                String[] f = MusicLib.feat(t.artist);
                if (f == null) continue;
                java.util.HashMap<String, String> m = new java.util.HashMap<String, String>();
                m.put("artist", f[0]);
                if (!MusicLib.titleHasFeat(t.title)) m.put("title", t.title + " (feat. " + f[1] + ")");
                if (MusicLib.write(MusicAct.this, t, m, null)) n++;
            }
            say(n + " tracks: guests moved into the title");
        } });
    }

    void deleteDups() {
        ArrayList<MusicLib.Track> extra = new ArrayList<MusicLib.Track>();
        for (ArrayList<MusicLib.Track> g : dups) for (int i = 1; i < g.size(); i++) extra.add(g.get(i));
        if (extra.isEmpty()) return;
        android.app.PendingIntent pi = MusicLib.writeRequest(this, extra, true);
        if (pi == null) { Metro.toast(this, "Android 11 or later deletes from here"); return; }
        try { startIntentSenderForResult(pi.getIntentSender(), REQ_DELETE, null, 0, 0, 0); } catch (Throwable e) { Metro.toast(this, "Android didn't allow it"); }
    }

    final class V extends PageView {
        V(Context c) { super(c); settingsGroup = "Days & notes"; }

        @Override float draw(Canvas c, float w) {
            final Context x = getContext();
            float m = 16 * dp, y = header(c, "MUSIC LIBRARY");
            y += 14 * dp;
            float mb = button(c, "OUT", m, y, Metro.ACCENT, new Runnable() { public void run() { MediaOut.show(x); } });
            button(c, SleepFade.active() ? "CANCEL SLEEP" : "SLEEP 20M", mb + 8 * dp, y, SleepFade.active() ? HomeData.ORANGE : 0x99FFFFFF, new Runnable() { public void run() {
                Metro.toast(x, SleepFade.active() ? SleepFade.stop(x) : SleepFade.start(x, 20));
            } });
            y += 34 * dp;
            if (!MusicLib.can(x)) {
                y += 12 * dp;
                solid(c, "GRANT AUDIO ACCESS", m, y, new Runnable() { public void run() {
                    requestPermissions(new String[]{android.os.Build.VERSION.SDK_INT >= 33 ? "android.permission.READ_MEDIA_AUDIO" : "android.permission.READ_EXTERNAL_STORAGE"}, REQ_PERM);
                } });
                return y + 48 * dp;
            }
            if (status != null) { y += 30 * dp; y = wrap(c, status, m, y, w - 2 * m, 15, 0x99FFFFFF, false); }
            if (lib == null) return y;
            y += 40 * dp;
            int issues = (covers == null ? 0 : covers.size()) + variants.size() + feats.size() + dups.size();
            text(c, String.valueOf(issues), m, y, 44, 0xFFFFFFFF, Paint.Align.LEFT, false);
            text(c, "TO FIX · " + lib.size() + " TRACKS", m + 80 * dp, y, 11, 0x99FFFFFF, Paint.Align.LEFT, true);
            // covers
            y += 44 * dp;
            text(c, "NO COVER · " + (covers == null ? "…" : covers.size()), m, y, 11, Metro.ACCENT, Paint.Align.LEFT, true);
            if (covers != null) {
                for (int i = 0; i < Math.min(6, covers.size()); i++) { y += 22 * dp; text(c, covers.get(i).album + " · " + covers.get(i).artist, m, y, 14, 0xCCFFFFFF, Paint.Align.LEFT, false); }
                if (covers.size() > 6) { y += 20 * dp; text(c, "+ " + (covers.size() - 6) + " MORE", m, y, 10, 0x77FFFFFF, Paint.Align.LEFT, true); }
                if (!covers.isEmpty()) { y += 14 * dp; solid(c, "FIND COVERS", m, y, new Runnable() { public void run() { fixCovers(); } }); y += 34 * dp; }
            }
            // spellings
            y += 34 * dp;
            text(c, "ONE ARTIST, MORE SPELLINGS · " + variants.size(), m, y, 11, Metro.ACCENT, Paint.Align.LEFT, true);
            int shown = 0;
            for (final Map.Entry<String, LinkedHashMap<String, Integer>> e : variants.entrySet()) {
                if (shown++ >= 12) break;
                final String best = MusicLib.commonest(e.getValue());
                StringBuilder sb = new StringBuilder();
                for (Map.Entry<String, Integer> s : e.getValue().entrySet()) { if (sb.length() > 0) sb.append(" · "); sb.append(s.getKey()).append(" ").append(s.getValue()); }
                y += 26 * dp;
                text(c, best, m, y, 16, 0xFFFFFFFF, Paint.Align.LEFT, false);
                y = wrap(c, sb.toString(), m, y + 18 * dp, w - 2 * m - 90 * dp, 11, 0x99FFFFFF, true) - 11 * 1.3f * dp;
                button(c, "PICK", w - m - 70 * dp, y - 40 * dp, Metro.ACCENT, new Runnable() { public void run() {
                    final String[] names = e.getValue().keySet().toArray(new String[0]);
                    PageView.pick(MusicAct.this, "Write as", names, new Glass.Pick() { public void on(int k) { fixArtist(names[k], e.getValue().keySet()); } });
                } });
                y += 8 * dp;
            }
            // feat
            y += 34 * dp;
            text(c, "\"FEAT.\" IN THE ARTIST · " + feats.size(), m, y, 11, Metro.ACCENT, Paint.Align.LEFT, true);
            for (int i = 0; i < Math.min(5, feats.size()); i++) { y += 22 * dp; text(c, feats.get(i).artist + " · " + feats.get(i).title, m, y, 13, 0xCCFFFFFF, Paint.Align.LEFT, false); }
            if (!feats.isEmpty()) { y += 14 * dp; button(c, "MOVE GUESTS INTO THE TITLE", m, y, Metro.ACCENT, new Runnable() { public void run() { fixFeats(); } }); y += 34 * dp; }
            // duplicates
            y += 34 * dp;
            int extra = 0; for (ArrayList<MusicLib.Track> g : dups) extra += g.size() - 1;
            text(c, "DUPLICATES · " + extra, m, y, 11, Metro.ACCENT, Paint.Align.LEFT, true);
            for (int i = 0; i < Math.min(6, dups.size()); i++) {
                MusicLib.Track t = dups.get(i).get(0);
                y += 22 * dp; text(c, t.title + " · " + t.artist + " ×" + dups.get(i).size(), m, y, 13, 0xCCFFFFFF, Paint.Align.LEFT, false);
            }
            if (extra > 0) { y += 14 * dp; button(c, "DELETE " + extra + " COPIES (KEEPS THE BIGGEST)", m, y, 0xFFFF7A93, new Runnable() { public void run() { deleteDups(); } }); y += 34 * dp; }
            // gaps
            y += 34 * dp;
            text(c, "ALBUMS WITH GAPS · " + gaps.size(), m, y, 11, Metro.ACCENT, Paint.Align.LEFT, true);
            shown = 0;
            for (Map.Entry<String, ArrayList<String>> e : gaps.entrySet()) {
                if (shown++ >= 15) break;
                y += 22 * dp;
                text(c, e.getKey(), m, y, 13, 0xCCFFFFFF, Paint.Align.LEFT, false);
                StringBuilder sb = new StringBuilder();
                for (String s : e.getValue()) { if (sb.length() > 0) sb.append(", "); sb.append(s); }
                y += 16 * dp; text(c, "MISSING " + sb.toString().toUpperCase(Locale.ROOT), m, y, 10, 0x77FFFFFF, Paint.Align.LEFT, true);
            }
            y += 36 * dp;
            button(c, "REWIND: WHAT YOU PLAY", m, y, Metro.ACCENT, new Runnable() { public void run() { startActivity(new Intent(MusicAct.this, RewindAct.class)); } });
            return y + 34 * dp;
        }
    }
}
