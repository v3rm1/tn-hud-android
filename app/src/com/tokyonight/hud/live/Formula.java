package com.tokyonight.hud.live;

import android.content.Context;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Sums over the phone's own figures, typed into the terminal: "cell at 22:00", "steps to 10000 / free", "next - now - way".
 * "margin = next - now - way" keeps one as a row, worked out again on every refresh; "margin =" takes it away. Values carry what
 * they are (a time, a span, percent, degrees), so a time less a time is a span and a time plus a time is refused. "x at 22:00"
 * is a forecast (the charge, the rain, the temperature then), "x to n" what is left to it. Everything but the last part is pure.
 */
final class Formula {
    private Formula() { }

    /** a value: v with its kind: n a number, t a time (ms), s a span (minutes), p percent, d degrees, r so many a minute */
    static final class Val {
        final double v;
        final char k;
        final boolean forecast;
        Val(double v, char k) { this(v, k, false); }
        Val(double v, char k, boolean f) { this.v = v; this.k = k; forecast = f; }
    }

    static final class Bad extends Exception { Bad(String m) { super(m); } }

    interface Env { Val get(String name) throws Bad; Val at(String name, long ms) throws Bad; long time(int h, int m); }

    static final List<String> NAMES = Arrays.asList("cell", "empty", "steps", "free", "next", "way", "leave", "now", "rain", "temp", "due", "events", "alarm", "sunrise", "sunset", "screen", "mem");

    // ---------------------------------------------------------------------------------------------- reading

    private static final class P {
        final String s; final Env e; int i; boolean compound, named;
        P(String s, Env e) { this.s = s; this.e = e; }
        void ws() { while (i < s.length() && s.charAt(i) == ' ') i++; }
        boolean eat(char c) { ws(); if (i < s.length() && s.charAt(i) == c) { i++; return true; } return false; }
        boolean word(String w) { ws(); if (!s.startsWith(w + " ", i)) return false; i += w.length() + 1; return true; }

        Val sum() throws Bad {
            Val a = product();
            for (;;) { if (eat('+')) { compound = true; a = add(a, product(), 1); } else if (eat('-') || eat('\u2212')) { compound = true; a = add(a, product(), -1); } else return a; }
        }

        Val product() throws Bad {
            Val a = post();
            for (;;) { if (eat('*') || eat('\u00d7')) { compound = true; a = times(a, post()); } else if (eat('/') || eat('\u00f7')) { compound = true; a = over(a, post()); } else return a; }
        }

        Val post() throws Bad {
            ws(); int from = i; Val a = prim(); String name = s.substring(from, i).trim();
            if (word("at")) {
                compound = true; Val t = prim();
                if (t.k != 't') throw new Bad("at wants a time, like 22:00");
                if (!NAMES.contains(name)) throw new Bad("only a figure can be asked at a time");
                return e.at(name, (long) t.v);
            }
            if (word("to")) { compound = true; Val g = prim(); return add(g.k == 'n' ? new Val(g.v, a.k) : g, a, -1); }
            return a;
        }

        Val prim() throws Bad {
            ws();
            if (eat('(')) { Val a = sum(); if (!eat(')')) throw new Bad("a bracket isn't closed"); return a; }
            if (eat('-') || eat('\u2212')) { Val a = prim(); if (a.k == 't') throw new Bad("a time can't be negative"); return new Val(-a.v, a.k, a.forecast); }
            int from = i;
            while (i < s.length() && Character.isDigit(s.charAt(i))) i++;
            if (i > from) {
                if (i < s.length() && s.charAt(i) == ':' && i + 2 < s.length() && Character.isDigit(s.charAt(i + 1)) && Character.isDigit(s.charAt(i + 2))) {
                    int h = Integer.parseInt(s.substring(from, i)), m = Integer.parseInt(s.substring(i + 1, i + 3)); i += 3;
                    if (h > 23 || m > 59) throw new Bad("no such time");
                    return new Val(e.time(h, m), 't');
                }
                if (i + 1 < s.length() && s.charAt(i) == '.' && Character.isDigit(s.charAt(i + 1))) { i++; while (i < s.length() && Character.isDigit(s.charAt(i))) i++; }
                double v = Double.parseDouble(s.substring(from, i));
                int u = i; if (u < s.length() && s.charAt(u) == ' ') u++;
                for (String[] x : new String[][]{
                    {"minutes", "1"}, {"min", "1"}, {"hours", "60"}, {"hour", "60"}, {"h", "60"}, {"m", "1"}
                }) if (s.startsWith(x[0], u) && (u + x[0].length() == s.length() || !Character.isLetter(s.charAt(u + x[0].length())))) {
                    i = u + x[0].length();
                    return new Val(v * Integer.parseInt(x[1]), 's');
                }
                if (eat('%')) return new Val(v, 'p');
                return new Val(v, 'n');
            }
            while (i < s.length() && Character.isLetter(s.charAt(i))) i++;
            String w = s.substring(from, i);
            if (w.isEmpty()) throw new Bad(i < s.length() ? "\u201c" + s.charAt(i) + "\u201d doesn't belong here" : "something is missing at the end");
            if (w.equals("min") || w.equals("max")) {
                if (!eat('(')) throw new Bad(w + " wants brackets: " + w + "(a, b)");
                Val a = sum(); if (!eat(',')) throw new Bad(w + " wants two values"); Val b = sum(); if (!eat(')')) throw new Bad("a bracket isn't closed");
                compound = true; b = as(b, a.k);
                return (w.equals("min") ? a.v <= b.v : a.v >= b.v) ? a : b;
            }
            if (!NAMES.contains(w)) throw new Bad("\u201c" + w + "\u201d isn't a figure; there are " + join());
            named = true;
            return e.get(w);
        }
    }

