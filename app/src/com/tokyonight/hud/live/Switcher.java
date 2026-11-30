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
 * App switcher: the apps open now, newest first: the system's own recents list when TN-HUD holds DUMP (granted over
 * adb), else rebuilt from the usage log (resumed and not destroyed since boot), as Night City cards in each app's colour (no thumbnails:
 * Android shows other apps' screens only to the system). Tap a card to jump back, swipe it sideways to terminate
 * its background processes, tap outside or press back to close. Shown over any app by the TN-HUD pull-down service;
 * the list comes from Usage access (the same permission the sys sheet's "top" list uses).
 */
final class Switcher extends View {
    interface Host { void close(Switcher s); }

    static final class Item { String pkg, label; long last, today; int col; final RectF r = new RectF(); float dx; boolean gone; }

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
        try {
            android.app.usage.UsageEvents ev = um.queryEvents(since, now);
            android.app.usage.UsageEvents.Event e = new android.app.usage.UsageEvents.Event();
            while (ev.hasNextEvent()) {
                ev.getNextEvent(e);
                int ty = e.getEventType();
                String pk = e.getPackageName(), cl = e.getClassName() == null ? "" : e.getClassName();
                if (ty == 1) {                                    // ACTIVITY_RESUMED (MOVE_TO_FOREGROUND)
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
            items.add(it);
            if (items.size() >= 10) break;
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

    @Override protected void onDraw(Canvas c) {
        float W = getWidth(), x = 16 * dp, top = 96 * dp;
        long t = SystemClock.uptimeMillis() - t0;
        if (loading || t < 1100) postInvalidateOnAnimation();     // keep drawing until the cards are in and the names decoded
        p.setStyle(Paint.Style.FILL); p.setColor(0xFF000000); c.drawRect(0, 0, W, getHeight(), p);
        p.setColor(0x10000000);
        for (float y = 0; y < getHeight(); y += 3 * dp) c.drawRect(0, y, W, y + Math.max(1, dp * 0.6f), p);
        text(c, NcPlate.decode("switch", t), x - 2 * dp, 74 * dp, 52, MetroShade.light, Metro.TEXT, false);
        text(c, !allowed ? "NEEDS USAGE ACCESS" : loading ? "SCANNING\u2026" : "ACTIVE LINKS \u00b7 " + live(), W - x, 70 * dp, 11, MetroShade.semi, Metro.ACCENT, true);
        if (!allowed) {
            text(c, "Settings › Apps › Special access › Usage data access › TN-HUD", x, top + 30 * dp, 14, MetroShade.regular, Metro.SUB, false);
            text(c, "tap to open it", x, top + 54 * dp, 12, null, Metro.DIM, false);
            return;
        }
        float ch = 76 * dp, gap = 10 * dp, y = top;
        long now = System.currentTimeMillis();
        for (int i = 0; i < items.size(); i++) {
            Item it = items.get(i);
            if (it.gone) continue;
            float appear = loading ? 0 : Math.min(1, Math.max(0, (t - i * 45) / 300f));
            float ox = (1 - appear * appear * (3 - 2 * appear)) * 60 * dp + it.dx;
            it.r.set(x + ox, y, W - x + ox, y + ch);
            card(c, it, now, t, appear);
            y += ch + gap;
            if (y > getHeight() - 60 * dp) break;
        }
        text(c, "TAP JUMP \u00b7 \u2194 TERMINATE \u00b7 \u2193 BACK", x, getHeight() - 32 * dp, 10, null, Metro.DIM, false);
    }

    void card(Canvas c, Item it, long now, long t, float a) {
        RectF r = it.r;
        float cut = 14 * dp;
        path.reset();
        path.moveTo(r.left, r.top); path.lineTo(r.right - cut, r.top); path.lineTo(r.right, r.top + cut); path.lineTo(r.right, r.bottom); path.lineTo(r.left, r.bottom); path.close();
        int al = Math.round(255 * a);
        boolean ol = Metro.outline(getContext());
        // outline look: a quiet card (the tiles' line colour, no tint), the app's colour only on its square and symbol
        if (!ol) { p.setStyle(Paint.Style.FILL); p.setColor((Math.round(0x22 * a) << 24) | (it.col & 0xFFFFFF)); c.drawPath(path, p); }
        p.setStyle(Paint.Style.STROKE); p.setStrokeWidth((ol ? 1f : 1.3f) * dp); p.setColor((al << 24) | ((ol ? Metro.LINE : it.col) & 0xFFFFFF)); c.drawPath(path, p);
        p.setColor((al << 24) | (it.col & 0xFFFFFF));
        if (!ol) { p.setStyle(Paint.Style.FILL); c.drawRect(r.left, r.top + 10 * dp, r.left + 4 * dp, r.bottom - 10 * dp, p); }
        if (ol) { p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(1f * dp); }   // the app's colour square with its symbol (outlined in the outline look)
        c.drawRect(r.left + 14 * dp, r.top + 14 * dp, r.left + 62 * dp, r.bottom - 14 * dp, p);
        p.setStyle(Paint.Style.FILL);
        p.setTextAlign(Paint.Align.CENTER);
        text(c, Metro.sym(it.label), r.left + 38 * dp, r.centerY() + 7 * sd, 18, MetroShade.semi, (al << 24) | ((ol ? it.col : MetroIcons.on(it.col)) & 0xFFFFFF), false);
        p.setTextAlign(Paint.Align.LEFT);
        String nm = NcPlate.decode(it.label.toLowerCase(Locale.getDefault()), Math.max(0, t - 120));
        text(c, nm, r.left + 76 * dp, r.top + 34 * dp, 24, MetroShade.light, (al << 24) | (Metro.TEXT & 0xFFFFFF), false);
        String sub = "LAST " + ago(now - it.last) + (it.today > 60000 ? " · " + (it.today / 60000) + " MIN TODAY" : "");
        text(c, sub, r.left + 76 * dp, r.top + 56 * dp, 10, null, (al << 24) | (Metro.DIM & 0xFFFFFF), false);
        if (Math.abs(it.dx) > 40 * dp) text(c, "TERMINATE", r.right - 16 * dp, r.centerY() + 5 * sd, 12, MetroShade.semi, Metro.RED, true);
    }

    void text(Canvas c, String s, float x, float y, float sp, android.graphics.Typeface tf, int col, boolean right) {
        p.setStyle(Paint.Style.FILL); p.setTypeface(tf == null ? MetroShade.mono(getContext()) : tf); p.setTextSize(sp * sd); p.setColor(col);
        Paint.Align was = p.getTextAlign();
        if (right) p.setTextAlign(Paint.Align.RIGHT);
        c.drawText(s, x, y, p);
        p.setTextAlign(was);
    }

    int live() { int n = 0; for (Item it : items) if (!it.gone) n++; return n; }

    Item at(float x, float y) { for (Item it : items) if (!it.gone && it.r.contains(x, y)) return it; return null; }

    @Override public boolean onTouchEvent(MotionEvent e) {
        float x = e.getX(), y = e.getY();
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN: touched = at(x, y); x0 = x; y0 = y; moved = false; return true;
            case MotionEvent.ACTION_MOVE:
                if (Math.hypot(x - x0, y - y0) > ViewConfiguration.get(getContext()).getScaledTouchSlop()) moved = true;
                if (touched != null && moved && Math.abs(x - x0) > Math.abs(y - y0)) { touched.dx = x - x0; invalidate(); }
                return true;
            case MotionEvent.ACTION_UP:
                if (!allowed) { open(new Intent(android.provider.Settings.ACTION_USAGE_ACCESS_SETTINGS)); return true; }
                if (y - y0 > 90 * dp && Math.abs(y - y0) > 1.5f * Math.abs(x - x0)) { host.close(this); return true; }   // swipe down: back to where you were
                if (touched == null) { if (!moved) host.close(this); return true; }
                if (Math.abs(touched.dx) > getWidth() * 0.3f) { terminate(touched); return true; }
                if (!moved) { MetroFx.both(this, MetroFx.TICK); open(getContext().getPackageManager().getLaunchIntentForPackage(touched.pkg)); return true; }
                touched.dx = 0; invalidate();
                return true;
            case MotionEvent.ACTION_CANCEL: if (touched != null) { touched.dx = 0; invalidate(); } return true;
        }
        return true;
    }

    void terminate(Item it) {
        it.gone = true;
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

    void open(Intent i) {
        if (i != null) try { getContext().startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)); } catch (Throwable ignored) { }
        host.close(this);
    }

    @Override public boolean dispatchKeyEvent(KeyEvent e) {
        if (e.getKeyCode() == KeyEvent.KEYCODE_BACK) { if (e.getAction() == KeyEvent.ACTION_UP) host.close(this); return true; }
        return super.dispatchKeyEvent(e);
    }
}
