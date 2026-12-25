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
 * What the home shows: the date and the four views as words, one ring with what is left of
 * the day, a line of facts, the day as plain rows, and the terminal's rows that need you, else none.
 *
 *   ring     what is left of the day's events; a tap beside them brings the three rings back for a few seconds. With nothing
 *            near it closes to a line, the time and what comes next (HomeDial.size); a tap opens it
 *   facts    the weather, the charge, the network: only what is out of the ordinary
 *   day      HomeTimeline drawn by TimelinePlain
 *   needs    at most three rows; a tap does what the row does, a hold opens its menu. The whole terminal, with its command line,
 *            comes in place of the day with a tap on the bright view's name
 */
final class HomeClean {
    private HomeClean() { }

    // ================================================================ what counts (no Android here: HomeCleanTest)

    static final int MOST = 3;
    static final long SOON = 60 * 60000L, LEAVING = 45 * 60000L;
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
        ArrayList<HomeData.Row> out = new ArrayList<HomeData.Row>();
        for (HomeData.Row x : all) {
            if (CONTEXT.contains(x.key) != facts || x.key.equals("next") || x.value.isEmpty()) continue;      // (what is next is the day's first row)
            if (matters(x, pins.contains(x.key)) || lowCell && x.key.equals("cell")) out.add(x);
        }
        return out;
    }

    /** something on now, starting within the hour, or to leave for within three quarters of one */
    static boolean near(long now, long[] at, long[] end, long[] leave) {
        for (int i = 0; i < at.length; i++) if (end[i] > now && at[i] - now <= SOON) return true;
        for (long l : leave) if (l > now - 5 * 60000L && l - now <= LEAVING) return true;
        return false;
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
        private float[] right = {}; private float x0, y0; private boolean longDone; HomeTerminal term;

        Rows(MetroStart ms, boolean facts) { super(ms.l); this.ms = ms; this.facts = facts; dp = ms.dp; sd = ms.sd; tp.setTypeface(MetroShade.mono(ms.l)); setClickable(true); }

        @Override void refresh(boolean force) { }                    // the terminal feeds it (HomeTerminal.refresh)

        void feed(ArrayList<HomeData.Row> all, boolean lowCell) {
            ArrayList<HomeData.Row> L = pick(all, HomeMenu.set(Prefs.of(ms.l), "hmPin_" + HomeViews.of(ms.l)), facts, lowCell);
            int was = height(); more = facts ? 0 : Math.max(0, L.size() - MOST);
            rows = facts || more == 0 ? L : new ArrayList<HomeData.Row>(L.subList(0, MOST));
            StringBuilder b = new StringBuilder(); for (HomeData.Row x : rows) b.append(x.label()).append(' ').append(x.value).append(' ').append(x.right).append(". ");
            setContentDescription(b.length() == 0 ? facts ? "all quiet" : "" : b.toString());
            if (height() != was) requestLayout();
            invalidate();
        }

        private float row() { return 34 * dp * Math.max(1f, sd / dp); }
        int height() { return Math.round(facts ? row() : rows.isEmpty() ? 0 : rows.size() * row() + 8 * dp); }

        @Override protected void onMeasure(int w, int h) { setMeasuredDimension(MeasureSpec.getSize(w), height()); }

        @Override protected void onDraw(Canvas c) {
            float w = getWidth(), base = Metro.mid(tp, 0); ArrayList<String> keys = new ArrayList<String>(); right = new float[rows.size()];
            tp.setTextAlign(Paint.Align.LEFT);
            if (facts) {
                tp.setTextSize(12 * sd); float y = Metro.mid(tp, row() / 2), x = 0;
                if (rows.isEmpty()) { tp.setColor(Metro.DIM); c.drawText("all quiet", 0, y, tp); }
                for (int i = 0; i < rows.size(); i++) {
                    HomeData.Row r = rows.get(i); String v = brief(r.value); float kw = tp.measureText(r.label() + " "), vw = tp.measureText(v);
                    if (x + kw + vw > w && i > 0) break;
                    float[] f = flow.go(this, r.key, x, dp); keys.add(r.key); int a = Math.round(255 * f[1]);
                    tp.setColor(HomeTimeline.withA(Metro.DIM, a)); c.drawText(r.label(), f[0], y, tp);
                    tp.setColor(HomeTimeline.withA(colour(r), a)); c.drawText(v, f[0] + kw, y, tp);
                    x += kw + vw + 18 * dp; right[i] = x;
                }
            } else {
                float kw = 76 * dp; tp.setTextSize(13 * sd); for (HomeData.Row r : rows) kw = Math.max(kw, Math.min(w * 0.36f, tp.measureText(r.label()) + 14 * dp));
                for (int i = 0; i < rows.size(); i++) {
                    HomeData.Row r = rows.get(i); float[] f = flow.go(this, r.key, 6 * dp + i * row(), dp); keys.add(r.key); int a = Math.round(255 * f[1]);
                    tp.setTextSize(13 * sd); base = Metro.mid(tp, f[0] + row() / 2);
                    String side = i == rows.size() - 1 && more > 0 ? more + " more" : r.right; tp.setTextSize(10 * sd); float rw = side.isEmpty() ? 0 : Math.min(w * 0.32f, tp.measureText(side)) + 10 * dp;
                    if (rw > 0) { tp.setTextAlign(Paint.Align.RIGHT); tp.setColor(HomeTimeline.withA(Metro.DIM, a)); c.drawText(Metro.shrink(tp, side, w * 0.32f), w, base, tp); tp.setTextAlign(Paint.Align.LEFT); }
                    tp.setTextSize(13 * sd); tp.setColor(HomeTimeline.withA(Metro.DIM, a)); c.drawText(Metro.shrink(tp, r.label(), kw - 10 * dp), 0, base, tp);
                    tp.setTextSize(13 * sd); tp.setColor(HomeTimeline.withA(colour(r), a)); String v = Metro.shrink(tp, r.value, w - kw - rw); c.drawText(v, kw, base, tp);
                    Sure.rule(c, p, kw, kw + tp.measureText(v), base + 6 * dp, HomeTimeline.withA(colour(r), a), Sure.of(r), dp);
                }
            }
            flow.drawn(keys);
        }

        private int at(float x, float y) {
            if (facts) { for (int i = 0; i < right.length; i++) if (x < right[i]) return i; return -1; }
            int i = (int) ((y - 6 * dp) / row()); return i < 0 || i >= rows.size() ? -1 : i;
        }

        private final Runnable hold = new Runnable() { public void run() {
            int i = at(x0, y0); if (i < 0) return;
            longDone = true; performHapticFeedback(HapticFeedbackConstants.LONG_PRESS); HomeMenu.row(ms, term, rows.get(i), HomeViews.of(ms.l));
        } };

        @Override boolean emptyAt(float x, float y) { return at(x, y) < 0; }

        @Override public boolean onTouchEvent(MotionEvent e) {
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN: x0 = e.getX(); y0 = e.getY(); longDone = false; postDelayed(hold, ViewConfiguration.getLongPressTimeout()); return true;
                case MotionEvent.ACTION_MOVE: if (Math.hypot(e.getX() - x0, e.getY() - y0) > ViewConfiguration.get(getContext()).getScaledTouchSlop()) { removeCallbacks(hold); longDone = true; } return true;
                case MotionEvent.ACTION_CANCEL: removeCallbacks(hold); return true;
                case MotionEvent.ACTION_UP: {
                    removeCallbacks(hold); if (longDone) return true;
                    int i = at(x0, y0); if (i < 0) return true;
                    HomeData.Row r = rows.get(i); MetroFx.both(this, MetroFx.TICK); HomeViews.tapped(ms.l, r.key);
                    boolean last = i == rows.size() - 1 && more > 0 && x0 > getWidth() * 0.7f;
                    if (last || !r.detail.isEmpty()) { if (!last) term.open.add(r.key); term.setTerm(true); }     // its lines, in the terminal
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