    static String join() { StringBuilder b = new StringBuilder(); for (String n : NAMES) b.append(b.length() > 0 ? ", " : "").append(n); return b.toString(); }

    static String kind(char k) { return k == 't' ? "a time" : k == 's' ? "a span" : k == 'p' ? "a percentage" : k == 'd' ? "degrees" : k == 'r' ? "a rate" : "a number"; }

    static Val as(Val b, char k) throws Bad {
        if (b.k == k) return b;
        if (b.k == 'n' && k != 't') return new Val(b.v, k, b.forecast);
        throw new Bad(kind(k) + " and " + kind(b.k) + " don't go together");
    }

    static Val add(Val a, Val b, int sign) throws Bad {
        boolean f = a.forecast || b.forecast;
        if (a.k == 't' && b.k == 't') { if (sign > 0) throw new Bad("two times don't add up; take one from the other"); return new Val((a.v - b.v) / 60000, 's', f); }
        if (a.k == 't') { Val s = as(b, 's'); return new Val(a.v + sign * s.v * 60000, 't', f); }
        if (b.k == 't') { if (sign > 0) { Val s = as(a, 's'); return new Val(b.v + s.v * 60000, 't', f); } throw new Bad("a time can't be taken from " + kind(a.k)); }
        if (a.k == 'n' && b.k != 'n') a = new Val(a.v, b.k, a.forecast);
        return new Val(a.v + sign * as(b, a.k).v, a.k, f);
    }

    static Val times(Val a, Val b) throws Bad {
        boolean f = a.forecast || b.forecast;
        if (a.k == 'n' && b.k != 't') return new Val(a.v * b.v, b.k, f);
        if (b.k == 'n' && a.k != 't') return new Val(a.v * b.v, a.k, f);
        if (a.k == 'r' && b.k == 's' || a.k == 's' && b.k == 'r') return new Val(a.v * b.v, 'n', f);
        throw new Bad(kind(a.k) + " times " + kind(b.k) + " says nothing");
    }

    static Val over(Val a, Val b) throws Bad {
        boolean f = a.forecast || b.forecast;
        if (b.v == 0) throw new Bad("divided by nothing");
        if (a.k == 't' || b.k == 't') throw new Bad("a time can't be divided");
        if (b.k == 'n') return new Val(a.v / b.v, a.k, f);
        if (a.k == b.k) return new Val(a.v / b.v, 'n', f);
        if (b.k == 's') return new Val(a.v / b.v, 'r', f);
        throw new Bad(kind(a.k) + " by " + kind(b.k) + " says nothing");
    }

    static Val eval(String src, Env e) throws Bad {
        P p = new P(src.trim().toLowerCase(Locale.ROOT).replace("?", ""), e);
        Val v = p.sum(); p.ws();
        if (p.i < p.s.length()) throw new Bad("\u201c" + p.s.substring(p.i) + "\u201d is left over");
        return v;
    }

    /** a line that is a sum over a figure ("cell at 22:00"), not a lone word the terminal knows itself nor a search */
    static boolean is(String src) {
        if (src == null || src.length() > 120) return false;
        P p = new P(src.trim().toLowerCase(Locale.ROOT), SHAPE);
        try { p.sum(); p.ws(); return p.i == p.s.length() && p.compound && p.named; } catch (Bad e) { return false; }
    }

