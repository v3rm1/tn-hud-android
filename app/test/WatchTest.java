package com.tokyonight.hud.live;

import java.util.ArrayList;
import java.util.Calendar;

/** Watch: quarters for time by touch, the rate and per-position rates, the due date, SNTP timestamps */
public class WatchTest {
    static int fail;
    static void ok(boolean b, String what) { if (!b) { fail++; System.out.println("FAIL " + what); } }
    static String hq(int h, int m, int s) {
        Calendar k = Calendar.getInstance(); k.set(2026, 11, 4, h, m, s);
        int[] r = Watch.quarters(k); return r[0] + "/" + r[1];
    }
    static Watch.Check ck(double days, double off, int pos) { Watch.Check k = new Watch.Check(); k.t = (long) (days * Watch.DAY); k.off = off; k.pos = pos; return k; }

    public static void main(String[] a) {
        ok(hq(15, 40, 0).equals("3/3"), "15:40 " + hq(15, 40, 0));
        ok(hq(15, 53, 0).equals("4/0"), "15:53 " + hq(15, 53, 0));
        ok(hq(0, 5, 0).equals("12/0"), "00:05 " + hq(0, 5, 0));
        ok(hq(23, 53, 0).equals("12/0"), "23:53 " + hq(23, 53, 0));
        ok(hq(12, 22, 31).equals("12/2"), "12:22:31 " + hq(12, 22, 31));
        ok(hq(9, 7, 0).equals("9/0"), "9:07 " + hq(9, 7, 0));
        ok(hq(9, 8, 0).equals("9/1"), "9:08 " + hq(9, 8, 0));

        ArrayList<Watch.Check> R = new ArrayList<Watch.Check>();
        R.add(ck(0, 1.0, 0));
        ok(Double.isNaN(Watch.rate(R)), "one check: no rate");
        R.add(ck(0.3, 2.0, 0));
        ok(Double.isNaN(Watch.rate(R)), "under 12 h: no rate");
        R.clear();
        R.add(ck(0, 0, 0)); R.add(ck(1, 5, 0)); R.add(ck(2, 8, 2)); R.add(ck(3, 14, 0));   // worn +5, +6; dial down +3
        double r = Watch.rate(R);
        ok(Math.abs(r - 4.5) < 1e-9, "rate " + r);
        double[][] bp = Watch.byPos(R);
        ok(Math.abs(bp[0][0] - 5.5) < 1e-9 && Math.abs(bp[0][1] - 2) < 1e-9, "worn " + java.util.Arrays.toString(bp[0]));
        ok(Math.abs(bp[2][0] - 3) < 1e-9, "dial down " + java.util.Arrays.toString(bp[2]));
        ok(bp[1] == null, "dial up unmeasured");
        long due = Watch.dueAt(R, r);                                  // 14 s now, 16 s to go at 4.5 s/day
        ok(Math.abs(due - (long) ((3 + 16 / 4.5) * Watch.DAY)) < 1000, "due " + due);
        R.add(ck(4, -31, 0));
        ok(Watch.dueAt(R, -2) == R.get(R.size() - 1).t, "already past: now");
        ok(Watch.signed(-1.24, 1).equals("\u22121.2") && Watch.signed(4.0, 1).equals("+4.0"), "signed");

        byte[] b = new byte[48];
        long ms = 1796420000123L;
        Watch.put(b, 40, ms);
        ok(Math.abs(Watch.get(b, 40) - ms) <= 1, "ntp round trip " + Watch.get(b, 40));
        System.out.println(fail == 0 ? "WatchTest ok" : fail + " failed");
        if (fail > 0) System.exit(1);
    }
}
