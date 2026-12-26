package com.tokyonight.hud.live;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Locale;

/**
 * Looking after the phone and TN-HUD itself:
 *
 *   self-healing   every minute: TN-HUD Link quiet for 10 minutes is asked to report again; Shizuku's binder lost is
 *                  attached again; a crash of TN-HUD is caught and kept (time, place in the code) for Diagnostics
 *   update watch   apps updated today, and the permissions an update added (a snapshot of each app's requested
 *                  permissions is kept and compared)
 *   storage        files over 100 MB, downloads untouched for 90 days, and near-duplicate photos (a 64-bit difference
 *                  hash of each photo's thumbnail; 4 bits or fewer apart)
 *   screenshots    grouped by the app they show (Samsung names them Screenshot_<date>_<app>), old ones (60 days) offered
 *                  for clearing; tickets and boarding passes (from travel and wallet apps) kept apart
 */
final class Care {
    static SharedPreferences sp(Context c) { return Prefs.of(c); }

    // ================================================================ self-healing
    static void installCrashLog(final Context c) {
        final Thread.UncaughtExceptionHandler prev = Thread.getDefaultUncaughtExceptionHandler();
        if (prev instanceof Keeper) return;
        Thread.setDefaultUncaughtExceptionHandler(new Keeper(c.getApplicationContext(), prev));
    }

    static final class Keeper implements Thread.UncaughtExceptionHandler {
        final Context c; final Thread.UncaughtExceptionHandler prev;
        Keeper(Context c, Thread.UncaughtExceptionHandler prev) { this.c = c; this.prev = prev; }
        public void uncaughtException(Thread t, Throwable e) {
            try {
                StackTraceElement[] st = e.getStackTrace();
                String where = st.length > 0 ? st[0].getClassName().replace("com.tokyonight.hud.live.", "") + "." + st[0].getMethodName() + ":" + st[0].getLineNumber() : "?";
                SharedPreferences p = sp(c);
                p.edit().putInt("crN", p.getInt("crN", 0) + 1).putLong("crAt", System.currentTimeMillis()).putString("crWhat", e.getClass().getSimpleName() + " at " + where).commit();
            } catch (Throwable ignored) { }
            if (prev != null) prev.uncaughtException(t, e);
        }
    }

    static long healedAt, hotAlertAt;

