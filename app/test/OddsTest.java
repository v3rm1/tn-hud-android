package com.tokyonight.hud.live;

/** Odds: the day played a thousand times */
public class OddsTest {
    static int fail;
    static void is(String what, Object got, Object want) { if (!String.valueOf(got).equals(String.valueOf(want))) { fail++; System.out.println("FAIL " + what + ": " + got + " (want " + want + ")"); } }
    static final long M = 60000L;
    static long[] ms(long... m) { long[] r = new long[m.length]; for (int i = 0; i < r.length; i++) r[i] = m[i] * M; return r; }
    static double[] p(long[] at, long[] end, int[] way, long leave) { return Odds.play(at, end, way, leave * M, 0, Odds.USUAL, 7); }
    static void in(String what, double got, double lo, double hi) { is(what + " (" + got + ")", got >= lo && got <= hi, true); }
    public static void main(String[] a) {
        double[] r = p(ms(60), ms(120), new int[]{30}, 25);
        in("five minutes to spare on half an hour: likely, not sure", r[0], 0.55, 0.85);
        in("an hour early", p(ms(90), ms(120), new int[]{30}, 5)[0], 0.99, 1);
        in("already too late", p(ms(20), ms(60), new int[]{30}, 0)[0], 0, 0.02);
        is("no way, nothing before", p(ms(60), ms(120), new int[]{0}, 0)[0], -1.0);
        r = p(ms(60, 120), ms(120, 180), new int[]{0, 0}, 0);
        in("back to back: the first runs over half the time", r[1], 0.45, 0.6);
        in("with a gap it holds", p(ms(60, 150), ms(120, 180), new int[]{0, 0}, 0)[1], 0.99, 1);
        double x = p(ms(60, 150), ms(120, 180), new int[]{0, 25}, 0)[1], y = p(ms(60, 150), ms(140, 180), new int[]{0, 25}, 0)[1];
        is("a later end makes the way harder", x > y, true);
        is("the same day, the same odds", java.util.Arrays.equals(p(ms(60), ms(120), new int[]{30}, 25), p(ms(60), ms(120), new int[]{30}, 25)), true);

        is("more spare, better odds", Odds.onTime(30, 20, Odds.USUAL) > Odds.onTime(30, 5, Odds.USUAL), true);
        is("late already", Odds.onTime(30, -15, Odds.USUAL), 0.0);
        is("few trips: the usual spread", Odds.spread("home>work:480:30:1;home>work:480:33:2") == Odds.USUAL, true);
        StringBuilder b = new StringBuilder(); for (int i = 0; i < 7; i++) b.append("home>work:480:").append(27 + i).append(":1;");
        double[] s = Odds.spread(b.toString());
        is("your own", s.length + " " + s[0] + " " + s[3], "7 0.9 1.0");
        Odds.Day d = new Odds.Day(); d.at = ms(60, 150); d.end = ms(120, 180); d.way = new int[]{30, 0}; d.leave = 25 * M; d.spread = Odds.USUAL; d.seed = 7;
        double[] l0 = Odds.late(d, 0, 0), l5 = Odds.late(d, 0, 5), e5 = Odds.late(d, 0, -5); int ok0 = 0, ok5 = 0, oke = 0; double most = 0;
        for (int k = 0; k < l0.length; k++) { if (l0[k] <= Odds.GRACE) ok0++; if (l5[k] <= Odds.GRACE) ok5++; if (e5[k] <= Odds.GRACE) oke++; most = Math.max(most, Math.abs(l5[k] - l0[k] - 5)); }
        is("the dots are the odds", ok0 / 1000.0, p(ms(60), ms(120), new int[]{30}, 25)[0] > 0 ? Odds.play(d.at, d.end, d.way, d.leave, 0, d.spread, 7)[0] : -1);
        is("five minutes later, each play five later", most < 1e-9, true);
        is("later is worse, earlier better", ok5 < ok0 && ok0 < oke, true);
        is("when you'd leave", d.leaveAt(0) / M + " " + d.leaveAt(1), "25 0");
        is("the piles", OddsView.bin(-100) + " " + OddsView.bin(-0.5) + " " + OddsView.bin(0) + " " + OddsView.bin(500), "0 44 45 84");
        is("said", Odds.say(0.834) + ", " + Odds.say(1) + ", " + Odds.say(0), "83 %, 99 %, 1 %");
        System.out.println(fail == 0 ? "OddsTest ok" : "OddsTest " + fail + " failed");
        if (fail > 0) System.exit(1);
    }
}
