package com.tokyonight.hud.live;

import android.content.Context;
import android.content.Intent;
import android.net.wifi.WifiInfo;
import android.net.wifi.WifiManager;
import android.os.Build;
import android.provider.Settings;

import java.util.ArrayList;
import java.util.Locale;

/**
 * Wi-Fi Quick Sheet (hold WIFI tile in MetroShade): displays live SSID, frequency band (2.4/5/6 GHz),
 * link speed, signal strength, local IPv4, quick reconnect via Shizuku, and a shortcut to Android's Wi-Fi QR share.
 */
final class WifiSheet {
    private WifiSheet() { }

    static String bandOf(int freqMhz) {
        if (freqMhz >= 5925) return "6 GHz";
        if (freqMhz >= 4900) return "5 GHz";
        if (freqMhz >= 2400) return "2.4 GHz";
        return "";
    }

    static String ipOf(int ip) {
        if (ip == 0) return "";
        return String.format(Locale.US, "%d.%d.%d.%d", ip & 0xff, (ip >> 8) & 0xff, (ip >> 16) & 0xff, (ip >> 24) & 0xff);
    }

    static void show(final Context c) {
        String ssid = "Wi-Fi";
        String meta = "NOT CONNECTED";
        String ip = "";
        try {
            WifiManager wm = (WifiManager) c.getApplicationContext().getSystemService(Context.WIFI_SERVICE);
            if (wm != null && wm.isWifiEnabled()) {
                WifiInfo wi = wm.getConnectionInfo();
                if (wi != null && wi.getNetworkId() != -1) {
                    String s = wi.getSSID();
                    if (s != null && s.startsWith("\"") && s.endsWith("\"") && s.length() > 2) s = s.substring(1, s.length() - 1);
                    if (s != null && !s.isEmpty() && !"<unknown ssid>".equals(s)) ssid = s;
                    String band = Build.VERSION.SDK_INT >= 21 ? bandOf(wi.getFrequency()) : "";
                    meta = (band.isEmpty() ? "" : band + " · ") + wi.getLinkSpeed() + " Mbps · " + wi.getRssi() + " dBm";
                    ip = ipOf(wi.getIpAddress());
                }
            } else {
                meta = "WI-FI OFF";
            }
        } catch (Throwable ignored) { }

        final ArrayList<String> labels = new ArrayList<String>();
        final ArrayList<Runnable> acts = new ArrayList<Runnable>();
        if (!ip.isEmpty()) {
            final String fip = ip;
            labels.add("IP: " + ip + "  (tap to copy)");
            acts.add(new Runnable() { public void run() {
                try {
                    android.content.ClipboardManager cm = (android.content.ClipboardManager) c.getSystemService(Context.CLIPBOARD_SERVICE);
                    if (cm != null) cm.setPrimaryClip(android.content.ClipData.newPlainText("ip", fip));
                    Metro.toast(c, "Copied " + fip);
                } catch (Throwable ignored) { }
            } });
        }
        final String net = !"Wi-Fi".equals(ssid) ? ssid : ip.isEmpty() ? null : Devices.wifiNow;
        if (net != null && !Trust.wifi(c, net)) { labels.add("Trust this Wi-Fi"); acts.add(new Runnable() { public void run() { Trust.add(c, Trust.ONLY, net, Double.NaN, Double.NaN); Metro.toast(c, net + " is trusted"); } }); }
        labels.add("Reconnect Wi-Fi (Shizuku)");
        acts.add(new Runnable() { public void run() {
            if (!Priv.ready()) { Metro.toast(c, "Needs Shizuku"); return; }
            Bg.thread(new Runnable() { public void run() {
                Priv.run("svc wifi disable && sleep 1 && svc wifi enable");
            } }).start();
            Metro.toast(c, "Reconnecting Wi-Fi…");
        } });
        labels.add("Private DNS (Off / AdGuard / Quad9 / Cloudflare)\u2026");
        acts.add(new Runnable() { public void run() { DnsSwitch.showSheet(c); } });
        labels.add("Share Wi-Fi QR / Network settings");
        acts.add(new Runnable() { public void run() {
            if (ShadeService.instance != null) try { ShadeService.instance.close(); } catch (Throwable ignored) { }
            try { c.startActivity(new Intent(Settings.ACTION_WIFI_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); }
            catch (Throwable ignored) { }
        } });
        labels.add("Internet panel");
        acts.add(new Runnable() { public void run() {
            if (ShadeService.instance != null) try { ShadeService.instance.close(); } catch (Throwable ignored) { }
            try { c.startActivity(new Intent(Settings.Panel.ACTION_INTERNET_CONNECTIVITY).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); }
            catch (Throwable t) {
                try { c.startActivity(new Intent(Settings.ACTION_WIFI_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); } catch (Throwable ignored) { }
            }
        } });

        try {
            new Glass(c, true, null).list(ssid, meta, labels.toArray(new String[0]), -1, new Glass.Pick() { public void on(int w) {
                if (w >= 0 && w < acts.size()) acts.get(w).run();
            } }).show();
        } catch (Throwable t) {
            if (ShadeService.instance != null) try { ShadeService.instance.close(); } catch (Throwable ignored) { }
            try { c.startActivity(new Intent(Settings.ACTION_WIFI_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); } catch (Throwable ignored) { }
        }
    }
}
