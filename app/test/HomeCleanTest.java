package com.tokyonight.hud.live;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;

/** HomeClean, TimelinePlain, LockClean: what the clean home shows, and when */
public class HomeCleanTest {
    static int fail;
    static final long M = 60000L, NOW = 1000000L * 3600000L;
    static void is(String what, Object got, Object want) { if (!String.valueOf(got).equals(String.valueOf(want))) { fail++; System.out.println("FAIL " + what + ": " + got + " (want " + want + ")"); } }
    static HomeData.Row row(String k, String v, int col) { HomeData.Row r = new HomeData.Row(k); r.value = v; r.col = col; return r; }
    static HomeData.Item item(int kind, int at, int len, String t) { HomeData.Item e = new HomeData.Item(); e.kind = kind; e.at = NOW + at * M; e.end = len == 0 ? 0 : e.at + len * M; e.title = t; e.id = 1; return e; }
    static String keys(ArrayList<HomeData.Row> L) { StringBuilder b = new StringBuilder(); for (HomeData.Row r : L) b.append(r.key).append(' '); return b.toString().trim(); }
    public static void main(String[] a) {
        ArrayList<HomeData.Row> R = new ArrayList<HomeData.Row>(); HomeData.Row sec = row("sec", "2 open issues", HomeData.RED), moment = row("light", "golden hour", 1), low = row("light2", "x", 1); sec.alert = true; moment.score = 0.7f; low.score = 0.2f;
        R.addAll(Arrays.asList(row("rain", "dry", 1), row("cell", "62% \u00b7 out 1 W", HomeData.GREEN), row("steps", "6,400", 1), row("chats", "nothing waiting", 1), row("next", "14:00 x", HomeData.ORANGE), sec, moment, low, row("due", "x", 1)));
        HashSet<String> none = new HashSet<String>();
        is("an ordinary day: no facts", keys(HomeClean.pick(R, none, true, false)), "");
        is("what needs you: alerts and what the moment asks for", keys(HomeClean.pick(R, none, false, false)), "sec light");
        is("one you pinned stays, on its own line", keys(HomeClean.pick(R, new HashSet<String>(Arrays.asList("due", "steps")), false, false)) + " / " + keys(HomeClean.pick(R, new HashSet<String>(Arrays.asList("due", "steps")), true, false)), "sec light due / steps");
        is("the charge won't last", keys(HomeClean.pick(R, none, true, true)), "cell");
        R.set(0, row("rain", "15:00-16:00", HomeData.BLUE)); R.set(1, row("cell", "24%", HomeData.ORANGE)); R.set(3, row("chats", "2 waiting", HomeData.CYAN));
        is("rain, a low charge, chats", keys(HomeClean.pick(R, none, true, false)) + " / " + keys(HomeClean.pick(R, none, false, false)), "rain cell / chats sec light");
        is("half a value", HomeClean.brief("62% \u00b7 out 1 W") + " " + HomeClean.brief("dry"), "62% dry");

        is("the phone, nothing to say", HomeClean.phone(61, 0.3f, "WIFI"), "");
        is("the phone, all of it", HomeClean.phone(91, 0.04f, "OFFLINE"), "memory 91% \u00b7 storage 96% full \u00b7 offline");


        ArrayList<HomeData.Item> D = new ArrayList<HomeData.Item>(Arrays.asList(item(HomeData.EVENT, -90, 30, "standup"), item(HomeData.TASK, -60, 0, "call"), item(HomeData.EVENT, -10, 30, "lunch"), item(HomeData.EVENT, 90, 30, "dentist")));
        int[] n = new int[1]; ArrayList<HomeData.Item> P = TimelinePlain.pick(D, NOW, true, false, false, n);
        is("what is over folds", P.size() + " left, " + n[0] + " done, opens " + P.get(TimelinePlain.opens(P, NOW)).title, "2 left, 2 done, opens lunch");
        is("unfolded", TimelinePlain.pick(D, NOW, true, true, false, n).size() + " " + n[0], "4 2");
        is("another day folds nothing", TimelinePlain.pick(D, NOW, false, false, false, n).size() + " " + n[0], "4 0");
        ArrayList<HomeData.Item> O = new ArrayList<HomeData.Item>(Arrays.asList(item(HomeData.LOG, -200, 0, "unlock"), item(HomeData.LOG, -60, 0, "charger in"), item(HomeData.LOG, -2, 0, "unlock"))); String ops = "";
        for (boolean open : new boolean[]{false, true}) ops += TimelinePlain.pick(O, NOW, true, open, true, n).size() + "/" + n[0] + " "; is("ops: what the phone logged folds, and unfolds", ops + TimelinePlain.pick(O, NOW, true, true, false, n).size() + "/" + n[0], "1/2 3/2 1/0");
        is("how long until", TimelinePlain.when(P.get(1), NOW) + ", " + TimelinePlain.when(D.get(1), NOW), "1 h 30, done");
        HomeData.Item e = P.get(1); is("what can be done", TimelinePlain.acts(e, NOW, false), "[2]"); e.loc = "Main St 1"; is("with a place and odds", TimelinePlain.acts(e, NOW, true), "[1, 2, 3]"); e.loc = "https://meet.example/x"; is("a meeting", TimelinePlain.acts(e, NOW, false), "[0, 2]"); is("on now: not to be moved", TimelinePlain.acts(P.get(0), NOW, false), "[]");
HomeData.Row blank = row("trail", "", 1); ArrayList<HomeData.Row> K = new ArrayList<HomeData.Row>(Arrays.asList(row("cell", "62%", 1), row("music", "x", 1), blank, row("steps", "6,400", 1), sec));
        is("the lock's terminal: what needs you first, as many as fit", keys(LockClean.terminal(K, 9)) + " / " + keys(LockClean.terminal(K, 2)), "sec cell steps / sec cell");
        is("the lock's ring says what is on or next", LockClean.next(D, NOW).title, "lunch");
        is("no shouting", TimelinePlain.calm("PRIVATE DNS OFF") + " " + TimelinePlain.calm("Dentist") + " " + TimelinePlain.calm("DHL") + " " + TimelinePlain.calm("APP UPDATED  StoryGraph"), "Private dns off Dentist DHL App updated: StoryGraph");
        System.out.println(fail == 0 ? "HomeCleanTest ok" : "HomeCleanTest " + fail + " failed");
        if (fail > 0) System.exit(1);
    }
}
