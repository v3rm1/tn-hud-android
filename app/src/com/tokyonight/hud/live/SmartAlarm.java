package com.tokyonight.hud.live;

import android.app.AlarmManager;
import android.app.Notification;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;

import java.util.Calendar;
import java.util.Locale;

/**
 * Smart alarm (pref saOn). Your alarm stays as it is (Samsung Clock, Sleep Cycle or any other: other apps' alarms can't
 * be moved); when the morning needs more time, TN-HUD rings earlier with its own alarm (AlarmAct) and your alarm follows
 * as usual. Checked from 20:00 for the next alarm within 14 hours:
 *   snow or ice   snow, freezing rain, or rain at 0 °C or below around the alarm and the hour after (Open-Meteo, your
 *                 position rounded to ~1 km): 20 minutes earlier
 *   heavy rain    a 70 % chance or more with heavy rain or showers: 10 minutes
 *   early start   the first timed event of that day within an hour of the alarm: at least an hour before it (at most 45
 *                 minutes earlier)
 *   disruption    in the hour before the alarm, an RNV or DB notification about a disruption, delay or cancellation:
 *                 10 minutes before your alarm (or at once if that has passed)
 *   jet lag     before a trip 3 hours or more east, the plan's step for that morning (JetLag): 1 to 3 hours
 * The largest reason wins, never more than 45 minutes (jet lag's steps excepted). The night before, one notification ("Alarm moved to 6:40: snow")
 * with UNDO. Kept: saUser (your alarm, ms), saAt (TN-HUD's, ms), saWhy.
 */
final class SmartAlarm {
    private SmartAlarm() { }
    static final int NOTE_ID = 4798, REQ = 7801;
    static final String[] TRANSIT = {"de.eos.uptrade.android.fahrinfo.rnv", "de.hafas.android.db"};

    static SharedPreferences sp(Context c) { return Prefs.of(c); }
    static boolean on(Context c) { return sp(c).getBoolean("saOn", true); }

    /** your next alarm (not TN-HUD's own): {time, package} or null */
    static Object[] yours(Context c) {
        AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
        AlarmManager.AlarmClockInfo a = am == null ? null : am.getNextAlarmClock();
        if (a == null) return null;
        String pkg = null;
        try { pkg = a.getShowIntent() == null ? null : a.getShowIntent().getCreatorPackage(); } catch (Throwable ignored) { }
        if (c.getPackageName().equals(pkg)) {                          // ours rings first: yours is the one we kept
            long u = sp(c).getLong("saUser", 0);
            return u > System.currentTimeMillis() ? new Object[]{u, sp(c).getString("saUserPkg", "")} : null;
        }
        return new Object[]{a.getTriggerTime(), pkg == null ? "" : pkg};
    }

    /** AlertJob, every 15 min */
    static void tick(Context c) {
        if (!on(c)) return;
        Object[] y = yours(c);
        long now = System.currentTimeMillis();
        if (y == null) return;
        long t = (Long) y[0];
        if (t - now > 14 * 3600000L || t <= now) return;
        SharedPreferences p = sp(c);
        int h = Calendar.getInstance().get(Calendar.HOUR_OF_DAY);
        // the evening look: once per alarm
        if ((h >= 20 || t - now < 10 * 3600000L) && p.getLong("saChecked", 0) != t) {
            p.edit().putLong("saChecked", t).apply();
            Object[] why = reasons(c, t);
            if (why != null) set(c, t, (String) y[1], (Integer) why[0], (String) why[1], true);
            return;
        }
        // the morning look: a disruption on your line in the hour before
        if (t - now <= 60 * 60000L && t - now > 5 * 60000L && p.getLong("saAt", 0) <= now && p.getLong("saDisrupt", 0) != t) {
            String d = disruption(c);
            if (d != null) {
                p.edit().putLong("saDisrupt", t).apply();
                long at = Math.max(now + 2 * 60000L, t - 10 * 60000L);
                set(c, t, (String) y[1], (int) ((t - at) / 60000L), "disruption: " + d, false);
            }
        }
    }

