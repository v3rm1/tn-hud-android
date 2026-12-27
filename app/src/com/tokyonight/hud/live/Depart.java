package com.tokyonight.hud.live;

import android.content.Context;

import java.util.ArrayList;

/**
 * "What if I leave then", by hand: the leave marker on the dial (HomeDial) dragged round, and what would follow, worked out
 * at each step from what was read once when the marker was picked up (In): the connection you would catch and when you
 * would be there, the events made or missed, the rain on the way, the charge on arrival. Each line says how certain it is
 * (Sure): a timetable or a forecast, or a guess when the way's length had to be assumed. at() is pure.
 */
final class Depart {
    private Depart() { }

    static final class In {
        String dest = "";                                          // where to, "" unknown
        int travel = 30, sure = Sure.GUESS;                        // minutes on the way, and how well that is known
        int walk; long[] depAt = {}, depArr = {}; String[] depLine = {};   // the connections there, with their arrivals
        long[] evAt = {}; String[] evTitle = {};                   // the timed events still to come today
        long[] hrT = {}; float[] hrPop = {};                       // the chance of rain by the hour
        int battery = -1; double[] band; double hours = -1;        // the charge, and the hours it lasts {quicker, slower} and likely
    }

    /** one line of the answer */
    static final class Line {
        final String key, value, right; final int col, sure;
        Line(String key, String value, String right, int col, int sure) { this.key = key; this.value = value; this.right = right; this.col = col; this.sure = sure; }
    }

    static volatile In last;                                         // read each minute (Extra.tick), for the formula rows

    static final class Out { long leave, arrive; final ArrayList<Line> lines = new ArrayList<Line>(); }

    static Out at(In in, long leave, long now) {
        Out o = new Out(); o.leave = leave;
        int dep = -1;
        for (int i = 0; i < in.depAt.length && dep < 0; i++) if (in.depArr[i] > 0 && in.depAt[i] >= leave + in.walk * 60000L) dep = i;
        // past the timetable's last connection the way takes as long as its last one did
        int n = in.depAt.length, sure = dep >= 0 ? Sure.FORECAST : in.sure;
        int travel = dep >= 0 ? (int) ((in.depArr[dep] - in.depAt[dep]) / 60000L) : n == 0 || in.depArr[n - 1] <= 0 ? in.travel : in.walk + (int) ((in.depArr[n - 1] - in.depAt[n - 1]) / 60000L);
        o.arrive = dep >= 0 ? in.depArr[dep] : leave + travel * 60000L;
        o.lines.add(new Line("there", Tomorrow.hm(o.arrive) + (in.dest.isEmpty() ? "" : " " + in.dest), (o.arrive - leave) / 60000L + " min", HomeData.CYAN, sure));
        if (dep >= 0) o.lines.add(new Line("take", in.depLine[dep] + " at " + Tomorrow.hm(in.depAt[dep]), "wait " + Math.max(0, (in.depAt[dep] - leave) / 60000L - in.walk) + " min", HomeData.BLUE, Sure.FORECAST));
        int shown = 0;
        for (int i = 0; i < in.evAt.length && shown < 2; i++) {
            if (in.evAt[i] < now) continue;
            long spare = (in.evAt[i] - o.arrive) / 60000L;
            o.lines.add(new Line(spare >= 0 ? "make" : "miss", Tomorrow.hm(in.evAt[i]) + " " + in.evTitle[i], (spare >= 0 ? span(spare) + " spare" : "by " + span(-spare)) + " \u00b7 " + Odds.say(Odds.onTime(travel, spare, Odds.spread)), spare >= 0 ? HomeData.GREEN : HomeData.RED, sure));
            shown++;
        }
        int pop = rain(in, leave, o.arrive);
        if (pop >= 0) o.lines.add(new Line("rain", pop < 20 ? "dry on the way" : pop + " % on the way", "", pop >= 50 ? HomeData.BLUE : Metro.SUB, Sure.FORECAST));
        if (in.battery > 0 && in.band != null) {
            double h = (o.arrive - now) / 3600000.0;
            int lo = Sure.left(in.battery, h, in.band[0]), hi = Sure.left(in.battery, h, in.band[1]);
            o.lines.add(new Line("cell", lo == hi ? "~" + lo + " % there" : lo + " to " + hi + " % there", "", lo <= 15 ? HomeData.RED : lo <= 30 ? HomeData.ORANGE : HomeData.GREEN, Sure.FORECAST));
        }
        return o;
    }

