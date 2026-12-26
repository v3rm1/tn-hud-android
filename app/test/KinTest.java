package com.tokyonight.hud.live;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;

/** Kin and HomeApps: what follows an app, and where a name stands */
public class KinTest {
    static void is(String what, Object got, Object want) { if (!String.valueOf(want).equals(String.valueOf(got))) { System.out.println("FAIL " + what + ": " + got + ", not " + want); System.exit(1); } }
    public static void main(String[] a) {
        ArrayList<String> p = new ArrayList<String>(); ArrayList<Long> t = new ArrayList<Long>(); long at = 0;
        for (int i = 0; i < 4; i++) { p.add("cam"); t.add(at += 3600000L); p.add("gal"); t.add(at += 60000L); if (i < 2) { p.add("mail"); t.add(at += 60000L); } }
        for (int i = 0; i < 5; i++) { p.add("cam"); t.add(at += 3600000L); p.add("map"); t.add(at += 600000L); }
        HashMap<String, String[]> k = Kin.pairs(p, t);
        is("what follows the camera, soon and often", Arrays.toString(k.get("cam")), "[gal]"); is("twice is not often", k.get("gal"), null); is("nothing", Kin.pairs(new ArrayList<String>(), new ArrayList<Long>()).size(), 0);
        is("letters", HomeApps.initial("Maps") + HomeApps.initial("  übersetzer") + HomeApps.initial("1Password") + HomeApps.initial("\u00c9tude") + HomeApps.initial("") + HomeApps.initial("\u0416"), "MU#E#\u0416");
        is("along the letters", HomeApps.at(0, 100, 200, 10) + " " + HomeApps.at(155, 100, 200, 10) + " " + HomeApps.at(900, 100, 200, 10), "0 5 9");
        System.out.println("KinTest ok");
    }
}
