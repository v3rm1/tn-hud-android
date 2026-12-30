package com.tokyonight.hud.live;

import android.app.Activity;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.os.Bundle;
import android.view.MotionEvent;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;

/**
 * Pages that tell a lot in little. "stories": the last day's notifications gathered by what they are about, a line to slide along from every
 * message to two stories (Story). "hour": time made on a full day, the gentlest ways first (Make). "gist": a long text, the sentences that
 * carry it first, the rest a slide away (Gist).
 */
public class TellAct extends Activity {
    static final int STORIES = 0, HOUR = 1, GIST = 2;
    @Override protected void onCreate(Bundle b) { super.onCreate(b); V v = new V(this, getIntent().getIntExtra("which", STORIES)); int[] a = getIntent().getIntArrayExtra("ask"); if (a != null && a.length == 3) { v.min = a[0]; v.day = a[1]; v.part = a[2]; } v.text = getIntent().getStringExtra("text"); v.name = getIntent().getStringExtra("name"); PageView.host(this, v); v.load(); }
    static android.content.Intent gist(Context c, String name, String text) { return new android.content.Intent(c, TellAct.class).putExtra("which", GIST).putExtra("name", name).putExtra("text", text.length() > 100000 ? text.substring(0, 100000) : text); }

    static final class V extends PageView {
        final int which; String text, name; int min = 60, day, part = Make.ANY; private boolean read, busy; private int asked;
        // stories
        private String[] who = {}, said = {}, app = {}; private long[] at = {}; private ArrayList<List<int[]>> steps = new ArrayList<List<int[]>>(); private int step, open = -1; private boolean every;
        // an hour
        private ArrayList<Make.Way> ways = new ArrayList<Make.Way>(); private ArrayList<long[]> back = new ArrayList<long[]>(); private Make.Way taken;
        // a text
        private ArrayList<String> lines = new ArrayList<String>(); private double[] weight = {}; private int keep; private final HashSet<Integer> whole = new HashSet<Integer>();
        // the line to slide along
        private final RectF bar = new RectF(); private float at0; private boolean sliding;
        V(Context c, int which) { super(c); this.which = which; }

        void load() {
            final Context c = getContext(); final int run = ++asked, m = min, d = day, p = part; read = false; invalidate(); Bg.run(new Runnable() { public void run() {
                try {
                    if (which == STORIES) {
                        ArrayList<String[]> L = Story.day(c); int n = L.size(); final String[] w = new String[n], s = new String[n], a = new String[n]; final long[] t = new long[n]; for (int i = 0; i < n; i++) { t[i] = Long.parseLong(L.get(i)[0]); a[i] = L.get(i)[1]; w[i] = L.get(i)[2].isEmpty() ? L.get(i)[1] : L.get(i)[2]; s[i] = L.get(i)[3]; }
                        final ArrayList<List<int[]>> S = n < 3 ? new ArrayList<List<int[]>>() : Story.steps(w, s, t); final int first = n < 3 ? 0 : Story.start(S); post(new Runnable() { public void run() { who = w; said = s; app = a; at = t; steps = S; step = first; at0 = S.size() < 2 ? 0 : first / (S.size() - 1f); read = true; invalidate(); } });
                    } else if (which == HOUR) { final ArrayList<Make.Way> W = Make.read(c, m, d, p); post(new Runnable() { public void run() { if (run != asked) return; ways = W; read = true; invalidate(); } });
                    } else { final ArrayList<String> S = Gist.sentences(text == null ? "" : text); final double[] w = Gist.weigh(S.size() > 400 ? S.subList(0, 400) : S); post(new Runnable() { public void run() { lines = w.length < S.size() ? new ArrayList<String>(S.subList(0, w.length)) : S; weight = w; keep = Gist.first(w.length); at0 = w.length < 3 ? 1 : (keep - 1) / (w.length - 1f); read = true; invalidate(); } }); }
                } catch (RuntimeException e) { Incidents.fail(c, "telling", e); post(new Runnable() { public void run() { read = true; invalidate(); } }); }
            } });
        }

