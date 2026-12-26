package com.tokyonight.hud.live;

/** Screening: which calls never ring */
public class ScreeningTest {
    static void is(String what, boolean got, boolean want) { if (got != want) { System.out.println("FAIL " + what + ": " + got); System.exit(1); } }

    public static void main(String[] a) {
        is("refused three times", Screening.unwanted(false, 3, 0, 0), true);
        is("refused twice", Screening.unwanted(false, 2, 0, 0), false);
        is("a contact, however often", Screening.unwanted(true, 9, 0, 0), false);
        is("called by you once", Screening.unwanted(false, 5, 1, 0), false);
        is("talked to once", Screening.unwanted(false, 5, 0, 1), false);
        System.out.println("ScreeningTest ok");
    }
}
