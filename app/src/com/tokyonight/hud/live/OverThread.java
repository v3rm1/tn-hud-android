package com.tokyonight.hud.live;

import android.content.Context;
import android.content.Intent;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.RectF;
import android.net.Uri;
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
import java.util.Comparator;
import java.util.HashMap;

/**
 * The thread over any app: a hair of it at the screen's right edge. Tapped or pulled, it comes out with what fits the screen above the
 * finger (Seen: a code, a time to meet, an address, a link, a number, answers to the chat) and the apps used last below it; slid along
 * without letting go, one is picked, as on the home. The line itself is still and costs nothing; the screen is read once for each pull, on
 * the phone, never by itself, and not at all in password and banking apps. Off on TN-HUD's home, the lock and in full screen. Pref otOn.
 */
final class OverThread {
    private OverThread() { }
    private static View strip; private static Panel panel; private static final int WIDE = 14, TALL = 190;          // dp: what takes a finger; Android leaves an app at most 200 dp of an edge against its back swipe

    /** there or not, as things are now */
    static void sync(ShadeService s, boolean may) {
        boolean want = may && Prefs.of(s).getBoolean("otOn", true); if (!want) { drop(s, strip); strip = null; close(s); return; } if (strip != null) { strip.invalidate(); return; }
        final float dp = s.getResources().getDisplayMetrics().density; strip = new Edge(s, dp); WindowManager.LayoutParams lp = new WindowManager.LayoutParams(Math.round(WIDE * dp), Math.round(TALL * dp), ShadeService.TYPE_OVERLAY, WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN, PixelFormat.TRANSLUCENT);
        lp.gravity = Gravity.TOP | Gravity.END; lp.y = Math.round(s.getResources().getDisplayMetrics().heightPixels * 0.36f); ShadeService.coverBars(lp); try { s.wm.addView(strip, lp); } catch (Throwable t) { strip = null; Incidents.fail(s, "thread over apps", t); }
    }
    /** the service is gone, and its windows with it */
    static void gone() { strip = null; panel = null; }
    private static void drop(ShadeService s, View v) { if (v != null) try { s.wm.removeView(v); } catch (Throwable t) { Incidents.fail(s, "thread over apps", t); } }
    private static void close(ShadeService s) { Panel p = panel; panel = null; drop(s, p); }

