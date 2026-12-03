package com.tokyonight.hud.live;

import android.content.Context;
import android.content.Intent;
import android.database.Cursor;
import android.net.Uri;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.Comparator;
import java.util.Locale;

/**
 * "plan anna saturday" (search): three times you are free for two hours, from the calendar, inside your waking
 * hours (learnt bedtime and wake-up), in the evening on weekdays (17:30 to 21:00) and from late morning on weekends
 * (11:00 to 20:00), on different days where it can, then a message offering them ("Free to meet? I could do
 * Sat 14:00, Sat 18:30 or Sun 12:00."), opened in the app you use with them most (WhatsApp through its click-to-chat
 * link with the text filled in, else your SMS app). You send it; nothing is sent by itself.
 * When: "", "this week" (7 days), "today", "tomorrow", a weekday, "weekend", "next week".
 */
final class Plan {
    private Plan() { }

    /** {first day offset, number of days} for the words after the name; null when they aren't a time */
    static int[] range(String when, Calendar now) {
        String w = when == null ? "" : when.trim().toLowerCase(Locale.UK);
        int dow = now.get(Calendar.DAY_OF_WEEK);                       // 1 Sunday .. 7 Saturday
        if (w.isEmpty() || w.equals("this week") || w.equals("soon")) return new int[]{0, 7};
        if (w.equals("today") || w.equals("tonight")) return new int[]{0, 1};
        if (w.equals("tomorrow")) return new int[]{1, 1};
        if (w.equals("weekend") || w.equals("this weekend")) { int toSat = (Calendar.SATURDAY - dow + 7) % 7; return dow == Calendar.SUNDAY ? new int[]{0, 1} : new int[]{toSat, 2}; }
        if (w.equals("next week")) { int toMon = (Calendar.MONDAY - dow + 7) % 7; if (toMon == 0) toMon = 7; return new int[]{toMon, 7}; }
        String[] days = {"sunday", "monday", "tuesday", "wednesday", "thursday", "friday", "saturday"};
        for (int i = 0; i < 7; i++) if (days[i].startsWith(w) && w.length() >= 3) return new int[]{(i + 1 - dow + 7) % 7, 1};
        return null;
    }

    /** up to n starts (ms) of free 2-hour windows over [from, to), never before now + 1 h, at most one per day while
     *  days remain, apart by 3 h; busy is sorted {start, end} with padding already applied */
    static ArrayList<Long> slots(ArrayList<long[]> busy, long from, long to, long now, int wake, int bed, int n) {
        return slots(busy, from, to, now, wake, bed, n, new java.util.HashSet<Long>());
    }

    /** off: the starts of weekdays that are public holidays, planned like weekend days */
    static ArrayList<Long> slots(ArrayList<long[]> busy, long from, long to, long now, int wake, int bed, int n, java.util.Set<Long> off) {
        ArrayList<long[]> cand = new ArrayList<long[]>();             // {start, day index, preference rank}
        Calendar k = Calendar.getInstance(); k.setTimeInMillis(from);
        k.set(Calendar.HOUR_OF_DAY, 0); k.set(Calendar.MINUTE, 0); k.set(Calendar.SECOND, 0); k.set(Calendar.MILLISECOND, 0);
        for (int di = 0; k.getTimeInMillis() < to && di < 31; di++, k.add(Calendar.DAY_OF_YEAR, 1)) {
            boolean we = k.get(Calendar.DAY_OF_WEEK) == Calendar.SATURDAY || k.get(Calendar.DAY_OF_WEEK) == Calendar.SUNDAY || off.contains(k.getTimeInMillis());
            int a = Math.max(we ? 11 * 60 : 17 * 60 + 30, wake + 60), z = Math.min(we ? 20 * 60 : 21 * 60, bed - 120);
            long d0 = k.getTimeInMillis();
            for (int m = a; m <= z; m += 30) {
                long s = d0 + m * 60000L, e = s + 2 * 3600000L;
                if (s < now + 3600000L || s < from || s >= to) continue;
                boolean free = true;
                for (long[] b : busy) if (b[0] < e && b[1] > s) { free = false; break; }
                if (!free) continue;
                int pref = we ? Math.abs(m - 14 * 60) : Math.abs(m - 18 * 60 - 30);   // early afternoon at weekends, half six on weekdays
                cand.add(new long[]{s, di, pref});
            }
        }
        Collections.sort(cand, new Comparator<long[]>() { public int compare(long[] x, long[] y) { return x[2] != y[2] ? Long.compare(x[2], y[2]) : Long.compare(x[0], y[0]); } });
        ArrayList<Long> out = new ArrayList<Long>();
        java.util.HashSet<Long> days = new java.util.HashSet<Long>();
        for (int pass = 0; pass < 2 && out.size() < n; pass++)
            for (long[] c : cand) {
                if (out.size() >= n) break;
                if (pass == 0 && days.contains(c[1])) continue;
                boolean near = false; for (long o : out) if (Math.abs(o - c[0]) < 3 * 3600000L) near = true;
                if (near) continue;
                out.add(c[0]); days.add(c[1]);
            }
        Collections.sort(out);
        return out;
    }

