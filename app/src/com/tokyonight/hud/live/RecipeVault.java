package com.tokyonight.hud.live;

import android.content.Context;
import android.content.Intent;

import java.util.ArrayList;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Obsidian Vault two-way recipe sync (Recipes/*.md), plain-text/Markdown recipe importer,
 * on-the-fly imperial-to-metric converter, Pantry match counter, and dock recipe/cook helpers.
 */
final class RecipeVault {
    private RecipeVault() { }

    static final String VAULT_SUBDIR = "Recipes";
    private static final String DELIM = "===TNHUD_RECIPE_FILE===";

    static String vaultRelPath(Recipe r) {
        String slug = Integrations.slugOf(r == null ? "" : r.name);
        if (slug.isEmpty()) slug = "recipe-" + (r == null ? "0" : r.id);
        return VAULT_SUBDIR + "/" + slug + ".md";
    }

    /** formats a Recipe as clean Obsidian Markdown with YAML frontmatter (pure Java, testable) */
    static String toMarkdown(Recipe r) {
        StringBuilder b = new StringBuilder();
        b.append("---\n");
        b.append("title: ").append(r.name.replace('\n', ' ').trim()).append('\n');
        if (r.serves > 0) b.append("servings: ").append(r.serves).append('\n');
        if (r.prepMin > 0) b.append("prep: ").append(r.prepMin).append('\n');
        if (r.cookMin > 0) b.append("cook: ").append(r.cookMin).append('\n');
        if (r.totalMin > 0) b.append("total: ").append(r.totalMin).append('\n');
        if (r.url != null && !r.url.isEmpty()) b.append("source: ").append(r.url).append('\n');
        b.append("tags: [recipe]\n");
        b.append("---\n\n");
        b.append("# ").append(r.name.trim()).append("\n\n");
        b.append("## Ingredients\n");
        for (String ing : r.ingredients) b.append("- ").append(ing.trim()).append('\n');
        b.append("\n## Steps\n");
        for (int i = 0; i < r.steps.size(); i++) b.append(i + 1).append(". ").append(r.steps.get(i).trim()).append('\n');
        return b.toString();
    }

    /** parses an Obsidian Markdown or plain-text recipe into a Recipe (pure Java, testable) */
    static Recipe fromText(String raw, String fallbackName) {
        if (raw == null || raw.trim().isEmpty()) return null;
        String text = raw.replace("\r\n", "\n").replace('\r', '\n').trim();
        Recipe r = new Recipe();
        String[] lines = text.split("\n");
        int i = 0;
        if (lines.length > 0 && lines[0].trim().equals("---")) {
            i = 1;
            while (i < lines.length && !lines[i].trim().equals("---")) {
                String ln = lines[i++].trim();
                int col = ln.indexOf(':');
                if (col <= 0) continue;
                String k = ln.substring(0, col).trim().toLowerCase(Locale.ROOT);
                String v = ln.substring(col + 1).trim().replaceAll("^[\"']|[\"']$", "");
                if ("title".equals(k) || "name".equals(k)) r.name = v;
                else if ("servings".equals(k) || "serves".equals(k) || "yield".equals(k)) r.serves = parseInt(v);
                else if ("prep".equals(k) || "preptime".equals(k)) r.prepMin = parseInt(v);
                else if ("cook".equals(k) || "cooktime".equals(k)) r.cookMin = parseInt(v);
                else if ("total".equals(k) || "totaltime".equals(k)) r.totalMin = parseInt(v);
                else if ("source".equals(k) || "url".equals(k)) r.url = v;
            }
            if (i < lines.length && lines[i].trim().equals("---")) i++;
        }

        int sec = 0; // 0 = header/unknown, 1 = ingredients, 2 = steps
        for (; i < lines.length; i++) {
            String ln = lines[i].trim();
            if (ln.isEmpty()) continue;
            if (ln.startsWith("# ")) {
                if (r.name.isEmpty()) r.name = ln.substring(2).trim();
                continue;
            }
            String low = ln.replaceAll("^#+\\s*", "").replaceAll("[:*]+$", "").trim().toLowerCase(Locale.ROOT);
            if (low.equals("ingredients") || low.equals("zutaten")) { sec = 1; continue; }
            if (low.equals("steps") || low.equals("instructions") || low.equals("method") || low.equals("directions") || low.equals("zubereitung")) { sec = 2; continue; }
            if (ln.startsWith("## ")) { sec = 0; continue; }

            if (sec == 0) {
                if (low.startsWith("serves ") || low.startsWith("servings:")) { r.serves = parseInt(ln); continue; }
                if (low.startsWith("prep:") || low.startsWith("prep ")) { r.prepMin = parseInt(ln); continue; }
                if (low.startsWith("cook:") || low.startsWith("cook ")) { r.cookMin = parseInt(ln); continue; }
                if (low.startsWith("total:") || low.startsWith("total ")) { r.totalMin = parseInt(ln); continue; }
                if (r.name.isEmpty() && !ln.startsWith("-") && !ln.matches("^\\d+[.)]\\s+.*")) {
                    r.name = ln;
                    continue;
                }
            }

            if (sec == 1 || (sec == 0 && (ln.startsWith("- ") || ln.startsWith("* ") || ln.startsWith("\u2022 ")))) {
                String clean = ln.replaceFirst("^[-*\u2022]\\s+(?:\\[[ xX]\\]\\s+)?", "").trim();
                if (!clean.isEmpty()) r.ingredients.add(clean);
            } else if (sec == 2 || (sec == 0 && ln.matches("^\\d+[.)]\\s+.*"))) {
                String clean = ln.replaceFirst("^(?:\\d+[.)]|[-*\u2022])\\s+", "").trim();
                if (!clean.isEmpty()) r.steps.add(clean);
            } else if (!r.ingredients.isEmpty()) {
                r.steps.add(ln);
            } else {
                r.ingredients.add(ln);
            }
        }
        if (r.name.isEmpty()) r.name = fallbackName != null && !fallbackName.isEmpty() ? fallbackName : "Untitled Recipe";
        if (r.totalMin <= 0 && (r.prepMin > 0 || r.cookMin > 0)) r.totalMin = r.prepMin + r.cookMin;
        if (r.id.isEmpty()) r.id = Recipe.idOf(r.url != null && !r.url.isEmpty() ? r.url : "md:" + r.name.toLowerCase(Locale.ROOT));
        return r.ingredients.isEmpty() && r.steps.isEmpty() ? null : r;
    }

    private static int parseInt(String s) {
        if (s == null) return 0;
        Matcher m = Pattern.compile("\\d+").matcher(s);
        return m.find() ? Integer.parseInt(m.group()) : 0;
    }

    /** writes a Recipe to Vault.ROOT/Recipes/<slug>.md via Termux + obsync */
    static void saveToVault(Context c, Recipe r, final Vault.Done done) {
        if (r == null || !Vault.on(c)) { if (done != null) done.on("Obsidian vault not enabled"); return; }
        String rel = vaultRelPath(r);
        String full = Vault.ROOT + "/" + rel;
        String cmd = "mkdir -p " + Vault.q(Vault.ROOT + "/" + VAULT_SUBDIR)
                + " && printf '%s' " + Vault.q(toMarkdown(r)) + " > " + Vault.q(full)
                + " && (nohup ~/bin/obsync >/dev/null 2>&1 &)";
        try {
            Termux.run(c, cmd, new Termux.Result() { public void on(String out, String err, int exit, String e) {
                if (done != null) done.on(exit == 0 ? null : (e != null ? e : "exit " + exit));
            } });
        } catch (Throwable t) { if (done != null) done.on(t.getMessage()); }
    }

    /** pulls all *.md recipes from Vault.ROOT/Recipes/ into TN-HUD's local recipe store */
    static void pullFromVault(final Context c, final Runnable onDone) {
        if (!Vault.on(c)) { if (onDone != null) onDone.run(); return; }
        String dir = Vault.ROOT + "/" + VAULT_SUBDIR;
        String cmd = "[ -d " + Vault.q(dir) + " ] && for f in " + Vault.q(dir) + "/*.md; do [ -f \"$f\" ] || continue; echo " + Vault.q(DELIM) + "; basename \"$f\" .md; cat \"$f\"; echo; done";
        try {
            Termux.run(c, cmd, new Termux.Result() { public void on(String out, String err, int exit, String e) {
                int n = 0;
                if (out != null && out.contains(DELIM)) {
                    for (String chunk : out.split(DELIM)) {
                        String t = chunk.trim();
                        if (t.isEmpty()) continue;
                        int nl = t.indexOf('\n');
                        if (nl <= 0) continue;
                        String base = t.substring(0, nl).trim().replace('-', ' ');
                        Recipe r = fromText(t.substring(nl + 1), base);
                        if (r != null) { r.save(c); n++; }
                    }
                }
                if (onDone != null) onDone.run();
            } });
        } catch (Throwable ignored) { if (onDone != null) onDone.run(); }
    }

    // ---- On-the-fly imperial -> metric display normaliser (pure Java, testable)
    static final Pattern TEMP_F = Pattern.compile("(\\d{2,3})\\s*(?:\u00b0\\s*|deg(?:rees)?\\s*)?F\\b", Pattern.CASE_INSENSITIVE);
    static final Pattern IMP_UNIT = Pattern.compile("(?i)(\\d+(?:\\.\\d+|\\s+\\d+/\\d+|/\\d+)?)\\s*(cups?|oz|ounces?|lbs?|pounds?|tbsp|tablespoons?|tsp|teaspoons?)\\b");

    static String toMetric(String s) {
        if (s == null || s.isEmpty()) return s;
        StringBuffer sb1 = new StringBuffer();
        Matcher fm = TEMP_F.matcher(s);
        while (fm.find()) {
            int f = Integer.parseInt(fm.group(1));
            int c5 = Math.round(((f - 32) * 5f / 9f) / 5f) * 5;
            fm.appendReplacement(sb1, c5 + "\u00b0C");
        }
        fm.appendTail(sb1);
        StringBuffer sb2 = new StringBuffer();
        Matcher um = IMP_UNIT.matcher(sb1.toString());
        while (um.find()) {
            double v = Recipe.num(um.group(1));
            String u = um.group(2).toLowerCase(Locale.ROOT);
            String rep;
            if (u.startsWith("cup")) {
                int g = cupGrams(s.substring(Math.min(s.length(), um.end()), Math.min(s.length(), um.end() + 40)));
                rep = g > 0 ? Math.round(v * g) + " g" : Math.round(v * 240) + " ml";
            }
            else if (u.startsWith("oz") || u.startsWith("ounce")) rep = Math.round(v * 28.35) + " g";
            else if (u.startsWith("lb") || u.startsWith("pound")) rep = Math.round(v * 453.6) + " g";
            else if (u.startsWith("tbsp") || u.startsWith("tablespoon")) rep = Math.round(v * 15) + " ml";
            else rep = Math.round(v * 5) + " ml";
            um.appendReplacement(sb2, Matcher.quoteReplacement(rep));
        }
        um.appendTail(sb2);
        return fan(sb2.toString());
    }

    /** grams in a cup of the dry thing named at the start of rest ("flour, sifted"), 0 when it isn't one (a cup of milk is 240 ml) */
    static final String[][] CUP_G = {{"powdered sugar", "120"}, {"icing sugar", "120"}, {"puderzucker", "120"}, {"brown sugar", "213"}, {"sugar", "200"}, {"zucker", "200"},
            {"flour", "125"}, {"mehl", "125"}, {"butter", "227"}, {"rice", "185"}, {"reis", "185"}, {"oats", "90"}, {"haferflocken", "90"}, {"cocoa", "85"}, {"kakao", "85"},
            {"honey", "340"}, {"honig", "340"}, {"almonds", "95"}, {"mandeln", "95"}, {"parmesan", "100"}, {"walnuts", "100"}, {"nusse", "100"}, {"raisins", "150"}, {"rosinen", "150"}};

    static int cupGrams(String rest) {
        String r = rest.toLowerCase(Locale.ROOT).replace("\u00fc", "u").replace("\u00e4", "a").replace("\u00f6", "o").replaceFirst("^\\s*(?:of\\s+)?", "");
        for (String[] k : CUP_G) if (r.startsWith(k[0]) || r.startsWith("all-purpose " + k[0]) || r.startsWith("plain " + k[0]) || r.startsWith("granulated " + k[0])) return Integer.parseInt(k[1]);
        return 0;
    }

    static final Pattern TEMP_C = Pattern.compile("(\\d{3})\\s*\u00b0\\s*C\\b(?!\\s*(?:\\(|Umluft|fan))");

    /** an oven temperature in a step, when it isn't already given for a fan oven, gets the fan figure beside it: 200\u00b0C becomes 200\u00b0C (Umluft 180\u00b0C) */
    static String fan(String s) {
        if (s.toLowerCase(Locale.ROOT).matches("(?s).*(umluft|hei\u00dfluft|heissluft|fan|convection).*")) return s;
        Matcher m = TEMP_C.matcher(s);
        StringBuffer b = new StringBuffer();
        while (m.find()) {
            int c = Integer.parseInt(m.group(1));
            m.appendReplacement(b, c >= 160 && c <= 280 ? m.group(1) + "\u00b0C (Umluft " + (c - 20) + "\u00b0C)" : Matcher.quoteReplacement(m.group()));
        }
        m.appendTail(b);
        return b.toString();
    }

    /** counts {inPantry, totalIngredients} for a recipe against normalized pantry items */
    static int[] pantryMatch(Recipe r, ArrayList<String> pantryNorm) {
        if (r == null || r.ingredients.isEmpty()) return new int[]{0, 0};
        int have = 0;
        for (String ing : r.ingredients) {
            if (Pantry.have(Recipe.item(ing), pantryNorm)) have++;
        }
        return new int[]{have, r.ingredients.size()};
    }

    static ArrayList<String> pantryNorm(Context c) {
        ArrayList<String> out = new ArrayList<String>();
        for (String[] f : Pantry.items(c)) if (f.length > 0) out.add(Pantry.norm(f[0]));
        return out;
    }

    /** matches query against recipe name or ingredients */
    static boolean matches(Recipe r, String query, boolean quickOnly) {
        if (r == null) return false;
        int t = r.totalMin > 0 ? r.totalMin : r.prepMin + r.cookMin;
        if (quickOnly && (t <= 0 || t > 30)) return false;
        if (query == null || query.trim().isEmpty()) return true;
        String q = query.trim().toLowerCase(Locale.ROOT);
        if (r.name.toLowerCase(Locale.ROOT).contains(q)) return true;
        for (String ing : r.ingredients) if (ing.toLowerCase(Locale.ROOT).contains(q)) return true;
        return false;
    }

    static Recipe find(Context c, String query) {
        if (query == null || query.trim().isEmpty()) return null;
        for (Recipe r : Recipe.all(c)) if (matches(r, query, false)) return r;
        return null;
    }

    static String dockRecipe(Context c, String query) {
        if (query == null || query.trim().isEmpty()) {
            ArrayList<Recipe> all = Recipe.all(c);
            if (all.isEmpty()) return "No recipes saved yet. Share a link or paste text in Kitchen.";
            StringBuilder b = new StringBuilder("RECIPES (" + all.size() + ")\n");
            for (int i = 0; i < Math.min(8, all.size()); i++) {
                Recipe r = all.get(i);
                int t = r.totalMin > 0 ? r.totalMin : r.prepMin + r.cookMin;
                b.append("- ").append(r.name).append(t > 0 ? " (" + Recipe.dur(t) + ")" : "").append('\n');
            }
            return b.toString().trim();
        }
        Recipe r = find(c, query);
        if (r == null) return "No recipe matching: " + query;
        StringBuilder b = new StringBuilder(r.name.toUpperCase(Locale.getDefault()));
        int t = r.totalMin > 0 ? r.totalMin : r.prepMin + r.cookMin;
        if (t > 0) b.append("  \u00b7  ").append(Recipe.dur(t));
        if (r.serves > 0) b.append("  \u00b7  ").append(r.serves).append(" serves");
        b.append('\n');
        for (int i = 0; i < Math.min(12, r.ingredients.size()); i++) b.append("- ").append(r.ingredients.get(i)).append('\n');
        if (r.ingredients.size() > 12) b.append("+ ").append(r.ingredients.size() - 12).append(" more\n");
        return b.toString().trim();
    }

    static String dockCook(Context c, String query) {
        Recipe r = find(c, query);
        Intent in = new Intent(c, KitchenAct.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        if (r != null) in.putExtra("recipeId", r.id);
        c.startActivity(in);
        return r != null ? "Opening " + r.name + " in Kitchen." : "Opening Kitchen.";
    }
}
