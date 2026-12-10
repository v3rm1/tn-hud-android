package com.tokyonight.hud.live;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;

import java.util.ArrayList;
import java.util.Calendar;

/**
 * Once an evening (from 17:00), one notification when people in your groups (Groups) are overdue, that is past their usual
 * rhythm of calls and messages (People.touch): "2 overdue in family: Anna, Ben". A person is mentioned at most once a week.
 * Pref ndOn (Settings › Days & errands). A tap opens the contacts tab on that group; the notification counts for the Dossier
 * entry in the app list (Subs).
 */
final class Nudge {
    private Nudge() { }

    static void daily(Context c) {
        SharedPreferences p = Prefs.of(c);
        if (!p.getBoolean("ndOn", true) || c.checkSelfPermission("android.permission.READ_CONTACTS") != 0) return;
        Calendar now = Calendar.getInstance();
        int today = Days.day(now.getTimeInMillis());
        if (now.get(Calendar.HOUR_OF_DAY) < 17 || p.getInt("ndDay", -1) == today) return;
        p.edit().putInt("ndDay", today).apply();
        ArrayList<String> names = new ArrayList<String>();
        String first = null; int total = 0;
        SharedPreferences.Editor e = p.edit();
        for (String g : Groups.all(c)) {
            ArrayList<String> over = new ArrayList<String>();
            for (String[] r : Groups.rows(c, g)) {
                if (!"1".equals(r[4]) || today - p.getInt("ndTold_" + r[3], -99) < 7) continue;
                over.add(r[0].split("\\s+")[0]); e.putInt("ndTold_" + r[3], today);
            }
            if (over.isEmpty()) continue;
            if (first == null) first = g;
            total += over.size();
            if (names.size() < 2) names.add(over.size() + " in " + g + ": " + android.text.TextUtils.join(", ", over.subList(0, Math.min(3, over.size()))));
        }
        if (first == null) return;
        e.apply();
        Alerts.notify(c, 7950, total + (total == 1 ? " person" : " people") + " overdue", android.text.TextUtils.join(" \u00b7 ", names) + " \u00b7 past your usual rhythm",
                new Intent(c, DialerAct.class).putExtra("tab", "contacts").putExtra("group", first));
    }
}
