package com.tokyonight.hud.live;

import android.content.Context;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Day replay and recall. Every 15 minutes or so the phone writes one line to files/replay.tsv: when, the place, the app in front,
 * the track playing (14 days). Ask reads it back: "what was I doing tuesday around 3", "what did I do yesterday", and
 * "where did I see the invoice" looks through what Ask's memory, the clipboard history and this log hold. Nothing leaves the phone.
 * The functions that take text are pure (ReplayTest).
 */
final class Replay {
    private Replay() { }

    static final long KEEP = 14L * 86400000L;

    static String line(long at, String place, String app, String track) {
        return at + "\t" + Bonds.clean(place) + "\t" + Bonds.clean(app) + "\t" + Bonds.clean(track);
    }


    static final class Ent { long at; String place, app, track; }

    static ArrayList<Ent> parse(String log) {
        ArrayList<Ent> L = new ArrayList<Ent>();
        for (String ln : (log == null ? "" : log).split("\n")) {
            String[] f = ln.split("\t", -1);
            if (f.length < 4) continue;
            try { Ent e = new Ent(); e.at = Long.parseLong(f[0]); e.place = f[1]; e.app = f[2]; e.track = f[3]; L.add(e); } catch (NumberFormatException bad) { continue; }
        }
        return L;
    }

    /** the log with the new line added and anything older than 14 days dropped */
    static String append(String log, String line, long now) { return append(log, line, now, KEEP); }
    static String append(String log, String line, long now, long keep) {
        StringBuilder b = new StringBuilder();
        for (Ent e : parse(log)) if (now - e.at <= keep) b.append(line(e.at, e.place, e.app, e.track)).append('\n');
        return b.append(line).toString();
    }

    static String describe(Ent e) {
        StringBuilder b = new StringBuilder(Tomorrow.hm(e.at));
        if (!e.place.isEmpty()) b.append(" at ").append(e.place);
        if (!e.app.isEmpty()) b.append(" \u00b7 ").append(e.app);
        if (!e.track.isEmpty()) b.append(" \u00b7 \u266a ").append(e.track);
        return b.toString();
    }

    /** the entry nearest to the time, within 40 minutes; null when there is none */
    static Ent near(String log, long ts) {
        Ent best = null;
        for (Ent e : parse(log)) if (Math.abs(e.at - ts) <= 40 * 60000L && (best == null || Math.abs(e.at - ts) < Math.abs(best.at - ts))) best = e;
        return best;
    }

    /** a day as stretches: the same place and app run together, at most 8, "08:30-12:10 work . maps" */
    static ArrayList<String> day(String log, long dayStart) {
        ArrayList<String> out = new ArrayList<String>();
        Ent first = null, last = null; String key = null;
        for (Ent e : parse(log)) {
            if (e.at < dayStart || e.at >= dayStart + 86400000L) continue;
            String k = e.place + "|" + e.app;
            if (key != null && !k.equals(key)) { out.add(span(first, last)); first = null; }
            if (first == null) first = e;
            last = e; key = k;
        }
        if (first != null) out.add(span(first, last));
        while (out.size() > 8) out.remove(out.size() / 2);
        return out;
    }

    private static String span(Ent a, Ent z) {
        StringBuilder b = new StringBuilder(Tomorrow.hm(a.at));
        if (z.at - a.at >= 10 * 60000L) b.append('\u2013').append(Tomorrow.hm(z.at));
        if (!a.place.isEmpty()) b.append(' ').append(a.place);
        if (!a.app.isEmpty()) b.append(" \u00b7 ").append(a.app);
        return b.toString();
    }

    // -------------------------------------------------------------------------------------- the question

    static final String[] DAYS = {"sunday", "monday", "tuesday", "wednesday", "thursday", "friday", "saturday"};
    static final Pattern Q = Pattern.compile("^(?:what|where) (?:was i|did i do|were we|have i been)(?: doing| at)?\\s*(.*?)\\??$|^what did i do\\s*(.*?)\\??$");
    static final Pattern CLOCK = Pattern.compile("(?:around|about|at|near)?\\s*(\\d{1,2})(?:[:.](\\d{2}))?\\s*(am|pm)?");

