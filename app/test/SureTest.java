package com.tokyonight.hud.live;

import java.util.ArrayList;

/** Sure: what is measured, forecast or guessed, and how wide the battery's cone is */
public class SureTest {
    static int fail;
    static void is(String what, Object got, Object want) { if (!String.valueOf(got).equals(String.valueOf(want))) { fail++; System.out.println("FAIL " + what + ": " + got + " (want " + want + ")"); } }
    static final long H = 3600000L;
    static ArrayList<long[]> day(int... pct) { ArrayList<long[]> L = new ArrayList<long[]>(); for (int i = 0; i < pct.length; i++) L.add(new long[]{i * H, pct[i]}); return L; }
    static String hours(double[] b) { return b == null ? "null" : Math.round(b[0]) + " to " + Math.round(b[1]); }
    public static void main(String[] a) {
        is("the charge is measured", Sure.of("cell"), Sure.MEASURED);
        is("rain is a forecast", Sure.of("rain"), Sure.FORECAST);
        is("a repeated key too", Sure.of("departures~2"), Sure.FORECAST);
        is("the usual app is a guess", Sure.of("usual"), Sure.GUESS);

        is("a steady drain: narrow", hours(Sure.band(50, 10, day(80, 75, 70, 65, 60, 55, 50))), "10 to 10");
        is("an uneven one: wide", hours(Sure.band(40, 8, day(80, 78, 68, 66, 56, 54, 44))), "4 to 20");
        is("the drain now is always inside", hours(Sure.band(50, 30, day(80, 75, 70, 65, 60, 55, 50))), "10 to 30");
        is("a charge between isn't a drain", hours(Sure.band(50, 10, day(60, 55, 90, 85, 80, 75))), "10 to 10");
        is("too little seen: a third either way", hours(Sure.band(50, 12, day(60, 55))), "9 to 16");
        is("no drain known", hours(Sure.band(50, -1, day(60, 55))), "null");
        is("half after half the time", Sure.left(60, 5, 10), 30);
        is("never below empty", Sure.left(60, 50, 10), 0);
        System.out.println(fail == 0 ? "SureTest ok" : "SureTest " + fail + " failed");
        if (fail > 0) System.exit(1);
    }
}
