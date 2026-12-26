package com.tokyonight.hud.live;

import android.content.Context;
import android.content.SharedPreferences;
import android.media.AudioManager;
import android.provider.Settings;

/**
 * Per-app foreground rules replacing Samsung Routines / Galaxy MaxHz / Sound Assistant:
 *   hz   60 or 120 Hz (via Shizuku settings put system peak_refresh_rate / min_refresh_rate), -1 = default
 *   rot  0 locked portrait / 1 auto-rotate (via Settings.System / Shizuku), -1 = default
 *   vol  0..100 % media volume (via AudioManager), -1 = default
 *   more FLOAT opens in a floating window (from TN-HUD, through Shizuku), AWAKE the screen stays on, HUSH other apps' pop-ups
 *        wait in the panel (not calls, alarms and the like), OFFLINE no network while it is in front (Shizuku, Android 14)
 * Stored in Prefs key "ar_<pkg>" as "hz,rot,vol,more", listed in "arList" (newline-separated packages).
 * Restores previous system state automatically when leaving a ruled app. Which app is in front comes from the accessibility
 * service as it changes; without it from Trigger's look at the usage log.
 */
final class AppRules {
    private AppRules() { }

    static final String LIST = "arList";
    static final String[] SOCIAL_MUTE_PKGS = {
        "com.instagram.android", "com.facebook.katana", "com.reddit.frontpage",
        "com.instagram.barcelona", "com.zhiliaoapp.musically", "com.twitter.android",
        "xyz.blueskyweb.app", "org.joinmastodon.android", "so.cosmos.app"
    };
    static final String[] ROTATE_MEDIA_PKGS = {
        "com.google.android.youtube", "com.sec.android.gallery3d", "com.google.android.apps.photos",
        "com.google.android.apps.maps", "org.videolan.vlc", "com.netflix.mediaclient",
        "com.amazon.avod.thirdpartyclient", "com.disney.disneyplus"
    };

    static int count(Context c) {
        int n = 0;
        for (String s : Prefs.str(c, LIST, "").split("\n")) if (!s.trim().isEmpty()) n++;
        return n;
    }

    static boolean socialAutoMuteOn(Context c) {
        return Prefs.of(c).getBoolean("arSocialMute", false);
    }

    static boolean mediaAutoRotateOn(Context c) {
        return Prefs.of(c).getBoolean("arMediaRot", false);
    }

    /** 1-tap toggle: auto-mute media volume on social apps (Reels/Shorts), restoring volume on exit */
    static String toggleSocialAutoMute(Context c) {
        boolean next = !socialAutoMuteOn(c);
        Prefs.of(c).edit().putBoolean("arSocialMute", next).apply();
        int n = 0;
        android.content.pm.PackageManager pm = c.getPackageManager();
        for (String pk : SOCIAL_MUTE_PKGS) {
            try { pm.getPackageInfo(pk, 0); } catch (Throwable ignored) { continue; }
            Rule r = get(c, pk);
            r.vol = next ? 0 : -1;
            save(c, pk, r);
            n++;
        }
        return next ? ("Social auto-mute ON (" + n + " apps)") : ("Social auto-mute OFF (" + n + " apps)");
    }

    /** 1-tap toggle: auto-enable landscape rotation in YouTube, Gallery, Photos, Maps & video apps */
    static String toggleMediaAutoRotate(Context c) {
        boolean next = !mediaAutoRotateOn(c);
        Prefs.of(c).edit().putBoolean("arMediaRot", next).apply();
        int n = 0;
        android.content.pm.PackageManager pm = c.getPackageManager();
        for (String pk : ROTATE_MEDIA_PKGS) {
            try { pm.getPackageInfo(pk, 0); } catch (Throwable ignored) { continue; }
            Rule r = get(c, pk);
            r.rot = next ? 1 : -1;
            save(c, pk, r);
            n++;
        }
        return next ? ("Media/Maps auto-rotate ON (" + n + " apps)") : ("Media/Maps auto-rotate OFF (" + n + " apps)");
    }

    private static volatile String lastFastPkg = "";
    private static final java.util.concurrent.ExecutorService EXEC = java.util.concurrent.Executors.newSingleThreadExecutor();

    /** Instant accessibility-driven foreground hook (zero polling delay) */
    static void onForegroundFast(final Context c, final String pkg, String window) {
        if (pkg == null || pkg.isEmpty() || pkg.equals(lastFastPkg) || !front(pkg, window, c.getPackageName())) return;
        if (!any(c) && !hzChanged && !rotChanged && !volChanged && now.empty() && Prefs.str(c, "arCut", "").isEmpty()) return;
        final String prev = lastFastPkg;
        lastFastPkg = pkg;
        EXEC.execute(new Runnable() {
            public void run() { onForeground(c.getApplicationContext(), prev, pkg); }
        });
    }

    /** the accessibility service went: nothing says any more when the app is left, so its rule ends here */
    static void gone(final Context c) {
        lastFastPkg = "";
        EXEC.execute(new Runnable() { public void run() { restore(c.getApplicationContext()); } });
    }

