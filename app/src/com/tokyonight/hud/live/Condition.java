package com.tokyonight.hud.live;

import android.content.Context;

import java.util.ArrayList;
import java.util.Locale;

/**
 * The phone's condition, DEFCON style: 5 NORMAL, 4 AWARE, 3 ELEVATED, 2 HIGH, 1 CRITICAL, from what is wrong with it now:
 * a low cell, heat, little storage, no network, ten or more notifications waiting, an open security issue (Ops), an app
 * sensing in the background (Privacy) and a weather warning (two points when it is severe). One point each; the header
 * shows the level (tap for the reasons) and the threat tile counts the same points. Worked out at most every 20 seconds.
 */
final class Condition {
    private Condition() { }

    static final String[] WORD = {"", "CRITICAL", "HIGH", "ELEVATED", "AWARE", "NORMAL"};

    static final class State { int points, level = 5; final ArrayList<String> why = new ArrayList<String>(); }

    private static State last;
    private static long at;

    static synchronized State of(Context c, HudRenderer.Data d) {
        long now = System.currentTimeMillis();
        if (last != null && now - at < 20000L) return last;
        State s = new State();
        if (d != null) {
            if (d.battery <= 20 && !d.charging) s.why.add("LOW CELL " + d.battery + "%");
            if (!Float.isNaN(d.tempC) && d.tempC >= 40) s.why.add(String.format(Locale.US, "HEAT %.0f\u00b0", d.tempC));
            if (d.total > 0 && d.free < d.total * 0.1) s.why.add("STORAGE " + Math.round(100.0 * d.free / d.total) + "% FREE");
            if ("OFFLINE".equals(d.net)) s.why.add("NO NET");
        }
        if (Link.nKey.length >= 10) s.why.add(Link.nKey.length + " UNREAD");
        try { Ops.Sec sec = Ops.security(c, d); if (!sec.issues.isEmpty()) s.why.add("SECURITY " + sec.issues.get(0).toUpperCase(Locale.ROOT)); } catch (Throwable ignored) { }
        try { int n = Privacy.snooping(c).size(); if (n > 0) s.why.add(n + (n == 1 ? " APP SENSING" : " APPS SENSING")); } catch (Throwable ignored) { }
        try {
            java.util.ArrayList<Object[]> W = Sky.warns;
            if (W != null && !W.isEmpty()) { s.why.add("WEATHER WARNING"); s.points += (Integer) W.get(0)[2] >= 3 ? 1 : 0; }
        } catch (Throwable ignored) { }
        s.points = Math.min(5, s.points + s.why.size());
        s.level = s.points == 0 ? 5 : s.points == 1 ? 4 : s.points == 2 ? 3 : s.points == 3 ? 2 : 1;
        last = s; at = now;
        return s;
    }

    /** the header's colour for a level: dim when normal, then pale, accent, orange, red */
    static int colour(int level) { return level >= 5 ? Metro.DIM : level == 4 ? Metro.SUB : level == 3 ? Metro.ACCENT : level == 2 ? Metro.ORANGE : Metro.RED; }
}
