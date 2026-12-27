package com.tokyonight.hud.live;

import android.content.Context;

import java.io.File;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.Locale;

/**
 * A week of notifications, searchable: each one that arrives (as TN-HUD Link reports them) is kept in a file of its own (notelog.tsv: time, app, title,
 * text) for seven days and at most 3000, on the phone only. "search notifications for dentist", "notifications from anna" and "forget notification
 * history" to Ask or the dock's ask line. Not kept: anything the app marked secret on the lock screen, sign-in codes (six or eight digits with a code
 * word), and the phone's own status notifications. Off with pref noteLog = false.
 */
final class NoteLog {
    private NoteLog() { }

    static final long KEEP = 7 * 86400000L; static final int MAX = 3000;
    /** two months instead of a week, when you want it (pref histLong) */
    static boolean longer(Context c) { return Prefs.of(c).getBoolean("histLong", false); }
    static final HashSet<String> seen = new HashSet<String>(); static boolean loaded; static int unsaved;
    static final ArrayList<String[]> L = new ArrayList<String[]>();           // {time, app, title, text}, oldest first

    static File file(Context c) { return new File(c.getFilesDir(), "notelog.tsv"); }

    static String clean(String s) { return s == null ? "" : s.replace('\t', ' ').replace('\n', ' ').replace('\r', ' ').trim(); }

    static synchronized void load(Context c) {
        if (loaded) return;
        loaded = true;
        try {
            File f = file(c);
            if (!f.exists()) return;
            java.io.BufferedReader r = new java.io.BufferedReader(new java.io.InputStreamReader(new java.io.FileInputStream(f), "UTF-8"));
            try {
                for (String ln; (ln = r.readLine()) != null; ) {
                    String[] p = ln.split("\t", -1);
                    if (p.length >= 4) { L.add(p); seen.add(p[1] + "|" + p[2] + "|" + p[3]); }
                }
            } finally {
                r.close();
            }
        } catch (Throwable ignored) { }
    }

    static boolean secretish(String title, String text) {
        String t = (title + " " + text).toLowerCase(Locale.ROOT);
        return t.matches(".*\\b(code|otp|tan|pin|passcode|verification|verify|sicherheitscode|bestätigungscode|einmalpasswort)\\b.*") && t.matches(".*\\b\\d{4,8}\\b.*");
    }

    /** called on each Link update: whatever is new since last time goes in */
    static synchronized void seen(Context c) {
        if (!Prefs.of(c).getBoolean("noteLog", true)) return;
        load(c);
        long now = System.currentTimeMillis();
        int n = Link.nKey.length;
        for (int i = 0; i < n; i++) {
            String pkg = i < Link.nPkg.length ? Link.nPkg[i] : "";
            if (pkg == null || pkg.equals("android") || pkg.equals("com.android.systemui") || pkg.startsWith("com.tokyonight.hud")) continue;
            if (i < Link.nVis.length && Link.nVis[i] < 0) continue;                            // secret on the lock screen
            String app = clean(i < Link.nApp.length ? Link.nApp[i] : pkg), ti = clean(i < Link.nTitle.length ? Link.nTitle[i] : ""), tx = clean(i < Link.nText.length ? Link.nText[i] : "");
            if (ti.isEmpty() && tx.isEmpty()) continue;
            if (secretish(ti, tx)) continue;
            String key = app + "|" + ti + "|" + tx;
            if (!seen.add(key)) continue;
            long at = i < Link.nWhen.length && Link.nWhen[i] > 0 ? Link.nWhen[i] : now;
            L.add(new String[]{String.valueOf(at), app, ti, tx});
            unsaved++;
        }
        if (unsaved >= 15 || (unsaved > 0 && L.size() > (longer(c) ? 4 * MAX : MAX))) save(c, now);
    }

    static synchronized void save(Context c, long now) {
        unsaved = 0;
        boolean more = longer(c); long keep = more ? 60 * 86400000L : KEEP;
        while (L.size() > (more ? 4 * MAX : MAX)) L.remove(0);
        while (!L.isEmpty()) { try { if (now - Long.parseLong(L.get(0)[0]) > keep) { L.remove(0); continue; } } catch (NumberFormatException e) { L.remove(0); continue; } break; }
        try {
            StringBuilder b = new StringBuilder();
            for (String[] p : L) b.append(p[0]).append('\t').append(p[1]).append('\t').append(p[2]).append('\t').append(p[3]).append('\n');
            java.io.FileOutputStream o = new java.io.FileOutputStream(file(c));
            try { o.write(b.toString().getBytes("UTF-8")); } finally { o.close(); }
        } catch (Throwable ignored) { }
    }

    /** the entries from t on ({time, app, title, text}), oldest first */
    static synchronized ArrayList<String[]> since(Context c, long t) {
        load(c);
        ArrayList<String[]> out = new ArrayList<String[]>();
        for (String[] p : L) { try { if (Long.parseLong(p[0]) >= t) out.add(p); } catch (NumberFormatException ignored) { } }
        return out;
    }

    /** the entries matching every word of the query (app, title or text), newest first, at most max */
    static synchronized ArrayList<String[]> find(Context c, String query, int max) {
        load(c);
        String[] w = query.toLowerCase(Locale.getDefault()).trim().split("\\s+");
        ArrayList<String[]> out = new ArrayList<String[]>();
        for (int i = L.size() - 1; i >= 0 && out.size() < max; i--) {
            String[] p = L.get(i);
            String hay = (p[1] + " " + p[2] + " " + p[3]).toLowerCase(Locale.getDefault());
            boolean all = true; for (String x : w) if (!x.isEmpty() && !hay.contains(x)) { all = false; break; }
            if (all) out.add(p);
        }
        return out;
    }

    static synchronized String forget(Context c) { L.clear(); seen.clear(); unsaved = 0; file(c).delete(); return "The notification history is gone."; }

    static String say(Context c, String query) {
        ArrayList<String[]> R = find(c, query, 8);
        if (R.isEmpty()) return "No notification in the last week matches “" + query + "”.";
        java.text.SimpleDateFormat df = new java.text.SimpleDateFormat("EEE HH:mm", Locale.UK);
        StringBuilder b = new StringBuilder("Notifications for “" + query + "”:");
        for (String[] p : R) {
            String tx = p[3].length() > 90 ? p[3].substring(0, 89) + "…" : p[3];
            try {
                b.append("\n").append(df.format(new java.util.Date(Long.parseLong(p[0])))).append("  ").append(p[1]).append(": ").append(p[2].isEmpty() ? "" : p[2] + " – ").append(tx);
            } catch (NumberFormatException ignored) { }
        }
        return b.toString();
    }

    /** Brain.quickParse: {"intent","notelog","how","search","q",text} or {"how","forget"}, or null */
    static Object[] parse(String l) {
        if (l.matches("^(?:forget|clear|delete|wipe) (?:my )?notification(?:s)? (?:history|log)$")) return new Object[]{"intent", "notelog", "how", "forget"};
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("^(?:search|find|look up|look for) (?:my )?notifications?(?: history)?(?: for| about| from| with)? (.{2,60})$|^notifications? (?:from|about|with) (.{2,60})$").matcher(l);
        if (m.find()) return new Object[]{"intent", "notelog", "how", "search", "q", m.group(1) != null ? m.group(1) : m.group(2)};
        return null;
    }
}
