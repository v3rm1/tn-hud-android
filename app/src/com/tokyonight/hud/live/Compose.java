package com.tokyonight.hud.live;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.HashMap;

/**
 * The "now" page: built, not arranged. Every recompute (when it comes on screen, every minute while it shows, and as
 * soon as something changes: the situation, new data, notifications, a device) scores every tile TN-HUD has for the
 * moment and lays out the winners:
 *
 *   hero (wide)    what the moment is about: the situation (next turn, timer, walk, stop, meeting), else anything at
 *                  0.9 or more (music playing, an event within the hour, a missing device, a low battery, an aurora),
 *                  else the clock
 *   context row    the two best live tiles after it, with the clock among them when it isn't the hero
 *   apps           four apps you open at this time, place and with these devices (learnt; the last few you used weigh in);
 *                  the likeliest grows to medium once it is clearly the one
 *   more           up to four more live tiles that clear 0.3
 * Sizes follow importance: 0.85 and up wide, 0.55 and up medium, else small (the context row at least medium).
 *
 * The scores are plain rules (time of day, weekday, home / work / out, situation, headphones, car, charging, battery,
 * music, notifications, the next event, darkness and aurora, steps, transit nearby, missing devices) plus what you open
 * (Morph's learnt usage). A tile already on the page keeps its place unless a newcomer beats it by 0.15, so the page
 * doesn't flicker. "Always here" and "Never here" from a tile's menu (prefs nwPin, nwHide) override the rules.
 */
final class Compose {
    static final float STICK = 0.15f;

    static java.util.Set<String> set(SharedPreferences p, String k) {
        java.util.HashSet<String> S = new java.util.HashSet<String>();
        for (String x : p.getString(k, "").split("\n")) if (!x.isEmpty()) S.add(x);
        return S;
    }

    static void toggle(SharedPreferences p, String k, String v, boolean on) {
        java.util.Set<String> S = set(p, k);
        if (on) S.add(v); else S.remove(v);
        StringBuilder b = new StringBuilder(); for (String x : S) { if (b.length() > 0) b.append('\n'); b.append(x); }
        p.edit().putString(k, b.toString()).apply();
    }

    static final int[] LIVE = {MetroStart.K_CLOCK, MetroStart.K_WX, MetroStart.K_CAL, MetroStart.K_MUSIC, MetroStart.K_DEPART, MetroStart.K_DEVS,
            MetroStart.K_FEED, MetroStart.K_BATT, MetroStart.K_STEPS, MetroStart.K_AURORA, MetroStart.K_ISS, MetroStart.K_MOON, MetroStart.K_TIMER,
            MetroStart.K_MAP, MetroStart.K_PHOTOS, MetroStart.K_RINGER, MetroStart.K_NETW, MetroStart.K_DARK};

