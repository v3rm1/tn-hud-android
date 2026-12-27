package com.tokyonight.hud.live;

import android.content.Context;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * What pulled you in: every long scroll of the last week traced back to its start. A scroll is one stretch of apps without the screen
 * going off, ten minutes or more of it in the feeds; its start is the notification of the first app that came within the ten minutes
 * before, or you, when there was none. On Sunday evening a row names what started most of them, with "hold until 18:00" (Holds). From
 * Android's usage record and the notification history; nothing new is kept. chains, causes and say are pure (HindsightTest).
 */
final class Pulled {
    private Pulled() { }
    static final long M = Trace.M, GAP = M, FEED = 10 * M, SOON = 10 * M;

    /** a notification: when, the app's name, who it is from */
    static final class Note { long at; String app, who; Note(long at, String app, String who) { this.at = at; this.app = app; this.who = who; } }

    /** one long scroll; app and who: what started it (null: you did) */
    static final class Pull { long at, end, feed; ArrayList<String> way = new ArrayList<String>(); String app, who; long after; }

    // ---------------------------------------------------------------- pure

    /** uses: apps by name in order; feeds: which of them are feeds */
    static ArrayList<Pull> chains(List<Trace.Use> uses, List<Note> notes, Collection<String> feeds) {
        ArrayList<Pull> R = new ArrayList<Pull>();
        Pull p = null;
        for (Trace.Use u : uses) {
            if (p != null && u.at - p.end > GAP) { end(p, notes, R); p = null; }
            if (p == null) { p = new Pull(); p.at = u.at; }
            p.end = u.end;
            if (feeds.contains(u.pkg)) p.feed += u.end - u.at;
            if (p.way.isEmpty() || !p.way.get(p.way.size() - 1).equals(u.pkg)) p.way.add(u.pkg);
        }
        if (p != null) end(p, notes, R);
        return R;
    }

    private static void end(Pull p, List<Note> notes, ArrayList<Pull> R) {
        if (p.feed < FEED) return;
        for (Note n : notes) if (n.at <= p.at + 5000 && p.at - n.at <= SOON && n.app.equalsIgnoreCase(p.way.get(0))) { p.app = n.app; p.who = n.who; p.after = p.at - n.at; }
        R.add(p);
    }

    /** {app, who, how many, minutes in the feeds after it}, what started most first; what you started yourself is left out */
    static ArrayList<Object[]> causes(List<Pull> L) {
        HashMap<String, Object[]> m = new HashMap<String, Object[]>();
        for (Pull p : L) {
            if (p.app == null) continue;
            String k = p.app + "\t" + p.who; Object[] o = m.get(k);
            if (o == null) m.put(k, o = new Object[]{p.app, p.who, 0, 0L});
            o[2] = (Integer) o[2] + 1;
            o[3] = (Long) o[3] + p.feed / M;
        }
        ArrayList<Object[]> R = new ArrayList<Object[]>(m.values());
        Collections.sort(R, new Comparator<Object[]>() { public int compare(Object[] a, Object[] b) { int d = (Integer) b[2] - (Integer) a[2]; return d != 0 ? d : Long.compare((Long) b[3], (Long) a[3]); } });
        return R;
    }

    static String name(String app, String who) { return who == null || who.isEmpty() || who.equalsIgnoreCase(app) ? app : who + " in " + app; }

    static String line(Pull p, Locale l) {
        StringBuilder b = new StringBuilder(new java.text.SimpleDateFormat("EEE HH:mm", l).format(new java.util.Date(p.at))).append("  ").append(p.app == null ? "you opened " + p.way.get(0) + " yourself" : name(p.app, p.who));
        for (int i = p.app == null ? 1 : 0, n = 0; i < p.way.size() && n < 3; i++) if (p.app == null || i > 0) { b.append(", then ").append(p.way.get(i)); n++; }
        return b.append(", ").append((p.end - p.at) / M).append(" min").toString();
    }

    static String say(List<Pull> L, Locale l) {
        if (L.isEmpty()) return "No long scroll in the last week: ten minutes or more in the feeds in one go.";
        int own = 0; long feed = 0;
        for (Pull p : L) { feed += p.feed / M; if (p.app == null) own++; }
        StringBuilder b = new StringBuilder(L.size() + (L.size() == 1 ? " long scroll" : " long scrolls") + " in a week, " + Depart.span(feed) + " in the feeds. ");
        b.append(own == 0 ? "A notification started each." : own == L.size() ? "You started them all yourself." : (L.size() - own) + " began with a notification, " + own + " you started yourself.");
        for (int i = L.size() - 1; i >= 0 && i >= L.size() - 4; i--) b.append('\n').append(line(L.get(i), l));
        ArrayList<Object[]> C = causes(L);
        if (!C.isEmpty() && (Integer) C.get(0)[2] > 1) b.append("\nMost often: ").append(name((String) C.get(0)[0], (String) C.get(0)[1])).append(", ").append(C.get(0)[2]).append(" times.");
        return b.toString();
    }

    static boolean asked(String line) { return line.trim().toLowerCase(Locale.ROOT).matches("what (?:pulled|sucked|drew|dragged) me in(?: today| this week)?\\??|what started (?:it|the scrolling|my scrolling)\\??|why (?:was|am) i (?:scrolling|on my phone)(?: so (?:long|much))?\\??"); }

    // ---------------------------------------------------------------- on the phone

    static ArrayList<Pull> week(Context c) {
        long now = System.currentTimeMillis(), a = now - 7 * Trace.D;
        HashMap<String, String> names = new HashMap<String, String>(); HashSet<String> feeds = new HashSet<String>();
        ArrayList<Trace.Use> U = Trace.uses(c, a, now);
        for (Trace.Use u : U) {
            String n = names.get(u.pkg);
            if (n == null) names.put(u.pkg, n = Trace.label(c, u.pkg));
            if (AppCap.isDefaultDoomscroll(u.pkg)) feeds.add(n);
            u.pkg = n;
        }
        ArrayList<Note> N = new ArrayList<Note>();
        for (String[] n : NoteLog.since(c, a)) N.add(new Note(Long.parseLong(n[0]), n[1], People.sender(n[2])));
        return chains(U, N, feeds);
    }

    static void run(final Context c, final Extra.Out o) {
        Trace.later(c, o, new Trace.Work() { public String run() {
            ArrayList<Pull> L = week(c); final ArrayList<Object[]> C = causes(L);
            if (!C.isEmpty() && (Integer) C.get(0)[2] > 1) {
                final String app = (String) C.get(0)[0], who = (String) C.get(0)[1];
                o.plate("HOLD " + name(app, who).toUpperCase(Locale.ROOT) + " UNTIL 18:00", new Runnable() { public void run() { Metro.toast(c, Holds.add(c, app, who, 18)); } });
            }
            return say(L, Locale.UK);
        } });
    }
}
