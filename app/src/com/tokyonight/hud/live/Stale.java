package com.tokyonight.hud.live;

import android.content.Context;

import java.util.HashMap;

/**
 * Seen it already: a row you have looked at three times without doing anything about it shrinks to its name, and stands in full again when
 * something about it changes. A look is the home in front for a second and a half or more. Never small: what is due or about to begin,
 * alerts, guesses, what runs. Pref hmStale: "key TAB sign TAB looks" lines, only of what stands there. looked and small are pure (StaleTest).
 */
final class Stale {
    private Stale() { }
    static final int LOOKS = 3; static final long LOOK = 1500;

    static final class Seen { String sign; int n; Seen(String sign, int n) { this.sign = sign; this.n = n; } }

    static HashMap<String, Seen> list(String s) {
        HashMap<String, Seen> m = new HashMap<String, Seen>();
        for (String l : s.split("\n")) { String[] f = l.split("\t", -1); if (f.length == 3 && f[2].matches("\\d+")) m.put(f[0], new Seen(f[1], Integer.parseInt(f[2]))); }
        return m;
    }
    static String keep(HashMap<String, Seen> m) { StringBuilder b = new StringBuilder(); for (String k : m.keySet()) b.append(k).append('\t').append(m.get(k).sign).append('\t').append(m.get(k).n).append('\n'); return b.toString(); }

    /** one more look at what stands there ({key, sign}); what is gone is forgotten */
    static HashMap<String, Seen> looked(HashMap<String, Seen> m, String[][] there) {
        HashMap<String, Seen> r = new HashMap<String, Seen>();
        for (String[] t : there) { Seen s = m.get(t[0]); r.put(t[0], s != null && s.sign.equals(t[1]) ? new Seen(t[1], Math.min(9, s.n + 1)) : new Seen(t[1], 1)); }
        return r;
    }
    static boolean small(HashMap<String, Seen> m, String key, String sign) { Seen s = m.get(key); return s != null && s.n >= LOOKS && s.sign.equals(sign); }

    // ---------------------------------------------------------------- on the phone

    private static HashMap<String, Seen> items, rows;
    static boolean on(Context c) { return Prefs.of(c).getBoolean("hmSmall", true); }
    private static HashMap<String, Seen> items(Context c) { if (items == null) items = list(Prefs.str(c, "hmStale", "")); return items; }
    private static HashMap<String, Seen> rows(Context c) { if (rows == null) rows = list(Prefs.str(c, "hmStaleR", "")); return rows; }

    /** may this one shrink at all */
    static boolean may(HomeData.Item e, long now) {
        if (e.done || e.due || HomeData.slim(e.kind) || e.as != null || e.deadline > 0 && e.deadline - now < 3 * 3600000L) return false;
        if (e.kind == HomeData.PLAN) return e.at - now > 20 * 60000L;
        return e.kind == HomeData.CHAT || e.kind == HomeData.TASK || e.kind == HomeData.BILL || e.kind == HomeData.PARCEL || e.kind == HomeData.CALL || e.kind == HomeData.SCRIPT && !"one question".equals(e.script) && !e.allDay;
    }
    /** what of it counts as new: its words, not the minutes in them */
    static String sign(HomeData.Item e) { return Integer.toHexString((e.title + "|" + (e.kind == HomeData.CHAT ? e.sub : e.sub.replaceAll("\\d+", "#"))).hashCode()); }
    private static String key(HomeData.Item e) { return HomeSeen.flat(e.kind == HomeData.PLAN || e.kind == HomeData.TASK ? "task|" + e.title : HomeSeen.key(e)); }
    private static String sign(HomeData.Row r) { return Integer.toHexString(r.value.hashCode()); }

    static boolean small(Context c, HomeData.Item e, long now) { return on(c) && may(e, now) && small(items(c), key(e), sign(e)); }
    static boolean small(Context c, HomeData.Row r) { return on(c) && !r.alert && !r.stage && !Said.is(r.key) && small(rows(c), HomeSeen.flat(r.key), sign(r)); }

    /** the home is left after a look at it */
    static void looked(Context c, java.util.List<HomeData.Item> L, java.util.List<HomeData.Row> R) {
        long now = System.currentTimeMillis(); java.util.ArrayList<String[]> a = new java.util.ArrayList<String[]>(), b = new java.util.ArrayList<String[]>();
        for (HomeData.Item e : L) if (may(e, now)) a.add(new String[]{key(e), sign(e)});
        for (HomeData.Row r : R) b.add(new String[]{HomeSeen.flat(r.key), sign(r)});
        items = looked(items(c), a.toArray(new String[0][]));
        rows = looked(rows(c), b.toArray(new String[0][]));
        Prefs.of(c).edit().putString("hmStale", keep(items)).putString("hmStaleR", keep(rows)).apply();
    }
}
