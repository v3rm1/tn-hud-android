package com.tokyonight.hud.live;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.ArrayList;
import java.util.Locale;

/**
 * What the phone is doing right now, as a mode of the one home's dial and dock instead of a screen of its own. The same
 * stage shows on the home and on the lock: the dial's centre takes its three lines (label, big, sub), the dial's outer
 * ring its progress, and its rows lead the dock.
 *   NAV      a navigation app's guidance: the distance big, the step under it; rows: the step, the arrival
 *   TIMER    a running timer: the countdown big, the ring emptying; a row with when it rings
 *   TRANSIT  standing at a stop: the next line's minutes big, the ring counting down the next quarter hour; a row per departure
 *   MOVING   walking briskly or running: the session time big, the ring filling with the session's steps (of 2,000); rows
 *            for the steps, the pace and the distance
 *   MUSIC    a track playing (or paused under 10 minutes): the dial becomes the player. The title as the label, the
 *            position big, the outer ring a tape of segments lit to the position with a split-colour playhead (drag it to
 *            seek), the middle ring a reel turning while it plays, and previous, play/pause and next set into it at 9, 6 and 3 o'clock
 * Situations follow Situ (and its switches under Settings › Lock screen › Situations). Music keeps its keys whenever a
 * player is active: the "lyrics" row has previous, play/pause and next, which act at once, also on the lock.
 */
final class Stage {
    static final int NONE = 0, NAV = 1, TIMER = 2, TRANSIT = 3, MOVING = 4, MUSIC = 5;

    int kind;
    String label = "", big = "", sub = "";
    float ring = -1;                                                // 0..1 on the outer ring, -1 none
    int col = Metro.ACCENT;
    Runnable open;                                                  // a tap on the centre

    static volatile long timerEndSeen, timerFirstSeen;              // a timer's full length: from when it was first seen
    static volatile long playedAt;                                  // when a track last played: the player stays on the dial 10 minutes after a pause
    static final String[] KEYS = {"\u23ee", "\u23ef", "\u23ed"};      // previous, play/pause, next: set into the player's ring
    static final String[] KEY_CMD = {"prev", "toggle", "next"};
    static final float[] KEY_DEG = {270, 180, 90};                   // where on the ring (degrees clockwise from the top): 9, 6 and 3 o'clock

    /** the stage now, or null for none */
    static volatile Stage cached; static volatile long cachedAt;

    /** the stage now (read at most twice a second: the lock asks every frame, the home and the rows often), or null */
    static Stage now(Context c, HudRenderer.Data d) {
        long up = android.os.SystemClock.uptimeMillis();
        if (up - cachedAt < 500) return cached;
        Stage s = compute(c, d);
        cached = s; cachedAt = up;
        return s;
    }

