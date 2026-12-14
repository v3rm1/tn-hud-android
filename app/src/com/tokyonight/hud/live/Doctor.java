package com.tokyonight.hud.live;

import android.app.NotificationManager;
import android.content.Context;
import android.provider.Settings;

import java.util.Locale;

/**
 * TN-HUD "doctor" self-diagnostic: checks every core bridge and permission in one pass
 * (Shizuku, TN-HUD Link, Termux + Obsidian Vault, Usage Access, DND, Calendar, Contacts, Overlay)
 * and outputs a crisp [OK] / [!!] mono checklist.
 */
final class Doctor {
    private Doctor() { }

    static String row(String name, boolean ok, String detail) {
        return String.format(Locale.US, "[%s] %-14s %s", ok ? "OK" : "!!", name, detail);
    }

    static String report(Context c) {
        boolean shiz = Priv.ready();
        boolean link = Link.installed(c) && (System.currentTimeMillis() - Link.at < 15 * 60000L);
        boolean vault = Vault.on(c);
        boolean dnd = false;
        try {
            NotificationManager nm = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
            dnd = nm != null && nm.isNotificationPolicyAccessGranted();
        } catch (Throwable ignored) { }
        boolean cal = c.checkSelfPermission("android.permission.READ_CALENDAR") == 0;
        boolean con = c.checkSelfPermission("android.permission.READ_CONTACTS") == 0;
        boolean ovl = Settings.canDrawOverlays(c);
        boolean acc = ShadeService.instance != null;

        StringBuilder b = new StringBuilder("TN-HUD DOCTOR\n");
        b.append(row("SHIZUKU", shiz, shiz ? "connected" : "open Shizuku app")).append('\n');
        b.append(row("TN-HUD LINK", link, link ? "live (" + Link.nKey.length + " notifs)" : (Link.installed(c) ? "stale — tap refresh" : "not installed"))).append('\n');
        b.append(row("SHADE SERVICE", acc, acc ? "bound" : "enable Accessibility")).append('\n');
        b.append(row("OBSIDIAN VAULT", vault, vault ? (Vault.status == null ? "Termux ready" : Vault.status) : "Termux / vtOn off")).append('\n');
        b.append(row("DND ACCESS", dnd, dnd ? "granted" : "needed for Focus/Quiet")).append('\n');
        b.append(row("CALENDAR", cal, cal ? "granted" : "grant READ_CALENDAR")).append('\n');
        b.append(row("CONTACTS", con, con ? "granted" : "grant READ_CONTACTS")).append('\n');
        b.append(row("OVERLAY", ovl, ovl ? "granted" : "allow draw over apps"));
        return b.toString();
    }
}
