package com.tokyonight.hud.live;

import java.util.*;

/** The pictures, the plant, the sand and the tone. */
public class PicturesTest {
    static int fails;
    static void is(String what, Object got, Object want) {
        if (String.valueOf(got).equals(String.valueOf(want))) return;
        System.out.println("FAIL " + what + ": got " + got + ", want " + want); fails++;
    }
    static final long M = 60000L, H = 3600000L;
    public static void main(String[] a) {
        ArrayList<Ahead.Stay> C = Ahead.chain(AheadTest.weeks(26)); ArrayList<String> P = PicturesAct.places(C, AheadTest.at(14, 0), AheadTest.at(21, 0), 5); is("places", P.toString(), "[home, work, out]");
        int[] l = PicturesAct.lanes(C, P, AheadTest.at(15, 0)); is("home, work, home", l[4] + " " + l[24] + " " + l[40], "0 1 0"); is("nothing known", PicturesAct.lanes(C, P, AheadTest.at(99, 0))[5], -1);
        float[] w = PicturesAct.widths(new float[]{4, Float.NaN, 0, 1}); is("rings", Math.round(100 * (w[0] + w[1] + w[2] + w[3])) + " " + (w[0] > w[3] && w[3] > w[2] && w[1] == w[2]), "100 true");
        float[][] r = PicturesAct.river(C, P, AheadTest.at(21, 0), 4); is("river", (r[0] == null) + " " + (Math.abs(r[2][0] + r[2][1] + r[2][2] - 1) < 0.001 && r[2][0] > r[2][1]), "true true");
        long t0 = System.nanoTime(); float[] b = new float[96]; for (int i = 70; i < 90; i++) b[i] = 5; PlantFace.Tree t = PlantFace.grow(b, 7); long ms = (System.nanoTime() - t0) / 1000000; int left = 0, right = 0; boolean ok = true;
        for (int i = 0; i < t.at.size(); i++) { ok &= t.from.get(i) < i; if (t.at.get(i)[1] < 0.6f) { if (t.at.get(i)[0] < 0.5f) left++; else right++; } }
        is("a plant, parents first, in time: " + ms + " ms", ok && t.at.size() > 400 && ms < 8000, true); is("fuller where the evening was: " + left + " " + right, right > left, true);
        is("the same again", PlantFace.grow(b, 7).at.size(), t.at.size()); is("all of it hangs on the stem", t.load[0], t.at.size());
        is("grows until the alarm", PlantFace.part(0, 8 * H, 4 * H) + " " + PlantFace.part(0, 0, 8 * H) + " " + PlantFace.part(0, 40 * H, 4 * H), "0.5 1.0 0.5");
        int[] m = Chladni.modes("x", 3, 120, 0.5f); is("two numbers", m[0] != m[1] && m[0] > 0 && m[1] > 0 && Arrays.equals(m, Chladni.modes("x", 3, 120, 0.5f)), true);
        float[] s = Chladni.lines(3, 2, 40); double off = 0; for (int i = 0; i + 1 < s.length; i += 2) off = Math.max(off, Math.abs(Chladni.wave(3, 2, s[i], s[i + 1]))); is("where the wave stands still: " + off, s.length > 100 && off < 0.05, true);
        for (int i = 0; i < 300; i++) for (int k = 0; k < 99; k++) { int[] q = Chladni.modes("t" + i, k, 0, k / 99f); if (q[0] == q[1]) { is("different", i, ""); break; } }
        Set<Integer> five = new HashSet<Integer>(Arrays.asList(2, 5, 7, 9, 0)); boolean key = true, change = false; for (int d = 0; d < 60; d++) { int[] n = Sfx.walk(d, d % 4 / 3f); for (int x : n) key &= five.contains(x % 12); change |= !Arrays.equals(n, Sfx.walk(d + 1, d % 4 / 3f)); }
        is("in the ringtones' key, another each day", key + " " + change + " " + Sfx.walk(5, 0).length + " " + Sfx.walk(5, 1).length, "true true 2 5"); is("silence at both ends", Sfx.unlock(5, 1)[0] + " " + (Sfx.unlock(5, 1).length < Sfx.RATE), "0 true");
        System.out.println(fails == 0 ? "PicturesTest ok" : "PicturesTest: " + fails + " failures");
        if (fails > 0) System.exit(1);
    }
}
