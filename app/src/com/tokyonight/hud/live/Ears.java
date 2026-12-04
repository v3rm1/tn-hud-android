package com.tokyonight.hud.live;

import android.content.Context;

import java.util.HashSet;
import java.util.Locale;

/**
 * Messages in your ears (pref earOn). With headphones on (Bluetooth, wired or USB) and the screen off, a new message in
 * a conversation is read out quietly with Android's voice: "Anna on WhatsApp: running ten minutes late". Music ducks
 * under it; a press on the headphones stops it. Long ones are cut at a sentence (about 160 characters), and the
 * English line from the on-device model is read when there is one. Never secret notifications or ones hidden on the
 * lock screen, not during Do Not Disturb or focus, not in a call; the same conversation at most once a minute.
 */
final class Ears {
    private Ears() { }

    static final HashSet<String> said = new HashSet<String>();
    static final java.util.HashMap<String, Long> lastBy = new java.util.HashMap<String, Long>();
    static boolean primed;

    static boolean on(Context c) { return Prefs.of(c).getBoolean("earOn", true); }

    static boolean headphones(Context c) {
        try {
            android.media.AudioManager am = (android.media.AudioManager) c.getSystemService(Context.AUDIO_SERVICE);
            for (android.media.AudioDeviceInfo d : am.getDevices(android.media.AudioManager.GET_DEVICES_OUTPUTS)) {
                int t = d.getType();
                if (t == android.media.AudioDeviceInfo.TYPE_BLUETOOTH_A2DP || t == android.media.AudioDeviceInfo.TYPE_WIRED_HEADSET
                        || t == android.media.AudioDeviceInfo.TYPE_WIRED_HEADPHONES || t == 22 /* USB headset */ || t == 26 /* BLE headset */) return true;
            }
        } catch (Throwable ignored) { }
        return false;
    }

    /** LinkRx: each push */
    static void seen(Context c) {
        if (!on(c)) return;
        boolean first = !primed;
        primed = true;
        String speak = null; long newest = 0;
        for (int i = 0; i < Link.nKey.length; i++) {
            boolean conv = (i < Link.nConv.length && Link.nConv[i]) || (i < Link.nReply.length && Link.nReply[i]);
            if (!conv || (i < Link.nVis.length && Link.nVis[i] < 0) || Link.hiddenOnLock(c, i)) continue;
            String text = i < Link.nText.length && Link.nText[i] != null ? Link.nText[i] : "";
            String id = Link.nKey[i] + "\u0001" + text.hashCode();
            if (!said.add(id) || first) continue;                       // after a restart, what's already there isn't news
            long when = i < Link.nWhen.length ? Link.nWhen[i] : 0;
            if (when < newest || System.currentTimeMillis() - when > 2 * 60000L) continue;
            String who = Bonds.partner(i);
            if (who == null) who = i < Link.nTitle.length ? Link.nTitle[i] : "";
            Long last = lastBy.get(Link.nKey[i]);
            if (last != null && System.currentTimeMillis() - last < 60000L) continue;
            Mind.Info f = Mind.of(i);
            String body = f != null && f.english != null ? f.english : text;
            String app = i < Link.nApp.length ? Link.nApp[i] : "";
            speak = who + (app.isEmpty() ? "" : " on " + app) + ": " + shorten(body);
            newest = when;
            lastBy.put(Link.nKey[i], System.currentTimeMillis());
        }
        if (said.size() > 600) said.clear();
        if (speak == null || !quietOk(c)) return;
        Radio.play(c, speak, true);
    }

    /** headphones on, screen off, no call, no Do Not Disturb or focus */
    static boolean quietOk(Context c) {
        if (!headphones(c)) return false;
        android.os.PowerManager pm = (android.os.PowerManager) c.getSystemService(Context.POWER_SERVICE);
        if (pm != null && pm.isInteractive()) return false;               // you are looking at it
        android.media.AudioManager am = (android.media.AudioManager) c.getSystemService(Context.AUDIO_SERVICE);
        if (am != null && am.getMode() != android.media.AudioManager.MODE_NORMAL) return false;   // a call
        android.app.NotificationManager nm = (android.app.NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm != null && nm.getCurrentInterruptionFilter() > android.app.NotificationManager.INTERRUPTION_FILTER_ALL) return false;
        return !Moments.focusing(c);
    }

    /** about 160 characters, cut at a sentence or a word */
    static String shorten(String s) {
        s = s.replaceAll("\\s+", " ").trim();
        if (s.length() <= 170) return s;
        int cut = -1;
        for (int i = 60; i < Math.min(s.length(), 170); i++) { char ch = s.charAt(i); if (ch == '.' || ch == '!' || ch == '?') cut = i + 1; }
        if (cut < 0) { cut = s.lastIndexOf(' ', 160); if (cut < 60) cut = 160; }
        return s.substring(0, cut).trim() + " … and more.";
    }
}