    /** a window that says an app came to the front: not the system's, a keyboard's, or a panel or pop-up of TN-HUD's own over it (pure) */
    static boolean front(String pkg, String window, String own) {
        if (pkg.equals("com.android.systemui") || pkg.contains("inputmethod") || pkg.contains("honeyboard")) return false;
        return !pkg.equals(own) || window != null && window.startsWith("com.tokyonight.");
    }

    static final int FLOAT = 1, AWAKE = 2, HUSH = 4, OFFLINE = 8;
    static final String[] MORE = {"Open floating", "Screen stays on", "Hold other pop-ups back", "No network while open"};

    static final class Rule {
        int hz = -1, rot = -1, vol = -1, more;
        boolean empty() { return hz < 0 && rot < 0 && vol < 0 && more == 0; }
        boolean has(int what) { return (more & what) != 0; }
        String encode() { return hz + "," + rot + "," + vol + "," + more; }
    }

    /** the rule of the app in front (none: an empty one) */
    static volatile Rule now = new Rule();

    static Rule parse(String s) {
        Rule r = new Rule();
        if (s == null || s.isEmpty()) return r;
        String[] f = s.split(",");
        try {
            if (f.length >= 1) r.hz = Integer.parseInt(f[0].trim());
            if (f.length >= 2) r.rot = Integer.parseInt(f[1].trim());
            if (f.length >= 3) r.vol = Integer.parseInt(f[2].trim());
            if (f.length >= 4) r.more = Integer.parseInt(f[3].trim());
        } catch (NumberFormatException ignored) { }
        return r;
    }

    static Rule get(Context c, String pkg) {
        if (pkg == null || pkg.isEmpty()) return new Rule();
        return parse(Prefs.str(c, "ar_" + pkg, ""));
    }

    static void save(Context c, String pkg, Rule r) {
        if (pkg == null || pkg.isEmpty()) return;
        SharedPreferences sp = Prefs.of(c);
        java.util.ArrayList<String> L = new java.util.ArrayList<String>();
        for (String s : Prefs.str(sp, LIST, "").split("\n")) if (!s.isEmpty() && !s.equals(pkg)) L.add(s);
        SharedPreferences.Editor ed = sp.edit();
        if (r == null || r.empty()) {
            ed.remove("ar_" + pkg);
        } else {
            L.add(pkg);
            ed.putString("ar_" + pkg, r.encode());
        }
        StringBuilder b = new StringBuilder();
        for (String s : L) { if (b.length() > 0) b.append('\n'); b.append(s); }
        ed.putString(LIST, b.toString()).apply();
        if (!L.isEmpty()) Trigger.ensureWatch(c);
    }

    static boolean any(Context c) { return !Prefs.str(c, LIST, "").trim().isEmpty(); }

    // saved baseline state before entering a ruled app
    static boolean hzChanged, rotChanged, volChanged;
    static String prevPeakHz = "120", prevMinHz = "24";
    static int prevRot = -1, prevVol = -1;

    /** on a background thread whenever the app in front changes */
    static synchronized void onForeground(Context c, String prevPkg, String nextPkg) {
        restore(c);
        Rule r = get(c, nextPkg);
        now = r;
        if (r.empty()) return;
        if (r.has(AWAKE)) ShadeService.keepOn(true);
        if (r.has(OFFLINE) && !NetCut.off(c).contains(nextPkg)) {   // cut off by hand: it stays so afterwards
            Prefs.of(c).edit().putString("arCut", nextPkg).commit();   // before the cut: a TN-HUD that dies here puts it right when it is back
            NetCut.set(c, nextPkg, nextPkg, true);
        }
        if (r.hz > 0 && Priv.ready()) {
            String p0 = Priv.run("settings get system peak_refresh_rate");
            String m0 = Priv.run("settings get system min_refresh_rate");
            if (p0 != null && !p0.trim().isEmpty() && !"null".equals(p0.trim())) prevPeakHz = p0.trim();
            if (m0 != null && !m0.trim().isEmpty() && !"null".equals(m0.trim())) prevMinHz = m0.trim();
            Priv.run("settings put system peak_refresh_rate " + r.hz + ".0 && settings put system min_refresh_rate " + (r.hz == 60 ? "24.0" : "120.0"));
            hzChanged = true;
        }
        if (r.rot >= 0) {
            try { prevRot = Settings.System.getInt(c.getContentResolver(), Settings.System.ACCELEROMETER_ROTATION, 0); } catch (Throwable t) { prevRot = 0; }
            applyRot(c, r.rot);
            rotChanged = true;
        }
        if (r.vol >= 0) {
            try {
                AudioManager am = (AudioManager) c.getSystemService(Context.AUDIO_SERVICE);
                if (am != null) {
                    prevVol = am.getStreamVolume(AudioManager.STREAM_MUSIC);
                    int max = Math.max(1, am.getStreamMaxVolume(AudioManager.STREAM_MUSIC));
                    am.setStreamVolume(AudioManager.STREAM_MUSIC, Math.round(r.vol * max / 100f), 0);
                    volChanged = true;
                }
            } catch (Throwable ignored) { }
        }
    }