    static Stage compute(Context c, HudRenderer.Data d) {
        if (c == null || d == null) return null;
        SharedPreferences p = Prefs.of(c);
        long now = System.currentTimeMillis();
        int sm;
        try { sm = Situ.mode(p, d, now); } catch (Throwable t) { sm = Situ.NORMAL; }
        Stage s = new Stage();
        if (sm == Situ.NAVIGATING) {
            final int ni = Situ.nav();
            if (ni >= 0) {
                String title = Link.lockTitle(c, ni), body = ni < Link.nText.length && Link.lockText(c, ni) != null ? Link.lockText(c, ni) : "";
                String all = title + " " + body, dist = Situ.distance(all);
                String step = dist.isEmpty() ? title : title.contains(dist) ? body : title;
                if (step.isEmpty()) step = body;
                s.kind = NAV; s.big = dist.isEmpty() ? "→" : dist; s.label = step; s.col = Metro.ACCENT;
                long[] eta = Moments.navEta();
                s.sub = eta != null ? "ARRIVE " + Day.hm(eta[0]) + " · " + eta[1] + " MIN" : "NAVIGATING";
                s.open = openNote(c, ni);
                return s;
            }
        }
        if (sm == Situ.TIMER) {
            long end = Situ.timerEnd(), left = Math.max(0, end - now);
            if (end != timerEndSeen) { timerEndSeen = end; timerFirstSeen = now; }
            long sec = (left + 999) / 1000;
            s.kind = TIMER; s.label = "TIMER";
            s.big = sec >= 3600 ? sec / 3600 + ":" + Metro.d2((sec / 60) % 60) + ":" + Metro.d2(sec % 60) : Metro.d2(sec / 60) + ":" + Metro.d2(sec % 60);
            s.sub = "RINGS AT " + Day.hm(end);
            long total = Math.max(1000, end - timerFirstSeen);
            s.ring = Math.max(0, Math.min(1, left / (float) total)); s.col = sec <= 10 ? HomeData.RED : HomeData.ORANGE;
            s.open = Situ.timerNote >= 0 ? openNote(c, Situ.timerNote) : null;
            return s;
        }
        if (sm == Situ.TRANSIT) {
            ArrayList<Transit.Dep> L = Transit.deps;
            if (L != null && !L.isEmpty()) {
                Transit.Dep a = L.get(0);
                long m = Math.max(0, (a.at - now) / 60000);
                s.kind = TRANSIT; s.big = m == 0 ? "now" : m + " min"; s.label = (a.line + " " + a.dest).trim();
                s.sub = (Transit.arrival(a).isEmpty() ? (Transit.stop == null ? "" : Transit.stop.toUpperCase(Locale.getDefault()) + " · ") : Transit.arrival(a) + " · ") + (a.live ? "LIVE" : "PLANNED") + (a.delay > 0 ? " · +" + a.delay + " MIN" : "") + (Transit.stopM > 60 ? " · WALK " + Transit.walkMin(Transit.stopM) + " MIN" : "");
                s.ring = Math.max(0, Math.min(1, (a.at - now) / 900000f)); s.col = a.delay > 0 ? HomeData.RED : HomeData.BLUE;
                return s;
            }
        }
        if (sm == Situ.MOVING) {
            int cad = Situ.cadence();
            long ds = Situ.moveSince > 0 ? (android.os.SystemClock.elapsedRealtime() - Situ.moveSince) / 1000 : 0;
            int st = (int) Math.max(0, Situ.lastCount - Situ.moveSteps0);
            s.kind = MOVING; s.label = cad >= 140 ? "RUNNING" : "WALKING"; s.big = ds / 60 + ":" + Metro.d2(ds % 60);
            s.sub = st + " STEPS · " + cad + " A MIN"; s.ring = Math.min(1f, st / 2000f); s.col = HomeData.GREEN;
            return s;
        }
        if (Link.mediaActive() && Link.mState == 3) playedAt = now;
        if (Link.mediaActive() && Link.mTitle != null && (Link.mState == 3 || now - playedAt < 600000L)) {   // playing, or paused for under 10 minutes
            s.kind = MUSIC; s.label = Link.mTitle; s.col = HomeData.VIOLET;
            long pos = position();
            s.big = Link.mDur > 0 ? mmss(pos) : Link.mState == 3 ? "▶" : "⏸";
            s.sub = (Link.mArtist == null ? "" : Link.mArtist + (Link.mDur > 0 ? " · " : "")) + (Link.mDur > 0 ? mmss(Link.mDur) : "");
            s.ring = Link.mDur > 0 ? Math.max(0, Math.min(1, pos / (float) Link.mDur)) : -1;
            s.open = new Runnable() { public void run() { openPkg(c0(c), Link.mPkg); } };
            return s;
        }
        return null;
    }

    static Context c0(Context c) { return c.getApplicationContext(); }

    static volatile String posTitle; static volatile long posLast;   // where the track was while it played

