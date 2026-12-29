package com.tokyonight.hud.live;

import java.util.*;

/** Round and round. */
public class RutTest {
    static int fails;
    static void is(String what, Object got, Object want) {
        if (String.valueOf(got).equals(String.valueOf(want))) return;
        System.out.println("FAIL " + what + ": got " + got + ", want " + want); fails++;
    }
    /** name, minutes after the last ended, minutes long; upper case: a feed */
    static ArrayList<Forecast.Open> L(String s) {
        ArrayList<Forecast.Open> R = new ArrayList<Forecast.Open>(); long t = 1800000000000L;
        for (String x : s.trim().split(" +")) { String[] f = x.split(","); int g = f.length > 1 ? Integer.parseInt(f[1]) : 0, l = f.length > 2 ? Integer.parseInt(f[2]) : 1; t += g * 60000L; R.add(new Forecast.Open(t, t + l * 60000L, f[0], "", Character.isUpperCase(f[0].charAt(0)) ? AppGroups.SOCIAL : AppGroups.TOOLS)); t += l * 60000L; }
        return R;
    }
    static String loop(String s) { ArrayList<Forecast.Open> l = L(s); HashSet<String> S = Rut.loop(l, l.size()); return S == null ? "no" : new TreeSet<String>(S).toString(); }
    public static void main(String[] a) {
        is("two feeds, five times", loop("A B A B A"), "[A, B]");
        is("four are none", loop("A B A B"), "no");
        is("one app is none", loop("A A A A A A"), "no");
        is("three in turn", loop("A B C A B") + loop("A B C A B C"), "no[A, B, C]");
        is("a long visit ends it", loop("A B A,0,9 B A"), "no");
        is("a pause ends it", loop("A B A B,20 A"), "no");
        is("work is no loop", loop("mail doc mail doc mail doc"), "no");
        String r = " A,60 B A B A music"; Object[] x = Rut.exit(L(r + r + r + " A,60 B A B A,0,1 walk,30"));
        is("what ends it", x[0] + " " + x[1], "4 music");
        x = Rut.exit(L(" A B A B A B A B A" + " A,60 B A B A" + " x,60"));
        is("a long one counts once; put down", x[0] + " " + x[1], "2 null");
        System.out.println(fails == 0 ? "RutTest ok" : "RutTest: " + fails + " failures");
        if (fails > 0) System.exit(1);
    }
}
