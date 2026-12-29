package com.tokyonight.hud.live;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;

import java.util.ArrayList;
import java.util.Locale;

/**
 * What the lock shows, drawn for MetroLock: the date and the views as words, the ring of the day with the time in it (DayRing), a line of
 * facts out of the ordinary, what plays, and below it the terminal: all the view's figures that fit. Nothing reaches the fingerprint sensor.
 */
final class LockClean {
    private LockClean() { }

    static final float RAD = 87, ROW = 22; private static final long LIVES = 12000; private static DayRing ring; private static Paint P; private static long woke;

    /** what the areas a finger can touch do, gathered while drawing */
    static final class Taps {
        final ArrayList<RectF> r = new ArrayList<RectF>();
        final ArrayList<Runnable> op = new ArrayList<Runnable>();
        final ArrayList<Integer> kind = new ArrayList<Integer>();
        final ArrayList<String> key = new ArrayList<String>();
        void add(RectF a, Runnable o, int k) { r.add(a); op.add(o); kind.add(k); key.add(""); }
    }


    /** returns its bottom, in the lock's units */
    static float draw(final MetroLock m, Canvas c, HudRenderer.Data d, float x0, float wd0, float top, long now) {
        final float x = x0, wd = wd0;
        final Context cx = m.ctx; Taps T = new Taps(); int view = m.lockViewNow(); boolean priv = Prefs.bool(cx, "lkPrivate", false);
        float limit = m.h / m.k * MetroLock.LOCK_BOTTOM - 6, y = top + 14, xr = x + wd;
        // the date, and the views as words
        m.text(c, MetroLock.datef("EEE d MMM").format(new java.util.Date(now)), x, y, 13, m.mono, MetroLock.TEXT, Paint.Align.LEFT, false);
        if (Prefs.bool(cx, "lkMoon", true)) { String day = MetroLock.datef("EEE d MMM").format(new java.util.Date(now)); m.p.setTypeface(m.mono); m.p.setTextSize(m.u(13)); Moon.draw(c, m.p, d, m.u(x + 18) + m.p.measureText(day), m.u(y - 4.6f), m.u(6.4f), MetroLock.TEXT); }
        for (int i = HomeViews.NAMES.length - 1; i >= 0; i--) {
            String s = HomeViews.NAMES[i].toLowerCase(Locale.ROOT); m.p.setTypeface(m.mono); m.p.setTextSize(m.u(12)); float w = m.p.measureText(s) / m.k; final int by = i - view;
            m.text(c, s, xr, y, 12, m.mono, i == view ? Metro.ACCENT : MetroLock.DIM, Paint.Align.RIGHT, false);
            if (by != 0) T.add(new RectF(m.u(xr - w - 6), m.u(y - 20), m.u(xr + 6), m.u(y + 14)), new Runnable() { public void run() { MetroLock.stepView(cx, by); } }, MetroLock.H_NOW);
            xr -= w + 14;
        }
        // the ring, the time in it and the view's line
        if (ring == null) { ring = new DayRing(); P = new Paint(Paint.ANTI_ALIAS_FLAG); }
        ArrayList<HomeData.Item> all = MetroLock.itemsC, day = HomeData.events(cx); float un = m.u(1), mx = x + wd / 2, my = y + 18 + RAD; long t = Motion.now(); if (m.wakeQ(0, 600) < 1) woke = t;
        ring.at(m.u(mx), m.u(my), m.u(RAD), un, HomeData.dayStart(), 86400000L, 180);
        ring.day(c, P, day, now, 360 * m.wakeQ(0, 700));
        try {
            for (HomeData.Item e : Live.items(cx, null)) ring.mark(c, P, e.at, 7, e.col, 2.4f, 360);
        } catch (Throwable er) {
            Incidents.fail(cx, "live", er);
        }
        float alive = m.fx() ? Math.max(0, Math.min(1, 1 - (t - woke - LIVES) / 2000f)) : 0;
        if (alive > 0) { float g = DayThread.glow(t, false, true); if (g >= 0) ring.light(c, P, now, g, alive); m.schedule(g >= 0 ? 33 : 150); }
        m.text(c, m.hm(d, now), mx, my + 12, 45, Look.clock(cx), DayThread.ink(DayThread.hour(now)), Paint.Align.CENTER, false);
        final HomeData.Item join = MeetingGuard.imminent(day, now); final HomeData.Item next = next(day, now);
        String line = join != null ? "join, quiet" : view == HomeViews.WORLD ? world(d) : next == null ? "nothing next" : (priv ? "busy" : next.title) + (next.at > now ? " in " + Depart.span((next.at - now + 59999L) / 60000L) : " until " + Day.hm(next.end));
        m.text(c, m.fit(line, 12, m.mono, RAD * 1.6f), mx, my + 35, 12, m.mono, join != null ? HomeData.GREEN : MetroLock.SUB, Paint.Align.CENTER, false);
        Runnable op = join != null ? new Runnable() { public void run() { MeetingGuard.joinAndQuiet(cx, join); } } : view == HomeViews.WORLD || next == null ? null : next.open;
        if (op != null) T.add(new RectF(m.u(mx - RAD * 0.75f), m.u(my - RAD * 0.6f), m.u(mx + RAD * 0.75f), m.u(my + RAD * 0.6f)), op, MetroLock.H_OPEN);
        y = my + RAD + 14;
        // the facts
        y += 14; float fx = x; boolean any = false; ArrayList<String[]> F = new ArrayList<String[]>();
        String alarm = LockHome.preAlarmTag(d.alarmAt, now), mode = ModeEngine.active(cx), eta = LockHome.chargeEta(d.battery, d.charging, d.pwrW, d.fullInMs, now), trip = FlightRail.activeStrip(cx, d);
        if (!alarm.isEmpty()) F.add(new String[]{"", alarm.toLowerCase(Locale.ROOT), "" + HomeData.ORANGE});
        if (trip != null) F.add(new String[]{"", trip, "" + Metro.ACCENT});
        if (mode != null && !mode.isEmpty()) F.add(new String[]{"mode ", mode.toLowerCase(Locale.ROOT), "" + ModeEngine.colorOf(mode)});
        if (PrivacyShield.socialKilled(cx)) F.add(new String[]{"", "social apps off", "" + HomeData.RED});
        if (!eta.isEmpty()) F.add(new String[]{"", eta.toLowerCase(Locale.ROOT), "" + HomeData.GREEN});
        for (String[] f : F) {
            m.p.setTypeface(m.mono); m.p.setTextSize(m.u(12)); float kw = m.p.measureText(f[0]) / m.k, vw = m.p.measureText(f[1]) / m.k;
            if (fx + kw + vw > x + wd) { if (any) break; f[1] = m.fit(f[1], 12, m.mono, wd - kw); }
            m.text(c, f[0], fx, y, 12, m.mono, MetroLock.DIM, Paint.Align.LEFT, false); m.text(c, f[1], fx + kw, y, 12, m.mono, Integer.parseInt(f[2]), Paint.Align.LEFT, false);
            fx += kw + vw + 14; any = true;
        }
        if (any) y += 12; else y -= 8;
        y = plays(m, c, T, x, wd, y, un);
        // the terminal (MetroLock.rows peeks, masks and pings), what needs you first
        m.only = lead(terminal(MetroLock.rowsC, Math.max(1, (int) ((limit - y) / ROW))), MetroLock.leadKey);
        float bottom = m.rows(c, d, x, wd, y, Math.max(30, limit - y));
        for (int i = 0; i < MetroLock.homeR.length; i++) { T.r.add(MetroLock.homeR[i]); T.op.add(MetroLock.homeOpen[i]); T.kind.add(MetroLock.homeKind[i]); T.key.add(MetroLock.homeKeys[i]); }
        m.setHome(T.r, T.op, T.kind, T.key); m.schedule(60000 - now % 60000);
        return Math.max(bottom, y);
    }

