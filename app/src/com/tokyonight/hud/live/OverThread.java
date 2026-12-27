package com.tokyonight.hud.live;

import android.content.Context;
import android.content.Intent;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.net.Uri;
import android.os.SystemClock;
import android.text.TextPaint;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.WindowManager;

import java.util.ArrayList;
import java.util.Collections;

/**
 * The thread over any app, and the app switcher: a hair of it at the screen's right edge. Tapped or pulled, it comes out with what fits the
 * screen above the finger (Seen: a code, a time to meet, an address, a link, a number, answers to the chat) and the open apps below it, the
 * last one first (Recents); slid along without letting go, one is picked. The switcher's gestures bring it out by themselves (open), over
 * the home too. Out, a tap goes to an app, a pull sideways closes it (four seconds to take that back), a hold brings what else can be done
 * with it, a drag scrolls. Apps used together stand on one branch, its name at the left: a tap on that opens, closes or keeps them all (Spaces). The line itself is still and costs nothing; the screen is read once for each pull, on the phone, never by
 * itself, and not at all in password and banking apps. Off on TN-HUD's home, the lock and in full screen. Pref otOn (the line).
 */
final class OverThread {
    private OverThread() { }
    // dp: what takes a finger; Android leaves an app at most 200 dp of an edge against its back swipe
    private static View strip;
    private static Panel panel;
    private static final int WIDE = 14, TALL = 190;

    /** there or not, as things are now; gone: nothing may stand over the screen; home: TN-HUD's home is in front */
    static void sync(ShadeService s, boolean may, boolean gone, boolean home) {
        if (panel != null && (gone || home && !panel.atHome && !panel.stays())) close(s);
        if (!may || !Prefs.of(s).getBoolean("otOn", true)) { drop(s, strip); strip = null; return; } if (strip != null) { strip.invalidate(); return; }
        final float dp = s.getResources().getDisplayMetrics().density;
        strip = new Edge(s, dp);
        WindowManager.LayoutParams lp = new WindowManager.LayoutParams(Math.round(WIDE * dp), Math.round(TALL * dp), ShadeService.TYPE_OVERLAY, WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN, PixelFormat.TRANSLUCENT);
        lp.gravity = Gravity.TOP | Gravity.END;
        lp.y = Math.round(s.getResources().getDisplayMetrics().heightPixels * 0.36f);
        ShadeService.coverBars(lp);
        try { s.wm.addView(strip, lp); } catch (Throwable t) { strip = null; Incidents.fail(s, "thread over apps", t); }
    }
    /** the service is gone, and its windows with it */
    static void gone() { strip = null; panel = null; }
    private static void drop(ShadeService s, View v) { if (v != null) try { s.wm.removeView(v); } catch (Throwable t) { Incidents.fail(s, "thread over apps", t); } }
    private static void close(ShadeService s) { Panel p = panel; panel = null; if (p != null) p.flush(); drop(s, p); }
    /** the switcher */
    static void open(ShadeService s) { pull(s, -1); }
    /** the finger of the gesture that brought it out is up */
    static void release() { if (panel != null) { long now = SystemClock.uptimeMillis(); panel.deaf = now + 300; if (panel.homeBy > 0 && !panel.returned) panel.homeBy = now + AFTER; } }

    /** Android's own gesture is not over when a swipe up from the bottom edge has brought the switcher out: as the finger lifts it goes home. */
    private static final long AFTER = 1500, SETTLE = 1200, LONGEST = 10000;
    /** the switcher, from the bottom edge: the home that gesture ends in is not one you asked for, so the app comes back in front of it */
    static void swiped(ShadeService s) {
        final String front = Carry.home ? null : s.front(); boolean there = panel != null; s.showSwitcher();
        if (!there && panel != null && !panel.atHome) { panel.left = front == null ? ShadeService.fgPkg : front; panel.homeBy = SystemClock.uptimeMillis() + LONGEST; }
    }
    /** the home came while a gesture from the bottom edge was still ending (pure) */
    static boolean ofGesture(long now, long homeBy) { return homeBy > 0 && now < homeBy; }

