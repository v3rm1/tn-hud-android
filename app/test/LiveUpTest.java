package com.tokyonight.hud.live;

/** LiveUp: when the way to an event is a Live Update */
public class LiveUpTest {
    static void is(String what, boolean got, boolean want) { if (got != want) { System.out.println("FAIL " + what + ": " + got); System.exit(1); } }

    public static void main(String[] a) {
        long by = 100 * 60000L, m = 60000L;
        is("31 minutes before", LiveUp.near(by, by - 31 * m), false);
        is("half an hour before", LiveUp.near(by, by - 30 * m), true);
        is("time to go", LiveUp.near(by, by), true);
        is("five minutes late", LiveUp.near(by, by + 5 * m), false);
        System.out.println("LiveUpTest ok");
    }
}
