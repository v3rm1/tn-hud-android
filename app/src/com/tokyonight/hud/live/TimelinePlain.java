package com.tokyonight.hud.live;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;

import java.util.ArrayList;

/**
 * The timeline as rows beside the day's thread: the name, its time, how long until; no cards and no axis. What is over folds into a line
 * on top ("2 done": a tap unfolds it; a swipe on it steps the day, a hold zooms, as on the NOW line). The event that is on, or the
 * next, is open: its place and what can be done about it. HomeTimeline keeps the touch, the scrub and the drag (TimelinePush).
 */
final class TimelinePlain {
    static final String[] WORD = {"join", "route", "move", "odds"};
    final HomeTimeline t; final HomeClean.Flow flow = new HomeClean.Flow();
    int done; boolean unfolded; int open = -1; private String where = "";
    final ArrayList<Object[]> acts = new ArrayList<Object[]>();            // {RectF, which word} of the open one, as drawn

    TimelinePlain(HomeTimeline t) { this.t = t; }

    static boolean over(HomeData.Item e, long now) { return (e.end > e.at ? e.end : e.at + 15 * 60000L) <= now; }

    /** the rows without what is over, unless unfolded; done[0]: how many that is; logs: what the phone logged counts too (the ops view), else it goes */
    static ArrayList<HomeData.Item> pick(ArrayList<HomeData.Item> L, long now, boolean fold, boolean unfolded, boolean logs, int[] done) {
        ArrayList<HomeData.Item> R = new ArrayList<HomeData.Item>(); done[0] = 0;
        for (HomeData.Item e : L) {
            if (fold && !e.allDay && over(e, now)) { boolean gone = HomeData.slim(e.kind) && !(logs && e.kind == HomeData.LOG); if (!gone) done[0]++; if (!unfolded || gone) continue; }
            R.add(e);
        }
        return R;
    }

    /** the event that opens: the one on now, else the next; -1 without one */
    static int opens(ArrayList<HomeData.Item> L, long now) {
        for (int i = 0; i < L.size(); i++) { HomeData.Item e = L.get(i); if (e.kind == HomeData.EVENT && !e.allDay && !over(e, now)) return i; }
        return -1;
    }

    /** at the right of a row: how long until, or how it stands */
    static String when(HomeData.Item e, long now) {
        if (e.allDay) return "all day";
        if (e.done || over(e, now)) return "done";
        if (e.at > now) return Depart.span((e.at - now + 59999L) / 60000L);
        return e.end > now ? "until " + Day.hm(e.end) : "now";
    }

    /** the words of the open event's actions (indices into WORD) */
    static ArrayList<Integer> acts(HomeData.Item e, long now, boolean odds) {
        ArrayList<Integer> A = new ArrayList<Integer>();
        if (TimelineSwipe.meetingUrl(e) != null) A.add(0); else if (e.loc != null && !e.loc.trim().isEmpty()) A.add(1);
        if (e.id != 0 && e.at > now) A.add(2);
        if (odds) A.add(3);
        return A;
    }

    ArrayList<HomeData.Item> items(ArrayList<HomeData.Item> L) {
        boolean ops = t.view == HomeViews.OPS, fold = t.dayOff == 0 && t.view != HomeViews.WORLD; int[] n = new int[1]; long now = System.currentTimeMillis();
        String w = t.view + "#" + t.dayOff; if (!w.equals(where)) { where = w; unfolded = false; flow.restart(); }
        ArrayList<HomeData.Item> R = pick(L, now, fold, unfolded, ops, n);
        if (t.ms.term != null && t.ms.term.now != null) for (NowPick.Subject q : t.ms.term.now.now.all) if (q.key.equals("chat")) for (int i = R.size() - 1; i >= 0; i--) if (R.get(i).kind == HomeData.CHAT && R.get(i).title.equals(q.title)) R.remove(i);      // said on top already
        done = n[0]; open = fold && !ops ? opens(R, now) : -1;
        return R;
    }

