package com.tokyonight.hud.live;

import android.content.Context;

import java.util.ArrayList;
import java.util.HashMap;

/**
 * Drag it up, once: a figure put above or below another says what matters to you here. Each figure has its reasons (it is urgent, it is
 * about people, about money ...); the weights of the reasons shift just enough for your order to hold, and the others follow by the same
 * weights. What the reasons alone don't explain stays with that one figure. Each place has its own; pref lnZ_order. HomeViews.rank adds more()
 * to a figure's score, Bid weighs the day's rows by the same reasons. reasons, learn, say and list are pure (OrderTest).
 */
final class Order {
    private Order() { }
    static final int NOW = 0, PEOPLE = 1, MONEY = 2, DUE = 3, WAY = 4, PHONE = 5, BODY = 6, N = 7; static final double GAP = 0.04, MOST = 1.2;
    static final String[] NAME = {"urgent things", "people", "money", "due things", "getting around", "phone", "body"};
    private static final String[] IS = {null, "chat|call|birthday|who|inbox|waiting|gift|answer", "spen|bill|bank|money|return|budget|shop", "due|task|bin|bill|deadline|parcel|return", "leave|depart|rain|wx|wind|wear|commute|trip|way|train|stop|knock|odds|spare|delay|flight", "cell|mem|storage|net|sec|device|lasts|battery|signal|log|update|apps", "step|sleep|hike|walk|water|screen|bedtime|run|pace|focus"};

    /** how much each reason holds for a figure, by its key and how it stands */
    static double[] reasons(String key, boolean alert, float score) { double[] r = new double[N]; r[NOW] = alert ? 1 : score >= 0.5f ? 0.6 : 0; String k = key.toLowerCase(java.util.Locale.ROOT); for (int i = 1; i < N; i++) for (String w : IS[i].split("\\|")) if (k.contains(w)) r[i] = 1; return r; }
    /** what one place has learnt */
    static final class W { final double[] w = new double[N]; final HashMap<String, Double> own = new HashMap<String, Double>(); }
    static double more(W w, String key, double[] f) { double s = 0; for (int i = 0; i < N; i++) s += w.w[i] * f[i]; Double o = w.own.get(key); return s + (o == null ? 0 : o); }

    /** figure i shall stand between above and below (-1: none). base: the scores without what is learnt; returns true when the reasons explain it */
    static boolean learn(W w, String[] key, double[] base, double[][] f, int i, int above, int below) {
        double[] was = w.w.clone();
        for (int t = 0; t < 300; t++) {
            boolean ok = true; if (below >= 0) ok &= step(w, key, base, f, i, below); if (above >= 0) ok &= step(w, key, base, f, above, i); if (ok) return true;
            for (int k = 0; k < N; k++) w.w[k] += 0.004 * (was[k] - w.w[k]);
        }
        double s = base[i] + more(w, key[i], f[i]), up = above < 0 ? 1e9 : base[above] + more(w, key[above], f[above]), lo = below < 0 ? -1e9 : base[below] + more(w, key[below], f[below]), to = above < 0 ? lo + 2 * GAP : below < 0 ? up - 2 * GAP : (up + lo) / 2;
        Double o = w.own.get(key[i]); w.own.put(key[i], (o == null ? 0 : o) + to - s); return false;
    }
    private static boolean step(W w, String[] key, double[] base, double[][] f, int a, int b) {
        double m = base[a] + more(w, key[a], f[a]) - base[b] - more(w, key[b], f[b]); if (m >= GAP) return true; double q = 0; for (int k = 0; k < N; k++) q += (f[a][k] - f[b][k]) * (f[a][k] - f[b][k]); if (q == 0) return false;
        for (int k = 0; k < N; k++) w.w[k] = Math.max(-MOST, Math.min(MOST, w.w[k] + 0.35 * (1.5 * GAP - m) * (f[a][k] - f[b][k]) / q)); return false;
    }
    /** "here: more people, less phone" */
    static String say(double[] was, double[] now) {
        int up = -1, down = -1; for (int k = 0; k < N; k++) { double d = now[k] - was[k]; if (d > 0.03 && (up < 0 || d > now[up] - was[up])) up = k; if (d < -0.03 && (down < 0 || d < now[down] - was[down])) down = k; }
        return up < 0 && down < 0 ? null : "here: " + (up < 0 ? "" : "more " + NAME[up]) + (up >= 0 && down >= 0 ? ", " : "") + (down < 0 ? "" : "less " + NAME[down]);
    }
    static HashMap<String, W> list(String s) {
        HashMap<String, W> m = new HashMap<String, W>();
        for (String l : s.split("\n")) { String[] f = l.split("\t"); if (f.length != 3) continue; W w = m.get(f[0]); if (w == null) m.put(f[0], w = new W()); if (f[1].equals("*")) { String[] v = f[2].split(","); for (int i = 0; i < N && i < v.length; i++) w.w[i] = Double.parseDouble(v[i]); } else w.own.put(f[1], Double.parseDouble(f[2])); }
        return m;
    }
    static String keep(HashMap<String, W> m) {
        StringBuilder b = new StringBuilder(); for (java.util.Map.Entry<String, W> e : m.entrySet()) { b.append(e.getKey()).append("\t*\t"); for (int i = 0; i < N; i++) b.append(i == 0 ? "" : ",").append(Math.round(e.getValue().w[i] * 1000) / 1000.0); b.append('\n'); for (java.util.Map.Entry<String, Double> o : e.getValue().own.entrySet()) if (Math.abs(o.getValue()) > 0.005) b.append(e.getKey()).append('\t').append(o.getKey()).append('\t').append(Math.round(o.getValue() * 1000) / 1000.0).append('\n'); }
        return b.toString();
    }

