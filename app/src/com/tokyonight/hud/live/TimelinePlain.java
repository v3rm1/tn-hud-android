package com.tokyonight.hud.live;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;

import java.util.ArrayList;

/**
 * The timeline as rows beside the day's thread: its time by the thread, the name, how long until; no cards and no axis. What is over folds into a line
 * on top ("2 done": a tap unfolds it; a swipe on it steps the day, a hold zooms, as on the NOW line). The event that is on, or the
 * next, is open: its place and what can be done about it. HomeTimeline keeps the touch, the scrub and the drag (TimelinePush).
 */
final class TimelinePlain {
    final HomeTimeline t; final HomeClean.Flow flow = new HomeClean.Flow();
    int done; boolean unfolded; int open = -1; private String where = "";
    final ArrayList<Object[]> acts = new ArrayList<Object[]>();            // {RectF, Runnable, false}: the open one's words, as drawn (Options)
    private static final long OUT = 260; private String leaving, shownAt = ""; private long leaveAt, lit; private float litQ;
    /** the ring touched at an event (0: let go): its row lights up */
    void glance(long id) { if (id != 0) { lit = id; litOn = true; } else litOn = false; t.invalidate(); }
    private boolean litOn, ringWas;
    /** the event dragged round the ring, among these rows, or -1 */
    private int ringed() {
        HomeDial d = HomeDial.last == null ? null : HomeDial.last.get();
        if (d == null || d.moving == null) return -1;
        for (int i = 0; i < t.items.size(); i++) if (t.items.get(i).id == d.moving.id && t.items.get(i).at == d.moving.at) return i;
        return -1;
    }
    /** where each row goes when row k is at another time: in the order of the times, each with its own height (pure) */
    static float[] order(long[] at, float[] h, int k, long t, float top, float gap) {
        int n = at.length; Integer[] o = new Integer[n]; final long[] a = at.clone(); a[k] = t; for (int i = 0; i < n; i++) o[i] = i;
        java.util.Arrays.sort(o, new java.util.Comparator<Integer>() { public int compare(Integer x, Integer y) { return Long.compare(a[x], a[y]); } });
        float[] y = new float[n]; float p = top; for (int i : o) { y[i] = p; p += h[i] + gap; } return y;
    }
    // the open one hangs off the thread (Tree): by itself what it says and one line of words; tapped (full) each thing that can be done on a line of its own
    private boolean full, every; private long outAt = -1; private float openTop = -1;
    private static final int HEAD = 36, SAYS = 26, TAIL = 8;
    private float out() { float g = outAt < 0 || !Motion.on(t.getContext()) ? 1 : Motion.out((Motion.now() - outAt) / 300f); if (g >= 1) outAt = -1; return g; }
    private boolean ripens() { return chosen == null && t.about == null && t.dayOff == 0 && !t.shaped() && open >= 0 && open < t.items.size() && t.items.get(open).kind == HomeData.EVENT; }
    /** how large the open one's name is: an event grows as it nears (Ripe) */
    private float big() { return ripens() ? Ripe.size(t.items.get(open).at, System.currentTimeMillis()) : 24; }
    private float head() { return HEAD + Math.max(0, big() - 24) * 1.3f; }
    private int ways() { return opts.size() == 0 || ripens() && Ripe.stage(t.items.get(open).at, System.currentTimeMillis()) < Ripe.WAYS ? 0 : full ? Options.rows(opts, every) : 1; }
    private void unfold(HomeData.Item e) { chosen = HomeSeen.key(e); full = true; every = false; outAt = Motion.now(); t.refresh(true); reveal(); }
    private final Runnable all = new Runnable() {
        public void run() {
            if (full) every = true;
            else full = true;
            if (open >= 0 && open < t.items.size()) chosen = HomeSeen.key(t.items.get(open));
            outAt = Motion.now();
            t.refresh(true);
            reveal();
        }
    };
    /** the open one's foot into the window */
    private void reveal() {
        t.post(new Runnable() {
            public void run() {
                if (t.own == null || open < 0 || open >= t.tops.length) return;
                float a = t.tops[open], b = a + t.hs[open];
                int y = t.own.getScrollY(), h = t.own.getHeight();
                if (b > y + h) t.own.smoothScrollTo(0, Math.round(Math.min(a - 6 * t.dp, b - h)));
                else if (a < y) t.own.smoothScrollTo(0, Math.round(a - 6 * t.dp));
            }
        });
    }
    private String chosen; private Options.Opts opts = new Options.Opts(); private String optsOf = "";

