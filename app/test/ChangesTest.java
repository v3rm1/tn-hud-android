package com.tokyonight.hud.live;

import java.util.Arrays;

/** Changes: when something read is read again; Exits: why Android closed TN-HUD, in words */
public class ChangesTest {
    static void is(String what, Object got, Object want) { if (!String.valueOf(want).equals(String.valueOf(got))) { System.out.println("FAIL " + what + ": " + got + ", wanted " + want); System.exit(1); } }

    public static void main(String[] a) {
        long t = 1000000000L, m = 60000L;
        is("never read", Changes.due(true, 1, 1, 0, 0, t, 0), true);
        is("nothing changed", Changes.due(true, 1, 1, t, 0, t + 14 * m, 0), false);
        is("changed", Changes.due(true, 2, 1, t, 0, t + 1, 0), true);
        is("an event is over", Changes.due(true, 1, 1, t, t + m, t + m, 0), true);
        is("held long enough", Changes.due(true, 1, 1, t, 0, t + 15 * m, 0), true);
        is("the clock put back", Changes.due(true, 1, 1, t, 0, t - m, 0), true);
        is("not watched: on time, as before", Changes.due(false, 1, 1, t, 0, t + m, m) + " " + Changes.due(false, 1, 1, t, 0, t + m - 1, m), "true false");
        is("updated, stopped by hand, ended by itself", Exits.why(16, null) + " " + Exits.why(10, null) + " " + Exits.why(1, null), "null null null");
        is("memory limit", Exits.why(13, "MemoryLimiter:AnonSwap"), "used more memory than Android allows an app");
        is("freeze", Exits.why(6, "Input dispatching timed out"), "stopped answering");
        is("where it stood", Exits.stuck(Arrays.asList("\"Signal Catcher\" daemon", "  at x.Y.z(Y.java:1)", "\"main\" prio=5", "  | group", "  at android.os.MessageQueue.nativePollOnce(Native method)",
                "  at com.tokyonight.hud.live.HomeData.day(HomeData.java:240)", "\"other\"", "  at com.tokyonight.hud.live.No.no(No.java:2)")), "HomeData.day:240");
        is("not in its own code", Exits.stuck(Arrays.asList("\"main\" prio=5", "  at android.os.BinderProxy.transactNative(Native method)", "\"b\"")), "BinderProxy.transactNative");
        System.out.println("ChangesTest ok");
    }
}
