package com.tokyonight.hud.live;

/** Spring: gets there, swings or doesn't, and never leaps after a pause */
public class SpringTest {
    static int fail;
    static void is(String what, Object got, Object want) { if (!String.valueOf(got).equals(String.valueOf(want))) { fail++; System.out.println("FAIL " + what + ": " + got + " (want " + want + ")"); } }
    static float[] run(float k, float d, int ms) { Spring s = new Spring(0, k, d); float top = 0; for (int t = 0; t <= ms; t += 16) top = Math.max(top, s.to(1, t)); return new float[]{s.v, top}; }
    public static void main(String[] a) {
        is("there in half a second", run(320, 24, 500)[0] > 0.98f, true);
        is("then exactly there", run(320, 24, 2000)[0], 1.0f);
        is("soft: swings past", run(190, 9, 1500)[1] > 1.2f, true);
        is("stiffly damped: hardly", run(200, 28, 1500)[1] < 1.01f, true);
        Spring s = new Spring(0, 320, 24); s.to(1, 0); s.to(1, 16); float v = s.v; s.to(1, 60000);
        is("a minute's pause is one step", s.v - v < 0.35f && s.v > v, true);
        s.set(5); is("set", s.v + " " + s.s, "5.0 0.0");
        is("rows lean up to 14, more when near", HomeTerminal.lean(100, 110, 1) > HomeTerminal.lean(100, 300, 1) && HomeTerminal.lean(100, 110, 1) <= 14 && HomeTerminal.lean(300, 100, 1) < 0, true);
        System.out.println(fail == 0 ? "SpringTest ok" : "SpringTest " + fail + " failed");
        if (fail > 0) System.exit(1);
    }
}