    /** Smart Charging & Thermal Guardian: 41°C cooldown alert/auto-60Hz + overnight alarm-aware 80%->100% top-up */
    static void guardianTick(final Context c, long now) {
        try {
            SharedPreferences sp = sp(c);
            android.content.Intent bi = c.registerReceiver(null, new android.content.IntentFilter(android.content.Intent.ACTION_BATTERY_CHANGED));
            if (bi == null) return;
            float tempC = bi.getIntExtra(android.os.BatteryManager.EXTRA_TEMPERATURE, 0) / 10f;
            boolean charging = bi.getIntExtra(android.os.BatteryManager.EXTRA_PLUGGED, 0) != 0;
            // 1. Thermal Guardian (>= 41.0°C)
            if (tempC >= 41.0f && now - hotAlertAt > 20 * 60_000L) {
                hotAlertAt = now;
                if (sp.getBoolean("batAutoCool", false) && Priv.ready()) {
                    Priv.runAsync("settings put system peak_refresh_rate 60.0 && settings put system min_refresh_rate 60.0", null);
                    Metro.toast(c, String.format(Locale.US, "Thermal Guardian (%.1f°C): dropped to 60 Hz", tempC));
                } else {
                    Metro.toast(c, String.format(Locale.US, "Battery warm (%.1f°C) — tap Battery deck to cool", tempC));
                }
            }
            // 2. Overnight alarm-aware 80% -> 100% top-up
            if (charging && sp.getBoolean("batOvernight", false) && Priv.ready()) {
                int hr = java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY);
                if (hr >= 22 || hr < 9) {
                    long alarmAt = HudBus.data != null ? HudBus.data.alarmAt : 0L;
                    boolean nearAlarm = alarmAt > now && (alarmAt - now) <= 45 * 60_000L;
                    int want = nearAlarm ? 0 : 1;
                    int cur = android.provider.Settings.Global.getInt(c.getContentResolver(), "protect_battery", -1);
                    if (cur != want) Priv.runAsync("settings put global protect_battery " + want, null);
                }
            }
            // 3. Scheduled GHOST Auto-Briefings (Morning Sweep 07:00-09:30, Nightly Chronicle Distill >= 22:00)
            int today = Days.day(now);
            int hrNow = java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY);
            if (sp.getBoolean("ghostAutoMorn", false) && hrNow >= 7 && hrNow < 10 && sp.getInt("ghostMornDay", 0) != today) {
                sp.edit().putInt("ghostMornDay", today).apply();
                postGhostBriefNotif(c, 5111, "GHOST // Morning Sweep Ready", "Tap to run daily brief + inbox triage", "daily brief then triage inbox");
            }
            if (sp.getBoolean("ghostAutoNight", false) && hrNow >= 22 && sp.getInt("ghostNightDay", 0) != today) {
                sp.edit().putInt("ghostNightDay", today).apply();
                postGhostBriefNotif(c, 5112, "GHOST // Nightly Distill Ready", "Tap to distil today's Chronicle to Journal.md", "distill today");
            }
        } catch (Throwable ignored) { }
    }

    private static void postGhostBriefNotif(Context c, int id, String title, String text, String askCmd) {
        try {
            android.app.NotificationManager nm = (android.app.NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
            if (nm == null) return;
            String ch = "ghost_brief";
            if (android.os.Build.VERSION.SDK_INT >= 26 && nm.getNotificationChannel(ch) == null) {
                nm.createNotificationChannel(new android.app.NotificationChannel(ch, "GHOST Auto-Briefings", android.app.NotificationManager.IMPORTANCE_LOW));
            }
            android.app.PendingIntent pi = android.app.PendingIntent.getActivity(c, id, AskAct.open(c, "text", askCmd),
                    android.app.PendingIntent.FLAG_UPDATE_CURRENT | android.app.PendingIntent.FLAG_IMMUTABLE);
            android.app.Notification.Builder nb = android.os.Build.VERSION.SDK_INT >= 26
                    ? new android.app.Notification.Builder(c, ch) : new android.app.Notification.Builder(c);
            int ico = c.getResources().getIdentifier("ic_stat", "drawable", c.getPackageName());
            nb.setSmallIcon(ico != 0 ? ico : android.R.drawable.ic_dialog_info).setContentTitle(title).setContentText(text).setContentIntent(pi).setAutoCancel(true);
            nm.notify(id, nb.build());
        } catch (Throwable ignored) { }
    }

    /** every minute (ShadeService) */
    static void heal(Context c) {
        long now = System.currentTimeMillis();
        if (now - healedAt < 60000L) return;
        healedAt = now;
        SharedPreferences p = sp(c);
        if (Link.installed(c) && now - Link.at > 10 * 60000L) { Link.send(c, "refresh", null, 0); p.edit().putInt("crHealLink", p.getInt("crHealLink", 0) + 1).apply(); }
        if (!Priv.available()) { try { Priv.attach(); } catch (Throwable ignored) { } }
        PrivacyShield.enforceIfEnabled(c);
        guardianTick(c, now);
        if (now - p.getLong("crCompactAt", 0) > 7 * 86400000L) {
            p.edit().putLong("crCompactAt", now).apply();
            final Context app = c.getApplicationContext();
            Bg.thread(new Runnable() { public void run() { compactLogs(app); } }, "tnhud-compact").start();
        }
    }

    /** weekly log compaction: prune old entries & deduplicate TSV logs without touching active data */
    static int compactLogs(Context c) {
        long now = System.currentTimeMillis();
        int removed = 0;
        removed += compactTsv(new java.io.File(c.getFilesDir(), "notelog.tsv"), now - 14 * 86400000L, 2000);
        removed += compactTsv(new java.io.File(c.getFilesDir(), "focus.tsv"), now - 366 * 86400000L, 4000);
        removed += compactTsv(new java.io.File(c.getFilesDir(), "incidents.tsv"), now - 90 * 86400000L, 1000);
        return removed;
    }

    static int compactTsv(java.io.File f, long minTs, int maxLines) {
        if (f == null || !f.exists() || f.length() == 0) return 0;
        ArrayList<String> kept = new ArrayList<String>();
        java.util.LinkedHashSet<String> seen = new java.util.LinkedHashSet<String>();
        int total = 0;
        try {
            java.io.BufferedReader r = new java.io.BufferedReader(new java.io.FileReader(f));
            for (String l; (l = r.readLine()) != null; ) {
                total++;
                String t = l.trim();
                if (t.isEmpty()) continue;
                int tab = t.indexOf('\t');
                if (tab > 0) {
                    try { if (Long.parseLong(t.substring(0, tab)) < minTs) continue; } catch (NumberFormatException ignored) { }
                }
                if (seen.add(t)) kept.add(t);
            }
            r.close();
            if (kept.size() > maxLines) kept = new ArrayList<String>(kept.subList(kept.size() - maxLines, kept.size()));
            if (kept.size() < total) {
                StringBuilder b = new StringBuilder();
                for (String s : kept) b.append(s).append('\n');
                java.io.FileWriter w = new java.io.FileWriter(f); w.write(b.toString()); w.close();
            }
            return Math.max(0, total - kept.size());
        } catch (Throwable ignored) { return 0; }
    }

    static volatile boolean prewarmed;

    /** async boot pre-warm: calendar events cache + top-20 app icons so first drawer open is instant */
    static void prewarm(final HudLauncher l) {
        if (prewarmed || l == null) return;
        prewarmed = true;
        final Context app = l.getApplicationContext();
        Bg.thread(new Runnable() { public void run() {
            try { HomeData.events(app); } catch (Throwable ignored) { }
            try {
                SharedPreferences p = sp(app);
                long now = System.currentTimeMillis();
                if (now - p.getLong("crCompactAt", 0) > 7 * 86400000L) {
                    p.edit().putLong("crCompactAt", now).apply();
                    compactLogs(app);
                }
            } catch (Throwable ignored) { }
            l.h.post(new Runnable() { public void run() {
                try {
                    ArrayList<HudLauncher.App> top = new ArrayList<HudLauncher.App>(l.apps);
                    final long now = System.currentTimeMillis();
                    java.util.Collections.sort(top, new java.util.Comparator<HudLauncher.App>() {
                        public int compare(HudLauncher.App a, HudLauncher.App b) { return Float.compare(b.now(now), a.now(now)); }
                    });
                    int n = Math.min(20, top.size());
                    for (int i = 0; i < n; i++) {
                        HudLauncher.App a = top.get(i);
                        if (!l.hidden(a) && l.icons.get(a.key) == null) l.loadIcon(a, null);
                    }
                } catch (Throwable ignored) { }
            } });
        } }, "tnhud-prewarm").start();
    }

    static String health(Context c) {
        SharedPreferences p = sp(c);
        int n = p.getInt("crN", 0);
        StringBuilder b = new StringBuilder();
        b.append(n == 0 ? "No crashes caught" : n + " crash" + (n == 1 ? "" : "es") + ", last " + new java.text.SimpleDateFormat("d MMM HH:mm", Locale.getDefault()).format(new java.util.Date(p.getLong("crAt", 0))) + ": " + p.getString("crWhat", ""));
        String ex = Exits.told(p); if (!ex.isEmpty()) b.append('\n').append(ex);
        int hl = p.getInt("crHealLink", 0);
        if (hl > 0) b.append("\nTN-HUD Link woken ").append(hl).append(hl == 1 ? " time" : " times");
        return b.toString();
    }

    // ================================================================ update watch
    static final class Update { String pkg, label; ArrayList<String> added = new ArrayList<String>(); }
    static volatile ArrayList<Update> updates = new ArrayList<Update>(); static volatile long updatesAt;

    /** apps updated in the last 24 h, with the permissions they now ask for that the last snapshot didn't have */
    static ArrayList<Update> updates(final Context c) {
        if (System.currentTimeMillis() - updatesAt < 30 * 60000L) return updates;
        updatesAt = System.currentTimeMillis();
        Bg.thread(new Runnable() { public void run() {
            ArrayList<Update> out = new ArrayList<Update>();
            android.content.pm.PackageManager pm = c.getPackageManager();
            java.io.File snap = new java.io.File(c.getFilesDir(), "perms.snap");
            HashMap<String, String> old = new HashMap<String, String>();
            try { java.io.BufferedReader r = new java.io.BufferedReader(new java.io.FileReader(snap)); for (String l; (l = r.readLine()) != null; ) { int i = l.indexOf('\t'); if (i > 0) old.put(l.substring(0, i), l.substring(i + 1)); } r.close(); } catch (Throwable ignored) { }
            StringBuilder nw = new StringBuilder();
            android.content.Intent q = new android.content.Intent(android.content.Intent.ACTION_MAIN).addCategory(android.content.Intent.CATEGORY_LAUNCHER);
            java.util.Set<String> pkgs = new java.util.TreeSet<String>();
            for (android.content.pm.ResolveInfo ri : pm.queryIntentActivities(q, 0)) pkgs.add(ri.activityInfo.packageName);
            long now = System.currentTimeMillis();
            for (String pkg : pkgs) {
                try {
                    android.content.pm.PackageInfo pi = pm.getPackageInfo(pkg, android.content.pm.PackageManager.GET_PERMISSIONS);
                    java.util.TreeSet<String> ps = new java.util.TreeSet<String>();
                    if (pi.requestedPermissions != null) for (String x : pi.requestedPermissions) ps.add(x.replace("android.permission.", ""));
                    String flat = android.text.TextUtils.join(",", ps);
                    nw.append(pkg).append('\t').append(flat).append('\n');
                    if (now - pi.lastUpdateTime > 86400000L || now - pi.firstInstallTime < 86400000L) continue;
                    Update u = new Update(); u.pkg = pkg; u.label = pm.getApplicationLabel(pi.applicationInfo).toString();
                    String was = old.get(pkg);
                    if (was != null) { java.util.Set<String> w = new java.util.HashSet<String>(java.util.Arrays.asList(was.split(","))); for (String x : ps) if (!w.contains(x) && !x.isEmpty()) u.added.add(x); }
                    out.add(u);
                } catch (Throwable ignored) { }
            }
            try { java.io.FileOutputStream o = new java.io.FileOutputStream(snap); o.write(nw.toString().getBytes("UTF-8")); o.close(); } catch (Throwable e) { Incidents.fail(c, "Care write", e); }
            if (!out.isEmpty() || old.isEmpty()) updates = out;
        } }).start();
        return updates;
    }

    // ================================================================ storage
    static final class Item { String path, what; long bytes, when; android.net.Uri uri; }

    /** big files and old downloads (through Shizuku's shell, which sees all of shared storage). Blocking */
    static ArrayList<Item> bulky() {
        ArrayList<Item> out = new ArrayList<Item>();
        if (!Priv.ready()) return out;
        String o = Priv.run("find /sdcard -type f -size +100M -not -path '*/Android/*' -exec stat -c '%s %Y %n' {} + 2>/dev/null; echo ===; find /sdcard/Download -maxdepth 1 -type f -mtime +90 -exec stat -c '%s %Y %n' {} + 2>/dev/null");
        if (o == null) return out;
        boolean old = false;
        for (String l : o.split("\n")) {
            if (l.trim().equals("===")) { old = true; continue; }
            String[] f = l.trim().split(" ", 3);
            if (f.length < 3) continue;
            try { Item it = new Item(); it.bytes = Long.parseLong(f[0]); it.when = Long.parseLong(f[1]) * 1000; it.path = f[2]; it.what = old ? "old download" : "large file"; out.add(it); } catch (NumberFormatException ignored) { }
        }
        return out;
    }

    /** the last result (null until the first check) and when; the Phone page shows it at once and checks again behind it */
    static volatile ArrayList<ArrayList<Item>> dupLast; static volatile long dupAt; static volatile boolean dupBusy;

    /** check again in the background when the last check is over 10 minutes old; ready runs on a worker thread when done */
    static void duplicatesSoon(final Context c, final Runnable ready) {
        if (dupBusy || (dupLast != null && System.currentTimeMillis() - dupAt < 10 * 60000L)) return;
        dupBusy = true;
        Bg.thread(new Runnable() { public void run() {
            try { dupLast = duplicates(c); dupAt = System.currentTimeMillis(); } catch (Throwable ignored) { }
            dupBusy = false;
            if (ready != null) ready.run();
        } }).start();
    }

    /** each photo's 64-bit hash, kept by MediaStore id and modification time (files/dhash.tsv) so only new photos are read */
    static java.util.HashMap<String, Long> hashCache(Context c) {
        java.util.HashMap<String, Long> m = new java.util.HashMap<String, Long>();
        try {
            java.io.BufferedReader r = new java.io.BufferedReader(new java.io.FileReader(new java.io.File(c.getFilesDir(), "dhash.tsv")));
            for (String l; (l = r.readLine()) != null; ) { int t = l.indexOf('\t'); if (t > 0) m.put(l.substring(0, t), Long.parseLong(l.substring(t + 1))); }
            r.close();
        } catch (Throwable ignored) { }
        return m;
    }

    /** near-duplicate photos: groups of two or more (the newest first), from MediaStore thumbnails (hashes kept). Blocking */
    static ArrayList<ArrayList<Item>> duplicates(Context c) {
        java.util.HashMap<String, Long> cache = hashCache(c), keep = new java.util.HashMap<String, Long>();
        ArrayList<ArrayList<Item>> groups = new ArrayList<ArrayList<Item>>();
        ArrayList<long[]> hashes = new ArrayList<long[]>(); ArrayList<Item> items = new ArrayList<Item>();
        android.database.Cursor q = null;
        try {
            q = c.getContentResolver().query(android.provider.MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                    new String[]{android.provider.MediaStore.Images.Media._ID, android.provider.MediaStore.Images.Media.DATA, android.provider.MediaStore.Images.Media.SIZE, android.provider.MediaStore.Images.Media.DATE_TAKEN,
                            android.provider.MediaStore.Images.Media.DATE_MODIFIED},
                    null, null, android.provider.MediaStore.Images.Media.DATE_TAKEN + " DESC");
            int n = 0;
            while (q != null && q.moveToNext() && n++ < 3000) {
                android.net.Uri u = android.content.ContentUris.withAppendedId(android.provider.MediaStore.Images.Media.EXTERNAL_CONTENT_URI, q.getLong(0));
                String ck = q.getLong(0) + ":" + q.getLong(4);
                Long ch = cache.get(ck);
                long h;
                if (ch != null) h = ch;
                else {
                    android.graphics.Bitmap b = null;
                    try { b = c.getContentResolver().loadThumbnail(u, new android.util.Size(64, 64), null); } catch (Throwable ignored) { }
                    if (b == null) continue;
                    h = dhash(b); b.recycle();
                }
                keep.put(ck, h);
                Item it = new Item(); it.uri = u; it.path = q.getString(1); it.bytes = q.getLong(2); it.when = q.getLong(3); it.what = "photo";
                hashes.add(new long[]{h}); items.add(it);
            }
        } catch (Throwable ignored) { } finally { if (q != null) q.close(); }
        try {                                                         // the hashes of the photos still there, for next time
            StringBuilder sb = new StringBuilder();
            for (java.util.Map.Entry<String, Long> e : keep.entrySet()) sb.append(e.getKey()).append('\t').append(e.getValue()).append('\n');
            java.io.FileWriter w = new java.io.FileWriter(new java.io.File(c.getFilesDir(), "dhash.tsv")); w.write(sb.toString()); w.close();
        } catch (Throwable ignored) { }
        boolean[] used = new boolean[items.size()];
        for (int i = 0; i < items.size(); i++) {
            if (used[i]) continue;
            ArrayList<Item> g = null;
            for (int j = i + 1; j < items.size() && j < i + 60; j++) {          // near in time: bursts and re-saves
                if (used[j] || Long.bitCount(hashes.get(i)[0] ^ hashes.get(j)[0]) > 4) continue;
                if (g == null) { g = new ArrayList<Item>(); g.add(items.get(i)); used[i] = true; }
                g.add(items.get(j)); used[j] = true;
            }
            if (g != null) groups.add(g);
        }
        return groups;
    }

    /** 64-bit difference hash: a 9 x 8 grey thumbnail, each bit says whether a pixel is brighter than its right neighbour */
    static long dhash(android.graphics.Bitmap b) {
        android.graphics.Bitmap s = android.graphics.Bitmap.createScaledBitmap(b, 9, 8, true);
        long h = 0;
        for (int y = 0; y < 8; y++) for (int x = 0; x < 8; x++) {
            int a = s.getPixel(x, y), z = s.getPixel(x + 1, y);
            int la = ((a >> 16) & 255) * 3 + ((a >> 8) & 255) * 6 + (a & 255), lz = ((z >> 16) & 255) * 3 + ((z >> 8) & 255) * 6 + (z & 255);
            h = (h << 1) | (la > lz ? 1 : 0);
        }
        s.recycle();
        return h;
    }

    // ================================================================ screenshots
    static final java.util.regex.Pattern SHOT = java.util.regex.Pattern.compile("(?i)screenshot_\\d{8}[-_]\\d{6}(?:_(.+?))?\\.(?:jpg|png)$");
    static final String[] TICKET_APP = {"wallet", "bahn", "db navigator", "ryanair", "lufthansa", "eurowings", "boarding", "trainline", "flix", "entur", "vy", "kvv", "rnv", "hafas", "pkpass"};

    static final class Shots { HashMap<String, ArrayList<Item>> byApp = new HashMap<String, ArrayList<Item>>(); ArrayList<Item> old = new ArrayList<Item>(), tickets = new ArrayList<Item>(); long oldBytes; }

    /** screenshots in MediaStore, by the app in their name; the old ones (60 days, not tickets). Blocking */
    static Shots screenshots(Context c) {
        Shots s = new Shots();
        android.database.Cursor q = null;
        long now = System.currentTimeMillis();
        try {
            q = c.getContentResolver().query(android.provider.MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                    new String[]{android.provider.MediaStore.Images.Media._ID, android.provider.MediaStore.Images.Media.DISPLAY_NAME, android.provider.MediaStore.Images.Media.SIZE, android.provider.MediaStore.Images.Media.DATE_ADDED},
                    android.provider.MediaStore.Images.Media.DISPLAY_NAME + " LIKE 'Screenshot%'", null, android.provider.MediaStore.Images.Media.DATE_ADDED + " DESC");
            while (q != null && q.moveToNext()) {
                java.util.regex.Matcher m = SHOT.matcher(q.getString(1));
                if (!m.find()) continue;
                Item it = new Item(); it.uri = android.content.ContentUris.withAppendedId(android.provider.MediaStore.Images.Media.EXTERNAL_CONTENT_URI, q.getLong(0));
                it.path = q.getString(1); it.bytes = q.getLong(2); it.when = q.getLong(3) * 1000;
                String app = m.group(1) == null ? "Other" : m.group(1).replace('_', ' ');
                it.what = app;
                ArrayList<Item> L = s.byApp.get(app); if (L == null) s.byApp.put(app, L = new ArrayList<Item>()); L.add(it);
                boolean ticket = false; for (String t : TICKET_APP) if (app.toLowerCase(Locale.ROOT).contains(t)) ticket = true;
                if (ticket) s.tickets.add(it);
                else if (now - it.when > 60 * 86400000L) { s.old.add(it); s.oldBytes += it.bytes; }
            }
        } catch (Throwable ignored) { } finally { if (q != null) q.close(); }
        return s;
    }

    /** delete files through Shizuku's shell (paths) and ask MediaStore to forget them. Blocking */
    static int delete(Context c, ArrayList<Item> L) {
        int n = 0;
        StringBuilder cmd = new StringBuilder();
        for (Item it : L) {
            String p = it.path;
            if (it.uri != null && (p == null || !p.startsWith("/"))) {
                android.database.Cursor q = null;
                try { q = c.getContentResolver().query(it.uri, new String[]{android.provider.MediaStore.MediaColumns.DATA}, null, null, null); if (q != null && q.moveToFirst()) p = q.getString(0); } catch (Throwable ignored) { } finally { if (q != null) q.close(); }
            }
            if (p == null || !p.startsWith("/storage/") && !p.startsWith("/sdcard/")) continue;
            cmd.append("rm -f '").append(p.replace("'", "'\\''")).append("' && echo ok; ");
        }
        if (cmd.length() == 0 || !Priv.ready()) return 0;
        String o = Priv.run(cmd.toString());
        if (o != null) for (String l : o.split("\n")) if (l.trim().equals("ok")) n++;
        Priv.run("content call --uri content://media/ --method scan_volume --arg external_primary");
        return n;
    }

    static String size(long b) { return b >= 1L << 30 ? String.format(Locale.US, "%.1f GB", b / (double) (1L << 30)) : b >= 1L << 20 ? String.format(Locale.US, "%.0f MB", b / (double) (1L << 20)) : String.format(Locale.US, "%.0f KB", b / 1024.0); }

    /** safely trims Android app caches via Shizuku ("pm trim-caches 999G") and reports freed space. Blocking */
    static String trimCaches() {
        if (!Priv.ready()) return "Needs Shizuku to trim app caches.";
        long before = freeDataBytes();
        Priv.run("pm trim-caches 999G");
        long after = freeDataBytes();
        long freed = Math.max(0L, after - before);
        return freed > 1024 * 1024L ? "Trimmed app caches: freed " + size(freed) + "." : "App caches trimmed (already clean).";
    }

    private static long freeDataBytes() {
        try {
            android.os.StatFs sf = new android.os.StatFs(android.os.Environment.getDataDirectory().getPath());
            return sf.getAvailableBytes();
        } catch (Throwable t) { return 0L; }
    }
}
