package com.tokyonight.hud.live;

/** Proof: a forecast's record and the line it earns */
public class ProofTest {
    static int fail;
    static void is(String what, Object got, Object want) { if (!String.valueOf(got).equals(String.valueOf(want))) { fail++; System.out.println("FAIL " + what + ": " + got + " (want " + want + ")"); } }
    static String log(int right, int wrong) { String s = ""; for (int i = 0; i < wrong; i++) s = Proof.add(s, false); for (int i = 0; i < right; i++) s = Proof.add(s, true); return s; }
    public static void main(String[] a) {
        is("too few to tell", Proof.sure(Sure.FORECAST, log(7, 0)), Sure.FORECAST);
        is("keeps coming true", Proof.sure(Sure.FORECAST, log(17, 3)), Sure.PROVEN);
        is("mostly", Proof.sure(Sure.FORECAST, log(14, 6)), Sure.FORECAST);
        is("a coin toss", Proof.sure(Sure.FORECAST, log(10, 10)), Sure.GUESS);
        is("a guess that is mostly right", Proof.sure(Sure.GUESS, log(15, 5)), Sure.FORECAST);
        is("a measurement needs none", Proof.sure(Sure.MEASURED, log(0, 20)), Sure.MEASURED);
        is("the last forty count", log(40, 30).length() + " " + Proof.right(log(40, 30)), "40 40");
        is("a row without a kind", Proof.adjust(Sure.FORECAST, "parcels") + " " + Proof.line("parcels"), Sure.FORECAST + " null");
        Proof.logs[Proof.What.RAIN.ordinal()] = log(18, 2);
        HomeData.Row r = new HomeData.Row("rain");
        is("the row's line", Sure.of(r) + " " + Proof.line("rain"), Sure.PROVEN + " right 18 of the last 20 times");
        is("rain: wet, dry, nothing said", Proof.says(70) + " " + Proof.says(20) + " " + Proof.says(50), "1 0 -1");
        is("the charge near its band", Proof.charge(37, 40, 50) + " " + Proof.charge(36, 40, 50), "true false");
        is("leaving", Proof.left(480, 490) + " " + Proof.left(510, 490) + " " + Proof.left(-1, 10), "true false false");
        System.out.println(fail == 0 ? "ProofTest ok" : "ProofTest " + fail + " failed");
        if (fail > 0) System.exit(1);
    }
}
