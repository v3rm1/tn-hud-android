package com.tokyonight.hud.live;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.Locale;

/**
 * Two reasons to go out.
 *
 * The dry window: the next stretch without rain in the radar nowcast (Sky.series, 5-minute steps about two hours
 * ahead), cut short by dusk (the sun 6 degrees under the flat horizon, civil twilight) and by the next calendar event
 * (less 10 minutes to get back). Nothing is fetched here; the nowcast is already kept fresh for the rain tile.
 *
 * Walked so far: the kilometres of every recorded walk and run (rides left out), kept as a running total because
 * the paths themselves are deleted after 90 days, measured against straight-line distances from home to places
 * (and a few fixed ones: a marathon, the length of Norway, round the Earth, the Moon).
 */
final class Outside {
    // ================================================================ the dry window
    static final class Win { long from, to; String until; boolean rainNow, dark; String event; }

    static Win window(Context c, HudRenderer.Data d) {
        float[] s = Sky.series; long t0 = Sky.seriesAt, now = System.currentTimeMillis();
        if (s == null || s.length < 2 || now - Sky.rainChecked > 40 * 60000L) return null;
        int i0 = (int) Math.max(0, Math.min(s.length - 1, (now - t0) / 300000L));
        int a = i0; while (a < s.length && s[a] >= 0.25f) a++;
        if (a >= s.length) return null;                                // rain right through the nowcast
        int b = a; while (b < s.length && s[b] < 0.25f) b++;
        Win w = new Win();
        w.rainNow = a > i0;
        w.from = Math.max(now, t0 + a * 300000L);
        if (b < s.length) { w.to = t0 + b * 300000L; w.until = "rain"; } else { w.to = t0 + s.length * 300000L; w.until = "open"; }
        android.location.Location f = Places.fix;
        if (f != null) {
            if (Astro.pos(Astro.SUN, w.from, f.getLatitude(), f.getLongitude())[0] < -6) w.dark = true;
            else for (long t = w.from; t < w.to; t += 120000L)
                if (Astro.pos(Astro.SUN, t, f.getLatitude(), f.getLongitude())[0] < -6) { w.to = t; w.until = "dark"; break; }
        }
        if (d != null) for (int i = 0; i < Math.min(2, d.calN); i++) {
            if (d.calAll[i] || d.calE[i] <= w.from) continue;
            if (d.calB[i] <= w.from) return null;                       // busy now
            long busy = d.calB[i] - 10 * 60000L;
            if (busy < w.to) { w.to = busy; w.until = "event"; w.event = d.calT[i]; }
            break;
        }
        return w.to - w.from >= 15 * 60000L ? w : null;
    }

    // ================================================================ walked so far
    static final class Mark { final String name; final double km; Mark(String n, double k) { name = n; km = k; } }

    static final Object[][] TOWNS = {
            {"Arendal", 58.4615, 8.7724}, {"Kristiansand", 58.1467, 7.9956}, {"Oslo", 59.9139, 10.7522}, {"Bergen", 60.3913, 5.3221},
            {"Copenhagen", 55.6761, 12.5683}, {"Trondheim", 63.4305, 10.3951}, {"Berlin", 52.5200, 13.4050}, {"London", 51.5074, -0.1278},
            {"Paris", 48.8566, 2.3522}, {"Tromsø", 69.6492, 18.9553}, {"Rome", 41.9028, 12.4964}};

    /** the milestones, shortest first: towns measured from home (as the crow flies), and the fixed ones */
    static java.util.ArrayList<Mark> marks(Context c) {
        java.util.ArrayList<Mark> M = new java.util.ArrayList<Mark>();
        M.add(new Mark("a marathon", 42.195));
        M.add(new Mark("the length of Norway", Transit.metres(57.9823, 7.0475, 71.1710, 25.7838) / 1000));   // Lindesnes to Nordkapp
        M.add(new Mark("round the Earth", 40075));
        M.add(new Mark("to the Moon", 384400));
        double[] h = Places.place(c, "home");
        if (h != null) for (Object[] t : TOWNS) {
            double km = Transit.metres(h[0], h[1], (Double) t[1], (Double) t[2]) / 1000;
            if (km >= 15) M.add(new Mark("home to " + t[0], km));
        }
        java.util.Collections.sort(M, new java.util.Comparator<Mark>() { public int compare(Mark a, Mark b) { return Double.compare(a.km, b.km); } });
        return M;
    }

    /** the running total in km (adds each finished walk or run once) */
    static synchronized float walked(Context c) {
        SharedPreferences p = c.getSharedPreferences("hud", Context.MODE_PRIVATE);
        float tot = p.getFloat("wkKm", 0); long upTo = p.getLong("wkUpTo", 0), since = p.getLong("wkSince", 0);
        long now = System.currentTimeMillis(), newest = upTo; float add = 0;
        for (Tracker.Track t : Tracker.tracks(c)) {
            if (t.end <= upTo || "RIDE".equals(t.kind) || now - t.end < 15 * 60000L) continue;   // a path still being written waits
            add += t.km; newest = Math.max(newest, t.end);
            if (since == 0 || t.start < since) since = t.start;
        }
        if (add > 0) {
            Mark before = passed(c, tot), after = passed(c, tot + add);
            SharedPreferences.Editor e = p.edit().putFloat("wkKm", tot + add).putLong("wkUpTo", newest).putLong("wkSince", since);
            if (after != null && (before == null || after.km > before.km)) e.putLong("wkPassedAt", now);
            e.apply();
            tot += add;
        }
        return tot;
    }

    static long since(Context c) { return c.getSharedPreferences("hud", Context.MODE_PRIVATE).getLong("wkSince", 0); }
    static boolean justPassed(Context c) { return System.currentTimeMillis() - c.getSharedPreferences("hud", Context.MODE_PRIVATE).getLong("wkPassedAt", 0) < 86400000L; }

    static Mark passed(Context c, double km) { Mark m = null; for (Mark x : marks(c)) if (x.km <= km) m = x; return m; }
    static Mark next(Context c, double km) { for (Mark x : marks(c)) if (x.km > km) return x; return null; }

    static String pct(double km, Mark m) { return String.format(Locale.US, "%d %%", (int) Math.floor(km * 100 / m.km)); }
}
