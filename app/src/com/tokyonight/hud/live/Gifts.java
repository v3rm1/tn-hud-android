package com.tokyonight.hud.live;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.provider.ContactsContract;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.Locale;

/**
 * Gift ideas per person (pref mindGifts, with the on-device model on). When someone writes that they want, need or would
 * love something ("I really need new running shoes"), Mind notes it in their dossier (pref gf_<lookup key>:
 * "day\tidea\n", at most 12, newest last). A week before their birthday (from the contact card) a notification lists
 * them, once a year. A tap on an idea in the dossier removes it (bought, or no longer wanted). Nothing leaves the phone.
 */
final class Gifts {
    private Gifts() { }
    static final int NOTE_ID = 4711;

    static SharedPreferences sp(Context c) { return Prefs.of(c); }

    /** {idea, day it was said (epoch day)} */
    static ArrayList<String[]> of(Context c, String key) {
        ArrayList<String[]> L = new ArrayList<String[]>();
        if (key == null) return L;
        for (String ln : sp(c).getString("gf_" + key, "").split("\n")) {
            int t = ln.indexOf('\t');
            if (t > 0 && t < ln.length() - 1) L.add(new String[]{ln.substring(t + 1), ln.substring(0, t)});
        }
        return L;
    }

    static void save(Context c, String key, ArrayList<String[]> L) {
        StringBuilder b = new StringBuilder();
        for (int i = Math.max(0, L.size() - 12); i < L.size(); i++) b.append(L.get(i)[1]).append('\t').append(L.get(i)[0]).append('\n');
        sp(c).edit().putString("gf_" + key, b.toString()).apply();
    }

    /** a new idea; false when it is already there */
    static boolean add(Context c, String key, String idea) {
        idea = Bonds.clean(idea);
        if (idea.isEmpty()) return false;
        ArrayList<String[]> L = of(c, key);
        String low = idea.toLowerCase(Locale.ROOT);
        for (String[] g : L) if (g[0].toLowerCase(Locale.ROOT).equals(low)) return false;
        L.add(new String[]{idea, String.valueOf(Days.day(System.currentTimeMillis()))});
        save(c, key, L);
        return true;
    }

    static void remove(Context c, String key, String idea) {
        ArrayList<String[]> L = of(c, key);
        for (int i = L.size() - 1; i >= 0; i--) if (L.get(i)[0].equals(idea)) L.remove(i);
        save(c, key, L);
    }

    /** "said 3 Nov" for a row */
    static String said(String day) {
        try {
            long ms = Long.parseLong(day) * 86400000L;
            return "said " + new java.text.SimpleDateFormat("d MMM", Locale.UK).format(new java.util.Date(ms));
        } catch (Throwable t) { return ""; }
    }

    /** days until the next birthday from "1992-03-14" or "--03-14", or -1 */
    static int daysTo(String v, Calendar now) {
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("^(\\d{4}|-)-?(\\d{2})-(\\d{2})").matcher(v == null ? "" : v.trim());
        if (!m.find()) return -1;
        Calendar t = (Calendar) now.clone();
        t.set(Calendar.HOUR_OF_DAY, 0); t.set(Calendar.MINUTE, 0); t.set(Calendar.SECOND, 0); t.set(Calendar.MILLISECOND, 0);
        Calendar b = (Calendar) t.clone();
        b.set(Calendar.MONTH, Integer.parseInt(m.group(2)) - 1); b.set(Calendar.DAY_OF_MONTH, Integer.parseInt(m.group(3)));
        if (b.before(t)) b.add(Calendar.YEAR, 1);
        return (int) Math.round((b.getTimeInMillis() - t.getTimeInMillis()) / 86400000.0);
    }

    /** AlertJob, once a day: a birthday 7 days or less away for someone with ideas gets one notification a year */
    static void daily(Context c) {
        SharedPreferences p = sp(c);
        int today = Days.day(System.currentTimeMillis());
        if (p.getInt("gfDay", -1) == today || c.checkSelfPermission("android.permission.READ_CONTACTS") != 0) return;
        p.edit().putInt("gfDay", today).apply();
        Calendar now = Calendar.getInstance();
        for (String k : p.getAll().keySet()) {
            if (!k.startsWith("gf_")) continue;
            String key = k.substring(3);
            ArrayList<String[]> L = of(c, key);
            if (L.isEmpty()) continue;
            String[] nb = birthday(c, key);
            if (nb == null) continue;
            int in = daysTo(nb[1], now);
            if (in < 0 || in > 7) continue;
            int year = now.get(Calendar.YEAR) + (in > 0 && now.get(Calendar.DAY_OF_YEAR) + in > now.getActualMaximum(Calendar.DAY_OF_YEAR) ? 1 : 0);
            if (p.getInt("gfTold_" + key, 0) == year) continue;
            p.edit().putInt("gfTold_" + key, year).apply();
            StringBuilder s = new StringBuilder();
            for (int i = L.size() - 1; i >= 0; i--) { if (s.length() > 0) s.append(" · "); s.append(L.get(i)[0]); }
            Intent open = new Intent(c, DossierAct.class).putExtra("uri", android.net.Uri.withAppendedPath(ContactsContract.Contacts.CONTENT_LOOKUP_URI, key).toString());
            Alerts.notify(c, NOTE_ID + (key.hashCode() & 0xFFF), nb[0] + "'s birthday " + (in == 0 ? "today" : in == 1 ? "tomorrow" : "in " + in + " days"),
                    "Gift ideas from your messages: " + s, open);
        }
    }

    /** {name, birthday} for a lookup key, or null */
    static String[] birthday(Context c, String key) {
        android.database.Cursor q = null;
        try {
            q = c.getContentResolver().query(ContactsContract.Data.CONTENT_URI,
                    new String[]{ContactsContract.Data.DISPLAY_NAME, ContactsContract.CommonDataKinds.Event.START_DATE},
                    ContactsContract.Data.LOOKUP_KEY + "=? AND " + ContactsContract.Data.MIMETYPE + "=? AND " + ContactsContract.CommonDataKinds.Event.TYPE + "=?",
                    new String[]{key, ContactsContract.CommonDataKinds.Event.CONTENT_ITEM_TYPE, String.valueOf(ContactsContract.CommonDataKinds.Event.TYPE_BIRTHDAY)}, null);
            return q != null && q.moveToFirst() ? new String[]{q.getString(0), q.getString(1)} : null;
        } catch (Throwable t) { return null; } finally { if (q != null) q.close(); }
    }
}
