package com.tokyonight.hud.live;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

/**
 * The search half of Ask's retrieval over what is on the phone (pure Java, no Android, so the tests run it): documents from every source
 * (tasks, notes, calendar, notifications, the vault, the music library ...) are tokenised (lower case, accents and umlauts folded, English
 * and German endings trimmed, stop words dropped), ranked with BM25 (a title counts double), then scaled by what has been learnt
 * (RagLearn: how useful each source has been, which words belong with which source, words that mean the same thing) and by recency, and
 * thinned so near copies of one another don't fill the prompt. The Android side (Rag) fills it and decides what to show the model.
 */
final class RagIndex {
    static final double K1 = 1.2, B = 0.75;

    static final class Doc {
        final String src, id, title, text; final long when;      // when: ms the thing happened or is due, 0 for none
        int len; HashMap<String, Integer> tf = new HashMap<String, Integer>();
        Doc(String src, String id, String title, String text, long when) {
            this.src = src;
            this.id = id;
            this.title = title == null ? "" : title;
            this.text = text == null ? "" : text;
            this.when = when;
        }
    }

    static final class Hit { Doc doc; double score, conf; }

    final ArrayList<Doc> docs = new ArrayList<Doc>();
    final HashMap<String, ArrayList<int[]>> post = new HashMap<String, ArrayList<int[]>>();   // term -> {doc, tf}
    double avg = 1;

    // ---------------------------------------------------------------------------- words

    static final HashSet<String> STOP = new HashSet<String>(java.util.Arrays.asList(
            "the", "and", "for", "are", "was", "were", "what", "when", "where", "which", "who", "how", "did", "does", "do", "has", "have", "had", "about", "with", "from",
            "that", "this", "these", "those", "there", "their", "them", "then", "than", "into", "onto", "over", "under", "your", "you", "mine", "any", "all", "can", "could",
            "would", "should", "will", "just", "not", "but", "its", "his", "her", "she", "him", "our", "out", "off", "too", "very", "tell", "show", "find", "give", "get", "got",
            "please", "ask", "my", "me", "is", "of", "in", "on", "to", "an", "at", "by", "it", "be", "or", "as", "if", "so", "no", "we", "up", "us", "am", "why", "ghost", "last", "next", "today", "now", "much", "many", "some", "more", "most", "been", "being", "again", "also", "ever", "still", "need", "want",
            "der", "die", "das", "den", "dem", "des", "ein", "eine", "einen", "einem", "einer", "und", "oder", "aber", "nicht", "mit", "von", "vom", "zum", "zur", "fur", "auf",
            "aus", "bei", "nach", "ist", "sind", "war", "hat", "habe", "haben", "wie", "was", "wer", "wann", "wo", "mein", "meine", "meinen", "dein", "ich", "mich", "mir", "wir",
            "sie", "wird", "wurde", "kann", "auch", "noch", "schon", "nur", "dass", "sich", "als", "wenn", "dann", "mal", "gibt"));

    static String fold(String s) {
        String t = s.toLowerCase(Locale.ROOT).replace("\u00df", "ss");
        t = Normalizer.normalize(t, Normalizer.Form.NFD).replaceAll("\\p{M}+", "");
        return t;
    }

    /** one word to its stem: a light trim of English and German endings (not a full stemmer; enough that "walks", "walking" and "walked" meet) */
    static String stem(String w) {
        int n = w.length();
        if (n <= 4 || Character.isDigit(w.charAt(0))) return w;
        if (w.endsWith("ies") && n > 5) return w.substring(0, n - 3) + "y";
        if (w.endsWith("ing") && n > 5) { String s = w.substring(0, n - 3); return undouble(s); }
        if (w.endsWith("ed") && n > 4) { String s = w.substring(0, n - 2); return undouble(s); }
        if ((w.endsWith("ern") && n > 5) || (w.endsWith("ung") && n > 6)) return w.substring(0, n - 3);
        if (w.endsWith("en") && n > 5) return w.substring(0, n - 2);
        if (w.endsWith("er") && n > 5) return w.substring(0, n - 2);
        if (w.endsWith("es") && n > 4) return w.substring(0, n - 2);
        if (w.endsWith("ss") || w.endsWith("us") || w.endsWith("is")) return w;
        if (w.endsWith("s") || w.endsWith("e") || w.endsWith("n")) return w.substring(0, n - 1);
        return w;
    }

    private static String undouble(String s) {
        int n = s.length();
        return n > 3 && s.charAt(n - 1) == s.charAt(n - 2) && "bdgklmnprstz".indexOf(s.charAt(n - 1)) >= 0 ? s.substring(0, n - 1) : s;
    }

    /** the searchable stems of a text, in order, repeats kept */
    static ArrayList<String> tokens(String text) {
        ArrayList<String> out = new ArrayList<String>();
        if (text == null) return out;
        for (String w : fold(text).split("[^a-z0-9]+")) {
            if (w.isEmpty()) continue;
            if (w.length() < 2 && !Character.isDigit(w.charAt(0))) continue;
            if (STOP.contains(w)) continue;
            out.add(stem(w));
        }
        return out;
    }

    // ---------------------------------------------------------------------------- index

    void add(Doc d) {
        ArrayList<String> tt = tokens(d.title), tx = tokens(d.text);
        for (String t : tt) bump(d.tf, t, 2);                        // the title counts double
        for (String t : tx) bump(d.tf, t, 1);
        d.len = 0; for (int v : d.tf.values()) d.len += v;
        if (d.len == 0) return;
        int at = docs.size();
        docs.add(d);
        for (Map.Entry<String, Integer> e : d.tf.entrySet()) {
            ArrayList<int[]> p = post.get(e.getKey());
            if (p == null) { p = new ArrayList<int[]>(); post.put(e.getKey(), p); }
            p.add(new int[]{at, e.getValue()});
        }
        avg = (avg * (docs.size() - 1) + d.len) / docs.size();
    }

