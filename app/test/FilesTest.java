package com.tokyonight.hud.live;

/** Files and Ways: what is looked for, and a name in an event */
public class FilesTest {
    static void is(String what, Object got, Object want) { if (!String.valueOf(want).equals(String.valueOf(got))) { System.out.println("FAIL " + what + ": " + got); System.exit(1); } }

    public static void main(String[] a) {
        is("only files", java.util.Arrays.toString(Files.words("file rent 2026")), "[rent 2026, all]");
        is("also files", java.util.Arrays.toString(Files.words(" invoice ")), "[invoice, null]");
        is("too short", Files.words("in"), null); is("a command", Files.words("$ ls -la"), null); is("a word that begins so", java.util.Arrays.toString(Files.words("filet")), "[filet, null]");
        is("words in order, marks as they are", Files.like("rent 50%_a"), "%rent%50\\%\\_a%");
        is("the last folder", Files.where("Documents/bank/"), "bank"); is("none", Files.where(null), "");
        is("a name in a title", Ways.names("dinner with mia", "Mia"), true); is("not inside a word", Ways.names("Miami trip", "Mia"), false);
        System.out.println("FilesTest ok");
    }
}
