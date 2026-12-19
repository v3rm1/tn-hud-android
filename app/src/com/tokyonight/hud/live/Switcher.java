package com.tokyonight.hud.live;

import android.content.Context;
import android.content.Intent;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.os.SystemClock;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Locale;

/**
 * App switcher as live tiles: all the apps open now (and a pair you hop between) on a four-column grid set
 * against the bottom of the screen, sized and lit by heat: the app used most today (recency breaks ties) is the large
 * tile at the top, then two halves, then wide and small tiles. Each tile shows its symbol and name and, as room allows,
 * where you left it (the track playing, its newest notification) and when you last used it and for how long today.
 * Tap a tile to return to it; pull it a third of the screen sideways to terminate it; hold it still to close all the
 * others. Sliding never chooses (the thumb arc it replaces did, and chose by accident); a touch in the first 300 ms is
 * ignored. Tap outside the tiles, swipe down or press back to close. The list is the system's recents (DUMP or
 * Shizuku), else rebuilt from Usage access; no screenshots, as Android shows other apps' screens only to the system.
 */
final class Switcher extends View {
    interface Host { void close(Switcher s); }

    static final class Item { String pkg, pkg2, label, state; long last, today; int col, col2; final RectF r = new RectF(); boolean gone; android.graphics.Bitmap icon, icon2;
        Object task;   // one of TN-HUD's own windows (settings, Ask, Dossier …): its ActivityManager.AppTask
        boolean same(Item o) { return task != null || o.task != null ? this == o : pkg.equals(o.pkg); } }

    final Host host;
    final SwitcherTape tape;
    final RectF gridTapeBtn = new RectF();
    final ArrayList<Item> items = new ArrayList<Item>();
    final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    final Path path = new Path();
    final float dp, sd;
    long t0 = SystemClock.uptimeMillis();
    boolean allowed, loading = true;
    Item touched; float x0, y0; boolean moved;

    Switcher(Context c, Host h) {
        super(c);
        host = h;
        dp = c.getResources().getDisplayMetrics().density; sd = c.getResources().getDisplayMetrics().scaledDensity;
        MetroShade.fonts(c);
        tape = new SwitcherTape(this);
        setFocusable(true); setFocusableInTouchMode(true);
        allowed = usageAllowed(c);
        final Context ctx = c;                                    // the usage log is read off the main thread, so the screen opens at once
        new Thread(new Runnable() { public void run() {
            final ArrayList<Item> got = new ArrayList<Item>();
            if (allowed) load(ctx, got);
            post(new Runnable() { public void run() { items.clear(); items.addAll(got); loading = false;
                // opened over an app, the newest entry is that app: start on the one before it, so one tap hops back
                float at = got.size() > 1 && got.get(0).task == null && got.get(0).pkg2 == null && got.get(0).pkg.equals(ShadeService.fgPkg) ? 1f : 0f;
                tape.cardPos = at; tape.cardTarget = at; laidOut = false; t0 = SystemClock.uptimeMillis(); invalidate(); } });
        } }).start();
    }

