package com.tokyonight.hud.live;

import android.content.Context;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.ScrollView;

import java.util.ArrayList;

/**
 * The one home (pref homeStyle 4): the dial's hero on top, the timeline in a window under it, the terminal as a dock at
 * the bottom, all on one clock.
 *   dial      the rings and the next thing (HomeDial, one mode), the four views as corner chips with one live number
 *             each; a chip, or dragging round the outer rings, switches the whole home's view; holding the centre starts
 *             Ask listening; dragging the day ring scrubs time.
 *   timeline  scrolls in its own window (HomeTimeline.own); while the dial is scrubbed it moves to that day and time,
 *             with a dashed line where the hand is; lifting brings it back to NOW.
 *   dock      the terminal's prompt and four rows (tap the prompt line for all of them); typing filters the rows and
 *             dims what doesn't match on the timeline and the dial's ring; a question is answered in the dock. While the
 *             dial is scrubbed the rows are that time's (rowsAt).
 * ms.homeView is the timeline; its refresh refreshes the dial and the dock (HomeTimeline.peers).
 */
final class HomeOne {
    private HomeOne() { }

    static View make(final MetroStart ms) {
        final HomeDial dial = new HomeDial(ms, true);
        final HomeTimeline tl = new HomeTimeline(ms);
        LinearLayout box = new LinearLayout(ms.l);
        box.setOrientation(LinearLayout.VERTICAL);
        box.addView(dial, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        ScrollView sv = new ScrollView(ms.l);                      // the timeline's window
        sv.setVerticalScrollBarEnabled(false);
        sv.setOverScrollMode(View.OVER_SCROLL_NEVER);
        sv.setNestedScrollingEnabled(true);                        // at either end the page scrolls on
        sv.setVerticalFadingEdgeEnabled(true); sv.setFadingEdgeLength(ms.px(28));
        sv.addView(tl, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        tl.own = sv;
        int screen = ms.l.getResources().getDisplayMetrics().heightPixels;
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Math.max(ms.px(240), Math.round(screen * 0.34f)));
        slp.topMargin = ms.px(6);
        box.addView(sv, slp);

        View rule = new View(ms.l);                                // the dock's edge
        rule.setBackgroundColor(HomeTimeline.withA(Metro.ACCENT, 0x5A));
        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, ms.px(1)));
        rlp.topMargin = ms.px(4); rlp.bottomMargin = ms.px(8);
        box.addView(rule, rlp);

        View dock = HomeTerminal.make(ms, true);
        final HomeTerminal term = (HomeTerminal) ms.homeView;
        term.tl = tl; term.dl = dial;
        box.addView(dock, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        dial.scrubL = new HomeDial.Scrub() { public void at(long dayMs, int day) { tl.scrubTo(dayMs, day); term.at(dayMs, day); } };
        tl.peers = new HomeView[]{dial, term};
        ms.homeView = tl;
        return box;
    }

    // ================================================================ the chips' numbers

    /** one live number per view: events left today, the weather now, open tasks, what is waiting */
    static String[] lensVals(Context c, MetroStart ms, HudRenderer.Data d) {
        String[] v = new String[4];
        long now = System.currentTimeMillis();
        try {
            int left = 0;
            for (HomeData.Item e : HomeData.events(c)) if (!e.allDay && e.at > now) left++;
            v[HomeViews.NOW] = left == 0 ? "clear" : left + " left";
        } catch (Throwable t) { v[HomeViews.NOW] = "--"; }
        if (d != null && !Float.isNaN(d.wxTemp)) {
            int pop = popAt(d, now);
            v[HomeViews.WORLD] = Math.round(d.wxTemp) + "°" + (pop >= 20 ? " · rain " + pop + "%" : "");
        } else v[HomeViews.WORLD] = "--";
        try {
            int open = 0;
            for (String[] g : Tasks.all(c)) if (!"1".equals(g[0])) open++;
            v[HomeViews.FOCUS] = FocusTimer.running(c) ? "focus on" : open == 0 ? "no tasks" : open + (open == 1 ? " task" : " tasks");
        } catch (Throwable t) { v[HomeViews.FOCUS] = "--"; }
        try {
            int w = Ops.waiting().size();
            int sec = Ops.security(c, d).issues.size();
            v[HomeViews.OPS] = w > 0 ? w + (w == 1 ? " chat" : " chats") : sec > 0 ? sec + (sec == 1 ? " issue" : " issues") : d != null ? d.battery + "%" : "--";
        } catch (Throwable t) { v[HomeViews.OPS] = "--"; }
        return v;
    }

    /** the hourly forecast's index nearest t (within 45 minutes), or -1 */
    static int hourAt(HudRenderer.Data d, long t) {
        if (d == null || d.hrT == null || d.hrTemp == null) return -1;
        int best = -1; long bd = 45 * 60000L;
        for (int k = 0; k < d.hrT.length && k < d.hrTemp.length; k++) { long df = Math.abs(d.hrT[k] - t); if (df < bd) { bd = df; best = k; } }
        return best;
    }

    static int popAt(HudRenderer.Data d, long t) {
        int i = hourAt(d, t);
        return i < 0 || d.hrPop == null || i >= d.hrPop.length ? -1 : Math.round(d.hrPop[i]);
    }

    // ================================================================ the dock while scrubbing

