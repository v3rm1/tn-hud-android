package com.tokyonight.hud.live;

import android.content.Context;
import android.content.Intent;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.RectF;
import android.os.Handler;
import android.os.Looper;
import android.text.TextPaint;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.VelocityTracker;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.WindowManager;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;

/**
 * A home row carried over other apps as a small live chip: dragged out of the terminal's top, or from the row's hold menu. Two at
 * most. Drag or throw a chip and it lands on the nearer side, flick it upwards to be rid of it, tap it for the home with that row opened. The chips are windows of the
 * pull-down service, there only while an app is in front: not on the home, the lock screen, under the pull-down or over a video.
 * They read their row every 30 seconds, a timer's or a track's every second, and nothing while they are hidden.
 */
final class Carry {
    private Carry() { }

    static final int MOST = 2;
    /** the main thread, made when first needed (the pure parts run without one, in tests) */
    static final class Main { static final Handler H = new Handler(Looper.getMainLooper()); }
    static volatile boolean home;                                 // the home is in front (HudLauncher)
    private static final HashMap<String, Chip> chips = new HashMap<String, Chip>();   // on screen, by "view:key"

    /** what is carried, "view:key" each, oldest first */
    static ArrayList<String> list(String pref) {
        ArrayList<String> L = new ArrayList<String>();
        for (String x : (pref == null ? "" : pref).split("\n")) if (x.indexOf(':') > 0 && !L.contains(x)) L.add(x);
        return L;
    }

    /** one more carried; past MOST the oldest is let go */
    static ArrayList<String> with(ArrayList<String> L, String id) {
        ArrayList<String> R = new ArrayList<String>(L);
        R.remove(id); R.add(id);
        while (R.size() > MOST) R.remove(0);
        return R;
    }

    static boolean has(Context c, int view, String key) { return list(Prefs.str(c, "crKeys", "")).contains(view + ":" + key); }

    private static void save(Context c, ArrayList<String> L) { Prefs.of(c).edit().putString("crKeys", android.text.TextUtils.join("\n", L)).apply(); }

    static void add(Context c, int view, HomeData.Row r, int x, int y) { Prefs.of(c).edit().putString("crAt_" + view + ":" + r.key, x + "," + y).apply(); add(c, view, r); }

    static void add(Context c, int view, HomeData.Row r) {
        if (r.key.startsWith("sign-in-code")) { Metro.toast(c, "A sign-in code stays on the home"); return; }
        if (ShadeService.instance == null) { Metro.toast(c, "Needs the pull-down service (Settings \u203a Pull-down)"); return; }
        save(c, with(list(Prefs.str(c, "crKeys", "")), view + ":" + r.key));
        Metro.toast(c, r.label() + " comes along over your apps: flick it upwards when done");
        sync();
    }

    static void drop(Context c, String id) {
        ArrayList<String> L = list(Prefs.str(c, "crKeys", "")); L.remove(id); save(c, L);
        Prefs.of(c).edit().remove("crAt_" + id).apply();
        sync();
    }

    // ---------------------------------------------------------------------------------------------- the windows

    /** the chips put up, or taken down, for what is in front now */
    static void sync() {
        Main.H.removeCallbacks(SYNC); Main.H.post(SYNC);
    }

    private static final Runnable SYNC = new Runnable() { public void run() {
        ShadeService s = ShadeService.instance;
        if (s == null || s.wm == null) { OverThread.gone(); chips.clear(); Main.H.removeCallbacks(TICK); return; }
        ArrayList<String> want = list(Prefs.str(s, "crKeys", ""));
        android.app.KeyguardManager km = (android.app.KeyguardManager) s.getSystemService(Context.KEYGUARD_SERVICE);
        android.os.PowerManager pm = (android.os.PowerManager) s.getSystemService(Context.POWER_SERVICE);
        boolean may = !(home || s.fullscreen || ShadeService.panelUp || s.win != null || km != null && km.isKeyguardLocked() || pm != null && !pm.isInteractive());
        if (!may) want.clear(); OverThread.sync(s, may, !may && !home, home);              // the thread at the edge of the app keeps the same rules
        for (Iterator<Chip> i = chips.values().iterator(); i.hasNext(); ) {
            Chip x = i.next();
            if (want.contains(x.id)) continue;
            i.remove();
            try { s.wm.removeView(x); } catch (IllegalArgumentException e) { Incidents.fail(s, "carried row", e); }
        }
        int n = 0;
        for (String id : want) {
            if (!chips.containsKey(id)) {
                Chip x = new Chip(s, id, n);
                try { s.wm.addView(x, x.lp); chips.put(id, x); } catch (RuntimeException e) { Incidents.fail(s, "carried row", e); }
            }
            n++;
        }
        Main.H.removeCallbacks(TICK);
        if (!chips.isEmpty()) Main.H.post(TICK);
    } };

    private static volatile boolean reading;

