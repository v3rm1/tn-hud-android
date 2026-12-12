package com.tokyonight.hud.live;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.HashMap;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * Spending so far (pref mindSpend, with the on-device model). A notification with an amount and a payment word (Google
 * Wallet, PayPal, a bank's card alert…) is read once for whether you paid, how much and where; money received, refunds
 * and bills still to pay don't count. The same amount again within 10 minutes (the wallet and the bank both telling) is
 * counted once. Kept as pref spendLog "ms\tcents\tcurrency\tmerchant\n" for 62 days. The home clock tile shows today and
 * this week (since Monday) in your usual currency; Ask has the week by shop. Nothing leaves the phone.
 */
final class Spend {
    private Spend() { }
    static final Pattern AMOUNT = Pattern.compile("(?iu)(\\d[\\d.,  ]*[.,]\\d{2}\\s?(€|eur|kr|nok|sek|dkk|£|gbp|\\$|usd|chf|zł|pln)|(€|£|\\$|eur|nok|chf)\\s?\\d)");
    static final Pattern WORDS = Pattern.compile("(?iu)\\b(paid|pay|bezahlt|zahlung|payment|purchase|einkauf|kauf|gekauft|abgebucht|belastet|transaction|transaktion|"
            + "umsatz|karte|card|betaling|betalt|spent|charged|ausgabe|lastschrift)|kjøp|zahlung");   // compounds too: Kortkjøp, Kartenzahlung

    static SharedPreferences sp(Context c) { return Prefs.of(c); }

    static boolean match(String all) { return AMOUNT.matcher(all).find() && WORDS.matcher(all).find(); }

    static void look(final Context c, String app, String title, String text) throws Exception {
        if (!Mind.ready(c)) return;
        String sys = "You read one phone notification. Did the user just pay or get charged for something (a card payment, a purchase, a transfer they sent)? "
                + "Money received, refunds, balances, offers and bills still to pay are not. Output JSON only: spent (true/false), amount (a number like 12.50), "
                + "currency (ISO code like EUR), merchant (where or to whom, short).";
        org.json.JSONObject p = new org.json.JSONObject()
                .put("spent", new org.json.JSONObject().put("type", "boolean"))
                .put("amount", new org.json.JSONObject().put("type", "number"))
                .put("currency", new org.json.JSONObject().put("type", "string"))
                .put("merchant", new org.json.JSONObject().put("type", "string"));
        org.json.JSONObject schema = new org.json.JSONObject().put("type", "object").put("properties", p).put("required", new org.json.JSONArray().put("spent").put("amount"));
        org.json.JSONArray m = new org.json.JSONArray()
                .put(new org.json.JSONObject().put("role", "system").put("content", sys))
                .put(new org.json.JSONObject().put("role", "user").put("content", (app == null || app.isEmpty() ? "" : "App: " + app + "\n") + title + "\n" + text));
        org.json.JSONObject r = new org.json.JSONObject(Ask.complete(c, m, schema, 70));
        double amt = r.optDouble("amount", 0);
        if (!r.optBoolean("spent", false) || !(amt > 0) || amt > 100000) return;
        String cur = r.optString("currency", "").trim().toUpperCase(Locale.ROOT);
        if (!cur.matches("[A-Z]{3}")) cur = "EUR";
        String merchant = Bonds.clean(r.optString("merchant", ""));
        add(c, System.currentTimeMillis(), Math.round(amt * 100), cur, merchant.isEmpty() ? (app == null ? "" : app) : merchant);
    }

    /** {ms, cents, currency, merchant} in the last 62 days */
    static ArrayList<String[]> log(Context c) {
        ArrayList<String[]> L = new ArrayList<String[]>();
        long cut = System.currentTimeMillis() - 62 * 86400000L;
        for (String ln : sp(c).getString("spendLog", "").split("\n")) {
            String[] f = ln.split("\t", -1);
            try { if (f.length >= 4 && Long.parseLong(f[0]) >= cut) { Long.parseLong(f[1]); L.add(f); } } catch (NumberFormatException ignored) { }
        }
        return L;
    }

    static synchronized boolean add(Context c, long at, long cents, String cur, String merchant) {
        ArrayList<String[]> L = log(c);
        for (String[] f : L) if (Long.parseLong(f[1]) == cents && f[2].equals(cur) && Math.abs(Long.parseLong(f[0]) - at) < 10 * 60000L) return false;   // told twice
        L.add(new String[]{String.valueOf(at), String.valueOf(cents), cur, merchant});
        StringBuilder b = new StringBuilder();
        for (String[] f : L) b.append(f[0]).append('\t').append(f[1]).append('\t').append(f[2]).append('\t').append(f[3]).append('\n');
        sp(c).edit().putString("spendLog", b.toString()).apply();
        tileAt = 0;
        return true;
    }

    static long dayStart(long t) {
        Calendar k = Calendar.getInstance(); k.setTimeInMillis(t);
        k.set(Calendar.HOUR_OF_DAY, 0); k.set(Calendar.MINUTE, 0); k.set(Calendar.SECOND, 0); k.set(Calendar.MILLISECOND, 0);
        return k.getTimeInMillis();
    }

    static long weekStart(long t) {
        Calendar k = Calendar.getInstance(); k.setTimeInMillis(dayStart(t));
        int back = (k.get(Calendar.DAY_OF_WEEK) + 5) % 7;              // days since Monday
        k.add(Calendar.DAY_OF_YEAR, -back);
        return k.getTimeInMillis();
    }

    /** the currency used most this week (by count), or null */
    static String usual(ArrayList<String[]> L, long from) {
        HashMap<String, Integer> n = new HashMap<String, Integer>();
        String best = null;
        for (String[] f : L) if (Long.parseLong(f[0]) >= from) {
            int k = (n.containsKey(f[2]) ? n.get(f[2]) : 0) + 1; n.put(f[2], k);
            if (best == null || k > n.get(best)) best = f[2];
        }
        return best;
    }

    static long sum(ArrayList<String[]> L, String cur, long from) {
        long s = 0;
        for (String[] f : L) if (f[2].equals(cur) && Long.parseLong(f[0]) >= from) s += Long.parseLong(f[1]);
        return s;
    }

    static String money(long cents, String cur) {
        String sym = cur.equals("EUR") ? "€" : cur.equals("GBP") ? "£" : cur.equals("USD") ? "$" : null;
        String v = cents % 100 == 0 || cents >= 10000 ? String.valueOf(Math.round(cents / 100.0)) : String.format(Locale.US, "%.2f", cents / 100.0);
        return sym != null ? sym + v : v + " " + cur.toLowerCase(Locale.ROOT);
    }

    static String tileVal; static long tileAt;

    /** the home clock tile: "spent today €23 · week €140", or null with nothing this week; cached for a minute */
    static String line(Context c) {
        long t = System.currentTimeMillis();
        if (t - tileAt < 60000) return tileVal;
        tileAt = t; tileVal = null;
        if (!sp(c).getBoolean("mindSpend", true)) return null;
        ArrayList<String[]> L = log(c);
        long wk = weekStart(t);
        String cur = usual(L, wk);
        if (cur != null) tileVal = "spent today " + money(sum(L, cur, dayStart(t)), cur) + " · week " + money(sum(L, cur, wk), cur);
        return tileVal;
    }

    /** the dial's spend box: {this week, today} as money and the week's spending per day from Monday (any unit), or
     *  null with nothing this week. Spend's payments; Money's older pattern reading when Spend has nothing. */
    static Object[] dial(Context c) {
        if (!sp(c).getBoolean("mindSpend", true)) return null;
        long t = System.currentTimeMillis(), wk = weekStart(t), day = dayStart(t);
        long[] by = new long[7];
        HashMap<String, Long>[] shops = newShops();
        ArrayList<String[]> L = log(c);
        String cur = usual(L, wk);
        if (cur != null) {
            for (String[] f : L) {
                long at = Long.parseLong(f[0]);
                int i = (int) ((dayStart(at) - wk) / 86400000L);
                if (at >= wk && f[2].equals(cur) && i >= 0 && i < 7) { by[i] += Long.parseLong(f[1]); addShop(shops[i], f[3], Long.parseLong(f[1])); }
            }
            return new Object[]{money(sum(L, cur, wk), cur), money(sum(L, cur, day), cur), by, notes(by, shops, cur)};
        }
        float week = 0, today = 0;
        ArrayList<Money.Pay> P = Money.week(c);
        if (P.isEmpty()) return null;
        for (Money.Pay p : P) {
            if (p.at < wk) continue;
            int i = (int) ((dayStart(p.at) - wk) / 86400000L);
            if (i >= 0 && i < 7) { by[i] += Math.round(p.eur * 100); addShop(shops[i], p.shop, Math.round(p.eur * 100)); }
            week += p.eur; if (p.at >= day) today += p.eur;
        }
        if (week <= 0) return null;
        return new Object[]{money(Math.round(week * 100), "EUR"), money(Math.round(today * 100), "EUR"), by, notes(by, shops, "EUR")};
    }

    @SuppressWarnings("unchecked")
    static HashMap<String, Long>[] newShops() {
        HashMap<String, Long>[] h = new HashMap[7];
        for (int i = 0; i < 7; i++) h[i] = new HashMap<String, Long>();
        return h;
    }

    static void addShop(HashMap<String, Long> m, String shop, long cents) {
        String k = shop == null || shop.trim().isEmpty() ? "?" : shop.trim();
        Long v = m.get(k);
        m.put(k, (v == null ? 0 : v) + cents);
    }

    /** for each weekday from Monday: "€23 \u00b7 REWE" (the day's total and the shop that took most of it), or "none" */
    static String[] notes(long[] by, HashMap<String, Long>[] shops, String cur) {
        String[] out = new String[7];
        for (int i = 0; i < 7; i++) {
            if (by[i] <= 0) { out[i] = "none"; continue; }
            String best = null; long bv = -1;
            for (java.util.Map.Entry<String, Long> e : shops[i].entrySet()) if (e.getValue() > bv) { bv = e.getValue(); best = e.getKey(); }
            int n = shops[i].size();
            out[i] = money(by[i], cur) + " \u00b7 " + best + (n > 1 ? " +" + (n - 1) : "");
        }
        return out;
    }

    /** {currency, today, week, month (from the 1st)} in cents, or null with nothing this month */
    static Object[] totals(Context c) {
        ArrayList<String[]> L = log(c);
        long t = System.currentTimeMillis();
        Calendar k = Calendar.getInstance(); k.setTimeInMillis(dayStart(t)); k.set(Calendar.DAY_OF_MONTH, 1);
        long month = k.getTimeInMillis();
        String cur = usual(L, Math.min(month, weekStart(t)));
        if (cur == null) return null;
        return new Object[]{cur, sum(L, cur, dayStart(t)), sum(L, cur, weekStart(t)), sum(L, cur, month)};
    }

    /** this week's payments, newest first: "Mon  REWE  €12.50" */
    static ArrayList<String> weekLines(Context c) {
        ArrayList<String> out = new ArrayList<String>();
        ArrayList<String[]> L = log(c);
        long wk = weekStart(System.currentTimeMillis());
        java.text.SimpleDateFormat df = new java.text.SimpleDateFormat("EEE HH:mm", Locale.UK);
        for (int i = L.size() - 1; i >= 0; i--) {
            String[] f = L.get(i);
            if (Long.parseLong(f[0]) < wk) continue;
            out.add(df.format(new java.util.Date(Long.parseLong(f[0]))) + "  " + f[3] + "  " + money(Long.parseLong(f[1]), f[2]));
        }
        return out;
    }

    static String facts(Context c) {
        ArrayList<String[]> L = log(c);
        long t = System.currentTimeMillis(), wk = weekStart(t);
        String cur = usual(L, wk);
        if (cur == null) return null;
        HashMap<String, Long> by = new HashMap<String, Long>();
        for (String[] f : L) if (f[2].equals(cur) && Long.parseLong(f[0]) >= wk) by.put(f[3], (by.containsKey(f[3]) ? by.get(f[3]) : 0) + Long.parseLong(f[1]));
        ArrayList<java.util.Map.Entry<String, Long>> E = new ArrayList<java.util.Map.Entry<String, Long>>(by.entrySet());
        java.util.Collections.sort(E, new java.util.Comparator<java.util.Map.Entry<String, Long>>() {
            public int compare(java.util.Map.Entry<String, Long> a, java.util.Map.Entry<String, Long> b) { return Long.compare(b.getValue(), a.getValue()); }
        });
        StringBuilder b = new StringBuilder("Spent (from payment notifications): today ").append(money(sum(L, cur, dayStart(t)), cur))
                .append(", this week ").append(money(sum(L, cur, wk), cur)).append(", last 30 days ").append(money(sum(L, cur, t - 30 * 86400000L), cur)).append(". This week by shop:");
        for (int i = 0; i < E.size() && i < 8; i++) b.append(i == 0 ? " " : "; ").append(E.get(i).getKey()).append(' ').append(money(E.get(i).getValue(), cur));
        return b.toString();
    }
}
