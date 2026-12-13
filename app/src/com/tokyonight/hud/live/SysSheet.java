package com.tokyonight.hud.live;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.os.SystemClock;
import android.view.MotionEvent;
import android.view.View;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.Locale;

/**
 * The system sheet inside the pull-down panel: live hardware/network/security/memory/disk/BT/uptime/log/keys/top-apps
 * terminal rows, extracted out of MetroStart.
 */
final class SysSheet extends View {
    final MetroStart ms;
    final HudLauncher l;
    final float dp, sd;
    final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    final ArrayList<float[]> rowY = new ArrayList<float[]>();   // {top, bottom, kind}
    final TextFit tfit = new TextFit();
    long openedAt;
    float x0, y0;
    final Runnable tick = new Runnable() { public void run() { invalidate(); } };

    Runnable onAct;                                             // before a row acts: the panel closes
    int contentH;

    SysSheet(MetroStart ms) {
        super(ms.l);
        this.ms = ms; this.l = ms.l; this.dp = ms.dp; this.sd = ms.sd;
        setClickable(true);
        openedAt = SystemClock.uptimeMillis();
    }

    @Override protected void onMeasure(int ws, int hs) {
        setMeasuredDimension(MeasureSpec.getSize(ws), Math.max(Math.round(120 * dp), contentH));
    }

    float sp(float v) { return v * sd; }

    void txt(Canvas c, String s, float x, float y, float size, Typeface tf, int col, Paint.Align a, boolean bold, boolean glow) {
        long age = SystemClock.uptimeMillis() - openedAt - (long) (y / Math.max(1, getHeight()) * 900);
        if (age < 520 && Metro.glitch(l)) { s = Metro.scramble(s, age / 520f, SystemClock.uptimeMillis() / 45 + (long) y); postInvalidateOnAnimation(); }
        p.setStyle(Paint.Style.FILL); p.setTypeface(tf); p.setTextSize(sp(size)); p.setColor(col); p.setTextAlign(a); p.setFakeBoldText(bold);
        tfit.fit(p, s, x, y, a, sp(size), Math.max(9 * dp, sp(size) * 0.75f), true); s = tfit.out;
        if (glow && ms.cyber()) p.setShadowLayer(2.5f * dp, 0, 0, (col & 0xFFFFFF) | 0x55000000);
        c.drawText(s, x, y, p);
        p.clearShadowLayer(); p.setFakeBoldText(false); p.setTextAlign(Paint.Align.LEFT);
    }

    boolean moving;
    ArrayList<Object[]> topApps = new ArrayList<Object[]>();
    long topAt;
    boolean usageOk;

    boolean usageAllowed() {
        try {
            android.app.AppOpsManager ao = (android.app.AppOpsManager) l.getSystemService(Context.APP_OPS_SERVICE);
            return ao.checkOpNoThrow("android:get_usage_stats", android.os.Process.myUid(), l.getPackageName()) == android.app.AppOpsManager.MODE_ALLOWED;
        } catch (Throwable t) { return false; }
    }

    void loadTop() {
        long now = System.currentTimeMillis();
        if (now - topAt < 30000) return;
        topAt = now;
        usageOk = usageAllowed();
        topApps.clear();
        if (!usageOk) return;
        try {
            android.app.usage.UsageStatsManager um = (android.app.usage.UsageStatsManager) l.getSystemService("usagestats");
            Calendar k = Calendar.getInstance(); k.set(Calendar.HOUR_OF_DAY, 0); k.set(Calendar.MINUTE, 0); k.set(Calendar.SECOND, 0);
            java.util.Map<String, android.app.usage.UsageStats> m = um.queryAndAggregateUsageStats(k.getTimeInMillis(), now);
            ArrayList<android.app.usage.UsageStats> L = new ArrayList<android.app.usage.UsageStats>(m.values());
            java.util.Collections.sort(L, new java.util.Comparator<android.app.usage.UsageStats>() {
                public int compare(android.app.usage.UsageStats a, android.app.usage.UsageStats b) { return Long.compare(b.getTotalTimeInForeground(), a.getTotalTimeInForeground()); }
            });
            android.content.pm.PackageManager pm = l.getPackageManager();
            for (android.app.usage.UsageStats u : L) {
                String pk = u.getPackageName();
                if (u.getTotalTimeInForeground() < 60000 || pk.equals(l.getPackageName()) || pk.startsWith("com.android.systemui") || pk.contains("launcher")) continue;
                try {
                    android.content.pm.ApplicationInfo ai = pm.getApplicationInfo(pk, 0);
                    topApps.add(new Object[]{String.valueOf(pm.getApplicationLabel(ai)).toLowerCase(Locale.getDefault()), ai.uid, u.getTotalTimeInForeground(), pk});
                } catch (Exception ignored) { }
                if (topApps.size() >= 5) break;
            }
        } catch (Throwable ignored) { }
    }

