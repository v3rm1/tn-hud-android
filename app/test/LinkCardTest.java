package com.tokyonight.hud.live;

public class LinkCardTest {
    static int fail;
    static void is(String what, Object got, Object want) { if (!String.valueOf(got).equals(String.valueOf(want))) { fail++; System.out.println("FAIL " + what + ": " + got + " (want " + want + ")"); } }

    public static void main(String[] a) {
        String m = "com.sec.android.app.music";
        is("the playing track's card", Link.isPlayerCard(true, m, "Jesieni\u0105 (M. Konopnicka)", m, "Jesieni\u0105 (M. Konopnicka)"), true);
        is("title cut short in the card", Link.isPlayerCard(true, m, "Jesieni\u0105 (M. Konopnicka)", m, "Jesieni\u0105 (M. K"), true);
        is("another app's notification", Link.isPlayerCard(true, m, "Jesieni\u0105", "com.whatsapp", "Jesieni\u0105"), false);
        is("same app, other title (a download, say)", Link.isPlayerCard(true, m, "Jesieni\u0105", m, "Download complete"), false);
        is("nothing playing: the card stays", Link.isPlayerCard(false, m, "Jesieni\u0105", m, "Jesieni\u0105"), false);
        is("no title", Link.isPlayerCard(true, m, "", m, ""), false);
        System.out.println(fail == 0 ? "LinkCardTest ok" : fail + " failed");
        if (fail > 0) System.exit(1);
    }
}
