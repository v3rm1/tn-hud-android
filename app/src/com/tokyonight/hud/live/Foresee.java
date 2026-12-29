package com.tokyonight.hud.live;

import android.content.Context;

import java.util.ArrayList;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Rules on what is expected (Trigger's events "before:15:leave work", "before:30:arrive home", "before:20:bed" and "wind"): "15 minutes
 * before I usually leave work, show my trains", "when I start winding down, extra dim". The time is that of today's plays (Forecast), so it
 * moves with the day; a rule runs once a day, and only on a day where the plays agree well enough: half of them within half an hour. The
 * evening begins to wind down an hour before your usual bedtime, at home. event and due are pure (ForeseeTest).
 */
final class Foresee {
    private Foresee() { }
    private static final long M = 60000L;

    private static final Pattern BEFORE = Pattern.compile("^(?:it is |it's )?(\\d{1,3}|an?|half an|a quarter of an) ?(minutes?|mins?|min|hours?|h) before (.+)$");
    private static final Pattern WHAT = Pattern.compile("^(?:i )?(?:usually |normally |probably |typically )(leave|go to bed|am in bed|go to sleep|get|arrive|come|am)(?: (?:at |to |in )?(?:the )?([\\p{L}][\\p{L}0-9 .'-]{1,24}))?$");
    /** a whole rule that begins with the time: "15 minutes before i usually leave work, tell me" */
    static final Pattern RULE = Pattern.compile("^((?:\\d{1,3}|an?|half an|a quarter of an) ?(?:minutes?|mins?|min|hours?|h) before .+?)(?:, then |, | then |: )(?:do |run |start |open |turn on |show )?(.{2,40})$");
    static final Pattern RULE_BACK = Pattern.compile("^(?:please )?(?:do |run |start |open |turn on |show )?(.{2,40}?),? ((?:\\d{1,3}|an?|half an|a quarter of an) ?(?:minutes?|mins?|min|hours?|h) before i (?:usually|normally|probably|typically) .+)$");

    /** the event some words name, or null */
    static String event(String w) {
        if (w.matches("(?:i )?(?:start (?:to wind|winding) down|begin (?:to wind|winding) down|am winding down)|(?:my |the )?(?:evening|day) winds down")) return "wind";
        Matcher m = BEFORE.matcher(w);
        if (!m.find()) return null;
        String n = m.group(1); int min = n.startsWith("half") ? 30 : n.startsWith("a quarter") ? 15 : n.startsWith("a") ? 60 : Integer.parseInt(n) * (m.group(2).startsWith("h") ? 60 : 1);
        if (!m.group(2).startsWith("h") && n.matches("an?") || min < 1 || min > 240) return null;
        Matcher q = WHAT.matcher(m.group(3));
        if (!q.find()) return null;
        String v = q.group(1), p = q.group(2);
        if (v.contains("bed") || v.contains("sleep")) return p == null ? "before:" + min + ":bed" : null;
        if (p == null) return null;
        return "before:" + min + (v.equals("leave") ? ":leave " : ":arrive ") + Trigger.placeWord(p);
    }

    static boolean is(String ev) { return ev.equals("wind") || ev.startsWith("before:"); }

    static String say(String ev) {
        if (ev.equals("wind")) return "I start winding down";
        String[] f = ev.split(":", 3);
        return f[1] + " minutes before I usually " + (f[2].equals("bed") ? "go to bed" : f[2].startsWith("arrive ") ? f[2].equals("arrive home") ? "get home" : "arrive at " + f[2].substring(7) : f[2]);
    }

    /** when what is expected happens in today's plays, 0: not today, or too unsure */
    static long when(Ahead.Plays p, String here, String what) {
        boolean go = what.startsWith("leave "); String place = what.substring(what.indexOf(' ') + 1); ArrayList<Long> T = new ArrayList<Long>();
        if (go != place.equalsIgnoreCase(here)) return 0;
        for (int i = 0; i < p.at.size(); i++) {
            long t = Long.MAX_VALUE;
            if (go) t = p.leave[i]; else for (int q = 0; q < p.at.get(i).length; q++) if (place.equalsIgnoreCase(p.at.get(i)[q])) { t = p.now + q * 15 * M; break; }
            T.add(t);
        }
        java.util.Collections.sort(T);
        long m = T.isEmpty() ? Long.MAX_VALUE : T.get(T.size() / 2); int near = 0;
        if (m == Long.MAX_VALUE) return 0;
        for (long t : T) if (t != Long.MAX_VALUE && Math.abs(t - m) <= 30 * M) near++;
        return near * 2 >= T.size() ? m : 0;
    }
    /** its time has come: so many minutes before, and not long over */
    static boolean due(long at, int min, long now) { return at > 0 && now >= at - min * M && now < at + 5 * M; }

    // ---------------------------------------------------------------- on the phone

    private static boolean winding;
    /** each minute */
    static void tick(Context c) {
        ArrayList<String[]> L = Trigger.rules(c); long now = System.currentTimeMillis(), day = Spend.dayStart(now - 5 * 3600000L); boolean wind = false;
        for (String[] r : L) wind |= r[0].equals("wind");
        if (wind) {
            boolean w = Density.decide(false, "home".equals(Places.nowAt), Usual.minute(now), Learn.sleep(c, now)) == Density.LAST;
            if (w && !winding && once(c, "wind", day)) Trigger.fire(c, "wind");
            winding = w;
        }
        for (String[] r : L) {
            if (!r[0].startsWith("before:")) continue;
            String[] f = r[0].split(":", 3); long at = 0;
            if (f[2].equals("bed")) at = Learn.sleep(c, now) == null ? 0 : Learn.bedtime(c, day);
            else { Ahead.Plays p = Forecast.plays(); if (p != null) at = when(p, Forecast.here(), f[2]); }
            if (due(at, Integer.parseInt(f[1]), now) && once(c, r[0], day)) Trigger.fire(c, r[0]);
        }
    }
    private static boolean once(Context c, String ev, long day) {
        if (Prefs.of(c).getLong("fsDay_" + ev, 0) == day) return false;
        Prefs.of(c).edit().putLong("fsDay_" + ev, day).apply();
        return true;
    }

    /** when a rule on what is expected would run today, for the answer as it is made */
    static String today(Context c, String ev) {
        if (ev.equals("wind")) return Learn.sleep(c, System.currentTimeMillis()) == null ? "It needs your usual bedtime, known after five nights." : "It runs at home, an hour before your usual bedtime, " + Trace.clock(Learn.sleep(c, System.currentTimeMillis())[0] % 1440) + ".";
        String[] f = ev.split(":", 3);
        if (f[2].equals("bed")) { int[] s = Learn.sleep(c, System.currentTimeMillis()); return s == null ? "It needs your usual bedtime, known after five nights." : "Tonight that is " + Trace.clock((s[0] - Integer.parseInt(f[1]) + 1440) % 1440) + "."; }
        Ahead.Plays p = Forecast.plays();
        if (p == null) return "It needs about a week of your days first; until then it doesn't run.";
        long at = when(p, Forecast.here(), f[2]);
        return at == 0 ? "Today the time is not sure enough yet; it runs once a day, when it is." : "Today that is about " + Day.hm(at - Integer.parseInt(f[1]) * M) + ". It moves with your day.";
    }

    /** the next departures as a notification, for a rule (Actions "trains") */
    static String trains(final Context c) {
        final android.location.Location f = Places.fix;
        if (f == null) return "No position yet";
        Bg.run(new Runnable() { public void run() {
            try {
                Object[] r = Transit.board(f.getLatitude(), f.getLongitude());
                if (r == null) { Alerts.notify(c, "trains".hashCode(), "Next departures", "No stop within 500 m."); return; }
                @SuppressWarnings("unchecked") ArrayList<Transit.Dep> L = Transit.catchable((ArrayList<Transit.Dep>) r[2], (Double) r[1]); StringBuilder b = new StringBuilder(); int n = 0;
                for (Transit.Dep d : L) if (n++ < 5) b.append(b.length() == 0 ? "" : "\n").append(Day.hm(d.at)).append("  ").append(d.line).append(' ').append(d.dest).append(d.delay > 0 ? ", " + d.delay + " min late" : "");
                Alerts.notify(c, "trains".hashCode(), "From " + r[0], b.length() == 0 ? "Nothing leaves soon." : b.toString());
            } catch (Exception e) { Incidents.fail(c, "departures for a rule", e); }
        } });
        return "The next departures come as a notification";
    }
}