    // ---- the room goes to what matters (Bid): decided as the home comes up or a row comes in, not while you look
    private final java.util.HashMap<String, Integer> got = new java.util.HashMap<String, Integer>(); private String bidOf = ""; private long bidSince; private boolean everyRow, forFigure; final ArrayList<HomeData.Item> waits = new ArrayList<HomeData.Item>();
    private boolean bids() { return t.view == HomeViews.NOW && t.dayOff == 0 && t.about == null && !t.shaped() && !unfolded && t.own != null && t.own.getHeight() > 0 && Prefs.of(t.getContext()).getBoolean("hmBid", true); }
    private int level(HomeData.Item e) { Integer l = got.get(HomeSeen.key(e)); return l == null ? -9 : l; }
    private boolean small(HomeData.Item e) { int l = level(e); return l == -9 ? Stale.small(t.ms.l, e, System.currentTimeMillis()) : l == Bid.NAME; }
    /** the rows that get room; the others wait. open is kept on its row */
    private ArrayList<HomeData.Item> bid(ArrayList<HomeData.Item> R, long now) {
        if (bidSince != HomeSeen.since) { bidSince = HomeSeen.since; everyRow = false; bidOf = ""; }
        waits.clear(); if (!bids() || everyRow || R.size() < 2) { got.clear(); bidOf = ""; return R; }
        int n = R.size(), high = Math.round(t.own.getHeight() / (t.dp * t.k())); StringBuilder b = new StringBuilder().append(high).append(open < 0 ? "" : HomeSeen.key(R.get(open))).append(t.figure == null); for (HomeData.Item e : R) b.append('|').append(HomeSeen.key(e)).append(under(e));
        if (!b.toString().equals(bidOf)) {
            bidOf = b.toString(); double[] w = new double[n]; int[] least = new int[n], most = new int[n]; int gap = Math.round(2 * t.dens), room = high - 34 - 28 - 40;
            for (int i = 0; i < n; i++) {
                HomeData.Item e = R.get(i); if (i == open) { room -= Math.round(head()) + (e.line().isEmpty() ? 0 : SAYS) + Options.STEP + TAIL + gap; least[i] = most[i] = Bid.WAITS; continue; }
                long time = e.deadline > 0 ? e.deadline : e.at; boolean timed = e.kind == HomeData.EVENT || e.kind == HomeData.PLAN || e.deadline > 0, soon = timed && e.kind != HomeData.PLAN; double until = !timed || e.allDay ? Bid.NEVER : (time - now) / 60000.0;
                w[i] = Bid.worth(e.kind, e.due, until, (now - e.at) / 60000.0, e.sure, Wont.count(t.getContext(), "bid", String.valueOf(e.kind)), Stale.small(t.ms.l, e, now));
                w[i] *= Order.weight(t.getContext(), e.kind); boolean must = e.kind == HomeData.EVENT || e.due || e.kind == HomeData.LIVE || e.kind == HomeData.LEAVE || e.kind == HomeData.COOK || HomeSeen.key(e).equals(chosen); least[i] = under(e) ? Bid.SAYS : e.due || must && e.kind != HomeData.EVENT || soon && until < 180 ? Bid.LINE : must ? Bid.NAME : Bid.WAITS;
                most[i] = e.line().isEmpty() || HomeData.slim(e.kind) ? Bid.LINE : Bid.SAYS;
            }
            int[] g = Bid.solve(w, least, most, gap, room); forFigure = false;
            if (t.figure != null) { int less = room - Math.round(Figure.ROOM); if (less > 0) { int[] f = Bid.solve(w, least, most, gap, less); if (Bid.total(w, f) + 3 > Bid.total(w, g)) { g = f; forFigure = true; } } }               // a figure bids too
            got.clear(); for (int i = 0; i < n; i++) if (i != open) got.put(HomeSeen.key(R.get(i)), g[i]);
        }
        ArrayList<HomeData.Item> L = new ArrayList<HomeData.Item>(); HomeData.Item o = open < 0 ? null : R.get(open); for (HomeData.Item e : R) if (e != o && level(e) == Bid.WAITS) waits.add(e); else L.add(e);
        if (o != null) open = L.indexOf(o); return L;
    }
    private String waiting() { StringBuilder b = new StringBuilder().append(waits.size()).append(waits.size() == 1 ? " more waits: " : " more wait: "); for (int i = 0; i < waits.size(); i++) b.append(i == 0 ? "" : ", ").append(calm(waits.get(i).title)); return b.toString(); }

    private final java.util.HashSet<String> came = new java.util.HashSet<String>(); private long cameUntil;       // rows that came over from the view before (Travel)
    private Settle settle; private long settledAt = -1;           // the rows on their way to their places as the home opens
    private android.graphics.BlurMaskFilter blur; private float blurOf;
    private android.graphics.BlurMaskFilter blur(float r) { if (blur == null || Math.abs(r - blurOf) > 0.05f) { blur = new android.graphics.BlurMaskFilter(r, android.graphics.BlurMaskFilter.Blur.NORMAL); blurOf = r; } return blur; }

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


