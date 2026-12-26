package com.tokyonight.hud.live;

import java.util.Arrays;

/** Pins: the key of a pinned shortcut, and the list without one */
public class PinsTest {
    static void is(String what, Object got, Object want) { if (!got.equals(want)) { System.out.println("FAIL " + what + ": " + got); System.exit(1); } }

    public static void main(String[] a) {
        String k = Pins.key("com.android.chrome", "a/b#c", 0);
        is("the package comes first", k.substring(0, k.indexOf('/')), "com.android.chrome");
        is("nothing of the id's own marks", k.indexOf('#') == k.lastIndexOf('#') && k.indexOf('/') == k.lastIndexOf('/'), true);
        is("two ids, two keys", k.equals(Pins.key("com.android.chrome", "a/b#d", 0)), false);
        is("two users, two keys", k.equals(Pins.key("com.android.chrome", "a/b#c", 10)), false);
        is("one gone", Pins.without(Arrays.asList("x", "y"), "x"), Arrays.asList("y"));
        System.out.println("PinsTest ok");
    }
}
