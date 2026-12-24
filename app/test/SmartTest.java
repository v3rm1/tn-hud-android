package com.tokyonight.hud.live;

import java.util.ArrayList;
import java.util.Calendar;

/** Smart: baseline, battery forecast, clipboard kinds, what-if */
public class SmartTest {
    static int fail;
    static void is(String what, Object got, Object want) { if (!String.valueOf(got).equals(String.valueOf(want))) { fail++; System.out.println("FAIL " + what + ": " + got + " (want " + want + ")"); } }
    public static void main(String[] a) {
        // baseline
        String h = "";
        for (int d = 1; d <= 6; d++) h = Smart.record(h, "2026120" + d, 8000, 120);
        h = Smart.record(h, "20261207", 100, 130);
        h = Smart.record(h, "20261207", 200, 140);                              // replaces today's line
        is("one line a day", h.split("\n").length, 7);
        is("steps column leaves today out", Smart.column(h, 1, "20261207").length, 6);
        double[] st = Smart.column(h, 1, "20261207"), sc = Smart.column(h, 2, "20261207");
        is("normal day", Smart.deviation("steps", st, 6000, 18 * 60, true), "null");
        is("low steps", Smart.deviation("steps", st, 1500, 20 * 60, true), "steps 0.2x usual");
        is("low steps early", Smart.deviation("steps", st, 100, 10 * 60, true), "null");
        is("high screen", Smart.deviation("screen time", sc, 240, 19 * 60, false), "screen time 2.7x usual");
        is("few days", Smart.deviation("steps", new double[]{8000, 8000}, 100, 20 * 60, true), "null");
        for (int d = 1; d <= 40; d++) h = Smart.record(h, String.format("202601%02d", d), 1, 1);
        is("30 days kept", h.split("\n").length, 30);
        // battery
        long t0 = 1_000_000_000L; String s = "";
        s = Smart.sample(s, t0, 50, false);
        s = Smart.sample(s, t0 + 60000, 49, false);                             // too close: ignored
        is("ignored when close", s.split(",").length, 1);
        s = Smart.sample(s, t0 + 3600000, 40, false);
        is("drain 10 an hour", Smart.drain(s), "10.0");
        is("rise clears", Smart.sample(s, t0 + 7200000, 60, false).split(",").length, 1);
        is("charging clears", Smart.sample(s, t0 + 7200000, 60, true), "");
        is("too short a span", Smart.drain(Smart.sample(Smart.sample("", t0, 50, false), t0 + 600000, 40, false)), "-1.0");
        Calendar k = Calendar.getInstance(); k.set(2026, 11, 24, 20, 0, 0); long n = k.getTimeInMillis();
        is("forecast", Smart.forecast(30, 10, n, "maps", 31), "lasts until 23:00 \u00b7 maps 31%");
        is("forecast no app", Smart.forecast(30, 10, n, "maps", 10), "lasts until 23:00");
        is("above 40", Smart.forecast(60, 10, n, null, 0), "null");
        is("slow drain", Smart.forecast(30, 0.2, n, null, 0), "null");
        // clipboard
        is("ups", Smart.clipKind("1Z999AA10123456784")[0], "track");
        is("digits", Smart.clipKind("123456789012")[0], "track");
        is("url", Smart.clipKind("https://example.com/a?b=1")[0], "url");
        is("date iso", Smart.clipKind("2026-12-30")[0], "date");
        is("date text", Smart.clipKind("30 Dec 18:00")[0], "date");
        is("phone", Smart.clipKind("+49 621 1234567")[0], "phone");
        is("address", Smart.clipKind("Hauptstrasse 12, 68161 Mannheim")[0], "address");
        is("plain text", Smart.clipKind("remember the milk"), "null");
        is("short number is not a parcel", Smart.clipKind("48213"), "null");
        is("multi line", Smart.clipKind("a\nb"), "null");
        // what if
        is("8:40", Smart.parseLeave("what if I leave at 8:40", 0), 520);
        is("5pm", Smart.parseLeave("What if I leave at 5pm?", 0), 1020);
        is("12am", Smart.parseLeave("what if i leave at 12 am", 0), 0);
        is("in 20", Smart.parseLeave("what if i leave in 20 min", 600), 620);
        is("in 2 h", Smart.parseLeave("what if I leave in 2 hours", 600), 720);
        is("other", Smart.parseLeave("what is the weather", 0), -1);
        is("25 oclock", Smart.parseLeave("what if I leave at 25:00", 0), -1);
        k.set(Calendar.HOUR_OF_DAY, 7); k.set(Calendar.MINUTE, 0);
        long mid = k.getTimeInMillis();
        ArrayList<Tomorrow.Ev> E = new ArrayList<Tomorrow.Ev>();
        E.add(new Tomorrow.Ev(mid + 2 * 3600000L, mid + 3 * 3600000L, false, "standup"));      // 09:00
        E.add(new Tomorrow.Ev(mid + 5 * 3600000L, mid + 6 * 3600000L, false, "review"));       // 12:00
        ArrayList<String> w = Smart.whatIf(mid + 100 * 60000L, 30, E, mid);                    // leave 08:40, there 09:10
        is("header", w.get(0), "leave 08:40, 30 min on the way, there at 09:10");
        is("miss", w.get(1), "miss 09:00 standup by 10 min");
        is("make", w.get(2), "make 12:00 review with 170 min to spare");
        is("no events", Smart.whatIf(mid, 30, new ArrayList<Tomorrow.Ev>(), mid).get(1), "no events to make or miss");
        // the morning card
        is("morning first view", Morning.visible(7, "", "20261224", 0, 1000, false), true);
        is("morning still shown after 5 min", Morning.visible(7, "20261224", "20261224", 1000, 1000 + 5 * 60000L, false), true);
        is("morning gone after 15 min", Morning.visible(7, "20261224", "20261224", 1000, 1000 + 16 * 60000L, false), false);
        is("morning tapped", Morning.visible(7, "", "20261224", 0, 1000, true), false);
        is("too early", Morning.visible(4, "", "20261224", 0, 1000, false), false);
        is("too late", Morning.visible(11, "", "20261224", 0, 1000, false), false);
        // the dial
        is("countdown half", Smart.countdown(1000, 1000 + 30 * 60000L, 60), "0.5");
        is("countdown past", Smart.countdown(1000, 500, 60), "-1.0");
        is("countdown far", Smart.countdown(1000, 1000 + 61 * 60000L, 60), "-1.0");
        String sn = Smart.snapSteps("", "20261223", 14, 5000);
        sn = Smart.snapSteps(sn, "20261223", 15, 6000);
        sn = Smart.snapSteps(sn, "20261223", 14, 5200);
        is("ghost replaced", Smart.ghostSteps(sn, "20261223", 14), "5200");
        is("ghost other hour", Smart.ghostSteps(sn, "20261223", 15), "6000");
        is("ghost none", Smart.ghostSteps(sn, "20261222", 14), "-1");
        ArrayList<HomeData.Item> its = new ArrayList<HomeData.Item>();
        HomeData.Item i1 = new HomeData.Item(); i1.id = 5; i1.at = 1000 + 40 * 60000L; its.add(i1);
        HomeData.Item i2 = new HomeData.Item(); i2.id = 6; i2.at = 1000 + 20 * 60000L; its.add(i2);
        HomeData.Item i3 = new HomeData.Item(); i3.id = 0; i3.at = 1000 + 5 * 60000L; its.add(i3);       // a task, not an event
        is("next event", Smart.nextAt(its, 1000, 60), 1000 + 20 * 60000L);
        is("ghost rings NOW", Smart.ghostRings(HomeViews.NOW).length, 1);
        is("ghost rings OPS", Smart.ghostRings(HomeViews.OPS).length, 2);
        is("ghost rings WORLD", Smart.ghostRings(HomeViews.WORLD).length, 0);
        ArrayList<HomeData.Item> tk = new ArrayList<HomeData.Item>();
        for (int q = 0; q < 4; q++) { HomeData.Item x = new HomeData.Item(); x.kind = HomeData.TASK; x.done = q < 1; tk.add(x); }
        is("a quarter done", Smart.donePermille(tk), 250);
        is("no tasks", Smart.donePermille(new ArrayList<HomeData.Item>()), -1);
        System.out.println(fail == 0 ? "SmartTest ok" : "SmartTest " + fail + " failed");
        if (fail > 0) System.exit(1);
    }
}