    void setMenu() {
        final String[] f = SettingLog.last(l, System.currentTimeMillis());
        if (f == null) return;
        final String back = SettingLog.show(f[3], f[4]);
        l.glass().list(SettingLog.line(f, l), "LAST SETTING CHANGED", new String[]{"put it back to " + back, "open the settings"}, -1, new Glass.Pick() { public void on(int w) {
            if (w == 0) {
                final String now0 = SettingLog.nowValue(l, f[1], f[3]);
                if (SettingLog.revert(l, f)) { Metro.toast(l, f[2].toLowerCase(Locale.getDefault()) + ": " + back); Undo.offer(ms, f[2].toLowerCase(Locale.getDefault()) + " put back", new Runnable() { public void run() {
                    SharedPreferences.Editor e = ms.sp.edit();
                    String ty = f[3], raw = now0;
                    try {
                        if (raw.equals("default")) e.remove(f[1]);
                        else if (ty.equals("b")) e.putBoolean(f[1], raw.equals("on"));
                        else if (ty.equals("i")) e.putInt(f[1], Integer.parseInt(raw));
                        else if (ty.equals("l")) e.putLong(f[1], Long.parseLong(raw));
                        else if (ty.equals("f")) e.putFloat(f[1], Float.parseFloat(raw));
                        else if (ty.equals("s")) e.putString(f[1], raw);
                    } catch (NumberFormatException ignored) { }
                    e.apply();
                } }); }
                else Metro.toast(l, "Can't put that one back");
                invalidate();
            } else if (onAct != null) { onAct.run(); ms.startIntent(new Intent(l, SetWallpaper.class)); }
        } }).show();
    }

    String logLast = ""; int logN; long logAt; boolean logBusy;

    void logRefresh() {
        long now = SystemClock.uptimeMillis();
        if (logBusy || now - logAt < 20000) return;
        logBusy = true; logAt = now;
        new Thread(new Runnable() { public void run() {
            final ArrayList<String> L = Incidents.lines(l, 1);
            final int n = Incidents.today(l);
            post(new Runnable() { public void run() { logLast = L.isEmpty() ? "" : L.get(0); logN = n; logBusy = false; invalidate(); } });
        } }).start();
    }

    static String gb(double b) { return b >= 1e9 ? String.format(Locale.US, "%.1f G", b / 1073741824.0) : String.format(Locale.US, "%.0f M", b / 1048576.0); }

    void clearMemory() {
        final android.app.ActivityManager am = (android.app.ActivityManager) l.getSystemService(Context.ACTIVITY_SERVICE);
        final android.app.ActivityManager.MemoryInfo mi = new android.app.ActivityManager.MemoryInfo();
        am.getMemoryInfo(mi);
        final long before = mi.availMem;
        final ArrayList<String> pk = new ArrayList<String>();
        for (HudLauncher.App a : l.apps) {
            String p = a.cn.getPackageName();
            if (!p.startsWith("com.tokyonight.hud") && !p.equals(Link.mPkg) && !pk.contains(p)) pk.add(p);
        }
        MetroFx.both(this, MetroFx.TICK);
        new Thread(new Runnable() { public void run() {
            if (Priv.ready()) Priv.run("am kill-all");
            else for (String p : pk) { try { am.killBackgroundProcesses(p); } catch (Throwable ignored) { } }
            try { Thread.sleep(1500); } catch (InterruptedException ignored) { }
            am.getMemoryInfo(mi);
            final long got = mi.availMem - before, now = mi.availMem;
            l.runOnUiThread(new Runnable() { public void run() {
                Metro.toast(l, got > 50L * 1048576 ? "memory cleared: " + gb(got) + " freed, " + gb(now) + " free" : "memory: " + gb(now) + " free, nothing more to clear");
                invalidate();
            } });
        } }).start();
    }

    static String rate(float bps) { return bps >= 1e6f ? String.format(Locale.US, "%.1f MB/s", bps / 1e6f) : String.format(Locale.US, "%.0f kB/s", bps / 1e3f); }
    static String dur(long ms0) { return Ops.dur(ms0); }

