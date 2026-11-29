package com.tokyonight.hud.live;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.Locale;

/**
 * TN-HUD's own alarms and timer, waking to the Night City wake-up screen (WakeAct). Alarms live in pref tnAlarms,
 * one per line: id|hour|minute|days|on|label (days: bit 0 Monday .. bit 6 Sunday, 0 = once); the running timer in
 * tnTimerAt, a snooze in tnSnoozeAt. Only the soonest one is scheduled, with AlarmManager.setAlarmClock (exact,
 * allowed in Doze, shown as the next alarm by the system), and scheduled again after it fires, at boot and after a
 * clock or time-zone change (Alarms.Rx).
 */
final class Alarms {
    static final class A {
        int id, h, m, days; boolean on; String label;
        A(int id, int h, int m, int days, boolean on, String label) { this.id = id; this.h = h; this.m = m; this.days = days; this.on = on; this.label = label; }
    }

    static final String[] DAY = {"mon", "tue", "wed", "thu", "fri", "sat", "sun"};

    static SharedPreferences sp(Context c) { return c.getSharedPreferences("hud", Context.MODE_PRIVATE); }

    static ArrayList<A> load(Context c) {
        ArrayList<A> L = new ArrayList<A>();
        for (String ln : sp(c).getString("tnAlarms", "").split("\n")) {
            String[] f = ln.split("\\|", 6);
            if (f.length < 5) continue;
            try { L.add(new A(Integer.parseInt(f[0]), Integer.parseInt(f[1]), Integer.parseInt(f[2]), Integer.parseInt(f[3]), "1".equals(f[4]), f.length > 5 ? f[5] : "")); }
            catch (NumberFormatException ignored) { }
        }
        return L;
    }

    static void save(Context c, ArrayList<A> L) {
        StringBuilder b = new StringBuilder();
        for (A a : L) {
            if (b.length() > 0) b.append('\n');
            b.append(a.id).append('|').append(a.h).append('|').append(a.m).append('|').append(a.days).append('|').append(a.on ? 1 : 0).append('|')
                    .append(a.label == null ? "" : a.label.replace('\n', ' ').replace('|', ' '));
        }
        sp(c).edit().putString("tnAlarms", b.toString()).apply();
        schedule(c);
    }

    static A add(Context c, int h, int m, int days, String label) {
        ArrayList<A> L = load(c);
        int id = 1; for (A a : L) id = Math.max(id, a.id + 1);
        A a = new A(id, h, m, days, true, label == null ? "" : label);
        L.add(a); save(c, L);
        return a;
    }

    /** next time alarm a rings after now, or 0 */
    static long next(A a, long now) {
        if (!a.on) return 0;
        Calendar k = Calendar.getInstance(); k.setTimeInMillis(now);
        k.set(Calendar.HOUR_OF_DAY, a.h); k.set(Calendar.MINUTE, a.m); k.set(Calendar.SECOND, 0); k.set(Calendar.MILLISECOND, 0);
        for (int i = 0; i < 8; i++) {
            if (k.getTimeInMillis() > now) {
                int dow = (k.get(Calendar.DAY_OF_WEEK) + 5) % 7;   // Monday = 0
                if (a.days == 0 || (a.days & (1 << dow)) != 0) return k.getTimeInMillis();
            }
            k.add(Calendar.DAY_OF_YEAR, 1);
        }
        return 0;
    }

