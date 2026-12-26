package com.tokyonight.hud.live;

/** Calm: how TN-HUD says things */
public class CalmTest {
    static int fail;
    static void is(String in, String want) { String got = Calm.say(in); if (!want.equals(got)) { fail++; System.out.println("FAIL " + in + ": " + got + " (want " + want + ")"); } }
    public static void main(String[] a) {
        is("NOTIFICATIONS OPENED", "Notifications opened"); is("// GESTURES", "Gestures"); is("TN-HUD // WIND DOWN", "Wind down"); is("PHOTO ASSIST \u25be", "Photo assist"); is("\u25cf DEEP WORK", "Deep work");
        is("X-T50 LIGHT & EXIF", "X-T50 light & EXIF"); is("DNS OFF", "DNS off"); is("THE NEXT ONE COMES ON SATURDAY", "The next one comes on Saturday"); is("SLEEP 20M", "Sleep 20m"); is("LAST 24 H", "Last 24 h"); is("AVERAGE 0 PEOPLE A DAY", "Average 0 people a day");
        is("[ UNCERTAINTY ]", "Uncertainty"); is("VAULT ON", "Vault on"); is("OPEN OBSIDIAN", "Open Obsidian"); is("5G", "5G"); is("Mia: are we still on?", "Mia: are we still on?"); is("", ""); is("14:30 \u00b7 DRY", "14:30 \u00b7 dry"); is("WA", "WhatsApp"); is("CELL ", "Cell ");
        System.out.println(fail == 0 ? "CalmTest ok" : "CalmTest " + fail + " failed"); if (fail > 0) System.exit(1);
    }
}
