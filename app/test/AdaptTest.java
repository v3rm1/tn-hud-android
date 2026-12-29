package com.tokyonight.hud.live;

/** Which view the launcher chooses, and why. */
public class AdaptTest {
    static int fails;
    static void is(String what, Object got, Object want) {
        if (String.valueOf(got).equals(String.valueOf(want))) return;
        System.out.println("FAIL " + what + ": got " + got + ", want " + want); fails++;
    }
    static String of(Adapt.Now n) { Adapt.Pick p = Adapt.decide(n); return HomeViews.NAMES[p.view] + ": " + p.why; }
    public static void main(String[] a) {
        Adapt.Now n = new Adapt.Now(); n.place = "home";
        is("nothing on", of(n), "NOW: nothing else asks for the screen");
        n.picks = new float[]{1, 0, 5, 0}; is("what you usually pick", of(n), "FOCUS: you usually pick focus at home around this time");
        n.plan = "dinner"; n.planMin = 50; is("a plan elsewhere comes first", of(n), "WORLD: dinner in 50 min, and it is elsewhere");
        n.planMin = 200; is("later it doesn't", of(n).startsWith("FOCUS"), true);
        n.planMin = 50; n.trouble = true; is("trouble before a plan", of(n).startsWith("OPS"), true);
        n.busy = "an event"; is("an event that is on", of(n), "FOCUS: an event is on");
        n.focus = true; is("focus first", of(n), "FOCUS: you are focusing");
        Adapt.Now o = new Adapt.Now(); o.out = true; is("out", of(o), "WORLD: you are out");
        o.picks = new float[]{6, 1, 0, 0}; is("out, but you want NOW", of(o), "NOW: you usually pick now when you are out, around this time");
        n = new Adapt.Now(); n.place = "work"; n.leaving = true; is("about to leave", of(n), "WORLD: you usually leave within half an hour from now");
        is("three are too few", Adapt.learnt(new float[]{0, 3, 0, 0}), -1);
        is("no clear one", Adapt.learnt(new float[]{4, 4, 0, 0}), -1);
        is("asked", Adapt.asked("Why this view?") && Adapt.asked("forget what the launcher learnt") && !Adapt.asked("why is my battery draining"), true);
        is("routed", Extra.route("why this view") + " " + Extra.route("trust this wifi") + " " + Extra.route("why is my phone hot") + " " + Extra.route("how does my day go"), "ADAPT TRUST WHY FORECAST");
        System.out.println(fails == 0 ? "AdaptTest ok" : "AdaptTest: " + fails + " failures");
        if (fails > 0) System.exit(1);
    }
}
