package com.tokyonight.hud.live;

import java.util.ArrayList;
import java.util.Arrays;

/** Combine: what two rows ask together, and the answers */
public class CombineTest {
    static int fail;
    static void is(String what, Object got, Object want) { if (!String.valueOf(got).equals(String.valueOf(want))) { fail++; System.out.println("FAIL " + what + ": " + got + " (want " + want + ")"); } }
    static final long M = 60000L, NOW = 1000000L * 3600000L;
    static Combine.Kind kind(String a, String b) { return Combine.kind(Combine.topic(a), Combine.topic(b)); }
    static String t(String s) { return s == null ? null : s.replaceAll("\\d\\d:\\d\\d", "T"); }
    public static void main(String[] a) {
        is("rain onto the next event", kind("rain", "next"), Combine.Kind.WET);
        is("either way round", kind("next", "rain"), Combine.Kind.WET);
        is("battery onto the trip", kind("cell", "departures~2"), Combine.Kind.LASTS_TRIP);
        is("a chat onto the calendar", kind("chats", "next"), Combine.Kind.INVITE);
        is("no meaning of its own: Ask", kind("mem", "parcels") + " " + kind("rain", "rain"), "ASK ASK");
        for (Combine.Topic x : Combine.Topic.values()) for (Combine.Topic y : Combine.Topic.values()) is("the same both ways " + x + y, Combine.hint(x, y), Combine.hint(y, x));

        Depart.In in = new Depart.In();
        in.hrT = new long[]{NOW, NOW + 60 * M, NOW + 120 * M, NOW + 180 * M}; in.hrPop = new float[]{60, 40, 10, 15};
        is("wet", t(Combine.wet(in, NOW, NOW + 30 * M, "the dentist")), "On the way to the dentist, T to T: 60 % chance of rain. Take a jacket.");
        is("dry", t(Combine.wet(in, NOW + 130 * M, NOW + 150 * M, "the dentist")), "On the way to the dentist, T to T: dry.");
        is("the driest two hours", t(Combine.outside(in, NOW, NOW + 600 * M)), "Best outside: T to T, 15 % chance of rain.");
        is("none before the evening", Combine.outside(in, NOW, NOW + 30 * M), "No forecast for the rest of the day.");

        in.battery = 60; in.band = new double[]{6, 10};
        is("lasts", t(Combine.lasts(in, NOW, NOW + 120 * M, "the end of work")), "Yes: 40 to 48 % left by the end of work (T).");
        is("close", t(Combine.lasts(in, NOW, NOW + 330 * M, "the evening")), "Close: between 5 and 27 % by the evening (T). A short charge makes it safe.");
        is("doesn't", t(Combine.lasts(in, NOW, NOW + 660 * M, "your alarm")), "No: empty before your alarm (T), around T to T. Charge first.");
        is("charging", Combine.lasts(new Depart.In(), NOW, NOW, "x"), "Charging, or the drain isn't known yet.");

        is("tasks in the gap", t(Combine.fits(new ArrayList<String>(Arrays.asList("call mum 20 min", "taxes 2h", "bins 5 min")), new long[]{NOW, NOW + 30 * M})),
                "Free T to T:\nfits: call mum 20 min (20 min)\nno room: taxes 2h (2 h)\nfits: bins 5 min (5 min)");
        ArrayList<long[]> gaps = new ArrayList<long[]>(); gaps.add(new long[]{NOW, NOW + 30 * M});
        is("too short to offer", Combine.invite(gaps, "Anna"), null);
        gaps.add(new long[]{NOW + 60 * M, NOW + 120 * M});
        is("an invitation", t(Combine.invite(gaps, "Anna")), "Hi Anna, I'm free today from T to T. Does that suit you?");
        is("steps that fit", t(Combine.stepsLeft(7000, NOW, new long[]{NOW, NOW + 60 * M})), "3,000 steps to 10,000: 30 min of walking. It fits before T.");
        is("steps that don't", t(Combine.stepsLeft(4000, NOW, new long[]{NOW, NOW + 30 * M})), "6,000 steps to 10,000: 1 h of walking. Until T there is time for about 3,000.");
        System.out.println(fail == 0 ? "CombineTest ok" : "CombineTest " + fail + " failed");
        if (fail > 0) System.exit(1);
    }
}
