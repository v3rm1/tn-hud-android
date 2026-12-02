package com.tokyonight.hud.live;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.database.Cursor;
import android.provider.CallLog;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Locale;

/**
 * Who is calling, in context (the call screen), all read on the phone:
 *   context     their last message (a notification from them now), an event in the next week with their first
 *               name in it, and when you last spoke (the call log)
 *   unknown     a number not in your contacts, labelled from your own history with it: declined or cut short
 *               (under 10 s) three times or more is "likely spam", else how often it called
 *   call later  decline with "I'll call you back at 18:30" (a text the system sends) and a reminder then (CallLaterRx)
 *   speed dial  who you call here and now (Morph, the same context as apps: place, part of day, weekday), for the
 *               dialler's first row; until that is learnt, the call log's calls at this hour of the day
 */
final class Caller {
    static final HashMap<String, String[]> cache = new HashMap<String, String[]>();

    static String digits(String n) { return n == null ? "" : n.replaceAll("[^0-9+]", ""); }

    /** {line 1, line 2} for the call screen; either may be null. Cached per number for the call */
    static String[] context(Context c, String num, String name) {
        String key = digits(num);
        String[] got = cache.get(key);
        if (got != null) return remind(c, got, name);
        String last = null, event = null, spoke = null;
        boolean known = name != null && !name.isEmpty() && !digits(name).equals(key) && !name.equals(num);
        if (known) {
            String low = name.toLowerCase(Locale.getDefault());
            for (int i = 0; i < Link.nTitle.length; i++) {                       // their last message, if it's still there
                String t = Link.nTitle[i] == null ? "" : Link.nTitle[i].toLowerCase(Locale.getDefault());
                if (t.isEmpty() || !(t.contains(low) || low.contains(t))) continue;
                String x = i < Link.nText.length ? Link.nText[i] : "";
                if (x != null && !x.isEmpty()) { last = "“" + x.replace('\n', ' ').trim() + "”"; break; }
            }
            event = event(c, name.split("\\s+")[0]);
        }
        int[] h = history(c, key);
        long lastAt = h[3] > 0 ? ((long) h[3]) * 60000L : 0;
        if (lastAt > 0) {
            long d = (System.currentTimeMillis() - lastAt) / 86400000L;
            spoke = "LAST SPOKE " + (d == 0 ? "TODAY" : d == 1 ? "YESTERDAY" : d + " DAYS AGO");
        }
        String l1, l2;
        if (!known) {
            int calls = h[0], bad = h[1];
            l1 = bad >= 3 ? "LIKELY SPAM · " + bad + " DECLINED OR CUT SHORT" : calls == 0 ? "UNKNOWN · FIRST CALL FROM THIS NUMBER" : "UNKNOWN · CALLED " + calls + "× BEFORE";
            l2 = spoke;
        } else {
            l1 = last != null ? last : event;
            l2 = last != null && event != null ? event : spoke;
        }
        got = new String[]{l1, l2, !known && h[1] >= 3 ? "spam" : null};
        cache.put(key, got);
        return remind(c, got, name);
    }

    /** what you wanted to ask them (Bonds) as the first line, the rest moved down; read fresh, never cached */
    static String[] remind(Context c, String[] got, String name) {
        String rem = name == null ? null : Bonds.callLine(c, name);
        if (rem == null) return got;
        return new String[]{rem, got[0] != null ? got[0] : got[1], got[2]};
    }

    /** {calls from it, declined / missed / under 10 s, outgoing, minute of the last answered call (epoch minutes)} */
    static int[] history(Context c, String key) {
        int[] r = new int[4];
        if (key.isEmpty() || c.checkSelfPermission("android.permission.READ_CALL_LOG") != 0) return r;
        Cursor k = null;
        try {
            k = c.getContentResolver().query(CallLog.Calls.CONTENT_URI, new String[]{CallLog.Calls.NUMBER, CallLog.Calls.TYPE, CallLog.Calls.DURATION, CallLog.Calls.DATE},
                    null, null, CallLog.Calls.DATE + " DESC");
            String tail = key.length() > 8 ? key.substring(key.length() - 8) : key;
            int rows = 0;
            while (k != null && k.moveToNext() && rows++ < 500) {
                String n = digits(k.getString(0));
                if (n.isEmpty() || !n.endsWith(tail)) continue;
                int ty = k.getInt(1); long dur = k.getLong(2), at = k.getLong(3);
                if (ty == CallLog.Calls.OUTGOING_TYPE) r[2]++;
                else { r[0]++; if (ty == CallLog.Calls.MISSED_TYPE || ty == 5 || ty == 6 || (ty == CallLog.Calls.INCOMING_TYPE && dur < 10)) r[1]++; }
                if (dur > 0 && r[3] == 0) r[3] = (int) (at / 60000L);
            }
        } catch (Throwable ignored) { } finally { if (k != null) k.close(); }
        return r;
    }

