package com.tokyonight.hud.live;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.Locale;

/**
 * The day's two bookends on now. Morning briefing: after the first unlock of the day (from 04:00), for 90 minutes
 * or until tapped, when that unlock is before noon: the day's temperature range (the clock tile has the weather now),
 * the first event, when to leave, and what came in overnight. Evening shutdown: at
 * home from 20:30 until tapped: the alarm and the sleep you'd get going now (bedtime folds into it), tomorrow's
 * first event, the to-dos still open, and the battery. Both are lines worked out here; NowFaces draws them and Compose ranks them.
 */
final class Day {
    static SharedPreferences sp(Context c) { return c.getSharedPreferences("hud", Context.MODE_PRIVATE); }

    static String today() { Calendar k = Calendar.getInstance(); return k.get(Calendar.YEAR) + "-" + k.get(Calendar.DAY_OF_YEAR); }

    /** an unlock (pull-down service): the first one of the day from 04:00 starts the briefing */
    static void unlocked(Context c) {
        Calendar k = Calendar.getInstance();
        if (k.get(Calendar.HOUR_OF_DAY) < 4) return;
        SharedPreferences p = sp(c);
        if (today().equals(p.getString("dyFirstDay", ""))) return;
        p.edit().putString("dyFirstDay", today()).putLong("dyFirstAt", System.currentTimeMillis()).apply();
        Boot.arm(c);                                              // start boots up behind the day's numbers
        WindDownAct.morning(c);                                   // last night's wind-down night mode ends
    }

    static boolean briefing(Context c) {
        SharedPreferences p = sp(c);
        if (!p.getBoolean("dyBrief", true) || !today().equals(p.getString("dyFirstDay", "")) || today().equals(p.getString("dyBriefDone", ""))) return false;
        Calendar k = Calendar.getInstance(); k.setTimeInMillis(p.getLong("dyFirstAt", 0));
        if (k.get(Calendar.HOUR_OF_DAY) >= 12) return false;                  // a first unlock in the afternoon is not a morning
        return System.currentTimeMillis() - p.getLong("dyFirstAt", 0) < 90 * 60000L;
    }

    static boolean shutdown(Context c) {
        SharedPreferences p = sp(c);
        Calendar k = Calendar.getInstance();
        int m = k.get(Calendar.HOUR_OF_DAY) * 60 + k.get(Calendar.MINUTE);
        if (!p.getBoolean("dyShut", true) || m < 20 * 60 + 30 || today().equals(p.getString("dyShutDone", ""))) return false;
        android.location.Location f = Places.fix;
        return Situ.atHome() || "home".equals(Places.nowAt) || (f != null && "home".equals(Places.at(c, f)));
    }

    static void done(Context c, boolean morning) { sp(c).edit().putString(morning ? "dyBriefDone" : "dyShutDone", today()).apply(); }

    static boolean sameDay(long a, int addDays) {
        Calendar x = Calendar.getInstance(), y = Calendar.getInstance();
        x.setTimeInMillis(a); y.add(Calendar.DAY_OF_YEAR, addDays);
        return x.get(Calendar.YEAR) == y.get(Calendar.YEAR) && x.get(Calendar.DAY_OF_YEAR) == y.get(Calendar.DAY_OF_YEAR);
    }

    static String hm(long t) { return new java.text.SimpleDateFormat("HH:mm", Locale.getDefault()).format(new java.util.Date(t)); }

    /** the first event on the day (0 today, 1 tomorrow): "09:00 STANDUP", or null */
    static String firstEvent(HudRenderer.Data d, int day) {
        if (d == null) return null;
        for (int i = 0; i < d.calN && i < 2; i++) {
            if (d.calB[i] <= 0 || !sameDay(d.calB[i], day) || (day == 0 && d.calE[i] < System.currentTimeMillis())) continue;
            String t = d.calT[i] == null ? "" : d.calT[i];
            return ((d.calAll[i] ? "ALL DAY" : hm(d.calB[i])) + " " + t).trim().toUpperCase(Locale.getDefault());
        }
        return null;
    }

    /** messages that came in since the first unlock minus ten hours: {count, from whom (up to two names)} */
    static String overnight(Context c) {
        long from = sp(c).getLong("dyFirstAt", System.currentTimeMillis()) - 10 * 3600000L;
        String[] who = Link.nTitle; long[] w = Link.nWhen; boolean[] rp = Link.nReply;
        int n = 0; ArrayList<String> names = new ArrayList<String>();
        for (int i = 0; i < Math.min(who.length, Math.min(w.length, rp.length)); i++) {
            if (!rp[i] || w[i] < from) continue;
            n++;
            String nm = who[i] == null ? "" : who[i].trim();
            if (!nm.isEmpty() && !names.contains(nm) && names.size() < 2) names.add(nm);
        }
        if (n == 0) return "NO MESSAGES OVERNIGHT";
        return n + " MESSAGE" + (n == 1 ? "" : "S") + (names.isEmpty() ? "" : " · " + android.text.TextUtils.join(", ", names).toUpperCase(Locale.getDefault()));
    }

    /** the briefing's lines: {big, label, line, line}. The big figure is the day's range, not the temperature now,
     *  and there is no conditions text: the clock tile shows both. */
    static String[] brief(Context c, HudRenderer.Data d) {
        boolean range = d != null && !Float.isNaN(d.wxHi) && !Float.isNaN(d.wxLo);
        String big = range ? Math.round(d.wxLo) + "–" + Math.round(d.wxHi) + "°" : "--";
        String ev = firstEvent(d, 0);
        Moments.Leave lv = null;
        try { lv = Moments.leave(c, d, false); } catch (Throwable ignored) { }
        String go = lv != null ? "LEAVE BY " + hm(lv.by) + " · " + lv.place.toUpperCase(Locale.getDefault()) : ev != null ? "FIRST " + ev : "NOTHING IN THE CALENDAR TODAY";
        if (lv != null && ev != null) go = "FIRST " + ev + " · LEAVE " + hm(lv.by);
        return new String[]{big, range ? "GOOD MORNING · TODAY" : "GOOD MORNING", go, overnight(c)};
    }

    /** the shutdown's lines: {big, label, line, line, line}; the first line is bedtime's (the sleep left) */
    static String[] shut(Context c, HudRenderer.Data d, int todos) {
        long al = Moments.nextAlarm(c), left = (al - System.currentTimeMillis()) / 60000;
        boolean alarm = al > 0 && left < 16 * 60;
        String ev = firstEvent(d, 1);
        String bat = d == null || d.battery < 0 ? "" : d.battery + " %" + (d.charging ? " CHARGING" : d.battery < 50 ? " · CHARGE IT" : "");
        return new String[]{alarm ? hm(al) : "NO ALARM", "TAP: WIND DOWN" + (bat.isEmpty() ? "" : " · " + bat),
                alarm ? left / 60 + " H " + left % 60 + " MIN SLEEP IF YOU GO NOW" : "NO ALARM SET",
                ev == null ? "NOTHING EARLY TOMORROW" : "FIRST " + ev, todos == 0 ? "NO TO-DOS OPEN" : todos + " TO-DO" + (todos == 1 ? "" : "S") + " STILL OPEN"};
    }

    /** bedtime stays away while the shutdown shows, and once it was read tonight (it carries the sleep left) */
    static boolean shutTonight(Context c) {
        Calendar k = Calendar.getInstance();
        return shutdown(c) || (k.get(Calendar.HOUR_OF_DAY) >= 20 && today().equals(sp(c).getString("dyShutDone", "")));
    }
}
