package com.tokyonight.hud.live;

import android.content.Context;

import java.util.ArrayList;
import java.util.List;

/**
 * What you usually do with the controls: the switches of the panel, the words under an open row, what a swipe on a row does, what you look
 * for in the search bar. Each choice is counted at this place and time of day and overall (Morph's counts, half gone after three weeks), and
 * one that is chosen often enough here comes first. The rest keep their order, and nothing changes while you look: each control asks once,
 * as it opens. order and swipe are pure (WontTest).
 */
final class Wont {
    private Wont() { }
    static final double SEEN = 3, SHARE = 0.25, SURE = 0.5;

    /** a word without what changes in it: "odds 82 %" and "odds 90 %" are one */
    static String plain(String s) { return s.replaceAll("\\d+", "#").replace('|', ' ').replace('\n', ' ').trim(); }

    /** the places in order: those chosen often enough first, the most chosen leading; the others as they stood */
    static int[] order(double[] n) {
        double all = 0; final double[] v = n; ArrayList<Integer> up = new ArrayList<Integer>(), rest = new ArrayList<Integer>(); int[] r = new int[n.length];
        for (double x : n) all += x;
        for (int i = 0; i < n.length; i++) if (n[i] >= SEEN && n[i] >= SHARE * all) up.add(i); else rest.add(i);
        java.util.Collections.sort(up, new java.util.Comparator<Integer>() { public int compare(Integer a, Integer b) { return Double.compare(v[b], v[a]); } });
        up.addAll(rest);
        for (int i = 0; i < r.length; i++) r[i] = up.get(i);
        return r;
    }

    private static final java.util.regex.Pattern NOT = java.util.regex.Pattern.compile("open|all about it|odds.*|copy|block|unblock|stop|done|not done|delete|call back|move|more|ill|a holiday");
    /** the word a swipe does: the one chosen in half of all cases and four times or more, unless it is one a slip must not set off; -1: the usual */
    static int swipe(List<String> words, double[] n) {
        double all = 0; int b = -1;
        for (double x : n) all += x;
        for (int i = 0; i < n.length; i++) if (n[i] >= SEEN + 1 && n[i] >= SURE * all && !NOT.matcher(words.get(i)).matches() && (b < 0 || n[i] > n[b])) b = i;
        return b;
    }

    // ---------------------------------------------------------------- on the phone

    static void note(Context c, String kind, String what) {
        if (!Adapt.on(c)) return;
        android.content.SharedPreferences p = Prefs.of(c); String[] x = Morph.ctx(c, HudBus.data); String k = kind + ":" + plain(what);
        Morph.load(p);
        synchronized (Morph.class) { Morph.bump("B" + x[2], k, Morph.today()); Morph.bump("B*", k, Morph.today()); }
        Morph.save(p);
    }
    /** how often it is chosen: here and now in full, elsewhere a third */
    static double count(Context c, String kind, String what) {
        if (!Adapt.on(c)) return 0;
        Morph.load(Prefs.of(c));
        String k = kind + ":" + plain(what); double here = Morph.count("B" + Morph.ctx(c, HudBus.data)[2], k);
        return Math.max(0, here + Math.max(0, Morph.count("B*", k) - here) / 3 - 2 * Rue.n(c, k));
    }
    static double[] counts(Context c, String kind, List<String> words) { double[] n = new double[words.size()]; for (int i = 0; i < n.length; i++) n[i] = count(c, kind, words.get(i)); return n; }

    /** the words of an open row in your order, each noted when it is chosen */
    static Options.Opts sort(final Context c, final String kind, Options.Opts o) {
        Options.Opts r = new Options.Opts();
        for (int i : order(counts(c, kind, o.word))) {
            final String w = o.word.get(i); final Runnable does = o.does.get(i);
            r.add(w, new Runnable() { public void run() { note(c, kind, w); does.run(); } });
        }
        return r;
    }

    // ---- the search bar
    /** how much a thing is looked for here and now */
    static double wanted(Context c, String key) { if (key == null || !Adapt.on(c)) return 0; Morph.load(Prefs.of(c)); String k = key.replace('|', ' '); String b = "K" + Morph.ctx(c, HudBus.data)[2]; synchronized (Morph.class) { double here = Morph.count(b, k); return here + Math.max(0, Morph.count("K*", k) - here) / 3; } }
    static final int FIRST = 3;
    static String key(Object o) {
        if (o instanceof HudLauncher.App) return "a" + ((HudLauncher.App) o).key;
        if (!(o instanceof Rofi.Row)) return null;
        Rofi.Row r = (Rofi.Row) o;
        return r.kind == Rofi.Row.SETTING ? "s" + r.label : r.kind == Rofi.Row.PAGE || r.kind == Rofi.Row.ACTION ? "p" + r.label : null;
    }
    static void searched(Context c, Object o) { String k = key(o); if (k != null) { String b = "K" + Morph.ctx(c, HudBus.data)[2]; if (!Adapt.on(c)) return; Morph.load(Prefs.of(c)); synchronized (Morph.class) { Morph.bump(b, k.replace('|', ' '), Morph.today()); Morph.bump("K*", k.replace('|', ' '), Morph.today()); } Morph.save(Prefs.of(c)); } }

    /** what you usually look for at this point, before anything is typed; none until a thing was looked for three times */
    static ArrayList<Object> ahead(HudLauncher l) {
        ArrayList<Object> R = new ArrayList<Object>(); if (!Adapt.on(l)) return R;
        final java.util.HashMap<String, Double> n = new java.util.HashMap<String, Double>(); String b = "K" + Morph.ctx(l, HudBus.data)[2] + "|";
        Morph.load(Prefs.of(l));
        synchronized (Morph.class) { for (String k : Morph.use.keySet()) if (k.startsWith("K*|")) { String w = k.substring(3); double all = Morph.count("K*", w), here = Morph.count(b.substring(0, b.length() - 1), w), v = here + Math.max(0, all - here) / 3 - 2 * Rue.n(l, "K" + w); if (all >= SEEN - 0.5 && v >= 1) n.put(w, v); } }
        ArrayList<String> K = new ArrayList<String>(n.keySet());
        java.util.Collections.sort(K, new java.util.Comparator<String>() { public int compare(String x, String y) { int d = Double.compare(n.get(y), n.get(x)); return d != 0 ? d : x.compareTo(y); } });
        for (String k : K) {
            String w = k.substring(1);
            if (R.size() >= FIRST) break;
            if (k.startsWith("a")) { for (HudLauncher.App a : l.apps) if (a.key.replace('|', ' ').equals(w) && !l.hidden(a)) { R.add(a); break; } }
            else if (k.startsWith("s")) { for (String[] s : Rofi.SETTINGS) if (s[0].equals(w)) R.add(new Rofi.Row(Rofi.Row.SETTING, s[0], "settings", s[1], null)); }
            else for (Rofi.Row r : Search.rows(l, w, false, false, null)) if ((r.kind == Rofi.Row.PAGE || r.kind == Rofi.Row.ACTION) && r.label.equals(w)) { R.add(r); break; }
        }
        return R;
    }
}
