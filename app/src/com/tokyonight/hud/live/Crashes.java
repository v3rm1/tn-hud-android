package com.tokyonight.hud.live;

import android.content.Context;
import android.content.Intent;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * What crashed or stopped responding on the phone, in any app: Android's event log (am_crash and am_anr, read through the shell Shizuku gives with
 * `logcat -b events`) grouped by app for the last day, as one dock row: "3 apps · 5 crashes today" with a line for each app (the count, the exception, the
 * time). A tap on a line offers the app's info page, disabling the app (with an undo), or ignoring its crashes for a week. The log is read at most every
 * five minutes, off the main thread; TN-HUD's own crashes are listed too, as "tn-hud". Without Shizuku there is no row.
 */
final class Crashes {
    private Crashes() { }

    static final class App { String pkg, label, last = ""; int crashes, anrs; long at; }

    static final Pattern EV = Pattern.compile("^(\\d+)\\.\\d+\\s+\\d+\\s+\\d+\\s+\\w\\s+am_(crash|anr)\\s*:\\s*\\[(-?\\d+),(-?\\d+),([^,]+),(-?\\d+),(.*)\\]\\s*$");

    static volatile ArrayList<App> cache = new ArrayList<App>(); static volatile long readAt; static volatile boolean busy;

    /** the events of the last 24 h by app, most recent first (pure: the text of `logcat -b events -d -v epoch -s am_crash:I am_anr:I`) */
    static ArrayList<App> parse(String log, long now, java.util.Map<String, String> labels) {
        LinkedHashMap<String, App> m = new LinkedHashMap<String, App>();
        if (log == null) return new ArrayList<App>();
        for (String ln : log.split("\n")) {
            Matcher x = EV.matcher(ln.trim());
            if (!x.find()) continue;
            long at;
            try { at = Long.parseLong(x.group(1)) * 1000L; } catch (NumberFormatException e) { continue; }
            if (now - at > 86400000L) continue;
            String pkg = x.group(5), rest = x.group(7);
            App a = m.get(pkg);
            if (a == null) { a = new App(); a.pkg = pkg; a.label = labels != null && labels.containsKey(pkg) ? labels.get(pkg) : pkg; m.put(pkg, a); }
            if (x.group(2).equals("crash")) {
                a.crashes++;
                String[] f = rest.split(",", 2);                                   // the exception, then message and file
                String ex = f[0];
                if (at >= a.at) { a.at = at; a.last = ex.substring(ex.lastIndexOf('.') + 1); }
            } else {
                a.anrs++;
                if (at >= a.at) { a.at = at; a.last = "not responding"; }
            }
        }
        ArrayList<App> L = new ArrayList<App>(m.values());
        java.util.Collections.sort(L, new java.util.Comparator<App>() { public int compare(App p, App q) { return Long.compare(q.at, p.at); } });
        return L;
    }

    /** the apps with events in the last day, minus those ignored; reads the log in the background when it is stale */
    static ArrayList<App> today(final Context c) {
        long now = System.currentTimeMillis();
        if (Priv.ready() && !busy && now - readAt > 300000L) {
            busy = true; readAt = now;
            Bg.thread(new Runnable() { public void run() {
                try {
                    String log = Priv.run("logcat -b events -d -v epoch -s am_crash:I am_anr:I 2>&1");
                    java.util.HashMap<String, String> lab = new java.util.HashMap<String, String>();
                    android.content.pm.PackageManager pm = c.getPackageManager();
                    ArrayList<App> L = parse(log, System.currentTimeMillis(), null);
                    for (App a : L) { try { lab.put(a.pkg, String.valueOf(pm.getApplicationLabel(pm.getApplicationInfo(a.pkg, 0))).toLowerCase(Locale.getDefault())); } catch (Throwable ignored) { } }
                    for (App a : L) if (lab.containsKey(a.pkg)) a.label = lab.get(a.pkg);
                    if (c.getPackageName().equals("com.tokyonight.hud.live")) for (App a : L) if (a.pkg.equals(c.getPackageName())) a.label = "tn-hud";
                    cache = L;
                } catch (Throwable ignored) { } finally { busy = false; }
            } }, "tnhud-crashes").start();
        }
        ArrayList<App> out = new ArrayList<App>();
        long now2 = System.currentTimeMillis();
        for (App a : cache) if (now2 - a.at < 86400000L && now2 - Prefs.of(c).getLong("crIgn_" + a.pkg, 0) > 7 * 86400000L) out.add(a);
        return out;
    }

    /** the dock's row, or null when nothing crashed (or no Shizuku) */
    static HomeData.Row row(final Context c, final MetroStart ms) {
        if (ms == null) return null;
        ArrayList<App> L = today(c);
        if (L.isEmpty()) return null;
        int n = 0; for (App a : L) n += a.crashes + a.anrs;
        HomeData.Row r = new HomeData.Row("crashes");
        r.value = L.size() + (L.size() == 1 ? " app" : " apps");
        r.right = n + (n == 1 ? " event" : " events") + " today";
        r.col = n >= 6 ? HomeData.RED : HomeData.ORANGE;
        java.text.SimpleDateFormat hm = new java.text.SimpleDateFormat("HH:mm", Locale.UK);
        for (final App a : L) {
            String what = (a.crashes > 0 ? a.crashes + (a.crashes == 1 ? " crash" : " crashes") : "") + (a.crashes > 0 && a.anrs > 0 ? ", " : "") + (a.anrs > 0 ? a.anrs + " not responding" : "");
            r.detail.add(new Object[]{a.label + " · " + what + " · " + a.last.toLowerCase(Locale.ROOT) + " " + hm.format(new java.util.Date(a.at)),
                    new Runnable() { public void run() { menu(ms, c, a); } },
                    new Runnable() { public void run() { Prefs.of(c).edit().putLong("crIgn_" + a.pkg, System.currentTimeMillis()).apply(); readAt = 0; } }});   // a swipe: ignored for a week
        }
        return r;
    }

    static void menu(final MetroStart ms, final Context c, final App a) {
        boolean own = a.pkg.equals(c.getPackageName());
        String[] items = own ? new String[]{"app info", "ignore for a week"} : new String[]{"app info", "disable the app", "ignore for a week"};
        ms.l.glass().list(a.label + " · " + a.pkg, "CRASHES", items, -1, new Glass.Pick() { public void on(int w) {
            String it = w < items.length ? items[w] : "";
            if (it.equals("app info")) ms.startIntent(new Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, android.net.Uri.parse("package:" + a.pkg)));
            else if (it.equals("ignore for a week")) {
                Prefs.of(c).edit().putLong("crIgn_" + a.pkg, System.currentTimeMillis()).apply();
                readAt = 0;
                if (ms.homeView != null) ms.homeView.refresh(true);
            }
            else if (it.equals("disable the app")) {
                if (!Priv.ready() || !a.pkg.matches("[A-Za-z0-9._]+")) { Metro.toast(c, "Needs Shizuku"); return; }
                Bg.thread(new Runnable() { public void run() {
                    Priv.run("pm disable-user --user 0 " + a.pkg + " 2>&1"); readAt = 0;
                    ms.l.runOnUiThread(new Runnable() { public void run() {
                        Undo.offer(ms, a.label + " disabled", new Runnable() {
                            public void run() {
                                Bg.thread(new Runnable() { public void run() { Priv.run("pm enable --user 0 " + a.pkg + " 2>&1"); } }).start();
                            }
                        });
                        if (ms.homeView != null) ms.homeView.refresh(true);
                    } });
                } }).start();
            }
        } }).show();
    }
}