    static synchronized void restore(Context c) {
        if (now.has(AWAKE)) ShadeService.keepOn(false);
        now = new Rule();
        String cut = Prefs.str(c, "arCut", "");
        if (!cut.isEmpty() && Priv.ready()) { NetCut.set(c, cut, cut, false); if (!NetCut.off(c).contains(cut)) Prefs.of(c).edit().remove("arCut").apply(); }
        if (hzChanged && Priv.ready()) {
            Priv.run("settings put system peak_refresh_rate " + prevPeakHz + " && settings put system min_refresh_rate " + prevMinHz);
            hzChanged = false;
        }
        if (rotChanged && prevRot >= 0) {
            applyRot(c, prevRot);
            rotChanged = false; prevRot = -1;
        }
        if (volChanged && prevVol >= 0) {
            try {
                AudioManager am = (AudioManager) c.getSystemService(Context.AUDIO_SERVICE);
                if (am != null) am.setStreamVolume(AudioManager.STREAM_MUSIC, prevVol, 0);
            } catch (Throwable ignored) { }
            volChanged = false; prevVol = -1;
        }
    }

    static void applyRot(Context c, int on) {
        try {
            if (Settings.System.canWrite(c)) Settings.System.putInt(c.getContentResolver(), Settings.System.ACCELEROMETER_ROTATION, on);
            else if (Priv.ready()) Priv.run("settings put system accelerometer_rotation " + on);
        } catch (Throwable ignored) { }
    }

    static String summary(Rule r) {
        if (r == null || r.empty()) return "Default";
        StringBuilder b = new StringBuilder();
        if (r.hz > 0) b.append(r.hz).append(" Hz");
        if (r.rot >= 0) { if (b.length() > 0) b.append(" \u00b7 "); b.append(r.rot == 1 ? "Rotate" : "Portrait"); }
        if (r.vol >= 0) { if (b.length() > 0) b.append(" \u00b7 "); b.append("Vol ").append(r.vol).append('%'); }
        String[] w = {"Floating", "Screen on", "Pop-ups wait", "No network"};
        for (int i = 0; i < w.length; i++) if (r.has(1 << i)) { if (b.length() > 0) b.append(" \u00b7 "); b.append(w[i]); }
        return b.toString();
    }

    static void pick(final HudLauncher l, final HudLauncher.App a) {
        final String pkg = a.cn.getPackageName();
        final Rule r = get(l, pkg);
        final String[] items = {
            "Refresh rate: " + (r.hz > 0 ? r.hz + " Hz" : "Default"),
            "Auto-rotate: " + (r.rot < 0 ? "Default" : r.rot == 1 ? "On" : "Off"),
            "Media volume: " + (r.vol < 0 ? "Default" : r.vol + "%"),
            MORE[0] + ": " + (r.has(FLOAT) ? "On" : "Off"),
            MORE[1] + ": " + (r.has(AWAKE) ? "On" : "Off"),
            MORE[2] + ": " + (r.has(HUSH) ? "On" : "Off"),
            MORE[3] + ": " + (r.has(OFFLINE) ? "On" : "Off"),
            "Clear all rules"
        };
        l.glass().list(a.label + " \u00b7 rules", "RULES", items, -1, new Glass.Pick() { public void on(int w) {
            if (w == 0) {
                r.hz = r.hz < 0 ? 60 : r.hz == 60 ? 120 : -1;
                save(l, pkg, r); Metro.toast(l, "Refresh rate: " + (r.hz > 0 ? r.hz + " Hz" : "Default"));
            } else if (w == 1) {
                r.rot = r.rot < 0 ? 1 : r.rot == 1 ? 0 : -1;
                save(l, pkg, r); Metro.toast(l, "Auto-rotate: " + (r.rot < 0 ? "Default" : r.rot == 1 ? "On" : "Off"));
            } else if (w == 2) {
                int[] vs = {-1, 0, 25, 50, 75, 100};
                int nx = 0; for (int i = 0; i < vs.length; i++) if (vs[i] == r.vol) { nx = (i + 1) % vs.length; break; }
                r.vol = vs[nx];
                save(l, pkg, r); Metro.toast(l, "Media volume: " + (r.vol < 0 ? "Default" : r.vol + "%"));
            } else if (w < items.length - 1) {
                int k = 1 << w - 3;
                if (k == OFFLINE && !NetCut.safe(pkg)) { Metro.toast(l, "TN-HUD won't cut this app off"); return; }
                r.more ^= k;
                save(l, pkg, r); Metro.toast(l, MORE[w - 3] + ": " + (!r.has(k) ? "Off" : (k == FLOAT || k == OFFLINE) && !Priv.ready() ? "On, once Shizuku runs" : "On"));
            } else {
                save(l, pkg, null); Metro.toast(l, "Rules cleared");
            }
        } }).show();
    }
}