    ArrayList<HomeData.Item> items(ArrayList<HomeData.Item> L) {
        boolean ops = t.view == HomeViews.OPS, fold = t.dayOff == 0 && t.view != HomeViews.WORLD && t.about == null; int[] n = new int[1]; long now = System.currentTimeMillis();
        String w = t.view + "#" + t.dayOff + (t.about == null ? "" : "#" + HomeSeen.key(t.about.of));
        ArrayList<HomeData.Item> old = null;
        if (!w.equals(where)) {
            if (!where.isEmpty() && t.about == null && t.dayOff == 0 && where.endsWith("#0") && w.endsWith("#0") && Motion.on(t.getContext()) && t.isShown()) old = t.items;      // another view of today: its rows go where they belong
            where = w; unfolded = false; chosen = null; full = false; if (old == null) flow.restart();
        }
        boolean one = t.shaped() && Density.level == Density.ONE;
        ArrayList<HomeData.Item> R = pick(L, now, fold && !one, unfolded, ops, n);
        if (t.about == null && t.ms.term != null && t.ms.term.now != null) for (NowPick.Subject q : t.ms.term.now.now.all) if (q.key.equals("chat")) for (int i = R.size() - 1; i >= 0; i--) if (R.get(i).kind == HomeData.CHAT && R.get(i).title.equals(q.title)) R.remove(i);      // said on top already
        // one that is done with is drawn into the thread first, and runs off down it; the rest close up after that
        HomeThread th = t.getParent() == null ? null : HomeThread.of(t.ms); String at = w + "#" + unfolded;
        if (leaving != null) { if (Motion.now() - leaveAt < OUT) return t.items; leaving = null; }
        else if (th != null && at.equals(shownAt) && t.isShown() && Motion.on(t.getContext())) for (int i = 0; i < t.items.size() && i < t.tops.length; i++) {
            HomeData.Item was = t.items.get(i);
            String k = HomeSeen.key(was);
            boolean there = false, ticked = false;
            for (HomeData.Item e : R) if (HomeSeen.key(e).equals(k)) { there = true; ticked = e.done && !was.done; }
            if (ticked) th.off(t.rowY(i), HomeData.GREEN);
            else if (!there && (was.kind == HomeData.CHAT || was.kind == HomeData.TASK || was.kind == HomeData.EVENT || was.kind == HomeData.COOK || was.kind == HomeData.BILL)) {
                leaving = k; leaveAt = Motion.now(); th.off(t.rowY(i), was.note0 != null ? HomeThread.colourOf(t.ms.l, was) : DayThread.hue(DayThread.hour(was.at)));
                t.postDelayed(new Runnable() { public void run() { t.refresh(true); } }, OUT + 20); return t.items;
            }
        }
        shownAt = at;
        done = n[0];
        open = one && !R.isEmpty() ? 0 : fold && !ops ? opens(R, now) : -1;
        if (chosen != null) {
            int k = -1;
            for (int i = 0; i < R.size(); i++) if (HomeSeen.key(R.get(i)).equals(chosen)) k = i;
            if (chosen.isEmpty()) open = -1;
            else if (k >= 0) open = k;
            else { chosen = null; full = false; }
        }
        if (chosen == null && open >= 0 && !one && t.about == null && Ripe.stage(R.get(open).at, now) == Ripe.LINE) open = -1;      // still far off: a line like the others
        R = bid(R, now);
        String of = open < 0 ? "" : HomeSeen.key(R.get(open)) + now / 60000L + R.get(open).done;
        if (!of.equals(optsOf)) { optsOf = of; opts = open < 0 ? new Options.Opts() : Options.item(t.ms, t, R.get(open)); }
        if (old != null) {
            double[][] like = new double[R.size()][old.size()]; java.util.HashMap<String, String> from = new java.util.HashMap<String, String>();
            for (int i = 0; i < R.size(); i++) for (int j = 0; j < old.size(); j++) like[i][j] = Travel.like(HomeSeen.key(old.get(j)), HomeSeen.key(R.get(i)), old.get(j).kind, R.get(i).kind, old.get(j).title, R.get(i).title);
            int[] m = Travel.match(like); for (int i = 0; i < m.length; i++) if (m[i] >= 0) from.put(HomeSeen.key(R.get(i)), HomeSeen.key(old.get(m[i])));
            flow.take(from); came.clear(); came.addAll(from.keySet()); cameUntil = Motion.now() + 1300;
        }
        return R;
    }

