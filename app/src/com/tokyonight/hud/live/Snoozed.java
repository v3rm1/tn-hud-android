package com.tokyonight.hud.live;

import android.content.Context;
import java.util.ArrayList;

/** What you put off stands on the thread at the hour it comes back (Link's list of snoozed notifications). Held open it can come back now or be opened. */
final class Snoozed {
    private Snoozed() { }

    /** shown today: its return is known, still to come and before midnight */
    static boolean today(long at, long now, long midnight) { return at > now && at < midnight; }

    static ArrayList<HomeData.Item> items(final Context c, final MetroStart ms) {
        ArrayList<HomeData.Item> L = new ArrayList<HomeData.Item>(); long now = System.currentTimeMillis(), end = HomeData.dayAt(1);
        for (int i = 0; i < Link.zKey.length; i++) {
            if (!today(Link.zAt[i], now, end)) continue;
            final String key = Link.zKey[i], pkg = Link.zPkg[i]; final android.app.PendingIntent pi = Link.zIntent[i];
            HomeData.Item e = new HomeData.Item(); e.kind = HomeData.LATER; e.at = Link.zAt[i]; e.col = MetroIcons.app(c, pkg);
            e.title = Link.zTitle[i].isEmpty() ? Link.zApp[i] : Link.zTitle[i]; e.sub = Link.zText[i].isEmpty() ? "put off" : "put off: " + Link.zText[i].replace('\n', ' ');
            e.side = "back in " + Depart.span((e.at - now + 59999L) / 60000L);
            e.open = new Runnable() { public void run() {
                try { if (pi != null) Shade.sendPending(c, pi); else if (ms != null) ms.startIntent(c.getPackageManager().getLaunchIntentForPackage(pkg)); }
                catch (Exception x) { Incidents.fail(c, "opening what was put off", x); }
            } };
            e.own = new Options.Opts();
            if (Priv.ready()) e.own.add("back now", new Runnable() { public void run() { now(c, key); } });
            e.own.add("open", e.open); L.add(e);
        }
        return L;
    }

    /** Android lets no app but its own bring one back early: its shell command does, through Shizuku */
    private static void now(final Context c, String key) {
        Priv.runAsync("cmd notification unsnooze '" + key.replace("'", "'\\''") + "'", new Runnable() { public void run() { Link.send(c, "refresh", null, 0); } });
    }
}
