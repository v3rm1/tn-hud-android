package com.tokyonight.hud.live;

/** TimelinePush: a card dragged later, and how far the push runs */
public class TimelinePushTest {
    static int fail;
    static final long M = 60000L;
    static void is(String what, Object got, Object want) { if (!String.valueOf(got).equals(String.valueOf(want))) { fail++; System.out.println("FAIL " + what + ": " + got + " (want " + want + ")"); } }
    // three events: 0-40, 60-90 (20 free), 100-130 with 5 minutes' way (5 free); cards of 50 px, gaps of 33 and 23
    static final long[] AT = {0, 60 * M, 100 * M}, END = {40 * M, 90 * M, 130 * M}; static final int[] WAY = {0, 0, 5}; static final float[] TOP = {0, 83, 156}, H = {50, 50, 50};
    static TimelinePush.Out p(float dy) { return TimelinePush.push(AT, END, WAY, TOP, H, dy, 1); }
    static String s(TimelinePush.Out o) { return Math.round(o.moved) + " | " + Math.round(o.px[1]) + " " + Math.round(o.px[2]) + " | " + Math.round(o.late[1]) + " " + Math.round(o.late[2]) + " | " + Math.round(o.flat[1] * 100) + " " + Math.round(o.flat[2] * 100); }
    public static void main(String[] a) {
        is("half the gap, half the free time", s(p(15)), "10 | 0 0 | 0 0 | 50 0");
        is("flat just as it runs out", s(p(30)), "20 | 0 0 | 0 0 | 100 0");
        is("then the next moves, late by the rest", s(p(36)), "24 | 6 0 | 4 0 | 100 80");
        is("and pushes the third", s(p(60)), "40 | 30 23 | 20 15 | 100 100");
        is("earlier pushes nobody", s(p(-30)), "-20 | 0 0 | 0 0 | 0 0");
        TimelinePush.Out o = p(80); is("cards never lie over each other", TOP[1] + o.px[1] >= TOP[0] + 80 + H[0] && TOP[2] + o.px[2] >= TOP[1] + o.px[1] + H[1], true);
        is("the last one moves freely", Math.round(TimelinePush.push(new long[]{0}, new long[]{M}, new int[]{0}, new float[]{0}, new float[]{50}, 45, 1).moved), 30);
        is("five-minute steps", TimelinePush.step(12) + " " + TimelinePush.step(-13), "10 -15");
        System.out.println(fail == 0 ? "TimelinePushTest ok" : "TimelinePushTest " + fail + " failed");
        if (fail > 0) System.exit(1);
    }
}
