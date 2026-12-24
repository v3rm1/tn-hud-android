package com.tokyonight.hud.live;

import android.content.Context;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.Locale;

/**
 * The morning card: once a day, between 05:00 and 11:00, one row with today at a glance (events, when to leave, what to wear, the
 * first free hour: the same lines as the evening's Tomorrow) and how many notifications wait. It shows for 15 minutes from the first
 * time the home screen is drawn, or until it is tapped, then is gone for the day. pure: visible.
 */
final class Morning {
    private Morning() { }

    /** shown while: it is 05:00 to 11:00, the card has not been shown today, or was first shown less than 15 minutes ago and not dismissed */
    static boolean visible(int hour, String shownDay, String today, long firstAt, long now, boolean dismissed) {
        if (hour < 5 || hour >= 11 || dismissed) return false;
        if (!today.equals(shownDay)) return true;
        return now - firstAt < 15 * 60000L;
    }

    static HomeData.Row row(final Context c, HudRenderer.Data d) {
        try {
            if (!Prefs.of(c).getBoolean("mnOn", true)) return null;
            long now = System.currentTimeMillis();
            Calendar k = Calendar.getInstance();
            String today = Smart.day();
            String shown = Prefs.str(c, "mnDay", ""); long first = Prefs.of(c).getLong("mnFirst", 0);
            if (!visible(k.get(Calendar.HOUR_OF_DAY), shown, today, first, now, Prefs.of(c).getString("mnGone", "").equals(today))) return null;
            k.set(Calendar.HOUR_OF_DAY, 0); k.set(Calendar.MINUTE, 0); k.set(Calendar.SECOND, 0); k.set(Calendar.MILLISECOND, 0);
            int wd = k.get(Calendar.DAY_OF_WEEK);
            int lm = wd == Calendar.SATURDAY || wd == Calendar.SUNDAY ? -1 : Commute.leaveMin(c);
            ArrayList<String> L = Tomorrow.lines(k.getTimeInMillis(), Tomorrow.events(c, k.getTimeInMillis()), lm, d == null ? null : d.hrT, d == null ? null : d.hrTemp, d == null ? null : d.hrPop, now);
            if (L.isEmpty()) return null;
            if (!today.equals(shown)) Prefs.of(c).edit().putString("mnDay", today).putLong("mnFirst", now).apply();
            int n = Link.nTitle.length;
            HomeData.Row r = new HomeData.Row("today");
            r.shown = "today"; r.value = L.get(0); r.right = n > 0 ? n + " waiting" : ""; r.col = HomeData.CYAN;
            for (int i = 1; i < L.size(); i++) r.detail.add(new Object[]{L.get(i), null});
            for (String s : L) if (s.startsWith("clash") || s.startsWith("rain when")) { r.col = HomeData.ORANGE; break; }
            r.open = new Runnable() { public void run() { Prefs.of(c).edit().putString("mnGone", Smart.day()).apply(); } };
            return r;
        } catch (Throwable e) { Incidents.fail(c, "morning row", e); return null; }
    }
}
