package com.tokyonight.hud.live;

/** Sfx: every sound clean at both ends, in key, and as loud as its neighbours */
public class SfxTest {
    static int fail;
    static void is(String what, Object got, Object want) { if (!String.valueOf(got).equals(String.valueOf(want))) { fail++; System.out.println("FAIL " + what + ": " + got + " (want " + want + ")"); } }
    static double[] d(short[] s) { double[] x = new double[s.length]; for (int i = 0; i < x.length; i++) x[i] = s[i] / 32767.0; return x; }

    static void clean(String name, short[] s, double least, double most) {
        double[] x = d(s); double pk = 0, step = 0, end = 0;
        for (int i = 0; i < x.length; i++) { pk = Math.max(pk, Math.abs(x[i])); if (i >= x.length - 48) end = Math.max(end, Math.abs(x[i])); }
        double sec = x.length / (double) Sfx.RATE, l = Sfx.loud(x);
        if (s[0] != 0 || end > 0.02 * Math.max(0.05, pk)) is(name + " ends in silence (" + s[0] + ", " + end + ")", false, true);
        if (pk > 0.71) is(name + " leaves headroom", pk, "at most 0.7");
        if (l < 0.008 || l > 0.06) is(name + " is as loud as the others", l, "0.008 to 0.06");
        if (sec < least || sec > most) is(name + " length", sec, least + " to " + most);
    }

    /** the strongest pitch in [lo, hi] as a MIDI number, by correlation with sines */
    static double pitch(double[] x, int lo, int hi) {
        double best = 0, at = 0;
        for (double m = lo; m <= hi; m += 0.1) { double a = 0, b = 0, w = 2 * Math.PI * Sfx.hz(m) / Sfx.RATE; for (int i = 0; i < x.length; i++) { a += x[i] * Math.sin(w * i); b += x[i] * Math.cos(w * i); } if (a * a + b * b > best) { best = a * a + b * b; at = m; } }
        return at;
    }

    public static void main(String[] a) {
        for (int i = 1; i < MetroFx.SOUNDS.length; i++) clean(MetroFx.SOUNDS[i], Sfx.sound(i), 0.02, 0.8);
        double[][] len = {{.05, .12}, {.02, .05}, {.40, .50}, {.6, .95}, {.55, .70}, {.13, .20}, {.2, .28}, {.01, .03}, {.5, .65}, {.01, .04}, {.3, .6}};   // the motions they go with
        for (int i = 0; i < MetroFx.CUES.length; i++) clean(MetroFx.CUES[i], Sfx.cue(i), len[i][0], len[i][1]);

        for (int n : Sfx.LADDER) is("the ladder keeps to D F G A C: " + n, "0 3 5 7 10".contains(String.valueOf((n - 2) % 12)), true);
        is("glass rings at its note", Math.round(pitch(Sfx.glass(0.3, Sfx.D5, 0.5, 0), 60, 100) * 10) / 10.0, 74.0);
        is("seeking climbs", pitch(d(Sfx.seek(0.05f)), 70, 105) < pitch(d(Sfx.seek(0.95f)), 70, 105) - 10, true);
        is("past the end is the end", java.util.Arrays.equals(Sfx.seek(1f), Sfx.seek(0.99f)) && Sfx.seek(-1).length > 0, true);
        is("the faint ones are fainter", Sfx.loud(d(Sfx.cue(9))) < 0.6 * Sfx.loud(d(Sfx.sound(25))) && Sfx.loud(d(Sfx.cue(3))) > 2 * Sfx.loud(d(Sfx.sound(25))), true);

        short[] t = Sfx.sound(25);
        is("struck again, not quite the same", java.util.Arrays.equals(Sfx.again(t, 0), t) && !java.util.Arrays.equals(Sfx.again(t, 1), t) && Sfx.again(t, 1).length > t.length && Sfx.again(t, 2).length < t.length, true);
        clean("again, lower", Sfx.again(t, 1), 0.02, 0.8); clean("again, higher", Sfx.again(t, 2), 0.02, 0.8);
        is("the same every time it is made", java.util.Arrays.equals(Sfx.cue(3), Sfx.cue(3)), true);
        System.out.println(fail == 0 ? "SfxTest ok" : "SfxTest " + fail + " failed");
        if (fail > 0) System.exit(1);
    }
}
