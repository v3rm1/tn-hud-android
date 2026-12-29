package com.tokyonight.hud.live;

import android.content.Context;

import java.util.ArrayList;

/**
 * How much of the day the thread shows (pref hmShape):
 *
 *   FULL   all of it
 *   FEW    on foot: the next three things, larger
 *   LAST   winding down at home: what is still planned today, and tomorrow's first event
 *   ONE    unlocked for a glance (Visit): one answer, large
 *
 * It is chosen when the screen goes off or comes on, never while you look; a tap on the line above the rows brings back the whole day until
 * the screen goes off again. What needs you (alerts) stays in every shape. decide and shape are pure (DensityTest).
 */
final class Density {
    private Density() { }
    static final int FULL = 0, FEW = 1, LAST = 2, ONE = 3;
    static int level = FULL, all; private static HomeData.Item one;

    static int decide(boolean onFoot, boolean atHome, int minute, int[] sleep) {
        if (onFoot) return FEW;
        if (!atHome || sleep == null) return FULL;
        int bed = sleep[0] % 1440, wake = sleep[1] % 1440, to = ((bed - minute) % 1440 + 1440) % 1440, since = 1440 - to;
        boolean night = to <= 60 || since < ((wake - bed) % 1440 + 1440) % 1440;
        return night ? LAST : FULL;
    }

    /** the items of a shape; tomorrow: its first event, or null */
    static ArrayList<HomeData.Item> shape(int level, ArrayList<HomeData.Item> L, HomeData.Item tomorrow, HomeData.Item one, long now) {
        if (level == FULL) return L;
        ArrayList<HomeData.Item> R = new ArrayList<HomeData.Item>();
        if (level == ONE) { if (one == null) return L; R.add(one); return R; }
        for (HomeData.Item e : L) {
            if (e.allDay || e.done || TimelinePlain.over(e, now) || HomeData.slim(e.kind) && e.kind != HomeData.LEAVE) continue;
            if (level == FEW ? R.size() < 3 : e.kind == HomeData.EVENT || e.kind == HomeData.COOK || e.kind == HomeData.LIVE) R.add(e);
        }
        if (level == LAST && tomorrow != null) R.add(tomorrow);
        return R;
    }

    static float scale() { return level == FEW ? 1.3f : level == ONE ? 1.45f : 1; }

    /** the line above the rows, or null for the usual one */
    static String head(int shown) { return level == ONE ? "tap for the day" : level == LAST ? (shown == 0 ? "nothing left today" : "what is left") + ", tap for all" : level == FEW && all > shown ? "the next " + (shown == 1 ? "thing" : shown) + ", tap for all" : null; }

    // ---------------------------------------------------------------- on the phone

    static boolean on(Context c) { return Prefs.of(c).getBoolean("hmShape", true) && Adapt.on(c); }

    /** the screen went off or came on */
    static void set(Context c) {
        long now = System.currentTimeMillis();
        to(on(c) ? decide(Situ.moving(), "home".equals(Places.nowAt), Usual.minute(now), Learn.sleep(c, now)) : FULL, null);
    }
    /** unlocked: a glance gets its answer */
    static void unlocked(Context c) {
        if (!on(c) || level == FEW || !Visit.glance(c)) return;
        HomeData.Item e = Visit.answer(c);
        if (e != null) to(ONE, e);
    }
    static void full() { to(FULL, null); }

    private static void to(int l, HomeData.Item e) {
        if (l == level && e == one) return;
        level = l;
        one = e;
        MetroStart ms = MetroStart.self;
        if (ms != null && ms.homeView != null) ms.homeView.refresh(true);
    }

    static ArrayList<HomeData.Item> shape(Context c, ArrayList<HomeData.Item> L) {
        long now = System.currentTimeMillis(); HomeData.Item t = null;
        if (level == FULL) return L;
        if (level == LAST) for (HomeData.Item e : HomeData.eventsOn(c, HomeData.dayAt(Usual.minute(now) < 300 ? 0 : 1))) if (!e.allDay && e.at > now && (t == null || e.at < t.at)) { t = e; if (e.at >= HomeData.dayAt(1)) t.side = "tomorrow"; }
        all = 0;
        for (HomeData.Item e : L) if (!TimelinePlain.over(e, now)) all++;
        if (t != null) for (HomeData.Item e : L) if (e.id == t.id && e.at == t.at) { t = null; break; }
        return shape(level, L, t, one, now);
    }
}
