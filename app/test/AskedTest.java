package com.tokyonight.hud.live;

import java.util.ArrayList;

/** Asked: what is a question, and when one comes back */
public class AskedTest {
    static void is(String what, Object got, Object want) { if (!String.valueOf(want).equals(String.valueOf(got))) { System.out.println("FAIL " + what + ": " + got); System.exit(1); } }
    static Asked.Q q(long at, String who, String text) { Asked.Q q = new Asked.Q(); q.at = at; q.pkg = "wa"; q.who = who; q.text = text; return q; }

    public static void main(String[] a) {
        is("a question among others", Asked.question("Hi! Can you bring the drill on Friday? Thanks"), "Can you bring the drill on Friday?");
        is("with a smile after it", Asked.question("kommst du morgen mit? \uD83D\uDE42"), "kommst du morgen mit?");
        is("none", Asked.question("see you tomorrow"), null); is("small talk", Asked.question("How are you?"), null); is("a grunt", Asked.question("ok?"), null); is("a link's question mark", Asked.question("https://x.y/a?b=c look at this"), null);
        long h = 3600000L, day = 100 * 24 * h; Asked.Q x = q(day - 10 * h, "Mia", "coming?");
        is("not a day yet", Asked.due(x, day + 10 * h, day), false); is("a day later", Asked.due(x, day + 15 * h, day), true);
        x = q(day - 20 * h, "Mia", "coming?"); is("not at six in the morning", Asked.due(x, day + 6 * h, day), false);
        x.shown = day; is("all that day", Asked.due(x, day + 20 * h, day), true); is("not the next", Asked.due(x, day + 34 * h, day + 24 * h), false);
        ArrayList<Asked.Q> L = new ArrayList<Asked.Q>(); Asked.put(L, q(1, "Mia", "one?")); Asked.put(L, q(2, "Tom", "two?")); Asked.put(L, q(3, "Mia", "three?")); Asked.put(L, q(2, "Mia", "old?"));
        is("each one's newest", L.size() + L.get(1).text, "2three?"); is("kept and read", Asked.Q.read(L.get(0).keep()).keep(), L.get(0).keep());
        is("closed", Asked.close(L, "wa", "Mia", 5) + " " + L.size(), "true 1"); is("none of theirs", Asked.close(L, "wa", "Ann", 5), false);
        System.out.println("AskedTest ok");
    }
}
