package com.tokyonight.hud.live;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.os.SystemClock;
import android.text.TextPaint;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;

import java.util.ArrayList;

/**
 * The pop-up: one notification as a row of the thread, coming down from the status bar over the home or any app: when it came, who, the
 * app in its colour, and on a line that hangs off the thread (DayThread.Tree) what it says and what can be done about it. A tap opens it,
 * a swipe up puts it away (it stays in the panel), a swipe sideways clears it. A message leaves after some seconds; a call or an alarm
 * (rings) stays until it is over, and no swipe clears it. Where it lives is the host's business. wrap() is pure (RingTest).
 */
final class ShardView extends View {
    interface Host {
        void open(ShardView s);
        void clear(ShardView s);
        void gone(ShardView s);
    }

    final String key, app, title, body; final long at; final Host host; private final float dp, sd, k; int col = Metro.ACCENT; boolean rings;
    private final TextPaint q = new TextPaint(Paint.ANTI_ALIAS_FLAG); private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG); private final DayThread thread = new DayThread(); private Shader fade;
    /** {word, colour, what it does, whether it is done with after that} */
    final ArrayList<Object[]> words = new ArrayList<Object[]>(); private final CanvasA11y.Hits hits = new CanvasA11y.Hits(); private ArrayList<String> lines; private float x0, y0; private boolean moved, gone; private long shownAt = -1;
    private final Runnable auto = new Runnable() { public void run() { leave(0, -1); } };
    private static final int HEAD = 40, LINE = 20, WORDS = 44, FOOT = 26, SIDE = 6;

    ShardView(Context c, Host host, String key, String app, String title, String body, long at) {
        super(c); this.host = host; this.key = key; this.app = app == null ? "" : app; this.title = title == null || title.isEmpty() ? this.app : title; this.body = body == null ? "" : body.replace('\n', ' ').trim(); this.at = at;
        dp = c.getResources().getDisplayMetrics().density; sd = c.getResources().getDisplayMetrics().scaledDensity; k = Math.max(1, sd / dp); MetroShade.fonts(c); thread.tight = 1; CanvasA11y.attach(this, hits); setContentDescription(this.app + ", " + this.title + ". " + this.body);
    }

    void add(String word, int colour, Runnable does, boolean over) { for (Object[] w : words) if (w[0].equals(word)) return; words.add(new Object[]{word, colour, does, over}); }

    /** what can be done about a message from here, over any app: its code, the answers it suggests, writing one, later, clearing it. write: where an answer is typed */
    void message(final Runnable write, boolean reply, boolean clear) {
        final Context c = getContext(); final String code = OtpHelper.extract(title, body); if (code != null) add("copy " + code, col, new Runnable() { public void run() { OtpHelper.copySensitive(c, code); } }, true);
        if (reply) { int n = 0; for (final String s : Moments.replies(c, Prefs.of(c), Moments.indexOf(key), key)) if (n++ < 2) add(s, n == 1 ? col : Metro.TEXT, new Runnable() { public void run() { Link.reply(c, key, s); MetroFx.pattern(c, MetroFx.SENT); } }, true); if (write != null) add("reply", words.isEmpty() ? col : Metro.TEXT, write, true); }
        if (clear) { add("later", Metro.TEXT, new Runnable() { public void run() { Link.send(c, "snooze", key, 60); Metro.toast(c, "Back at " + Day.hm(System.currentTimeMillis() + 3600000L)); } }, true); add("clear", Metro.SUB, new Runnable() { public void run() { host.clear(ShardView.this); } }, true); }
    }

    static int appColour(Context c, String pkg) { return pkg == null || pkg.isEmpty() ? Metro.ACCENT : MetroIcons.app(c, pkg); }

    private float textX() { return (SIDE + Threaded.ROOM + Threaded.TIME * k) * dp; }
    private ArrayList<String> lines() { if (lines == null) { final float w = getResources().getDisplayMetrics().widthPixels - textX() - 16 * dp; q.setTypeface(MetroShade.regular); q.setTextSize(14 * sd); lines = wrap(body, 2, new Fits() { public int fit(String s) { return q.breakText(s, true, w, null); } }); } return lines; }
    interface Fits { int fit(String s); }
    /** a text in so many lines at most, broken between words; the last one ends in dots when there is more (pure) */
    static ArrayList<String> wrap(String s, int most, Fits f) {
        ArrayList<String> L = new ArrayList<String>(); s = s.trim();
        while (!s.isEmpty() && L.size() < most) { int n = f.fit(s); if (n >= s.length()) { L.add(s); break; } if (L.size() == most - 1) { L.add(s.substring(0, Math.max(0, n - 1)).trim() + "\u2026"); break; } int sp = s.lastIndexOf(' ', n); if (sp <= 0) sp = Math.max(1, n); L.add(s.substring(0, sp).trim()); s = s.substring(sp).trim(); }
        return L;
    }

    /** height the host should give it; its width is the screen's */
    int heightPx() { return Math.round((HEAD + lines().size() * LINE + (words.isEmpty() ? 0 : WORDS) + FOOT) * k * dp); }
    long life() { return words.isEmpty() ? 6000 : 9000; }
    private void stay(long ms) { removeCallbacks(auto); if (!rings) postDelayed(auto, ms); }

    void drop() {
        shownAt = Motion.now(); if (Motion.on(getContext())) { setTranslationY(-heightPx()); animate().translationY(0).setDuration(260).setInterpolator(new android.view.animation.DecelerateInterpolator(2f)).start(); } stay(life());
    }

    /** away: sideways (-1, 1) or up (dy -1) */
    void leave(int dx, int dy) {
        if (gone) return; gone = true; removeCallbacks(auto); final Runnable end = new Runnable() { public void run() { host.gone(ShardView.this); } }; if (!Motion.on(getContext())) { end.run(); return; }
        animate().translationX(dx * getWidth()).translationY(dy < 0 ? -getHeight() : getTranslationY()).alpha(dx != 0 ? 0 : 1).setDuration(200).withEndAction(end).start();
    }

    private void say(Canvas c, String s, float x, float y, float size, int colour, boolean light, boolean right) { q.setTypeface(light ? MetroShade.light : MetroShade.regular); q.setTextSize(size); q.setColor(colour); q.setTextAlign(right ? Paint.Align.RIGHT : Paint.Align.LEFT); hits.say(x, y, s); c.drawText(s, x, Metro.mid(q, y), q); }

    @Override protected void onDraw(Canvas c) {
        float w = getWidth(), h = getHeight(), u = k * dp, solid = h - 14 * u, X = textX(), left = (SIDE + Threaded.ROOM) * dp; hits.clear(); boolean fx = Motion.on(getContext()); long now = Motion.now(); float out = !fx || shownAt < 0 ? 1 : Motion.out((now - shownAt - 90) / 320f);
        p.setStyle(Paint.Style.FILL); p.setShader(null); p.setColor(0xFF000000); c.drawRect(0, 0, w, solid, p); if (fade == null) fade = new LinearGradient(0, solid, 0, h, 0xFF000000, 0, Shader.TileMode.CLAMP); p.setShader(fade); c.drawRect(0, solid, w, h, p); p.setShader(null);
        // the thread, and what hangs off it
        float mid = 22 * u, y = HEAD * u; DayThread.Marks m = new DayThread.Marks(); DayThread.Tree t = Threaded.tree(mid + 10 * u, 0, col, dp, k); for (int i = 0; i < lines().size(); i++) if (i == 0) t.at.add(y + LINE / 2f * u); if (!words.isEmpty()) t.at.add(y + (lines().size() * LINE + WORDS / 2f) * u);
        if (!t.at.isEmpty()) { t.to = t.at.get(t.at.size() - 1) + 22 * u; t.grow = Math.max(0.01f, out); m.trees.add(t); } m.add(0, h, rings ? 1 : 0.6f, DayThread.hour(at)); float hour = DayThread.hour(at); c.save(); c.translate(SIDE * dp, 0); boolean more = thread.draw(c, p, Threaded.AT * dp, 0, solid, m, hour, hour, fx, dp, now); c.restore();
        // the row
        int save = c.save(); c.translate(-(1 - out) * 24 * dp, 0); q.setTypeface(MetroShade.regular); q.setTextSize(13 * sd); String a = Metro.shrink(q, app.toLowerCase(java.util.Locale.getDefault()), w * 0.34f); float aw = a.equalsIgnoreCase(title) ? 0 : q.measureText(a); if (aw > 0) say(c, a, w - 16 * dp, mid, q.getTextSize(), col, false, true);
        say(c, Day.hm(at), left, mid, 14 * sd, col, false, false); q.setTypeface(MetroShade.light); q.setTextSize(23 * sd); String name = Metro.shrink(q, title, w - 16 * dp - X - aw - 12 * dp); say(c, name, X, mid, q.getTextSize(), Metro.TEXT, true, false);
        for (String s : lines()) { say(c, s, X, y + LINE / 2f * u, 14 * sd, Metro.SUB, false, false); y += LINE * u; }
        float x = X, size = (rings ? 19 : 15) * sd, gap = (rings ? 34 : 22) * dp; q.setTypeface(MetroShade.regular); q.setTextSize(size);
        for (final Object[] o : words) {
            q.setTypeface(MetroShade.regular); q.setTextSize(size); String s = (String) o[0]; float sw = q.measureText(s); if (x + sw > w - 8 * dp) { if (x == X) s = Metro.shrink(q, s, w - X - 16 * dp); else continue; } say(c, s, x, y + WORDS / 2f * u, q.getTextSize(), (Integer) o[1], false, false);
            hits.add(new Object[]{new RectF(x - gap / 2, y - 2 * u, x + sw + gap / 2, y + WORDS * u + 6 * u), new Runnable() { public void run() { MetroFx.both(ShardView.this, MetroFx.TICK); ((Runnable) o[2]).run(); if ((Boolean) o[3]) leave(0, -1); } }}); x += sw + gap;
        }
        c.restoreToCount(save); if (out < 1) postInvalidateOnAnimation(); else if (more) { if (thread.quiet) postInvalidateDelayed(28); else postInvalidateOnAnimation(); }
    }

    @Override public boolean onTouchEvent(MotionEvent e) {
        float dx = e.getRawX() - x0, dy = e.getRawY() - y0; boolean side = Math.abs(dx) > Math.abs(dy);
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN: x0 = e.getRawX(); y0 = e.getRawY(); moved = false; removeCallbacks(auto); return true;
            case MotionEvent.ACTION_MOVE: if (Math.hypot(dx, dy) > ViewConfiguration.get(getContext()).getScaledTouchSlop()) moved = true; if (moved) { setTranslationX(side ? dx : 0); setTranslationY(side ? 0 : Math.min(0, dy)); } return true;
            case MotionEvent.ACTION_UP:
                if (!moved) { for (Object[] o : new ArrayList<Object[]>(hits)) if (((RectF) o[0]).contains(e.getX(), e.getY())) { ((Runnable) o[1]).run(); return true; } host.open(this); leave(0, -1); return true; }
                if (side && Math.abs(dx) > getWidth() * 0.3f) { MetroFx.both(this, MetroFx.TICK); if (!rings) host.clear(this); leave(dx > 0 ? 1 : -1, 0); return true; }
                if (!side && dy < -28 * dp) { MetroFx.both(this, MetroFx.TICK); leave(0, -1); return true; }
            default: animate().translationX(0).translationY(0).setDuration(160).start(); stay(4000); return true;
        }
    }
}
