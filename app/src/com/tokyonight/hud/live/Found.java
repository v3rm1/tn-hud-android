package com.tokyonight.hud.live;

import android.content.Context;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * What you mean by a few letters in the search bar: each thing chosen (an app, a person, a page, a setting, a shortcut) is counted for the
 * letters typed, and half for those they begin with. One chosen twice or more, and in half of the cases, stands first the next time. Half
 * forgotten after 45 days; pref lnZ_find, on the phone only. note, lead and list are pure (OwnTest).
 */
final class Found {
    private Found() { }
    private static final int MOST = 400, LONG = 12; private static final double HALF = 45;
    /** "letters TAB thing": {how often, the day} */
    static LinkedHashMap<String, float[]> list(String s) {
        LinkedHashMap<String, float[]> m = new LinkedHashMap<String, float[]>();
        for (String l : s.split("\n")) { String[] f = l.split("\t"); if (f.length == 4) m.put(f[0] + "\t" + f[1], new float[]{Float.parseFloat(f[2]), Float.parseFloat(f[3])}); }
        return m;
    }
    static String keep(Map<String, float[]> m) { StringBuilder b = new StringBuilder(); for (Map.Entry<String, float[]> e : m.entrySet()) b.append(e.getKey()).append('\t').append(Math.round(e.getValue()[0] * 100) / 100f).append('\t').append(Math.round(e.getValue()[1])).append('\n'); return b.toString(); }
    private static double now(float[] v, int day) { return v[0] * Math.pow(0.5, Math.max(0, day - v[1]) / HALF); }

    static void note(LinkedHashMap<String, float[]> m, String q, String key, int day) {
        if (q.length() > LONG) q = q.substring(0, LONG);
        for (int n = 1; n <= q.length(); n++) { String k = q.substring(0, n) + "\t" + key; float[] had = m.remove(k); m.put(k, new float[]{(float) ((had == null ? 0 : now(had, day)) + (n == q.length() ? 1 : 0.5)), day}); }
        Iterator<String> i = m.keySet().iterator(); while (m.size() > MOST) { i.next(); i.remove(); }                     // the longest not chosen goes
    }
    /** what stands first for these letters, or null */
    static String lead(Map<String, float[]> m, String q, int day) {
        if (q.length() > LONG) q = q.substring(0, LONG);
        String b = null; double most = 0, all = 0;
        for (Map.Entry<String, float[]> e : m.entrySet()) if (e.getKey().startsWith(q + "\t")) { double v = now(e.getValue(), day); all += v; if (v > most) { most = v; b = e.getKey().substring(q.length() + 1); } }
        return q.isEmpty() || most < 1.4 || most * 2 < all ? null : b;
    }

    // ---------------------------------------------------------------- on the phone, main thread

    private static LinkedHashMap<String, float[]> had;
    private static LinkedHashMap<String, float[]> had(Context c) { if (had == null) had = list(Prefs.str(c, "lnZ_find", "")); return had; }
    static String key(Object o) {
        String k = Wont.key(o); if (k == null && o instanceof Rofi.Row) { Rofi.Row r = (Rofi.Row) o; k = r.label == null ? null : r.kind == Rofi.Row.CONTACT ? "c" + r.label : r.kind == Rofi.Row.EVENT ? "e" + r.label : r.kind == Rofi.Row.SHORTCUT ? "h" + r.sub + " " + r.label : null; }
        return k == null ? null : k.replace('\t', ' ').replace('\n', ' ');
    }
    static void chosen(Context c, String q, Object o) { String k = key(o); if (k == null || q.isEmpty() || !Adapt.on(c)) return; note(had(c), q.replace('\t', ' '), k, Days.day(System.currentTimeMillis())); Prefs.of(c).edit().putString("lnZ_find", keep(had(c))).apply(); }
    static String lead(Context c, String q) { return q.isEmpty() || !Adapt.on(c) ? null : lead(had(c), q, Days.day(System.currentTimeMillis())); }
    static int at(ArrayList<Object> rows, String key) { if (key != null) for (int i = 0; i < rows.size(); i++) if (key.equals(key(rows.get(i)))) return i; return -1; }
    static int count(Context c) { return had(c).size(); }
    static void forget() { had = null; }
}
