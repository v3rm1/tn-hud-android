package com.tokyonight.hud.live;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.Calendar;
import java.util.Locale;
import java.util.TimeZone;

/**
 * Jet-lag plan (pref jlOn), for a trip (Trips.next) whose time zone is 3 hours or more from home's.
 *
 *   before     the body clock moves about an hour a day, so for up to 3 days before you leave (one day fewer than the
 *              hours, at most 3) bed and the alarm move an hour a day towards the destination: going east, the smart
 *              alarm rings that much earlier (SmartAlarm) and the evening shutdown comes that much earlier (Day);
 *              going west, the note says to stay up and sleep in. Each evening one note says tonight's bedtime and
 *              tomorrow's alarm.
 *   there      once the phone is on the destination's time, each morning a note says when to get daylight and when to
 *              keep it dim, until the body clock has caught up. The body's low point (Tmin) is taken as 3 hours
 *              before your usual wake-up; light in the hours after it moves the clock earlier, light in the hours
 *              before it moves it later. The clock is taken to catch up 1 hour a day going east and 1.5 going west;
 *              9 hours or more east is crossed the other way round (westward, later), which is easier on the body.
 * Home's zone is kept while you are at home (pref jlHome); your usual wake-up from your alarm (pref jlWake, minutes).
 */
final class JetLag {
    private JetLag() { }
    static final int NOTE_ID = 4805;

    static SharedPreferences sp(Context c) { return Prefs.of(c); }
    static boolean on(Context c) { return sp(c).getBoolean("jlOn", true); }

    // ---------------------------------------------------------------- the plan (pure, tested)

    /** days of shifting before you leave for a difference of d hours (east > 0) */
    static int preDays(float d) { float a = Math.abs(d); return a < 3 ? 0 : Math.min(3, (int) Math.floor(a) - 1); }

    /** how far (minutes, earlier < 0) bed the evening before and the alarm on the morning of a day n days before the
     *  start are moved; 0 outside the plan */
    static int shiftMin(float d, int n) {
        int p = preDays(d);
        if (p == 0 || n < 0 || n >= p) return 0;
        return (p - n) * 60 * (d > 0 ? -1 : 1);
    }

    /** the direction the body clock is moved: >0 east (earlier), <0 west (later); 9 h or more east goes west round */
    static float way(float d) { return d >= 9 ? d - 24 : d; }

    /**
     * light on the n-th day there (0 the day you arrive), in local minutes from midnight:
     * {seekFrom, seekTo, avoidFrom, avoidTo}, each pair -1 when it falls in your sleep; null once caught up.
     * wake: your usual wake-up (minutes); pre: the hours already shifted before you left.
     */
    static int[] light(float d, int wake, int pre, int n) {
        float w = way(d);
        float gap = Math.abs(w) - pre - n * (w > 0 ? 1f : 1.5f);
        if (gap <= 0.5f) return null;
        int tmin = wake - 180;                                       // where it will be once you have caught up
        int body = Math.round(tmin + (w > 0 ? gap : -gap) * 60);    // where it is now, in local time
        int[] seek, avoid;
        if (w > 0) { seek = new int[]{body, body + 300}; avoid = new int[]{body - 300, body}; }   // advance: light after Tmin
        else { seek = new int[]{body - 300, body}; avoid = new int[]{body, body + 300}; }         // delay: light before it
        int[] s = awake(seek, wake), a = awake(avoid, wake);
        return new int[]{s[0], s[1], a[0], a[1]};
    }

    /** the part of a window (minutes, any day) within your waking day (wake to wake + 16 h): {from, to} or {-1, -1} */
    static int[] awake(int[] win, int wake) {
        int from = mod(win[0] - wake), to = from + (win[1] - win[0]);
        int f = Math.max(from, 0), t = Math.min(to, 960);
        if (to > 1440) { f = 0; t = Math.min(to - 1440, 960); }      // wraps into the next waking day
        if (t - f < 30) return new int[]{-1, -1};
        return new int[]{mod(wake + f), mod(wake + t)};
    }

    static int mod(int m) { m %= 1440; return m < 0 ? m + 1440 : m; }
    static String hm(int m) { return String.format(Locale.ROOT, "%d:%02d", m / 60, m % 60); }

    /** hours the trip's zone is ahead of home's at the trip's start; 0 when either is unknown */
    static float diff(Context c, Trips.Trip t) {
        if (t == null || t.tz == null) return 0;
        TimeZone dz = TimeZone.getTimeZone(t.tz);
        if (!dz.getID().equals(t.tz)) return 0;                     // an unknown id comes back as GMT
        TimeZone home = TimeZone.getTimeZone(sp(c).getString("jlHome", TimeZone.getDefault().getID()));
        long at = (long) t.start * 86400000L + 12 * 3600000L;
        return (dz.getOffset(at) - home.getOffset(at)) / 3600000f;
    }

