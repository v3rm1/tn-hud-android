package com.tokyonight.hud.live;

import java.util.Calendar;

/** SendLater: what is asked for, the times, and the list */
public class SendLaterTest {
    static void is(String what, Object got, Object want) { if (!String.valueOf(want).equals(String.valueOf(got))) { System.out.println("FAIL " + what + ": " + got); System.exit(1); } }
    static long at(int day, int h, int m) { Calendar k = Calendar.getInstance(); k.clear(); k.set(2026, Calendar.DECEMBER, day, h, m); return k.getTimeInMillis(); }
    static String p(String s, long now) { SendLater.Msg m = SendLater.parse(s, now); return m == null ? null : m.who + "|" + (m.at == 0 ? m.place : String.valueOf((m.at - at(27, 0, 0)) / 60000)) + "|" + m.text; }

    public static void main(String[] a) {
        long now = at(27, 21, 0);
        is("a time that is over today", p("send Mia at 8:00: happy birthday", now), "Mia|1920|happy birthday");
        is("still today", p("text Tom Berg 22.30, are you up?", now), "Tom Berg|1350|are you up?");
        is("tomorrow, though today is still to come", p("tell Mia tomorrow at 23:15: good luck", now), "Mia|2835|good luck");
        is("said after it", p("message Mia at 9:05 tomorrow: on my way", now), "Mia|1985|on my way");
        is("at a place", p("text Tom when I'm at home: which one was it?", now), "Tom|home|which one was it?"); is("in other words", p("write Mia when I get to the office: hi", now), "Mia|office|hi");
        is("no time", p("send Mia at 25:00: hi", now), null); is("a plain message", p("text Mia hello", now), null); is("a question", p("when is the dentist at 8:00?", now), null);

        is("typed", SendLater.typed("9:30", now), at(28, 9, 30)); is("an hour alone", SendLater.typed("22", now), at(27, 22, 0)); is("tomorrow", SendLater.typed("tomorrow 22", now), at(28, 22, 0));
        is("nonsense", SendLater.typed("soon", now), 0);
        is("in the evening", SendLater.times(now).size(), 3); is("at night there is the morning too", SendLater.times(at(27, 5, 0)).size(), 5); is("each to come", (Long) SendLater.times(now).get(1)[1] > now, true);

        SendLater.Msg m = SendLater.parse("send Mia at 8:00: happy birthday", now); m.key = "0|wa|1"; m.pkg = "com.whatsapp";
        is("kept and read", SendLater.list(m.keep() + "\nbroken\n").get(0).keep(), m.keep()); is("the broken line goes", SendLater.list(m.keep() + "\nbroken\n").size(), 1);
        System.out.println("SendLaterTest ok");
    }
}
