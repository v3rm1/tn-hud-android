package com.tokyonight.hud.live;

import android.content.Context;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Which pop-ups you want where: what is opened and what swiped away is counted by sender, and by sender at this place and part of the day,
 * each leaning on the wider one while little is known (the app, the sender, the moment). Under 15 % the pop-up doesn't come; the message is
 * in the panel as ever. A person's messages are stopped only after eight of their own swiped away. Every tenth one stopped comes all the
 * same, so that a wrong guess can show. What you said yourself ("quiet", "not quiet") always holds. Pref lnZ_pop. rate, stop and list are
 * pure (OwnTest).
 */
final class Pops {
    private Pops() { }
    static final int ENOUGH = 8, AGAIN = 10; static final double LOW = 0.15, LEAN = 4; private static final int MOST = 300;
    /** opened, swiped away, stopped since the last one that came */
    static LinkedHashMap<String, float[]> list(String s) { LinkedHashMap<String, float[]> m = new LinkedHashMap<String, float[]>(); for (String l : s.split("\n")) { String[] f = l.split("\t"); if (f.length == 4) m.put(f[0], new float[]{Float.parseFloat(f[1]), Float.parseFloat(f[2]), Float.parseFloat(f[3])}); } return m; }
    static String keep(Map<String, float[]> m) { StringBuilder b = new StringBuilder(); for (Map.Entry<String, float[]> e : m.entrySet()) b.append(e.getKey()).append('\t').append(e.getValue()[0]).append('\t').append(e.getValue()[1]).append('\t').append(Math.round(e.getValue()[2])).append('\n'); return b.toString(); }
    static String sender(String pkg, String title) { return pkg + "|" + (title == null ? "" : title.replaceAll("[\\t\\n|]", " ").replaceAll("\\(?\\d+\\)?", "").trim().toLowerCase(java.util.Locale.ROOT)); }

    /** how likely it is opened: the app's own share, moved by the sender's, moved by that at this moment */
    static double rate(double app, float[] sender, float[] moment) { double s = lean(app, sender); return lean(s, moment); }
    private static double lean(double from, float[] v) { return v == null ? from : (v[0] + LEAN * from) / (v[0] + v[1] + LEAN); }
    /** appSeen: how many of the app are counted in all */
    static boolean stop(double app, float appSeen, float[] sender, float[] moment, boolean person) {
        float own = sender == null ? 0 : sender[0] + sender[1];
        return (person ? own >= ENOUGH : appSeen >= ENOUGH) && rate(app, sender, moment) < LOW;
    }
    static void note(LinkedHashMap<String, float[]> m, String id, float opened, float swiped) {
        float[] v = m.remove(id); if (v == null) v = new float[3]; if (v[0] + v[1] > 40) { v[0] *= 0.8f; v[1] *= 0.8f; } v[0] += opened; v[1] += swiped; m.put(id, v);
        java.util.Iterator<String> i = m.keySet().iterator(); while (m.size() > MOST) { i.next(); i.remove(); }
    }

    // ---------------------------------------------------------------- on the phone

    private static LinkedHashMap<String, float[]> had; private static final LinkedHashMap<String, String> titles = new LinkedHashMap<String, String>();
    private static LinkedHashMap<String, float[]> had(Context c) { if (had == null) had = list(Prefs.str(c, "lnZ_pop", "")); return had; }
    private static String moment(Context c) { return "@" + Morph.ctx(c, HudBus.data)[2]; }

    /** the notifications there are now: who sent the one posted then, for when it goes */
    static synchronized void seen() {
        for (int i = 0; i < Link.nPkg.length; i++) if (i < Link.nWhen.length && i < Link.nTitle.length) titles.put(Link.nPkg[i] + "|" + Link.nWhen[i], Link.nTitle[i] == null ? "" : Link.nTitle[i]);
        java.util.Iterator<String> i = titles.keySet().iterator(); while (titles.size() > 200) { i.next(); i.remove(); }
    }
    static synchronized void went(Context c, String pkg, long when, float opened, float swiped) {
        String t = titles.get(pkg + "|" + when); if (t == null || opened + swiped == 0 || !Prefs.of(c).getBoolean("lnNoteLearn", true)) return;
        String id = sender(pkg, t); note(had(c), id, opened, swiped); note(had(c), id + moment(c), opened, swiped); save(c);
    }
    private static void save(Context c) { Prefs.of(c).edit().putString("lnZ_pop", keep(had(c))).apply(); }
    /** no pop-up for this one, here and now */
    static synchronized boolean stops(Context c, String pkg, String title, boolean person) {
        if (pkg == null || Learn.saidLoud(c, pkg) || !Prefs.of(c).getBoolean("lnNoteLearn", true) || !Learn.weekOld(c, pkg)) return false;
        String id = sender(pkg, title); float[] s = had(c).get(id), m = had(c).get(id + moment(c)); if (!stop(Learn.notePriority(c, pkg), Learn.noteSeen(c, pkg), s, m, person)) return false;
        if (s == null) had(c).put(id, s = new float[3]);
        s[2]++; boolean again = s[2] >= AGAIN; if (again) s[2] = 0; save(c); return !again;
    }
    static synchronized int senders(Context c) { int n = 0; for (String k : had(c).keySet()) if (k.indexOf('@', k.indexOf('|')) < 0) n++; return n; }
    static synchronized void forget() { had = null; }
}
