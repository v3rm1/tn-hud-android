package com.tokyonight.hud.live;

import android.content.Context;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;
import java.util.Locale;

/**
 * A "when" rule run against the past before it is kept: how often its event happened in the last fourteen days, when last, and how
 * often in the middle of an event or at night. Places, the charger and Bluetooth come from a log the rules' own hook writes (pref
 * trPast); arrivals and departures from before that log from the replay, which looks every quarter of an hour; an app's openings from
 * Android's usage record, which goes back about a week. moves(), merge() and say() are pure (RehearseTest).
 */
final class Rehearse {
    private Rehearse() { }
    static final long M = 60000L, KEEP = 14L * 86400000L; private static final int MOST = 1500;

    /** something happened that a rule could wait for */
    static synchronized void note(Context c, String ev) {
        if (ev.startsWith("app") || ev.startsWith("ntfy:")) return;              // Android and Ntfy keep those
        long now = System.currentTimeMillis(); String[] L = Prefs.str(c, "trPast", "").split("\n"); StringBuilder b = new StringBuilder();
        for (int i = Math.max(0, L.length - MOST); i < L.length; i++) { int t = L[i].indexOf('\t'); if (t > 0 && now - Long.parseLong(L[i].substring(0, t)) < KEEP) b.append(L[i]).append('\n'); }
        Prefs.of(c).edit().putString("trPast", b.append(now).append('\t').append(ev.replace('\n', ' ')).append('\n').toString()).apply();
    }

    /** arrivals at or departures from a place, as the replay's lines tell them, before a time */
    static ArrayList<Long> moves(List<Replay.Ent> L, String event, long before) {
        ArrayList<Long> R = new ArrayList<Long>(); boolean in = event.startsWith("arrive:"); if (!in && !event.startsWith("leave:")) return R;
        String place = event.substring(event.indexOf(':') + 1), was = null;
        for (Replay.Ent e : L) {
            if (was != null && !was.equals(e.place) && e.at < before && place.equalsIgnoreCase(in ? e.place : was)) R.add(e.at);
            was = e.place;
        }
        return R;
    }

    /** in order, and once where it happened twice within a minute, as the rule would run */
    static ArrayList<Long> merge(List<Long> L) {
        ArrayList<Long> S = new ArrayList<Long>(L), R = new ArrayList<Long>(); java.util.Collections.sort(S);
        for (long t : S) if (R.isEmpty() || t - R.get(R.size() - 1) >= M) R.add(t);
        return R;
    }

    static final class Past { ArrayList<Long> at = new ArrayList<Long>(); int busy, night, days; }

    /** more than you may want: in the middle of an event, at night, or many times a day */
    static boolean odd(Past p) { return p.busy > 0 || p.night > 0 || p.days > 0 && p.at.size() > 6 * p.days; }

    static String say(Past p, Locale l) {
        if (p.at.isEmpty() && p.days < 2) return "There is no record of that yet; TN-HUD notes it from now on.";
        if (p.at.isEmpty()) return "That hasn't happened in the last " + p.days + " days, as far as TN-HUD has a record of it.";
        java.text.SimpleDateFormat f = new java.text.SimpleDateFormat("EEE HH:mm", l); StringBuilder b = new StringBuilder("In the last " + (p.days < 2 ? "day" : p.days + " days") + " it would have run " + times(p.at.size()) + ", last ");
        for (int i = p.at.size() - 1, n = 0; i >= 0 && n < 3; i--, n++) b.append(n == 0 ? "" : ", ").append(f.format(new java.util.Date(p.at.get(i))));
        b.append('.');
        if (p.busy > 0) b.append(' ').append(first(times(p.busy))).append(" in the middle of an event.");
        if (p.night > 0) b.append(' ').append(first(times(p.night))).append(" between 23:00 and 7:00.");
        return b.toString();
    }
    private static String times(int n) { return n == 1 ? "once" : n == 2 ? "twice" : n + " times"; }
    private static String first(String s) { return Character.toUpperCase(s.charAt(0)) + s.substring(1); }

