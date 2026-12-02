package com.tokyonight.hud.live;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.HashMap;
import android.os.SystemClock;

/**
 * Auto-morphing start (pref msMorph): the home tab rearranges itself for right now.
 *
 * Context: the part of the day (night, morning, day, evening, late), weekday or weekend, the place (home Wi-Fi, another
 * known Wi-Fi, out), headphones, and the situation (Situ). Usage: every app or tile opened from start or the app list is
 * counted for the context it was opened in (pref mfUse, decaying by half every three weeks); a context with few counts
 * borrows from the broader ones (place and part of day, part of day, everything). Live tiles add hints of their own:
 * departures near a stop, the calendar before an event, music with headphones, the sky after dark, and so on.
 *
 * What changes: nothing of your own layout. Up to two tiles from your other tabs and pivots (and the dynamic departures
 * and devices tiles) sit on top while their score is high, shown but not saved; stacks show their best face; the app
 * list's top row is "for now".
 */
final class Morph {
    static boolean on(SharedPreferences p) { return p.getBoolean("msMorph", true); }

    // ---------------------------------------------------------------- context
    static String[] ctx(Context c, HudRenderer.Data d) {
        Calendar k = Calendar.getInstance();
        k.setTimeInMillis(System.currentTimeMillis() + Compose.offset);   // a peek an hour ahead asks about then
        int hr = k.get(Calendar.HOUR_OF_DAY), dow = k.get(Calendar.DAY_OF_WEEK);
        String part = hr < 6 ? "n" : hr < 10 ? "m" : hr < 17 ? "d" : hr < 22 ? "e" : "l";
        String week = dow == Calendar.SATURDAY || dow == Calendar.SUNDAY ? "W" : "w";
        String w = Devices.wifiNow, home = Devices.app == null ? null : Devices.home(Devices.app);
        String pid = Places.placeId(c);                           // home, work, a frequent place or out, from a fresh fix
        String place = pid != null ? pid : w == null ? "o" : w.equals(home) ? "h" : "k";
        String ph = Situ.headphones() ? "+" : "";
        // most specific first; scores back off to the broader keys
        return new String[]{place + part + week + ph, place + part + week, place + part, part, "*", "@" + place};   // the last: the place alone, whatever the time
    }

    // ---------------------------------------------------------------- usage
    static HashMap<String, float[]> use;                          // "ctx|key" -> {count, day}
    static final HashMap<String, Float> totals = new HashMap<String, Float>();   // per context, for one arrangement

    static synchronized void load(SharedPreferences p) {
        if (use != null) return;
        use = new HashMap<String, float[]>();
        for (String ln : p.getString("mfUse", "").split("\n")) {
            int a = ln.lastIndexOf('|'), b = ln.lastIndexOf('|', a - 1);
            if (a <= 0 || b <= 0) continue;
            try { use.put(ln.substring(0, b), new float[]{Float.parseFloat(ln.substring(b + 1, a)), Float.parseFloat(ln.substring(a + 1))}); } catch (NumberFormatException ignored) { }
        }
    }

    static synchronized void save(SharedPreferences p) {
        StringBuilder b = new StringBuilder();
        for (java.util.Map.Entry<String, float[]> e : use.entrySet()) {
            if (e.getValue()[0] < 0.05f) continue;
            if (b.length() > 0) b.append('\n');
            b.append(e.getKey()).append('|').append(e.getValue()[0]).append('|').append((int) e.getValue()[1]);
        }
        p.edit().putString("mfUse", b.toString()).apply();
    }

    static float today() { return System.currentTimeMillis() / 86400000f; }

    /** the count for ctx|key, decayed to today (half-life 21 days) */
    static float count(String ctx, String key) {
        float[] v = use.get(ctx + "|" + key);
        if (v == null) return 0;
        return v[0] * (float) Math.pow(0.5, Math.max(0, today() - v[1]) / 21.0);
    }

    /** an app or tile opened now: counted in every level of the current context */
    static void record(Context c, String key) {
        if (key == null) return;
        SharedPreferences p = c.getSharedPreferences("hud", Context.MODE_PRIVATE);
        load(p);
        float t = today();
        long now = System.currentTimeMillis();
        synchronized (Morph.class) {
            totals.clear();
            for (String k : ctx(c, HudBus.data)) bump(k, key, t);
            Features.record(c, key, t);                            // every feature of the moment learns it too
            if (!key.startsWith("-")) {
                if (lastKey == null) { lastKey = p.getString("mfLast", null); lastAt = p.getLong("mfLastAt", 0); }
                if (lastKey != null && !lastKey.equals(key) && now - lastAt < CHAIN_MS) bump("N" + lastKey, key, t);   // what follows what
                Calendar k = Calendar.getInstance();
                bump("R" + k.get(Calendar.DAY_OF_WEEK) + "_" + k.get(Calendar.HOUR_OF_DAY), key, t);                 // weekday and hour
                lastKey = key; lastAt = now;
                p.edit().putString("mfLast", key).putLong("mfLastAt", now).apply();
            }
        }
        save(p);
    }

