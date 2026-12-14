package com.tokyonight.hud.live;

import android.content.Context;

import java.util.HashMap;
import java.util.HashSet;

/**
 * Pull-down shade enhancements:
 *   1. Inline reply draft cache (30 min TTL per notification key) so closing the shade never loses a half-typed reply.
 *   2. Per-app Silent-Log mode (pref "shSilentLog"): silences vibration/heads-up while keeping notifications logged
 *      in MetroShade and NoteHistoryAct.
 */
final class ShadeExtras {
    private ShadeExtras() { }

    static final long DRAFT_TTL = 30 * 60000L;
    private static final HashMap<String, String> draftText = new HashMap<String, String>();
    private static final HashMap<String, Long> draftAt = new HashMap<String, Long>();

    static void saveDraft(String key, String text) {
        if (key == null || key.isEmpty()) return;
        if (text == null || text.trim().isEmpty()) { clearDraft(key); return; }
        draftText.put(key, text);
        draftAt.put(key, System.currentTimeMillis());
    }

    static String getDraft(String key) {
        if (key == null || key.isEmpty()) return "";
        Long at = draftAt.get(key);
        if (at == null || System.currentTimeMillis() - at > DRAFT_TTL) {
            clearDraft(key);
            return "";
        }
        String t = draftText.get(key);
        return t == null ? "" : t;
    }

    static boolean hasDraft(String key) { return !getDraft(key).isEmpty(); }

    static void clearDraft(String key) {
        if (key == null) return;
        draftText.remove(key);
        draftAt.remove(key);
    }

    private static HashSet<String> silentSet(Context c) {
        HashSet<String> s = new HashSet<String>();
        for (String p : Prefs.str(c, "shSilentLog", "").split("\n")) {
            String t = p.trim();
            if (!t.isEmpty()) s.add(t);
        }
        return s;
    }

    static boolean isSilentLog(Context c, String pkg) {
        return pkg != null && !pkg.isEmpty() && silentSet(c).contains(pkg);
    }

    static boolean toggleSilentLog(Context c, String pkg) {
        if (pkg == null || pkg.isEmpty() || !pkg.matches("[A-Za-z0-9_.]+")) return false;
        HashSet<String> s = silentSet(c);
        boolean on;
        if (s.contains(pkg)) { s.remove(pkg); on = false; }
        else { s.add(pkg); on = true; }
        StringBuilder b = new StringBuilder();
        for (String p : s) { if (b.length() > 0) b.append('\n'); b.append(p); }
        Prefs.of(c).edit().putString("shSilentLog", b.toString()).apply();
        Learn.setQuiet(c, pkg, on);
        if (Priv.ready()) {
            Priv.runAsync("appops set " + pkg + " VIBRATE " + (on ? "ignore" : "allow"), null);
        }
        return on;
    }
}
