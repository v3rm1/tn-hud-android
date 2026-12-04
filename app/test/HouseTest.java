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
        System.out.println(fail == 0 ? "HouseTest ok" : fail + " failed");
        if (fail > 0) System.exit(1);
    }
}
