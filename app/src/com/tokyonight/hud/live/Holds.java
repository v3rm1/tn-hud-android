package com.tokyonight.hud.live;

import android.content.Context;
import android.content.Intent;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Pop-ups of one app, or of one person in it, that wait until an hour of the day: from 5:00 on nothing of theirs comes down, at the hour
 * one card says what came. The notifications stay in the panel and make the sound they always made; calls, alarms and reminders are never
 * held. "hold teams until 12:00", "holds", "release teams". Pref hdApps: "app TAB who TAB hour" lines, the app by its name. Also set by
 * Pulled and Hindsight. parse, list and waits are pure (HindsightTest).
 */
final class Holds {
    private Holds() { }
    static final int FROM = 5;

    static final class Hold { String app, who; int hour; }

    /** {"add", app, hour}, {"list"} or {"release", app}; null for something else */
    static String[] parse(String line) {
        String l = line.trim().replaceAll("[.!?]+$", ""), s = l.toLowerCase(Locale.ROOT);
        if (s.matches("(?:holds|my holds|what is held)")) return new String[]{"list"};
        Matcher m = Pattern.compile("(?i)^hold (?:back )?(.{2,30}?) (?:until|till) (\\d{1,2})(?::00)?$").matcher(l);
        if (m.find()) { int h = Integer.parseInt(m.group(2)); return h <= FROM || h > 23 ? null : new String[]{"add", m.group(1), String.valueOf(h)}; }
        m = Pattern.compile("(?i)^(?:release|stop holding) (.{2,30})$").matcher(l);
        return m.find() ? new String[]{"release", m.group(1)} : null;
    }

    static ArrayList<Hold> list(String s) {
        ArrayList<Hold> L = new ArrayList<Hold>();
        for (String l : s.split("\n")) {
            String[] f = l.split("\t", -1);
            if (f.length != 3) continue;
            Hold h = new Hold();
            h.app = f[0];
            h.who = f[1];
            h.hour = Integer.parseInt(f[2]);
            L.add(h);
        }
        return L;
    }

    /** the hour this one waits for, or -1 */
    static int waits(List<Hold> L, String app, String who, int hour) {
        for (Hold h : L) if (h.app.equalsIgnoreCase(app) && (h.who.isEmpty() || h.who.equalsIgnoreCase(who == null ? "" : who)) && hour >= FROM && hour < h.hour) return h.hour;
        return -1;
    }

    // ---------------------------------------------------------------- on the phone

    static ArrayList<Hold> all(Context c) { return list(Prefs.str(c, "hdApps", "")); }
    private static void save(Context c, List<Hold> L) {
        StringBuilder b = new StringBuilder();
        for (Hold h : L) b.append(h.app).append('\t').append(h.who).append('\t').append(h.hour).append('\n');
        Prefs.of(c).edit().putString("hdApps", b.toString()).apply();
    }

    static synchronized String add(Context c, String app, String who, int hour) {
        Hold h = new Hold();
        h.app = NoteLog.clean(app);
        h.who = who == null || who.equalsIgnoreCase(app) ? "" : NoteLog.clean(who);
        h.hour = hour;
        ArrayList<Hold> L = all(c);
        for (int i = L.size() - 1; i >= 0; i--) if (L.get(i).app.equalsIgnoreCase(h.app) && L.get(i).who.equalsIgnoreCase(h.who)) L.remove(i);
        L.add(h);
        save(c, L);
        return Pulled.name(h.app, h.who) + " waits until " + hour + ":00 each day";
    }

    private static final ArrayList<Object[]> kept = new ArrayList<Object[]>();        // {hour, name}

    /** a pop-up that waits: true, and it is told at its hour */
    static synchronized boolean hold(Context c, Intent i) {
        String app = i.getStringExtra("app"), title = i.getStringExtra("title");
        if (app == null || i.getBooleanExtra("tnUrgent", false)) return false;
        int h = waits(all(c), app, People.sender(title == null ? "" : title), java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY));
        if (h < 0) return false;
        kept.add(new Object[]{h, Pulled.name(app, title)});
        if (kept.size() > 100) kept.remove(0);
        return true;
    }

    /** each minute: {title, text} of the card for what waited until now, or null */
    static synchronized String[] due(int hour) {
        LinkedHashSet<String> who = new LinkedHashSet<String>(); int n = 0;
        for (int i = kept.size() - 1; i >= 0; i--) if (hour >= (Integer) kept.get(i)[0] || hour < FROM) { who.add((String) kept.get(i)[1]); kept.remove(i); n++; }
        if (n == 0) return null;
        StringBuilder b = new StringBuilder(); int k = 0;
        for (String w : who) if (k++ < 5) b.append(b.length() == 0 ? "" : ", ").append(w);
        return new String[]{n + (n == 1 ? " waited until now" : " waited until now"), b + (k > 5 ? " and " + (k - 5) + " more" : "")};
    }

    static void run(Context c, String line, Extra.Out o) {
        String[] p = parse(line);
        ArrayList<Hold> L = all(c);
        if (p[0].equals("add")) {
            String[] ap = NetCut.app(c, p[1]);
            if (ap == null) { o.text("No app called \u201c" + p[1] + "\u201d."); return; }
            o.text(add(c, ap[1], null, Integer.parseInt(p[2])) + ". They stay in the panel and keep their sound; calls and alarms still come. \"release " + ap[1].toLowerCase(Locale.ROOT) + "\" ends it."
                    + (ShadeService.popsActive(c) ? "" : "\nTN-HUD's own pop-ups are off, so Android's still come down: Settings, Notifications, Cards & pop-ups."));
            return;
        }
        if (p[0].equals("release")) {
            int n = 0;
            for (int i = L.size() - 1; i >= 0; i--) if (L.get(i).app.toLowerCase(Locale.ROOT).contains(p[1].toLowerCase(Locale.ROOT)) || L.get(i).who.toLowerCase(Locale.ROOT).contains(p[1].toLowerCase(Locale.ROOT))) { L.remove(i); n++; }
            save(c, L);
            o.text(n == 0 ? "Nothing of \u201c" + p[1] + "\u201d is held." : "Released: " + p[1] + ".");
            return;
        }
        StringBuilder b = new StringBuilder(L.isEmpty() ? "Nothing is held. \"hold teams until 12:00\" does it." : "Held each day:");
        for (Hold h : L) b.append('\n').append(Pulled.name(h.app, h.who)).append(" until ").append(h.hour).append(":00");
        o.text(b.toString());
    }
}