    /** {minutes earlier, why} or null */
    static Object[] reasons(Context c, long t) {
        int best = 0; String why = null;
        int[] wx = weather(t);
        if (wx != null) {
            if (wx[0] == 2) { best = 20; why = "snow or ice"; }
            else if (wx[0] == 1) { best = 10; why = "heavy rain"; }
        }
        long first = firstEvent(c, t);
        if (first > 0 && first - t < 60 * 60000L) {
            int need = (int) Math.min(45, 60 - (first - t) / 60000L);
            if (need > best) { best = need; why = "first event at " + Days.hm(first); }
        }
        int cap = 45;
        int jl = -JetLag.alarmShift(c, t);                              // going east: up to 3 hours earlier, a step a day
        if (jl > best) { best = jl; cap = jl; why = "jet lag, an hour a day towards " + Trips.next(c).dest; }
        return best >= 5 ? new Object[]{Math.min(cap, best), why} : null;
    }

    /** {0 fine, 1 heavy rain, 2 snow or ice} around the alarm and the hour after; null without a forecast */
    static int[] weather(long t) {
        android.location.Location f = Places.fix;
        if (f == null) return null;
        try {
            java.text.SimpleDateFormat df = new java.text.SimpleDateFormat("yyyy-MM-dd", Locale.US);
            String d = df.format(new java.util.Date(t));
            org.json.JSONObject h = new org.json.JSONObject(Bins.get(String.format(Locale.US, "https://api.open-meteo.com/v1/forecast?latitude=%.2f&longitude=%.2f"
                    + "&hourly=temperature_2m,precipitation_probability,weather_code&timezone=auto&start_date=%s&end_date=%s", f.getLatitude(), f.getLongitude(), d, d))).optJSONObject("hourly");
            if (h == null) return null;
            Calendar k = Calendar.getInstance(); k.setTimeInMillis(t);
            int hr = k.get(Calendar.HOUR_OF_DAY), worst = 0;
            for (int i = hr; i <= Math.min(23, hr + 1); i++) worst = Math.max(worst, level(h.optJSONArray("weather_code").optInt(i, 0), h.optJSONArray("temperature_2m").optDouble(i, 10),
                    h.optJSONArray("precipitation_probability").optInt(i, 0)));
            return new int[]{worst};
        } catch (Throwable e) { return null; }
    }

    /** WMO code, °C, chance of rain: 2 snow or ice, 1 heavy rain, 0 fine */
    static int level(int code, double temp, int pop) {
        boolean snow = (code >= 71 && code <= 77) || code == 85 || code == 86;
        boolean freezing = code == 56 || code == 57 || code == 66 || code == 67 || (temp <= 0 && pop >= 40 && code >= 51);
        if (snow || freezing) return 2;
        boolean heavy = code == 63 || code == 65 || code == 81 || code == 82 || code == 95 || code == 96 || code == 99;
        return heavy && pop >= 70 ? 1 : 0;
    }

    /** the first timed event on the alarm's day after it, or 0 */
    static long firstEvent(Context c, long t) {
        if (c.checkSelfPermission("android.permission.READ_CALENDAR") != 0) return 0;
        android.database.Cursor k = null;
        try {
            android.net.Uri.Builder u = android.provider.CalendarContract.Instances.CONTENT_URI.buildUpon();
            android.content.ContentUris.appendId(u, t - 30 * 60000L); android.content.ContentUris.appendId(u, t + 6 * 3600000L);
            k = c.getContentResolver().query(u.build(), new String[]{android.provider.CalendarContract.Instances.BEGIN, android.provider.CalendarContract.Instances.ALL_DAY},
                    null, null, android.provider.CalendarContract.Instances.BEGIN);
            while (k != null && k.moveToNext()) if (k.getInt(1) == 0 && k.getLong(0) >= t) return k.getLong(0);
        } catch (Throwable ignored) { } finally { if (k != null) k.close(); }
        return 0;
    }

