package com.tokyonight.hud.live;

import java.util.Calendar;

/** Backward: what comes before an event */
public class BackwardTest {
    static int fail;
    static void is(String what, Object got, Object want) { if (!String.valueOf(got).equals(String.valueOf(want))) { fail++; System.out.println("FAIL " + what + ": " + got + " (want " + want + ")"); } }
    static final long M = 60000L;
    static long at(int h, int m) { Calendar k = Calendar.getInstance(); k.set(2026, 5, 10, h, m, 0); k.set(Calendar.MILLISECOND, 0); return k.getTimeInMillis(); }
    static String all(Backward.In in) { StringBuilder b = new StringBuilder(); for (Backward.Step s : Backward.steps(in)) b.append(b.length() > 0 ? ", " : "").append(s.name).append(' ').append(Tomorrow.hm(s.at)).append(s.wrong == null ? "" : " (" + s.wrong + ")"); return b.toString(); }
    static Backward.In in(int h, int m, int travel) { Backward.In i = new Backward.In(); i.start = at(h, m); i.now = at(9, 0); i.travel = travel; i.fromHome = true; return i; }
    public static void main(String[] a) {
        is("from home, past lunch", all(in(15, 0, 25)), "eat 13:30, get ready 14:00, leave 14:30");
        is("no meal near", all(in(11, 30, 25)), "get ready 10:30, leave 11:00");
        Backward.In i = in(11, 30, 25); i.fromHome = false;
        is("not at home: just leave", all(i), "leave 11:00");
        is("nowhere to go", all(in(11, 30, 0)), "");
        i = in(11, 30, 25); i.now = at(10, 45);
        is("too late to get ready", all(i), "get ready 10:30 (15 min ago), leave 11:00");
        i = in(11, 30, 25); i.busy.add(new Object[]{at(10, 0), at(10, 40), "standup"});
        is("in another event", all(i), "get ready 10:30 (during standup), leave 11:00");
        i = in(11, 30, 25); i.charge = 40;
        is("a charge alongside", all(i), "plug in 10:20, get ready 10:30, leave 11:00");
        i = in(9, 0, 25); i.now = at(9, 0) - 12 * 60 * M; i.wake = true; i.alarm = at(8, 0);
        is("in the morning, with the alarm too late", all(i), "wake up 07:15 (alarm is 08:00), eat 07:30, get ready 08:00, leave 08:30");
        is("asked", Backward.parse("Work back from the dentist?") + "|" + Backward.parse("plan backwards from my flight") + "|" + Backward.parse("go back from here"), "dentist|flight|null");
        System.out.println(fail == 0 ? "BackwardTest ok" : "BackwardTest " + fail + " failed");
        if (fail > 0) System.exit(1);
    }
}
