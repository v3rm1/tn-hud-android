package com.tokyonight.hud.live;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.Locale;

/**
 * Gigs: three small challenges a week, made from your own numbers so they are a stretch, not a chore: a fifth more
 * climbing or walking than your usual week (the median of the last four), new ground on the explorer map, daylight,
 * evenings with less screen time than usual, earlier nights. Chosen per week (seeded by the week, so they stay put);
 * each one done pays its XP into the Level once.
 */
final class Gigs {
    static final class Gig { String id, text; float have, need; int xp; boolean done; String unit; }

    static SharedPreferences sp(Context c) { return Prefs.of(c); }

    static float median(ArrayList<Float> L, float def) {
        if (L.isEmpty()) return def;
        java.util.Collections.sort(L); return L.get(L.size() / 2);
    }

    /** this week's days from the history: {dayKey, bedtime, sleep, steps, screen, daylight} */
    static ArrayList<float[]> days(Context c, boolean thisWeek) {
        Calendar k = Calendar.getInstance(); k.setTimeInMillis(Moments.weekStart());
        int w0 = Moments.dayKey(k);
        ArrayList<float[]> out = new ArrayList<float[]>();
        for (String x : sp(c).getString("bdHist", "").split(";")) {
            String[] f = x.split(":");
            if (f.length != 6) continue;
            try {
                float[] v = new float[6]; for (int i = 0; i < 6; i++) v[i] = Float.parseFloat(f[i]);
                if (thisWeek == (v[0] >= w0)) out.add(v);
            } catch (NumberFormatException ignored) { }
        }
        return out;
    }

    static volatile ArrayList<Gig> shownW; static volatile long shownAt;

    /** week() for drawing and the rules: worked out at most once a minute (it reads every path of five weeks; the
     *  world tile asked for it on every frame) */
    static ArrayList<Gig> shown(Context c) {
        ArrayList<Gig> w = shownW;
        if (w != null && System.currentTimeMillis() - shownAt < 60000L) return w;
        w = week(c); shownW = w; shownAt = System.currentTimeMillis();
        return w;
    }

    static ArrayList<Gig> week(Context c) {
        ArrayList<Gig> pool = new ArrayList<Gig>();
        // climbing and walking: a fifth over the usual week
        ArrayList<Float> ups = new ArrayList<Float>(), kms = new ArrayList<Float>();
        for (int b = 1; b <= 4; b++) { float u = 0, km = 0; for (Tracker.Track t : Tracker.week(c, b)) { u += t.gain; km += t.km; } ups.add(u); kms.add(km); }
        float up = 0, km = 0; for (Tracker.Track t : Tracker.week(c, 0)) { up += t.gain; km += t.km; }
        Gig g = new Gig(); g.id = "climb"; g.need = Math.max(150, Math.round(median(ups, 0) * 1.2f / 50) * 50); g.have = up; g.xp = 120; g.unit = "M";
        g.text = "Climb " + Math.round(g.need) + " m this week"; pool.add(g);
        g = new Gig(); g.id = "walk"; g.need = Math.max(5, Math.round(median(kms, 0) * 1.2f)); g.have = km; g.xp = 90; g.unit = "KM";
        g.text = "Walk " + Math.round(g.need) + " km this week"; pool.add(g);
        g = new Gig(); g.id = "explore"; g.need = 25; g.have = Explore.newThisWeek(c); g.xp = 90; g.unit = "CELLS";
        g.text = "Explore 25 new blocks"; pool.add(g);
        // daylight, screen time and bedtime from the day history
        ArrayList<float[]> past = days(c, false), now = days(c, true);
        float dl = Body.daylightToday(c); for (float[] d : now) dl += Math.max(0, d[5]);
        g = new Gig(); g.id = "daylight"; g.need = 300; g.have = dl; g.xp = 60; g.unit = "MIN";
        g.text = "300 minutes of daylight"; pool.add(g);
        ArrayList<Float> scr = new ArrayList<Float>(), bed = new ArrayList<Float>();
        for (float[] d : past) { if (d[4] >= 0) scr.add(d[4]); if (d[1] >= 0) bed.add(d[1]); }
        if (scr.size() >= 7) {
            float lim = median(scr, 180) * 0.85f; int n = 0; for (float[] d : now) if (d[4] >= 0 && d[4] < lim) n++;
            g = new Gig(); g.id = "screen"; g.need = 3; g.have = n; g.xp = 90; g.unit = "DAYS";
            g.text = "3 days under " + Math.round(lim / 60) + " h " + Math.round(lim % 60) + " min of screen time"; pool.add(g);
        }
        if (bed.size() >= 7) {
            float lim = median(bed, 23 * 60) - 20; int n = 0; for (float[] d : now) if (d[1] >= 0 && d[1] <= lim) n++;
            int hh = Math.round(lim) / 60 % 24, mm = Math.round(lim) % 60;
            g = new Gig(); g.id = "early"; g.need = 3; g.have = n; g.xp = 90; g.unit = "NIGHTS";
            g.text = String.format(Locale.US, "3 nights in bed by %02d:%02d", hh, mm); pool.add(g);
        }
        java.util.Collections.shuffle(pool, new java.util.Random(Moments.weekStart()));
        ArrayList<Gig> out = new ArrayList<Gig>(pool.subList(0, Math.min(3, pool.size())));
        SharedPreferences p = sp(c);
        for (Gig x : out) x.done = p.getBoolean("gg_" + Moments.weekStart() + "_" + x.id, false) || x.have >= x.need;
        return out;
    }

    /** pays out the gigs done this week (once each) */
    static void tick(Context c) {
        SharedPreferences p = sp(c);
        if (!p.getBoolean("ggOn", true)) return;
        for (Gig g : week(c)) {
            String k = "gg_" + Moments.weekStart() + "_" + g.id;
            if (g.have >= g.need && !p.getBoolean(k, false)) { p.edit().putBoolean(k, true).apply(); Cyber.addXp(c, g.xp); }
        }
    }
}
