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
        ok(Fuji.light(3, 30).equals(Fuji.OVERCAST) && Fuji.light(0, 4).equals(Fuji.GOLDEN) && Fuji.light(3, 4).equals(Fuji.OVERCAST) && Fuji.light(61, 20).equals(Fuji.RAIN)
                && Fuji.light(45, 20).equals(Fuji.FOG) && Fuji.light(73, 20).equals(Fuji.SNOW) && Fuji.light(0, -3).equals(Fuji.BLUE) && Fuji.light(0, -12).equals(Fuji.NIGHT), "light");
        for (String lt : new String[]{Fuji.SUNNY, Fuji.PARTLY, Fuji.OVERCAST, Fuji.RAIN, Fuji.FOG, Fuji.SNOW, Fuji.GOLDEN, Fuji.BLUE, Fuji.NIGHT}) {
            java.util.ArrayList<String[]> R = Fuji.recipes(lt);
            ok(R.size() == Fuji.RECIPES.length && (R.get(0)[1].equals(lt) || lt.equals(Fuji.PARTLY) && R.get(0)[1].equals(Fuji.PARTLY)), "a recipe for " + lt);
        }
        for (String[] r : Fuji.RECIPES) ok(r.length % 2 == 1 && r.length >= 21, "recipe pairs " + r[0]);
        ok(Math.abs(Fuji.ev100(2560) - 10) < 0.01, "EV100 of 2560 lux " + Fuji.ev100(2560));
        ok(Fuji.speed(Fuji.shutter(15, 16, 100, 0)).equals("1/125"), "sunny 16 " + Fuji.speed(Fuji.shutter(15, 16, 100, 0)));
        ok(Fuji.speed(1 / 250.0).equals("1/250") && Fuji.speed(2.4).equals("2.5\u2033") && Fuji.speed(80).equals("1\u203220\u2033") && Fuji.speed(0.4).equals("0.4\u2033"), "speeds " + Fuji.speed(2.4) + " " + Fuji.speed(80) + " " + Fuji.speed(0.4));
        String fw = "<div class=\"accordion-item open\"> <a class=\"accordion-title\" href=\"javascript:;\">\n\t\tVer.1.32\t</a> <div class=\"accordion-content\"> <p>The firmware update Ver.1.32 from Ver.1.31 incorporates the following issues:</p> <ol><li><p>A firmware bug is fixed.</p></li></ol> </div></div>"
                + "<small class=\"post-list__date\">01.15.2026</small> <span class=\"post-list__title\">X-T50 Firmware Update Ver.1.32</span>";
        String[] f = Fuji.parseFirmware(fw);
        ok(f != null && f[0].equals("1.32") && f[1].equals("01.15.2026") && f[2].endsWith("A firmware bug is fixed."), "firmware " + java.util.Arrays.toString(f));
        ok(Fuji.theme().length() > 2, "theme");
        int[] parts = new int[3];
        for (int[] h : MetroStart.HORIZON) {
            int p0 = MetroStart.dayPart(h[0]); parts[p0]++;
            for (int i = 2; i < h.length; i++) ok(MetroStart.dayPart(h[i]) == p0, "world stack " + h[0] + " is all one part (" + h[i] + ")");
        }
        ok(parts[0] == 4 && parts[1] == 4 && parts[2] == 3, "world: 4 always, 4 day, 3 night " + java.util.Arrays.toString(parts));
        ok(MetroStart.dayPart(MetroStart.K_SKYLINE) == 0 && MetroStart.dayPart(MetroStart.K_RECIPE) == 0 && MetroStart.dayPart(MetroStart.K_PATHS) == 0 && MetroStart.dayPart(MetroStart.K_GIG) == 0, "always tiles");
        // where each photo was taken
        java.util.ArrayList<double[]> hist = new java.util.ArrayList<double[]>();
        hist.add(new double[]{1000000, 49.0, 8.0, 100}); hist.add(new double[]{1000000 + 20 * 60000L, 49.1, 8.2, 120});
        double[] at = Geotag.locate(hist, 1000000 + 5 * 60000L);
        ok(at != null && Math.abs(at[0] - 49.025) < 1e-9 && Math.abs(at[1] - 8.05) < 1e-9 && Math.abs(at[2] - 105) < 1e-9, "geotag interpolates " + java.util.Arrays.toString(at));
        hist.clear(); hist.add(new double[]{0, 49.0, 8.0, Double.NaN}); hist.add(new double[]{4 * 3600000L, 49.0005, 8.0005, Double.NaN});
        at = Geotag.locate(hist, 2 * 3600000L);
        ok(at != null && at[0] == 49.0, "geotag: stayed put for 4 h");
        hist.clear(); hist.add(new double[]{0, 49.0, 8.0, 0}); hist.add(new double[]{4 * 3600000L, 50.0, 9.0, 0});
        ok(Geotag.locate(hist, 2 * 3600000L) == null, "geotag: moved far in a gap, no guess");
        ok(Geotag.locate(hist, 8 * 60000L) != null && Geotag.locate(hist, 12 * 60000L) == null, "geotag: nearest within 10 min");
        java.util.TimeZone ber = java.util.TimeZone.getTimeZone("Europe/Berlin");
        ok(Geotag.takenAt("2026:12:05 14:00:00", "+01:00", ber) == 1796475600000L, "takenAt with offset " + Geotag.takenAt("2026:12:05 14:00:00", "+01:00", ber));
        ok(Geotag.takenAt("2026:07:05 14:00:00", null, ber) == 1783252800000L, "takenAt in summer time " + Geotag.takenAt("2026:07:05 14:00:00", null, ber));
        ok(Geotag.takenAt("garbage", null, ber) == -1, "takenAt garbage");
        ok(Geotag.dms(49.5).equals("49/1,30/1,0/1000") && Geotag.dms(-8.4669).equals("8/1,28/1,840/1000"), "dms " + Geotag.dms(49.5) + " " + Geotag.dms(-8.4669));
        // stars tonight (Mannheim)
        long t0 = 1765386000000L;                                     // 2025-12-10 17:00 UTC
        long[] ct = new long[30]; float[] clear = new float[30], cloudy = new float[30];
        for (int i = 0; i < 30; i++) { ct[i] = t0 + i * 3600000L; cloudy[i] = 90; }
        double[] wd = Fuji.astro(t0, 49.49, 8.47, ct, clear);
        System.out.println("  astro Dec clear " + java.util.Arrays.toString(wd));
        ok(wd[0] > 0 && wd[6] == 1 && wd[0] >= t0 && wd[1] - wd[0] >= 3600000, "astro: a dark December evening before moonrise");
        double[] wc = Fuji.astro(t0, 49.49, 8.47, ct, cloudy);
        ok(wc[0] == 0 && (wc[7] == 3 || wc[7] == 2), "astro: cloudy night has no window " + java.util.Arrays.toString(wc));
        double[] ws = Fuji.astro(1782064800000L, 49.49, 8.47, null, null);  // 2026-06-21 18:00 UTC
        System.out.println("  astro June " + java.util.Arrays.toString(ws));
        ok(ws[6] == 0, "astro: no full darkness at midsummer in Mannheim");
        ok(Math.abs(Fuji.npf(16, 2.8) - 11.83) < 0.05, "NPF 16 mm f/2.8 " + Fuji.npf(16, 2.8));
        // flight mode by itself: a 90-minute flight, Mannheim (100 m) to Oslo (200 m)
        AutoFlight.State fs = new AutoFlight.State();
        int up = -1, down = -1; long T = 0;
        float[] prof = new float[130];
        for (int i = 0; i < 130; i++) prof[i] = i < 10 ? 100 : i < 25 ? 100 + (i - 10) * 130 : i < 85 ? 2050 : i < 105 ? 2050 - (i - 85) * 93 : 200;
        for (int i = 0; i < 130; i++) { int e = fs.feed(T + i * 60000L, prof[i], i == 11 ? 250 : 0, false, false); if (e > 0 && up < 0) up = i; if (e < 0 && down < 0) down = i; }
        ok(up >= 14 && up <= 16 && down >= 104 && down <= 110, "flight: take-off at " + up + ", landing at " + down);
        AutoFlight.State cable = new AutoFlight.State();
        int cup = 0; for (int i = 0; i < 40; i++) cup += Math.max(0, cable.feed(i * 60000L, i < 10 ? 700 : Math.min(2900, 700 + (i - 10) * 220), 25, false, false));
        ok(cup == 0, "flight: a cable car up the Zugspitze isn't one");
        AutoFlight.State hold = new AutoFlight.State();
        int hu = 0, hd = 0; for (int i = 0; i < 80; i++) { int e = hold.feed(i * 60000L, i < 5 ? 100 : i < 20 ? 100 + (i - 5) * 130 : 2050, 0, true, false); if (e > 0) hu++; if (e < 0) hd++; }
        ok(hu == 1 && hd == 0, "flight: cruising isn't landing");
        // jet lag: Mannheim to Tokyo (+8 h) and to New York (-6 h)
        ok(JetLag.preDays(8) == 3 && JetLag.preDays(3) == 2 && JetLag.preDays(2.5f) == 0, "jet lag: days of shifting");
        ok(JetLag.shiftMin(8, 2) == -60 && JetLag.shiftMin(8, 0) == -180 && JetLag.shiftMin(8, 3) == 0 && JetLag.shiftMin(-6, 0) == 180, "jet lag: shifts");
        ok(java.util.Arrays.equals(JetLag.light(8, 420, 3, 0), new int[]{540, 840, 420, 540}), "jet lag: Tokyo day 1 " + java.util.Arrays.toString(JetLag.light(8, 420, 3, 0)));
        ok(java.util.Arrays.equals(JetLag.light(-6, 420, 3, 0), new int[]{1200, 1380, -1, -1}), "jet lag: New York day 1 " + java.util.Arrays.toString(JetLag.light(-6, 420, 3, 0)));
        ok(JetLag.light(8, 420, 3, 5) == null && JetLag.way(10) == -14, "jet lag: caught up; 10 h east goes west round");
        // out of the window: Mannheim to Oslo
        java.util.ArrayList<double[]> R = Below.route(49.49, 8.47, 59.91, 10.75);
        double gapMax = 0; for (int i = 1; i < R.size(); i++) gapMax = Math.max(gapMax, Below.km(R.get(i - 1)[0], R.get(i - 1)[1], R.get(i)[0], R.get(i)[1]));
        double[] last = R.get(R.size() - 1);
        ok(R.size() >= 19 && R.size() <= 22 && gapMax <= 60.5 && Math.abs(last[0] - 59.91) < 1e-6 && Math.abs(last[1] - 10.75) < 1e-6, "below: route " + R.size() + " points, " + gapMax + " km apart");
        java.util.ArrayList<Below.Sight> S = new java.util.ArrayList<Below.Sight>();
        Below.Sight ci = new Below.Sight(); ci.kind = "city"; ci.name = "Hamburg"; ci.lat = 53.55; ci.lon = 10.0; ci.rank = 80; S.add(ci);
        Below.Sight lk = new Below.Sight(); lk.kind = "lake"; lk.name = "Schweriner See"; lk.lat = 53.7; lk.lon = 11.0; lk.rank = 35; S.add(lk);
        String[] v = Below.view(S, 53.6, 10.05, 0);                  // flying north over Hamburg: the lake is to the right
        ok(v[0] != null && v[0].startsWith("Hamburg") && v[1] == null && v[2] != null && v[2].startsWith("Schweriner See"), "below: " + java.util.Arrays.toString(v));
        // buzz guidance
        ok(Buzz.side(0, 300) == -1 && Buzz.side(0, 60) == 1 && Buzz.side(0, 180) == 2 && Buzz.side(350, 10) == 0, "buzz: sides");
        double[] g1 = Buzz.coords("geo:49.4875,8.466?q=49.4875,8.466(Wasserturm)"), g2 = Buzz.coords("https://www.google.com/maps/place/Wasserturm/@49.4840,8.4757,17z/data=!3d49.4842!4d8.4759"),
                g3 = Buzz.coords("Wasserturm\n49.4875, 8.4660"), g4 = Buzz.coords("https://maps.app.goo.gl/abc", true);
        ok(g1 != null && g1[0] == 49.4875 && g2 != null && g2[1] == 8.4757 && g3 != null && g3[1] == 8.466 && g4 == null, "buzz: coordinates");
        // turn back by
        ok(TurnBack.backMin(120, 600, 100) == 77 && TurnBack.backMin(60, 0, 0) == 66, "turn back: " + TurnBack.backMin(120, 600, 100));
        java.util.ArrayList<double[]> hk = new java.util.ArrayList<double[]>();
        double[] hs = {100, 101, 104, 110, 108, 120, 118, 115, 90};
        for (double h : hs) hk.add(new double[]{0, 0, 0, h});
        float[] cl = TurnBack.climb(hk);
        ok(Math.abs(cl[0] - 20) < 0.01 && Math.abs(cl[1] - 30) < 0.01, "turn back: climb " + cl[0] + " up, " + cl[1] + " down");
        // summits: a path over the Königstuhl (568 m) and past the Kohlhof
        java.util.ArrayList<double[]> sp = new java.util.ArrayList<double[]>();
        for (int i = 0; i <= 40; i++) sp.add(new double[]{i * 60000L, 49.3900 + i * 0.0002, 8.7250 + i * 0.0001, 300 + i * 6});
        java.util.LinkedHashMap<Integer, Float> sh = Summits.closest(sp, new double[][]{{49.3940, 8.7270}, {49.3960, 8.7310}, {49.4100, 8.7400}});
        ok(sh.size() == 2 && sh.get(0) < 1 && sh.get(1) > 50 && sh.get(1) < 400 && !sh.containsKey(2), "summits: " + sh);
        ok(Summits.ord(1).equals("1st") && Summits.ord(12).equals("12th") && Summits.ord(23).equals("23rd"), "summits: ordinals");
        // sun and moon lines: Mannheim, midsummer and midwinter sunrise azimuths, and a line-up found where the Sun rises
        java.util.Calendar mk = java.util.Calendar.getInstance(java.util.TimeZone.getTimeZone("Europe/Berlin"));
        mk.clear(); mk.set(2026, java.util.Calendar.JUNE, 21);
        double[] jun = Align.riseSet(Astro.SUN, mk.getTimeInMillis(), 49.49, 8.47);
        mk.clear(); mk.set(2026, java.util.Calendar.DECEMBER, 21);
        double[] dec = Align.riseSet(Astro.SUN, mk.getTimeInMillis(), 49.49, 8.47);
        ok(Math.abs(jun[1] - 50) < 2 && Math.abs(dec[1] - 128) < 2 && jun[0] > 0 && dec[2] > dec[0], "align: sunrise azimuths " + jun[1] + ", " + dec[1]);
        mk.clear(); mk.set(2026, java.util.Calendar.MARCH, 1);
        double[] mar = Align.riseSet(Astro.SUN, mk.getTimeInMillis(), 49.49, 8.47);
        mk.clear(); mk.set(2026, java.util.Calendar.FEBRUARY, 20);
        java.util.ArrayList<double[]> au = Align.lineUps(Astro.SUN, 49.49, 8.47, mar[1], -0.833, mk.getTimeInMillis(), 20);
        boolean hitMar = false; for (double[] u : au) if (u[1] == 1 && Math.abs(u[0] - mar[0]) < 3 * 86400000L) hitMar = true;
        ok(hitMar, "align: the Sun rises behind 1 March's sunrise point around then (" + au.size() + ")");
        ok(Math.abs(Align.off(359, 1) + 2) < 1e-9 && Math.abs(Align.off(10, 350) - 20) < 1e-9, "align: offsets");
        // Quadrate
        java.util.HashMap<String, double[]> qm = Quadrate.parse("Q7\t12\t49.4870\t8.4600\nQ7\t\t49.4872\t8.4605\nN2\t1-10\t49.4880\t8.4650\nP7\t18\t49.4860\t8.4700\n");
        Object[] qa = Quadrate.find(qm, "Meet at Q7 12 at 7?"), qb = Quadrate.find(qm, "im Büro N2, 4"), qc = Quadrate.find(qm, "A5 10 km stau"), qe = Quadrate.find(qm, "Q7 99");
        ok(qa != null && "Q7 12".equals(qa[0]) && qb != null && "N2 4".equals(qb[0]) && qc == null && qe == null, "quadrate: " + (qa == null ? null : qa[0]) + ", " + (qb == null ? null : qb[0]));
        ok(Quadrate.find(qm, "Q712") == null && Quadrate.find(qm, "Q7 12b") != null && Quadrate.BLOCK.matcher("q7").find(), "quadrate: forms");
        System.out.println(fail == 0 ? "HouseTest ok" : fail + " failed");
        if (fail > 0) System.exit(1);
    }
}