    static String when(long t, long now) {
        Calendar a = Calendar.getInstance(); a.setTimeInMillis(t);
        Calendar b = Calendar.getInstance(); b.setTimeInMillis(now);
        String hm = Days.hm(t);
        if (a.get(Calendar.YEAR) == b.get(Calendar.YEAR) && a.get(Calendar.DAY_OF_YEAR) == b.get(Calendar.DAY_OF_YEAR)) return "today " + hm;
        b.add(Calendar.DAY_OF_YEAR, 1);
        if (a.get(Calendar.YEAR) == b.get(Calendar.YEAR) && a.get(Calendar.DAY_OF_YEAR) == b.get(Calendar.DAY_OF_YEAR)) return "tomorrow " + hm;
        return new java.text.SimpleDateFormat("EEE", Locale.UK).format(new java.util.Date(t)) + " " + hm;
    }

    /** "Free to meet? I could do Sat 14:00, Sat 18:30 or Sun 12:00." */
    static String message(ArrayList<Long> s, long now) {
        StringBuilder b = new StringBuilder("Free to meet? I could do ");
        for (int i = 0; i < s.size(); i++) {
            if (i > 0) b.append(i == s.size() - 1 ? " or " : ", ");
            b.append(when(s.get(i), now));
        }
        return b.append('.').toString();
    }

    /** the calendar's busy times over [a, b), 30 minutes either side, sorted */
    static ArrayList<long[]> busy(Context c, long a, long b) {
        ArrayList<long[]> out = new ArrayList<long[]>();
        if (c.checkSelfPermission("android.permission.READ_CALENDAR") != 0) return out;
        Cursor q = null;
        try {
            Uri.Builder u = android.provider.CalendarContract.Instances.CONTENT_URI.buildUpon();
            android.content.ContentUris.appendId(u, a - 86400000L); android.content.ContentUris.appendId(u, b + 86400000L);
            q = c.getContentResolver().query(u.build(), new String[]{android.provider.CalendarContract.Instances.BEGIN, android.provider.CalendarContract.Instances.END,
                    android.provider.CalendarContract.Instances.ALL_DAY, android.provider.CalendarContract.Instances.AVAILABILITY}, null, null, null);
            while (q != null && q.moveToNext()) {
                if (q.getInt(2) != 0 || q.getInt(3) == android.provider.CalendarContract.Events.AVAILABILITY_FREE) continue;
                out.add(new long[]{q.getLong(0) - 30 * 60000L, q.getLong(1) + 30 * 60000L});
            }
        } catch (Throwable ignored) { } finally { if (q != null) q.close(); }
        Collections.sort(out, new Comparator<long[]>() { public int compare(long[] x, long[] y) { return Long.compare(x[0], y[0]); } });
        return out;
    }

    /** {slots..., message} for a range; null when nothing is free */
    static ArrayList<Long> find(Context c, int[] range) {
        long now = System.currentTimeMillis();
        Calendar k = Calendar.getInstance();
        k.set(Calendar.HOUR_OF_DAY, 0); k.set(Calendar.MINUTE, 0); k.set(Calendar.SECOND, 0); k.set(Calendar.MILLISECOND, 0);
        k.add(Calendar.DAY_OF_YEAR, range[0]);
        long a = k.getTimeInMillis();
        k.add(Calendar.DAY_OF_YEAR, range[1]);
        long b = k.getTimeInMillis();
        int[] sl = Learn.sleep(c, now);
        int wake = sl != null ? sl[1] : 8 * 60, bed = sl != null ? sl[0] : 23 * 60;
        if (bed < wake) bed += 24 * 60;
        return slots(busy(c, a, b), a, b, now, wake, bed, 3, Holidays.offDays(c, a, b));   // a weekday holiday is planned like a weekend day
    }

    /** the message in the app you use most with them: WhatsApp (text filled in) or SMS */
    static Intent compose(Context c, String name, String number, String text) {
        java.util.HashMap<String, People.Seen> by = People.seenOf(c, name);
        String best = null; int most = 0;
        for (java.util.Map.Entry<String, People.Seen> e : by.entrySet()) if (e.getValue().days.size() > most) { most = e.getValue().days.size(); best = e.getKey(); }
        if (best != null && best.toLowerCase(Locale.ROOT).contains("whatsapp") && number != null) {
            String e164 = null;
            try { e164 = android.telephony.PhoneNumberUtils.formatNumberToE164(number, ((android.telephony.TelephonyManager) c.getSystemService(Context.TELEPHONY_SERVICE)).getNetworkCountryIso().toUpperCase(Locale.ROOT)); } catch (Throwable ignored) { }
            String digits = (e164 != null ? e164 : number).replaceAll("[^0-9]", "");
            if (digits.length() >= 8) return new Intent(Intent.ACTION_VIEW, Uri.parse("https://wa.me/" + digits + "?text=" + Uri.encode(text))).setPackage("com.whatsapp");
        }
        if (number == null) return new Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text);
        return new Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:" + Uri.encode(number))).putExtra("sms_body", text);
    }

    /** a contact's best number (the mobile, else the first) */
    static String number(Context c, String lookupKey) {
        if (c.checkSelfPermission("android.permission.READ_CONTACTS") != 0) return null;
        Cursor q = null;
        try {
            q = c.getContentResolver().query(android.provider.ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                    new String[]{android.provider.ContactsContract.CommonDataKinds.Phone.NUMBER, android.provider.ContactsContract.CommonDataKinds.Phone.TYPE},
                    android.provider.ContactsContract.CommonDataKinds.Phone.LOOKUP_KEY + "=?", new String[]{lookupKey}, null);
            String first = null;
            while (q != null && q.moveToNext()) {
                if (first == null) first = q.getString(0);
                if (q.getInt(1) == android.provider.ContactsContract.CommonDataKinds.Phone.TYPE_MOBILE) return q.getString(0);
            }
            return first;
        } catch (Throwable t) { return null; } finally { if (q != null) q.close(); }
    }
}
