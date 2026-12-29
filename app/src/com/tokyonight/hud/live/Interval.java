package com.tokyonight.hud.live;

import android.content.Context;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Service intervals: things you do every so often, each with the time you usually leave between, learnt from when you did them, never from a
 * date. From tasks of the same words ticked three times or more (Doing), from what you tell Ask ("just descaled the machine"), and from the
 * people you are in touch with by a rhythm (Bonds). full is how much of the usual time has gone by. of, group and parse are pure (KnownTest).
 */
final class Interval {
    private Interval() { }
    static final class I { String name; int times, usual, since; boolean person; float full() { return since / (float) Math.max(1, usual); } }

    /** days it was done, in order: the middle of the gaps is the usual one; null under three times or when they came all at once */
    static I of(String name, List<Integer> days, int today) {
        ArrayList<Integer> d = new ArrayList<Integer>(new java.util.TreeSet<Integer>(days)); int n = d.size(); if (n < 3) return null; int[] g = new int[n - 1]; for (int i = 1; i < n; i++) g[i - 1] = d.get(i) - d.get(i - 1); java.util.Arrays.sort(g);
        I r = new I(); r.name = name; r.times = n; r.usual = g[g.length / 2]; r.since = today - d.get(n - 1); return r.usual < 3 || r.since > 6 * r.usual ? null : r;                             // given up long ago
    }
    /** ticked tasks of the same words together */
    static ArrayList<I> group(List<Doing.Done> done, int today) {
        ArrayList<String> name = new ArrayList<String>(); ArrayList<ArrayList<Integer>> at = new ArrayList<ArrayList<Integer>>();
        for (Doing.Done d : done) { int k = -1; for (int i = 0; i < name.size() && k < 0; i++) if (Doing.like(name.get(i), d.text) >= 0.82) k = i; if (k < 0) { k = name.size(); name.add(d.text); at.add(new ArrayList<Integer>()); } at.get(k).add(Days.day(d.at)); }
        ArrayList<I> R = new ArrayList<I>(); for (int i = 0; i < name.size(); i++) { I x = of(name.get(i), at.get(i), today); if (x != null) R.add(x); } return R;
    }
    private static final Pattern SAID = Pattern.compile("^(?:i )?(?:have |'ve )?just (?:did |done )?((?!now\\b|say\\b|tell\\b|ask\\b|show\\b|play\\b|open\\b|call\\b|text\\b|send\\b|set\\b)\\p{L}[\\p{L}0-9 '-]{3,48})$");
    /** what "just descaled the machine" says was done, or null */
    static String parse(String line) { Matcher m = SAID.matcher(line.trim().replaceAll("[.!]+$", "").toLowerCase(java.util.Locale.ROOT)); return m.find() ? m.group(1).replaceFirst("^(?:the|my) ", "").trim() : null; }

    static void sort(ArrayList<I> L) { java.util.Collections.sort(L, new java.util.Comparator<I>() { public int compare(I a, I b) { return Float.compare(b.full(), a.full()); } }); }
    /** everything known; blocking (contacts and calls) */
    static ArrayList<I> all(Context c) {
        int today = Days.day(System.currentTimeMillis()); ArrayList<I> R = group(Doing.all(c), today), P = new ArrayList<I>();
        for (Bonds.Who w : Bonds.touch(c).values()) { if (w.days.size() < 8) continue; I x = of(w.name, new ArrayList<Integer>(w.days), today); if (x != null) { x.person = true; P.add(x); } }
        sort(P); for (int i = 0; i < P.size() && i < 6; i++) R.add(P.get(i)); sort(R); return R;
    }
    static String run(Context c, String line) {
        String what = parse(line); Doing.ticked(c, what, true); I x = null; for (I i : group(Doing.all(c), Days.day(System.currentTimeMillis()))) if (Doing.like(i.name, what) >= 0.82) x = i;
        return "Noted: " + what + ". " + (x == null ? "After three times its usual interval is known." : "You do it about every " + x.usual + " days.") + " Search \"service\" for all of them.";
    }
}
