package com.tokyonight.hud.live;

import android.content.Context;
import android.content.Intent;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.View;

import java.util.Locale;

/**
 * HUD status bar (pref sbOn): a black bar drawn over One UI's status bar by the TN-HUD pull-down service, in the
 * launcher's look: on the left a slim severity tick and the number of notifications (TN-HUD Link), on the right the call,
 * Do Not Disturb, ringer and VPN flags, the network, the live data rate and the battery percentage.
 * It takes no touches (they reach the system and the pull-down strip below it) and steps aside while an app is
 * fullscreen. The camera hole sits in the gap in the middle.
 */
final class HudBar extends View {
    final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    final float dp, sd;
    int battery = -1, batTemp = -1; boolean charging; String net = ""; boolean wifi, vpn, call, dnd, roam, saver, metered; int ringer = 2;
    boolean apOn; int apClients; long apAt;
    long timeUntil;                                               // a tap on the battery (the pull-down strip): its time to empty or full, 5 s

    void showTime() { timeUntil = android.os.SystemClock.uptimeMillis() + 5000; invalidate(); postInvalidateDelayed(5100); }

    /** "4H 10M LEFT" on battery (Learn's drain for this time of day), "FULL IN 0:40" charging; null when unknown */
    String batteryTime() {
        HudRenderer.Data d = HudBus.data;
        if (charging) {
            StringBuilder b = new StringBuilder();
            if (d != null && !Float.isNaN(d.pwrW) && Math.abs(d.pwrW) >= 0.2f) b.append(String.format(Locale.US, "%.1fW ", Math.abs(d.pwrW)));
            if (batTemp > 0) b.append(Math.round(batTemp / 10f)).append("\u00b0 ");
            if (d != null && d.fullInMs > 0) b.append("FULL ").append(Day.hm(System.currentTimeMillis() + d.fullInMs));
            else if (battery >= 100) b.append("FULL");
            else if (b.length() == 0) b.append("CHARGING");
            return b.toString().trim();
        }
        long u = d == null ? -1 : Learn.batteryUntil(getContext(), d), m = (u - System.currentTimeMillis()) / 60000;
        return u < 0 || m < 0 ? null : (m >= 60 ? (m / 60) + "H " + (m % 60) + "M" : m + " MIN") + " LEFT";
    }

    HudBar(Context c) {
        super(c);
        dp = c.getResources().getDisplayMetrics().density; sd = c.getResources().getDisplayMetrics().scaledDensity;
        MetroShade.fonts(c);
        p.setFontFeatureSettings("tnum");
        setBackgroundColor(0xFF000000);
    }

    /** read everything again (cheap system calls) and redraw */
    void refresh() {
        Context c = getContext();
        try {
            Intent b = c.registerReceiver(null, new android.content.IntentFilter(Intent.ACTION_BATTERY_CHANGED));
            if (b != null) {
                int lv = b.getIntExtra("level", -1), sc = b.getIntExtra("scale", 100);
                battery = lv < 0 ? -1 : Math.round(lv * 100f / sc);
                int st = b.getIntExtra("status", 0);
                charging = st == android.os.BatteryManager.BATTERY_STATUS_CHARGING || st == android.os.BatteryManager.BATTERY_STATUS_FULL;
                batTemp = b.getIntExtra("temperature", -1);
            }
        } catch (Throwable ignored) { }
        try {
            android.net.ConnectivityManager cm = (android.net.ConnectivityManager) c.getSystemService(Context.CONNECTIVITY_SERVICE);
            android.net.NetworkCapabilities nc = cm.getNetworkCapabilities(cm.getActiveNetwork());
            wifi = nc != null && nc.hasTransport(android.net.NetworkCapabilities.TRANSPORT_WIFI);
            vpn = nc != null && nc.hasTransport(android.net.NetworkCapabilities.TRANSPORT_VPN);
            if (vpn && !wifi) for (android.net.Network n : cm.getAllNetworks()) {   // through a VPN: what carries it
                android.net.NetworkCapabilities u = cm.getNetworkCapabilities(n);
                if (u != null && !u.hasTransport(android.net.NetworkCapabilities.TRANSPORT_VPN) && u.hasTransport(android.net.NetworkCapabilities.TRANSPORT_WIFI)) { wifi = true; break; }
            }
            net = wifi ? "WIFI" : nc == null ? "OFFLINE" : netName((android.telephony.TelephonyManager) c.getSystemService(Context.TELEPHONY_SERVICE));
            android.telephony.TelephonyManager tm = (android.telephony.TelephonyManager) c.getSystemService(Context.TELEPHONY_SERVICE);
            call = tm.getCallState() != android.telephony.TelephonyManager.CALL_STATE_IDLE;
            roam = !wifi && nc != null && tm.isNetworkRoaming();          // abroad on mobile data
            metered = wifi && cm.isActiveNetworkMetered();                 // a hotspot or a Wi-Fi marked metered
            saver = cm.getRestrictBackgroundStatus() == android.net.ConnectivityManager.RESTRICT_BACKGROUND_STATUS_ENABLED;   // Android's data saver
        } catch (Throwable ignored) { }
        try { ringer = ((android.media.AudioManager) c.getSystemService(Context.AUDIO_SERVICE)).getRingerMode(); } catch (Throwable ignored) { }
        try { dnd = ((android.app.NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE)).getCurrentInterruptionFilter() > android.app.NotificationManager.INTERRUPTION_FILTER_ALL; }
        catch (Throwable ignored) { }
        long nowMs = System.currentTimeMillis();
        if (nowMs - apAt > 15000L) {
            apAt = nowMs;
            int[] ap = readHotspot();
            apOn = ap[0] > 0; apClients = ap[1];
        }
        invalidate();
    }

