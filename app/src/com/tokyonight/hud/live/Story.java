package com.tokyonight.hud.live;

import android.content.Context;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;

/**
 * Told as stories: the last day's notifications gathered by what they are about, across apps and people. Two are near when they share words
 * that are rare among the rest, the one who wrote, or the hour; the nearest are joined first, again and again (average linkage), so that every
 * step from all single to two lines is there to choose from. No model. steps, name and words are pure (StoryTest).
 */
final class Story {
    private Story() { }
    static final int MOST = 160;
    private static final HashSet<String> LOOSE = new HashSet<String>(java.util.Arrays.asList(("the an and or of to in on at is are was be will we you he she it they that this for with by from as our your my me have has had can not but if so do does did when what who how new more one all just now out up"
            + " der die das den dem ein eine einen und oder zu im in am an auf ist sind war mit bei von f\u00fcr es er sie ich du wir ihr nicht auch noch schon wie was wer wann dass hat haben kann message messages nachricht nachrichten photo foto").split(" ")));

    static ArrayList<String> words(String s) { ArrayList<String> r = new ArrayList<String>(); for (String w : s.toLowerCase(Locale.ROOT).split("[^\\p{L}\\p{N}:]+")) { if (w.length() < 3 || LOOSE.contains(w)) continue; r.add(w.length() > 4 && w.endsWith("s") ? w.substring(0, w.length() - 1) : w); } return r; }

    /** each step from single messages to two stories: a list of groups of indices. who, text, at (ms) of each */
    static ArrayList<List<int[]>> steps(String[] who, String[] text, long[] at) {
        int n = who.length; ArrayList<HashSet<String>> W = new ArrayList<HashSet<String>>(); HashMap<String, Integer> df = new HashMap<String, Integer>();
        for (int i = 0; i < n; i++) { HashSet<String> w = new HashSet<String>(words(who[i] + " " + text[i])); W.add(w); for (String x : w) { Integer k = df.get(x); df.put(x, k == null ? 1 : k + 1); } }
        double[] len = new double[n]; for (int i = 0; i < n; i++) { double s = 0; for (String x : W.get(i)) { double v = Math.log(1 + n / (double) df.get(x)); s += v * v; } len[i] = Math.sqrt(Math.max(1e-9, s)); }
        double[][] sim = new double[n][n]; for (int i = 0; i < n; i++) for (int j = 0; j < i; j++) { double s = 0; for (String x : W.get(i)) if (W.get(j).contains(x)) { double v = Math.log(1 + n / (double) df.get(x)); s += v * v; } sim[i][j] = sim[j][i] = s / (len[i] * len[j]) + (!who[i].isEmpty() && who[i].equalsIgnoreCase(who[j]) ? 0.25 : 0) + 0.12 * Math.exp(-Math.abs(at[i] - at[j]) / 3600000.0); }
        ArrayList<int[]> G = new ArrayList<int[]>(); boolean[] gone = new boolean[n]; for (int i = 0; i < n; i++) G.add(new int[]{i});
        ArrayList<List<int[]>> R = new ArrayList<List<int[]>>(); R.add(new ArrayList<int[]>(G)); int left = n;
        while (left > 2) {
            int a = -1, b = -1; double most = -1e9; for (int i = 0; i < n; i++) if (!gone[i]) for (int j = 0; j < i; j++) if (!gone[j]) { double s = sim[i][j] - 0.004 * (G.get(i).length + G.get(j).length); if (s > most) { most = s; a = j; b = i; } }
            int[] x = G.get(a), y = G.get(b), z = java.util.Arrays.copyOf(x, x.length + y.length); System.arraycopy(y, 0, z, x.length, y.length); for (int k = 0; k < n; k++) if (!gone[k] && k != a && k != b) sim[a][k] = sim[k][a] = (sim[a][k] * x.length + sim[b][k] * y.length) / z.length;
            G.set(a, z); gone[b] = true; left--; ArrayList<int[]> now = new ArrayList<int[]>(); for (int i = 0; i < n; i++) if (!gone[i]) now.add(G.get(i)); R.add(now);
        }
        return R;
    }
    /** the step to begin with: where the next join would put together what has little in common, by the share of messages in groups */
    static int start(List<List<int[]>> steps) {
        int n = steps.get(0).size(), b = 0; double most = -1; for (int s = 0; s < steps.size(); s++) { int in = 0, big = 0, g = 0; for (int[] x : steps.get(s)) if (x.length > 1) { in += x.length; big = Math.max(big, x.length); g++; } double v = in / (double) n - Math.max(0, big / (double) n - 0.3) * 1.5 - (g == 0 ? 1 : 0.6 / g); if (v > most) { most = v; b = s; } } return b;
    }
    /** what a group is about: the two words most of it shares and little else has, written as they stand there */
    static String name(int[] g, String[] who, String[] text) {
        final HashMap<String, Integer> in = new HashMap<String, Integer>(), all = new HashMap<String, Integer>(); for (int i = 0; i < who.length; i++) for (String w : new HashSet<String>(words(who[i] + " " + text[i]))) { Integer k = all.get(w); all.put(w, k == null ? 1 : k + 1); } for (int i : g) for (String w : new HashSet<String>(words(who[i] + " " + text[i]))) { Integer k = in.get(w); in.put(w, k == null ? 1 : k + 1); }
        ArrayList<String> L = new ArrayList<String>(); for (String w : in.keySet()) if (in.get(w) > 1 && !w.matches(".*\\d.*")) L.add(w); final int n = who.length;
        Collections.sort(L, new Comparator<String>() { public int compare(String a, String b) { int k = Double.compare(in.get(b) * Math.log(1 + n / (double) all.get(b)), in.get(a) * Math.log(1 + n / (double) all.get(a))); return k != 0 ? k : a.compareTo(b); } });
        if (L.isEmpty()) return g.length == 1 ? who[g[0]] : who[g[0]] + " and others"; StringBuilder b = new StringBuilder(); for (int k = 0; k < 2 && k < L.size(); k++) b.append(k == 0 ? "" : ", ").append(as(L.get(k), g, who, text)); return b.toString();
    }
    private static String as(String w, int[] g, String[] who, String[] text) { for (int i : g) for (String x : (who[i] + " " + text[i]).split("[^\\p{L}\\p{N}:]+")) if (x.toLowerCase(Locale.ROOT).startsWith(w) && x.length() <= w.length() + 1) return x; return w; }

