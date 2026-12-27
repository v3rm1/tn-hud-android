package com.tokyonight.hud.live;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/**
 * The last settings you changed, for the panel's SYS "set" row: what changed, when, and what it was before, so one
 * tap can put it back. While the settings screen is open (SetWallpaper.onResume/onPause) a listener compares each
 * changed preference with a snapshot taken on opening; background timestamps and counters are ignored. The five
 * newest are kept in pref "setLog", one per line: "time \t key \t label \t type \t old" (old is empty for a key that
 * had no value, and then a revert removes it). A revert is not logged as a change.
 */
final class SettingLog {
    private SettingLog() { }

    static final int KEEP = 5;
    static final long FRESH = 7 * 86400000L;                          // an older change is no longer offered

    private static SharedPreferences.OnSharedPreferenceChangeListener live;
    private static Map<String, ?> snap;
    private static boolean reverting;

    static boolean noise(String key) {
        return key == null || key.endsWith("At") || key.endsWith("At0") || key.startsWith("hmTap") || key.startsWith("gd") || key.startsWith("setLog")
                || key.endsWith("Seen") || key.endsWith("Last") || key.equals("secAck") || key.startsWith("kcCues") || key.startsWith("spendLog");
    }

    /** the settings screen opened: remember what every setting is now and log each change from here on */
    static synchronized void start(final SharedPreferences sp, final SettingDeps deps) {
        stop(sp);
        snap = new HashMap<String, Object>(sp.getAll());
        live = new SharedPreferences.OnSharedPreferenceChangeListener() {
            public void onSharedPreferenceChanged(SharedPreferences p, String key) {
                if (reverting || noise(key)) return;
                Object now = p.getAll().get(key), was;
                synchronized (SettingLog.class) {
                    was = snap == null ? null : snap.get(key);
                    if (snap != null) {
                        HashMap<String, Object> m = new HashMap<String, Object>(snap);
                        if (now == null) m.remove(key);
                        else m.put(key, now);
                        snap = m;
                    }
                }
                if (same(was, now)) return;
                String label = key;
                try {
                    android.view.View[] rv = deps == null ? null : deps.rowOf.get(key);
                    if (rv != null && rv[0].getContentDescription() != null) label = rv[0].getContentDescription().toString().replaceFirst("^Needs [^.]*\\. ", "");
                } catch (Throwable ignored) { }
                record(p, System.currentTimeMillis(), key, label, was);
            }
        };
        sp.registerOnSharedPreferenceChangeListener(live);
    }

    static synchronized void stop(SharedPreferences sp) {
        if (live != null) sp.unregisterOnSharedPreferenceChangeListener(live);
        live = null; snap = null;
    }

    static boolean same(Object a, Object b) { return a == null ? b == null : a.equals(b); }

    static String type(Object v) {
        return v instanceof Boolean ? "b" : v instanceof Integer ? "i" : v instanceof Long ? "l" : v instanceof Float ? "f" : v instanceof String ? "s" : "";
    }

    static String clean(String s) { return s.replace('\t', ' ').replace('\n', ' '); }

    /** one change into the log: a key changed again within a minute updates its line instead of adding one, keeping the first old value */
    static synchronized void record(SharedPreferences sp, long at, String key, String label, Object was) {
        String oldS = was == null ? "" : String.valueOf(was), oldT = type(was);
        java.util.ArrayList<String> keep = new java.util.ArrayList<String>();
        for (String ln : sp.getString("setLog", "").split("\n")) {
            String[] f = ln.split("\t", -1);
            if (f.length < 5) continue;
            try {
                if (f[1].equals(key) && at - Long.parseLong(f[0]) < 60000L) { oldT = f[3]; oldS = f[4]; continue; }   // the same setting again: one line, the first old value
            } catch (NumberFormatException e) { continue; }
            keep.add(ln);
        }
        StringBuilder b = new StringBuilder();
        b.append(at).append('\t').append(key).append('\t').append(clean(label)).append('\t').append(oldT).append('\t').append(clean(oldS)).append('\n');
        for (int i = 0; i < keep.size() && i < KEEP - 1; i++) b.append(keep.get(i)).append('\n');
        sp.edit().putString("setLog", b.toString()).apply();
    }

    /** the newest change still fresh: {time, key, label, type, old}, or null */
    static String[] last(Context c, long now) {
        for (String ln : Prefs.of(c).getString("setLog", "").split("\n")) {
            String[] f = ln.split("\t", -1);
            if (f.length < 5) continue;
            try { if (now - Long.parseLong(f[0]) < FRESH) return f; } catch (NumberFormatException ignored) { }
            return null;
        }
        return null;
    }

    /** the setting's value now and before, in a few words ("on"/"off" for a switch) */
    static String show(String type, String v) {
        if (v.isEmpty()) return "default";
        return type.equals("b") ? (v.equals("true") ? "on" : "off") : v;
    }

    static String nowValue(Context c, String key, String type) {
        Object v = Prefs.of(c).getAll().get(key);
        return v == null ? "default" : show(type, String.valueOf(v));
    }

    /** puts the old value back (the key is removed when it had none) and drops the line; false when it can't be restored */
    static synchronized boolean revert(Context c, String[] f) {
        SharedPreferences sp = Prefs.of(c);
        SharedPreferences.Editor e = sp.edit();
        try {
            if (f[4].isEmpty() && f[3].isEmpty()) e.remove(f[1]);
            else if (f[3].equals("b")) e.putBoolean(f[1], Boolean.parseBoolean(f[4]));
            else if (f[3].equals("i")) e.putInt(f[1], Integer.parseInt(f[4]));
            else if (f[3].equals("l")) e.putLong(f[1], Long.parseLong(f[4]));
            else if (f[3].equals("f")) e.putFloat(f[1], Float.parseFloat(f[4]));
            else if (f[3].equals("s")) e.putString(f[1], f[4]);
            else return false;
        } catch (NumberFormatException x) { return false; }
        reverting = true;
        try { e.commit(); } finally { reverting = false; }
        StringBuilder b = new StringBuilder();
        for (String ln : sp.getString("setLog", "").split("\n")) if (!ln.isEmpty() && !ln.startsWith(f[0] + "\t")) b.append(ln).append('\n');
        sp.edit().putString("setLog", b.toString()).apply();
        synchronized (SettingLog.class) {
            if (snap != null) {
                HashMap<String, Object> m = new HashMap<String, Object>(snap);
                Object v = sp.getAll().get(f[1]);
                if (v == null) m.remove(f[1]);
                else m.put(f[1], v);
                snap = m;
            }
        }
        return true;
    }

    /** "3 h ago" */
    static String ago(long at, long now) {
        long m = Math.max(0, (now - at) / 60000);
        return m < 1 ? "just now" : m < 60 ? m + " min ago" : m < 1440 ? m / 60 + " h ago" : m / 1440 + " d ago";
    }

    static String line(String[] f, Context c) {
        return f[2].toLowerCase(Locale.getDefault()) + ": " + show(f[3], f[4]) + " › " + nowValue(c, f[1], f[3]);
    }
}
