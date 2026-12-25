package com.tokyonight.hud.live;

import java.util.ArrayList;

/** Carry: which rows come along, and what a chip says */
public class CarryTest {
    static int fail;
    static void is(String what, Object got, Object want) { if (!String.valueOf(got).equals(String.valueOf(want))) { fail++; System.out.println("FAIL " + what + ": " + got + " (want " + want + ")"); } }
    public static void main(String[] a) {
        ArrayList<String> L = Carry.list("0:cell\n\n0:cell\nbad\n3:mem");
        is("the stored list, once each", L, "[0:cell, 3:mem]");
        is("a third lets the oldest go", Carry.with(L, "0:timer"), "[3:mem, 0:timer]");
        is("one there already moves up", Carry.with(L, "0:cell"), "[3:mem, 0:cell]");
        is("nothing stored", Carry.list(null), "[]");
        is("a value and its note", Carry.words("rings at 14:05", "04:32"), "rings at 14:05 \u00b7 04:32");
        is("a long value is cut", Carry.words("a very long value that goes on", ""), "a very long value tha\u2026");
        is("flicked up, thrown aside, dragged", Carry.flick(300, -1800) + " " + Carry.flick(1800, -900) + " " + Carry.flick(500, -600), "true false false");
        is("lands on the side it is thrown to", HeldRow.side(400, 0, 1000) + " " + HeldRow.side(400, 1500, 1000) + " " + HeldRow.side(700, -3000, 1000), "false true false");
        is("a row in the list, half a chip, a chip", HeldRow.chip(500, 400, 1) + " " + HeldRow.chip(370, 400, 1) + " " + HeldRow.chip(100, 400, 1), "0.0 0.5 1.0");
        System.out.println(fail == 0 ? "CarryTest ok" : "CarryTest " + fail + " failed");
        if (fail > 0) System.exit(1);
    }
}
