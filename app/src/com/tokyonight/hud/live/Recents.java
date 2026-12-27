package com.tokyonight.hud.live;

import android.content.Context;
import android.content.Intent;

import java.util.ArrayList;
import java.util.HashMap;

/**
 * The open apps, for the thread over apps (OverThread), which is the switcher: the system's own recents list (DUMP or Shizuku), else
 * rebuilt from Usage access; TN-HUD's own windows; two apps you hop between as a pair; where you left each; and what can be done with
 * one: back to it, side by side, in a window, close it.
 */
final class Recents {
    private Recents() { }

    static final class Item { String pkg, pkg2, label, state; long last, today; int col; Object task; Spaces.Space space; boolean closed; }      // task: one of TN-HUD's own windows, its ActivityManager.AppTask; space: the workspace it is in; closed: no app, a kept workspace with none open

    static boolean usageAllowed(Context c) {
        try {
            android.app.AppOpsManager ao = (android.app.AppOpsManager) c.getSystemService(Context.APP_OPS_SERVICE);
            return ao.checkOpNoThrow("android:get_usage_stats", android.os.Process.myUid(), c.getPackageName()) == android.app.AppOpsManager.MODE_ALLOWED;
        } catch (Throwable t) { return false; }
    }

    /** the open apps, the newest first; blocking */
    static void load(Context c, ArrayList<Item> items) {
        long now = System.currentTimeMillis();
        android.app.usage.UsageStatsManager um = (android.app.usage.UsageStatsManager) c.getSystemService(Context.USAGE_STATS_SERVICE);
        // open apps: Android hides other apps' tasks, so they are rebuilt from the usage log since boot (24 h at most):
        // an app is open while one of its activities has been resumed and not yet destroyed (closing it, swiping it away
        // in recents or terminating it here destroys them). An app Android killed for memory may still be listed.
        HashMap<String, Long> last = new HashMap<String, Long>();
        HashMap<String, java.util.HashSet<String>> alive = new HashMap<String, java.util.HashSet<String>>();
        long since = Math.max(now - android.os.SystemClock.elapsedRealtime(), now - 86400000L);
        HashMap<String, Integer> hops = new HashMap<String, Integer>();   // "a|b" (sorted): quick hops between two apps today
        String prevPk = null; long prevTs = 0;
        HashMap<String, Long> ownAt = new HashMap<String, Long>();       // TN-HUD's own activities: last resumed
        try {
            android.app.usage.UsageEvents ev = um.queryEvents(since, now);
            android.app.usage.UsageEvents.Event e = new android.app.usage.UsageEvents.Event();
            while (ev.hasNextEvent()) {
                ev.getNextEvent(e);
                int ty = e.getEventType();
                String pk = e.getPackageName(), cl = e.getClassName() == null ? "" : e.getClassName();
                if (ty == 1) {                                    // ACTIVITY_RESUMED (MOVE_TO_FOREGROUND)
                    if (prevPk != null && !pk.equals(prevPk) && e.getTimeStamp() - prevTs < 90000L) {
                        String key = pk.compareTo(prevPk) < 0 ? pk + "|" + prevPk : prevPk + "|" + pk;
                        hops.put(key, (hops.containsKey(key) ? hops.get(key) : 0) + 1);
                    }
                    prevPk = pk; prevTs = e.getTimeStamp();
                    if (pk.equals(c.getPackageName())) ownAt.put(cl, e.getTimeStamp());
                    last.put(pk, e.getTimeStamp());
                    java.util.HashSet<String> a = alive.get(pk);
                    if (a == null) { a = new java.util.HashSet<String>(); alive.put(pk, a); }
                    a.add(cl);
                } else if (ty == 24) {                            // ACTIVITY_DESTROYED (Android 10+)
                    java.util.HashSet<String> a = alive.get(pk);
                    if (a != null) a.remove(cl);
                }
            }
        } catch (Throwable x) { Incidents.fail(c, "open apps", x); }
        android.content.SharedPreferences sp = Prefs.of(c);
        HashMap<String, Long> real = recents(c);                  // the system's own recents list, when TN-HUD may read it
        if (real != null) { last = real; alive.clear(); for (String pk : real.keySet()) { java.util.HashSet<String> a = new java.util.HashSet<String>(); a.add(""); alive.put(pk, a); } }
        for (java.util.Map.Entry<String, java.util.HashSet<String>> en : alive.entrySet())
            if (en.getValue().isEmpty() || sp.getLong("swKill_" + en.getKey(), 0) >= (last.containsKey(en.getKey()) ? last.get(en.getKey()) : 0)) last.remove(en.getKey());
        HashMap<String, Long> today = new HashMap<String, Long>();
        try {
            java.util.Calendar k = java.util.Calendar.getInstance(); k.set(java.util.Calendar.HOUR_OF_DAY, 0); k.set(java.util.Calendar.MINUTE, 0);
            for (android.app.usage.UsageStats s : um.queryUsageStats(android.app.usage.UsageStatsManager.INTERVAL_DAILY, k.getTimeInMillis(), now))
                today.put(s.getPackageName(), (today.containsKey(s.getPackageName()) ? today.get(s.getPackageName()) : 0) + s.getTotalTimeInForeground());
        } catch (Throwable x) { Incidents.fail(c, "open apps", x); }
        String home = null;
        try {
            android.content.pm.ResolveInfo ri = c.getPackageManager().resolveActivity(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), 0);
            if (ri != null) home = ri.activityInfo.packageName;
        } catch (Throwable x) { Incidents.fail(c, "open apps", x); }
        ArrayList<java.util.Map.Entry<String, Long>> L = new ArrayList<java.util.Map.Entry<String, Long>>(last.entrySet());
        java.util.Collections.sort(L, new java.util.Comparator<java.util.Map.Entry<String, Long>>() {
            public int compare(java.util.Map.Entry<String, Long> a, java.util.Map.Entry<String, Long> b) { return Long.compare(b.getValue(), a.getValue()); }
        });
        android.content.pm.PackageManager pm = c.getPackageManager();
        for (java.util.Map.Entry<String, Long> en : L) {
            String pk = en.getKey();
            if (pk.equals(c.getPackageName()) || pk.equals(home) || pk.equals("com.android.systemui") || pk.startsWith("com.sec.android.app.launcher")) continue;
            if (pm.getLaunchIntentForPackage(pk) == null) continue;
            Item it = new Item();
            it.pkg = pk; it.last = en.getValue(); it.today = today.containsKey(pk) ? today.get(pk) : 0;
            try { it.label = String.valueOf(pm.getApplicationLabel(pm.getApplicationInfo(pk, 0))); } catch (Throwable t) { it.label = pk; }
            it.col = ShardView.appColour(c, pk);
            it.state = state(pk);
            items.add(it);                                        // every open app: a cap left the rest for the next visit
        }
        own(c, items, ownAt, today.containsKey(c.getPackageName()) ? today.get(c.getPackageName()) : 0);
        java.util.Collections.sort(items, new java.util.Comparator<Item>() { public int compare(Item a, Item b) { return Long.compare(b.last, a.last); } });
        if (!sp.getBoolean("swPairs", true)) return;
        // pairs: two open apps you hopped between six times or more today (three round trips) are one more entry, after the
        // newest app, that opens them side by side
        String best = null; int bn = 5;
        for (java.util.Map.Entry<String, Integer> h : hops.entrySet()) if (h.getValue() > bn) {
            String[] ab = h.getKey().split("\\|");
            Item a = null, b = null;
            for (Item it : items) { if (it.task != null) continue; if (it.pkg.equals(ab[0])) a = it; if (it.pkg.equals(ab[1])) b = it; }
            if (a != null && b != null) { bn = h.getValue(); best = h.getKey(); }
        }
        if (best != null) {
            String[] ab = best.split("\\|");
            Item a = null, b = null;
            for (Item it : items) { if (it.task != null) continue; if (it.pkg.equals(ab[0])) a = it; if (it.pkg.equals(ab[1])) b = it; }
            if (b.last > a.last) { Item x = a; a = b; b = x; }       // the one you were in last goes on top
            Item pr = new Item();
            pr.pkg = a.pkg; pr.pkg2 = b.pkg; pr.label = a.label + " + " + b.label; pr.col = a.col;
            pr.last = Math.max(a.last, b.last); pr.today = a.today + b.today;
            pr.state = "side by side, " + bn + " times back and forth today";
            items.add(Math.min(1, items.size()), pr);
        }
    }

    /** TN-HUD's own windows with a task of their own (settings, Ask, Dossier, the phone, Chronicle, Insights, Paths), from
     *  ActivityManager.getAppTasks (no permission needed): each its own tile, opened and closed through its AppTask */
    static final String[][] OWN = {{".SetWallpaper", "TN-HUD settings"}, {".AskAct", null}, {".DossierAct", null}, {".DialerAct", null},
            {".ChronicleAct", null}, {".InsightAct", null}, {".TracksAct", null}, {".PeakAct", null}, {".YearAct", null}, {".CardAct", null}, {".FujiAct", null}};

    static void own(Context c, ArrayList<Item> items, HashMap<String, Long> at, long today) {
        try {
            android.content.pm.PackageManager pm = c.getPackageManager();
            String me = c.getPackageName();
            for (android.app.ActivityManager.AppTask t : ((android.app.ActivityManager) c.getSystemService(Context.ACTIVITY_SERVICE)).getAppTasks()) {
                android.app.ActivityManager.RecentTaskInfo ri = t.getTaskInfo();
                android.content.ComponentName base = ri.baseIntent != null && ri.baseIntent.getComponent() != null ? ri.baseIntent.getComponent() : ri.origActivity;
                if (base == null) continue;
                String cls = base.getClassName(), label = null; boolean known = false;
                for (String[] o : OWN) if (cls.equals(me + o[0])) { known = true; label = o[1]; }
                if (!known) continue;                             // home, the switcher, calls and other passing screens stay out
                Item it = new Item();
                it.pkg = me; it.task = t;
                try { if (label == null) label = String.valueOf(pm.getActivityInfo(base, 0).loadLabel(pm)); } catch (Throwable x) { label = "TN-HUD"; }
                it.label = label;
                Long l = at.get(cls);
                try {
                    if (ri.topActivity != null && at.containsKey(ri.topActivity.getClassName())) l = Math.max(l == null ? 0 : l, at.get(ri.topActivity.getClassName()));
                } catch (Throwable x) {
                    Incidents.fail(c, "open apps", x);
                }
                it.last = l != null ? l : System.currentTimeMillis() - 86400000L;
                it.today = today;
                it.col = Metro.ACCENT;
                items.add(it);
            }
        } catch (Throwable x) { Incidents.fail(c, "open apps", x); }
    }

    /**
     * The same task list One UI's recents screen shows, from "dumpsys activity recents" (needs the DUMP permission,
     * granted once over adb: pm grant com.tokyonight.hud.live android.permission.DUMP). Package -> last active (wall
     * time); null when TN-HUD can't read it. Home, recents and other system task types are left out.
     */
    static final HashMap<String, Integer> taskOf = new HashMap<String, Integer>();   // package -> its task id (for closing)

    static HashMap<String, Long> recents(Context c) {
        boolean priv = Priv.ready();
        if (!priv && c.checkSelfPermission("android.permission.DUMP") != 0) return null;
        HashMap<String, Long> out = new HashMap<String, Long>();
        Process pr = null;
        try {
            java.io.BufferedReader r;
            if (priv) { String o = Priv.run("dumpsys activity recents"); if (o == null) return null; r = new java.io.BufferedReader(new java.io.StringReader(o)); }   // through Shizuku
            else { pr = Runtime.getRuntime().exec(new String[]{"dumpsys", "activity", "recents"}); r = new java.io.BufferedReader(new java.io.InputStreamReader(pr.getInputStream())); }
            taskOf.clear();
            int task = -1;
            java.util.regex.Pattern tid = java.util.regex.Pattern.compile("#(\\d+) type=");
            String ln; boolean standard = false; String pkg = null; long now = System.currentTimeMillis();
            java.util.regex.Pattern cmp = java.util.regex.Pattern.compile("cmp=([^/ }]+)/"), inact = java.util.regex.Pattern.compile("inactive for (\\d+)s");
            while ((ln = r.readLine()) != null) {
                String t = ln.trim();
                if (t.startsWith("* Recent #")) {
                    standard = t.contains("type=standard"); pkg = null;
                    java.util.regex.Matcher m = tid.matcher(t); task = m.find() ? Integer.parseInt(m.group(1)) : -1;
                    continue;
                }
                if (!standard) continue;
                if (pkg == null && t.startsWith("intent={")) { java.util.regex.Matcher m = cmp.matcher(t); if (m.find()) pkg = m.group(1); }
                if (pkg != null && t.startsWith("lastActiveTime=")) {
                    java.util.regex.Matcher m = inact.matcher(t);
                    long at = m.find() ? now - Long.parseLong(m.group(1)) * 1000L : now;
                    if (!out.containsKey(pkg) || out.get(pkg) < at) { out.put(pkg, at); if (task >= 0) taskOf.put(pkg, task); }
                    standard = false;                             // one entry per task
                }
            }
            return out;
        } catch (Throwable t) { return null; }
        finally { if (pr != null) pr.destroy(); }
    }

    static String ago(long ms) {
        long m = ms / 60000;
        return m < 1 ? "just now" : (m < 60 ? m + " min" : m < 1440 ? (m / 60) + " h" : (m / 1440) + " d") + " ago";
    }

    /** where you left it: the track playing in it, else its newest notification, else null */
    static String state(String pkg) {
        {
            if (pkg.equals(Link.mPkg) && Link.mTitle != null) return (Link.mState == 3 ? "playing " : "paused at ") + Link.mTitle;
            String[] P = Link.nPkg, T = Link.nTitle, X = Link.nText;
            for (int i = 0; i < P.length; i++) if (pkg.equals(P[i])) {
                String t = i < T.length ? T[i] : "", x = i < X.length && X[i] != null ? X[i] : "";
                String s = (t + (x.isEmpty() ? "" : (t.isEmpty() ? "" : ": ") + x)).replace('\n', ' ').trim();
                if (!s.isEmpty()) return s;
            }
        }
        return null;
    }

    /** where you left it, else when you were last in it and for how long today */
    static String says(Item it, long now) { return it.state != null ? it.state : ago(now - it.last) + (it.today < 60000L ? "" : ", " + Depart.span(it.today / 60000L) + " today"); }

    static void go(Context c, Item it) {
        if (it.task != null) { try { ((android.app.ActivityManager.AppTask) it.task).moveToFront(); } catch (RuntimeException e) { Incidents.fail(c, "switcher", e); } return; }
        launch(c, it.pkg); if (it.pkg2 != null) beside(c, it.pkg2, 700);
    }
    /** the app that was in front, again, as it was left; one of TN-HUD's own pages by its task, since its name opens the home */
    static void back(Context c, String pkg) {
        if (pkg == null || pkg.isEmpty()) return;
        if (!pkg.equals(c.getPackageName())) {
            Intent i = c.getPackageManager().getLaunchIntentForPackage(pkg);
            if (i != null) Options.go(c, i.addFlags(Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED | Intent.FLAG_ACTIVITY_NO_ANIMATION));
            return;
        }
        android.app.ActivityManager am = (android.app.ActivityManager) c.getSystemService(Context.ACTIVITY_SERVICE);
        for (android.app.ActivityManager.AppTask t : am.getAppTasks()) try {
            android.content.ComponentName b = t.getTaskInfo().baseActivity; if (b == null || b.getClassName().equals(HudLauncher.class.getName())) continue;
            t.moveToFront(); return;
        } catch (RuntimeException e) { Incidents.fail(c, "switcher", e); }
    }
    private static void launch(Context c, String pkg) {
        Intent i = c.getPackageManager().getLaunchIntentForPackage(pkg);
        if (i != null) Options.go(c, i.addFlags(Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED));
    }
    /** one after another, the first of them last: that one is in front then */
    static void all(Context c0, java.util.List<String> pkgs) {
        final Context c = c0.getApplicationContext(); int n = 0;
        for (int i = pkgs.size() - 1; i >= 0; i--) { final String p = pkgs.get(i); Ask.Main.H.postDelayed(new Runnable() { public void run() { launch(c, p); } }, 600L * n++); }
    }
    /** next to the app in front (launch-adjacent) */
    static void beside(Context c, String pkg, long wait) {
        final Context app = c.getApplicationContext(); final Intent b = app.getPackageManager().getLaunchIntentForPackage(pkg); if (b == null) return;
        Ask.Main.H.postDelayed(new Runnable() { public void run() { Options.go(app, b.addFlags(Intent.FLAG_ACTIVITY_LAUNCH_ADJACENT | Intent.FLAG_ACTIVITY_MULTIPLE_TASK)); } }, wait);
    }

    /** closed for good: its task through Shizuku, else its processes, and off the list until it is opened again */
    static void close(Context c, Item it) {
        if (it.pkg2 != null) return;
        if (it.task != null) {
            try {
                ((android.app.ActivityManager.AppTask) it.task).finishAndRemoveTask();
            } catch (RuntimeException e) {
                Incidents.fail(c, "switcher", e);
            }
            return;
        }
        Integer task = taskOf.get(it.pkg); if (task != null && Priv.ready()) { Priv.runAsync("am stack remove " + task, null); return; }
        ((android.app.ActivityManager) c.getSystemService(Context.ACTIVITY_SERVICE)).killBackgroundProcesses(it.pkg);
        Prefs.of(c).edit().putLong("swKill_" + it.pkg, System.currentTimeMillis()).apply();
    }

    /** in a pop-up window: through Shizuku, else by the launch options' windowing mode, else full screen */
    static void window(Context c, String pkg) {
        Intent li = c.getPackageManager().getLaunchIntentForPackage(pkg); if (li == null) return; android.content.ComponentName cn = li.getComponent();
        if (cn != null && Priv.ready()) { Priv.runAsync("am start --windowingMode 5 -n " + cn.flattenToShortString(), null); return; }
        if (cn != null) FloatWin.open(c, cn, pkg); else launch(c, pkg);
    }
}