    static void bump(String ctx, String key, float t) { use.put(ctx + "|" + key, new float[]{count(ctx, key) + 1, t}); }

    // ---------------------------------------------------------------- routines: what follows what, and weekly habits
    static final long CHAIN_MS = 15 * 60000L;
    static String lastKey; static long lastAt;

    /** how often key followed the last thing opened (within 15 min of it), decayed; 0 when nothing was opened lately */
    static float chain(Context c, String key) {
        if (lastKey == null) { SharedPreferences p = c.getSharedPreferences("hud", Context.MODE_PRIVATE); lastKey = p.getString("mfLast", null); lastAt = p.getLong("mfLastAt", 0); }
        if (lastKey == null || System.currentTimeMillis() + Compose.offset - lastAt > CHAIN_MS || lastKey.equals(key)) return 0;
        return count("N" + lastKey, key);
    }

    /** opens of key on this weekday in this hour or the next (a habit shows a little before its time), decayed */
    static float rhythm(String key) {
        Calendar k = Calendar.getInstance();
        k.setTimeInMillis(System.currentTimeMillis() + Compose.offset);
        int dow = k.get(Calendar.DAY_OF_WEEK), hr = k.get(Calendar.HOUR_OF_DAY);
        return Math.max(count("R" + dow + "_" + hr, key), count("R" + dow + "_" + ((hr + 1) % 24), key));
    }

    /** opens counted in a context: below a dozen it is still being learnt */
    static float total(String ctx) {
        Float tt = totals.get(ctx);
        if (tt != null) return tt;
        float sum = 0;
        for (java.util.Map.Entry<String, float[]> e : use.entrySet()) if (e.getKey().startsWith(ctx + "|")) sum += count(ctx, e.getKey().substring(ctx.length() + 1));
        totals.put(ctx, sum);
        return sum;
    }

    /** 0..1: how much key belongs to now, from usage, backing off from the specific context to the broad ones */
    static float usage(String[] cx, String key) {
        float s = 0, w = 0;
        float[] weight = {1f, 0.7f, 0.45f, 0.25f, 0.1f, 0.35f};
        for (int i = 0; i < cx.length; i++) {
            float n = count(cx[i], key);
            if (n <= 0) { w += weight[i] * 0.15f; continue; }
            Float tt = totals.get(cx[i]);
            if (tt == null) {
                float sum = 0;
                for (java.util.Map.Entry<String, float[]> e : use.entrySet()) if (e.getKey().startsWith(cx[i] + "|")) sum += count(cx[i], e.getKey().substring(cx[i].length() + 1));
                totals.put(cx[i], tt = sum);
            }
            float tot = tt;
            float share = n / Math.max(1, tot);
            float conf = Math.min(1, tot / 12f);                  // a context needs a dozen opens before it is trusted
            s += weight[i] * conf * Math.min(1, share * 4); w += weight[i] * conf;
        }
        return w <= 0 ? 0 : Math.min(1, s / w);
    }

    // ---------------------------------------------------------------- hints for live tiles
    static float hint(MetroStart.Tile t, HudRenderer.Data d, String[] cx, int situ) {
        long now = System.currentTimeMillis();
        boolean out = cx[0].startsWith("o"), dark = d != null && !MetroLock.isDay(d);
        char part = cx[3].charAt(0);
        switch (t.kind) {
            case MetroStart.K_DEPART: {                           // only away from home and work (more than 200 m)
                if (situ == Situ.TRANSIT) return 1f;
                android.location.Location f = Devices.app == null ? null : Places.fix;
                if (f != null && Places.at(Devices.app, f) != null) return 0.02f;
                return out ? 0.55f : 0.1f;
            }
            case MetroStart.K_DEVS: return !Devices.missingNow().isEmpty() ? 1f : Situ.headphones() ? 0.35f : 0.1f;
            case MetroStart.K_MUSIC: return Link.mediaActive() ? 0.9f : Situ.headphones() ? 0.7f : 0.15f;
            case MetroStart.K_CAL: {
                if (d == null) return 0.2f;
                for (int i = 0; i < Math.min(2, d.calN); i++) if (!d.calAll[i] && d.calB[i] > now && d.calB[i] - now < 2 * 3600000L) return 0.95f;
                return part == 'm' ? 0.5f : 0.2f;
            }
            case MetroStart.K_WX: return part == 'm' ? 0.7f : out ? 0.45f : 0.2f;
            case MetroStart.K_TIMER: return part == 'e' && cx[0].startsWith("h") ? 0.4f : 0.15f;
            case MetroStart.K_AURORA: case MetroStart.K_DARK: case MetroStart.K_ISS: case MetroStart.K_MOON: case MetroStart.K_CLOUD:
                return dark ? (d != null && d.aur == 2 ? 1f : 0.45f) : 0.05f;
            case MetroStart.K_BATT: case MetroStart.K_POWER: return d != null && !d.charging && d.battery >= 0 && d.battery <= 20 ? 0.9f : 0.1f;
            case MetroStart.K_STEPS: return situ == Situ.MOVING ? 0.9f : 0.15f;
            case MetroStart.K_MAP: return out ? 0.5f : 0.1f;
            case MetroStart.K_FEED: return Link.nKey.length > 3 ? 0.5f : 0.2f;
            default: return -1;                                   // no hint: usage alone decides
        }
    }

