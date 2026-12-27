package com.tokyonight.hud.live;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.os.Bundle;
import android.os.SystemClock;
import android.text.TextPaint;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.accessibility.AccessibilityNodeInfo;

import java.util.ArrayList;

/**
 * A call as a row of the thread, full screen: when, who, and on a leaf what is known of them. While it rings a light sits on the
 * thread: pulled up it answers, pulled down it declines; it has to be taken where it is and brought all the way, so a touch in a
 * pocket does neither. In the call the thread is lit for as long as you have talked, what can be done stands below in words, and
 * "end" is one touch. CallAct draws TN-HUD's own calls with it, HoloCall another phone app's. pulled() and lit() are pure (CallViewTest).
 */
abstract class CallView extends View {
    /** what there is to say now */
    static final class Now {
        boolean ringing, talking, keypad; String when = "", who = "", typed = ""; int col = HomeData.GREEN; long seconds;
        final ArrayList<String> known = new ArrayList<String>(); final ArrayList<Word> words = new ArrayList<Word>(), low = new ArrayList<Word>();   // low: at the foot while it rings
    }
    static final class Word {
        final String says, value; final int col; final Runnable does; final boolean sure;       // sure: it takes a second touch
        Word(String says, String value, int col, boolean sure, Runnable does) { this.says = says; this.value = value; this.col = col; this.sure = sure; this.does = does; }
    }

    /** null: there is no call. Asked five times a second at most, and after changed() */
    abstract Now read();
    private Now last; private long readAt;
    private Now now() { long t = SystemClock.uptimeMillis(); if (last == null || t - readAt > 200) { last = read(); readAt = t; } return last; }
    /** something about the call is different: read and drawn again */
    void changed() { last = null; invalidate(); }
    abstract void answer();
    abstract void decline();
    abstract void end();
    void tone(char c, boolean on) { }
    void back() { }

    private static final String KEYS = "123456789*0#"; private static final int X = 26, PULL = 130, GRAB = 56;       // dp
    private static final int ACT = 0x7f0e0000;                     // the ids of what TalkBack can do here

    private final float dp, sd, k;
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final TextPaint tp = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final android.graphics.Path way = new android.graphics.Path();
    private final android.graphics.PathEffect round;
    private final ArrayList<Object[]> hits = new ArrayList<Object[]>();
    private float x0, y0, off, mid, pull;
    private boolean ring, took, full;
    private char key;
    private String asked;
    private long askedAt;
    private String told = "";

    CallView(Context c) {
        super(c);
        dp = c.getResources().getDisplayMetrics().density;
        sd = c.getResources().getDisplayMetrics().scaledDensity;
        k = Math.max(1, sd / dp);
        round = new android.graphics.CornerPathEffect(8 * dp);
        MetroShade.fonts(c); setBackgroundColor(0xFF000000); setFocusable(true);
    }

    // ---- pure
    /** what letting go does: 1 answer, -1 decline, 0 nothing yet. by: how far it was pulled, down is more; all: the whole way */
    static int pulled(float by, float all) { return by <= -0.96f * all ? 1 : by >= 0.96f * all ? -1 : 0; }
    /** how much of the thread is lit after so many seconds: a tenth soon, half after a quarter of an hour, all of it after an hour */
    static float lit(long s) { return s <= 0 ? 0 : (float) Math.min(1, Math.sqrt(s / 3600.0)); }
    static String length(long s) {
        return s >= 3600 ? String.format(java.util.Locale.US, "%d:%02d:%02d", s / 3600, s / 60 % 60, s % 60) : String.format(java.util.Locale.US, "%d:%02d", s / 60, s % 60);
    }

    // ---- drawing
    private void line(Canvas c, float ya, float yb, int col, float w) {
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeCap(Paint.Cap.ROUND);
        p.setStrokeWidth(w * dp);
        p.setColor(col);
        c.drawLine(X * dp, ya, X * dp, yb, p);
    }
    private void leaf(Canvas c, float y, float to, float x, int col) {
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(1.6f * dp);
        p.setColor(col);
        way.reset();
        way.moveTo(X * dp, y);
        if (Math.abs(to - y) > 1) { float m = X * dp + (x - X * dp) * 0.6f; way.lineTo(m, y); way.lineTo(m, to); }
        way.lineTo(x, to);
        p.setPathEffect(round);
        c.drawPath(way, p);
        p.setPathEffect(null);
    }
    private float say(Canvas c, String s, float x, float y, float size, int col, Typeface f, float room) {
        tp.setTextAlign(Paint.Align.LEFT);
        tp.setTypeface(f);
        tp.setTextSize(size * sd);
        tp.setColor(col);
        String t = String.valueOf(android.text.TextUtils.ellipsize(s, tp, room, android.text.TextUtils.TruncateAt.END));
        c.drawText(t, x, Metro.mid(tp, y), tp);
        return tp.measureText(t);
    }

