package com.tokyonight.hud.live;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.ArrayList;

/**
 * Forecasts earn how firmly they are drawn. About once an hour TN-HUD notes what it expects (the charge three hours on, rain in two,
 * the app you usually open now, when you usually leave) and later compares it with what happened. The last 40 results per kind
 * (pref pfLog_*, a 1 or a 0 each) firm a line up or thin it out (Sure), and a row's menu tells its record. What can't be judged
 * (a charge in between, no radar reading then, a chance of rain near even) isn't counted. Kept on the phone.
 */
final class Proof {
    private Proof() { }

    enum What { BATTERY, RAIN, LEAVE, USUAL }

    static final int KEPT = 40, ENOUGH = 8;
    static final long HOUR = 3600000L;

    static volatile String[] logs = new String[What.values().length];

    // ---------------------------------------------------------------------------------------------- the record

    static String add(String log, boolean right) {
        String s = (log == null ? "" : log) + (right ? '1' : '0');
        return s.length() > KEPT ? s.substring(s.length() - KEPT) : s;
    }

    static int right(String log) { int n = 0; for (int i = 0; log != null && i < log.length(); i++) if (log.charAt(i) == '1') n++; return n; }

    /** how a line is drawn once its record is known: under eight results as it was, then wrong half the time or more a guess, right 85 % proven */
    static int sure(int base, String log) {
        int n = log == null ? 0 : log.length();
        if (n < ENOUGH || base == Sure.MEASURED) return base;
        double r = right(log) / (double) n;
        if (r <= 0.5) return Sure.GUESS;
        if (base == Sure.GUESS) return r >= 0.7 ? Sure.FORECAST : Sure.GUESS;
        return r >= 0.85 ? Sure.PROVEN : Sure.FORECAST;
    }

    static What of(String key) {
        String k = key == null ? "" : key.replaceFirst("~\\d+$", "");
        if (k.equals("rain") || k.equals("wx") || k.equals("dry-window") || k.equals("dry-spell")) return What.RAIN;
        if (k.equals("battery") || k.equals("cell")) return What.BATTERY;
        if (k.equals("go-home-/-to-work")) return What.LEAVE;
        return k.equals("usual") ? What.USUAL : null;
    }

    static int adjust(int base, String key) { What w = of(key); return w == null ? base : sure(base, logs[w.ordinal()]); }

    /** "right 17 of the last 20 times", or null while there is no record */
    static String line(String key) {
        What w = of(key); String l = w == null ? null : logs[w.ordinal()];
        return l == null || l.isEmpty() ? null : "right " + right(l) + " of the last " + l.length() + (l.length() == 1 ? " time" : " times");
    }

    // ---------------------------------------------------------------------------------------------- judging

    /** a chance of rain says wet from 65 %, dry to 35 %; between them it says nothing (-1) */
    static int says(float pop) { return pop >= 65 ? 1 : pop <= 35 ? 0 : -1; }

    /** the charge lies in the band, three points either side */
    static boolean charge(int is, int lo, int hi) { return is >= lo - 3 && is <= hi + 3; }

    /** left within a quarter of an hour of the usual minute; -1: didn't leave */
    static boolean left(int minute, int usual) { return minute >= 0 && Math.abs(minute - usual) <= 15; }

    // ---------------------------------------------------------------------------------------------- on the phone

    static void load(SharedPreferences p) {
        String[] l = new String[What.values().length];
        for (What w : What.values()) l[w.ordinal()] = p.getString("pfLog_" + w.name(), "");
        logs = l;
    }

