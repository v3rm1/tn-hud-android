package com.tokyonight.hud.live;

/** SongWave: a track's loudness, its bars and its beats */
public class SongWaveTest {
    static int fail;
    static void is(String what, Object got, Object want) { if (!String.valueOf(got).equals(String.valueOf(want))) { fail++; System.out.println("FAIL " + what + ": " + got + " (want " + want + ")"); } }
    public static void main(String[] a) {
        short[] s = new short[1000 * 4]; for (int i = 0; i < s.length; i++) s[i] = (short) (i % 1000 < 80 ? (i % 2 == 0 ? 8000 : -8000) : i % 2 == 0 ? 800 : -800);      // four seconds at 1000 a second, a knock on each
        float[] r = SongWave.loud(s, 1000); is("one for every 80 ms", r.length + " " + Math.round(r[0]) + " " + Math.round(r[1]), "50 8000 800");
        byte[] e = SongWave.level(r); is("0 to 100", e[0] + " " + e[1], "100 10");
        int beats = 0, last = -9; for (int i = 0; i < 50; i++) if (SongWave.onset(e, i * 80L) > 0 && i - last > 2) { beats++; last = i; } is("the knocks are the beats (the thread takes one in 200 ms), the first moment aside", beats, 3);
        is("none before the start or past the end", SongWave.onset(e, 0) + " " + SongWave.onset(e, 999999), "0.0 0.0");
        float[] q = SongWave.bars(new byte[]{0, 0, 50, 50, 100, 100}, 3); is("quiet to loud", q[0] + " " + q[2] + " " + (q[1] > q[0] && q[1] < q[2]), "0.1 1.0 true"); is("silence, and more bars than there are moments", SongWave.bars(new byte[4], 9).length, 9);
        System.out.println(fail == 0 ? "SongWaveTest ok" : "SongWaveTest " + fail + " failed"); if (fail > 0) System.exit(1);
    }
}
