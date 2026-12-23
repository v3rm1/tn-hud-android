package com.tokyonight.hud.live;

import java.util.ArrayList;

public class ShareVerbsTest {
    static int fail;
    static String ids(String t) { StringBuilder b = new StringBuilder(); for (ShareVerbs.Verb v : ShareVerbs.of(t)) b.append(v.arg.length() > 12 ? "addr" : v.arg).append(' '); return b.toString().trim(); }
    static void is(String what, Object got, Object want) { if (!String.valueOf(got).equals(String.valueOf(want))) { fail++; System.out.println("FAIL " + what + ": " + got + " (want " + want + ")"); } }

    public static void main(String[] a) {
        is("appointment", ids("Dentist on Friday at 10:30, please bring the form"), "event");
        is("german appointment", ids("Termin am Montag um 14 Uhr"), "event");
        is("bill", ids("Invoice 4711: please pay €89.50 by the 30th"), "bill");
        is("to-do", ids("Can you pick up the parcel on your way?"), "task");
        is("address", ids("Meet me at Königstraße 12, 70173 Stuttgart"), "addr");
        is("nothing", ids("haha yes exactly"), "");
        is("bare day word is not an appointment", ids("see you Friday!"), "");
        is("null", ids(null), "");
        is("street with number after", ids("Come to Baker Street 5"), "addr");
        System.out.println(fail == 0 ? "ShareVerbsTest ok" : fail + " failed");
        if (fail > 0) System.exit(1);
    }
}
