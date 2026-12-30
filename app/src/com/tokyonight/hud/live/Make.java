package com.tokyonight.hud.live;

import android.content.Context;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Make me an hour: time wanted on a full day. Every quarter of an hour is tried as the start; what stands in its way is placed anew where it
 * is least trouble, your own events easily, one that someone else called only by asking them, a repeating one or another's calendar not at
 * all; far moves cost more than near ones. The three gentlest ways are offered. ways and parse are pure (MakeTest).
 */
final class Make {
    private Make() { }
    static final long M = 60000L, H = 3600000L, STEP = 15 * M;
    /** cost: how much trouble it is to move; 0 or less: it can't be */
    static final class Ev { final String name; final long at, end; final double cost; long id; String host; Ev(String name, long at, long end, double cost) { this.name = name; this.at = at; this.end = end; this.cost = cost; } }
    static final class Way { long at; double cost; final ArrayList<Ev> moves = new ArrayList<Ev>(); final ArrayList<Long> to = new ArrayList<Long>(); }

    /** the gentlest ways to have len free between from and to. open, close: where a moved event may go */
    static ArrayList<Way> ways(List<Ev> E, long len, long from, long to, long open, long close, int most) {
        ArrayList<Way> all = new ArrayList<Way>();
        next: for (long s = (from + STEP - 1) / STEP * STEP; s + len <= to; s += STEP) {
            Way w = new Way(); w.at = s; ArrayList<long[]> busy = new ArrayList<long[]>(); busy.add(new long[]{s, s + len}); ArrayList<Ev> hit = new ArrayList<Ev>();
            for (Ev e : E) if (e.at < s + len && s < e.end) { if (e.cost <= 0) continue next; hit.add(e); } else busy.add(new long[]{e.at, e.end});
            Collections.sort(hit, new Comparator<Ev>() { public int compare(Ev a, Ev b) { return Double.compare(b.cost * (b.end - b.at), a.cost * (a.end - a.at)); } });
            for (Ev e : hit) {
                long d = e.end - e.at, b = 0; double m = 1e18;
                for (long t = open + ((e.at - open) % STEP + STEP) % STEP; t + d <= close; t += STEP) { boolean free = true; for (long[] x : busy) if (t < x[1] && x[0] < t + d) { free = false; break; } if (!free) continue; double v = e.cost * (1 + 0.7 * Math.abs(t - e.at) / H); if (v < m) { m = v; b = t; } }
                if (b == 0) continue next; w.moves.add(e); w.to.add(b); w.cost += m; busy.add(new long[]{b, b + d});
            }
            all.add(w);
        }
        Collections.sort(all, new Comparator<Way>() { public int compare(Way a, Way b) { int k = Double.compare(a.cost, b.cost); return k != 0 ? k : Long.compare(a.at, b.at); } });
        ArrayList<Way> R = new ArrayList<Way>(); for (Way w : all) { boolean same = false; for (Way o : R) same |= Math.abs(o.at - w.at) < 2 * STEP || !w.moves.isEmpty() && w.moves.equals(o.moves) && w.to.equals(o.to); if (!same) R.add(w); if (R.size() == most) break; }
        return R;
    }
    static String say(Way w) { if (w.moves.isEmpty()) return "nothing has to move"; StringBuilder b = new StringBuilder(); for (int i = 0; i < w.moves.size(); i++) { Ev e = w.moves.get(i); b.append(i == 0 ? "" : ", ").append(e.host != null ? "ask for " : "").append(e.name).append(e.host != null ? " at " : " to ").append(Day.hm(w.to.get(i))); } return b.toString(); }