    /** figures of the right kinds, to try a line's shape on */
    static final Env SHAPE = new Env() {
        public Val get(String n) {
            return new Val(n.equals("next") || n.equals("now") || n.equals("leave") || n.equals("alarm") || n.equals("sunrise") || n.equals("sunset") || n.equals("empty") ? 1e12 : 7, kindOf(n));
        }
        public Val at(String n, long ms) { return new Val(7, kindOf(n)); }
        public long time(int h, int m) { return (long) 1e12 + (h * 60 + m) * 60000L; }
    };

    static char kindOf(String n) {
        if (Arrays.asList("next", "now", "leave", "alarm", "sunrise", "sunset", "empty").contains(n)) return 't';
        if (n.equals("free") || n.equals("way") || n.equals("screen")) return 's';
        if (n.equals("cell") || n.equals("rain") || n.equals("mem")) return 'p';
        return n.equals("temp") ? 'd' : 'n';
    }

    static String say(Val x) {
        double v = x.v;
        if (x.k == 't') return Tomorrow.hm((long) v);
        if (x.k == 's') { long m = Math.round(Math.abs(v)); return (v < 0 && m > 0 ? "\u2212" : "") + Depart.span(m); }
        String n = Math.abs(v) >= 100 || v == Math.rint(v) ? String.format(Locale.UK, "%,d", Math.round(v)) : String.format(Locale.UK, "%.1f", v);
        n = n.replace('-', '\u2212');
        return x.k == 'p' ? n + " %" : x.k == 'd' ? n + "\u00b0" : x.k == 'r' ? n + " a minute" : n;
    }

    // ---------------------------------------------------------------------------------------------- the kept ones

    /** {name, formula} of "margin = next - now" (formula empty: take it away), or null */
    static String[] named(String line) {
        int i = line == null ? -1 : line.indexOf('=');
        if (i <= 0) return null;
        String n = line.substring(0, i).trim().toLowerCase(Locale.ROOT);
        return n.matches("[a-z\u00e4\u00f6\u00fc\u00df][a-z0-9\u00e4\u00f6\u00fc\u00df-]{0,15}") ? new String[]{n, line.substring(i + 1).trim()} : null;
    }

    static Map<String, String> kept(String pref) {
        Map<String, String> m = new LinkedHashMap<String, String>();
        for (String l : (pref == null ? "" : pref).split("\n")) { int i = l.indexOf('\t'); if (i > 0) m.put(l.substring(0, i), l.substring(i + 1)); }
        return m;
    }

    static String write(Map<String, String> m) {
        StringBuilder b = new StringBuilder();
        for (Map.Entry<String, String> e : m.entrySet()) b.append(e.getKey()).append('\t').append(e.getValue()).append('\n');
        return b.toString();
    }

    // ---------------------------------------------------------------------------------------------- on the phone

