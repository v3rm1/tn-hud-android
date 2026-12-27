package com.tokyonight.hud.live;

import android.content.Context;

import java.util.ArrayList;

/**
 * The other side of Asked: a question you asked someone that has no answer after two days comes back on the thread, once, for the rest
 * of that day, with "ask again" and "drop it" (pref awOn). It knows what you send from TN-HUD and what you write with its keyboard
 * (Written), in chats of two. Anything from them closes it, and so does anything more you write to them: then you have seen the chat.
 * An answer read in the open chat, without a notification, can't be seen. Kept on the phone for five days. The list is Asked's.
 */
final class Awaited {
    private Awaited() { }
    static final long H = 3600000L, OPEN = 48 * H, KEEP = 120 * H;

    static boolean on(Context c) { return Prefs.of(c).getBoolean("awOn", true); }
    private static ArrayList<Asked.Q> read(Context c) { return Asked.list(Prefs.str(c, "awQs", ""), System.currentTimeMillis(), KEEP); }
    private static void keep(Context c, ArrayList<Asked.Q> L) { Prefs.of(c).edit().putString("awQs", Asked.lines(L)).apply(); }

    /** what you wrote to someone: what was open with them is closed, a question in it is open now */
    static synchronized void sent(Context c, String pkg, String who, String text) {
        if (!on(c) || pkg == null || who == null) return;
        ArrayList<Asked.Q> L = read(c); long now = System.currentTimeMillis(); boolean had = Asked.close(L, pkg, who, now); String q = Asked.question(text);
        if (q != null) { Asked.Q n = new Asked.Q(); n.at = now; n.pkg = NoteLog.clean(pkg); n.who = NoteLog.clean(who); n.text = NoteLog.clean(q); Asked.put(L, n); }
        if (had || q != null) keep(c, L);
    }

    /** a reply sent through a notification */
    static void replied(Context c, String key, String text) {
        int i = Options.index(key); if (i < 0) return;
        String title = Moments.str(Link.nTitle, i), who = People.sender(title);
        if (who != null && !title.contains(": ") && (People.msgSender(i) == null || who.equals(People.msgSender(i)))) sent(c, Moments.str(Link.nPkg, i), who, text);
    }

    /** every push from Link: a message of theirs since then is the answer */
    static synchronized void seen(Context c) {
        if (!on(c)) return; ArrayList<Asked.Q> L = read(c); boolean had = false;
        for (int i = 0; !L.isEmpty() && i < Link.nKey.length; i++) {
            String who = People.msgSender(i); long at = i < Link.nWhen.length ? Link.nWhen[i] : 0;
            if (who != null && at > 0) had |= Asked.close(L, Moments.str(Link.nPkg, i), who, at);
        }
        if (had) keep(c, L);
    }

    /** someone who has a chat of two waiting among the notifications */
    static boolean talks(String pkg, String who) {
        for (int i = 0; i < Link.nKey.length; i++) if (pkg.equals(Moments.str(Link.nPkg, i)) && who.equals(People.sender(Moments.str(Link.nTitle, i))) && who.equals(People.msgSender(i))) return true;
        return false;
    }

    static synchronized void drop(Context c, Asked.Q q) { ArrayList<Asked.Q> L = read(c); if (Asked.close(L, q.pkg, q.who, q.at)) { keep(c, L); Link.changed(); } }

    static synchronized ArrayList<HomeData.Item> items(final Context c, final MetroStart ms) {
        ArrayList<HomeData.Item> R = new ArrayList<HomeData.Item>(); if (!on(c)) return R;
        ArrayList<Asked.Q> L = read(c); long now = System.currentTimeMillis(), day = HomeData.dayStart(); boolean marked = false;
        for (final Asked.Q q : L) {
            if (!Asked.due(q, now, day, OPEN, KEEP)) continue;
            if (q.shown == 0) { q.shown = day; marked = true; }
            HomeData.Item e = Asked.row(c, "awaited ", q, Math.max(day + 9 * H, q.at + OPEN), "you asked: ", "no answer");
            e.open = new Runnable() { public void run() { Asked.reply(c, ms, q.pkg, q.who, q.text); } };
            e.clear = new Runnable() { public void run() { drop(c, q); } };
            e.own.add("ask again", e.open); e.own.add("drop it", e.clear);
            e.own.add("make it a task", new Runnable() { public void run() { Tasks.add(c, "Ask " + q.who + ": " + q.text); Metro.toast(c, "Task added"); drop(c, q); } });
            R.add(e);
        }
        if (marked) keep(c, L);
        return R;
    }
}
