package com.tokyonight.hud.live;

import android.content.Context;

import java.util.ArrayList;
import java.util.HashSet;

/**
 * What is happening beyond the day's events: a route, a timer, a bus, a track, a charge that won't last, someone who just wrote. The
 * heaviest two are said on top of the home and the lock (NowBlocks); the events themselves are the day's rows.
 */
final class NowPick {
    private NowPick() { }

    static final class Subject {
        // at: what stands by the thread; run: it has a line, bright up to level (Reach); seek: a finger along it seeks
        String key, title = "", big = "", line = "", at = "";
        boolean run, seek;
        int col = Metro.ACCENT;
        float level, weight;
        Runnable open; String[] words = {}; Runnable[] does = {}; final HashSet<String> rows = new HashSet<String>();      // rows: the figures it stands in for
        Subject(String key, float weight) { this.key = key; this.weight = weight; }
        String note; Options.Opts opts;                                                                                    // a message: its notification key, and what can be done about it
        String id() { return note == null ? key : key + note; }
        void act(String w, Runnable r) {
            words = java.util.Arrays.copyOf(words, words.length + 1);
            does = java.util.Arrays.copyOf(does, does.length + 1);
            words[words.length - 1] = w;
            does[does.length - 1] = r;
        }
    }

    static final long M = 60000L;

    /** what may speak up. A route has the top to itself, but for a charge about to go; with company or asleep (a meeting, a focus
     *  session, past bedtime) only people you marked and what the phone itself is doing do (pure: ThreadTest) */
    static boolean may(String key, boolean vip, boolean lowNow, boolean route, boolean hushed) {
        if (key.equals("stage" + Stage.NAV)) return true;
        if (route) return key.equals("cell") && lowNow;
        return !key.equals("chat") || vip || !hushed;
    }

    /** how many: one when the next event is due within a quarter of an hour, so that it stays in sight, else two (pure) */
    static int most(long minToNext) { return minToNext >= 0 && minToNext <= 15 ? 1 : 2; }

    /** the heaviest first; minToNext: until you have to leave for the next event, or it starts (-1: none); lock: what is private stays so */
    static ArrayList<Subject> all(final Context c, final MetroStart ms, HudRenderer.Data d, long now, long minToNext, boolean lock) {
        ArrayList<Subject> L = new ArrayList<Subject>(); if (d != null) { stage(c, d, now, L); charge(c, ms, d, now, lock, L); } chat(c, ms, now, lock, L);
        java.util.Collections.sort(L, new java.util.Comparator<Subject>() { public int compare(Subject a, Subject b) { return Float.compare(b.weight, a.weight); } });
        boolean route = false, hushed = FocusTimer.running(c) || d != null && Situ.meeting(d, now) >= 0 || now > Learn.bedtime(c, HomeData.dayStart()) || DayThread.hour(now) < 5;
        for (Subject s : L) route |= s.key.equals("stage" + Stage.NAV);
        for (int i = L.size() - 1; i >= 0; i--) if (!may(L.get(i).key, L.get(i).weight >= 78, d != null && d.battery <= 15, route, hushed)) L.remove(i);
        int n = most(minToNext); return L.size() > n ? new ArrayList<Subject>(L.subList(0, n)) : L;
    }

    /** the figures they stand in for */
    static HashSet<String> told(ArrayList<Subject> L) { HashSet<String> h = new HashSet<String>(); for (Subject s : L) h.addAll(s.rows); return h; }

