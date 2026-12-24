package com.tokyonight.hud.live;

import java.util.ArrayList;

/** Demo: phrases, recording rules, storage */
public class DemoTest {
    static int fail;
    static void is(String what, Object got, Object want) { if (!String.valueOf(got).equals(String.valueOf(want))) { fail++; System.out.println("FAIL " + what + ": " + got + " (want " + want + ")"); } }
    public static void main(String[] a) {
        is("learn", Demo.isLearn("Learn this") && Demo.isLearn("record a demo") && !Demo.isLearn("learn german"), true);
        is("done named", Demo.doneName("Done, call it Order Coffee!"), "order coffee");
        is("done bare", Demo.doneName("done"), "");
        is("save as", Demo.doneName("save it as morning run"), "morning run");
        is("not done", Demo.doneName("what is the time"), "null");
        is("replay", Demo.runName("replay order coffee"), "order coffee");
        is("forget", Demo.forgetName("forget demo order coffee"), "order coffee");
        is("show", Demo.showName("show demo order coffee"), "order coffee");
        is("list", Demo.isList("demos"), true);
        ArrayList<Demo.Step> L = new ArrayList<Demo.Step>();
        Demo.add(L, "com.cafe", "tap", "Order", "");
        Demo.add(L, "com.cafe", "tap", "Order", "");
        Demo.add(L, "com.cafe", "tap", "", "");
        Demo.add(L, "com.cafe", "type", "Name", "A");
        Demo.add(L, "com.cafe", "type", "Name", "Anna");
        Demo.add(L, "com.cafe", "tap", "Pay | now", "");
        is("deduped", L.size(), 3);
        is("typing replaced", L.get(1).text, "Anna");
        ArrayList<Demo.Step> B = Demo.decode(Demo.encode(L));
        is("round trip", B.size() + " " + B.get(2).label + " " + B.get(1).kind + " " + B.get(1).text, "3 Pay / now type Anna");
        is("describe", Demo.describe(B).split("\n")[1], "2. type \"Anna\" in Name (cafe)");
        for (int i = 0; i < 80; i++) Demo.add(L, "p", "tap", "b" + i, "");
        is("capped", L.size(), 60);
        String s = Demo.put("", "a", "x");
        s = Demo.put(s, "b", "y");
        s = Demo.put(s, "a", "z");
        is("put replaces", Demo.get(s, "a") + Demo.get(s, "b") + " " + Demo.names(s), "zy [b, a]");
        is("drop", Demo.names(Demo.drop(s, "a")).toString(), "[b]");
        is("key", Demo.key("  Order, Coffee! "), "order coffee");
        System.out.println(fail == 0 ? "DemoTest ok" : "DemoTest " + fail + " failed");
        if (fail > 0) System.exit(1);
    }
}
