package com.tokyonight.hud.live;

import android.content.Context;
import android.content.Intent;

import java.util.Locale;

/**
 * A pop-up card from TN-HUD says what kind of thing arrived by how it feels in the hand: each kind of app has its own vibration (a chat, mail, the
 * calendar, money, a delivery, a social app), so the phone in a pocket says which it was before it is taken out. The kind comes from the app's
 * package; an app not recognised gets nothing extra. Optionally a short tone goes with it (only when the ringer is on). Settings: feelOn (default on),
 * feelTone (default off). The patterns are waveforms of ms on and off with strengths, shaped on API 26 and later.
 */
final class Feel {
    private Feel() { }

    static final String[] KINDS = {"chat", "mail", "calendar", "money", "delivery", "social"};
    static final String[][] PKG = {
            {"whatsapp", "signal", "telegram", "messaging", "mms", "sms", "threema", "wire", "element", "messenger", "discord", "chat"},
            {"gm", "mail", "outlook", "proton", "yahoo", "fastmail", "k9"},
            {"calendar", "reminder", "tasks", "todo", "alarm", "clock"},
            {"paypal", "bank", "wallet", "n26", "revolut", "sparkasse", "ing", "commerzbank", "dkb", "klarna", "wise", "pay", "finance", "card"},
            {"dhl", "dpd", "hermes", "ups", "fedex", "gls", "amazon", "parcel", "post", "delivery", "shipping", "zalando", "otto"},
            {"instagram", "facebook", "twitter", "x.android", "tiktok", "reddit", "snapchat", "linkedin", "mastodon", "bluesky", "youtube"}};
    static final long[][] T = {
            {0, 20, 60, 20},                                    // chat: two light taps
            {0, 40, 90, 14},                                    // mail: one firm, one light
            {0, 14, 50, 14, 50, 14},                            // calendar: three tiny
            {0, 90, 110, 90},                                   // money: two full
            {0, 25, 40, 25, 40, 70},                            // delivery: rising
            {0, 12}};                                           // social: one flick
    static final int[][] A = {
            {0, 150, 0, 220}, {0, 255, 0, 120}, {0, 120, 0, 120, 0, 120}, {0, 255, 0, 255}, {0, 110, 0, 160, 0, 255}, {0, 90}};

    /** 0..5 for the kinds above, or -1 */
    static int kind(String pkg) {
        if (pkg == null) return -1;
        String p = pkg.toLowerCase(Locale.ROOT);
        for (int k = 0; k < PKG.length; k++) for (String w : PKG[k]) if (p.equals(w) || p.contains("." + w) || p.contains(w + ".") || p.endsWith(w)) return k;
        return -1;
    }

    /** a card has popped for this app */
    static void pop(Context c, String pkg) {
        if (!Prefs.of(c).getBoolean("feelOn", true)) return;
        int k = kind(pkg);
        if (k < 0) return;
        MetroFx.wave(c, T[k], A[k]);
        if (Prefs.of(c).getBoolean("feelTone", false)) {
            try { android.media.AudioManager am = (android.media.AudioManager) c.getSystemService(Context.AUDIO_SERVICE); if (am != null && am.getRingerMode() == android.media.AudioManager.RINGER_MODE_NORMAL) MetroFx.cue(c, MetroFx.PING); } catch (Throwable ignored) { }
        }
    }

    /** what one kind feels like, for the settings screen's test */
    static void test(Context c, int k) { if (k >= 0 && k < T.length) MetroFx.wave(c, T[k], A[k]); }
}
