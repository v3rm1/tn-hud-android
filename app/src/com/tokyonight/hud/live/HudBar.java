package com.tokyonight.hud.live;

import android.content.Context;
import android.content.Intent;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.View;

import java.util.Locale;

/**
 * HUD status bar (pref sbOn): a black bar drawn over One UI's status bar by the TN-HUD pull-down service, in the
 * launcher's look: the clock on the left, then one coloured square per app with notifications (TN-HUD Link), and on
 * the right the call, Do Not Disturb, ringer and VPN flags, the network and its bars, and the battery as cells.
 * It takes no touches (they reach the system and the pull-down strip below it) and steps aside while an app is
 * fullscreen. The camera hole sits in the gap in the middle.
 */
final class HudBar extends View {
    final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    final float dp, sd;
    int battery = -1; boolean charging; String net = ""; int bars = -1; boolean wifi, vpn, call, dnd; int ringer = 2;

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
            if (wifi) {
                android.net.wifi.WifiManager wm = (android.net.wifi.WifiManager) c.getApplicationContext().getSystemService(Context.WIFI_SERVICE);
                bars = android.net.wifi.WifiManager.calculateSignalLevel(wm.getConnectionInfo().getRssi(), 5);
                net = "WIFI";
            } else {
                android.telephony.TelephonyManager tc = (android.telephony.TelephonyManager) c.getSystemService(Context.TELEPHONY_SERVICE);
                net = nc == null ? "NO NET" : netName(tc);
                try { Object ss = tc.getClass().getMethod("getSignalStrength").invoke(tc); bars = ss == null ? -1 : (Integer) ss.getClass().getMethod("getLevel").invoke(ss); }
                catch (Throwable t) { bars = -1; }
            }
            android.telephony.TelephonyManager tm = (android.telephony.TelephonyManager) c.getSystemService(Context.TELEPHONY_SERVICE);
            call = tm.getCallState() != android.telephony.TelephonyManager.CALL_STATE_IDLE;
        } catch (Throwable ignored) { }
        try { ringer = ((android.media.AudioManager) c.getSystemService(Context.AUDIO_SERVICE)).getRingerMode(); } catch (Throwable ignored) { }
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

    @Override protected void onDraw(Canvas c) {
        float W = getWidth(), H = getHeight(), base = H / 2 + 5 * sd, pad = 18 * dp;
        android.graphics.Typeface mono = MetroShade.mono(getContext());
        boolean h24 = android.text.format.DateFormat.is24HourFormat(getContext());
        String time = new java.text.SimpleDateFormat(h24 ? "HH:mm" : "h:mm", Locale.getDefault()).format(new java.util.Date());
        float x = pad + text(c, time, pad, base + 1 * sd, 16, MetroShade.semi, Metro.TEXT, false) + 10 * dp;
        // notification squares, one per app, newest first (at most 5, then +n), up to the camera gap
        java.util.LinkedHashMap<String, Integer> apps = new java.util.LinkedHashMap<String, Integer>();
        for (int i = 0; i < Link.nPkg.length; i++) { Integer n = apps.get(Link.nPkg[i]); apps.put(Link.nPkg[i], n == null ? 1 : n + 1); }
        float sq = 12 * dp, gap = 4 * dp, maxX = W / 2 - 26 * dp;
        int shown = 0;
        for (String pk : apps.keySet()) {
            if (shown >= 5 || x + sq > maxX) { text(c, "+" + (apps.size() - shown), x, base, 10, mono, Metro.DIM, false); break; }
            p.setColor(ShardView.appColour(getContext(), pk));
            c.drawRect(x, H / 2 - sq / 2, x + sq, H / 2 + sq / 2, p);
            x += sq + gap; shown++;
        }
        // right side, from the edge inwards: battery cells, network, flags
        float r = W - pad;
        int cells = 5, lit = battery < 0 ? 0 : Math.max(1, Math.round(battery / 100f * cells));
        int bc = charging ? Metro.ACCENT : battery >= 0 && battery <= 15 ? Metro.RED : Metro.TEXT;
        r -= text(c, battery < 0 ? "--" : battery + "", r, base, 12, MetroShade.semi, bc, true) + 5 * dp;
        float cw = 3.2f * dp, cg = 1.6f * dp, ch = 9 * dp;
        for (int i = cells - 1; i >= 0; i--) {
            p.setColor(i < lit ? bc : Metro.LINE);
            c.drawRect(r - cw, H / 2 - ch / 2, r, H / 2 + ch / 2, p);
            r -= cw + cg;
        }
        if (charging) { r -= text(c, "⚡", r, base, 10, mono, Metro.ACCENT, true); }
        r -= 9 * dp;
        for (int i = 3; i >= 0; i--) {                             // four signal bars
            float bh = (3 + i * 2.2f) * dp;
            p.setColor(bars >= 0 && i < bars ? Metro.TEXT : Metro.LINE);
            c.drawRect(r - 2.6f * dp, H / 2 + 5 * dp - bh, r, H / 2 + 5 * dp, p);
            r -= 4.2f * dp;
        }
        r -= 3 * dp;
        r -= text(c, net, r, base, 10, mono, wifi ? Metro.ACCENT : Metro.SUB, true) + 8 * dp;
        String[] flags = {vpn ? "VPN" : null, dnd ? "DND" : null, ringer == 0 ? "MUTE" : ringer == 1 ? "VIB" : null, call ? "CALL" : null};
        int[] fc = {Metro.PURPLE, Metro.ORANGE, Metro.DIM, Metro.GREEN};
        for (int i = 0; i < flags.length; i++) {
            if (flags[i] == null || r < W / 2 + 26 * dp) continue;
            r -= text(c, flags[i], r, base, 10, mono, fc[i], true) + 7 * dp;
        }
    }
}
