package com.tokyonight.hud.live;

import android.content.Context;
import android.content.Intent;
import android.provider.AlarmClock;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.Locale;
import java.util.TimeZone;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Seamless Clock Bridge to Samsung Clock + compact 1-line pinned world-clock strip for the WORLD view:
 *   - dock "timer 10 pasta" / "alarm 7:15" fires Samsung Clock silently (EXTRA_SKIP_UI=true)
 *   - dock "tz add nyc" / "tz rm nyc" / "tz" manages pinned cities (pref "wcCities")
 */
final class WorldClock {
    private WorldClock() { }

    static final String PREF = "wcCities";
    static final Pattern TIMER = Pattern.compile("^(\\d{1,4})(?:\\s*(s|sec|m|min|h|hr))?(?:\\s+(.+))?$", Pattern.CASE_INSENSITIVE);
    static final Pattern ALARM = Pattern.compile("^(\\d{1,2}):(\\d{2})(?:\\s+(.+))?$");

    static ArrayList<String> cities(Context c) {
        ArrayList<String> L = new ArrayList<String>();
        for (String s : Prefs.str(c, PREF, "").split(",")) {
            String t = s.trim().toLowerCase(Locale.ROOT);
            if (!t.isEmpty() && KbTools.TZ.containsKey(t) && !L.contains(t)) L.add(t);
        }
        return L;
    }

    static String manage(Context c, String arg) {
        String w = arg == null ? "" : arg.trim().toLowerCase(Locale.ROOT);
        ArrayList<String> L = cities(c);
        if (w.isEmpty()) {
            String ln = line(c, System.currentTimeMillis());
            return ln.isEmpty() ? "No pinned cities. Add one: tz add nyc  (london, oslo, berlin, tokyo, india, sydney, nyc, la)" : ln;
        }
        if (w.startsWith("add ")) {
            String city = w.substring(4).trim();
            if (!KbTools.TZ.containsKey(city)) return "Unknown city/zone: " + city;
            if (!L.contains(city)) L.add(city);
            save(c, L);
            return "Pinned " + city.toUpperCase(Locale.ROOT) + "  \u00b7  " + line(c, System.currentTimeMillis());
        }
        if (w.startsWith("rm ") || w.startsWith("del ")) {
            String city = w.substring(w.indexOf(' ') + 1).trim();
            if (L.remove(city)) { save(c, L); return "Removed " + city.toUpperCase(Locale.ROOT); }
            return "Not pinned: " + city;
        }
        if (KbTools.TZ.containsKey(w)) return formatOne(w, System.currentTimeMillis());
        return "Usage: tz  |  tz add <city>  |  tz rm <city>";
    }

    static void save(Context c, ArrayList<String> L) {
        StringBuilder b = new StringBuilder();
        for (String s : L) { if (b.length() > 0) b.append(','); b.append(s); }
        Prefs.of(c).edit().putString(PREF, b.toString()).apply();
    }

    static String formatOne(String city, long now) {
        String id = KbTools.TZ.get(city.toLowerCase(Locale.ROOT));
        if (id == null) return "";
        SimpleDateFormat df = new SimpleDateFormat("HH:mm", Locale.US);
        df.setTimeZone(TimeZone.getTimeZone(id));
        return city.toUpperCase(Locale.ROOT) + " " + df.format(new Date(now));
    }

    /** compact 1-line strip for WORLD view, or empty when no cities are pinned */
    static String line(Context c, long now) {
        ArrayList<String> L = cities(c);
        if (L.isEmpty()) return "";
        StringBuilder b = new StringBuilder();
        for (String city : L) {
            if (b.length() > 0) b.append("  \u00b7  ");
            b.append(formatOne(city, now));
        }
        return b.toString();
    }

    /** fires Samsung Clock silently via AlarmClock.ACTION_SET_TIMER */
    static String setTimer(Context c, String arg) {
        Matcher m = TIMER.matcher(arg == null ? "" : arg.trim());
        if (!m.find()) return "Usage: timer 10 pasta  or  timer 90s";
        int n = Integer.parseInt(m.group(1));
        String u = m.group(2) == null ? "m" : m.group(2).toLowerCase(Locale.ROOT);
        int sec = u.startsWith("h") ? n * 3600 : u.startsWith("s") ? n : n * 60;
        String lbl = m.group(3) == null ? "" : m.group(3).trim();
        Intent i = new Intent(AlarmClock.ACTION_SET_TIMER)
                .putExtra(AlarmClock.EXTRA_LENGTH, sec)
                .putExtra(AlarmClock.EXTRA_SKIP_UI, true)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        if (!lbl.isEmpty()) i.putExtra(AlarmClock.EXTRA_MESSAGE, lbl);
        try { c.startActivity(i); return "Timer set: " + Ops.dur(sec * 1000L) + (lbl.isEmpty() ? "" : " (" + lbl + ")"); }
        catch (Throwable t) { return "No clock app"; }
    }

    /** fires Samsung Clock silently via AlarmClock.ACTION_SET_ALARM */
    static String setAlarm(Context c, String arg) {
        Matcher m = ALARM.matcher(arg == null ? "" : arg.trim());
        if (!m.find()) return "Usage: alarm 7:15  or  alarm 06:30 gym";
        int hh = Integer.parseInt(m.group(1)), mm = Integer.parseInt(m.group(2));
        if (hh < 0 || hh > 23 || mm < 0 || mm > 59) return "Invalid time";
        String lbl = m.group(3) == null ? "" : m.group(3).trim();
        Intent i = new Intent(AlarmClock.ACTION_SET_ALARM)
                .putExtra(AlarmClock.EXTRA_HOUR, hh)
                .putExtra(AlarmClock.EXTRA_MINUTES, mm)
                .putExtra(AlarmClock.EXTRA_SKIP_UI, true)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        if (!lbl.isEmpty()) i.putExtra(AlarmClock.EXTRA_MESSAGE, lbl);
        try { c.startActivity(i); return String.format(Locale.US, "Alarm set for %02d:%02d%s", hh, mm, lbl.isEmpty() ? "" : " (" + lbl + ")"); }
        catch (Throwable t) { return "No clock app"; }
    }
}
