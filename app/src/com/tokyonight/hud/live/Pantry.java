package com.tokyonight.hud.live;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.Locale;

/**
 * The pantry, the aisle order and cooking from what you have (the Kitchen app's GROCERIES page).
 *
 *   pantry     a thing ticked off the shopping list goes in with a typical shelf life (SHELF: milk 7 days, herbs 5,
 *              mince 1, flour a year; 14 when unknown); leftovers from the cook deck keep 3 days. Pref pnItems:
 *              "name \t added \t use-by \t who" lines. Gone when you tap it (used up) or 3 days past its date.
 *   use soon   due today or tomorrow: on the page, and at 17:00 a note with the saved recipe that uses most of them.
 *   aisle      per shop (the name Shopping.shopAt found for where you stand), the place in the trip each thing was
 *              ticked at (0 first .. 1 last), averaged over trips; the list is sorted by it there, and by the last
 *              shop's order elsewhere. Pref soOrder_<shop>: "name \t mean \t n".
 *   cook       saved recipes ranked by how few of their ingredients are missing from the pantry (Recipe.item, word
 *              match), what is due soon counting double.
 */
final class Pantry {
    private Pantry() { }
    static final int NOTE_ID = 4833;

    /** {words, days}: the first whose word is in the name wins; German and English */
    static final Object[][] SHELF = {
            {"hackfleisch|mince|minced|ground beef|faschiert", 1}, {"fisch|fish|lachs|salmon|thunfisch frisch|garnelen|shrimp|prawn", 1},
            {"hähnchen|huhn|chicken|pute|turkey", 2}, {"spinat|spinach|rucola|rocket|beeren|berries|himbeer|raspberr|erdbeer|strawberr", 3},
            {"fleisch|meat|steak|schwein|pork|rind|beef|lamm|lamb|wurst|sausage", 3},
            {"salat|lettuce|salad|kräuter|herbs|basilikum|basil|petersilie|parsley|koriander|coriander|cilantro|minze|mint|dill|schnittlauch|chives", 5},
            {"pilze|champignon|mushroom|avocado|brot|bread|brötchen|rolls", 4}, {"banane|banana|tomate|tomato|gurke|cucumber|paprika|pepper|zucchini|courgette", 6},
            {"milch|milk|sahne|cream|schmand|crème fraîche|creme fraiche|quark|frischkäse|cream cheese|mozzarella|tofu", 7},
            {"joghurt|yoghurt|yogurt|brokkoli|broccoli|blumenkohl|cauliflower|lauch|leek", 10},
            {"eier|ei |eggs|egg|käse|cheese|parmesan|karotte|carrot|möhre|apfel|apple|zitrone|lemon|limette|lime|orange|kohl|cabbage", 21},
            {"butter|ingwer|ginger", 30}, {"kartoffel|potato|zwiebel|onion|knoblauch|garlic|kürbis|pumpkin|squash", 30},
            {"mehl|flour|reis|rice|nudeln|pasta|spaghetti|zucker|sugar|salz|salt|öl|oil|essig|vinegar|linsen|lentils|bohnen|beans|dose|tin|can |konserve|gewürz|spice|honig|honey|haferflocken|oats|kaffee|coffee|tee|tea|sojasauce|soy sauce", 365},
    };

    static int shelf(String item) {
        String s = " " + item.toLowerCase(Locale.ROOT) + " ";
        for (Object[] r : SHELF) for (String w : ((String) r[0]).split("\\|")) if (s.contains(w)) return (Integer) r[1];
        return 14;
    }

    static SharedPreferences sp(Context c) { return Prefs.of(c); }

    /** {name, added, useBy, who} */
    static ArrayList<String[]> items(Context c) {
        ArrayList<String[]> L = new ArrayList<String[]>();
        long now = System.currentTimeMillis();
        for (String ln : sp(c).getString("pnItems", "").split("\n")) {
            String[] f = ln.split("\t", -1);
            if (f.length < 4 || f[0].isEmpty()) continue;
            if (Long.parseLong(f[2]) < now - 3 * 86400000L) continue;       // long gone
            L.add(f);
        }
        Collections.sort(L, new Comparator<String[]>() { public int compare(String[] a, String[] b) { return Long.compare(Long.parseLong(a[2]), Long.parseLong(b[2])); } });
        return L;
    }

    static void save(Context c, ArrayList<String[]> L) {
        StringBuilder b = new StringBuilder();
        for (int i = Math.max(0, L.size() - 150); i < L.size(); i++) {
            String[] f = L.get(i);
            b.append(f[0]).append('\t').append(f[1]).append('\t').append(f[2]).append('\t').append(f[3]).append('\n');
        }
        sp(c).edit().putString("pnItems", b.toString()).apply();
    }