    /** 0..1 for a live tile kind, by the rules */
    static float rule(Context c, int kind, HudRenderer.Data d, int situ, String[] cx) {
        Calendar k = Calendar.getInstance();
        int hr = k.get(Calendar.HOUR_OF_DAY);
        boolean weekend = k.get(Calendar.DAY_OF_WEEK) == Calendar.SATURDAY || k.get(Calendar.DAY_OF_WEEK) == Calendar.SUNDAY;
        boolean morning = hr >= 6 && hr < 10, evening = hr >= 18 && hr < 23, night = hr >= 23 || hr < 6;
        android.location.Location fx = Places.fix;
        String at = fx == null ? null : Places.at(c, fx);
        boolean home = "home".equals(at) || Situ.atHome(), out = at == null && !Situ.atHome() && fx != null;
        boolean dark = d != null && !MetroLock.isDay(d);
        boolean phones = Situ.headphones(), car = false;
        for (Devices.D dv : Devices.connected()) if (dv.kind == Devices.K_CAR) car = true;
        long now = System.currentTimeMillis();
        long nextEv = -1;
        if (d != null) for (int i = 0; i < Math.min(2, d.calN); i++) if (!d.calAll[i] && d.calB[i] > now) { nextEv = (d.calB[i] - now) / 60000; break; }
        int notes = Link.nKey.length;
        switch (kind) {
            case MetroStart.K_CLOCK: return 0.5f;
            case MetroStart.K_WX: return morning ? 0.8f : out ? 0.6f : evening && !weekend ? 0.45f : 0.35f;
            case MetroStart.K_CAL: return nextEv >= 0 && nextEv <= 60 ? 0.95f : nextEv >= 0 && nextEv <= 180 ? 0.7f : morning ? 0.6f : d != null && d.calN > 0 ? 0.3f : 0.05f;
            case MetroStart.K_MUSIC: return Link.mediaActive() ? 0.95f : car ? 0.9f : phones ? 0.8f : evening && home ? 0.45f : 0.2f;
            case MetroStart.K_DEPART: return situ == Situ.TRANSIT ? 1f : out && !car ? 0.6f : 0f;   // only away from home and work
            case MetroStart.K_DEVS: {
                if (!Devices.missingNow().isEmpty()) return 1f;
                for (Devices.D dv : Devices.connected()) if (dv.battery >= 0 && dv.battery <= 20) return 0.85f;
                return phones ? 0.45f : 0.1f;
            }
            case MetroStart.K_FEED: return notes >= 3 ? Math.min(0.85f, 0.4f + 0.05f * notes) : 0.15f;
            case MetroStart.K_BATT: return d != null && !d.charging && d.battery >= 0 && d.battery <= 20 ? 0.92f : d != null && d.charging ? 0.55f : 0.1f;
            case MetroStart.K_STEPS: return situ == Situ.MOVING ? 0.9f : evening ? 0.4f : 0.2f;
            case MetroStart.K_AURORA: return dark && d != null && d.aur == 2 ? 0.95f : dark && d != null && d.aur == 1 ? 0.6f : 0.02f;
            case MetroStart.K_ISS: return dark ? 0.4f : 0.05f;
            case MetroStart.K_MOON: return dark && night ? 0.3f : 0.02f;
            case MetroStart.K_DARK: return evening && !home ? 0.2f : 0.02f;
            case MetroStart.K_TIMER: return evening && home ? 0.35f : 0.12f;
            case MetroStart.K_MAP: return car ? 0.6f : out && situ == Situ.MOVING ? 0.5f : 0.05f;
            case MetroStart.K_PHOTOS: return weekend ? 0.3f : 0.08f;
            case MetroStart.K_RINGER: return nextEv >= 0 && nextEv <= 15 ? 0.7f : night ? 0.4f : 0.08f;
            case MetroStart.K_NETW: return out ? 0.15f : 0.05f;
            default: return 0;
        }
    }