    /** the hair at the edge */
    private static final class Edge extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG); private final float dp; private final ShadeService s; private float x0, y0; private boolean out;
        Edge(ShadeService s, float dp) { super(s); this.s = s; this.dp = dp; setContentDescription("The thread: what fits this screen, and your last apps"); }
        @Override protected void onDraw(Canvas c) {
            p.setStrokeWidth(1.2f * dp);
            float h = DayThread.hour(System.currentTimeMillis());
            p.setShader(new android.graphics.LinearGradient(0, 0, 0, getHeight(), new int[]{0, HomeTimeline.withA(DayThread.hue(h), 0x90), HomeTimeline.withA(DayThread.hue(h + 3), 0x90), 0}, null, android.graphics.Shader.TileMode.CLAMP));
            float x = getWidth() - 1.5f * dp;
            c.drawLine(x, 0, x, getHeight(), p);
        }
        @Override protected void onLayout(boolean ch, int l, int t, int r, int b) {
            super.onLayout(ch, l, t, r, b);
            if (android.os.Build.VERSION.SDK_INT >= 29) setSystemGestureExclusionRects(Collections.singletonList(new android.graphics.Rect(0, 0, r - l, b - t)));
        }
        @Override public boolean onTouchEvent(MotionEvent e) {
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN: x0 = e.getRawX(); y0 = e.getRawY(); out = false; return true;
                case MotionEvent.ACTION_MOVE: if (!out && x0 - e.getRawX() > 20 * dp) { out = true; pull(s, y0); } if (out && panel != null) panel.finger(e.getRawX(), e.getRawY(), 0); return true;
                case MotionEvent.ACTION_UP: if (out) {
                    if (panel != null) panel.finger(e.getRawX(), e.getRawY(), 1);
                } else if (Math.hypot(e.getRawX() - x0, e.getRawY() - y0) < ViewConfiguration.get(s).getScaledTouchSlop()) pull(s, y0);
                return true;
                default: if (out && panel != null) panel.finger(-1, -1, 2); return true;
            }
        }
    }

    /** out it comes: the screen is read first, before anything stands over it */
    private static void pull(final ShadeService s, float y) {
        if (panel != null) return;
        if (strip != null) strip.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
        final boolean home = Carry.home;
        final Panel p = panel = new Panel(s, y, home);
        WindowManager.LayoutParams lp = new WindowManager.LayoutParams(WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT, ShadeService.TYPE_OVERLAY, WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS, PixelFormat.TRANSLUCENT);
        lp.gravity = Gravity.TOP | Gravity.START; ShadeService.coverBars(lp); final WindowManager.LayoutParams lp0 = lp;
        Bg.thread(new Runnable() { public void run() {
            String got = home ? null : ShadeService.captureScreenText();
            final String text = got != null && got.startsWith("App on screen: ") ? got : null, pkg = home ? null : ShadeService.lastScreenPkg;
            final ArrayList<Row> things = text == null ? new ArrayList<Row>() : things(s, text.substring(text.indexOf('\n') + 1), pkg);
            final boolean shut = !home && text == null && ShadeService.sensitivePkg(pkg);
            // focus only now: with it the app's window would no longer be the one read
            Ask.Main.H.post(new Runnable() {
                public void run() {
                    if (panel != p) return;
                    p.things(things, shut);
                    lp0.flags &= ~WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE;
                    try { s.wm.updateViewLayout(p, lp0); } catch (IllegalArgumentException t) { Incidents.fail(s, "thread over apps", t); }
                    p.requestFocus();
                }
            });
            final ArrayList<Recents.Item> apps = new ArrayList<Recents.Item>();
            final boolean may = Recents.usageAllowed(s);
            if (may) Recents.load(s, apps);
            if (!home && !apps.isEmpty() && apps.get(0).task == null && apps.get(0).pkg2 == null && apps.get(0).pkg.equals(pkg)) apps.remove(0);
            final ArrayList<Recents.Item> spaced = Spaces.arrange(s, apps);
            Ask.Main.H.post(new Runnable() { public void run() { if (panel == p) p.apps(spaced, may); } });
        } }, "tnhud-over").start();
        try { s.wm.addView(p, lp); } catch (Throwable t) { panel = null; Incidents.fail(s, "thread over apps", t); return; } App.backOn(p, new Runnable() { public void run() { close(s); } });
    }

    static final class Row { final String at, name, says; final int col; final Runnable does; Row(String at, String name, String says, int col, Runnable does) { this.at = at; this.name = name; this.says = says; this.col = col; this.does = does; }
        String out; Row out(String s) { out = s; return this; } }     // what a hold takes along into the app
    static Runnable go(final Context c, final Intent i) { return new Runnable() { public void run() { Options.go(c, i); } }; }

    /** what fits the screen, the likeliest first; blocking */
    static ArrayList<Row> things(final Context c, final String text, String pkg) {
        ArrayList<Row> L = new ArrayList<Row>();
        final long now = System.currentTimeMillis();
        ArrayList<Seen> S = Seen.in(text, now);
        final ArrayList<String[]> named = Named.in(c, text);
        behind(S, Seen.PLACE, Named.pick(named, Named.PLACE));
        behind(S, Seen.PHONE, Named.pick(named, Named.PHONE));
        for (final Seen x : S) {
            if (x.kind == Seen.CODE) L.add(new Row("copy", x.what, "the code", HomeData.GREEN, new Runnable() { public void run() { OtpHelper.copySensitive(c, x.what); } }).out(x.what));
            if (x.kind == Seen.TIME) {
                String clash = clash(HomeData.eventsOn(c, Said.start(x.at)), x.at, x.at + 3600000L);
                final String what = x.line.length() > 60 ? x.line.substring(0, 59) + "\u2026" : x.line;
                L.add(new Row(Day.hm(x.at), clash == null ? "free then" : "then: " + clash, "put it in the calendar, " + new java.text.SimpleDateFormat("EEE d MMM", java.util.Locale.UK).format(new java.util.Date(x.at)), clash == null ? HomeData.GREEN : HomeData.ORANGE, new Runnable() {
                    public void run() { DayPlan.block(c, what, x.at, x.at + 3600000L); }
                }));
            }
            if (x.kind == Seen.PLACE) L.add(new Row("route", x.what, "the way there", HomeData.BLUE, go(c, new Intent(Intent.ACTION_VIEW, Uri.parse("google.navigation:q=" + Uri.encode(x.what))))).out(x.what));
            if (x.kind == Seen.PHONE) L.add(new Row("call", x.what, "the number", HomeData.CYAN, go(c, new Intent(Intent.ACTION_DIAL, Uri.parse("tel:" + Uri.encode(x.what))))).out(x.what));
            if (x.kind == Seen.LINK) L.add(new Row("open", x.what.replaceFirst("^https?://(www\\.)?", ""), "the link", HomeData.CYAN, go(c, new Intent(Intent.ACTION_VIEW, Uri.parse(x.what)))).out(x.what));
        }
        final String fly = Named.pick(named, Named.FLIGHT), mail = Named.pick(named, Named.MAIL);
        if (fly != null) L.add(new Row("flight", fly, "where it is now", HomeData.BLUE, go(c, Named.flight(fly))).out(fly));
        if (mail != null && L.size() < 5) L.add(new Row("write", mail, "the mail address", HomeData.CYAN, go(c, Named.mail(mail))).out(mail));
        int n = 0;
        for (final String r : KbContext.smartReplies(c, Prefs.of(c), pkg)) {
            if (n++ == 2 || L.size() > 4) break;
            L.add(new Row("say", r, "written into the field, you send it", HomeData.VIOLET, new Runnable() {
                public void run() {
                    Ask.Main.H.postDelayed(new Runnable() { public void run() { if (!ShadeService.write(r)) { Options.copy(c, r).run(); } } }, 250);
                }
            }).out(r));
        }
        if (L.size() < 5 && text.trim().length() > 40 && Ask.on(c)) L.add(new Row("ask", "about this screen", "", Metro.SUB, go(c, AskAct.open(c, "explain", text))));
        if (android.os.Build.VERSION.SDK_INT >= 30) L.add(new Row("pick", "a piece of the screen", "", Metro.SUB, new Runnable() {
            public void run() { Region.start(); }
        }));
        if (L.size() < 5 && text.trim().length() > 40) L.add(new Row("copy", "all of its text", "", Metro.SUB, new Runnable() {
            public void run() { Options.copy(c, text).run(); }
        }));
        return L;
    }
    /** what Android recognised, where TN-HUD's own patterns found none of the kind (pure) */
    static void behind(ArrayList<Seen> S, int kind, String what) { if (what == null) return; for (Seen x : S) if (x.kind == kind) return; S.add(new Seen(kind, what, what, 0)); }
    /** what is on in a stretch of the day, or null (pure) */
    static String clash(ArrayList<HomeData.Item> L, long a, long b) {
        for (HomeData.Item e : L) if (!e.allDay && e.kind == HomeData.EVENT && e.at < b && Math.max(e.end, e.at + 60000L) > a) return e.title;
        return null;
    }

    /** the thread, out: mirrored, at the right, its rows to the left of it. Things go up from y0, the apps down (a hold on one: what can be done with it, in their place) */
    static final class Panel extends View {
        private static final int THING = 52, APP = 50; static final long UNDO = 4000;
        private final DayThread thread = new DayThread();
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final TextPaint tp = new TextPaint(Paint.ANTI_ALIAS_FLAG);
        private final Context s;
        private final float dp, sd, k;
        private float y0;
        final boolean atHome;
        private final boolean pulled;
        private ArrayList<Row> up = new ArrayList<Row>();
        private ArrayList<Recents.Item> apps = new ArrayList<Recents.Item>();
        private Recents.Item of;
        private Options.Opts menu;
        private final java.util.HashMap<Recents.Item, Long> shutting = new java.util.HashMap<Recents.Item, Long>();
        private boolean read, listed, may = true, shut, slid;
        private int pick = -1;
        private long at = Motion.now(), readAt, listAt;
        private float dy, scroll, pullX;
        long deaf = SystemClock.uptimeMillis() + 300;
        /** the app the bottom edge was swiped in; until when a home belongs to that swipe (0: not opened so); the app has been brought back */
        private String left; private long homeBy; private boolean returned;
        /** the home is in front though this was opened over an app: true when only the swipe's end brought it, and the app is on its way back */
        boolean stays() {
            long now = SystemClock.uptimeMillis(); if (!ofGesture(now, homeBy)) return false;
            // not back by then: the home is what is in front
            if (!returned) {
                returned = true;
                homeBy = now + SETTLE;
                Recents.back(s, left);
                Ask.Main.H.postDelayed(new Runnable() { public void run() { Carry.sync(); } }, SETTLE + 50);
            }
            return true;
        }
        Panel(Context s, float y, boolean home) {
            super(s);
            this.s = s;
            atHome = home;
            pulled = y >= 0;
            dp = s.getResources().getDisplayMetrics().density;
            sd = s.getResources().getDisplayMetrics().scaledDensity;
            k = Math.max(1, sd / dp);
            MetroShade.fonts(s);
            float h = s.getResources().getDisplayMetrics().heightPixels;
            y0 = home ? h * 0.14f : pulled ? Math.max(0.40f * h, Math.min(0.54f * h, y)) : 0.42f * h;
            setFocusableInTouchMode(true);
            thread.tight = 1;
            if (pulled) deaf = 0;
        }
        void things(ArrayList<Row> up, boolean shut) { this.up = up; this.shut = shut; read = true; readAt = Motion.now(); say(); }
        // on the home alone: within the thumb's reach
        void apps(ArrayList<Recents.Item> L, boolean may) {
            apps = L;
            this.may = may;
            listed = true;
            listAt = Motion.now();
            if (atHome) {
                float h = s.getResources().getDisplayMetrics().heightPixels;
                y0 = Math.max(0.14f * h, 0.95f * h - (30 + Math.max(4, L.size()) * APP * k) * dp);
            }
            say();
        }
        private void say() {
            StringBuilder b = new StringBuilder();
            for (Row r : up) b.append(r.at).append(' ').append(r.name).append(". ");
            for (Recents.Item i : apps) b.append(i.label).append(". ");
            setContentDescription(b.toString());
            invalidate();
        }

        private float X() { return getWidth() - 64 * dp; }     // the names end here, right against the thread
        private int below() { return menu != null ? menu.size() + 1 : apps.size(); }
        private float foot() { return getHeight() * 0.95f; }
        private float most() { return Math.max(0, y0 + (18 + below() * APP * k) * dp - foot()); }
        /** the middle of a row: 0.. things, then what is below */
        private float mid(int i) { return i < up.size() ? y0 - (18 + (i + 0.5f) * THING * k) * dp : y0 + (18 + (i - up.size() + 0.5f) * APP * k) * dp - scroll; }
        private int at(float y) {
            for (int i = 0; i < up.size() + below(); i++) if (Math.abs(y - mid(i)) <= (i < up.size() ? THING : APP) / 2f * k * dp && (i < up.size() || y > y0 && y < foot())) return i;
            return -1;
        }

        @Override protected void onDraw(Canvas c) {
            long now = Motion.now();
            boolean fx = Motion.on(s), moves = false;
            float q = fx ? Motion.out((now - at) / 220f) : 1, r = !read ? 0 : fx ? Motion.out((now - readAt) / 260f) : 1, a2 = !listed ? 0 : fx ? Motion.out((now - listAt) / 260f) : 1, W = getWidth(), X = X(), hour = DayThread.hour(System.currentTimeMillis());
            c.drawColor(HomeTimeline.withA(0xFF000000, Math.round(0xF2 * q)));
            DayThread.Marks m = new DayThread.Marks(); int n = below(), ink = DayThread.ink(hour);
            if (!up.isEmpty()) { DayThread.Tree t = new DayThread.Tree(0, 36 * dp, 56 * dp, ink); for (int i = up.size() - 1; i >= 0; i--) t.at.add(mid(i)); ends(t, r); m.trees.add(t); }
            for (int i = 0; i < n; ) {                              // a branch for each workspace, and for the apps between them
                Spaces.Space w = menu != null ? null : apps.get(i).space; DayThread.Tree t = new DayThread.Tree(0, 36 * dp, 56 * dp, menu != null ? of.col : w != null ? apps.get(i).col : Metro.SUB);
                do t.at.add(mid(up.size() + i++)); while (i < n && (menu != null || apps.get(i).space == w)); ends(t, a2); t.top = y0; t.foot = foot(); m.trees.add(t);
            }
            c.save(); c.scale(-1, 1, W / 2, 0); boolean more = thread.draw(c, p, 12 * dp, getHeight() * 0.06f, foot(), m, hour, Math.max(23, hour), fx, dp, now); c.restore();
            for (int i = 0; i < up.size(); i++) { Row z = up.get(i); line(c, z.name, z.at, z.col, z.says, X, mid(i), i == pick, r, ink); }
            c.save(); c.clipRect(0, y0, W, foot()); long wall = System.currentTimeMillis();
            for (int i = 0; i < n; i++) {
                float y = mid(up.size() + i); if (y < y0 - APP * k * dp || y > foot() + APP * k * dp) continue; boolean on = up.size() + i == pick;
                if (menu != null) { line(c, i == 0 ? of.label : menu.word.get(i - 1), "", 0, i == 0 ? "back to all of them" : "", X, y, on || i == 0, a2, i == 0 ? of.col : ink); continue; }
                Recents.Item it = apps.get(i);
                String sp = named(i) ? it.space.name : null;
                if (sp != null) {
                    tp.setTextAlign(Paint.Align.LEFT);
                    tp.setTypeface(MetroShade.regular);
                    tp.setTextSize(14 * sd);
                    tp.setColor(HomeTimeline.withA(it.col, Math.round(255 * a2)));
                    sp = cut(sp, X * 0.4f);
                    c.drawText(sp, 24 * dp, Metro.mid(tp, y - 8 * k * dp), tp);
                    aside = tp.measureText(sp) + 16 * dp;
                }
                Long gone = shutting.get(it);
                float dx = on ? pullX : 0;
                c.save();
                c.translate(dx, 0);
                boolean far = Math.abs(dx) > W * 0.3f;
                line(c, it.label, "", 0, gone != null ? "closed, tap to take it back" : far ? "let go: closed" : Recents.says(it, wall), X, y, on && (dx == 0 || far), a2 * (gone != null ? 0.45f : 1), far ? HomeData.RED : it.col);
                c.restore();
                aside = 0;
            }
            c.restore(); tp.setTextAlign(Paint.Align.RIGHT); tp.setTypeface(MetroShade.regular); tp.setTextSize(13 * sd); tp.setColor(Metro.DIM);
            if (!atHome && read && up.isEmpty()) c.drawText(shut ? "this app's screen is never read" : "nothing here to act on", X, y0 - 34 * dp, tp);
            if (listed && apps.isEmpty()) c.drawText(may ? "no other app is open" : "tap: usage access, to see the open apps", X, y0 + 44 * dp, tp);
            if (q < 1 || read && r < 1 || listed && a2 < 1) {
                Motion.pace(this, 0);
                postInvalidateOnAnimation();
            } else if (more) {
                Motion.pace(this, thread.quiet && !slid ? Motion.BREATH : 0);
                if (thread.quiet) postInvalidateDelayed(28);
                else postInvalidateOnAnimation();
            }
        }
        private float aside;                                   // what a workspace's name takes of the row at its left
        /** the first of a workspace that is open: its name stands there */
        private boolean named(int i) { Recents.Item it = apps.get(i); return !it.closed && it.space != null && (i == 0 || apps.get(i - 1).space != it.space); }
        /** how far right a touch still means the name */
        private float beside(int i) {
            tp.setTypeface(MetroShade.regular);
            tp.setTextSize(14 * sd);
            return 24 * dp + Math.max(48 * dp, Math.min(X() * 0.4f, tp.measureText(apps.get(i).space.name)) + 12 * dp);
        }
        private void ends(DayThread.Tree t, float grow) { t.from = t.at.get(0) - 26 * dp; t.grow = Math.max(0.01f, grow); }
        /** a name, what stands before it, a line under it, right against the thread */
        private void line(Canvas c, String name, String at, int col, String says, float X, float y, boolean on, float show, int ink) {
            int al = Math.round(255 * show);
            float ny = says.isEmpty() ? y : y - 8 * k * dp;
            tp.setTextAlign(Paint.Align.RIGHT);
            tp.setTypeface(on ? MetroShade.light : MetroShade.regular);
            tp.setTextSize((on ? 21 : 17) * sd);
            tp.setColor(HomeTimeline.withA(on ? ink : Metro.TEXT, al));
            String nm = cut(name, X - Math.max(84 * dp, aside + 24 * dp));
            c.drawText(nm, X, Metro.mid(tp, ny), tp);
            float nw = tp.measureText(nm);
            tp.setTypeface(MetroShade.regular);
            if (!at.isEmpty()) {
                tp.setTextSize(14 * sd);
                tp.setColor(HomeTimeline.withA(col, al));
                c.drawText(at, X - nw - 12 * dp, Metro.mid(tp, ny), tp);
            }
            if (!says.isEmpty()) {
                tp.setTextSize(12 * sd);
                tp.setColor(HomeTimeline.withA(Metro.SUB, al));
                c.drawText(cut(says, X - Math.max(20 * dp, aside + 24 * dp)), X, Metro.mid(tp, y + 12 * k * dp), tp);
            }
        }
        private String cut(String t, float room) { int n = tp.breakText(t, true, room, null); return n >= t.length() ? t : t.substring(0, Math.max(0, n - 1)).trim() + "\u2026"; }

        /** the finger that pulled it, still down: 0 moves, 1 lets go, 2 is taken away. Not along: it stays open */
        void finger(float x, float y, int what) {
            if (what == 0) {
                if (dy == 0) dy = y;
                if (!slid && Math.abs(y - dy) > 26 * dp) slid = true;
                int i = slid && read ? at(y) : -1;
                if (i != pick) { pick = i; if (i >= 0) performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK); invalidate(); }
                return;
            }
            int i = pick; pick = -1; if (what == 1 && slid && i >= 0) run(i); else invalidate();
        }
        private void done() { if (s instanceof ShadeService) close((ShadeService) s); }
        private void run(int i) {
            MetroFx.both(this, MetroFx.TICK); if (i < up.size()) { Row r = up.get(i); done(); r.does.run(); return; } i -= up.size();
            if (menu != null) { if (i == 0) { menu = null; of = null; scroll = 0; listAt = Motion.now(); invalidate(); } else menu.does.get(i - 1).run(); return; }
            Recents.Item it = apps.get(i); if (shutting.remove(it) != null) { invalidate(); return; } done(); if (it.closed) Recents.all(s, it.space.pkgs); else Recents.go(s, it);
        }

        // ---- closing one, with time to take it back
        private final Runnable end = new Runnable() {
            public void run() {
                long now = SystemClock.uptimeMillis(), next = 0;
                for (Recents.Item i : new ArrayList<Recents.Item>(shutting.keySet())) {
                    long left = shutting.get(i) + UNDO - now;
                    if (left > 0) { next = next == 0 ? left : Math.min(next, left); continue; }
                    shutting.remove(i);
                    apps.remove(i);
                    Recents.close(s, i);
                }
                if (next > 0) Ask.Main.H.postDelayed(this, next);
                scroll = Math.min(scroll, most());
                invalidate();
            }
        };
        private void shut(Recents.Item i) {
            shutting.put(i, SystemClock.uptimeMillis());
            MetroFx.pattern(s, MetroFx.HACK);
            Ask.Main.H.removeCallbacks(end);
            Ask.Main.H.postDelayed(end, UNDO);
            invalidate();
        }
        /** what was to be closed is closed now: the panel goes */
        void flush() { Ask.Main.H.removeCallbacks(end); Ask.Main.H.removeCallbacks(hold); for (Recents.Item i : shutting.keySet()) Recents.close(s, i); shutting.clear(); }

        /** what else can be done with one, in the place of the list */
        private void more(final Recents.Item it) {
            if (it.closed) { space(it.space); return; }
            of = it; menu = new Options.Opts(); scroll = 0; listAt = Motion.now(); menu.add("open", new Runnable() { public void run() { done(); Recents.go(s, it); } });
            if (it.pkg2 == null && it.task == null) {
                if (!atHome) menu.add("beside the app in front", new Runnable() { public void run() { done(); Recents.beside(s, it.pkg, 0); } });
                menu.add("in a window", new Runnable() { public void run() { done(); Recents.window(s, it.pkg); } });
            }
            final Runnable back = new Runnable() { public void run() { menu = null; of = null; listAt = Motion.now(); invalidate(); } };
            if (it.pkg2 == null) menu.add("close it", new Runnable() { public void run() { back.run(); shut(it); } });
            int n = 0;
            for (Recents.Item o : apps) if (o != it && o.pkg2 == null) n++;
            final Spaces.Space w = it.space; if (w != null) menu.add("all of " + w.name, new Runnable() { public void run() { space(w); } });
            if (w != null && w.kept) menu.add("take it out of " + w.name, new Runnable() { public void run() { Spaces.takeOut(s, w.name, it.pkg); again(); } });
            if (it.pkg2 == null && it.task == null) for (final Spaces.Space o : Spaces.kept(s)) if ((w == null || !w.name.equals(o.name)) && menu.size() < 9) menu.add("put it into " + o.name, new Runnable() {
                public void run() { Spaces.keep(s, o.name, java.util.Collections.singletonList(it.pkg)); again(); }
            });
            if (n > 0) menu.add("close the other " + n, new Runnable() {
                public void run() {
                    back.run();
                    for (Recents.Item o : apps) if (o != it && o.pkg2 == null && !o.pkg.equals(it.pkg2) && !shutting.containsKey(o)) shut(o);
                }
            });
            invalidate();
        }

        /** the list again, as the workspaces are now */
        private void again() { menu = null; of = null; scroll = 0; apps = Spaces.arrange(s, apps); listAt = Motion.now(); say(); }
        /** a whole workspace, in the place of the list: opened, closed, kept under a name */
        private void space(final Spaces.Space w) {
            final ArrayList<Recents.Item> open = new ArrayList<Recents.Item>(); final ArrayList<String> rest = new ArrayList<String>(w.pkgs); int col = Metro.SUB;
            for (Recents.Item i : apps) if (i.space == w && !i.closed && !shutting.containsKey(i)) { if (open.isEmpty()) col = i.col; open.add(i); rest.remove(i.pkg); }
            of = new Recents.Item(); of.label = w.name; of.col = col; menu = new Options.Opts(); scroll = 0; listAt = Motion.now();
            if (!rest.isEmpty()) menu.add(open.isEmpty() ? rest.size() == 1 ? "open its app" : "open all " + rest.size() : rest.size() == 1 ? "open the other one" : "open the other " + rest.size(), new Runnable() {
                public void run() { done(); Recents.all(s, rest); }
            });
            if (!open.isEmpty()) menu.add(open.size() == 1 ? "close it" : "close all " + open.size(), new Runnable() {
                public void run() { menu = null; of = null; listAt = Motion.now(); for (Recents.Item i : open) shut(i); }
            });
            menu.add(w.kept ? "another name" : "keep it", new Runnable() { public void run() { name(w); } });
            if (w.kept) menu.add("no longer keep it", new Runnable() { public void run() { Spaces.forget(s, w.name); again(); } }); invalidate();
        }
        private void name(final Spaces.Space w) {
            menu = new Options.Opts(); scroll = 0; listAt = Motion.now(); of.label = w.kept ? w.name + " becomes" : "keep it as";
            for (final String o : Spaces.names(s, w.name)) menu.add(o, new Runnable() {
                public void run() { if (w.kept) Spaces.rename(s, w.name, o); else Spaces.keep(s, o, w.pkgs); again(); }
            });
            invalidate();
        }

        private float x0, yy0, s0; private int mode; private boolean held; private static final int SIDE = 1, SCROLL = 2;
        private final Runnable hold = new Runnable() {
            public void run() {
                int i = pick - up.size();
                if (menu == null && pick >= 0 && i < 0) { take(up.get(pick)); return; }
                if (menu != null || i < 0 || i >= apps.size() || shutting.containsKey(apps.get(i))) return;
                held = true;
                pick = -1;
                performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
                more(apps.get(i));
            }
        };
        /** out of the panel into the app under it: the panel is gone from sight while the finger goes on, and closes when it lets go */
        private void take(Row r) {
            if (r.out == null || !(taken = Takeout.start(this, r.out, r.col))) return;
            held = true; pick = -1; setVisibility(GONE); Ask.Main.H.postDelayed(over, 30000);
        }
        private boolean taken; private final Runnable over = new Runnable() { public void run() { if (panel == Panel.this) done(); } };
        @Override public boolean onDragEvent(android.view.DragEvent e) {
            if (e.getAction() == android.view.DragEvent.ACTION_DRAG_ENDED && taken) {
                taken = false;
                Ask.Main.H.removeCallbacks(over);
                Ask.Main.H.post(over);
            }
            return e.getAction() == android.view.DragEvent.ACTION_DRAG_STARTED && taken;
        }
        @Override public boolean onTouchEvent(MotionEvent e) {
            float x = e.getX(), y = e.getY(), dx = x - x0, d = y - yy0; int act = e.getActionMasked();
            if (act == MotionEvent.ACTION_DOWN) {
                x0 = x;
                yy0 = y;
                s0 = scroll;
                mode = 0;
                held = false;
                pick = SystemClock.uptimeMillis() < deaf ? -2 : at(y);
                if (pick >= 0) Ask.Main.H.postDelayed(hold, ViewConfiguration.getLongPressTimeout());
                invalidate();
                return true;
            }
            if (pick == -2 || held) return true;
            if (act == MotionEvent.ACTION_MOVE) {
                if (mode == 0 && Math.hypot(dx, d) > ViewConfiguration.get(s).getScaledTouchSlop()) {
                    Ask.Main.H.removeCallbacks(hold);
                    boolean app = menu == null && pick >= up.size();
                    mode = Math.abs(dx) > Math.abs(d) && app && apps.get(pick - up.size()).pkg2 == null ? SIDE : SCROLL;
                    if (mode == SCROLL) pick = -1;
                }
                if (mode == SIDE) pullX = dx; if (mode == SCROLL) scroll = Math.max(0, Math.min(most(), s0 - d)); invalidate(); return true;
            }
            Ask.Main.H.removeCallbacks(hold); int i = pick; float was = pullX; pick = -1; pullX = 0; invalidate(); if (act != MotionEvent.ACTION_UP) return true;
            if (mode == SIDE) { if (Math.abs(was) > getWidth() * 0.3f) shut(apps.get(i - up.size())); return true; } if (mode == SCROLL) { if (d > 110 * dp && s0 <= 0) done(); return true; }
            int j = i - up.size(); if (menu == null && j >= 0 && named(j) && x < beside(j)) { MetroFx.both(this, MetroFx.TICK); space(apps.get(j).space); return true; }
            if (i >= 0) run(i);
            else if (listed && !may && Math.abs(y - y0 - 40 * dp) < 40 * dp) {
                done();
                Options.go(s, new Intent(android.provider.Settings.ACTION_USAGE_ACCESS_SETTINGS));
            } else done();
            return true;
        }
        @Override public boolean onKeyUp(int code, KeyEvent e) { if (code != KeyEvent.KEYCODE_BACK) return super.onKeyUp(code, e); if (menu != null) run(up.size()); else done(); return true; }
    }
}
