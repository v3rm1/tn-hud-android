package com.tokyonight.hud.live;

import android.content.Context;

import java.util.ArrayList;

/**
 * Messages begun and not sent: written with TN-HUD's keyboard in a chat of two (Written), then left. From ten minutes later until the
 * next day a row says to whom, and opens the chat with the text (pref bgOn). It goes when you send something there or empty the field.
 * Kept on the phone for a day, ten at most. worth(), due() and the list (Asked's) are pure (WrittenTest).
 */
final class Begun {
    private Begun() { }
    static final long M = 60000L, WAIT = 10 * M, KEEP = 24 * 60 * M; private static final int MOST = 10;

    static boolean on(Context c) { return Prefs.of(c).getBoolean("bgOn", true); }
    /** more than a word or a slip of a finger */
    static boolean worth(String text) { return text != null && text.trim().length() >= 12 && text.trim().contains(" "); }
    static boolean due(long at, long now) { return now - at >= WAIT && now - at < KEEP; }

    private static ArrayList<Asked.Q> read(Context c) { return Asked.list(Prefs.str(c, "bgTexts", ""), System.currentTimeMillis(), KEEP); }
    private static void keep(Context c, ArrayList<Asked.Q> L) { Prefs.of(c).edit().putString("bgTexts", Asked.lines(L)).apply(); }

    static synchronized void put(Context c, String pkg, String who, String text) {
        if (!on(c)) return;
        ArrayList<Asked.Q> L = read(c); long now = System.currentTimeMillis(); Asked.close(L, pkg, who, now);
        Asked.Q q = new Asked.Q(); q.at = now; q.pkg = pkg; q.who = NoteLog.clean(who); q.text = NoteLog.clean(text.trim()); L.add(q);
        while (L.size() > MOST) L.remove(0);
        keep(c, L);
    }

    static synchronized void drop(Context c, String pkg, String who) {
        ArrayList<Asked.Q> L = read(c); if (Asked.close(L, pkg, who, System.currentTimeMillis())) { keep(c, L); Link.changed(); }
    }

    static ArrayList<HomeData.Item> items(final Context c, final MetroStart ms) {
        ArrayList<HomeData.Item> R = new ArrayList<HomeData.Item>(); if (!on(c)) return R; long now = System.currentTimeMillis();
        for (final Asked.Q q : read(c)) {
            if (!due(q.at, now)) continue;
            HomeData.Item e = Asked.row(c, "begun ", q, q.at, "you began: ", "not sent");
            e.open = new Runnable() { public void run() { Integrations.chat(c, q.pkg, q.who, q.text); } };
            e.clear = new Runnable() { public void run() { drop(c, q.pkg, q.who); } };
            e.own.add("go on", e.open);
            e.own.add("send later", new Runnable() { public void run() { SendLater.ask(ms == null ? c : ms.l, null, q.pkg, q.who, q.text, new Runnable() { public void run() { drop(c, q.pkg, q.who); } }); } });
            e.own.add("copy", Options.copy(c, q.text)); e.own.add("drop it", e.clear);
            R.add(e);
        }
        return R;
    }
}
