package com.tokyonight.hud.live;

import java.util.*;

/** What the look is worked out from. */
public class LookTest {
    static int fails;
    static void is(String what, Object got, Object want) {
        if (String.valueOf(got).equals(String.valueOf(want))) return;
        System.out.println("FAIL " + what + ": got " + got + ", want " + want); fails++;
    }
    static boolean near(int a, int b) { return SkyTint.distance(a, b) < 40; }
    public static void main(String[] a) {
        ArrayList<Ahead.Stay> C = Ahead.chain(AheadTest.weeks(26)); long now = AheadTest.at(26, 0); int[] o = Look.own(C, false, 23 * 60, 7 * 60, now);
        is("a weekday: asleep, up, at work, home again", o != null && near(o[12], Look.SLEEP) && near(o[30], Look.MORNING) && near(o[48], Look.WORK) && near(o[80], Look.EVENING), true);
        int jump = 0; for (int q = 0; q < 96; q++) jump = Math.max(jump, SkyTint.distance(o[q], o[(q + 1) % 96])); is("no step in it: " + jump, jump < 190, true);
        is("between two", SkyTint.distance(Look.at(o, 12.0f), o[48]) < 20 && SkyTint.distance(Look.at(o, 0f), Look.at(o, 23.99f)) < 20, true);
        is("too few days", Look.own(Ahead.chain(AheadTest.weeks(3)), false, -1, -1, AheadTest.at(3, 0)), null);
        is("no colours of your own: the usual", DayThread.hue(8), 0xFFE0AF68);
        float was = 0; boolean up = true; for (float l = 0.1f; l < 100000; l *= 1.3f) { float g = Look.gain(l, 0); up &= g >= was - 1e-4f; was = g; }
        is("stronger with the light", up + " " + Look.gain(-1, 0) + " " + Look.gain(300, 0) + " " + (Look.gain(2, 0) < 0.8f) + " " + (Look.gain(50000, 0) > 1.3f), "true 1.0 1.0 true true");
        is("a long look at night is softer", Look.gain(2, 200) < Look.gain(2, 50) && Look.gain(2, 8) > Look.gain(2, 50) && Look.gain(300, 200) == 1, true);
        is("load", Look.load(1) + " " + Look.load(9) + " " + Look.load(20), "0.0 1.0 1.0");
        is("calm", Look.calm(0xFFFF9E64, 0) == 0xFFFF9E64 && SkyTint.distance(Look.calm(0xFFFF9E64, 1), Metro.SUB) < 45, true);
        is("weight", Look.weight(0) + " " + Look.weight(1), "300 420");
        is("pace", Look.pace(-1, false) + " " + Look.pace(60, false) + " " + Look.pace(0, false) + " " + Look.pace(600, true), "1.0 0.75 0.5 1.6");
        is("soft", Look.soft(0.95f) + " " + (Look.soft(0.6f) > 0.5f) + " " + Look.soft(0.1f), "0.0 true 1.1");
        float[] b = new float[96]; b[40] = 9; b[41] = 1; float[][] g = Look.grain(b, 360); int busy = 0, quiet = 0; for (float[] x : g) { int q = (int) (x[0] / 3.75f); if (q == 40) busy++; if (q == 60) quiet++; }
        is("dense where it was busy", busy + " " + quiet + " " + (Look.grain(b, 100).length < g.length) + " " + Arrays.deepEquals(g, Look.grain(b, 360)), "5 2 true true");
        System.out.println(fails == 0 ? "LookTest ok" : "LookTest: " + fails + " failures");
        if (fails > 0) System.exit(1);
    }
}
