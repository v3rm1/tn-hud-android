package com.tokyonight.hud.live;

/** Options: what is offered for a message, an event, and how much of it fits a line */
public class OptionsTest {
    static int fail;
    static void is(String what, Object got, Object want) { if (!String.valueOf(got).equals(String.valueOf(want))) { fail++; System.out.println("FAIL " + what + ": " + got + " (want " + want + ")"); } }
    public static void main(String[] a) {
        is("a code before all, then a missed call, then a chat", Options.kind(true, true, true) + " " + Options.kind(false, true, true) + " " + Options.kind(false, false, true) + " " + Options.kind(false, false, false), "0 1 2 3");
        is("who called", Options.caller("Missed call", "+49 621 1234567") + ", " + Options.caller("Anna", "Missed call") + ", " + Options.digits("+49 621 1234567") + ", " + Options.digits("Anna"), "+49 621 1234567, Anna, true, false");
        is("a meeting in an hour", Options.event(true, false, 70, 100, true, false), "[join, move, alarm before, focus till then, open]");
        is("a meeting about to start", Options.event(true, false, 5, 35, true, false), "[join, quiet, move, open]");
        is("a place to get to", Options.event(false, true, 30, 60, true, true), "[route, move, alarm before, odds, open]");
        is("on now", Options.event(false, true, -10, 20, true, false), "[15 min longer, open]");
        is("over", Options.event(true, true, -60, -30, true, true), "[open]");
        { Options.Opts o = new Options.Opts(); Runnable r = new Runnable() { public void run() { } }; for (int i = 0; i < 8; i++) o.add("w" + i, r); int many = Options.rows(o, false), all = Options.rows(o, true); Options.Opts six = new Options.Opts(); for (int i = 0; i < 6; i++) six.add("w" + i, r); is("five and more, or all; never more for one", many + " " + all + " " + Options.rows(six, false), "6 8 6"); }
        is("another's calendar can't be moved", Options.event(false, false, 30, 60, false, false), "[alarm before, open]");
        float[] w = {50, 60, 70}; is("all fit, or some and more", Options.fit(w, 10, 30, 200) + " " + Options.fit(w, 10, 30, 199) + " " + Options.fit(w, 10, 30, 60), "3 2 0");
        Options.Opts o = new Options.Opts(); Runnable r = new Runnable() { public void run() { } }; o.add("reply", r); o.add("reply", r); o.add("open", null); o.add(" ", r); is("once, and only what does something", o.word, "[reply]");
        System.out.println(fail == 0 ? "OptionsTest ok" : "OptionsTest " + fail + " failed"); if (fail > 0) System.exit(1);
    }
}
