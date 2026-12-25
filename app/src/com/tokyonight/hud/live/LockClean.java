package com.tokyonight.hud.live;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;

import java.util.ArrayList;
import java.util.Locale;

/**
 * The clean lock (Settings, Lock screen: Clean lock, on by default), the clean home's sister (HomeClean), drawn for MetroLock:
 * the date and the views as words, the day as one ring that closes to a line, the time and what comes next, when nothing is near,
 * the facts that are out of the ordinary, what is still to come today as plain rows, and the terminal's rows that need you. While
 * the phone is doing something (a track, a timer, a route) MetroLock's own dial shows it. Nothing reaches the fingerprint sensor.
 */
final class LockClean {
    private LockClean() { }

    static boolean on(Context c) { return Prefs.of(c).getBoolean("lkClean", true); }

    static final Spring tall = new Spring(-1, 190, 21);             // 0 a line, 1 the ring; -1 not drawn yet
    static volatile long openUntil;
    static final float RING = 88, LINE = 52;

    /** what the areas a finger can touch do, gathered while drawing */
    static final class Taps {
        final ArrayList<RectF> r = new ArrayList<RectF>(); final ArrayList<Runnable> op = new ArrayList<Runnable>(); final ArrayList<Integer> kind = new ArrayList<Integer>(); final ArrayList<String> key = new ArrayList<String>();
        void add(RectF a, Runnable o, int k) { r.add(a); op.add(o); kind.add(k); key.add(""); }
    }

    static boolean near(ArrayList<HomeData.Item> all, long now) {
        int n = 0, m = 0; for (HomeData.Item e : all) { if (e.kind == HomeData.EVENT && !e.allDay) n++; if (e.kind == HomeData.LEAVE) m++; }
        long[] at = new long[n], end = new long[n], lv = new long[m]; n = m = 0;
        for (HomeData.Item e : all) { if (e.kind == HomeData.EVENT && !e.allDay) { at[n] = e.at; end[n++] = Math.max(e.end, e.at + 60000L); } if (e.kind == HomeData.LEAVE) lv[m++] = e.at; }
        return HomeClean.near(now, at, end, lv);
    }

    /** how many rows of the day fit: those that need you come first */
    static int room(float left, float row, int need, int have) { return Math.max(0, Math.min(have, (int) Math.floor((left - need * row) / row))); }