    private static final Runnable TICK = new Runnable() { public void run() {
        final ShadeService s = ShadeService.instance;
        if (s == null || chips.isEmpty()) return;
        boolean quick = false;
        for (Chip x : chips.values()) quick |= x.row != null && x.row.stage;
        Main.H.postDelayed(this, quick ? 1000 : 30000);
        if (reading) return;
        reading = true;
        final ArrayList<String> ids = new ArrayList<String>(chips.keySet()); final boolean stage = quick;
        Bg.run(new Runnable() { public void run() {
            final HashMap<String, HomeData.Row> got = new HashMap<String, HomeData.Row>();
            try {
                HashMap<Integer, ArrayList<HomeData.Row>> by = new HashMap<Integer, ArrayList<HomeData.Row>>();
                for (String id : ids) {
                    int cut = id.indexOf(':'), v = Integer.parseInt(id.substring(0, cut)); String key = id.substring(cut + 1);
                    HomeData.Row r = find(Stage.rows(s, HudBus.data), key);    // what the phone is doing: cheap, each second
                    if (r != null) r.stage = true;
                    else if (!stage || System.currentTimeMillis() - fullAt > 30000L) {
                        if (!by.containsKey(v)) by.put(v, HomeViews.rows(s, MetroStart.self, HudBus.data, v));
                        r = find(by.get(v), key);
                    } else continue;
                    got.put(id, r);
                }
                if (!by.isEmpty()) fullAt = System.currentTimeMillis();
            } catch (Throwable e) { Incidents.fail(s, "carried row", e); } finally { reading = false; }
            Main.H.post(new Runnable() {
                public void run() {
                    for (java.util.Map.Entry<String, HomeData.Row> e : got.entrySet()) {
                        Chip x = chips.get(e.getKey());
                        if (x != null) x.show(e.getValue());
                    }
                }
            });
        } });
    } };
    private static volatile long fullAt;

    static HomeData.Row find(ArrayList<HomeData.Row> R, String key) { for (HomeData.Row r : R) if (r.key.equals(key)) return r; return null; }

    /** a chip's words: the note at the right when it is the live part (a countdown), with the value before it */
    static String words(String value, String right) {
        String v = value.length() > 22 ? value.substring(0, 21) + "\u2026" : value;
        return right.isEmpty() ? v : v.isEmpty() ? right : v + " \u00b7 " + right;
    }

    /** flicked up and away: fast enough (dp a second) to mean it, and more up than across; thrown any other way a chip lands on a side */
    static boolean flick(float vx, float vy) { return vy < -1300 && -vy > Math.abs(vx); }

    // ---------------------------------------------------------------------------------------------- a chip

    static final class Chip extends View {
        final ShadeService s; final String id; final float dp, sd; final WindowManager.LayoutParams lp;
        final TextPaint tp = new TextPaint(Paint.ANTI_ALIAS_FLAG); final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        final Path path = new Path(); final RectF r = new RectF();
        HomeData.Row row; boolean gone; float dx, dy, x0, y0; boolean moved; VelocityTracker vt;

        Chip(ShadeService s, String id, int n) {
            super(s); this.s = s; this.id = id;
            dp = s.getResources().getDisplayMetrics().density; sd = s.getResources().getDisplayMetrics().scaledDensity;
            tp.setTypeface(MetroShade.mono(s)); tp.setTextSize(13 * sd);
            lp = new WindowManager.LayoutParams(WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT, ShadeService.TYPE_OVERLAY,
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN, PixelFormat.TRANSLUCENT);
            lp.gravity = Gravity.TOP | Gravity.START;
            String[] at = Prefs.str(s, "crAt_" + id, "").split(",");
            lp.x = at.length == 2 ? Integer.parseInt(at[0]) : Math.round(12 * dp);
            lp.y = at.length == 2 ? Integer.parseInt(at[1]) : Math.round((88 + 52 * n) * dp);
            setContentDescription("carried row");
        }

        String label() { return row != null ? row.label() : id.substring(id.indexOf(':') + 1); }
        String words() { return row == null ? "\u2026" : Carry.words(row.value, row.right); }

        void show(HomeData.Row now) {
            gone = now == null;                                    // the row has nothing to say any more: its last words, dimmed
            if (now != null) { String was = words(); row = now; if (!was.equals(words())) requestLayout(); }
            setContentDescription(label() + ", " + words() + ", carried from the home");
            invalidate();
        }

        @Override protected void onMeasure(int w, int h) {
            float max = s.getResources().getDisplayMetrics().widthPixels - 24 * dp;
            setMeasuredDimension(Math.round(Math.min(max, 28 * dp + tp.measureText(label() + "  " + words()))), Math.round(Math.max(44 * dp, 30 * sd)));
        }

