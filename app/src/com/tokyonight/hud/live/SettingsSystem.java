package com.tokyonight.hud.live;

import android.app.Activity;
import android.content.Intent;
import android.os.Build;
import android.widget.LinearLayout;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.util.Locale;

/**
 * Backup export/import (plain & AES-256-GCM) and Diagnostics report builder, extracted from SetWallpaper.
 */
final class SettingsSystem {
    private SettingsSystem() { }

    static void askPassword(final SetWallpaper a, final String title, final boolean twice, final Backup.Pass then) {
        final Glass g = new Glass(a, true, null);
        final LinearLayout box = new LinearLayout(a); box.setOrientation(LinearLayout.VERTICAL); box.setPadding(a.px(16), a.px(8), a.px(16), a.px(8));
        final android.widget.EditText e1 = g.field(""), e2 = g.field("");
        e1.setHint("password"); e2.setHint("again");
        for (android.widget.EditText e : new android.widget.EditText[]{e1, e2}) e.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD);
        box.addView(e1);
        if (twice) {
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            lp.topMargin = a.px(8);
            box.addView(e2, lp);
        }
        g.sheet(title, "BACKUP // AES-256", box, new String[]{"Cancel", "OK"}, new Glass.Pick() { public void on(int w) {
            if (w != 1) return;
            String p = e1.getText().toString();
            if (p.length() < 8) { if (a.backupStatus != null) a.backupStatus.setText("A password of eight characters or more."); return; }
            if (twice && !p.equals(e2.getText().toString())) { if (a.backupStatus != null) a.backupStatus.setText("The two passwords differ."); return; }
            then.on(p.toCharArray());
        } }).show();
    }

    static void handleActivityResult(final SetWallpaper a, int rc, int res, Intent data) {
        if (res != Activity.RESULT_OK || data == null || data.getData() == null) return;
        android.net.Uri u = data.getData();
        if (rc == SetWallpaper.RC_PAGER) { People.open(a, u); return; }
        try {
            if (rc == SetWallpaper.RC_EXPORT || rc == SetWallpaper.RC_EXPORT_ENC) {
                java.io.OutputStream o = a.getContentResolver().openOutputStream(u);
                String js = Backup.export(a, a.sp);
                if (rc == SetWallpaper.RC_EXPORT_ENC && a.backupPass != null) { js = Backup.seal(js, a.backupPass); java.util.Arrays.fill(a.backupPass, '\0'); a.backupPass = null; }
                o.write(js.getBytes("UTF-8")); o.close();
                if (a.backupStatus != null) a.backupStatus.setText(rc == SetWallpaper.RC_EXPORT_ENC ? "Saved, encrypted (AES-256-GCM). Without the password it can't be read, by anyone." : "Saved.");
            } else if (rc == SetWallpaper.RC_IMPORT) {
                InputStream in = a.getContentResolver().openInputStream(u);
                ByteArrayOutputStream bo = new ByteArrayOutputStream();
                byte[] b = new byte[8192]; int n;
                while ((n = in.read(b)) > 0) bo.write(b, 0, n);
                in.close();
                final String txt = bo.toString("UTF-8");
                if (Backup.sealed(txt)) {
                    askPassword(a, "Backup password", false, new Backup.Pass() { public void on(char[] pw) {
                        try {
                            String js = Backup.open(txt, pw);
                            int k = Backup.apply(a, a.sp, js);
                            Alerts.ensureJob(a); a.build();
                            if (a.backupStatus != null) a.backupStatus.setText("Loaded " + k + " settings.");
                        } catch (Exception e) { if (a.backupStatus != null) a.backupStatus.setText("Wrong password, or not a TN-HUD backup."); }
                        finally { java.util.Arrays.fill(pw, '\0'); }
                    } });
                    return;
                }
                int k = Backup.apply(a, a.sp, txt);
                Alerts.ensureJob(a);
                a.build();
                if (a.backupStatus != null) a.backupStatus.setText("Loaded " + k + " settings.");
            }
        } catch (Exception e) {
            if (a.backupStatus != null) a.backupStatus.setText("Failed: " + e.getMessage());
        }
    }

    static String diagText(SetWallpaper a) {
        long now = System.currentTimeMillis();
        StringBuilder b = new StringBuilder();
        try {
            Ops.sec = null;
            Ops.Sec s0 = Ops.security(a, HudBus.data);
            b.append("Security   ").append(s0.issues.size()).append(s0.issues.size() == 1 ? " issue" : " issues").append('\n');
            for (String x : s0.issues) b.append("  - ").append(x).append('\n');
            for (String x : s0.fine) if (x.startsWith("KNOWN")) b.append("  ").append(x.toLowerCase(Locale.ROOT)).append('\n');
            b.append('\n');
        } catch (Throwable ignored) { }
        String[][] src = {{"wx", "Weather    "}, {"sw", "NOAA SWPC  "}, {"tle", "CelesTrak  "}};
        for (String[] s0 : src) {
            long ok = a.sp.getLong("dg_" + s0[0] + "_ok", 0), tr = a.sp.getLong("dg_" + s0[0] + "_try", 0);
            String err = a.sp.getString("dg_" + s0[0] + "_err", null);
            b.append(s0[1]).append(ok == 0 ? "never ok" : "ok " + SetWallpaper.ago(now - ok) + " ago");
            if (err != null) b.append("\n           last try ").append(tr == 0 ? "?" : SetWallpaper.ago(now - tr) + " ago").append(": ").append(err);
            b.append('\n');
        }
        b.append("Location   ").append(a.sp.getString("dg_loc", "unknown")).append('\n');
        long pa = a.sp.getLong("dg_perfAt", 0);
        if (pa > 0) b.append(String.format(Locale.US, "Drawing    %.1f ms/frame, %.0f frames/h (%s ago)\n", a.sp.getFloat("dg_frameMs", 0), a.sp.getFloat("dg_framesH", 0), SetWallpaper.ago(now - pa)));
        else b.append("Drawing    no data yet (needs 5 min of HUD time)\n");
        boolean al = a.sp.getBoolean("alAurora", false) || a.sp.getBoolean("alStorm", false) || a.sp.getBoolean("alPass", false) || a.sp.getBoolean("alStarlink", false);
        b.append("Alerts     ").append(al ? "on" : "off");
        if (Build.VERSION.SDK_INT >= 33 && a.checkSelfPermission("android.permission.POST_NOTIFICATIONS") != 0) b.append(" (notifications not allowed)");
        b.append('\n');
        b.append(Jobs.cold()).append('\n');
        for (String j : Jobs.lines(a)) b.append("Background ").append(j).append('\n');
        b.append(Jank.report()).append('\n');
        try { b.append("Version    ").append(a.getPackageManager().getPackageInfo(a.getPackageName(), 0).versionName).append(" · Android ").append(Build.VERSION.RELEASE); }
        catch (Exception ignored) { }
        return b.toString();
    }
}
