package com.tokyonight.hud.live;

import java.util.ArrayList;

public class CanvasA11yTest {
    static int fail;
    static void is(String what, Object got, Object want) { if (!String.valueOf(got).equals(String.valueOf(want))) { fail++; System.out.println("FAIL " + what + ": " + got + " (want " + want + ")"); } }
    static Object[] say(float x, float y, String s) { return new Object[]{x, y, s}; }

    public static void main(String[] a) {
        ArrayList<Object[]> said = new ArrayList<Object[]>();
        said.add(say(300, 120, "Pause")); said.add(say(20, 60, "Title far away")); said.add(say(40, 118, "Row")); said.add(say(40, 140, "second line"));
        is("button text", CanvasA11y.label(280, 100, 400, 140, said), "pause");
        is("row: lines top to bottom, then across", CanvasA11y.label(0, 100, 400, 150, said), "row, pause, second line");
        is("nothing inside", CanvasA11y.label(0, 300, 100, 340, said), "");
        ArrayList<Object[]> rects = new ArrayList<Object[]>();
        rects.add(new Object[]{null, null, new float[]{280, 100, 400, 140}});
        is("page text leaves out the buttons' own text", CanvasA11y.page(rects, said), "title far away, row, second line");
        System.out.println(fail == 0 ? "CanvasA11yTest ok" : fail + " failed");
        if (fail > 0) System.exit(1);
    }
}
