package com.tokyonight.hud.live;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Locale;

/**
 * Keyless OpenFoodFacts product & barcode lookup: Nutri-Score, NOVA ultra-processed group (1-4),
 * allergens, and macros per 100g, with one-tap add to TN-HUD's Kitchen Pantry.
 */
final class FoodLookup {
    private FoodLookup() { }

    static final class Item {
        String name, brand, nutri, allergens, macros;
        int nova;

        String summary() {
            StringBuilder b = new StringBuilder();
            b.append(name.toUpperCase(Locale.getDefault()));
            if (brand != null && !brand.isEmpty()) b.append(" (").append(brand).append(')');
            b.append('\n');
            b.append("NUTRI ").append(nutri == null || nutri.isEmpty() ? "--" : nutri.toUpperCase(Locale.US));
            b.append("  \u00b7  NOVA ").append(nova > 0 ? nova + " (" + novaLabel(nova) + ")" : "--");
            if (macros != null && !macros.isEmpty()) b.append('\n').append("100G  ").append(macros);
            if (allergens != null && !allergens.isEmpty()) b.append('\n').append("ALLERGENS  ").append(allergens);
            return b.toString();
        }
    }

    static String novaLabel(int nova) {
        switch (nova) {
            case 1: return "UNPROCESSED";
            case 2: return "CULINARY";
            case 3: return "PROCESSED";
            case 4: return "ULTRA-PROCESSED";
            default: return "?";
        }
    }

    static boolean isBarcode(String q) {
        if (q == null) return false;
        String s = q.trim();
        if (s.length() < 8 || s.length() > 14) return false;
        for (int i = 0; i < s.length(); i++) if (s.charAt(i) < '0' || s.charAt(i) > '9') return false;
        return true;
    }

    /** blocking lookup by EAN barcode or product name */
    static Item fetch(String query) {
        if (query == null || query.trim().isEmpty()) return null;
        String q = query.trim();
        String url = isBarcode(q)
                ? "https://world.openfoodfacts.org/api/v2/product/" + q + ".json?fields=product_name,brands,nutriscore_grade,nova_group,allergens_tags,nutriments"
                : "https://world.openfoodfacts.org/cgi/search.pl?search_terms=" + Integrations.urlEnc(q) + "&search_simple=1&action=process&json=1&page_size=3&fields=product_name,brands,nutriscore_grade,nova_group,allergens_tags,nutriments";
        String raw = DbRail.httpGet(url);
        if (raw == null) return null;
        try {
            JSONObject root = new JSONObject(raw);
            JSONObject p = null;
            if (isBarcode(q)) {
                if (root.optInt("status", 0) == 1) p = root.optJSONObject("product");
            } else {
                JSONArray arr = root.optJSONArray("products");
                if (arr != null) for (int i = 0; i < arr.length(); i++) {
                    JSONObject cand = arr.optJSONObject(i);
                    if (cand != null && !cand.optString("product_name", "").trim().isEmpty()) { p = cand; break; }
                }
            }
            if (p == null) return null;
            Item it = new Item();
            it.name = p.optString("product_name", q).trim();
            it.brand = p.optString("brands", "").trim();
            it.nutri = p.optString("nutriscore_grade", "").trim();
            it.nova = p.optInt("nova_group", 0);
            JSONObject nu = p.optJSONObject("nutriments");
            if (nu != null) {
                double kcal = nu.optDouble("energy-kcal_100g", Double.NaN);
                double prot = nu.optDouble("proteins_100g", Double.NaN);
                double carb = nu.optDouble("carbohydrates_100g", Double.NaN);
                double fat = nu.optDouble("fat_100g", Double.NaN);
                StringBuilder m = new StringBuilder();
                if (!Double.isNaN(kcal)) m.append(Math.round(kcal)).append(" kcal");
                if (!Double.isNaN(prot)) m.append(m.length() > 0 ? " \u00b7 " : "").append(String.format(Locale.US, "P %.1fg", prot));
                if (!Double.isNaN(carb)) m.append(m.length() > 0 ? " \u00b7 " : "").append(String.format(Locale.US, "C %.1fg", carb));
                if (!Double.isNaN(fat)) m.append(m.length() > 0 ? " \u00b7 " : "").append(String.format(Locale.US, "F %.1fg", fat));
                it.macros = m.toString();
            }
            JSONArray al = p.optJSONArray("allergens_tags");
            if (al != null && al.length() > 0) {
                ArrayList<String> tags = new ArrayList<String>();
                for (int i = 0; i < al.length() && tags.size() < 5; i++) {
                    String t = al.optString(i, "");
                    int col = t.indexOf(':');
                    if (col >= 0) t = t.substring(col + 1);
                    if (!t.isEmpty()) tags.add(t.replace('-', ' '));
                }
                StringBuilder ab = new StringBuilder();
                for (String t : tags) { if (ab.length() > 0) ab.append(", "); ab.append(t); }
                it.allergens = ab.toString();
            }
            return it;
        } catch (Throwable t) {
            return null;
        }
    }

    static void showSheet(final Context c, final Item it) {
        if (it == null) { Metro.toast(c, "Product not found"); return; }
        new Glass(c, true, null).message("Food lookup", it.summary(), new String[]{"Add to pantry", "Close"}, new Glass.Pick() {
            public void on(int w) {
                if (w == 0) {
                    String note = (it.nutri != null && !it.nutri.isEmpty() ? "Nutri " + it.nutri.toUpperCase(Locale.US) : "")
                            + (it.nova > 0 ? " NOVA " + it.nova : "");
                    Pantry.add(c, it.name, 7, note.trim());
                    Metro.toast(c, "Added " + it.name + " to Pantry");
                }
            }
        }).show();
    }
}
