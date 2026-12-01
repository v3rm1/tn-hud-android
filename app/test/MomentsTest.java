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
        check("appops: a service access is background", Privacy.background("fgsvc") && !Privacy.background("top"), "");

        // tile kinds: no number used twice
        java.io.File sf = new java.io.File("app/src/com/tokyonight/hud/live/MetroStart.java");   // the android-23 jar has no java.nio.file
        byte[] buf = new byte[(int) sf.length()];
        java.io.DataInputStream in = new java.io.DataInputStream(new java.io.FileInputStream(sf)); in.readFully(buf); in.close();
        String src = new String(buf, "UTF-8");
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("\\b(K_[A-Z_]+) = (\\d+)").matcher(src);
        java.util.Map<String, String> seen = new java.util.HashMap<String, String>();
        StringBuilder dup = new StringBuilder();
        while (m.find()) { String prev = seen.put(m.group(2), m.group(1)); if (prev != null && !prev.equals(m.group(1))) dup.append(prev).append('=').append(m.group(1)).append(' '); }
        check("tile kinds: " + seen.size() + " numbers, none shared", dup.length() == 0, dup);

        System.out.println(fails == 0 ? "all passed" : fails + " failed");
        if (fails > 0) System.exit(1);
    }
}
