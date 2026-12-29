package com.tokyonight.hud.live;

import java.util.List;
import java.util.Locale;

/** What is different today, in a few words, or null: still here though you are usually gone, or a much quieter or busier day on the phone than
 *  the same weekday before. Said at the right of the line above the day's rows, nothing more. Pure (DiffersTest). */
final class Differs {
    private Differs() { }
    private static final long D = 86400000L;

    static String gone(List<Ahead.Stay> past, String here, long since, long now) {
        int n = 0, over = 0;
        if (here.equals("out") || here.equals("home") && Usual.minute(now) >= 1200) return null;
        for (Ahead.Stay s : past) {
            int d = Math.abs(Usual.minute(s.at) - Usual.minute(since)); d = Math.min(d, 1440 - d);
            if (s.weight < 0.3 || !s.place.equals(here) || Usual.weekend(s.at) != Usual.weekend(since) || d > 150) continue;
            n++;
            if (s.end - s.at <= now - since) over++;
        }
        return n >= 8 && over >= 0.9 * n ? "usually gone by now" : null;
    }

    /** opens: when an app was opened, in order */
    static String pace(List<Long> opens, long now) {
        if (Usual.minute(now) < 600 || opens.isEmpty()) return null;
        int today = 0, weeks = 0, min = Integer.MAX_VALUE, max = 0; long day = Spend.dayStart(now);
        for (long t : opens) if (t >= day && t <= now) today++;
        for (int w = 1; w <= 4; w++) {
            long a = Spend.dayStart(day - 7 * w * D + D / 2), b = a + (now - day); int n = 0;
            if (a < opens.get(0)) break;
            for (long t : opens) if (t >= a && t <= b) n++;
            weeks++;
            min = Math.min(min, n);
            max = Math.max(max, n);
        }
        if (weeks < 3 || min < 8) return null;
        String name = new java.text.SimpleDateFormat("EEEE", Locale.UK).format(new java.util.Date(now));
        return today < 0.6 * min ? "quietest " + name + " in " + weeks + " weeks" : today > 1.5 * max ? "busiest " + name + " in " + weeks + " weeks" : null;
    }
}
