package com.tokyonight.hud.live;

import android.content.Context;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;

/**
 * Since you last looked, on the home: what each view showed when you left the home (the launcher paused) is kept, so
 * on your return the terminal marks the values that moved ("+2", "new", as the lock does: MetroLock.delta) and the
 * timeline marks the items that weren't there with a dot. Per view; kept in prefs hmSeenR_N and hmSeenI_N.
 */
final class HomeSeen {
    private HomeSeen() { }

    static final HashMap<Integer, HashMap<String, String>> rowsC = new HashMap<Integer, HashMap<String, String>>();
    static final HashMap<Integer, HashSet<String>> itemsC = new HashMap<Integer, HashSet<String>>();

    static String key(HomeData.Item it) {
        return it.as != null ? it.as : it.kind == HomeData.GUESS ? "guess|" + it.title : it.kind == HomeData.LIVE ? "live|" + it.note0 : it.kind == HomeData.SCRIPT ? "script|" + it.script : it.kind + "|" + it.title + "|" + (it.at / 60000);
    }

    static synchronized HashMap<String, String> rows(Context c, int view) {
        HashMap<String, String> m = rowsC.get(view);
        if (m != null) return m;
        m = new HashMap<String, String>();
        for (String ln : Prefs.of(c).getString("hmSeenR_" + view, "").split("\n")) { String[] f = ln.split("\t", 2); if (f.length == 2) m.put(f[0], f[1]); }
        rowsC.put(view, m);
        return m;
    }

    static synchronized HashSet<String> items(Context c, int view) {
        HashSet<String> m = itemsC.get(view);
        if (m != null) return m;
        m = new HashSet<String>();
        for (String ln : Prefs.of(c).getString("hmSeenI_" + view, "").split("\n")) if (!ln.isEmpty()) m.add(ln);
        itemsC.put(view, m);
        return m;
    }

    static String flat(String s) { return s == null ? "" : s.replace('\t', ' ').replace('\n', ' '); }

    static long since;                                             // when the home came to the front (HudLauncher)

    /** the home is left: what it shows now is what you have seen */
    static synchronized void mark(Context c) {
        MetroStart ms = MetroStart.self;
        if (ms == null || ms.homeView == null) return;
        int view = HomeViews.of(c);
        if (ms.homeView instanceof HomeRows) markRows(c, view, (HomeRows) ms.homeView);
        else if (ms.homeView instanceof HomeTimeline) {
            HomeTimeline t = (HomeTimeline) ms.homeView;
            if (t.peers != null) for (HomeView v : t.peers) if (v instanceof HomeRows) markRows(c, view, (HomeRows) v);   // the one home's dock
            if (t.dayOff != 0) { t.dayOff = 0; t.refresh(true); return; }   // back to today for your return
            if (t.items == null || t.items.isEmpty()) return;
            StringBuilder b = new StringBuilder(); HashSet<String> m = new HashSet<String>();
            for (HomeData.Item it : t.items) { String k = flat(key(it)); b.append(k).append('\n'); m.add(k); }
            for (HomeData.Item it : t.plain.waits) { String k = flat(key(it)); b.append(k).append('\n'); m.add(k); }                 // named at the foot
            Prefs.of(c).edit().putString("hmSeenI_" + view, b.toString()).apply();
            if (since > 0 && android.os.SystemClock.uptimeMillis() - since >= Stale.LOOK && view == HomeViews.NOW) Stale.looked(c, t.items, ms.term == null || ms.term.all == null ? new ArrayList<HomeData.Row>() : ms.term.all);
            since = 0;
            itemsC.put(view, m);
        }
    }

    static void markRows(Context c, int view, HomeRows t) {
        if (t.atT >= 0) return;                                   // scrubbed rows aren't what is there now
        ArrayList<HomeData.Row> R = t.all;
        if (R == null || R.isEmpty()) return;
        StringBuilder b = new StringBuilder(); HashMap<String, String> m = new HashMap<String, String>();
        for (HomeData.Row r : R) { b.append(flat(r.key)).append('\t').append(flat(r.value)).append('\n'); m.put(flat(r.key), flat(r.value)); }
        Prefs.of(c).edit().putString("hmSeenR_" + view, b.toString()).apply();
        rowsC.put(view, m);
    }
}
