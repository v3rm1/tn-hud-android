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
 * App switcher as a thumb arc: the apps open now, newest first, fanned along an arc around the bottom corner of the
 * hand you use (learnt from where you tap, Learn.hand), each with one line of where you left it (the track playing,
 * the app's latest notification, else when you last used it). Slide the finger along the arc and let go on an app to
 * jump to it; straight from the swipe-up-and-hold gesture the finger never lifts (EdgeSwipe feeds its raw positions
 * here). Carry an app past the arc to terminate it; let go near the corner to change your mind (the arc stays for
 * taps), tap outside it, swipe down or press back to close. The list is the system's recents (DUMP or Shizuku), else
 * rebuilt from Usage access; no screenshots, as Android shows other apps' screens only to the system.
 */
final class Switcher extends View {
    interface Host { void close(Switcher s); }

    static final class Item { String pkg, pkg2, label, state; long last, today; int col, col2; float sz = 20; final RectF r = new RectF(); float dx, ax, ay; boolean gone; }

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
            post(new Runnable() { public void run() { items.clear(); items.addAll(got); loading = false; t0 = SystemClock.uptimeMillis(); invalidate(); } });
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

    // ---- the arc
    float ax0, ay0, R;                                            // the corner the arc turns around, and its radius
    boolean right = true;
    Item hot;                                                     // under the finger
    boolean killZone, othersZone, gesture, tracking;              // past the arc (and down: all the others); a hover from EdgeSwipe; a touch in progress
    Item armed;                                                   // the last app hovered on the arc itself

    void layoutArc() {
        float W = getWidth(), H = getHeight();
        right = Learn.hand(getContext()) >= 0;
        int n = 0; for (Item it : items) if (!it.gone) n++;
        R = Math.min(W * 0.80f, H * 0.44f) * (0.72f + 0.28f * Math.min(1, n / 7f));   // a few apps: a tighter arc, nearer the thumb
        ax0 = right ? W - 30 * dp : 30 * dp; ay0 = H - 64 * dp;
        int k = 0;
        for (Item it : items) {
            if (it.gone) continue;
            double th = Math.toRadians(n <= 1 ? 120 : 96 + (162 - 96) * (k / (double) (n - 1)));   // newest first, from up towards the side
            float cx = (float) Math.cos(th) * R, cy = (float) Math.sin(th) * R;
            it.ax = right ? ax0 + cx : ax0 - cx; it.ay = ay0 - cy;
            it.sz = k == 0 ? 24 : Math.max(15, 20 - k);          // the newest largest, then smaller along the arc
            float h = it.sz * dp; it.r.set(it.ax - h, it.ay - h, it.ax + h, it.ay + h);
            k++;
        }
    }

    @Override protected void onDraw(Canvas c) {
        float W = getWidth(), H = getHeight(), x = 16 * dp;
        long t = SystemClock.uptimeMillis() - t0;
        if (loading || t < 1100) postInvalidateOnAnimation();
        p.setStyle(Paint.Style.FILL); p.setColor(0xFF000000); c.drawRect(0, 0, W, H, p);
        p.setColor(0x10000000);
        for (float y = 0; y < H; y += 3 * dp) c.drawRect(0, y, W, y + Math.max(1, dp * 0.6f), p);
        text(c, NcPlate.decode("switch", t), x - 2 * dp, 74 * dp, 52, MetroShade.light, Metro.TEXT, false);
        text(c, !allowed ? "NEEDS USAGE ACCESS" : loading ? "SCANNING\u2026" : "ACTIVE LINKS \u00b7 " + live(), W - x, 70 * dp, 11, MetroShade.semi, Metro.ACCENT, true);
        if (!allowed) {
            text(c, "Settings \u203a Apps \u203a Special access \u203a Usage data access \u203a TN-HUD", x, 126 * dp, 14, MetroShade.regular, Metro.SUB, false);
            text(c, "tap to open it", x, 150 * dp, 12, null, Metro.DIM, false);
            return;
        }
        layoutArc();
        // the arc itself, faint, and the corner the thumb turns around
        p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(Math.max(1, dp)); p.setColor((Metro.ACCENT & 0xFFFFFF) | 0x30000000);
        RectF ov = new RectF(ax0 - R, ay0 - R, ax0 + R, ay0 + R);
        c.drawArc(ov, right ? 190 : 270, 80, false, p);           // from straight up round to the side
        p.setStyle(Paint.Style.FILL); p.setColor((Metro.ACCENT & 0xFFFFFF) | 0x50000000); c.drawCircle(ax0, ay0, 5 * dp, p);
        long now = System.currentTimeMillis();
        int k = 0;
        for (Item it : items) {
            if (it.gone) continue;
            float appear = loading ? 0 : Math.min(1, Math.max(0, (t - k * 45) / 300f));
            node(c, it, now, t, appear, W);
            k++;
        }
        info(c, x, W, now, t);
        text(c, "SLIDE ALONG \u00b7 LET GO TO JUMP \u00b7 PAST THE ARC TERMINATES \u00b7 PAST AND DOWN: ALL BUT ONE", x, H - 32 * dp, 10, null, Metro.DIM, false);
    }

    /** one app on the arc: its colour square and symbol only (the name and stats are at the top left) */
    void node(Canvas c, Item it, long now, long t, float a, float W) {
        boolean h = it == hot, dim = hot != null && !h;
        float s = (h ? it.sz + 8 : it.sz) * dp, ox = (1 - a) * (right ? 40 : -40) * dp;
        float cx = it.ax + ox, cy = it.ay;
        int al = Math.round(255 * a * (dim ? 0.4f : 1f));
        int col = h && killZone ? Metro.RED : it.col;
        boolean ol = Metro.outline(getContext());
        p.setStyle(ol ? Paint.Style.STROKE : Paint.Style.FILL); p.setStrokeWidth(1.4f * dp); p.setColor((al << 24) | (col & 0xFFFFFF));
        path.reset(); float cut = s * 0.45f;
        path.moveTo(cx - s, cy - s); path.lineTo(cx + s - cut, cy - s); path.lineTo(cx + s, cy - s + cut); path.lineTo(cx + s, cy + s); path.lineTo(cx - s, cy + s); path.close();
        c.drawPath(path, p);
        p.setTextAlign(Paint.Align.CENTER);
        if (it.pkg2 != null) {                                    // a pair: the second app's colour as the lower half, both symbols
            int c2 = h && killZone ? Metro.RED : it.col2;
            p.setStyle(ol ? Paint.Style.STROKE : Paint.Style.FILL); p.setColor((al << 24) | (c2 & 0xFFFFFF));
            c.drawRect(cx - s, cy, cx + s, cy + s, p);
            String[] nm = it.label.split(" \\+ ", 2);
            float ts = h ? 13 : 10;
            text(c, Metro.sym(nm[0]), cx, cy - s * 0.25f + 4 * sd, ts, MetroShade.semi, (al << 24) | ((ol ? col : MetroIcons.on(col)) & 0xFFFFFF), false);
            text(c, Metro.sym(nm.length > 1 ? nm[1] : "?"), cx, cy + s * 0.6f + 2 * sd, ts, MetroShade.semi, (al << 24) | ((ol ? c2 : MetroIcons.on(c2)) & 0xFFFFFF), false);
            p.setTextAlign(Paint.Align.LEFT);
            return;
        }
        text(c, Metro.sym(it.label), cx, cy + 6 * sd * (h ? 1.3f : 1f), (h ? 20 : 15) * it.sz / 20f, MetroShade.semi, (al << 24) | ((ol ? col : MetroIcons.on(col)) & 0xFFFFFF), false);
        p.setTextAlign(Paint.Align.LEFT);
    }

    /** the top left: the app under the finger (else the newest): its name, where you left it, when, how long today */
    void info(Canvas c, float x, float W, long now, long t) {
        Item it = hot;
        if (it == null) for (Item q : items) if (!q.gone) { it = q; break; }
        if (it == null) return;
        boolean live = it == hot;
        float y = 150 * dp, w = W - 2 * x;
        int col = live && killZone ? Metro.RED : it.col;
        p.setStyle(Paint.Style.FILL); p.setColor((live ? 0xFF000000 : 0x80000000) | (col & 0xFFFFFF));
        c.drawRect(x, y - 34 * dp, x + 4 * dp, y + 52 * dp, p);         // the app's colour as an edge
        float tx = x + 16 * dp, tw = w - 16 * dp;
        p.setTypeface(MetroShade.light); p.setTextSize(40 * sd);
        String nm = fitTo(NcPlate.decode(it.label.toLowerCase(Locale.getDefault()), Math.max(0, t - 120)), tw);
        text(c, nm, tx, y, 40, MetroShade.light, live ? (killZone ? Metro.RED : Metro.TEXT) : Metro.SUB, false);
        p.setTypeface(MetroShade.regular); p.setTextSize(15 * sd);
        String st = live && othersZone ? "LET GO: CLOSE ALL BUT THIS" : live && killZone ? "LET GO TO TERMINATE" : it.state != null ? it.state : live ? "" : "SLIDE ALONG THE ARC";
        if (!st.isEmpty()) text(c, fitTo(st, tw), tx, y + 28 * dp, 15, MetroShade.regular, live && killZone ? Metro.RED : Metro.SUB, false);
        p.setTypeface(MetroShade.mono(getContext())); p.setTextSize(11 * sd);
        String when = "LAST " + ago(now - it.last) + (it.today > 60000 ? " \u00b7 " + (it.today / 60000) + " MIN TODAY" : "");
        text(c, fitTo(when, tw), tx, y + 50 * dp, 11, null, Metro.DIM, false);
    }

    String fitTo(String s, float w) {
        if (w <= 0 || p.measureText(s) <= w) return s;
        while (s.length() > 1 && p.measureText(s + "\u2026") > w) s = s.substring(0, s.length() - 1);
        return s + "\u2026";
    }

    /** the finger at (x, y): the app nearest by angle once it is out on the arc; past the arc arms terminate */
    void hover(float x, float y) {
        if (!allowed || items.isEmpty()) return;
        if (R <= 0) layoutArc();
        float dx = x - ax0, dy = ay0 - y, d = (float) Math.hypot(dx, dy);
        Item was = hot; boolean kz = killZone, oz = othersZone;
        if (d < R * 0.45f) { hot = null; killZone = false; }
        else {
            double th = Math.toDegrees(Math.atan2(dy, right ? dx : -dx));
            Item best = null; double bd = 1e9;
            for (Item it : items) {
                if (it.gone) continue;
                double ith = Math.toDegrees(Math.atan2(ay0 - it.ay, right ? it.ax - ax0 : ax0 - it.ax));
                if (Math.abs(ith - th) < bd) { bd = Math.abs(ith - th); best = it; }
            }
            boolean past = d > R + 70 * dp && armed != null;
            if (past && y > ay0 - 40 * dp) { hot = armed; killZone = false; othersZone = true; }   // past the arc and down to the corner's level: close the rest
            else {
                othersZone = false;
                hot = bd < 18 ? best : null;
                killZone = hot != null && past && hot == armed;
            }
            if (hot != null && d <= R + 50 * dp) armed = hot;
        }
        if (hot != was && hot != null) {
            Item first = null, lastI = null;
            for (Item it : items) if (!it.gone) { if (first == null) first = it; lastI = it; }
            boolean end = hot == first || hot == lastI;           // a detent at each end of the arc
            performHapticFeedback(end ? android.view.HapticFeedbackConstants.VIRTUAL_KEY : android.view.HapticFeedbackConstants.CLOCK_TICK);
        }
        if (hot != was || kz != killZone || oz != othersZone) invalidate();
    }

    /** a position from EdgeSwipe's raw stream, as fractions of the screen */
    void hoverFrac(float fx, float fy) { gesture = true; hover(fx * getWidth(), fy * getHeight()); }

    /** the finger lifted: jump, terminate, or (from the gesture, with nothing chosen) stay for taps */
    void release(boolean fromGesture) {
        Item h = hot; boolean kill = killZone, others = othersZone;
        hot = null; killZone = false; othersZone = false; armed = null;
        if (h != null && others) { for (Item it : items) if (!it.gone && it != h && it.pkg2 == null && !it.pkg.equals(h.pkg) && !it.pkg.equals(h.pkg2)) terminate(it); invalidate(); return; }
        if (h != null && kill) { terminate(h); invalidate(); return; }
        if (h != null && h.pkg2 != null) { MetroFx.both(this, MetroFx.TICK); openPair(h); return; }
        if (h != null) { MetroFx.both(this, MetroFx.TICK); open(getContext().getPackageManager().getLaunchIntentForPackage(h.pkg)); return; }
        if (!fromGesture) host.close(this); else invalidate();
    }

    void text(Canvas c, String s, float x, float y, float sp, android.graphics.Typeface tf, int col, boolean right) {
        p.setStyle(Paint.Style.FILL); p.setTypeface(tf == null ? MetroShade.mono(getContext()) : tf); p.setTextSize(sp * sd); p.setColor(col);
        Paint.Align was = p.getTextAlign();
        if (right) p.setTextAlign(Paint.Align.RIGHT);
        c.drawText(s, x, y, p);
        p.setTextAlign(was);
    }

    int live() { int n = 0; for (Item it : items) if (!it.gone) n++; return n; }

    @Override public boolean onTouchEvent(MotionEvent e) {
        float x = e.getX(), y = e.getY();
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN: x0 = x; y0 = y; moved = false; tracking = true; hover(x, y); return true;
            case MotionEvent.ACTION_MOVE:
                if (Math.hypot(x - x0, y - y0) > ViewConfiguration.get(getContext()).getScaledTouchSlop()) moved = true;
                hover(x, y);
                return true;
            case MotionEvent.ACTION_UP:
                tracking = false;
                if (!allowed) { open(new Intent(android.provider.Settings.ACTION_USAGE_ACCESS_SETTINGS)); return true; }
                if (hot == null && y - y0 > 90 * dp && Math.abs(y - y0) > 1.5f * Math.abs(x - x0)) { host.close(this); return true; }   // swipe down: back
                release(false);
                return true;
            case MotionEvent.ACTION_CANCEL: tracking = false; hot = null; killZone = false; armed = null; invalidate(); return true;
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
