package com.tokyonight.hud.live;

/** CallView: when a pull answers or declines, and how the length of a call shows */
public class CallViewTest {
    static void is(String what, Object got, Object want) { if (!want.equals(got)) { System.out.println("FAIL " + what + ": " + got); System.exit(1); } }

    public static void main(String[] a) {
        is("all the way up", CallView.pulled(-130, 130), 1);
        is("all the way down", CallView.pulled(130, 130), -1);
        is("most of the way is nothing", CallView.pulled(-120, 130), 0);
        is("not touched", CallView.pulled(0, 130), 0);
        is("a quarter of an hour: half", CallView.lit(900), 0.5f);
        is("two hours: all", CallView.lit(7200), 1f);
        is("not yet connected", CallView.lit(0), 0f);
        is("four minutes", CallView.length(252), "4:12"); is("over an hour", CallView.length(3725), "1:02:05");
        System.out.println("CallViewTest ok");
    }
}
