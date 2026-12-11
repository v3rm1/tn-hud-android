package com.tokyonight.hud.live;

import android.content.Context;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.HashMap;
import java.util.Locale;

/**
 * What fills the timeline home's NOW view between the events, so a quiet day still reads as a day:
 *   so far    above NOW, dim: walks, runs and rides (Tracker), photos taken (per hour), trips between learnt places
 *             (Life's commute log) and music played (Rewind's log, as listening sessions). Read on a worker thread at
 *             most every 5 minutes; the timeline redraws when it arrives.
 *   rhythm    below NOW, faint violet: what you usually do, learnt: when you usually leave for work or head home, the
 *             best focus window, wind down and your usual bedtime (Learn.sleep, Life.commute, Life.nextFocus).
 *   hours     the hours from now to bedtime on the axis, each with its temperature and chance of rain, where nothing
 *             else is within 25 minutes.
 *   glance    one line on top: the day's high and low, events left, free time left, when to leave, open tasks.
 */
final class TimelineFill {
    private TimelineFill() { }

    static volatile ArrayList<HomeData.Item> soFar = new ArrayList<HomeData.Item>();
    static volatile long soFarAt;
    static volatile boolean reading;

    /** the extras for today's NOW view, added to L (in time order afterwards) */
    static void add(final Context c, HudRenderer.Data d, ArrayList<HomeData.Item> L) {
        long now = System.currentTimeMillis(), a = HomeData.dayStart();
        kick(c);
        for (HomeData.Item it : soFar) if (it.at >= a && it.at < now) L.add(it);
        rhythm(c, L, now, a);
        hours(d, L, now, a, bedtime(c, a));
        java.util.Collections.sort(L, new java.util.Comparator<HomeData.Item>() { public int compare(HomeData.Item x, HomeData.Item y) { return Long.compare(x.at, y.at); } });
    }

    // ---------------------------------------------------------------- so far
    static void kick(final Context c) {
        if (reading || System.currentTimeMillis() - soFarAt < 5 * 60000L) return;
        reading = true;
        new Thread(new Runnable() { public void run() {
            try { soFar = readSoFar(c); soFarAt = System.currentTimeMillis(); }
            catch (Throwable ignored) { soFarAt = System.currentTimeMillis(); }
            finally { reading = false; }
            final MetroStart ms = MetroStart.self;
            if (ms != null && ms.homeView != null) ms.view.post(new Runnable() { public void run() { if (ms.homeView != null) ms.homeView.refresh(true); } });
        } }, "tnhud-timeline-fill").start();
    }

    static HomeData.Item past(long at, String title, String sub) {
        HomeData.Item it = new HomeData.Item(); it.kind = HomeData.HIST; it.at = at; it.title = title; it.sub = sub == null ? "" : sub; it.col = Metro.SUB;
        return it;
    }

