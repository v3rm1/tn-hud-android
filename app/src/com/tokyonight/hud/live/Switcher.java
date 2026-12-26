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

    static final class Item { String pkg, pkg2, label, state; long last, today; int col, col2; final RectF r = new RectF(); boolean gone, pend; long pendAt; android.graphics.Bitmap icon, icon2;
        Object task;   // one of TN-HUD's own windows (settings, Ask, Dossier …): its ActivityManager.AppTask
        boolean same(Item o) { return task != null || o.task != null ? this == o : pkg.equals(o.pkg); } }

    final Host host;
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
        setFocusable(true); setFocusableInTouchMode(true);
        allowed = usageAllowed(c);
        final Context ctx = c;                                    // the usage log is read off the main thread, so the screen opens at once
        Bg.thread(new Runnable() { public void run() {
            final ArrayList<Item> got = new ArrayList<Item>();
            if (allowed) load(ctx, got);
            post(new Runnable() { public void run() { items.clear(); items.addAll(got); loading = false; laidOut = false; t0 = SystemClock.uptimeMillis(); invalidate(); } });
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

    // ---- the net stack: plate cards, oldest at the top and newest at the bottom (the thumb's half), the app before the
    //      one in front as a big key under them. Tap a card to return to it; pull it far to the side to close it (a line
    //      shows how far; the close is final after 4 s, UNDO until then); hold it for pop-up window and close-others.
    long openedAt = SystemClock.uptimeMillis();
    Item hot;                                                     // the card (or the key) under a finger that went down on it
    float dragX;                                                  // a card pulled sideways: closes past 30 % of the width, or on a quick flick
    int dragMode;                                                 // 0 undecided, 1 closing pull, 2 scrolling the cards
    float scroll, scrollMax, scrollFrom;
    boolean laidOut, scrollSet, held;
    final RectF listR = new RectF(), hopR = new RectF(), undoR = new RectF();
    Item hop;                                                     // the app before the one in front
    final ArrayList<Item> stack = new ArrayList<Item>();          // the cards, oldest first
    final ArrayList<Item> pending = new ArrayList<Item>();        // closed, awaiting the end of their undo time

    static final long UNDO_MS = 4000;
    boolean vis(Item it) { return !it.gone && !it.pend; }

    /** the card under (x, y): the key, else a card inside the list */
    Item at(float x, float y) {
        if (hop != null && hopR.contains(x, y)) return hop;
        if (!listR.contains(x, y)) return null;
        for (Item it : stack) if (it.r.contains(x, y)) return it;
        return null;
    }

    /** the cards laid out from the bottom up; more than fit scroll */
    void layoutStack() {
        float W = getWidth(), H = getHeight(), m = 16 * dp, gap = 6 * dp;
        ArrayList<Item> L = new ArrayList<Item>();
        for (Item it : items) if (vis(it)) L.add(it);                 // newest first
        Item front = null;
        if (!L.isEmpty()) { Item a = L.get(0); if (a.task == null && a.pkg2 == null && a.pkg.equals(ShadeService.fgPkg)) front = a; }
        hop = null;
        for (Item it : L) if (it != front && it.pkg2 == null) { hop = it; break; }
        stack.clear();
        for (int i = L.size() - 1; i >= 0; i--) if (L.get(i) != hop) stack.add(L.get(i));
        float top = 100 * dp, bottom = H - 62 * dp, hopH = hop == null ? 0 : 92 * dp;
        hopR.set(m, bottom - hopH, W - m, bottom);
        float listBottom = hop == null ? bottom : hopR.top - 12 * dp, room = listBottom - top;
        int n = stack.size();
        float rh = n == 0 ? 0 : Math.max(48 * dp, Math.min(72 * dp, (room - (n - 1) * gap) / n));
        float total = n * rh + Math.max(0, n - 1) * gap;
        scrollMax = Math.max(0, total - room);
        if (!scrollSet) { scroll = scrollMax; scrollSet = true; }      // the newest cards first
        scroll = Math.max(0, Math.min(scrollMax, scroll));
        listR.set(0, top, W, listBottom);
        float y0 = total < room ? listBottom - total : top;
        for (int i = 0; i < n; i++) {
            float t = y0 + i * (rh + gap) - scroll;
            stack.get(i).r.set(m, t, W - m, t + rh);
        }
        frontItem = front;
        StringBuilder d = new StringBuilder("App switcher. ").append(L.size()).append(L.size() == 1 ? " app open" : " apps open");
        if (hop != null) d.append(". Previous app: ").append(hop.label);
        setContentDescription(d.toString());
        laidOut = true;
    }
    Item frontItem;

    @Override protected void onSizeChanged(int w, int h, int ow, int oh) { laidOut = false; }

    @Override protected void onDraw(Canvas c) {
        float W = getWidth(), H = getHeight(), x = 16 * dp;
        long t = SystemClock.uptimeMillis() - t0;
        boolean mo = Motion.on(getContext());
        if (mo && (loading || t < 900)) postInvalidateOnAnimation();
        p.setStyle(Paint.Style.FILL); p.setColor(0xFF000000); c.drawRect(0, 0, W, H, p);
        text(c, mo ? "switch" : "SWITCH", x - 2 * dp, 74 * dp, 52, MetroShade.light, Metro.TEXT, false);
        text(c, !allowed ? "NEEDS USAGE ACCESS" : loading ? "SCANNING…" : "ACTIVE LINKS · " + live(), W - x, 54 * dp, 11, MetroShade.semi, Metro.ACCENT, true);
        if (!allowed) {
            text(c, "Settings › Apps › Special access › Usage data access › TN-HUD", x, 126 * dp, 14, MetroShade.regular, Metro.SUB, false);
            text(c, "tap to open it", x, 150 * dp, 12, null, Metro.DIM, false);
            return;
        }
        if (!loading && live() == 0 && pending.isEmpty()) { text(c, "NOTHING OPEN", x, 126 * dp, 14, MetroShade.regular, Metro.SUB, false); return; }
        if (!laidOut) layoutStack();
        long now = System.currentTimeMillis();
        long mx = 1; for (Item q : items) if (vis(q)) mx = Math.max(mx, q.today);
        int kc = c.save(); c.clipRect(0, listR.top, W, listR.bottom);
        int n = stack.size();
        for (int i = 0; i < n; i++) {
            Item it = stack.get(i);
            if (it.r.bottom < listR.top || it.r.top > listR.bottom) continue;
            float appear = !mo ? 1 : loading ? 0 : Math.min(1, Math.max(0, (t - (n - 1 - i) * 40) / 260f));      // the newest decode in first
            card(c, it, now, appear, mx, n <= 1 ? 1f : 0.6f + 0.4f * i / (n - 1), false);
        }
        c.restoreToCount(kc);
        if (hop != null) card(c, hop, now, !mo ? 1 : loading ? 0 : Math.min(1, Math.max(0, (t - n * 40) / 260f)), mx, 1f, true);
        // the foot: the undo bar after a close, else what the finger is doing
        undoR.setEmpty();
        if (!pending.isEmpty()) {
            Item last = pending.get(pending.size() - 1);
            undoR.set(x, H - 52 * dp, W - x, H - 16 * dp);
            p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(Math.max(1f, dp)); p.setColor(Metro.LINE); c.drawRect(undoR, p);
            text(c, "CLOSED " + last.label.toUpperCase(Locale.getDefault()), undoR.left + 12 * dp, undoR.centerY() + 4 * dp, 11, null, Metro.SUB, false);
            text(c, "UNDO", undoR.right - 12 * dp, undoR.centerY() + 4 * dp, 11, MetroShade.semi, HomeData.CYAN, true);
            postInvalidateDelayed(200);
        } else {
            boolean kill = hot != null && dragMode == 1 && Math.abs(dragX) > W * CLOSE;
            String hint = kill ? "LET GO TO CLOSE " + hot.label.toUpperCase(Locale.getDefault())
                    : hot != null && dragMode == 1 ? "KEEP PULLING TO CLOSE"
                    : "TAP TO SWITCH · PULL SIDEWAYS TO CLOSE · HOLD FOR MORE";
            text(c, hint, x, H - 32 * dp, 10, null, kill ? Metro.RED : Metro.DIM, false);
        }
    }

    /** a chamfered plate path (top right and bottom left corners cut) */
    void chamfer(RectF r, float k) {
        path.reset();
        path.moveTo(r.left, r.top); path.lineTo(r.right - k, r.top); path.lineTo(r.right, r.top + k);
        path.lineTo(r.right, r.bottom); path.lineTo(r.left + k, r.bottom); path.lineTo(r.left, r.bottom - k); path.close();
    }

    /** one app as a plate card (or, for the previous app, the big key): its icon as line art in its own hue on a plate, its name,
     *  where you left it, when, and a thin bar for today's use; pulled sideways the bar becomes the close progress */
    void card(Canvas c, Item it, long now, float a, long maxToday, float age, boolean key) {
        float W = getWidth();
        boolean h = it == hot, drag = h && dragMode == 1, front = it == frontItem;
        float ox = drag ? dragX : 0, oy = (1 - HudLauncher.smooth(a)) * 28 * dp;
        RectF r = new RectF(it.r); if (key) r.set(hopR); r.offset(ox, oy);
        float prog = drag ? Math.min(1f, Math.abs(dragX) / (W * CLOSE)) : 0;
        boolean kill = prog >= 1f;
        int col = kill ? Metro.RED : front ? HomeData.YELLOW : key ? Metro.ACCENT : it.col;
        float fade = drag ? Math.max(0.35f, 1 - Math.abs(dragX) / W) : 1;
        int al = Math.round(255 * a * fade * (key ? 1f : age));
        int cc = (al << 24) | (col & 0xFFFFFF);
        chamfer(r, key ? 14 * dp : 10 * dp);
        p.setStyle(Paint.Style.FILL); p.setColor(h && !drag ? ((Math.round(al * 0.16f) << 24) | (col & 0xFFFFFF)) : (al << 24)); c.drawPath(path, p);
        p.setStyle(Paint.Style.STROKE); p.setStrokeWidth((key || h ? 2f : 1.2f) * dp); p.setColor(cc); c.drawPath(path, p);
        // the plate: the icon as line art, in its hue, inside a small chamfered square
        float ps = Math.min(key ? 56 * dp : 48 * dp, r.height() - 14 * dp), px0 = r.left + 12 * dp, py = r.centerY() - ps / 2 + (key ? 8 * dp : 0);
        RectF pr = new RectF(px0, py, px0 + ps, py + ps);
        chamfer(pr, 8 * dp);
        p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(Math.max(1f, dp)); p.setColor((Math.round(al * 0.7f) << 24) | (col & 0xFFFFFF)); c.drawPath(path, p);
        int ic = (al << 24) | ((kill ? Metro.RED : it.col) & 0xFFFFFF);
        if (it.pkg2 != null && it.icon != null && it.icon2 != null) {
            icon(c, it.icon, pr.left + 4 * dp, pr.top + 4 * dp, ps / 2 - 4 * dp, ic);
            icon(c, it.icon2, pr.centerX(), pr.centerY(), ps / 2 - 4 * dp, (al << 24) | (it.col2 & 0xFFFFFF));
        } else if (it.icon != null) icon(c, it.icon, pr.left + ps * 0.14f, pr.top + ps * 0.14f, ps * 0.72f, ic);
        else text(c, Metro.sym(it.pkg2 != null ? it.label.split(" \\+ ", 2)[0] : it.label), pr.left + ps * 0.3f, pr.centerY() + 7 * dp, 18, MetroShade.semi, ic, false);
        float tx = pr.right + 14 * dp, tw = r.right - 14 * dp - tx - (key ? 24 * dp : 52 * dp);
        String nm = it.label.toUpperCase(Locale.getDefault()) + (front ? " · IN FRONT" : "");
        String sub = it.state != null ? it.state : it.pkg2 != null ? "SIDE BY SIDE" : (it.today > 60000 ? (it.today / 60000) + " MIN TODAY" : ago(now - it.last) + " AGO");
        p.setTypeface(MetroShade.semi); p.setTextSize((key ? 20 : 14) * sd);
        String nf = fitTo(nm, tw);
        p.setTypeface(MetroShade.mono(getContext())); p.setTextSize((key ? 11 : 10) * sd);
        String sf = fitTo(sub, tw);
        float cy = r.centerY() + (key ? 8 * dp : 0);
        if (key) text(c, "▸ PREVIOUS · HOP BACK", tx, r.top + 22 * dp, 10, null, (al << 24) | (HomeData.CYAN & 0xFFFFFF), false);
        text(c, nf, tx, cy - (key ? 0 : 2 * dp), key ? 20 : 14, MetroShade.semi, (al << 24) | (Metro.TEXT & 0xFFFFFF), false);
        text(c, sf, tx, cy + (key ? 20 : 15) * dp, key ? 11 : 10, null, (Math.round(al * 0.85f) << 24) | (Metro.DIM & 0xFFFFFF), false);
        if (key) text(c, "◂", r.right - 18 * dp, r.centerY() + 12 * dp, 26, MetroShade.light, cc, true);
        else text(c, ago(now - it.last), r.right - 12 * dp, r.top + 18 * dp, 10, null, (Math.round(al * 0.85f) << 24) | ((front ? col : Metro.DIM) & 0xFFFFFF), true);
        // the foot of the card: today's use, or while it is pulled the way to the close, its threshold at the end
        float by = r.bottom - 3 * dp, bl = r.left + 6 * dp, bw = r.width() - 12 * dp;
        p.setStyle(Paint.Style.FILL); p.setColor((Math.round(al * 0.6f) << 24) | (Metro.RULE & 0xFFFFFF)); c.drawRect(bl, by, bl + bw, by + 2 * dp, p);
        if (drag) { p.setColor((al << 24) | ((kill ? Metro.RED : HomeData.ORANGE) & 0xFFFFFF)); c.drawRect(bl, by, bl + bw * prog, by + 2 * dp, p); }
        else { p.setColor((al << 24) | (col & 0xFFFFFF)); c.drawRect(bl, by, bl + bw * Math.min(1f, it.today / (float) Math.max(1, maxToday)), by + 2 * dp, p); }
    }

    String fitTo(String s, float w) {
        if (w <= 0 || p.measureText(s) <= w) return s;
        while (s.length() > 1 && p.measureText(s + "…") > w) s = s.substring(0, s.length() - 1);
        return s + "…";
    }


    /** the gesture's finger lifted: the grid stays for a tap */
    void release(boolean fromGesture) { openedAt = SystemClock.uptimeMillis(); }

    void text(Canvas c, String s, float x, float y, float sp, android.graphics.Typeface tf, int col, boolean right) { s = Calm.say(s); sp = Math.max(12, sp);
        p.setStyle(Paint.Style.FILL); p.setTypeface(tf == null ? MetroShade.mono(getContext()) : tf); p.setTextSize(sp * sd); p.setColor(col);
        Paint.Align was = p.getTextAlign();
        if (right) p.setTextAlign(Paint.Align.RIGHT);
        c.drawText(s, x, y, p);
        p.setTextAlign(was);
    }

    int live() { int n = 0; for (Item it : items) if (vis(it)) n++; return n; }

    final Runnable holdR = new Runnable() { public void run() {
        if (hot != null && !moved && dragMode == 0) { held = true; performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS); Item h = hot; hot = null; invalidate(); openMenu(h); }
    } };

    final Runnable flushR = new Runnable() { public void run() { flushPending(false); } };

    /** closed cards leave for good once their undo time is up (all of them at once with force, as the switcher goes) */
    void flushPending(boolean force) {
        long now = SystemClock.uptimeMillis();
        for (int i = pending.size() - 1; i >= 0; i--) {
            Item it = pending.get(i);
            if (force || now - it.pendAt >= UNDO_MS) { pending.remove(i); if (it.pend) terminate(it); }
        }
        if (!pending.isEmpty()) postDelayed(flushR, 500);
        laidOut = false; invalidate();
    }

    void closeCard(Item it) {
        it.pend = true; it.pendAt = SystemClock.uptimeMillis();
        pending.add(it);
        MetroFx.pattern(getContext(), MetroFx.HACK);
        removeCallbacks(flushR); postDelayed(flushR, UNDO_MS + 50);
        laidOut = false; invalidate();
    }

    void undoLast() {
        if (pending.isEmpty()) return;
        Item it = pending.remove(pending.size() - 1);
        it.pend = false;
        MetroFx.both(this, MetroFx.TICK);
        laidOut = false; invalidate();
    }

    @Override protected void onDetachedFromWindow() { removeCallbacks(holdR); flushPending(true); super.onDetachedFromWindow(); }

    /** pop-up window, close this app, close the others (with how many), from a hold on a card */
    void openMenu(final Item it) {
        ArrayList<String> opts = new ArrayList<String>();
        final ArrayList<Runnable> acts = new ArrayList<Runnable>();
        if (it.pkg2 == null && it.task == null) {
            opts.add("Open in pop-up window");
            acts.add(new Runnable() { public void run() { MetroFx.both(Switcher.this, MetroFx.TICK); popUp(it.pkg); } });
        }
        opts.add("Close this app");
        acts.add(new Runnable() { public void run() { closeCard(it); } });
        final int others = live() - 1;
        if (others > 0) {
            opts.add("Close the other " + others + " apps");
            acts.add(new Runnable() { public void run() {
                for (Item o : items) if (vis(o) && o != it && o.pkg2 == null && !o.same(it) && (it.pkg2 == null || !o.pkg.equals(it.pkg2))) terminate(o);
                laidOut = false; invalidate();
            } });
        }
        new Glass(getContext(), true, null).list(it.label, "SWITCHER // TASK", opts.toArray(new String[0]), -1, new Glass.Pick() {
            public void on(int w) { if (w >= 0 && w < acts.size()) acts.get(w).run(); }
        }).show();
    }

    void openItem(Item h) {
        MetroFx.both(this, MetroFx.TICK);
        if (h.pkg2 != null) openPair(h);
        else if (h.task != null) { try { ((android.app.ActivityManager.AppTask) h.task).moveToFront(); } catch (Throwable ignored) { } host.close(this); }
        else open(getContext().getPackageManager().getLaunchIntentForPackage(h.pkg));
    }

    /**
     * Touches, made hard to trigger by accident: a touch in the first 300 ms after opening (or after the gesture's
     * finger lifts) is ignored; a tap opens only when the finger went down and came up on the same card without moving;
     * closing needs a pull of 30 % of the width sideways (or a quick flick), and is undoable for 4 s; a vertical drag scrolls the cards.
     */
    static final float CLOSE = 0.30f;
    float scrollY0;
    boolean undoDown;
    android.view.VelocityTracker vt;
    @Override public boolean onTouchEvent(MotionEvent e) {
        float x = e.getX(), y = e.getY();
        int slop = ViewConfiguration.get(getContext()).getScaledTouchSlop();
        if (e.getActionMasked() == MotionEvent.ACTION_DOWN) { if (vt != null) vt.recycle(); vt = android.view.VelocityTracker.obtain(); }
        if (vt != null) vt.addMovement(e);
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                x0 = x; y0 = y; moved = false; held = false; dragX = 0; dragMode = 0; scrollY0 = scroll; undoDown = false;
                hot = null; touched = null;
                if (SystemClock.uptimeMillis() - openedAt < 300) return true;
                if (undoR.contains(x, y)) { undoDown = true; return true; }
                hot = at(x, y); touched = hot;
                if (hot != null) postDelayed(holdR, 600);
                invalidate();
                return true;
            case MotionEvent.ACTION_MOVE:
                if (Math.hypot(x - x0, y - y0) > slop * 1.5f) { moved = true; removeCallbacks(holdR); }
                if (dragMode == 0 && moved && !undoDown) {
                    if (hot != null && Math.abs(x - x0) > Math.abs(y - y0)) dragMode = 1;      // the previous-app key too
                    else if (Math.abs(y - y0) > Math.abs(x - x0) && scrollMax > 0 && y0 < listR.bottom) { dragMode = 2; hot = null; }
                }
                if (dragMode == 1) { dragX = x - x0; invalidate(); }
                else if (dragMode == 2) { scroll = Math.max(0, Math.min(scrollMax, scrollY0 - (y - y0))); laidOut = false; invalidate(); }
                return true;
            case MotionEvent.ACTION_UP: {
                removeCallbacks(holdR);
                Item h = hot; int dm = dragMode; float dx = dragX;
                float vx = 0; if (vt != null) { vt.computeCurrentVelocity(1000); vx = Math.abs(vt.getXVelocity()); vt.recycle(); vt = null; }
                hot = null; dragX = 0; dragMode = 0;
                if (!allowed) { open(new Intent(android.provider.Settings.ACTION_USAGE_ACCESS_SETTINGS)); return true; }
                if (held) { invalidate(); return true; }
                if (undoDown) { undoDown = false; if (undoR.contains(x, y)) undoLast(); return true; }
                if (SystemClock.uptimeMillis() - openedAt < 300 && touched == null) return true;
                if (dm == 1 && h != null) {
                    if (Math.abs(dx) > getWidth() * CLOSE || (vx > 900 * dp && Math.abs(dx) > 40 * dp)) closeCard(h);   // a pull past 30 % of the width, or a quick flick
                    invalidate();
                    return true;
                }
                if (dm == 2) { invalidate(); return true; }
                if (h == null) {
                    if (y - y0 > 90 * dp && Math.abs(y - y0) > 1.5f * Math.abs(x - x0)) host.close(this);   // swipe down: back
                    else if (!moved && touched == null) host.close(this);                                    // a tap on nothing
                    invalidate();
                    return true;
                }
                if (!moved) { if (h == frontItem) host.close(this); else openItem(h); return true; }
                invalidate();                                     // moved off: nothing
                return true;
            }
            case MotionEvent.ACTION_CANCEL: removeCallbacks(holdR); hot = null; dragX = 0; dragMode = 0; invalidate(); return true;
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
