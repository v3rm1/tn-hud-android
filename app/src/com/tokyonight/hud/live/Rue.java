package com.tokyonight.hud.live;

import android.content.Context;

/**
 * Taken back: a suggestion followed and undone within ten seconds, or an app opened from one and left again as fast, counts against that
 * suggestion at this place and time of day (Morph's counts under "U", half gone after three weeks). It then has to be surer, or stands
 * further back, and the launcher says so once: "less often here". needs is pure (OwnTest).
 */
final class Rue {
    private Rue() { }
    private static final long SOON = 10000; private static String last, name; private static long at;

    /** how sure a guess must be that was taken back n times */
    static double needs(double least, double n) { return Math.min(0.95, least + 0.2 * n); }

    /** a suggestion is followed. id: as Morph counts it; name: as you know it */
    static void took(String id, String word) { last = id; name = word; at = android.os.SystemClock.uptimeMillis(); }
    /** home again, or undo tapped: was it the suggestion just followed? */
    static void back(Context c) {
        if (last == null) return;
        String id = last; boolean soon = android.os.SystemClock.uptimeMillis() - at < SOON; last = null; if (!soon || !Adapt.on(c)) return;
        Morph.load(Prefs.of(c)); synchronized (Morph.class) { Morph.bump("U" + Morph.ctx(c, HudBus.data)[2], id, Morph.today()); Morph.bump("U*", id, Morph.today()); } Morph.save(Prefs.of(c));
        Metro.toast(c, name + ": less often here");
    }
    static double n(Context c, String id) { if (!Adapt.on(c)) return 0; Morph.load(Prefs.of(c)); synchronized (Morph.class) { double here = Morph.count("U" + Morph.ctx(c, HudBus.data)[2], id); return here + Math.max(0, Morph.count("U*", id) - here) / 3; } }
}