    /** where the track is: from the player while it plays; paused, some players report 0, so where it was when it stopped */
    static long position() {
        long p = Link.mPos + (Link.mState == 3 && Link.mPosAt > 0 ? (long) ((android.os.SystemClock.elapsedRealtime() - Link.mPosAt) * Link.mSpeed) : 0);
        String t = Link.mTitle;
        if (Link.mState == 3) { posTitle = t; posLast = p; return p; }
        if (p <= 0 && t != null && t.equals(posTitle)) return posLast;
        if (p > 0) { posTitle = t; posLast = p; }
        return p;
    }

    static String mmss(long ms) { long s = Math.max(0, ms) / 1000; return s / 60 + ":" + Metro.d2(s % 60); }

    /** the playing app's own colour */
    static int trackCol(Context c) { return Link.mPkg == null ? HomeData.VIOLET : MetroIcons.app(c, Link.mPkg); }

    static Runnable openNote(final Context c, final int i) {
        return new Runnable() { public void run() {
            try { if (i < Link.nIntent.length && Link.nIntent[i] != null) Shade.open(c, Shade.pkg(i), Shade.clear(i), Link.nIntent[i]); else openPkg(c, Link.nPkg[i]); } catch (Throwable ignored) { }
        } };
    }

    static void openPkg(Context c, String pkg) {
        try { android.content.Intent i = c.getPackageManager().getLaunchIntentForPackage(pkg); if (i != null) c.startActivity(i.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)); } catch (Throwable ignored) { }
    }

    /** seek the playing track to a share of its length */
    static void seek(Context c, float f) { if (Link.mDur > 0) Link.send(c, "media", "seek:" + (long) (Math.max(0, Math.min(1, f)) * Link.mDur), 0); }

    static Runnable media(final Context c, final String what) { return new Runnable() { public void run() { Link.send(c0(c), "media", what, 0); } }; }

    static HomeData.Row row(String key, String shown, String value, String right, int col) {
        HomeData.Row r = new HomeData.Row(key); r.shown = shown; r.value = value; r.right = right == null ? "" : right; r.col = col; r.stage = true;
        return r;
    }

    /** the stage's rows for the dock, and the music row with its keys whenever a player is active */
    static ArrayList<HomeData.Row> rows(Context c, HudRenderer.Data d) {
        ArrayList<HomeData.Row> R = new ArrayList<HomeData.Row>();
        if (c == null) return R;
        Stage s = now(c, d);
        long now = System.currentTimeMillis();
        if (s != null && s.kind == NAV) {
            HomeData.Row r = row("turn", "turn", s.label, s.big, Metro.ACCENT); r.open = s.open; R.add(r);
            long[] eta = Moments.navEta();
            if (eta != null) R.add(row("arrive", "arrive", Day.hm(eta[0]), eta[1] + " min", Metro.TEXT));
        } else if (s != null && s.kind == TIMER) {
            HomeData.Row r = row("timer", "timer", "rings at " + Day.hm(Situ.timerEnd()), s.big, HomeData.ORANGE); r.open = s.open; R.add(r);
        } else if (s != null && s.kind == TRANSIT) {
            ArrayList<Transit.Dep> L = Transit.deps;
            for (int i = 0; L != null && i < L.size() && i < 4; i++) {
                Transit.Dep a = L.get(i);
                long m = Math.max(0, (a.at - now) / 60000);
                R.add(row("dep" + i, a.line, a.dest + (Transit.arrival(a).isEmpty() ? "" : " \u00b7 " + Transit.arrival(a)), (m == 0 ? "now" : m + " min") + (a.live ? " · live" : "") + (a.delay > 0 ? " +" + a.delay : ""), i == 0 ? HomeData.BLUE : Metro.TEXT));
            }
        } else if (s != null && s.kind == MOVING) {
            int cad = Situ.cadence();
            int st = (int) Math.max(0, Situ.lastCount - Situ.moveSteps0);
            float stride = cad >= 140 ? 1.05f : 0.75f;
            R.add(row("session", s.label.toLowerCase(Locale.ROOT), s.big + "  " + st + " steps", String.format(Locale.US, "%.2f km", st * stride / 1000f), HomeData.GREEN));
            R.add(row("pace", "pace", cad + " steps a minute", d != null && d.steps >= 0 ? "today " + d.steps : "", Metro.TEXT));
        }
        try {                                                    // in a meeting: its title and the time left lead the rows
            if (d != null && Situ.mode(Prefs.of(c), d, now) == Situ.MEETING) {
                int mi = Situ.meeting(d, now);
                if (mi >= 0) R.add(0, row("meeting", "meeting", d.calT[mi] == null ? "busy" : d.calT[mi], Situ.left(d.calE[mi] - now) + " left", HomeData.YELLOW));
            }
        } catch (Throwable e) { Incidents.fail(c, "meeting row", e); }
        if (Link.mediaActive() && Link.mTitle != null) {         // the track's row: the line being sung (else the title), the next lines inside it
            boolean playing = Link.mState == 3;
            String track = Link.mTitle + (Link.mArtist == null ? "" : " \u00b7 " + Link.mArtist);
            Lyrics.Lrc ly = null;
            try { ly = Lyrics.now(c); } catch (Throwable ignored) { }
            int li = ly == null ? -1 : Lyrics.index(ly, position());
            String cur = ly != null && li >= 0 && li < ly.line.length ? ly.line[li].trim() : "";
            HomeData.Row m = row("lyrics", "lyrics", cur.isEmpty() ? (ly != null && playing ? "\u266a  " + track : track) : cur, playing ? "playing" : "paused", HomeData.VIOLET);
            if (!cur.isEmpty()) m.detail.add(new Object[]{track, null});
            if (ly != null) for (int k = li + 1, n = 0; k < ly.line.length && n < 4; k++) if (!ly.line[k].trim().isEmpty()) { m.detail.add(new Object[]{ly.line[k].trim(), null}); n++; }
            if (s == null || s.kind != MUSIC) {                     // the dial isn't the player (paused a while, or another stage leads): keys here
                m.keys = new String[]{"\u23ee", playing ? "\u23f8" : "\u25b6", "\u23ed"};
                m.keyRun = new Runnable[]{media(c, "prev"), media(c, "toggle"), media(c, "next")};
            }
            final String pkg = Link.mPkg;
            final Context cc = c0(c);
            m.open = new Runnable() { public void run() { openPkg(cc, pkg); } };
            R.add(m);
        }
        if (R.isEmpty()) { HomeData.Row fn = forNow(c); if (fn != null) R.add(fn); }     // nothing else on the stage: the question you usually ask about now
        return R;
    }

    private static volatile long sugAt; private static volatile AskSuggest.Sug sugTop;

    /** the one question you usually ask at this hour (Ask's FOR NOW), as a row that opens Ask on it; read at most every 30 s (rows are rebuilt each frame on the lock screen) */
    static HomeData.Row forNow(Context c) {
        try {
            if (!Prefs.of(c).getBoolean("askSug", true)) return null;
            long now = System.currentTimeMillis();
            if (now - sugAt > 30000L) {
                sugAt = now;
                java.util.ArrayList<AskSuggest.Sug> L = AskSuggest.rank(Prefs.of(c).getString("askQlog", ""), Prefs.of(c).getString("askQhide", ""), now, 1);
                sugTop = L.isEmpty() ? null : L.get(0);
            }
            final AskSuggest.Sug t = sugTop;
            if (t == null) return null;
            final Context cc = c0(c);
            String[] pre = PreAnswer.cached(c, t.q);
            HomeData.Row r = row("asknow", "ask", pre == null ? t.q : pre[0].replace("\n", " "), pre == null ? "for now" : "prepared " + pre[1], HomeData.VIOLET);
            if (pre != null) r.detail.add(new Object[]{t.q, null});
            r.open = new Runnable() { public void run() { try { cc.startActivity(AskAct.open(cc, "text", t.q)); } catch (Throwable e) { Incidents.fail(cc, "for now row", e); } } };
            return r;
        } catch (Throwable e) { return null; }
    }
}