    /** the last day's notifications, newest first: {time, app, who, text} */
    static ArrayList<String[]> day(Context c) { ArrayList<String[]> L = NoteLog.since(c, System.currentTimeMillis() - 86400000L); Collections.reverse(L); return L.size() > MOST ? new ArrayList<String[]>(L.subList(0, MOST)) : L; }
    static boolean asked(String l) { return l.trim().toLowerCase(Locale.ROOT).matches("(?:my |the |today'?s )?stories(?: (?:of )?today)?|tell me (?:the|my|today'?s) (?:stories|messages)|what (?:are|were) (?:my|the|all the) (?:messages|notifications) about\\??|what (?:is|was) going on(?: today)?\\??"); }
    static String say(Context c) {
        ArrayList<String[]> L = day(c); int n = L.size(); if (n < 3) return "Too little came in the last day to tell stories."; String[] who = new String[n], text = new String[n]; long[] at = new long[n]; for (int i = 0; i < n; i++) { who[i] = L.get(i)[2]; text[i] = L.get(i)[3]; at[i] = Long.parseLong(L.get(i)[0]); }
        ArrayList<List<int[]>> S = steps(who, text, at); ArrayList<int[]> G = new ArrayList<int[]>(S.get(start(S))); Collections.sort(G, new Comparator<int[]>() { public int compare(int[] a, int[] b) { return b.length - a.length; } }); StringBuilder b = new StringBuilder(n + " messages in the last day:"); int k = 0; for (int[] g : G) { if (g.length < 2 || ++k > 6) break; b.append('\n').append(name(g, who, text)).append(", ").append(g.length); }
        return k == 0 ? "Nothing that came in the last day belongs together." : b.append("\nSearch \"stories\" to open them.").toString();
    }
}
