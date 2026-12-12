package com.tokyonight.hud.live;

import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageInfo;
import android.content.pm.PackageInstaller;
import android.content.pm.PackageManager;

import java.io.File;
import java.util.ArrayList;

/**
 * Updates from GitHub: the rolling "nightly" pre-release CI makes on every push to main carries versions.txt
 * ("live 239", "icons 5", "link 14", "sha <commit>") beside the APKs. TN-HUD compares those with what is installed
 * (Icons and Link only when they are installed), shows what changed (whatsnew.txt at that commit, from
 * raw.githubusercontent.com), downloads the newer APKs over https, checks each one (package name, a newer versionCode,
 * the same signing certificate as the installed copy) and hands it to Android's package installer, which asks before
 * installing. TN-HUD itself goes last, since installing it ends this process.
 *
 * Every 6 hours (Settings › Backup & about › Updates, on by default) AlertJob checks and posts a notification for a
 * version not announced before. GitHub sees only the phone's IP address.
 */
final class Updates {
    static final String REPO = "v3rm1/tn-hud-android";
    static final String BASE = "https://github.com/" + REPO + "/releases/download/nightly/";
    static final String ICONS = "com.tokyonight.hud.icons";
    static final int NOTE_ID = 7300;

    /** one APK that is newer on GitHub than on the phone */
    static final class Apk {
        final String name, pkg, file; final int remote, local;
        Apk(String name, String pkg, String file, int remote, int local) { this.name = name; this.pkg = pkg; this.file = file; this.remote = remote; this.local = local; }
    }

    static final class Info { String sha; final ArrayList<Apk> newer = new ArrayList<Apk>(); String changes; }

    static int installed(Context c, String pkg) {
        try { return c.getPackageManager().getPackageInfo(pkg, 0).versionCode; } catch (Throwable t) { return -1; }
    }

    /** what is newer on GitHub (network; not on the main thread); null when GitHub can't be reached */
    static Info check(Context c) {
        Info in = new Info();
        try {
            java.util.HashMap<String, String> v = new java.util.HashMap<String, String>();
            for (String line : Sky.get(BASE + "versions.txt").split("\n")) {
                String[] f = line.trim().split("\\s+");
                if (f.length == 2) v.put(f[0], f[1]);
            }
            in.sha = v.get("sha");
            add(c, in, v, "live", "TN-HUD", c.getPackageName(), "TN-HUD-Live.apk");
            add(c, in, v, "link", "TN-HUD Link", Link.PKG, "TN-HUD-Link.apk");
            add(c, in, v, "icons", "TN-HUD Icons", ICONS, "TN-HUD-Icons.apk");
        } catch (Throwable t) { return null; }
        int mine = installed(c, c.getPackageName());
        if (in.sha != null && in.sha.matches("[0-9a-f]{7,40}") && !in.newer.isEmpty()) {
            try { in.changes = changes(Sky.get("https://raw.githubusercontent.com/" + REPO + "/" + in.sha + "/app/assets/whatsnew.txt"), mine); }
            catch (Throwable ignored) { }
        }
        Prefs.of(c).edit().putLong("upChecked", System.currentTimeMillis()).apply();
        return in;
    }

    static void add(Context c, Info in, java.util.HashMap<String, String> v, String key, String name, String pkg, String file) {
        int remote;
        try { remote = Integer.parseInt(v.get(key)); } catch (Throwable t) { return; }
        int local = installed(c, pkg);
        if (local < 0 && !pkg.equals(c.getPackageName())) return;        // Icons and Link only when you use them
        if (remote > local) in.newer.add(new Apk(name, pkg, file, remote, local));
    }

    /** whatsnew.txt's entries newer than versionCode 'since', oldest first */
    static String changes(String all, int since) {
        StringBuilder b = new StringBuilder();
        boolean take = false;
        for (String line : all.split("\n")) {
            String t = line.trim();
            if (t.matches("[0-9]+")) { take = Integer.parseInt(t) > since; continue; }
            if (take && !t.isEmpty()) b.append("• ").append(t).append('\n');
        }
        return b.length() == 0 ? null : b.toString().trim();
    }