    /** detects active tethering interface and ARP client count (non-blocking) */
    static int[] readHotspot() {
        boolean on = false;
        int n = 0;
        try {
            java.util.Enumeration<java.net.NetworkInterface> ifs = java.net.NetworkInterface.getNetworkInterfaces();
            while (ifs != null && ifs.hasMoreElements()) {
                java.net.NetworkInterface ni = ifs.nextElement();
                String nm = ni.getName();
                if (nm != null && ni.isUp() && (nm.startsWith("ap") || nm.startsWith("swlan") || nm.startsWith("softap") || "wlan2".equals(nm))) {
                    on = true; break;
                }
            }
            if (on) {
                java.io.BufferedReader r = new java.io.BufferedReader(new java.io.FileReader("/proc/net/arp"));
                for (String l; (l = r.readLine()) != null; ) {
                    String[] f = l.trim().split("\\s+");
                    if (f.length >= 6 && !"0x0".equals(f[2]) && (f[5].startsWith("ap") || f[5].startsWith("swlan") || f[5].startsWith("softap") || "wlan2".equals(f[5]))) n++;
                }
                r.close();
            }
        } catch (Throwable ignored) { }
        return new int[]{on ? 1 : 0, n};
    }

    static String netName(android.telephony.TelephonyManager tm) {
        int t;
        try { t = tm.getDataNetworkType(); } catch (Throwable e) { return "CELL"; }   // needs READ_PHONE_STATE
        switch (t) {
            case 20: return "5G";                                  // NETWORK_TYPE_NR
            case android.telephony.TelephonyManager.NETWORK_TYPE_LTE: return "LTE";
            case android.telephony.TelephonyManager.NETWORK_TYPE_HSPAP: case android.telephony.TelephonyManager.NETWORK_TYPE_HSPA:
            case android.telephony.TelephonyManager.NETWORK_TYPE_UMTS: return "3G";
            case android.telephony.TelephonyManager.NETWORK_TYPE_EDGE: case android.telephony.TelephonyManager.NETWORK_TYPE_GPRS: return "2G";
            default: return "CELL";
        }
    }

    float text(Canvas c, String s, float x, float y, float sp, android.graphics.Typeface tf, int col, boolean right) {
        p.setStyle(Paint.Style.FILL); p.setTypeface(tf); p.setTextSize(sp * sd); p.setColor(col);
        float w = p.measureText(s);
        c.drawText(s, right ? x - w : x, y, p);
        return w;
    }


    /** notifications you can clear, and the most urgent one's importance (Link 8+; 3 when unknown) */
    int[] notes() {
        int n = 0, top = 0;
        for (int i = 0; i < Link.nKey.length; i++) {
            if (i < Link.nClear.length && !Link.nClear[i]) continue;      // ongoing (music, VPN, downloads) doesn't count
            n++;
            top = Math.max(top, i < Link.nImp.length ? Link.nImp[i] : 3);
        }
        return new int[]{n, top};
    }