    /** each minute: settle what is due, note what is expected now */
    static void tick(Context c) {
        SharedPreferences p = Prefs.of(c);
        load(p);
        HudRenderer.Data d = HudBus.data;
        long now = System.currentTimeMillis();
        String was = p.getString("pfWait", "");
        StringBuilder keep = new StringBuilder();
        SharedPreferences.Editor e = p.edit(); boolean judged = false;
        for (String ln : was.split("\n")) {                              // what|due|noted|payload
            String[] f = ln.split("\\|", 4);
            if (f.length < 4) continue;
            What w = What.valueOf(f[0]); long due = Long.parseLong(f[1]);
            if (w == What.BATTERY && d != null && d.charging) continue;    // charged since: nothing to judge
            if (now < due) { keep.append(ln).append('\n'); continue; }
            Boolean ok = now - due > 20 * 60000L && w != What.USUAL && w != What.LEAVE ? null : judge(c, d, w, Long.parseLong(f[2]), now, f[3]);
            if (ok == null) continue;
            e.putString("pfLog_" + w.name(), add(p.getString("pfLog_" + w.name(), ""), ok)); judged = true;
        }
        for (What w : What.values()) {
            if (keep.indexOf(w.name() + "|") >= 0 && w != What.BATTERY || now - p.getLong("pfAt_" + w.name(), 0) < HOUR) continue;
            String[] x = expect(c, d, w, now);                           // {due, payload}
            if (x == null) continue;
            keep.append(w.name()).append('|').append(x[0]).append('|').append(now).append('|').append(x[1]).append('\n');
            e.putLong("pfAt_" + w.name(), now);
        }
        if (judged || !keep.toString().equals(was)) { e.putString("pfWait", keep.toString()).apply(); if (judged) load(p); }
    }

    private static String[] expect(Context c, HudRenderer.Data d, What w, long now) {
        switch (w) {
            case BATTERY: {
                float[] cone = Depart.cone(c, d);
                return cone == null || d.battery < 20 ? null : new String[]{String.valueOf(now + 3 * HOUR), Sure.left(d.battery, 3, cone[1]) + "," + Sure.left(d.battery, 3, cone[3])};
            }
            case RAIN: {
                int i = HomeOne.hourAt(d, now + 2 * HOUR);
                if (i < 0 || d.hrPop == null || i >= d.hrPop.length || says(d.hrPop[i]) < 0) return null;
                return new String[]{String.valueOf(d.hrT[i] + HOUR / 2), String.valueOf(says(d.hrPop[i]))};
            }
            case LEAVE: {
                int u = Commute.leaveMin(c), m = Usual.minute(now);
                return u < 0 || m > u - 20 || m < u - 180 || !"home".equals(Places.nowAt) ? null : new String[]{String.valueOf(now + (u - m + 45) * 60000L), String.valueOf(u)};
            }
            default: return Usual.pkg == null ? null : new String[]{String.valueOf(now + HOUR), Usual.pkg};
        }
    }

    /** whether it came true; null when it can't be told */
    private static Boolean judge(Context c, HudRenderer.Data d, What w, long noted, long now, String x) {
        switch (w) {
            case BATTERY: {
                String[] b = x.split(",");
                return d == null ? null : charge(d.battery, Integer.parseInt(b[0]), Integer.parseInt(b[1]));
            }
            case RAIN: {
                float[] s = Sky.series;
                if (s == null || now - Sky.rainChecked > 20 * 60000L) return null;
                int i = (int) ((now - Sky.seriesAt) / 300000L);
                return i < 0 || i >= s.length ? null : (s[i] >= 0.25f) == x.equals("1");
            }
            case LEAVE: {
                long at = Prefs.of(c).getLong("cmLeftAt", 0);
                return left(at >= noted ? Usual.minute(at) : -1, Integer.parseInt(x));
            }
            default: {
                android.app.usage.UsageStatsManager um = (android.app.usage.UsageStatsManager) c.getSystemService(Context.USAGE_STATS_SERVICE);
                if (um == null) return null;
                android.app.usage.UsageEvents ev = um.queryEvents(noted, noted + HOUR);
                android.app.usage.UsageEvents.Event e = new android.app.usage.UsageEvents.Event();
                boolean any = false;
                while (ev.hasNextEvent()) {
                    ev.getNextEvent(e);
                    if (e.getEventType() != android.app.usage.UsageEvents.Event.MOVE_TO_FOREGROUND) continue;
                    if (x.equals(e.getPackageName())) return true;
                    any |= !c.getPackageName().equals(e.getPackageName());
                }
                return any ? false : null;                                 // the phone wasn't used: says nothing
            }
        }
    }

    /** a row that opens nothing shows its record when tapped */
    static void details(ArrayList<HomeData.Row> R) {
        for (HomeData.Row r : R) { String l = r.open != null || Sure.of(r) == Sure.MEASURED ? null : line(r.key); if (l != null) r.detail.add(new Object[]{l, null}); }
    }
}