    /** "SHARED · FRI 18:00 DINNER WITH ANNA": an event in the next 7 days with their first name in the title */
    static String event(Context c, String first) {
        if (first == null || first.length() < 3 || c.checkSelfPermission(android.Manifest.permission.READ_CALENDAR) != 0) return null;
        Cursor k = null;
        try {
            long now = System.currentTimeMillis();
            android.net.Uri.Builder u = android.provider.CalendarContract.Instances.CONTENT_URI.buildUpon();
            android.content.ContentUris.appendId(u, now); android.content.ContentUris.appendId(u, now + 7 * 86400000L);
            k = c.getContentResolver().query(u.build(), new String[]{android.provider.CalendarContract.Instances.TITLE, android.provider.CalendarContract.Instances.BEGIN},
                    android.provider.CalendarContract.Instances.TITLE + " LIKE ?", new String[]{"%" + first + "%"}, android.provider.CalendarContract.Instances.BEGIN);
            if (k != null && k.moveToNext())
                return "SHARED · " + new java.text.SimpleDateFormat("EEE HH:mm", Locale.getDefault()).format(new java.util.Date(k.getLong(1))).toUpperCase(Locale.getDefault()) + " " + k.getString(0).toUpperCase(Locale.getDefault());
        } catch (Throwable ignored) { } finally { if (k != null) k.close(); }
        return null;
    }

    // ---------------------------------------------------------------- call later
    /** decline with a text ("I'll call you back at 18:30") and a reminder then */
    static void later(Context c, android.telecom.Call call, String num, String name, int minutes) {
        long at = System.currentTimeMillis() + minutes * 60000L;
        String hm = new java.text.SimpleDateFormat("HH:mm", Locale.getDefault()).format(new java.util.Date(at));
        try { call.reject(true, "Can't talk now, I'll call you back at " + hm + "."); } catch (Throwable t) { try { call.reject(false, null); } catch (Throwable ignored) { } }
        Intent i = new Intent(c, CallLaterRx.class).putExtra("num", num).putExtra("name", name == null ? num : name);
        PendingIntent pi = PendingIntent.getBroadcast(c, 7600 + (int) (at / 60000 % 100), i, PendingIntent.FLAG_UPDATE_CURRENT | 0x04000000 /* FLAG_IMMUTABLE */);
        AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
        try { am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi); } catch (Throwable t) { am.set(AlarmManager.RTC_WAKEUP, at, pi); }
    }

    // ---------------------------------------------------------------- speed dial
    /** a call placed: counted in this context (place, part of day, weekday) */
    static void called(Context c, String num) { if (!digits(num).isEmpty()) Morph.record(c, "tel:" + digits(num)); }

    /** up to n numbers you call here and now, best first; [number, name] */
    static ArrayList<String[]> speed(Context c, int n) {
        ArrayList<String[]> out = new ArrayList<String[]>();
        if (c.checkSelfPermission("android.permission.READ_CALL_LOG") != 0) return out;
        final HashMap<String, Float> sc = new HashMap<String, Float>();
        HashMap<String, String[]> who = new HashMap<String, String[]>();
        Morph.load(c.getSharedPreferences("hud", Context.MODE_PRIVATE)); Morph.totals.clear();
        String[] cx = Morph.ctx(c, HudBus.data);
        int hr = java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY);
        Cursor k = null;
        try {
            k = c.getContentResolver().query(CallLog.Calls.CONTENT_URI, new String[]{CallLog.Calls.NUMBER, CallLog.Calls.CACHED_NAME, CallLog.Calls.TYPE, CallLog.Calls.DATE},
                    CallLog.Calls.DATE + " > ?", new String[]{String.valueOf(System.currentTimeMillis() - 60 * 86400000L)}, CallLog.Calls.DATE + " DESC");
            java.util.Calendar kk = java.util.Calendar.getInstance();
            while (k != null && k.moveToNext()) {
                String num = k.getString(0), d = digits(num);
                if (d.length() < 5) continue;
                if (!who.containsKey(d)) who.put(d, new String[]{num, k.getString(1)});
                kk.setTimeInMillis(k.getLong(3));
                int dh = Math.abs(kk.get(java.util.Calendar.HOUR_OF_DAY) - hr); dh = Math.min(dh, 24 - dh);
                float w = (k.getInt(2) == CallLog.Calls.OUTGOING_TYPE ? 1f : 0.5f) * (dh <= 1 ? 1f : dh <= 3 ? 0.4f : 0.1f);   // calls at this time of day
                sc.put(d, (sc.containsKey(d) ? sc.get(d) : 0) + w * 0.2f);
            }
        } catch (Throwable ignored) { } finally { if (k != null) k.close(); }
        synchronized (Morph.class) { for (String d : who.keySet()) sc.put(d, sc.get(d) + 2f * Morph.usage(cx, "tel:" + d)); }   // learnt here and now counts most
        ArrayList<String> L = new ArrayList<String>(sc.keySet());
        java.util.Collections.sort(L, new java.util.Comparator<String>() { public int compare(String a, String b) { return Float.compare(sc.get(b), sc.get(a)); } });
        for (String d : L) { if (out.size() >= n || sc.get(d) < 0.3f) break; out.add(who.get(d)); }
        return out;
    }

    /** the reminder for "call later" */
    public static class CallLaterRx extends BroadcastReceiver {
        @Override public void onReceive(Context c, Intent i) {
            String num = i.getStringExtra("num"), name = i.getStringExtra("name");
            if (num == null) return;
            Intent call = new Intent(Intent.ACTION_DIAL, android.net.Uri.fromParts("tel", num, null));
            Alerts.notify(c, 7650, "Call " + name + " back", "You said you would call back now. Tap to call " + num + ".", call);
        }
    }
}
