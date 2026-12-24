package com.tokyonight.hud.live;

import android.content.Context;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.Locale;

/**
 * The evening card: what tomorrow looks like, from the calendar, the forecast and when you usually leave. First event, when to
 * leave, events that overlap, what to wear (and rain around the time you leave), and the first free hour. lines() is pure.
 */
final class Tomorrow {
    private Tomorrow() { }

    /** one event: begin, end (ms), all-day, title */
    static final class Ev { long b, e; boolean allDay; String t; Ev(long b, long e, boolean allDay, String t) { this.b = b; this.e = e; this.allDay = allDay; this.t = t == null ? "" : t.trim(); } }

    static String hm(long t) { Calendar k = Calendar.getInstance(); k.setTimeInMillis(t); return String.format(Locale.US, "%02d:%02d", k.get(Calendar.HOUR_OF_DAY), k.get(Calendar.MINUTE)); }

    /**
     * dayStart: midnight of tomorrow (ms); leaveMin: minutes after midnight you usually leave on that weekday, or -1;
     * hrT/hrTemp/hrPop: the hourly forecast (may be null); now: for the wear line. The first line is the headline.
     */
    static ArrayList<String> lines(long dayStart, ArrayList<Ev> events, int leaveMin, long[] hrT, float[] hrTemp, float[] hrPop, long now) {
        ArrayList<String> out = new ArrayList<String>();
        long dayEnd = dayStart + 86400000L;
        ArrayList<Ev> E = new ArrayList<Ev>();
        for (Ev e : events) if (!e.allDay && e.b >= dayStart && e.b < dayEnd) E.add(e);
        java.util.Collections.sort(E, new java.util.Comparator<Ev>() { public int compare(Ev a, Ev b) { return Long.compare(a.b, b.b); } });
        for (Ev e : events) if (e.allDay && e.b < dayEnd && e.e > dayStart && !e.t.isEmpty()) out.add("all day: " + e.t);
        if (E.isEmpty()) out.add(0, "no events");
        else {
            out.add(0, E.size() + (E.size() == 1 ? " event" : " events") + ", first " + hm(E.get(0).b) + " " + E.get(0).t);
            for (int i = 1; i < E.size(); i++) if (E.get(i).b < E.get(i - 1).e && E.get(i - 1).e > E.get(i - 1).b)
                out.add("clash: " + hm(E.get(i - 1).b) + " " + E.get(i - 1).t + " and " + hm(E.get(i).b) + " " + E.get(i).t);
        }
        long leaveAt = leaveMin >= 0 ? dayStart + leaveMin * 60000L : 0;
        if (leaveAt > 0) out.add("leave about " + hm(leaveAt));
        if (hrT != null && hrTemp != null) {
            float lo = Float.NaN; long rainFrom = 0; float popAtLeave = -1;
            for (int i = 0; i < hrT.length && i < hrTemp.length; i++) {
                if (hrT[i] < dayStart + 7 * 3600000L || hrT[i] > dayStart + 21 * 3600000L) continue;      // the waking day
                if (!Float.isNaN(hrTemp[i])) lo = Float.isNaN(lo) ? hrTemp[i] : Math.min(lo, hrTemp[i]);
                float p = hrPop != null && i < hrPop.length ? hrPop[i] : 0;
                if (rainFrom == 0 && p >= 50) rainFrom = hrT[i];
                if (leaveAt > 0 && hrT[i] <= leaveAt && hrT[i] + 3600000L > leaveAt) popAtLeave = p;
            }
            if (!Float.isNaN(lo)) out.add("wear: " + Wear.pick(lo, 0, rainFrom, dayStart - 1));
            if (popAtLeave >= 50) out.add("rain when you leave (" + Math.round(popAtLeave) + " %)");
        }
        long free = firstFree(E, dayStart + 8 * 3600000L, dayStart + 20 * 3600000L, 60 * 60000L);
        if (free > 0) out.add("first free hour: " + hm(free));
        return out;
    }

