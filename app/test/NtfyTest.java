package com.tokyonight.hud.live;

import java.util.ArrayList;

/** ntfy: what you say, what is kept, which rows, and the rules on a message, a walk and a night. */
public class NtfyTest {
    static int fails;
    static void is(String what, Object got, Object want) {
        if (String.valueOf(got).equals(String.valueOf(want))) return;
        System.out.println("FAIL " + what + ": got " + got + ", want " + want); fails++;
    }
    static Ntfy.Msg msg(long at, String topic, String title, String text, int priority) {
        Ntfy.Msg m = new Ntfy.Msg(); m.at = at; m.topic = topic; m.title = title; m.text = text; m.priority = priority; return m;
    }
    static String rule(String l) { Object[] p = Trigger.parse(l); return p == null ? "none" : p[5] + " > " + p[7]; }

    public static void main(String[] a) {
        is("status", Ntfy.parse("ntfy")[0], "status");
        is("setup", Ntfy.parse("Set up ntfy")[0], "setup");
        is("a topic keeps its capitals", Ntfy.parse("ntfy pc topic MyPc_1")[1], "MyPc_1");
        is("a server", Ntfy.parse("ntfy server https://push.example.org/")[1], "https://push.example.org");
        is("no server", Ntfy.parse("ntfy server push"), null);
        is("something else", Ntfy.parse("ntfy is great"), null);

        long now = 1000L * 86400000L;
        ArrayList<Ntfy.Msg> L = new ArrayList<Ntfy.Msg>();
        L.add(msg(now - 20 * 86400000L, "old", "", "x", 3));
        L.add(msg(now - 5000, "backup", "Backup", "one\ttwo\nthree", 3));
        L.add(msg(now - 4000, "door", "", "open", 2));
        L.add(msg(now - 3000, "backup", "Backup", "failed on /home", 5));
        ArrayList<Ntfy.Msg> K = Ntfy.log(Ntfy.lines(L), now);
        is("two weeks are kept", K.size(), 3);
        is("no tabs or lines inside", K.get(0).text, "one two three");
        is("a row to a topic, none of low priority", Ntfy.rows(K, now - 86400000L).size(), 1);
        is("the newest", Ntfy.rows(K, now - 86400000L).get(0).text, "failed on /home");
        for (Ntfy.Msg m : K) m.gone = true;
        is("removed stays removed", Ntfy.rows(Ntfy.log(Ntfy.lines(K), now), 0).size(), 0);

        is("a rule on words", rule("when ntfy backup says failed, tell me"), "ntfy:backup|failed > tell me");
        is("a rule on a topic", rule("when ntfy door sends something, torch"), "ntfy:door > torch");
        is("a rule on a walk", rule("when i walk 5 km, tick read"), "walked:5 > tick read");
        is("the action first", rule("tick read when i run more than 7,5 km"), "ran:7.5 > tick read");
        is("a rule on a night", rule("when i'm in bed before 23:00, tick sleep"), "bed:1380 > tick sleep");
        is("eleven is at night", rule("when i go to bed by 11, tick sleep"), "bed:1380 > tick sleep");
        is("half past midnight", rule("when i am in bed before 0:30, tick sleep"), "bed:1470 > tick sleep");
        is("no night at noon", Trigger.event("in bed before 15:00"), null);

        String seen = Ntfy.event(K.get(2));
        is("the words are in it", Trigger.matches("ntfy:backup|failed", seen), true);
        is("they are not", Trigger.matches("ntfy:backup|done", seen), false);
        is("another topic", Trigger.matches("ntfy:back", seen), false);
        is("the topic's name is no word of it", Trigger.matches("ntfy:backup|ntfy", seen), false);
        is("any message", Trigger.matches("ntfy:backup", seen), true);
        is("far enough", Trigger.matches("walked:5", "walked:5.02"), true);
        is("a run counts as a walk", Trigger.matches("walked:5", "ran:6.00"), true);
        is("a walk is no run", Trigger.matches("ran:5", "walked:6.00"), false);
        is("not far enough", Trigger.matches("walked:5", "walked:4.99"), false);
        is("a ride is neither", Trigger.matches("walked:5", "rode:20.00"), false);
        is("early", Trigger.matches("bed:1380", "bed:1375"), true);
        is("late", Trigger.matches("bed:1380", "bed:1445"), false);
        for (String e : new String[]{"ntfy:backup|failed", "ntfy:door", "walked:5", "ran:7.5", "bed:1380", "bed:1470"}) is("said and read back", Trigger.event(Trigger.say(e).toLowerCase()), e);

        System.out.println(fails == 0 ? "NtfyTest ok" : "NtfyTest: " + fails + " failures");
        if (fails > 0) System.exit(1);
    }
}
