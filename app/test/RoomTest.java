package com.tokyonight.hud.live;

import java.util.*;

/** What shapes the screen by itself: Bid, Brief, Notch, Halves, Rush and the tasks that flow (Doing.pack). Run by test.sh. Exits 1 on any failure. */
public class RoomTest {
    static int fails; static final long M = 60000L;
    static void is(String what, Object got, Object want) { boolean ok = String.valueOf(got).equals(String.valueOf(want)); System.out.println((ok ? "ok   " : "FAIL ") + what + (ok ? "" : "  got: " + got + "  want: " + want)); if (!ok) fails++; }
    static final Brief.Wide W = new Brief.Wide() { public float of(String s) { return s.length(); } };
    static Halves.Thing th(String n, double w, String... t) { return new Halves.Thing(n, w, n, new HashSet<String>(Arrays.asList(t))); }
    static String names(List<Halves.Part> L) { StringBuilder b = new StringBuilder(); for (Halves.Part p : L) b.append(b.length() == 0 ? "" : ", ").append(p.word).append(' ').append(p.has.size()); return b.toString(); }

    public static void main(String[] a) {
        // room
        int N = Bid.WAITS; double[] w = {9, 2, 1};
        is("room for all", Arrays.toString(Bid.solve(w, new int[]{N, N, N}, new int[]{2, 2, 2}, 2, 200)), "[2, 2, 2]");
        is("little room: the one that matters in full", Bid.solve(w, new int[]{N, N, N}, new int[]{2, 2, 2}, 2, 60)[0] + " " + Bid.solve(w, new int[]{N, N, N}, new int[]{2, 2, 2}, 2, 60)[2], "2 -1");
        is("one that must stand does, whatever it is worth", Bid.solve(w, new int[]{N, N, 1}, new int[]{2, 2, 1}, 2, 96)[2], 1);
        is("too little for the least: the others wait", Arrays.toString(Bid.solve(w, new int[]{1, 1, N}, new int[]{2, 2, 2}, 2, 30)), "[1, 1, -1]");
        Random r = new Random(5); boolean fits = true, best = true;
        for (int k = 0; k < 200; k++) {
            int n = 1 + r.nextInt(5), room = r.nextInt(220); double[] v = new double[n]; int[] lo = new int[n], hi = new int[n]; for (int i = 0; i < n; i++) { v[i] = r.nextDouble() * 9; lo[i] = N; hi[i] = r.nextInt(3); } int[] g = Bid.solve(v, lo, hi, 2, room); int h = 0; for (int x : g) h += x == N ? 0 : Bid.HIGH[x] + 2; fits &= h <= room;
            double most = 0; for (int c = 0; c < Math.pow(4, n); c++) { int q = c, u = 0; double t = 0; for (int i = 0; i < n; i++) { int l = q % 4 - 1; q /= 4; if (l > hi[i]) { u = 9999; break; } if (l != N) { u += Bid.HIGH[l] + 2; t += v[i] * Bid.GOOD[l]; } } if (u <= room / 2 * 2) most = Math.max(most, t); } best &= Math.abs(most - Bid.total(v, g)) < 1e-6;
        }
        is("never more than the room, and none better", fits + " " + best, "true true");
        is("near beats far, due beats both, seen often is worth less", (Bid.worth(HomeData.EVENT, false, 20, 0, 1, 0, false) > Bid.worth(HomeData.EVENT, false, 400, 0, 1, 0, false)) + " " + (Bid.worth(HomeData.TASK, true, 10, 0, 1, 0, false) > Bid.worth(HomeData.EVENT, false, 20, 0, 1, 0, false)) + " " + (Bid.worth(HomeData.CHAT, false, Bid.NEVER, 60, 1, 0, true) < Bid.worth(HomeData.CHAT, false, Bid.NEVER, 60, 1, 0, false)), "true true true");

        // wording
        String s = "design review with Jon and Lena in room 2 (weekly)"; is("in full where it fits", Brief.fit(s, 60, W), s); is("without the brackets", Brief.fit(s, 45, W), "design review with Jon and Lena in room 2"); is("without the place", Brief.fit(s, 30, W), "design review with Jon & Lena"); is("without the people", Brief.fit(s, 20, W), "design review");
        is("the last thing said goes first", Brief.fit("dentist, 14 min on foot \u00b7 bring the card", 24, W), "dentist, 14 min on foot"); is("whole words, no loose end", Brief.fit("quarterly planning session and lunch", 24, W), "quarterly planning");
        is("what turns the meaning stays", Brief.fit("gym with Tom, cancelled", 12, W), "null"); is("nor is a word cut", Brief.fit("Donaudampfschifffahrt", 10, W), "null"); is("German", Brief.fit("Termin mit Anna um 15 Uhr", 16, W), "Termin mit Anna");

        // notches
        ArrayList<Integer> had = new ArrayList<Integer>(Arrays.asList(400, 402, 398, 850, 401)); ArrayList<double[]> p = Notch.peaks(had); is("one notch where you stopped often", p.size() + " " + Math.round(p.get(0)[0] * 100), "1 40");
        is("drawn in near it, free elsewhere", Math.abs(Notch.pull(p, 0.415) - 0.4) < 0.004 ? "near" : Notch.pull(p, 0.415), "near"); is("free", Notch.pull(p, 0.6), 0.6); boolean up = true; for (int i = 1; i <= 1000; i++) up &= Notch.pull(p, i / 1000.0) >= Notch.pull(p, (i - 1) / 1000.0) - 1e-9; is("never backwards", up, true);
        LinkedHashMap<String, ArrayList<Integer>> m = new LinkedHashMap<String, ArrayList<Integer>>(); for (int i = 0; i < 20; i++) Notch.add(m, "brightness|@home", i / 20.0); is("the last fourteen, kept and read again", m.get("brightness|@home").size() + " " + Notch.keep(Notch.list(Notch.keep(m))).equals(Notch.keep(m)), "14 true");

        // three taps
        ArrayList<Halves.Thing> T = new ArrayList<Halves.Thing>(); String[] tag = {"reach", "read", "go", "switch", "hear"}; for (int i = 0; i < 60; i++) T.add(th("thing " + i, 1 + i % 3, tag[i % 5]));
        ArrayList<Halves.Part> P = Halves.words(T, new HashSet<String>()); is("four words, a part each", P.size() + " " + P.get(0).has.size() + " " + Halves.others(T, P).size(), "4 12 12"); is("a word that holds all tells nothing", Halves.words(P.get(0).has, new HashSet<String>()).size(), 0);
        ArrayList<Halves.Thing> al = new ArrayList<Halves.Thing>(); for (String n : "Anna Bank Books Clock Dice Eggs Files Gmail Maps Notes Phone Radio Signal Tram Wiki Zotero".split(" ")) al.add(th(n, 1)); ArrayList<Halves.Part> q = Halves.letters(al); int all = 0; for (Halves.Part x : q) all += x.has.size(); is("then the letters", names(q) + " = " + all, "a to c 4, d to g 4, m to r 4, s to z 4 = 16");
        is("what an app is for", new TreeSet<String>(Halves.tags("WhatsApp com whatsapp", 4)) + " " + new TreeSet<String>(Halves.tags("DB Navigator de hafas android db", 6)) + " " + new TreeSet<String>(Halves.tags("Xyz", -1)), "[reach] [go] []");

        // the list
        is("slow: in full, fast: far off", Rush.scale(400) + " " + (Rush.scale(3000) < 0.45) + " " + Rush.scale(99999), "1.0 true 0.03"); is("where the rows stand", Arrays.toString(Rush.places(new int[]{5, 5, 4}, 1, 30)), "[46.0, 108.0, 246.0, 308.0]");
        ArrayList<Rush.Group> g = Rush.groups(new long[]{9, 9, 9, 8}, new String[]{"a", "b", "b", "a"}); is("by the hour", g.size() + " " + g.get(0).n + " " + g.get(0).most + " " + g.get(1).from, "2 3 b 3");

        // the day gives way
        List<Doing.Done> none = new ArrayList<Doing.Done>(); List<Doing.Want> want = Arrays.asList(new Doing.Want("a", 30 * M, 1000 * M), new Doing.Want("b", 60 * M, 160 * M)); List<long[]> free = Arrays.asList(new long[]{90 * M, 165 * M}, new long[]{300 * M, 400 * M});
        is("another order when more fit so", Arrays.toString(Doing.pack(free, want, none, null)), "[" + 300 * M + ", " + 90 * M + "]"); is("as they come when all fit", Arrays.toString(Doing.pack(Arrays.asList(new long[]{0 + 15 * M, 300 * M}), want, none, null)), "[" + 15 * M + ", " + 60 * M + "]");
        is("one that fits nowhere gives way", Doing.pack(Arrays.asList(new long[]{15 * M, 50 * M}), want, none, null)[1], 0);
        if (fails > 0) System.exit(1);
    }
}
