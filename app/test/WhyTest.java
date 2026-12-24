package com.tokyonight.hud.live;

import java.util.ArrayList;

/** Why (topics and evidence text), Repair (plan) */
public class WhyTest {
    static int fail;
    static void is(String what, Object got, Object want) { if (!String.valueOf(got).equals(String.valueOf(want))) { fail++; System.out.println("FAIL " + what + ": " + got + " (want " + want + ")"); } }
    public static void main(String[] a) {
        is("battery", Why.topic("why is my battery draining so fast"), "battery");
        is("battery 2", Why.topic("why does my phone die so quickly"), "battery");
        is("hot", Why.topic("why is my phone hot"), "hot");
        is("slow", Why.topic("why is it so laggy"), "slow");
        is("held who", Why.topic("why didn't i get a message from anna?"), "held:anna");
        is("held any", Why.topic("why didn't i get any notifications"), "held:");
        is("not why", Why.topic("what is the weather"), "null");
        is("why else", Why.topic("why is the sky blue"), "null");
        String b = Why.battery(30, 10, "maps", 40, 40f, false, false);
        is("battery line", b.startsWith("30% now, losing 10.0% an hour"), true);
        is("battery names the app", b.contains("maps, 40% of screen-on time"), true);
        is("battery warm", b.contains("warm: 40.0"), true);
        is("battery saver hint", b.contains("battery saver is off"), true);
        is("battery lasts", b.contains("about 3.0 hours"), true);
        is("charging", Why.battery(50, 0, null, 0, Float.NaN, true, false), "It is charging at 50%. Nothing is draining it now.");
        is("no drain yet", Why.battery(50, -1, null, 0, Float.NaN, false, false).contains("no steady drain measured yet"), true);
        is("heat while charging", Why.heat(41f, true, null, 0, 0).contains("it is charging"), true);
        is("heat no cause", Why.heat(36f, false, null, 0, 0).contains("no sign of a cause"), true);
        is("slow ram", Why.slow(90, 50L << 30, 256L << 30, 0, false, null).contains("memory is 90% used"), true);
        is("slow normal", Why.slow(40, 50L << 30, 256L << 30, 0, false, null).startsWith("Memory, storage"), true);
        ArrayList<String> r = Why.held(true, "15:30", false, true, false, false, false, false, 0.9f, true);
        is("held reasons", r.size(), 3);
        is("held focus", r.get(0), "focus is on until 15:30: only starred people and alarms pass");
        is("held none", Why.held(false, "", false, false, false, false, false, false, 0.1f, true).size(), 0);
        is("listener off first", Why.held(false, "", false, false, false, false, false, false, 0, false).get(0).startsWith("TN-HUD's notification access is off"), true);
        is("fix it", Repair.is("fix it"), true);
        is("what's wrong", Repair.is("what's wrong with you?"), true);
        is("not repair", Repair.is("fix the shopping list"), false);
        ArrayList<Repair.Fix> f = Repair.plan(false, true, true, true, true, true, true, 0, 0);
        is("listener first", f.size() + " " + f.get(0).action, "1 android.settings.ACTION_NOTIFICATION_LISTENER_SETTINGS");
        is("all well", Repair.plan(true, true, true, true, true, true, true, 0, 0).size(), 0);
        is("termux not allowed", Repair.plan(true, true, true, true, true, true, false, 0, 0).get(0).action, "null");
        is("many incidents", Repair.plan(true, true, true, true, true, true, true, 0, 6).size(), 1);
        is("handles", Extra.handles("why is my battery draining") && Extra.handles("fix it") && Extra.handles("what if I leave at 8:40"), true);
        is("does not handle", Extra.handles("what is the weather"), false);
        System.out.println(fail == 0 ? "WhyTest ok" : "WhyTest " + fail + " failed");
        if (fail > 0) System.exit(1);
    }
}
