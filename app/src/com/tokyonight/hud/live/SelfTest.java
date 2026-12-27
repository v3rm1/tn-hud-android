package com.tokyonight.hud.live;

import android.content.Context;

import java.util.ArrayList;
import java.util.Locale;

/**
 * "self test": what works on this phone, one table. Each feature that depends on Shizuku, the phone's build or a permission is probed with a read-only
 * check (a help text, a setting read, a list), never a change: the shell's commands for the network cut, display modes, the notification access, the
 * crash log, the keyboard and its autofill strip, silent updates, and the audio effect for the headphone EQ (created and let go without being turned on),
 * and the permissions the rules, the digest and the notes need. A line is OK (works), NO (does not, with why) or -- (not set up, with what to do).
 * The probes take a few seconds; the answer is a few lines of text for Ask or the dock.
 */
final class SelfTest {
    private SelfTest() { }

    static String line(String st, String name, String detail) { return st + "  " + name + (detail.isEmpty() ? "" : ": " + detail); }

    static String has(String out, String word) { return out != null && out.contains(word) ? "OK" : "NO"; }

    /** blocking: shell commands */
    static String run(Context c) {
        ArrayList<String> L = new ArrayList<String>();
        try {
            android.content.pm.PackageInfo pi = c.getPackageManager().getPackageInfo(c.getPackageName(), 0);
            L.add("TN-HUD " + pi.versionName + " (" + pi.versionCode + "), Android " + android.os.Build.VERSION.RELEASE + " (API " + android.os.Build.VERSION.SDK_INT + ")");
        } catch (Throwable ignored) { }
        boolean sh = Priv.ready();
        L.add(line(sh ? "OK" : "--", "Shizuku", sh ? "running and allowed" : "not running or not allowed: the lines below that need it are skipped"));
        if (sh) {
            String o;
            o = Priv.run("settings get system font_scale 2>&1");
            L.add(line(o != null && !o.toLowerCase(Locale.ROOT).contains("exception") ? "OK" : "NO", "settings (text size, display modes)", o == null ? "no answer" : "font scale " + o.trim()));
            o = Priv.run("cmd uimode night 2>&1");
            L.add(line(o != null && !o.toLowerCase(Locale.ROOT).contains("exception") && !o.toLowerCase(Locale.ROOT).contains("unknown") ? "OK" : "NO", "dark and light mode", o == null ? "no answer" : o.trim().replace('\n', ' ')));
            o = Priv.run("cmd connectivity help 2>&1");
            L.add(line(has(o, "set-package-networking-enabled"), "network cut for one app", has(o, "set-package-networking-enabled").equals("OK") ? "the command exists" : "this Android has no such command"));
            o = Priv.run("cmd notification help 2>&1");
            L.add(line(has(o, "disallow_listener"), "notification access off (OPS repair)", has(o, "disallow_listener").equals("OK") ? "the command exists" : "not on this Android"));
            o = Priv.run("appops get " + c.getPackageName() + " 2>&1");
            L.add(line(o != null && !o.toLowerCase(Locale.ROOT).contains("unknown") && !o.toLowerCase(Locale.ROOT).contains("exception") ? "OK" : "NO", "app permissions (OPS repair, sensing)", o == null ? "no answer" : "readable"));
            o = Priv.run("logcat -b events -d -v epoch -s am_crash:I am_anr:I 2>&1");
            int n = Crashes.parse(o, System.currentTimeMillis(), null).size();
            L.add(line(o != null && !o.toLowerCase(Locale.ROOT).contains("permission") ? "OK" : "NO", "crash log", o == null ? "no answer" : n + (n == 1 ? " app" : " apps") + " with crashes in the last day"));
            o = Priv.run("pm path " + c.getPackageName() + " 2>&1");
            boolean ext = c.getExternalCacheDir() != null;
            L.add(line(o != null && o.contains("package:") && ext ? "OK" : "NO", "silent updates", (o != null && o.contains("package:") ? "pm answers" : "pm gave nothing") + (ext ? ", a shared cache for the file" : ", no shared cache folder")));
            o = Priv.run("ime list -s 2>&1");
            L.add(line(has(o, "com.tokyonight.hud.live/.TnKeyboard"), "keyboard installed", has(o, "TnKeyboard").equals("OK") ? "enabled" : "not enabled (Settings, Keyboard)"));
            o = Priv.run("dumpsys input_method 2>&1 | grep -F 'mId=com.tokyonight.hud.live/.TnKeyboard'");
            L.add(line(has(o, "mInlineSuggestionsEnabled=true"), "keyboard asks autofill for suggestions", has(o, "mInlineSuggestionsEnabled=true").equals("OK") ? "yes" : "the keyboard's config doesn't say so"));
            o = Priv.run("settings get secure autofill_service 2>&1");
            String af = o == null ? "" : o.trim();
            L.add(line(!af.isEmpty() && !af.equals("null") ? "OK" : "--", "autofill service", af.isEmpty() || af.equals("null") ? "none chosen: no logins in the strip" : af.replaceAll("/.*", "")));
        }
        L.add(line(TnKeyboard.mine(c) ? "OK" : "--", "keyboard in use", TnKeyboard.name(TnKeyboard.current(c))));
        android.app.AppOpsManager ao = (android.app.AppOpsManager) c.getSystemService(Context.APP_OPS_SERVICE);
        boolean usage = false;
        try { usage = ao.checkOpNoThrow("android:get_usage_stats", android.os.Process.myUid(), c.getPackageName()) == android.app.AppOpsManager.MODE_ALLOWED; } catch (Throwable ignored) { }
        L.add(line(usage ? "OK" : "--", "usage access", usage ? "rules on the app in front work" : "off: “when I open…” rules and top apps need it"));
        L.add(line(Link.live() ? "OK" : "--", "notification access (Link)", Link.live() ? "connected" : "not connected: the digest, history and replies need it"));
        L.add(line(Ask.on(c) && Ask.blocker(c) == null ? "OK" : "--", "Ask's model", Ask.on(c) ? (Ask.blocker(c) == null ? "ready" : Ask.blocker(c)) : "off"));
        L.add(line(Vault.on(c) ? "OK" : "--", "Termux and the vault", Vault.on(c) ? "set up: notes, share to Obsidian and note search work" : "not set up"));
        boolean gc = false; try { gc = android.location.Geocoder.isPresent(); } catch (Throwable ignored) { }
        L.add(line(gc ? "OK" : "--", "address lookup (the HOME chip)", gc ? "available" : "no geocoder on this phone"));
        if (android.os.Build.VERSION.SDK_INT >= 28) {
            String r;
            try {
                android.media.audiofx.DynamicsProcessing.Config cfg = new android.media.audiofx.DynamicsProcessing.Config.Builder(android.media.audiofx.DynamicsProcessing.VARIANT_FAVOR_FREQUENCY_RESOLUTION, 2, true, 8, false, 0, false, 0, false).build();
                android.media.audiofx.DynamicsProcessing dp = new android.media.audiofx.DynamicsProcessing(0, 0, cfg);
                dp.release();
                r = "OK  headphone EQ, global effect: allowed";
            } catch (Throwable t) { r = "NO  headphone EQ, global effect: refused (" + t.getClass().getSimpleName() + "); it works only for players that offer a session"; }
            L.add(r);
        }
        int ok = 0, no = 0, na = 0;
        for (String s : L) { if (s.startsWith("OK")) ok++; else if (s.startsWith("NO")) no++; else if (s.startsWith("--")) na++; }
        L.add(ok + " work, " + no + " don't, " + na + " not set up.");
        return android.text.TextUtils.join("\n", L);
    }

    static boolean asks(String l) {
        return l.matches("^(?:self[- ]?test|test (?:the )?(?:phone|features|everything)|check (?:the )?(?:phone|features|setup)|what works(?: on this phone)?|health check)$");
    }
}
