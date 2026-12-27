package com.tokyonight.hud.live;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.util.ArrayList;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * A recipe for the kitchen deck (KitchenAct): read from a shared link's schema.org Recipe (the JSON-LD block that
 * Chefkoch, BBC Good Food, Serious Eats, NYT Cooking and most recipe sites carry for search engines), kept in
 * files/recipes/<id>.json.
 *
 *   timers     a time in a step ("simmer for 20 minutes", "25-30 Min. backen", "1 Stunde gehen lassen") is a timer
 *              chip in that step; a range takes its upper end.
 *   scaling    the leading amount of an ingredient ("1 1/2 cups", "250 g", "½ TL", "2-3 cloves") times the servings
 *              asked for over the recipe's own.
 *   shopping   an ingredient's name without the amount, unit and the notes after a comma or in brackets.
 */
final class Recipe {
    String id = "", url = "", name = "";
    int serves = 0;                     // the recipe's own servings, 0 when it doesn't say
    int prepMin, cookMin, totalMin;     // from the page, 0 when absent
    final ArrayList<String> ingredients = new ArrayList<String>();
    final ArrayList<String> steps = new ArrayList<String>();

    // ---------------------------------------------------------------- reading a page
    static final Pattern LD = Pattern.compile("(?is)<script[^>]*type\\s*=\\s*[\"']application/ld\\+json[\"'][^>]*>(.*?)</script>");

    /** the Recipe in a page's JSON-LD blocks; null when there is none */
    static Recipe fromHtml(String html, String url) {
        Matcher m = LD.matcher(html);
        while (m.find()) {
            String js = m.group(1).trim();
            try {
                Object o = js.startsWith("[") ? new JSONArray(js) : new JSONObject(js);
                JSONObject r = findRecipe(o, 0);
                if (r != null) { Recipe x = fromJson(r); x.url = url; x.id = idOf(url); return x; }
            } catch (Throwable ignored) { }
        }
        return null;
    }

    static JSONObject findRecipe(Object o, int depth) {
        if (o == null || depth > 6) return null;
        if (o instanceof JSONArray) {
            JSONArray a = (JSONArray) o;
            for (int i = 0; i < a.length(); i++) { JSONObject r = findRecipe(a.opt(i), depth + 1); if (r != null) return r; }
            return null;
        }
        if (!(o instanceof JSONObject)) return null;
        JSONObject j = (JSONObject) o;
        Object t = j.opt("@type");
        if (isRecipe(t)) return j;
        JSONObject r = findRecipe(j.opt("@graph"), depth + 1);
        if (r != null) return r;
        return findRecipe(j.opt("mainEntity"), depth + 1);
    }

    static boolean isRecipe(Object t) {
        if (t instanceof String) return "Recipe".equalsIgnoreCase((String) t);
        if (t instanceof JSONArray) for (int i = 0; i < ((JSONArray) t).length(); i++) if ("Recipe".equalsIgnoreCase(((JSONArray) t).optString(i))) return true;
        return false;
    }

    static Recipe fromJson(JSONObject r) {
        Recipe x = new Recipe();
        x.name = clean(r.optString("name", "Recipe"));
        x.serves = servings(r.opt("recipeYield"));
        x.prepMin = isoMin(r.optString("prepTime", ""));
        x.cookMin = isoMin(r.optString("cookTime", ""));
        x.totalMin = isoMin(r.optString("totalTime", ""));
        JSONArray ing = r.optJSONArray("recipeIngredient");
        if (ing == null) ing = r.optJSONArray("ingredients");
        if (ing != null) for (int i = 0; i < ing.length(); i++) { String s = clean(ing.optString(i)); if (!s.isEmpty()) x.ingredients.add(s); }
        addSteps(x.steps, r.opt("recipeInstructions"), 0);
        return x;
    }

    static void addSteps(ArrayList<String> out, Object o, int depth) {
        if (o == null || depth > 5) return;
        if (o instanceof String) {
            String s = clean((String) o);
            for (String part : s.split("\\n+|(?<=[.!?])\\s{2,}")) if (!part.trim().isEmpty()) out.add(part.trim());
            return;
        }
        if (o instanceof JSONArray) { for (int i = 0; i < ((JSONArray) o).length(); i++) addSteps(out, ((JSONArray) o).opt(i), depth + 1); return; }
        if (o instanceof JSONObject) {
            JSONObject j = (JSONObject) o;
            if (j.has("itemListElement")) { addSteps(out, j.opt("itemListElement"), depth + 1); return; }   // HowToSection
            String t = j.optString("text", j.optString("name", ""));
            if (!t.isEmpty()) addSteps(out, t, depth + 1);
        }
    }

