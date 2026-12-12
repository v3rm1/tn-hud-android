package com.tokyonight.hud.live;

import android.content.Context;

import java.util.Calendar;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Ask as a verb for the home: "show yesterday", "go to last friday", "show me 3 days ago", "show the day I walked most" scrub the
 * dial to that day (up to a week either way, as its own scrub does), which scrolls the timeline to it and puts the dock's rows on it,
 * for ten seconds or until a touch. Nothing new is drawn: the request composes the views the dial's scrub already drives.
 * Parsed without the model (Brain.quickParse); the superlative is looked up in the kept paths (Tracker) over the last week.
 */
final class Show {
    private Show() { }

    static final String[] DAYS = {"sunday", "monday", "tuesday", "wednesday", "thursday", "friday", "saturday"};
    static final String[] NUM = {"zero", "one", "two", "three", "four", "five", "six", "seven"};
    static final String N = "(\\d{1,2}|a|one|two|three|four|five|six|seven)";
    static final String VERB = "^(?:show|go to|go back to|take me to|jump to|back to|open)(?: me)?(?: the)?(?: (?:day|dial|timeline|home|calendar))?(?: (?:on|for|of|at|from))? ";
    static final Pattern DAY = Pattern.compile(VERB + "(today|yesterday|tomorrow|(?:the )?day before yesterday|" + N + " days? (?:ago|back|before)|in " + N + " days?|(?:(?:last|next|on|this) )?(?:"
            + "monday|tuesday|wednesday|thursday|friday|saturday|sunday))$");
    static final Pattern BACK = Pattern.compile("^(?:go )?(back|forward|ahead) " + N + " days?$");
    static final Pattern MOST = Pattern.compile("^(?:show|find|go to|take me to)(?: me)?(?: the)?(?: day)?(?: that| when| where)?(?: i)? (?:walked|hiked|ran|rode|cycled|moved) (?:the )?(?:most|furthest|farthest|longest)(?: this week| lately| recently| last week)?$"
            + "|^(?:show|find|go to|take me to)(?: me)?(?: my)? (?:longest|furthest|farthest) (?:walk|hike|run|ride)(?: this week| lately| recently| last week)?$");

    static int num(String s) {
        if (s.equals("a")) return 1;
        for (int i = 0; i < NUM.length; i++) if (NUM[i].equals(s)) return i;
        return Integer.parseInt(s);
    }

    /** the day offset a request names (today 0, up to a week either way), or Integer.MIN_VALUE when it names none. weekday: Calendar.DAY_OF_WEEK of today */
    static int offset(String l, int weekday) {
        Matcher m = DAY.matcher(l);
        if (m.find()) {
            String d = m.group(1);
            if (d.equals("today")) return 0;
            if (d.equals("yesterday")) return -1;
            if (d.equals("tomorrow")) return 1;
            if (d.endsWith("day before yesterday")) return -2;
            Matcher a = Pattern.compile("^" + N + " days? (?:ago|back|before)$").matcher(d);
            if (a.find()) return -Math.min(7, num(a.group(1)));
            a = Pattern.compile("^in " + N + " days?$").matcher(d);
            if (a.find()) return Math.min(7, num(a.group(1)));
            for (int i = 0; i < 7; i++) if (d.endsWith(DAYS[i])) {
                int diff = (i + 1) - weekday;                                   // Calendar: Sunday 1
                if (d.startsWith("next")) return diff > 0 ? diff : diff + 7;
                if (diff > 0) diff -= 7;                                         // on, last, none: the one just gone (a week back for today's own name)
                return diff == 0 ? (d.startsWith("last") ? -7 : 0) : diff;
            }
        }
        m = BACK.matcher(l);
        if (m.find()) { int n = Math.min(7, num(m.group(2))); return m.group(1).equals("back") ? -n : n; }
        return Integer.MIN_VALUE;
    }

    /** the parse for Brain.quickParse, or null: {"intent","show","day",n} or {"intent","show","how","most"} */
    static Object[] parse(String l) {
        int off = offset(l, Calendar.getInstance().get(Calendar.DAY_OF_WEEK));
        if (off != Integer.MIN_VALUE) return new Object[]{"intent", "show", "day", off};
        if (MOST.matcher(l).find()) return new Object[]{"intent", "show", "how", "most"};
        return null;
    }

    /** the day in the last week with the most path kilometres: {offset, minute of the day it began, km, kind} or null */
    static Object[] most(Context c) {
        long today = HomeData.dayStart();
        double[] km = new double[8]; long[] at = new long[8]; float[] best = new float[8]; String[] kind = new String[8];
        for (Tracker.Track t : Tracker.tracks(c)) {
            int back = (int) Math.round((today - Spend.dayStart(t.start)) / 86400000.0);
            if (back < 0 || back > 7) continue;
            km[back] += t.km;
            if (t.km > best[back]) { best[back] = t.km; at[back] = t.start; kind[back] = t.kind; }
        }
        int b = -1;
        for (int i = 0; i <= 7; i++) if (km[i] > 0.2 && (b < 0 || km[i] > km[b])) b = i;
        if (b < 0) return null;
        long ms = at[b] - Spend.dayStart(at[b]);
        return new Object[]{-b, ms, km[b], kind[b] == null ? "path" : kind[b]};
    }

    /** scrubs the dial (and so the timeline and the dock) to a day, at a time of it; false when the home isn't up */
    static boolean run(final int day, final long atMs) {
        final HomeDial d = HomeDial.last == null ? null : HomeDial.last.get();
        if (d == null) return false;
        d.post(new Runnable() { public void run() { d.showDay(day, atMs); } });
        return true;
    }

    static String label(int day) {
        if (day == 0) return "today";
        if (day == -1) return "yesterday";
        if (day == 1) return "tomorrow";
        Calendar k = Calendar.getInstance(); k.add(Calendar.DAY_OF_YEAR, day);
        return new java.text.SimpleDateFormat("EEEE d MMM", Locale.UK).format(k.getTime());
    }

    static String answer(int day, String extra) {
        return "Showing " + label(day) + (extra == null ? "" : ": " + extra) + ". Touch the dial to come back.";
    }
}
