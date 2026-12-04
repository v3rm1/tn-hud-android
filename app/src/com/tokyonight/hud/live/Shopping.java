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

    // ---------------------------------------------------------------- at a shop
    static String stayCell; static long stayFrom;

    /** Places.track, on each fix away from home and work (worker thread) */
    static void near(Context c, Location f) {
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
