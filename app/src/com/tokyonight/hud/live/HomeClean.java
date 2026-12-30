package com.tokyonight.hud.live;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;

/**
 * Which of the view's figures the home shows by itself: a line of facts that are out of the ordinary, and up to three that need you,
 * without what is said on top already (NowPick). A tap does what the figure does, a hold opens its menu.
 */
final class HomeClean {
    private HomeClean() { }

    // ================================================================ what counts (no Android here: HomeCleanTest)

    static final int MOST = 3;
    /** rows that say how things stand, not what waits for you */
    static final HashSet<String> CONTEXT = new HashSet<String>(Arrays.asList("rain", "wx", "wind", "cloud", "sky", "aurora", "cell", "battery", "net", "mem", "storage", "steps"));

    /** a row worth showing by itself: an alert, something running, one you pinned, one whose moment it is, or in a warning colour */
    static boolean matters(HomeData.Row x, boolean pinned) {
        if (x.alert || x.stage || pinned || x.score >= 0.5f || x.col == HomeData.RED || x.col == HomeData.ORANGE) return true;
        if (x.key.equals("chats")) return !x.value.startsWith("nothing");
        return x.key.equals("rain") && !x.value.equals("dry");
    }

    /** the rows for the line of facts (facts), or those that need you */
    static ArrayList<HomeData.Row> pick(ArrayList<HomeData.Row> all, java.util.Set<String> pins, boolean facts, boolean lowCell) {
        ArrayList<HomeData.Row> out = new ArrayList<HomeData.Row>(); int said = 0;
        for (HomeData.Row x : all) {
            if (CONTEXT.contains(x.key) != facts || x.key.equals("next") || x.value.isEmpty()) continue;      // (what is next is the day's first row)
            if (matters(x, pins.contains(x.key)) || lowCell && x.key.equals("cell")) out.add(Said.is(x.key) ? said++ : out.size(), x);       // yours come first
        }
        return out;
    }

    /** the phone itself, only what is out of the ordinary: memory or storage nearly full, no network */
    static String phone(float ramPct, float freePart, String net) {
        ArrayList<String> L = new ArrayList<String>();
        if (ramPct > 85) L.add("memory " + Math.round(ramPct) + "%");
        if (freePart < 0.1f) L.add("storage " + Math.round(100 - freePart * 100) + "% full");
        if ("OFFLINE".equals(net)) L.add("offline");
        StringBuilder b = new StringBuilder(); for (String s : L) b.append(b.length() == 0 ? "" : " \u00b7 ").append(s);
        return b.toString();
    }

    /** a value without its second half ("26% · out 1.2 W": "26%") */
    static String brief(String v) { int i = v.indexOf(" \u00b7 "); return i < 0 ? v : v.substring(0, i); }

    // ================================================================ moving into place

    /** things in a list, each on a spring to its place: one that is new comes up from a little below */
    static final class Flow {
        private final HashMap<String, Spring[]> at = new HashMap<String, Spring[]>();
        private boolean first = true;

        /** {where to draw it, how much of it shows} */
        float[] go(View v, String key, float to, float dp) {
            Spring[] s = at.get(key);
            if (!Motion.on(v.getContext()) || first) { if (s == null) at.put(key, s = make(to, 1)); s[0].set(to); s[1].set(1); }
            else {
                if (s == null) at.put(key, s = make(to + 14 * dp, 0));
                long now = Motion.now(); s[0].to(to, now); s[1].to(1, now);
                if (!s[0].still(to) || !s[1].still(1)) v.postInvalidateOnAnimation();
            }
            return new float[]{s[0].v, Math.max(0, Math.min(1, s[1].v))};
        }
        private static Spring[] make(float y, float a) { return new Spring[]{new Spring(y, 260, 22), new Spring(a, 200, 28)}; }