    float line(Canvas c, float y, int kind, String key, String value, String right, int col) {
        float W = getWidth(), base = y + 19 * dp, kw = 64 * dp;
        if (!key.isEmpty()) txt(c, "\u203a " + key, 4 * dp, base, 12, l.mono, Metro.DIM, Paint.Align.LEFT, false, false);
        p.setTypeface(l.mono); p.setTextSize(sp(10));
        float rw = right == null || right.isEmpty() ? 0 : Math.min(p.measureText(right), W * 0.36f) + 10 * dp;
        if (rw > 0) txt(c, right, W - 4 * dp, base, 10, l.mono, Metro.SUB, Paint.Align.RIGHT, false, false);
        p.setTextSize(sp(12));
        String v = value; while (v.length() > 1 && p.measureText(v) > W - kw - rw - 8 * dp) v = v.substring(0, v.length() - 2) + "\u2026";
        txt(c, v, kw, base, 12, l.mono, col, Paint.Align.LEFT, false, false);
        p.setColor(0xFF12141F); c.drawRect(0, y + 30 * dp - 1, W, y + 30 * dp, p);
        rowY.add(new float[]{y, y + 30 * dp, kind});
        return y + 30 * dp;
    }

    @Override protected void onDraw(Canvas c) {
        removeCallbacks(tick);
        float W = getWidth();
        tfit.begin(4 * dp, W - 4 * dp);
        rowY.clear();
        HudRenderer.Data d = HudBus.data;
        float y = 6 * dp;
        if (d == null) { txt(c, "waiting for the HUD\u2026", 4 * dp, y + 20 * dp, 12, l.mono, Metro.DIM, Paint.Align.LEFT, false, false); y += 30 * dp; }
        else {
            int bc = d.charging ? Metro.GREEN : d.battery <= 15 ? Metro.RED : d.battery <= 30 ? Metro.ORANGE : Metro.TEXT;
            y = line(c, y, MetroStart.K_BATT, "batt", d.battery + "%" + (d.charging ? " charging" : ""), (Float.isNaN(d.tempC) ? "" : String.format(Locale.US, "%.0f\u00B0", d.tempC)) + (d.voltMv > 0 ? String.format(Locale.US, " \u00b7 %.2f V", d.voltMv / 1000f) : ""), bc);
            y = line(c, y, MetroStart.K_POWER, "power", Float.isNaN(d.pwrW) ? "--" : String.format(Locale.US, "%.1f W %s", d.pwrW, d.pwrIn ? "in" : "out"), "", Metro.TEXT);
            y = line(c, y, MetroStart.K_RAM, "mem", d.ramTotal > 0 ? String.format(Locale.US, "%.0f%%", d.ramPct) + (d.ramAvail >= 0 ? " \u00b7 " + gb(d.ramAvail) + " free" : "") : "--", "tap: clear", d.ramPct > 85 ? Metro.RED : Metro.TEXT);
            y = line(c, y, MetroStart.K_DISK, "disk", gb(d.free) + " free", "of " + gb(d.total), d.total > 0 && d.free < d.total * 0.1 ? Metro.RED : Metro.TEXT);
            long[] nt = Ops.netToday(l);
            y = line(c, y, MetroStart.K_NET, "net", (d.net == null ? "--" : d.net.toLowerCase(Locale.ROOT)) + (d.vpn ? " \u00b7 vpn" : ""), "\u2193 " + rate(d.rxBps) + (nt == null ? "" : " \u00b7 " + Ops.bytes(nt[0] + nt[1]).toLowerCase(Locale.ROOT)), "OFFLINE".equals(d.net) ? Metro.RED : Metro.TEXT);
            y = line(c, y, MetroStart.K_BT, "bt", d.btN > 0 && d.btName[0] != null ? d.btName[0].toLowerCase(Locale.getDefault()) + (d.btN > 1 ? " +" + (d.btN - 1) : "") : (d.btState != null && d.btState.toLowerCase(Locale.ROOT).contains("off") ? "off" : "none"), d.btN > 0 && d.btLvl[0] >= 0 ? d.btLvl[0] + "%" : "", Metro.TEXT);
            y = line(c, y, MetroStart.K_UP, "up", d.uptimeMs > 0 ? dur(d.uptimeMs) : "--", d.unlocks + " unlocks", Metro.TEXT);
            Ops.Sec sec = Ops.security(l, d);
            int ni = sec.issues.size();
            y = line(c, y, MetroStart.K_SEC, "sec", ni == 0 ? "secure" : ni + (ni == 1 ? " issue" : " issues"), ni == 0 ? "" : sec.issues.get(0).toLowerCase(Locale.ROOT), ni == 0 ? Metro.DIM : Metro.RED);
            logRefresh();
            y = line(c, y, MetroStart.K_LOG, "log", logLast.isEmpty() ? "--" : logLast, logN + " today", Metro.DIM);
            y = line(c, y, -6, "out", Ops.output(l), Ops.mediaVol(l), Metro.TEXT);
            y = line(c, y, -5, "keys", TnKeyboard.name(TnKeyboard.current(l)), TnKeyboard.mine(l) ? "tap: gboard" : "tap: tn-hud", Metro.TEXT);
            if (KeyLib.running) y = line(c, y, -4, "keys", KeyLib.line(), "music", Metro.DIM);
            ArrayList<HudLauncher.App> nx = Learn.next(l, l);
            if (!nx.isEmpty()) { float na = Learn.nextAccuracy(l); y = line(c, y, -3, "next", nx.get(0).label.toLowerCase(Locale.getDefault()) + (nx.size() > 1 ? ", " + nx.get(1).label.toLowerCase(Locale.getDefault()) : ""), na < 0 ? "learning" : Math.round(na * 100) + " % held", Metro.TEXT); }
            if (Ask.on(l)) { String sp0 = Ask.speed(); y = line(c, y, MetroStart.K_ASKSYS, "ask", Ask.conn != null ? "loaded" : "asleep", sp0 == null ? "" : sp0.toLowerCase(Locale.ROOT), Metro.DIM); }
            String[] chg = SettingLog.last(l, System.currentTimeMillis());
            if (chg != null) y = line(c, y, -2, "set", SettingLog.line(chg, l), SettingLog.ago(Long.parseLong(chg[0]), System.currentTimeMillis()), Metro.SUB);
            y = line(c, y, MetroStart.K_DOC, "diag", "battery wear, cameras, sensors \u203a", "", Metro.SUB);
            y = line(c, y, MetroStart.K_BD, "replay", "the last 24 h \u203a", "", Metro.SUB);
            loadTop();
            if (!usageOk) y = line(c, y, -1, "top", "grant usage access \u203a", "", Metro.SUB);
            else for (int i = 0; i < topApps.size() && i < 3; i++) {
                Object[] a = topApps.get(i);
                y = line(c, y, -100 - i, i == 0 ? "top" : "", ((String) a[0]).toLowerCase(Locale.getDefault()), dur((Long) a[2]), Metro.TEXT);
            }
        }
        int want = Math.round(y + 8 * dp);
        if (Math.abs(want - contentH) > 4 * dp) { contentH = want; requestLayout(); }
        long since = SystemClock.uptimeMillis() - openedAt;
        boolean anim = moving; moving = false;
        if (isShown()) postDelayed(tick, anim || since < 500 ? 16 : 1000);
    }

