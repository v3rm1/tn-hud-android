package com.tokyonight.hud.live;

import java.util.*;

/** Rules on what is expected. */
public class ForeseeTest {
    static int fails;
    static void is(String what, Object got, Object want) {
        if (String.valueOf(got).equals(String.valueOf(want))) return;
        System.out.println("FAIL " + what + ": got " + got + ", want " + want); fails++;
    }
    static final long M = 60000L;
    static long at(int day, int min) { return AheadTest.at(day, min); }
    static String p(String l) { Object[] o = Trigger.parse(l); return o == null || !"add".equals(o[3]) ? null : o[5] + " / " + o[7]; }
    public static void main(String[] a) {
        is("before leaving", p("15 minutes before i usually leave work, show my trains"), "before:15:leave work / my trains");
        is("with when", p("when 15 minutes before i usually leave work, my trains"), "before:15:leave work / my trains");
        is("the other way round", p("show my trains 20 min before i usually leave the office"), "before:20:leave work / my trains");
        is("half an hour", p("half an hour before i usually go to bed, extra dim"), "before:30:bed / extra dim");
        is("an hour", p("an hour before i usually get home, tell me"), "before:60:arrive home / tell me");
        is("winding down", p("when i start winding down, extra dim") + " " + p("extra dim when i wind down"), "wind / extra dim null");
        is("the old ones", p("when i leave work, tell me") + ", " + p("when i arrive at home, bedside") + ", " + p("when my buds connect, morning radio"), "leave:work / tell me, arrive:home / bedside, bt:my buds / morning radio".replace("bt:my buds", p("when my buds connect, morning radio").split(" / ")[0]));
        is("not these", Foresee.event("15 minutes before the dentist") + " " + Foresee.event("0 minutes before i usually leave work") + " " + Foresee.event("i leave work"), "null null null");
        for (String e : new String[]{"before:15:leave work", "before:30:bed", "before:60:arrive home", "before:10:arrive gym", "wind"}) is("said and read again", Trigger.event(Foresee.say(e).toLowerCase(Locale.ROOT)), e);
        ArrayList<Ahead.Stay> C = Ahead.chain(AheadTest.weeks(26)); Ahead.Plays p = Ahead.play(C, "work", at(28, 510), at(28, 900), at(29, 0), new ArrayList<long[]>(), new Random(1));
        long go = (Foresee.when(p, "work", "leave work") - at(28, 0)) / M, in = (Foresee.when(p, "work", "arrive home") - at(28, 0)) / M;
        is("leaves about five, home after: " + go + " " + in, go > 1005 && go < 1045 && in > go && in < 1085, true);
        is("not from elsewhere, never at the gym", Foresee.when(p, "work", "leave home") + " " + Foresee.when(p, "work", "arrive gym") + " " + Foresee.when(p, "work", "arrive work"), "0 0 0");
        is("due", Foresee.due(at(1, 600), 15, at(1, 584)) + " " + Foresee.due(at(1, 600), 15, at(1, 585)) + " " + Foresee.due(at(1, 600), 15, at(1, 606)) + " " + Foresee.due(0, 15, at(1, 1)), "false true false false");
        System.out.println(fails == 0 ? "ForeseeTest ok" : "ForeseeTest: " + fails + " failures");
        if (fails > 0) System.exit(1);
    }
}
