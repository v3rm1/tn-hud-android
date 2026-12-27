package com.tokyonight.hud.live;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.ArrayList;
import java.util.Calendar;

/**
 * The weekday commute, learnt (pref cmOn): when you leave home on a weekday (Places.track) the minute is kept per
 * weekday (the last eight), and the stop you reach within 40 minutes of leaving (Transit finds it, within 150 m)
 * is counted. Two mornings at the same stop make it the usual one. Then, on a weekday at home from 45 minutes
 * before the usual time until 10 after, its next departures are fetched every two minutes (Entur), shown as the
 * departures tile on now and on the lock screen, and a late first bus (3 minutes or more) is a notification once
 * a morning. All of it stays on the phone; Entur only sees the stop's point, rounded as every departures query.
 */
final class Commute {
    static SharedPreferences sp(Context c) { return Prefs.of(c); }

    static final class Stop { String name; double lat, lon; int n; }

    static volatile String stop; static volatile ArrayList<Transit.Dep> deps = new ArrayList<Transit.Dep>();
    static volatile long fetchedAt; static volatile boolean busy;

    static boolean weekday(Calendar k) { int w = k.get(Calendar.DAY_OF_WEEK); return w != Calendar.SATURDAY && w != Calendar.SUNDAY; }

    /** left home (Places.track): the minute, for today's weekday */
    static void leftHome(Context c) {
        Calendar k = Calendar.getInstance();
        SharedPreferences p = sp(c);
        p.edit().putLong("cmLeftAt", System.currentTimeMillis()).apply();
        if (!weekday(k)) return;
        String key = "cmLeave_" + k.get(Calendar.DAY_OF_WEEK), L = p.getString(key, "");
        String nl = (k.get(Calendar.HOUR_OF_DAY) * 60 + k.get(Calendar.MINUTE)) + (L.isEmpty() ? "" : "," + L);
        String[] parts = nl.split(",");
        if (parts.length > 8) nl = android.text.TextUtils.join(",", java.util.Arrays.copyOf(parts, 8));
        p.edit().putString(key, nl).apply();
    }

    /** Transit found a stop near the fix: counted when it is soon after leaving home on a weekday (once a morning) */
    static void atStop(Context c, String name, double metres, double lat, double lon) {
        if (c == null || name == null || metres > 150) return;
        SharedPreferences p = sp(c);
        long left = p.getLong("cmLeftAt", 0), now = System.currentTimeMillis();
        Calendar k = Calendar.getInstance();
        if (now - left > 40 * 60000L || !weekday(k)) return;
        String day = k.get(Calendar.YEAR) + "-" + k.get(Calendar.DAY_OF_YEAR);
        if (day.equals(p.getString("cmStopDay", ""))) return;
        ArrayList<Stop> L = stops(c);
        Stop s = null;
        for (Stop x : L) if (x.name.equals(name)) s = x;
        if (s == null) { s = new Stop(); s.name = name; s.lat = lat; s.lon = lon; L.add(s); }
        s.n++;
        StringBuilder b = new StringBuilder();
        for (Stop x : L) { if (b.length() > 0) b.append('\n'); b.append(x.name.replace('|', ' ').replace('\n', ' ')).append('|').append(x.lat).append('|').append(x.lon).append('|').append(x.n); }
        p.edit().putString("cmStops", b.toString()).putString("cmStopDay", day).apply();
    }

    static ArrayList<Stop> stops(Context c) {
        ArrayList<Stop> L = new ArrayList<Stop>();
        for (String ln : sp(c).getString("cmStops", "").split("\n")) {
            String[] f = ln.split("\\|");
            if (f.length < 4) continue;
            try {
                Stop s = new Stop();
                s.name = f[0];
                s.lat = Double.parseDouble(f[1]);
                s.lon = Double.parseDouble(f[2]);
                s.n = Integer.parseInt(f[3]);
                L.add(s);
            } catch (NumberFormatException ignored) { }
        }
        return L;
    }

    /** the stop reached on two mornings or more, the most often */
    static Stop usual(Context c) {
        Stop best = null;
        for (Stop s : stops(c)) if (s.n >= 2 && (best == null || s.n > best.n)) best = s;
        return best;
    }

