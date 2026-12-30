package com.tokyonight.hud.live;

import android.content.Context;

import java.util.ArrayList;

/**
 * How late you really set off, against the time you had to: noted each time you leave home or work for an event that had such a time, apart for
 * trains and flights, for work, and for everything else (pref lnZ_slip, "kind TAB minutes", the last 90). The odds draw from these in place of
 * an assumed nought to eight minutes once six of a kind, or eight in all, are known. The phone notices a departure up to a few minutes late,
 * which counts as lateness. kind and of are pure (OwnTest).
 */
final class Slip {
    private Slip() { }
    static final int LEAST = 6, ALL = 8; private static final int MOST = 90; private static final long M = 60000L;
    private static final java.util.regex.Pattern RIDE = java.util.regex.Pattern.compile("(?iu)\\b(train|zug|ice|ic|tog|pociąg|flight|flug|fly|bus|ferry|bahnhof|hbf|airport|flughafen|station)\\b");

    static String kind(String title, String place, int minute, boolean weekend) { return RIDE.matcher((title == null ? "" : title) + " " + (place == null ? "" : place)).find() ? "ride" : !weekend && minute >= 450 && minute < 1080 ? "work" : "own"; }
    /** the minutes to draw from for an event of this kind; null: too few are known */
    static int[] of(String log, String kind) {
        ArrayList<Integer> own = new ArrayList<Integer>(), all = new ArrayList<Integer>();
        for (String l : log.split("\n")) { String[] f = l.split("\t"); if (f.length != 2) continue; int v = Integer.parseInt(f[1]); all.add(v); if (f[0].equals(kind)) own.add(v); }
        ArrayList<Integer> r = own.size() >= LEAST ? own : all.size() >= ALL ? all : null; if (r == null) return null;
        java.util.Collections.sort(r); int[] a = new int[r.size()]; for (int i = 0; i < a.length; i++) a[i] = r.get(i); return a;
    }
    static String add(String log, String kind, int minutes) { String[] l = (log + kind + "\t" + Math.max(-20, Math.min(45, minutes))).split("\n"); StringBuilder b = new StringBuilder(); for (int i = Math.max(0, l.length - MOST); i < l.length; i++) if (!l[i].isEmpty()) b.append(l[i]).append('\n'); return b.toString(); }

    /** you left a place just now: for which event, and how late */
    static void left(Context c) {
        Odds.Day d = Odds.day; if (d == null || d.kind == null) return; long now = System.currentTimeMillis(), least = 60 * M; int b = -1;
        for (int i = 0; i < d.at.length; i++) { long go = d.leaveAt(i); if (go > 0 && d.at[i] > now - 15 * M && Math.abs(now - go) < least) { least = Math.abs(now - go); b = i; } }
        if (b >= 0) Prefs.of(c).edit().putString("lnZ_slip", add(Prefs.str(c, "lnZ_slip", ""), d.kind[b], (int) ((now - d.leaveAt(b)) / M))).apply();
    }
    static int known(Context c) { String s = Prefs.str(c, "lnZ_slip", ""); return s.isEmpty() ? 0 : s.split("\n").length; }
}
