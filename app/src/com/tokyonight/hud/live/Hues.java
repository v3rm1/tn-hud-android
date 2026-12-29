package com.tokyonight.hud.live;

import android.content.Context;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Apps that stand together never look alike (pref lkApart). An app's colour is the Tokyo Night one nearest to its icon; when two apps with
 * notifications at the same time come out the same, the one known for less long moves to the palette's colour that is far enough from all the
 * others and nearest to its own, measured as the eye does (OKLab). It keeps that colour for good, so nothing changes from day to day
 * (pref hueApp). lab, far and pick are pure (HuesTest).
 */
final class Hues {
    private Hues() { }
    static final double FAR = 0.075; private static final int MOST = 60;

    static double[] lab(int c) {
        double r = Palette.lin((c >> 16 & 255) / 255.0), g = Palette.lin((c >> 8 & 255) / 255.0), b = Palette.lin((c & 255) / 255.0);
        double l = Math.cbrt(0.4122214708 * r + 0.5363325363 * g + 0.0514459929 * b), m = Math.cbrt(0.2119034982 * r + 0.6806995451 * g + 0.1073969566 * b), s = Math.cbrt(0.0883024619 * r + 0.2817188376 * g + 0.6299787005 * b);
        return new double[]{0.2104542553 * l + 0.7936177850 * m - 0.0040720468 * s, 1.9779984951 * l - 2.4285922050 * m + 0.4505937099 * s, 0.0259040371 * l + 0.7827717662 * m - 0.8086757660 * s};
    }
    static double far(int a, int b) { double[] x = lab(a), y = lab(b); return Math.sqrt((x[0] - y[0]) * (x[0] - y[0]) + (x[1] - y[1]) * (x[1] - y[1]) + (x[2] - y[2]) * (x[2] - y[2])); }

    /** the colour for one that wants a colour beside those taken: its own when it is far enough from all, else the palette's nearest to it that is; with none left its own */
    static int pick(int want, java.util.List<Integer> taken) {
        if (free(want, taken)) return want;
        int best = want; double least = 9;
        for (int c : Palette.TILE) if (free(c, taken) && far(c, want) < least) { least = far(c, want); best = c; }
        return best;
    }
    private static boolean free(int c, java.util.List<Integer> taken) { for (int t : taken) if (far(c, t) < FAR) return false; return true; }

    /** apps now together, in the order they became known: those that must change, and to what. own: their colours as they are */
    static Map<String, Integer> clear(java.util.List<String> apps, Map<String, Integer> own) {
        Map<String, Integer> R = new LinkedHashMap<String, Integer>(); ArrayList<Integer> taken = new ArrayList<Integer>();
        for (String a : apps) { int c = own.get(a), n = pick(c, taken); if (n != c) R.put(a, n); taken.add(n); }
        return R;
    }

    // ---------------------------------------------------------------- on the phone

    private static LinkedHashMap<String, Integer> known;                 // an app, and its colour where it is not its own (0: its own)
    private static synchronized LinkedHashMap<String, Integer> known(Context c) {
        if (known != null) return known;
        LinkedHashMap<String, Integer> m = new LinkedHashMap<String, Integer>();
        for (String l : Prefs.str(c, "hueApp", "").split("\n")) { int i = l.indexOf('|'); if (i > 0) m.put(l.substring(0, i), (int) Long.parseLong(l.substring(i + 1), 16)); }
        return known = m;
    }
    static boolean on(Context c) { return Prefs.of(c).getBoolean("lkApart", true); }
    /** an app's own place among the colours, or 0 */
    static int of(Context c, String pkg) { if (pkg == null || !on(c)) return 0; Integer v = known(c).get(pkg); return v == null ? 0 : v; }

    /** every push from Link */
    static void seen(Context c) {
        if (!on(c)) return;
        LinkedHashMap<String, Integer> K = known(c); ArrayList<String> here = new ArrayList<String>(), L = new ArrayList<String>(); boolean ch = false;
        for (int i = 0; i < Link.nPkg.length; i++) { String p = Link.nPkg[i]; if (p != null && !p.isEmpty() && !p.equals("android") && !here.contains(p) && HomeData.feedWorthy(i)) here.add(p); }
        if (here.isEmpty()) return;
        synchronized (Hues.class) {
            for (String p : here) if (!K.containsKey(p) && K.size() < MOST) { K.put(p, 0); ch = true; }
            for (String p : K.keySet()) if (here.contains(p) && L.size() < Palette.TILE.length) L.add(p);
            java.util.HashMap<String, Integer> own = new java.util.HashMap<String, Integer>();
            for (String p : L) own.put(p, MetroIcons.app(c, p));
            for (Map.Entry<String, Integer> e : clear(L, own).entrySet()) { K.put(e.getKey(), e.getValue()); ch = true; }
            if (!ch) return;
            StringBuilder b = new StringBuilder();
            for (Map.Entry<String, Integer> e : K.entrySet()) b.append(e.getKey()).append('|').append(Integer.toHexString(e.getValue())).append('\n');
            Prefs.of(c).edit().putString("hueApp", b.toString()).apply();
        }
    }
}