    private static void bump(HashMap<String, Integer> m, String k, int by) { Integer v = m.get(k); m.put(k, (v == null ? 0 : v) + by); }

    int size() { return docs.size(); }

    double idf(String term) {
        ArrayList<int[]> p = post.get(term);
        int df = p == null ? 0 : p.size();
        return Math.log(1 + (docs.size() - df + 0.5) / (df + 0.5));
    }

    // ---------------------------------------------------------------------------- search

    /**
     * the best k documents for a question. learn may be null. Each hit's conf is its score as a share of the best a document could score for these
     * words (1 = every word of the question, rare ones weighted up, found in a short document), so one threshold works for short and long questions.
     */
    ArrayList<Hit> search(String query, int k, RagLearn learn, long now) {
        ArrayList<String> qt = new ArrayList<String>();
        for (String t : tokens(query)) if (!qt.contains(t)) qt.add(t);
        LinkedHashMap<String, Double> w = new LinkedHashMap<String, Double>();      // term -> weight in the query
        for (String t : qt) w.put(t, 1.0);
        if (learn != null) for (String t : qt) for (Map.Entry<String, Float> e : learn.expansions(t).entrySet()) if (!w.containsKey(e.getKey())) w.put(e.getKey(), 0.4 * e.getValue());
        ArrayList<Hit> hits = new ArrayList<Hit>();
        if (w.isEmpty() || docs.isEmpty()) return hits;
        HashMap<Integer, Double> sc = new HashMap<Integer, Double>();
        HashMap<Integer, Integer> cov = new HashMap<Integer, Integer>();           // how many of the question's own words a document has
        for (Map.Entry<String, Double> qe : w.entrySet()) {
            ArrayList<int[]> p = post.get(qe.getKey());
            if (p == null) continue;
            double idf = idf(qe.getKey());
            for (int[] x : p) {
                Doc d = docs.get(x[0]);
                double f = x[1], s = qe.getValue() * idf * f * (K1 + 1) / (f + K1 * (1 - B + B * d.len / avg));
                Double o = sc.get(x[0]); sc.put(x[0], (o == null ? 0 : o) + s);
                if (qt.contains(qe.getKey())) { Integer cv = cov.get(x[0]); cov.put(x[0], (cv == null ? 0 : cv) + 1); }
            }
        }
        double ceil = 0;
        for (Map.Entry<String, Double> qe : w.entrySet()) ceil += qe.getValue() * idf(qe.getKey()) * (K1 + 1) * 0.75;   // tf 4 in an average document; a word nothing has still counts, so half a match is half sure
        if (ceil <= 0 || sc.isEmpty()) return hits;
        for (Map.Entry<Integer, Double> e : sc.entrySet()) {
            Doc d = docs.get(e.getKey());
            double s = e.getValue();
            Integer cv = cov.get(e.getKey());
            double conf = Math.min(1, s / ceil) * (qt.isEmpty() ? 1 : (cv == null ? 0 : cv) / (double) qt.size());   // a document with half the words is half as sure
            double m = 1;
            if (learn != null) {
                m *= learn.weight(d.src);
                double aff = 0; for (String t : qt) aff += learn.affinity(t, d.src);
                m *= 1 + Math.min(0.5, 0.12 * Math.log(1 + aff));
            }
            m *= recency(d.when, now);
            Hit h = new Hit(); h.doc = d; h.score = s * m; h.conf = conf;
            hits.add(h);
        }
        Collections.sort(hits, new Comparator<Hit>() { public int compare(Hit a, Hit b) { return Double.compare(b.score, a.score); } });
        return thin(hits, k);
    }

    /** a mild lift for what is recent or soon: up to +25 % within a month either way, nothing for the undated */
    static double recency(long when, long now) {
        if (when <= 0) return 1;
        double days = Math.abs(now - when) / 86400000.0;
        return 1 + 0.25 * Math.exp(-days / 30.0);
    }

    /** the first k that aren't near copies of one already taken (same source and title, or 80 % of the same words) */
    private ArrayList<Hit> thin(ArrayList<Hit> sorted, int k) {
        ArrayList<Hit> out = new ArrayList<Hit>();
        for (Hit h : sorted) {
            if (out.size() >= k) break;
            boolean dup = false;
            for (Hit o : out) {
                if (o.doc.src.equals(h.doc.src) && !h.doc.title.isEmpty() && o.doc.title.equals(h.doc.title)) { dup = true; break; }
                if (jaccard(o.doc, h.doc) > 0.8) { dup = true; break; }
            }
            if (!dup) out.add(h);
        }
        return out;
    }

    private static double jaccard(Doc a, Doc b) {
        int inter = 0;
        for (String t : a.tf.keySet()) if (b.tf.containsKey(t)) inter++;
        int uni = a.tf.size() + b.tf.size() - inter;
        return uni == 0 ? 0 : inter / (double) uni;
    }

    /** the words that set a document apart (highest idf first), for learning synonyms from an answer that was right */
    ArrayList<String> distinctive(Doc d, int n) {
        ArrayList<String> L = new ArrayList<String>(d.tf.keySet());
        final HashMap<String, Double> id = new HashMap<String, Double>();
        for (String t : L) id.put(t, idf(t));
        Collections.sort(L, new Comparator<String>() { public int compare(String a, String b) { return Double.compare(id.get(b), id.get(a)); } });
        return new ArrayList<String>(L.subList(0, Math.min(n, L.size())));
    }
}
