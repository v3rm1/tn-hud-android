package com.tokyonight.hud.live;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.ArrayList;
import java.util.Map;

/**
 * The to-dos: one list in pref msGigs, a line per task as "done\tdeadline ms\ttext" (done "1" or "0", deadline 0 for
 * none). The homes show and tick them (HomeData), Ask and search add to them, and the now rules, the lock screen and the
 * dream read the open ones (a to-do with "@place" comes up there).
 */
final class Tasks {
    private Tasks() { }

    static final String PREF = "msGigs";

    /** every task, {done, deadline, text}, newest first */
    static ArrayList<String[]> all(Context c) {
        migrate(c);
        ArrayList<String[]> G = new ArrayList<String[]>();
        for (String ln : Prefs.of(c).getString(PREF, "").split("\n")) { String[] f = ln.split("\t", 3); if (f.length == 3) G.add(f); }
        return G;
    }

    static void save(Context c, ArrayList<String[]> G) {
        StringBuilder b = new StringBuilder();
        for (String[] g : G) { if (b.length() > 0) b.append('\n'); b.append(g[0]).append('\t').append(g[1]).append('\t').append(clean(g[2])); }
        Prefs.of(c).edit().putString(PREF, b.toString()).apply();
    }

    static String clean(String s) { return s.replace('\n', ' ').replace('\t', ' ').trim(); }

    /** done, or open again */
    static void toggle(Context c, int index) {
        ArrayList<String[]> G = all(c);
        if (index < 0 || index >= G.size()) return;
        G.get(index)[0] = "1".equals(G.get(index)[0]) ? "0" : "1";
        Doing.ticked(c, G.get(index)[2], "1".equals(G.get(index)[0]));
        save(c, G);
    }

    /** a new task, no deadline, at the top */
    static void add(Context c, String text) { add(c, text, 0); }

    /** a new task with an optional deadline (ms, 0 for none), at the top */
    static void add(Context c, String text, long due) {
        String t = clean(text);
        if (t.isEmpty()) return;
        ArrayList<String[]> G = all(c);
        G.add(0, new String[]{"0", String.valueOf(Math.max(0L, due)), t});
        save(c, G);
    }

    /** pushes an open task's deadline to newDue (first matching title) */
    static boolean defer(Context c, String title, long newDue) {
        String want = clean(title == null ? "" : title);
        if (want.isEmpty()) return false;
        ArrayList<String[]> G = all(c);
        for (String[] g : G) {
            if (!"1".equals(g[0]) && clean(g[2]).equalsIgnoreCase(want)) {
                g[1] = String.valueOf(Math.max(0L, newDue));
                Prefs.of(c).edit().putString("tkMoved", Answers.moved(Prefs.str(c, "tkMoved", ""), clean(g[2]), Days.day(System.currentTimeMillis()))).apply();       // what slips (Figure)
                save(c, G);
                return true;
            }
        }
        return false;
    }

    /** the open tasks' texts */
    static ArrayList<String> open(Context c) {
        ArrayList<String> L = new ArrayList<String>();
        for (String[] g : all(c)) if (!"1".equals(g[0]) && !g[2].trim().isEmpty()) L.add(g[2].trim());
        return L;
    }

    /** Once: the open items of the checklist tiles the pivots kept (prefs msTiles*, msPv_*: "kind,size,key" tiles split by
     *  ';', stacked ones after '^'; a checklist is kind 74 with its items URL-encoded in the key as "done|text" lines)
     *  join the tasks, so nothing open is lost now that the pivots are gone. */
    static void migrate(Context c) {
        SharedPreferences p = Prefs.of(c);
        if (p.getBoolean("tasksMigrated", false)) return;
        ArrayList<String> open = new ArrayList<String>();
        for (Map.Entry<String, ?> e : p.getAll().entrySet()) {
            if (!(e.getValue() instanceof String) || !(e.getKey().startsWith("msTiles") || e.getKey().startsWith("msPv_"))) continue;
            for (String tile : ((String) e.getValue()).split("[;^]")) {
                String[] f = tile.split(",", 3);
                if (f.length < 3 || !f[0].equals(String.valueOf(MetroStart.K_CHECK))) continue;
                for (String ln : MetroStart.dec(f[2]).split("\n")) {
                    String[] x = ln.split("\\|", 2);
                    if (x.length == 2 && !"1".equals(x[0]) && !clean(x[1]).isEmpty() && !open.contains(clean(x[1]))) open.add(clean(x[1]));
                }
            }
        }
        StringBuilder b = new StringBuilder(p.getString(PREF, ""));
        for (String t : open) { if (b.length() > 0) b.append('\n'); b.append("0\t0\t").append(t); }
        p.edit().putString(PREF, b.toString()).putBoolean("tasksMigrated", true).apply();
    }
}
