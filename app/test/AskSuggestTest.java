package com.tokyonight.hud.live;

import java.util.ArrayList;
import java.util.Calendar;

public class AskSuggestTest {
    static int fail;
    static void is(String what, Object got, Object want) { if (!String.valueOf(got).equals(String.valueOf(want))) { fail++; System.out.println("FAIL " + what + ": " + got + " (want " + want + ")"); } }

    static long at(int daysAgo, int hour, long base) {
        Calendar c = Calendar.getInstance(); c.setTimeInMillis(base); c.add(Calendar.DAY_OF_YEAR, -daysAgo); c.set(Calendar.HOUR_OF_DAY, hour); c.set(Calendar.MINUTE, 5);
        return c.getTimeInMillis();
    }

    public static void main(String[] a) {
        Calendar n = Calendar.getInstance(); n.set(2026, Calendar.DECEMBER, 23, 8, 10, 0);
        long now = n.getTimeInMillis();
        String log = "";
        for (int d = 1; d <= 5; d++) log = AskSuggest.add(log, "What's the weather today?", at(d, 8, now));
        for (int d = 1; d <= 3; d++) log = AskSuggest.add(log, "play something calm", at(d, 22, now));
        log = AskSuggest.add(log, "one off question", at(2, 8, now));
        log = AskSuggest.add(log, "/rag sources", at(1, 8, now));
        log = AskSuggest.add(log, "web python", at(1, 8, now));
        ArrayList<AskSuggest.Sug> r = AskSuggest.rank(log, "", now, 4);
        is("morning habit first", r.isEmpty() ? "" : r.get(0).q, "What's the weather today?");
        is("why says around now", r.isEmpty() ? "" : r.get(0).why.startsWith("AROUND NOW"), true);
        boolean calm = false, once = false, slash = false;
        for (AskSuggest.Sug s : r) { if (s.q.startsWith("play")) calm = true; if (s.q.startsWith("one off")) once = true; if (s.q.startsWith("/") || s.q.startsWith("web")) slash = true; }
        is("evening habit is below the morning one, not first", r.size() < 2 || !r.get(0).q.startsWith("play"), true);
        is("asked once is not offered", once, false);
        is("slash and web are not logged", slash, false);
        is("calm may follow", calm || r.size() == 1, true);
        long eve = at(0, 22, now);
        ArrayList<AskSuggest.Sug> e = AskSuggest.rank(log, "", eve, 4);
        is("evening: calm first", e.isEmpty() ? "" : e.get(0).q, "play something calm");
        String hid = AskSuggest.hide("", "What's the weather today?");
        ArrayList<AskSuggest.Sug> h = AskSuggest.rank(log, hid, now, 4);
        boolean wx = false; for (AskSuggest.Sug s : h) if (s.q.startsWith("What's")) wx = true;
        is("dismissed is gone", wx, false);
        is("same key, punctuation ignored", AskSuggest.key("  What's  the weather today?? "), "what's the weather today");
        String l2 = AskSuggest.add(log, "play something calm", now); String l3 = AskSuggest.add(l2, "Play something calm!", now + 3000);
        is("a repeat inside ten seconds is one", l3, l2);
        String big = ""; for (int i = 0; i < 400; i++) big = AskSuggest.add(big, "q number " + i, now - 1000000L + i * 20000L);
        is("log is capped", big.split("\n").length, AskSuggest.MAX_LINES);
        is("empty log", AskSuggest.rank("", "", now, 3).size(), 0);
        is("old habit fades", AskSuggest.rank(AskSuggest.add(AskSuggest.add("", "old thing here", at(300, 8, now)), "old thing here", at(299, 8, now)), "", now, 3).size(), 0);
        System.out.println(fail == 0 ? "AskSuggestTest ok" : fail + " failed");
        if (fail > 0) System.exit(1);
    }
}
