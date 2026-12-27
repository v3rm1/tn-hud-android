package com.tokyonight.hud.live;

import android.content.Context;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;

/**
 * Workspaces in the switcher (OverThread): open apps you go back and forth between stand on one branch, found from Android's record of
 * what was in front (Kin) and named after what most of them are; kept under a name of yours, one stays when its apps are closed and opens
 * whole again. The kept ones are in pref wsKept. ties(), group() and order() are pure (SpacesTest).
 */
final class Spaces {
    private Spaces() { }

    private static final long SOON = 5 * 60000L; private static final int OFTEN = 3, MOST = 5; private static final float CLOSE = 0.2f;

    static final class Space { String name; boolean kept; final ArrayList<String> pkgs = new ArrayList<String>(); }

    private static String key(String a, String b) { return a.compareTo(b) < 0 ? a + "|" + b : b + "|" + a; }

    /** how close two apps are, 0 to 1: of all the switches either had, those between the two (so an app that follows everything is close
     *  to nothing); only where it happened three times. pkg, t: what came to the front and when, oldest first */
    static HashMap<String, Float> ties(List<String> pkg, List<Long> t) {
        HashMap<String, Integer> n = new HashMap<String, Integer>(), all = new HashMap<String, Integer>();
        for (int i = 1; i < pkg.size(); i++) {
            String a = pkg.get(i - 1), b = pkg.get(i); if (a.equals(b) || t.get(i) - t.get(i - 1) > SOON) continue;
            for (String[] k : new String[][]{{key(a, b)}, {a}, {b}}) { HashMap<String, Integer> m = k[0].contains("|") ? n : all; Integer v = m.get(k[0]); m.put(k[0], v == null ? 1 : v + 1); }
        }
        HashMap<String, Float> out = new HashMap<String, Float>();
        for (Map.Entry<String, Integer> e : n.entrySet()) if (e.getValue() >= OFTEN) {
            String[] k = e.getKey().split("\\|");
            out.put(e.getKey(), (float) (e.getValue() / Math.sqrt((double) all.get(k[0]) * all.get(k[1]))));
        }
        return out;
    }

    /** the apps in groups of two to five: the two closest groups are joined, again and again, while they are close enough on average */
    static ArrayList<ArrayList<String>> group(List<String> open, Map<String, Float> ties) {
        ArrayList<ArrayList<String>> G = new ArrayList<ArrayList<String>>(); for (String p : open) G.add(new ArrayList<String>(Collections.singletonList(p)));
        while (true) {
            float best = CLOSE; int x = -1, y = -1;
            for (int i = 0; i < G.size(); i++) for (int j = i + 1; j < G.size(); j++) {
                if (G.get(i).size() + G.get(j).size() > MOST) continue; float s = 0; for (String a : G.get(i)) for (String b : G.get(j)) { Float v = ties.get(key(a, b)); if (v != null) s += v; }
                s /= G.get(i).size() * G.get(j).size(); if (s >= best && (x < 0 || s > best)) { best = s; x = i; y = j; }
            }
            if (x < 0) break; G.get(x).addAll(G.remove(y));
        }
        for (int i = G.size() - 1; i >= 0; i--) if (G.get(i).size() < 2) G.remove(i); return G;
    }

    /** the list with each group together, where its newest is; of: each one's group, or null */
    static <T> ArrayList<T> order(List<T> items, List<?> of) {
        ArrayList<T> r = new ArrayList<T>(); HashSet<Object> had = new HashSet<Object>();
        for (int i = 0; i < items.size(); i++) {
            Object g = of.get(i);
            if (g == null) { r.add(items.get(i)); continue; }
            if (had.add(g)) for (int j = i; j < items.size(); j++) if (of.get(j) == g) r.add(items.get(j));
        }
        return r;
    }

    // ---------------------------------------------------------------- the kept ones
    static ArrayList<Space> read(String s) {
        ArrayList<Space> L = new ArrayList<Space>();
        for (String l : s.split("\n")) {
            String[] f = l.split("\t");
            if (f.length != 2) continue;
            Space w = new Space();
            w.name = f[0];
            w.kept = true;
            for (String p : f[1].split(",")) if (!p.isEmpty()) w.pkgs.add(p);
            if (!w.pkgs.isEmpty()) L.add(w);
        }
        return L;
    }
    static String write(List<Space> L) {
        StringBuilder b = new StringBuilder();
        for (Space w : L) if (!w.pkgs.isEmpty()) b.append(w.name).append('\t').append(String.join(",", w.pkgs)).append('\n');
        return b.toString();
    }

