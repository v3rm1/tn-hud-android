package com.tokyonight.hud.live;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Several ways to say a line, from full to bare: what stands in brackets goes first, then long words for short ones, then the last thing said
 * after a dot or comma, then where, with whom and what for, each time from the end. The fullest that fits is taken (Metro.brief), so a title ends
 * where a thought ends and not in three dots. A part that turns the meaning round ("not", "cancelled", "moved") is never dropped. For titles
 * and the launcher's own lines, not for what people wrote. Pure (BriefTest).
 */
final class Brief {
    private Brief() { }
    private static final String[][] SHORT = {{" minutes", " min"}, {" Minuten", " min"}, {" hours", " h"}, {" Stunden", " h"}, {" appointment", ""}, {" and ", " & "}, {" und ", " & "}, {" approximately ", " ~"}, {" about ", " ~"}};
    private static final Pattern BRACKET = Pattern.compile("\\s*[(\\[][^()\\[\\]]*[)\\]]"), LEAD = Pattern.compile("(?i)^(?:the|a|an|your|der|die|das) (?=\\S)"),
            TAIL = Pattern.compile("(?i)^(.*\\S) (?:with|at|in|for|from|on|by|to|about|via|near|mit|bei|im|am|f\u00fcr|von|aus|um|zum|zur|przy|dla|u) \\S.*$");
    static final Pattern TURNS = Pattern.compile("(?iu)\\b(?:not|no|never|without|cancel\\w*|moved|postponed|nicht|kein\\w*|nie|ohne|abgesagt|verschoben|entf\u00e4llt|bez|odwo\u0142an\\w*)\\b");
    private static final Pattern LOOSE = Pattern.compile("(?i)(?:[\\s,;:&+-]+(?:with|at|in|for|from|on|by|to|about|and|or|the|a|an|of|mit|bei|im|am|f\u00fcr|von|um|und|der|die|das)?)+$");

    /** all the ways, the fullest first */
    static ArrayList<String> ways(String s) {
        LinkedHashSet<String> r = new LinkedHashSet<String>(); String t = s.trim(); r.add(s);
        String b = BRACKET.matcher(t).replaceAll(""); if (!b.trim().isEmpty() && keeps(t, b)) t = b.trim(); r.add(t);
        String q = " " + t; for (String[] w : SHORT) if (q.length() - w[0].length() > 3) q = q.replace(w[0], w[1]); q = q.trim(); if (keeps(t, q)) t = q; r.add(t);
        for (int cut; (cut = Math.max(t.lastIndexOf(" \u00b7 "), Math.max(t.lastIndexOf(", "), t.lastIndexOf("; ")))) > 0; ) { String c = t.substring(0, cut).trim(); if (!keeps(t, c)) break; r.add(t = c); }
        for (int i = 0; i < 6; i++) { Matcher m = TAIL.matcher(t); if (!m.matches()) break; String c = m.group(1).trim(); if (c.length() < 3 || !keeps(t, c)) break; r.add(t = c); }
        String l = LEAD.matcher(t).replaceFirst(""); r.add(l);
        return new ArrayList<String>(r);
    }
    /** nothing that turns the meaning is lost */
    private static boolean keeps(String from, String to) { return count(from) == count(to); }
    private static int count(String s) { Matcher m = TURNS.matcher(s); int n = 0; while (m.find()) n++; return n; }

    interface Wide { float of(String s); }
    /** the fullest that fits, else as many whole words of the barest as do, two fifths of it at least; null: neither */
    static String fit(String s, float max, Wide w) {
        ArrayList<String> L = ways(s); for (String x : L) if (w.of(x) <= max) return x;
        String t = L.get(L.size() - 1); int n = t.length();
        for (int cut = t.lastIndexOf(' '); cut > 0; cut = t.lastIndexOf(' ', cut - 1)) { String x = LOOSE.matcher(t.substring(0, cut)).replaceFirst(""); if (x.length() * 5 < n * 2 || !keeps(t, x)) return null; if (w.of(x) <= max) return x; }
        return null;
    }
}