    // ---------------------------------------------------------------- on the phone

    /** what a rule's event did in the past; blocking */
    static Past past(Context c, String event) {
        long now = System.currentTimeMillis(), first = now; ArrayList<Long> L = new ArrayList<Long>(); Past p = new Past();
        if (event.startsWith("app:") || event.startsWith("appoff:")) { first = now - 7 * 86400000L; L.addAll(opened(c, event, first, now)); }
        else if (event.startsWith("ntfy:")) for (Ntfy.Msg m : Ntfy.log(Prefs.str(c, "nfLog", ""), now)) { first = Math.min(first, m.at); if (Trigger.matches(event, Ntfy.event(m))) L.add(m.at); }
        else if (event.startsWith("walked:") || event.startsWith("ran:")) for (Tracker.Track t : Tracker.tracks(c)) {
            first = Math.min(first, t.start);
            if (now - t.end < KEEP && Trigger.matches(event, Tracker.event(t))) L.add(t.end);
        }
        else {
            long logged = now;
            for (String l : Prefs.str(c, "trPast", "").split("\n")) {
                int t = l.indexOf('\t'); if (t <= 0) continue;
                long at = Long.parseLong(l.substring(0, t)); logged = Math.min(logged, at); if (Trigger.matches(event, l.substring(t + 1))) L.add(at);
            }
            first = logged;
            if (event.startsWith("arrive:") || event.startsWith("leave:")) { ArrayList<Replay.Ent> R = Replay.parse(Replay.read(c)); if (!R.isEmpty()) first = Math.min(first, R.get(0).at); L.addAll(moves(R, event, logged)); }
        }
        p.at = merge(L); p.days = (int) Math.min(14, (now - first + 43200000L) / 86400000L);
        int day = -1; ArrayList<HomeData.Item> ev = null; Calendar k = Calendar.getInstance();
        if (!event.startsWith("bed:")) for (long t : p.at) {                     // a night is told in the morning, at whatever hour that is
            if (Days.day(t) != day) { day = Days.day(t); ev = HomeData.eventsOn(c, Days.start(day)); }
            for (HomeData.Item e : ev) if (!e.allDay && t > e.at && t < e.end) { p.busy++; break; }
            k.setTimeInMillis(t); int h = k.get(Calendar.HOUR_OF_DAY); if (h >= 23 || h < 7) p.night++;
        }
        return p;
    }

    private static ArrayList<Long> opened(Context c, String event, long from, long to) {
        ArrayList<Long> R = new ArrayList<Long>(); String pkg = event.substring(event.indexOf(':') + 1), top = ""; boolean in = event.startsWith("app:");
        android.app.usage.UsageStatsManager um = (android.app.usage.UsageStatsManager) c.getSystemService(Context.USAGE_STATS_SERVICE);
        android.app.usage.UsageEvents ev = um == null ? null : um.queryEvents(from, to); if (ev == null) return R;
        android.app.usage.UsageEvents.Event e = new android.app.usage.UsageEvents.Event();
        while (ev.hasNextEvent()) {
            ev.getNextEvent(e); if (e.getEventType() != android.app.usage.UsageEvents.Event.MOVE_TO_FOREGROUND) continue;
            String pk = e.getPackageName().toLowerCase(Locale.ROOT); if (pk.equals(top)) continue;
            if (pkg.equals(in ? pk : top)) R.add(e.getTimeStamp());
            top = pk;
        }
        return R;
    }

    /** the answer for rule n of the list, or why there is none */
    static String of(Context c, int n) {
        ArrayList<String[]> L = Trigger.rules(c); if (n < 1 || n > L.size()) return "There is no trigger " + n + ".";
        String ev = L.get(n - 1)[0]; return first(Trigger.when(ev)) + ", " + Trigger.title(c, L.get(n - 1)[1]) + ". " + (Foresee.is(ev) ? Foresee.today(c, ev) + " " : "") + say(past(c, ev), Locale.UK);
    }
}