    static String key(MetroStart.Tile t) { return t.kind == MetroStart.K_APP ? "a:" + t.key : "k:" + t.kind + (t.key == null ? "" : ":" + t.key); }

    static float score(MetroStart.Tile t, HudRenderer.Data d, String[] cx, int situ) {
        float u = usage(cx, key(t)), h = hint(t, d, cx, situ);
        return h < 0 ? u : 0.55f * h + 0.45f * u;
    }

    // ---------------------------------------------------------------- arrangement
    static final class Shape { MetroStart.Tile t; int size; boolean guest; }

    /**
     * Suggestions for the home tab: up to two tiles from elsewhere (other tabs, pivots, the dynamic tiles) that score
     * high now. The home tab itself never moves or resizes; stacks on it show the face that fits now (unless flipped in the
     * last minute).
     */
    static ArrayList<MetroStart.Tile> suggest(Context c, ArrayList<MetroStart.Tile> base, ArrayList<MetroStart.Tile> guests, HudRenderer.Data d, int situ) {
        SharedPreferences p = c.getSharedPreferences("hud", Context.MODE_PRIVATE);
        load(p);
        totals.clear();
        String[] cx = ctx(c, d);
        for (MetroStart.Tile src : base) {
            if (src.stack == null || src.stack.isEmpty() || SystemClock.uptimeMillis() - src.faceAt < 60000) continue;
            int best = 0; float bs = score(src, d, cx, situ);
            for (int f = 0; f < src.stack.size(); f++) { float v = score(src.stack.get(f), d, cx, situ); if (v > bs) { bs = v; best = f + 1; } }
            src.face = best;
        }
        ArrayList<MetroStart.Tile> g = new ArrayList<MetroStart.Tile>();
        final HashMap<MetroStart.Tile, Float> sc = new HashMap<MetroStart.Tile, Float>();
        for (MetroStart.Tile t : guests) {
            boolean dup = false;
            for (MetroStart.Tile b : base) if (b.kind == t.kind && (b.key == null ? t.key == null : b.key.equals(t.key))) { dup = true; break; }
            float v = score(t, d, cx, situ);
            if (!dup && v >= 0.7f) { g.add(t); sc.put(t, v); }
        }
        java.util.Collections.sort(g, new java.util.Comparator<MetroStart.Tile>() { public int compare(MetroStart.Tile a, MetroStart.Tile b) { return Float.compare(sc.get(b), sc.get(a)); } });
        ArrayList<MetroStart.Tile> out = new ArrayList<MetroStart.Tile>();
        for (int i = 0; i < Math.min(2, g.size()); i++) {
            MetroStart.Tile src = g.get(i);
            MetroStart.Tile m = new MetroStart.Tile(src.kind, MetroStart.allowedSize(src.kind, MetroStart.S_MEDIUM) ? MetroStart.S_MEDIUM : src.size, src.key);
            m.guest = true;
            out.add(m);
        }
        return out;
    }

    /** the app list's "for now" row: apps by usage in this context */
    static ArrayList<String> topApps(Context c, ArrayList<String> keys, int max) {
        SharedPreferences p = c.getSharedPreferences("hud", Context.MODE_PRIVATE);
        load(p);
        final String[] cx = ctx(c, HudBus.data);
        totals.clear();
        final HashMap<String, Float> s = new HashMap<String, Float>();
        for (String k : keys) { float v = usage(cx, "a:" + k); if (v > 0.05f) s.put(k, v); }
        ArrayList<String> L = new ArrayList<String>(s.keySet());
        java.util.Collections.sort(L, new java.util.Comparator<String>() { public int compare(String a, String b) { return Float.compare(s.get(b), s.get(a)); } });
        return new ArrayList<String>(L.subList(0, Math.min(max, L.size())));
    }
}
