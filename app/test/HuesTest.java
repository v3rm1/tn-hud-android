package com.tokyonight.hud.live;

import java.util.*;

/** Colours that stay apart, and ink that dries. */
public class HuesTest {
    static int fails;
    static void is(String what, Object got, Object want) {
        if (String.valueOf(got).equals(String.valueOf(want))) return;
        System.out.println("FAIL " + what + ": got " + got + ", want " + want); fails++;
    }
    static final long M = 60000L, H = 3600000L;
    public static void main(String[] a) {
        double least = 9; for (int i = 0; i < 8; i++) for (int j = 0; j < i; j++) least = Math.min(least, Hues.far(Palette.TILE[i], Palette.TILE[j]));
        is("the palette itself is told apart: " + least, least >= Hues.FAR * 0.8, true);
        int g = Palette.TILE[3]; List<Integer> T = new ArrayList<Integer>(); is("nothing taken", Hues.pick(g, T), g); T.add(g);
        int o = Hues.pick(g, T); is("taken: another, a neighbour", o != g && Hues.far(o, g) >= Hues.FAR && Hues.far(o, g) < 0.16, true);
        for (int c : Palette.TILE) T.add(c); is("none left: its own", Hues.pick(g, T), g);
        Map<String, Integer> own = new HashMap<String, Integer>(); own.put("a", g); own.put("b", Palette.TILE[0]); own.put("c", g);
        Map<String, Integer> m = Hues.clear(Arrays.asList("a", "b", "c"), own); is("the latest moves", m.size() + " " + m.containsKey("c"), "1 true");
        own.put("c", m.get("c")); is("and stays there", Hues.clear(Arrays.asList("a", "b", "c"), own).size(), 0);
        is("ink", Ink.wet(0, -1) + " " + (Ink.wet(20 * M, -1) > 0.3 && Ink.wet(20 * M, -1) < 0.4) + " " + (Ink.wet(20 * M, 5 * M) < 0.03) + " " + (Ink.wet(20 * M, 2 * H) > 0.8) + " " + Ink.wet(20 * H, 9 * H) + " " + Ink.wet(-5, -1), "1.0 true true true 0.0 0.0");
        System.out.println(fails == 0 ? "HuesTest ok" : "HuesTest: " + fails + " failures");
        if (fails > 0) System.exit(1);
    }
}
