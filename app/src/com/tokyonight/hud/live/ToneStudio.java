package com.tokyonight.hud.live;

import android.app.Activity;
import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.content.res.AssetFileDescriptor;
import android.media.MediaPlayer;
import android.media.RingtoneManager;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.provider.MediaStore;
import android.provider.Settings;

import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;

/**
 * The tones that come with TN-HUD (app/assets/tones, made by tones/make-tones.py): three ringtones, four message tones and an
 * alarm, previewed here and set as the phone's ringtone, notification or alarm sound with a tap. Setting one again replaces its
 * earlier copy in the phone's sounds, so an improved tone doesn't leave the old one beside it.
 */
final class ToneStudio {
    private ToneStudio() { }

    private static MediaPlayer player;
    private static String playingFile;

    static final class Cue {
        final String file;
        final String title;
        final String desc; final int type;
        Cue(String file, String title, int type, String desc) { this.file = file; this.title = title; this.type = type; this.desc = desc; }
    }

    /** what each tone is for (a RingtoneManager type) and what it sounds like, in the order they are listed */
    static final Object[][] TONES = {
        {"TN-HUD Breach", RingtoneManager.TYPE_RINGTONE, "128 BPM, D minor \u00b7 driving cello, industrial bass"},
        {"TN-HUD Blackwall", RingtoneManager.TYPE_RINGTONE, "116 BPM, F# Phrygian \u00b7 a low drone, a heartbeat, torn data"},
        {"TN-HUD Netrunner", RingtoneManager.TYPE_RINGTONE, "122 BPM, C minor \u00b7 glass arpeggio and cello"},
        {"TN-HUD Shard", RingtoneManager.TYPE_NOTIFICATION, "a data chirp, bright and short"},
        {"TN-HUD Signal", RingtoneManager.TYPE_NOTIFICATION, "plucked cello and glass, for someone who matters"},
        {"TN-HUD Drift", RingtoneManager.TYPE_NOTIFICATION, "two soft falling notes"},
        {"TN-HUD Relay", RingtoneManager.TYPE_NOTIFICATION, "a wooden double knock and an answer"},
        {"TN-HUD Dawn", RingtoneManager.TYPE_ALARM, "84 BPM, D minor \u00b7 quiet notes first, then the cellos"},
    };

    static String kind(int type) { return type == RingtoneManager.TYPE_RINGTONE ? "ringtone" : type == RingtoneManager.TYPE_ALARM ? "alarm" : "message"; }

    static ArrayList<Cue> list(Context c) {
        ArrayList<Cue> out = new ArrayList<Cue>();
        for (Object[] t : TONES) out.add(new Cue(t[0] + ".ogg", (String) t[0], (Integer) t[1], (String) t[2]));
        return out;
    }

    /** the title of the tone the phone uses for a type now, or "" */
    static String now(Context c, int type) {
        try {
            Uri u = RingtoneManager.getActualDefaultRingtoneUri(c, type);
            android.media.Ringtone r = u == null ? null : RingtoneManager.getRingtone(c, u);
            return r == null ? "" : String.valueOf(r.getTitle(c));
        }
        catch (RuntimeException e) { return ""; }
    }

    static synchronized void stopPreview() {
        if (player != null) {
            try { player.stop(); } catch (Throwable ignored) { }
            try { player.release(); } catch (Throwable ignored) { }
            player = null;
        }
        playingFile = null;
    }

    static synchronized boolean togglePreview(Context c, Cue cue) {
        if (cue == null) return false;
        if (player != null && cue.file.equals(playingFile)) {
            stopPreview();
            return false;
        }
        stopPreview();
        try {
            AssetFileDescriptor afd = c.getAssets().openFd("tones/" + cue.file);
            MediaPlayer mp = new MediaPlayer();
            mp.setDataSource(afd.getFileDescriptor(), afd.getStartOffset(), afd.getLength());
            afd.close();
            mp.setOnCompletionListener(new MediaPlayer.OnCompletionListener() {
                public void onCompletion(MediaPlayer m) { stopPreview(); }
            });
            mp.prepare();
            mp.start();
            player = mp;
            playingFile = cue.file;
            return true;
        } catch (Throwable t) {
            stopPreview();
            Metro.toast(c, "Playback failed: " + t.getMessage());
            return false;
        }
    }

    /** Opens Tone Studio picker sheet (preview or install as Ringtone / Notification / Alarm) */
    static void open(final Activity a) {
        final ArrayList<Cue> cues = list(a);
        String[] labels = new String[cues.size() + 1];
        for (int i = 0; i < cues.size(); i++) {
            Cue q = cues.get(i);
            labels[i] = q.title.substring(7) + " \u00b7 " + kind(q.type) + (now(a, q.type).startsWith(q.title) ? ", in use" : "") + "\n" + q.desc;
        }
        labels[cues.size()] = "Stop playback";
        new Glass(a, true, null).list("Tone Studio", "RINGTONES, MESSAGES, ALARM", labels, -1, new Glass.Pick() {
            public void on(int w) {
                if (w < 0) return;
                if (w == cues.size()) { stopPreview(); Metro.toast(a, "Stopped"); return; }
                openCueActions(a, cues.get(w));
            }
        }).show();
    }

