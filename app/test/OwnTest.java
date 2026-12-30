package com.tokyonight.hud.live;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashMap;

/** What is measured of your own hands, steps and choices: Thumb, Near, Found, Pace, Slip, Pops, Rue, Hold, Stale.looks. Run by test.sh. Exits 1 on any failure. */
public class OwnTest {
    static int fails;
    static void is(String what, Object got, Object want) { boolean ok = String.valueOf(got).equals(String.valueOf(want)); System.out.println((ok ? "ok   " : "FAIL ") + what + (ok ? "" : "  got: " + got + "  want: " + want)); if (!ok) fails++; }

    static int touch(float x, HashMap<Character, Thumb.Off> own, double[] next) { char[] c = {'r', 't', 'y'}; float[] dx = {x, x - 1, x - 2}, dy = {0, 0, 0}; return Thumb.at(c, dx, dy, x < 0.5f ? 0 : x < 1.5f ? 1 : 2, own, next); }

    public static void main(String[] a) {
        // the keys
        HashMap<Character, Thumb.Off> own = new HashMap<Character, Thumb.Off>();
        is("nothing known: the key drawn there", touch(0.1f, own, null) + " " + touch(0.45f, own, null) + " " + touch(0.55f, own, null), "0 0 1");
        double[] t = {0.01, 0.98, 0.01}, r = {0.98, 0.01, 0.01};
        is("near the edge the likelier letter", touch(0.45f, own, t) + " " + touch(0.55f, own, r), "1 0");
        is("well inside a key nothing takes it away", touch(0.2f, own, t) + " " + touch(0.8f, own, r), "0 1");
        for (int i = 0; i < 100; i++) Thumb.add(own, 'r', 0.3f, 0);
        is("a finger that lands to the right", touch(0.58f, own, null), "0");
        is("far off isn't learnt", own.get('r').n + " " + add(own), "100.0 100.0");
        is("kept and read again", Thumb.keep(Thumb.list(Thumb.keep(own))), Thumb.keep(own));
        String[] list = {"the", "this", "to", "that", "right"}; double[] n = Thumb.next(new char[]{'h', 'o', 'x'}, "t", list, new HashMap<String, Integer>());
        is("the next letter", (n[0] > 0.7) + " " + (n[1] > 0.2) + " " + n[2], "true true 0.0"); is("no such word", Thumb.next(new char[]{'a'}, "zz", list, new HashMap<String, Integer>()), "null");

        // the slips
        is("neighbours are near", (Near.apart('r', 't', false) < 1.3) + " " + (Near.apart('p', 't', false) > 1.3) + " " + (Near.apart('z', 't', true) < 1.3) + " " + (Near.apart('z', 't', false) < 1.3), "true true true false");
        is("a neighbour's key costs less than a far one, a swap less than two", (Near.slip("rhe", "the", false) < Near.slip("phe", "the", false)) + " " + (Near.slip("teh", "the", false) < 1) + " " + Near.slip("the", "the", false), "true true 0.0");
        Near.Word cat = new Near.Word("cast"), far = new Near.Word("case"); cat.rank = far.rank = 900;
        is("casy: cast, not case", Near.rank("casy", new ArrayList<Near.Word>(Arrays.asList(far, cat)), false), "[cast, case]");
        far.rank = 900; far.after = 40; is("but after a word it often follows", Near.rank("casy", new ArrayList<Near.Word>(Arrays.asList(cat, far)), false), "[case, cast]");

        // the search bar
        LinkedHashMap<String, float[]> m = new LinkedHashMap<String, float[]>(); Found.note(m, "an", "cAnna", 100); is("once is no habit", Found.lead(m, "an", 100), "null");
        Found.note(m, "an", "cAnna", 101); is("twice leads", Found.lead(m, "an", 101), "cAnna"); is("not yet for the first letter alone", Found.lead(m, "a", 101), "null"); Found.note(m, "anna", "cAnna", 102); is("then for that too", Found.lead(m, "a", 102), "cAnna");
        for (int i = 0; i < 4; i++) Found.note(m, "an", "aantenna", 103); is("what is chosen more leads", Found.lead(m, "an", 103), "aantenna"); is("half a year later nothing", Found.lead(m, "an", 300), "null"); is("search kept", Found.keep(Found.list(Found.keep(m))), Found.keep(m));

        // steps and departures
        int[] w = new int[40]; for (int i = 0; i < 40; i++) w[i] = 70 + i; is("the pace", Pace.at(w, 0.5) + " " + Pace.at(w, 0.1) + " " + Pace.at(new int[]{100}, 0.5), "90.0 74.0 75.0");
        is("minutes to a stop", Pace.minutes(400, 75) + " " + Pace.minutes(400, 90), "7 6"); is("a stretch that tells", Pace.good(90, 65, 12, 100) + " " + Pace.good(90, 65, 60, 100) + " " + Pace.good(900, 65, 12, 100) + " " + Pace.good(90, 65, 12, 20), "true false false false");
        is("what sort of departure", Slip.kind("Zug nach Berlin", null, 600, false) + " " + Slip.kind("Review", "", 600, false) + " " + Slip.kind("Dinner", "", 1140, false) + " " + Slip.kind("Brunch", "", 660, true), "ride work own own");
        String s = ""; for (int i = 0; i < 5; i++) s = Slip.add(s, "work", i); is("five are too few", Slip.of(s, "work") == null, "true"); for (int i = 0; i < 6; i++) s = Slip.add(s, "own", 20 + i);
        is("by its kind, else all", Slip.of(s, "own").length + " " + Slip.of(s, "work").length + " " + Slip.of(s, "own")[0], "6 11 20"); is("bounds", Slip.add("", "own", 400), "own\t45\n");
        long M = 60000, now = 1000 * M; long[] at = {now + 60 * M}, end = {now + 120 * M}; int[] way = {30};
        double[] early = Odds.play(at, end, way, null, new int[][]{{0}}, now + 25 * M, now, new double[]{1}, 7), late = Odds.play(at, end, way, null, new int[][]{{15}}, now + 25 * M, now, new double[]{1}, 7); is("the odds draw from them", early[0] + " " + late[0], "1.0 0.0");

        // pop-ups
        float[] never = {0, 12, 0}, liked = {9, 1, 0};
        is("a sender always swiped away", Pops.stop(0.4, 30, never, null, false), "true"); is("a sender you like in an app you don't", Pops.stop(0.05, 40, liked, null, false), "false"); is("at this hour only", Pops.stop(0.3, 40, new float[]{4, 12, 0}, new float[]{0, 12, 0}, false) + " " + Pops.stop(0.3, 40, new float[]{4, 12, 0}, new float[]{4, 0, 0}, false), "true false");
        is("a person needs eight of their own", Pops.stop(0.02, 90, new float[]{0, 5, 0}, null, true) + " " + Pops.stop(0.02, 90, never, null, true), "false true"); is("too little known", Pops.stop(0.05, 5, null, null, false), "false"); is("a sender without the count", Pops.sender("a.b", "Anna (3)"), "a.b|anna");

        // taken back, holds, looks
        is("surer each time", Rue.needs(0.3, 0) + " " + Rue.needs(0.3, 2) + " " + Rue.needs(0.3, 9), "0.3 0.7 0.95");
        int[] q = new int[60]; Arrays.fill(q, 110); int[] slow = new int[60]; Arrays.fill(slow, 480); int[] mid = new int[60]; Arrays.fill(mid, 280); is("a hold", Hold.after(q, 400) + " " + Hold.after(slow, 400) + " " + Hold.after(mid, 400) + " " + Hold.after(new int[3], 400), "300 570 370 400");
        int[] d = new int[30]; Arrays.fill(d, 90); is("a swipe", Hold.far(d, new int[0]) + " " + Hold.far(d, new int[]{50, 52, 54}) + " " + Hold.far(new int[2], new int[0]), "63.0 50.0 60.0");
        is("looks", Stale.looks(new int[]{0, 1, 1, 0, 0, 0, 0, 0, 0, 0}, 0) + " " + Stale.looks(new int[]{0, 1, 1, 1, 1, 6, 0, 0, 0, 0}, 0) + " " + Stale.looks(new int[10], 8) + " " + Stale.looks(new int[]{9, 1, 0, 0, 0, 0, 0, 0, 0, 0}, 0), "3 6 2 2");
        HashMap<Integer, int[]> p = new HashMap<Integer, int[]>(); p.put(3, new int[]{1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11}); is("looks kept", Stale.text(Stale.paces(Stale.text(p))), "3|1,2,3,4,5,6,7,8,9,10|11\n");
        if (fails > 0) System.exit(1);
    }
    private static float add(HashMap<Character, Thumb.Off> own) { Thumb.add(own, 'r', 1.4f, 0); return own.get('r').n; }
}