    /** the way to an event, once it is near: "\u00b7 tram ~23 min" (from DayPlan's time to leave) */
    private String way(HomeData.Item e) {
        if (e.kind != HomeData.EVENT || e.note != null || Ripe.stage(e.at, System.currentTimeMillis()) < Ripe.WAYS) return "";
        for (HomeData.Item g : t.items) if (g.kind == HomeData.LEAVE && g.sub.startsWith(e.title + " \u00b7 ")) return g.sub.substring(e.title.length());
        return "";
    }

    // it can't be made, or a delay reaches it: said in full
    private boolean under(HomeData.Item e) {
        return e.kind == HomeData.FOUND && !e.sub.isEmpty() || t.about != null && e.note0 != null || e.kind == HomeData.EVENT && !e.allDay && t.dayOff == 0 && t.about == null && EventSheet.isPhysicalLoc(e.loc) && e.at > System.currentTimeMillis() && Ripe.stage(e.at, System.currentTimeMillis()) >= Ripe.PLACE || e.as != null || !e.line().isEmpty() && (level(e) == Bid.SAYS || e.note != null || e.due && e.kind == HomeData.EVENT);
    }

    float layout() {
        int n = t.items.size(); t.tops = new float[n]; t.hs = new float[n]; float dp = t.dp, k = t.k(), y = t.stripH() + 34 * dp * k;
        t.nowY = t.stripH() + 16 * dp * k;
        for (int i = 0; i < n; i++) {
            HomeData.Item e = t.items.get(i); boolean o = i == open;
            t.tops[i] = y;
            t.hs[i] = (o ? e.line().isEmpty() && ways() == 0 ? 10 + head() : head() + (e.line().isEmpty() ? 0 : SAYS) + ways() * Options.STEP + TAIL : under(e) ? 54 : small(e) ? 26 : 36) * dp * k;
            y += t.hs[i] + 2 * dp * t.dens;
        }
        if (n > 0 && t.dayOff == 0 && t.about == null && !t.push.busy()) {                                        // the room that is left goes between them (Settle)
            float[] may = new float[n]; float top = t.tops[0], room = t.own == null ? 0 : t.own.getHeight() - top - (forFigure && t.figure != null && !got.isEmpty() ? (Figure.ROOM + 12) * dp : 0);                // the figure keeps the room it was given
            for (int i = 0; i + 1 < n; i++) may[i] = Settle.stretch(t.items.get(i + 1).at - Math.max(t.items.get(i).at, t.items.get(i).end < t.items.get(i + 1).at ? t.items.get(i).end : 0)) * dp;
            t.tops = Settle.glue(t.hs, may, 2 * dp * t.dens, top, room, (waits.isEmpty() ? 20 : 34 + 26 * k) * dp);
            y = t.tops[n - 1] + t.hs[n - 1];
        }
        return y + (waits.isEmpty() ? 28 : 28 + 26 * k) * dp;
    }

