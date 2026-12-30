package com.tokyonight.hud.live;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.text.TextPaint;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;

import java.util.ArrayList;

/**
 * The pop-up: one notification as a row of the thread, coming down from the status bar over the home or any app: when it came, who, the
 * app in its colour, and on a line that hangs off the thread (DayThread.Tree) what it says and what can be done about it. A tap opens it,
 * a swipe up puts it away (it stays in the panel, and the app keeps quiet for a minute), a swipe sideways clears it, a pull down or "more"
 * opens it out: all of the text, what was said before, its picture, each thing to do on a line of its own; a hold brings the app's
 * notification settings. A message leaves after some seconds, longer when Android is told to give more time, not while opened out; a call,
 * an alarm (rings) or a reminder that asks for the whole screen (stays) waits. Where it lives is the host's business. wrap() is pure (RingTest).
 */
final class ShardView extends View {
    interface Host {
        void open(ShardView s);
        void clear(ShardView s);
        void gone(ShardView s);
        void grow(ShardView s);                                   // its height changed
        void away(ShardView s);                                   // swiped up by hand
        void settings(ShardView s);
    }

    // busy: an answer is being typed; sealed: over the lock, with only what may be seen there
    final String key, app;
    String title, body, full;
    final long at;
    final Host host;
    private final float dp, sd, k;
    int col = Metro.ACCENT;
    boolean rings, stays, big, busy, sealed; int size = Purse.FULL;      // what its app's purse pays for: all of it, one line, or a mark
    android.graphics.Bitmap pic;
    private final TextPaint q = new TextPaint(Paint.ANTI_ALIAS_FLAG); private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG); private final DayThread thread = new DayThread(); private Shader fade;
    /** {word, colour, what it does, whether it is done with after that} */
    final ArrayList<Object[]> words = new ArrayList<Object[]>();
    private final CanvasA11y.Hits hits = new CanvasA11y.Hits();
    private ArrayList<String> lines;
    private float x0, y0;
    private boolean moved, gone;
    private long shownAt = -1;
    private final android.os.Handler main = new android.os.Handler(android.os.Looper.getMainLooper()); private final Runnable auto = new Runnable() { public void run() { leave(0, -1); } };
    private static final int HEAD = 40, LINE = 20, WORDS = 44, FOOT = 20, SIDE = 6;

    ShardView(Context c, Host host, String key, String app, String title, String body, long at) {
        super(c);
        this.host = host;
        this.key = key;
        this.app = app == null ? "" : app;
        this.title = title == null || title.isEmpty() ? this.app : title;
        this.body = body == null ? "" : body.replace('\n', ' ').trim();
        full = this.body;
        this.at = at;
        dp = c.getResources().getDisplayMetrics().density;
        sd = c.getResources().getDisplayMetrics().scaledDensity;
        k = Math.max(1, sd / dp);
        MetroShade.fonts(c);
        thread.tight = 1;
        CanvasA11y.attach(this, hits);
        setContentDescription(this.app + ", " + this.title + ". " + this.body);
    }

    /** its notification says something else now */
    void update(String t, String b) {
        b = b == null ? "" : b.replace('\n', ' ').trim();
        if (t == null || t.isEmpty() || t.equals(title) && (b.equals(body) || body.startsWith(b) || b.startsWith(body))) return;
        title = t;
        body = full = b;
        lines = null;
        host.grow(this);
        invalidate();
    }
    long shownFor() { return shownAt < 0 ? 0 : Motion.now() - shownAt; }
    private boolean slim() { return size != Purse.FULL && !big; }
    void open(boolean on) { if (big == on) return; big = on; if (on) size = Purse.FULL; lines = null; host.grow(this); stay(life()); MetroFx.both(this, MetroFx.TICK); invalidate(); }

    void add(String word, int colour, Runnable does, boolean over) { for (Object[] w : words) if (w[0].equals(word)) return; words.add(new Object[]{word, colour, does, over}); }

    /** what can be done about a message from here, over any app: its code, the answers it suggests, writing one, later, clearing it. write: where an answer is typed */
    String[] own; android.app.PendingIntent[] its;                 // the app's own buttons
    void message(final Runnable write, boolean reply, boolean clear) {
        final Context c = getContext();
        final String code = OtpHelper.extract(title, body);
        if (code != null) add("copy " + code, col, new Runnable() { public void run() { OtpHelper.copySensitive(c, code); } }, true);
        if (reply) {
            if (write != null) add("reply", words.isEmpty() ? col : Metro.TEXT, write, false);
            for (final String s : Moments.replies(c, Prefs.of(c), Moments.indexOf(key), key)) add(s, Metro.TEXT, new Runnable() {
                public void run() { Link.reply(c, key, s); MetroFx.pattern(c, MetroFx.SENT); }
            }, true);
        }
        for (int i = 0; own != null && i < own.length; i++) {
            final android.app.PendingIntent pi = its[i];
            if (pi != null) add(own[i].toLowerCase(java.util.Locale.getDefault()), words.isEmpty() ? col : Metro.TEXT, new Runnable() {
                public void run() {
                    try {
                        Shade.sendPending(c, pi);
                    } catch (Exception e) {
                        Incidents.fail(c, "pop-up button", e);
                        Metro.toast(c, "That button no longer works");
                    }
                }
            }, true);
        }
        if (clear) {
            add("later", Metro.TEXT, new Runnable() {
                public void run() { Link.send(c, "snooze", key, 60); Metro.toast(c, "Back at " + Day.hm(System.currentTimeMillis() + 3600000L)); }
            }, true);
            add("clear", Metro.SUB, new Runnable() { public void run() { host.clear(ShardView.this); } }, true);
        }
    }

    static int appColour(Context c, String pkg) { return pkg == null || pkg.isEmpty() ? Metro.ACCENT : MetroIcons.app(c, pkg); }

    private float textX() { return (SIDE + Threaded.ROOM + Threaded.TIME * k) * dp; }
    private static final int PIC = 170, ALL = 12;
    private ArrayList<String> before = new ArrayList<String>();    // what was said before it, opened out
    private float picH() { return !big || pic == null ? 0 : Math.min(PIC * k * dp, (getResources().getDisplayMetrics().widthPixels - textX() - 16 * dp) * pic.getHeight() / pic.getWidth()); }
    private Options.Opts opts() { Options.Opts o = new Options.Opts(); for (final Object[] w : words) o.add((String) w[0], act(w)); return o; }
    private Runnable act(final Object[] w) { return new Runnable() { public void run() { MetroFx.both(ShardView.this, MetroFx.TICK); ((Runnable) w[2]).run(); if ((Boolean) w[3]) leave(0, -1); } }; }
    private final Runnable more = new Runnable() { public void run() { open(true); } };
    private boolean hides() { return !slim() && !big && (pic != null || lines().size() == 2 && lines().get(1).endsWith("\u2026") || before() > 0); }
    private int before() { int i = Options.index(key); return i < 0 || i >= Link.nThread.length ? 0 : Math.max(0, Link.nThread[i].length - 1); }
    private ArrayList<String> lines() {
        if (slim()) return new ArrayList<String>();
        if (lines == null) {
            final float w = getResources().getDisplayMetrics().widthPixels - textX() - 16 * dp;
            q.setTypeface(MetroShade.regular);
            q.setTextSize(14 * sd);
            before.clear();
            int n = big ? before() : 0, at0 = n == 0 ? 0 : Options.index(key);
            for (int i = Math.max(0, n - 4); i < n; i++) {
                String m = Link.nThread[at0][i];
                int cut = m.indexOf('\u0001');
                before.add((cut > 0 ? m.substring(0, cut) + ": " : "") + m.substring(cut + 1));
            }
            lines = wrap(big ? full : body, big ? ALL : 2, new Fits() { public int fit(String s) { return q.breakText(s, true, w, null); } });
        }
        return lines;
    }
    interface Fits { int fit(String s); }
    /** a text in so many lines at most, broken between words; the last one ends in dots when there is more (pure) */
    static ArrayList<String> wrap(String s, int most, Fits f) {
        ArrayList<String> L = new ArrayList<String>(); s = s.trim();
        while (!s.isEmpty() && L.size() < most) {
            int n = f.fit(s);
            if (n >= s.length()) { L.add(s); break; }
            if (L.size() == most - 1) { L.add(s.substring(0, Math.max(0, n - 1)).trim() + "\u2026"); break; }
            int sp = s.lastIndexOf(' ', n);
            if (sp <= 0) sp = Math.max(1, n);
            L.add(s.substring(0, sp).trim());
            s = s.substring(sp).trim();
        }
        return L;
    }

    /** height the host should give it; its width is the screen's */
    int heightPx() {
        if (slim()) return Math.round((HEAD - 4 + FOOT) * k * dp);
        return Math.round((HEAD + (lines().size() + before.size()) * LINE + (words.isEmpty() ? 0 : big ? words.size() * Options.STEP + 8 : WORDS) + FOOT) * k * dp + (picH() > 0 ? picH() + 10 * dp : 0));
    }
    long life() {
        int ms = slim() ? size == Purse.MARK ? 2500 : 4500 : words.isEmpty() ? 6000 : 9000;
        if (android.os.Build.VERSION.SDK_INT < 29) return ms;
        android.view.accessibility.AccessibilityManager am = (android.view.accessibility.AccessibilityManager) getContext().getSystemService(Context.ACCESSIBILITY_SERVICE);
        return am == null ? ms : am.getRecommendedTimeoutMillis(ms, android.view.accessibility.AccessibilityManager.FLAG_CONTENT_TEXT | android.view.accessibility.AccessibilityManager.FLAG_CONTENT_CONTROLS);      // "time to take action"
    }
    void stay(long ms) { main.removeCallbacks(auto); if (!rings && !stays && !big && !busy) main.postDelayed(auto, ms); }

    void drop() {
        shownAt = Motion.now();
        if (Motion.on(getContext())) {
            setTranslationY(-heightPx());
            animate().translationY(0).setDuration(260).setInterpolator(new android.view.animation.DecelerateInterpolator(2f)).start();
        }
        announceForAccessibility(getContentDescription());
        stay(life());
    }

    /** away: sideways (-1, 1) or up (dy -1) */
    void leave(int dx, int dy) {
        if (gone) return;
        gone = true;
        main.removeCallbacks(auto);
        final boolean[] done = {false};
        final Runnable end = new Runnable() { public void run() { if (done[0]) return; done[0] = true; host.gone(ShardView.this); } };
        if (!Motion.on(getContext())) { end.run(); return; }
        // gone in any case, also when no frame is drawn
        animate().translationX(dx * getWidth()).translationY(dy < 0 ? -getHeight() : getTranslationY()).alpha(dx != 0 ? 0 : 1).setDuration(200).withEndAction(end).start();
        main.postDelayed(end, 450);
    }

    private void say(Canvas c, String s, float x, float y, float size, int colour, boolean light, boolean right) {
        q.setTypeface(light ? MetroShade.light : MetroShade.regular);
        q.setTextSize(size);
        q.setColor(colour);
        q.setTextAlign(right ? Paint.Align.RIGHT : Paint.Align.LEFT);
        hits.say(x, y, s);
        c.drawText(s, x, Metro.mid(q, y), q);
    }

    @Override protected void onDraw(Canvas c) {
        float w = getWidth(), h = getHeight(), u = k * dp, solid = h - 14 * u, X = textX(), left = (SIDE + Threaded.ROOM) * dp;
        hits.clear();
        boolean fx = Motion.on(getContext());
        long now = Motion.now();
        float out = !fx || shownAt < 0 ? 1 : Motion.out((now - shownAt - 90) / 320f);
        p.setStyle(Paint.Style.FILL);
        p.setShader(null);
        p.setColor(0xFF000000);
        c.drawRect(0, 0, w, solid, p);
        if (fade == null) fade = new LinearGradient(0, solid, 0, h, 0xFF000000, 0, Shader.TileMode.CLAMP);
        p.setShader(fade);
        c.drawRect(0, solid, w, h, p);
        p.setShader(null);
        // the thread, and what hangs off it
        float mid = 22 * u, y = HEAD * u, step = Options.STEP * u;
        ArrayList<String> L = lines();
        int n = before.size() + L.size();
        DayThread.Marks m = new DayThread.Marks();
        DayThread.Tree t = Threaded.tree(mid + 11 * u, col, dp, k);
        if (n > 0) t.at.add(y + LINE / 2f * u);
        float wy = y + n * LINE * u + (picH() > 0 ? picH() + 10 * dp : 0); if (n == 0 && !words.isEmpty() && !slim()) t.at.add(big ? wy + 8 * u + step / 2 : wy + WORDS / 2f * u);
        if (!t.at.isEmpty()) { t.grow = Math.max(0.01f, out); m.trees.add(t); }
        m.add(0, h, rings ? 1 : 0.6f, DayThread.hour(at));
        float hour = DayThread.hour(at);
        c.save();
        c.translate(SIDE * dp, 0);
        boolean more = thread.draw(c, p, Threaded.AT * dp, 0, solid, m, hour, hour, fx, dp, now);
        c.restore();
        // the row
        int save = c.save();
        c.translate(-(1 - out) * 24 * dp, 0);
        q.setTypeface(MetroShade.regular);
        q.setTextSize(13 * sd);
        String a = Metro.shrink(q, app.toLowerCase(java.util.Locale.getDefault()), w * 0.34f);
        float aw = a.equalsIgnoreCase(title) ? 0 : q.measureText(a);
        if (aw > 0) say(c, a, w - 16 * dp, mid, q.getTextSize(), col, false, true);
        say(c, Day.hm(at), left, mid, 14 * sd, col, false, false);
        q.setTypeface(MetroShade.light);
        q.setTextSize((slim() ? 15 : 23) * sd); if (slim()) q.setTypeface(MetroShade.regular);
        String name = size == Purse.MARK && !big ? "" : Metro.shrink(q, slim() && !body.isEmpty() ? title + ": " + body : title, w - 16 * dp - X - aw - 12 * dp);
        if (!name.isEmpty()) say(c, name, X, mid, q.getTextSize(), slim() ? Metro.SUB : Metro.TEXT, !slim(), false);
        for (String s : before) {
            q.setTypeface(MetroShade.regular);
            q.setTextSize(14 * sd);
            int fit = q.breakText(s, true, w - X - 16 * dp, null);
            say(c, fit < s.length() ? s.substring(0, Math.max(0, fit - 1)).trim() + "\u2026" : s, X, y + LINE / 2f * u, 14 * sd, Metro.DIM, false, false);
            y += LINE * u;
        }
        for (String s : L) { say(c, s, X, y + LINE / 2f * u, 14 * sd, big ? Metro.TEXT : Metro.SUB, false, false); y += LINE * u; }
        if (picH() > 0) {
            float ph = picH(), pw = ph * pic.getWidth() / pic.getHeight();
            p.setAlpha(255);
            p.setFilterBitmap(true);
            c.drawBitmap(pic, null, new RectF(X, y + 5 * dp, X + pw, y + 5 * dp + ph), p);
            y += ph + 10 * dp;
        }
        if (big) {
            for (int i = 0; i < words.size(); i++) hits.say(X, y + 8 * u + (i + 0.5f) * step, (String) words.get(i)[0]);
            Options.down(c, q, opts(), true, X, y + 8 * u, w - X - 16 * dp, 16 * sd, k, col, Metro.TEXT, 255, 1, dp, hits, null);
        }
        else if (!words.isEmpty() && !slim()) {
            float size = (rings ? 19 : 15) * sd, gap = (rings ? 34 : 22) * dp, x = X;
            q.setTypeface(MetroShade.regular);
            q.setTextSize(size);
            float[] ws = new float[words.size()];
            for (int i = 0; i < ws.length; i++) ws[i] = q.measureText((String) words.get(i)[0]);
            float mw = q.measureText("more"), room = w - X - 12 * dp;
            int shown = Options.fit(ws, gap, mw, hides() ? room - mw - gap : room); if (shown == 0) shown = 1; boolean rest = shown < ws.length || hides();
            for (int i = 0; i < shown + (rest ? 1 : 0); i++) {
                q.setTypeface(MetroShade.regular);
                q.setTextSize(size);
                Object[] o = i < shown ? words.get(i) : null;
                String s = o == null ? "more" : (String) o[0];
                if (o != null && shown == 1) s = Metro.shrink(q, s, room - (rest ? mw + gap : 0));
                float sw = q.measureText(s);
                say(c, s, x, y + WORDS / 2f * u, q.getTextSize(), o == null ? Metro.SUB : (Integer) o[1], false, false);
                hits.add(new Object[]{new RectF(x - gap / 2, y - 2 * u, x + sw + gap / 2, y + WORDS * u + 6 * u), o == null ? more : act(o)}); x += sw + gap;
            }
        }
        c.restoreToCount(save);
        if (out < 1) {
            Motion.pace(this, 0);
            postInvalidateOnAnimation();
        } else if (more) {
            Motion.pace(this, thread.quiet ? Motion.BREATH : 0);
            if (thread.quiet) postInvalidateDelayed(28);
            else postInvalidateOnAnimation();
        }
    }

    private boolean held;
    private final Runnable hold = new Runnable() {
        public void run() {
            held = true;
            performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS);
            host.settings(ShardView.this);
            leave(0, -1);
        }
    };

    @Override public boolean onTouchEvent(MotionEvent e) {
        float dx = e.getRawX() - x0, dy = e.getRawY() - y0; boolean side = Math.abs(dx) > Math.abs(dy);
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN: x0 = e.getRawX(); y0 = e.getRawY(); moved = held = false; main.removeCallbacks(auto); postDelayed(hold, ViewConfiguration.getLongPressTimeout()); return true;
            case MotionEvent.ACTION_MOVE: if (Math.hypot(dx, dy) > ViewConfiguration.get(getContext()).getScaledTouchSlop()) {
                moved = true;
                removeCallbacks(hold);
            }
            if (moved && !held) { setTranslationX(side ? dx : 0); setTranslationY(side ? 0 : Math.min(0, dy)); }
            return true;
            case MotionEvent.ACTION_UP: removeCallbacks(hold); if (held) return true;
                if (!side && dy > 24 * dp && moved) { animate().translationX(0).translationY(0).setDuration(120).start(); open(true); return true; }
                if (!moved) {
                    for (Object[] o : new ArrayList<Object[]>(hits)) if (((RectF) o[0]).contains(e.getX(), e.getY())) {
                        ((Runnable) o[1]).run();
                        return true;
                    }
                    host.open(this);
                    leave(0, -1);
                    return true;
                }
                if (side && Math.abs(dx) > getWidth() * 0.3f) { MetroFx.both(this, MetroFx.TICK); if (!rings) host.clear(this); leave(dx > 0 ? 1 : -1, 0); return true; }
                if (!side && dy < -28 * dp) { MetroFx.both(this, MetroFx.TICK); if (!rings) host.away(this); leave(0, -1); return true; }
            default: removeCallbacks(hold); animate().translationX(0).translationY(0).setDuration(160).start(); stay(4000); return true;
        }
    }
}