    /** {dayStartMs, minuteOfDay or -1} for "tuesday around 3", "yesterday evening", "today at 9am"; null when q is not such a question or the day is not understood */
    static long[] when(String q, long now) {
        if (q == null) return null;
        String l = q.trim().toLowerCase(Locale.ROOT).replaceAll("[.!?]+$", "");
        Matcher m = Q.matcher(l);
        if (!m.matches()) return null;
        String w = (m.group(1) != null ? m.group(1) : m.group(2)).trim();
        Calendar k = Calendar.getInstance(); k.setTimeInMillis(now);
        Days.midnight(k);
        long today = k.getTimeInMillis();
        k.setTimeInMillis(now); int dow0 = k.get(Calendar.DAY_OF_WEEK) - 1;
        long day = Long.MIN_VALUE;
        if (w.startsWith("yesterday") || w.startsWith("last night")) { day = today - 86400000L; }
        else if (w.startsWith("today") || w.isEmpty()) day = w.isEmpty() ? Long.MIN_VALUE : today;
        else for (int i = 0; i < 7; i++) if (w.contains(DAYS[i])) { int back = (dow0 - i + 7) % 7; day = today - back * 86400000L; }
        if (day == Long.MIN_VALUE) return null;
        int min = -1;
        if (w.contains("morning")) min = 9 * 60; else if (w.contains("afternoon")) min = 15 * 60; else if (w.contains("evening")) min = 19 * 60;
        else if (w.contains("night")) min = 22 * 60; else if (w.contains("noon") || w.contains("lunch")) min = 12 * 60;
        String rest = w.replaceAll("yesterday|today|last night|morning|afternoon|evening|night|noon|lunch|on |last ", " ");
        for (String d : DAYS) rest = rest.replace(d, " ");
        Matcher cm = CLOCK.matcher(rest.trim());
        if (cm.find() && !rest.trim().isEmpty()) {
            int h = Integer.parseInt(cm.group(1)), mi = cm.group(2) == null ? 0 : Integer.parseInt(cm.group(2));
            String ap = cm.group(3);
            if (h > 23 || mi > 59) return null;
            if (ap != null) { if (h < 1 || h > 12) return null; h = h % 12 + (ap.equals("pm") ? 12 : 0); }
            else if (h >= 1 && h <= 6) h += 12;                            // "around 3" is the afternoon
            min = h * 60 + mi;
        }
        return new long[]{day, min};
    }

    static final Pattern RECALL = Pattern.compile("^(?:where|when) (?:did i|have i|was it that i) (?:see|saw|read|copy|copied|note|noted|write|wrote|get|got|find|found)(?: that| the| my| a| an)? (.{2,60}?)\\??$|^(?:find|recall) (?:where i (?:saw|read|noted|copied) )(.{2,60}?)\\??$");

    /** "where did I see the invoice" -> "invoice"; null otherwise */
    static String recall(String q) {
        if (q == null) return null;
        Matcher m = RECALL.matcher(q.trim().toLowerCase(Locale.ROOT).replaceAll("[.!]+$", ""));
        if (!m.matches()) return null;
        return (m.group(1) != null ? m.group(1) : m.group(2)).trim();
    }

    // -------------------------------------------------------------------------------------- the phone (glue)

    private static volatile long wroteAt;

    static String file(Context c) { return "replay.tsv"; }

    static synchronized void tick(Context c) {
        long now = System.currentTimeMillis();
        if (now - wroteAt < 14 * 60000L) return;
        wroteAt = now;
        try {
            String place = "";
            android.location.Location l = Places.fix;
            String p = Places.at(c, l);
            if (p != null) place = p; else { Habits.Place hp = Habits.at(c, l); if (hp != null && hp.name != null) place = hp.name; }
            String app = lastApp(c), track = Link.mediaActive() && Link.mTitle != null && Link.mState == 3 ? Link.mTitle : "";
            if (place.isEmpty() && app.isEmpty() && track.isEmpty()) return;
            String old = read(c);
            java.io.FileOutputStream o = c.openFileOutput(file(c), Context.MODE_PRIVATE);
            try { o.write(append(old, line(now, place, app, track), now, NoteLog.longer(c) ? 60 * 86400000L : KEEP).getBytes("UTF-8")); } finally { o.close(); }
        } catch (Throwable e) { Incidents.fail(c, "replay", e); }
    }