    /** returns its bottom, in the lock's units */
    static float draw(final MetroLock m, Canvas c, HudRenderer.Data d, float x, float wd, float top, long now) {
        final Context cx = m.ctx; Taps T = new Taps(); int view = m.lockViewNow(); boolean priv = Prefs.bool(cx, "lkPrivate", false), clock = Prefs.bool(cx, "lkHideClock", true);
        float limit = m.h / m.k * MetroLock.LOCK_BOTTOM - 6, y = top + 14, xr = x + wd;
        // the date, and the views as words
        m.text(c, MetroLock.datef("EEE d MMM").format(new java.util.Date(now)), x, y, 13, m.mono, MetroLock.TEXT, Paint.Align.LEFT, false);
        for (int i = HomeViews.NAMES.length - 1; i >= 0; i--) {
            String s = HomeViews.NAMES[i].toLowerCase(Locale.ROOT); m.p.setTypeface(m.mono); m.p.setTextSize(m.u(12)); float w = m.p.measureText(s) / m.k; final int by = i - view;
            m.text(c, s, xr, y, 12, m.mono, i == view ? Metro.ACCENT : MetroLock.DIM, Paint.Align.RIGHT, false);
            if (by != 0) T.add(new RectF(m.u(xr - w - 6), m.u(y - 20), m.u(xr + 6), m.u(y + 14)), new Runnable() { public void run() { MetroLock.stepView(cx, by); } }, MetroLock.H_NOW);
            xr -= w + 14;
        }
        y += 14;
        ArrayList<HomeData.Item> all = MetroLock.itemsC; int[] done = new int[1]; boolean fold = view == HomeViews.NOW || view == HomeViews.FOCUS;
        ArrayList<HomeData.Item> day = TimelinePlain.pick(all, now, fold, false, done);
        if (m.stageNow != null) {                                      // what the phone is doing has the dial
            m.bare = true; float b = m.dial(c, d, x, wd, y - 22, now, RING, ""); m.bare = false;
            for (int i = 0; i < MetroLock.homeR.length; i++) { T.r.add(MetroLock.homeR[i]); T.op.add(MetroLock.homeOpen[i]); T.kind.add(MetroLock.homeKind[i]); T.key.add(MetroLock.homeKeys[i]); }
            y = b;
        } else {
            long up = android.os.SystemClock.uptimeMillis(); MetroLock.ringScrub = null;
            float to = up < openUntil || near(all, now) ? 1 : 0;
            if (tall.v < 0 || !m.fx()) tall.set(to); else tall.to(to, up);
            if (!tall.still(to)) m.schedule(16); else if (up < openUntil) m.schedule(openUntil - up + 20);
            float v = Math.max(0, Math.min(1.05f, tall.v)), h = LINE + (2 * RING + 34 - LINE) * v;
            HomeData.Item next = null; for (HomeData.Item e : day) if (e.kind == HomeData.EVENT && !e.allDay && e.at > now) { next = e; break; }
            if (v < 0.5f) line(m, c, d, x, wd, y, now, next, 1 - 2 * v, priv, clock);
            float q = Math.max(0, Math.min(1, v * 1.8f - 0.8f)); if (q > 0) ring(m, c, d, x + wd / 2, y + h / 2, RING * (0.6f + 0.4f * v), all, now, q, priv, clock);
            final HomeData.Item join = MeetingGuard.imminent(all, now); final boolean closed = to == 0;
            T.add(new RectF(m.u(x), m.u(y), m.u(x + wd), m.u(y + h)), new Runnable() { public void run() { if (join != null) MeetingGuard.joinAndQuiet(cx, join); else openUntil = closed ? android.os.SystemClock.uptimeMillis() + 20000 : 0; MetroLock.kickNow(); } }, join != null ? MetroLock.H_OPEN : MetroLock.H_NOW);
            y += h;
        }
        // the facts
        y += 12; float fx = x; boolean any = false; ArrayList<String[]> F = new ArrayList<String[]>();
        String alarm = LockHome.preAlarmTag(d.alarmAt, now), mode = ModeEngine.active(cx), eta = LockHome.chargeEta(d.battery, d.charging, d.pwrW, d.fullInMs, now), trip = FlightRail.activeStrip(cx, d);
        if (!alarm.isEmpty()) F.add(new String[]{"", alarm.toLowerCase(Locale.ROOT), "" + HomeData.ORANGE});
        if (trip != null) F.add(new String[]{"", trip, "" + Metro.ACCENT});
        if (mode != null && !mode.isEmpty()) F.add(new String[]{"mode ", mode.toLowerCase(Locale.ROOT), "" + ModeEngine.colorOf(mode)});
        if (PrivacyShield.socialKilled(cx)) F.add(new String[]{"", "social apps off", "" + HomeData.RED});
        if (!eta.isEmpty()) F.add(new String[]{"", eta.toLowerCase(Locale.ROOT), "" + HomeData.GREEN});
        java.util.Set<String> pins = HomeMenu.set(Prefs.of(cx), "hmPin_" + view);
        for (HomeData.Row r : HomeClean.pick(MetroLock.rowsC, pins, true, false)) if (!(r.key.equals("cell") && !eta.isEmpty())) F.add(new String[]{r.label() + " ", HomeClean.brief(LockHome.maskRow(r.key, r.value, priv)), "" + HomeClean.colour(r)});
        for (String[] f : F) {
            m.p.setTypeface(m.mono); m.p.setTextSize(m.u(12)); float kw = m.p.measureText(f[0]) / m.k, vw = m.p.measureText(f[1]) / m.k;
            if (fx + kw + vw > x + wd) { if (any) break; f[1] = m.fit(f[1], 12, m.mono, wd - kw); }
            m.text(c, f[0], fx, y, 12, m.mono, MetroLock.DIM, Paint.Align.LEFT, false); m.text(c, f[1], fx + kw, y, 12, m.mono, Integer.parseInt(f[2]), Paint.Align.LEFT, false);
            fx += kw + vw + 14; any = true;
        }
        if (any) y += 24; else y += 4;
        // the day, with room kept for the rows that need you
        ArrayList<HomeData.Row> need = need(pins, HomeClean.MOST); final float row = 25; int fit = room(limit - y - 8, row, need.size(), day.size());
        for (int i = 0; i < fit; i++) {
            HomeData.Item e = day.get(i); boolean first = fold && i == TimelinePlain.opens(day, now), bad = e.due && e.kind == HomeData.EVENT; float q = m.wakeQ(120 + i * 45L, 260); int a = Math.round(255 * q); if (a == 0) continue;
            String w = TimelinePlain.when(e, now), t = priv && e.kind == HomeData.EVENT ? "busy" : e.title; m.p.setTypeface(m.mono); m.p.setTextSize(m.u(11)); float ww = m.p.measureText(w) / m.k;
            if (!e.allDay) m.text(c, m.hm(d, e.at), x, y + 6, 12, m.mono, HomeTimeline.withA(bad ? HomeData.RED : first ? Metro.ACCENT : e.kind == HomeData.LEAVE ? HomeData.ORANGE : MetroLock.DIM, a), Paint.Align.LEFT, false);
            boolean slim = HomeData.slim(e.kind); m.text(c, m.fit(t, slim ? 12 : 15, slim ? m.mono : m.regular, wd - 56 - ww - 10), x + 56, y + 6, slim ? 12 : 15, slim ? m.mono : m.regular, HomeTimeline.withA(slim ? MetroLock.SUB : MetroLock.TEXT, a), Paint.Align.LEFT, false);
            m.text(c, w, x + wd, y + 6, 11, m.mono, HomeTimeline.withA(MetroLock.DIM, a), Paint.Align.RIGHT, false);
            if (e.open != null) T.add(new RectF(m.u(x), m.u(y - 12), m.u(x + wd), m.u(y + 13)), e.open, MetroLock.H_OPEN);
            y += row;
        }
        // the rows that need you, drawn by the lock's terminal (it peeks, masks and pings)
        m.only = need(pins, Math.max(1, (int) ((limit - y) / 22)));
        float bottom = m.terminal(c, d, x, wd, y, Math.max(30, limit - y), false); m.only = null;
        for (int i = 0; i < MetroLock.homeR.length; i++) { T.r.add(MetroLock.homeR[i]); T.op.add(MetroLock.homeOpen[i]); T.kind.add(MetroLock.homeKind[i]); T.key.add(MetroLock.homeKeys[i]); }
        m.setHome(T.r, T.op, T.kind, T.key); m.schedule(60000 - now % 60000);
        return Math.max(bottom, y);
    }