        @Override protected void onDraw(Canvas c) {
            float t = 4 * dp, b = getHeight() - 4 * dp;             // the frame is 36 dp of the 44 a finger gets
            int col = gone ? Metro.DIM : row != null && row.alert ? HomeData.RED : Metro.ACCENT;
            r.set(dp, t, getWidth() - dp, b); Metro.cutRect(path, r, 8 * dp);
            p.setStyle(Paint.Style.FILL); p.setColor(0xF2000000); c.drawPath(path, p);
            p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(Math.max(1f, dp)); p.setColor(col); c.drawPath(path, p);
            float x = 14 * dp, base = Metro.mid(tp, (t + b) / 2);
            tp.setColor(Metro.DIM); c.drawText(Calm.say(label()), x, base, tp); x += tp.measureText(label() + "  ");
            tp.setColor(gone ? Metro.DIM : row == null || row.col == 0 ? Metro.TEXT : Metro.role(row.col));
            c.drawText(Calm.say(Metro.shrink(tp, words(), getWidth() - x - 14 * dp)), x, base, tp);
        }

        @Override public boolean onTouchEvent(MotionEvent e) {
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    moving = null; x0 = e.getRawX(); y0 = e.getRawY(); dx = lp.x - x0; dy = lp.y - y0; moved = false; vt = VelocityTracker.obtain(); break;
                case MotionEvent.ACTION_MOVE:
                    if (!moved && Math.hypot(e.getRawX() - x0, e.getRawY() - y0) < ViewConfiguration.get(s).getScaledTouchSlop()) return true;
                    moved = true;
                    lp.x = Math.round(e.getRawX() + dx); lp.y = Math.round(e.getRawY() + dy); place();
                    break;
                case MotionEvent.ACTION_UP: {
                    MotionEvent v = raw(e); vt.addMovement(v); v.recycle(); vt.computeCurrentVelocity(1000);
                    float vx = vt.getXVelocity() / dp, vy = vt.getYVelocity() / dp; vt.recycle(); vt = null;
                    if (!moved) { performClick(); return true; }
                    if (flick(vx, vy)) { performHapticFeedback(android.view.HapticFeedbackConstants.CONTEXT_CLICK); drop(s, id); return true; }
                    land(vx * dp, vy * dp);
                    return true;
                }
                case MotionEvent.ACTION_CANCEL: if (vt != null) { vt.recycle(); vt = null; } return true;
                default: return true;
            }
            MotionEvent v = raw(e); vt.addMovement(v); v.recycle();   // the window moves with the finger: its speed is the screen's, not the view's
            return true;
        }

        /** to the nearer side for the way it was thrown, with a bump, and kept there */
        private void land(float v0, float w0) {
            final android.util.DisplayMetrics m = s.getResources().getDisplayMetrics(); final float edge = HeldRow.EDGE * dp;
            final float to = HeldRow.side(lp.x + getWidth() / 2f, v0, m.widthPixels) ? m.widthPixels - getWidth() - edge : edge;
            final float[] v = {v0, w0, lp.x, lp.y}; final long[] at = {Motion.now(), Motion.now()}; final boolean[] bump = {false};
            final Runnable step = new Runnable() { public void run() {
                long now = Motion.now(); float dt = Math.min(0.034f, (now - at[0]) / 1000f); at[0] = now;
                boolean end = !Motion.on(s) || now - at[1] > 700;
                v[0] += ((to - v[2]) * 210 - v[0] * 19) * dt; v[2] += v[0] * dt; v[1] -= v[1] * 5 * dt; v[3] += v[1] * dt;
                if (end) v[2] = to;
                v[3] = Math.max(28 * dp, Math.min(m.heightPixels - getHeight() - 48 * dp, v[3]));
                lp.x = Math.round(v[2]); lp.y = Math.round(v[3]);
                if (!isAttachedToWindow()) return;
                place();
                if (!bump[0] && (end || Math.abs(v[2] - to) < 4 * dp)) { bump[0] = true; performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK); MetroFx.knock(s); }
                if (!end && moving == this) postOnAnimation(this);
                else if (moving == this) { moving = null; Prefs.of(s).edit().putString("crAt_" + id, lp.x + "," + lp.y).apply(); }
            } };
            moving = step; postOnAnimation(step);
        }
        private Runnable moving;                                       // the landing under way; a finger on the chip stops it

        private MotionEvent raw(MotionEvent e) { return MotionEvent.obtain(e.getDownTime(), e.getEventTime(), e.getAction(), e.getRawX(), e.getRawY(), 0); }

        private void place() { try { s.wm.updateViewLayout(this, lp); } catch (IllegalArgumentException e) { Incidents.fail(s, "carried row", e); } }

        /** the home, with the row opened there */
        @Override public boolean performClick() {
            super.performClick();
            MetroFx.both(this, MetroFx.TICK);
            final HomeData.Row r = row;
            s.startActivity(new Intent(s, HudLauncher.class).setAction(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            if (r != null && r.open != null && !gone) Main.H.postDelayed(new Runnable() { public void run() { if (home) r.open.run(); } }, 450);
            return true;
        }
    }
}
