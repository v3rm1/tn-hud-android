package com.tokyonight.hud.live;

import java.util.*;

/** The referee: habits are found, chance is not taken for one. */
public class ForecastTest {
    static int fails;
    static void is(String what, Object got, Object want) {
        if (String.valueOf(got).equals(String.valueOf(want))) return;
        System.out.println("FAIL " + what + ": got " + got + ", want " + want); fails++;
    }
    static final String[] APPS = {"chat", "mail", "news", "train", "music", "map", "cam", "bank"};
    /** habit: how often the next app follows a pattern; moved: from that day on another life */
    static Forecast.Model model(double habit, int days, int moved, long seed) {
        Random r = new Random(seed); ArrayList<Forecast.Open> O = new ArrayList<Forecast.Open>(); ArrayList<Trace.Bit> S = AheadTest.weeks(days);
        for (int d = 0; d < days; d++) {
            for (int k = 0; k < 14; k++) {
                long t = AheadTest.at(d, 420 + k * 60 + r.nextInt(30)); int a = r.nextInt(8); boolean work = d % 7 < 5 && k > 1 && k < 10;
                for (int j = 0; j < 4; j++) {
                    O.add(new Forecast.Open(t, t + 60000, APPS[a], work ? "work" : "home", a));
                    a = r.nextDouble() < habit ? (d >= moved ? (a * 3 + 2) % 8 : (a + 1 + a % 2) % 8) : r.nextInt(8);
                    t += 90000;
                }
            }
            if (habit > 0 && d % 7 < 5) O.add(new Forecast.Open(AheadTest.at(d, 1000), AheadTest.at(d, 1001), "train", "work", 3));
        }
        Collections.sort(O, new Comparator<Forecast.Open>() { public int compare(Forecast.Open x, Forecast.Open y) { return Long.compare(x.at, y.at); } });
        return new Forecast.Model(O, Ahead.chain(S), new ArrayList<long[]>(), new ArrayList<long[]>(), AheadTest.at(days - 1, 1435)).learn();
    }
    static String loss(Forecast.Model m) { StringBuilder b = new StringBuilder(); for (double v : m.loss) b.append(' ').append(Math.round(Math.exp(-v) * 100)); return b + " sure " + Math.round(m.sure * 100); }
    public static void main(String[] a) {
        long t0 = System.nanoTime(); Forecast.Model h = model(0.8, 24, 99, 1); long ms = (System.nanoTime() - t0) / 1000000;
        is("habits beat counting:" + loss(h), h.good() && h.loss[Forecast.CHAIN] < h.loss[Forecast.COUNT] - 0.3, true);
        is("in time: " + ms + " ms", ms < 20000, true);
        int fooled = 0; StringBuilder b = new StringBuilder();
        for (int s = 0; s < 12; s++) { Forecast.Model m = model(0, 20, 99, 100 + s); b.append(loss(m)).append(" |"); if (m.good()) fooled++; }
        is("chance is no habit, fooled " + fooled + " of 12:" + b, fooled <= 2, true);
        HashMap<String, Double> n = h.next(AheadTest.at(24, 600), "work", new double[]{1, 0, 0, 0, 0, 0, 0}, new String[]{"*", ">" + h.apps.indexOf("chat")}, new double[]{0, 0, 0, 0, 0, 0, 0, 0, 0, 1});
        double all = 0; String top = null; for (String k : n.keySet()) { all += n.get(k); if (top == null || n.get(k) > n.get(top)) top = k; }
        is("after chat comes mail", top, "mail");
        is("the chances add up to one at most", all <= 1.000001 && all > 0.9, true);
        is("nothing known", model(0.8, 1, 99, 1).judged + " " + new Forecast.Model(new ArrayList<Forecast.Open>(), new ArrayList<Ahead.Stay>(), new ArrayList<long[]>(), new ArrayList<long[]>(), 0).learn().good(), "0 false");
        is("morning and evening are not noon", Forecast.Model.usual(Arrays.asList(7f, 7.5f, 19f, 6.8f, 20f)), 7.0);
        is("asked", Forecast.asked("How will my day go?") + " " + Forecast.asked("where will i be at 18:30?") + " " + Forecast.asked("how good are your guesses") + " " + Forecast.asked("where is my car") + " " + Forecast.asked("when do i leave"), "1 2 3 0 0");
        if (a.length > 0) System.out.println("habits" + loss(h) + " " + ms + " ms; moved" + loss(model(0.8, 24, 16, 1)) + "; chance" + b);
        System.out.println(fails == 0 ? "ForecastTest ok" : "ForecastTest: " + fails + " failures");
        if (fails > 0) System.exit(1);
    }
}