    static synchronized void add(Context c, String name, int days, String who) {
        name = Bonds.clean(name).replaceAll("\\s+", " ").trim();
        if (name.isEmpty()) return;
        ArrayList<String[]> L = items(c);
        long now = System.currentTimeMillis();
        for (int i = L.size() - 1; i >= 0; i--) if (L.get(i)[0].equalsIgnoreCase(name)) L.remove(i);   // bought again: the new date
        L.add(new String[]{name, String.valueOf(now), String.valueOf(now + days * 86400000L), who == null ? "" : Bonds.clean(who)});
        save(c, L);
    }

    static synchronized void remove(Context c, String name) {
        ArrayList<String[]> L = items(c);
        for (int i = L.size() - 1; i >= 0; i--) if (L.get(i)[0].equals(name)) L.remove(i);
        save(c, L);
    }

    /** days left, from midnight today: 0 today, 1 tomorrow, negative past */
    static int daysLeft(long useBy, long now) { return Days.day(useBy) - Days.day(now); }

    static ArrayList<String> soon(ArrayList<String[]> L, long now) {
        ArrayList<String> out = new ArrayList<String>();
        for (String[] f : L) if (daysLeft(Long.parseLong(f[2]), now) <= 1) out.add(f[0]);
        return out;
    }

    // ---------------------------------------------------------------- ticking off the list
    /** a thing on the list is in the basket: off the list, into the pantry, its place in this shop's order learnt */
    static void ticked(Context c, String item, String who) {
        int startSize = Shopping.list(c).size();
        String kind = Shopping.KINDS[0];
        for (String[] f : Shopping.list(c)) if (f[0].equals(item)) { kind = Shopping.kindOf(f); break; }
        Shopping.remove(c, item);
        if (!"FOOD".equals(kind)) return;                         // a battery or a plaster is not kept in the pantry
        add(c, item, shelf(item), who);
        String shop = shopHere(c);
        if (shop == null) return;
        SharedPreferences p = sp(c);
        long now = System.currentTimeMillis();
        boolean same = shop.equals(p.getString("soTrip", "")) && now - p.getLong("soTripAt", 0) <= 90 * 60000L;   // else a new trip
        int n = same ? p.getInt("soTripN", startSize) : startSize, idx = same ? p.getInt("soTripI", 0) : 0;
        p.edit().putString("soTrip", shop).putInt("soTripN", n).putInt("soTripI", idx + 1).putLong("soTripAt", now).putString("soLast", shop).apply();
        learn(c, shop, item, tripPos(idx, n));
    }

    /** the idx-th thing ticked of n on the list when the trip began: 0 first .. 1 last */
    static double tripPos(int idx, int n) { return n <= 1 ? 0.5 : Math.min(1.0, idx / (double) (n - 1)); }

    static String shopHere(Context c) {
        android.location.Location f = Places.fix;
        if (f == null || System.currentTimeMillis() - f.getTime() > 10 * 60000L) return null;
        String v = Cache.get(c, "shops", Places.cell(f));
        return v == null || v.isEmpty() ? null : v;
    }

    static void learn(Context c, String shop, String item, double pos) {
        HashMap<String, double[]> m = order(c, shop);
        String k = key(item);
        double[] v = m.get(k);
        if (v == null) { v = new double[2]; m.put(k, v); }
        v[0] = (v[0] * v[1] + pos) / (v[1] + 1); v[1] = Math.min(20, v[1] + 1);   // a running mean that keeps learning
        StringBuilder b = new StringBuilder();
        for (java.util.Map.Entry<String, double[]> e : m.entrySet()) b.append(e.getKey()).append('\t').append(String.format(Locale.ROOT, "%.3f", e.getValue()[0])).append('\t').append((int) e.getValue()[1]).append('\n');
        sp(c).edit().putString("soOrder_" + shop, b.toString()).apply();
    }

    static String key(String item) { return Recipe.item(item).toLowerCase(Locale.ROOT).replaceAll("[^\\p{L}\\p{N} ]", "").trim(); }

    static HashMap<String, double[]> order(Context c, String shop) { return parseOrder(sp(c).getString("soOrder_" + shop, "")); }

    static HashMap<String, double[]> parseOrder(String s) {
        HashMap<String, double[]> m = new HashMap<String, double[]>();
        for (String ln : s.split("\n")) {
            String[] f = ln.split("\t");
            if (f.length >= 3) try {
                m.put(f[0], new double[]{Double.parseDouble(f[1]), Double.parseDouble(f[2])});
            } catch (NumberFormatException ignored) { }
        }
        return m;
    }

    /** the list in a shop's learnt order: known things by their mean place, unknown ones at the end in list order */
    static ArrayList<String[]> sorted(ArrayList<String[]> L, final HashMap<String, double[]> m) {
        ArrayList<String[]> out = new ArrayList<String[]>(L);
        final HashMap<String[], Integer> idx = new HashMap<String[], Integer>();
        for (int i = 0; i < out.size(); i++) idx.put(out.get(i), i);
        Collections.sort(out, new Comparator<String[]>() { public int compare(String[] a, String[] b) {
            double[] x = m.get(key(a[0])), y = m.get(key(b[0]));
            double pa = x == null ? 2 + idx.get(a) * 1e-3 : x[0], pb = y == null ? 2 + idx.get(b) * 1e-3 : y[0];
            return Double.compare(pa, pb);
        } });
        return out;
    }

