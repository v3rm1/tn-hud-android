package com.tokyonight.hud.live;

import android.content.Context;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The best hour for a thing: two or three times in the next seven days that suit it, each with why. By when you finish such things (Doing), the
 * rain where that matters and is known, and, for an errand, whether you are out for something else anyway. parse and pick are pure (WeekTest).
 */
final class Best {
    private Best() { }
    private static final long M = 60000L, H = 3600000L;
    private static final Pattern ASK = Pattern.compile("^(?:what(?:'s| is) )?(?:the |a )?(?:best|good) (?:hour|time|moment) (?:for|to) (.+)$|^when (?:should|could|can) i (?!leave\\b|go to (?:bed|sleep)\\b|sleep\\b|wake\\b|get up\\b|be\\b|set off\\b)(.+)$");
    static final Pattern OUT = Pattern.compile("(?iu)\\b(run|jog|walk|hike|bike|cycle|garden|photos?|picnic|wash the car|swim|laufen|joggen|spazier\\w*|rad\\w*)\\b"), ERRAND = Pattern.compile("(?iu)\\b(buy|shop|pick up|collect|post|parcel|bank|pharmacy|return|drop off|get|kaufen|abholen|apotheke|paket)\\b");
    /** what the best hour is asked for, or null */
    static String parse(String line) { Matcher m = ASK.matcher(line.trim().toLowerCase(java.util.Locale.ROOT).replaceAll("[?.!]+$", "")); return !m.find() ? null : (m.group(1) != null ? m.group(1) : m.group(2)).replaceFirst("^(?:the |my |a )", "").trim(); }

    static final class Slot { long at; double worth; String why; }
    /** how likely rain is at a time in per cent, -1 when not known */
    interface Rain { float at(long t); }

    /** up to three, no two of the same part of a day. out: {start, end} of what takes you out of the house; usual: enough is known of when you do things */
    static ArrayList<Slot> pick(String what, long len, List<long[]> free, List<long[]> out, Solve.Suits s, Rain rain, boolean usual) {
        ArrayList<Slot> all = new ArrayList<Slot>(), R = new ArrayList<Slot>(); boolean air = OUT.matcher(what).find(), errand = ERRAND.matcher(what).find(); Solve.Task t = new Solve.Task(what, len, 0); long first = free.isEmpty() ? 0 : free.get(0)[0];
        for (long[] g : free) for (long at = g[0]; at + len <= g[1]; at += 2 * Solve.STEP) {
            Slot x = new Slot(); x.at = at; double w = s.at(t, at + len / 2); x.why = usual && w >= 1.3 ? "when you usually finish such things" : "";
            if (air) { float r = rain.at(at + len / 2); if (r >= 50) w *= 0.3; else if (r >= 0 && r < 20) { w *= 1.25; x.why = add(x.why, "likely dry"); } int m = Usual.minute(at); if (m < 420 || m > 1200) w *= 0.6; }
            if (errand) for (long[] e : out) if (Math.abs(at - e[1]) <= 25 * M || Math.abs(at + len - e[0]) <= 25 * M) { w *= 1.4; x.why = add(x.why, "you are out then anyway"); break; }
            if (g[1] - g[0] >= 2 * len + H) x.why = add(x.why, Depart.span((g[1] - g[0]) / M) + " free");
            x.worth = w * (1 - 0.03 * (at - first) / (24.0 * H)); all.add(x);
        }
        Collections.sort(all, new Comparator<Slot>() { public int compare(Slot a, Slot b) { int k = Double.compare(b.worth, a.worth); return k != 0 ? k : Long.compare(a.at, b.at); } });
        for (Slot x : all) { boolean near = false; for (Slot o : R) near |= Math.abs(o.at - x.at) < 5 * H; if (!near) R.add(x); if (R.size() == 3) break; }
        return R;
    }
    private static String add(String a, String b) { return a.isEmpty() ? b : a + ", " + b; }

    // ---------------------------------------------------------------- on the phone

    static void run(final Context c, final String line, final Extra.Out o) {
        final String what = parse(line); final long len = DayPlan.length(what); final long[] first = {0};
        Trace.later(c, new Extra.Out() {
            public void text(String s) { o.text(s); final long at = first[0]; if (at > 0) o.plate("put it in, " + when(at), new Runnable() { public void run() { DayPlan.block(c, what, at, at + len); } }); }
            public void plate(String label, Runnable act) { o.plate(label, act); }
        }, new Trace.Work() { public String run() {
            ArrayList<HomeData.Item> ev = new ArrayList<HomeData.Item>(); ArrayList<long[]> free = Solve.free(c, System.currentTimeMillis(), ev), out = new ArrayList<long[]>(); for (HomeData.Item e : ev) if (EventSheet.isPhysicalLoc(e.loc)) out.add(new long[]{e.at, e.end});
            final HudRenderer.Data d = HudBus.data; boolean usual = Doing.all(c).size() >= Doing.LEAST;
            ArrayList<Slot> L = pick(what, len, free, out, Solve.suits(c), new Rain() { public float at(long t) { return d == null || d.hrT == null || d.hrPop == null || d.hrT.length == 0 || t > d.hrT[d.hrT.length - 1] || t < d.hrT[0] ? -1 : Figure.at(d.hrT, d.hrPop, t); } }, usual);
            if (L.isEmpty()) return "No free stretch of " + Depart.span(len / M) + " in the next seven days.";
            StringBuilder b = new StringBuilder("For \u201c" + what + "\u201d, " + Depart.span(len / M) + ":"); for (Slot x : L) b.append('\n').append(when(x.at)).append(x.why.isEmpty() ? "" : ": " + x.why);
            first[0] = L.get(0).at; return b.append(usual ? "" : "\nOnce you have ticked off five tasks, your own hours count too.").toString();
        } });
    }
    static String when(long t) { return t < HomeData.dayAt(1) ? "today " + Day.hm(t) : t < HomeData.dayAt(2) ? "tomorrow " + Day.hm(t) : new java.text.SimpleDateFormat("EEEE HH:mm", java.util.Locale.UK).format(new java.util.Date(t)); }
}
