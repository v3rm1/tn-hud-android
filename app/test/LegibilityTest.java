package com.tokyonight.hud.live;

/**
 * Legibility checks that need no device.
 *
 *   contrast    every colour TN-HUD writes text in, against what it is written on (black, the answer box, the
 *               tinted tiles and chips), reaches WCAG's 4.5:1 for normal text. Decoration colours (LINE, RULE) are
 *               not text and are left out.
 *   text size   the text in fixed boxes still fits at Android's larger font sizes (1.0, 1.3, 1.5, 2.0), at the
 *               smallest it may shrink to (75 %, never under 9 sp): the timeline's time column, the dial's tiles and
 *               centre, the gesture guide, the back bar and the undo strip. JetBrains Mono's advance is 0.6 em, so
 *               a mono text's width is its length times 0.6 times its size; a cap is 0.73 of the size.
 * Run by test.sh from the repository root. Exits 1 on any failure.
 */
public class LegibilityTest {
    static int fails;

    static void check(String what, boolean ok, Object got) {
        if (!ok) { System.out.println("FAIL " + what + "  got: " + got); fails++; }
    }

    static double lin(int ch) { double v = ch / 255.0; return v <= 0.03928 ? v / 12.92 : Math.pow((v + 0.055) / 1.055, 2.4); }
    static double lum(int c) { return 0.2126 * lin((c >> 16) & 255) + 0.7152 * lin((c >> 8) & 255) + 0.0722 * lin(c & 255); }
    static double ratio(int a, int b) { double x = lum(a), y = lum(b); return (Math.max(x, y) + 0.05) / (Math.min(x, y) + 0.05); }

    /** a colour with alpha laid over an opaque one */
    static int over(int top, int under) {
        int al = (top >>> 24) & 255; int o = 0xFF000000;
        for (int s = 0; s <= 16; s += 8) { int t = (top >> s) & 255, u = (under >> s) & 255; o |= ((t * al + u * (255 - al)) / 255) << s; }
        return o;
    }

    static double monoW(String s, double sp) { return s.length() * 0.6 * sp; }

    public static void main(String[] a) {
        // ---- contrast
        int[] text = {Metro.TEXT, Metro.SUB, Metro.DIM, Metro.ACCENT, HomeData.RED, HomeData.ORANGE, HomeData.GREEN, HomeData.YELLOW, HomeData.BLUE, HomeData.CYAN, HomeData.VIOLET};
        String[] names = {"TEXT", "SUB", "DIM", "ACCENT", "RED", "ORANGE", "GREEN", "YELLOW", "BLUE", "CYAN", "VIOLET"};
        int[] tints = {HomeData.RED, HomeData.ORANGE, HomeData.GREEN, HomeData.CYAN, HomeData.VIOLET, Metro.ACCENT};
        int pairs = 0;
        for (int i = 0; i < text.length; i++) {
            check(names[i] + " on black", ratio(text[i], 0xFF000000) >= 4.5, String.format("%.2f", ratio(text[i], 0xFF000000)));
            check(names[i] + " on the answer box", ratio(text[i], 0xFF07080C) >= 4.5, String.format("%.2f", ratio(text[i], 0xFF07080C)));
            if (text[i] != Metro.DIM) for (int t : tints) {          // (nothing dim is written on a tint: the week's "today" was the last)                                   // a picked tile or chip: its edge colour at 0x22 over black
                int bg = over(HomeTimeline.withA(t, 0x22), 0xFF000000);
                check(names[i] + " on a tile tinted " + Integer.toHexString(t), ratio(text[i], bg) >= 4.5, String.format("%.2f", ratio(text[i], bg)));
                pairs++;
            }
            pairs += 2;
        }
        System.out.println("contrast: " + pairs + " text and background pairs checked");

        // ---- text size
        double[] scales = {1.0, 1.3, 1.5, 2.0};
        for (double s : scales) {
            String at = " at font scale " + s;
            double min = Math.max(9, 0.75 * 10 * s);              // what a 10 sp text may shrink to
            check("timeline: a time fits its 60 dp column" + at, monoW("23:59", min) <= 60, monoW("23:59", min));
            double k8 = Math.max(9 * 0.73, 8 * s * 0.73), v11 = Math.max(9, 0.75 * 11 * s) * 0.73;
            double th = Math.max(40, 22 + 19 * 0.73 * s);           // HomeDial.th(): taller at large font sizes
            check("dial tile: key and value stack in its height" + at, 7 + k8 + 3 + v11 + 8 <= th, 7 + k8 + 3 + v11 + 8);
            check("dial tile: a view name fits 88 dp" + at, monoW("FOCUS", Math.max(9, 8 * s * 0.75)) <= 88 - 18, monoW("FOCUS", 8 * s));
            double big = Math.min(34 * s, 104 / (5 * 0.6));          // the centre's big text shrinks into 104 dp
            double stack = 9 * s * 0.73 + 8 + big * 0.73 + 8 + 9 * s * 0.73;
            check("dial centre: three lines inside the day ring (120 dp)" + at, stack <= 120, stack);
            double key = monoW("day ring", 11 * s);                   // the guide's key column is as wide as its longest key
            check("guide: the value column keeps 120 dp on a 360 dp screen" + at, 360 - 28 - 24 - key - 10 >= 120, 360 - 28 - 24 - key - 10);
            check("back bar: a line of 13 sp fits 44 dp" + at, 13 * s * 1.17 <= 44, 13 * s * 1.17);
            check("undo strip: a line of 13 sp fits 48 dp" + at, 13 * s * 1.17 <= 48, 13 * s * 1.17);
        }
        System.out.println(fails == 0 ? "all passed" : fails + " failed");
        if (fails > 0) System.exit(1);
    }
}
