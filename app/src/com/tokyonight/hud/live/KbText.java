package com.tokyonight.hud.live;

import java.util.HashMap;
import java.util.Locale;

/**
 * What the keyboard does to prose as it is typed (pure Java, tested): punctuation and small word fixes. Never applied in a password, e-mail, web
 * address, number or Termux field (the keyboard checks that first).
 *   double space      a second space after a word becomes ". " (the way Gboard does), not after punctuation or at the start of a line
 *   space before      a comma, full stop, colon, semicolon, question or exclamation mark typed right after the space a suggestion added takes the
 *                     space back: "see you ." becomes "see you."
 *   typographic       (setting kbTypo, off by default) straight double quotes become the language's: English “ ”, German and Polish „ “ ; three full
 *                     stops become …
 *   I and contractions  English: "i" is "I", "im" is "I'm", "dont" is "don't" and so on, when the word is finished
 *   umlauts           German typed on an English layout: "koennen" is "können", "Strasse" is "Straße", when the plain spelling is no word
 */
final class KbText {
    private KbText() { }

    /** delete this many characters before the cursor, then type ins */
    static final class Edit {
        final int del; final String ins;
        Edit(int del, String ins) { this.del = del; this.ins = ins; }
        @Override public String toString() { return del + ">" + ins; }
    }

    static boolean wordChar(char c) { return Character.isLetterOrDigit(c) || c == ')' || c == ']' || c == '\u201d' || c == '"' || c == '\'' || c == '\u2019' || c == '%' || c == '\u2026'; }

    /** what typing s does to the text before the cursor, or null for the plain thing */
    static Edit punct(String before, String s, int lang, boolean typo) {
        if (s == null || s.length() != 1) return null;
        char c = s.charAt(0);
        int n = before.length();
        if (c == ' ' && n >= 2 && before.charAt(n - 1) == ' ' && wordChar(before.charAt(n - 2)) && Character.isLetterOrDigit(lastNonQuote(before, n - 2))) {
            return new Edit(1, ". ");                                                  // double space
        }
        if (".,;:!?".indexOf(c) >= 0 && n >= 2 && before.charAt(n - 1) == ' ' && wordChar(before.charAt(n - 2))) {
            if (c == ':' && Character.isDigit(before.charAt(n - 2))) return null;       // "10 :" is not a sentence
            return new Edit(1, s);                                                     // the space a suggestion left comes back off
        }
        if (typo) {
            if (c == '"') {
                boolean open = n == 0 || " \t\n([{\u2014\u2013-".indexOf(before.charAt(n - 1)) >= 0 || before.charAt(n - 1) == '\u201e' || before.charAt(n - 1) == '\u201c' && lang == 0;
                String[] q = quotes(lang);
                return new Edit(0, open ? q[0] : q[1]);
            }
            if (c == '.' && n >= 2 && before.endsWith("..") && !before.endsWith("...") && !before.endsWith("\u2026.")) return new Edit(2, "\u2026");
        }
        return null;
    }

    private static char lastNonQuote(String t, int i) {
        while (i > 0 && (t.charAt(i) == '"' || t.charAt(i) == '\u201d' || t.charAt(i) == '\u201c' || t.charAt(i) == ')' || t.charAt(i) == ']')) i--;
        return t.charAt(i);
    }

    /** {opening, closing} double quotes for the language (0 English, 1 German, 2 Polish) */
    static String[] quotes(int lang) { return lang == 0 ? new String[]{"\u201c", "\u201d"} : lang == 1 ? new String[]{"\u201e", "\u201c"} : new String[]{"\u201e", "\u201d"}; }

    // ---------------------------------------------------------------------------- words

    static final HashMap<String, String> EN = new HashMap<String, String>();
    static {
        String[] p = {"dont", "don't", "doesnt", "doesn't", "didnt", "didn't", "cant", "can't", "wont", "won't", "isnt", "isn't", "arent", "aren't", "wasnt", "wasn't",
                "werent", "weren't", "hasnt", "hasn't", "havent", "haven't", "hadnt", "hadn't", "couldnt", "couldn't", "wouldnt", "wouldn't", "shouldnt", "shouldn't",
                "ive", "I've", "youre", "you're", "youve", "you've", "theyre", "they're", "theyve", "they've", "weve", "we've", "thats", "that's", "whats", "what's",
                "theres", "there's", "heres", "here's", "hes", "he's", "shes", "she's", "itll", "it'll", "youll", "you'll", "theyll", "they'll", "wouldve", "would've",
                "couldve", "could've", "shouldve", "should've", "i", "I", "i'm", "I'm", "i've", "I've", "i'll", "I'll", "i'd", "I'd", "teh", "the", "adn", "and", "taht", "that"};
        for (int i = 0; i + 1 < p.length; i += 2) EN.put(p[i], p[i + 1]);
    }

    /** the finished word as it should read, or null to leave it (English only; case kept: "Dont" becomes "Don't"; "im" is left, it is a German word) */
    static String fix(String word, int lang) {
        if (lang != 0 || word == null || word.isEmpty() || word.length() > 10) return null;
        String f = EN.get(word.toLowerCase(Locale.ROOT));
        if (f == null) return null;
        if (f.equals(word)) return null;
        if (!f.startsWith("I") && Character.isUpperCase(word.charAt(0))) f = Character.toUpperCase(f.charAt(0)) + f.substring(1);
        return f.equals(word) ? null : f;
    }

    /**
     * German typed with ae, oe, ue and ss for ä, ö, ü and ß: the word with those put back when the plain spelling is not a word and the new one is.
     * words: the German list (lower case); returns the commonest match, in the case of what was typed, or null.
     */
    static String umlaut(String word, java.util.Map<String, Integer> rank) {
        String w = word.toLowerCase(Locale.ROOT);
        if (w.length() < 4 || rank.containsKey(w) || !w.matches("[a-z]+")) return null;
        java.util.ArrayList<int[]> at = new java.util.ArrayList<int[]>();           // {position, kind 0 ae, 1 oe, 2 ue, 3 ss}
        for (int i = 0; i + 1 < w.length(); i++) {
            String p = w.substring(i, i + 2);
            int k = p.equals("ae") ? 0 : p.equals("oe") ? 1 : p.equals("ue") ? 2 : p.equals("ss") ? 3 : -1;
            if (k >= 0) { at.add(new int[]{i, k}); i++; }
        }
        if (at.isEmpty() || at.size() > 4) return null;
        String best = null; int bestRank = Integer.MAX_VALUE;
        for (int mask = 1; mask < (1 << at.size()); mask++) {
            StringBuilder b = new StringBuilder(); int pos = 0;
            for (int j = 0; j < at.size(); j++) {
                int[] a = at.get(j);
                b.append(w, pos, a[0]);
                if ((mask & (1 << j)) != 0) b.append(a[1] == 0 ? '\u00e4' : a[1] == 1 ? '\u00f6' : a[1] == 2 ? '\u00fc' : '\u00df'); else b.append(w, a[0], a[0] + 2);
                pos = a[0] + 2;
            }
            b.append(w.substring(pos));
            Integer r = rank.get(b.toString());
            if (r != null && r < bestRank) { bestRank = r; best = b.toString(); }
        }
        if (best == null) return null;
        return Character.isUpperCase(word.charAt(0)) ? Character.toUpperCase(best.charAt(0)) + best.substring(1) : best;
    }
}