    void draw(Canvas c) {
        float w = t.getWidth(), dp = t.dp, sd = t.sd, k = t.k(), tx = t.axisX() + 6 * dp;
        long now = t.ref();
        android.text.TextPaint tp = t.tp;
        Paint p = t.p;
        android.graphics.Typeface mono = MetroShade.mono(t.ms.l);
        acts.clear(); ArrayList<String> keys = new ArrayList<String>(); t.drawWeek(c, w);
        if (Motion.booting()) t.postInvalidateOnAnimation();
        tp.setTypeface(mono); tp.setTextSize(13 * sd); tp.setTextAlign(Paint.Align.LEFT); tp.setColor(t.dayOff == 0 || t.about != null ? Metro.DIM : Metro.ACCENT);
        float col0 = Threaded.TIME * dp * k;
        if (t.sliding) { tp.setColor(Metro.ACCENT); c.drawText(Ghosts.trial == 0 ? "every guess" : "guesses from " + Ghosts.trial + " % sure on", col0, Metro.mid(tp, t.nowY), tp); }
        String shape = t.shaped() ? Density.head(t.items.size()) : null, head = shape != null ? shape : t.about != null ? t.about.looking ? "looking for what belongs to it" : "all about it" : t.dayOff != 0 ? t.dayLabel().toLowerCase(java.util.Locale.UK) : done > 0 ? done + " done" + (unfolded ? ", tap to fold" : free(now)) : t.items.isEmpty() ? "nothing more today" : "today" + free(now);
        if (!t.sliding) c.drawText(head, col0, Metro.mid(tp, t.nowY), tp);
        String differs = t.sliding || t.dayOff != 0 || t.about != null || t.shaped() ? null : Forecast.differs(t.ms.l);
        if (differs != null && col0 + tp.measureText(head) + 14 * dp + tp.measureText(differs) < w) { tp.setTextAlign(Paint.Align.RIGHT); tp.setColor(Metro.ACCENT); c.drawText(differs, w, Metro.mid(tp, t.nowY), tp); tp.setTextAlign(Paint.Align.LEFT); }
        if (t.dayOff != 0 || t.about != null) {
            tp.setTextAlign(Paint.Align.RIGHT);
            tp.setColor(t.about != null ? Metro.ACCENT : Metro.DIM);
            c.drawText(t.about != null ? "the day again" : "tap: today", w, Metro.mid(tp, t.nowY), tp);
        }
        final float col = Threaded.TIME * dp * k;
        final int ink = DayThread.ink(DayThread.hour(System.currentTimeMillis())), ring = ringed();
        final long to = ring < 0 ? 0 : HomeDial.last.get().moveBegin;
        float[] place = t.tops;
        long[] flows = null; if (ring >= 0) { long[] ats = new long[t.items.size()]; for (int i = 0; i < ats.length; i++) ats[i] = i == ring ? to : t.items.get(i).at; flows = t.push.flow(ats); for (int i = 0; i < ats.length; i++) ats[i] = flows[i] == 0 ? t.items.get(i).at : flows[i]; place = order(ats, t.hs, ring, to, t.tops[0], 2 * dp * t.dens); } else if (ringWas) t.push.still(); ringWas = ring >= 0;
        if (Math.abs(litQ - (litOn ? 1 : 0)) > 0.02f) { litQ += ((litOn ? 1 : 0) - litQ) * 0.22f; t.postInvalidateOnAnimation(); } else litQ = litOn ? 1 : 0;
        if (Motion.now() < cameUntil) settledAt = Motion.bootAt; else if (!came.isEmpty()) came.clear();
        if (Motion.booting() && Motion.bootAt != settledAt && Motion.on(t.getContext()) && t.dayOff == 0 && t.about == null && t.tops.length > 1 && t.tops.length == t.items.size()) {
            settledAt = Motion.bootAt; long[] times = new long[t.tops.length];
            for (int i = 0; i < times.length; i++) times[i] = t.items.get(i).allDay ? t.items.get(0).at : t.items.get(i).at;
            settle = new Settle(t.tops, t.hs, times);
        }
        if (settle != null && (!settle.of(t.tops) || ring >= 0 || t.push.busy() || !settle.step(Motion.now()))) settle = null;
        if (settle != null) { place = settle.y; t.postInvalidateOnAnimation(); }
        for (int i = 0; i < t.items.size(); i++) {
            HomeData.Item e = t.items.get(i); boolean o = i == open, small = !o && t.dayOff == 0 && t.about == null && !under(e) && small(e), slim = HomeData.slim(e.kind), past = t.about == null && t.dayOff == 0 && !(t.shaped() && Density.level == Density.ONE) && (e.done || over(e, now)); String key = HomeSeen.key(e);
            float[] f = flow.go(t, key, place[i], dp); if (settle != null) f[0] = place[i]; keys.add(key); Object[] says = flows != null && e.kind == HomeData.PLAN ? TimelinePush.gives(e, flows[i]) : t.push.says(i);
            if (o) openTop = f[0] + t.push.offset(i); float top = f[0] + t.push.offset(i), sw = i == t.swipeIdx && t.swipeX > 0 ? Math.min(96 * dp, t.swipeX) : 0, mid = top + (o ? 22 + Math.max(0, big() - 24) * 0.65f : small ? 13 : 18) * dp * k;
            boolean dim = t.push.busy() && e.kind != HomeData.EVENT && says == null;
            boolean over = came.contains(key); long late = t.ms.comes(t, t.tops[i], i);
            float gone = key.equals(leaving) ? Math.min(1, (Motion.now() - leaveAt) / (OUT * 0.8f)) : 0, g = e.id != 0 && e.id == lit ? litQ : 0;
            if (gone > 0) t.postInvalidateOnAnimation();
            float al = f[1] * (1 - gone) * (over ? 1 : Motion.boot(late, 320)) * (dim ? 0.22f : ring >= 0 && i != ring && says == null ? 0.5f : past ? 0.5f : e.kind == HomeData.GUESS ? 0.36f + 0.36f * e.sure : 1);
            if (al <= 0) continue;
            int sc = al < 1 ? c.saveLayerAlpha(0, top - 4 * dp, w, top + t.hs[i] + 4 * dp, Math.round(255 * al)) : c.save();
            if (sw > 4 * dp) {                                              // swiped right: what letting go does
                String act = t.swipeOwn != null && t.swipeX < 110 * dp ? (String) t.swipeOwn[0] : TimelineSwipe.label(e, t.swipeOwn == null && sw >= 76 * dp);
                if (act != null) {
                    tp.setTypeface(mono);
                    tp.setTextAlign(Paint.Align.LEFT);
                    tp.setTextSize(10 * sd);
                    tp.setColor(sw >= 60 * dp ? Metro.ACCENT : Metro.DIM);
                    c.drawText(Metro.shrink(tp, act, sw - 6 * dp), 0, Metro.mid(tp, mid), tp);
                }
            }
            c.translate(sw + t.push.shiver(i) - (over ? 0 : 1 - Motion.spring(Motion.bootRaw(late, 420))) * 28 * dp - 38 * dp * gone * gone, 0);
            boolean bad = e.due && e.kind == HomeData.EVENT;
            int hue = says != null ? (Integer) says[1] : i == ring ? Metro.ACCENT : bad ? HomeData.RED : e.kind == HomeData.LIVE || e.kind == HomeData.SCRIPT ? e.col : o ? ink : e.kind == HomeData.LEAVE ? Look.calm(HomeData.ORANGE, i > 2 ? Look.calm : 0) : t.dayOff == 0 && !e.allDay && e.kind != HomeData.GUESS && Look.calms ? SkyTint.blend(DayThread.ink(DayThread.hour(e.at)), Metro.SUB, Math.min(1, 0.35f + 2 * Look.calm)) : Metro.SUB;
            tp.setTypeface(mono);
            String r = says != null ? (String) says[0] : e.side != null ? e.side : t.dayOff == 0 ? when(e, now) : e.end > e.at && !e.allDay ? "until " + Day.hm(e.end) : e.allDay ? "all day" : "";
            if (small) r = "";
            tp.setTextSize(12 * sd); float rw = tp.measureText(r); tp.setTextAlign(Paint.Align.RIGHT); tp.setColor(says != null ? hue : e.kind == HomeData.GUESS && e.due ? HomeData.ORANGE : Metro.DIM); c.drawText(r, w, Metro.mid(tp, mid), tp);
            String at = e.when != null ? e.when : e.allDay ? "" : Day.hm(says != null ? (Long) says[2] : i == ring ? to : e.at);
            tp.setTextAlign(Paint.Align.LEFT);
            tp.setTypeface(mono);
            tp.setTextSize((o ? 15 : small ? 11 : 13) * sd);
            tp.setColor(hue);
            tp.setFontFeatureSettings("tnum");
            c.drawText(at, 0, Metro.mid(tp, mid), tp);
            tp.setFontFeatureSettings(null);
            tp.setTypeface(o ? MetroShade.light : mono); tp.setTextSize((o ? big() : slim ? 14 : small ? 12.5f : 16) * sd);
            tp.setColor(Metro.blend(slim ? e.kind == HomeData.LEAVE ? HomeData.ORANGE : Metro.SUB : small ? Metro.DIM : e.kind == HomeData.PLAN ? Metro.SUB : Metro.TEXT, 0xFFFFFFFF, g)); tp.setStrikeThruText(e.done);
            float soft = e.kind == HomeData.GUESS && t.dayOff == 0 && !o ? Look.soft(e.sure) * dp : 0;
            if (t.push.busy() && i != t.push.from && !o && says == null) soft = Math.max(soft, Works.blur(i - t.push.from) * dp);          // the held one is in focus, the others lie before and behind it
            if (soft > 0.05f) { tp.setMaskFilter(blur(soft)); if (e.sure < 0.6f) tp.setTypeface(MetroShade.light); }
            String title = calm(e.title), name = e.kind == HomeData.CHAT || e.note0 != null ? Metro.shrink(tp, title, w - col - rw - 10 * dp) : Metro.brief(tp, title, w - col - rw - 10 * dp);
            float nw = col + tp.measureText(name);
            c.drawText(name, col, Metro.mid(tp, mid), tp);
            tp.setStrikeThruText(false);
            tp.setMaskFilter(null);
            tp.setTypeface(mono);
            // since you last looked
            if (t.seenKeys != null && !t.seenKeys.isEmpty() && !past && !slim && e.kind != HomeData.GUESS && !t.seenKeys.contains(HomeSeen.flat(key))) {
                tp.setTextSize(12 * sd);
                tp.setColor(Metro.ACCENT);
                if (nw + 10 * dp + tp.measureText("new") < w - rw - 6 * dp) c.drawText("new", nw + 10 * dp, Metro.mid(tp, mid), tp);
            }
            if (says == null && (o || under(e)) && !e.line().isEmpty()) {
                tp.setTypeface(mono); tp.setTextSize((o ? 14 : 12) * sd); tp.setColor(e.note != null ? o || e.noteCol == HomeData.RED ? e.noteCol : Look.calm(e.noteCol, Look.calm) : bad ? HomeData.RED : Metro.DIM);
                String said = e.line() + way(e); c.drawText(e.kind == HomeData.CHAT || e.note0 != null ? Metro.shrink(tp, said, w - col) : Metro.brief(tp, said, w - col), col, Metro.mid(tp, o ? top + (head() + SAYS / 2f) * dp * k : mid + 19 * dp * k), tp);
            }
            if (o && says == null) {
                float from = top + (head() + (e.line().isEmpty() ? 0 : SAYS)) * dp * k; if (outAt >= 0) t.postInvalidateOnAnimation(); tp.setTextSize(14 * sd);
                if (full) Options.down(c, tp, opts, every, col, from, w - col, 15 * sd, k, ink, Metro.TEXT, 255, out(), dp, acts, all);
                else Options.draw(c, tp, t.ms, e.title, opts, col, Metro.mid(tp, from + Options.STEP / 2f * dp * k), w - col, 14 * sd, ink, Metro.SUB, 255, dp, acts, all);
            }
            c.restoreToCount(sc);
        }
        if (!waits.isEmpty()) {
            float y = t.total - 26 * dp - 13 * dp * k; tp.setTypeface(mono); tp.setTextAlign(Paint.Align.LEFT); tp.setTextSize(13 * sd); tp.setColor(Metro.DIM); c.drawText(Metro.brief(tp, waiting(), w - col), col, Metro.mid(tp, y), tp);
            acts.add(new Object[]{new RectF(col, y - 20 * dp, w, y + 24 * dp), new Runnable() { public void run() { everyRow = true; t.refresh(true); } }, false});
        }
        if (t.figures()) Keep.shown(t.getContext(), "figure " + t.figure.key);
        if (t.figures()) t.figureBox.set(Figure.draw(c, p, tp, t.figure, col, w, Math.min(t.total + 6 * dp, t.getHeight() - Figure.ROOM * dp), dp, sd));
        flow.drawn(keys); t.push.springs(c, t.axisX() - 4 * dp, p);
        if (t.marker >= 0) {                                                  // the dial's hand, scrubbed
            float my = t.yAt(t.marker);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(Math.max(1f, dp));
            p.setColor(HomeData.ORANGE);
            p.setPathEffect(t.ghost);
            c.drawLine(tx, my, w, my, p);
            p.setPathEffect(null);
            p.setStyle(Paint.Style.FILL);
            p.setColor(0xFF000000);
            c.drawRect(0, my - 9 * dp, tx - 4 * dp, my + 9 * dp, p);
            tp.setTypeface(mono);
            tp.setTextAlign(Paint.Align.LEFT);
            tp.setTextSize(12 * sd);
            tp.setColor(HomeData.ORANGE);
            c.drawText(Day.hm(t.marker), 0, Metro.mid(tp, my), tp);
        }
    }