    /** today's usual leaving minute: this weekday's own (two or more), else weekdays' (three or more); -1 if unknown */
    static int leaveMin(Context c) {
        Calendar k = Calendar.getInstance();
        if (!weekday(k)) return -1;
        SharedPreferences p = sp(c);
        int[] a = mins(p.getString("cmLeave_" + k.get(Calendar.DAY_OF_WEEK), ""));
        if (a.length >= 2) return Places.median(a);
        int[] b = mins(p.getString("plLeave_home_w", ""));
        return b.length >= 3 ? Places.median(b) : -1;
    }

    static int[] mins(String s) {
        ArrayList<Integer> L = new ArrayList<Integer>();
        for (String x : s.split(",")) try { if (!x.isEmpty()) L.add(Integer.parseInt(x.trim())); } catch (NumberFormatException ignored) { }
        int[] a = new int[L.size()]; for (int i = 0; i < a.length; i++) a[i] = L.get(i);
        return a;
    }

    /** a weekday at home, from 45 minutes before the usual time to 10 after, with a usual stop */
    static boolean active(Context c) {
        if (c == null || !sp(c).getBoolean("cmOn", true) || !"home".equals(Places.nowAt)) return false;
        int lm = leaveMin(c);
        if (lm < 0 || usual(c) == null) return false;
        Calendar k = Calendar.getInstance();
        int m = k.get(Calendar.HOUR_OF_DAY) * 60 + k.get(Calendar.MINUTE);
        return m >= lm - 45 && m <= lm + 10;
    }

    /** the commute's departures when active and fetched in the last five minutes, else null */
    static ArrayList<Transit.Dep> now(Context c) {
        if (!active(c)) return null;
        refresh(c);
        return System.currentTimeMillis() - fetchedAt < 5 * 60000L && stop != null ? deps : null;
    }

    static void refresh(final Context c) {
        final Stop s = usual(c);
        if (s == null || busy || System.currentTimeMillis() - fetchedAt < 2 * 60000L || Transit.provider(s.lat, s.lon) != Transit.ENTUR) return;
        busy = true;
        Bg.thread(new Runnable() { public void run() {
            try {
                Object[] r = Transit.entur(s.lat, s.lon);
                if (r != null) {
                    @SuppressWarnings("unchecked") ArrayList<Transit.Dep> L = (ArrayList<Transit.Dep>) r[2];
                    stop = (String) r[0];
                    deps = L;
                    fetchedAt = System.currentTimeMillis();
                    MetroLock.kickNow();
                }
            } catch (Throwable ignored) { } finally { busy = false; }
        } }).start();
    }

    /** each minute (pull-down service): refresh while active, and warn once a morning when the bus you'd take is late */
    static void tick(Context c) {
        ArrayList<Transit.Dep> D = now(c);
        if (D == null || D.isEmpty()) return;
        Calendar k = Calendar.getInstance();
        int lm = leaveMin(c);
        long leaveAt = k.getTimeInMillis() + (lm - (k.get(Calendar.HOUR_OF_DAY) * 60 + k.get(Calendar.MINUTE))) * 60000L;
        Transit.Dep first = null;
        for (Transit.Dep d : D) if (d.at >= leaveAt) { first = d; break; }
        if (first == null || first.delay < 3) return;
        SharedPreferences p = sp(c);
        String day = k.get(Calendar.YEAR) + "-" + k.get(Calendar.DAY_OF_YEAR);
        if (day.equals(p.getString("cmWarned", ""))) return;
        p.edit().putString("cmWarned", day).apply();
        Alerts.notify(c, 7401, (first.line + " " + first.dest).trim() + " is " + first.delay + " min late",
                "From " + stop + ": leaves " + Days.hm(first.at) + " instead. You usually leave home about " + String.format(java.util.Locale.ROOT, "%02d:%02d", lm / 60, lm % 60) + ".");
    }

    /** a line for settings */
    static String describe(Context c) {
        Stop s = usual(c);
        int lm = leaveMin(c);
        if (s == null) return "Commute: still learning (two weekday mornings from the same stop)";
        return "Commute: " + s.name + " (" + s.n + " mornings)" + (lm >= 0 ? String.format(java.util.Locale.ROOT, " · usually leave %02d:%02d", lm / 60, lm % 60) : "");
    }
}
