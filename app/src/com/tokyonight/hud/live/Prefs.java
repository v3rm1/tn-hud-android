package com.tokyonight.hud.live;

import android.content.Context;
import android.content.SharedPreferences;

/**
 * TN-HUD's settings and small state, one file ("hud"), reached one way: Prefs.of(context). PrefsTest reads the source
 * and fails on a key that is read but never written or named anywhere else (a typo, or a setting whose switch is gone),
 * and on two keys that differ only in case.
 */
final class Prefs {
    private Prefs() { }

    static final String NAME = "hud";

    static SharedPreferences of(Context c) { return c.getSharedPreferences(NAME, Context.MODE_PRIVATE); }
}