    /** the rows for the lock: not what the dial shows already (the phone's doing) */
    static ArrayList<HomeData.Row> need(java.util.Set<String> pins, int most) {
        ArrayList<HomeData.Row> R = new ArrayList<HomeData.Row>();
        for (HomeData.Row r : HomeClean.pick(MetroLock.rowsC, pins, false, false)) if (!r.stage && !r.key.equals("log") && R.size() < most) R.add(r);
        return R;
    }

    private static void line(MetroLock m, Canvas c, HudRenderer.Data d, float x, float wd, float y, long now, HomeData.Item next, float al, boolean priv, boolean clock) {
        String s = next == null ? "nothing more today" : "next " + m.hm(d, next.at) + " " + (priv ? "busy" : next.title), t = m.hm(d, now); int a = Math.round(255 * al); float tw = 0;
        if (clock) { m.text(c, t, x, y + 40, 40, m.light, HomeTimeline.withA(MetroLock.TEXT, a), Paint.Align.LEFT, false); m.p.setTypeface(m.light); m.p.setTextSize(m.u(40)); tw = m.p.measureText(t) / m.k + 14; }
        m.text(c, m.fit(s, 12, m.mono, wd - tw), clock ? x + wd : x, y + 38, 12, m.mono, HomeTimeline.withA(MetroLock.DIM, a), clock ? Paint.Align.RIGHT : Paint.Align.LEFT, false);
    }