    @Override protected void onDraw(Canvas c) {
        Now n = now();
        hits.clear();
        if (n == null) return;
        float W = getWidth(), H = getHeight(), L = (44 + 52 * k) * dp, room = W - L - 20 * dp;
        long t = Motion.now();
        boolean fx = Motion.on(getContext());
        line(c, 0, H, HomeTimeline.withA(DayThread.hue(DayThread.hour(System.currentTimeMillis())), 0x70), 1.5f);
        if (n.talking) line(c, 0, H * lit(n.seconds), n.col, 3);
        float y = n.keypad ? 84 * dp : 142 * dp; say(c, n.when, 44 * dp, y, 15, n.col, MetroShade.regular, L - 48 * dp);
        y = name(c, n.who, L, y, room, n.keypad ? 28 : 40);
        pull = Math.min(PULL * dp, H * 0.145f);
        mid = H * 0.67f;
        float step = Math.min(56 * dp, H * 0.0635f) * Math.min(k, 1.15f), floor = n.ringing ? mid - pull - 30 * dp : H - 176 * dp - n.words.size() * step - 6 * dp;
        if (!n.keypad) {
            float ly = y + 16 * dp * k; if (!n.known.isEmpty()) leaf(c, Math.min(ly - 14 * dp, 164 * dp), ly, L - 8 * dp, n.col);
            for (int i = 0; i < n.known.size() && (i == 0 || ly < floor); i++) {
                say(c, n.known.get(i), L, ly, 16, i == 0 ? Metro.TEXT : i == 1 ? Metro.SUB : Metro.DIM, MetroShade.regular, room);
                ly += (i == 0 ? 34 : 26) * k * dp;
            }
        }
        if (n.ringing) rings(c, n, W, H, L, room, t, fx); else if (n.keypad) keypad(c, n, W, H, L); else words(c, n, W, H, L, step);
        String d = n.who + ". " + android.text.TextUtils.join(". ", n.known); if (!d.equals(told)) setContentDescription(told = d);
        Motion.pace(this, n.ringing && !took ? Motion.BREATH : 0); postInvalidateDelayed(n.ringing && fx ? 28 : n.talking ? 1000 - System.currentTimeMillis() % 1000 + 5 : 250);
    }
    /** the name in at most two lines, as large as it fits; the middle of the line under it */
    private float name(Canvas c, String s, float x, float y, float room, int most) {
        tp.setTypeface(MetroShade.light); ArrayList<String> L = new ArrayList<String>(); int z = most, rows = s.matches("[0-9+ ()/-]+") ? 1 : 2;      // a number is not broken
        for (; ; z -= 4) {
            tp.setTextSize(z * sd); L.clear(); String l = ""; boolean fits = true;
            for (String w : rows == 1 ? new String[]{s.trim()} : s.trim().split("\\s+")) {
                String q = l.isEmpty() ? w : l + " " + w;
                if (tp.measureText(q) <= room) { l = q; continue; }
                if (!l.isEmpty()) L.add(l);
                l = w;
                if (tp.measureText(w) > room) fits = false;
            }
            if (!l.isEmpty()) L.add(l); if (fits && L.size() <= rows || z <= (rows == 1 ? 14 : 24)) break;
        }
        while (L.size() > 2) { String l = L.remove(2); L.set(1, L.get(1) + " " + l); }
        for (int i = 0; i < L.size(); i++) { say(c, L.get(i), x, y, z, Metro.TEXT, MetroShade.light, room); y += z * 1.15f * sd; }
        return y - z * 0.35f * sd;
    }

