package com.tokyonight.hud.live;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * What Ask's retrieval has learnt about this phone and this person (pure Java; Rag keeps it in the preferences as one string):
 *   source weights     a source whose snippets were in answers that turned out right is ranked up, one that was in wrong answers down
 *   word to source     "pharmacy" with the shopping list, "gig" with the calendar: counted each time they went together in a good answer
 *   expansions         words that stood out in a document that answered a question are tried with that question's words next time
 *                      ("pharmacy" finds the note that only says "Apotheke")
 *   the bar            how sure a match must be before it goes into an answer unasked: lower after good answers, higher after bad ones
 *   usefulness         per source: how often shown, right, wrong; a source that is rarely right is refreshed less often and an always right
 *                      one more often, and the number of snippets shown follows how high the right ones usually rank
 * Everything is bounded and decays, so old habits fade and the file stays small.
 */
final class RagLearn {
    static final int MAX_AFF = 500, MAX_EXP_TERMS = 200, EXP_PER = 5;

    final HashMap<String, Float> w = new HashMap<String, Float>();                 // source -> weight, 0.4 to 2
    final HashMap<String, Float> aff = new HashMap<String, Float>();               // "term\tsource" -> count
    final HashMap<String, LinkedHashMap<String, Float>> exp = new HashMap<String, LinkedHashMap<String, Float>>();
    final HashMap<String, int[]> use = new HashMap<String, int[]>();               // source -> {shown, right, wrong}
    float bar = 0.30f;                                                             // the confidence an unasked match needs
    int rankSum, rankN;                                                            // where in the list the right snippet was

    float weight(String src) { Float f = w.get(src); return f == null ? 1f : f; }

    float affinity(String term, String src) { Float f = aff.get(term + "\t" + src); return f == null ? 0 : f; }

    Map<String, Float> expansions(String term) {
        LinkedHashMap<String, Float> m = exp.get(term);
        return m == null ? java.util.Collections.<String, Float>emptyMap() : m;
    }

    int[] usage(String src) { int[] u = use.get(src); if (u == null) { u = new int[3]; use.put(src, u); } return u; }

    /** the snippets shown for a question: only counted, so the rate of right ones means something */
    void shown(java.util.Collection<String> sources) { for (String s : new java.util.HashSet<String>(sources)) usage(s)[0]++; }

    /**
     * the answer was right (or wrong). queryTerms: the question's stems. sources: where the snippets came from. rank: of the snippets shown, the position
     * (0 is first) of the one that mattered, -1 when not known. extra: per source, words that stood out in its snippet (used only for right answers).
     */
    void feedback(java.util.List<String> queryTerms, Map<String, java.util.List<String>> extra, int rank, boolean right) {
        for (Map.Entry<String, java.util.List<String>> e : extra.entrySet()) {
            String src = e.getKey();
            usage(src)[right ? 1 : 2]++;
            float cur = weight(src);
            w.put(src, clamp(cur + (right ? 0.06f * (2f - cur) : -0.08f * cur), 0.4f, 2f));      // moves less the nearer it is to a limit
            for (String t : queryTerms) {
                String k = t + "\t" + src;
                float a = affinity(t, src) + (right ? 1f : -1f);
                if (a <= 0) aff.remove(k); else aff.put(k, a);
            }
            if (right) for (String t : queryTerms) for (String x : e.getValue()) {
                if (x.equals(t) || queryTerms.contains(x)) continue;
                LinkedHashMap<String, Float> m = exp.get(t);
                if (m == null) { if (exp.size() >= MAX_EXP_TERMS) continue; m = new LinkedHashMap<String, Float>(); exp.put(t, m); }
                Float o = m.get(x);
                m.put(x, Math.min(1f, (o == null ? 0f : o) + 0.2f));
                while (m.size() > EXP_PER) {
                    String drop = null;
                    float lo = 9;
                    for (Map.Entry<String, Float> q : m.entrySet()) if (q.getValue() < lo) { lo = q.getValue(); drop = q.getKey(); }
                    m.remove(drop);
                }
            }
        }
        bar = clamp(bar + (right ? -0.015f : 0.04f), 0.18f, 0.6f);
        if (right && rank >= 0) { rankSum += Math.min(rank, 9); rankN++; if (rankN > 60) { rankSum = rankSum * 3 / 4; rankN = rankN * 3 / 4; } }
        decay();
    }


