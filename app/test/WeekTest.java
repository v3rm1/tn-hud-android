package com.tokyonight.hud.live;

import java.util.*;

/** The week and what may go wrong in it: Solve, Best, Spare, Warn, Month and the figures of the week. Run by test.sh. Exits 1 on any failure. */
public class WeekTest {
    static int fails; static final long M = 60000L, H = 3600000L;
    static void is(String what, Object got, Object want) { boolean ok = String.valueOf(got).equals(String.valueOf(want)); System.out.println((ok ? "ok   " : "FAIL ") + what + (ok ? "" : "  got: " + got + "  want: " + want)); if (!ok) fails++; }
    static long at(int d, int m) { return AheadTest.at(d, m); }
    static final Solve.Suits EVEN = new Solve.Suits() { public double at(Solve.Task t, long mid) { return 1; } };
    static Solve.Task task(String n, int min, long by) { return new Solve.Task(n, min * M, by); }
    static String laid(List<Solve.Task> L) { StringBuilder b = new StringBuilder(); for (Solve.Task t : L) b.append(b.length() == 0 ? "" : ", ").append(t.name).append(' ').append(t.at == 0 ? t.why : Day.hm(t.at) + "/" + (t.at - at(0, 0)) / 86400000L); return b.toString(); }
    static Odds.Day day(long now, long[] a, long[] e, int[] way) { Odds.Day d = new Odds.Day(); d.now = now; d.at = a; d.end = e; d.way = way; d.over = new int[a.length][]; d.slips = new int[a.length][]; d.spread = new double[]{0.9, 1, 1.1, 1.3}; d.seed = 5; d.id = new long[a.length]; for (int i = 0; i < a.length; i++) d.id[i] = i + 1; return d; }