    /** what plays: its name, its words, and its line to seek along */
    private static float plays(final MetroLock m, Canvas c, Taps T, float x, float wd, float y, float un) {
        final Context cx = m.ctx; MetroLock.track = null; if (Link.mState == 3) Stage.playedAt = System.currentTimeMillis();
        if (!Link.mediaActive() || Link.mTitle == null || Link.mTitle.isEmpty() || System.currentTimeMillis() - Stage.playedAt > 600000L) return y;
        float at = Link.mDur <= 0 ? 0 : MetroLock.scrubF >= 0 ? MetroLock.scrubF : Math.max(0, Math.min(1, Stage.position() / (float) Link.mDur)), right = x + wd, base = y + 16;
        String[] w = {"next", Link.mState == 3 ? "pause" : "play", "back"}, cmd = {"next", "toggle", "prev"};
        for (int i = 0; i < 3; i++) {
            m.p.setTypeface(m.mono);
            m.p.setTextSize(m.u(13));
            float ww = m.p.measureText(w[i]) / m.k;
            m.text(c, w[i], right, base, 13, m.mono, i == 1 ? Stage.trackCol(cx) : MetroLock.SUB, Paint.Align.RIGHT, false);
            T.add(new RectF(m.u(right - ww - 7), m.u(base - 20), m.u(right + 7), m.u(base + 6)), Stage.media(cx, cmd[i]), MetroLock.H_NOW); right -= ww + 15;
        }
        m.text(c, m.fit(MetroLock.scrubF >= 0 ? Stage.mmss((long) (at * Link.mDur)) + " of " + Stage.mmss(Link.mDur) : Link.mTitle, 15, m.regular, right - x - 6), x, base, 15, m.regular, MetroLock.TEXT, Paint.Align.LEFT, false);
        if (Link.mDur > 0) {
            float ly = m.u(base + 17); byte[] wave = SongWave.now(cx); int col = Stage.trackCol(cx);
            if (wave != null) SongWave.draw(c, P, wave, m.u(x), ly, m.u(wd), 18 * un, at, col, un);
            else {
                P.setShader(null);
                P.setStyle(Paint.Style.STROKE);
                P.setStrokeWidth(2 * un);
                P.setColor(Metro.LINE);
                c.drawLine(m.u(x), ly, m.u(x + wd), ly, P);
                P.setColor(col);
                c.drawLine(m.u(x), ly, m.u(x + wd * at), ly, P);
            }
            MetroLock.track = new RectF(m.u(x), m.u(base + 6), m.u(x + wd), m.u(base + 30)); if (Link.mState == 3) m.schedule(1000);
        }
        return base + 31;
    }

