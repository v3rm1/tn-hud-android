package com.tokyonight.hud.live;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.text.TextPaint;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.ViewConfiguration;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.TreeMap;

/**
 * The thread as the app list, from a tap on "apps" until one is opened, a tap beside it or back. The letters stand along the thread: slid
 * along with a finger, each lets its apps out on a line of their own (DayThread.Tree), the most used first; let go there and that one opens,
 * or move across and pick by name. A tap on a letter leaves its apps standing. Before a letter: the apps you are likely to want now.
 * Held, a name opens in its place: its newest messages, its own shortcuts, how long it was used today, what you usually open after it.
 * Names only: no icon is loaded. initial() and at() are pure (KinTest).
 */
final class HomeApps {
    private static final float EDGE = 56;                          // dp: up to here the finger is on the letters
    private final MetroStart ms; private final HomeThread th; private final float dp; private final TextPaint tp = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final TreeMap<String, ArrayList<HudLauncher.App>> by = new TreeMap<String, ArrayList<HudLauncher.App>>(); private String[] letters = {};
    private String letter; private int pick = -1, page, slot = -1; private float y0, y1, k = 1, x0d, y0d; private boolean column, moved, spent; private long outAt;
    HudLauncher.App open;
    private Options.Opts opts;
    private final ArrayList<Object[]> says = new ArrayList<Object[]>();
    private boolean every;
    private final ArrayList<Object[]> hits = new ArrayList<Object[]>();
    private ArrayList<HudLauncher.App> likely = new ArrayList<HudLauncher.App>();

    HomeApps(MetroStart ms, HomeThread th) { this.ms = ms; this.th = th; dp = ms.dp; }

    /** the letter a name stands under, "#" for anything else (pure) */
    static String initial(String label) {
        String s = java.text.Normalizer.normalize(label.trim(), java.text.Normalizer.Form.NFD);
        for (int i = 0; i < s.length(); i++) {
            char c = Character.toUpperCase(s.charAt(i));
            if (c >= 'A' && c <= 'Z') return String.valueOf(c);
            if (Character.isLetter(c) && Character.getType(c) != Character.NON_SPACING_MARK) return String.valueOf(c);
            if (Character.isDigit(c)) return "#";
        }
        return "#";
    }
    /** which of n between two heights (pure) */
    static int at(float y, float y0, float y1, int n) { return Math.max(0, Math.min(n - 1, (int) ((y - y0) / Math.max(1, y1 - y0) * n))); }

    /** the letters, or (an app) that name opened in its place; from: the shortcut under the home it is, or -1 */
    void show(HudLauncher.App a, int from) {
        by.clear(); final long t = System.currentTimeMillis(); ArrayList<String> keys = new ArrayList<String>(); likely.clear();
        for (HudLauncher.App x : ms.l.apps) {
            if (ms.l.hidden(x)) continue;
            keys.add(x.key);
            String i = initial(x.label);
            ArrayList<HudLauncher.App> L = by.get(i);
            if (L == null) by.put(i, L = new ArrayList<HudLauncher.App>());
            L.add(x);
        }
        // (the list is in the order of the names already: that stays among the unused)
        for (ArrayList<HudLauncher.App> L : by.values()) Collections.sort(L, new Comparator<HudLauncher.App>() {
            public int compare(HudLauncher.App x, HudLauncher.App y) { return Float.compare(y.now(t), x.now(t)); }
        });
        letters = by.keySet().toArray(new String[0]);
        try {
            for (String s : Learn.predict(ms.l, keys, 6)) for (HudLauncher.App x : ms.l.apps) if (x.key.equals(s)) likely.add(x);
        } catch (Throwable e) {
            Incidents.fail(ms.l, "apps", e);
        }
        if (likely.isEmpty()) {
            likely.addAll(ms.l.apps);
            for (int i = likely.size() - 1; i >= 0; i--) if (ms.l.hidden(likely.get(i))) likely.remove(i);
            Collections.sort(likely, new Comparator<HudLauncher.App>() {
                public int compare(HudLauncher.App x, HudLauncher.App y) { return Float.compare(y.now(t), x.now(t)); }
            });
            while (likely.size() > 6) likely.remove(6);
        }
        letter = null; page = 0; pick = -1; open = null; outAt = Motion.now(); if (a != null) card(a, from);
    }

