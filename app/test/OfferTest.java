package com.tokyonight.hud.live;

import java.util.ArrayList;

/** What is offered to Samsung's routines: kept once, no more than Android takes. */
public class OfferTest {
    static int fails;
    static void is(String what, Object got, Object want) {
        if (String.valueOf(got).equals(String.valueOf(want))) return;
        System.out.println("FAIL " + what + ": got " + got + ", want " + want); fails++;
    }
    public static void main(String[] a) {
        ArrayList<String[]> L = Offer.list("winddown\tWind down\nbroken\n");
        is("read", L.size() + L.get(0)[1], "1Wind down");
        is("added", Offer.add(L, "pc:good night", "tell my PC\tgood night", 3), "");
        is("no tabs inside", L.get(1)[1], "tell my PC good night");
        is("once", Offer.add(L, "winddown", "x", 3), "It is offered already.");
        is("full", Offer.add(L, "focus", "Focus", 2), "2 is the most Android takes; take one away first.");
        is("kept", Offer.lines(Offer.list(Offer.lines(L))), Offer.lines(L));
        System.out.println(fails == 0 ? "OfferTest ok" : "OfferTest: " + fails + " failures");
        if (fails > 0) System.exit(1);
    }
}
