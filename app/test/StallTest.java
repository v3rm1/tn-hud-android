package com.tokyonight.hud.live;

import java.util.ArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/** What must not hold the main thread, who held it when something did, and the room a figure needs */
public class StallTest {
    static void is(String what, Object got, Object want) { if (!String.valueOf(want).equals(String.valueOf(got))) { System.out.println("FAIL " + what + ": " + got + ", not " + want); System.exit(1); } }

    static StackTraceElement at(String cls, String m, int line) { return new StackTraceElement(cls, m, "X.java", line); }
    static Rofi.Row row(int kind, String label) { return new Rofi.Row(kind, label, null, null, null); }

    public static void main(String[] a) throws Exception {
        // of the letters typed while one is read, only the last is read
        final ArrayList<String> did = new ArrayList<String>(); final CountDownLatch in = new CountDownLatch(1), go = new CountDownLatch(1), end = new CountDownLatch(1);
        Bg.Newest n = new Bg.Newest("test");
        n.ask(new Runnable() { public void run() { in.countDown(); try { go.await(5, TimeUnit.SECONDS); } catch (InterruptedException e) { did.add("cut"); } did.add("a"); } });
        in.await(5, TimeUnit.SECONDS);
        n.ask(new Runnable() { public void run() { did.add("an"); } });
        n.ask(new Runnable() { public void run() { did.add("ann"); end.countDown(); } });
        go.countDown(); is("the last is read", end.await(5, TimeUnit.SECONDS), true); is("the one between is not", did, "[a, ann]");

        // what was found for the letters before stays while it fits; what only fits those letters goes
        ArrayList<Rofi.Row> had = new ArrayList<Rofi.Row>(); had.add(row(Rofi.Row.CONTACT, "Anna")); had.add(row(Rofi.Row.CONTACT, "Andrea")); had.add(row(Rofi.Row.CONVERT, "ann = 3")); had.add(row(Rofi.Row.WEB, "ann"));
        ArrayList<Rofi.Row> s = Rofi.still(had, "Ann"); is("one still fits", s.size(), 1); is("it is Anna", s.get(0).label, "Anna");

        // who held it
        StackTraceElement[] st = {at("android.os.BinderProxy", "transactNative", -2), at("android.content.ContentResolver", "query", 9), at("com.tokyonight.hud.live.Search", "contacts", 353), at("com.tokyonight.hud.live.Rofi", "refresh", 174), at("android.os.Looper", "loop", 1)};
        is("the way there", Jank.culprit(st), "Search.contacts:353 < Rofi.refresh:174 in BinderProxy.transactNative");
        is("Android alone", Jank.culprit(new StackTraceElement[]{at("android.view.ViewRootImpl", "draw", 1)}), "Android: ViewRootImpl.draw");
        is("nothing", Jank.culprit(new StackTraceElement[0]), "?");
        is("none held", Jank.heldBy(), ""); Jank.held("x", 90); Jank.held("x", 200); Jank.held("y", 100);
        is("the longest first", Jank.heldBy().indexOf("2 times, worst 200 ms: x") < Jank.heldBy().indexOf("1 times, worst 100 ms: y") && Jank.heldBy().contains("2 times, worst 200 ms: x"), true);

        // a figure needs 172 under the rows: a window of 142 has no room for it, whatever it grows to later
        int exact = 0x40000000, free = 0;
        is("room", HomeTimeline.roomy(exact, 400, 142, 142, 172, true), 400); is("no room", HomeTimeline.roomy(exact, 300, 142, 142, 172, true), 142);
        is("none wanted", HomeTimeline.roomy(exact, 400, 142, 142, 172, false), 142); is("not told the height", HomeTimeline.roomy(free, 400, 142, 142, 172, true), 142);
        System.out.println("StallTest ok");
    }
}