    private boolean under(HomeData.Item e) { return e.note != null || e.due && e.kind == HomeData.EVENT; }   // it can't be made, or a delay reaches it: said in full

    float layout() {
        int n = t.items.size(); t.tops = new float[n]; t.hs = new float[n]; float dp = t.dp, k = t.k(), y = t.stripH() + 34 * dp * k;
        t.nowY = t.stripH() + 16 * dp * k;
        for (int i = 0; i < n; i++) {
            HomeData.Item e = t.items.get(i); boolean o = i == open;
            t.tops[i] = y; t.hs[i] = (o ? 46 + (e.line().isEmpty() ? 0 : 20) + 36 : HomeData.slim(e.kind) ? 34 : under(e) ? 58 : 42) * dp * k; y += t.hs[i] + 2 * dp * t.dens;
        }
        return y + 28 * dp;
    }

    void draw(Canvas c) {
        float w = t.getWidth(), dp = t.dp, sd = t.sd, k = t.k(), tx = t.axisX() + 6 * dp; long now = t.ref(); android.text.TextPaint tp = t.tp; Paint p = t.p; android.graphics.Typeface mono = MetroShade.mono(t.ms.l);
        acts.clear(); ArrayList<String> keys = new ArrayList<String>(); t.drawWeek(c, w);
        if (Motion.booting()) t.postInvalidateOnAnimation();
        tp.setTypeface(mono); tp.setTextSize(13 * sd); tp.setTextAlign(Paint.Align.LEFT); tp.setColor(t.dayOff == 0 ? Metro.DIM : Metro.ACCENT);
        c.drawText(t.dayOff != 0 ? t.dayLabel().toLowerCase(java.util.Locale.UK) : done > 0 ? done + " done" + (unfolded ? ", tap to fold" : free(now)) : t.items.isEmpty() ? "nothing more today" : "today" + free(now), 0, Metro.mid(tp, t.nowY), tp);
        if (t.dayOff != 0) { tp.setTextAlign(Paint.Align.RIGHT); tp.setColor(Metro.DIM); c.drawText("tap: today", w, Metro.mid(tp, t.nowY), tp); }
        for (int i = 0; i < t.items.size(); i++) {
            HomeData.Item e = t.items.get(i); boolean o = i == open, slim = HomeData.slim(e.kind), past = t.dayOff == 0 && (e.done || over(e, now)); String key = HomeSeen.key(e);
            float[] f = flow.go(t, key, t.tops[i], dp); keys.add(key); Object[] says = t.push.says(i);
            float top = f[0] + t.push.offset(i), sw = i == t.swipeIdx && t.swipeX > 0 ? Math.min(96 * dp, t.swipeX) : 0, mid = top + (o ? 22 : slim ? 17 : 21) * dp * k;
            boolean dim = t.push.busy() && e.kind != HomeData.EVENT;
            float al = f[1] * Motion.boot(60 + Math.min(10, i) * 40L, 320) * (dim ? 0.22f : past ? 0.5f : 1);
            if (al <= 0) continue;
            int sc = al < 1 ? c.saveLayerAlpha(0, top - 4 * dp, w, top + t.hs[i] + 4 * dp, Math.round(255 * al)) : c.save();
            if (sw > 4 * dp) {                                              // swiped right: what letting go does
                String act = TimelineSwipe.label(e, sw >= 76 * dp);
                if (act != null) { tp.setTypeface(mono); tp.setTextAlign(Paint.Align.LEFT); tp.setTextSize(10 * sd); tp.setColor(sw >= 60 * dp ? Metro.ACCENT : Metro.DIM); c.drawText(Metro.shrink(tp, act, sw - 6 * dp), 0, Metro.mid(tp, mid), tp); }
            }
            c.translate(sw + t.push.shiver(i) - (1 - Motion.spring(Motion.bootRaw(60 + Math.min(10, i) * 40L, 420))) * 20 * dp, 0);
            boolean bad = e.due && e.kind == HomeData.EVENT;
            int hue = says != null ? (Integer) says[1] : bad ? HomeData.RED : o ? Metro.ACCENT : e.kind == HomeData.LEAVE ? HomeData.ORANGE : Metro.SUB; tp.setTypeface(mono);
            String r = says != null ? (String) says[0] : t.dayOff == 0 ? when(e, now) : e.end > e.at && !e.allDay ? "until " + Day.hm(e.end) : e.allDay ? "all day" : "";
            tp.setTextSize(12 * sd); float rw = tp.measureText(r); tp.setTextAlign(Paint.Align.RIGHT); tp.setColor(says != null ? hue : Metro.DIM); c.drawText(r, w, Metro.mid(tp, mid), tp);
            String at = e.allDay ? "" : Day.hm(says == null ? e.at : (Long) says[2]); tp.setTextSize((o ? 15 : 13) * sd); float aw0 = at.isEmpty() ? 0 : tp.measureText(at) + 10 * dp;
            tp.setTextAlign(Paint.Align.LEFT); tp.setTypeface(o ? MetroShade.light : mono); tp.setTextSize((o ? 24 : slim ? 14 : 16) * sd);
            tp.setColor(slim ? e.kind == HomeData.LEAVE ? HomeData.ORANGE : Metro.SUB : e.kind == HomeData.PLAN ? Metro.SUB : Metro.TEXT); tp.setStrikeThruText(e.done);
            String name = Metro.shrink(tp, calm(e.title), w - rw - aw0 - 14 * dp); float nw = tp.measureText(name); c.drawText(name, 0, Metro.mid(tp, mid), tp); tp.setStrikeThruText(false);
            tp.setTypeface(mono); tp.setTextSize((o ? 15 : 13) * sd); tp.setColor(hue); c.drawText(at, nw + 10 * dp, Metro.mid(tp, mid), tp);
            if (t.seenKeys != null && !t.seenKeys.isEmpty() && !past && !slim && !t.seenKeys.contains(HomeSeen.flat(key))) { tp.setTextSize(12 * sd); tp.setColor(Metro.ACCENT); c.drawText("new", nw + aw0 + 10 * dp, Metro.mid(tp, mid), tp); }   // since you last looked
            if (says == null && (o || under(e)) && !e.line().isEmpty()) {
                tp.setTypeface(mono); tp.setTextSize((o ? 14 : 12) * sd); tp.setColor(e.note != null ? e.noteCol : bad ? HomeData.RED : Metro.DIM);
                c.drawText(Metro.shrink(tp, e.line(), w), 0, Metro.mid(tp, mid + (o ? 25 : 19) * dp * k), tp);
            }
            if (o && says == null) {
                Double od = Odds.today.get(e.id); float ay = top + t.hs[i] - 20 * dp * k, ax = 0; tp.setTypeface(mono);
                for (int a : acts(e, now, od != null)) {
                    tp.setTextSize(14 * sd); tp.setTextAlign(Paint.Align.LEFT); tp.setColor(a == 3 ? Odds.col(od) : Metro.ACCENT); String s = a == 3 ? "odds " + Odds.say(od) : WORD[a]; float aw = tp.measureText(s);
                    c.drawText(s, ax, Metro.mid(tp, ay), tp);
                    acts.add(new Object[]{new RectF(ax - 10 * dp, t.tops[i] + t.hs[i] - 38 * dp * k, ax + aw + 12 * dp, t.tops[i] + t.hs[i] + 6 * dp), a}); ax += aw + 24 * dp;
                }
            }
            c.restoreToCount(sc);
        }
        flow.drawn(keys); t.push.springs(c, t.axisX() - 4 * dp, p);
        if (t.marker >= 0) {                                                  // the dial's hand, scrubbed
            float my = t.yAt(t.marker); p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(Math.max(1f, dp)); p.setColor(HomeData.ORANGE); p.setPathEffect(t.ghost); c.drawLine(tx, my, w, my, p); p.setPathEffect(null);
            p.setStyle(Paint.Style.FILL); p.setColor(0xFF000000); c.drawRect(0, my - 9 * dp, tx - 4 * dp, my + 9 * dp, p); tp.setTypeface(mono); tp.setTextAlign(Paint.Align.LEFT); tp.setTextSize(12 * sd); tp.setColor(HomeData.ORANGE); c.drawText(Day.hm(t.marker), 0, Metro.mid(tp, my), tp);
        }
    }

