package com.tokyonight.hud.live;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.regex.Pattern;

/**
 * Long text, short first: the sentences that carry a text, in its own words and order. A sentence weighs by how many others share its words,
 * and how much those weigh (TextRank); a date, a time, a sum or a request to you weighs extra, a greeting less. Nothing is rewritten and no
 * model is asked. Pure (GistTest).
 */
final class Gist {
    private Gist() { }
    static final int LONG = 6;                                      // sentences from which on a text is told short first
    private static final Pattern END = Pattern.compile("(?<=[.!?\u2026])[\"')\\]\u201d]*\\s+(?=[\\p{Lu}\\p{N}\"'(\u201e\u201c])|\\n+"), SHORT = Pattern.compile("(?:^|\\s)(?:Mr|Mrs|Ms|Dr|Prof|St|Str|Nr|No|z\\.B|u\\.a|ca|bzw|inkl|\\d{1,2}|\\p{Lu})\\.$"),
            FIGURE = Pattern.compile("\\d"), DAY = Pattern.compile("(?iu)\\b(?:monday|tuesday|wednesday|thursday|friday|saturday|sunday|today|tomorrow|tonight|deadline|montag|dienstag|mittwoch|donnerstag|freitag|samstag|sonntag|heute|morgen|frist)\\b"),
            YOU = Pattern.compile("(?iu)\\?$|\\b(?:please|could you|can you|you need to|must|bitte|m\u00fcssen|k\u00f6nnten sie|kannst du)\\b"), POLITE = Pattern.compile("(?iu)\\b(?:regards|hesitate|hope (?:you|this)|thank you|thanks|gr\u00fc\u00dfen?|sincerely|unsubscribe|danke|hoffe)\\b");

    static ArrayList<String> sentences(String s) {
        ArrayList<String> r = new ArrayList<String>(); String had = "";
        for (String x : END.split(s.trim())) { x = had + x.trim(); if (x.isEmpty()) continue; if (SHORT.matcher(x).find()) { had = x + " "; continue; } had = ""; r.add(x); }
        if (!had.isEmpty()) r.add(had.trim()); return r;
    }
    /** how much each sentence carries */
    static double[] weigh(List<String> S) {
        int n = S.size(); ArrayList<HashSet<String>> W = new ArrayList<HashSet<String>>(); for (String s : S) { HashSet<String> w = new HashSet<String>(); for (String x : Story.words(s)) w.add(x.length() > 6 ? x.substring(0, 6) : x); W.add(w); }
        double[][] m = new double[n][n]; double[] out = new double[n]; for (int i = 0; i < n; i++) for (int j = 0; j < n; j++) if (i != j) { int k = 0; for (String x : W.get(i)) if (W.get(j).contains(x)) k++; m[i][j] = k / (Math.log(2 + W.get(i).size()) + Math.log(2 + W.get(j).size())); out[i] += m[i][j]; }
        double[] r = new double[n]; java.util.Arrays.fill(r, 1.0 / Math.max(1, n)); for (int t = 0; t < 40; t++) { double[] q = new double[n]; for (int j = 0; j < n; j++) { double s = 0; for (int i = 0; i < n; i++) s += r[i] * (out[i] > 0 ? m[i][j] / out[i] : 1.0 / n); q[j] = 0.15 / n + 0.85 * s; } r = q; }
        for (int i = 0; i < n; i++) { String s = S.get(i); r[i] = r[i] * n + (FIGURE.matcher(s).find() ? 0.7 : 0) + (DAY.matcher(s).find() ? 0.3 : 0) + (YOU.matcher(s).find() ? 0.6 : 0) - (W.get(i).size() < 3 ? 0.8 : 0) - (POLITE.matcher(s).find() ? 0.8 : 0); }
        return r;
    }
    /** the ones to show: true for the `keep` that weigh most */
    static boolean[] pick(double[] w, int keep) { final double[] v = w; Integer[] o = new Integer[w.length]; for (int i = 0; i < o.length; i++) o[i] = i; java.util.Arrays.sort(o, new java.util.Comparator<Integer>() { public int compare(Integer a, Integer b) { int k = Double.compare(v[b], v[a]); return k != 0 ? k : a - b; } }); boolean[] r = new boolean[w.length]; for (int i = 0; i < keep && i < o.length; i++) r[o[i]] = true; return r; }
    /** how many to begin with: about a third, two at least */
    static int first(int n) { return Math.max(2, Math.min(6, Math.round(n * 0.3f))); }
    static String left(int n) { return n + (n == 1 ? " sentence" : " sentences") + " left out"; }
    /** the short version in one piece, " [3 sentences left out] " between; null when the text is short already */
    static String brief(String s) {
        ArrayList<String> S = sentences(s); if (S.size() < LONG) return null; boolean[] p = pick(weigh(S), first(S.size())); StringBuilder b = new StringBuilder(); int out = 0;
        for (int i = 0; i <= S.size(); i++) { if (i < S.size() && !p[i]) { out++; continue; } if (out > 0) { b.append(b.length() == 0 ? "" : " ").append('[').append(left(out)).append(']'); out = 0; } if (i < S.size()) b.append(b.length() == 0 ? "" : " ").append(S.get(i)); }
        return b.toString();
    }
}