        @Override float draw(Canvas c, float w) {
            float m = 16 * dp, y = header(c, which == STORIES ? "TOLD AS STORIES" : which == HOUR ? "MAKE ME AN HOUR" : "SHORT FIRST") + 22 * dp; bar.setEmpty();
            return which == HOUR ? hour(c, w, m, y) : !read ? wrap(c, "Looking\u2026", m, y, w - 2 * m, 15, Metro.SUB, false) : which == STORIES ? stories(c, w, m, y) : gist(c, w, m, y);
        }
        private float slider(Canvas c, String left, String right, float m, float w, float y) {
            text(c, left, m, y, 12, Metro.DIM, Paint.Align.LEFT, false); text(c, right, w - m, y, 12, Metro.DIM, Paint.Align.RIGHT, false); y += 22 * dp; bar.set(m, y - 24 * dp, w - m, y + 24 * dp); float x = m + (w - 2 * m) * at0;
            q.setStyle(Paint.Style.STROKE); q.setStrokeWidth(1.4f * dp); q.setColor(Metro.LINE); c.drawLine(m, y, w - m, y, q); q.setStrokeWidth(2.4f * dp); q.setColor(Metro.ACCENT); c.drawLine(m, y, x, y, q); c.drawLine(x, y - 11 * dp, x, y + 11 * dp, q); return y + 26 * dp;
        }
        @Override public boolean onTouchEvent(MotionEvent e) {
            if (e.getActionMasked() == MotionEvent.ACTION_DOWN && bar.contains(e.getX(), e.getY())) { sliding = true; getParent().requestDisallowInterceptTouchEvent(true); }
            if (!sliding) return super.onTouchEvent(e);
            if (e.getActionMasked() == MotionEvent.ACTION_UP || e.getActionMasked() == MotionEvent.ACTION_CANCEL) sliding = false;
            at0 = Math.max(0, Math.min(1, (e.getX() - bar.left) / Math.max(1, bar.width()))); int was = which == STORIES ? step : keep; if (which == STORIES) step = Math.round(at0 * Math.max(0, steps.size() - 1)); else keep = 1 + Math.round(at0 * Math.max(0, lines.size() - 1));
            if (was != (which == STORIES ? step : keep)) { performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK); open = -1; every = false; whole.clear(); } invalidate(); return true;
        }

        private float stories(Canvas c, float w, float m, float y) {
            final int n = who.length; if (n < 3) return wrap(c, "Too little came in the last day to tell stories.", m, y, w - 2 * m, 15, Metro.TEXT, false);
            y = wrap(c, "The last day's messages by what they are about, across apps and people. Slide for how far they are gathered; tap a story to open it.", m, y, w - 2 * m, 13, Metro.SUB, false) + 18 * dp; y = slider(c, "every message", "two stories", m, w, y) + 6 * dp;
            ArrayList<int[]> G = new ArrayList<int[]>(steps.get(step)); for (int[] g : G) java.util.Arrays.sort(g); Collections.sort(G, new Comparator<int[]>() { public int compare(int[] a, int[] b) { return a[0] - b[0]; } }); float col = m + 58 * dp;
            for (final int[] g : G) {
                boolean one = g.length == 1; final int key = g[0]; float top = y; y += 26 * dp; text(c, Day.hm(at[g[0]]), m, y, 13, Metro.SUB, Paint.Align.LEFT, false); String num = one ? app[g[0]] : String.valueOf(g.length); text(c, num, w - m, y, 12, Metro.DIM, Paint.Align.RIGHT, false); q.setTextSize(12 * dp); float room = w - m - col - q.measureText(num) - 26 * dp;
                q.setTypeface(MetroShade.light); q.setTextSize((one ? 16 : 20) * dp); String head = one ? who[g[0]] : Story.name(g, who, said); text(c, ell(head, room), col, y, one ? 16 : 20, Metro.TEXT, Paint.Align.LEFT, false); StringBuilder b = new StringBuilder(); if (one) b.append(said[g[0]]); else { HashSet<String> had = new HashSet<String>(); for (int i : g) if (had.add(who[i])) { if (had.size() > 3) continue; b.append(b.length() == 0 ? "" : ", ").append(who[i]); } if (had.size() > 3) b.append(" and ").append(had.size() - 3).append(" more"); }
                y += 19 * dp; q.setTextSize(12 * dp); text(c, ell(b.toString(), w - m - col), col, y, 12, Metro.DIM, Paint.Align.LEFT, false); y += 9 * dp; if (!one) tap(m, top + 4 * dp, w - m, y, new Runnable() { public void run() { open = open == key ? -1 : key; every = false; } });
                if (!one && open == key) {
                    boolean[] show = null; if (g.length > 8 && !every) { ArrayList<String> S = new ArrayList<String>(); for (int i : g) S.add(said[i]); show = Gist.pick(Gist.weigh(S), 6); } int out = 0;                  // a long one: what carries it first
                    for (int k = 0; k < g.length; k++) { if (show != null && !show[k]) { out++; continue; } int i = g[k]; y += 18 * dp; text(c, Day.hm(at[i]), m, y, 12, Metro.DIM, Paint.Align.LEFT, false); y = wrap(c, who[i] + ": " + said[i], col, y, w - m - col, 14, Metro.SUB, false) + 2 * dp; }
                    if (out > 0) { y += 24 * dp; text(c, out + " more", col, y, 14, Metro.ACCENT, Paint.Align.LEFT, false); tap(col - 10 * dp, y - 22 * dp, col + 120 * dp, y + 16 * dp, new Runnable() { public void run() { every = true; } }); } y += 14 * dp;
                }
            }
            return y + 10 * dp;
        }

