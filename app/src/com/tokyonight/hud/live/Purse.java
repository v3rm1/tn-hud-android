package com.tokyonight.hud.live;

import android.content.Context;

import java.util.HashMap;

/**
 * An allowance for each app: every app has a purse of your attention. A pop-up is paid for from it, the full size dear, a line cheap, a mark
 * next to nothing; what is in the purse decides the size. It fills slowly by itself, faster for an app whose notifications you open; one you
 * open pays more than it cost, one swiped away costs a little more. People's messages, calls, alarms, routes and TN-HUD's own always come in
 * full. Pref lnZ_purse "app TAB coins TAB share opened TAB minute". Pure but for the last part (PurseTest).
 */
final class Purse {
    private Purse() { }
    static final int MARK = 0, LINE = 1, FULL = 2; static final double[] COSTS = {0.15, 1, 2.2}; static final double FILLED = 10, BEGIN = 5;
    static final class P { double coins = BEGIN, opens = 0.5; long at; }
    /** half a coin an hour, up to one and a half for an app always opened */
    static void fill(P p, long minute) { if (p.at > 0 && minute > p.at) p.coins = Math.min(FILLED, p.coins + (minute - p.at) / 60.0 * (0.5 + p.opens)); p.at = minute; }
    static int size(P p) { return p.coins >= 4 ? FULL : p.coins >= 1.5 ? LINE : MARK; }
    static void pay(P p, int size) { p.coins = Math.max(0, p.coins - COSTS[size]); }
    static void went(P p, double opened, double swiped) {
        double all = opened + swiped; if (all <= 0) return; double y = opened / all, w = Math.min(1, all) * 0.25; p.opens = (1 - w) * p.opens + w * y; p.coins = Math.max(0, Math.min(FILLED, p.coins + 3.5 * Math.min(1, opened) - 0.35 * Math.min(1, swiped)));
    }
    static HashMap<String, P> list(String s) { HashMap<String, P> m = new HashMap<String, P>(); for (String l : s.split("\n")) { String[] f = l.split("\t"); if (f.length != 4) continue; P p = new P(); p.coins = Double.parseDouble(f[1]); p.opens = Double.parseDouble(f[2]); p.at = Long.parseLong(f[3]); m.put(f[0], p); } return m; }
    static String keep(HashMap<String, P> m) { StringBuilder b = new StringBuilder(); for (java.util.Map.Entry<String, P> e : m.entrySet()) b.append(e.getKey()).append('\t').append(Math.round(e.getValue().coins * 100) / 100.0).append('\t').append(Math.round(e.getValue().opens * 1000) / 1000.0).append('\t').append(e.getValue().at).append('\n'); return b.toString(); }
    static String say(int size) { return size == FULL ? "in full" : size == LINE ? "in one line" : "as a mark"; }

    // ---------------------------------------------------------------- on the phone

    static boolean on(Context c) { return Prefs.of(c).getBoolean("popPurse", true); }
    private static HashMap<String, P> had;
    static synchronized HashMap<String, P> all(Context c) { if (had == null) had = list(Prefs.str(c, "lnZ_purse", "")); return had; }
    private static P of(Context c, String pkg) { P p = all(c).get(pkg); if (p == null) all(c).put(pkg, p = new P()); fill(p, System.currentTimeMillis() / 60000L); return p; }
    private static void save(Context c) { Prefs.of(c).edit().putString("lnZ_purse", keep(all(c))).apply(); }
    /** a pop-up comes: how large, and paid for */
    static synchronized int buy(Context c, String pkg) { if (pkg == null || !on(c)) return FULL; P p = of(c, pkg); int s = size(p); pay(p, s); save(c); return s; }
    static synchronized void went(Context c, String pkg, double opened, double swiped) { if (pkg == null || !on(c)) return; went(of(c, pkg), opened, swiped); save(c); }
    static synchronized void forget() { had = null; }
}
