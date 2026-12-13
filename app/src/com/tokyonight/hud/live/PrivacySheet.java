package com.tokyonight.hud.live;

import android.content.Context;
import android.content.pm.PackageManager;
import android.media.AudioManager;
import android.media.AudioRecordingConfiguration;
import android.os.Build;

import java.util.ArrayList;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Privacy Dot Tap (HudBar): when the subtle camera/mic dot is active, tapping it shows which app
 * is currently holding the sensor (via AudioRecordingConfiguration or Shizuku dumpsys media.camera)
 * with one-tap Force Stop.
 */
final class PrivacySheet {
    private PrivacySheet() { }

    static final Pattern CAM_CLIENT = Pattern.compile("Client\\s+package\\s+name:\\s*([a-zA-Z0-9_.]+)|packageName=([a-zA-Z0-9_.]+)");

    static String parseCameraClient(String dump) {
        if (dump == null || dump.isEmpty()) return null;
        Matcher m = CAM_CLIENT.matcher(dump);
        if (m.find()) return m.group(1) != null ? m.group(1) : m.group(2);
        return null;
    }

    static void show(final Context c) {
        final boolean cam = Cyber.Netwatch.camActive, mic = Cyber.Netwatch.micActive;
        if (!cam && !mic) { Metro.toast(c, "No camera or mic active"); return; }
        new Thread(new Runnable() { public void run() {
            final ArrayList<String> pkgs = new ArrayList<String>();
            if (mic && Build.VERSION.SDK_INT >= 24) {
                try {
                    AudioManager am = (AudioManager) c.getSystemService(Context.AUDIO_SERVICE);
                    if (am != null) for (AudioRecordingConfiguration cfg : am.getActiveRecordingConfigurations()) {
                        try {
                            Object uid = AudioRecordingConfiguration.class.getMethod("getClientUid").invoke(cfg);
                            if (uid instanceof Integer) {
                                String[] ps = c.getPackageManager().getPackagesForUid((Integer) uid);
                                if (ps != null && ps.length > 0 && !pkgs.contains(ps[0])) pkgs.add(ps[0]);
                            }
                        } catch (Throwable ignored) { }
                    }
                } catch (Throwable ignored) { }
            }
            if (cam && Priv.ready()) {
                String out = Priv.run("dumpsys media.camera 2>/dev/null | grep -m 4 -E 'Client package name|packageName='");
                String p = parseCameraClient(out);
                if (p != null && !pkgs.contains(p)) pkgs.add(p);
            }
            new android.os.Handler(android.os.Looper.getMainLooper()).post(new Runnable() { public void run() {
                openDialog(c, cam, mic, pkgs);
            } });
        } }).start();
    }

    private static void openDialog(final Context c, boolean cam, boolean mic, ArrayList<String> pkgs) {
        String what = (cam && mic) ? "CAMERA + MIC" : cam ? "CAMERA" : "MICROPHONE";
        final ArrayList<String> labels = new ArrayList<String>();
        final ArrayList<Runnable> acts = new ArrayList<Runnable>();
        PackageManager pm = c.getPackageManager();
        for (final String pkg : pkgs) {
            String nm = pkg;
            try { nm = pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString(); } catch (Throwable ignored) { }
            labels.add("Force stop " + nm + " (" + pkg + ")");
            acts.add(new Runnable() { public void run() {
                if (!Priv.ready()) { Metro.toast(c, "Needs Shizuku to force stop"); return; }
                new Thread(new Runnable() { public void run() { Priv.run("am force-stop " + pkg); } }).start();
                Metro.toast(c, "Force-stopped " + pkg);
            } });
        }
        if (labels.isEmpty()) {
            labels.add(what + " active (grant Shizuku to identify package)");
            acts.add(new Runnable() { public void run() { } });
        }
        labels.add("Open privacy settings");
        acts.add(new Runnable() { public void run() {
            try { c.startActivity(new android.content.Intent(android.provider.Settings.ACTION_PRIVACY_SETTINGS).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)); }
            catch (Throwable ignored) { }
        } });
        new Glass(c, true, null).list("Active sensor", what, labels.toArray(new String[0]), -1, new Glass.Pick() { public void on(int w) {
            if (w >= 0 && w < acts.size()) acts.get(w).run();
        } }).show();
    }
}