    private static void stage(Context c, HudRenderer.Data d, long now, ArrayList<Subject> L) {
        final Context k = c.getApplicationContext();
        if (FocusTimer.running(c) || FocusTimer.inBreak(c)) {
            boolean br = FocusTimer.inBreak(c);
            long left = FocusTimer.until(c) - now;
            Subject s = new Subject("focus", 80);
            s.run = true;
            s.title = br ? "Break" : "Focus";
            s.at = Math.max(1, (left + 30000) / M) + " min";
            s.line = "until " + Day.hm(FocusTimer.until(c));
            s.level = 1 - Math.max(0, Math.min(1, left / (25f * M)));
            s.col = HomeData.VIOLET;
            s.rows.add("focus");
            s.act("end it", new Runnable() { public void run() { FocusTimer.finish(k, false); } });
            s.act("10 min more", new Runnable() {
                public void run() { FocusTimer.start(k, (int) Math.max(1, (FocusTimer.until(k) - System.currentTimeMillis()) / M) + 10); }
            });
            L.add(s);
        }
        Stage g = null; try { g = Stage.now(c, d); } catch (Throwable t) { Incidents.fail(c, "now", t); }
        if (g == null) return;
        Subject s = new Subject("stage" + g.kind, g.kind == Stage.NAV ? 100 : g.kind == Stage.TIMER ? 95 : g.kind == Stage.TRANSIT ? 85 : g.kind == Stage.MOVING ? 45 : Link.mState == 3 ? 56 : 40);
        s.run = true;
        s.title = g.label;
        s.big = g.big;
        s.line = g.sub;
        s.col = g.col;
        s.open = g.open;
        s.level = Math.max(0, g.ring);
        if (g.kind == Stage.TIMER) s.level = 1 - s.level;
        if (g.kind == Stage.TRANSIT) s.level = 1 - s.level;
        if (g.kind != Stage.MUSIC && g.kind != Stage.NAV) {
            s.title = s.title.substring(0, Math.min(1, s.title.length())) + s.title.substring(Math.min(1, s.title.length())).toLowerCase(java.util.Locale.getDefault());
        }
        s.line = s.line.toLowerCase(java.util.Locale.getDefault()); s.rows.add("music"); s.rows.add("transit"); s.rows.add("timer");
        if (g.kind != Stage.MUSIC && s.big.length() <= 6) { s.at = s.big; s.big = ""; }
        if (g.kind == Stage.NAV && g.ring < 0) s.run = false;
        if (g.kind == Stage.MUSIC) {
            s.seek = true;
            s.line = Link.mArtist == null ? "" : Link.mArtist;
            s.at = Link.mDur > 0 ? Stage.mmss(Stage.position()) : "";
            s.big = Link.mDur > 0 ? Stage.mmss(Link.mDur) : "";
            s.col = Stage.trackCol(c);
            s.act(Link.mState == 3 ? "pause" : "play", Stage.media(k, "toggle")); s.act("next", Stage.media(k, "next")); s.act("back", Stage.media(k, "prev"));
            for (int q = 0; q < Link.qTitle.length; q++) s.act("then " + Link.qTitle[q], Stage.media(k, "queue:" + Link.qId[q]));   // what the player says comes next
        }
        L.add(s);
    }

    /** a charge that runs out before bed is only worth the top of the page when that is near: the forecast goes by the draw of this very moment, which a lit screen doubles (pure) */
    static boolean soon(int percent, long emptyIn) { return percent <= 30 || emptyIn < 180 * M; }