    static int wake(Context c) { return sp(c).getInt("jlWake", 7 * 60); }

    /** minutes the alarm on the day of time t moves (earlier < 0) */
    static int alarmShift(Context c, long t) {
        if (!on(c)) return 0;
        Trips.Trip tr = Trips.next(c);
        if (tr == null) return 0;
        return shiftMin(diff(c, tr), tr.start - Days.day(t));
    }

    /** minutes tonight's bedtime moves (the plan for tomorrow morning's alarm) */
    static int tonight(Context c) { return alarmShift(c, System.currentTimeMillis() + 86400000L); }

    // ---------------------------------------------------------------- AlertJob, every 15 minutes
    static void tick(Context c) {
        if (!on(c)) return;
        SharedPreferences p = sp(c);
        long now = System.currentTimeMillis();
        int today = Days.day(now);
        Trips.Trip t = Trips.next(c);
        Calendar k = Calendar.getInstance();
        int h = k.get(Calendar.HOUR_OF_DAY);
        android.location.Location f = Places.fix;
        if ((t == null || today < t.start - 3) && f != null && "home".equals(Places.at(c, f))) {   // at home, not about to leave
            SharedPreferences.Editor e = p.edit().putString("jlHome", TimeZone.getDefault().getID());
            Object[] y = SmartAlarm.yours(c);
            if (y != null) { k.setTimeInMillis((Long) y[0]); int m = k.get(Calendar.HOUR_OF_DAY) * 60 + k.get(Calendar.MINUTE); if (m >= 4 * 60 && m <= 11 * 60) e.putInt("jlWake", m); }
            e.apply();
        }
        if (t == null) return;
        float d = diff(c, t);
        if (preDays(d) == 0) return;
        String where = t.dest + " " + (d > 0 ? "+" : "−") + fmtH(Math.abs(d));
        int wake = wake(c);
        // before: the evening note
        int sh = tonight(c);
        if (sh != 0 && h >= 18 && p.getInt("jlEve", -1) != today) {
            p.edit().putInt("jlEve", today).apply();
            int pd = preDays(d), step = Math.abs(sh) / 60;
            int bed = mod(wake - 8 * 60 + sh), al = mod(wake + sh);
            String txt = sh < 0
                    ? "Bed by " + hm(bed) + " tonight; TN-HUD rings at " + hm(al) + " tomorrow. Bright light soon after you wake, dim screens and lights from " + hm(mod(bed - 120)) + "."
                    : "Stay up until " + hm(bed) + " tonight and sleep in until " + hm(al) + " if you can. Light in the evening, keep the morning dim.";
            Alerts.notify(c, NOTE_ID, "Jet lag · " + where + " · step " + step + " of " + pd, txt, new android.content.Intent(c, TripAct.class));
        }
        // there: the morning note, once the phone keeps the destination's time
        if (today < t.start || today > t.end) return;
        TimeZone dz = TimeZone.getTimeZone(t.tz);
        if (dz.getOffset(now) != TimeZone.getDefault().getOffset(now)) return;
        if (p.getString("jlArrTrip", "").equals(t.id) == false) p.edit().putString("jlArrTrip", t.id).putInt("jlArr", today).apply();
        int n = today - p.getInt("jlArr", today);
        int m = h * 60 + k.get(Calendar.MINUTE);
        if (p.getInt("jlMorn", -1) == today || m < Math.min(wake, 9 * 60) - 60 && n > 0) return;
        int[] L = light(d, wake, preDays(d), n);
        p.edit().putInt("jlMorn", today).apply();
        if (L == null) return;
        String txt = (L[0] < 0 ? "" : "Get daylight " + hm(L[0]) + "–" + hm(L[1]) + " (outside, or by a window). ")
                + (L[2] < 0 ? "" : "Keep it dim " + hm(L[2]) + "–" + hm(L[3]) + ": sunglasses outside, screens low.");
        if (txt.isEmpty()) return;
        Alerts.notify(c, NOTE_ID, "Body clock · day " + (n + 1) + " in " + t.dest, txt.trim(), new android.content.Intent(c, TripAct.class));
    }

    static String fmtH(float h) { return h == Math.floor(h) ? (int) h + " h" : String.format(Locale.ROOT, "%.1f h", h); }
}
