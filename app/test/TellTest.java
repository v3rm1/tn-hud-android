package com.tokyonight.hud.live;

import java.util.*;

/** What tells a lot in little and gives way: Story, Gist, Make, Purse, Order. Run by test.sh. Exits 1 on any failure. */
public class TellTest {
    static int fails; static final long M = 60000L, H = 3600000L;
    static void is(String what, Object got, Object want) { boolean ok = String.valueOf(got).equals(String.valueOf(want)); System.out.println((ok ? "ok   " : "FAIL ") + what + (ok ? "" : "  got: " + got + "  want: " + want)); if (!ok) fails++; }
    static long at(int d, int m) { return AheadTest.at(d, m); }
    static String ways(List<Make.Way> L) { StringBuilder b = new StringBuilder(); for (Make.Way w : L) b.append(b.length() == 0 ? "" : " | ").append(Day.hm(w.at)).append(' ').append(Make.say(w)); return b.toString(); }
    static double score(Order.W w, String[] k, double[] b, double[][] f, int i) { return b[i] + Order.more(w, k[i], f[i]); }

    public static void main(String[] x) {
        String[][] D = {{"Mia", "dinner at Da Lucia tonight, eight?", "181"}, {"Tom", "can I join the dinner at eight?", "180"}, {"Da Lucia", "your table for three at 20:00 is confirmed, dinner menu inside", "177"}, {"DHL", "parcel out for delivery", "169"}, {"Frau Keller", "a parcel for you is with me", "172"}, {"Shop", "your parcel has shipped", "112"}, {"Jon", "the slides for the review are up", "154"}, {"Lena", "review moved to room four", "159"}, {"Bank", "card payment at Kiosk", "92"}};
        int n = D.length; String[] who = new String[n], say = new String[n]; long[] t = new long[n]; for (int i = 0; i < n; i++) { who[i] = D[i][0]; say[i] = D[i][1]; t[i] = Long.parseLong(D[i][2]) * H / 10; }
        ArrayList<List<int[]>> S = Story.steps(who, say, t); is("from each alone to two", S.get(0).size() + " " + S.get(S.size() - 1).size() + " " + S.size(), "9 2 8");
        TreeSet<String> names = new TreeSet<String>(); boolean all = true; for (List<int[]> s : S) { int k = 0; for (int[] g : s) k += g.length; all &= k == n; } for (int[] g : S.get(Story.start(S))) if (g.length > 1) { Arrays.sort(g); names.add(Arrays.toString(g)); } is("nothing is lost on the way", all, true); is("the dinner, the parcel, the review", names, "[[0, 1, 2], [3, 4, 5], [6, 7]]"); is("what it is about", Story.name(new int[]{0, 1, 2}, who, say).contains("dinner") + " " + Story.name(new int[]{3, 4, 5}, who, say), "true parcel");
        is("asked", Story.asked("stories") + " " + Story.asked("What is going on today?") + " " + Story.asked("tell me a story"), "true true false");

        String L = "Dear tenants, we hope you are well. As you may have noticed, the heating in the house has become unreliable. We have decided to replace the heating system in January. The work on the heating begins on Monday 11 January and takes four days. We thank you for your patience. Please tell Mr. Brandt by 5 January which morning suits you. The hall will be painted some day. With kind regards, the house management.";
        ArrayList<String> G = Gist.sentences(L); is("sentences, Mr. kept together", G.size() + " " + G.get(5), "8 Please tell Mr. Brandt by 5 January which morning suits you."); String b = Gist.brief(L); is("what carries it", b.contains("Monday 11 January") + " " + b.contains("Mr. Brandt") + " " + b.contains("regards") + " " + b.contains("sentence"), "true true false true"); is("a short one is left", Gist.brief("Ok. See you at 9."), "null");
        is("in order, in its own words", b.indexOf("Monday") < b.indexOf("Brandt"), true); boolean[] p = Gist.pick(new double[]{1, 3, 2}, 2); is("the heaviest", Arrays.toString(p), "[false, true, true]"); is("no words, no crash", Gist.weigh(new ArrayList<String>()).length + " " + Gist.sentences("").size(), "0 0");

        List<Make.Ev> E = Arrays.asList(new Make.Ev("review", at(0, 600), at(0, 675), 0), new Make.Ev("groceries", at(0, 960), at(0, 1005), 1.2), new Make.Ev("run", at(0, 1020), at(0, 1065), 1.2), new Make.Ev("one to one", at(0, 780), at(0, 930), 6));
        ArrayList<Make.Way> W = Make.ways(E, 90 * M, at(0, 720), at(0, 1080), at(0, 480), at(0, 1320), 3); is("the gentlest first", ways(W).startsWith("15:30 groceries to ") + " " + (W.get(0).cost <= W.get(1).cost), "true true");
        boolean ok = true; for (Make.Way w : W) { ArrayList<long[]> busy = new ArrayList<long[]>(); busy.add(new long[]{w.at, w.at + 90 * M}); for (Make.Ev e : E) { int k = w.moves.indexOf(e); long s = k < 0 ? e.at : w.to.get(k); for (long[] q : busy) ok &= s >= q[1] || s + e.end - e.at <= q[0]; busy.add(new long[]{s, s + e.end - e.at}); } } is("nothing over another", ok, true);
        is("what can't move blocks it", Make.ways(E, 60 * M, at(0, 600), at(0, 675), at(0, 480), at(0, 1320), 3).size(), 0); is("a free day", ways(Make.ways(new ArrayList<Make.Ev>(), 60 * M, at(0, 725), at(0, 900), at(0, 480), at(0, 1320), 1)), "12:15 nothing has to move");
        is("said", Arrays.toString(Make.parse("make me an hour this afternoon")) + Arrays.toString(Make.parse("Find 90 min tomorrow morning")) + Arrays.toString(Make.parse("free up 2 hours")) + Arrays.toString(Make.parse("make time for 45 min tomorrow")) + Make.parse("make a shopping list") + Make.parse("get up") + Make.parse("find my phone"), "[60, 0, 2][90, 1, 1][120, 0, 0][45, 1, 0]nullnullnull");

        Purse.P w = new Purse.P(); int full = 0; for (int i = 0; i < 6; i++) { int s = Purse.size(w); if (s == Purse.FULL) full++; Purse.pay(w, s); Purse.went(w, 0, 1); } is("one that is swiped away soon comes as a mark", full + " " + Purse.say(Purse.size(w)), "1 as a mark"); for (int i = 0; i < 3; i++) { Purse.pay(w, Purse.size(w)); Purse.went(w, 1, 0); } is("opened, it works its way up", Purse.say(Purse.size(w)), "in full");
        w = new Purse.P(); w.coins = 0; Purse.fill(w, 1000); Purse.fill(w, 1000 + 240); is("it fills by itself", w.coins, "4.0"); for (int i = 0; i < 40; i++) { Purse.pay(w, Purse.size(w)); Purse.went(w, 1, 0); } is("always opened: always in full", Purse.size(w) + " " + (w.coins <= Purse.FILLED), "2 true"); HashMap<String, Purse.P> pm = new HashMap<String, Purse.P>(); pm.put("a", w); is("kept", Purse.keep(Purse.list(Purse.keep(pm))), Purse.keep(pm));

        String[] key = {"cell", "mem", "chats", "calls", "spend"}; double[] base = {0.9, 0.7, 0.5, 0.4, 0.3}; double[][] f = new double[5][]; for (int i = 0; i < 5; i++) f[i] = Order.reasons(key[i], false, 0); Order.W o = new Order.W(); double[] was = o.w.clone();
        is("the reasons explain it", Order.learn(o, key, base, f, 2, -1, 0), true); is("it stands first, its like comes along", (score(o, key, base, f, 2) > score(o, key, base, f, 0)) + " " + (score(o, key, base, f, 3) > score(o, key, base, f, 1)), "true true"); is("in words", Order.say(was, o.w), "here: more people, less phone");
        is("two alike: it alone", Order.learn(o, key, base, f, 3, -1, 2) + " " + (score(o, key, base, f, 3) > score(o, key, base, f, 2)), "false true"); HashMap<String, Order.W> om = new HashMap<String, Order.W>(); om.put("@home", o); is("kept too", Order.keep(Order.list(Order.keep(om))), Order.keep(om));
        if (fails > 0) System.exit(1);
    }
}
