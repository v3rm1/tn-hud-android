package com.tokyonight.hud.live;

/** Snoozed: what was put off stands on today's thread only while its return is known and still to come */
public class SnoozedTest {
    static void is(String what, boolean got, boolean want) { if (got != want) { System.out.println("FAIL " + what + ": " + got); System.exit(1); } }

    public static void main(String[] a) {
        is("in an hour", Snoozed.today(200, 100, 300), true);
        is("put off elsewhere, time not known", Snoozed.today(0, 100, 300), false);
        is("back already", Snoozed.today(100, 100, 300), false);
        is("tomorrow", Snoozed.today(300, 100, 300), false);
        System.out.println("SnoozedTest ok");
    }
}
