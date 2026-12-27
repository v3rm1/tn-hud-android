package com.tokyonight.hud.live;

import android.content.Context;
import android.content.SharedPreferences;

import java.io.File;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Spending from payment notifications, read on the phone and kept in files/money.txt (never sent anywhere):
 *
 *   payments       a notification with a payment word (paid, Zahlung, Kartenzahlung, Abbuchung ...) and an amount in
 *                  euros, not an incoming one (Gutschrift, received, refund); the shop from "bei / at / an X" or the
 *                  title; a category from the shop's name. Each notification counted once
 *   subscriptions  the same shop and amount (within 5 % or 50 cents) charged at monthly (26-35 days) or yearly
 *                  (355-375) intervals at least twice: the next charge is the last plus the median interval
 */
final class Money {
    static SharedPreferences sp(Context c) { return Prefs.of(c); }

    static final Pattern PAID = Pattern.compile("(?i)\\b(bezahlt|zahlung|kartenzahlung|abbuchung|lastschrift|belastet|ausgabe|umsatz|abgebucht|paid|payment|purchase|spent|charged|transaction|you sent|gesendet|überwiesen|überweisung an)\\b");
    static final Pattern INCOMING = Pattern.compile("(?i)\\b(gutschrift|eingang|eingegangen|received|erhalten|refund|erstattung|rückzahlung|you got|zahlungseingang|cashback)\\b");
    static final Pattern AMOUNT = Pattern.compile("(?:€|EUR)\\s?(\\d{1,3}(?:[.\\s]\\d{3})*,\\d{2}|\\d+(?:[.,]\\d{2}))|(\\d{1,3}(?:[.\\s]\\d{3})*,\\d{2}|\\d+(?:[.,]\\d{2}))\\s?(?:€|EUR)");
    static final Pattern SHOP = Pattern.compile("(?:\\bbei|\\bat|\\ban|\\bto|\\bfür|\\bin)\\s+([A-ZÄÖÜ0-9][\\w&'.\\- ]{1,32}?)(?=\\s*(?:[,.!:\\n]|\\bam\\b|\\bon\\b|\\bmit\\b|\\bwith\\b|\\bvia\\b|$))");

    static final String[][] CATS = {
            {"Groceries", "rewe|lidl|aldi|edeka|netto|penny|kaufland|norma|tegut|alnatura|denns|rossmann|dm-drogerie|\\bdm\\b|müller"},
            {"Food out", "lieferando|wolt|uber eats|mcdonald|burger king|starbucks|café|cafe|restaurant|pizza|kebab|bäckerei|baeckerei|bistro|subway"},
            {"Transport", "deutsche bahn|\\bdb\\b|bahn|rnv|vrn|flixbus|uber|bolt|tier|lime|aral|shell|esso|jet\\b|total|tankstelle|parking|parken"},
            {"Shopping", "amazon|zalando|ebay|otto|ikea|mediamarkt|saturn|apple|h&m|decathlon|primark|about you"},
            {"Subscriptions", "netflix|spotify|disney|youtube|prime|google|icloud|adobe|microsoft|github|patreon|audible|chatgpt|openai|anthropic|claude"},
            {"Bills", "telekom|vodafone|o2|1&1|strom|stadtwerke|miete|versicherung|insurance|rundfunk"},
    };

    static String category(String shop) {
        String s = shop.toLowerCase(Locale.ROOT);
        for (String[] c : CATS) if (Pattern.compile(c[1]).matcher(s).find()) return c[0];
        return "Other";
    }

    static final class Pay { long at; float eur; String shop, cat, pkg; }

    /** the notifications just forwarded: new payments into the file */
    static void scan(Context c) {
        SharedPreferences p = sp(c);
        if (!p.getBoolean("mnOn", true)) return;
        String seen = p.getString("mnSeen", "");
        StringBuilder add = new StringBuilder(), seenNew = new StringBuilder(seen);
        try {
            for (int i = 0; i < Link.nKey.length; i++) {
                String title = i < Link.nTitle.length && Link.nTitle[i] != null ? Link.nTitle[i] : "", text = i < Link.nText.length && Link.nText[i] != null ? Link.nText[i] : "";
                long when = i < Link.nWhen.length ? Link.nWhen[i] : 0;
                String all = title + " \n" + text;
                if (!PAID.matcher(all).find() || INCOMING.matcher(all).find()) continue;
                Matcher m = AMOUNT.matcher(all);
                if (!m.find()) continue;
                String id = Integer.toHexString((Link.nKey[i] + when).hashCode());
                if (seen.contains(id)) continue;
                float eur = euros(m.group(1) != null ? m.group(1) : m.group(2));
                if (eur <= 0 || eur > 20000) continue;
                Matcher s = SHOP.matcher(text);
                String shop = s.find() ? s.group(1).trim() : title;
                String app = i < Link.nApp.length ? Link.nApp[i] : "";
                if (shop.isEmpty() || shop.equalsIgnoreCase(app)) shop = app;
                shop = shop.replaceAll("(?i)\\s+(gmbh|ag|se|kg|ug|ltd|inc)\\b.*$", "").replaceAll("\\s+\\d{3,}.*$", "").replaceAll("\\s+", " ").trim();
                if (shop.length() > 28) shop = shop.substring(0, 28);
                add.append(when > 0 ? when : System.currentTimeMillis()).append('|').append(eur).append('|').append(shop.replace('|', ' ')).append('|')
                        .append(i < Link.nPkg.length ? Link.nPkg[i] : "").append('\n');
                seenNew.append(id).append(',');
            }
        } catch (Throwable ignored) { return; }
        if (add.length() == 0) return;
        try {
            java.io.FileOutputStream o = new java.io.FileOutputStream(new File(c.getFilesDir(), "money.txt"), true);
            o.write(add.toString().getBytes("UTF-8"));
            o.close();
        } catch (Throwable e) {
            Incidents.fail(c, "Money write", e);
        }
        String sn = seenNew.toString();
        if (sn.length() > 3000) sn = sn.substring(sn.length() - 3000);
        p.edit().putString("mnSeen", sn).apply();
        cache = null;
    }

