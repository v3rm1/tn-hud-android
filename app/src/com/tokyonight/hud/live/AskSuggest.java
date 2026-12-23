package com.tokyonight.hud.live;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Locale;

/**
 * The questions Ask offers before anything is typed: what you asked at about this hour, on this kind of day, lately. Pure
 * logic (no android classes): the log is one string, a line per question, "ms|question", newest last.
 */
final class AskSuggest {
    private AskSuggest() { }

    static final int MAX_LINES = 300;

    static final class Sug {
        final String q, why; final int count; final double score;
        Sug(String q, String why, int count, double score) { this.q = q; this.why = why; this.count = count; this.score = score; }
    }

    /** the question as a key: lower case, single spaces, no closing ? . ! */
    static String key(String q) {
        String s = q == null ? "" : q.trim().toLowerCase(Locale.ROOT).replaceAll("\\s+", " ");
        while (s.endsWith("?") || s.endsWith(".") || s.endsWith("!")) s = s.substring(0, s.length() - 1).trim();
        return s;
    }

    /** worth offering again: not a slash command, not empty, not a paragraph, not one of Ask's own hidden steps */
    static boolean keep(String q) {
        String k = key(q);
        return k.length() >= 3 && k.length() <= 80 && !k.startsWith("/") && !k.startsWith("web ") && k.indexOf('\n') < 0;
    }

    /** log with the question appended (a repeat inside ten seconds is one) and cut to the newest MAX_LINES */
    static String add(String log, String q, long now) {
        if (!keep(q)) return log == null ? "" : log;
        String L = log == null ? "" : log;
        String line = now + "|" + q.trim().replace('\n', ' ');
        int last = L.lastIndexOf('\n', L.length() - 2);
        String tail = L.isEmpty() ? "" : L.substring(last + 1).trim();
        int bar = tail.indexOf('|');
        if (bar > 0) {
            try { if (key(tail.substring(bar + 1)).equals(key(q)) && Math.abs(now - Long.parseLong(tail.substring(0, bar))) < 10000L) return L; } catch (NumberFormatException ignored) { }
        }
        L = L.isEmpty() || L.endsWith("\n") ? L + line + "\n" : L + "\n" + line + "\n";
        String[] ls = L.split("\n");
        if (ls.length > MAX_LINES) {
            StringBuilder b = new StringBuilder();
            for (int i = ls.length - MAX_LINES; i < ls.length; i++) b.append(ls[i]).append('\n');
            L = b.toString();
        }
        return L;
    }

    /** the n best questions for this moment; hidden: keys the user dismissed, one per line */
    static ArrayList<Sug> rank(String log, String hidden, long now, int n) {
        ArrayList<Sug> out = new ArrayList<Sug>();
        if (log == null || log.isEmpty() || n <= 0) return out;
        HashSet<String> off = new HashSet<String>();
        if (hidden != null) for (String h : hidden.split("\n")) if (!h.trim().isEmpty()) off.add(h.trim());
        Calendar nc = Calendar.getInstance(); nc.setTimeInMillis(now);
        int nh = nc.get(Calendar.HOUR_OF_DAY); boolean nwe = isWeekend(nc);
        HashMap<String, double[]> acc = new HashMap<String, double[]>();     // key -> {score, count, hour-matched count}
        HashMap<String, String> shown = new HashMap<String, String>();
        Calendar c = Calendar.getInstance();
        for (String ln : log.split("\n")) {
            int bar = ln.indexOf('|');
            if (bar <= 0) continue;
            long t; try { t = Long.parseLong(ln.substring(0, bar)); } catch (NumberFormatException e) { continue; }
            String q = ln.substring(bar + 1).trim(), k = key(q);
            if (!keep(q) || off.contains(k) || t > now) continue;
            c.setTimeInMillis(t);
            int d = Math.abs(c.get(Calendar.HOUR_OF_DAY) - nh); d = Math.min(d, 24 - d);
            double hm = d <= 1 ? 1 : d <= 3 ? 0.5 : 0.12, wk = isWeekend(c) == nwe ? 1 : 0.6;
            double age = (now - t) / 86400000.0, w = Math.exp(-age / 21.0);
            double[] a = acc.get(k); if (a == null) { a = new double[3]; acc.put(k, a); }
            a[0] += w * hm * wk; a[1] += 1; if (d <= 1) a[2] += 1;
            shown.put(k, q);                                                   // the newest wording
        }
        for (java.util.Map.Entry<String, double[]> e : acc.entrySet()) {
            double[] a = e.getValue();
            if (a[1] < 2 || a[0] < 0.8) continue;                              // asked at least twice, and not long ago or at another time
            String why = a[2] >= 2 ? "AROUND NOW \u00b7 " + (int) a[1] + "\u00d7" : "ASKED " + (int) a[1] + "\u00d7";
            out.add(new Sug(shown.get(e.getKey()), why, (int) a[1], a[0]));
        }
        Collections.sort(out, new Comparator<Sug>() { public int compare(Sug x, Sug y) { return Double.compare(y.score, x.score); } });
        while (out.size() > n) out.remove(out.size() - 1);
        return out;
    }

    private static boolean isWeekend(Calendar c) { int d = c.get(Calendar.DAY_OF_WEEK); return d == Calendar.SATURDAY || d == Calendar.SUNDAY; }

    /** hide a question: its key added to the dismissed lines */
    static String hide(String hidden, String q) {
        String k = key(q), h = hidden == null ? "" : hidden;
        for (String x : h.split("\n")) if (x.trim().equals(k)) return h;
        return h + k + "\n";
    }
}
