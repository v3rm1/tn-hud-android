package com.tokyonight.hud.live;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Days and plans, with no device: plan with (the range words, the slots, the message), the chronicle's day words,
 * sigils, year in pixels' shades and the focus log (streak, minutes per day). Run by test.sh. Exits 1 on any failure.
 */
public class DayTest {
    static int fails;

    static void check(String what, boolean ok, Object got) {
        System.out.println((ok ? "ok   " : "FAIL ") + what + (ok ? "" : "  got: " + got));
        if (!ok) fails++;
    }


    public static void main(String[] a) throws Exception {
        // ---- plan with: the range words, the slots, the message
        java.util.Calendar wed = java.util.Calendar.getInstance(); wed.set(2026, 11, 2, 10, 0, 0); wed.set(java.util.Calendar.MILLISECOND, 0);   // a Wednesday
        check("plan: saturday is 3 days on", java.util.Arrays.equals(Plan.range("saturday", wed), new int[]{3, 1}), java.util.Arrays.toString(Plan.range("saturday", wed)));
        check("plan: weekend from Wednesday", java.util.Arrays.equals(Plan.range("weekend", wed), new int[]{3, 2}), java.util.Arrays.toString(Plan.range("weekend", wed)));
        check("plan: next week starts Monday", java.util.Arrays.equals(Plan.range("next week", wed), new int[]{5, 7}), java.util.Arrays.toString(Plan.range("next week", wed)));
        check("plan: a surname is not a time", Plan.range("berg", wed) == null && Plan.range("", wed)[1] == 7, "");
        java.util.Calendar sat = (java.util.Calendar) wed.clone(); sat.add(java.util.Calendar.DAY_OF_YEAR, 3); sat.set(java.util.Calendar.HOUR_OF_DAY, 0);
        long s0 = sat.getTimeInMillis(), H = 3600000L;
        java.util.ArrayList<long[]> busy = new java.util.ArrayList<long[]>();
        busy.add(new long[]{s0 + 12 * H, s0 + 17 * H});                // Saturday 12-17 taken
        java.util.ArrayList<Long> ps = Plan.slots(busy, s0, s0 + 2 * 24 * H, wed.getTimeInMillis(), 8 * 60, 23 * 60, 3);
        boolean clear = ps.size() == 3;
        for (long t : ps) { if (t < s0 + 17 * H && t + 2 * H > s0 + 12 * H) clear = false; }
        check("plan: three slots around the busy afternoon", clear, ps.size());
        boolean apart = true; for (int i = 1; i < ps.size(); i++) if (ps.get(i) - ps.get(i - 1) < 3 * H) apart = false;
        check("plan: slots 3 h apart", apart, "");
        java.util.ArrayList<Long> one = new java.util.ArrayList<Long>(); one.add(s0 + 14 * H); one.add(s0 + 24 * H + 12 * H);
        check("plan: the message", "Free to meet? I could do Sat 14:00 or Sun 12:00.".equals(Plan.message(one, wed.getTimeInMillis())), Plan.message(one, wed.getTimeInMillis()));
        // ---- chronicle: day words
        int td = Days.of(wed);
        check("chronicle: yesterday", Chronicle.parseDay("yesterday", wed) == td - 1, Chronicle.parseDay("yesterday", wed));
        check("chronicle: 3 days ago", Chronicle.parseDay("3 days ago", wed) == td - 3, "");
        check("chronicle: 1 dec", Chronicle.parseDay("1 dec", wed) == td - 1, Chronicle.parseDay("1 dec", wed) - td);
        check("chronicle: 25 dec is last year's", Chronicle.parseDay("25 dec", wed) == td - 365 + 23, Chronicle.parseDay("25 dec", wed) - td);
        check("chronicle: no future, no nonsense", Chronicle.parseDay("2030-01-01", wed) == Integer.MIN_VALUE && Chronicle.parseDay("one", wed) == Integer.MIN_VALUE, "");
        // ---- wear, sigils, year in pixels
        boolean[][] sg = Sigil.rings("Anna Berg"), sg2 = Sigil.rings("anna berg ");
        boolean same = true; int lit0 = 0, lit1 = 0;
        for (int kk = 0; kk < 3; kk++) for (int ii = 0; ii < 12; ii++) if (sg[kk][ii] != sg2[kk][ii]) same = false;
        for (int ii = 0; ii < 12; ii++) { if (sg[0][ii]) lit0++; if (sg[1][ii]) lit1++; }
        check("sigil: the same for the same name, rings 4 to 9 lit", same && lit0 >= 4 && lit0 <= 9 && lit1 >= 4 && lit1 <= 9, lit0 + "/" + lit1);
        check("sigil: initials", "AB".equals(Sigil.initials("Anna Berg")) && "AL".equals(Sigil.initials("Anna Maria Lund")) && "O".equals(Sigil.initials("Ola")) && "".equals(Sigil.initials("+47")), Sigil.initials("Anna Maria Lund"));
        check("sigil: names, not numbers", Sigil.named("Anna") && !Sigil.named("+47 412 34 567") && !Sigil.named("private number"), "");
        float[] yv = new float[365]; for (int i = 0; i < 365; i++) yv[i] = i % 7 == 0 ? 0 : i % 10 + 1;
        float[] yq = YearAct.cuts(yv);
        check("year: five shades, low to high", YearAct.shade(1, yq) == 1 && YearAct.shade(10, yq) == 5 && yq[0] <= yq[3], java.util.Arrays.toString(yq));

        // ---- focus log
        java.util.HashMap<Integer, Long> fd = new java.util.HashMap<Integer, Long>();
        fd.put(100, 30L); fd.put(99, 50L); fd.put(98, 10L); fd.put(97, 40L);
        check("focus: streak up to today", FocusTimer.streak(fd, 100) == 2, FocusTimer.streak(fd, 100));
        check("focus: streak counts from yesterday when today has none yet", FocusTimer.streak(fd, 101) == 2, FocusTimer.streak(fd, 101));
        check("focus: no streak after a gap", FocusTimer.streak(fd, 103) == 0, FocusTimer.streak(fd, 103));
        java.util.ArrayList<long[]> fs = new java.util.ArrayList<long[]>();
        long d0 = Days.start(100) + 9 * 3600000L;
        fs.add(new long[]{d0, d0 + 25 * 60000L, 25, 0}); fs.add(new long[]{d0 + 3600000L, d0 + 3600000L + 50 * 60000L, 50, 2});
        check("focus: minutes per day", FocusTimer.perDay(fs).get(100) == 75L, FocusTimer.perDay(fs).get(100));
        check("focus: minutes are 5 to 180", FocusTimer.minutes("2") == 5 && FocusTimer.minutes("500") == 180 && FocusTimer.minutes("x") == 25, FocusTimer.minutes("2"));


        System.out.println(fails == 0 ? "all passed" : fails + " failed");
        if (fails > 0) System.exit(1);
    }
}
