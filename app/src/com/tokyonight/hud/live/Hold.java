package com.tokyonight.hud.live;

import android.content.Context;
import android.view.ViewConfiguration;

import java.util.ArrayList;
import java.util.Arrays;

/**
 * Gestures sized to you: how long a finger must rest to hold, and how far a row must be drawn. From the lengths of your own taps a hold
 * begins a little after the longest of them, between 0.3 and 0.65 seconds; from the swipes that worked, and those that stopped short and were
 * done again at once, a swipe needs 36 to 72 dp. Android's own values until forty taps or twenty swipes are known. Pref lnZ_hold (ms), lnZ_reach
 * (dp). after and far are pure (OwnTest).
 */
final class Hold {
    private Hold() { }
    static final int TAPS = 40, SWIPES = 20; static final float FAR = 60; private static final int MOST = 150;
    static int after(int[] taps, int usual) { if (taps.length < TAPS) return usual; int[] s = taps.clone(); Arrays.sort(s); return Math.max(300, Math.min(650, s[(int) (0.97 * (s.length - 1))] + 90)); }
    /** did: how far those went that worked; shy: how far those went that were done again */
    static float far(int[] did, int[] shy) {
        if (did.length < SWIPES) return FAR;
        int[] s = did.clone(); Arrays.sort(s); float v = 0.7f * s[s.length / 5]; if (shy.length >= 3) { int[] q = shy.clone(); Arrays.sort(q); v = Math.min(v, q[q.length / 2] - 2); }
        return Math.max(36, Math.min(72, v));
    }

    // ---------------------------------------------------------------- on the phone, main thread

    static boolean on(Context c) { return Prefs.of(c).getBoolean("hdOwn", true); }
    private static ArrayList<Integer> taps, did, shy; private static int unsaved, wait = -1; private static float need = -1, missed; private static long missedAt;
    private static ArrayList<Integer> list(String s) { ArrayList<Integer> L = new ArrayList<Integer>(); for (String x : s.split(",")) if (x.matches("\\d{1,4}")) L.add(Integer.parseInt(x)); return L; }
    private static int[] of(ArrayList<Integer> L) { int[] r = new int[L.size()]; for (int i = 0; i < r.length; i++) r[i] = L.get(i); return r; }
    private static void load(Context c) { if (taps != null) return; taps = list(Prefs.str(c, "lnZ_hold", "")); String[] s = (Prefs.str(c, "lnZ_reach", "") + " | ").split("\\|"); did = list(s[0].trim()); shy = list(s[1].trim()); }
    private static void add(Context c, ArrayList<Integer> L, int v) {
        L.add(v); while (L.size() > MOST) L.remove(0); wait = -1; need = -1; if (++unsaved < 10) return; unsaved = 0;
        Prefs.of(c).edit().putString("lnZ_hold", text(taps)).putString("lnZ_reach", text(did) + "|" + text(shy)).apply();
    }
    private static String text(ArrayList<Integer> L) { StringBuilder b = new StringBuilder(); for (int x : L) b.append(b.length() == 0 ? "" : ",").append(x); return b.toString(); }

    static void tap(Context c, long ms) { if (ms < 20 || ms > 800) return; load(c); add(c, taps, (int) ms); }
    /** a row drawn and let go: far enough or not (dp) */
    static void swipe(Context c, float dp, boolean worked) {
        load(c); long now = android.os.SystemClock.uptimeMillis();
        if (!worked) { if (dp >= 20) { missed = dp; missedAt = now; } return; }
        if (missed > 0 && now - missedAt < 4000) add(c, shy, Math.round(missed)); missed = 0; add(c, did, Math.round(dp));
    }
    static int wait(Context c) { if (!on(c)) return ViewConfiguration.getLongPressTimeout(); if (wait < 0) { load(c); wait = after(of(taps), ViewConfiguration.getLongPressTimeout()); } return wait; }
    /** dp */
    static float reach(Context c) { if (!on(c)) return FAR; if (need < 0) { load(c); need = far(of(did), of(shy)); } return need; }
    static int known(Context c) { load(c); return taps.size(); }
    static void changed() { wait = -1; need = -1; }
    static void forget() { taps = null; changed(); }
}
