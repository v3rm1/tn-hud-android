package com.tokyonight.hud.live;

import android.content.Context;
import android.content.SharedPreferences;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.util.ArrayList;

/**
 * Fujifilm X-T50 Film Simulation Recipe Vault with two-way Markdown sync to Obsidian
 * (<vault>/Photography/Recipes.md). Ships with 4 curated starter X-T50 recipes.
 */
final class FilmRecipeVault {
    private FilmRecipeVault() { }

    static final class Recipe {
        String name, sim, grain, wb, dr, tone, color, notes;
        Recipe(String name, String sim, String grain, String wb, String dr, String tone, String color, String notes) {
            this.name = name; this.sim = sim; this.grain = grain; this.wb = wb;
            this.dr = dr; this.tone = tone; this.color = color; this.notes = notes;
        }
    }

    private static ArrayList<Recipe> defaults() {
        ArrayList<Recipe> L = new ArrayList<Recipe>();
        L.add(new Recipe("Kodak Portra 400", "Classic Chrome", "Weak / Small", "Daylight R+3 B-5", "DR400", "H-1.5 S-1.5", "Col +2 · Shp -2 · Clar 0", "Warm daylight portraits & street"));
        L.add(new Recipe("Classic Cuban Neg", "Classic Neg", "Strong / Large", "Auto R+4 B-5", "DR400", "H-2 S+1", "Col +4 · Shp 0 · Clar -4", "Punchy afternoon golden hour"));
        L.add(new Recipe("Heidelberg Acros", "Acros + R", "Weak / Small", "Auto 0/0", "DR200", "H+2 S+1.5", "Shp +1 · NR -4 · Clar +2", "High-contrast architecture & rain"));
        L.add(new Recipe("Pacific Blues", "Classic Chrome", "Strong / Small", "5800K R+2 B-4", "DR400", "H-0.5 S+1.5", "Col +2 · Chrome Strong", "Coastal & overcast blues"));
        return L;
    }

    static ArrayList<Recipe> load(Context c) {
        SharedPreferences sp = Prefs.of(c);
        String raw = sp.getString("xt50Recipes", "");
        if (raw.isEmpty()) {
            ArrayList<Recipe> d = defaults();
            save(c, d);
            return d;
        }
        ArrayList<Recipe> out = new ArrayList<Recipe>();
        for (String line : raw.split("\n")) {
            if (line.trim().isEmpty()) continue;
            String[] p = line.split("\t", -1);
            if (p.length >= 8) out.add(new Recipe(p[0], p[1], p[2], p[3], p[4], p[5], p[6], p[7]));
        }
        return out.isEmpty() ? defaults() : out;
    }

    static void save(Context c, ArrayList<Recipe> list) {
        StringBuilder sb = new StringBuilder();
        for (Recipe r : list) {
            if (sb.length() > 0) sb.append('\n');
            sb.append(clean(r.name)).append('\t').append(clean(r.sim)).append('\t').append(clean(r.grain)).append('\t')
              .append(clean(r.wb)).append('\t').append(clean(r.dr)).append('\t').append(clean(r.tone)).append('\t')
              .append(clean(r.color)).append('\t').append(clean(r.notes));
        }
        Prefs.of(c).edit().putString("xt50Recipes", sb.toString()).apply();
    }

    static String formatCopy(Recipe r) {
        return r.name + " (X-T50)\n"
                + "Film Sim: " + r.sim + "\n"
                + "Grain: " + r.grain + " | DR: " + r.dr + "\n"
                + "WB: " + r.wb + "\n"
                + "Tone: " + r.tone + " | " + r.color + "\n"
                + (r.notes.isEmpty() ? "" : "Notes: " + r.notes);
    }

    /** exports recipes to <Vault.ROOT>/Photography/Recipes.md and imports any new ## headings back */
    static String syncObsidian(Context c) {
        String vault = Vault.ROOT;
        try {
            File dir = new File(vault, "Photography");
            if (!dir.exists()) dir.mkdirs();
            File f = new File(dir, "Recipes.md");
            ArrayList<Recipe> list = load(c);
            int imported = 0;
            if (f.exists() && f.length() > 0) {
                byte[] buf = new byte[(int) Math.min(f.length(), 256_000)];
                FileInputStream in = new FileInputStream(f);
                int n = in.read(buf); in.close();
                String md = new String(buf, 0, Math.max(0, n), "UTF-8");
                for (String sec : md.split("\n## ")) {
                    if (!sec.contains("Film Sim:")) continue;
                    String[] lines = sec.split("\n");
                    String nm = lines[0].replace("## ", "").trim();
                    if (nm.isEmpty() || containsName(list, nm)) continue;
                    String sim = val(lines, "Film Sim:"), gr = val(lines, "Grain:"), wb = val(lines, "WB:"),
                           dr = val(lines, "DR:"), tn = val(lines, "Tone:"), cl = val(lines, "Color:"), nt = val(lines, "Notes:");
                    list.add(new Recipe(nm, sim, gr, wb, dr, tn, cl, nt));
                    imported++;
                }
                if (imported > 0) save(c, list);
            }
            StringBuilder md = new StringBuilder("# Fujifilm X-T50 Film Recipes\n\n");
            for (Recipe r : list) {
                md.append("## ").append(r.name).append("\n")
                  .append("- Film Sim: ").append(r.sim).append("\n")
                  .append("- Grain: ").append(r.grain).append("\n")
                  .append("- WB: ").append(r.wb).append("\n")
                  .append("- DR: ").append(r.dr).append("\n")
                  .append("- Tone: ").append(r.tone).append("\n")
                  .append("- Color: ").append(r.color).append("\n")
                  .append("- Notes: ").append(r.notes).append("\n\n");
            }
            FileOutputStream out = new FileOutputStream(f);
            out.write(md.toString().getBytes("UTF-8"));
            out.close();
            return "Synced " + list.size() + " recipes" + (imported > 0 ? " (+" + imported + " from Obsidian)" : "") + " to Photography/Recipes.md";
        } catch (Throwable t) {
            return "Obsidian sync failed: " + t.getMessage();
        }
    }

    private static boolean containsName(ArrayList<Recipe> list, String nm) {
        for (Recipe r : list) if (r.name.equalsIgnoreCase(nm)) return true;
        return false;
    }

    private static String val(String[] lines, String prefix) {
        for (String l : lines) {
            String t = l.replaceFirst("^-\\s*", "").trim();
            if (t.startsWith(prefix)) return t.substring(prefix.length()).trim();
        }
        return "";
    }

    private static String clean(String s) { return s == null ? "" : s.replace('\t', ' ').replace('\n', ' ').trim(); }
}
