package com.tokyonight.hud.live;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Locale;

/** Rehearse: a rule on the past */
public class RehearseTest {
    static void is(String what, Object got, Object want) { if (!String.valueOf(want).equals(String.valueOf(got))) { System.out.println("FAIL " + what + ": " + got); System.exit(1); } }
    static final long M = 60000L;
    static ArrayList<Replay.Ent> log(String... places) { ArrayList<Replay.Ent> L = new ArrayList<Replay.Ent>(); for (int i = 0; i < places.length; i++) { Replay.Ent e = new Replay.Ent(); e.at = i * 15 * M; e.place = places[i]; e.app = ""; e.track = ""; L.add(e); } return L; }

    public static void main(String[] a) {
        ArrayList<Replay.Ent> L = log("home", "home", "", "work", "work", "", "home", "home");
        is("arrivals", Rehearse.moves(L, "arrive:home", 1000 * M), "[" + 90 * M + "]"); is("departures", Rehearse.moves(L, "leave:home", 1000 * M), "[" + 30 * M + "]");
        is("only from before the log of its own", Rehearse.moves(L, "arrive:home", 60 * M).size(), 0); is("not a place", Rehearse.moves(L, "plugged", 1000 * M).size(), 0);
        is("twice within a minute is once", Rehearse.merge(Arrays.asList(5 * M, M, M + 20000L)).size(), 2);

        Rehearse.Past p = new Rehearse.Past(); p.days = 14;
        is("nothing", Rehearse.say(p, Locale.UK).startsWith("That hasn't happened in the last 14 days"), true); p.days = 0; is("no record", Rehearse.say(p, Locale.UK).startsWith("There is no record"), true); p.days = 14; is("nothing to ask", Rehearse.odd(p), false);
        for (int i = 0; i < 9; i++) p.at.add(i * 1440 * M);
        p.busy = 2; String s = Rehearse.say(p, Locale.UK);
        is("how often", s.startsWith("In the last 14 days it would have run 9 times, last "), true); is("in a meeting", s.endsWith(" Twice in the middle of an event."), true); is("so you are asked", Rehearse.odd(p), true);
        p.busy = 0; is("nothing odd", Rehearse.odd(p), false); p.days = 1; is("nine times a day", Rehearse.odd(p), true);
        System.out.println("RehearseTest ok");
    }
}
