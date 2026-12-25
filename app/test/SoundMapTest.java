package com.tokyonight.hud.live;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** SoundMap: where tracks lie, the ground they make and what a path picks */
public class SoundMapTest {
    static int fail;
    static void is(String what, Object got, Object want) { if (!String.valueOf(got).equals(String.valueOf(want))) { fail++; System.out.println("FAIL " + what + ": " + got + " (want " + want + ")"); } }
    static SoundMap.Spot spot(float x, float y, int plays) { SoundMap.Spot s = new SoundMap.Spot(); s.x = x; s.y = y; s.plays = plays; return s; }
    static List<float[]> path(float... xy) { List<float[]> L = new ArrayList<float[]>(); for (int i = 0; i < xy.length; i += 2) L.add(new float[]{xy[i], xy[i + 1]}); return L; }
    public static void main(String[] a) {
        is("70 west, half and double time together", SoundMap.east(70) + " " + (SoundMap.east(85) == SoundMap.east(170)), "0.0 true");
        is("99 is half a double from 70", Math.round(SoundMap.east(99) * 100), 50);
        is("the wheel in order", SoundMap.south("1A") < SoundMap.south("1B") && SoundMap.south("1B") < SoundMap.south("2A") && SoundMap.south("12B") < 1, true);

        float[][] g = SoundMap.ground(Arrays.asList(spot(0.25f, 0.3f, 0), spot(0.75f, 0.7f, 30)));
        is("the played one is the top", Math.round(SoundMap.height(g, 0.75f, 0.7f) * 10) + " " + (SoundMap.height(g, 0.25f, 0.3f) < 0.5f && SoundMap.height(g, 0.25f, 0.3f) > 0.05f), "10 true");
        is("flat between", SoundMap.height(g, 0.5f, 0.05f) < 0.01f, true);
        g = SoundMap.ground(Arrays.asList(spot(0.5f, 0.01f, 5)));
        is("the wheel closes: a hill at the top shows at the bottom", SoundMap.height(g, 0.5f, 0.99f) > 0.5f, true);
        is("no tracks, no land", SoundMap.height(SoundMap.ground(new ArrayList<SoundMap.Spot>()), 0.5f, 0.5f), 0.0f);

        float[][] at = {{0, 0}, {50, 5}, {52, 0}, {100, 0}, {100, 90}};
        String[] who = {"a", "a", "b", "c", "d"};
        is("in the path's order, another artist when about as near", SoundMap.along(path(0, 0, 100, 0), at, who, 50, 30, 40), "[0, 2, 3]");
        is("and back again", SoundMap.along(path(100, 0, 0, 0), at, who, 50, 30, 40), "[3, 2, 0]");
        is("each once", SoundMap.along(path(0, 0, 100, 0, 0, 0), at, who, 25, 30, 40).size(), 4);
        is("no more than asked", SoundMap.along(path(0, 0, 100, 0), at, who, 25, 30, 2).size(), 2);
        is("through empty land", SoundMap.along(path(300, 300, 400, 300), at, who, 25, 30, 40), "[]");
        System.out.println(fail == 0 ? "SoundMapTest ok" : "SoundMapTest " + fail + " failed");
        if (fail > 0) System.exit(1);
    }
}
