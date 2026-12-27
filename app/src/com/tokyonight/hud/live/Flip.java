package com.tokyonight.hud.live;

import android.content.Context;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.Locale;

/**
 * What the phone did while it lay face down. Flow already quiets it when it has been face down and still for three seconds (the ringer to vibrate, or Do Not
 * Disturb) and puts it back when it is lifted (setting flFlip, "Flip to quiet"); this adds a ledger of the time: when it went down and came back up, the
 * time counted as focus (FocusTimer's session log, so the focus figures and the week's strip include it) when it was five minutes or more, and for half an hour
 * after a flip of ninety seconds or more a dock row with what came in meanwhile, from the notification history (NoteLog): how many from which apps, and the
 * lines. A swipe left on the row clears it. Setting flLedger, default on, in Settings under "Flip to quiet". The grouping is plain arithmetic (tested).
 */
final class Flip {
    private Flip() { }

    static final long MIN_ROW = 90000L, MIN_FOCUS = 5 * 60000L, SHOW = 30 * 60000L;

    static void down(Context c) { Prefs.of(c).edit().putLong("fpDown", System.currentTimeMillis()).putLong("fpUp", 0).apply(); }

    static void up(Context c) {
        android.content.SharedPreferences p = Prefs.of(c);
        long d = p.getLong("fpDown", 0), now = System.currentTimeMillis();
        if (d == 0 || !p.getBoolean("flLedger", true)) return;
        p.edit().putLong("fpUp", now - d >= MIN_ROW ? now : 0).apply();
        if (now - d >= MIN_FOCUS) try { FocusTimer.log(c, d, now, 0, 0); } catch (Throwable ignored) { }
    }

    /** the entries ({time, app, title, text}) grouped by app: app -> how many, in the order the apps first appear */
    static LinkedHashMap<String, Integer> group(ArrayList<String[]> L) {
        LinkedHashMap<String, Integer> m = new LinkedHashMap<String, Integer>();
        for (String[] e : L) { String a = e[1].isEmpty() ? "?" : e[1]; Integer n = m.get(a); m.put(a, n == null ? 1 : n + 1); }
        return m;
    }

    /** "3 whatsapp, 1 gmail": the biggest first, at most three apps and the rest as "+n" */
    static String say(LinkedHashMap<String, Integer> m) {
        ArrayList<java.util.Map.Entry<String, Integer>> L = new ArrayList<java.util.Map.Entry<String, Integer>>(m.entrySet());
        java.util.Collections.sort(L, new java.util.Comparator<java.util.Map.Entry<String, Integer>>() {
            public int compare(java.util.Map.Entry<String, Integer> a, java.util.Map.Entry<String, Integer> b) { return b.getValue() - a.getValue(); }
        });
        StringBuilder b = new StringBuilder(); int rest = 0;
        for (int i = 0; i < L.size(); i++) {
            if (i < 3) b.append(i > 0 ? ", " : "").append(L.get(i).getValue()).append(' ').append(L.get(i).getKey().toLowerCase(Locale.getDefault()));
            else rest += L.get(i).getValue();
        }
        if (rest > 0) b.append(" +").append(rest);
        return b.toString();
    }

    static String dur(long ms) { long m = Math.max(1, Math.round(ms / 60000.0)); return m < 60 ? m + " min" : (m / 60) + " h " + (m % 60 < 10 ? "0" : "") + (m % 60); }

    /** the dock's row for half an hour after a flip back up, or null */
    static HomeData.Row row(final Context c, MetroStart ms) {
        android.content.SharedPreferences p = Prefs.of(c);
        long up = p.getLong("fpUp", 0), down = p.getLong("fpDown", 0), now = System.currentTimeMillis();
        if (up == 0 || down == 0 || now - up > SHOW) return null;
        ArrayList<String[]> L = NoteLog.since(c, down);
        HomeData.Row r = new HomeData.Row("face-down");
        r.value = L.isEmpty() ? "nothing came in" : L.size() + (L.size() == 1 ? " notification" : " notifications") + ": " + say(group(L));
        r.right = "down " + dur(up - down);
        r.col = L.isEmpty() ? Metro.DIM : HomeData.CYAN;
        for (int i = L.size() - 1, n = 0; i >= 0 && n < 8; i--, n++) {
            String[] e = L.get(i);
            r.detail.add(new Object[]{e[1] + (e[2].isEmpty() ? "" : " \u00b7 " + e[2]) + (e[3].isEmpty() ? "" : ": " + (e[3].length() > 70 ? e[3].substring(0, 69) + "\u2026" : e[3])), null,
                    n == 0 ? new Runnable() { public void run() { Prefs.of(c).edit().putLong("fpUp", 0).apply(); } } : null});          // a swipe left on the first line clears the row
        }
        return r;
    }
}