    /** tags and entities out, spaces folded */
    static String clean(String s) {
        if (s == null) return "";
        s = s.replaceAll("(?s)<[^>]*>", " ").replace("&amp;", "&").replace("&nbsp;", " ").replace("&quot;", "\"").replace("&#39;", "'").replace("&apos;", "'")
                .replace("&lt;", "<").replace("&gt;", ">").replace("&frac12;", "½").replace("&frac14;", "¼").replace("&frac34;", "¾");
        Matcher m = Pattern.compile("&#(\\d+);").matcher(s);
        StringBuffer b = new StringBuffer();
        while (m.find()) {
            int cp;
            try { cp = Integer.parseInt(m.group(1)); } catch (NumberFormatException e) { cp = 32; }
            m.appendReplacement(b, Matcher.quoteReplacement(new String(Character.toChars(cp))));
        }
        m.appendTail(b);
        return b.toString().replace('\u00a0', ' ').replaceAll("[ \\t]+", " ").replaceAll(" *\\n *", "\n").trim();
    }

    /** "4", "4 servings", ["4", "4 Portionen"], 4 */
    static int servings(Object o) {
        if (o instanceof Number) return ((Number) o).intValue();
        if (o instanceof JSONArray) { for (int i = 0; i < ((JSONArray) o).length(); i++) { int n = servings(((JSONArray) o).opt(i)); if (n > 0) return n; } return 0; }
        if (o instanceof String) { Matcher m = Pattern.compile("(\\d+)").matcher((String) o); if (m.find()) return Integer.parseInt(m.group(1)); }
        return 0;
    }

    /** ISO 8601 duration ("PT1H30M", "P0DT0H45M", "PT90M") in minutes; 0 when not one */
    static int isoMin(String s) {
        Matcher m = Pattern.compile("(?i)^P(?:(\\d+)D)?(?:T(?:(\\d+(?:\\.\\d+)?)H)?(?:(\\d+(?:\\.\\d+)?)M)?(?:(\\d+)S)?)?$").matcher(s.trim());
        if (!m.find()) return 0;
        double min = 0;
        if (m.group(1) != null) min += Integer.parseInt(m.group(1)) * 1440;
        if (m.group(2) != null) min += Double.parseDouble(m.group(2)) * 60;
        if (m.group(3) != null) min += Double.parseDouble(m.group(3));
        if (m.group(4) != null) min += Integer.parseInt(m.group(4)) / 60.0;
        return (int) Math.round(min);
    }

    // ---------------------------------------------------------------- timers in a step
    static final Pattern TIME = Pattern.compile("(?i)(?<![\\d.,])(\\d+(?:[.,]\\d+)?|½|eine[nr]?|an?|one)(?:\\s*(?:-|–|to|bis|or|oder)\\s*(\\d+(?:[.,]\\d+)?))?\\s*"
            + "(minutes?|mins?\\.?|minuten|min\\.?|hours?|hrs?|stunden?|std\\.?|h|seconds?|secs?|sekunden|sek\\.?)(?![\\p{L}])");

    /** the times in a step, in minutes (a range's upper end; "an hour" is 60), with the words they came from */
    static ArrayList<Object[]> timers(String step) {
        ArrayList<Object[]> out = new ArrayList<Object[]>();
        Matcher m = TIME.matcher(step);
        while (m.find()) {
            String a = m.group(1).toLowerCase(Locale.ROOT), b = m.group(2), u = m.group(3).toLowerCase(Locale.ROOT);
            double v = a.equals("½") ? 0.5 : a.matches("eine[nr]?|an?|one") ? 1 : Double.parseDouble(a.replace(',', '.'));
            if (b != null) v = Double.parseDouble(b.replace(',', '.'));
            if ((a.equals("a") || a.equals("an")) && !u.startsWith("h")) continue;   // "a min" in prose: only "an hour" counts
            double min = u.startsWith("h") || u.startsWith("st") ? v * 60 : u.startsWith("s") ? v / 60.0 : v;
            if (min < 0.5 || min > 72 * 60) continue;
            out.add(new Object[]{min, m.group().trim()});
        }
        return out;
    }

    static String dur(double min) {
        if (min < 1) return Math.round(min * 60) + " S";
        int m = (int) Math.round(min);
        return m < 60 ? m + " MIN" : m % 60 == 0 ? (m / 60) + " H" : (m / 60) + " H " + (m % 60);
    }

