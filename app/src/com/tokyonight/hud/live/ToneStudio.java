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
import java.util.Arrays;

/**
 * Built-in Cyberpunk 2077 Tone Studio:
 *   - Discovers bundled Opus cues in app/assets/tones/*.ogg (Breach, Shard, Blackwall, Netrunner, ...).
 *   - Plays/stops in-app previews directly from APK assets via MediaPlayer.
 *   - 1-tap installs any cue into MediaStore and sets it as System Ringtone, Notification, or Alarm.
 */
final class ToneStudio {
    private ToneStudio() { }

    private static MediaPlayer player;
    private static String playingFile;

    static final class Cue {
        final String file;
        final String title;
        final String desc;
        Cue(String file, String title, String desc) { this.file = file; this.title = title; this.desc = desc; }
    }

    static ArrayList<Cue> list(Context c) {
        ArrayList<Cue> out = new ArrayList<Cue>();
        try {
            String[] names = c.getAssets().list("tones");
            if (names == null) return out;
            Arrays.sort(names);
            for (String f : names) {
                if (!f.endsWith(".ogg") && !f.endsWith(".wav")) continue;
                String title = f.substring(0, f.lastIndexOf('.'));
                String desc = describe(title);
                out.add(new Cue(f, title, desc));
            }
        } catch (Throwable ignored) { }
        return out;
    }

    private static String describe(String title) {
        String lo = title.toLowerCase(java.util.Locale.ROOT);
        if (lo.contains("breach")) return "128 BPM · D minor · Cello & industrial combat ringtone";
        if (lo.contains("blackwall")) return "116 BPM · F# Phrygian · Rogue-AI breach alarm";
        if (lo.contains("netrunner")) return "122 BPM · C minor · Tokyo Night synth-arp + cello";
        if (lo.contains("shard")) return "Neural shard data-chirp notification ping";
        return "TN-HUD Cyberpunk audio cue";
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
        if (cues.isEmpty()) {
            Metro.toast(a, "No tones bundled in assets/tones/");
            return;
        }
        String[] labels = new String[cues.size() + 1];
        for (int i = 0; i < cues.size(); i++) {
            Cue q = cues.get(i);
            labels[i] = q.title + " \u00b7 " + q.desc;
        }
        labels[cues.size()] = "Stop playback";
        new Glass(a, true, null).list("Tone Studio", "CP2077 AUDIO CUES", labels, -1, new Glass.Pick() {
            public void on(int w) {
                if (w < 0) return;
                if (w == cues.size()) { stopPreview(); Metro.toast(a, "Stopped"); return; }
                openCueActions(a, cues.get(w));
            }
        }).show();
    }

    private static void openCueActions(final Activity a, final Cue cue) {
        boolean isPlaying = cue.file.equals(playingFile);
        String[] opts = {
            isPlaying ? "Stop preview" : "Preview cue",
            "Set as Ringtone",
            "Set as Notification sound",
            "Set as Alarm sound"
        };
        new Glass(a, true, null).list(cue.title, cue.desc, opts, -1, new Glass.Pick() {
            public void on(int w) {
                if (w == 0) {
                    boolean now = togglePreview(a, cue);
                    Metro.toast(a, now ? ("Playing " + cue.title) : "Stopped");
                } else if (w == 1) {
                    install(a, cue, RingtoneManager.TYPE_RINGTONE, "Ringtone");
                } else if (w == 2) {
                    install(a, cue, RingtoneManager.TYPE_NOTIFICATION, "Notification");
                } else if (w == 3) {
                    install(a, cue, RingtoneManager.TYPE_ALARM, "Alarm");
                }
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
        new Thread(new Runnable() {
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
