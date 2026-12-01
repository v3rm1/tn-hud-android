package com.tokyonight.hud.live;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * The debloat list (assets/debloat.txt, shared with scripts/debloat.sh): packages kept switched off for user 0.
 * Checked through Shizuku, since TN-HUD can't see every package by itself. After a One UI update (the build fingerprint
 * changes) anything on the list that came back on is switched off again, as long as the list was in use before
 * (pref dbOn: most of it was off at the last check; "Restore all" clears it).
 */
final class Debloat {
    static List<String> list(Context c) {
        List<String> out = new ArrayList<String>();
        try {
            java.io.BufferedReader r = new java.io.BufferedReader(new java.io.InputStreamReader(c.getAssets().open("debloat.txt"), "UTF-8"));
            for (String l; (l = r.readLine()) != null; ) {
                int h = l.indexOf('#');
                String p = (h >= 0 ? l.substring(0, h) : l).trim();
                if (!p.isEmpty()) out.add(p);
            }
            r.close();
        } catch (Throwable ignored) { }
        return out;
    }

    static Set<String> pm(String flags) {
        Set<String> s = new HashSet<String>();
        String o = Priv.run("pm list packages " + flags + " --user 0");
        if (o == null) return null;
        for (String l : o.split("\n")) { l = l.trim(); if (l.startsWith("package:")) s.add(l.substring(8)); }
        return s;
    }

    /** {off, on, absent} lists for the debloat list; null without Shizuku. Blocking: off the main thread. */
    static List<List<String>> state(Context c) {
        if (!Priv.ready()) return null;
        Set<String> all = pm(""), off = pm("-d");
        if (all == null || off == null) return null;
        List<List<String>> out = new ArrayList<List<String>>();
        for (int i = 0; i < 3; i++) out.add(new ArrayList<String>());
        for (String p : list(c)) out.get(!all.contains(p) ? 2 : off.contains(p) ? 0 : 1).add(p);
        SharedPreferences sp = c.getSharedPreferences("hud", Context.MODE_PRIVATE);
        int listed = out.get(0).size() + out.get(1).size();
        if (listed > 0 && out.get(0).size() * 2 >= listed && !sp.getBoolean("dbOn", false)) sp.edit().putBoolean("dbOn", true).apply();
        return out;
    }

    /** switch off whatever on the list is on; how many were. Blocking. */
    static int reapply(Context c) {
        List<List<String>> s = state(c);
        if (s == null) return -1;
        for (String p : s.get(1)) Priv.run("pm disable-user --user 0 " + p);
        c.getSharedPreferences("hud", Context.MODE_PRIVATE).edit().putBoolean("dbOn", true).apply();
        return s.get(1).size();
    }

    /** everything on the list back on. Blocking. */
    static void restore(Context c) {
        if (!Priv.ready()) return;
        for (String p : list(c)) Priv.run("pm enable --user 0 " + p);
        c.getSharedPreferences("hud", Context.MODE_PRIVATE).edit().putBoolean("dbOn", false).apply();
    }

    /** on screen-on: once per new build, put the list back if an update switched any of it on */
    static void afterUpdate(final Context c) {
        final SharedPreferences sp = c.getSharedPreferences("hud", Context.MODE_PRIVATE);
        final String fp = android.os.Build.FINGERPRINT;
        if (fp.equals(sp.getString("dbFp", null)) || !Priv.ready()) return;
        new Thread(new Runnable() { public void run() {
            boolean first = sp.getString("dbFp", null) == null;
            if (!first && sp.getBoolean("dbOn", false)) reapply(c); else state(c);
            sp.edit().putString("dbFp", fp).apply();
        } }).start();
    }
}
