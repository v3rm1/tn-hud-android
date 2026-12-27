package com.tokyonight.hud.live;

import android.content.Context;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Work back from an event: what has to happen before it and by when. Leave (the way and five minutes to spare), get ready (half
 * an hour, only from home), eat (half an hour, when a mealtime still to come falls in the last two and a half hours before that), plug in (when
 * the charge wouldn't reach the event's end) and wake up. A step whose time has passed, or that lies in another event, doesn't
 * fit. Pulled out of an event on the dial (HomeDial), or asked: "work back from the dentist". steps() is pure.
 */
final class Backward {
    private Backward() { }

    static final int SPARE = 5, READY = 30, EAT = 30, RISE = 15;   // minutes
    static final long M = 60000L;

    static final class Step {
        final String name; final long at, end; final int sure; String wrong;   // wrong: why it doesn't fit, or null
        Step(String name, long at, long end, int sure) { this.name = name; this.at = at; this.end = end; this.sure = sure; }
    }

    static final class In {
        long now, start; int travel, sure = Sure.MEASURED;          // the way there in minutes, 0: none known
        boolean fromHome, wake; long alarm;                          // wake: the night lies between now and the event; the alarm set, 0 none
        int charge;                                                  // minutes on the charger it takes, 0: enough
        ArrayList<Object[]> busy = new ArrayList<Object[]>();        // the other events {from, to, title}
    }

    /** the steps in the order they come */
    static ArrayList<Step> steps(In in) {
        ArrayList<Step> L = new ArrayList<Step>();
        long t = in.start;
        if (in.travel > 0) { L.add(new Step("leave", t - (in.travel + SPARE) * M, t, in.sure)); t -= (in.travel + SPARE) * M; }
        long out = t;
        if (in.fromHome && (in.travel > 0 || in.wake)) { L.add(new Step("get ready", t - READY * M, t, Sure.GUESS)); t -= READY * M; }
        if (in.wake || meal(Math.max(in.now, t - 150 * M), t)) { L.add(new Step("eat", t - EAT * M, t, Sure.GUESS)); t -= EAT * M; }
        if (in.charge > 0) L.add(new Step("plug in", out - in.charge * M, out, Sure.FORECAST));
        if (in.wake) L.add(new Step("wake up", t - RISE * M, t, Sure.GUESS));
        for (Step s : L) {
            if (s.at < in.now - M) s.wrong = Depart.span((in.now - s.at) / M) + " ago";
            else if (s.name.equals("wake up") && in.alarm > s.at + 5 * M) s.wrong = "alarm is " + Tomorrow.hm(in.alarm);
            else if (!s.name.equals("plug in")) for (Object[] b : in.busy) if ((Long) b[0] < s.end && (Long) b[1] > s.at && s.wrong == null) s.wrong = "during " + b[2];
        }
        Collections.sort(L, new java.util.Comparator<Step>() { public int compare(Step x, Step y) { return Long.compare(x.at, y.at); } });
        return L;
    }

    /** breakfast at 8, lunch at half past 12 or dinner at 7 falls between two times */
    static boolean meal(long from, long to) {
        for (int m : new int[]{480, 750, 1140}) { int a = Usual.minute(from), b = a + (int) ((to - from) / M); if (m >= a && m < b || m + 1440 >= a && m + 1440 < b) return true; }
        return false;
    }

    static final Pattern ASK = Pattern.compile("^(?:work|plan|count) back(?:wards?)? from (?:the |my )?(.+?)[?.!]*$");

    /** the event a line asks about, or null */
    static String parse(String line) {
        Matcher m = ASK.matcher(line == null ? "" : line.trim().toLowerCase(Locale.ROOT));
        return m.matches() ? m.group(1).trim() : null;
    }

    // ---------------------------------------------------------------------------------------------- on the phone

