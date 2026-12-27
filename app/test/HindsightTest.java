package com.tokyonight.hud.live;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.TimeZone;

/** What an evening costs, days alike, what started a scroll, what may wait. */
public class HindsightTest {
    static int fails;
    static void is(String what, Object got, Object want) {
        if (String.valueOf(got).equals(String.valueOf(want))) return;
        System.out.println("FAIL " + what + ": got " + got + ", want " + want); fails++;
    }
    static final long M = 60000L;
    static Toll.Eve eve(double end, double home, double eur, double less) { Toll.Eve e = new Toll.Eve(); e.end = end; e.home = home; e.eur = eur; e.less = less; return e; }
    static final double N = Double.NaN;

    public static void main(String[] a) {
        TimeZone.setDefault(TimeZone.getTimeZone("UTC"));
        // ---- what a yes costs
        is("asked", Toll.parse("What would dinner on friday cost me?") + "|" + Toll.parse("what does a pizza cost") + "|" + Toll.parse("what is the cost"), "dinner on friday|null|null");
        is("evenings", Toll.evening(18 * 60, 20 * 60) + " " + Toll.evening(9 * 60, 21 * 60) + " " + Toll.evening(14 * 60, 15 * 60), "true false false");
        is("alike", Toll.alike("Dinner with Mia", null, "Dinner at Tom's", null) + " " + Toll.alike("Climbing", "Hall 1", "Board games", "hall 1") + " " + Toll.alike("Climbing", null, "The dinner", null), "true true false");
        String[] s = Toll.say(Toll.sum(Arrays.asList(eve(1420, 1460, 30, 50), eve(1400, N, 18, 20), eve(1430, 1470, 61, N)), true), "next day begins 09:00 with standup");
        is("said", s[0] + " | " + s[1], "over about 23:40, 30 \u20ac | from 3 evenings like it, between 18 and 61 \u20ac");
        is("two say nothing", Toll.say(Toll.sum(Arrays.asList(eve(1, 1, 1, 1), eve(1, 1, 1, 1)), true), null), null);

        // ---- days alike
        double[][] past = {{3, 540, 1020, 420, 7, 0}, {0, N, N, 500, 25, 0}, {3, 560, 1000, 410, 8, 1}, {3, 540, 1020, 420, 7, 0}, {N, N, N, N, 7, 0}};
        is("the closest weekdays", Arrays.toString(Alike.near(new double[]{3, 540, 1020, 420, 7, 0}, past, false, new boolean[]{false, false, false, true, false}, 3)), "[0, 2, 1]");
        is("a day", Alike.say("Tue 1 Dec", 9000, 150, 4.2, 12.4, Arrays.asList(new long[]{9 * 60 * M, 12 * 60 * M}, new long[]{17 * 60 * M, 20 * 60 * M}), 0), "Tue 1 Dec: out 9:00 to 20:00, 4.2 km on foot, 12 \u20ac, 2 h 30 on the phone");
        is("asked for", Alike.asked("days like this") && Alike.asked("What were days like today?") && !Alike.asked("i like this day"), true);

        // ---- what pulled you in
        List<Trace.Use> U = Arrays.asList(new Trace.Use("WhatsApp", 100 * M, 101 * M), new Trace.Use("Instagram", 101 * M, 127 * M), new Trace.Use("Reddit", 200 * M, 215 * M), new Trace.Use("Instagram", 300 * M, 305 * M), new Trace.Use("Instagram", 307 * M, 312 * M));
        List<Pulled.Note> notes = Arrays.asList(new Pulled.Note(98 * M, "WhatsApp", "Tom"), new Pulled.Note(150 * M, "Reddit", "Reddit"));
        ArrayList<Pulled.Pull> P = Pulled.chains(U, notes, Arrays.asList("Instagram", "Reddit"));
        is("two long ones", P.size(), 2);
        is("Tom did", Pulled.line(P.get(0), Locale.UK), "Thu 01:40  Tom in WhatsApp, then Instagram, 27 min");
        is("you did", Pulled.line(P.get(1), Locale.UK), "Thu 03:20  you opened Reddit yourself, 15 min");
        is("causes", Pulled.causes(P).size() + " " + Arrays.toString(Pulled.causes(P).get(0)), "1 [WhatsApp, Tom, 1, 26]");

        // ---- what waits
        is("hold", Arrays.toString(Holds.parse("Hold Teams until 12:00")) + Arrays.toString(Holds.parse("release teams")) + Arrays.toString(Holds.parse("hold on")) + Arrays.toString(Holds.parse("hold teams until 3")), "[add, Teams, 12][release, teams]nullnull");
        ArrayList<Holds.Hold> H = Holds.list("Teams\t\t12\nWhatsApp\tTom\t18\nbad\n");
        is("waits", Holds.waits(H, "teams", "Anna", 9) + " " + Holds.waits(H, "Teams", null, 12) + " " + Holds.waits(H, "WhatsApp", "Tom", 17) + " " + Holds.waits(H, "WhatsApp", "Mia", 17) + " " + Holds.waits(H, "Teams", null, 2), "12 -1 18 -1 -1");

        // ---- settings on the past
        ArrayList<Hindsight.Note> L = new ArrayList<Hindsight.Note>(); long[][] due = new long[24][3];
        for (int i = 0; i < 24; i++) { int h = i < 20 ? 8 : 14; long at = i * 1440L * M + h * 60 * M; L.add(new Hindsight.Note(at, h, i == 0 ? at + 5 * M : i > 20 ? at + M : 0)); for (int k = 0; k < 3; k++) due[i][k] = i * 1440L * M + new int[]{9, 12, 18}[k] * 60 * M; }
        Hindsight.Win w = Hindsight.best("Teams", L, due);
        is("the hour before you answer them", Hindsight.line(w), "Teams held until 9:00: 20 fewer pop-ups, 1 you went to at once would have waited 1 h");
        is("no clear case", Hindsight.best("Teams", L.subList(0, 5), due), null);
        is("asked too", Hindsight.asked("What should I hold?") && Around.asked("the moment of my last photo") && Pulled.asked("what pulled me in"), true);
        for (String l : new String[]{"hold teams until 12:00", "what pulled me in", "days like this", "what should i hold", "what would dinner on friday cost me", "who was i with when i was at the dentist", "the moment of my last photo"}) is("routed: " + l, Extra.route(l) != null, true);
        is("why is still why", Extra.route("why is my phone hot"), "WHY");
        System.out.println(fails == 0 ? "HindsightTest ok" : "HindsightTest: " + fails + " failures");
        if (fails > 0) System.exit(1);
    }
}