    /** a title all in capitals, said quietly, also when only its head is ("APP UPDATED  Maps") (pure) */
    static String calm(String s) {
        int cut = s.indexOf("  ");
        return cut > 0 ? calm(s.substring(0, cut)) + ": " + s.substring(cut).trim() : s.length() < 5 || !s.equals(s.toUpperCase(java.util.Locale.ROOT)) || s.equals(s.toLowerCase(java.util.Locale.ROOT)) ? s : s.substring(0, 1) + s.substring(1).toLowerCase(java.util.Locale.ROOT);
    }

    /** ", free until 11:00" when nothing is on */
    private String free(long now) {
        if (t.view != HomeViews.NOW) return "";
        for (HomeData.Item e : t.items) if (e.kind == HomeData.EVENT && !e.allDay && !over(e, now)) { if (e.at <= now) return ""; long go = e.at; for (HomeData.Item g : t.items) if (g.kind == HomeData.LEAVE && g.at < e.at && g.at > e.at - 3 * 3600000L) go = g.at; return go > now ? ", free until " + Day.hm(go) : ""; }
        Ahead.Plays p = Forecast.chosen() == null ? null : Forecast.plays();                                                      // the evening is chosen: free until it takes you there
        if (p != null && p.leaves(0.5) > now) return ", free until " + Day.hm(p.leaves(0.5));
        return ", free for the rest of it";
    }

