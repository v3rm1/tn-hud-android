package com.tokyonight.hud.live;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.TimeZone;

/** The one timeline and what is asked of it: which moment, what lies around it, days with against days without. */
public class JoinedTest {
    static int fails;
    static void is(String what, Object got, Object want) {
        if (String.valueOf(got).equals(String.valueOf(want))) return;
        System.out.println("FAIL " + what + ": got " + got + ", want " + want); fails++;
    }
    static final long H = 3600000L, DAY = 86400000L, T = 1000 * DAY;             // midnight, UTC
    static Trace.Bit bit(int kind, double h, double len, String what, String more) { return new Trace.Bit(kind, T + (long) (h * H), T + (long) ((h + len) * H), what, more); }
    static String q(String l) { Joined.Q q = Joined.parse(l); return q == null ? "none" : q.usual != null ? q.usual + " " + q.words : q.ask + " " + q.rel + " " + q.walk + " " + q.words; }

    public static void main(String[] a) {
        TimeZone.setDefault(TimeZone.getTimeZone("UTC"));
        is("who", q("Who was I with when I was at the dentist?"), "0 0 -1 [dentist]");
        is("playing on the walk after", q("what was playing on the walk after the concert"), "4 0 2 [concert]");
        is("spent on the day", q("how much did I spend on the day I met Mia"), "3 3 -1 [mia]");
        is("where before", q("where was i before the standup"), "1 1 -1 [standup]");
        is("last time", q("when was the last time I was at the climbing gym"), "7 0 -1 [climbing, gym]");
        is("walk by itself", q("what was playing on my walk"), "4 0 -1 []");
        is("a habit", q("how do I sleep after climbing"), "sleep [climbing]");
        is("money on days", q("how much do I spend on days with Mia"), "spend [mia]");
        for (String l : new String[]{"what was I doing tuesday around 3", "what did I do yesterday", "where was I on tuesday", "what was I doing after 3", "what did I do before lunch", "how far did I walk last week", "who called", "where is this", "how much did I spend this week"})
            is("not this: " + l, q(l), "none");

        List<Trace.Bit> L = new ArrayList<Trace.Bit>(Arrays.asList(bit(Trace.EVENT, 9, 1, "Dentist", "Main street 1"), bit(Trace.CALL, 9.5, 0.1, "Mia", "called you"), bit(Trace.PAY, 10.2, 0, "Rewe", "EUR"), bit(Trace.EVENT, 33, 1, "Dentist", ""), bit(Trace.PLAY, 11, 0.05, "Song", "Band")));
        L.get(2).n = 12.5; L.get(0).id = 7;
        Joined.Q d = Joined.parse("who was I with when I was at the dentist");
        is("the newest that has been", Joined.find(L, d, T + 20 * H).size() + " " + Joined.find(L, d, T + 40 * H).get(0).at / H, "1 " + (T / H + 33));
        is("half a word is none", Joined.has("Dentist", Arrays.asList("den")), false);
        is("the start of one is", Joined.has("Dentistry", Arrays.asList("dentist")), true);
        long[] s = Joined.span(d, L.get(0), T);
        HashMap<Long, List<String>> with = new HashMap<Long, List<String>>(); with.put(7L, Arrays.asList("Dr Lee"));
        is("who it was", Joined.tell(d, Trace.in(L, -1, s[0], s[1]), with, Locale.UK), "Dentist, with Dr Lee (calendar)\nMia: called you at 09:30");
        Joined.Q p = Joined.parse("what did I spend after the dentist"); s = Joined.span(p, L.get(0), T);
        is("paid after", Joined.tell(p, Trace.in(L, -1, s[0], s[1]), with, Locale.UK), "12.50 \u20ac at Rewe, 10:12");
        is("nobody", Joined.tell(d, new ArrayList<Trace.Bit>(), with, Locale.UK), "Nothing on the phone says who.");

        is("two are too few", Joined.compare("sleep", "climbing", Arrays.asList(400.0, 420.0), Arrays.asList(1.0)), "Only 2 days with \u201cclimbing\u201d so far; three are needed.");
        is("days against days", Joined.compare("sleep", "climbing", Arrays.asList(400.0, 420.0, 440.0), Arrays.asList(380.0, 390.0, 390.0, 400.0, 500.0)).split("\n")[0], "Usually 7 h 0 of sleep the night after, against 6 h 30 otherwise.");

        ArrayList<Trace.Bit> S = Trace.stays("100|home|80|0\n200||70|0\nbad\n300|work|60|0", 400 * 60000L);
        is("stays", S.size() + " " + S.get(0).end / 60000 + " " + S.get(1).what + " " + S.get(1).end / 60000, "2 200 work 400");
        List<double[]> F = Arrays.asList(new double[]{T, 49, 8}, new double[]{T + H, 49.01, 8}, new double[]{T + 2 * H, 49.01, 8}, new double[]{T + 3 * H, 49, 8});
        is("away", Trace.away(F, 49, 8).size() + " " + (Trace.away(F, 49, 8).get(0)[1] - T) / H, "1 2");
        is("back", (Trace.back(F, 49, 8, T + H, T + 9 * H) - T) / H, 3);
        is("never away is never back", Trace.back(F.subList(0, 1), 49, 8, T, T + 9 * H), 0);

        ArrayList<Trace.Bit> A = Around.pick(new ArrayList<Trace.Bit>(Arrays.asList(bit(Trace.WROTE, 9, 0, "Mia", "WhatsApp"), bit(Trace.WROTE, 9.2, 0, "Mia", "WhatsApp"), bit(Trace.PLAY, 8.6, 0.05, "far", ""), bit(Trace.PLAY, 9.4, 0.05, "near", ""), bit(Trace.PLAY, 9.6, 0.05, "next", ""),
                bit(Trace.PHOTO, 9.5, 0, "photo", ""), bit(Trace.EVENT, 12, 1, "later", ""))), T + (long) (9.5 * H));
        StringBuilder b = new StringBuilder(); for (Trace.Bit x : A) b.append(x.what).append(' ');
        is("around a photo", b.toString(), "Mia near next ");
        System.out.println(fails == 0 ? "JoinedTest ok" : "JoinedTest: " + fails + " failures");
        if (fails > 0) System.exit(1);
    }
}