    private static void ring(MetroLock m, Canvas c, HudRenderer.Data d, float cx, float cy, float R, ArrayList<HomeData.Item> all, long now, float al, boolean priv, boolean clock) {
        Paint p = m.p; long a0 = HomeData.dayStart(); int a = Math.round(255 * al); float deg = 360f / 86400000f, sweep = 360 * m.wakeQ(0, 650);
        RectF r = new RectF(m.u(cx - R), m.u(cy - R), m.u(cx + R), m.u(cy + R));
        p.setStyle(Paint.Style.STROKE); p.setStrokeCap(Paint.Cap.BUTT); p.setStrokeWidth(m.u(2.4f)); p.setColor(HomeTimeline.withA(MetroLock.RULE, a)); c.drawOval(r, p);
        float n = (now - a0) * deg, night = 22 * 15; p.setColor(HomeTimeline.withA(MetroLock.LINE, a)); if (Math.min(night, sweep) > n) c.drawArc(r, n - 90, Math.min(night, sweep) - n, false, p);
        p.setStrokeWidth(m.u(6)); HomeData.Item on = null, next = null;
        for (HomeData.Item e : all) {
            if (e.kind != HomeData.EVENT || e.allDay || e.end <= now) continue;
            if (e.at <= now) { if (on == null) on = e; } else if (next == null) next = e;
            float s0 = Math.max(n, (e.at - a0) * deg), s1 = Math.min(Math.min(360, sweep), Math.max((e.end - a0) * deg, s0 + 3));
            p.setColor(HomeTimeline.withA(e.due ? HomeData.RED : e.col != 0 ? e.col : HomeData.ORANGE, a)); if (s1 > s0) c.drawArc(r, s0 - 90, s1 - s0, false, p);
        }
        double q = Math.toRadians(Math.min(n, sweep) - 90); p.setStyle(Paint.Style.FILL); p.setColor(HomeTimeline.withA(Metro.ACCENT, a)); c.drawCircle(m.u(cx + R * (float) Math.cos(q)), m.u(cy + R * (float) Math.sin(q)), m.u(5), p);
        boolean join = MeetingGuard.imminent(all, now) != null; HomeData.Item e = on != null ? on : next; String t = clock || e == null ? m.hm(d, now) : m.hm(d, e.at);
        m.text(c, t, cx, cy + 12, 46, m.light, HomeTimeline.withA(MetroLock.TEXT, a), Paint.Align.CENTER, false);
        String s = join ? "tap: join, quiet" : on != null ? "until " + m.hm(d, on.end) : next != null ? "next " + m.hm(d, next.at) : "nothing more today";
        m.text(c, s, cx, cy + 34, 12, m.mono, HomeTimeline.withA(join ? HomeData.GREEN : MetroLock.DIM, a), Paint.Align.CENTER, false);
        if (e != null) m.text(c, m.fit(priv ? "busy" : e.title, 12, m.mono, 2 * R - 56), cx, cy + 50, 12, m.mono, HomeTimeline.withA(MetroLock.SUB, a), Paint.Align.CENTER, false);
    }
}
