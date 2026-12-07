package com.tokyonight.hud.live;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.ArrayList;
import java.util.Locale;

/**
 * Ferments and doughs (FermentAct): a start gives a timeline of checks for the kitchen's temperature, each a cue
 * (Kitchen, kind "fer", label "fer#<id> …"); ending one asks how it went, and the log keeps what worked.
 *
 *   temperature  yeast and lactic bacteria about double their pace for every 8 degrees (a rule of thumb that holds
 *                from about 15 to 30 C), so a room-temperature phase takes base x 2^((tBase - t) / 8); fridge and
 *                fixed-heat phases (yoghurt) don't change. The kitchen's temperature is pref fmTemp (21 C).
 *   log          pref fmLog: "id \t kind \t start \t temp \t end (0 = going) \t rating (0, 1 meh, 2 good) \t note".
 */
final class Ferment {
    private Ferment() { }

    /** {name, base temperature (0: not scaled), then pairs of (hours at base, what to do)} */
    static final Object[][] KINDS = {
            {"Sourdough starter", 24.0, 6.0, "At its peak: bake with it now, or feed it", 12.0, "Feed it (1:1:1) or put it in the fridge"},
            {"Bread dough, bulk", 24.0, 0.5, "Stretch and fold", 1.0, "Stretch and fold", 1.5, "Stretch and fold", 4.0, "Check: risen by half, domed, bubbly at the edges", 5.0, "Shape it"},
            {"Pizza dough, cold", 0.0, 1.0, "Balls into the fridge", 24.0, "Ready from now (take it out 2 h before baking)", 48.0, "At its best now", 72.0, "Use it today"},
            {"Kimchi", 20.0, 24.0, "Burp the jar, press the cabbage under the brine; taste", 48.0, "Taste: sour enough? Into the fridge", 72.0, "Into the fridge now"},
            {"Sauerkraut", 20.0, 72.0, "Press it under the brine, skim the top", 168.0, "Press, skim, taste", 336.0, "Taste: done? Into the fridge", 504.0, "Taste again", 672.0, "Into the fridge"},
            {"Yoghurt", 0.0, 8.0, "Set? Into the fridge", 12.0, "Into the fridge now: any longer turns it sour"},
            {"Kombucha, first", 24.0, 168.0, "Taste with a straw: still sweet?", 240.0, "Bottle it for the second ferment (save a cup of starter)"},
            {"Kombucha, second", 24.0, 24.0, "Burp the bottles", 48.0, "Burp the bottles; fizzy?", 72.0, "Into the fridge"},
            {"Cold brew", 0.0, 14.0, "Strain it", 18.0, "Strain it now: any longer turns it bitter"},
    };

    static SharedPreferences sp(Context c) { return Prefs.of(c); }

    static double temp(Context c) { return sp(c).getFloat("fmTemp", 21f); }

    /** hours of a phase at temperature t */
    static double hours(double baseH, double baseT, double t) {
        if (baseT <= 0) return baseH;
        double tt = Math.max(12, Math.min(32, t));
        return baseH * Math.pow(2, (baseT - tt) / 8.0);
    }

    /** {ms, text} of a kind's checks from a start */
    static ArrayList<Object[]> timeline(int kind, long start, double t) {
        ArrayList<Object[]> out = new ArrayList<Object[]>();
        Object[] k = KINDS[kind];
        double base = (Double) k[1];
        for (int i = 2; i + 1 < k.length; i += 2) {
            double h = hours((Double) k[i], base, t);
            out.add(new Object[]{start + Math.round(h * 3600000), k[i + 1]});
        }
        return out;
    }

    /** {id, kind, start, temp, end, rating, note} */
    static ArrayList<String[]> log(Context c) {
        ArrayList<String[]> L = new ArrayList<String[]>();
        for (String ln : sp(c).getString("fmLog", "").split("\n")) { String[] f = ln.split("\t", -1); if (f.length >= 7) L.add(f); }
        return L;
    }

    static void save(Context c, ArrayList<String[]> L) {
        StringBuilder b = new StringBuilder();
        for (int i = Math.max(0, L.size() - 200); i < L.size(); i++) {
            String[] f = L.get(i);
            for (int j = 0; j < 7; j++) { if (j > 0) b.append('\t'); b.append(f[j].replace('\t', ' ').replace('\n', ' ')); }
            b.append('\n');
        }
        sp(c).edit().putString("fmLog", b.toString()).apply();
    }

    static String start(Context c, int kind) {
        long now = System.currentTimeMillis();
        double t = temp(c);
        String id = Long.toString(now, 36);
        ArrayList<String[]> L = log(c);
        L.add(new String[]{id, String.valueOf(kind), String.valueOf(now), String.format(Locale.ROOT, "%.1f", t), "0", "0", ""});
        save(c, L);
        for (Object[] p : timeline(kind, now, t)) Kitchen.add(c, (Long) p[0], "fer", "fer#" + id + " " + KINDS[kind][0], (String) p[1]);
        return id;
    }

    static void end(Context c, String id, int rating, String note) {
        ArrayList<String[]> L = log(c);
        for (String[] f : L) if (f[0].equals(id)) { f[4] = String.valueOf(System.currentTimeMillis()); f[5] = String.valueOf(rating); f[6] = note == null ? "" : note; }
        save(c, L);
        Kitchen.cancelKind(c, "fer", "fer#" + id + " ");
    }

    /** what worked before for a kind: "good at 22 C over 2 d" from the last good one, or "" */
    static String lastGood(ArrayList<String[]> L, int kind) {
        for (int i = L.size() - 1; i >= 0; i--) {
            String[] f = L.get(i);
            if (Integer.parseInt(f[1]) != kind || !"2".equals(f[5]) || "0".equals(f[4])) continue;
            long h = (Long.parseLong(f[4]) - Long.parseLong(f[2])) / 3600000L;
            return "Good last time: " + f[3] + " °C, " + (h >= 48 ? (h / 24) + " days" : h + " h") + (f[6].isEmpty() ? "" : " · " + f[6]);
        }
        return "";
    }

    static String ago(long ms) {
        long h = ms / 3600000L;
        return h >= 48 ? (h / 24) + " DAYS" : h >= 1 ? h + " H" : (ms / 60000L) + " MIN";
    }
}