    /** the shop whose order sorts the list now: where you stand, else the last one */
    static String orderShop(Context c) {
        String s = shopHere(c);
        return s != null ? s : sp(c).getString("soLast", "");
    }

    // ---------------------------------------------------------------- cook from what you have
    /** lower case words of 3 letters or more */
    static String norm(String s) {
        String t = s.toLowerCase(Locale.ROOT).replaceAll("[^\\p{L}\\p{N} ]", " ").replaceAll("\\s+", " ").trim();
        StringBuilder b = new StringBuilder();
        for (String w : t.split(" ")) if (w.length() >= 3) b.append(w).append(' ');
        return b.toString().trim();
    }

    /** one word for the other: the same, or one the other plus a plural ending (onion/onions, Zwiebel/Zwiebeln,
     *  tomato/tomatoes, berry/berries) */
    static boolean same(String a, String b) {
        if (a.equals(b)) return true;
        if (a.length() > b.length()) { String t = a; a = b; b = t; }
        if (a.length() < 4 || b.length() - a.length() > 3) return false;
        if (b.startsWith(a)) return true;
        return a.endsWith("y") && b.equals(a.substring(0, a.length() - 1) + "ies");
    }

    /** any word of b in a */
    static boolean overlaps(String a, String b) {
        for (String x : a.split(" ")) for (String y : b.split(" ")) if (!x.isEmpty() && !y.isEmpty() && same(x, y)) return true;
        return false;
    }

    static boolean have(String ingredient, ArrayList<String> pantryNorm) {
        String i = norm(Recipe.item(ingredient));
        if (i.isEmpty()) return true;                                     // "salt and pepper to taste" leftovers: not a miss
        for (String p : pantryNorm) if (!p.isEmpty() && overlaps(i, p)) return true;
        return false;
    }

    static boolean staple(String ingredient) {
        String s = ingredient.toLowerCase(Locale.ROOT);
        return s.matches(".*\\b(salt|salz|pepper|pfeffer|water|wasser|öl|oil)\\b.*") && !s.matches(".*\\b(sesame|sesam|chili|peppers|paprika)\\b.*");
    }

    /** {recipe, missing ingredients, uses-soon count}, fewest missing first */
    static ArrayList<Object[]> cook(ArrayList<Recipe> R, ArrayList<String[]> pantry, long now) {
        ArrayList<String> pn = new ArrayList<String>(), soonN = new ArrayList<String>();
        for (String[] f : pantry) { pn.add(norm(f[0])); if (daysLeft(Long.parseLong(f[2]), now) <= 1) soonN.add(norm(f[0])); }
        ArrayList<Object[]> out = new ArrayList<Object[]>();
        for (Recipe r : R) {
            ArrayList<String> miss = new ArrayList<String>();
            int soonHits = 0;
            for (String ing : r.ingredients) {
                if (staple(ing)) continue;
                if (!have(ing, pn)) miss.add(Recipe.item(ing));
                else if (have(ing, soonN)) soonHits++;
            }
            out.add(new Object[]{r, miss, soonHits});
        }
        Collections.sort(out, new Comparator<Object[]>() { public int compare(Object[] a, Object[] b) {
            double sa = ((ArrayList<?>) a[1]).size() - 0.5 * (Integer) a[2], sb = ((ArrayList<?>) b[1]).size() - 0.5 * (Integer) b[2];
            return Double.compare(sa, sb);
        } });
        return out;
    }

    /** AlertJob: at 17:00, once a day, when something is due today or tomorrow */
    static void nudge(Context c) {
        java.util.Calendar k = java.util.Calendar.getInstance();
        if (k.get(java.util.Calendar.HOUR_OF_DAY) < 17) return;
        SharedPreferences p = sp(c);
        int today = Days.day(System.currentTimeMillis());
        if (p.getInt("pnTold", -1) == today) return;
        ArrayList<String[]> L = items(c);
        ArrayList<String> S = soon(L, System.currentTimeMillis());
        if (S.isEmpty()) return;
        p.edit().putInt("pnTold", today).apply();
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < Math.min(6, S.size()); i++) { if (i > 0) b.append(", "); b.append(S.get(i)); }
        ArrayList<Object[]> C = cook(Recipe.all(c), L, System.currentTimeMillis());
        String idea = !C.isEmpty() && (Integer) C.get(0)[2] > 0 ? " · " + ((Recipe) C.get(0)[0]).name + " uses " + C.get(0)[2] + (((ArrayList<?>) C.get(0)[1]).isEmpty() ? ", nothing to buy" : "") : "";
        Alerts.notify(c, NOTE_ID, "Use soon: " + b, S.size() + (S.size() == 1 ? " thing" : " things") + " due by tomorrow" + idea,
                new android.content.Intent(c, KitchenAct.class).putExtra("page", "groceries"));
    }
}
