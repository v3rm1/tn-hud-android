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
 * Stored in Prefs key "ar_<pkg>" as "hz,rot,vol", listed in "arList" (newline-separated packages).
 * Restores previous system state automatically when leaving a ruled app.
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
    static void onForegroundFast(final Context c, final String pkg) {
        if (pkg == null || pkg.isEmpty() || pkg.equals(lastFastPkg)) return;
        if (pkg.equals("com.android.systemui") || pkg.equals("com.samsung.android.honeyboard")) return;
        if (!any(c) && !hzChanged && !rotChanged && !volChanged) return;
        final String prev = lastFastPkg;
        lastFastPkg = pkg;
        EXEC.execute(new Runnable() {
            public void run() { onForeground(c.getApplicationContext(), prev, pkg); }
        });
    }

    static final class Rule {
        int hz = -1, rot = -1, vol = -1;
        boolean empty() { return hz < 0 && rot < 0 && vol < 0; }
        String encode() { return hz + "," + rot + "," + vol; }
    }

    static Rule parse(String s) {
        Rule r = new Rule();
        if (s == null || s.isEmpty()) return r;
        String[] f = s.split(",");
        try {
            if (f.length >= 1) r.hz = Integer.parseInt(f[0].trim());
            if (f.length >= 2) r.rot = Integer.parseInt(f[1].trim());
            if (f.length >= 3) r.vol = Integer.parseInt(f[2].trim());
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

    /** called on Trigger's background thread whenever the foreground app changes */
    static void onForeground(Context c, String prevPkg, String nextPkg) {
        restore(c);
        Rule r = get(c, nextPkg);
        if (r.empty()) return;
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

    static void restore(Context c) {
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
        return b.toString();
    }

    static void pick(final HudLauncher l, final HudLauncher.App a) {
        final String pkg = a.cn.getPackageName();
        final Rule r = get(l, pkg);
        String[] items = {
            "Refresh rate: " + (r.hz > 0 ? r.hz + " Hz" : "Default"),
            "Auto-rotate: " + (r.rot < 0 ? "Default" : r.rot == 1 ? "On" : "Off"),
            "Media volume: " + (r.vol < 0 ? "Default" : r.vol + "%"),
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
            } else if (w == 3) {
                save(l, pkg, null); Metro.toast(l, "Rules cleared");
            }
        } }).show();
    }
}
