package com.tokyonight.hud.live;

import android.content.Context;
import android.content.SharedPreferences;
import android.location.Location;

import java.util.ArrayList;
import java.util.Locale;

/**
 * Shopping list (search "shopping list"; pref mindShopping with the on-device model). Messages asking you to buy or pick
 * something up ("can you get milk?", "we're out of coffee") add it, with who asked; you can add and tick off by hand.
 * Kept as pref shopList "item\twho\tday\n".
 * At a shop: when the list isn't empty and you stay 3 minutes in one place that isn't home or work, OpenStreetMap
 * (Overpass) is asked once for that ~150 m cell whether a supermarket or grocer is within 80 m (only those coordinates
 * are sent, and only then); the answer is kept per cell. At one, a notification lists what to get, once per visit.
 */
final class Shopping {
    private Shopping() { }
    static final int NOTE_ID = 4791;

    static SharedPreferences sp(Context c) { return Prefs.of(c); }

    /** {item, who asked (or ""), epoch day} */
    static ArrayList<String[]> list(Context c) {
        ArrayList<String[]> L = new ArrayList<String[]>();
        for (String ln : sp(c).getString("shopList", "").split("\n")) {
            String[] f = ln.split("\t", -1);
            if (f.length >= 3 && !f[0].trim().isEmpty()) L.add(f);
        }
        return L;
    }

    static void save(Context c, ArrayList<String[]> L) {
        StringBuilder b = new StringBuilder();
        for (int i = Math.max(0, L.size() - 60); i < L.size(); i++) { String[] f = L.get(i); b.append(f[0]).append('\t').append(f[1]).append('\t').append(f[2]).append('\n'); }
        sp(c).edit().putString("shopList", b.toString()).apply();
    }

    /** false when it is already on the list */
    static synchronized boolean add(Context c, String item, String who) {
        item = Bonds.clean(item).replaceAll("\\s+", " ");
        if (item.isEmpty() || item.length() > 50) return false;
        ArrayList<String[]> L = list(c);
        for (String[] f : L) if (f[0].equalsIgnoreCase(item)) return false;
        L.add(new String[]{item, who == null ? "" : Bonds.clean(who), String.valueOf(Days.day(System.currentTimeMillis()))});
        save(c, L);
        return true;
    }

    static synchronized void remove(Context c, String item) {
        ArrayList<String[]> L = list(c);
        for (int i = L.size() - 1; i >= 0; i--) if (L.get(i)[0].equals(item)) L.remove(i);
        save(c, L);
    }

