package com.tokyonight.hud.live;

/** Learn.gone: what is learnt from a notification going away */
public class LearnGoneTest {
    static void is(String what, float[] got, float open, float gone) { if (got == null || got[0] != open || got[1] != gone) { System.out.println("FAIL " + what); System.exit(1); } }

    public static void main(String[] a) {
        is("tapped", Learn.gone(1, false), 1, 0);
        is("swiped", Learn.gone(2, false), 0, 1);
        is("cleared with the rest", Learn.gone(3, false), 0, 0.25f);
        is("read in its app", Learn.gone(8, true), 0.5f, 0);
        if (Learn.gone(8, false) != null) { System.out.println("FAIL tidied up by the app"); System.exit(1); }
        if (Learn.gone(10, true) != null) { System.out.println("FAIL cleared by TN-HUD, which counts that itself"); System.exit(1); }
        System.out.println("LearnGoneTest ok");
    }
}