        /** things that stand in for others: each begins where the one it comes from was (new key, old key); the rest come in new */
        void take(java.util.Map<String, String> from) {
            HashMap<String, Spring[]> was = new HashMap<String, Spring[]>(at); at.clear(); first = false;
            for (java.util.Map.Entry<String, String> e : from.entrySet()) { Spring[] s = was.get(e.getValue()); if (s != null) at.put(e.getKey(), s); }
        }
        /** drawn once: from now on things move; those no longer in the list are forgotten */
        void drawn(java.util.Collection<String> keys) { first = false; at.keySet().retainAll(keys); }
        void restart() { at.clear(); first = true; }
    }

    // ================================================================ the two views

    /** facts in one line of words, or up to three rows */
    static final class Rows extends HomeView {
        final MetroStart ms; final boolean facts; private final float dp, sd;
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG); private final android.text.TextPaint tp = new android.text.TextPaint(Paint.ANTI_ALIAS_FLAG);
        private ArrayList<HomeData.Row> rows = new ArrayList<HomeData.Row>(); private int more; private final Flow flow = new Flow();
        private float[] right = {}; private float x0, y0; private boolean longDone; HomeRows term;

        Rows(MetroStart ms, boolean facts) { super(ms.l); this.ms = ms; this.facts = facts; dp = ms.dp; sd = ms.sd; tp.setTypeface(MetroShade.mono(ms.l)); setClickable(true); }

        @Override void refresh(boolean force) { }                    // the terminal feeds it (HomeRows.refresh)

        void feed(ArrayList<HomeData.Row> all, boolean lowCell, java.util.Set<String> told) {
            ArrayList<HomeData.Row> L = pick(all, HomeMenu.set(Prefs.of(ms.l), "hmPin_" + HomeViews.of(ms.l)), facts, lowCell);
            for (int i = L.size() - 1; i >= 0; i--) {
                HomeData.Row r = L.get(i); boolean calm = !r.alert && !r.stage && !facts;
                if (told.contains(r.key) || r.stage || calm && (Adapt.unliked(ms.l, r.key) || Density.level != Density.FULL)) L.remove(i);
            }
            int was = height(), yours = 0; for (HomeData.Row x : L) if (Said.is(x.key)) yours++; int most = Math.max(MOST, yours + 1); more = facts ? 0 : Math.max(0, L.size() - most);
            rows = facts || more == 0 ? L : new ArrayList<HomeData.Row>(L.subList(0, most));
            if (chosen != null) {
                HomeData.Row at = null;
                for (HomeData.Row x : rows) if (x.key.equals(chosen)) at = x;
                if (at == null) { chosen = null; opts = null; } else opts = Options.row(ms, term, at);
            }
            StringBuilder b = new StringBuilder(); for (HomeData.Row x : rows) b.append(x.label()).append(' ').append(x.value).append(' ').append(x.right).append(". ");
            setContentDescription(b.toString());
            if (height() != was) requestLayout();
            invalidate();
        }