    /** one line for the settings card */
    static String summary(Info in) {
        if (in == null) return "GitHub can't be reached; try again later.";
        if (in.newer.isEmpty()) return "Up to date.";
        StringBuilder b = new StringBuilder();
        for (Apk a : in.newer) {
            if (b.length() > 0) b.append('\n');
            b.append(a.name).append(": ").append(a.local < 0 ? "?" : String.valueOf(a.local)).append(" → ").append(a.remote);
        }
        return b.toString();
    }

    // ---------------------------------------------------------------- every 6 hours (AlertJob)

    static void daily(Context c) {
        SharedPreferences p = Prefs.of(c);
        if (!p.getBoolean("upAuto", true) || System.currentTimeMillis() - p.getLong("upAutoAt", 0) < 6 * 3600000L) return;   // every 6 hours; a check by hand doesn't delay it
        p.edit().putLong("upAutoAt", System.currentTimeMillis()).apply();
        Info in = check(c);
        if (in == null || in.newer.isEmpty()) return;
        StringBuilder key = new StringBuilder();
        for (Apk a : in.newer) key.append(a.pkg).append(a.remote).append(' ');
        if (key.toString().equals(p.getString("upAnnounced", ""))) return;   // each version is announced once
        p.edit().putString("upAnnounced", key.toString()).apply();
        Apk first = in.newer.get(0);
        String title = in.newer.size() == 1 ? first.name + " " + first.remote + " is ready" : "TN-HUD updates are ready";
        Alerts.notify(c, NOTE_ID, title, in.changes != null ? in.changes : summary(in),
                new Intent(c, SetWallpaper.class).putExtra("group", "Backup & about"));
    }

    // ---------------------------------------------------------------- installing

    interface Progress { void on(String state); }

    /** a phone or VoIP call is on (Telecom), or the in-call screen has a call */
    static boolean inCall(Context c) {
        if (InCall.instance != null && !InCall.calls.isEmpty()) return true;
        try { return ((android.telecom.TelecomManager) c.getSystemService(Context.TELECOM_SERVICE)).isInCall(); } catch (Throwable t) { return false; }
    }

