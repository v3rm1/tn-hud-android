package com.tokyonight.hud.live;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.ArrayList;
import java.util.Map;

/**
 * Lookups kept to save asking again (the shop or venue at a map cell, a past day's weather), in their own small files
 * ("cache_<name>") rather than in the settings file, which Android rewrites whole on every change: a cache that grows
 * with every place visited made each settings save slower. Each holds at most max entries; past that, the oldest
 * quarter goes. Values are stored as "<written ms>\t<value>".
 */
final class Cache {
    private Cache() { }

    static SharedPreferences sp(Context c, String name) { return c.getSharedPreferences("cache_" + name, Context.MODE_PRIVATE); }

    static String get(Context c, String name, String key) {
        String v = sp(c, name).getString(key, null);
        if (v == null) return null;
        int t = v.indexOf('\t');
        return t < 0 ? v : v.substring(t + 1);
    }

    static void put(Context c, String name, String key, String value, int max) {
        SharedPreferences p = sp(c, name);
        SharedPreferences.Editor e = p.edit().putString(key, System.currentTimeMillis() + "\t" + value);
        Map<String, ?> all = p.getAll();
        if (all.size() >= max) for (String k : oldest(all, all.size() - max * 3 / 4)) e.remove(k);
        e.apply();
    }

    /** the n keys written longest ago */
    static ArrayList<String> oldest(Map<String, ?> all, int n) {
        ArrayList<String> keys = new ArrayList<String>();
        final java.util.HashMap<String, Long> at = new java.util.HashMap<String, Long>();
        for (Map.Entry<String, ?> x : all.entrySet()) {
            String v = String.valueOf(x.getValue());
            long t = 0;
            int i = v.indexOf('\t');
            if (i > 0) try { t = Long.parseLong(v.substring(0, i)); } catch (NumberFormatException ignored) { }
            at.put(x.getKey(), t); keys.add(x.getKey());
        }
        java.util.Collections.sort(keys, new java.util.Comparator<String>() { public int compare(String a, String b) { return Long.compare(at.get(a), at.get(b)); } });
        return new ArrayList<String>(keys.subList(0, Math.max(0, Math.min(n, keys.size()))));
    }

    /** once: entries with these prefixes leave the settings file (where older versions kept them) */
    static void moveOut(Context c, String... prefixes) {
        SharedPreferences p = Prefs.of(c);
        if (p.getBoolean("cacheMoved", false)) return;
        SharedPreferences.Editor e = p.edit();
        for (String k : p.getAll().keySet()) for (String px : prefixes) if (k.startsWith(px)) { e.remove(k); break; }
        e.putBoolean("cacheMoved", true).apply();
    }
}
