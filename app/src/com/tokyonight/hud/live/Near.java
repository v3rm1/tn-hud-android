package com.tokyonight.hud.live;

import java.util.ArrayList;
import java.util.List;

/**
 * The word a slip was meant to be. A slip costs by how easily it happens: the key next to the right one little, two letters swapped or one
 * typed twice a little more, a key from across the keyboard most. Against that stands how common a word is, in the lists or with you, and how
 * often it followed the word before. Pure (OwnTest).
 */
final class Near {
    private Near() { }
    private static final String[] EN = {"qwertyuiop", "asdfghjkl", "zxcvbnm"}, DE = {"qwertzuiop", "asdfghjkl", "yxcvbnm"}; private static final float[] IN = {0, 0.5f, 1.5f};

    /** a word it may have been: its place in the list (-1: not in it), how often you typed it, how often it followed the word before */
    static final class Word { final String w; int rank = -1, mine, after; Word(String w) { this.w = w; } }

    /** how far apart two keys lie, in keys; 9 when one isn't a letter key */
    static float apart(char a, char b, boolean german) {
        float[] p = key(a, german), q = key(b, german); return p == null || q == null ? 9 : (float) Math.hypot(p[0] - q[0], p[1] - q[1]);
    }
    private static float[] key(char c, boolean german) { String[] k = german ? DE : EN; for (int r = 0; r < 3; r++) { int i = k[r].indexOf(c); if (i >= 0) return new float[]{i + IN[r], r}; } return null; }

    /** what it costs to have typed a for b (both folded) */
    static double slip(String a, String b, boolean german) {
        int n = a.length(), m = b.length(); double[][] d = new double[n + 1][m + 1];
        for (int i = 1; i <= n; i++) d[i][0] = i; for (int j = 1; j <= m; j++) d[0][j] = j;
        for (int i = 1; i <= n; i++) for (int j = 1; j <= m; j++) {
            char x = a.charAt(i - 1), y = b.charAt(j - 1); double swap = x == y ? 0 : apart(x, y, german) < 1.3 ? 0.5 : 1.25;
            double extra = i > 1 && a.charAt(i - 2) == x ? 0.6 : 0.9, missing = j > 1 && b.charAt(j - 2) == y ? 0.6 : 0.85;       // one letter twice, or once where it stands twice
            double v = Math.min(d[i - 1][j - 1] + swap, Math.min(d[i - 1][j] + extra, d[i][j - 1] + missing));
            if (i > 1 && j > 1 && x == b.charAt(j - 2) && a.charAt(i - 2) == y && x != y) v = Math.min(v, d[i - 2][j - 2] + 0.65);
            d[i][j] = v;
        }
        return d[n][m];
    }
    static double score(String typed, Word w, boolean german) {
        double list = w.rank < 0 ? -6 : -0.55 * Math.log(1 + w.rank / 50.0), own = w.mine < 2 ? -6 : 0.6 * Math.log(1 + w.mine) - 1.2;
        return Math.max(list, own) + 0.9 * Math.log(1 + w.after) - 3.2 * slip(typed, Dict.fold(w.w), german);
    }
    /** the words, the likeliest first */
    static ArrayList<String> rank(final String typed, List<Word> L, final boolean german) {
        final java.util.HashMap<String, Double> s = new java.util.HashMap<String, Double>(); ArrayList<String> r = new ArrayList<String>();
        for (Word w : L) { s.put(w.w, score(typed, w, german)); r.add(w.w); }
        java.util.Collections.sort(r, new java.util.Comparator<String>() { public int compare(String a, String b) { int k = Double.compare(s.get(b), s.get(a)); return k != 0 ? k : a.compareTo(b); } });
        return r;
    }
}
