package com.tokyonight.hud.live;

import android.content.Context;

import java.util.ArrayList;
import java.util.Locale;

/**
 * VIP Senders (pref "vipList"): mark important contacts/senders so their notifications pin to the top of
 * MetroShade with an accent badge and highlight on the lock screen.
 */
final class Vip {
    private Vip() { }

    static final String PREF = "vipList";

    static String norm(String s) {
        if (s == null) return "";
        return s.replaceAll("\\s*\\(\\d+.*\\)\\s*$", "").trim().toLowerCase(Locale.ROOT);
    }

    static ArrayList<String> all(Context c) {
        ArrayList<String> L = new ArrayList<String>();
        for (String ln : Prefs.str(c, PREF, "").split("\n")) {
            String t = norm(ln);
            if (!t.isEmpty() && !L.contains(t)) L.add(t);
        }
        return L;
    }

    static boolean is(Context c, String sender) {
        String n = norm(sender);
        if (n.isEmpty()) return false;
        for (String v : all(c)) if (n.equals(v) || n.contains(v)) return true;
        return false;
    }

    static boolean toggle(Context c, String sender) {
        String n = norm(sender);
        if (n.isEmpty()) return false;
        ArrayList<String> L = all(c);
        boolean nowVip;
        if (L.remove(n)) nowVip = false;
        else { L.add(n); nowVip = true; }
        StringBuilder b = new StringBuilder();
        for (String s : L) { if (b.length() > 0) b.append('\n'); b.append(s); }
        Prefs.of(c).edit().putString(PREF, b.toString()).apply();
        return nowVip;
    }
}
