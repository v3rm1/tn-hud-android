package com.tokyonight.hud.live;

public class KbFactsTest {
    static int fail;
    static void is(String what, Object got, Object want) { if (!String.valueOf(got).equals(String.valueOf(want))) { fail++; System.out.println("FAIL " + what + ": " + got + " (want " + want + ")"); } }

    public static void main(String[] a) {
        is("plain question", KbFacts.question("When is the dentist?"), "When is the dentist?");
        is("last sentence", KbFacts.question("Hey! Hope you're well. Are you free on Friday?"), "Are you free on Friday?");
        is("no mark, opens like one", KbFacts.question("what time are we meeting"), "what time are we meeting");
        is("german", KbFacts.question("Wann kommst du heute?"), "Wann kommst du heute?");
        is("a statement", KbFacts.question("See you at eight"), "null");
        is("too short", KbFacts.question("?"), "null");
        is("null", KbFacts.question(null), "null");
        is("long chat is not a question", KbFacts.question("what " + new String(new char[200]).replace('\0', 'x')), "null");
        is("clean cuts", KbFacts.clean("a   b\nc d e f g", 7), "a b c\u2026");
        is("clean keeps short", KbFacts.clean(" ok ", 10), "ok");
        System.out.println(fail == 0 ? "KbFactsTest ok" : fail + " failed");
        if (fail > 0) System.exit(1);
    }
}