    // ---- what stands beside them
    private List<HudLauncher.App> names() { ArrayList<HudLauncher.App> L = letter == null ? null : by.get(letter); return L == null ? likely : L; }
    private int fits() { return Math.max(3, (int) ((y1 - y0 - 12 * dp) / (Options.STEP * k * dp))); }
    private int pages() { int n = names().size(), f = fits(); return n <= f ? 1 : (n + f - 2) / (f - 1); }
    private int first() { return pages() == 1 ? 0 : page * (fits() - 1); }
    /** names on this page, and one line more: "search" before a letter, "n more" when they don't fit */
    private int shown() { return pages() == 1 ? names().size() : Math.min(fits() - 1, names().size() - first()); }
    private String last() { return letter == null ? "search" : pages() > 1 ? page + 1 < pages() ? names().size() - first() - shown() + " more" : "back to the first" : null; }
    private int lines() { return shown() + (last() == null ? 0 : 1); }
    private float letterY(int i) { return y0 + (i + 0.5f) * (y1 - y0) / Math.max(1, letters.length); }
    private float hang() { int i = java.util.Arrays.asList(letters).indexOf(letter); return i < 0 ? y0 : letterY(i); }
    private float top() {
        float h = lines() * Options.STEP * k * dp, a = letter == null ? y0 + 16 * dp : hang() - Options.STEP / 2f * k * dp;
        return Math.max(y0 + 4 * dp, Math.min(y1 - h - 4 * dp, a));
    }
    private float out() { return !Motion.on(ms.l) ? 1 : Motion.out((Motion.now() - outAt) / 220f); }

    void marks(DayThread.Marks m, float v) {
        if (y1 <= y0) return;
        int col = open != null ? MetroIcons.app(ms.l, open.cn.getPackageName()) : DayThread.ink(DayThread.hour(System.currentTimeMillis()));
        float step = Options.STEP * k * dp;
        DayThread.Tree t;
        if (open != null) {
            float y = y0 + 34 * k * dp; t = Threaded.tree(y0 + 16 * k * dp, col, dp, k); if (!says.isEmpty()) t.at.add(y + 13 * k * dp); else if (Options.rows(opts, every) > 0) t.at.add(y + step / 2);
        } else { float y = top(); t = Threaded.tree(letter == null ? y + step / 2 : hang(), col, dp, k); t.side = letter == null ? t.lane : 42 * dp; for (int i = 0; i < lines(); i++) t.at.add(y + (i + 0.5f) * step); }
        if (t.at.isEmpty()) return; t.grow = Math.min(out(), Math.max(0.01f, v)); m.trees.add(t);
    }