    /** the hair at the edge */
    private static final class Edge extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG); private final float dp; private final ShadeService s; private float x0, y0; private boolean out;
        Edge(ShadeService s, float dp) { super(s); this.s = s; this.dp = dp; setContentDescription("The thread: what fits this screen, and your last apps"); }
        @Override protected void onDraw(Canvas c) { p.setStrokeWidth(1.2f * dp); float h = DayThread.hour(System.currentTimeMillis()); p.setShader(new android.graphics.LinearGradient(0, 0, 0, getHeight(), new int[]{0, HomeTimeline.withA(DayThread.hue(h), 0x90), HomeTimeline.withA(DayThread.hue(h + 3), 0x90), 0}, null, android.graphics.Shader.TileMode.CLAMP)); float x = getWidth() - 1.5f * dp; c.drawLine(x, 0, x, getHeight(), p); }
        @Override protected void onLayout(boolean ch, int l, int t, int r, int b) { super.onLayout(ch, l, t, r, b); if (android.os.Build.VERSION.SDK_INT >= 29) setSystemGestureExclusionRects(Collections.singletonList(new android.graphics.Rect(0, 0, r - l, b - t))); }
        @Override public boolean onTouchEvent(MotionEvent e) {
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN: x0 = e.getRawX(); y0 = e.getRawY(); out = false; return true;
                case MotionEvent.ACTION_MOVE: if (!out && x0 - e.getRawX() > 20 * dp) { out = true; pull(s, y0); } if (out && panel != null) panel.finger(e.getRawX(), e.getRawY(), 0); return true;
                case MotionEvent.ACTION_UP: if (out) { if (panel != null) panel.finger(e.getRawX(), e.getRawY(), 1); } else if (Math.hypot(e.getRawX() - x0, e.getRawY() - y0) < ViewConfiguration.get(s).getScaledTouchSlop()) pull(s, y0); return true;
                default: if (out && panel != null) panel.finger(-1, -1, 2); return true;
            }
        }
    }

    /** out it comes: the screen is read first, before anything stands over it */
    private static void pull(final ShadeService s, float y) {
        if (panel != null) return; if (strip != null) strip.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK); final Panel p = panel = new Panel(s, y); WindowManager.LayoutParams lp = new WindowManager.LayoutParams(WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT, ShadeService.TYPE_OVERLAY, WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS, PixelFormat.TRANSLUCENT);
        lp.gravity = Gravity.TOP | Gravity.START; ShadeService.coverBars(lp); final WindowManager.LayoutParams lp0 = lp;
        Bg.thread(new Runnable() { public void run() {
            String got = ShadeService.captureScreenText(); final String text = got != null && got.startsWith("App on screen: ") ? got : null, pkg = ShadeService.lastScreenPkg; final ArrayList<Row> apps = apps(s, pkg), things = text == null ? new ArrayList<Row>() : things(s, text.substring(text.indexOf('\n') + 1), pkg); final boolean shut = text == null && ShadeService.sensitivePkg(pkg);
            Ask.Main.H.post(new Runnable() { public void run() { if (panel != p) return; p.fill(things, apps, shut); lp0.flags &= ~WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE; try { s.wm.updateViewLayout(p, lp0); } catch (Throwable t) { Incidents.fail(s, "thread over apps", t); } p.requestFocus(); } });      // focus only now: with it the app's window would no longer be the one read
        } }, "tnhud-over").start();
        try { s.wm.addView(p, lp); } catch (Throwable t) { panel = null; Incidents.fail(s, "thread over apps", t); return; } App.backOn(p, new Runnable() { public void run() { close(s); } });
    }

    static final class Row { final String at, name, says; final int col; final Runnable does; Row(String at, String name, String says, int col, Runnable does) { this.at = at; this.name = name; this.says = says; this.col = col; this.does = does; } }
    private static Runnable go(final Context c, final Intent i) { return new Runnable() { public void run() { Options.go(c, i); } }; }

    /** what fits the screen, the likeliest first; blocking */
    static ArrayList<Row> things(final Context c, final String text, String pkg) {
        ArrayList<Row> L = new ArrayList<Row>(); final long now = System.currentTimeMillis();
        for (final Seen x : Seen.in(text, now)) {
            if (x.kind == Seen.CODE) L.add(new Row("copy", x.what, "the code", HomeData.GREEN, new Runnable() { public void run() { OtpHelper.copySensitive(c, x.what); } }));
            if (x.kind == Seen.TIME) { String clash = clash(HomeData.eventsOn(c, Said.start(x.at)), x.at, x.at + 3600000L); final String what = x.line.length() > 60 ? x.line.substring(0, 59) + "\u2026" : x.line; L.add(new Row(Day.hm(x.at), clash == null ? "free then" : "then: " + clash, "put it in the calendar, " + new java.text.SimpleDateFormat("EEE d MMM", java.util.Locale.UK).format(new java.util.Date(x.at)), clash == null ? HomeData.GREEN : HomeData.ORANGE, new Runnable() { public void run() { DayPlan.block(c, what, x.at, x.at + 3600000L); } })); }
            if (x.kind == Seen.PLACE) L.add(new Row("route", x.what, "the way there", HomeData.BLUE, go(c, new Intent(Intent.ACTION_VIEW, Uri.parse("google.navigation:q=" + Uri.encode(x.what))))));
            if (x.kind == Seen.PHONE) L.add(new Row("call", x.what, "the number", HomeData.CYAN, go(c, new Intent(Intent.ACTION_DIAL, Uri.parse("tel:" + Uri.encode(x.what))))));
            if (x.kind == Seen.LINK) L.add(new Row("open", x.what.replaceFirst("^https?://(www\\.)?", ""), "the link", HomeData.CYAN, go(c, new Intent(Intent.ACTION_VIEW, Uri.parse(x.what)))));
        }
        int n = 0; for (final String r : KbContext.smartReplies(c, Prefs.of(c), pkg)) { if (n++ == 2 || L.size() > 4) break; L.add(new Row("say", r, "written into the field, you send it", HomeData.VIOLET, new Runnable() { public void run() { Ask.Main.H.postDelayed(new Runnable() { public void run() { if (!ShadeService.write(r)) { Options.copy(c, r).run(); } } }, 250); } })); }
        if (L.size() < 5 && text.trim().length() > 40 && Ask.on(c)) L.add(new Row("ask", "about this screen", "", Metro.SUB, go(c, AskAct.open(c, "explain", text)))); if (L.size() < 5 && text.trim().length() > 40) L.add(new Row("copy", "all of its text", "", Metro.SUB, new Runnable() { public void run() { Options.copy(c, text).run(); } })); return L;
    }
    /** what is on in a stretch of the day, or null (pure) */
    static String clash(ArrayList<HomeData.Item> L, long a, long b) { for (HomeData.Item e : L) if (!e.allDay && e.kind == HomeData.EVENT && e.at < b && Math.max(e.end, e.at + 60000L) > a) return e.title; return null; }

    /** the apps used last, but for the one in front; blocking */
    private static ArrayList<Row> apps(final Context c, String front) {
        ArrayList<Row> L = new ArrayList<Row>(); final HashMap<String, long[]> m = AppUse.read(c); if (m == null) return L; ArrayList<String> P = new ArrayList<String>(m.keySet()); Collections.sort(P, new Comparator<String>() { public int compare(String a, String b) { return Long.compare(m.get(b)[1], m.get(a)[1]); } }); android.content.pm.PackageManager pm = c.getPackageManager();
        for (String p : P) {
            if (L.size() == 5) break; if (p.equals(front) || p.equals(c.getPackageName()) || m.get(p)[0] < 1000) continue; Intent i = pm.getLaunchIntentForPackage(p); if (i == null || i.hasCategory(Intent.CATEGORY_HOME)) continue;
            try { L.add(new Row("", pm.getApplicationLabel(pm.getApplicationInfo(p, 0)).toString(), "", MetroIcons.app(c, p), go(c, i))); } catch (android.content.pm.PackageManager.NameNotFoundException e) { continue; }
        }
        return L;
    }

    /** the thread, out: mirrored, at the right, its rows to the left of it */
    static final class Panel extends View {
        private final DayThread thread = new DayThread(); private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG); private final TextPaint tp = new TextPaint(Paint.ANTI_ALIAS_FLAG); private final Context s; private final float dp, sd, k, y0; private ArrayList<Row> up = new ArrayList<Row>(), down = new ArrayList<Row>(); private boolean read, shut, slid; private int pick = -1; private long at = Motion.now(), readAt; private float dx, dy;
        Panel(Context s, float y) { super(s); this.s = s; dp = s.getResources().getDisplayMetrics().density; sd = s.getResources().getDisplayMetrics().scaledDensity; k = Math.max(1, sd / dp); MetroShade.fonts(s); float h = s.getResources().getDisplayMetrics().heightPixels; y0 = Math.max(0.42f * h, Math.min(0.56f * h, y)); setFocusableInTouchMode(true); thread.tight = 1; }
        void fill(ArrayList<Row> up, ArrayList<Row> down, boolean shut) { this.up = up; this.down = down; this.shut = shut; read = true; readAt = Motion.now(); StringBuilder b = new StringBuilder(); for (Row r : up) b.append(r.at).append(' ').append(r.name).append(". "); for (Row r : down) b.append(r.name).append(". "); setContentDescription(b.toString()); invalidate(); }
        private static final int THING = 52, APP = 42;
        /** the middle of a row: things go up from the finger, apps down */
        private float mid(int i) { return i < up.size() ? y0 - (18 + (i + 0.5f) * THING * k) * dp : y0 + (18 + (i - up.size() + 0.5f) * APP * k) * dp; }
        private int at(float y) { for (int i = 0; i < up.size() + down.size(); i++) if (Math.abs(y - mid(i)) <= (i < up.size() ? THING : APP) / 2f * k * dp) return i; return -1; }
        private Row row(int i) { return i < up.size() ? up.get(i) : down.get(i - up.size()); }

        @Override protected void onDraw(Canvas c) {
            long now = Motion.now(); boolean fx = Motion.on(s); float q = fx ? Motion.out((now - at) / 220f) : 1, r = !read ? 0 : fx ? Motion.out((now - readAt) / 260f) : 1, W = getWidth(), X = W - 64 * dp, hour = DayThread.hour(System.currentTimeMillis()); c.drawColor(HomeTimeline.withA(0xFF000000, Math.round(0xEE * q)));
            DayThread.Marks m = new DayThread.Marks(); for (int a = 0; a < 2; a++) { ArrayList<Row> L = a == 0 ? up : down; if (L.isEmpty()) continue; DayThread.Tree t = new DayThread.Tree(y0, 0, 36 * dp, 56 * dp, a == 0 ? DayThread.ink(hour) : Metro.SUB); for (int i = 0; i < L.size(); i++) t.at.add(mid(a == 0 ? up.size() - 1 - i : up.size() + i)); t.from = t.at.get(0) - 34 * dp; t.to = t.at.get(t.at.size() - 1) + 30 * dp; t.grow = Math.max(0.01f, r); m.trees.add(t); }
            c.save(); c.scale(-1, 1, W / 2, 0); boolean more = thread.draw(c, p, 12 * dp, getHeight() * 0.06f, getHeight() * 0.94f, m, hour, Math.max(23, hour), fx, dp, now); c.restore();
            for (int i = 0; i < up.size() + down.size(); i++) {
                Row z = row(i); boolean on = i == pick, thing = i < up.size(); float y = mid(i); int al = Math.round(255 * r); tp.setTextAlign(Paint.Align.RIGHT); tp.setTypeface(on ? MetroShade.light : MetroShade.regular); tp.setTextSize((on ? 23 : 17) * sd); tp.setColor(HomeTimeline.withA(on ? DayThread.ink(hour) : Metro.TEXT, al)); float ny = z.says.isEmpty() ? y : y - 8 * k * dp; tp.setTextSize((on ? 21 : 17) * sd); String nm = cut(z.name, X - 84 * dp); c.drawText(nm, X, Metro.mid(tp, ny), tp); float nw = tp.measureText(nm);
                tp.setTypeface(MetroShade.regular); if (!z.at.isEmpty()) { tp.setTextSize(14 * sd); tp.setColor(HomeTimeline.withA(z.col, al)); c.drawText(z.at, X - nw - 12 * dp, Metro.mid(tp, ny), tp); } if (!z.says.isEmpty()) { tp.setTextSize(12 * sd); tp.setColor(HomeTimeline.withA(Metro.SUB, al)); c.drawText(cut(z.says, X - 20 * dp), X, Metro.mid(tp, y + 12 * k * dp), tp); }
            }
            if (read && up.isEmpty()) { tp.setTextAlign(Paint.Align.RIGHT); tp.setTypeface(MetroShade.regular); tp.setTextSize(13 * sd); tp.setColor(Metro.DIM); c.drawText(shut ? "this app's screen is never read" : "nothing here to act on", X, y0 - 40 * dp, tp); }
            if (q < 1 || r < 1 && read) postInvalidateOnAnimation(); else if (more) { if (thread.quiet) postInvalidateDelayed(28); else postInvalidateOnAnimation(); }
        }
        private String cut(String t, float room) { int n = tp.breakText(t, true, room, null); return n >= t.length() ? t : t.substring(0, Math.max(0, n - 1)).trim() + "\u2026"; }

        /** the finger that pulled it, still down: 0 moves, 1 lets go, 2 is taken away. Not along: it stays open */
        void finger(float x, float y, int what) {
            if (what == 0) { if (dy == 0) { dx = x; dy = y; } if (!slid && Math.abs(y - dy) > 26 * dp) slid = true; int i = slid && read ? at(y) : -1; if (i != pick) { pick = i; if (i >= 0) performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK); invalidate(); } return; }
            int i = pick; pick = -1; if (what == 1 && slid && i >= 0) run(i); else invalidate();
        }
        private void run(int i) { Row r = row(i); MetroFx.both(this, MetroFx.TICK); if (s instanceof ShadeService) close((ShadeService) s); r.does.run(); }
        @Override public boolean onTouchEvent(MotionEvent e) {
            if (e.getActionMasked() == MotionEvent.ACTION_DOWN || e.getActionMasked() == MotionEvent.ACTION_MOVE) { int i = at(e.getY()); if (i != pick) { pick = i; invalidate(); } return true; }
            int i = pick; pick = -1; invalidate(); if (e.getActionMasked() == MotionEvent.ACTION_UP) { if (i >= 0) run(i); else if (s instanceof ShadeService) close((ShadeService) s); } return true;
        }
        @Override public boolean onKeyUp(int code, KeyEvent e) { if (code == KeyEvent.KEYCODE_BACK && s instanceof ShadeService) { close((ShadeService) s); return true; } return super.onKeyUp(code, e); }
    }
}