    // ---------------------------------------------------------------- scaling
    static final Pattern AMOUNT = Pattern.compile("^\\s*((?:\\d+\\s+)?\\d+(?:[.,]\\d+)?(?:\\s*/\\s*\\d+)?|\\d*\\s*[½¼¾⅓⅔⅛])(?:\\s*(?:-|–|to|bis)\\s*(\\d+(?:[.,]\\d+)?(?:\\s*/\\s*\\d+)?|[½¼¾⅓⅔]))?");

    static double num(String s) {
        s = s.trim().replace(',', '.');
        double v = 0;
        String[] parts = s.split("\\s+");
        for (String p : parts) {
            if (p.isEmpty()) continue;
            char last = p.charAt(p.length() - 1);
            double frac = last == '½' ? 0.5 : last == '¼' ? 0.25 : last == '¾' ? 0.75 : last == '⅓' ? 1 / 3.0 : last == '⅔' ? 2 / 3.0 : last == '⅛' ? 0.125 : -1;
            if (frac >= 0) { String whole = p.substring(0, p.length() - 1); v += frac + (whole.isEmpty() ? 0 : Double.parseDouble(whole)); continue; }
            if (p.contains("/")) { String[] f = p.split("/"); v += Double.parseDouble(f[0].trim()) / Double.parseDouble(f[1].trim()); continue; }
            v += Double.parseDouble(p);
        }
        return v;
    }

    /** an amount as a cook writes it: 1½, ¼, 2.5 when no common fraction is near, whole numbers above 10 */
    static String fmt(double v) {
        if (v >= 10) return String.valueOf(Math.round(v));
        int whole = (int) Math.floor(v + 1e-6);
        double f = v - whole;
        String[] fs = {"", "⅛", "¼", "⅓", "½", "⅔", "¾"};
        double[] fv = {0, 0.125, 0.25, 1 / 3.0, 0.5, 2 / 3.0, 0.75};
        for (int i = 0; i < fv.length; i++) if (Math.abs(f - fv[i]) < 0.03) return (whole == 0 && i > 0 ? "" : String.valueOf(whole)) + fs[i];
        if (Math.abs(f - 1) < 0.03) return String.valueOf(whole + 1);
        return String.format(Locale.ROOT, "%.1f", v).replaceAll("\\.0$", "");
    }

    /** an ingredient with its amount times k; unchanged when it has none (or k is 1) */
    static String scale(String ing, double k) {
        if (Math.abs(k - 1) < 1e-6) return ing;
        Matcher m = AMOUNT.matcher(ing);
        if (!m.find() || m.group(1) == null || m.group(1).trim().isEmpty()) return ing;
        try {
            String a = fmt(num(m.group(1)) * k);
            String b = m.group(2) == null ? "" : "–" + fmt(num(m.group(2)) * k);
            return a + b + ing.substring(m.end());
        } catch (Throwable e) { return ing; }
    }

    static final Pattern UNIT = Pattern.compile("(?i)^(?:kg|g|gr|mg|ml|cl|dl|l|oz|lbs?|pounds?|cups?|tbsps?|tsps?|tablespoons?|teaspoons?|el|tl|msp|prise[n]?|pinch(?:es)?|"
            + "stück|stk\\.?|pieces?|bund|bunch(?:es)?|dose[n]?|cans?|tins?|packung(?:en)?|pck\\.?|päckchen|pkg|packs?|zehe[n]?|cloves?|scheibe[n]?|slices?|handvoll|handful|"
            + "becher|glas|gläser|jar|würfel|cubes?|sprigs?|zweige?|stängel|stalks?|stangen?|knollen?|kopf|heads?|blätter|leaves|leaf|tropfen|drops?|"
            + "large|small|medium|groß(?:e|er)?|klein(?:e|er)?|mittelgroß(?:e|er)?|level|heaped|gehäuft(?:e|er)?|gestrichen(?:e|er)?)\\.?(?![\\p{L}])\\s*(?:of\\s+|von\\s+)?");

    /** "2 large cloves garlic, minced" -> "garlic"; "250 g Mehl (Type 550)" -> "Mehl" */
    static String item(String ing) {
        String s = ing.replaceAll("\\([^)]*\\)", " ");
        Matcher m = AMOUNT.matcher(s);
        if (m.find()) s = s.substring(m.end());
        for (int i = 0; i < 3; i++) { Matcher u = UNIT.matcher(s.trim()); if (u.find() && u.end() > 0) s = s.trim().substring(u.end()); else break; }
        s = s.split("[,;]| - | – |\\bfor\\b|\\bzum\\b|\\bzur\\b|\\bnach Belieben\\b|\\bto taste\\b|\\boptional\\b")[0];
        s = s.replaceAll("\\s+", " ").trim();
        return s.length() > 40 ? s.substring(0, 40).trim() : s;
    }