    /** minutes until you have to leave for the next event or it starts; 0 while one is on; -1 without one (pure) */
    static long untilNext(ArrayList<HomeData.Item> L, long now) {
        for (HomeData.Item e : L) {
            if (e.kind != HomeData.EVENT || e.allDay || over(e, now)) continue;
            long go = e.at;
            for (HomeData.Item g : L) if (g.kind == HomeData.LEAVE && g.at < e.at && g.at > e.at - 3 * 3600000L) go = g.at;
            return Math.max(0, (go - now) / 60000L);
        }
        return -1;
    }
    long untilNext() { return t.dayOff != 0 ? -1 : untilNext(t.items, System.currentTimeMillis()); }

    /** where the rows stand, for the day's thread: the open one parts it, the more the nearer it is */
    void beside(DayThread.Marks m, float top) {
        for (int i = 0; i < t.items.size() && i < t.tops.length; i++) {
            HomeData.Item e = t.items.get(i);
            float y = top + t.tops[i];
            m.add(y, y + t.hs[i] - 6 * t.dp, Math.max(e.id != 0 && e.id == lit ? litQ : 0, i == open ? chosen != null ? 0.9f : DayThread.pull(untilNext()) : 0), e.allDay || t.dayOff != 0 || t.about != null && e.kind != HomeData.EVENT ? -1 : DayThread.hour(e.at), gone(e, System.currentTimeMillis()));
        }
        if (open < 0 || open >= t.items.size() || open >= t.tops.length || t.push.busy()) return;
        HomeData.Item e = t.items.get(open);
        int n = ways();
        boolean says = !e.line().isEmpty();
        if (n == 0 && !says) return;
        float k = t.k() * t.dp, y = top + (openTop < 0 ? t.tops[open] : openTop), at = y + head() * k;
        DayThread.Tree b = Threaded.tree(y + (head() - 3) * k, e.note0 != null ? HomeThread.colourOf(t.ms.l, e) : DayThread.ink(e.allDay ? DayThread.hour(System.currentTimeMillis()) : DayThread.hour(e.at)), t.dp, t.k());
        if (says) b.at.add(at + SAYS / 2f * k); else if (n > 0) b.at.add(at + Options.STEP / 2f * k); b.grow = out(); m.trees.add(b);
    }

