package com.tokyonight.hud.live;

/** Ask's Keep loaded: when a loaded model stays */
public class AskKeepTest {
    static int fail;
    static final long MIN = 60000L, NOW = 1000 * MIN;
    static void is(String what, boolean got, boolean want) { if (got != want) { fail++; System.out.println("FAIL " + what + ": " + got); } }
    public static void main(String[] a) {
        int w = Ask.WHILE, ten = 0, always = 3;
        is("in use: the screen is on", Ask.keep(w, true, NOW, 0, 0), true);
        is("in use: off for 29 minutes", Ask.keep(w, false, NOW, NOW - 29 * MIN, 0), true);
        is("in use: off for 30 minutes", Ask.keep(w, false, NOW, NOW - 30 * MIN, 0), false);
        is("in use: a background question a moment ago", Ask.keep(w, false, NOW, NOW - 60 * MIN, NOW + 5 * MIN), true);
        is("in use: just started, the screen off", Ask.keep(w, false, NOW, 0, 0), false);
        is("10 min: the screen doesn't count", Ask.keep(ten, true, NOW, NOW, NOW - 1), false);
        is("10 min: within them", Ask.keep(ten, false, NOW, 0, NOW + MIN), true);
        is("always", Ask.keep(always, false, NOW, 0, 0), true);
        System.out.println(fail == 0 ? "AskKeepTest ok" : "AskKeepTest " + fail + " failed");
        if (fail > 0) System.exit(1);
    }
}
