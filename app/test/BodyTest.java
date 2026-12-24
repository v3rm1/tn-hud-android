package com.tokyonight.hud.live;

/** Body's floors: a day at a place, one altitude a minute */
public class BodyTest {
    static int fail;
    static float base, before; static int floor, up;
    static void is(String what, Object got, Object want) { if (!String.valueOf(got).equals(String.valueOf(want))) { fail++; System.out.println("FAIL " + what + ": " + got + " (want " + want + ")"); } }
    static void arrive(float alt) { base = before = alt; floor = up = 0; }
    static void see(float alt, float minutes) {
        base = Body.rebase(base, before, alt, minutes); before = alt;
        int f = Body.floorOf(alt - base, floor);
        if (f > floor) up += f - floor;
        floor = f;
    }
    public static void main(String[] a) {
        arrive(100); see(103.1f, 1);
        is("one floor up", floor, 1);
        see(109.3f, 1); is("two more by lift", floor + " " + up, "3 3");
        see(100, 1); is("down again, climbs kept", floor + " " + up, "0 3");

        arrive(100); for (int i = 1; i <= 600; i++) see(100 + 0.14f * i, 1);
        is("ten hours of falling pressure is no climb", floor + " " + up, "0 0");
        see(before + 3.1f, 1); is("a floor after the drift", floor, 1);
        for (int i = 0; i < 300; i++) see(before - 0.14f, 1);
        is("drift upstairs keeps the floor", floor + " " + up, "1 1");

        arrive(100); for (int i = 0; i < 500; i++) see(100 + (i % 2 == 0 ? 0.3f : -0.2f), 1);
        is("sensor noise", floor + " " + up, "0 0");
        arrive(100); see(101.4f, 1); see(100, 1); is("a slammed door", floor + " " + up, "0 0");
        arrive(100); see(100.5f, 1); see(103.1f, 1); is("stairs across two readings", floor, 1);

        arrive(100); see(106, 60); is("an hour unseen: the weather", floor, 0);
        arrive(100); see(103.1f, 5); is("five minutes unseen: a floor", floor, 1);
        arrive(100); see(96.9f, 1); is("the cellar", floor + " " + up, "-1 0");
        System.out.println(fail == 0 ? "BodyTest ok" : "BodyTest " + fail + " failed");
        if (fail > 0) System.exit(1);
    }
}
