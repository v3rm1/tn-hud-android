package com.tokyonight.hud.live;

/** Blocked: what can be blocked */
public class BlockedTest {
    static void is(String what, boolean got, boolean want) { if (got != want) { System.out.println("FAIL " + what + ": " + got); System.exit(1); } }

    public static void main(String[] a) {
        is("a number", Blocked.number("+49 711 123456"), true);
        is("a hidden caller", Blocked.number(""), false);
        is("none", Blocked.number(null), false);
        is("a service code", Blocked.number("*100#"), false);
        is("an internet address", Blocked.number("12345678@sip.example"), false);
        System.out.println("BlockedTest ok");
    }
}