    private static String world(HudRenderer.Data d) {
        String w = HudRenderer.wmo(d.wxCode);
        return Float.isNaN(d.wxTemp) ? "no weather yet" : Math.round(d.wxTemp) + "\u00b0" + (w == null || w.isEmpty() || w.equals("--") ? "" : " " + w.toLowerCase(Locale.ROOT));
    }

    /** the event that is on, or the next one (pure) */
    static HomeData.Item next(ArrayList<HomeData.Item> L, long now) { for (HomeData.Item e : L) if (e.kind == HomeData.EVENT && !e.allDay && Math.max(e.end, e.at) > now) return e; return null; }

    /** the row that most likely answers why the phone was picked up goes to the top (pure) */
    static ArrayList<HomeData.Row> lead(ArrayList<HomeData.Row> L, String key) { for (int i = 1; i < L.size(); i++) if (L.get(i).key.equals(key)) { L.add(0, L.remove(i)); break; } return L; }

    /** as many of the view's figures as fit, those that need you first; not the track (it has its own line) nor what the lock says elsewhere (pure) */
    static ArrayList<HomeData.Row> terminal(ArrayList<HomeData.Row> all, int most) {
        ArrayList<HomeData.Row> R = new ArrayList<HomeData.Row>();
        for (int pass = 0; pass < 2; pass++) for (HomeData.Row r : all) if (r.alert == (pass == 0) && R.size() < most && !r.value.isEmpty() && !r.key.equals("music") && !r.key.equals("lyrics") && !r.key.equals("log") && !r.key.equals("rain")) R.add(r);
        return R;
    }
}
