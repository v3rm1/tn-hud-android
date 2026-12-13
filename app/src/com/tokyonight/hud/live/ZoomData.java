package com.tokyonight.hud.live;

import java.util.ArrayList;
import java.util.Calendar;

/**
 * The timeline's zoom (pinch together on it: the day becomes the week, the week the month; spread to go back): the sampler's calendar grid (the six weeks
 * round this month, Data.evB/evE/evT/evAll) as a busy figure for each day, the minutes of timed events that fall on it (an event over midnight is split), how
 * many events, and the first two titles. The week shows seven rows of bars, the month a heat map; a tap on a day opens it on the timeline (a week either way)
 * or the calendar app. Plain arithmetic, no Android classes (tested).
 */
final class ZoomData {
    private ZoomData() { }

    static final class Day { long minutes; int events, all; final ArrayList<String> titles = new ArrayList<String>(); }

    /** one entry per day from gridStart (a midnight) for days days; events as the sampler reads them */
    static Day[] compute(long[] b, long[] e, boolean[] all, String[] t, int n, long gridStart, int days) {
        Day[] D = new Day[days];
        for (int i = 0; i < days; i++) D[i] = new Day();
        long DAY = 86400000L;
        for (int i = 0; i < n && i < b.length; i++) {
            long from = b[i], to = Math.max(e[i], b[i]);
            int d0 = (int) Math.floor((from - gridStart) / (double) DAY), d1 = (int) Math.floor((Math.max(from, to - 1) - gridStart) / (double) DAY);
            for (int d = Math.max(0, d0); d <= Math.min(days - 1, d1); d++) {
                Day x = D[d];
                x.events++;
                if (all != null && all[i]) x.all++;
                else {
                    long a = Math.max(from, gridStart + d * DAY), z = Math.min(to, gridStart + (d + 1) * DAY);
                    if (z > a) x.minutes += (z - a) / 60000L;
                }
                if (x.titles.size() < 2 && t != null && i < t.length && t[i] != null && !t[i].isEmpty()) x.titles.add(t[i]);
            }
        }
        return D;
    }

    /** how strongly to colour a day: 0 for nothing, up to 1 at eight hours of events (an all-day only day counts as a little) */
    static float heat(Day d) {
        if (d.events == 0) return 0f;
        return Math.max(0.12f, Math.min(1f, d.minutes / 480f));
    }

    /** midnight of the Monday of the week that holds t */
    static long weekStart(long t) {
        Calendar k = Calendar.getInstance(); k.setTimeInMillis(t);
        k.set(Calendar.HOUR_OF_DAY, 0); k.set(Calendar.MINUTE, 0); k.set(Calendar.SECOND, 0); k.set(Calendar.MILLISECOND, 0);
        k.add(Calendar.DAY_OF_YEAR, -((k.get(Calendar.DAY_OF_WEEK) + 5) % 7));
        return k.getTimeInMillis();
    }

    /** midnight of the Monday that starts the grid of t's month (the sampler's grid) */
    static long gridStart(long t) {
        Calendar k = Calendar.getInstance(); k.setTimeInMillis(t);
        k.set(Calendar.DAY_OF_MONTH, 1); k.set(Calendar.HOUR_OF_DAY, 0); k.set(Calendar.MINUTE, 0); k.set(Calendar.SECOND, 0); k.set(Calendar.MILLISECOND, 0);
        k.add(Calendar.DAY_OF_YEAR, -((k.get(Calendar.DAY_OF_WEEK) + 5) % 7));
        return k.getTimeInMillis();
    }

    /** the days between two midnights (rounded, so a day of 23 or 25 hours counts once) */
    static int daysBetween(long a, long b) { return (int) Math.round((b - a) / 86400000.0); }

    /** the month's day count */
    static int daysIn(long t) { Calendar k = Calendar.getInstance(); k.setTimeInMillis(t); return k.getActualMaximum(Calendar.DAY_OF_MONTH); }
}
