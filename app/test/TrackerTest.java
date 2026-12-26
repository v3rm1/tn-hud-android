package com.tokyonight.hud.live;

/** Tracker's GPS on an automatic path: one check a minute, outdoors or without a sky */
public class TrackerTest {
    static int fail;
    static boolean on; static long now, point, rested; static int gpsMinutes;
    static void is(String what, Object got, Object want) { if (!String.valueOf(got).equals(String.valueOf(want))) { fail++; System.out.println("FAIL " + what + ": " + got + " (want " + want + ")"); } }
    static void set() { on = true; now = point = 1000000L; rested = 0; gpsMinutes = 0; }
    static void walk(int minutes, boolean sky, boolean wifi) {
        for (int i = 0; i < minutes; i++) {
            now += 60000L;
            if (on) { gpsMinutes++; if (sky) point = now; }
            boolean want = Tracker.wantGps(on, now, point, rested, wifi);
            if (want && !on) point = now;
            if (!want && on) rested = now;
            on = want;
        }
    }
    public static void main(String[] a) {
        set(); walk(60, true, false); is("an hour outdoors: always on", gpsMinutes, 60);
        set(); walk(2, false, false); is("two minutes under a bridge", on, true);
        walk(1, false, false); is("three minutes without a point: rests", on, false);
        walk(4, false, false); is("still resting", on, false);
        walk(1, false, false); is("tries again after five", on, true);
        walk(10, true, false); is("back outdoors: stays on", on, true);
        set(); walk(80, false, false); is("80 minutes indoors: 3 in every 8", gpsMinutes, 30);
        set(); walk(60, false, true); is("indoors on Wi-Fi: no retries", gpsMinutes, 3);
        walk(1, false, false); is("leaving the Wi-Fi: on at the next minute", on, true);
        int looks = 0; for (int i = 0; i < 3; i++) looks = Tracker.count(looks, 20000);
        is("three looks in a minute: enough", Tracker.mayLook(looks, 20000), false);
        is("ten minutes later: again", Tracker.mayLook(looks, 10 * 60000L), true);
        is("a look after a quiet while counts as the first", Tracker.count(looks, 10 * 60000L), 1);
        System.out.println(fail == 0 ? "TrackerTest ok" : "TrackerTest " + fail + " failed");
        if (fail > 0) System.exit(1);
    }
}
