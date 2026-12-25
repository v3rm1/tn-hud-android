package com.tokyonight.hud.live;

/** Depart: what follows from leaving at a time */
public class DepartTest {
    static int fail;
    static void is(String what, Object got, Object want) { if (!String.valueOf(got).equals(String.valueOf(want))) { fail++; System.out.println("FAIL " + what + ": " + got + " (want " + want + ")"); } }
    static final long M = 60000L, NOW = 1000000L * 3600000L;
    static String line(Depart.Out o, String key) { for (Depart.Line l : o.lines) if (l.key.equals(key)) return l.value.replaceAll("\\d\\d:\\d\\d ?", "") + "|" + l.right + "|" + l.sure; return "none"; }
    static Depart.In train() {
        Depart.In in = new Depart.In(); in.dest = "work"; in.walk = 5; in.sure = Sure.FORECAST;
        in.depAt = new long[]{NOW + 10 * M, NOW + 40 * M}; in.depArr = new long[]{NOW + 30 * M, NOW + 60 * M}; in.depLine = new String[]{"5", "4"};
        in.evAt = new long[]{NOW + 45 * M, NOW + 90 * M}; in.evTitle = new String[]{"standup", "review"};
        return in;
    }
    public static void main(String[] a) {
        Depart.Out o = Depart.at(train(), NOW, NOW);
        is("now: the first connection", line(o, "take"), "5 at |wait 5 min|1");
        is("both events made", line(o, "make"), "standup|15 min spare \u00b7 98 %|1");
        o = Depart.at(train(), NOW + 6 * M, NOW);
        is("six minutes later it is gone", line(o, "take"), "4 at |wait 29 min|1");
        is("and the standup missed", line(o, "miss"), "standup|by 15 min \u00b7 1 %|1");
        is("the review still made", line(o, "make"), "review|30 min spare \u00b7 99 %|1");
        o = Depart.at(train(), NOW + 50 * M, NOW);
        is("past the last one known: as long as it took", (o.arrive - o.leave) / M + " " + line(o, "take"), "25 none");

        Depart.In in = new Depart.In();
        is("nothing known: half an hour, a guess", line(Depart.at(in, NOW, NOW), "there"), "|30 min|2");
        in.hrT = new long[]{NOW, NOW + 60 * M}; in.hrPop = new float[]{10, 70};
        is("dry now", line(Depart.at(in, NOW, NOW), "rain"), "dry on the way||1");
        is("wet when the way runs into the next hour", line(Depart.at(in, NOW + 45 * M, NOW), "rain"), "70 % on the way||1");
        is("no forecast that far", line(Depart.at(in, NOW + 300 * M, NOW), "rain"), "none");
        in.battery = 40; in.band = new double[]{2, 4};
        is("the charge on arrival, from and to", line(Depart.at(in, NOW + 30 * M, NOW), "cell"), "20 to 30 % there||1");
        is("spans", Depart.span(45) + ", " + Depart.span(120) + ", " + Depart.span(95), "45 min, 2 h, 1 h 35");
        System.out.println(fail == 0 ? "DepartTest ok" : "DepartTest " + fail + " failed");
        if (fail > 0) System.exit(1);
    }
}