    // ---------------------------------------------------------------- on the phone

    private static HashMap<String, W> had; private static final HashMap<String, Double> scored = new HashMap<String, Double>();       // the figures' scores as last ranked, without what is learnt here
    private static synchronized W here(Context c) { if (had == null) had = list(Prefs.str(c, "lnZ_order", "")); String k = Morph.ctx(c, HudBus.data)[5].replace('\t', ' '); W w = had.get(k); if (w == null) had.put(k, w = new W()); return w; }
    static synchronized double more(Context c, HomeData.Row x, double base) { scored.put(x.key, base); return x.stage ? 0 : more(here(c), x.key, reasons(x.key, x.alert, x.score)); }
    /** what a sort of row of the day counts for here, about 1 (Bid) */
    static synchronized double weight(Context c, int kind) { int r = kind == HomeData.CHAT || kind == HomeData.CALL ? PEOPLE : kind == HomeData.BILL ? MONEY : kind == HomeData.TASK || kind == HomeData.PARCEL ? DUE : kind == HomeData.LEAVE ? WAY : -1; return r < 0 ? 1 : Math.exp(0.6 * here(c).w[r]); }
    /** a figure put between two others by hand: learnt, said, and with a way back */
    static void place(final MetroStart ms, final HomeView owner, ArrayList<HomeData.Row> shown, HomeData.Row x, HomeData.Row above, HomeData.Row below) {
        final Context c = ms.l; final String before = Prefs.str(c, "lnZ_order", ""); ArrayList<HomeData.Row> L = new ArrayList<HomeData.Row>(shown); String[] key = new String[L.size()]; double[] base = new double[key.length]; double[][] f = new double[key.length][]; String said;
        synchronized (Order.class) {
            for (int i = 0; i < key.length; i++) { HomeData.Row r = L.get(i); key[i] = r.key; Double b = scored.get(r.key); base[i] = b == null ? 0 : b; f[i] = reasons(r.key, r.alert, r.score); }
            W w = here(c); double[] was = w.w.clone(); boolean all = learn(w, key, base, f, L.indexOf(x), above == null ? -1 : L.indexOf(above), below == null ? -1 : L.indexOf(below)); String s = say(was, w.w); said = s != null ? s : x.label() + " keeps this place here"; if (!all && s != null) said += "; " + x.label() + " keeps its own place";
            Prefs.of(c).edit().putString("lnZ_order", keep(had)).apply();
        }
        HomeViews.restand(); MetroFx.haptic(owner, MetroFx.TICK); owner.refresh(true); if (ms.homeView != null) ms.homeView.refresh(true);
        Undo.offer(ms, said, new Runnable() { public void run() { Prefs.of(c).edit().putString("lnZ_order", before).apply(); forget(); HomeViews.restand(); if (ms.homeView != null) ms.homeView.refresh(true); } });
    }
    static synchronized int places(Context c) { here(c); int n = 0; for (W w : had.values()) { double s = 0; for (double x : w.w) s += Math.abs(x); if (s > 0 || !w.own.isEmpty()) n++; } return n; }
    static synchronized void forget() { had = null; }
}
