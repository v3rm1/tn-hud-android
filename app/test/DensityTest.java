package com.tokyonight.hud.live;

import java.util.*;

/** How much of the day is shown. */
public class DensityTest {
    static int fails;
    static void is(String what, Object got, Object want) {
        if (String.valueOf(got).equals(String.valueOf(want))) return;
        System.out.println("FAIL " + what + ": got " + got + ", want " + want); fails++;
    }
    static HomeData.Item item(int kind, String t, long at) { HomeData.Item e = new HomeData.Item(); e.kind = kind; e.title = t; e.at = at; e.end = at + 1800000L; return e; }
    static String say(List<HomeData.Item> L) { StringBuilder b = new StringBuilder(); for (HomeData.Item e : L) b.append(e.title).append(' '); return b.toString().trim(); }
    public static void main(String[] a) {
        int[] s = {23 * 60, 7 * 60}, late = {24 * 60 + 30, 8 * 60};
        is("on foot", Density.decide(true, true, 23 * 60, s), Density.FEW);
        is("day", Density.decide(false, true, 15 * 60, s) + " " + Density.decide(false, true, 7 * 60 + 5, s), "0 0");
        is("winding down", Density.decide(false, true, 22 * 60 + 10, s) + " " + Density.decide(false, true, 2 * 60, s) + " " + Density.decide(false, true, 21 * 60 + 30, s), "2 2 0");
        is("bed after midnight", Density.decide(false, true, 23 * 60 + 40, late) + " " + Density.decide(false, true, 22 * 60, late) + " " + Density.decide(false, true, 60, late), "2 0 2");
        is("not away from home, not before the nights are known", Density.decide(false, false, 23 * 60, s) + " " + Density.decide(false, true, 23 * 60, null), "0 0");
        long now = 1800000000000L; ArrayList<HomeData.Item> L = new ArrayList<HomeData.Item>();
        L.add(item(HomeData.EVENT, "over", now - 7200000L)); L.add(item(HomeData.EVENT, "on", now - 600000L)); L.add(item(HomeData.SUN, "sun", now + 600000L)); L.add(item(HomeData.TASK, "task", now + 900000L)); L.add(item(HomeData.EVENT, "call", now + 3600000L)); L.add(item(HomeData.EVENT, "film", now + 7200000L));
        HomeData.Item t = item(HomeData.EVENT, "dentist", now + 50000000L), one = item(HomeData.CHAT, "Mia", now);
        is("all", Density.shape(Density.FULL, L, t, one, now).size(), 6);
        is("three", say(Density.shape(Density.FEW, L, t, one, now)), "on task call");
        is("the last of it", say(Density.shape(Density.LAST, L, t, one, now)), "on call film dentist");
        is("one", say(Density.shape(Density.ONE, L, t, one, now)) + Density.shape(Density.ONE, L, t, null, now).size(), "Mia6");
        System.out.println(fails == 0 ? "DensityTest ok" : "DensityTest: " + fails + " failures");
        if (fails > 0) System.exit(1);
    }
}
