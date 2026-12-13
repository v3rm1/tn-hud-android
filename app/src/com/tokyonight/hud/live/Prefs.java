package com.tokyonight.hud.live;

import android.content.Context;
import android.content.SharedPreferences;

/**
 * TN-HUD's settings and small state, one file ("hud"), reached one way: Prefs.of(context). PrefsTest reads the source
 * and fails on a key that is read but never written or named anywhere else (a typo, or a setting whose switch is gone),
 * and on two keys that differ only in case.
 *
 * Typed readers (bool, num, lng, flt, str) guard against legacy type collisions (e.g. an old String stored under a key
 * later read as boolean): on ClassCastException they drop the bad entry and return the default instead of crashing.
 */
final class Prefs {
    private Prefs() { }

    static final String NAME = "hud";

    static SharedPreferences of(Context c) { return c.getSharedPreferences(NAME, Context.MODE_PRIVATE); }

    static boolean bool(SharedPreferences sp, String key, boolean def) {
        try { return sp.getBoolean(key, def); }
        catch (ClassCastException e) { sp.edit().remove(key).apply(); return def; }
    }

    static boolean bool(Context c, String key, boolean def) { return bool(of(c), key, def); }

    static int num(SharedPreferences sp, String key, int def) {
        try { return sp.getInt(key, def); }
        catch (ClassCastException e) { sp.edit().remove(key).apply(); return def; }
    }

    static int num(Context c, String key, int def) { return num(of(c), key, def); }

    static long lng(SharedPreferences sp, String key, long def) {
        try { return sp.getLong(key, def); }
        catch (ClassCastException e) { sp.edit().remove(key).apply(); return def; }
    }

    static long lng(Context c, String key, long def) { return lng(of(c), key, def); }

    static float flt(SharedPreferences sp, String key, float def) {
        try { return sp.getFloat(key, def); }
        catch (ClassCastException e) { sp.edit().remove(key).apply(); return def; }
    }

    static float flt(Context c, String key, float def) { return flt(of(c), key, def); }

    static String str(SharedPreferences sp, String key, String def) {
        try { return sp.getString(key, def); }
        catch (ClassCastException e) { sp.edit().remove(key).apply(); return def; }
    }

    static String str(Context c, String key, String def) { return str(of(c), key, def); }
}
