package com.tokyonight.hud.live;

import java.util.ArrayList;
import java.util.Calendar;

/** Slots: the request, the fit */
public class SlotsTest {
    static int fail;
    static void is(String what, Object got, Object want) { if (!String.valueOf(got).equals(String.valueOf(want))) { fail++; System.out.println("FAIL " + what + ": " + got + " (want " + want + ")"); } }
    static long at(Calendar k, int dayAdd, int h, int m) { Calendar c = (Calendar) k.clone(); c.add(Calendar.DAY_OF_YEAR, dayAdd); c.set(Calendar.HOUR_OF_DAY, h); c.set(Calendar.MINUTE, m); c.set(Calendar.SECOND, 0); c.set(Calendar.MILLISECOND, 0); return c.getTimeInMillis(); }
    public static void main(String[] a) {
        Calendar k = Calendar.getInstance(); k.set(2026, 11, 24, 9, 0, 0); k.set(Calendar.MILLISECOND, 0);     // Thursday 09:00
        long now = k.getTimeInMillis();
        Slots.Req r = Slots.parse("find 45 minutes for the dentist this week", now);
        is("duration", r == null ? "null" : r.dur, 45);
        is("title", r == null ? "null" : r.title, "dentist");
        r = Slots.parse("find an hour for lunch with Anna tomorrow", now);
        is("an hour", r == null ? "null" : r.dur + " " + r.title, "60 lunch with anna");
        is("tomorrow starts then", r == null ? "null" : (r.from >= at(k, 1, 0, 0)) + " " + (r.to - at(k, 1, 0, 0)) / 86400000L, "true 1");
        r = Slots.parse("find time for a run", now);
        is("time default", r == null ? "null" : r.dur + " " + r.title, "60 run");
        r = Slots.parse("schedule 2 hours for the report", now);
        is("hours", r == null ? "null" : r.dur, 120);
        is("not a request", Slots.parse("find my keys", now), "null");
        is("not a request 2", Slots.parse("what is the weather", now), "null");
        is("book second", Slots.bookIndex("book the second"), 1);
        is("book 3", Slots.bookIndex("book option 3"), 2);
        is("book other", Slots.bookIndex("book a table"), -1);
        // the fit: today busy 09:30-12:00 and 13:00-17:30; tomorrow free
        ArrayList<Tomorrow.Ev> E = new ArrayList<Tomorrow.Ev>();
        E.add(new Tomorrow.Ev(at(k, 0, 9, 30), at(k, 0, 12, 0), false, "a"));
        E.add(new Tomorrow.Ev(at(k, 0, 13, 0), at(k, 0, 17, 30), false, "b"));
        E.add(new Tomorrow.Ev(at(k, 1, 8, 0), at(k, 1, 23, 0), true, "all day"));
        ArrayList<long[]> S = Slots.find(E, 45, now + 30 * 60000L, at(k, 3, 0, 0), 3);
        is("three days, one each", S.size(), 3);
        is("45 minutes does not fit the lunch gap (room round both leaves 30); first is after the last event", S.size() > 0 ? Tomorrow.hm(S.get(0)[0]) + "-" + Tomorrow.hm(S.get(0)[1]) : "none", "17:45-18:30");
        ArrayList<long[]> S30 = Slots.find(E, 30, now + 30 * 60000L, at(k, 1, 0, 0), 3);
        is("30 minutes fits the lunch gap", S30.size() > 0 ? Tomorrow.hm(S30.get(0)[0]) + "-" + Tomorrow.hm(S30.get(0)[1]) : "none", "12:15-12:45");
        is("tomorrow from 08:00", S.size() > 1 ? Tomorrow.hm(S.get(1)[0]) : "none", "08:00");
        is("a long one does not fit today", Slots.find(E, 120, now + 30 * 60000L, at(k, 1, 0, 0), 3).size(), 0);
        is("first fit after a late start", Slots.find(new ArrayList<Tomorrow.Ev>(), 30, at(k, 0, 18, 50), at(k, 1, 0, 0), 3).size(), 0);
        System.out.println(fail == 0 ? "SlotsTest ok" : "SlotsTest " + fail + " failed");
        if (fail > 0) System.exit(1);
    }
}
