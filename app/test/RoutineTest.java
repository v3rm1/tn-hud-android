package com.tokyonight.hud.live;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.util.ArrayList;
import java.util.zip.ZipInputStream;

/** A sentence to a routine of Samsung's: what it says, and the file. */
public class RoutineTest {
    static int fails;
    static void is(String what, Object got, Object want) {
        if (String.valueOf(got).equals(String.valueOf(want))) return;
        System.out.println("FAIL " + what + ": got " + got + ", want " + want); fails++;
    }
    static String of(String l) { String w = Routine.asked(l); if (w == null) return "none"; try { Routine.Spec r = Routine.parse(w); return Routine.say(r) + " > " + r.does; } catch (Trigger.No no) { return "NO"; } }

    public static void main(String[] a) throws Exception {
        is("time, days, place", of("Make a routine: on weekdays at 22:30 if I'm at home, wind down"), "Mon to Fri, at 22:30, at home > [wind down]");
        is("the action first", of("create a routine to wind down every day at 10:30 pm"), "at 22:30 > [wind down]");
        is("the sun", of("make a routine: 30 minutes before sunset, dark mode"), "30 min before sunset > [dark mode]");
        is("at sunrise", of("new routine: at sunrise, wifi on then open spotify"), "at sunrise > [wifi on, open spotify]");
        is("leaving, hours", of("routine: when I leave work after 17:00, tell my pc left work"), "17:00 to 23:59, leaving work > [tell my pc left work]");
        is("a span", of("make a routine that when I plug in between 21:00 and 6:00, wind down"), "21:00 to 6:00, charging > [wind down]");
        is("named days", of("make a routine: on monday and friday at 8, tell my pc start sync"), "Mon, Fri, at 8:00 > [tell my pc start sync]");
        is("a named place", of("make a routine: when I arrive at the climbing hall, do not disturb"), "at climbing hall > [do not disturb]");
        is("days alone", of("make a routine: on weekends, dark mode"), "Sat, Sun > [dark mode]");
        is("while charging at home", of("make a routine: while charging at home, dark mode"), "at home, charging > [dark mode]");
        is("no condition", of("make a routine: wind down"), "NO");
        is("no action", of("make a routine: at 22:30"), "NO");
        is("one it can't have", of("make a routine: when my earbuds connect at 8:00, radio"), "NO");
        is("no such time", of("make a routine: at 25:00, radio"), "NO");
        is("a rule is none", of("when i plug in, wind down"), "none");
        is("nor is talk", of("what is my routine"), "none");
        is("routed", Extra.route("make a routine: on weekdays at 22:30, wind down") + " " + Extra.route("routine: at 8:00, send mia: hi"), "ROUTINE ROUTINE");

        is("Samsung's own Monday, Wednesday, Friday", Routine.days(1 << 1 | 1 << 3 | 1 << 5), 1052688);
        is("the week", Routine.days(Routine.WEEK), 17895697);
        is("quotes", Routine.quote("a \"b\" \\ \n"), "\"a \\\"b\\\" \\\\ \\u000a\"");

        Routine.Spec r = Routine.parse("on weekdays at 22:30 if I'm at home, gr\u00fc\u00dfe");
        ArrayList<Routine.Act> A = new ArrayList<Routine.Act>(); A.add(new Routine.Act("launch_app_v3", "gr\u00fc\u00dfe", Routine.text("launch_type", 2)));
        String b = Routine.body(r, "gr\u00fc\u00dfe", new double[]{49.5, 8.25, 150}, A, 1000);
        is("two conditions, one action", b.split("\"tag\":\"[a-z]").length - 1, 3);
        is("the time", b.contains("{\"KEY\":\"hour\",\"TYPE\":\"STRING\",\"VALUE\":\"22\"},{\"KEY\":\"minute\",\"TYPE\":\"STRING\",\"VALUE\":\"30\"}"), true);
        is("the place", b.contains("\"VALUE\":\"49.5\"") && b.contains("{\"KEY\":\"is_leaving\",\"TYPE\":\"BOOLEAN\",\"VALUE\":\"false\"}"), true);
        ZipInputStream z = new ZipInputStream(new ByteArrayInputStream(Routine.file(b))); z.getNextEntry(); ByteArrayOutputStream o = new ByteArrayOutputStream(); for (int k; (k = z.read()) >= 0; ) o.write(k);
        byte[] f = o.toByteArray(); String head = new String(f, 0, 512, "UTF-8").trim(); int size = Integer.parseInt(head.replaceAll(".*\"body_size\":(\\d+).*", "$1"));
        is("read back by the head's sizes", new String(f, 512, size, "UTF-8"), b);
        is("the foot", new String(f, 512 + size, f.length - 512 - size, "UTF-8"), "{\"resource_table\":[]}");
        System.out.println(fails == 0 ? "RoutineTest ok" : "RoutineTest: " + fails + " failures");
        if (fails > 0) System.exit(1);
    }
}