    private void rings(Canvas c, Now n, float W, float H, float L, float room, long t, boolean fx) {
        float q = Math.min(1, Math.abs(off) / pull); int does = pulled(off, pull), col = off < 0 ? HomeData.GREEN : HomeData.RED;
        for (int i = 0; i < 2; i++) {
            boolean on = off != 0 && (off < 0) == (i == 0);
            float y = mid + (i == 0 ? -pull : pull);
            int a = i == 0 ? HomeData.GREEN : HomeData.RED;
            leaf(c, y, y, L - 8 * dp, HomeTimeline.withA(a, on ? 0x90 + Math.round(0x6F * q) : 0x90));
            say(c, i == 0 ? "answer" : "decline", L, y, on ? 26 + 6 * q : 26, a, MetroShade.light, room);
        }
        if (off != 0) line(c, mid, mid + off, col, 3);
        float wave = fx && off == 0 ? 18 * dp * (float) Math.sin(t % 2600 / 2600f * 2 * Math.PI) : 0, y = mid + off + wave; line(c, y - 26 * dp, y + 26 * dp, off == 0 ? 0xFFFFFFFF : col, 5);
        say(c, does != 0 ? "let go" : off != 0 ? "further" : "pull the light", L, mid, 15, Metro.DIM, MetroShade.regular, room);
        float x = L, fy = H - 60 * dp, sum = 0;
        tp.setTypeface(MetroShade.regular);
        tp.setTextSize(17 * sd);
        for (Word w : n.low) sum += tp.measureText(w.says);
        float gap = n.low.size() < 2 ? 0 : Math.min(26 * dp, (W - 8 * dp - L - sum) / (n.low.size() - 1));
        for (Word w : n.low) {
            float wd = say(c, sure(w) ? "sure?" : w.says, x, fy, 17, w.col, MetroShade.regular, room);
            hits.add(new Object[]{new RectF(x - gap / 2, fy - 26 * dp, x + wd + gap / 2, fy + 26 * dp), w});
            x += wd + gap;
        }
    }
    private float ends(Canvas c, float H, float L, float W) {
        float y = H - 112 * dp;
        leaf(c, y, y, L - 8 * dp, HomeData.RED);
        say(c, "end", L, y, 32, HomeData.RED, MetroShade.light, W);
        hits.add(new Object[]{
            new RectF(0, y - 40 * dp, W, y + 40 * dp), new Word("end", "", 0, false, new Runnable() { public void run() { end(); } })
        });
        return y;
    }

    private void words(Canvas c, Now n, float W, float H, float L, float step) {
        float y = ends(c, H, L, W) - 64 * dp - n.words.size() * step + step / 2;
        for (Word w : n.words) {
            say(c, w.says, L, y, 20, w.col, MetroShade.regular, W - L - (w.value.isEmpty() ? 20 : 110) * dp);
            if (!w.value.isEmpty()) {
                tp.setTypeface(MetroShade.regular);
                tp.setTextSize(15 * sd);
                float wd = Math.min(tp.measureText(w.value), 100 * dp);
                say(c, w.value, W - 24 * dp - wd, y, 15, w.col, MetroShade.regular, 100 * dp + 1);
            }
            hits.add(new Object[]{new RectF(L - 20 * dp, y - step / 2, W, y + step / 2), w}); y += step;
        }
    }
    private void keypad(Canvas c, Now n, float W, float H, float L) {
        float end = ends(c, H, L, W), by = end - 74 * dp, top = 270 * dp, cw = (W - 60 * dp - 20 * dp) / 3, ch = Math.min(88 * dp, (by - 30 * dp - top) / 4);
        tp.setTypeface(MetroShade.light);
        tp.setTextSize(32 * sd);
        String s = n.typed;
        while (s.length() > 1 && tp.measureText(s) > W - L - 20 * dp) s = s.substring(1);
        say(c, s, L, top - 40 * dp, 32, n.col, MetroShade.light, W);
        for (int i = 0; i < 12; i++) {
            final char d = KEYS.charAt(i);
            float x = 60 * dp + (i % 3 + 0.5f) * cw, y = top + (i / 3 + 0.5f) * ch;
            tp.setTypeface(MetroShade.light);
            tp.setTextSize(Math.min(36 * sd, ch * 0.72f));
            tp.setTextAlign(Paint.Align.CENTER);
            tp.setColor(d == key ? n.col : Metro.TEXT);
            c.drawText(String.valueOf(d), x, Metro.mid(tp, y), tp);
            hits.add(new Object[]{new RectF(x - cw / 2, y - ch / 2, x + cw / 2, y + ch / 2), d});
        }
        say(c, "back", L, by, 17, Metro.ACCENT, MetroShade.regular, W);
        hits.add(new Object[]{
            new RectF(L - 20 * dp, by - 26 * dp, W, by + 26 * dp), new Word("back", "", 0, false, new Runnable() { public void run() { back(); } })
        });
    }

