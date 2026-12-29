package com.tokyonight.hud.live;

import android.content.Context;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;

/**
 * Round and round: a loop is five openings or more, each short and soon after the last, among two or three apps that are all feeds, chats,
 * videos or games. When you open one more of them and have been in such loops before, it takes a second longer and says what usually ended
 * them (pref rutOn). Only apps opened from TN-HUD can wait. loop and exit are pure (RutTest).
 */
final class Rut {
    private Rut() { }
    static final int LONG = 5; private static final long NEAR = 5 * 60000L, BRIEF = 4 * 60000L;

    static boolean kind(int group) { return group == AppGroups.SOCIAL || group == AppGroups.NEWS || group == AppGroups.MEDIA || group == AppGroups.GAMES; }

    /** the apps of the loop that the opening before index n ends, or null */
    static HashSet<String> loop(List<Forecast.Open> L, int n) {
        HashSet<String> S = new HashSet<String>(); int k = 0;
        for (int i = n - 1; i >= 0; i--) {
            Forecast.Open o = L.get(i);
            if (!kind(o.group) || o.end - o.at > BRIEF || i < n - 1 && L.get(i + 1).at - o.end > NEAR) break;
            if (!S.contains(o.pkg) && S.size() == 3) break;
            S.add(o.pkg);
            k++;
        }
        return k >= LONG && S.size() >= 2 && k >= 2 * S.size() ? S : null;
    }

    /** {how many loops there were, the app that ended most of them or null: the phone was put down} */
    static Object[] exit(List<Forecast.Open> L) {
        HashMap<String, Integer> n = new HashMap<String, Integer>(); int loops = 0;
        for (int i = LONG; i <= L.size(); i++) {
            HashSet<String> S = loop(L, i);
            if (S == null || i < L.size() && S.contains(L.get(i).pkg) && L.get(i).at - L.get(i - 1).end <= NEAR) continue;      // none, or it goes on
            loops++;
            if (i == L.size() || L.get(i).at - L.get(i - 1).end > NEAR) add(n, "");
            else if (!kind(L.get(i).group)) add(n, L.get(i).pkg);
        }
        String b = null;
        for (String k : n.keySet()) if (b == null || n.get(k) > n.get(b)) b = k;
        return new Object[]{loops, b == null || b.isEmpty() ? null : b};
    }
    private static void add(HashMap<String, Integer> n, String k) { Integer v = n.get(k); n.put(k, v == null ? 1 : v + 1); }

    // ---------------------------------------------------------------- on the phone

    /** what to say before one more round, or null */
    static String round(Context c, String pkg) {
        Forecast.Model m = Forecast.model;
        if (m == null || !Prefs.of(c).getBoolean("rutOn", true) || !kind(AppGroups.pkg(c, pkg, null))) return null;
        long now = System.currentTimeMillis(); ArrayList<Forecast.Open> L = new ArrayList<Forecast.Open>();
        for (Trace.Use u : Trace.uses(c, now - 45 * 60000L, now)) L.add(new Forecast.Open(u.at, u.end, u.pkg, "", AppGroups.pkg(c, u.pkg, null)));
        HashSet<String> S = loop(L, L.size());
        if (S == null || !S.contains(pkg) || now - L.get(L.size() - 1).end > NEAR) return null;
        Object[] x = exit(m.opens);
        if ((Integer) x[0] < 3) return null;
        return "Round and round. What usually ends it: " + (x[1] == null ? "putting the phone down" : Trace.label(c, (String) x[1])) + ".";
    }
}
