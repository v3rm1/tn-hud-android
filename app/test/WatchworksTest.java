package com.tokyonight.hud.live;

import java.util.*;

/** The moon, the repeater, the tourbillon, the film, the double exposure, the true sun. */
public class WatchworksTest {
    static int fails;
    static void is(String what, Object got, Object want) {
        if (String.valueOf(got).equals(String.valueOf(want))) return;
        System.out.println("FAIL " + what + ": got " + got + ", want " + want); fails++;
    }
    static double area(float[] e) { double s = 0; int n = e.length / 2; for (int i = 0; i < n; i++) { int j = (i + 1) % n; s += e[2 * i] * e[2 * j + 1] - e[2 * j] * e[2 * i + 1]; } return Math.abs(s) / 2 / Math.PI; }
    static long at(int y, int mo, int d) { Calendar k = Calendar.getInstance(TimeZone.getTimeZone("UTC")); k.clear(); k.set(y, mo - 1, d, 12, 0); return k.getTimeInMillis(); }
    public static void main(String[] a) {
        boolean ok = true; for (double l = 0.02; l < 1; l += 0.07) ok &= Math.abs(area(Moon.edge(l, 90)) - l) < 0.01; is("as much of the disc as is lit", ok, true);
        is("the sun below to the right, straight above, to the left", Math.round(Moon.tilt(new double[]{30, 180}, new double[]{30, 200})) + " " + Math.round(Moon.tilt(new double[]{10, 180}, new double[]{60, 180})) + " " + (Math.abs(Moon.tilt(new double[]{0, 180}, new double[]{0, 100})) > 179), "-5 -90 true");
        is("strokes", Arrays.toString(Sfx.strokes(0, 0)) + Arrays.toString(Sfx.strokes(15, 47)) + Arrays.toString(Sfx.strokes(12, 59)), "[12, 0, 0][3, 3, 2][12, 3, 14]");
        short[] s = Sfx.repeater(12, 59), t = Sfx.repeater(13, 0); double sec = s.length / (double) Sfx.RATE; int peak = 0; for (short v : s) peak = Math.max(peak, Math.abs(v)); is("the longest: " + sec + " s, peak " + peak, sec > 15 && sec < 21 && peak > 500 && peak < 32767 * 0.75 && s[0] == 0 && s[s.length - 1] == 0, true); is("one o'clock is short", t.length < 2 * Sfx.RATE, true);
        double[] r = MovementFace.rolls(60); is("a minute: once round, thirteen turns", Math.round(r[0]) + " " + Math.round(r[1] / 360), "360 13"); double step = MovementFace.rolls(1 / 6.0)[1] - MovementFace.rolls(1 / 6.0)[0]; is("a beat is half a tooth in the cage: " + step, Math.abs(step - 12) < 1e-9, true);
        is("films", Film.pick(-20, 0) + " " + Film.pick(5, 90) + " " + Film.pick(40, 10) + " " + Film.pick(40, 90) + " " + Film.pick(40, Double.NaN) + " " + Film.pick(Double.NaN, 0), "4 1 2 3 2 0");
        boolean in = true; for (int c : Palette.TILE) for (int f = 0; f < 5; f++) { int g = Film.grade(c, f); in &= g >>> 24 == 255 && Hues.far(c, g) < 0.09; } is("the colours stay what they are", in, true); is("no film", Film.grade(0xFF123456, 0), 0xFF123456); is("slide is stronger", Math.hypot(Hues.lab(Film.grade(0xFF9ECE6A, 2))[1], Hues.lab(Film.grade(0xFF9ECE6A, 2))[2]) > Math.hypot(Hues.lab(0xFF9ECE6A)[1], Hues.lab(0xFF9ECE6A)[2]), true);
        List<double[]> A = new ArrayList<double[]>(), B = new ArrayList<double[]>(); for (int i = 0; i < 20; i++) { A.add(new double[]{i, 49.5 + i * 0.001, 8.4}); B.add(new double[]{i, 49.5, 8.4 + i * 0.001}); } is("length", Math.round(Exposed.length(A) / 100), 21);
        List<double[]> still = new ArrayList<double[]>(); Random n = new Random(1); for (int i = 0; i < 300; i++) still.add(new double[]{i, 49.5 + n.nextGaussian() * 0.0001, 8.4}); is("standing still is no way", Exposed.length(still) < 200, true);
        float[][] f = Exposed.frame(A, B); float lo = 9, hi = -9; for (float[] x : f) for (float v : x) { lo = Math.min(lo, v); hi = Math.max(hi, v); } is("both in one frame", lo >= -0.001 && hi <= 1.001 && f[0][1] > f[0][39] && f[1][0] < f[1][38], true); is("last week at home", Exposed.frame(A, new ArrayList<double[]>())[1], null);
        is("the true sun: February behind, November ahead, mid April even", Math.round(Astro.eotMin(at(2026, 2, 11))) + " " + Math.round(Astro.eotMin(at(2026, 11, 3))) + " " + Math.round(Astro.eotMin(at(2026, 4, 15))), "-14 16 0");
        System.out.println(fails == 0 ? "WatchworksTest ok" : "WatchworksTest: " + fails + " failures");
        if (fails > 0) System.exit(1);
    }
}
