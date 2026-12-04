package com.tokyonight.hud.live;

import java.util.ArrayList;

/** Bins: the Insert-IT calendar parsed and named; Wear: the layer and the umbrella */
public class HouseTest {
    static int fail;
    static void ok(boolean b, String what) { if (!b) { fail++; System.out.println("FAIL " + what); } }

    public static void main(String[] a) {
        String ics = "BEGIN:VCALENDAR\r\nBEGIN:VEVENT\r\nDTSTART;VALUE=DATE:20261208\r\nSUMMARY:Leerung: Wertstoff\r\nEND:VEVENT\r\n"
                + "BEGIN:VEVENT\r\nDTSTART;VALUE=DATE:20261210\r\nSUMMARY:Leerung: Papier\r\nEND:VEVENT\r\n"
                + "BEGIN:VEVENT\r\nDTSTART;VALUE=DATE:20261211\r\nSUMMARY:Leerung: Restmüll (14-täglich)\r\nEND:VEVENT\r\n"
                + "BEGIN:VEVENT\r\nDTSTART;VALUE=DATE:20261212\r\nSUMMARY:Leerung: Bio\r\nEND:VEVENT\r\nEND:VCALENDAR\r\n";
        ArrayList<String> L = Bins.parse(ics);
        ok(L.size() == 4, "four collections " + L);
        ok(L.get(0).equals("20261208\tyellow"), L.get(0));
        ok(L.get(1).equals("20261210\tpaper"), L.get(1));
        ok(L.get(2).equals("20261211\tgeneral waste"), L.get(2));
        ok(L.get(3).equals("20261212\torganic"), L.get(3));
        ok(Bins.kind("Grünschnitt").equals("garden waste"), "garden");
        ok(Bins.kind("Altpapier").equals("paper"), "Altpapier");
        ok(Bins.kind("Sondermüll").equals("Sondermüll"), "unknown kept");

        long now = 1_800_000_000_000L;
        ok(Wear.pick(-8, 0, 0, now).equals("warm coat, hat, gloves"), "cold " + Wear.pick(-8, 0, 0, now));
        ok(Wear.pick(6, 0, 0, now).equals("coat"), "6 still " + Wear.pick(6, 0, 0, now));
        ok(Wear.pick(9, 30, 0, now).equals("coat"), "9 windy " + Wear.pick(9, 30, 0, now));
        ok(Wear.pick(12, 0, 0, now).equals("jacket"), "12 " + Wear.pick(12, 0, 0, now));
        ok(Wear.pick(27, 0, 0, now).equals("t-shirt"), "27 " + Wear.pick(27, 0, 0, now));
        ok(Wear.pick(12, 0, now + 1800000L, now).equals("jacket · umbrella"), "rain soon " + Wear.pick(12, 0, now + 1800000L, now));
        ok(Wear.pick(12, 0, now + 5 * 3600000L, now).startsWith("jacket · umbrella after "), "rain later " + Wear.pick(12, 0, now + 5 * 3600000L, now));
        ok(Spend.match("Sie haben 12,50 \u20ac bei REWE bezahlt"), "rewe paid");
        ok(Spend.match("Payment of \u20ac4.20 to Starbucks"), "wallet");
        ok(Spend.match("Kortkj\u00f8p 249,00 kr REMA 1000"), "nok card");
        ok(!Spend.match("Your parcel is on its way"), "no amount");
        ok(!Spend.match("50% off everything this weekend"), "offer without currency");
        ok(Spend.money(2300, "EUR").equals("\u20ac23"), Spend.money(2300, "EUR"));
        ok(Spend.money(450, "EUR").equals("\u20ac4.50"), Spend.money(450, "EUR"));
        ok(Spend.money(24900, "NOK").equals("249 nok"), Spend.money(24900, "NOK"));
        java.util.Calendar k = java.util.Calendar.getInstance(); k.set(2026, 11, 6, 15, 0);   // a Sunday
        java.util.Calendar w = java.util.Calendar.getInstance(); w.setTimeInMillis(Spend.weekStart(k.getTimeInMillis()));
        ok(w.get(java.util.Calendar.DAY_OF_WEEK) == java.util.Calendar.MONDAY && w.get(java.util.Calendar.DAY_OF_MONTH) == 30, "week from Monday 30 Nov " + w.getTime());
        ok(Returns.window("Amazon.de", 0) == 30 && Returns.window("Zalando", 0) == 100 && Returns.window("Otto", 0) == 14 && Returns.window("Otto", 30) == 30, "windows");
        ok(Returns.WORDS.matcher("Ihr Paket wurde zugestellt").find(), "zugestellt");
        ok(((Integer) Moods.parse("romantic dinner")[0]) == Moods.DINNER, "dinner");
        ok("italian".equals(Moods.parse("italian tonight")[1]), "cuisine");
        ok(((Integer) Moods.parse("I want a quiet evening")[0]) == Moods.QUIET, "quiet");
        ok(((Integer) Moods.parse("maybe a walk by the river")[0]) == Moods.WALK, "walk");
        ok(((Integer) Moods.parse("somewhere to read with coffee")[0]) == Moods.COFFEE, "coffee");
        ok(Moods.parse("battery level") == null, "not a mood");
        java.util.Calendar sat = java.util.Calendar.getInstance(); sat.set(2026, 11, 5, 20, 0);    // Saturday 20:00
        java.util.Calendar sun = java.util.Calendar.getInstance(); sun.set(2026, 11, 6, 12, 0);    // Sunday noon
        java.util.Calendar late = java.util.Calendar.getInstance(); late.set(2026, 11, 6, 0, 30);  // Sunday 00:30
        ok(Moods.open("Mo-Sa 17:00-23:00", sat) == 1, "open Sat evening");
        ok(Moods.open("Mo-Sa 17:00-23:00", sun) == -1, "closed Sunday");
        ok(Moods.open("Mo-Fr 08:00-18:00; Sa 09:00-14:00", sat) == -1, "Sat closed by 20:00");
        ok(Moods.open("Tu-Su 18:00-01:00", late) == 1, "past midnight, Saturday's late hours");
        ok(Moods.open("Mo-Su 11:30-14:30,17:30-22:30", sat) == 1, "two spans");
        ok(Moods.open("Mo-Su 11:30-14:30,17:30-20:30", sat) == -1, "closing within the hour");
        ok(Moods.open("24/7", sun) == 1, "24/7");
        ok(Moods.open("", sun) == 0 && Moods.open("Mo-Fr 10:00-18:00; PH off", sun) == -1, "unknown and holiday rule");
        ok(Moods.open("sunrise-sunset", sun) == 0, "unreadable is unknown");
        ok(Moods.until("Mo-Sa 17:00-23:00", sat).equals("until 23:00"), Moods.until("Mo-Sa 17:00-23:00", sat));
        ok("G".equals(Trips.plug("GB")) && "C/F".equals(Trips.plug("NO")) && "J".equals(Trips.plug("CH")) && "A/B".equals(Trips.plug("US")), "plugs");
        java.util.ArrayList<String> P = Trips.rules(3, new double[]{-2, 4, 70}, "NO", "DE", false);
        ok(P.contains("warm coat") && P.contains("umbrella or rain jacket") && P.contains("ID card") && !P.contains("passport") && !P.toString().contains("adapter"), "Oslo winter " + P);
        ok(P.contains("4\u00d7 underwear"), "underwear for 4 days " + P);
        P = Trips.rules(5, new double[]{18, 29, 10}, "GB", "DE", true);
        ok(P.contains("passport") && P.contains("plug adapter (type G)") && P.contains("swimwear") && P.contains("laptop & charger") && P.contains("laundry bag"), "London summer work " + P);
        java.util.regex.Matcher tm = Trips.TO.matcher("Flight to Oslo (SK4712) ");
        ok(tm.find() && tm.group(1).equals("Oslo"), "to Oslo");
        tm = Trips.TO.matcher("ICE nach Berlin Hbf ");
        ok(tm.find() && tm.group(1).startsWith("Berlin"), "nach Berlin");
        ok("https://teams.microsoft.com/l/meetup-join/19%3ameeting_abc/0?context=x".equals(WeekAhead.join("Join: https://teams.microsoft.com/l/meetup-join/19%3ameeting_abc/0?context=x  more text")), "teams link");
        ok("https://uia.zoom.us/j/123456".equals(WeekAhead.join("<a href=\"https://uia.zoom.us/j/123456\">")), "zoom link");
        ok(WeekAhead.join("Room 3.1, https://example.com/x") == null, "no meeting link");
        ok(SmartAlarm.level(73, 1, 80) == 2 && SmartAlarm.level(61, -1, 60) == 2 && SmartAlarm.level(65, 6, 90) == 1 && SmartAlarm.level(65, 6, 40) == 0 && SmartAlarm.level(3, 4, 0) == 0, "alarm weather levels");
        ok(Ears.shorten("Running ten minutes late").equals("Running ten minutes late"), "short message as is");
        String longMsg = "Hey! I wanted to tell you that the meeting tomorrow moved to the big room on the third floor. Also bring the slides. And the printouts for everyone, please, thanks a lot. See you there at nine sharp, and do not forget the coffee for the team either.";
        ok(Ears.shorten(longMsg).endsWith("\u2026 and more.") && Ears.shorten(longMsg).length() < 200, "long message cut " + Ears.shorten(longMsg));
        System.out.println(fail == 0 ? "HouseTest ok" : fail + " failed");
        if (fail > 0) System.exit(1);
    }
}