        private float words(Canvas c, String[] w, int now, float m, float y, final Got got) {
            float x = m; for (int i = 0; i < w.length; i++) { q.setTypeface(MetroShade.regular); q.setTextSize(15 * dp); float b = q.measureText(w[i]); if (x + b > getWidth() - m && x > m) { x = m; y += 40 * dp; } text(c, w[i], x, y, 15, i == now ? Metro.ACCENT : Metro.SUB, Paint.Align.LEFT, false); final String k = String.valueOf(i); tap(x - 9 * dp, y - 26 * dp, x + b + 9 * dp, y + 14 * dp, new Runnable() { public void run() { got.on(k); } }); x += b + 20 * dp; } return y + 40 * dp;
        }
        private static final int[] LONG = {30, 60, 90, 120, 180};
        private float hour(final Canvas c, float w, float m, float y) {
            final Context x = getContext(); int k = -1; String[] L = new String[LONG.length]; for (int i = 0; i < L.length; i++) { L[i] = Depart.span(LONG[i]); if (LONG[i] == min) k = i; } if (k < 0) { L = java.util.Arrays.copyOf(L, L.length + 1); k = L.length - 1; L[k] = Depart.span(min); }
            y = wrap(c, "How long, and when. It finds what has to move so that it is least trouble.", m, y, w - 2 * m, 13, Metro.SUB, false) + 26 * dp; if (back.isEmpty()) {
                y = words(c, L, k, m, y, new Got() { public void on(String s) { int i = Integer.parseInt(s); if (i < LONG.length) min = LONG[i]; load(); } }); y = words(c, new String[]{"today", "tomorrow"}, day, m, y, new Got() { public void on(String s) { day = Integer.parseInt(s); load(); } }); y = words(c, Make.WHEN, part, m, y, new Got() { public void on(String s) { part = Integer.parseInt(s); load(); } }) + 6 * dp;
                if (!read) return wrap(c, "Looking\u2026", m, y, w - 2 * m, 15, Metro.SUB, false); if (ways.isEmpty()) return wrap(c, "No way: what stands there can't be moved. Try another part of the day.", m, y + 10 * dp, w - 2 * m, 15, Metro.TEXT, false);
            }
            ArrayList<Make.Way> show = new ArrayList<Make.Way>(); if (back.isEmpty()) show.addAll(ways); else show.add(taken);
            for (final Make.Way a : show) {
                y += 34 * dp; text(c, Day.hm(a.at) + " to " + Day.hm(a.at + min * Make.M), m, y, 24, Metro.TEXT, Paint.Align.LEFT, false); y = wrap(c, Make.say(a), m, y + 20 * dp, w - 2 * m, 14, a.moves.isEmpty() ? HomeData.GREEN : HomeData.ORANGE, false) + 22 * dp;
                if (back.isEmpty()) { final float ty = y; text(c, busy ? "one moment" : a.moves.isEmpty() ? "keep it free" : "do it", m, ty, 15, Metro.ACCENT, Paint.Align.LEFT, false); if (!busy) tap(m - 8 * dp, ty - 26 * dp, m + 150 * dp, ty + 18 * dp, new Runnable() { public void run() { take(a); } }); y += 14 * dp; }
                else for (int i = 0; i < a.moves.size(); i++) if (a.moves.get(i).host != null) { text(c, "write to who called " + ell(a.moves.get(i).name, w * 0.4f), m, y, 15, Metro.ACCENT, Paint.Align.LEFT, false); tap(m - 8 * dp, y - 26 * dp, w - m, y + 16 * dp, Make.ask(x, a.moves.get(i), a.to.get(i))); y += 42 * dp; }
            }
            if (back.isEmpty()) return wrap(c, "\u201cDo it\u201d puts the time into the calendar and moves your own events. Someone else's event stays until they agree; you get a mail to send.", m, y + 16 * dp, w - 2 * m, 12, Metro.DIM, false) + 8 * dp;
            text(c, "put it all back", m, y + 10 * dp, 15, Metro.ACCENT, Paint.Align.LEFT, false); tap(m - 8 * dp, y - 16 * dp, m + 170 * dp, y + 28 * dp, new Runnable() { public void run() { final ArrayList<long[]> b = back; back = new ArrayList<long[]>(); Bg.run(new Runnable() { public void run() { Make.undo(x, b); post(new Runnable() { public void run() { load(); } }); } }); } }); return y + 30 * dp;
        }
        private void take(final Make.Way a) {
            final Context x = getContext(); if (!Cal.can(x)) { DayPlan.block(x, "Kept free", a.at, a.at + min * Make.M); Metro.toast(x, "Without leave to write to the calendar nothing else is moved"); return; }
            busy = true; Bg.run(new Runnable() { public void run() { final ArrayList<long[]> b = Make.take(x, a, min); post(new Runnable() { public void run() {
                busy = false; if (b.isEmpty()) { Metro.toast(x, "The calendar didn't take it"); invalidate(); return; } int own = 0; for (Make.Ev e : a.moves) if (e.host == null) own++; taken = a; back = b; Metro.toast(x, b.size() - 1 == own ? "Kept free" : "Kept free; " + (own + 1 - b.size()) + " could not be moved"); invalidate();
            } }); } });
        }