    /** the page for now; prev is what is shown (for stickiness) */
    static ArrayList<MetroStart.Tile> build(MetroStart s, HudRenderer.Data d, int situ, ArrayList<MetroStart.Tile> prev) {
        Context c = s.l;
        SharedPreferences p = c.getSharedPreferences("hud", Context.MODE_PRIVATE);
        Morph.load(p); Morph.totals.clear();
        String[] cx = Morph.ctx(c, d);
        java.util.Set<String> pins = set(p, "nwPin"), hides = set(p, "nwHide");
        java.util.HashSet<String> was = new java.util.HashSet<String>();
        if (prev != null) for (MetroStart.Tile t : prev) was.add(Morph.key(t));
        final HashMap<Integer, Float> sc = new HashMap<Integer, Float>();
        for (int k : LIVE) {
            String key = "k:" + k;
            if (hides.contains(key)) continue;
            float v = 0.8f * rule(c, k, d, situ, cx) + 0.2f * Morph.usage(cx, key);
            if (pins.contains(key)) v += 1;
            if (was.contains(key)) v += STICK;
            sc.put(k, v);
        }
        ArrayList<MetroStart.Tile> L = new ArrayList<MetroStart.Tile>();
        java.util.HashSet<Integer> used = new java.util.HashSet<Integer>();
        // hero
        int start = s.startSitu(d, System.currentTimeMillis());
        if (start != 0 && start != Situ.TRANSIT) L.add(new MetroStart.Tile(MetroStart.K_SITU, MetroStart.S_WIDE, null));
        else {
            int hero = MetroStart.K_CLOCK; float hv = 0.9f;
            for (int k : new int[]{MetroStart.K_DEPART, MetroStart.K_MUSIC, MetroStart.K_CAL, MetroStart.K_DEVS, MetroStart.K_BATT, MetroStart.K_AURORA})
                if (sc.containsKey(k) && sc.get(k) - (was.contains("k:" + k) ? STICK : 0) >= hv) { hero = k; hv = sc.get(k); }
            if (hides.contains("k:" + hero)) hero = MetroStart.K_CLOCK;
            L.add(new MetroStart.Tile(hero, MetroStart.allowedSize(hero, MetroStart.S_WIDE) ? MetroStart.S_WIDE : MetroStart.S_MEDIUM, null));
            used.add(hero);
        }
        ArrayList<Integer> order = new ArrayList<Integer>(sc.keySet());
        java.util.Collections.sort(order, new java.util.Comparator<Integer>() { public int compare(Integer a, Integer b) { return Float.compare(sc.get(b), sc.get(a)); } });
        // context row: two medium (the clock first when it isn't the hero)
        int ctx = 0;
        if (!used.contains(MetroStart.K_CLOCK) && !hides.contains("k:" + MetroStart.K_CLOCK)) { L.add(new MetroStart.Tile(MetroStart.K_CLOCK, MetroStart.S_MEDIUM, null)); used.add(MetroStart.K_CLOCK); ctx++; }
        for (int k : order) {
            if (ctx >= 2) break;
            if (used.contains(k) || sc.get(k) < 0.25f) continue;
            L.add(new MetroStart.Tile(k, size(k, sc.get(k), MetroStart.S_MEDIUM), null));
            used.add(k); ctx++;
        }
        // apps: four for now (learnt), the most recent one or two among them
        ArrayList<String> keys = new ArrayList<String>();
        for (HudLauncher.App a : s.l.apps) if (!s.l.hidden(a) && !hides.contains("a:" + a.key)) keys.add(a.key);
        ArrayList<String> apps = new ArrayList<String>();
        for (String k : pins) if (k.startsWith("a:") && keys.contains(k.substring(2))) apps.add(k.substring(2));
        long nowMs = System.currentTimeMillis();
        HudLauncher.App recent = null;
        for (HudLauncher.App a : s.l.apps) if (keys.contains(a.key) && nowMs - a.last < 20 * 60000L && (recent == null || a.last > recent.last)) recent = a;
        if (recent != null && !apps.contains(recent.key)) apps.add(recent.key);
        for (String k : Morph.topApps(c, keys, 8)) { if (apps.size() >= 4) break; if (!apps.contains(k)) apps.add(k); }
        if (apps.size() < 4) {                                    // not learnt yet: the most frequent
            ArrayList<HudLauncher.App> fr = new ArrayList<HudLauncher.App>();
            for (HudLauncher.App a : s.l.apps) if (keys.contains(a.key)) fr.add(a);
            final long t0 = nowMs;
            java.util.Collections.sort(fr, new java.util.Comparator<HudLauncher.App>() { public int compare(HudLauncher.App x, HudLauncher.App y) { return Float.compare(y.now(t0), x.now(t0)); } });
            for (HudLauncher.App a : fr) { if (apps.size() >= 4) break; if (!apps.contains(a.key)) apps.add(a.key); }
        }
        for (int i = 0; i < Math.min(4, apps.size()); i++) {     // the app you're most likely to want grows to medium
            float u = Morph.usage(cx, "a:" + apps.get(i));
            L.add(new MetroStart.Tile(MetroStart.K_APP, i == 0 && u >= 0.6f ? MetroStart.S_MEDIUM : MetroStart.S_SMALL, apps.get(i)));
        }
        // more: up to four small live tiles
        int more = 0;
        for (int k : order) {
            if (more >= 4) break;
            if (used.contains(k) || sc.get(k) < 0.3f) continue;
            L.add(new MetroStart.Tile(k, size(k, sc.get(k), MetroStart.S_SMALL), null));
            used.add(k); more++;
        }
        return L;
    }

    /** size by importance: 0.85 and up wide, 0.55 and up medium, else small; never below the slot's own floor (the
     *  context row stays at least medium) and only sizes the tile allows */
    static int size(int kind, float score, int floor) {
        int want = score >= 0.85f ? MetroStart.S_WIDE : score >= 0.55f ? MetroStart.S_MEDIUM : MetroStart.S_SMALL;
        if (floor == MetroStart.S_MEDIUM && want == MetroStart.S_SMALL) want = MetroStart.S_MEDIUM;
        for (int z : new int[]{want, MetroStart.S_MEDIUM, MetroStart.S_SMALL, MetroStart.S_WIDE}) if (MetroStart.allowedSize(kind, z)) return z;
        return MetroStart.S_SMALL;
    }

    /** same tiles in the same places and sizes */
    static boolean same(ArrayList<MetroStart.Tile> a, ArrayList<MetroStart.Tile> b) {
        if (a == null || b == null || a.size() != b.size()) return false;
        for (int i = 0; i < a.size(); i++) if (!Morph.key(a.get(i)).equals(Morph.key(b.get(i))) || a.get(i).size != b.get(i).size) return false;
        return true;
    }
}