    private void decay() {
        if (aff.size() > MAX_AFF) {
            java.util.Iterator<Map.Entry<String, Float>> it = aff.entrySet().iterator();
            while (it.hasNext()) { Map.Entry<String, Float> e = it.next(); float v = e.getValue() * 0.8f; if (v < 0.5f) it.remove(); else e.setValue(v); }
        }
        for (java.util.Iterator<Map.Entry<String, LinkedHashMap<String, Float>>> it = exp.entrySet().iterator(); it.hasNext(); ) {
            LinkedHashMap<String, Float> m = it.next().getValue();
            if (exp.size() > MAX_EXP_TERMS / 2) for (java.util.Iterator<Map.Entry<String, Float>> j = m.entrySet().iterator(); j.hasNext(); ) {
                Map.Entry<String, Float> e = j.next();
                e.setValue(e.getValue() * 0.95f);
                if (e.getValue() < 0.15f) j.remove();
            }
            if (m.isEmpty()) it.remove();
        }
    }

    /** how many snippets to show: the number that has caught the right one so far (two to five); five until there is enough to go on */
    int k() {
        if (rankN < 8) return 5;
        double mean = rankSum / (double) rankN;
        return (int) Math.max(2, Math.min(5, Math.ceil(mean * 1.5) + 2));
    }

    /** a source's rebuild interval from the base one: rarely right (after 6 shows) four times slower, mostly right twice as often */
    long ttl(String src, long base) {
        int[] u = use.get(src);
        if (u == null || u[0] < 6) return base;
        double right = u[1] / (double) Math.max(1, u[1] + u[2]);
        double used = (u[1] + u[2]) / (double) u[0];
        if (used < 0.15 || right < 0.2) return base * 4;
        if (right > 0.6) return Math.max(base / 2, 30000L);
        return base;
    }

    static float clamp(float v, float lo, float hi) { return Math.max(lo, Math.min(hi, v)); }

    // ---------------------------------------------------------------------------- one string, for the preferences

    String save() {
        StringBuilder b = new StringBuilder();
        b.append("c\t").append(bar).append('\t').append(rankSum).append('\t').append(rankN).append('\n');
        for (Map.Entry<String, Float> e : w.entrySet()) b.append("w\t").append(e.getKey()).append('\t').append(e.getValue()).append('\n');
        for (Map.Entry<String, Float> e : aff.entrySet()) b.append("a\t").append(e.getKey()).append('\t').append(e.getValue()).append('\n');
        for (Map.Entry<String, LinkedHashMap<String, Float>> e : exp.entrySet()) for (Map.Entry<String, Float> x : e.getValue().entrySet()) b.append("e\t").append(e.getKey()).append('\t').append(x.getKey()).append('\t').append(x.getValue()).append('\n');
        for (Map.Entry<String, int[]> e : use.entrySet()) b.append("u\t").append(e.getKey()).append('\t').append(e.getValue()[0]).append('\t').append(e.getValue()[1]).append('\t').append(e.getValue()[2]).append('\n');
        return b.toString();
    }

    static RagLearn load(String s) {
        RagLearn L = new RagLearn();
        if (s == null) return L;
        for (String ln : s.split("\n")) {
            String[] f = ln.split("\t");
            try {
                if (f[0].equals("c") && f.length >= 4) { L.bar = clamp(Float.parseFloat(f[1]), 0.18f, 0.6f); L.rankSum = Integer.parseInt(f[2]); L.rankN = Integer.parseInt(f[3]); }
                else if (f[0].equals("w") && f.length >= 3) L.w.put(f[1], clamp(Float.parseFloat(f[2]), 0.4f, 2f));
                else if (f[0].equals("a") && f.length >= 4) L.aff.put(f[1] + "\t" + f[2], Float.parseFloat(f[3]));
                else if (f[0].equals("e") && f.length >= 4) {
                    LinkedHashMap<String, Float> m = L.exp.get(f[1]);
                    if (m == null) { m = new LinkedHashMap<String, Float>(); L.exp.put(f[1], m); }
                    m.put(f[2], Float.parseFloat(f[3]));
                }
                else if (f[0].equals("u") && f.length >= 5) L.use.put(f[1], new int[]{Integer.parseInt(f[2]), Integer.parseInt(f[3]), Integer.parseInt(f[4])});
            } catch (RuntimeException ignored) { }
        }
        return L;
    }
}