        private float row() { return 38 * dp * Math.max(1f, sd / dp); }
        // ---- one unfolded in its place: its lines, and what can be done (Options)
        private static final int LINES = 3; private String chosen; private Options.Opts opts; private final ArrayList<Object[]> hits = new ArrayList<Object[]>();
        private boolean every; private long outAt = -1;
        private float out() { float g = outAt < 0 || !Motion.on(ms.l) ? 1 : Motion.out((Motion.now() - outAt) / 300f); if (g >= 1) outAt = -1; return g; }
        private final Runnable all = new Runnable() { public void run() { every = true; requestLayout(); invalidate(); } };
        /** what hangs off the thread: the open one's lines and what can be done */
        void beside(DayThread.Marks m, float top) {
            for (int i = 0; i < rows.size(); i++) {
                HomeData.Row r = rows.get(i);
                if (!r.key.equals(chosen) || opts == null) continue;
                float k = row() / 38, y = top + topOf(i), at = y + row();
                DayThread.Tree b = Threaded.tree(y + 31 * k, colour(r) == Metro.TEXT ? DayThread.ink(DayThread.hour(System.currentTimeMillis())) : colour(r), dp, Math.max(1f, sd / dp));
                if (lines(r) > 0) b.at.add(at + 13 * k); else if (Options.rows(opts, every) > 0) b.at.add(at + Options.STEP / 2f * k); b.grow = out(); m.trees.add(b);
            }
        }
        private int lines(HomeData.Row r) { return Math.min(r.key.equals("lasts") ? 5 : LINES, r.detail.size()); }
        private boolean small(HomeData.Row r) { return !facts && !r.key.equals(chosen) && Stale.small(ms.l, r); }
        private float high(HomeData.Row r) { return small(r) ? row() * 26 / 38 : row() + (r.key.equals(chosen) ? (lines(r) * 26 + (opts == null ? 0 : Options.rows(opts, every)) * Options.STEP + 8) * row() / 38 : 0); }
        private float topOf(int i) { float y = 6 * dp; for (int k = 0; k < i; k++) y += high(rows.get(k)); return y; }
        private void choose(HomeData.Row r) {
            chosen = r == null || r.key.equals(chosen) ? null : r.key;
            every = false;
            outAt = Motion.now();
            opts = chosen == null ? null : Options.row(ms, term, r);
            requestLayout();
            invalidate();
        }

        int height() { return Math.round(rows.isEmpty() ? 0 : facts ? row() : topOf(rows.size()) + 2 * dp); }

        @Override protected void onMeasure(int w, int h) { setMeasuredDimension(MeasureSpec.getSize(w), height()); }

