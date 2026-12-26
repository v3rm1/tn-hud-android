package com.tokyonight.hud.live;

import java.util.ArrayList;

/** Region: the box, and which texts stand in it */
public class RegionTest {
    static void is(String what, Object got, Object want) { if (!want.equals(got)) { System.out.println("FAIL " + what + ": " + got); System.exit(1); } }

    public static void main(String[] a) {
        is("drawn from the lower right, past the edge", java.util.Arrays.toString(Region.box(500, 400, -20, 100, 480, 900)), "[0, 100, 480, 400]");
        ArrayList<Region.Bit> L = new ArrayList<Region.Bit>();
        L.add(new Region.Bit("second", 0, 60, 100, 80)); L.add(new Region.Bit("first", 0, 20, 100, 40)); L.add(new Region.Bit("first", 0, 20, 100, 41)); L.add(new Region.Bit("far", 0, 500, 100, 520)); L.add(new Region.Bit("a page", 0, 0, 1000, 5000));
        is("from the top, each once", Region.words(L, new int[]{0, 10, 120, 100}), "a page\nfirst\nsecond");
        L.remove(4);
        is("nothing there", Region.words(L, new int[]{300, 300, 400, 400}), "");
        is("a colour", Region.hex(0xFF0A0BFF), "#0a0bff");
        System.out.println("RegionTest ok");
    }
}
