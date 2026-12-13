package com.tokyonight.hud.live;

import android.content.Context;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;

/**
 * The keyboard's typing report, all on the phone: for each day the words, the characters and the time spent typing (the gaps between keys of under two
 * and a half seconds), kept sixty days in pref kbDays. "typing report" to Ask gives today's and the week's words and speed (words a minute over the time
 * actually typing), your best day, the run of days in a row, the words the keyboard has learnt and the ones you use most. Nothing is counted in a
 * password field or a field that asks for no personalisation (the keyboard doesn't call in then). The sums are plain arithmetic (tested).
 */
final class Typing {
    private Typing() { }

    static final long GAP = 2500L;
    static final TreeMap<Long, long[]> days = new TreeMap<Long, long[]>();     // epoch day -> {words, chars, active ms}
    static boolean loaded; static int unsaved; static long last;

    static long epochDay(long t) { return (t + java.util.TimeZone.getDefault().getOffset(t)) / 86400000L; }

    static synchronized void load(Context c) {
        if (loaded) return;
        loaded = true;
        for (String ln : Prefs.of(c).getString("kbDays", "").split("\n")) {
            String[] f = ln.split("\t");
            if (f.length < 4) continue;
            try { days.put(Long.parseLong(f[0]), new long[]{Long.parseLong(f[1]), Long.parseLong(f[2]), Long.parseLong(f[3])}); } catch (NumberFormatException ignored) { }
        }
    }

    static synchronized void save(Context c) {
        unsaved = 0;
        while (days.size() > 60) days.pollFirstEntry();
        StringBuilder b = new StringBuilder();
        for (Map.Entry<Long, long[]> e : days.entrySet()) b.append(e.getKey()).append('\t').append(e.getValue()[0]).append('\t').append(e.getValue()[1]).append('\t').append(e.getValue()[2]).append('\n');
        Prefs.of(c).edit().putString("kbDays", b.toString()).apply();
    }

    /** a key was typed (word: it finished a word) */
    static synchronized void key(Context c, long now, boolean word) {
        load(c);
        long d = epochDay(now);
        long[] r = days.get(d);
        if (r == null) { r = new long[3]; days.put(d, r); }
        r[1]++;
        if (last > 0 && now - last <= GAP) r[2] += now - last;
        last = now;
        if (word) r[0]++;
        if (++unsaved >= 40) save(c);
    }

    /** words a minute over the time actually typing; 0 under fifteen seconds of it */
    static double wpm(long words, long activeMs) { return activeMs < 15000L ? 0 : words / (activeMs / 60000.0); }

    /** days in a row up to today (or up to yesterday while today has no typing yet) on which words were typed */
    static int streak(Map<Long, long[]> d, long today) {
        HashSet<Long> on = new HashSet<Long>();
        for (Map.Entry<Long, long[]> e : d.entrySet()) if (e.getValue()[0] > 0) on.add(e.getKey());
        long x = on.contains(today) ? today : today - 1;
        int n = 0;
        while (on.contains(x)) { n++; x--; }
        return n;
    }

    static String report(Map<Long, long[]> d, long today, int learnt, java.util.List<String> top) {
        long[] t = d.get(today) == null ? new long[3] : d.get(today);
        long ww = 0, wa = 0; int wd = 0;
        for (long i = 0; i < 7; i++) { long[] r = d.get(today - i); if (r != null) { ww += r[0]; wa += r[2]; if (r[0] > 0) wd++; } }
        long bestDay = -1; double best = 0; long bestW = 0;
        for (Map.Entry<Long, long[]> e : d.entrySet()) { long[] r = e.getValue(); double v = r[0] >= 30 ? wpm(r[0], r[2]) : 0; if (v > best) { best = v; bestDay = e.getKey(); bestW = r[0]; } }
        StringBuilder b = new StringBuilder("Typing, on this phone only:");
        b.append("\nToday: ").append(t[0]).append(" words").append(wpm(t[0], t[2]) > 0 ? String.format(Locale.UK, ", %.0f a minute over %d min of typing", wpm(t[0], t[2]), Math.round(t[2] / 60000.0)) : "");
        b.append("\nThis week: ").append(ww).append(" words on ").append(wd).append(wd == 1 ? " day" : " days").append(wpm(ww, wa) > 0 ? String.format(Locale.UK, ", %.0f a minute", wpm(ww, wa)) : "");
        if (bestDay >= 0) b.append("\nBest day: ").append(new java.text.SimpleDateFormat("EEE d MMM", Locale.UK).format(new java.util.Date(bestDay * 86400000L + 43200000L))).append(String.format(Locale.UK, ", %.0f a minute over %d words", best, bestW));
        int st = streak(d, today);
        b.append("\nStreak: ").append(st).append(st == 1 ? " day" : " days").append(" in a row");
        b.append("\nThe keyboard has learnt ").append(learnt).append(" words");
        if (top != null && !top.isEmpty()) { b.append("; most used: "); for (int i = 0; i < top.size() && i < 5; i++) b.append(i > 0 ? ", " : "").append(top.get(i)); }
        b.append('.');
        return b.toString();
    }

    /** the report as the keyboard has it now */
    static String report(Context c) {
        load(c);
        final java.util.HashMap<String, Integer> w = new java.util.HashMap<String, Integer>(TnKeyboard.words(c));
        ArrayList<String> L = new ArrayList<String>();
        for (java.util.Map.Entry<String, Integer> e : w.entrySet()) if (e.getKey().length() >= 3 || e.getValue() >= 20) L.add(e.getKey());
        java.util.Collections.sort(L, new java.util.Comparator<String>() { public int compare(String a, String b) { return w.get(b) - w.get(a); } });
        ArrayList<String> top = new ArrayList<String>();
        for (int i = 0; i < L.size() && i < 5; i++) top.add(L.get(i) + " (" + w.get(L.get(i)) + ")");
        synchronized (Typing.class) { return report(days, epochDay(System.currentTimeMillis()), w.size(), top); }
    }

    /** Brain.quickParse */
    static boolean asks(String l) { return l.matches("^(?:typing|keyboard) (?:report|stats|statistics)$|^how fast do i type$|^my (?:typing speed|wpm)$|^(?:typing speed|wpm)$"); }
}