    /** a title all in capitals, said quietly, also when only its head is ("APP UPDATED  Maps") (pure) */
    static String calm(String s) { int cut = s.indexOf("  "); return cut > 0 ? calm(s.substring(0, cut)) + ": " + s.substring(cut).trim() : s.length() < 5 || !s.equals(s.toUpperCase(java.util.Locale.ROOT)) || s.equals(s.toLowerCase(java.util.Locale.ROOT)) ? s : s.substring(0, 1) + s.substring(1).toLowerCase(java.util.Locale.ROOT); }

    /** ", free until 11:00" when nothing is on */
    private String free(long now) {
        if (t.view != HomeViews.NOW) return ""; for (HomeData.Item e : t.items) if (e.kind == HomeData.EVENT && !e.allDay && !over(e, now)) return e.at > now ? ", free until " + Day.hm(e.at) : ""; return ", free for the rest of it";
    }

    /** minutes until you have to leave for the next event or it starts; 0 while one is on; -1 without one (pure) */
    static long untilNext(ArrayList<HomeData.Item> L, long now) {
        for (HomeData.Item e : L) { if (e.kind != HomeData.EVENT || e.allDay || over(e, now)) continue; long go = e.at; for (HomeData.Item g : L) if (g.kind == HomeData.LEAVE && g.at < e.at && g.at > e.at - 3 * 3600000L) go = g.at; return Math.max(0, (go - now) / 60000L); }
        return -1;
    }
    long untilNext() { return t.dayOff != 0 ? -1 : untilNext(t.items, System.currentTimeMillis()); }

