package com.tokyonight.hud.live;

import java.util.*;

/** Questions to the forecast. */
public class ReckonTest {
    static int fails;
    static void is(String what, Object got, Object want) {
        if (String.valueOf(got).equals(String.valueOf(want))) return;
        System.out.println("FAIL " + what + ": got " + got + ", want " + want); fails++;
    }
    static final long M = 60000L;
    static long at(int day, int min) { return AheadTest.at(day, min); }
    static String q(String s) { Reckon.Q q = Reckon.parse(s); return q == null ? null : q.kind + " " + q.from + " " + q.place + " " + q.minute + " " + q.by + " " + q.bed + " " + q.sure; }
    public static void main(String[] a) {
        is("chance", q("chance I'm home by 18:00?"), "1 null home 1080 true false 0.8");
        is("how likely", q("how likely is it that I'm at work at 9"), "1 null work 540 false false 0.8");
        is("odds", q("what are the odds I'll be at the gym before 7pm"), "1 null gym 1140 true false 0.8");
        is("leave", q("when do I have to leave work to be home by 19:00, 90 % sure"), "2 work home 1140 true false 0.9");
        is("leave from here", q("when should i leave to be at work by 9"), "2 null work 540 true false 0.8");
        is("bed", q("When do I have to leave work to be in bed by 23:00, 80 % sure?"), "2 work home 1380 true true 0.8");
        is("bed after midnight", q("when must i leave to be in bed by 0:30"), "2 null home 1470 true true 0.8");
        is("not these", q("chance of rain by 18:00") + " " + q("when do i leave") + " " + q("when do i have to leave for the dentist") + " " + q("what if i leave at 8:40") + " " + q("chance it rains at 5") + " " + q("when should i go to bed"), "null null null null null null");
        ArrayList<Ahead.Stay> C = Ahead.chain(AheadTest.weeks(26)); Ahead.Plays p = Ahead.play(C, "work", at(28, 510), at(28, 900), at(29, 0), new ArrayList<long[]>(), new Random(1));
        double early = Reckon.by(p, "home", at(28, 1020)), late = Reckon.by(p, "home", at(28, 1110));
        is("home by five hardly, by half past six surely: " + early + " " + late, early < 0.1 && late > 0.9, true);
        long f = (Reckon.first(p, "home", 0.5) - at(28, 0)) / M; is("half by about half past five: " + f, f >= 1035 && f <= 1080, true);
        is("never at the gym", Reckon.first(p, "gym", 0.5) + " " + Reckon.by(p, "gym", at(28, 1400)), "0 0.0");
        ArrayList<double[]> T = Reckon.trips(C, "work", "home", 1020);
        is("half an hour on the way", T.size() > 10 && Math.round(Reckon.quantile(T, 0.8)) == 30, true);
        is("quantile", Reckon.quantile(Arrays.asList(new double[]{50, 1}, new double[]{20, 1}, new double[]{30, 8}), 0.9) + " " + Reckon.quantile(Arrays.asList(new double[]{50, 1}, new double[]{20, 1}, new double[]{30, 8}), 0.95), "30.0 50.0");
        ArrayList<double[]> N = new ArrayList<double[]>(); for (int i = 0; i < 30; i++) { int h = 1050 + i * 9; N.add(new double[]{h, h < 1180 ? 1370 : 1420}); }
        double[] e = Reckon.evening(N, 1380, 0.8); is("home by about seven for bed by eleven: " + e[0], e[0] >= 1080 && e[0] <= 1200 && e[1] >= 0.8, true);
        is("never that early", Reckon.evening(N, 1300, 0.8)[1] < 0.8, true);
        is("too few evenings", Reckon.evening(N.subList(0, 2), 1380, 0.8), null);
        Calendar k = Calendar.getInstance(); k.setTimeInMillis(Reckon.evening(2027 * 1000 + 1)); is("the evening before New Year's morning", k.get(Calendar.YEAR) + " " + k.get(Calendar.MONTH) + " " + k.get(Calendar.DAY_OF_MONTH) + " " + k.get(Calendar.HOUR_OF_DAY), "2026 11 31 0");
        is("routed", Extra.route("chance I'm home by 18:00") + " " + Forecast.asked("which week is this") + " " + Forecast.asked("pauses"), "FORECAST 6 5");
        System.out.println(fails == 0 ? "ReckonTest ok" : "ReckonTest: " + fails + " failures");
        if (fails > 0) System.exit(1);
    }
}
