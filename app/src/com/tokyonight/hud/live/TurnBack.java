package com.tokyonight.hud.live;

import android.content.Context;

import java.util.ArrayList;
import java.util.Calendar;

/**
 * Turn back by (pref tbOn): on a walk or hike being recorded as a path (Tracker), when to turn round to be back
 * where you started before dark.
 *
 *   way back   the way you came, at your own pace: the time on the way out, less Naismith's allowance for the climbing
 *              (10 minutes per 100 m up), is your time on the flat; going back, the metres you came down are climbed
 *              instead, plus 10 % for tired legs.
 *   dark       civil dusk (the Sun 6 degrees down) where you are, then 10 minutes in hand.
 *   when       after 45 minutes out and 1 km or more from the start, while you are still heading away: a note 30
 *              minutes before ("Turn back by 16:05"), and at the time itself a long buzz and "Turn back now". Once
 *              each per walk; nothing once you are on your way back.
 */
final class TurnBack {
    private TurnBack() { }
    static final int NOTE_ID = 4807;
    static long toldFor, nowFor;

    static boolean on(Context c) { return Prefs.of(c).getBoolean("tbOn", true); }

    /** minutes back the way you came: out (minutes so far), up and down (metres climbed and descended so far) */
    static int backMin(float out, float up, float down) {
        float flat = Math.max(out * 0.4f, out - up * 0.1f);
        return Math.round((flat + down * 0.1f) * 1.1f);
    }

    /** {metres up, metres down} along a path's heights, ignoring wobbles under 3 m */
    static float[] climb(ArrayList<double[]> r) {
        float up = 0, dn = 0;
        double ref = Double.NaN;
        for (double[] q : r) {
            if (Double.isNaN(q[3]) || q[3] == 0) continue;
            if (Double.isNaN(ref)) { ref = q[3]; continue; }
            double d = q[3] - ref;
            if (d >= 3) { up += d; ref = q[3]; } else if (d <= -3) { dn -= d; ref = q[3]; }
        }
        return new float[]{up, dn};
    }

    /** each minute (ShadeService), after Tracker */
    static void tick(Context c) {
        ArrayList<double[]> r0 = Tracker.rec;
        if (!on(c) || r0 == null) return;
        ArrayList<double[]> r = new ArrayList<double[]>(r0);
        if (r.size() < 20) return;
        long now = System.currentTimeMillis(), start = Tracker.recStart;
        float out = (now - start) / 60000f;
        if (out < 45) return;
        double[] a = r.get(0), z = r.get(r.size() - 1);
        double far = 0;
        for (double[] q : r) far = Math.max(far, Transit.metres(a[1], a[2], q[1], q[2]));
        double here = Transit.metres(a[1], a[2], z[1], z[2]);
        if (here < 1000 || here < far - 300) return;                   // close to the start, or already on the way back
        Calendar k = Calendar.getInstance();
        k.set(Calendar.HOUR_OF_DAY, 0); k.set(Calendar.MINUTE, 0); k.set(Calendar.SECOND, 0); k.set(Calendar.MILLISECOND, 0);
        long dusk = Astro.twilight(k.getTimeInMillis(), z[1], z[2])[1];
        if (dusk <= 0 || dusk < now - 3 * 3600000L) return;          // no dusk today (midsummer up north), or long past
        float[] cl = climb(r);
        int back = backMin(out, cl[0], cl[1]);
        long by = dusk - (back + 10) * 60000L;
        String why = "Dark at " + Days.hm(dusk) + "; back the way you came takes about " + dur(back)
                + String.format(java.util.Locale.ROOT, " (%.1f km", Tracker.length(r)) + (cl[1] >= 50 ? ", " + Math.round(cl[1]) + " m to climb back" : "") + ").";
        if (now >= by && nowFor != start) {
            nowFor = start; toldFor = start;
            MetroFx.pattern(c, MetroFx.URGENT);
            Alerts.notify(c, NOTE_ID, "Turn back now", why, new android.content.Intent(c, TracksAct.class));
        } else if (now >= by - 30 * 60000L && toldFor != start) {
            toldFor = start;
            Alerts.notify(c, NOTE_ID, "Turn back by " + Days.hm(by), why, new android.content.Intent(c, TracksAct.class));
        }
    }

    static String dur(int m) { return m < 60 ? m + " min" : m / 60 + " h " + (m % 60 < 10 ? "0" : "") + m % 60; }
}
