package com.tokyonight.hud.live;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.ArrayList;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * Return deadlines (pref mindReturns, with the on-device model). A notification saying an online order was delivered
 * (an email from the shop, the shop's app, a carrier) is read once for the shop, the item and a return window if it
 * states one; otherwise the shop's usual window (Amazon 30 days, Zalando and About You 100) or the EU's 14 days. The
 * deadline is kept (pref returns "epochDay\tshop\titem\n"); three days before it, one notification. Ask knows them.
 */
final class Returns {
    private Returns() { }
    static final int NOTE_ID = 4793;
    static final Pattern WORDS = Pattern.compile("(?iu)(zugestellt|geliefert|delivered|has arrived|ist da\\b|ist angekommen|wurde zugestellt|levert|"
            + "your order|deine bestellung|ihre bestellung|paket)");

    static SharedPreferences sp(Context c) { return Prefs.of(c); }

    static void look(final Context c, String app, String title, String text) throws Exception {
        if (!Mind.ready(c)) return;
        String sys = "You read one phone notification. Does it say an online order or parcel was delivered to the user (not just ordered or on its way)? "
                + "Output JSON only: delivered (true/false), shop (the shop it was bought from, or empty if only a carrier is named), item (what it is, a few "
                + "English words, or empty), days (the return window in days if the message states one, else 0).";
        org.json.JSONObject p = new org.json.JSONObject()
                .put("delivered", new org.json.JSONObject().put("type", "boolean"))
                .put("shop", new org.json.JSONObject().put("type", "string"))
                .put("item", new org.json.JSONObject().put("type", "string"))
                .put("days", new org.json.JSONObject().put("type", "integer"));
        org.json.JSONObject schema = new org.json.JSONObject().put("type", "object").put("properties", p).put("required", new org.json.JSONArray().put("delivered"));
        org.json.JSONArray m = new org.json.JSONArray()
                .put(new org.json.JSONObject().put("role", "system").put("content", sys))
                .put(new org.json.JSONObject().put("role", "user").put("content", (app == null || app.isEmpty() ? "" : "App: " + app + "\n") + title + "\n" + text));
        org.json.JSONObject r = new org.json.JSONObject(Ask.complete(c, m, schema, 70));
        if (!r.optBoolean("delivered", false)) return;
        String shop = Bonds.clean(r.optString("shop", "")), item = Bonds.clean(r.optString("item", ""));
        if (shop.isEmpty()) shop = app == null || app.isEmpty() ? "parcel" : app;
        final int days = window(shop, r.optInt("days", 0));
        final int due = Days.day(System.currentTimeMillis()) + days;
        final String what = shop + (item.isEmpty() ? "" : " · " + item);
        if (add(c, due, shop, item))
            new android.os.Handler(android.os.Looper.getMainLooper()).post(new Runnable() { public void run() {
                Metro.toast(c, "Return by " + date(due) + ": " + what);
            } });
    }

    /** the stated window, else the shop's usual one, else 14 days */
    static int window(String shop, int stated) {
        if (stated >= 7 && stated <= 365) return stated;
        String s = shop.toLowerCase(Locale.ROOT);
        if (s.contains("zalando") || s.contains("about you") || s.contains("aboutyou")) return 100;
        if (s.contains("amazon")) return 30;
        return 14;
    }

    static String date(int day) { return new java.text.SimpleDateFormat("EEE d MMM", Locale.UK).format(new java.util.Date(day * 86400000L + 12 * 3600000L)); }

    /** {epoch day, shop, item}, soonest first, today and later */
    static ArrayList<String[]> list(Context c) {
        ArrayList<String[]> L = new ArrayList<String[]>();
        int today = Days.day(System.currentTimeMillis());
        for (String ln : sp(c).getString("returns", "").split("\n")) {
            String[] f = ln.split("\t", -1);
            try { if (f.length >= 3 && Integer.parseInt(f[0]) >= today) L.add(f); } catch (NumberFormatException ignored) { }
        }
        java.util.Collections.sort(L, new java.util.Comparator<String[]>() { public int compare(String[] a, String[] b) { return Integer.parseInt(a[0]) - Integer.parseInt(b[0]); } });
        return L;
    }

    static synchronized boolean add(Context c, int day, String shop, String item) {
        ArrayList<String[]> L = list(c);
        for (String[] f : L) if (f[1].equalsIgnoreCase(shop) && f[2].equalsIgnoreCase(item) && Math.abs(Integer.parseInt(f[0]) - day) <= 2) return false;   // the same delivery told twice
        L.add(new String[]{String.valueOf(day), shop, item});
        StringBuilder b = new StringBuilder();
        for (int i = Math.max(0, L.size() - 40); i < L.size(); i++) b.append(L.get(i)[0]).append('\t').append(L.get(i)[1]).append('\t').append(L.get(i)[2]).append('\n');
        sp(c).edit().putString("returns", b.toString()).apply();
        return true;
    }

    /** AlertJob: three days before (from 10:00), once per delivery */
    static void remind(Context c) {
        if (java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY) < 10) return;
        SharedPreferences p = sp(c);
        String told = p.getString("retTold", "");
        int today = Days.day(System.currentTimeMillis());
        for (String[] f : list(c)) {
            int day = Integer.parseInt(f[0]);
            if (day - today > 3) break;
            String id = f[0] + "|" + f[1] + "|" + f[2];
            if (told.contains("\n" + id + "\n")) continue;
            told = "\n" + id + "\n" + told;
            if (told.length() > 2000) told = told.substring(0, 2000);
            Alerts.notify(c, NOTE_ID + (id.hashCode() & 0xFF), "Return window closes " + (day == today ? "today" : date(day)) + ": " + f[1],
                    (f[2].isEmpty() ? "" : f[2] + ". ") + "Keep it, or send it back before then.");
        }
        p.edit().putString("retTold", told).apply();
    }

    static String facts(Context c) {
        ArrayList<String[]> L = list(c);
        if (L.isEmpty()) return null;
        StringBuilder b = new StringBuilder("Return deadlines:");
        for (int i = 0; i < L.size() && i < 8; i++)
            b.append(i == 0 ? " " : "; ").append(L.get(i)[1]).append(L.get(i)[2].isEmpty() ? "" : " (" + L.get(i)[2] + ")").append(" by ").append(date(Integer.parseInt(L.get(i)[0])));
        return b.toString();
    }
}