    static final int ANY = 0, MORNING = 1, AFTERNOON = 2, EVENING = 3; static final String[] WHEN = {"any time", "in the morning", "in the afternoon", "in the evening"}; private static final int[][] HOURS = {{8, 22}, {8, 13}, {12, 18}, {17, 22}};
    private static final Pattern ASK = Pattern.compile("^(?:please )?(?:make|find|free|clear|get)(?: me| up)?(?: some)? (?:time|room|an hour and a half|half an hour|an hour|(?:a |one )?(\\d+(?:[.,]\\d+)?|two|three) ?(h|hours?|min|minutes?))(?: free| for me)?(?: for (\\d+(?:[.,]\\d+)?) ?(h|hours?|min|minutes?))?( today| tomorrow)?(?: (?:in the |this )?(morning|afternoon|evening))?( today| tomorrow)?$");
    /** {minutes, days from today, part of the day}, or null */
    static int[] parse(String line) {
        Matcher m = ASK.matcher(line.trim().toLowerCase(Locale.ROOT).replaceAll("[.!?]+$", "")); if (!m.find()) return null; String l = m.group(); if (m.group(1) == null && m.group(3) == null && l.matches(".*\\b(?:time|room)$") && l.startsWith("get")) return null;
        String n = m.group(1) != null ? m.group(1) : m.group(3), u = m.group(1) != null ? m.group(2) : m.group(4); double v = n == null ? l.contains("hour and a half") ? 1.5 : l.contains("half an hour") ? 0.5 : 1 : n.equals("two") ? 2 : n.equals("three") ? 3 : Double.parseDouble(n.replace(',', '.')); int min = (int) Math.round(u != null && u.startsWith("m") ? v : v * 60);
        if (min < 10 || min > 480) return null; String p = m.group(6); return new int[]{min, l.contains("tomorrow") ? 1 : 0, p == null ? ANY : p.equals("morning") ? MORNING : p.equals("afternoon") ? AFTERNOON : EVENING};
    }

    // ---------------------------------------------------------------- on the phone

    /** blocking: the calendar, and for each event who called it and whether it can be moved */
    static ArrayList<Way> read(Context c, int min, int day, int part) {
        long d = HomeData.dayAt(day), now = System.currentTimeMillis(); ArrayList<Ev> E = new ArrayList<Ev>();
        for (HomeData.Item e : HomeData.eventsOn(c, d)) { if (e.allDay || e.end <= e.at || e.end <= now) continue; String host = Twice.host(c, e.id); Ev x = new Ev(e.title, e.at, e.end, e.at <= now ? 0 : host != null ? 6 : Cal.movable(c, e.id) ? 1.2 : 0); x.id = e.id; x.host = host; E.add(x); }
        long soon = now + 10 * M; return ways(E, min * M, Math.max(soon, d + HOURS[part][0] * H), d + HOURS[part][1] * H, Math.max(soon, d + 8 * H), d + 22 * H, 3);
    }
    /** what the calendar was before, to put it back: {id or -1, start, end}; -1: the block made */
    static ArrayList<long[]> take(Context c, Way w, int min) {
        ArrayList<long[]> back = new ArrayList<long[]>(); long id = Cal.insert(c, "Kept free", w.at, min, null); if (id < 0) return back; back.add(new long[]{-1, id, 0});
        for (int i = 0; i < w.moves.size(); i++) { Ev e = w.moves.get(i); if (e.host == null && Cal.move(c, e.id, w.to.get(i), w.to.get(i) + e.end - e.at) == null) back.add(new long[]{e.id, e.at, e.end}); } return back;
    }
    static void undo(Context c, List<long[]> back) { for (long[] b : back) if (b[0] < 0) c.getContentResolver().delete(android.content.ContentUris.withAppendedId(android.provider.CalendarContract.Events.CONTENT_URI, b[1]), null, null); else Cal.move(c, b[0], b[1], b[2]); }
    static Runnable ask(Context c, Ev e, long to) { return Twice.mail(c, e.host, e.name, "Hello,\n\ncould we move this to " + new java.text.SimpleDateFormat("EEEE d MMMM 'at' HH:mm", Locale.UK).format(new java.util.Date(to)) + "?\n"); }
    static void run(final Context c, String line, final Extra.Out o) {
        final int[] a = parse(line); final boolean[] any = {false}; Trace.later(c, new Extra.Out() {
            public void text(String s) { o.text(s); if (any[0]) o.plate("choose one", new Runnable() { public void run() { c.startActivity(new android.content.Intent(c, TellAct.class).putExtra("which", TellAct.HOUR).putExtra("ask", a).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)); } }); }
            public void plate(String l, Runnable r) { o.plate(l, r); }
        }, new Trace.Work() { public String run() { ArrayList<Way> W = read(c, a[0], a[1], a[2]); if (W.isEmpty()) return "No way to " + Depart.span(a[0]) + " " + (a[1] == 1 ? "tomorrow" : "today") + (a[2] == ANY ? "" : " " + WHEN[a[2]]) + ": what stands there can't be moved."; any[0] = true; StringBuilder b = new StringBuilder("The gentlest ways to " + Depart.span(a[0]) + ":"); for (Way w : W) b.append('\n').append(Day.hm(w.at)).append(" to ").append(Day.hm(w.at + a[0] * M)).append(": ").append(say(w)); return b.toString(); } });
    }
}