    static String days(int d) {
        if (d == 0) return "once";
        if (d == 0x1F) return "weekdays";
        if (d == 0x60) return "weekends";
        if (d == 0x7F) return "every day";
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < 7; i++) if ((d & (1 << i)) != 0) { if (b.length() > 0) b.append(' '); b.append(DAY[i]); }
        return b.toString();
    }

    static String hm(int h, int m) { return String.format(Locale.US, "%02d:%02d", h, m); }

    /** the soonest of: enabled alarms, the timer, a snooze. {time, kind (0 alarm, 1 timer, 2 snooze), id} */
    static long[] soonest(Context c) {
        long now = System.currentTimeMillis(), best = 0, kind = 0, id = 0;
        for (A a : load(c)) { long t = next(a, now); if (t > 0 && (best == 0 || t < best)) { best = t; kind = 0; id = a.id; } }
        long tm = sp(c).getLong("tnTimerAt", 0), sn = sp(c).getLong("tnSnoozeAt", 0);
        if (tm > now && (best == 0 || tm < best)) { best = tm; kind = 1; id = 0; }
        if (sn > now && (best == 0 || sn < best)) { best = sn; kind = 2; id = sp(c).getInt("tnSnoozeId", 0); }
        return new long[]{best, kind, id};
    }

    static void schedule(Context c) {
        AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
        Intent wake = new Intent(c, WakeAct.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_NO_USER_ACTION);
        PendingIntent op = PendingIntent.getActivity(c, 7101, wake, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        long[] s = soonest(c);
        if (s[0] == 0) { am.cancel(op); return; }
        PendingIntent show = PendingIntent.getActivity(c, 7102, new Intent(c, SetWallpaper.class).putExtra("page", "alarms").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        try { am.setAlarmClock(new AlarmManager.AlarmClockInfo(s[0], show), op); }
        catch (SecurityException e) { am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, s[0], op); }   // exact alarms not allowed: still on time in Doze
    }

    /** what is ringing now: {kind, id} for something due within the last 10 minutes, else null; clears it from the schedule */
    static long[] due(Context c) {
        long now = System.currentTimeMillis();
        SharedPreferences p = sp(c);
        long tm = p.getLong("tnTimerAt", 0), sn = p.getLong("tnSnoozeAt", 0);
        if (tm > 0 && tm <= now + 2000 && now - tm < 600000) { p.edit().remove("tnTimerAt").apply(); return new long[]{1, 0}; }
        if (sn > 0 && sn <= now + 2000 && now - sn < 600000) { int id = p.getInt("tnSnoozeId", 0); p.edit().remove("tnSnoozeAt").apply(); return new long[]{2, id}; }
        ArrayList<A> L = load(c);
        for (A a : L) {
            if (!a.on) continue;
            long t = next(a, now - 600000);                        // rang within the last 10 minutes
            if (t > 0 && t <= now + 2000) {
                if (a.days == 0) { a.on = false; save(c, L); }     // a one-off switches itself off
                return new long[]{0, a.id};
            }
        }
        return null;
    }

    static A byId(Context c, long id) { for (A a : load(c)) if (a.id == id) return a; return null; }

    static void timer(Context c, long ms) { sp(c).edit().putLong("tnTimerAt", System.currentTimeMillis() + ms).apply(); schedule(c); }

    static void snooze(Context c, long id, long ms) { sp(c).edit().putLong("tnSnoozeAt", System.currentTimeMillis() + ms).putInt("tnSnoozeId", (int) id).apply(); schedule(c); }

    /** "ALARM 07:30" for the lock screen's daemon line, if one rings within a day */
    static String nextLine(Context c) {
        long[] s = soonest(c);
        if (s[0] == 0 || s[0] - System.currentTimeMillis() > 86400000L) return null;
        Calendar k = Calendar.getInstance(); k.setTimeInMillis(s[0]);
        return (s[1] == 1 ? "TIMER " : s[1] == 2 ? "SNOOZE " : "ALARM ") + hm(k.get(Calendar.HOUR_OF_DAY), k.get(Calendar.MINUTE));
    }

    /** boot, time and time-zone changes: schedule again */
    public static class Rx extends BroadcastReceiver {
        @Override public void onReceive(Context c, Intent i) {
            schedule(c);
            if (Intent.ACTION_MY_PACKAGE_REPLACED.equals(i.getAction())) {     // keep the receiver alive while the service is switched off and on
                final PendingResult pr = goAsync();
                final Context ac = c.getApplicationContext();
                new Thread(new Runnable() { public void run() {
                    try { Thread.sleep(2500); } catch (InterruptedException ignored) { }   // let Android finish the update first
                    ShadeService.rebindSync(ac); pr.finish();
                } }).start();
            }
        }
    }
}