    public static void main(String[] x) {
        long[] days = {at(0, 0), at(1, 0), at(2, 0)};
        List<long[]> free = Arrays.asList(new long[]{at(0, 600), at(0, 660)}, new long[]{at(1, 600), at(1, 720)});
        List<Solve.Task> L = Arrays.asList(task("late", 60, 0), task("soon", 60, at(0, 720))); Solve.lay(L, free, days, EVEN); is("the one due first gets the first place", laid(L), "late 10:00/1, soon 10:00/0");
        L = Arrays.asList(task("a", 60, at(0, 700)), task("b", 60, at(0, 720))); Solve.lay(L, free, days, EVEN); is("two for one place: one gives way, and why", laid(L), "a 10:00/0, b the days before it are full");
        L = Arrays.asList(task("long", 90, at(0, 700))); Solve.lay(L, free, days, EVEN); is("no stretch long enough", laid(L), "long no free stretch of 1 h 30 before it is due");
        Solve.Suits early = new Solve.Suits() { public double at(Solve.Task t, long mid) { return t.name.equals("x") && mid < WeekTest.at(1, 0) ? 5 : 1; } };
        L = Arrays.asList(task("x", 30, at(1, 700)), task("y", 60, at(1, 710))); Solve.lay(L, Arrays.asList(new long[]{at(0, 600), at(0, 630)}, new long[]{at(1, 600), at(1, 660)}), days, early); is("each where it can be", laid(L), "x 10:00/0, y 10:00/1");
        ArrayList<Solve.Task> many = new ArrayList<Solve.Task>(); for (int i = 0; i < 5; i++) many.add(task("t" + i, 60, 0)); Solve.lay(many, Arrays.asList(new long[]{at(0, 480), at(0, 1320)}, new long[]{at(1, 480), at(1, 1320)}), days, EVEN); int first = 0; for (Solve.Task t : many) if (t.at > 0 && t.at < at(1, 0)) first++; is("three hours a day at most", first + " " + Solve.placed(many).size(), "3 5");
        boolean clash = false; for (Solve.Task p : many) for (Solve.Task q : many) clash |= p != q && p.at < q.at + q.len && q.at < p.at + p.len; is("none over another", clash, "false");

        is("asked for the best hour", Best.parse("best hour for a haircut?") + " | " + Best.parse("When should I call the plumber") + " | " + Best.parse("when should i leave for work") + " | " + Best.parse("what's the best time to run 45m"), "haircut | call the plumber | null | run 45m");
        Best.Rain wet = new Best.Rain() { public float at(long t) { return t < WeekTest.at(0, 900) ? 80 : 5; } }; List<long[]> open = Arrays.asList(new long[]{at(0, 600), at(0, 1200)}, new long[]{at(1, 600), at(1, 900)});
        ArrayList<Best.Slot> S = Best.pick("run", 30 * M, open, new ArrayList<long[]>(), EVEN, wet, false); is("a run when it is dry", (S.get(0).at >= at(0, 870)) + " " + S.get(0).why, "true likely dry, 10 h free"); is("three times apart", S.size() == 3 && Math.abs(S.get(0).at - S.get(1).at) >= 5 * H, "true");
        S = Best.pick("buy stamps", 30 * M, open, Arrays.asList(new long[]{at(1, 540), at(1, 600)}), EVEN, wet, false); is("an errand where you are out", S.get(0).at == at(1, 600), "true");

        long now = at(0, 480); long[] a = {at(0, 540), at(0, 660), at(0, 720)}, e = {at(0, 600), at(0, 720), at(0, 780)}; int[] w = {0, 37, 0};
        is("room to spare", Arrays.toString(Spare.of(a, e, w, now)), "[23, 0, " + Spare.NONE + "]"); is("in words", Spare.say(23) + ", " + Spare.say(0), "23 min to spare, nothing to spare");
        Odds.Day d = day(now, new long[]{at(0, 600)}, new long[]{at(0, 660)}, new int[]{40}); d.leave = at(0, 556); Warn.W q = Warn.best(d); is("leave earlier", q.event + " " + (q.leave >= 5) + " " + (q.from < 0.85) + " " + (q.to >= q.from + 0.1), "0 true true true");
        d = day(now, new long[]{at(0, 600)}, new long[]{at(0, 660)}, new int[]{40}); d.leave = at(0, 520); is("all is well", Warn.best(d), "null");
        d = day(now, new long[]{at(0, 540), at(0, 600)}, new long[]{at(0, 605), at(0, 660)}, new int[2]); q = Warn.best(d); is("end the one before sooner", q.event + " " + (q.end > 0) + " " + q.leave, "1 true 0");

        ArrayList<Month.Pay> P = new ArrayList<Month.Pay>(Arrays.asList(new Month.Pay(at(0, 600), 80000, "Rent"), new Month.Pay(at(30, 600), 81000, "rent"), new Month.Pay(at(3, 600), 900, "Kiosk"))); is("what comes every month", Month.monthly(P.get(0), P) + " " + Month.monthly(P.get(2), P), "true false");
        long[][] n = Month.ends(Arrays.asList(new long[]{1000, 0}, new long[]{1000, 0}, new long[]{3000, 1}), new boolean[]{false, true, false}, Arrays.asList(new long[]{1, 500}), new Random(1)); is("a day like your own, and the bill on its day", Arrays.toString(n[0]) + " " + Month.quantile(n, 2, 0.5), "[1000, 4500, 5500] 5500");
        is("sums", Month.cents("€54.20") + " " + Month.cents("1.234,50 EUR") + " " + Month.cents("1,200") + " " + Month.cents("12") + " " + Month.cents("none"), "5420 123450 120000 1200 0");
        is("what pushes it up", Month.pushes(Arrays.asList(new Month.Pay(0, 5000, "A"), new Month.Pay(0, 9000, "B")), Arrays.asList(new Month.Pay(0, 8500, "B")))[0], "A"); is("asked", Month.asked("How much will I spend this month?") + " " + Month.asked("month's end") + " " + Month.asked("what did i spend this week"), "true true false");

        is("how open", Arrays.toString(Figure.open(new float[][]{{1, 0.5f}, {0, 0.5f}})), "[0.0, 1.0]");
        is("which plan holds up others", Arrays.toString(Figure.holds(new long[]{at(0, 540), at(0, 610), at(0, 675), at(0, 900), at(1, 540)}, new long[]{at(0, 600), at(0, 660), at(0, 720), at(0, 960), at(1, 600)}, new int[5], new int[]{0, 0, 0, 0, 1}, 30)), "[2, 1, 0, 0, 0]");
        ArrayList<Integer> D = new ArrayList<Integer>(); for (int i = 0; i <= 200; i += 5) D.add(i); float[] v = Figure.tide(D, 5, 240, 84); is("in touch as usual, then quiet", (Math.abs(v[20] - 1) < 0.15) + " " + (v[83] < 0.1), "true true"); v = Figure.tide(D, 5, 202, 84); is("no false ebb today", v[83] > 0.7 && v[83] < 1.3, "true");
        float[] u = new float[17], t = new float[17]; t[4] = 60; t[5] = 45; u[9] = 30; is("fuller than usual", Arrays.toString(Figure.over(t, u)), "[4, 6, 105]"); is("nothing to say", Figure.over(u, u), "null");
        if (fails > 0) System.exit(1);
    }
}