    /** how much of an event is over while it is on, 0..1; -1 when it isn't on (pure) */
    static float gone(HomeData.Item e, long now) { return e.kind != HomeData.EVENT || e.allDay || e.end <= e.at || now < e.at || now >= e.end ? -1 : (now - e.at) / (float) (e.end - e.at); }

    /** a tap on one of the open row's words */
    boolean tap(float x, float y) {
        for (Object[] a : acts) if (((RectF) a[0]).contains(x, y)) { t.performHapticFeedback(1); MetroFx.sound(t.getContext(), MetroFx.TICK); ((Runnable) a[1]).run(); return true; }
        return false;
    }

    /** a tap on row i: it unfolds with what can be done, one under the other; again: the home is about it (Gather); one that can only be opened opens */
    void row(int i) {
        HomeData.Item e = t.items.get(i); t.performHapticFeedback(1); MetroFx.sound(t.getContext(), MetroFx.TICK); if (t.dayOff == 0 && t.about == null) Stale.acted(t.ms.l, e);
        if (e.kind == HomeData.GUESS && e.open != null) { e.open.run(); return; }                                                 // one of two evenings
        if ((i != open || !full) && (Options.item(t.ms, t, e).size() > 1 || e.open == null)) { unfold(e); return; }
        if (i == open && t.about == null && Options.about(e.kind) && e.kind != HomeData.TASK) { t.about(e); return; }
        if (t.about != null || e.kind == HomeData.TASK) { chosen = ""; full = false; t.refresh(true); return; }                 // (opening a task would tick it off: that is a word)
        if (e.open != null) { Unfold.arm(t, 0, t.tops[i], t.getWidth(), t.tops[i] + t.hs[i], e.title, e.sub, e.col); e.open.run(); }
    }

    void move(final HomeData.Item e) {
        final int[] by = {15, 30, 60, 120, -15, -30}; final ArrayList<Integer> can = new ArrayList<Integer>(); ArrayList<String> s = new ArrayList<String>();
        for (int m : by) if (e.at + m * 60000L > System.currentTimeMillis()) { can.add(m); s.add(Depart.span(Math.abs(m)) + (m > 0 ? " later" : " earlier") + ", to " + Day.hm(e.at + m * 60000L)); }
        final HomeDial dl = HomeDial.last == null ? null : HomeDial.last.get(); if (dl == null) return;
        t.ms.l.glass().list("Move " + e.title, "OR HOLD THE ROW AND DRAG IT", s.toArray(new String[0]), -1, new Glass.Pick() { public void on(int i) {
            long d = can.get(i) * 60000L; if (Fork.on()) dl.tryIt(e.id, e.at + d, e.end + d); else dl.doMove(e, e.at + d, e.end + d);
        } }).show();
    }
}