        @Override protected void onDraw(Canvas c) {
            float w = getWidth(), base = Metro.mid(tp, 0); ArrayList<String> keys = new ArrayList<String>(); right = new float[rows.size()];
            tp.setTextAlign(Paint.Align.LEFT);
            if (facts) {
                tp.setTextSize(13 * sd); float y = Metro.mid(tp, row() / 2), x = 0;
                for (int i = 0; i < rows.size(); i++) {
                    HomeData.Row r = rows.get(i); String v = brief(r.value); float kw = tp.measureText(r.label() + " "), vw = tp.measureText(v);
                    if (x + kw + vw > w && i > 0) break;
                    float[] f = flow.go(this, r.key, x, dp); keys.add(r.key); int a = Math.round(255 * f[1]);
                    tp.setColor(HomeTimeline.withA(Metro.DIM, a)); c.drawText(r.label(), f[0], y, tp);
                    tp.setColor(HomeTimeline.withA(colour(r), a)); c.drawText(v, f[0] + kw, y, tp);
                    x += kw + vw + 18 * dp; right[i] = x;
                }
            } else {
                hits.clear();
                for (int i = 0; i < rows.size(); i++) {
                    HomeData.Row r = rows.get(i);
                    float[] f = flow.go(this, r.key, topOf(i), dp);
                    keys.add(r.key);
                    long late = ms.comes(this, topOf(i), i);
                    int a = Math.round(255 * f[1] * Motion.boot(late, 320) * (i == pushed ? 1 - 0.75f * Math.max(0, push) / (56 * dp) : pushed >= 0 && push > 0 ? 0.35f : 1));      // the pushed one fades as it goes, over the others dimmed
                    if (Motion.booting()) postInvalidateOnAnimation();
                    int sv = c.save();
                    c.translate(-(1 - Motion.spring(Motion.bootRaw(late, 420))) * 28 * dp, 0);
                    if (push < 0 && pushed >= 0) c.translate(0, i == pushed ? push : i >= before() && i < pushed ? row() : 0);
                    else if (i > pushed && pushed >= 0) c.translate(0, push);          // those below make room
                    else if (i == pushed) c.translate(0, push);
                    tp.setTextSize(13 * sd); base = Metro.mid(tp, f[0] + (small(r) ? row() * 13 / 38 : row() / 2));
                    boolean acts = Said.is(r.key) && r.keys != null;
                    boolean small = small(r);
                    String side = small && !(i == rows.size() - 1 && more > 0) ? "" : acts ? r.keys[0] : i == rows.size() - 1 && more > 0 ? more + " more" : r.right;
                    tp.setTextSize((acts ? 14 : 10) * sd);
                    float rw = side.isEmpty() ? 0 : Math.min(w * 0.32f, tp.measureText(side)) + 10 * dp;
                    if (rw > 0) {
                        tp.setTextAlign(Paint.Align.RIGHT);
                        tp.setColor(HomeTimeline.withA(acts ? DayThread.ink(DayThread.hour(System.currentTimeMillis())) : Metro.DIM, a));
                        if (acts) {
                            final Runnable k0 = r.keyRun[0];
                            hits.add(new Object[]{
                                new android.graphics.RectF(w - rw - 10 * dp, f[0], w, f[0] + row()), new Runnable() {
                                    public void run() { k0.run(); if (ms.homeView != null) ms.homeView.refresh(true); }
                                }
                            });
                        }
                        c.drawText(Metro.brief(tp, side, w * 0.32f), w, base, tp);
                        tp.setTextAlign(Paint.Align.LEFT);
                    }
                    tp.setTextSize(13 * sd);
                    tp.setColor(HomeTimeline.withA(Metro.DIM, a));
                    String name = Metro.shrink(tp, r.label(), w * 0.36f);
                    c.drawText(name, 0, base, tp);
                    float X = Threaded.TIME * sd, kw = Math.max(X, tp.measureText(name) + 12 * dp);
                    tp.setTextSize(15 * sd); tp.setColor(HomeTimeline.withA(r.key.equals("chats") && colour(r) == Metro.TEXT ? Ink.now(ms.l, Metro.TEXT) : colour(r), a)); String v = small ? "" : r.key.startsWith("chat") ? Metro.shrink(tp, r.value, w - kw - rw) : Metro.brief(tp, r.value, w - kw - rw); c.drawText(v, kw, base, tp);
                    if (!small) Sure.rule(c, p, kw, kw + tp.measureText(v), base + 6 * dp, HomeTimeline.withA(colour(r), a), Sure.of(r), dp);
                    if (r.key.equals(chosen) && opts != null) {
                        float k = row() / 38, y = f[0] + row();
                        for (int q = 0; q < lines(r); q++, y += 26 * k) {
                            Object[] o = r.detail.get(q);
                            tp.setTypeface(MetroShade.regular);
                            tp.setTextSize(13 * sd);
                            tp.setColor(HomeTimeline.withA(o.length > 1 && o[1] != null ? Metro.TEXT : Metro.SUB, a));
                            c.drawText(Metro.shrink(tp, String.valueOf(o[0]).trim(), w - X), X, Metro.mid(tp, y + 13 * k), tp);
                            if (o.length > 3 && o[3] instanceof Float) { float u = Math.min(1, (Float) o[3]); p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(1.4f * dp); p.setColor(HomeTimeline.withA(u >= 1 ? HomeData.ORANGE : Metro.DIM, a)); c.drawLine(X, y + 24 * k, X + (w - X) * u, y + 24 * k, p); }        // full: longer than you usually take
                            hits.add(new Object[]{new android.graphics.RectF(0, y, w, y + 26 * k), o.length > 1 ? o[1] : null});
                        }
                        Options.down(c, tp, opts, every, X, y, w - X, 15 * sd, k / dp, DayThread.ink(DayThread.hour(System.currentTimeMillis())), Metro.TEXT, a, out(), dp, hits, all);
                        if (outAt >= 0) postInvalidateOnAnimation();
                        tp.setTypeface(MetroShade.mono(ms.l));
                    }
                    c.restoreToCount(sv);
                }
            }
            flow.drawn(keys);
        }