    /** the dock's rows for a time t (ms) on the day `day` from today: what is on or next, the weather then, the cell by
     *  then (from the power drawn now and the charge left), when to leave, the free gap around it, the tasks due */
    static ArrayList<HomeData.Row> rowsAt(Context c, MetroStart ms, HudRenderer.Data d, long t, int day) {
        ArrayList<HomeData.Row> R = new ArrayList<HomeData.Row>();
        long now = System.currentTimeMillis(), a = HomeData.dayStart() + day * 86400000L;
        ArrayList<HomeData.Item> ev = new ArrayList<HomeData.Item>();
        try { for (HomeData.Item e : day == 0 ? HomeData.events(c) : HomeData.eventsOn(c, a)) if (!e.allDay) ev.add(e); } catch (Throwable ignored) { }
        // on, then next
        HomeData.Item on = null, next = null;
        for (HomeData.Item e : ev) {
            if (on == null && e.at <= t && e.end > t) on = e;
            else if (next == null && e.at > t) next = e;
        }
        if (on != null) {
            HomeData.Row r = new HomeData.Row("on"); r.value = on.title; r.right = "until " + Day.hm(on.end); r.col = HomeData.ORANGE; r.open = on.open;
            R.add(r);
        }
        HomeData.Row nx = new HomeData.Row("next");
        if (next != null) { nx.value = Day.hm(next.at) + " " + next.title; nx.right = "in " + Ops.dur(next.at - t); nx.open = next.open; }
        else nx.value = "nothing after";
        R.add(nx);
        // the weather then
        int i = hourAt(d, t);
        if (i >= 0) {
            HomeData.Row r = new HomeData.Row("wx");
            int pop = popAt(d, t);
            r.value = Math.round(d.hrTemp[i]) + "°" + (pop >= 20 ? " · rain " + pop + " %" : " · dry");
            R.add(r);
        }
        // the cell by then
        if (d != null && t > now) {
            String v = null, right = ""; int low = 100;
            if (d.charging) { if (d.fullInMs > 0) v = t >= now + d.fullInMs ? "full by then" : "~" + Math.round(d.battery + (100 - d.battery) * (t - now) / (float) d.fullInMs) + "% by then"; }
            else {
                long empty = emptyIn(c, d);
                if (empty > 0) {
                    int pct = Math.max(0, Math.round(d.battery * (1 - (t - now) / (float) empty)));
                    v = pct == 0 ? "flat by then" : "~" + pct + "% by then"; low = pct;
                    right = (pct - d.battery) + "";
                }
            }
            if (v != null) {
                HomeData.Row r = new HomeData.Row("cell"); r.value = v; r.right = right.replace('-', '−');
                r.col = low <= 15 ? HomeData.RED : low <= 30 ? HomeData.ORANGE : Metro.TEXT; r.alert = low <= 15;
                R.add(r);
            }
        }
        // when to leave: the timeline's leave-by lines (today's)
        if (day == 0 && ms != null && ms.homeView instanceof HomeTimeline) {
            for (HomeData.Item it : ((HomeTimeline) ms.homeView).items) if (it.kind == HomeData.LEAVE && it.at >= t - 90 * 60000L) {
                HomeData.Row r = new HomeData.Row("leave"); r.value = it.title; r.right = Day.hm(it.at); r.col = HomeData.ORANGE; r.open = it.open;
                R.add(r);
                break;
            }
        }
        // the free gap around it
        try {
            long from = Math.max(a + 7 * 3600000L, day == 0 ? Math.min(now, t) : a), to = a + 22 * 3600000L;
            HomeData.Row r = new HomeData.Row("free");
            for (long[] g : DayPlan.gaps(ev, from, to)) if (g[0] <= t && g[1] > t) { r.value = Day.hm(g[0]) + "-" + Day.hm(g[1]); r.right = Ops.dur(g[1] - g[0]); break; }
            if (r.value.isEmpty()) r.value = on != null ? "busy" : "outside the day";
            r.col = on != null ? Metro.SUB : HomeData.GREEN;
            R.add(r);
        } catch (Throwable ignored) { }
        // the tasks due that day
        try {
            int due = 0;
            for (String[] g : Tasks.all(c)) {
                if ("1".equals(g[0])) continue;
                long dl = 0; try { dl = Long.parseLong(g[1]); } catch (NumberFormatException ignored) { }
                if (dl >= a && dl < a + 86400000L) due++;
            }
            if (due > 0) { HomeData.Row r = new HomeData.Row("due"); r.value = due + (due == 1 ? " task" : " tasks") + " that day"; R.add(r); }
        } catch (Throwable ignored) { }
        return R;
    }

    /** how long the charge left lasts at the power drawn now (ms), from the charge counter at a nominal 3.85 V; -1 unknown */
    static long emptyIn(Context c, HudRenderer.Data d) {
        if (d == null || Float.isNaN(d.pwrW) || d.pwrW < 0.05f) return -1;
        try {
            android.os.BatteryManager bm = (android.os.BatteryManager) c.getSystemService(Context.BATTERY_SERVICE);
            long uah = bm == null ? 0 : bm.getLongProperty(android.os.BatteryManager.BATTERY_PROPERTY_CHARGE_COUNTER);
            if (uah <= 0 || uah == Long.MIN_VALUE) return -1;
            double wh = uah / 1e6 * 3.85;
            return Math.round(wh / d.pwrW * 3600000.0);
        } catch (Throwable t) { return -1; }
    }
}