    /** where the rows stand, for the day's thread: the open one parts it, the more the nearer it is */
    void beside(DayThread.Marks m, float top) {
        for (int i = 0; i < t.items.size() && i < t.tops.length; i++) { HomeData.Item e = t.items.get(i); float y = top + t.tops[i]; m.add(y, y + t.hs[i] - 6 * t.dp, i == open ? DayThread.pull(untilNext()) : 0, e.allDay || t.dayOff != 0 ? -1 : DayThread.hour(e.at)); }
    }

    /** a tap on one of the open event's actions */
    boolean tap(float x, float y) {
        if (open < 0 || open >= t.items.size()) return false;
        for (Object[] a : acts) if (((RectF) a[0]).contains(x, y)) {
            final HomeData.Item e = t.items.get(open); int w = (Integer) a[1]; t.performHapticFeedback(1); MetroFx.sound(t.getContext(), MetroFx.TICK);
            if (w <= 1) TimelineSwipe.run(t.ms, t, e, false); else if (w == 3) OddsView.show(e); else move(e);
            return true;
        }
        return false;
    }

    private void move(final HomeData.Item e) {
        final int[] by = {15, 30, 60, 120, -15, -30}; final ArrayList<Integer> can = new ArrayList<Integer>(); ArrayList<String> s = new ArrayList<String>();
        for (int m : by) if (e.at + m * 60000L > System.currentTimeMillis()) { can.add(m); s.add(Depart.span(Math.abs(m)) + (m > 0 ? " later" : " earlier") + ", to " + Day.hm(e.at + m * 60000L)); }
        final HomeDial dl = HomeDial.last == null ? null : HomeDial.last.get(); if (dl == null) return;
        t.ms.l.glass().list("Move " + e.title, "OR HOLD THE ROW AND DRAG IT", s.toArray(new String[0]), -1, new Glass.Pick() { public void on(int i) {
            long d = can.get(i) * 60000L; if (Fork.on()) dl.tryIt(e.id, e.at + d, e.end + d); else dl.doMove(e, e.at + d, e.end + d);
        } }).show();
    }
}