    static String read(Context c) {
        try {
            java.io.FileInputStream in = c.openFileInput(file(c));
            try {
                java.io.ByteArrayOutputStream b = new java.io.ByteArrayOutputStream();
                byte[] buf = new byte[4096];
                int n;
                while ((n = in.read(buf)) > 0) b.write(buf, 0, n);
                return b.toString("UTF-8");
            } finally {
                in.close();
            }
        } catch (java.io.FileNotFoundException none) { return ""; }
        catch (Throwable e) { Incidents.fail(c, "replay read", e); return ""; }
    }

    /** the app that came to the front last in the past 15 minutes (not TN-HUD or the launcher), by its label */
    static String lastApp(Context c) {
        try {
            android.app.usage.UsageStatsManager um = (android.app.usage.UsageStatsManager) c.getSystemService(Context.USAGE_STATS_SERVICE);
            if (um == null) return "";
            long now = System.currentTimeMillis();
            android.app.usage.UsageEvents ev = um.queryEvents(now - 15 * 60000L, now);
            android.app.usage.UsageEvents.Event e = new android.app.usage.UsageEvents.Event();
            String pkg = "";
            while (ev.hasNextEvent()) {
                ev.getNextEvent(e);
                if (e.getEventType() == android.app.usage.UsageEvents.Event.MOVE_TO_FOREGROUND && !e.getPackageName().equals(c.getPackageName()) && !e.getPackageName().contains("launcher") && !e.getPackageName().contains("systemui")) pkg = e.getPackageName();
            }
            if (pkg.isEmpty()) return "";
            try { return c.getPackageManager().getApplicationLabel(c.getPackageManager().getApplicationInfo(pkg, 0)).toString().toLowerCase(Locale.ROOT); } catch (Throwable bad) { return pkg; }
        } catch (Throwable e) { return ""; }
    }

    /** Ask: the replay and the recall; null when q is neither */
    static String answer(Context c, String q) {
        long now = System.currentTimeMillis();
        long[] w = when(q, now);
        if (w != null) {
            String log = read(c);
            if (log.isEmpty()) return "Nothing recorded yet: the replay writes a line every 15 minutes, for 14 days.";
            if (w[1] >= 0) {
                Ent e = near(log, w[0] + w[1] * 60000L);
                return e == null ? "Nothing recorded within 40 minutes of that." : describe(e);
            }
            ArrayList<String> D = day(log, w[0]);
            if (D.isEmpty()) return "Nothing recorded that day.";
            StringBuilder b = new StringBuilder();
            for (String s : D) b.append(s).append('\n');
            return b.toString().trim();
        }
        String topic = recall(q);
        if (topic != null) {
            StringBuilder b = new StringBuilder();
            try {
                Rag.Result r = Rag.context(c, topic, true, false);
                if (r != null) for (RagIndex.Hit h : r.hits) {
                    if (b.length() > 0) b.append('\n');
                    b.append(Rag.label(h.doc.src)).append(h.doc.when > 0 ? " \u00b7 " + Tomorrow.hm(h.doc.when) : "").append(": ").append(h.doc.title.isEmpty() ? snip(h.doc.text) : h.doc.title);
                }
            } catch (Throwable e) { Incidents.fail(c, "recall", e); }
            String low = topic.toLowerCase(Locale.ROOT);
            for (ClipVault.Entry e : ClipVault.list(c)) if (!e.sensitive && e.text.toLowerCase(Locale.ROOT).contains(low)) {
                if (b.length() > 0) b.append('\n');
                b.append("copied \u00b7 ").append(Tomorrow.hm(e.at)).append(": ").append(snip(e.text));
                break;
            }
            for (Ent e : parse(read(c))) if (e.track.toLowerCase(Locale.ROOT).contains(low) || e.app.contains(low)) {
                if (b.length() > 0) b.append('\n');
                b.append("replay \u00b7 ").append(describe(e));
                break;
            }
            return b.length() == 0 ? "Nothing on this phone mentions \"" + topic + "\"." : b.toString();
        }
        return null;
    }

    private static String snip(String s) { String t = s.replace('\n', ' ').trim(); return t.length() > 80 ? t.substring(0, 79) + "\u2026" : t; }
}
