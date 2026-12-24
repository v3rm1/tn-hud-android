package com.tokyonight.hud.live;

import java.util.ArrayList;
import java.util.Calendar;

/** Replay (log, when, recall) and Threads (tokens, match, summary) */
public class ReplayTest {
    static int fail;
    static void is(String what, Object got, Object want) { if (!String.valueOf(got).equals(String.valueOf(want))) { fail++; System.out.println("FAIL " + what + ": " + got + " (want " + want + ")"); } }
    public static void main(String[] a) {
        Calendar k = Calendar.getInstance(); k.set(2026, 11, 24, 12, 0, 0); k.set(Calendar.MILLISECOND, 0);   // Thursday 24 Dec 2026
        long now = k.getTimeInMillis();
        k.set(Calendar.HOUR_OF_DAY, 0); k.set(Calendar.MINUTE, 0); long today = k.getTimeInMillis();
        long[] w = Replay.when("what was I doing tuesday around 3", now);
        is("tuesday", w == null ? "null" : (today - w[0]) / 86400000L + " days back, minute " + w[1], "2 days back, minute 900");
        w = Replay.when("what did I do yesterday", now);
        is("yesterday", w == null ? "null" : (today - w[0]) / 86400000L + " " + w[1], "1 -1");
        w = Replay.when("where was I yesterday evening?", now);
        is("evening", w == null ? "null" : w[1], "1140");
        w = Replay.when("what was I doing today at 9am", now);
        is("9am", w == null ? "null" : w[1], "540");
        w = Replay.when("what was I doing thursday at 8", now);
        is("same weekday is today", w == null ? "null" : (today - w[0]) / 86400000L + " " + w[1], "0 480");
        is("not a question", Replay.when("what is the weather", now), "null");
        is("no day", Replay.when("what was I doing", now), "null");
        // log
        String log = Replay.line(today - 86400000L + 9 * 3600000L, "work", "maps", "") + "\n" + Replay.line(today - 86400000L + 9 * 3600000L + 900000L, "work", "maps", "") + "\n" + Replay.line(today - 86400000L + 12 * 3600000L, "home", "", "Song");
        ArrayList<String> D = Replay.day(log, today - 86400000L);
        is("two stretches", D.size(), 2);
        is("first", D.get(0), "09:00\u201309:15 work \u00b7 maps");
        is("second", D.get(1), "12:00 home");
        Replay.Ent e = Replay.near(log, today - 86400000L + 12 * 3600000L + 600000L);
        is("near", e == null ? "null" : Replay.describe(e), "12:00 at home \u00b7 \u266a Song");
        is("too far", Replay.near(log, today - 86400000L + 15 * 3600000L), "null");
        String big = ""; for (int i = 0; i < 3; i++) big = Replay.append(big, Replay.line(now - (20 + i) * 86400000L, "x", "", ""), now - 25 * 86400000L);
        is("old lines dropped", Replay.append(big, Replay.line(now, "y", "", ""), now).split("\n").length, 1);
        // recall
        is("recall", Replay.recall("Where did I see the invoice?"), "invoice");
        is("recall read", Replay.recall("where did I read that article about bikes"), "article about bikes");
        is("not recall", Replay.recall("where is the invoice"), "null");
        // threads
        is("tokens", Threads.tokens("Flat viewing with Anna").size(), 3);
        ArrayList<Threads.Piece> P = new ArrayList<Threads.Piece>();
        P.add(new Threads.Piece("message", "Anna: see you at the flat on Friday"));
        P.add(new Threads.Piece("task", "bring flat application documents"));
        P.add(new Threads.Piece("message", "Bob: lunch?"));
        ArrayList<Threads.Piece> m = Threads.match("Flat viewing", P);
        is("two match", m.size(), 2);
        is("two kinds", Threads.kinds(m), 2);
        is("summary", Threads.summary(m), "1 message \u00b7 1 task");
        is("filler topic matches nothing", Threads.match("Meeting", P).size(), 0);
        is("in 8", Threads.in(now + 8 * 60000L + 5000, now), "in 8 min");
        is("in 3 h", Threads.in(now + 180 * 60000L, now), "in 3 h");
        is("now", Threads.in(now, now), "now");
        // usual app and hand-off
        Calendar u = Calendar.getInstance(); u.set(2026, 11, 24, 8, 30, 0);                 // Thursday 08:30
        long un = u.getTimeInMillis();
        ArrayList<Object[]> L = new ArrayList<Object[]>();
        for (int d = 1; d <= 4; d++) L.add(new Object[]{"maps", un - d * 86400000L + 10 * 60000L});      // thursday-ish weekdays (Wed, Tue, Mon, Sun is a weekend)
        L.add(new Object[]{"mail", un - 86400000L});
        L.add(new Object[]{"mail", un - 2 * 86400000L});
        L.add(new Object[]{"news", un - 86400000L + 5 * 3600000L});
        L.add(new Object[]{"maps", un + 30 * 60000L});                                    // today does not count
        is("usual weekday app", Usual.rank(L, un, 45, 3), "maps");                           // Wed, Tue, Mon within 45 minutes; Sun is a weekend
        is("not enough days", Usual.rank(L, un, 45, 4), "null");
        is("outside the window", Usual.rank(L, un + 3 * 3600000L, 45, 3), "null");
        is("hand-off clipboard", Handoff.parse("send this to my pc"), "");
        is("hand-off link", Handoff.parse("Send https://example.com/A to my laptop."), "https://example.com/A");
        is("hand-off note", Handoff.parse("note to pc: buy a cable"), "buy a cable");
        is("hand-off none", Handoff.parse("send a message to Anna"), "null");
        is("hand-off line", Handoff.line("2026-12-24 08:30", "a\nb"), "- 2026-12-24 08:30 a b");
        System.out.println(fail == 0 ? "ReplayTest ok" : "ReplayTest " + fail + " failed");
        if (fail > 0) System.exit(1);
    }
}
