package com.tokyonight.hud.live;

import java.util.Calendar;

/** Live: when a thing on its way arrives */
public class LiveTest {
    static void is(String what, Object got, Object want) { if (!String.valueOf(want).equals(String.valueOf(got))) { System.out.println("FAIL " + what + ": " + got + ", not " + want); System.exit(1); } }
    static long now;
    static Object in(String s) { long t = Live.says(s, now); return t == 0 ? "-" : String.valueOf((t - now) / 60000L); }
    public static void main(String[] a) {
        Calendar k = Calendar.getInstance(); k.set(2026, Calendar.MARCH, 10, 14, 20, 0); k.set(Calendar.MILLISECOND, 0); now = k.getTimeInMillis();
        is("a time after arriving", in("Your driver arrives at 14:32"), 12); is("in German", in("Ankunft: 14.50 Uhr"), 30); is("minutes", in("Bolt\nPickup in 7 min"), 7); is("late is not on its way", in("RE 4 is 12 min late"), "-"); is("nor delayed by", in("Delayed by 12 min"), "-"); is("ago", in("updated 5 min ago"), "-");
        is("past midnight only within half a day", in("arriving 09:10"), "-"); is("no word for it", in("Meeting 15:00 in room 2"), "-"); is("not a distance", in("ETA 3.20 km away"), "-"); is("nothing", in(""), "-");
        is("pace", (Live.pace(0.2f, 0.4f, 600000L, now) - now) / 60000L, 30); is("too early to tell", Live.pace(0.2f, 0.4f, 30000L, now), 0); is("standing still", Live.pace(0.4f, 0.4f, 600000L, now), 0);
        is("the countdown first", Live.arrives(now + 300000L, "arrives at 14:32", -1, -1, 0, now) - now, 300000); is("soon through: no mark", Live.arrives(0, "", 0.1f, 0.9f, 120000L, now), 0); is("too far", Live.arrives(now + 13 * 3600000L, "", -1, -1, 0, now), 0);
        System.out.println("LiveTest ok");
    }
}