    private static void charge(final Context c, final MetroStart ms, HudRenderer.Data d, long now, boolean lock, ArrayList<Subject> L) {
        long e = d.charging ? -1 : HomeOne.emptyIn(c, d); boolean short0 = e > 0 && now + e < Learn.bedtime(c, HomeData.dayStart()) && soon(d.battery, e), low = d.battery <= 15;
        final long at0 = Math.max(now + 60000L, now + e - 30 * M);
        if (d.battery <= 0 || !d.charging && !short0 && !low) return;
        Subject s = new Subject("cell", d.charging ? 46 : low ? 88 : 62);
        s.run = true;
        s.at = d.battery + " %";
        s.title = d.charging ? "Charging" : low && e <= 0 ? "Low charge" : "Charge";
        s.level = d.battery / 100f;
        s.rows.add("cell");
        s.rows.add("battery");
        s.rows.add("charging");
        s.rows.add("charging");
        s.col = d.charging ? HomeData.GREEN : low ? HomeData.RED : HomeData.ORANGE;
        s.big = d.charging ? d.fullInMs > 0 ? "full " + Day.hm(now + d.fullInMs) : "charging" : e > 0 ? "flat " + Day.hm(now + e) : "low";
        s.line = d.charging ? Float.isNaN(d.pwrW) ? "charging" : String.format(java.util.Locale.US, "%.1f W in", Math.abs(d.pwrW)) : short0 ? "plug in by " + Day.hm(Math.max(now, now + e - 30 * M)) : "";
        if (!lock) {
            if (!d.charging && ms != null && !LastUntil.on(c)) s.act("last until", new Runnable() { public void run() { LastUntil.ask(ms); } });
            if (!d.charging) s.act("battery saver", new Runnable() {
                public void run() { Options.go(c, new android.content.Intent(android.provider.Settings.ACTION_BATTERY_SAVER_SETTINGS)); }
            });
            if (short0) s.act("alarm to plug in", new Runnable() { public void run() { Options.alarm(c, at0, "plug in"); } });
            s.act(d.charging ? "how it charges" : "what drains it", new Runnable() {
                public void run() { Options.go(c, new android.content.Intent(c, BatteryAct.class)); }
            });
        }
        s.open = new Runnable() { public void run() { c.startActivity(new android.content.Intent(c, BatteryAct.class).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)); } }; L.add(s);
    }

    private static void chat(final Context c, final MetroStart ms, long now, boolean lock, ArrayList<Subject> L) {
        if (!Link.live()) return;
        int j = -1, n = 0;
        for (int i = 0; i < Link.nKey.length; i++) if (i < Link.nReply.length && Link.nReply[i] && !Link.isPlayerCard(i)) {
            n++;
            if (j < 0 || i < Link.nWhen.length && Link.nWhen[i] > Link.nWhen[j]) j = i;
        }
        if (j < 0 || j >= Link.nTitle.length) return;
        String who = lock ? Link.lockTitle(c, j) : Link.nTitle[j], text = lock ? Link.lockText(c, j) : Link.nText[j]; if (who == null || who.isEmpty()) return;
        if (lock && (Prefs.bool(c, "lkCompactNotes", true) || !Prefs.bool(c, "lkNames", false) || Prefs.bool(c, "lkPrivate", false))) {
            who = n == 1 ? "1 chat" : n + " chats";
            text = "waiting for you";
        }
        long age = j < Link.nWhen.length ? now - Link.nWhen[j] : 60 * M; boolean vip = Vip.is(c, Link.nTitle[j]); if (age > (vip ? 60 : 10) * M) return;      // later it is one of the figures
        Subject s = new Subject("chat", vip ? 78 : 64);
        s.title = who;
        s.line = text == null ? "" : text;
        s.at = Day.hm(now - age);
        s.big = n > 1 ? n + " waiting" : "";
        s.col = lock ? HomeData.GREEN : MetroIcons.app(c, j < Link.nPkg.length ? Link.nPkg[j] : null);
        s.rows.add("chats");
        final int k = j;
        if (!lock && ms != null) { s.note = Link.nKey[k]; s.opts = Options.note(ms, s.note); if (ms.homeView instanceof HomeTimeline) { final HomeData.Item e = new HomeData.Item(); e.kind = HomeData.CHAT; e.at = Link.nWhen[k]; e.title = s.title; e.note0 = s.note; s.opts.add("all about it", new Runnable() { public void run() { ((HomeTimeline) ms.homeView).about(e); } }); }
            for (int q = 0; q < s.opts.size(); q++) s.act(s.opts.word.get(q), s.opts.does.get(q)); s.open = new Runnable() { public void run() { ms.openNote(k); } }; }
        else s.open = k < Link.nIntent.length && Link.nIntent[k] != null ? Stage.openNote(c, k) : null;
        L.add(s);
    }
}
