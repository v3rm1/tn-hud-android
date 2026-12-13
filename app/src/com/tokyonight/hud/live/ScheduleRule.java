package com.tokyonight.hud.live;

import android.content.Context;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.Locale;

/**
 * Scheduled Quiet / Focus Windows (pref "schRules", managed in RoutinesAct):
 * Format per line: "name|startMin|endMin|mode|days|on"
 *   mode = "focus" or "quiet"
 *   days = subset of "1234567" (1=Mon..7=Sun)
 * Checked inside Compose.tick so weekday Deep Work or Evening Quiet windows run automatically.
 */
final class ScheduleRule {
    private ScheduleRule() { }

    static final String PREF = "schRules";
    static final String PREF_APPLIED = "schApplied";

    static final class Rule {
        String name, mode, days;
        int startMin, endMin;
        boolean on;
        String encode() { return name.replace('|', ' ') + "|" + startMin + "|" + endMin + "|" + mode + "|" + days + "|" + (on ? 1 : 0); }
    }

    static ArrayList<Rule> all(Context c) {
        ArrayList<Rule> L = new ArrayList<Rule>();
        for (String ln : Prefs.str(c, PREF, "").split("\n")) {
            Rule r = parse(ln);
            if (r != null) L.add(r);
        }
        return L;
    }

    static Rule parse(String ln) {
        if (ln == null || ln.trim().isEmpty()) return null;
        String[] p = ln.split("\\|", -1);
        if (p.length < 6) return null;
        try {
            Rule r = new Rule();
            r.name = p[0].trim();
            r.startMin = Integer.parseInt(p[1]);
            r.endMin = Integer.parseInt(p[2]);
            r.mode = "focus".equals(p[3]) ? "focus" : "quiet";
            r.days = p[4].trim();
            r.on = "1".equals(p[5]);
            return r;
        } catch (NumberFormatException e) { return null; }
    }

    static void save(Context c, ArrayList<Rule> L) {
        StringBuilder b = new StringBuilder();
        for (Rule r : L) { if (b.length() > 0) b.append('\n'); b.append(r.encode()); }
        Prefs.of(c).edit().putString(PREF, b.toString()).apply();
    }

    static boolean matches(Rule r, int dowMon1, int minuteOfDay) {
        if (r == null || !r.on) return false;
        if (r.days != null && !r.days.isEmpty() && r.days.indexOf((char) ('0' + dowMon1)) < 0) return false;
        if (r.startMin <= r.endMin) return minuteOfDay >= r.startMin && minuteOfDay < r.endMin;
        return minuteOfDay >= r.startMin || minuteOfDay < r.endMin;   // wraps midnight
    }

    static String hm(int m) { return String.format(Locale.US, "%02d:%02d", (m / 60) % 24, m % 60); }

    static void tick(Context c, long now) {
        ArrayList<Rule> L = all(c);
        if (L.isEmpty()) return;
        Calendar k = Calendar.getInstance(); k.setTimeInMillis(now);
        int dow = k.get(Calendar.DAY_OF_WEEK);
        int mon1 = dow == Calendar.SUNDAY ? 7 : dow - 1;
        int min = k.get(Calendar.HOUR_OF_DAY) * 60 + k.get(Calendar.MINUTE);
        Rule hit = null;
        for (Rule r : L) if (matches(r, mon1, min)) { hit = r; break; }
        String prev = Prefs.str(c, PREF_APPLIED, "");
        if (hit != null && !hit.name.equals(prev)) {
            Prefs.of(c).edit().putString(PREF_APPLIED, hit.name).apply();
            int rem = hit.startMin <= hit.endMin ? Math.max(5, hit.endMin - min) : Math.max(5, (1440 - min) + hit.endMin);
            if ("focus".equals(hit.mode)) FocusTimer.start(c, Math.min(180, rem));
            else QuietSheet.start(c, now + rem * 60000L);
        } else if (hit == null && !prev.isEmpty()) {
            Prefs.of(c).edit().remove(PREF_APPLIED).apply();
        }
    }
}
