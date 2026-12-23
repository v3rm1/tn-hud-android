package com.tokyonight.hud.live;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Locale;
import java.util.Map;

/**
 * The keyboard's word choice (pure Java, tested). One score for every candidate word, so the three chips are the best three of everything rather
 * than your own words first and the lists after:
 *   your own use         log of how often you have typed it
 *   what came before     log of how often it followed the last word (twice as heavy), and the last two (three times): the same prefix
 *                        gives "meeting" after "team" and "meat" after "I eat"
 *   how common it is     from the word list's order, for the language being typed (other languages count less)
 *   a name               a word you wrote with a capital mid-sentence, or a contact's name, comes back with its capital
 * With nothing typed yet it gives the likely next words: the ones that followed the last two words, then the last one, then sentence starters.
 */
final class KbPredict {
    private KbPredict() { }

    static final String START = "^";

    /** a candidate word: where it came from decides its score */
    static final class Cand { String w; double score; }

    /**
     * personal: lower word -> times typed; bi: "prev\tword" -> count; tri: "prev2\tprev\tword" -> count; dict: {word, language index, rank} lists the
     * lists gave for the prefix; proper: lower -> the way it is written; suppressed: never offered. prev and prev2 are lower case or "" (the sentence
     * start is START). prefix may be empty (the next word).
     */
    static ArrayList<String> rank(String prefix, String prev, String prev2, Map<String, Integer> personal, Map<String, Integer> bi, Map<String, Integer> tri,
                                  java.util.List<Object[]> dict, Map<String, String> proper, java.util.Set<String> suppressed, int lang, int n) {
        String p = prefix.toLowerCase(Locale.ROOT), fp = Dict.fold(prefix);
        HashMap<String, Double> sc = new HashMap<String, Double>();
        if (!prefix.isEmpty()) for (Map.Entry<String, Integer> e : personal.entrySet()) {          // (with nothing typed only what followed the last words counts)
            String w = e.getKey();
            if (!(w.startsWith(p) || Dict.fold(w).startsWith(fp))) continue;
            if (w.equals(p) || e.getValue() < 1) continue;
            add(sc, w, 1.0 * Math.log(1 + e.getValue()));
        }
        if (!prev.isEmpty()) {
            String k1 = prev + "\t";
            for (Map.Entry<String, Integer> e : bi.entrySet()) {
                if (!e.getKey().startsWith(k1)) continue;
                String w = e.getKey().substring(k1.length());
                if (!prefix.isEmpty() && !(w.startsWith(p) || Dict.fold(w).startsWith(fp))) continue;
                if (w.equals(p) || (prefix.isEmpty() && e.getValue() < 2)) continue;
                add(sc, w, 2.0 * Math.log(1 + e.getValue()));
            }
            if (!prev2.isEmpty()) {
                String k2 = prev2 + "\t" + prev + "\t";
                for (Map.Entry<String, Integer> e : tri.entrySet()) {
                    if (!e.getKey().startsWith(k2)) continue;
                    String w = e.getKey().substring(k2.length());
                    if (!prefix.isEmpty() && !(w.startsWith(p) || Dict.fold(w).startsWith(fp))) continue;
                    if (w.equals(p)) continue;
                    add(sc, w, 3.0 * Math.log(1 + e.getValue()));
                }
            }
        }
        if (dict != null && !prefix.isEmpty()) for (Object[] d : dict) {
            String w = ((String) d[0]).toLowerCase(Locale.ROOT);
            if (w.equals(p)) continue;
            int lg = (Integer) d[1], rk = (Integer) d[2];
            add(sc, w, (lg == lang ? 1.6 : 0.9) / (1 + Math.log(1 + rk)) * 2.0);
        }
        ArrayList<Cand> L = new ArrayList<Cand>();
        for (Map.Entry<String, Double> e : sc.entrySet()) {
            if (suppressed != null && suppressed.contains(e.getKey())) continue;
            Cand c = new Cand(); c.w = e.getKey(); c.score = e.getValue(); L.add(c);
        }
        Collections.sort(L, new Comparator<Cand>() { public int compare(Cand a, Cand b) { int c = Double.compare(b.score, a.score); return c != 0 ? c : a.w.compareTo(b.w); } });
        ArrayList<String> out = new ArrayList<String>();
        for (Cand c : L) {
            if (out.size() >= n) break;
            String shown = proper != null && proper.containsKey(c.w) ? proper.get(c.w) : c.w;
            out.add(prefix.isEmpty() ? shown : Dict.cased(shown, prefix));
        }
        return out;
    }

    private static void add(HashMap<String, Double> m, String k, double v) { Double o = m.get(k); m.put(k, (o == null ? 0 : o) + v); }

    /** the key for a pair and a triple */
    static String pair(String prev, String w) { return prev + "\t" + w; }
    static String triple(String prev2, String prev, String w) { return prev2 + "\t" + prev + "\t" + w; }

    /** the table cut to its best `keep` entries when it has grown past `max`: the rare pairs go, and counts of the survivors are halved so new habits can overtake old ones */
    static void trim(Map<String, Integer> m, int max, int keep) {
        if (m.size() <= max) return;
        ArrayList<Map.Entry<String, Integer>> L = new ArrayList<Map.Entry<String, Integer>>(m.entrySet());
        Collections.sort(L, new Comparator<Map.Entry<String, Integer>>() { public int compare(Map.Entry<String, Integer> a, Map.Entry<String, Integer> b) { return b.getValue() - a.getValue(); } });
        HashMap<String, Integer> keepM = new HashMap<String, Integer>();
        for (int i = 0; i < keep && i < L.size(); i++) keepM.put(L.get(i).getKey(), Math.max(1, L.get(i).getValue() * 3 / 4));
        m.clear(); m.putAll(keepM);
    }

    /** the words of a text before the cursor, last two: {prev2, prev} lower case, with START where a sentence began */
    static String[] context(String before) {
        String t = before;
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("(\\p{L}[\\p{L}'\u2019-]*|[.!?\n])\\s*").matcher(t);
        ArrayList<String> toks = new ArrayList<String>();
        while (m.find()) toks.add(m.group(1));
        String prev = "", prev2 = "";
        int k = toks.size();
        if (k == 0) return new String[]{"", START};            // nothing before: the start of the text
        prev = tok(toks.get(k - 1));
        prev2 = prev.equals(START) ? "" : k >= 2 ? tok(toks.get(k - 2)) : START;
        return new String[]{prev2, prev};
    }

    private static String tok(String s) { return ".!?\n".contains(s) ? START : s.toLowerCase(Locale.ROOT); }

    static HashSet<String> set(String... a) { return new HashSet<String>(java.util.Arrays.asList(a)); }
}