    static boolean usageAllowed(Context c) {
        try {
            android.app.AppOpsManager ao = (android.app.AppOpsManager) c.getSystemService(Context.APP_OPS_SERVICE);
            return ao.checkOpNoThrow("android:get_usage_stats", android.os.Process.myUid(), c.getPackageName()) == android.app.AppOpsManager.MODE_ALLOWED;
        } catch (Throwable t) { return false; }
    }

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
        } catch (Throwable ignored) { }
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
        } catch (Throwable ignored) { }
        String home = null;
        try {
            android.content.pm.ResolveInfo ri = c.getPackageManager().resolveActivity(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), 0);
            if (ri != null) home = ri.activityInfo.packageName;
        } catch (Throwable ignored) { }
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
            it.icon = lineIcon(c, pk);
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
            pr.pkg = a.pkg; pr.pkg2 = b.pkg; pr.icon = a.icon; pr.icon2 = b.icon; pr.label = a.label + " + " + b.label; pr.col = a.col; pr.col2 = b.col;
            pr.last = Math.max(a.last, b.last); pr.today = a.today + b.today;
            pr.state = "SIDE BY SIDE \u00b7 " + bn + " HOPS TODAY";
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
                try { if (ri.topActivity != null && at.containsKey(ri.topActivity.getClassName())) l = Math.max(l == null ? 0 : l, at.get(ri.topActivity.getClassName())); } catch (Throwable ignored) { }
                it.last = l != null ? l : System.currentTimeMillis() - 86400000L;
                it.today = today;
                it.col = Metro.ACCENT;
                try {
                    int size = Math.round(56 * c.getResources().getDisplayMetrics().density);
                    android.graphics.drawable.Drawable d = pm.getActivityIcon(base);
                    android.graphics.Bitmap b = android.graphics.Bitmap.createBitmap(size, size, android.graphics.Bitmap.Config.ARGB_8888);
                    d.setBounds(0, 0, size, size); d.draw(new Canvas(b));
                    HudLauncher.outlinize(b, size, false);
                    it.icon = b;
                } catch (Throwable ignored) { }
                items.add(it);
            }
        } catch (Throwable ignored) { }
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

    /** the app's own icon as line art (the outline look's way: only its edges), 56 dp, to be tinted when drawn; null if none */
    static android.graphics.Bitmap lineIcon(Context c, String pkg) {
        try {
            int size = Math.round(56 * c.getResources().getDisplayMetrics().density);
            android.graphics.drawable.Drawable d = c.getPackageManager().getApplicationIcon(pkg);
            android.graphics.Bitmap b = android.graphics.Bitmap.createBitmap(size, size, android.graphics.Bitmap.Config.ARGB_8888);
            Canvas k = new Canvas(b);
            d.setBounds(0, 0, size, size); d.draw(k);
            HudLauncher.outlinize(b, size, false);
            return b;
        } catch (Throwable t) { return null; }
    }

    final Paint ip = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    final RectF ir = new RectF();

    /** a line-art icon in colour col (its lines take col, their own alpha kept), s pixels square at (x, y) */
    void icon(Canvas c, android.graphics.Bitmap b, float x, float y, float s, int col) {
        ip.setColorFilter(new android.graphics.PorterDuffColorFilter(col | 0xFF000000, android.graphics.PorterDuff.Mode.SRC_IN));
        ip.setAlpha(col >>> 24);
        ir.set(x, y, x + s, y + s);
        c.drawBitmap(b, null, ir, ip);
    }

    static String ago(long ms) {
        long m = ms / 60000;
        return m < 1 ? "NOW" : m < 60 ? m + " MIN" : m < 1440 ? (m / 60) + " H" : (m / 1440) + " D";
    }

    /** where you left it: the track playing in it, else its newest notification, else null */
    static String state(String pkg) {
        try {
            if (pkg.equals(Link.mPkg) && Link.mTitle != null) return (Link.mState == 3 ? "\u25B6 " : "\u2016 ") + Link.mTitle;
            String[] P = Link.nPkg, T = Link.nTitle, X = Link.nText;
            for (int i = 0; i < P.length; i++) if (pkg.equals(P[i])) {
                String t = i < T.length ? T[i] : "", x = i < X.length && X[i] != null ? X[i] : "";
                String s = (t + (x.isEmpty() ? "" : (t.isEmpty() ? "" : ": ") + x)).replace('\n', ' ').trim();
                if (!s.isEmpty()) return s;
            }
        } catch (Throwable ignored) { }
        return null;
    }

    // ---- the grid: live tiles on four columns, the most used today largest and brightest (a heat map of the open apps)
    static final int COLS = 4;
    long openedAt = SystemClock.uptimeMillis();
    Item hot;                                                     // the tile under a finger that went down on it
    boolean holdArmed;                                            // held still: let go closes all the others
    float dragX;                                                  // a tile pulled sideways: terminates past a third of the screen
    float dragY;                                                  // a tile pushed up: a pop-up window past a fifth of the screen
    boolean popZone() { return hot != null && hot.pkg2 == null && -dragY > getHeight() / 5f; }
    float gridTop;
    boolean laidOut;

    /** the size rule (pref swSize): 0 by use today (recency breaks ties), 1 by most recent, 2 all the same size */
    int mode() { return Prefs.of(getContext()).getInt("swSize", 0); }

    /** heat 0..1, the fill's strength: today's time against the most used open app; by rank when sized by recency */
    float heat(Item it) {
        int md = mode();
        if (md == 2) return 0.85f;
        if (md == 1) {
            int rank = 0, n = 0;
            for (Item q : items) if (!q.gone) { n++; if (q.last > it.last) rank++; }
            return Math.max(0.15f, 1f - rank / (float) Math.max(1, n));
        }
        long mx = 1; for (Item q : items) if (!q.gone) mx = Math.max(mx, q.today);
        return Math.max(0.15f, Math.min(1, it.today / (float) mx));
    }

    /**
     * Spans {columns, rows} in the given order (first is hottest): sized, the first 4 x 2, the next two 2 x 2, the next
     * four 2 x 1, the rest 1 x 1; equal, all 2 x 1. A pair is always 4 x 1 and takes no rank.
     */
    static int[][] spans(boolean[] pair, boolean equal) {
        int[][] out = new int[pair.length][];
        int rank = 0;
        for (int i = 0; i < pair.length; i++) {
            if (pair[i]) { out[i] = new int[]{4, 1}; continue; }
            out[i] = equal ? new int[]{2, 1} : rank == 0 ? new int[]{4, 2} : rank <= 2 ? new int[]{2, 2} : rank <= 6 ? new int[]{2, 1} : new int[]{1, 1};
            rank++;
        }
        return out;
    }

    /**
     * Packs spans in order, row by row from the top, each into the first gap that fits on cols columns. Returns
     * {column, row} per span and, as the last element, {rows used, 0}. Nothing overlaps; a span wider than cols is
     * clamped to cols.
     */
    static int[][] pack(int[][] sp, int cols) {
        int[][] out = new int[sp.length + 1][];
        boolean[][] used = new boolean[4 * sp.length + 2][cols];
        int rows = 0;
        for (int i = 0; i < sp.length; i++) {
            int w = Math.min(cols, sp[i][0]), h = sp[i][1];
            for (int r = 0; out[i] == null; r++)
                for (int c0 = 0; c0 + w <= cols && out[i] == null; c0++) {
                    boolean free = true;
                    for (int y = r; y < r + h && free; y++) for (int x = c0; x < c0 + w; x++) if (used[y][x]) { free = false; break; }
                    if (!free) continue;
                    for (int y = r; y < r + h; y++) for (int x = c0; x < c0 + w; x++) used[y][x] = true;
                    out[i] = new int[]{c0, r};
                    rows = Math.max(rows, r + h);
                }
        }
        out[sp.length] = new int[]{rows, 0};
        return out;
    }

    static float rowH(float room, int rows, float gap) { return (room - Math.max(0, rows - 1) * gap) / Math.max(1, rows); }

    /** tiles by the size rule, packed (pack), the grid set down against the bottom of the screen (the thumb's half) */
    void layoutGrid() {
        float W = getWidth(), H = getHeight(), m = 16 * dp, gap = 6 * dp;
        int md = mode();
        ArrayList<Item> L = new ArrayList<Item>();
        for (Item it : items) if (!it.gone) L.add(it);
        final HashMap<Item, Float> hv = new HashMap<Item, Float>();
        long nowMs = System.currentTimeMillis();
        for (Item it : L) hv.put(it, md == 0 ? it.today + Math.max(0, 3600000L - (nowMs - it.last)) / 60f : (float) (it.last / 1000L));
        java.util.Collections.sort(L, new java.util.Comparator<Item>() { public int compare(Item a, Item b) { return Float.compare(hv.get(b), hv.get(a)); } });
        boolean[] pair = new boolean[L.size()];
        for (int i = 0; i < pair.length; i++) pair[i] = L.get(i).pkg2 != null;
        float room = H - 72 * dp - 170 * dp;
        // many apps: the usual sizes while rows stay at least 64 dp; else every app one small tile, on as many columns
        // (4 to 6) as keep rows at least 52 dp; past that the rows flatten, never off screen
        int cols = COLS; int[][] sp = spans(pair, md == 2), at = pack(sp, cols);
        if (rowH(room, at[L.size()][0], gap) < 64 * dp) {
            for (int i = 0; i < sp.length; i++) sp[i] = pair[i] ? new int[]{4, 1} : new int[]{1, 1};
            for (cols = COLS; ; cols++) { at = pack(sp, cols); if (cols >= 6 || rowH(room, at[L.size()][0], gap) >= 52 * dp) break; }
        }
        float cell = (W - 2 * m - (cols - 1) * gap) / cols;
        int rows = at[L.size()][0];
        float rowH = Math.min(cell, rowH(room, rows, gap));
        float gh = rows * rowH + Math.max(0, rows - 1) * gap;
        gridTop = Math.max(170 * dp, H - 72 * dp - gh);
        for (int i = 0; i < L.size(); i++) {
            float l = m + at[i][0] * (cell + gap), t = gridTop + at[i][1] * (rowH + gap);
            L.get(i).r.set(l, t, l + sp[i][0] * cell + (sp[i][0] - 1) * gap, t + sp[i][1] * rowH + (sp[i][1] - 1) * gap);
        }
        laidOut = true;
    }

    @Override protected void onSizeChanged(int w, int h, int ow, int oh) { laidOut = false; }

    boolean useTape() { return Prefs.of(getContext()).getBoolean("swTape", true); }

    @Override protected void onDraw(Canvas c) {
        if (useTape()) { tape.draw(c); return; }
        float W = getWidth(), H = getHeight(), x = 16 * dp;
        long t = SystemClock.uptimeMillis() - t0;
        if (loading || t < 900) postInvalidateOnAnimation();
        p.setStyle(Paint.Style.FILL); p.setColor(0xFF000000); c.drawRect(0, 0, W, H, p);
        text(c, NcPlate.decode("switch", t), x - 2 * dp, 74 * dp, 52, MetroShade.light, Metro.TEXT, false);
        text(c, !allowed ? "NEEDS USAGE ACCESS" : loading ? "SCANNING…" : "ACTIVE LINKS · " + live(), W - x, 54 * dp, 11, MetroShade.semi, Metro.ACCENT, true);
        gridTapeBtn.set(W - x - 52 * dp, 62 * dp, W - x, 86 * dp);
        p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(Math.max(1f, dp)); p.setColor(Metro.ACCENT); c.drawRect(gridTapeBtn, p);
        text(c, "TAPE", gridTapeBtn.centerX() + 14 * dp, gridTapeBtn.centerY() + 3.5f * dp, 9.5f, null, Metro.ACCENT, true);
        if (!allowed) {
            text(c, "Settings › Apps › Special access › Usage data access › TN-HUD", x, 126 * dp, 14, MetroShade.regular, Metro.SUB, false);
            text(c, "tap to open it", x, 150 * dp, 12, null, Metro.DIM, false);
            return;
        }
        if (!loading && live() == 0) { text(c, "NOTHING OPEN", x, 126 * dp, 14, MetroShade.regular, Metro.SUB, false); return; }
        if (!laidOut) layoutGrid();
        long now = System.currentTimeMillis();
        int k = 0;
        for (Item it : items) {
            if (it.gone) continue;
            float appear = loading ? 0 : Math.min(1, Math.max(0, (t - k * 40) / 260f));
            tile(c, it, now, appear);
            k++;
        }
        String hint = hot != null && holdArmed ? "LET GO: CLOSE ALL BUT " + hot.label.toUpperCase(Locale.getDefault())
                : hot != null && Math.abs(dragX) > W / 3 ? "LET GO TO TERMINATE"
                : popZone() ? "LET GO: " + hot.label.toUpperCase(Locale.getDefault()) + " AS A POP-UP WINDOW"
                : "TAP TO SWITCH · SIDEWAYS TO TERMINATE · UP: POP-UP · HOLD: CLOSE ALL BUT ONE";
        text(c, hint, x, H - 32 * dp, 10, null, hot != null && (holdArmed || Math.abs(dragX) > W / 3) ? Metro.RED : Metro.DIM, false);
    }

    /** one app: its colour as heat (fill alpha in solid, edge weight in outline), symbol, name, where you left it, time */
    void tile(Canvas c, Item it, long now, float a) {
        float W = getWidth();
        boolean h = it == hot;
        float ox = h ? dragX : 0, oy = (1 - HudLauncher.smooth(a)) * 28 * dp + (h ? Math.min(0, dragY) : 0);
        RectF r = new RectF(it.r); r.offset(ox, oy);
        float ht = heat(it), fade = h ? Math.max(0.3f, 1 - Math.abs(dragX) / W) : 1;
        boolean kill = h && (Math.abs(dragX) > W / 3), keep = h && holdArmed;
        int col = kill ? Metro.RED : it.col;
        int al = Math.round(255 * a * fade);
        boolean ol = Metro.outline(getContext());
        float cut = Math.min(r.width(), r.height()) * 0.14f;
        path.reset();
        path.moveTo(r.left, r.top); path.lineTo(r.right - cut, r.top); path.lineTo(r.right, r.top + cut); path.lineTo(r.right, r.bottom); path.lineTo(r.left, r.bottom); path.close();
        // Pure-#000000 AMOLED Cyberdeck window frame with tactical accent top-bar
        p.setStyle(Paint.Style.FILL); p.setColor((al << 24)); c.drawPath(path, p);
        p.setStyle(Paint.Style.STROKE); p.setStrokeWidth((h ? 2.2f : (1f + 1.2f * ht)) * dp); p.setColor((al << 24) | (col & 0xFFFFFF));
        c.drawPath(path, p);
        p.setStyle(Paint.Style.FILL); p.setColor((al << 24) | (col & 0xFFFFFF));
        c.drawRect(r.left, r.top, Math.max(r.left, r.right - cut), r.top + 2 * dp, p);
        if (r.height() >= 76 * dp && r.width() >= 92 * dp) {
            String tag = (now - it.last) < 60_000L ? "ACTIVE" : ((now - it.last) < 3600_000L ? ((now - it.last) / 60_000L) + "M" : "IDLE");
            text(c, "// " + tag, r.left + 8 * dp, r.top + 14 * dp, 8.5f, MetroShade.mono(getContext()), (al << 24) | (col & 0xFFFFFF), false);
        }
        if (it.pkg2 != null) {                                    // a pair: the second app's colour as the right half
            int c2 = kill ? Metro.RED : it.col2;
            p.setStyle(ol ? Paint.Style.STROKE : Paint.Style.FILL); p.setColor((Math.round(al * (ol ? 1 : 0.30f + 0.70f * ht)) << 24) | (c2 & 0xFFFFFF));
            int kc = c.save(); c.clipPath(path); c.drawRect(r.centerX(), r.top, r.right, r.bottom, p); c.restoreToCount(kc);
        }
        if (keep) { p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(2 * dp); p.setColor(Metro.ACCENT); c.drawRect(r.left - 3 * dp, r.top - 3 * dp, r.right + 3 * dp, r.bottom + 3 * dp, p); }
        if (h && !keep && !kill) { p.setStyle(Paint.Style.FILL); p.setColor(0x33FFFFFF); c.drawPath(path, p); }
        int fg = (al << 24) | ((ol ? col : MetroIcons.on(col)) & 0xFFFFFF);
        int sub = (Math.round(al * 0.75f) << 24) | (fg & 0xFFFFFF);
        float px0 = r.left + 10 * dp, tw = r.width() - 20 * dp;
        boolean big = r.height() > r.width() * 0.4f && r.width() > W * 0.6f, wide = r.width() > W * 0.3f;
        String nm = it.label;
        if (r.height() < 64 * dp || (!wide && r.width() < 64 * dp)) {     // many apps: a small tile, the icon centred (a pair: one in each half), the name under it if there is room
            boolean named = r.height() >= 52 * dp && r.width() >= 52 * dp, two = it.pkg2 != null;
            String[] nms = two ? nm.split(" \\+ ", 2) : new String[]{nm};
            for (int k = 0; k < nms.length; k++) {
                float cx = two ? (k == 0 ? (r.left + r.centerX()) / 2 : (r.centerX() + r.right) / 2) : r.centerX(), cw = two ? r.width() / 2 : r.width();
                int f = k == 0 ? fg : (al << 24) | ((ol ? it.col2 : MetroIcons.on(it.col2)) & 0xFFFFFF);
                if (kill) f = fg;
                android.graphics.Bitmap ic = k == 0 ? it.icon : it.icon2;
                float is2 = Math.min(cw, r.height()) * (named ? 0.5f : 0.62f), iy2 = r.top + (r.height() - is2 - (named ? 12 * sd : 0)) / 2;
                if (ic != null) icon(c, ic, cx - is2 / 2, iy2, is2, f);
                else text(c, Metro.sym(nms[k]), cx - is2 / 3, iy2 + is2 * 0.8f, 14, MetroShade.semi, f, false);
                if (named) {
                    p.setTypeface(MetroShade.regular); p.setTextSize(9 * sd);
                    String n = fitTo(nms[k].toLowerCase(Locale.getDefault()), cw - 8 * dp);
                    text(c, n, cx - p.measureText(n) / 2, r.bottom - 5 * dp, 9, MetroShade.regular, f, false);
                }
            }
            return;
        }
        float is = (big ? 52 : wide ? 34 : 26) * dp, iy = r.top + 8 * dp;
        if (it.icon != null) icon(c, it.icon, px0 - 2 * dp, iy, is, fg);
        else text(c, Metro.sym(it.pkg2 != null ? nm.split(" \\+ ", 2)[0] : nm), px0, r.top + (big ? 46 : 26) * sd, big ? 36 : wide ? 20 : 16, MetroShade.semi, fg, false);
        if (it.pkg2 != null && it.icon2 != null) {                // a pair: the second app's icon at the start of its half
            int fg2 = (al << 24) | ((ol ? it.col2 : MetroIcons.on(it.col2)) & 0xFFFFFF);
            icon(c, it.icon2, r.centerX() + 8 * dp, iy, is, kill ? fg : fg2);
        }
        p.setTypeface(MetroShade.regular); p.setTextSize((big ? 18 : 12) * sd);
        String name = fitTo(nm.toLowerCase(Locale.getDefault()), tw);
        float by = r.bottom - 10 * dp;
        if (wide) {
            p.setTypeface(MetroShade.mono(getContext())); p.setTextSize(10 * sd);
            String when = fitTo(ago(now - it.last) + (it.today > 60000 ? " · " + (it.today / 60000) + " MIN TODAY" : ""), tw);
            text(c, when, px0, by, 10, null, sub, false);
            by -= 16 * dp;
        }
        if (big && it.state != null) {
            p.setTypeface(MetroShade.regular); p.setTextSize(14 * sd);
            text(c, fitTo(it.state, tw), px0, by, 14, MetroShade.regular, sub, false);
            by -= 20 * dp;
        }
        p.setTypeface(MetroShade.regular); p.setTextSize((big ? 18 : 12) * sd);
        text(c, name, px0, by, big ? 18 : 12, MetroShade.regular, fg, false);
    }

    String fitTo(String s, float w) {
        if (w <= 0 || p.measureText(s) <= w) return s;
        while (s.length() > 1 && p.measureText(s + "…") > w) s = s.substring(0, s.length() - 1);
        return s + "…";
    }

    Item at(float x, float y) { for (Item it : items) if (!it.gone && it.r.contains(x, y)) return it; return null; }

    /** the gesture's finger lifted: the grid stays for a tap */
    void release(boolean fromGesture) { openedAt = SystemClock.uptimeMillis(); }

    void text(Canvas c, String s, float x, float y, float sp, android.graphics.Typeface tf, int col, boolean right) {
        p.setStyle(Paint.Style.FILL); p.setTypeface(tf == null ? MetroShade.mono(getContext()) : tf); p.setTextSize(sp * sd); p.setColor(col);
        Paint.Align was = p.getTextAlign();
        if (right) p.setTextAlign(Paint.Align.RIGHT);
        c.drawText(s, x, y, p);
        p.setTextAlign(was);
    }

    int live() { int n = 0; for (Item it : items) if (!it.gone) n++; return n; }

    final Runnable holdR = new Runnable() { public void run() {
        if (hot != null && !moved && live() > 1) { holdArmed = true; performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS); invalidate(); }
    } };

    /**
     * Touches, made hard to trigger by accident: a touch in the first 300 ms after opening (or after the gesture's
     * finger lifts) is ignored; a tap opens only when the finger went down and came up on the same tile without
     * moving; terminating needs a pull of a third of the screen sideways; closing all the others needs a still hold.
     */
    @Override public boolean onTouchEvent(MotionEvent e) {
        if (useTape()) return tape.onTouch(e);
        float x = e.getX(), y = e.getY();
        if (e.getActionMasked() == MotionEvent.ACTION_UP && gridTapeBtn.contains(x, y)) {
            performHapticFeedback(android.view.HapticFeedbackConstants.KEYBOARD_TAP);
            Prefs.of(getContext()).edit().putBoolean("swTape", true).apply();
            invalidate();
            return true;
        }
        int slop = ViewConfiguration.get(getContext()).getScaledTouchSlop();
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                x0 = x; y0 = y; moved = false; holdArmed = false; dragX = 0; dragY = 0;
                if (SystemClock.uptimeMillis() - openedAt < 300) { hot = null; touched = null; return true; }
                hot = at(x, y); touched = hot;
                if (hot != null) postDelayed(holdR, 600);
                invalidate();
                return true;
            case MotionEvent.ACTION_MOVE:
                if (Math.hypot(x - x0, y - y0) > slop * 1.5f) { moved = true; if (!holdArmed) removeCallbacks(holdR); }
                if (hot != null && !holdArmed && Math.abs(x - x0) > Math.abs(y - y0)) { dragX = x - x0; dragY = 0; invalidate(); }
                else if (hot != null && !holdArmed && y < y0 && Math.abs(y - y0) > 1.5f * Math.abs(x - x0)) {
                    boolean was = popZone(); dragX = 0; dragY = y - y0;
                    if (popZone() != was) performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK);
                    invalidate();
                }
                return true;
            case MotionEvent.ACTION_UP: {
                removeCallbacks(holdR);
                Item h = hot; boolean keep = holdArmed, pop = popZone(); float dx = dragX;
                hot = null; holdArmed = false; dragX = 0; dragY = 0;
                if (!allowed) { open(new Intent(android.provider.Settings.ACTION_USAGE_ACCESS_SETTINGS)); return true; }
                if (touched == null && SystemClock.uptimeMillis() - openedAt < 300) return true;
                if (h == null) {
                    if (y - y0 > 90 * dp && Math.abs(y - y0) > 1.5f * Math.abs(x - x0)) host.close(this);   // swipe down: back
                    else if (!moved && touched == null) host.close(this);                                // a tap on nothing
                    invalidate();
                    return true;
                }
                if (keep) {
                    for (Item it : items) if (!it.gone && it != h && it.pkg2 == null && !it.same(h) && (h.pkg2 == null || !it.pkg.equals(h.pkg2))) terminate(it);
                    laidOut = false; invalidate(); return true;
                }
                if (Math.abs(dx) > getWidth() / 3f) { terminate(h); laidOut = false; invalidate(); return true; }
                if (pop) { MetroFx.both(this, MetroFx.TICK); popUp(h.pkg); return true; }
                if (!moved && h.r.contains(x, y)) {
                    MetroFx.both(this, MetroFx.TICK);
                    if (h.pkg2 != null) openPair(h);
                    else if (h.task != null) { try { ((android.app.ActivityManager.AppTask) h.task).moveToFront(); } catch (Throwable ignored) { } host.close(this); }
                    else open(getContext().getPackageManager().getLaunchIntentForPackage(h.pkg));
                    return true;
                }
                invalidate();                                     // moved off, or pulled too little: nothing
                return true;
            }
            case MotionEvent.ACTION_CANCEL: removeCallbacks(holdR); hot = null; holdArmed = false; dragX = 0; dragY = 0; invalidate(); return true;
        }
        return true;
    }

    void terminate(Item it) {
        it.gone = true;
        if (it.pkg2 != null) return;                              // a pair entry only leaves the arc; its apps stay
        if (it.task != null) {                                    // TN-HUD's own window: its task ends, the rest of TN-HUD stays
            try { ((android.app.ActivityManager.AppTask) it.task).finishAndRemoveTask(); } catch (Throwable ignored) { }
            MetroFx.pattern(getContext(), MetroFx.HACK);
            invalidate();
            return;
        }
        Integer task = taskOf.get(it.pkg);
        if (task != null && Priv.ready()) {                       // Shizuku: really close it, gone from One UI's recents too
            Priv.runAsync("am stack remove " + task, null);
            MetroFx.pattern(getContext(), MetroFx.HACK);
            invalidate();
            return;
        }
        try { ((android.app.ActivityManager) getContext().getSystemService(Context.ACTIVITY_SERVICE)).killBackgroundProcesses(it.pkg); } catch (Throwable ignored) { }
        Prefs.of(getContext()).edit().putLong("swKill_" + it.pkg, System.currentTimeMillis()).apply();   // off the list until it is opened again
        MetroFx.pattern(getContext(), MetroFx.HACK);
        invalidate();
    }

    /** a pair: the first full screen, the second beside it (launch-adjacent), as split pairs on start */
    void openPair(Item it) {
        final Context app = getContext().getApplicationContext();
        final Intent b = app.getPackageManager().getLaunchIntentForPackage(it.pkg2);
        open(app.getPackageManager().getLaunchIntentForPackage(it.pkg));
        if (b == null) return;
        new android.os.Handler(android.os.Looper.getMainLooper()).postDelayed(new Runnable() { public void run() {
            try { app.startActivity(b.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | 0x00001000 /* LAUNCH_ADJACENT */ | Intent.FLAG_ACTIVITY_MULTIPLE_TASK)); } catch (Throwable ignored) { }
        } }, 700);
    }

    /**
     * The app in a pop-up (freeform) window, as One UI's own pop-up view: through Shizuku "am start --windowingMode 5",
     * else the launch options' windowing mode and bounds (Android's hidden setLaunchWindowingMode, by reflection), and
     * if neither is allowed, full screen.
     */
    void popUp(String pkg) {
        final Context app = getContext().getApplicationContext();
        Intent li = app.getPackageManager().getLaunchIntentForPackage(pkg);
        if (li == null) { host.close(this); return; }
        android.content.ComponentName cn = li.getComponent();
        if (cn != null && Priv.ready()) {
            Priv.runAsync("am start --windowingMode 5 -n " + cn.flattenToShortString(), null);
            host.close(this);
            return;
        }
        li.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED);
        try {
            android.app.ActivityOptions o = android.app.ActivityOptions.makeBasic();
            int W = getWidth(), H = getHeight();
            android.graphics.Rect b = new android.graphics.Rect(W / 10, H / 6, W - W / 10, H / 6 + Math.round(H * 0.45f));
            try { android.app.ActivityOptions.class.getMethod("setLaunchWindowingMode", int.class).invoke(o, 5); } catch (Throwable ignored) { }
            o.setLaunchBounds(b);
            app.startActivity(li, o.toBundle());
        } catch (Throwable t) { try { app.startActivity(li); } catch (Throwable ignored) { } }
        host.close(this);
    }

    void open(Intent i) {
        if (i != null) try { getContext().startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)); } catch (Throwable ignored) { }
        host.close(this);
    }

    @Override public boolean dispatchKeyEvent(KeyEvent e) {
        if (e.getKeyCode() == KeyEvent.KEYCODE_BACK) { if (e.getAction() == KeyEvent.ACTION_UP) host.close(this); return true; }
        return super.dispatchKeyEvent(e);
    }
}
