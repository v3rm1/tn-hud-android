package com.tokyonight.hud.live;

import java.util.ArrayList;
import java.util.Calendar;

/** Seen: what a screen's text offers */
public class SeenTest {
    static void is(String what, Object got, Object want) { if (!String.valueOf(want).equals(String.valueOf(got))) { System.out.println("FAIL " + what + ": " + got + ", not " + want); System.exit(1); } }
    static long now;
    static String t(String s) { long t = Seen.time(s, now); return t == 0 ? "-" : new java.text.SimpleDateFormat("EEE HH:mm", java.util.Locale.UK).format(new java.util.Date(t)); }
    public static void main(String[] a) {
        Calendar k = Calendar.getInstance(); k.set(2026, Calendar.DECEMBER, 26, 14, 20, 0); k.set(Calendar.MILLISECOND, 0); now = k.getTimeInMillis();      // a Saturday
        is("a time and a word for it", t("Hauptstra\u00dfe 42, at 19:00. Can you make it?"), "Sat 19:00"); is("tomorrow", t("tomorrow 9:30 at the dentist"), "Sun 09:30"); is("a weekday", t("Thursday 18:30 works"), "Thu 18:30"); is("in German", t("Treffen wir uns um 20 Uhr"), "Sat 20:00"); is("at eight", t("still on for dinner at 8?"), "Sat 20:00"); is("pm", t("let's meet 7 pm there"), "Sat 19:00"); is("a date", t("3 Jan 10:00 kickoff"), "Sun 10:00");
        is("when a message came", t("13:58"), "-"); is("with a tick", t("15:02 read"), "-"); is("past", t("it was today 09:10 pm sharp".replace("pm ", "")), "Sat 21:10"); is("a price", t("costs 12.50 euro in total"), "-"); is("good morning", t("Guten Morgen, 15:10 im Status"), "-");
        ArrayList<Seen> L = Seen.in("App on screen: com.chat\nMia\nDa Lucia has a table\nHauptstra\u00dfe 42 at 19:00. Can you make it?\n13:58\nlook https://example.org/menu.\n[BTN] Send\n+49 621 1234567", now); StringBuilder b = new StringBuilder(); for (Seen s : L) b.append(s.kind).append(s.kind == Seen.TIME ? "" : ":" + s.what).append(' ');
        is("of a conversation", b.toString().trim(), "1 2:" + NoteExtract.findAddress("Hauptstra\u00dfe 42 at 19:00") + " 4:+49 621 1234567 3:https://example.org/menu"); is("a code first", Seen.in("Your code is 482913\nmeet at 19:00 there", now).get(0).what, "482913"); is("nothing", Seen.in("Settings\nWi-Fi\nBluetooth", now).size(), 0);
        System.out.println("SeenTest ok");
    }
}
