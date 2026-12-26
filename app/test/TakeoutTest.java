package com.tokyonight.hud.live;

/** Takeout: what is dropped into another app */
public class TakeoutTest {
    static void is(String what, String got, String want) { if (!want.equals(got)) { System.out.println("FAIL " + what + ": " + got); System.exit(1); } }

    public static void main(String[] a) {
        is("an event", Takeout.text(true, "dentist", "Mon 28 Dec 10:30", "Q7 24\nMannheim", null, "x"), "dentist, Mon 28 Dec 10:30, Q7 24 Mannheim");
        is("an event without a place", Takeout.text(true, "standup", "Mon 28 Dec 09:00", null, null, ""), "standup, Mon 28 Dec 09:00");
        is("a message, not who sent it", Takeout.text(false, "Mia", "", null, " at seven? ", "at seven?"), "at seven?");
        is("a task", Takeout.text(false, "water the plants", "", null, null, "due 18:00"), "water the plants");
        System.out.println("TakeoutTest ok");
    }
}