    static String joined(ArrayList<String[]> L, int max) {
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < L.size() && i < max; i++) { if (b.length() > 0) b.append(", "); b.append(L.get(i)[0]); }
        if (L.size() > max) b.append(" +").append(L.size() - max);
        return b.toString();
    }

    static String facts(Context c) {
        ArrayList<String[]> L = list(c);
        return L.isEmpty() ? null : "Shopping list: " + joined(L, 30);
    }

    // ---------------------------------------------------------------- shops closed tomorrow (pref shopClosed)
    static final String[][] STATES = {{"baden-w", "DE-BW"}, {"bayern", "DE-BY"}, {"bavaria", "DE-BY"}, {"berlin", "DE-BE"}, {"brandenburg", "DE-BB"},
            {"bremen", "DE-HB"}, {"hamburg", "DE-HH"}, {"hessen", "DE-HE"}, {"hesse", "DE-HE"}, {"mecklenburg", "DE-MV"}, {"niedersachsen", "DE-NI"},
            {"lower saxony", "DE-NI"}, {"nordrhein", "DE-NW"}, {"north rhine", "DE-NW"}, {"rheinland", "DE-RP"}, {"rhineland", "DE-RP"}, {"saarland", "DE-SL"},
            {"sachsen-anhalt", "DE-ST"}, {"saxony-anhalt", "DE-ST"}, {"sachsen", "DE-SN"}, {"saxony", "DE-SN"}, {"schleswig", "DE-SH"}, {"th\u00fcringen", "DE-TH"}, {"thuringia", "DE-TH"}};

    /** where you are for holidays: {country "DE", state "DE-BW" or ""}, from the last fix's address on the phone's
     *  geocoder (so a foreign SIM doesn't matter), kept a day; the SIM's country without a fix */
    static String[] where(Context c) {
        SharedPreferences p = sp(c);
        String cc = p.getString("holWhereCc", "");
        if (cc.isEmpty() || System.currentTimeMillis() - p.getLong("holWhereAt", 0) > 86400000L) {
            Location f = Places.fix;
            if (f != null && android.location.Geocoder.isPresent()) try {
                java.util.List<android.location.Address> a = new android.location.Geocoder(c, Locale.UK).getFromLocation(f.getLatitude(), f.getLongitude(), 1);
                if (a != null && !a.isEmpty() && a.get(0).getCountryCode() != null) {
                    String ncc = a.get(0).getCountryCode().toUpperCase(Locale.ROOT), adm = a.get(0).getAdminArea() == null ? "" : a.get(0).getAdminArea().toLowerCase(Locale.ROOT), code = "";
                    if ("DE".equals(ncc)) for (String[] s : STATES) if (adm.startsWith(s[0])) { code = s[1]; break; }
                    p.edit().putString("holWhereCc", ncc).putString("holWhereRegion", code).putLong("holWhereAt", System.currentTimeMillis()).apply();
                    cc = ncc;
                }
            } catch (Throwable ignored) { }
        }
        if (cc.isEmpty()) { String h = Holidays.home(c); return h == null ? null : new String[]{h, ""}; }
        return new String[]{cc, p.getString("holWhereRegion", "")};
    }

    /** why shops are shut on that day (Sunday, or the holiday's name), or null */
    static String shut(Context c, String cc, String region, java.util.Calendar k) {
        String h = Holidays.here(c, cc, region, k);
        if (h != null) return h;
        return k.get(java.util.Calendar.DAY_OF_WEEK) == java.util.Calendar.SUNDAY ? "Sunday" : null;
    }

    /** AlertJob: between 14:00 and 19:00, when tomorrow shops are shut and the list has something on it, once */
    static void closedNudge(Context c) {
        SharedPreferences p = sp(c);
        if (!p.getBoolean("shopClosed", true)) return;
        java.util.Calendar now = java.util.Calendar.getInstance();
        int h = now.get(java.util.Calendar.HOUR_OF_DAY);
        if (h < 14 || h >= 19) return;
        ArrayList<String[]> L = list(c);
        if (L.isEmpty()) return;
        String[] w = where(c);
        String cc = w == null ? null : w[0], region = w == null || w[1].isEmpty() ? null : w[1];
        if (cc != null) { Holidays.fetch(c, cc, now.get(java.util.Calendar.YEAR)); if (now.get(java.util.Calendar.MONTH) == java.util.Calendar.DECEMBER) Holidays.fetch(c, cc, now.get(java.util.Calendar.YEAR) + 1); }
        java.util.Calendar k = (java.util.Calendar) now.clone(); k.add(java.util.Calendar.DAY_OF_YEAR, 1);
        String why = shut(c, cc, region, k);
        if (why == null) return;
        String key = String.valueOf(Days.day(k.getTimeInMillis()));
        if (key.equals(p.getString("shopClosedTold", ""))) return;
        int n = 1;                                                     // how many days in a row (Easter: Sunday and Monday)
        for (int i = 0; i < 3; i++) { k.add(java.util.Calendar.DAY_OF_YEAR, 1); if (shut(c, cc, region, k) == null) break; n++; }
        p.edit().putString("shopClosedTold", key).apply();
        String reopen = new java.text.SimpleDateFormat("EEEE", Locale.UK).format(k.getTime());
        Alerts.notify(c, NOTE_ID + 1, "Shops shut tomorrow" + (why.equals("Sunday") ? "" : " (" + why + ")") + (n > 1 ? ", open again " + reopen : "")
                + " \u00b7 " + L.size() + (L.size() == 1 ? " thing" : " things"), joined(L, 20), new android.content.Intent(c, ShopAct.class));
    }

    // ---------------------------------------------------------------- at a shop
    static String stayCell; static long stayFrom;

    /** Places.track, on each fix away from home and work (worker thread) */
    static void near(Context c, Location f) {
        try { InSeason.nudge(c, f); } catch (Throwable ignored) { }
        if (f == null || f.getAccuracy() > 100 || list(c).isEmpty()) { stayCell = null; return; }
        String cell = Places.cell(f);
        long now = System.currentTimeMillis();
        if (!cell.equals(stayCell)) { stayCell = cell; stayFrom = now; return; }
        if (now - stayFrom < 3 * 60000L) return;
        SharedPreferences p = sp(c);
        if (cell.equals(p.getString("shopToldCell", "")) && now - p.getLong("shopToldAt", 0) < 3 * 3600000L) return;
        String name = shopAt(c, cell, f);
        if (name == null) return;
        p.edit().putString("shopToldCell", cell).putLong("shopToldAt", now).apply();
        ArrayList<String[]> L = list(c);
        Alerts.notify(c, NOTE_ID, "At " + name + ": " + L.size() + (L.size() == 1 ? " thing" : " things") + " to get", joined(L, 20),
                new android.content.Intent(c, ShopAct.class));
    }

    /** the shop's name (or "the shop") if a supermarket or grocer is near this cell, else null; asked once per cell */
    static String shopAt(Context c, String cell, Location f) {
        SharedPreferences p = sp(c);
        String k = "shopCell_" + cell, v = p.getString(k, null);
        if (v != null) return v.isEmpty() ? null : v;
        try {
            String q = String.format(Locale.US, "[out:json][timeout:15];nwr(around:80,%.5f,%.5f)[shop~\"^(supermarket|convenience|greengrocer|grocery|bakery|chemist)$\"];out tags 1;",
                    f.getLatitude(), f.getLongitude());
            String body = Bins.get("https://overpass-api.de/api/interpreter?data=" + Bins.enc(q));
            org.json.JSONArray el = new org.json.JSONObject(body).optJSONArray("elements");
            String name = "";
            if (el != null && el.length() > 0) {
                org.json.JSONObject t = el.getJSONObject(0).optJSONObject("tags");
                name = t == null ? "the shop" : t.optString("name", t.optString("brand", "the shop"));
            }
            p.edit().putString(k, name).apply();
            return name.isEmpty() ? null : name;
        } catch (Throwable e) { return null; }
    }
}