        private int at(float x, float y) {
            if (facts) { for (int i = 0; i < right.length; i++) if (x < right[i]) return i; return -1; }
            for (int i = 0; i < rows.size(); i++) if (y >= topOf(i) && y < topOf(i) + high(rows.get(i))) return i; return -1;
        }

        private final Runnable hold = new Runnable() { public void run() {
            int i = at(x0, y0); if (i < 0) return;
            longDone = true; performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
            if (facts) { HomeMenu.row(ms, term, rows.get(i), HomeViews.of(ms.l)); return; }
            pushed = i;                                            // let go: its menu; pushed down: not like this (Adapt.unlike); drawn up: before those above (Order)
            if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(true);
        } };
        private int pushed = -1; private float push; private static final float ENOUGH = 40;
        /** where the one drawn up would stand: before this row; its own place while it is not far enough up */
        private int before() { if (pushed < 0 || push >= -0.5f * row()) return pushed; float y = topOf(pushed) + push + row() / 2; int t = pushed; while (t > 0 && y < topOf(t - 1) + high(rows.get(t - 1)) * 0.6f) t--; return t; }
        private void release(boolean menu) {
            int i = pushed, to = before(); boolean far = push >= ENOUGH * dp;
            pushed = -1;
            push = 0;
            invalidate();
            if (i < 0 || i >= rows.size() || !menu) return;
            HomeData.Row r = rows.get(i);
            if (to < i) { Order.place(ms, term, term.all, r, to > 0 ? rows.get(to - 1) : null, rows.get(to)); return; }
            if (!far || r.alert || r.stage) { HomeMenu.row(ms, term, r, HomeViews.of(ms.l)); return; }
            performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
            HomeMenu.unlike(ms, term, r, 1);
        }

        @Override boolean emptyAt(float x, float y) { return at(x, y) < 0; }

        @Override public boolean onTouchEvent(MotionEvent e) {
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN: x0 = e.getX(); y0 = e.getY(); longDone = false; postDelayed(hold, Hold.wait(getContext())); return true;
                case MotionEvent.ACTION_MOVE: if (pushed >= 0) {
                    float was = push; int at = before(); push = Math.max(-topOf(pushed), Math.min(56 * dp, e.getY() - y0)); if (before() != at) performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                    if (was < ENOUGH * dp != push < ENOUGH * dp) performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                    invalidate();
                    return true;
                }
                if (Math.hypot(e.getX() - x0, e.getY() - y0) > ViewConfiguration.get(getContext()).getScaledTouchSlop()) {
                    removeCallbacks(hold);
                    longDone = true;
                }
                return true;
                case MotionEvent.ACTION_CANCEL: removeCallbacks(hold); release(false); return true;
                case MotionEvent.ACTION_UP: {
                    removeCallbacks(hold); if (pushed >= 0) { release(true); return true; } if (longDone) return true;
                    int i = at(x0, y0); if (i < 0) return true;
                    HomeData.Row r = rows.get(i); MetroFx.both(this, MetroFx.TICK); HomeViews.tapped(ms.l, r.key);
                    boolean last = i == rows.size() - 1 && more > 0 && x0 > getWidth() * 0.7f;
                    if (!facts) for (Object[] o : hits) if (((android.graphics.RectF) o[0]).contains(x0, y0)) { if (o[1] != null) ((Runnable) o[1]).run(); return true; }
                    if (last) term.setTerm(true);                                                                  // all the figures
                    else if (!facts) choose(r);
                    else if (r.open != null) { Unfold.arm(this, 0, facts ? 0 : 6 * dp + i * row(), getWidth(), facts ? row() : 6 * dp + (i + 1) * row(), r.label(), r.value, colour(r)); r.open.run(); }
                    return true;
                }
                default: return true;
            }
        }
    }

    /** one colour until something matters */
    static int colour(HomeData.Row r) { return r.alert || r.col == HomeData.RED ? HomeData.RED : r.stage || r.col == HomeData.ORANGE ? Metro.role(r.col) : Metro.TEXT; }
}
