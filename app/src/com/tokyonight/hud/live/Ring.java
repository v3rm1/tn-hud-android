package com.tokyonight.hud.live;

import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;

import java.util.Locale;

/**
 * A call or an alarm of another app while the phone is in use. Android opens its screen by itself only on the lock or with the screen off,
 * and shows a pop-up otherwise; with "Notification pop-ups" taken over there was none, so a WhatsApp call rang with nothing to answer it
 * on. TN-HUD Link passes such a notification on with its buttons, and TN-HUD's own pop-up shows it (ShardView): answer and decline, or the
 * alarm's own words; a tap opens the app's screen. It stays until it is over, whatever else holds pop-ups back. Should it not be possible
 * to show, the app's screen is opened instead. opens() and role() are pure (RingTest).
 */
final class Ring {
    private Ring() { }
    static final int OTHER = 0, YES = 1, NO = 2;

    /** whether TN-HUD has to show it: not while Android's pop-ups are on or the screen is off, and on the lock only when the app may not open its screen itself */
    static boolean opens(boolean popUps, boolean awake, boolean locked, boolean denied) { return !popUps && awake && (!locked || denied); }

    /** what a call's button is for, by its words */
    static int role(String s) {
        s = s.toLowerCase(Locale.ROOT);
        if (s.matches(".*(decline|reject|dismiss|hang|ablehnen|auflegen|avvis|avsl\u00e5|refuser|rechazar|ignore).*")) return NO;
        return s.matches(".*(answer|accept|annehmen|entgegen|beantworten|svar|godta|r\u00e9pondre|contestar|join|video).*") ? YES : OTHER;
    }

    static void on(final ShadeService s, final Intent i) {
        android.app.KeyguardManager km = (android.app.KeyguardManager) s.getSystemService(Context.KEYGUARD_SERVICE);
        android.os.PowerManager pm = (android.os.PowerManager) s.getSystemService(Context.POWER_SERVICE);
        final String key = i.getStringExtra("key"), pkg = i.getStringExtra("pkg");
        boolean ups = android.provider.Settings.Global.getInt(s.getContentResolver(), "heads_up_notifications_enabled", 1) != 0;
        if (key == null || !opens(ups, pm == null || pm.isInteractive(), km != null && km.isKeyguardLocked(), i.getBooleanExtra("denied", false))) return;
        if (Prefs.of(s).getBoolean("hcOn", false)) for (String p : Shade.PHONE_PKGS) if (p.equals(pkg)) return;          // the phone's own calls have the call screen (HoloCall)
        final PendingIntent open = i.getParcelableExtra("intent");
        final boolean call = i.getBooleanExtra("call", true);
        final ShardView v = new ShardView(s, s.popHost, key, i.getStringExtra("app"), i.getStringExtra("title"), i.getStringExtra("text"), i.getLongExtra("when", System.currentTimeMillis()));
        v.rings = true;
        v.col = ShardView.appColour(s, pkg);
        PendingIntent yes = i.getParcelableExtra("answer"), no = i.getParcelableExtra("decline");
        if (yes != null) v.add("answer", HomeData.GREEN, press(s, yes), true);
        if (no != null) v.add("decline", HomeData.RED, press(s, no), true);
        String[] t = i.getStringArrayExtra("actT"); android.os.Parcelable[] a = i.getParcelableArrayExtra("actI");
        if (t != null && a != null) for (int want : new int[]{YES, NO, OTHER}) for (int n = 0; n < t.length && n < a.length; n++) {
            int r = role(t[n]);
            if (r != want || !(a[n] instanceof PendingIntent) || call && (r == YES && yes != null || r == NO && no != null)) continue;
            v.add(t[n].toLowerCase(Locale.getDefault()), !call ? n == 0 ? v.col : Metro.TEXT : r == YES ? HomeData.GREEN : r == NO ? HomeData.RED : Metro.TEXT, press(s, (PendingIntent) a[n]), true);
        }
        if (v.words.size() < 3) v.add("open", Metro.TEXT, press(s, open), true); if (!s.pop(v, new Object[]{open, false, pkg})) { press(s, open).run(); return; }
        final long since = System.currentTimeMillis(); s.hh.postDelayed(new Runnable() { public void run() {
            if (s.popView != v) return; boolean over = System.currentTimeMillis() - since > 2500 && Options.index(key) < 0; if (over || call && pkg != null && pkg.equals(s.front())) v.leave(0, -1); else s.hh.postDelayed(this, 700); } }, 700);      // over, answered elsewhere, or its own screen is there
    }

    private static Runnable press(final Context c, final PendingIntent pi) {
        return new Runnable() {
            public void run() {
                try {
                    if (pi != null) Shade.sendPending(c, pi);
                } catch (Exception e) {
                    Incidents.fail(c, "call button", e);
                    Metro.toast(c, "That button no longer works");
                }
            }
        };
    }
}
