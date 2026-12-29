package com.tokyonight.hud.live;

import java.util.*;

/** An event grows as it nears, and the ring turns into its last hour. */
public class RipeTest {
    static int fails;
    static void is(String what, Object got, Object want) {
        if (String.valueOf(got).equals(String.valueOf(want))) return;
        System.out.println("FAIL " + what + ": got " + got + ", want " + want); fails++;
    }
    static final long M = 60000L, H = 3600000L;
    public static void main(String[] a) {
        long n = 1000 * H; StringBuilder b = new StringBuilder(); for (int m : new int[]{300, 170, 80, 10, -5}) b.append(Ripe.stage(n + m * M, n)).append(' ');
        is("stages", b.toString(), "0 1 2 3 2 ");
        float was = 0; boolean up = true; for (int m = 240; m >= 0; m--) { float s = Ripe.size(n + m * M, n); up &= s >= was - 0.001f && s - was < 2.1f || was == 0; was = s; }
        is("it only grows, a little at a time", up + " " + Ripe.size(n + 240 * M, n) + " " + Ripe.size(n, n), "true 16.0 30.0");
        is("the hour", Ripe.hour(0, new long[]{n + 2 * H, 0}, n) + " " + (Ripe.hour(n + 20 * M, new long[]{n + 50 * M}, n) - n) / M + " " + (Ripe.hour(n - M, new long[]{n - M, n + 50 * M, n + 55 * M}, n) - n) / M, "0 20 50");
        long day = n - 15 * H, to = n + 40 * M; long[] d = Ripe.ring(0, day, to, n), h = Ripe.ring(1, day, to, n), q = Ripe.ring(0.5f, day, to, n);
        is("the day and the hour", (d[0] == day) + " " + d[1] / H + " " + (h[0] == to - H) + " " + h[1] / M, "true 24 true 60");
        double f0 = (n - d[0]) / (double) d[1], f1 = (n - h[0]) / (double) h[1], f = (n - q[0]) / (double) q[1];
        is("now lies between on the way", Math.abs(f - (f0 + f1) / 2) < 0.01 && q[1] < d[1] && q[1] > h[1], true);
        System.out.println(fails == 0 ? "RipeTest ok" : "RipeTest: " + fails + " failures");
        if (fails > 0) System.exit(1);
    }
}
