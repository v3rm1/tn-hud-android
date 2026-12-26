package com.tokyonight.hud.live;

import java.util.ArrayList;

/** Named: the first of a kind in what Android recognised */
public class NamedTest {
    static void is(String what, String got, String want) { if (got == null ? want != null : !got.equals(want)) { System.out.println("FAIL " + what + ": " + got); System.exit(1); } }

    public static void main(String[] a) {
        ArrayList<String[]> h = new ArrayList<String[]>();
        h.add(new String[]{"phone", "1234"}); h.add(new String[]{"address", "12 Rue de\n Rivoli"}); h.add(new String[]{"phone", "+33 1 40 20 50 50"}); h.add(new String[]{"address", "elsewhere"});
        is("an address, on one line", Named.pick(h, Named.PLACE), "12 Rue de Rivoli");
        is("a number too short is none", Named.pick(h, Named.PHONE), "+33 1 40 20 50 50");
        is("no flight", Named.pick(h, Named.FLIGHT), null);
        System.out.println("NamedTest ok");
    }
}
