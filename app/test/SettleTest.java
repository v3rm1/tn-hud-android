package com.tokyonight.hud.live;

import java.util.*;

/** The rows share out the room, and come to rest. */
public class SettleTest {
    static int fails;
    static void is(String what, Object got, Object want) {
        if (String.valueOf(got).equals(String.valueOf(want))) return;
        System.out.println("FAIL " + what + ": got " + got + ", want " + want); fails++;
    }
    static final long M = 60000L, H = 3600000L;
    public static void main(String[] a) {
        is("free hours stretch", Settle.stretch(10 * M) + " " + (Settle.stretch(H) > 4) + " " + Settle.stretch(9 * H), "1.0 true 16.0");
        float[] h = {40, 40, 40}, may = {1, 16, 0}, y = Settle.glue(h, may, 2, 10, 400, 20);
        is("room for all: the wide gap opens", y[0] + " " + y[1] + " " + y[2], "10.0 53.0 111.0");
        y = Settle.glue(h, may, 2, 10, 150, 20); is("little room: in proportion", Math.abs(y[2] + 40 - 10 - 130) < 0.01 && y[1] - 52 < y[2] - y[1] - 42, true);
        y = Settle.glue(new float[]{40, 40, 40, 40}, new float[]{4, 4, 4, 0}, 2, 0, 105, 20); is("not all fit: the last in sight ends at the foot", Math.abs(y[1] + 40 - 85) < 1 || y[1] == 46, true);
        y = Settle.glue(h, may, 2, 0, 0, 20); is("room not known", y[1] + " " + y[2], "42.0 84.0");
        Settle s = new Settle(new float[]{0, 50, 100, 200}, new float[]{40, 40, 40, 40}, new long[]{0, 1, 2, 100}); float worst = 0; int n = 0; long t = 0;
        is("they begin nearer to their times", s.y[1] < 50 && s.y[2] < 100, true);
        while (s.step(t += 16) && n++ < 400) for (float v : s.y) worst = Math.max(worst, Math.abs(v));
        is("at rest within a second and a half: " + n, n < 94 && s.y[1] == 50 && s.y[3] == 200 && worst < 230, true);
        System.out.println(fails == 0 ? "SettleTest ok" : "SettleTest: " + fails + " failures");
        if (fails > 0) System.exit(1);
    }
}