    static ArrayList<Space> kept(Context c) { return read(Prefs.str(c, "wsKept", "")); }
    private static void save(Context c, List<Space> L) { Prefs.of(c).edit().putString("wsKept", write(L)).apply(); }

    /** these apps under this name; an app is in one workspace at a time */
    static void keep(Context c, String name, List<String> pkgs) {
        ArrayList<Space> L = kept(c); Space w = null; for (Space x : L) if (x.name.equals(name)) w = x;
        if (w == null) { w = new Space(); w.name = name; L.add(w); }
        for (Space x : L) if (x != w) x.pkgs.removeAll(pkgs); for (String p : pkgs) if (!w.pkgs.contains(p)) w.pkgs.add(p); save(c, L);
    }
    static void rename(Context c, String was, String name) { ArrayList<Space> L = kept(c); for (Space x : L) if (x.name.equals(was)) x.name = name; save(c, L); }
    static void forget(Context c, String name) { ArrayList<Space> L = kept(c); for (int i = L.size() - 1; i >= 0; i--) if (L.get(i).name.equals(name)) L.remove(i); save(c, L); }
    static void takeOut(Context c, String name, String pkg) { ArrayList<Space> L = kept(c); for (Space x : L) if (x.name.equals(name)) x.pkgs.remove(pkg); save(c, L); }

    /** names to choose from: what is on now, where you are, what they are, and a few that always fit; none that is taken */
    static ArrayList<String> names(Context c, String own) {
        ArrayList<String> r = new ArrayList<String>(); long now = System.currentTimeMillis();
        for (HomeData.Item e : HomeData.events(c)) if (!e.allDay && e.at <= now + 1800000L && e.end > now && e.title.length() <= 24) r.add(e.title.toLowerCase(java.util.Locale.getDefault()));
        if (Places.nowAt != null) r.add(Places.nowAt); if (!own.equals(MIXED)) r.add(own); Collections.addAll(r, "work", "trip", "home", "study", "play", "reading");
        ArrayList<String> out = new ArrayList<String>(); HashSet<String> no = new HashSet<String>(); for (Space x : kept(c)) no.add(x.name);
        for (String s : r) { s = s.replaceAll("[\\t\\n]", " ").trim(); if (!s.isEmpty() && out.size() < 7 && no.add(s)) out.add(s); } return out;
    }

    // ---------------------------------------------------------------- the switcher's list
    static final String MIXED = "together";

    /** the open apps with those of a workspace side by side, and at the end the kept ones that are closed, a line each */
    static ArrayList<Recents.Item> arrange(Context c, ArrayList<Recents.Item> apps) {
        ArrayList<Recents.Item> L = new ArrayList<Recents.Item>();
        ArrayList<String> free = new ArrayList<String>();
        HashMap<String, Space> of = new HashMap<String, Space>();
        HashSet<Space> open = new HashSet<Space>();
        ArrayList<Space> K = kept(c);
        for (Space w : K) for (String p : w.pkgs) of.put(p, w);
        for (Recents.Item i : apps) if (!i.closed) { L.add(i); if (i.pkg2 == null && i.task == null && !of.containsKey(i.pkg)) free.add(i.pkg); }
        for (ArrayList<String> g : group(free, Kin.ties(c))) { Space w = new Space(); w.pkgs.addAll(g); w.name = kind(c, g); for (String p : g) of.put(p, w); }
        ArrayList<Space> each = new ArrayList<Space>();
        for (Recents.Item i : L) {
            i.space = i.pkg2 == null && i.task == null ? of.get(i.pkg) : null;
            each.add(i.space);
            if (i.space != null) open.add(i.space);
        }
        L = order(L, each);
        for (Space w : K) if (!open.contains(w)) {
            Recents.Item i = new Recents.Item();
            i.closed = true;
            i.pkg = "";
            i.pkg2 = "";
            i.space = w;
            i.label = w.name;
            i.col = Metro.SUB;
            i.state = "closed, a tap opens " + (w.pkgs.size() == 1 ? "its app" : "its " + w.pkgs.size() + " apps");
            L.add(i);
        }
        return L;
    }

    /** what most of them are, by the app list's groups */
    private static String kind(Context c, List<String> pkgs) {
        int[] n = new int[AppGroups.NAMES.length];
        for (String p : pkgs) {
            HudLauncher.App a = new HudLauncher.App();
            a.cn = new android.content.ComponentName(p, "");
            int g = AppGroups.of(c, a);
            if (g != AppGroups.OTHER && g != AppGroups.SAMSUNG && g != AppGroups.TOOLS && ++n[g] * 2 > pkgs.size()) return AppGroups.NAMES[g];
        }
        return MIXED;
    }
}