    static ArrayList<HomeData.Item> readSoFar(final Context c) {
        ArrayList<HomeData.Item> L = new ArrayList<HomeData.Item>();
        long a = HomeData.dayStart(), now = System.currentTimeMillis();
        // walks, runs and rides
        try {
            for (Tracker.Track t : Tracker.tracks(c)) if (t.start >= a && t.start < now)
                L.add(past(t.start, t.kind.toLowerCase(Locale.ROOT) + " · " + String.format(Locale.UK, "%.1f km", t.km), null));
        } catch (Throwable ignored) { }
        // photos, per hour
        String perm = android.os.Build.VERSION.SDK_INT >= 33 ? "android.permission.READ_MEDIA_IMAGES" : "android.permission.READ_EXTERNAL_STORAGE";
        if (c.checkSelfPermission(perm) == 0) {
            android.database.Cursor q = null;
            try {
                q = c.getContentResolver().query(android.provider.MediaStore.Images.Media.EXTERNAL_CONTENT_URI, new String[]{"datetaken"}, "datetaken >= ?", new String[]{String.valueOf(a)}, "datetaken ASC");
                HashMap<Integer, long[]> hours = new HashMap<Integer, long[]>();      // hour -> {first, count}
                while (q != null && q.moveToNext()) {
                    long t = q.getLong(0);
                    if (t >= now) continue;
                    int h = (int) ((t - a) / 3600000L);
                    long[] x = hours.get(h);
                    if (x == null) hours.put(h, x = new long[]{t, 0});
                    x[1]++;
                }
                for (long[] x : hours.values()) L.add(past(x[0], x[1] == 1 ? "a photo" : x[1] + " photos", null));
            } catch (Throwable ignored) { } finally { if (q != null) q.close(); }
        }
        // trips between learnt places ("from>to:dep:dur:leftAt/60000")
        for (String x : Prefs.of(c).getString("lfTrips", "").split(";")) {
            String[] f = x.split(":");
            if (f.length != 4) continue;
            try {
                long left = Long.parseLong(f[3]) * 60000L;
                if (left < a || left >= now) continue;
                String[] ft = f[0].split(">", 2);
                L.add(past(left, (ft.length == 2 ? ft[0] + " → " + ft[1] : f[0]) + " · " + f[2] + " min", null));
            } catch (NumberFormatException ignored) { }
        }
        // music, as listening sessions (plays less than 30 minutes apart)
        try {
            long start = 0, last = 0; int n = 0; HashMap<String, Integer> who = new HashMap<String, Integer>();
            ArrayList<String[]> P = Plays.all(c);
            for (int i = 0; i <= P.size(); i++) {
                long t = i < P.size() ? Long.parseLong(P.get(i)[0]) : Long.MAX_VALUE;
                if (i < P.size() && (t < a || t >= now)) continue;
                if (n > 0 && (t - last > 30 * 60000L)) {
                    String top = null; int tn = 0;
                    for (java.util.Map.Entry<String, Integer> e : who.entrySet()) if (e.getValue() > tn) { tn = e.getValue(); top = e.getKey(); }
                    L.add(past(start, "music · " + n + (n == 1 ? " track" : " tracks"), top));
                    n = 0; who.clear();
                }
                if (i == P.size()) break;
                if (n == 0) start = t;
                last = t; n++;
                String ar = P.get(i)[2];
                if (ar != null && !ar.isEmpty()) who.put(ar, (who.containsKey(ar) ? who.get(ar) : 0) + 1);
            }
        } catch (Throwable ignored) { }
        return L;
    }

    // ---------------------------------------------------------------- rhythm
    static HomeData.Item usual(long at, String title, String sub) {
        HomeData.Item it = new HomeData.Item(); it.kind = HomeData.RHYTHM; it.at = at; it.title = title; it.sub = sub; it.col = HomeData.VIOLET;
        return it;
    }

    /** the usual bedtime today as ms, or 23:00 when it isn't learnt yet */
    static long bedtime(Context c, long a) {
        int[] s = Learn.sleep(c, System.currentTimeMillis());
        int bed = s == null ? 23 * 60 : s[0];
        if (bed < 12 * 60) bed += 24 * 60;                           // after midnight
        return a + bed * 60000L;
    }

    static void rhythm(Context c, ArrayList<HomeData.Item> L, long now, long a) {
        int[] s = Learn.sleep(c, now);
        if (s != null) {
            long bed = bedtime(c, a);
            if (bed - 30 * 60000L > now) L.add(usual(bed - 30 * 60000L, "wind down", "half an hour before your usual bedtime"));
            if (bed > now && bed < a + 86400000L) L.add(usual(bed, "usual bedtime", "learnt from your nights"));
            long up = a + s[1] * 60000L;
            if (up > now) L.add(usual(up, "usually up", "learnt from your mornings"));
        }
        try {
            Calendar k = Calendar.getInstance();
            int wd = k.get(Calendar.DAY_OF_WEEK);
            if (wd != Calendar.SATURDAY && wd != Calendar.SUNDAY) {
                String from = Situ.atHome() ? "home" : "work";
                Life.Commute cm = Life.commute(c, from);
                if (cm != null && cm.usualDep >= 0) {
                    long dep = a + cm.usualDep * 60000L;
                    if (dep > now) L.add(usual(dep, from.equals("home") ? "usually leave for work" : "usually head home", "your usual departure"
                            + (cm.bestDep >= 0 && cm.bestDep != cm.usualDep / 10 ? " · quickest around " + Learn.hm(cm.bestDep * 10) : "")));
                }
            }
        } catch (Throwable ignored) { }
        try {
            long[] f = Life.nextFocus(c);
            if (f != null && f[0] > now && f[0] < a + 86400000L) L.add(usual(f[0], "best focus window", Day.hm(f[0]) + "-" + Day.hm(f[1]) + " · usually quiet then"));
        } catch (Throwable ignored) { }
    }

