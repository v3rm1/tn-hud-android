package com.tokyonight.hud.live;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.Locale;

/**
 * Mono App Inspector: opened from the drawer app menu ("Inspect…"). Shows package metadata, install & update
 * timestamps, today's usage, granted permissions with one-tap Shizuku pm revoke, and one-tap force-stop.
 */
public class AppInspectAct extends Activity {
    static final String EXTRA_PKG = "pkg";
    private String pkg;
    private LinearLayout body;
    private float dp;
    private Typeface mono;

    static void open(Context c, String pkg) {
        if (c == null || pkg == null || pkg.isEmpty()) return;
        c.startActivity(new Intent(c, AppInspectAct.class).putExtra(EXTRA_PKG, pkg).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
    }

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().setStatusBarColor(0xFF000000);
        getWindow().setNavigationBarColor(0xFF000000);
        dp = getResources().getDisplayMetrics().density;
        Metro.loadAccent(Prefs.of(this));
        MetroShade.fonts(this);
        mono = MetroShade.mono(this);

        pkg = getIntent() == null ? null : getIntent().getStringExtra(EXTRA_PKG);
        if (pkg == null || pkg.isEmpty()) { finish(); return; }

        ScrollView sv = new ScrollView(this);
        sv.setBackgroundColor(0xFF000000);
        body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        SubAppChrome.pad(body, 16, 12, 16, 24);
        sv.addView(body);
        setContentView(sv);
        rebuild();
    }

    private void rebuild() {
        body.removeAllViews();
        PackageManager pm = getPackageManager();
        PackageInfo pi = null;
        String label = pkg;
        try {
            pi = pm.getPackageInfo(pkg, PackageManager.GET_PERMISSIONS);
            if (pi.applicationInfo != null) label = pm.getApplicationLabel(pi.applicationInfo).toString();
        } catch (Throwable ignored) { }

        body.addView(SubAppChrome.header(this, "APP INSPECTOR", HomeData.BLUE, null));
        TextView head = tv(label, 22, Metro.TEXT);
        head.setPadding(0, Math.round(4 * dp), 0, Math.round(2 * dp));
        body.addView(head);
        body.addView(tv(pkg, 11, Metro.DIM));

        addSection("DETAILS");
        if (pi != null) {
            long vc = Build.VERSION.SDK_INT >= 28 ? pi.getLongVersionCode() : pi.versionCode;
            SimpleDateFormat df = new SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US);
            addKV("VERSION", (pi.versionName == null ? "?" : pi.versionName) + "  (" + vc + ")");
            addKV("INSTALLED", df.format(new Date(pi.firstInstallTime)));
            addKV("UPDATED", df.format(new Date(pi.lastUpdateTime)));
            if (pi.applicationInfo != null) addKV("TARGET SDK", String.valueOf(pi.applicationInfo.targetSdkVersion));
        }
        int used = AppCap.usedTodayMin(this, pkg);
        addKV("TODAY USAGE", used >= 0 ? used + " min" : "usage access needed");
        AppRules.Rule r = AppRules.get(this, pkg);
        addKV("APP RULE", r.empty() ? "none" : AppRules.summary(r));
        String bucket = "";
        if (Priv.ready()) {
            try { bucket = bucketLabel(Priv.run("am get-standby-bucket " + pkg)); } catch (Throwable ignored) { }
        }
        if (!bucket.isEmpty()) addKV("STANDBY BUCKET", bucket);