    /** download, check and install every newer APK (network; not on the main thread). TN-HUD itself goes last. */
    static void install(Context c, Info in, Progress pr) {
        if (inCall(c)) {                                               // installing kills TN-HUD, and with it the call screen: Android doesn't bring it back
            pr.on("You're on a call: install after it ends (an update now would close the call screen for the rest of the call).");
            return;
        }
        if (android.os.Build.VERSION.SDK_INT >= 26) {
            boolean can = true;
            can = c.getPackageManager().canRequestPackageInstalls();
            if (!can) {
                pr.on("Allow TN-HUD to install apps, then tap Install again.");
                try {
                    c.startActivity(new Intent("android.settings.MANAGE_UNKNOWN_APP_SOURCES", android.net.Uri.parse("package:" + c.getPackageName())).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                } catch (Throwable ignored) { }
                return;
            }
        }
        ArrayList<Apk> order = new ArrayList<Apk>();
        for (Apk a : in.newer) if (!a.pkg.equals(c.getPackageName())) order.add(a);
        for (Apk a : in.newer) if (a.pkg.equals(c.getPackageName())) order.add(a);
        File dir = new File(c.getCacheDir(), "updates");
        dir.mkdirs();
        File[] old = dir.listFiles();
        if (old != null) for (File f : old) f.delete();
        StringBuilder queue = new StringBuilder();
        for (Apk a : order) {
            pr.on("Downloading " + a.name + " " + a.remote + "…");
            File f = new File(dir, a.file);
            try { download(BASE + a.file, f); }
            catch (Throwable t) { pr.on("Download of " + a.name + " failed: " + t.getMessage()); return; }
            String bad = verify(c, f, a);
            if (bad != null) { f.delete(); pr.on(a.name + " not installed: " + bad); return; }
            if (queue.length() > 0) queue.append('\n');
            queue.append(f.getAbsolutePath()).append('\t').append(a.name);
        }
        Prefs.of(c).edit().putString("upQueue", queue.toString()).apply();
        pr.on("Android asks before installing each one.");
        next(c);
    }

    static void download(String url, File to) throws Exception {
        java.net.HttpURLConnection h = (java.net.HttpURLConnection) new java.net.URL(url).openConnection();
        h.setRequestProperty("User-Agent", "tn-hud-android/1.0");
        h.setConnectTimeout(15000); h.setReadTimeout(60000);
        h.setInstanceFollowRedirects(true);                              // github.com → its download host, https both ways
        if (h.getResponseCode() != 200) throw new java.io.IOException("HTTP " + h.getResponseCode());
        if (!"https".equals(h.getURL().getProtocol())) throw new java.io.IOException("not https");
        java.io.InputStream in = h.getInputStream();
        java.io.FileOutputStream o = new java.io.FileOutputStream(to);
        try {
            byte[] b = new byte[65536]; int n; long all = 0;
            while ((n = in.read(b)) > 0) { o.write(b, 0, n); all += n; if (all > 64L << 20) throw new java.io.IOException("too large"); }
        } finally { o.close(); in.close(); }
    }

    /** null when f is the package we expect, newer than the installed one and signed by the same key */
    @SuppressWarnings("deprecation")
    static String verify(Context c, File f, Apk a) {
        PackageManager pm = c.getPackageManager();
        PackageInfo got = pm.getPackageArchiveInfo(f.getAbsolutePath(), PackageManager.GET_SIGNATURES);
        if (got == null) return "not a readable APK";
        if (!a.pkg.equals(got.packageName)) return "wrong package " + got.packageName;
        if (got.versionCode <= a.local) return "not newer (" + got.versionCode + ")";
        if (a.local >= 0) {
            try {
                PackageInfo have = pm.getPackageInfo(a.pkg, PackageManager.GET_SIGNATURES);
                if (got.signatures != null && got.signatures.length > 0 && !java.util.Arrays.equals(have.signatures, got.signatures))
                    return "signed with a different key";
            } catch (Throwable t) { return "can't read the installed copy"; }
        }
        return null;                                                     // Android refuses a different key in any case
    }

    /** hand the next queued APK to the package installer */
    static void next(Context c) {
        SharedPreferences p = Prefs.of(c);
        String q = p.getString("upQueue", "");
        if (q.isEmpty()) return;
        int nl = q.indexOf('\n');
        String head = nl < 0 ? q : q.substring(0, nl);
        p.edit().putString("upQueue", nl < 0 ? "" : q.substring(nl + 1)).apply();
        String[] f = head.split("\t", 2);
        File apk = new File(f[0]);
        if (silentOk(c)) { silent(c, apk, f.length > 1 ? f[1] : "TN-HUD"); return; }
        prompt(c, apk, f);
    }

    /** Shizuku is allowed, the setting upSilent is on (the default), the battery isn't low and no call is on: the install runs as the shell, without Android's question */
    static boolean silentOk(Context c) {
        if (!Prefs.of(c).getBoolean("upSilent", true) || !Priv.ready() || inCall(c)) return false;
        HudRenderer.Data d = HudBus.data;
        return d == null || d.charging || d.battery >= 20;               // an install that kills TN-HUD half way on a dying battery is the worst time
    }

    /** `pm install -r` as the shell, from a file it can read (the app's own cache isn't); a failure falls back to Android's installer and its question */
    static void silent(final Context c0, final File apk, final String name) {
        final Context c = c0.getApplicationContext();
        new Thread(new Runnable() { public void run() {
            File dir = c.getExternalCacheDir();
            File to = dir == null ? null : new File(dir, "silent-" + apk.getName());
            String out = null;
            try {
                if (to != null) {
                    dir.mkdirs();
                    java.io.FileInputStream in = new java.io.FileInputStream(apk); java.io.FileOutputStream o = new java.io.FileOutputStream(to);
                    try { byte[] b = new byte[65536]; int n; while ((n = in.read(b)) > 0) o.write(b, 0, n); } finally { in.close(); o.close(); }
                    to.setReadable(true, false);
                    out = Priv.run("pm install -r '" + to.getAbsolutePath().replace("'", "") + "' 2>&1");
                }
            } catch (Throwable ignored) { }
            if (to != null) to.delete();
            if (out != null && out.contains("Success")) {
                apk.delete();
                say(c, name + " updated without asking");
                next(c);                                                  // TN-HUD itself is last: its process ends with the install
            } else {
                String why = out == null ? "" : out.trim().replaceAll("\\s+", " ");
                if (why.length() > 90) why = why.substring(0, 90);
                say(c, "Silent install of " + name + " didn't go (" + (why.isEmpty() ? "no answer" : why) + "); Android will ask");
                prompt(c, apk, new String[]{apk.getAbsolutePath(), name});
            }
        } }, "tnhud-silent-install").start();
    }

    /** Android's installer: it asks, then answers Rx */
    static void prompt(Context c, File apk, String[] f) {
        SharedPreferences p = Prefs.of(c);
        PackageInstaller.Session s = null;
        try {
            PackageInstaller pi = c.getPackageManager().getPackageInstaller();
            PackageInstaller.SessionParams sp = new PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL);
            sp.setSize(apk.length());
            int id = pi.createSession(sp);
            s = pi.openSession(id);
            java.io.OutputStream o = s.openWrite("base.apk", 0, apk.length());
            java.io.FileInputStream in = new java.io.FileInputStream(apk);
            try { byte[] b = new byte[65536]; int n; while ((n = in.read(b)) > 0) o.write(b, 0, n); s.fsync(o); }
            finally { in.close(); o.close(); }
            Intent done = new Intent(c, Rx.class).putExtra("name", f.length > 1 ? f[1] : "TN-HUD").putExtra("file", f[0]);
            int fl = PendingIntent.FLAG_UPDATE_CURRENT | (android.os.Build.VERSION.SDK_INT >= 31 ? 0x02000000 /* FLAG_MUTABLE: the installer adds its status */ : 0);
            s.commit(PendingIntent.getBroadcast(c, id, done, fl).getIntentSender());
            s.close(); s = null;
        } catch (Throwable t) {
            if (s != null) try { s.abandon(); } catch (Throwable ignored) { }
            p.edit().remove("upQueue").apply();
            say(c, "Install failed: " + t.getMessage());
        }
    }

    static void say(final Context c, final String msg) {
        new android.os.Handler(android.os.Looper.getMainLooper()).post(new Runnable() { public void run() { Metro.toast(c, msg); } });
    }

    /** the package installer's answer: ask the user, go on with the next one, or say why it failed */
    public static class Rx extends BroadcastReceiver {
        @Override public void onReceive(Context c, Intent i) {
            int st = i.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE);
            String name = i.getStringExtra("name");
            if (st == PackageInstaller.STATUS_PENDING_USER_ACTION) {
                Intent ask = (Intent) i.getParcelableExtra(Intent.EXTRA_INTENT);
                if (ask != null) try { c.startActivity(ask.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); } catch (Throwable ignored) { }
                return;
            }
            String file = i.getStringExtra("file");
            if (file != null) new File(file).delete();
            if (st == PackageInstaller.STATUS_SUCCESS) {
                say(c, name + " updated");
                next(c);
            } else {
                Prefs.of(c).edit().remove("upQueue").apply();
                if (st != PackageInstaller.STATUS_FAILURE_ABORTED) {
                    String msg = i.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE);
                    say(c, name + " not updated" + (msg != null ? ": " + msg : ""));
                }
            }
        }
    }
}