    /** a disruption in a transit app's notification now: its title, or null */
    static String disruption(Context c) {
        for (int i = 0; i < Link.nKey.length; i++) {
            String pkg = i < Link.nPkg.length ? Link.nPkg[i] : "";
            boolean transit = false;
            for (String s : TRANSIT) if (s.equals(pkg)) transit = true;
            if (!transit) continue;
            String all = (i < Link.nTitle.length ? Link.nTitle[i] : "") + " " + (i < Link.nText.length ? Link.nText[i] : "");
            if (all.matches("(?is).*(störung|stoerung|verspätung|verspaetung|ausfall|fällt aus|faellt aus|umleitung|ersatzverkehr|delay|cancel|disruption).*"))
                return i < Link.nTitle.length && Link.nTitle[i] != null ? Link.nTitle[i] : "your line";
        }
        return null;
    }

    /** ring minutes before your alarm at t */
    static void set(Context c, long t, String pkg, int minutes, String why, boolean tell) {
        long at = t - minutes * 60000L;
        if (at <= System.currentTimeMillis()) return;
        AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
        PendingIntent ring = PendingIntent.getActivity(c, REQ, new Intent(c, AlarmAct.class).putExtra("why", why).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        try { am.setAlarmClock(new AlarmManager.AlarmClockInfo(at, ring), ring); }
        catch (Throwable e) { return; }                               // exact alarms not allowed: nothing set, nothing claimed
        sp(c).edit().putLong("saUser", t).putString("saUserPkg", pkg).putLong("saAt", at).putString("saWhy", why).apply();
        String line = "Alarm moved to " + Days.hm(at) + ": " + why;
        if (tell) notifyUndo(c, line, "TN-HUD rings " + minutes + " minutes before your alarm at " + Days.hm(t) + "; yours still rings after.");
        else Alerts.notify(c, NOTE_ID, line, "TN-HUD rings " + minutes + " minutes before your alarm.");
    }

    static void undo(Context c) {
        AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
        PendingIntent ring = PendingIntent.getActivity(c, REQ, new Intent(c, AlarmAct.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        try { am.cancel(ring); } catch (Throwable ignored) { }
        sp(c).edit().putLong("saAt", 0).apply();
        NotificationManager nm = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm != null) nm.cancel(NOTE_ID);
    }

    @SuppressWarnings("deprecation")
    static void notifyUndo(Context c, String title, String text) {
        try {
            if (android.os.Build.VERSION.SDK_INT >= 33 && c.checkSelfPermission("android.permission.POST_NOTIFICATIONS") != 0) return;
            Alerts.channel(c);
            Notification.Builder b;
            try { b = Notification.Builder.class.getConstructor(Context.class, String.class).newInstance(c, Alerts.CH); } catch (Throwable t) { b = new Notification.Builder(c); }
            PendingIntent undo = PendingIntent.getBroadcast(c, REQ + 1, new Intent(c, Rx.class), PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
            b.setSmallIcon(c.getResources().getIdentifier("ic_stat", "drawable", c.getPackageName())).setContentTitle(title).setContentText(text)
                    .setStyle(new Notification.BigTextStyle().bigText(text)).setColor(0xFF7AA2F7).setAutoCancel(true).setShowWhen(true)
                    .addAction(new Notification.Action.Builder(null, "UNDO", undo).build());
            ((NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE)).notify(NOTE_ID, b.build());
        } catch (Throwable ignored) { }
    }

    /** UNDO from the notification */
    public static final class Rx extends BroadcastReceiver {
        @Override public void onReceive(Context c, Intent i) { undo(c); Metro.toast(c, "Your alarm only, as you set it"); }
    }
}