    /** the start of the first gap of at least min ms between from and to that no event covers; 0 when none */
    static long firstFree(ArrayList<Ev> sorted, long from, long to, long min) {
        long at = from;
        for (Ev e : sorted) {
            if (e.e <= at) continue;
            if (e.b - at >= min) return at;
            at = Math.max(at, e.e);
            if (at >= to) return 0;
        }
        return to - at >= min ? at : 0;
    }

    private static volatile long readAt, cachedDay; private static volatile ArrayList<Ev> cached = new ArrayList<Ev>();

    /** tomorrow's events (and the day's edges), read from the calendar at most every ten minutes */
    static ArrayList<Ev> events(Context c, long dayStart) {
        if (c.checkSelfPermission("android.permission.READ_CALENDAR") != 0) return new ArrayList<Ev>();
        if (System.currentTimeMillis() - readAt < 600000L && !cached.isEmpty() && cachedDay == dayStart) return cached;
        readAt = System.currentTimeMillis(); cachedDay = dayStart;
        ArrayList<Ev> L = new ArrayList<Ev>();
        android.database.Cursor k = null;
        try {
            android.net.Uri.Builder u = android.provider.CalendarContract.Instances.CONTENT_URI.buildUpon();
            android.content.ContentUris.appendId(u, dayStart); android.content.ContentUris.appendId(u, dayStart + 86400000L);
            k = c.getContentResolver().query(u.build(), new String[]{android.provider.CalendarContract.Instances.TITLE, android.provider.CalendarContract.Instances.BEGIN,
                    android.provider.CalendarContract.Instances.END, android.provider.CalendarContract.Instances.ALL_DAY}, null, null, android.provider.CalendarContract.Instances.BEGIN);
            while (k != null && k.moveToNext() && L.size() < 40) L.add(new Ev(k.getLong(1), k.getLong(2), k.getInt(3) == 1, k.getString(0)));
        } catch (Throwable e) { Incidents.fail(c, "tomorrow calendar", e); } finally { if (k != null) k.close(); }
        cached = L;
        return L;
    }

    /** the home terminal's row, from 19:00 to midnight: tomorrow at a glance, the rest in its detail */
    static HomeData.Row row(Context c, HudRenderer.Data d) {
        try {
            Calendar now = Calendar.getInstance();
            if (!Prefs.of(c).getBoolean("tmOn", true) || now.get(Calendar.HOUR_OF_DAY) < 19) return null;
            Calendar t = Calendar.getInstance(); t.add(Calendar.DAY_OF_YEAR, 1);
            t.set(Calendar.HOUR_OF_DAY, 0); t.set(Calendar.MINUTE, 0); t.set(Calendar.SECOND, 0); t.set(Calendar.MILLISECOND, 0);
            int wd = t.get(Calendar.DAY_OF_WEEK);
            int lm = wd == Calendar.SATURDAY || wd == Calendar.SUNDAY ? -1 : Commute.leaveMin(c);
            ArrayList<String> L = lines(t.getTimeInMillis(), events(c, t.getTimeInMillis()), lm, d == null ? null : d.hrT, d == null ? null : d.hrTemp, d == null ? null : d.hrPop, System.currentTimeMillis());
            if (L.isEmpty()) return null;
            HomeData.Row r = new HomeData.Row("tomorrow");
            r.shown = "tomorrow"; r.value = L.get(0); r.right = ""; r.col = HomeData.CYAN;
            for (int i = 1; i < L.size(); i++) r.detail.add(new Object[]{L.get(i), null});
            for (String s : L) if (s.startsWith("clash") || s.startsWith("rain when")) { r.col = HomeData.ORANGE; r.alert = false; break; }
            return r;
        } catch (Throwable e) { Incidents.fail(c, "tomorrow row", e); return null; }
    }
}