        private float gist(Canvas c, float w, float m, float y) {
            int n = lines.size(); if (n == 0) return wrap(c, "Nothing to read. Share a text to Ask and choose \u201cshort first\u201d, or copy one and say \u201cshort version\u201d.", m, y, w - 2 * m, 15, Metro.TEXT, false);
            if (name != null && !name.isEmpty()) y = wrap(c, name, m, y + 4 * dp, w - 2 * m, 20, Metro.TEXT, false) + 14 * dp; boolean[] p = Gist.pick(weight, keep); int all = 0, now = 0; for (int i = 0; i < n; i++) { int k = lines.get(i).split("\\s+").length; all += k; if (p[i]) now += k; }
            text(c, keep + " of " + n + " sentences, " + (now * 60 / 220 < 60 ? Math.max(1, now * 60 / 220) + " s" : now / 220 + " min") + " to read" + (keep < n ? " in place of " + (all / 220 < 1 ? all * 60 / 220 + " s" : all / 220 + " min") : ""), m, y, 13, HomeData.GREEN, Paint.Align.LEFT, false); y = slider(c, "", "", m, w, y + 10 * dp) + 4 * dp;
            StringBuilder b = new StringBuilder(); int out = 0, from = 0;
            for (int i = 0; i <= n; i++) {
                if (i < n && !p[i]) { if (out++ == 0) from = i; continue; }
                if (out > 0) { if (b.length() > 0) { y = wrap(c, b.toString(), m, y + 16 * dp, w - 2 * m, 17, Metro.TEXT, false); b.setLength(0); } if (whole.contains(from)) { StringBuilder g = new StringBuilder(); for (int k = from; k < i; k++) g.append(g.length() == 0 ? "" : " ").append(lines.get(k)); y = wrap(c, g.toString(), m, y + 16 * dp, w - 2 * m, 16, Metro.DIM, false); } else { y += 24 * dp; text(c, Gist.left(out), m, y, 13, Metro.DIM, Paint.Align.LEFT, false); final int key = from; tap(m, y - 24 * dp, w - m, y + 16 * dp, new Runnable() { public void run() { whole.add(key); } }); y += 10 * dp; } out = 0; }
                if (i < n) b.append(b.length() == 0 ? "" : " ").append(lines.get(i));
            }
            if (b.length() > 0) y = wrap(c, b.toString(), m, y + 16 * dp, w - 2 * m, 17, Metro.TEXT, false); return wrap(c, "The sentences as they stand in the text; nothing is rewritten.", m, y + 28 * dp, w - 2 * m, 12, Metro.DIM, false) + 8 * dp;
        }
    }
}