    /** off the main thread: the calendar and the places */
    static In read(Context c, HudRenderer.Data d, HomeData.Item e) {
        In in = new In();
        in.now = System.currentTimeMillis(); in.start = e.at;
        boolean later = e.at >= HomeData.dayAt(1);
        ArrayList<HomeData.Item> ev = new ArrayList<HomeData.Item>(HomeData.events(c));
        if (later) ev.addAll(HomeData.eventsOn(c, HomeData.dayAt(1)));
        boolean first = true;
        for (HomeData.Item o : ev) {
            if (o.allDay || o.id == e.id && o.at == e.at) continue;
            in.busy.add(new Object[]{o.at, o.end, o.title});
            if (later && o.at >= HomeData.dayAt(1) && o.at < e.at) first = false;
        }
        in.wake = later && first && Usual.minute(e.at) < 14 * 60;
        in.fromHome = in.wake || "home".equals(Places.nowAt);
        Moments.Leave lv = Moments.leave(c, d, false);
        if (lv != null && lv.start == e.at) { in.travel = lv.min; in.sure = Sure.FORECAST; }
        else if (Moments.placeLike(e.loc)) {
            double[] home = Places.place(c, "home"); android.location.Location f = Places.fix;
            int t = DayPlan.travel(in.wake || f == null ? home : new double[]{f.getLatitude(), f.getLongitude()}, Moments.geocode(c, e.loc.trim()), e.at);
            in.travel = Math.max(0, t); in.sure = Sure.FORECAST;
        }
        if (in.wake) in.alarm = Moments.nextAlarm(c);
        float[] cone = in.wake ? null : Depart.cone(c, d);              // overnight it charges anyway
        if (cone != null) {
            int left = Sure.left(Math.round(cone[0]), (Math.max(e.end, e.at) - in.now) / 3600000.0, cone[1]);
            if (left < 15) in.charge = Math.min(90, 40 - left);         // about a percent a minute, to 40 % there
        }
        return in;
    }

    static ArrayList<HomeData.Row> rows(In in, HomeData.Item e) {
        ArrayList<HomeData.Row> R = new ArrayList<HomeData.Row>();
        for (Step s : steps(in)) {
            HomeData.Row r = new HomeData.Row(s.name); r.sure = s.sure; r.alert = s.wrong != null;
            r.value = Tomorrow.hm(s.at); r.right = s.wrong != null ? s.wrong : "in " + Depart.span(Math.max(0, (s.at - in.now) / M)); r.col = s.wrong != null ? HomeData.RED : HomeData.CYAN;
            R.add(r);
        }
        if (in.travel == 0 && !Moments.placeLike(e.loc)) {
            HomeData.Row r = new HomeData.Row("way");
            r.value = "no place in the event: not counted";
            r.col = Metro.DIM;
            r.sure = Sure.MEASURED;
            R.add(r);
        }
        HomeData.Row r = new HomeData.Row("there"); r.value = Tomorrow.hm(e.at) + " " + e.title; r.col = HomeData.ORANGE; r.sure = Sure.MEASURED; r.open = e.open; R.add(r);
        return R;
    }

    /** Ask: "work back from the dentist" (today's or tomorrow's event with those words; "next": the next one) */
    static String answer(Context c, String q) {
        String what = parse(q);
        if (what == null) return null;
        long now = System.currentTimeMillis();
        ArrayList<HomeData.Item> ev = new ArrayList<HomeData.Item>(HomeData.events(c));
        ev.addAll(HomeData.eventsOn(c, HomeData.dayAt(1)));
        for (HomeData.Item e : ev) {
            if (e.allDay || e.at <= now || !what.matches("next(?: event)?") && !e.title.toLowerCase(Locale.ROOT).contains(what)) continue;
            StringBuilder b = new StringBuilder();
            for (HomeData.Row r : rows(read(c, HudBus.data, e), e)) b.append(r.value.startsWith(Tomorrow.hm(e.at)) ? "" : r.value + "  ").append(r.key.equals("there") ? r.value : r.key).append(r.alert ? "  (" + r.right + ": doesn't fit)" : "").append('\n');
            return b.toString().trim();
        }
        return "No event like \"" + what + "\" today or tomorrow.";
    }
}
