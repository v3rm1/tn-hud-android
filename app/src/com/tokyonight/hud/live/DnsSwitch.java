package com.tokyonight.hud.live;

import android.content.Context;

import java.util.Locale;

/**
 * Shizuku Private-DNS Switcher: one-tap toggle between OFF (for train/hotel captive portals),
 * Auto (opportunistic), AdGuard, Quad9, and Cloudflare via "settings put global private_dns_mode".
 */
final class DnsSwitch {
    private DnsSwitch() { }

    static final String[] LABELS = {
        "Off (captive portals / trains)",
        "Auto (opportunistic)",
        "AdGuard DNS (ad-blocking)",
        "Quad9 (security)",
        "Cloudflare (1.1.1.1)"
    };
    static final String[] KEYS = {"off", "auto", "adguard", "quad9", "cloudflare"};

    /** returns the shell command to apply a Private-DNS preset (pure Java, testable) */
    static String commandFor(String preset) {
        if (preset == null) return null;
        String p = preset.trim().toLowerCase(Locale.ROOT);
        if ("off".equals(p)) return "settings put global private_dns_mode off";
        if ("auto".equals(p) || "opportunistic".equals(p)) return "settings put global private_dns_mode opportunistic";
        if ("adguard".equals(p)) return "settings put global private_dns_specifier dns.adguard-dns.com && settings put global private_dns_mode hostname";
        if ("quad9".equals(p)) return "settings put global private_dns_specifier dns.quad9.net && settings put global private_dns_mode hostname";
        if ("cloudflare".equals(p) || "cf".equals(p) || "1.1.1.1".equals(p)) return "settings put global private_dns_specifier one.one.one.one && settings put global private_dns_mode hostname";
        return null;
    }

    static String apply(Context c, String preset) {
        String cmd = commandFor(preset);
        if (cmd == null) return "Usage: dns off | auto | adguard | quad9 | cloudflare";
        if (!Priv.ready()) return "Needs Shizuku to change Private DNS.";
        Priv.runAsync(cmd, null);
        return "Private DNS -> " + preset.toUpperCase(Locale.ROOT);
    }

    static void showSheet(final Context c) {
        new Glass(c, true, null).list("Private DNS", "SHIZUKU", LABELS, -1, new Glass.Pick() {
            public void on(int w) {
                if (w < 0 || w >= KEYS.length) return;
                Metro.toast(c, apply(c, KEYS[w]));
            }
        }).show();
    }

    static String dock(Context c, String arg) {
        if (arg == null || arg.trim().isEmpty()) {
            showSheet(c);
            return "Private DNS picker open.";
        }
        return apply(c, arg);
    }
}