    private static void openCueActions(final Activity a, final Cue cue) {
        boolean isPlaying = cue.file.equals(playingFile);
        final int[] types = {RingtoneManager.TYPE_RINGTONE, RingtoneManager.TYPE_NOTIFICATION, RingtoneManager.TYPE_ALARM};
        final String[] names = {"Ringtone", "Notification sound", "Alarm sound"};
        // what it was made for comes first
        for (int i = 1; i < 3; i++) if (types[i] == cue.type) {
            int t = types[0];
            types[0] = types[i];
            types[i] = t;
            String n = names[0];
            names[0] = names[i];
            names[i] = n;
        }
        String[] opts = {isPlaying ? "Stop" : "Listen", "Set as " + names[0].toLowerCase(java.util.Locale.ROOT), "Set as " + names[1].toLowerCase(java.util.Locale.ROOT), "Set as " + names[2].toLowerCase(java.util.Locale.ROOT)};
        new Glass(a, true, null).list(cue.title, cue.desc, opts, -1, new Glass.Pick() {
            public void on(int w) {
                if (w == 0) {
                    boolean now = togglePreview(a, cue);
                    Metro.toast(a, now ? ("Playing " + cue.title) : "Stopped");
                    if (now) openCueActions(a, cue);                    // still here to set it, or stop it
                } else if (w > 0) { stopPreview(); install(a, cue, types[w - 1], names[w - 1]); }
            }
        }).show();
    }

    static void install(final Activity a, final Cue cue, final int type, final String typeLabel) {
        if (Build.VERSION.SDK_INT >= 23 && !Settings.System.canWrite(a)) {
            Metro.toast(a, "Grant Modify system settings to install " + typeLabel);
            try {
                Intent i = new Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS, Uri.parse("package:" + a.getPackageName()));
                a.startActivity(i);
            } catch (Throwable ignored) { }
            return;
        }
        Bg.thread(new Runnable() {
            public void run() {
                final String msg = installSync(a, cue, type, typeLabel);
                a.runOnUiThread(new Runnable() { public void run() { Metro.toast(a, msg); } });
            }
        }).start();
    }

    private static String installSync(Context c, Cue cue, int type, String typeLabel) {
        try {
            String dir = type == RingtoneManager.TYPE_RINGTONE ? Environment.DIRECTORY_RINGTONES
                    : type == RingtoneManager.TYPE_NOTIFICATION ? Environment.DIRECTORY_NOTIFICATIONS
                    : Environment.DIRECTORY_ALARMS;
            String mime = cue.file.endsWith(".ogg") ? "audio/ogg" : "audio/wav";
            ContentValues cv = new ContentValues();
            cv.put(MediaStore.MediaColumns.DISPLAY_NAME, cue.file);
            cv.put(MediaStore.MediaColumns.TITLE, cue.title);
            cv.put(MediaStore.MediaColumns.MIME_TYPE, mime);
            cv.put(MediaStore.Audio.Media.ARTIST, "TN-HUD");
            cv.put(MediaStore.Audio.Media.IS_RINGTONE, type == RingtoneManager.TYPE_RINGTONE);
            cv.put(MediaStore.Audio.Media.IS_NOTIFICATION, type == RingtoneManager.TYPE_NOTIFICATION);
            cv.put(MediaStore.Audio.Media.IS_ALARM, type == RingtoneManager.TYPE_ALARM);
            cv.put(MediaStore.Audio.Media.IS_MUSIC, false);
            if (Build.VERSION.SDK_INT >= 29) {
                cv.put(MediaStore.MediaColumns.RELATIVE_PATH, dir + "/TN-HUD");
            }
            if (Build.VERSION.SDK_INT >= 29)                            // this app's earlier copies of it
                c.getContentResolver().delete(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, MediaStore.MediaColumns.RELATIVE_PATH + "=? AND " + MediaStore.MediaColumns.TITLE + "=?", new String[]{dir + "/TN-HUD/", cue.title});
            Uri uri = c.getContentResolver().insert(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, cv);
            if (uri == null) return "Could not register tone in MediaStore";
            InputStream in = c.getAssets().open("tones/" + cue.file);
            OutputStream out = c.getContentResolver().openOutputStream(uri);
            if (out == null) { in.close(); return "Could not open MediaStore output"; }
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
            out.flush(); out.close(); in.close();
            RingtoneManager.setActualDefaultRingtoneUri(c, type, uri);
            return cue.title + " set as " + typeLabel;
        } catch (Throwable t) {
            return "Install failed: " + t.getMessage();
        }
    }
}