    static String span(long min) { return min < 60 ? min + " min" : min / 60 + " h" + (min % 60 == 0 ? "" : " " + min % 60); }

    /** the highest chance of rain in the hours a stretch touches, or -1 without a forecast for it */
    static int rain(In in, long from, long to) {
        float mx = -1;
        for (int i = 0; i < in.hrT.length && i < in.hrPop.length; i++) if (in.hrT[i] < to && in.hrT[i] + 3600000L > from) mx = Math.max(mx, in.hrPop[i]);
        return Math.round(mx);
    }

    /** the charge now with how long it lasts: {percent, hours at the quicker, the likely, the slower drain}, or null (charging, unknown) */
    static float[] cone(Context c, HudRenderer.Data d) {
        if (d == null || d.charging || d.battery <= 0) return null;
        long e = HomeOne.emptyIn(c, d);
        double hours = e / 3600000.0;
        double[] b = e <= 0 ? null : Sure.band(d.battery, hours, Smart.parse(Prefs.str(c, "smBat", "")));
        return b == null ? null : new float[]{d.battery, (float) b[0], (float) hours, (float) b[1]};
    }

    /** what the answer needs, read once (a worker thread: the calendar and the places) */
    static In read(Context c, HudRenderer.Data d) {
        In in = new In();
        long now = System.currentTimeMillis();
        ArrayList<HomeData.Item> ev = new ArrayList<HomeData.Item>();
        for (HomeData.Item it : HomeData.events(c)) if (!it.allDay && it.at > now) ev.add(it);
        in.evAt = new long[ev.size()]; in.evTitle = new String[ev.size()];
        for (int i = 0; i < ev.size(); i++) { in.evAt[i] = ev.get(i).at; in.evTitle[i] = ev.get(i).title; }
        boolean car = false;
        for (Devices.D dv : Devices.connected()) if (dv.kind == Devices.K_CAR) car = true;
        Moments.Leave lv = Moments.leave(c, d, car);
        ArrayList<Transit.Dep> D = Transit.deps;
        if (lv != null) { in.dest = lv.place; in.travel = lv.min; in.sure = Sure.FORECAST; }
        else if (Transit.destLabel != null && D != null && !D.isEmpty() && now - Transit.fetchedAt < 15 * 60000L) {   // no event to go to: the connections to your destination
            in.dest = Transit.destLabel; in.walk = Transit.walkMin(Transit.stopM);
            ArrayList<Transit.Dep> L = new ArrayList<Transit.Dep>();
            for (Transit.Dep x : D) if (x.arr > 0) L.add(x);
            in.depAt = new long[L.size()]; in.depArr = new long[L.size()]; in.depLine = new String[L.size()];
            for (int i = 0; i < L.size(); i++) { in.depAt[i] = L.get(i).at; in.depArr[i] = L.get(i).arr; in.depLine[i] = L.get(i).line; }
        } else if (!ev.isEmpty()) {
            int usual = Commute.leaveMin(c);                          // when you usually leave, against the first event
            int t = usual < 0 ? -1 : (int) ((ev.get(0).at - HomeData.dayStart()) / 60000L) - usual;
            if (t >= 5 && t <= 120) in.travel = t;
        }
        if (d != null && d.hrT != null && d.hrPop != null) { in.hrT = d.hrT.clone(); in.hrPop = d.hrPop.clone(); }
        float[] cone = cone(c, d);
        if (cone != null) { in.battery = Math.round(cone[0]); in.band = new double[]{cone[1], cone[3]}; in.hours = cone[2]; }
        return in;
    }

    /** the answer as home rows */
    static ArrayList<HomeData.Row> rows(In in, long leave) {
        ArrayList<HomeData.Row> R = new ArrayList<HomeData.Row>();
        if (in == null) { HomeData.Row r = new HomeData.Row("leave"); r.value = "working it out"; r.sure = Sure.MEASURED; R.add(r); return R; }
        for (Line l : at(in, leave, System.currentTimeMillis()).lines) {
            HomeData.Row r = new HomeData.Row(l.key);
            r.value = l.value; r.right = l.right; r.col = l.col; r.sure = l.sure; r.alert = l.key.equals("miss");
            R.add(r);
        }
        if (in.sure == Sure.GUESS && in.depAt.length == 0) {
            HomeData.Row r = new HomeData.Row("way");
            r.value = in.travel + " min assumed: no place to go to known";
            r.col = Metro.DIM;
            r.sure = Sure.GUESS;
            R.add(r);
        }
        HomeData.unique(R);
        return R;
    }
}