    /** between two heights, v of it out */
    void draw(Canvas c, float from, float to, float x1, float sd, float v) {
        y0 = from + 8 * dp;
        y1 = to - 10 * dp;
        k = Math.max(1, sd / dp);
        hits.clear();
        int a = Math.round(255 * v);
        float X = (Threaded.ROOM + Threaded.TIME * k) * dp, room = x1 - X, o = out();
        int ink = DayThread.ink(DayThread.hour(System.currentTimeMillis()));
        tp.setTextAlign(Paint.Align.LEFT);
        if (o < 1) th.postInvalidateOnAnimation();
        if (open != null) {
            String used = used(open);
            tp.setTypeface(MetroShade.regular);
            tp.setTextSize(13 * sd);
            float rw = tp.measureText(used);
            float my = y0 + 14 * k * dp;
            tp.setColor(HomeTimeline.withA(Metro.DIM, a));
            c.drawText(used, x1 - rw, Metro.mid(tp, my), tp);
            tp.setTypeface(MetroShade.light);
            tp.setTextSize(26 * sd);
            tp.setColor(HomeTimeline.withA(Metro.TEXT, a));
            c.drawText(Metro.shrink(tp, open.label, room - rw - 12 * dp), X, Metro.mid(tp, my), tp);
            float y = y0 + 34 * k * dp; tp.setTypeface(MetroShade.regular);
            for (Object[] s : says) {
                tp.setTextSize(14 * sd);
                tp.setColor(HomeTimeline.withA(Metro.SUB, a));
                c.drawText(cut(String.valueOf(s[0]), room), X, Metro.mid(tp, y + 13 * k * dp), tp);
                if (s[1] != null) hits.add(new Object[]{new RectF(0, y, x1, y + 26 * k * dp), s[1], false});
                y += 26 * k * dp;
            }
            Options.down(c, tp, opts, every, X, y, room, 16 * sd, k, MetroIcons.app(ms.l, open.cn.getPackageName()), Metro.TEXT, a, o, dp, hits, new Runnable() {
                public void run() { every = true; outAt = Motion.now(); th.invalidate(); }
            });
            hits.add(new Object[]{new RectF(X - 8 * dp, y0 - 10 * dp, x1, y0 + 34 * k * dp), launch(open), false}); return;
        }
        int sel = java.util.Arrays.asList(letters).indexOf(letter);
        float lx = 22 * dp;
        for (int i = 0; i < letters.length; i++) {
            boolean on = letters[i].equals(letter);
            tp.setTypeface(on ? MetroShade.light : MetroShade.regular);
            tp.setTextSize((on ? 20 : 12) * sd);
            tp.setColor(HomeTimeline.withA(on ? ink : Metro.DIM, sel >= 0 && Math.abs(i - sel) == 1 ? a / 4 : a));
            c.drawText(letters[i], on ? lx + 3 * dp : lx, Metro.mid(tp, letterY(i)), tp);
        }
        List<HudLauncher.App> L = names(); int f = first(), n = shown(); float step = Options.STEP * k * dp, y = top();
        for (int i = 0; i < lines(); i++) {
            boolean app = i < n, on = i == pick;
            float q = Math.max(0, Math.min(1, o * (lines() + 1) - i));
            tp.setTypeface(on ? MetroShade.light : MetroShade.regular);
            tp.setTextSize((on ? 24 : 16) * sd);
            tp.setColor(HomeTimeline.withA(on ? ink : app ? Metro.TEXT : Metro.DIM, Math.round(a * q)));
            c.drawText(Metro.shrink(tp, app ? L.get(f + i).label + (L.get(f + i).work ? ", work" : "") : last(), room), X, Metro.mid(tp, y + (i + 0.5f) * step), tp);
        }
    }
    private String cut(String s, float room) { int n = tp.breakText(s, true, room, null); return n >= s.length() ? s : s.substring(0, Math.max(0, n - 1)).trim() + "\u2026"; }

    // ---- a name opened in its place
    private String used(HudLauncher.App a) {
        if (a.pin != null) return a.info == null ? "" : "from " + a.info.getLabel();
        long[] u = a.work ? null : AppUse.of(ms.l, a.cn.getPackageName());
        long m = u == null ? 0 : u[0] / 60000L;
        return u == null && AppUse.today == null ? "" : m == 0 ? "not used today" : Depart.span(m) + " today";
    }
    private Runnable launch(final HudLauncher.App a) { return new Runnable() { public void run() { th.apps(false); Morph.record(ms.l, "a:" + a.key); ms.l.launch(a); } }; }
    private Runnable then(final Runnable r) { return new Runnable() { public void run() { th.apps(false); r.run(); } }; }
    void card(final HudLauncher.App a, int from) {
        open = a;
        slot = from;
        every = false;
        outAt = Motion.now();
        says.clear();
        opts = new Options.Opts();
        final String pkg = a.cn.getPackageName();
        int newest = -1;
        final boolean own = !a.work && a.pin == null;
        if (own) for (int i = 0; i < Link.nKey.length; i++) if (pkg.equals(Link.nPkg[i]) && i < Link.nClear.length && Link.nClear[i] && !Link.isPlayerCard(i)) {
            final String key = Link.nKey[i]; String t = Moments.str(Link.nTitle, i), x = Moments.str(Link.nText, i); if (newest < 0 || Link.nWhen[i] > Link.nWhen[newest]) newest = i;
            if (says.size() < 3) says.add(new Object[]{
                t.isEmpty() ? x : x.isEmpty() ? t : t + ": " + x, then(new Runnable() {
                    public void run() { int j = Options.index(key); if (j >= 0) ms.openNote(j); }
                })
            });
        }
        opts.add("open", launch(a));
        if (newest >= 0) {
            Options.Opts n = Options.note(ms, Link.nKey[newest]);
            for (int i = 0; i < n.size(); i++) if (n.word.get(i).equals("reply") || n.word.get(i).startsWith("copy ")) opts.add(n.word.get(i), then(n.does.get(i)));
        }
        if (own) for (final Object[] s : ms.l.shortcuts(a)) opts.add(String.valueOf(s[0]).toLowerCase(java.util.Locale.getDefault()), then(new Runnable() {
            public void run() { ms.l.startShortcut(s[1]); }
        }));
        if (own) for (String s : Kin.after(ms.l, pkg)) { HudLauncher.App b = ms.byPkg(s); if (b != null && b != a) opts.add("then " + b.label, launch(b)); }
        if (slot >= 0) { final int sl = slot; opts.add("another app here", then(new Runnable() { public void run() { ms.pickTray(sl); } })); }
        if (a.pin != null) opts.add("remove", then(new Runnable() { public void run() { Pins.remove(ms.l, a); } }));
        opts.add(a.pin != null ? "rename or hide it" : "settings of this app", then(new Runnable() { public void run() { ms.l.appMenu(a); } })); th.told(a.label); th.invalidate();
    }

