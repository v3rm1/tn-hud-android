package com.tokyonight.hud.live;

import java.util.*;

/** Flowing digits, travelling rows, the coat, the tiling, the circles, the movement, the delta, the orbit, the figures, the photos' colours. */
public class InventTest {
    static int fails;
    static void is(String what, Object got, Object want) {
        if (String.valueOf(got).equals(String.valueOf(want))) return;
        System.out.println("FAIL " + what + ": got " + got + ", want " + want); fails++;
    }
    static ArrayList<double[]> walk(double la, double lo, double[]... to) { ArrayList<double[]> L = new ArrayList<double[]>(); for (double[] d : to) L.add(new double[]{L.size() * 60000.0, la + d[1] / 110540, lo + d[0] / (111320 * Math.cos(Math.toRadians(la))), 0}); return L; }
    static double way(float[][] a, float[][] b, int[] m) { double s = 0; for (int i = 0; i < a.length; i++) { double x = a[i][0] - b[m[i]][0], y = a[i][1] - b[m[i]][1]; s += x * x + y * y; } return s; }
    public static void main(String[] a) {
        Random r = new Random(1); float[][] p = new float[60][], q = new float[60][]; for (int i = 0; i < 60; i++) { p[i] = new float[]{r.nextFloat(), r.nextFloat()}; q[59 - i] = new float[]{p[i][0] + 0.01f, p[i][1]}; }
        int[] m = Flowing.match(p, q); boolean mirror = true; for (int i = 0; i < 60; i++) mirror &= m[i] == 59 - i; is("each point the shortest way", mirror, true);
        double best = way(p, q, m); int worse = 0; for (int t = 0; t < 200; t++) { int[] n = m.clone(); int x = r.nextInt(60), y = r.nextInt(60); int z = n[x]; n[x] = n[y]; n[y] = z; if (way(p, q, n) >= best - 1e-6) worse++; } is("no swap is shorter", worse, 200);
        is("alike", Travel.like("k", "k", 1, 2, "", "") + " " + (Travel.like("a", "b", 1, 1, "standup meeting", "standup notes") > 0.5) + " " + (Travel.like("a", "b", 1, 2, "rain", "chats") < Travel.LEAST), "1.0 true true");
        is("rows go where they belong", Arrays.toString(Travel.match(new double[][]{{0, 1, 0}, {0.4, 0.5, 0}, {0, 0.1, 0.2}})) + Arrays.toString(Travel.match(new double[][]{{0.1}, {0.9}})) + Travel.match(new double[0][]).length, "[1, 0, -1][-1, 0]0");
        long n0 = 60000L * 1000; is("the mark: from the minute before, too far, at rest", Travel.beat(n0) + " " + (Travel.beat(n0 + 141) > n0) + " " + (Travel.beat(n0 + 30000) == n0), (n0 - 60000) + " true true");
        long t0 = System.nanoTime(); Turing.Coat c = Turing.grow(5); long ms = (System.nanoTime() - t0) / 1000000; int on = 0; boolean fin = true; for (float v : c.v) { if (v > 0.12f) on++; fin &= !Float.isNaN(v) && !Float.isInfinite(v); }
        is("a coat in time: " + ms + " ms, cells " + on, fin && on > 500 && on < Turing.W * Turing.H * 3 / 4 && ms < 15000, true); int l1 = Turing.outline(c, 0.2f).length, l2 = Turing.outline(c, 0.6f).length, l3 = Turing.outline(c, 1).length; is("it grows with the charge " + l1 + " " + l2 + " " + l3, l1 > 0 && l1 < l2 && l2 < l3, true);
        for (int s = 0; s < 6; s++) { Turing.Coat k = Turing.grow(s * 131L); int z = 0; for (float v : k.v) if (v > 0.13f) z++; is("it lives, whichever day " + s + ": " + z, z > 300, true); }
        float[] e = Penrose.tiles(4); double lo = 9, hi = 0; for (int i = 0; i < e.length; i += 4) { double d = Math.hypot(e[i] - e[i + 2], e[i + 1] - e[i + 3]); lo = Math.min(lo, d); hi = Math.max(hi, d); } is("two lengths of edge, in the golden ratio or alike: " + hi / lo, Math.abs(hi / lo - 1) < 0.01 || Math.abs(hi / lo - 1.618) < 0.01, true); is("the middle first", Math.hypot(e[0] + e[2], e[1] + e[3]) < Math.hypot(e[e.length - 4] + e[e.length - 2], e[e.length - 3] + e[e.length - 1]), true);
        ArrayList<double[]> W = walk(49.5, 8.4, new double[]{0, 0}, new double[]{500, 0}, new double[]{500, 800}, new double[]{100, 900}); double[][] ev = WheelFace.even(W), ci = WheelFace.circles(ev); double off = 0, few = 0; for (int i = 0; i < WheelFace.N; i++) { double[] v = WheelFace.turn(ci, WheelFace.N, i / (double) WheelFace.N), f = WheelFace.turn(ci, 4, i / (double) WheelFace.N); off = Math.max(off, Math.hypot(v[0] - ev[i][0], v[1] - ev[i][1])); few += Math.hypot(f[0] - ev[i][0], f[1] - ev[i][1]) / WheelFace.N; }
        is("all circles draw the walk, four nearly: " + few, off < 1e-6 && few > 0.001 && few < 0.15, true);
        is("the movement's periods", Math.round(MovementFace.period(4) * 10) + " " + Math.round(MovementFace.period(3)) + " " + Math.round(MovementFace.period(2)) + " " + Math.round(MovementFace.period(1)) + " " + Math.round(MovementFace.period(0)), "50 60 450 3600 28800");
        double[][] at = MovementFace.place(); boolean mesh = true; for (int i = 0; i < 4; i++) mesh &= Math.abs(Math.hypot(at[i][0] - at[i + 1][0], at[i][1] - at[i + 1][1]) - at[i][2] - at[i + 1][3]) < 1e-6; is("every wheel reaches the next pinion", mesh, true); is("a beat", Math.round(100 * MovementFace.kick(0)) + " " + Math.round(MovementFace.kick(0.9)), "0 1");
        ArrayList<ArrayList<double[]>> D = new ArrayList<ArrayList<double[]>>(); for (int i = 0; i < 5; i++) D.add(walk(49.5, 8.4, new double[]{0, i * 2}, new double[]{300, i * 2}, new double[]{600, i * 2}, new double[]{600, i < 3 ? 300 : -300}, new double[]{600, i < 3 ? 600 : -600})); ArrayList<float[]> d = Works.delta(D, 30); float most = 0; for (float[] x : d) most = Math.max(most, x[4]); int ones = 0; for (float[] x : d) if (x[4] <= 3) ones++; is("the shared way is wide, the arms are not", most + " " + (ones > 20) + " " + (d.size() < 120) + " " + (Works.reach(d) >= 200), "5.0 true true true"); is("no walks", Works.delta(new ArrayList<ArrayList<double[]>>(), 30).size(), 0);
        float[] mi = Works.middle(Arrays.asList(new float[]{1380, 420}, new float[]{1400, 440})); is("the middle night", mi[0] + " " + mi[1] + " " + Math.round(mi[2]), "1390.0 430.0 14");
        float[] f1 = Works.figure(77 * 60000L, 25, 0), f2 = Works.figure(77 * 60000L, 60, 2); int gaps = 0; float far = 0; for (float v : f2) if (Float.isNaN(v)) gaps++; else far = Math.max(far, Math.abs(v)); boolean whole = true; for (float v : f1) whole &= !Float.isNaN(v); is("figures", whole + " " + (gaps > 25) + " " + (far <= 0.5) + " " + (f2.length > f1.length), "true true true true");
        int[] px = new int[3000]; for (int i = 0; i < 3000; i++) px[i] = i % 3 == 0 ? 0xFF2F6B2A : i % 3 == 1 ? 0xFF2F6B2A + i % 7 : i % 6 == 2 ? 0xFF8A3A10 : 0xFF808080; int[] co = Works.main(px, 4); is("a wood in autumn: green, then orange", co.length >= 2 && co[0] == Palette.TILE[3] && (co[1] == Palette.TILE[1] || co[1] == Palette.TILE[0]), true); is("a grey day has none", Works.main(new int[2000], 4).length, 0);
        is("in focus", Works.blur(0) + " " + (Works.blur(1) < Works.blur(3)) + " " + (Works.blur(40) < 2.1f), "0.0 true true");
        System.out.println(fails == 0 ? "InventTest ok" : "InventTest: " + fails + " failures");
        if (fails > 0) System.exit(1);
    }
}
