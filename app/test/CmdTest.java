package com.tokyonight.hud.live;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.TimeZone;

/** The short commands: what is one, what was ignored, which alarms are set. */
public class CmdTest {
    static int fails;
    static void is(String what, Object got, Object want) {
        if (String.valueOf(got).equals(String.valueOf(want))) return;
        System.out.println("FAIL " + what + ": got " + got + ", want " + want); fails++;
    }
    static String of(String l) { Cmd.C c = Cmd.parse(l); return c == null ? "none" : c.name + " " + c.n + (c.arg.isEmpty() ? "" : " " + c.arg); }

    public static void main(String[] a) {
        TimeZone.setDefault(TimeZone.getTimeZone("UTC"));
        String[][] T = {{"routines", "routines 5"}, {"crontab -l", "routines 5"}, {"Show me my alarms", "alarms 5"}, {"chats", "chats 5"}, {"chats 10", "chats 10"}, {"show me the last 5 chat notifications", "chats 5"}, {"last three chats", "chats 3"},
                {"ignored", "ignored 5"}, {"last 5 ignored notifications", "ignored 5"}, {"show my last ten ignored notifications", "ignored 10"}, {"last 10 whatsapp", "last 10 whatsapp"}, {"tail -n 3", "last 3"}, {"last", "last 5"}, {"last 5 notifications from mia", "last 5 mia"},
                {"top 3", "top 3"}, {"free", "mem 5"}, {"df", "df 5"}, {"sum", "sum 5"}, {"summary", "sum 5"}, {"summarise my chats", "sum chats 5"}, {"sum ignored", "sum ignored 5"}, {"man", "man 5"}, {"chats 99", "chats 30"},
                {"last friday", "none"}, {"last 5 days", "none"}, {"last until 22:00", "none"}, {"who called me", "none"}, {"top gun", "none"}, {"am i free", "none"}, {"make a routine: at 8:00, radio", "none"}, {"cal the dentist", "none"}, {"summarise this", "none"}, {"timers", "none"}};
        for (String[] t : T) is(t[0], of(t[0]), t[1]);
        is("still themselves", Extra.route("last until 22:00") + " " + Extra.route("when was the last time i was climbing") + " " + Extra.route("ntfy") + " " + Extra.route("alarms"), "LAST JOINED NTFY CMD");
        for (String[] c : Cmd.ALL) is("every one is found: " + c[0], Cmd.parse(c[0]).name, c[0]);

        List<String[]> N = Arrays.asList(new String[]{"1000", "Shop", "Sale", "today"}, new String[]{"5000", "Mail", "Bank", "a letter"}, new String[]{"6000", "Mail", "News", "x"}, new String[]{"900000", "Shop", "Sale", "again"});
        ArrayList<String[]> I = Cmd.ignored("2000\t1000\tShop\n9000\t5100\tMail\n9000\t6000\tMail\nbad\n9500\t400000\tShop\n", N);
        StringBuilder b = new StringBuilder(); for (String[] n : I) b.append(n[2]).append(' ');
        is("what was ignored, newest first", b.toString(), "News Bank Sale ");

        String d = "      Alarm clock:\n        triggerTime=1970-01-02 00:00:03.000\n        showIntent=PendingIntent{x: PendingIntentRecord{x clock broadcastIntent}}\n      Alarm clock:\n        triggerTime=1970-01-02 07:30:00.000\n        showIntent=PendingIntent{x: PendingIntentRecord{x clock startActivity}}\n"
                + "    Alarm clock:\n      triggerTime=1970-01-02 07:30:00.000\n      showIntent=PendingIntent{x: PendingIntentRecord{x clock startActivity}}\n    Alarm clock:\n      triggerTime=1970-01-01 07:30:00.000\n      showIntent=PendingIntent{x startActivity}\n";
        is("one alarm: no reminder, not twice, none that is over", Cmd.alarms(d, 86400000L), "[" + (86400000L + 27000000L) + "]");
        is("sizes", Cmd.size(5L << 30) + " " + Cmd.size(300L << 20), "5.0 GB 300 MB");
        System.out.println(fails == 0 ? "CmdTest ok" : "CmdTest: " + fails + " failures");
        if (fails > 0) System.exit(1);
    }
}
