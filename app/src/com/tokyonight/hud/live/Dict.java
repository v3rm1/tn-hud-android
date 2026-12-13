package com.tokyonight.hud.live;

import android.content.Context;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;

/**
 * The keyboard's word lists: English, German and Polish, 30,000 words each in order of how common they are (assets dict/en.txt, de.txt, pl.txt, from
 * FrequencyWords by Herman Miller, CC BY-SA 4.0, filtered to words of letters). complete() gives the commonest words that start with what is typed, matched
 * without accents or case ("zolc" finds "zolc", "zolw" finds the tortoise "zolw" and "zolty"), correct() the nearest words by edit distance (one
 * change, a swap of two letters counting as one; two for words of seven letters or more) with the same first letter, commoner first. A scan in rank
 * order stops at the first few matches, so it is fast; nothing leaves the phone. Plain arithmetic (tested); load() reads the assets.
 */
final class Dict {
    final String[] w, f;
    final HashMap<String, Integer> rank = new HashMap<String, Integer>();

    Dict(List<String> words) {
        w = words.toArray(new String[0]);
        f = new String[w.length];
        for (int i = 0; i < w.length; i++) { f[i] = fold(w[i]); if (!rank.containsKey(w[i])) rank.put(w[i], i); }
    }

    /** lower case, accents off (ł to l, ß to ss, ø to o, æ to ae) */
    static String fold(String s) {
        String t = Normalizer.normalize(s.toLowerCase(Locale.ROOT), Normalizer.Form.NFD).replaceAll("\\p{M}+", "");
        return t.replace("ł", "l").replace("ß", "ss").replace("ø", "o").replace("æ", "ae").replace("đ", "d");
    }

    boolean has(String word) { return rank.containsKey(word.toLowerCase(Locale.ROOT)); }

    /** the commonest words that start with the prefix (accents and case ignored), not the prefix itself */
    ArrayList<String> complete(String prefix, int n) {
        ArrayList<String> out = new ArrayList<String>();
        if (prefix.isEmpty()) return out;
        String fp = fold(prefix), lp = prefix.toLowerCase(Locale.ROOT);
        for (int i = 0; i < w.length && out.size() < n; i++) if (f[i].startsWith(fp) && !w[i].equals(lp)) out.add(w[i]);
        return out;
    }

    /** Damerau-Levenshtein distance (a swap of neighbours is one change), or max + 1 once it must exceed max */
    static int distance(String a, String b, int max) {
        int n = a.length(), m = b.length();
        if (Math.abs(n - m) > max) return max + 1;
        int[][] d = new int[n + 1][m + 1];
        for (int i = 0; i <= n; i++) d[i][0] = i;
        for (int j = 0; j <= m; j++) d[0][j] = j;
        for (int i = 1; i <= n; i++) {
            int lo = max + 1;
            for (int j = 1; j <= m; j++) {
                int c = a.charAt(i - 1) == b.charAt(j - 1) ? 0 : 1;
                int v = Math.min(Math.min(d[i - 1][j] + 1, d[i][j - 1] + 1), d[i - 1][j - 1] + c);
                if (i > 1 && j > 1 && a.charAt(i - 1) == b.charAt(j - 2) && a.charAt(i - 2) == b.charAt(j - 1)) v = Math.min(v, d[i - 2][j - 2] + 1);
                d[i][j] = v; lo = Math.min(lo, v);
            }
            if (lo > max) return max + 1;
        }
        return d[n][m];
    }

    /** the nearest words to a typed one (not a word of the list itself), nearest first, the commoner first among equals; empty for a known word */
    ArrayList<String> correct(String word, int n) {
        ArrayList<String> out = new ArrayList<String>();
        String lw = word.toLowerCase(Locale.ROOT), fw = fold(word);
        if (fw.length() < 3 || has(lw)) return out;
        int max = fw.length() >= 7 ? 2 : 1;
        int[] best = new int[n]; java.util.Arrays.fill(best, 99);
        String[] pick = new String[n]; int got = 0;
        for (int i = 0; i < w.length; i++) {
            if (f[i].isEmpty() || f[i].charAt(0) != fw.charAt(0) || Math.abs(f[i].length() - fw.length()) > max) continue;
            int d = distance(fw, f[i], max);
            if (d > max) continue;
            // keep the n best by (distance, rank): the list is in rank order, so a later word only wins on a smaller distance
            int slot = -1;
            for (int s = 0; s < n; s++) if (pick[s] == null || d < best[s]) { slot = s; break; }
            if (slot < 0) continue;
            for (int s = n - 1; s > slot; s--) { best[s] = best[s - 1]; pick[s] = pick[s - 1]; }
            best[slot] = d; pick[slot] = w[i];
        }
        for (String p : pick) if (p != null) out.add(p);
        return out;
    }

    /** a suggestion in the case of what was typed: "He" gives "Hello", "HE" gives "HELLO" */
    static String cased(String w, String typed) {
        if (w.isEmpty() || typed.isEmpty()) return w;
        if (typed.length() > 1 && typed.equals(typed.toUpperCase(Locale.getDefault())) && !typed.equals(typed.toLowerCase(Locale.getDefault()))) return w.toUpperCase(Locale.getDefault());
        return Character.isUpperCase(typed.charAt(0)) ? Character.toUpperCase(w.charAt(0)) + w.substring(1) : w;
    }

    /** the last word of a line of text, past any spaces after it ("see you " gives "you"); "" when it ends in none */
    static String lastWord(String t) {
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("(\\p{L}[\\p{L}'\u2019-]*)\\s*$").matcher(t);
        return m.find() ? m.group(1) : "";
    }

    // ---------------------------------------------------------------- the assets

    static final String[] LANGS = {"en", "de", "pl"};
    static final Dict[] cache = new Dict[3];

    static synchronized Dict of(Context c, int lang) {
        lang = Math.max(0, Math.min(2, lang));
        if (cache[lang] != null) return cache[lang];
        ArrayList<String> L = new ArrayList<String>();
        try {
            java.io.BufferedReader r = new java.io.BufferedReader(new java.io.InputStreamReader(c.getAssets().open("dict/" + LANGS[lang] + ".txt"), "UTF-8"));
            try { for (String ln; (ln = r.readLine()) != null; ) if (!ln.isEmpty()) L.add(ln); } finally { r.close(); }
        } catch (Throwable ignored) { }
        cache[lang] = new Dict(L);
        return cache[lang];
    }
}
