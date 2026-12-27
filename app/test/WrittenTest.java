package com.tokyonight.hud.live;

import java.util.ArrayList;

/** Written, Awaited, Begun: a message sent or left, whose chat it is, and when it comes back */
public class WrittenTest {
    static void is(String what, Object got, Object want) { if (!String.valueOf(want).equals(String.valueOf(got))) { System.out.println("FAIL " + what + ": " + got); System.exit(1); } }

    public static void main(String[] a) {
        is("the app took it", Written.sent("see you at eight", "", 5000), true); is("you deleted it", Written.sent("s", "", 80), false);
        is("still there", Written.sent("see you", "see yo", 5000), false); is("nothing was there", Written.sent("", "", 5000), false);
        Written.Known k = new Written.Known() { public boolean is(String s) { return s.equals("Mia Berg") || s.equals("Tom"); } };
        is("the chat's name", Written.name("App on screen: com.whatsapp\n[BTN] Navigate up\nMia Berg\nonline\n[BTN] Video call", "com.whatsapp", k), "Mia Berg");
        is("another app is in front", Written.name("App on screen: com.maps\nMia Berg", "com.whatsapp", k), null);
        is("a name further down is a message's", Written.name("App on screen: com.whatsapp\nBoard games\nAnna, Tom, You\n[BTN] Call\n[BTN] More\nToday\nTom\nfriday?", "com.whatsapp", k), null);
        is("no screen", Written.name(null, "com.whatsapp", k), null);

        is("worth keeping", Begun.worth("I can bring the wine"), true); is("a word", Begun.worth("okaaaaaaaaaaaay"), false); is("a slip", Begun.worth("ok so"), false);
        long m = 60000L; is("not at once", Begun.due(0, 5 * m), false); is("ten minutes later", Begun.due(0, 10 * m), true); is("not the next day", Begun.due(0, 24 * 60 * m), false);

        long h = 60 * m, day = 100 * 24 * h; Asked.Q q = new Asked.Q(); q.at = day - 40 * h; q.pkg = "wa"; q.who = "Mia"; q.text = "are you coming?";
        is("not after a day and a half", Asked.due(q, day + 7 * h, day, Awaited.OPEN, Awaited.KEEP), false); is("two days later", Asked.due(q, day + 10 * h, day, Awaited.OPEN, Awaited.KEEP), true);
        q.shown = day; is("once", Asked.due(q, day + 34 * h, day + 24 * h, Awaited.OPEN, Awaited.KEEP), false);
        ArrayList<Asked.Q> L = new ArrayList<Asked.Q>(); L.add(q);
        is("kept and read", Asked.lines(Asked.list(Asked.lines(L), day, Awaited.KEEP)), Asked.lines(L)); is("gone after five days", Asked.list(Asked.lines(L), q.at + Awaited.KEEP, Awaited.KEEP).size(), 0);
        is("an answer from before isn't one", Asked.close(L, "wa", "Mia", q.at - 1), false); is("their message closes it", Asked.close(L, "wa", "Mia", q.at + 1), true);
        System.out.println("WrittenTest ok");
    }
}
