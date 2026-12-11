package com.tokyonight.hud.live;

import java.util.ArrayList;

/**
 * The parsers that read the outside world's wording (they break quietly when an app words things differently):
 * sign-in codes, parcels and pickups, rail tickets, flights, the navigation's arrival, Android's app-ops record, and
 * that no two tile kinds share a number. Run by test.sh (needs the android-23 jar on the class path to compile; only
 * plain-Java code runs). Exits 1 on the first failure.
 */
public class MomentsTest {
    static int fails;

    static void check(String what, boolean ok, Object got) {
        System.out.println((ok ? "ok   " : "FAIL ") + what + (ok ? "" : "  got: " + got));
        if (!ok) fails++;
    }

    /** one notification in TN-HUD Link's arrays */
    static void note(String pkg, String app, String title, String text, String sub) {
        Link.nKey = new String[]{"k"}; Link.nPkg = new String[]{pkg}; Link.nApp = new String[]{app};
        Link.nTitle = new String[]{title}; Link.nText = new String[]{text}; Link.nSub = new String[]{sub};
        Link.nWhen = new long[]{System.currentTimeMillis() - 30000}; Link.nClear = new boolean[]{true}; Link.nReply = new boolean[]{false};
    }

    public static void main(String[] a) throws Exception {
        // sign-in codes
        note("com.google.android.gm", "Gmail", "Your verification code", "Use 482913 to sign in. It expires in 10 minutes.", "");
        String[] cd = Moments.code();
        check("code: 6 digits from a verification mail", cd != null && cd[0].equals("482913"), cd == null ? null : cd[0]);
        note("com.whatsapp", "WhatsApp", "Mum", "See you at 2026 for dinner", "");
        check("code: a year in a chat is not a code", Moments.code() == null, Moments.code());

        // parcels and pickups
        note("de.dhl.paket", "DHL", "Ihr Paket liegt bereit", "Abholcode 284719 an der Packstation 123, abholbereit bis Freitag", "");
        int pi = Moments.parcel();
        check("pickup: found", pi == 0 && Moments.pickupNote(0), pi);
        String[] pk = Moments.pickup(0);
        check("pickup: the code", "284719".equals(pk[0]), pk[0]);
        check("pickup: the station", pk[1] != null && pk[1].startsWith("PACKSTATION"), pk[1]);
        note("de.hermes.paket", "Hermes", "Zustellung heute", "Ihr Paket wird heute zugestellt, Zeitfenster 12:00 - 14:00", "");
        check("parcel: today with its window", Moments.parcel() == 0 && "12:00–14:00".equals(Moments.window(0)), Moments.window(0));

        // rail
        note("de.hafas.android.db", "DB Navigator", "ICE 593 nach München", "Abfahrt 17:42 Gleis 4, +6 min, Wagen 7 Platz 52", "");
        Moments.Rail rl = Moments.rail();
        check("rail: platform, delay, coach, seat", rl != null && "4".equals(rl.platform) && rl.delay == 6 && "7".equals(rl.coach) && "52".equals(rl.seat),
                rl == null ? null : rl.platform + " " + rl.delay + " " + rl.coach + " " + rl.seat);

        // flights
        note("com.lufthansa.android.lufthansa", "Lufthansa", "LH 400 to New York", "Boarding 10:25 at gate B44. Departure 11:05.", "");
        Moments.Flight fl = Moments.flight();
        check("flight: gate and number", fl != null && "B44".equals(fl.gate) && "LH 400".equals(fl.no), fl == null ? null : fl.gate + " " + fl.no);
        check("flight: boarding and departure", fl != null && fl.board > 0 && fl.dep > fl.board, fl == null ? null : fl.board + " " + fl.dep);

        // the navigation's arrival
        note("com.google.android.apps.maps", "Maps", "300 m", "Turn right onto Hauptstraße", "18 min · 6.1 km · 18:32 arrival");
        long[] nv = Moments.navEta();
        check("navigation: minutes and distance", nv != null && nv[1] == 18 && nv[2] == 6100, nv == null ? null : nv[1] + " " + nv[2]);
        java.util.Calendar k = java.util.Calendar.getInstance(); if (nv != null) k.setTimeInMillis(nv[0]);
        check("navigation: arrival 18:32", nv != null && k.get(java.util.Calendar.HOUR_OF_DAY) == 18 && k.get(java.util.Calendar.MINUTE) == 32, nv == null ? null : k.getTime());

        // Maps links in an event's place
        double[] ll = Moments.mapsLink("https://www.google.com/maps/place/Hauptbahnhof/@49.4035,8.6756,17z");
        check("maps link: @lat,lon", ll != null && Math.abs(ll[0] - 49.4035) < 1e-6 && Math.abs(ll[1] - 8.6756) < 1e-6, ll == null ? null : ll[0] + "," + ll[1]);
        ll = Moments.mapsLink("https://maps.google.com/?q=49.41,8.69");
        check("maps link: ?q=", ll != null && Math.abs(ll[0] - 49.41) < 1e-6, ll == null ? null : ll[0]);

        // Android's app-ops record
        String ops = "    Package com.whatsapp:\n      FINE_LOCATION (allow): \n          Access: [top-s] 2026-12-01 18:04:23.298 (-10m26s749ms)\n"
                + "          Access: [bg-s] 2026-11-30 09:00:00.000 (-1d)\n      VIBRATE (allow): \n          Access: [top-s] 2026-12-01 09:34:48.042 (-1d)\n"
                + "    Package com.example.cam:\n      CAMERA (allow): \n          Access: [fgsvc-s] 2026-12-01 03:12:00.000 (-15h)\n";
        ArrayList<Privacy.Access> acc = Privacy.parse(ops);
        check("appops: three sensitive accesses, vibrate ignored", acc.size() == 3, acc.size());
        check("appops: newest first, its state", acc.size() > 0 && acc.get(0).pkg.equals("com.whatsapp") && acc.get(0).state.equals("top"), acc.size() > 0 ? acc.get(0).pkg + " " + acc.get(0).state : null);
        check("appops: a foreground service is not hidden background use (409: it shows a notification and the dot)", !Privacy.background("fgsvc") && !Privacy.background("top") && Privacy.background("bg") && Privacy.background("cch"), "");

        // moment kinds: no number used twice
        java.io.File sf = new java.io.File("app/src/com/tokyonight/hud/live/MetroStart.java");   // the android-23 jar has no java.nio.file
        byte[] buf = new byte[(int) sf.length()];
        java.io.DataInputStream in = new java.io.DataInputStream(new java.io.FileInputStream(sf)); in.readFully(buf); in.close();
        String src = new String(buf, "UTF-8");
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("\\b(K_[A-Z_]+) = (\\d+)").matcher(src);
        java.util.Map<String, String> seen = new java.util.HashMap<String, String>();
        StringBuilder dup = new StringBuilder();
        while (m.find()) { String prev = seen.put(m.group(2), m.group(1)); if (prev != null && !prev.equals(m.group(1))) dup.append(prev).append('=').append(m.group(1)).append(' '); }
        check("moment kinds: " + seen.size() + " numbers, none shared", dup.length() == 0, dup);

        // spending: payment notifications parsed, incoming ones skipped
        String pay = "Kartenzahlung \u00fcber 23,45 \u20ac bei REWE Markt GmbH am 01.12.";
        check("money: a card payment is a payment", Money.PAID.matcher(pay).find() && !Money.INCOMING.matcher(pay).find(), pay);
        java.util.regex.Matcher am = Money.AMOUNT.matcher(pay); am.find();
        check("money: 23,45 \u20ac read", Math.abs(Money.euros(am.group(1) != null ? am.group(1) : am.group(2)) - 23.45f) < 0.001f, am.group());
        java.util.regex.Matcher sm = Money.SHOP.matcher(pay);
        check("money: the shop is REWE Markt GmbH", sm.find() && sm.group(1).trim().startsWith("REWE"), sm.groupCount());
        check("money: 1.234,50 \u20ac", Math.abs(Money.euros("1.234,50") - 1234.5f) < 0.01f, Money.euros("1.234,50"));
        check("money: EUR 9.99", Math.abs(Money.euros("9.99") - 9.99f) < 0.001f, Money.euros("9.99"));
        check("money: a refund is not spending", Money.INCOMING.matcher("Gutschrift: Erstattung 12,00 \u20ac").find(), "");
        check("money: REWE is groceries", "Groceries".equals(Money.category("REWE Markt")), Money.category("REWE Markt"));
        check("money: Spotify is a subscription", "Subscriptions".equals(Money.category("Spotify AB")), Money.category("Spotify AB"));
        // the sky: times and the terrain's geometry
        check("sky: ISO time in UTC (MET Norway)", Sky.iso("2026-12-01T21:05:00Z") == 1796159100000L, Sky.iso("2026-12-01T21:05:00Z"));
        check("sky: Grimstad is outside Germany, Heidelberg inside", !Sky.germany(58.34, 8.59) && Sky.germany(49.41, 8.69), "");
        check("sky: ISO time with an offset", Sky.iso("2026-12-01T21:05:00+00:00") == 1796159100000L, Sky.iso("2026-12-01T21:05:00+00:00"));
        double[] to = Terrain.toward(49.41, 8.69, 90, 1000);
        check("terrain: 1 km east keeps the latitude", Math.abs(to[0] - 49.41) < 1e-9 && to[1] > 8.69, to[1]);
        check("terrain: a hill 100 m up at 1 km is about 5.7 degrees", Math.abs(Terrain.angle(100, 1000, 0) - 5.71) < 0.05, Terrain.angle(100, 1000, 0));

        // explorer cells: a cell's row and column come back out of its key, west of Greenwich too
        long ck = Explore.cell(49.41, 8.69), cw = Explore.cell(51.5, -0.12);
        check("explore: cell row and column round-trip", Explore.cy(ck) == (long) Math.floor(49.41 / Explore.DY) && Explore.cx(ck) == (long) Math.floor(8.69 / Explore.DX), ck);
        check("explore: a western cell round-trips", Explore.cy(cw) == (long) Math.floor(51.5 / Explore.DY) && Explore.cx(cw) == (long) Math.floor(-0.12 / Explore.DX), cw);
        check("explore: 100 m north is another cell", Explore.cell(49.41 + 0.0015, 8.69) != ck, "");

        // photo walk: Commons file titles cleaned into place names; the season's day-length change
        check("photo: a Commons title cleaned", "Heidelberg - Alte Br\u00fccke".equals(Photo.title("File:Heidelberg - Alte Br\u00fccke 2019 (3).jpg")), Photo.title("File:Heidelberg - Alte Br\u00fccke 2019 (3).jpg"));
        check("photo: camera numbers dropped", "Schloss".equals(Photo.title("File:Schloss IMG 1234.JPG")), Photo.title("File:Schloss IMG 1234.JPG"));
        check("season: +2:14", "+2:14".equals(Season.change(134000)), Season.change(134000));
        long dl0 = Season.dayLen(1781992800000L, 49.41, 8.69);   // 21 June 2026 local midnight
        check("season: Heidelberg's midsummer day is about 16 h", Math.abs(dl0 / 60000 - 16 * 60) < 25, dl0 / 60000);

        System.out.println(fails == 0 ? "all passed" : fails + " failed");
        if (fails > 0) System.exit(1);
    }
}