    @Override public boolean onTouchEvent(MotionEvent e) {
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN: x0 = e.getRawX(); y0 = e.getY(); return true;
            case MotionEvent.ACTION_UP: {
                float dx = e.getRawX() - x0, dy = e.getY() - y0;
                if (Math.hypot(dx, dy) < 16 * dp)
                    for (float[] r : rowY) if (y0 >= r[0] && y0 < r[1]) {
                        MetroFx.both(this, MetroFx.TICK);
                        int k = (int) r[2];
                        if (k != MetroStart.K_RAM && k != MetroStart.K_DISK && k != MetroStart.K_NET && k != MetroStart.K_BATT && k != MetroStart.K_POWER && k != MetroStart.K_UP && k != MetroStart.K_BT && onAct != null) onAct.run();
                        if (k == -2) { setMenu(); break; }
                        if (k == -4) break;
                        if (k == -6) { if (onAct != null) onAct.run(); try { l.startActivity(new Intent(android.provider.Settings.Panel.ACTION_VOLUME).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); } catch (Throwable x) { ms.startIntent(new Intent(android.provider.Settings.ACTION_SOUND_SETTINGS)); } break; }
                        if (k == -5) { final boolean toMine = !TnKeyboard.mine(l); new Thread(new Runnable() { public void run() { final String r = TnKeyboard.use(l, toMine); l.runOnUiThread(new Runnable() { public void run() { Metro.toast(l, r); invalidate(); } }); } }).start(); break; }
                        if (k == -3) { ArrayList<HudLauncher.App> nx = Learn.next(l, l); if (!nx.isEmpty()) { if (onAct != null) onAct.run(); l.launch(nx.get(0)); } break; }
                        if (k == -1) ms.startIntent(new Intent(android.provider.Settings.ACTION_USAGE_ACCESS_SETTINGS));
                        else if (k <= -100) {
                            int i = -100 - k;
                            if (i < topApps.size()) ms.openPkg((String) topApps.get(i)[3]);
                        } else if (k == MetroStart.K_RAM) clearMemory();
                        else if (k == MetroStart.K_LOG) ms.showLog();
                        else if (k == MetroStart.K_ASKSYS) l.startActivity(AskAct.open(l, "text", null));
                        else if (k == MetroStart.K_DISK || k == MetroStart.K_NET || k == MetroStart.K_BATT || k == MetroStart.K_POWER || k == MetroStart.K_UP || k == MetroStart.K_BT) ms.sysMenu(k);
                        else ms.tap(k, null);
                        break;
                    }
                return true;
            }
            default: return true;
        }
    }
}
