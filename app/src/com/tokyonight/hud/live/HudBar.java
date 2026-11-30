package com.tokyonight.hud.live;

import android.content.Context;
import android.content.Intent;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.View;

import java.util.Locale;

/**
 * HUD status bar (pref sbOn): a black bar drawn over One UI's status bar by the TN-HUD pull-down service, in the
 * launcher's look: on the left a severity block and the number of notifications (TN-HUD Link), on the right the call,
 * Do Not Disturb, ringer and VPN flags, the network, the live data rate and the battery percentage.
 * It takes no touches (they reach the system and the pull-down strip below it) and steps aside while an app is
 * fullscreen. The camera hole sits in the gap in the middle.
 */
final class HudBar extends View {
    final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    final float dp, sd;
    int battery = -1; boolean charging; String net = ""; boolean wifi, vpn, call, dnd; int ringer = 2;

    HudBar(Context c) {
        super(c);
        dp = c.getResources().getDisplayMetrics().density; sd = c.getResources().getDisplayMetrics().scaledDensity;
        MetroShade.fonts(c);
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
        } catch (Throwable ignored) { }
        try { ringer = ((android.media.AudioManager) c.getSystemService(Context.AUDIO_SERVICE)).getRingerMode(); } catch (Throwable ignored) { }
        rate();
        try { dnd = ((android.app.NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE)).getCurrentInterruptionFilter() > android.app.NotificationManager.INTERRUPTION_FILTER_ALL; }
        catch (Throwable ignored) { }
        invalidate();
    }

    static String netName(android.telephony.TelephonyManager tm) {
        int t;
        try { t = (Integer) tm.getClass().getMethod("getDataNetworkType").invoke(tm); } catch (Throwable e) { return "CELL"; }   // API 24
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

    // data rate since the last refresh (TrafficStats, all interfaces)
    long rx0 = -1, tx0, at0; float rxBps, txBps;

    void rate() {
        long rx = android.net.TrafficStats.getTotalRxBytes(), tx = android.net.TrafficStats.getTotalTxBytes(), now = android.os.SystemClock.elapsedRealtime();
        if (rx0 >= 0 && now > at0) { rxBps = (rx - rx0) * 1000f / (now - at0); txBps = (tx - tx0) * 1000f / (now - at0); }
        rx0 = rx; tx0 = tx; at0 = now;
    }

    static String bytes(float b) {
        if (b < 1024) return Math.round(b) + "B";
        if (b < 1024 * 1024) return Math.round(b / 1024) + "K";
        return String.format(Locale.US, b < 10 * 1024 * 1024 ? "%.1fM" : "%.0fM", b / 1048576f);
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
        android.graphics.Typeface mono = MetroShade.mono(getContext());
        // left: a severity block (red: something urgent, amber: normal, dim: quiet only) and the count
        int[] nt = notes();
        int sev = nt[0] == 0 ? Metro.LINE : nt[1] >= 4 ? Metro.RED : nt[1] == 3 ? Metro.ORANGE : Metro.DIM;
        float bw = 16 * dp, bh = 10 * dp, cut = 4 * dp, by = H / 2 - bh / 2;
        android.graphics.Path pth = new android.graphics.Path();
        pth.moveTo(pad, by); pth.lineTo(pad + bw - cut, by); pth.lineTo(pad + bw, by + cut); pth.lineTo(pad + bw, by + bh); pth.lineTo(pad, by + bh); pth.close();
        p.setStyle(Paint.Style.FILL); p.setColor(sev);
        if (nt[0] > 0 && nt[1] >= 4) p.setShadowLayer(6 * dp, 0, 0, (0xAA << 24) | (sev & 0xFFFFFF));
        c.drawPath(pth, p); p.clearShadowLayer();
        text(c, nt[0] == 0 ? "0" : String.valueOf(nt[0]), pad + bw + 7 * dp, base + 1 * sd, 15, MetroShade.semi, nt[0] == 0 ? Metro.DIM : Metro.TEXT, false);
        // right, from the edge inwards: battery %, network type and data rate, flags
        float r = W - pad;
        int bc = charging ? Metro.ACCENT : battery >= 0 && battery <= 15 ? Metro.RED : Metro.TEXT;
        r -= text(c, (battery < 0 ? "--" : String.valueOf(battery)) + "%" + (charging ? "+" : ""), r, base + 1 * sd, 15, MetroShade.semi, bc, true) + 12 * dp;
        String rate = "\u2193" + bytes(rxBps) + " \u2191" + bytes(txBps);
        r -= text(c, rate, r, base, 10, mono, rxBps + txBps > 512 * 1024 ? Metro.ACCENT : Metro.SUB, true) + 7 * dp;
        r -= text(c, net, r, base, 10, mono, wifi ? Metro.ACCENT : Metro.SUB, true) + 9 * dp;
        String[] flags = {vpn ? "VPN" : null, dnd ? "DND" : null, ringer == 0 ? "MUTE" : ringer == 1 ? "VIB" : null, call ? "CALL" : null};
        int[] fc = {Metro.PURPLE, Metro.ORANGE, Metro.DIM, Metro.GREEN};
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
                text(c, now, l0, base, 10, mono, Metro.ACCENT, false);
            }
        }
    }

    /** the status bar's live slot */
    String live() {
        Context c = getContext();
        long now = System.currentTimeMillis();
        android.content.SharedPreferences sp = c.getSharedPreferences("hud", Context.MODE_PRIVATE);
        if (!sp.getBoolean("sbLive", true)) return "";
        long end = Situ.timerEnd(sp);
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
            if (m <= 30) return (d.calT[i] == null ? "EVENT" : d.calT[i].toUpperCase(java.util.Locale.getDefault())) + " IN " + m + " MIN";
            break;
        }
        for (Devices.D dv : Devices.connected()) if (dv.kind == Devices.K_EARBUDS && dv.battery >= 0) return Devices.shortName(dv.name).toUpperCase(java.util.Locale.getDefault()) + " " + dv.battery + "%";
        return "";
    }
}