    static Env env(final Context c, final HudRenderer.Data d) {
        final long now = System.currentTimeMillis(), day = HomeData.dayStart();
        return new Env() {
            public long time(int h, int m) { return day + (h * 60 + m) * 60000L; }
            HomeData.Item next() throws Bad { for (HomeData.Item e : HomeData.events(c)) if (!e.allDay && e.at > now) return e; throw new Bad("no event left today"); }
            Val val(double v, String n) throws Bad { if (Double.isNaN(v) || v == -1) throw new Bad("no reading of " + n + " yet"); return new Val(v, kindOf(n), Sure.of(n) != Sure.MEASURED); }
            public Val get(String n) throws Bad {
                if (n.equals("now")) return new Val(now, 't');
                if (n.equals("next")) return new Val(next().at, 't');
                if (n.equals("events")) { int k = 0; for (HomeData.Item e : HomeData.events(c)) if (!e.allDay && e.at > now) k++; return new Val(k, 'n'); }
                if (n.equals("free")) {
                    ArrayList<HomeData.Item> ev = new ArrayList<HomeData.Item>(); for (HomeData.Item e : HomeData.events(c)) if (!e.allDay) ev.add(e);
                    long s = 0; for (long[] g : DayPlan.gaps(ev, now, day + 22 * 3600000L)) s += g[1] - g[0]; return new Val(s / 60000, 's');
                }
                if (n.equals("due")) return new Val(Tasks.open(c).size(), 'n');
                if (n.equals("way") || n.equals("leave")) {
                    Depart.In in = Depart.last;
                    if (in == null) throw new Bad("the way isn't known yet");
                    return n.equals("way") ? new Val(in.travel, 's', true) : new Val(next().at - (in.travel + 5) * 60000L, 't', true);
                }
                if (n.equals("alarm")) { long a = Moments.nextAlarm(c); if (a <= now) throw new Bad("no alarm is set"); return new Val(a, 't'); }
                if (n.equals("screen")) return new Val(Budget.screenMinToday(c), 's');
                if (n.equals("sunrise") || n.equals("sunset")) {
                    long[] s = Ops.sun(d);
                    if (s == null) throw new Bad("the sun's times aren't known yet");
                    return new Val(s[n.equals("sunrise") ? 0 : 1], 't');
                }
                if (d == null) throw new Bad("no readings yet");
                if (n.equals("cell")) return val(d.battery, n);
                if (n.equals("empty")) {
                    long e = d.charging ? -1 : HomeOne.emptyIn(c, d);
                    if (e <= 0) throw new Bad(d.charging ? "it is charging" : "the drain isn't known yet");
                    return new Val(now + e, 't', true);
                }
                if (n.equals("steps")) return val(d.steps, n);
                if (n.equals("mem")) return val(d.ramPct, n);
                return at(n, now);
            }
            public Val at(String n, long ms) throws Bad {
                if (n.equals("cell")) {
                    if (d == null || d.charging) throw new Bad("it is charging");
                    long e = HomeOne.emptyIn(c, d); if (e <= 0) throw new Bad("the drain isn't known yet");
                    return new Val(Sure.left(d.battery, Math.max(0, ms - now) / 3600000.0, e / 3600000.0), 'p', true);
                }
                int i = HomeOne.hourAt(d, ms);
                if (n.equals("temp") || n.equals("rain")) {
                    float[] a = d == null ? null : n.equals("temp") ? d.hrTemp : d.hrPop;
                    if (i < 0 || a == null || i >= a.length) throw new Bad("no forecast for then");
                    return new Val(Math.round(a[i]), kindOf(n), true);
                }
                throw new Bad(n + " can't be told ahead; cell, rain and temp can");
            }
        };
    }

    /** a typed line: a sum answered, one kept or taken away; null when it is none */
    static String line(Context c, String q) {
        String[] nm = named(q); String src = q.startsWith("=") ? q.substring(1).trim() : nm != null ? nm[1] : is(q) ? q : null;
        if (src == null) return null;
        Map<String, String> K = kept(Prefs.str(c, "fmRows", ""));
        if (nm != null && src.isEmpty()) {
            if (K.remove(nm[0]) == null) return "no row called " + nm[0];
            Prefs.of(c).edit().putString("fmRows", write(K)).apply(); return nm[0] + " is gone from the rows";
        }
        Val v = null; String bad = null;
        try { v = eval(src, env(c, HudBus.data)); } catch (Bad e) { bad = e.getMessage(); }
        if (nm == null) return v == null ? bad : say(v) + (v.forecast ? "  (a forecast)" : "") + "\n# keep it as a row: name = " + src;
        if (v == null && !shaped(src)) return bad;
        K.put(nm[0], src.toLowerCase(Locale.ROOT)); Prefs.of(c).edit().putString("fmRows", write(K)).apply();
        return nm[0] + ": " + (v == null ? bad + "; the row shows when there is something to say" : say(v)) + "\n# a row now; \"" + nm[0] + " =\" takes it away";
    }

    /** reads well, whatever the figures are now */
    static boolean shaped(String src) { try { eval(src, SHAPE); return true; } catch (Bad e) { return false; } }

    static ArrayList<HomeData.Row> rows(final Context c, HudRenderer.Data d) {
        ArrayList<HomeData.Row> R = new ArrayList<HomeData.Row>();
        Map<String, String> K = kept(Prefs.str(c, "fmRows", ""));
        if (K.isEmpty()) return R;
        Env e = env(c, d);
        for (final Map.Entry<String, String> x : K.entrySet()) try {
            Val v = eval(x.getValue(), e);
            HomeData.Row r = new HomeData.Row(x.getKey()); r.value = say(v); r.sure = v.forecast ? Sure.FORECAST : Sure.MEASURED; r.col = v.v < 0 ? HomeData.RED : HomeData.CYAN;
            r.detail.add(new Object[]{"= " + x.getValue(), null}); R.add(r);
        } catch (Bad b) { continue; }                                  // nothing to say now (no event left, charging)
        return R;
    }
}