    static float euros(String s) {
        s = s.replace(" ", "");
        if (s.matches(".*,\\d{2}$")) s = s.replace(".", "").replace(',', '.');
        else s = s.replace(",", "");
        try { return Float.parseFloat(s); } catch (NumberFormatException e) { return -1; }
    }

    static volatile ArrayList<Pay> cache;

    static ArrayList<Pay> all(Context c) {
        ArrayList<Pay> L = cache;
        if (L != null) return L;
        L = new ArrayList<Pay>();
        File f = new File(c.getFilesDir(), "money.txt");
        if (f.exists()) try {
            java.io.BufferedReader r = new java.io.BufferedReader(new java.io.InputStreamReader(new java.io.FileInputStream(f), "UTF-8"));
            String ln; long cut = System.currentTimeMillis() - 400 * 86400000L;
            while ((ln = r.readLine()) != null) {
                String[] x = ln.split("\\|", -1);
                if (x.length < 4) continue;
                Pay p = new Pay(); p.at = Long.parseLong(x[0]); p.eur = Float.parseFloat(x[1]); p.shop = x[2]; p.pkg = x[3]; p.cat = category(p.shop);
                if (p.at >= cut) L.add(p);
            }
            r.close();
        } catch (Throwable ignored) { }
        cache = L;
        return L;
    }

    /** this week's payments, newest first */
    static ArrayList<Pay> week(Context c) {
        long w = Moments.weekStart();
        ArrayList<Pay> out = new ArrayList<Pay>();
        for (Pay p : all(c)) if (p.at >= w) out.add(0, p);
        return out;
    }

    /** {total, then category totals as "Groceries 42,10 €" strings, biggest first} */
    static Object[] weekSum(Context c) {
        float t = 0; HashMap<String, Float> by = new HashMap<String, Float>();
        for (Pay p : week(c)) { t += p.eur; by.put(p.cat, (by.containsKey(p.cat) ? by.get(p.cat) : 0f) + p.eur); }
        ArrayList<java.util.Map.Entry<String, Float>> E = new ArrayList<java.util.Map.Entry<String, Float>>(by.entrySet());
        java.util.Collections.sort(E, new java.util.Comparator<java.util.Map.Entry<String, Float>>() {
            public int compare(java.util.Map.Entry<String, Float> a, java.util.Map.Entry<String, Float> b) {
                return Float.compare(b.getValue(), a.getValue());
            }
        });
        ArrayList<String> cats = new ArrayList<String>();
        for (java.util.Map.Entry<String, Float> e : E) cats.add(e.getKey() + " " + eur(e.getValue()));
        return new Object[]{t, cats};
    }

    static String eur(float v) { return String.format(Locale.GERMANY, "%.2f €", v); }

    // ================================================================ subscriptions
    static final class Sub { String shop; float eur; long next; boolean yearly; }

    static ArrayList<Sub> subs(Context c) {
        HashMap<String, ArrayList<Pay>> by = new HashMap<String, ArrayList<Pay>>();
        for (Pay p : all(c)) { String k = p.shop.toLowerCase(Locale.ROOT); ArrayList<Pay> L = by.get(k); if (L == null) by.put(k, L = new ArrayList<Pay>()); L.add(p); }
        ArrayList<Sub> out = new ArrayList<Sub>();
        for (ArrayList<Pay> L : by.values()) {
            if (L.size() < 2) continue;
            java.util.Collections.sort(L, new java.util.Comparator<Pay>() { public int compare(Pay a, Pay b) { return Long.compare(a.at, b.at); } });
            Pay last = L.get(L.size() - 1);
            ArrayList<Long> gaps = new ArrayList<Long>(); boolean yearly = false;
            for (int i = L.size() - 1; i > 0; i--) {
                Pay a = L.get(i - 1), b = L.get(i);
                if (Math.abs(a.eur - last.eur) > Math.max(0.5f, last.eur * 0.05f)) continue;
                long g = Math.round((b.at - a.at) / 86400000.0);   // rounded: a clock change makes a month a few hours short
                if (g >= 26 && g <= 35) gaps.add(b.at - a.at);
                else if (g >= 355 && g <= 375) { gaps.add(b.at - a.at); yearly = true; }
            }
            if (gaps.isEmpty()) continue;
            java.util.Collections.sort(gaps);
            Sub s = new Sub(); s.shop = last.shop; s.eur = last.eur; s.yearly = yearly; s.next = last.at + gaps.get(gaps.size() / 2);
            if (s.next < System.currentTimeMillis() - 7 * 86400000L) continue;   // stopped
            out.add(s);
        }
        java.util.Collections.sort(out, new java.util.Comparator<Sub>() { public int compare(Sub a, Sub b) { return Long.compare(a.next, b.next); } });
        return out;
    }

    /** the subscription charged next within 3 days, or null */
    static Sub soon(Context c) {
        long now = System.currentTimeMillis();
        for (Sub s : subs(c)) if (s.next >= now - 86400000L && s.next - now < 3 * 86400000L) return s;
        return null;
    }
}
