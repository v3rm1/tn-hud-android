package com.tokyonight.hud.live;

import java.util.*;

/** The rest of the day, played from made-up weeks: home until about eight, work until about five, home again. */
public class AheadTest {
    static int fails;
    static void is(String what, Object got, Object want) {
        if (String.valueOf(got).equals(String.valueOf(want))) return;
        System.out.println("FAIL " + what + ": got " + got + ", want " + want); fails++;
    }
    static long at(int day, int min) { Calendar k = Calendar.getInstance(); k.clear(); k.set(2026, 5, 1, 0, 0); k.add(Calendar.DAY_OF_YEAR, day); k.add(Calendar.MINUTE, min); return k.getTimeInMillis(); }
    static ArrayList<Trace.Bit> weeks(int days) {
        ArrayList<Trace.Bit> S = new ArrayList<Trace.Bit>(); Random r = new Random(2); long home = at(0, 0);
        for (int d = 0; d < days; d++) {
            if (d % 7 > 4) continue;                                          // 1 June 2026 is a Monday
            long go = at(d, 480 + r.nextInt(20)), end = at(d, 1010 + r.nextInt(30));
            S.add(new Trace.Bit(Trace.AT, home, go, "home", "")); S.add(new Trace.Bit(Trace.AT, go + 25 * 60000L, end, "work", ""));
            home = end + 30 * 60000L;
        }
        return S;
    }
    public static void main(String[] a) {
        ArrayList<Trace.Bit> S = weeks(26); ArrayList<Ahead.Stay> C = Ahead.chain(S);
        is("the way is out", C.get(1).place + " " + (C.get(1).end - C.get(1).at) / 60000, "out 25");
        long since = at(28, 510), now = at(28, 900); List<long[]> none = new ArrayList<long[]>();
        Ahead.Plays p = Ahead.play(C, "work", since, now, at(29, 0), none, new Random(1)); long m = (p.leaves(0.5) - at(28, 0)) / 60000;
        is("leaves work about five: " + m, m > 1005 && m < 1045, true);
        is("then out", p.next()[0], "out");
        is("home in the evening", p.where(at(28, 1200)).get(0)[0], "home");
        is("at work until then", p.where(at(28, 960)).get(0)[0], "work");
        long h = (p.homeBy(0.5) - at(28, 0)) / 60000; is("home about half past: " + h, h > 1030 && h < 1080, true);
        double[] u = Ahead.until(C, "work", since, at(28, 1000), none); double s = 0; for (double v : u) s += v;
        is("the steps add up", Math.round(s * 1e6), 1000000);
        is("soon, before five", u[0] + u[1] + u[2] + u[3] > 0.9, true);
        ArrayList<long[]> must = new ArrayList<long[]>(); must.add(new long[]{at(28, 960), 30 * 60000L});
        is("an event elsewhere ends it", Ahead.play(C, "work", since, now, at(29, 0), must, new Random(1)).leaves(0.5), at(28, 930));
        is("and in the steps", Ahead.until(C, "work", since, now, must)[3], 1.0);
        is("a place never seen", Ahead.play(C, "moon", since, now, at(29, 0), none, new Random(1)).stays(), 1.0);
        ArrayList<Long> left = new ArrayList<Long>(), open = new ArrayList<Long>();
        for (Trace.Bit b : S) if (b.what.equals("work")) { left.add(b.end); open.add(b.end - 15 * 60000L); }
        double[] z = Ahead.hazard(open, left, 0);
        is("opened a quarter before leaving", z[1] + " " + z[0], "1.0 0.0");
        is("not wanted at three, wanted at five to five", Math.round(Ahead.soon(z, Ahead.until(C, "work", since, now, none)) * 10) == 0 && Ahead.soon(z, Ahead.until(C, "work", since, at(28, 1005), none)) > 0.3, true);
        is("said", Ahead.say(p, "work", Locale.UK).matches("You are at work; you leave about 1[67]:\\d\\d, between .* in most plays, next out \\(\\d+ %\\)\\. Home about 1[78]:\\d\\d\\."), true);
        System.out.println(fails == 0 ? "AheadTest ok" : "AheadTest: " + fails + " failures");
        if (fails > 0) System.exit(1);
    }
}