    @Override protected void onDraw(Canvas c) {
        float W = getWidth(), H = getHeight(), base = H / 2 + 5 * sd, pad = 18 * dp;
        float[] orb = LockHome.orbitPx(System.currentTimeMillis(), dp);
        c.save(); c.translate(orb[0], orb[1]);
        android.graphics.Typeface mono = MetroShade.mono(getContext());
        // left: a slim severity tick (red: something urgent, amber: normal, dim: quiet only), the same tick the settings
        // cards carry, then the count
        int[] nt = notes();
        int sev = nt[0] == 0 ? Metro.LINE : nt[1] >= 4 ? Metro.RED : nt[1] == 3 ? Metro.ORANGE : Metro.DIM;
        float bw = 3 * dp, bh = 12 * dp, by = H / 2 - bh / 2;
        p.setStyle(Paint.Style.FILL); p.setColor(sev);
        c.drawRoundRect(pad, by, pad + bw, by + bh, 1.5f * dp, 1.5f * dp, p);
        float cntW = text(c, nt[0] == 0 ? "0" : String.valueOf(nt[0]), pad + bw + 6 * dp, base + 1 * sd, 15, MetroShade.semi, nt[0] == 0 ? Metro.DIM : Metro.TEXT, false);
        // 3 dp camera/mic privacy dot beside notification count when sensing is active (soft breathing pulse)
        boolean camOn = Cyber.Netwatch.camActive, micOn = Cyber.Netwatch.micActive;
        if (camOn || micOn) {
            p.setStyle(Paint.Style.FILL);
            int baseCol = camOn ? Metro.RED : Metro.GREEN;
            int alpha = Motion.on(getContext()) ? Math.round(255 * Motion.breath(1600L)) : 255;
            p.setColor((baseCol & 0x00FFFFFF) | (alpha << 24));
            c.drawCircle(pad + bw + 6 * dp + cntW + 6 * dp, H / 2f, 2.5f * dp, p);
            if (Motion.on(getContext())) postInvalidateDelayed(80L);
        }
        // right, from the edge inwards: 4-segment battery micro-gauge + %, 5-tick signal gauge + network, flags
        float r = W - pad;
        int bc = charging ? Metro.ACCENT : battery >= 0 && battery <= 15 ? Metro.RED
                : Layers.on(getContext()) && HudBus.data != null && Layers.shortOfBed(getContext(), HudBus.data) ? 0xFFE0AF68 : Metro.BRIGHT;
        // 4-segment battery cell bar
        float segW = 2.5f * dp, segGap = 1.5f * dp, cellH = 8 * dp, cellY = H / 2f - cellH / 2f;
        int filled = battery < 0 ? 0 : Math.min(4, (battery + 15) / 25);
        r -= 4 * segW + 3 * segGap;
        for (int s = 0; s < 4; s++) {
            p.setStyle(Paint.Style.FILL);
            p.setColor(s < filled ? bc : 0xFF242B42);
            c.drawRect(r + s * (segW + segGap), cellY, r + s * (segW + segGap) + segW, cellY + cellH, p);
        }
        r -= 5 * dp;
        String bt = android.os.SystemClock.uptimeMillis() < timeUntil ? batteryTime() : null;
        if (bt != null) r -= text(c, bt, r, base, 10, mono, bc, true) + 10 * dp;
        else r -= text(c, (battery < 0 ? "--" : String.valueOf(battery)) + "%" + (charging ? "+" : ""), r, base + 1 * sd, 14.5f, MetroShade.semi, bc, true) + 10 * dp;
        // 5-tick micro signal bars beside network label
        float barW = 1.8f * dp, barGap = 1.4f * dp, barMaxH = 9 * dp, barBot = H / 2f + 4.5f * dp;
        int sigLvl = wifi ? 5 : ("5G".equals(net) || "LTE".equals(net) ? 4 : "CELL".equals(net) ? 2 : 3);
        r -= 5 * barW + 4 * barGap;
        for (int s = 0; s < 5; s++) {
            float bh0 = barMaxH * (0.28f + 0.18f * s);
            p.setStyle(Paint.Style.FILL);
            p.setColor(s < sigLvl ? (wifi ? HomeData.CYAN : Metro.SUB) : 0xFF1C2233);
            c.drawRect(r + s * (barW + barGap), barBot - bh0, r + s * (barW + barGap) + barW, barBot, p);
        }
        r -= 4 * dp;
        r -= text(c, net, r, base, 10, mono, wifi ? Metro.ACCENT : Metro.SUB, true) + 9 * dp;
        String apTag = apOn ? (apClients > 0 ? "AP\u00b7" + apClients : "AP") : null;
        String[] flags = {roam ? "ROAM" : null, apTag, saver ? "SAVER" : metered ? "METERED" : null, vpn ? "VPN" : null, dnd ? "DND" : null, ringer == 0 ? "MUTE" : ringer == 1 ? "VIB" : null, call ? "CALL" : null};
        int[] fc = {Metro.RED, HomeData.ORANGE, 0xFFE0AF68, Metro.PURPLE, Metro.ORANGE, Metro.DIM, Metro.GREEN};
        for (int i = 0; i < flags.length; i++) {
            if (flags[i] == null || r < W / 2 + 26 * dp) continue;
            r -= text(c, flags[i], r, base, 10, mono, fc[i], true) + 7 * dp;
        }
        // middle: what the moment is about, in one short line (a timer, the next turn, the next bus, the walk, the next
        // event, the headphones' battery), between the count and the flags
        String now = live();
        if (!now.isEmpty()) {
            p.setTypeface(MetroShade.semi); p.setTextSize(15 * sd);
            float l0 = pad + bw + 7 * dp + p.measureText(nt[0] == 0 ? "0" : String.valueOf(nt[0])) + 14 * dp, room = r - 10 * dp - l0;
            if (room > 40 * dp) {
                p.setTypeface(mono); p.setTextSize(10 * sd);
                while (now.length() > 4 && p.measureText(now) > room) now = now.substring(0, now.length() - 2) + "\u2026";
                text(c, now, l0, base, 10, mono, HudFrame.viewCol(HomeViews.of(getContext())), false);
            }
        }
        c.restore();
    }

