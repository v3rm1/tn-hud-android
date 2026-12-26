package com.tokyonight.hud.live;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;

import java.util.ArrayList;
import java.util.Locale;

/**
 * What the lock shows, the home's sister, drawn for MetroLock beside the same thread (DayThread): the date and the views as words,
 * the time, what is happening (NowBlocks), the facts that are out of the ordinary, what is still to come today, and the figures that
 * need you. Nothing reaches the fingerprint sensor.
 */
final class LockClean {
    private LockClean() { }

    static final float CLOCK = 60, ROOM = 28; private static NowBlocks blocks; private static DayThread thread; private static Paint P;

    /** what the areas a finger can touch do, gathered while drawing */
    static final class Taps {
        final ArrayList<RectF> r = new ArrayList<RectF>(); final ArrayList<Runnable> op = new ArrayList<Runnable>(); final ArrayList<Integer> kind = new ArrayList<Integer>(); final ArrayList<String> key = new ArrayList<String>();
        void add(RectF a, Runnable o, int k) { r.add(a); op.add(o); kind.add(k); key.add(""); }
    }

    /** how many rows of the day fit: those that need you come first */
    static int room(float left, float row, int need, int have) { return Math.max(0, Math.min(have, (int) Math.floor((left - need * row) / row))); }

    /** returns its bottom, in the lock's units */
    static float draw(final MetroLock m, Canvas c, HudRenderer.Data d, float x0, float wd0, float top, long now) {
        final float x = x0 + ROOM, wd = wd0 - ROOM; DayThread.Marks marks = new DayThread.Marks();
        final Context cx = m.ctx; Taps T = new Taps(); int view = m.lockViewNow(); boolean priv = Prefs.bool(cx, "lkPrivate", false);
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
        ArrayList<HomeData.Item> all = MetroLock.itemsC; int[] done = new int[1]; boolean fold = view != HomeViews.WORLD;
        ArrayList<HomeData.Item> day = TimelinePlain.pick(all, now, fold, false, view == HomeViews.OPS, done);
        m.text(c, m.hm(d, now), x, y + 46, 50, m.light, MetroLock.TEXT, Paint.Align.LEFT, false);
        final HomeData.Item join = MeetingGuard.imminent(all, now);
        if (join != null) { m.text(c, "join, quiet", x + wd, y + 44, 14, m.mono, HomeData.GREEN, Paint.Align.RIGHT, false); T.add(new RectF(m.u(x + wd - 110), m.u(y), m.u(x + wd), m.u(y + CLOCK)), new Runnable() { public void run() { MeetingGuard.joinAndQuiet(cx, join); } }, MetroLock.H_OPEN); }
        y += CLOCK;
        // what is happening
        if (blocks == null) { blocks = new NowBlocks(); thread = new DayThread(); P = new Paint(Paint.ANTI_ALIAS_FLAG); } float un = m.u(1); long t = Motion.now();
        blocks.set(NowPick.all(cx, null, d, now, TimelinePlain.untilNext(all, now), true), t); if (MetroLock.scrubF >= 0) for (NowPick.Subject q : blocks.all) if (q.seek) { q.level = MetroLock.scrubF; q.big = Stage.mmss((long) (q.level * Link.mDur)); }
        if (!blocks.all.isEmpty()) {
            c.save(); c.translate(m.u(x), m.u(y)); if (blocks.draw(c, m.u(wd), un, un, m.fx(), t)) m.schedule(16); c.restore(); blocks.beside(marks, m.u(y), un, DayThread.hour(now));
            for (Object[] o : blocks.hits) { RectF r = new RectF((RectF) o[0]); r.offset(m.u(x), m.u(y)); T.add(r, (Runnable) o[1], (Boolean) o[2] ? MetroLock.H_OPEN : MetroLock.H_NOW); }
            if (blocks.track != null && Link.mDur > 0) { RectF r = new RectF(blocks.track); r.offset(m.u(x), m.u(y)); MetroLock.track = r; } else MetroLock.track = null;
            y += blocks.height(un) / m.k;
        } else MetroLock.track = null;
        java.util.HashSet<String> told = NowPick.told(blocks.all);
        // the facts
        y += 12; float fx = x; boolean any = false; ArrayList<String[]> F = new ArrayList<String[]>();
        String alarm = LockHome.preAlarmTag(d.alarmAt, now), mode = ModeEngine.active(cx), eta = LockHome.chargeEta(d.battery, d.charging, d.pwrW, d.fullInMs, now), trip = FlightRail.activeStrip(cx, d);
        if (!alarm.isEmpty()) F.add(new String[]{"", alarm.toLowerCase(Locale.ROOT), "" + HomeData.ORANGE});
        if (trip != null) F.add(new String[]{"", trip, "" + Metro.ACCENT});
        if (mode != null && !mode.isEmpty()) F.add(new String[]{"mode ", mode.toLowerCase(Locale.ROOT), "" + ModeEngine.colorOf(mode)});
        if (PrivacyShield.socialKilled(cx)) F.add(new String[]{"", "social apps off", "" + HomeData.RED});
        if (!eta.isEmpty()) F.add(new String[]{"", eta.toLowerCase(Locale.ROOT), "" + HomeData.GREEN});
        java.util.Set<String> pins = HomeMenu.set(Prefs.of(cx), "hmPin_" + view);
        for (HomeData.Row r : HomeClean.pick(MetroLock.rowsC, pins, true, false)) if (!told.contains(r.key) && !(r.key.equals("cell") && !eta.isEmpty())) F.add(new String[]{r.label() + " ", HomeClean.brief(LockHome.maskRow(r.key, r.value, priv)), "" + HomeClean.colour(r)});
        for (String[] f : F) {
            m.p.setTypeface(m.mono); m.p.setTextSize(m.u(12)); float kw = m.p.measureText(f[0]) / m.k, vw = m.p.measureText(f[1]) / m.k;
            if (fx + kw + vw > x + wd) { if (any) break; f[1] = m.fit(f[1], 12, m.mono, wd - kw); }
            m.text(c, f[0], fx, y, 12, m.mono, MetroLock.DIM, Paint.Align.LEFT, false); m.text(c, f[1], fx + kw, y, 12, m.mono, Integer.parseInt(f[2]), Paint.Align.LEFT, false);
            fx += kw + vw + 14; any = true;
        }
        if (any) y += 24; else y += 4;
        // the day, with room kept for the rows that need you
        ArrayList<HomeData.Row> need = need(pins, HomeClean.MOST, told); final float row = 25; int fit = room(limit - y - 8, row, need.size(), day.size());
        for (int i = 0; i < fit; i++) {
            HomeData.Item e = day.get(i); boolean first = fold && i == TimelinePlain.opens(day, now), bad = e.due && e.kind == HomeData.EVENT; float q = m.wakeQ(120 + i * 45L, 260); int a = Math.round(255 * q); if (a == 0) continue;
            String w = TimelinePlain.when(e, now), t0 = priv && e.kind == HomeData.EVENT ? "busy" : e.title; m.p.setTypeface(m.mono); m.p.setTextSize(m.u(11)); float ww = m.p.measureText(w) / m.k;
            boolean slim = HomeData.slim(e.kind); String at = e.allDay ? "" : m.hm(d, e.at); float sz = first ? 19 : slim ? 13 : 15, aw = at.isEmpty() ? 0 : 44; String nm = m.fit(t0, sz, first ? m.light : m.regular, wd - aw - ww - 18); m.p.setTypeface(first ? m.light : m.regular); m.p.setTextSize(m.u(sz)); float nw = m.p.measureText(nm) / m.k;
            m.text(c, nm, x, y + 6, sz, first ? m.light : m.regular, HomeTimeline.withA(slim ? MetroLock.SUB : MetroLock.TEXT, a), Paint.Align.LEFT, false);
            m.text(c, at, x + nw + 9, y + 6, 13, m.mono, HomeTimeline.withA(bad ? HomeData.RED : first ? Metro.ACCENT : e.kind == HomeData.LEAVE ? HomeData.ORANGE : MetroLock.SUB, a), Paint.Align.LEFT, false);
            m.text(c, w, x + wd, y + 6, 11, m.mono, HomeTimeline.withA(MetroLock.DIM, a), Paint.Align.RIGHT, false);
            marks.add(m.u(y - 14), m.u(y + 14), first ? DayThread.pull(TimelinePlain.untilNext(all, now)) : 0, e.allDay ? -1 : DayThread.hour(e.at));
            if (e.open != null) T.add(new RectF(m.u(x), m.u(y - 12), m.u(x + wd), m.u(y + 13)), e.open, MetroLock.H_OPEN);
            y += row;
        }
        // the figures that need you (MetroLock.rows peeks, masks and pings)
        m.only = need(pins, Math.max(1, (int) ((limit - y) / 22)), told);
        float bottom = m.rows(c, d, x, wd, y, Math.max(30, limit - y));
        for (int i = 0; i < MetroLock.homeR.length; i++) { T.r.add(MetroLock.homeR[i]); T.op.add(MetroLock.homeOpen[i]); T.kind.add(MetroLock.homeKind[i]); T.key.add(MetroLock.homeKeys[i]); }
        if (m.wakeQ(0, 600) < 1) { thread.lives = 12000; thread.wake(); }
        if (thread.draw(c, P, m.u(x0 + 6), m.u(top - 6), m.u(top - 6 + (Math.max(bottom, y) - top + 6) * m.wakeQ(0, 600)), marks, DayThread.hour(now), 23, m.fx(), un, t)) m.schedule(thread.quiet ? 50 : 16);
        m.setHome(T.r, T.op, T.kind, T.key); m.schedule(60000 - now % 60000);
        return Math.max(bottom, y);
    }

    /** the rows for the lock: not what is said on top already */
    static ArrayList<HomeData.Row> need(java.util.Set<String> pins, int most, java.util.Set<String> told) {
        ArrayList<HomeData.Row> R = new ArrayList<HomeData.Row>();
        for (HomeData.Row r : HomeClean.pick(MetroLock.rowsC, pins, false, false)) if (!r.stage && !told.contains(r.key) && !r.key.equals("log") && R.size() < most) R.add(r);
        return R;
    }
}