        addSection("ACTIONS");
        final boolean isRestr = bucket.startsWith("RESTRICTED");
        addAction(isRestr ? "STANDBY BUCKET: RESTORE ACTIVE (SHIZUKU)" : "STANDBY BUCKET: DROP TO RESTRICTED (SHIZUKU)",
                isRestr ? HomeData.GREEN : HomeData.ORANGE, new Runnable() {
            public void run() {
                if (!Priv.ready()) { Metro.toast(AppInspectAct.this, "Needs Shizuku."); return; }
                final String target = isRestr ? "active" : "restricted";
                new Thread(new Runnable() { public void run() {
                    Priv.run("am set-standby-bucket " + pkg + " " + target);
                    runOnUiThread(new Runnable() { public void run() {
                        Metro.toast(AppInspectAct.this, "Standby bucket -> " + target.toUpperCase(Locale.US));
                        rebuild();
                    } });
                } }).start();
            }
        });
        final boolean sl = ShadeExtras.isSilentLog(this, pkg);
        addAction(sl ? "SILENT-LOG: ON (TAP TO RESTORE)" : "SILENT-LOG: OFF (TAP TO SILENCE)", sl ? HomeData.ORANGE : Metro.TEXT, new Runnable() {
            public void run() {
                boolean nowOn = ShadeExtras.toggleSilentLog(AppInspectAct.this, pkg);
                Metro.toast(AppInspectAct.this, nowOn ? "Silent-Log enabled" : "Silent-Log disabled");
                rebuild();
            }
        });
        addAction("FORCE STOP (SHIZUKU)", Metro.ACCENT, new Runnable() {
            public void run() {
                if (!Priv.ready()) { Metro.toast(AppInspectAct.this, "Needs Shizuku."); return; }
                new Thread(new Runnable() { public void run() {
                    Priv.run("am force-stop " + pkg);
                    runOnUiThread(new Runnable() { public void run() { Metro.toast(AppInspectAct.this, "Force-stopped " + pkg); } });
                } }).start();
            }
        });
        final boolean enabled = pi == null || pi.applicationInfo == null || pi.applicationInfo.enabled;
        addAction(enabled ? "FREEZE APP / DISABLE (SHIZUKU)" : "UNFREEZE APP / ENABLE (SHIZUKU)", enabled ? HomeData.RED : HomeData.GREEN, new Runnable() {
            public void run() {
                if (!Priv.ready()) { Metro.toast(AppInspectAct.this, "Needs Shizuku."); return; }
                new Thread(new Runnable() { public void run() {
                    Priv.run(enabled ? ("pm disable-user --user 0 " + pkg) : ("pm enable " + pkg));
                    runOnUiThread(new Runnable() { public void run() {
                        Metro.toast(AppInspectAct.this, (enabled ? "Frozen " : "Re-enabled ") + pkg);
                        rebuild();
                    } });
                } }).start();
            }
        });
        addAction("OPEN SYSTEM APP INFO", Metro.TEXT, new Runnable() {
            public void run() {
                try { startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", pkg, null))); }
                catch (Throwable ignored) { }
            }
        });

        addSection("GRANTED PERMISSIONS (TAP TO REVOKE VIA SHIZUKU)");
        ArrayList<String> granted = grantedPerms(pi);
        if (granted.isEmpty()) {
            body.addView(tv("No runtime permissions granted.", 12, Metro.DIM));
        } else {
            for (final String perm : granted) {
                addAction(shortPerm(perm) + "  \u00b7  " + perm, Metro.TEXT, new Runnable() {
                    public void run() {
                        if (!Priv.ready()) { Metro.toast(AppInspectAct.this, "Needs Shizuku to revoke."); return; }
                        new Thread(new Runnable() { public void run() {
                            Priv.run("pm revoke " + pkg + " " + perm);
                            runOnUiThread(new Runnable() { public void run() {
                                Metro.toast(AppInspectAct.this, "Revoked " + shortPerm(perm));
                                rebuild();
                            } });
                        } }).start();
                    }
                });
            }
        }
    }

    static String bucketLabel(String raw) {
        if (raw == null) return "";
        String t = raw.trim();
        try {
            int v = Integer.parseInt(t.replaceAll("[^0-9]", ""));
            if (v <= 10) return "ACTIVE (" + v + ")";
            if (v <= 20) return "WORKING_SET (" + v + ")";
            if (v <= 30) return "FREQUENT (" + v + ")";
            if (v <= 40) return "RARE (" + v + ")";
            return "RESTRICTED (" + v + ")";
        } catch (NumberFormatException e) { return t; }
    }

    static ArrayList<String> grantedPerms(PackageInfo pi) {
        ArrayList<String> out = new ArrayList<String>();
        if (pi == null || pi.requestedPermissions == null || pi.requestedPermissionsFlags == null) return out;
        int n = Math.min(pi.requestedPermissions.length, pi.requestedPermissionsFlags.length);
        for (int i = 0; i < n; i++) {
            if ((pi.requestedPermissionsFlags[i] & PackageInfo.REQUESTED_PERMISSION_GRANTED) != 0) {
                String p = pi.requestedPermissions[i];
                if (p != null && p.startsWith("android.permission.")) out.add(p);
            }
        }
        return out;
    }

    static String shortPerm(String perm) {
        if (perm == null) return "";
        int i = perm.lastIndexOf('.');
        return i >= 0 ? perm.substring(i + 1) : perm;
    }

    private void addSection(String name) {
        TextView t = tv(name, 11, Metro.ACCENT);
        t.setPadding(0, Math.round(18 * dp), 0, Math.round(6 * dp));
        body.addView(t);
        SubAppChrome.foldHead(this, t, name);
        View line = new View(this);
        line.setBackgroundColor(0x33FFFFFF);
        body.addView(line, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, Math.max(1, Math.round(dp))));
    }

    private void addKV(String k, String v) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setPadding(0, Math.round(6 * dp), 0, Math.round(4 * dp));
        TextView tk = tv(String.format(Locale.US, "%-13s", k), 11, Metro.DIM);
        TextView tv0 = tv(v, 12, Metro.TEXT);
        row.addView(tk);
        row.addView(tv0);
        body.addView(row);
    }

    private void addAction(String label, int col, final Runnable click) {
        TextView t = tv(label, 12, col);
        t.setPadding(0, Math.round(10 * dp), 0, Math.round(10 * dp));
        t.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { click.run(); } });
        body.addView(t);
    }

    private TextView tv(String s, float spSz, int col) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTypeface(mono);
        t.setTextSize(spSz);
        t.setTextColor(col);
        return t;
    }
}