    // ---- a finger
    private final Runnable hold = new Runnable() {
        public void run() {
            int i = first() + pick;
            if (open == null && !moved && pick >= 0 && pick < shown()) {
                spent = true;
                th.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
                card(names().get(i), -1);
            }
        }
    };
    private int nameAt(float y) { int i = (int) Math.floor((y - top()) / (Options.STEP * k * dp)); return i < 0 || i >= lines() ? -1 : i; }
    private void say() {
        th.told(pick >= 0 && pick < shown() ? "let go: " + names().get(first() + pick).label : letter == null ? "apps" : letter + ", " + names().size() + (names().size() == 1 ? " app" : " apps"));
    }
    private void to(String l, int p) {
        if (!l.equals(letter)) { letter = l; page = 0; outAt = Motion.now() - 90; th.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK); }
        if (pick != p) { pick = p; if (p > 0 || !column) th.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK); }
        say();
        th.invalidate();
    }

    void touch(MotionEvent e) {
        float x = e.getX(), y = e.getY();
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN: x0d = x;
            y0d = y;
            moved = spent = false;
            column = open == null && x < EDGE * dp && letters.length > 0;
            if (open != null) return;
            if (column) to(letters[at(y, y0, y1, letters.length)], -1);
            else { pick = nameAt(y); th.postDelayed(hold, ViewConfiguration.getLongPressTimeout()); }
            th.invalidate();
            return;
            case MotionEvent.ACTION_MOVE:
                if (!moved && Math.hypot(x - x0d, y - y0d) > ViewConfiguration.get(ms.l).getScaledTouchSlop()) { moved = true; th.removeCallbacks(hold); }
                if (!moved || spent || open != null) return;
                if (column && x > (EDGE + 14) * dp) column = false; else if (!column && x < (EDGE - 10) * dp) column = true;      // (some way between, so that it doesn't flicker)
                if (column) to(letters[at(y, y0, y1, letters.length)], 0);
                else {
                    int p = nameAt(y);
                    if (p != pick) { pick = p; if (p >= 0) th.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK); say(); th.invalidate(); }
                }
                return;
            default:
                th.removeCallbacks(hold); if (spent) return; if (e.getActionMasked() != MotionEvent.ACTION_UP) { pick = -1; say(); th.invalidate(); return; }
                if (open != null) {
                    if (moved) return;
                    for (Object[] h : hits) if (((RectF) h[0]).contains(x, y)) { MetroFx.sound(ms.l, MetroFx.TICK); ((Runnable) h[1]).run(); return; }
                    if (slot >= 0) th.apps(false);
                    else { open = null; outAt = Motion.now(); say(); th.invalidate(); }
                    return;
                }
                int p = pick; pick = -1; th.invalidate();
                if (p >= 0 && p < shown()) { MetroFx.sound(ms.l, MetroFx.TICK); launch(names().get(first() + p)).run(); }
                else if (p >= 0 && letter == null) { th.apps(false); new Rofi(ms.l, "").show(); }
                else if (p >= 0) { page = (page + 1) % pages(); outAt = Motion.now(); say(); }
                else if (!moved && !column) th.apps(false); else say();
        }
    }
}
