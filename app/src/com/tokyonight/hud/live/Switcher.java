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
 * App switcher as live tiles: the apps open now (up to eight, and a pair you hop between) on a four-column grid set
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

    static final class Item { String pkg, pkg2, label, state; long last, today; int col, col2; final RectF r = new RectF(); boolean gone; }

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
        new Thread(new Runnable() { public void run() {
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
        android.content.SharedPreferences sp = c.getSharedPreferences("hud", Context.MODE_PRIVATE);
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
            items.add(it);
            if (items.size() >= 8) break;
        }
        if (!sp.getBoolean("swPairs", true)) return;
        // pairs: two open apps you hopped between six times or more today (three round trips) are one more entry, after the
        // newest app, that opens them side by side
        String best = null; int bn = 5;
        for (java.util.Map.Entry<String, Integer> h : hops.entrySet()) if (h.getValue() > bn) {
            String[] ab = h.getKey().split("\\|");
            Item a = null, b = null;
            for (Item it : items) { if (it.pkg.equals(ab[0])) a = it; if (it.pkg.equals(ab[1])) b = it; }
            if (a != null && b != null) { bn = h.getValue(); best = h.getKey(); }
        }
        if (best != null) {
            String[] ab = best.split("\\|");
            Item a = null, b = null;
            for (Item it : items) { if (it.pkg.equals(ab[0])) a = it; if (it.pkg.equals(ab[1])) b = it; }
            if (b.last > a.last) { Item x = a; a = b; b = x; }       // the one you were in last goes on top
            Item pr = new Item();
            pr.pkg = a.pkg; pr.pkg2 = b.pkg; pr.label = a.label + " + " + b.label; pr.col = a.col; pr.col2 = b.col;
            pr.last = Math.max(a.last, b.last); pr.today = a.today + b.today;
            pr.state = "SIDE BY SIDE \u00b7 " + bn + " HOPS TODAY";
            items.add(Math.min(1, items.size()), pr);
        }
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
    float gridTop;
    boolean laidOut;

    /** heat 0..1: today's time in the app against the most used open app (recency breaks ties) */
    float heat(Item it) {
        long mx = 1; for (Item q : items) if (!q.gone) mx = Math.max(mx, q.today);
        return Math.max(0.15f, Math.min(1, it.today / (float) mx));
    }

    /**
     * Spans by rank of heat: the hottest 4 x 2, the next two 2 x 2, the next four 2 x 1, the rest 1 x 1, packed row by
     * row from the top into the first gap that fits, then the whole grid set down against the bottom (the thumb's
     * half). A pair is always 4 x 1.
     */
    void layoutGrid() {
        float W = getWidth(), H = getHeight(), m = 16 * dp, gap = 6 * dp;
        float cell = (W - 2 * m - (COLS - 1) * gap) / COLS;
        ArrayList<Item> L = new ArrayList<Item>();
        for (Item it : items) if (!it.gone) L.add(it);
        final HashMap<Item, Float> hv = new HashMap<Item, Float>();
        for (Item it : L) hv.put(it, it.today + Math.max(0, 3600000L - (System.currentTimeMillis() - it.last)) / 60f);
        ArrayList<Item> byHeat = new ArrayList<Item>(L);
        java.util.Collections.sort(byHeat, new java.util.Comparator<Item>() { public int compare(Item a, Item b) { return Float.compare(hv.get(b), hv.get(a)); } });
        HashMap<Item, int[]> span = new HashMap<Item, int[]>();
        int rank = 0;
        for (Item it : byHeat) {
            if (it.pkg2 != null) { span.put(it, new int[]{4, 1}); continue; }
            span.put(it, rank == 0 ? new int[]{4, 2} : rank <= 2 ? new int[]{2, 2} : rank <= 6 ? new int[]{2, 1} : new int[]{1, 1});
            rank++;
        }
        boolean[][] used = new boolean[32][COLS];
        HashMap<Item, int[]> pos = new HashMap<Item, int[]>();
        int rows = 0;
        for (Item it : byHeat) {                                   // the hottest first, so it takes the top left
            int[] s = span.get(it);
            boolean placed = false;
            for (int r = 0; r < 30 && !placed; r++)
                for (int c0 = 0; c0 + s[0] <= COLS && !placed; c0++) {
                    boolean free = true;
                    for (int y = r; y < r + s[1] && free; y++) for (int x = c0; x < c0 + s[0]; x++) if (used[y][x]) { free = false; break; }
                    if (!free) continue;
                    for (int y = r; y < r + s[1]; y++) for (int x = c0; x < c0 + s[0]; x++) used[y][x] = true;
                    pos.put(it, new int[]{c0, r, s[0], s[1]});
                    rows = Math.max(rows, r + s[1]);
                    placed = true;
                }
        }
        float rowH = Math.min(cell, (H - 72 * dp - 170 * dp - Math.max(0, rows - 1) * gap) / Math.max(1, rows));   // many apps: flatter rows, never off screen
        float gh = rows * rowH + Math.max(0, rows - 1) * gap;
        gridTop = Math.max(170 * dp, H - 72 * dp - gh);
        for (Item it : L) {
            int[] q = pos.get(it);
            if (q == null) { it.r.setEmpty(); continue; }
            float l = m + q[0] * (cell + gap), t = gridTop + q[1] * (rowH + gap);
            it.r.set(l, t, l + q[2] * cell + (q[2] - 1) * gap, t + q[3] * rowH + (q[3] - 1) * gap);
        }
        laidOut = true;
    }

    @Override protected void onSizeChanged(int w, int h, int ow, int oh) { laidOut = false; }

    @Override protected void onDraw(Canvas c) {
        float W = getWidth(), H = getHeight(), x = 16 * dp;
        long t = SystemClock.uptimeMillis() - t0;
        if (loading || t < 900) postInvalidateOnAnimation();
        p.setStyle(Paint.Style.FILL); p.setColor(0xFF000000); c.drawRect(0, 0, W, H, p);
        p.setColor(0x10000000);
        for (float y = 0; y < H; y += 3 * dp) c.drawRect(0, y, W, y + Math.max(1, dp * 0.6f), p);
        text(c, NcPlate.decode("switch", t), x - 2 * dp, 74 * dp, 52, MetroShade.light, Metro.TEXT, false);
        text(c, !allowed ? "NEEDS USAGE ACCESS" : loading ? "SCANNING…" : "ACTIVE LINKS · " + live(), W - x, 70 * dp, 11, MetroShade.semi, Metro.ACCENT, true);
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
                : "TAP TO SWITCH · PULL SIDEWAYS TO TERMINATE · HOLD: CLOSE ALL BUT ONE";
        text(c, hint, x, H - 32 * dp, 10, null, hot != null && (holdArmed || Math.abs(dragX) > W / 3) ? Metro.RED : Metro.DIM, false);
    }

    /** one app: its colour as heat (fill alpha in solid, edge weight in outline), symbol, name, where you left it, time */
    void tile(Canvas c, Item it, long now, float a) {
        float W = getWidth();
        boolean h = it == hot;
        float ox = h ? dragX : 0, oy = (1 - HudLauncher.smooth(a)) * 28 * dp;
        RectF r = new RectF(it.r); r.offset(ox, oy);
        float ht = heat(it), fade = h ? Math.max(0.3f, 1 - Math.abs(dragX) / W) : 1;
        boolean kill = h && (Math.abs(dragX) > W / 3), keep = h && holdArmed;
        int col = kill ? Metro.RED : it.col;
        int al = Math.round(255 * a * fade);
        boolean ol = Metro.outline(getContext());
        float cut = Math.min(r.width(), r.height()) * 0.18f;
        path.reset();
        path.moveTo(r.left, r.top); path.lineTo(r.right - cut, r.top); path.lineTo(r.right, r.top + cut); path.lineTo(r.right, r.bottom); path.lineTo(r.left, r.bottom); path.close();
        if (ol) {
            p.setStyle(Paint.Style.STROKE); p.setStrokeWidth((1 + 2 * ht) * dp); p.setColor((al << 24) | (col & 0xFFFFFF));
            c.drawPath(path, p);
        } else {
            p.setStyle(Paint.Style.FILL); p.setColor((Math.round(al * (0.30f + 0.70f * ht)) << 24) | (col & 0xFFFFFF));
            c.drawPath(path, p);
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
        text(c, Metro.sym(it.pkg2 != null ? nm.split(" \\+ ", 2)[0] : nm), px0, r.top + (big ? 46 : 26) * sd, big ? 36 : wide ? 20 : 16, MetroShade.semi, fg, false);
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
        float x = e.getX(), y = e.getY();
        int slop = ViewConfiguration.get(getContext()).getScaledTouchSlop();
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                x0 = x; y0 = y; moved = false; holdArmed = false; dragX = 0;
                if (SystemClock.uptimeMillis() - openedAt < 300) { hot = null; touched = null; return true; }
                hot = at(x, y); touched = hot;
                if (hot != null) postDelayed(holdR, 600);
                invalidate();
                return true;
            case MotionEvent.ACTION_MOVE:
                if (Math.hypot(x - x0, y - y0) > slop * 1.5f) { moved = true; if (!holdArmed) removeCallbacks(holdR); }
                if (hot != null && !holdArmed && Math.abs(x - x0) > Math.abs(y - y0)) { dragX = x - x0; invalidate(); }
                return true;
            case MotionEvent.ACTION_UP: {
                removeCallbacks(holdR);
                Item h = hot; boolean keep = holdArmed; float dx = dragX;
                hot = null; holdArmed = false; dragX = 0;
                if (!allowed) { open(new Intent(android.provider.Settings.ACTION_USAGE_ACCESS_SETTINGS)); return true; }
                if (touched == null && SystemClock.uptimeMillis() - openedAt < 300) return true;
                if (h == null) {
                    if (y - y0 > 90 * dp && Math.abs(y - y0) > 1.5f * Math.abs(x - x0)) host.close(this);   // swipe down: back
                    else if (!moved && touched == null) host.close(this);                                // a tap on nothing
                    invalidate();
                    return true;
                }
                if (keep) {
                    for (Item it : items) if (!it.gone && it != h && it.pkg2 == null && !it.pkg.equals(h.pkg) && !it.pkg.equals(h.pkg2)) terminate(it);
                    laidOut = false; invalidate(); return true;
                }
                if (Math.abs(dx) > getWidth() / 3f) { terminate(h); laidOut = false; invalidate(); return true; }
                if (!moved && h.r.contains(x, y)) {
                    MetroFx.both(this, MetroFx.TICK);
                    if (h.pkg2 != null) openPair(h); else open(getContext().getPackageManager().getLaunchIntentForPackage(h.pkg));
                    return true;
                }
                invalidate();                                     // moved off, or pulled too little: nothing
                return true;
            }
            case MotionEvent.ACTION_CANCEL: removeCallbacks(holdR); hot = null; holdArmed = false; dragX = 0; invalidate(); return true;
        }
        return true;
    }

    void terminate(Item it) {
        it.gone = true;
        if (it.pkg2 != null) return;                              // a pair entry only leaves the arc; its apps stay
        Integer task = taskOf.get(it.pkg);
        if (task != null && Priv.ready()) {                       // Shizuku: really close it, gone from One UI's recents too
            Priv.runAsync("am stack remove " + task, null);
            MetroFx.pattern(getContext(), MetroFx.HACK);
            invalidate();
            return;
        }
        try { ((android.app.ActivityManager) getContext().getSystemService(Context.ACTIVITY_SERVICE)).killBackgroundProcesses(it.pkg); } catch (Throwable ignored) { }
        getContext().getSharedPreferences("hud", Context.MODE_PRIVATE).edit().putLong("swKill_" + it.pkg, System.currentTimeMillis()).apply();   // off the list until it is opened again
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

    void open(Intent i) {
        if (i != null) try { getContext().startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)); } catch (Throwable ignored) { }
        host.close(this);
    }

    @Override public boolean dispatchKeyEvent(KeyEvent e) {
        if (e.getKeyCode() == KeyEvent.KEYCODE_BACK) { if (e.getAction() == KeyEvent.ACTION_UP) host.close(this); return true; }
        return super.dispatchKeyEvent(e);
    }
}