    // ---- a finger
    private boolean sure(Word w) { return w.sure && w.says.equals(asked) && SystemClock.uptimeMillis() - askedAt < 3000; }
    private void press(Word w) {
        if (w.sure && !sure(w)) { asked = w.says; askedAt = SystemClock.uptimeMillis(); performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY); invalidate(); return; }
        asked = null; performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY); w.does.run(); changed(); postInvalidateDelayed(260);
    }
    private Object hit(float x, float y) { for (Object[] h : hits) if (((RectF) h[0]).contains(x, y)) return h[1]; return null; }

    @Override public boolean onTouchEvent(MotionEvent e) {
        last = null; Now n = now(); if (n == null) return true; float x = e.getX(), y = e.getY();
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                x0 = x; y0 = y; off = 0; full = false; ring = n.ringing; took = ring && Math.abs(y - mid) < GRAB * dp;
                Object h = hit(x, y); if (h instanceof Character) { key = (Character) h; tone(key, true); performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY); }
                invalidate(); return true;
            case MotionEvent.ACTION_MOVE:
                if (!took || !n.ringing) return true;
                off = Math.max(-pull, Math.min(pull, y - y0)); if (Math.abs(off) < 6 * dp) off = 0;
                if ((pulled(off, pull) != 0) != full) { full = !full; performHapticFeedback(full ? HapticFeedbackConstants.LONG_PRESS : HapticFeedbackConstants.CLOCK_TICK); }
                invalidate(); return true;
            case MotionEvent.ACTION_UP: {
                if (key != 0) { tone(key, false); key = 0; invalidate(); return true; }
                if (took && n.ringing) off = Math.max(-pull, Math.min(pull, y - y0));
                int does = took ? pulled(off, pull) : 0;
                boolean still = Math.hypot(x - x0, y - y0) < ViewConfiguration.get(getContext()).getScaledTouchSlop() * 2;
                took = false;
                off = 0;
                invalidate();
                if (ring != n.ringing) return true;                  // the call was over or taken while the finger was down
                if (does != 0) { MetroFx.pattern(getContext(), does > 0 ? MetroFx.HACK : MetroFx.BREACH); if (does > 0) answer(); else decline(); changed(); return true; }
                Object o = still ? hit(x, y) : null; if (o instanceof Word) press((Word) o); return true;
            }
            default: if (key != 0) { tone(key, false); key = 0; } took = false; off = 0; invalidate(); return true;
        }
    }

    // ---- TalkBack: everything here by name, since a pull along a line is not for everyone
    private ArrayList<Word> all(Now n) {
        ArrayList<Word> L = new ArrayList<Word>();
        if (n.ringing) {
            L.add(new Word("answer", "", 0, false, new Runnable() { public void run() { answer(); } }));
            L.add(new Word("decline", "", 0, false, new Runnable() { public void run() { decline(); } }));
            L.addAll(n.low);
        }
        else { L.addAll(n.words); L.add(new Word("end", "", 0, false, new Runnable() { public void run() { end(); } })); }
        return L;
    }
    @Override public void onInitializeAccessibilityNodeInfo(AccessibilityNodeInfo i) {
        super.onInitializeAccessibilityNodeInfo(i); Now n = now(); if (n == null) return; ArrayList<Word> L = all(n);
        for (int j = 0; j < L.size(); j++) i.addAction(new AccessibilityNodeInfo.AccessibilityAction(ACT + j, L.get(j).says + (L.get(j).value.isEmpty() ? "" : ", " + L.get(j).value)));
    }
    @Override public boolean performAccessibilityAction(int id, Bundle b) {
        Now n = now(); ArrayList<Word> L = n == null ? new ArrayList<Word>() : all(n); int j = id - ACT; if (j < 0 || j >= L.size()) return super.performAccessibilityAction(id, b);
        L.get(j).does.run(); changed(); return true;
    }
}
