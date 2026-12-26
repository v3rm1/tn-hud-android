package com.tokyonight.hud.live;

import java.util.ArrayList;

/** Strands, DayThread, Typed: the lines' forms, the thread's colour and where it parts, and what a line typed to Ask is */
public class StrandsTest {
    static int fail;
    static void is(String what, Object got, Object want) { if (!String.valueOf(got).equals(String.valueOf(want))) { fail++; System.out.println("FAIL " + what + ": " + got + " (want " + want + ")"); } }
    public static void main(String[] a) {
        float[] o = new float[2 * Strands.N]; StringBuilder out = new StringBuilder(); float w = 400, h = 40, lead = 22;
        for (int k = Strands.EVEN; k <= Strands.RISE; k++) for (int t = 0; t < 4000; t += 130) { Strands.form(k, w, h, lead, t, 1, t % Strands.MANY, o); for (int i = 0; i < Strands.N; i++) if (!(o[2 * i] >= -lead - 1 && o[2 * i] <= w + 1 && o[2 * i + 1] >= -1 && o[2 * i + 1] <= h + 1)) { out.append(k).append('@').append(o[2 * i]).append(',').append(o[2 * i + 1]).append(' '); break; } }
        is("every line stays in its box", out, "");
        Strands.form(Strands.EVEN, w, h, lead, 0, 0, 0, o); is("it leaves the thread and ends at the edge", o[0] + " " + o[2 * Strands.N - 2], "-22.0 400.0");
        Strands.form(Strands.FALL, w, h, lead, 0, 0, 0, o); boolean down = o[2 * Strands.LEAD + 1] < o[2 * Strands.N - 1]; Strands.form(Strands.RISE, w, h, lead, 0, 0, 0, o); is("a charge falls, or comes in", down + " " + (o[2 * Strands.LEAD + 1] > o[2 * Strands.N - 1]), "true true");
        is("the day's colours: morning, noon, night, round midnight", Integer.toHexString(DayThread.hue(8)) + " " + Integer.toHexString(DayThread.hue(12)) + " " + Integer.toHexString(DayThread.hue(22)) + " " + (DayThread.hue(24) == DayThread.hue(0)), "ffe0af68 ffff9e64 ff7aa2f7 true");
        ArrayList<float[]> m = new ArrayList<float[]>(); m.add(new float[]{100, 200, 1, 9}); m.add(new float[]{300, 400, 0, 12});
        is("it parts beside what matters only", DayThread.part(m, 150) + " " + DayThread.part(m, 50) + " " + DayThread.part(m, 350), "1.0 0.0 0.0");
        is("the nearer, the wider", DayThread.pull(5) + " " + (DayThread.pull(30) > DayThread.pull(90)) + " " + (DayThread.pull(90) > DayThread.pull(500)) + " " + DayThread.pull(-1), "1.0 true true 0.2");
        is("a route has the top to itself", NowPick.may("stage5", false, false, true, false) + " " + NowPick.may("cell", false, true, true, false) + " " + NowPick.may("chat", true, false, true, false), "false true false");
        is("in a meeting only those you marked", NowPick.may("chat", false, false, false, true) + " " + NowPick.may("chat", true, false, false, true) + " " + NowPick.may("chat", false, false, false, false) + " " + NowPick.may("stage5", false, false, false, true), "false true true true");
        is("the next event stays in sight", NowPick.most(10) + " " + NowPick.most(40) + " " + NowPick.most(-1), "1 2 2");
        is("a command or a question", Typed.mine("free") + " " + Typed.mine("slots | wa Alex") + " " + Typed.mine("focus?") + " " + Typed.mine("next to the river is a nice place"), "true true false false");
        System.out.println(fail == 0 ? "StrandsTest ok" : "StrandsTest " + fail + " failed"); if (fail > 0) System.exit(1);
    }
}
