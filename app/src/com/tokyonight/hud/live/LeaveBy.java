package com.tokyonight.hud.live;

import android.content.Context;

import java.util.ArrayList;
import java.util.Locale;

/**
 * "Leave in 6 min": a notification before you have to walk to the stop, for the next connection to your destination (the
 * departures Transit shows once TransitDest has a destination). It is sent once per departure, only at home or at work,
 * from the minute pull-down service; the leave time is the departure minus the walk to the stop and a minute to spare.
 * pick() and body() are pure.
 */
final class LeaveBy {
    private LeaveBy() { }

    static final int SPARE_MIN = 1, AHEAD_MIN = 10;

    /** the first departure to leave for: its leave time (at - walk - spare) is not past by more than half a minute, and is at most
     *  AHEAD_MIN away; -1 when none, or when it was sent already. ats: departure times in ms; sent: the ones notified before */
    static int pick(long now, long[] ats, int walkMin, long[] sent) {
        for (int i = 0; i < ats.length; i++) {
            long leave = ats[i] - (walkMin + SPARE_MIN) * 60000L;
            if (leave < now - 30000L) continue;                         // missed: look at the next one
            if (leave > now + AHEAD_MIN * 60000L) return -1;            // not yet (the list is in time order)
            for (long s : sent) if (s == ats[i]) return -1;             // told already
            return i;
        }
        return -1;
    }

    static String title(long now, long at, int walkMin) {
        long m = Math.max(0, Math.round(((at - (walkMin + SPARE_MIN) * 60000L) - now) / 60000.0));
        return m == 0 ? "Leave now" : "Leave in " + m + " min";
    }

    static String body(String line, String dest, String stop, int walkMin, String arrival) {
        return ((line == null ? "" : line) + " " + (dest == null ? "" : "to " + dest)).trim() + (stop == null || stop.isEmpty() ? "" : " from " + stop)
                + " (" + walkMin + " min on foot" + (Pace.own() ? ", 9 of your walks in 10 are no slower" : "") + ")" + (arrival == null || arrival.isEmpty() ? "" : ", arrives " + arrival.toLowerCase(Locale.ROOT).replaceFirst("^[a-zäöü ]*?(?=\\d)", ""));
    }

    /** each minute: keep the departures fresh at home and at work while there is a destination, and tell once when it is time */
    static void tick(Context c) {
        if (c == null || !Prefs.of(c).getBoolean("lbOn", true)) return;
        String at = Places.nowAt;
        if (!"home".equals(at) && !"work".equals(at)) return;
        if (TransitDest.wanted(c).isEmpty()) return;
        if (!Double.isNaN(Transit.atLat) && System.currentTimeMillis() - Transit.fetchedAt > 90000L) Transit.near(Transit.atLat, Transit.atLon);
        ArrayList<Transit.Dep> D = Transit.deps;
        if (D == null || D.isEmpty() || Transit.stop == null || System.currentTimeMillis() - Transit.fetchedAt > 5 * 60000L) return;
        int walk = Pace.late(Transit.stopM);                          // the pace nine walks in ten reach
        long[] ats = new long[D.size()];
        for (int i = 0; i < ats.length; i++) ats[i] = D.get(i).at;
        String sentS = Prefs.of(c).getString("lbSent", "");
        ArrayList<Long> sent = new ArrayList<Long>();
        for (String s : sentS.split(",")) { try { if (!s.isEmpty()) sent.add(Long.parseLong(s)); } catch (NumberFormatException ignored) { sent.size(); } }
        long[] sa = new long[sent.size()];
        for (int i = 0; i < sa.length; i++) sa[i] = sent.get(i);
        long now = System.currentTimeMillis();
        int k = pick(now, ats, walk, sa);
        if (k < 0) return;
        Transit.Dep d = D.get(k);
        sent.add(d.at);
        StringBuilder b = new StringBuilder();
        for (int i = Math.max(0, sent.size() - 8); i < sent.size(); i++) { if (b.length() > 0) b.append(','); b.append(sent.get(i)); }
        Prefs.of(c).edit().putString("lbSent", b.toString()).apply();
        MetroFx.pattern(c, MetroFx.LEAVE);
        Alerts.notify(c, 7402, title(now, d.at, walk), body(d.line, d.dest, Transit.stop, walk, Transit.arrival(d)));
    }
}