    // ---------------------------------------------------------------- hours
    static void hours(HudRenderer.Data d, ArrayList<HomeData.Item> L, long now, long a, long until) {
        if (d == null || d.hrT == null || d.hrTemp == null) return;
        long end = Math.min(until, a + 86400000L);
        long h0 = (now / 3600000L + 1) * 3600000L;
        ArrayList<HomeData.Item> add = new ArrayList<HomeData.Item>();
        for (long t = h0; t <= end; t += 3600000L) {
            boolean near = false;
            for (HomeData.Item it : L) if (Math.abs(it.at - t) < 25 * 60000L) { near = true; break; }
            if (near) continue;
            int i = -1;
            for (int k = 0; k < d.hrT.length; k++) if (Math.abs(d.hrT[k] - t) < 30 * 60000L) { i = k; break; }
            if (i < 0 || i >= d.hrTemp.length) continue;
            HomeData.Item it = new HomeData.Item(); it.kind = HomeData.HOUR; it.at = t; it.col = Metro.DIM;
            it.title = Math.round(d.hrTemp[i]) + "°";
            if (d.hrPop != null && i < d.hrPop.length && d.hrPop[i] >= 20) it.title += " · rain " + Math.round(d.hrPop[i]) + " %";
            add.add(it);
        }
        L.addAll(add);
    }

    // ---------------------------------------------------------------- glance
    /** "HI 8° LO 2° · 2 EVENTS LEFT · 3 H 40 FREE · LEAVE 18:20 · 4 TASKS" */
    static String glance(HudRenderer.Data d, ArrayList<HomeData.Item> L) {
        long now = System.currentTimeMillis(), dayEnd = HomeData.dayStart() + 22 * 3600000L;
        StringBuilder b = new StringBuilder();
        if (d != null && !Float.isNaN(d.wxHi) && !Float.isNaN(d.wxLo)) b.append("HI ").append(Math.round(d.wxHi)).append("° LO ").append(Math.round(d.wxLo)).append('°');
        int ev = 0, tasks = 0; String leave = null;
        ArrayList<HomeData.Item> events = new ArrayList<HomeData.Item>();
        for (HomeData.Item it : L) {
            if (it.kind == HomeData.EVENT && !it.allDay) { events.add(it); if (it.at > now) ev++; }
            else if ((it.kind == HomeData.TASK && !it.done) || it.kind == HomeData.PLAN) tasks++;
            else if (it.kind == HomeData.LEAVE && leave == null) leave = Day.hm(it.at);
        }
        sep(b).append(ev == 0 ? "NO MORE EVENTS" : ev + (ev == 1 ? " EVENT LEFT" : " EVENTS LEFT"));
        if (now < dayEnd) {
            long free = 0;
            for (long[] g : DayPlan.gaps(events, now, dayEnd)) free += g[1] - g[0];
            long m = free / 60000;
            sep(b).append(m >= 60 ? m / 60 + " H" + (m % 60 > 0 ? " " + m % 60 : "") : m + " MIN").append(" FREE");
        }
        if (leave != null) sep(b).append("LEAVE ").append(leave);
        if (tasks > 0) sep(b).append(tasks).append(tasks == 1 ? " TASK" : " TASKS");
        return b.toString();
    }

    static StringBuilder sep(StringBuilder b) { return b.length() > 0 ? b.append(" · ") : b; }
}