    // ---------------------------------------------------------------- minutes for planning
    /** how long each step takes for the dinner countdown: its timers; untimed steps share what the page's total leaves
     *  (at least 5 min each); without a total, 5 min each */
    static int[] stepMinutes(Recipe r) {
        int n = r.steps.size();
        int[] m = new int[n];
        int timed = 0, untimed = 0;
        for (int i = 0; i < n; i++) {
            double t = 0;
            for (Object[] x : timers(r.steps.get(i))) t = Math.max(t, (Double) x[0]);   // the longest: "bake 25 min, rest 5" overlaps
            m[i] = (int) Math.round(t);
            if (m[i] > 0) timed += m[i]; else untimed++;
        }
        int total = r.totalMin > 0 ? r.totalMin : r.prepMin + r.cookMin;
        int each = untimed == 0 ? 0 : Math.max(5, total > timed ? (total - timed) / untimed : 5);
        for (int i = 0; i < n; i++) if (m[i] == 0) m[i] = each;
        return m;
    }

    // ---------------------------------------------------------------- storage
    static String idOf(String url) { return Long.toHexString(url.hashCode() & 0xffffffffL); }

    static File dir(Context c) { File d = new File(c.getFilesDir(), "recipes"); d.mkdirs(); return d; }

    JSONObject json() {
        JSONObject j = new JSONObject();
        try {
            j.put("id", id).put("url", url).put("name", name).put("serves", serves).put("prep", prepMin).put("cook", cookMin).put("total", totalMin);
            j.put("ing", new JSONArray(ingredients)).put("steps", new JSONArray(steps)).put("at", System.currentTimeMillis());
        } catch (Throwable ignored) { }
        return j;
    }

    static Recipe of(JSONObject j) {
        Recipe r = new Recipe();
        r.id = j.optString("id"); r.url = j.optString("url"); r.name = j.optString("name");
        r.serves = j.optInt("serves"); r.prepMin = j.optInt("prep"); r.cookMin = j.optInt("cook"); r.totalMin = j.optInt("total");
        JSONArray a = j.optJSONArray("ing"); if (a != null) for (int i = 0; i < a.length(); i++) r.ingredients.add(a.optString(i));
        a = j.optJSONArray("steps"); if (a != null) for (int i = 0; i < a.length(); i++) r.steps.add(a.optString(i));
        return r;
    }

    void save(Context c) {
        try {
            java.io.FileOutputStream o = new java.io.FileOutputStream(new File(dir(c), id + ".json"));
            o.write(json().toString().getBytes("UTF-8"));
            o.close();
        } catch (Throwable e) {
            Incidents.fail(c, "Recipe write", e);
        }
    }

    static Recipe load(Context c, String id) {
        try { return of(new JSONObject(new String(Disk.bytes(new File(dir(c), id + ".json")), "UTF-8"))); } catch (Throwable e) { return null; }
    }

    /** saved recipes, the latest first */
    static ArrayList<Recipe> all(Context c) {
        ArrayList<Recipe> out = new ArrayList<Recipe>();
        File[] fs = dir(c).listFiles();
        if (fs == null) return out;
        java.util.Arrays.sort(fs, new java.util.Comparator<File>() { public int compare(File a, File b) { return Long.compare(b.lastModified(), a.lastModified()); } });
        for (File f : fs) if (f.getName().endsWith(".json")) { Recipe r = load(c, f.getName().replace(".json", "")); if (r != null) out.add(r); }
        return out;
    }

    static void delete(Context c, String id) { new File(dir(c), id + ".json").delete(); }

    /** a page's recipe, fetched (worker thread); null when the page has none */
    static Recipe fetch(String url) throws Exception {
        java.net.HttpURLConnection h = (java.net.HttpURLConnection) new java.net.URL(url).openConnection();
        h.setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120 Mobile Safari/537.36");
        h.setRequestProperty("Accept-Language", "de-DE,de;q=0.9,en;q=0.8");
        h.setInstanceFollowRedirects(true); h.setConnectTimeout(10000); h.setReadTimeout(20000);
        String html = Sky.read(h);
        return fromHtml(html, url);
    }

    static final Pattern URL = Pattern.compile("https?://\\S+");
}
