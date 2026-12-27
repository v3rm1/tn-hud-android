package com.tokyonight.hud.live;

import android.content.Context;
import android.content.Intent;

import java.util.ArrayList;
import java.util.Locale;

/**
 * One app's network cut off and back on, through the shell Shizuku gives (`cmd connectivity set-package-networking-enabled`, Android 14 and later).
 * "block Spotify's network", "unblock Spotify", "blocked apps"; as a trigger's action ("when I arrive at work, block Instagram" and "when I leave work,
 * unblock Instagram": the rule's action is "net-off:<package>" or "net-on:<package>"). What is blocked is kept in pref ncOff so it can be listed and
 * lifted all at once ("unblock all"). TN-HUD, Shizuku and the phone's own packages are never blocked. The answer of the command is read: anything
 * that isn't a plain success is reported as it came, and the app is not recorded as blocked.
 */
final class NetCut {
    private NetCut() { }

    static boolean safe(String pkg) {
        return pkg != null && pkg.matches("[A-Za-z0-9._]+") && !pkg.startsWith("com.tokyonight.hud") && !pkg.startsWith("moe.shizuku") && !pkg.equals("android")
                && !pkg.startsWith("com.android.systemui") && !pkg.startsWith("com.android.phone") && !pkg.startsWith("com.google.android.gms") && !pkg.startsWith("com.samsung.android.app.watchmanager");
    }

    /** the package and label for what was said ("spotify"), or null */
    static String[] app(Context c, String said) {
        Object[] a = Assist.app(c, said);
        if (a == null || !(a[1] instanceof Intent)) return null;
        Intent i = (Intent) a[1];
        String pkg = i.getComponent() != null ? i.getComponent().getPackageName() : i.getPackage();
        return pkg == null ? null : new String[]{pkg, String.valueOf(a[0])};
    }

    static ArrayList<String> off(Context c) {
        ArrayList<String> L = new ArrayList<String>();
        for (String x : Prefs.of(c).getString("ncOff", "").split("\n")) if (!x.isEmpty()) L.add(x);
        return L;
    }

    static void keep(Context c, String pkg, boolean blocked) {
        ArrayList<String> L = off(c);
        L.remove(pkg);
        if (blocked) L.add(pkg);
        Prefs.of(c).edit().putString("ncOff", android.text.TextUtils.join("\n", L)).apply();
    }

    /** blocks or unblocks an app's network; the answer in words (blocking: runs a shell command, off the main thread) */
    static String set(Context c, String pkg, String label, boolean blocked) {
        if (!Priv.ready()) return "Shizuku isn't running or allowed for TN-HUD.";
        if (!safe(pkg)) return "TN-HUD won't block " + label + ".";
        String out = Priv.run("cmd connectivity set-package-networking-enabled " + (blocked ? "false" : "true") + " " + pkg + " 2>&1");
        String o = out == null ? "" : out.trim();
        if (out == null) return "Shizuku gave no answer.";
        if (o.toLowerCase(Locale.ROOT).contains("unknown") || o.toLowerCase(Locale.ROOT).contains("exception") || o.toLowerCase(Locale.ROOT).contains("error"))
            return "This Android didn't take it: " + (o.length() > 100 ? o.substring(0, 100) : o);
        keep(c, pkg, blocked);
        return label + (blocked ? " has no network now." : " has its network back.");
    }

    static String list(Context c) {
        ArrayList<String> L = off(c);
        if (L.isEmpty()) return "No app is cut off.";
        StringBuilder b = new StringBuilder("Cut off:");
        android.content.pm.PackageManager pm = c.getPackageManager();
        for (String p : L) { String l = p; try { l = String.valueOf(pm.getApplicationLabel(pm.getApplicationInfo(p, 0))); } catch (Throwable ignored) { } b.append("\n").append(l); }
        return b.toString();
    }

    static String unblockAll(Context c) {
        ArrayList<String> L = off(c);
        if (L.isEmpty()) return "No app is cut off.";
        int n = 0;
        for (String p : L) if (Priv.ready()) { Priv.run("cmd connectivity set-package-networking-enabled true " + p + " 2>&1"); keep(c, p, false); n++; }
        return n == 0 ? "Shizuku isn't running or allowed for TN-HUD." : n + (n == 1 ? " app has" : " apps have") + " their network back.";
    }

    /** a trigger's action id ("net-off:com.x", "net-on:com.x"): run it; the words of what happened */
    static String run(Context c, String id) {
        boolean block = id.startsWith("net-off:");
        String pkg = id.substring(id.indexOf(':') + 1);
        return set(c, pkg, pkg, block);
    }

    /** Brain.quickParse: {"intent","netcut","how","block|unblock|list|all","app",name} or null */
    static Object[] parse(String l) {
        if (l.matches("^(?:blocked apps|cut off apps|which apps are (?:blocked|cut off)|network blocks)$")) return new Object[]{"intent", "netcut", "how", "list"};
        if (l.matches("^(?:unblock|restore) all(?: apps)?$|^(?:unblock|restore) (?:every|all) apps?'? (?:network|internet)$")) return new Object[]{"intent", "netcut", "how", "all"};
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("^(unblock|allow|restore) (?:the )?(?:network (?:for |of )?|internet (?:for |of )?)?(.{2,30}?)(?:'s)?(?: network| internet| data)?$").matcher(l);
        if (m.find() && !m.group(2).equals("all")) return new Object[]{"intent", "netcut", "how", "unblock", "app", m.group(2).replaceFirst("^(?:the )", "")};
        m = java.util.regex.Pattern.compile("^(?:block|cut off|cut) (?:the )?(?:network (?:for |of )|internet (?:for |of ))(.{2,30})$|^(?:block|cut off|cut) (?:the )?(.{2,30}?)(?:'s)? (?:network|internet|data)$|^cut off (?:the )?(.{2,30})$|^block (.{2,30}?) from the (?:network|internet)$").matcher(l);
        if (m.find()) {
            String a = m.group(1) != null ? m.group(1) : m.group(2) != null ? m.group(2) : m.group(3) != null ? m.group(3) : m.group(4);
            return new Object[]{"intent", "netcut", "how", "block", "app", a};
        }
        return null;
    }
}
