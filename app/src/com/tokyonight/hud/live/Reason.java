package com.tokyonight.hud.live;

import android.content.Context;

import java.util.ArrayList;

/**
 * Why the phone was picked up: what you do first after unlocking, learnt by what could be seen beforehand (a new message, a stop nearby, the
 * first look of the day, the place and the part of the day). The lock then leads with the row that answers it: who wrote, the departures or
 * the next event. Until twenty unlocks are known a plain rule stands in: a stop, then a message, then the morning. Pref rsLog, the last 300.
 * lead is pure (ReasonTest).
 */
final class Reason {
    private Reason() { }
    static final int CHAT = 0, WAY = 1, DAY = 2, OTHER = 3, LEAST = 20; static final String[] ROW = {"chats", "transit", "next", null}; private static final long M = 60000L;

    static final class Sign { boolean message, stop, first; String spot = ""; }
    private static String[] keys(Sign s) { String m = s.message ? "m" : "-", t = s.stop ? "t" : "-", f = s.first ? "f" : "-"; return new String[]{"*", m + t, m + t + f, m + t + f + s.spot}; }

    static ArrayList<Object[]> list(String text) {
        ArrayList<Object[]> R = new ArrayList<Object[]>();
        for (String l : text.split("\n")) { String[] f = l.split("\\|", -1); if (f.length != 3 || f[0].length() != 3) continue; Sign s = new Sign(); s.message = f[0].charAt(0) == 'm'; s.stop = f[0].charAt(1) == 't'; s.first = f[0].charAt(2) == 'f'; s.spot = f[1]; R.add(new Object[]{s, Integer.parseInt(f[2])}); }
        return R;
    }
    static String line(Sign s, int what) { return (s.message ? "m" : "-") + (s.stop ? "t" : "-") + (s.first ? "f" : "-") + "|" + s.spot.replace('|', ' ').replace('\n', ' ') + "|" + what; }

    /** what leads the lock, OTHER: nothing in particular */
    static int lead(ArrayList<Object[]> known, Sign s) {
        if (known.size() < LEAST) return s.stop ? WAY : s.message ? CHAT : s.first ? DAY : OTHER;
        Chance.Table t = new Chance.Table(); int n = known.size();
        for (int i = 0; i < n; i++) t.learn(keys((Sign) known.get(i)[0]), (Integer) known.get(i)[1], Math.pow(0.5, (n - 1 - i) / 120.0));
        double[] p = t.p(keys(s), 4); int b = CHAT;
        for (int i = 1; i < OTHER; i++) if (p[i] > p[b]) b = i;
        return p[b] >= 0.4 ? b : OTHER;
    }

    // ---------------------------------------------------------------- on the phone

    private static volatile Sign seen; private static volatile long day;

    static boolean on(Context c) { return Prefs.of(c).getBoolean("lkLead", true) && Adapt.on(c); }

    private static Sign sign(Context c) {
        Sign s = new Sign(); long now = System.currentTimeMillis();
        for (int i = 0; i < Link.nKey.length && i < Link.nWhen.length && i < Link.nReply.length; i++) s.message |= Link.nReply[i] && now - Link.nWhen[i] < 15 * M;
        s.stop = Places.nowAt == null && Transit.stop != null && Transit.stopM < 150 && now - Transit.fetchedAt < 10 * M;
        s.first = day != Spend.dayStart(now) && Usual.minute(now) >= 240 && Usual.minute(now) < 720;
        s.spot = Morph.ctx(c, HudBus.data)[2];
        return s;
    }
    /** the row that leads the lock now, or null */
    static String row(Context c) { if (!on(c)) return null; Sign s = sign(c); seen = s; return ROW[lead(list(Prefs.str(c, "rsLog", "")), s)]; }

    /** unlocked: what the lock could see is kept until it is known what you did */
    static void unlocked(Context c) { if (seen == null) seen = sign(c); day = Spend.dayStart(System.currentTimeMillis()); }

    private static int kind(Context c, String pkg) { String p = pkg.toLowerCase(java.util.Locale.ROOT); if (p.contains("calendar")) return DAY; int g = AppGroups.pkg(c, pkg, null); return g == AppGroups.SOCIAL ? CHAT : g == AppGroups.MAPS ? WAY : OTHER; }
    /** the screen went off: the first app opened within a minute of the unlock was the reason */
    static void ended(final Context c, final long from) {
        final Sign s = seen; seen = null;
        if (from <= 0 || s == null || !on(c)) return;
        Bg.run(new Runnable() { public void run() {
            int what = OTHER; long now = System.currentTimeMillis();
            for (Trace.Use u : Trace.uses(c, from - 1000, Math.min(now, from + M))) { what = kind(c, u.pkg); break; }
            String[] L = Prefs.str(c, "rsLog", "").split("\n"); StringBuilder b = new StringBuilder();
            for (int i = Math.max(0, L.length - 299); i < L.length; i++) if (!L[i].isEmpty()) b.append(L[i]).append('\n');
            Prefs.of(c).edit().putString("rsLog", b.append(line(s, what)).append('\n').toString()).apply();
        } });
    }
}
