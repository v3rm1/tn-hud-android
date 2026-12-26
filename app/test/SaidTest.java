package com.tokyonight.hud.live;

import java.util.Calendar;

/** Said: a sentence becomes a row */
public class SaidTest {
    static void is(String what, Object got, Object want) { if (!String.valueOf(want).equals(String.valueOf(got))) { System.out.println("FAIL " + what + ": " + got + ", not " + want); System.exit(1); } }
    static long now;
    static String p(String s) { Said.R r = Said.parse(s, now); return r == null ? "null" : r.kind + "|" + r.name + "|" + r.n + "|" + r.arg + "|" + (r.kind == Said.UNTIL || r.kind == Said.SINCE ? r.at == 0 ? "?" : String.valueOf(Said.days(now, r.at)) : ""); }
    public static void main(String[] a) {
        Calendar k = Calendar.getInstance(); k.set(2026, Calendar.DECEMBER, 26, 14, 20, 0); now = k.getTimeInMillis();
        is("a counter", p("glasses of water, 8 a day"), "0|glasses of water|8||"); is("once", p("vitamins once a day"), "0|vitamins|1||"); is("daily", p("stretch daily"), "0|stretch|1||"); is("open ended", p("count coffees"), "0|coffees|0||");
        is("a countdown", p("days until Norway, 12 Feb"), "1|Norway|0||48"); is("with a dot date", p("days until Norway 1.3."), "1|Norway|0||65"); is("in weeks", p("countdown to the exam in 3 weeks"), "1|the exam|0||21"); is("no date", p("days until Norway"), "1|Norway|0||?"); is("month first", p("days until launch, March 5th 2027"), "1|launch|0||69");
        is("since", p("days since the haircut"), "2|the haircut|0||0"); is("since a day", p("days since the haircut, 1 dec"), "2|the haircut|0||-25");
        is("a line", p("tram 5 from work"), "3|line 5|0|5|"); is("the next bus", p("next bus S12"), "3|line S12|0|S12|"); is("a timer", p("tea, 4 minutes"), "5|tea|4||"); is("a bare timer", p("timer 10 min"), "5|timer|10||"); is("a sum", p("steps to 8000"), "4|steps to 8000|0|steps to 8000|"); is("the charge", p("battery at 22:00"), "4|cell at 22:00|0|cell at 22:00|");
        is("nothing that fits", p("something nice"), "null"); is("no day with that number", p("days until x, 45.13."), "1|x, 45.13|0||?");
        is("asked", Said.asked("add a row for tram 5") + "|" + Said.asked("put days until Norway on my home") + "|" + Said.asked("Row: tea, 4 minutes") + "|" + Said.asked("rows of seats") + "|" + Said.asked("days until christmas"), "tram 5|days until Norway|tea, 4 minutes|null|null");
        Said.R r = new Said.R(Said.COUNT, "water"); r.n = 8; r.done = 3; r.day = Said.days(0, now); is("today's count", Said.value(r, now), "3 of 8"); is("a new day begins at none", Said.value(r, now + 86400000L), "0 of 8");
        r = new Said.R(Said.UNTIL, "x"); r.at = Said.start(now + 86400000L); is("tomorrow", Said.value(r, now), "tomorrow"); is("gone", Said.value(r, now + 4 * 86400000L), "3 days ago");
        System.out.println("SaidTest ok");
    }
}
