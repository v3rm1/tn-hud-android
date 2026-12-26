package com.tokyonight.hud.live;

/** AskOver: which of the screen's offers an order means, and what is a question about the screen */
public class AskOverTest {
    static void is(String what, Object got, Object want) { if (!String.valueOf(want).equals(String.valueOf(got))) { System.out.println("FAIL " + what + ": " + got + ", wanted " + want); System.exit(1); } }

    public static void main(String[] a) {
        String[] at = {"copy", "19:00", "route", "call", "open"};
        is("add this", AskOver.pick("Add this", at), 1);
        is("put that in my calendar", AskOver.pick("put that in my calendar", at), 1);
        is("where is this?", AskOver.pick("Where is this?", at), 2);
        is("call them", AskOver.pick("call them", at), 3);
        is("copy the code", AskOver.pick("copy it", at), 0);
        is("ruf da an", AskOver.pick("ruf da an", at), 3);
        is("an order that isn't about the screen", AskOver.pick("add milk to the shopping list", at), -1);
        is("nothing like it there", AskOver.pick("call them", new String[]{"copy"}), -1);
        is("a long question", AskOver.pick("what do they say about where this is going to end up", at), -1);
        is("about it", AskOver.about("what is this about?") + " " + AskOver.about("summarise") + " " + AskOver.about("fasse das zusammen"), "true true true");
        is("not about it", AskOver.about("set a timer for ten minutes") + " " + AskOver.about("how long until sunset"), "false false");
        is("a reply", AskOver.reply("reply that I'm late") + " " + AskOver.reply("answer them") + " " + AskOver.reply("what is the answer to life"), "true true false");
        System.out.println("AskOverTest ok");
    }
}