    /** the status bar's live slot */
    String live() {
        Context c = getContext();
        long now = System.currentTimeMillis();
        android.content.SharedPreferences sp = Prefs.of(c);
        if (!sp.getBoolean("sbLive", true)) return "";
        if (FocusTimer.running(c)) { long m = Math.max(1, (FocusTimer.until(c) - now + 30000) / 60000); return "F " + m + "M"; }
        if (FocusTimer.inBreak(c)) { long m = Math.max(1, (FocusTimer.until(c) - now + 30000) / 60000); return "BRK " + m + "M"; }
        try {
            for (String[] f : Kitchen.timers(c)) {
                long s0 = (Long.parseLong(f[1]) - now + 999) / 1000;
                if (s0 > 0) return String.format(java.util.Locale.US, "K %02d:%02d", s0 / 60, s0 % 60);
            }
        } catch (Throwable ignored) { }
        long end = Situ.timerEnd();
        if (end > now) { long s0 = (end - now + 999) / 1000; return String.format(java.util.Locale.US, "TIMER %02d:%02d", s0 / 60, s0 % 60); }
        int ni = Situ.nav();
        if (ni >= 0) {
            String all = Link.nTitle[ni] + " " + (ni < Link.nText.length ? Link.nText[ni] : ""), d0 = Situ.distance(all);
            int t = Situ.turn(all);
            String ar = t == Situ.T_LEFT || t == Situ.T_SHARP_L || t == Situ.T_SLIGHT_L ? "\u2190" : t == Situ.T_RIGHT || t == Situ.T_SHARP_R || t == Situ.T_SLIGHT_R ? "\u2192" : t == Situ.T_UTURN ? "\u21B6" : t == Situ.T_ARRIVE ? "\u25C9" : "\u2191";
            return ar + " " + (d0.isEmpty() ? Link.nTitle[ni] : d0).toUpperCase(java.util.Locale.ROOT);
        }
        java.util.ArrayList<Transit.Dep> dp0 = Transit.deps;
        if (Transit.stop != null && Transit.stopM <= 120 && !dp0.isEmpty() && now - Transit.fetchedAt < 5 * 60000L) return dp0.get(0).line + " \u00b7 " + Transit.until(dp0.get(0).at, true).toUpperCase(java.util.Locale.ROOT);
        if (Situ.moving()) { int st0 = (int) Math.max(0, Situ.lastCount - Situ.moveSteps0); return (Situ.cadence() >= 140 ? "RUN " : "WALK ") + st0 + " STEPS"; }
        HudRenderer.Data d = HudBus.data;
        if (d != null) for (int i = 0; i < Math.min(2, d.calN); i++) {
            if (d.calAll[i] || d.calB[i] <= now) continue;
            long m = (d.calB[i] - now) / 60000;
            if (m <= 15) return (d.calT[i] == null ? "EVENT" : d.calT[i].toUpperCase(java.util.Locale.getDefault())) + " IN " + m + " MIN";
            break;
        }
        for (Devices.D dv : Devices.connected()) if (Devices.ears(dv) && dv.battery >= 0) return Devices.shortName(dv.name).toUpperCase(java.util.Locale.getDefault()) + " " + dv.battery + "%";
        return "";
    }
}
