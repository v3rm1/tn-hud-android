package com.tokyonight.hud.live;

import android.content.Context;
import android.content.Intent;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Calendar tetris: "find 45 minutes for the dentist this week". The calendar's timed events, 15 minutes of room round each, the
 * day between 08:00 and 19:00: the earliest fit on each day, up to three, from half an hour from now. The first is a plate that opens
 * the calendar's new-event page filled in; "book the second" takes another. find() and parse() are pure (SlotsTest).
 */
final class Slots {
    private Slots() { }

    static final int FROM_MIN = 8 * 60, TO_MIN = 19 * 60, BUFFER = 15;

    /** {duration minutes, rangeFrom, rangeTo (ms)} and the title; null when q is not such a request */
    static final class Req { int dur = 60; String title = ""; long from, to; }

    static final Pattern P = Pattern.compile("^(?:please )?(?:find|book|schedule|fit(?: in)?|make|get me|carve out|block|squeeze in)(?: me)?(?: (?:an? |the )?(?:slot|time|space))? ?(?:(?:for )?(?:(\\d{1,3}) ?(min(?:ute)?s?|m|h(?:ou)?rs?|hours?)|(an hour|half an hour|a? ?quarter of an hour|an hour and a half)))? ?(?:for|to|with)? ?(.*?)\\??$");
    static final Pattern RANGE = Pattern.compile("\\b(today|tomorrow|this week|next week|this afternoon|on (?:monday|tuesday|wednesday|thursday|friday|saturday|sunday))\\b");

    static Req parse(String q, long now) {
        if (q == null) return null;
        String l = q.trim().toLowerCase(Locale.ROOT).replaceAll("[.!]+$", "");
        Matcher m = P.matcher(l);
        if (!m.matches()) return null;
        boolean timeWord = l.matches("^(?:please )?(?:find|book|schedule|fit(?: in)?|make|get me|carve out|block|squeeze in)(?: me)?.*\\b(?:\\d{1,3} ?(?:min|minute|minutes|mins|m|h|hr|hrs|hour|hours)|an hour|half an hour|quarter of an hour|time|slot|space)\\b.*");
        if (!timeWord) return null;
        Req r = new Req();
        if (m.group(1) != null) { int n = Integer.parseInt(m.group(1)); r.dur = m.group(2).startsWith("h") ? n * 60 : n; }
        else if (m.group(3) != null) r.dur = m.group(3).contains("half") ? 30 : m.group(3).contains("quarter") ? 15 : m.group(3).contains("and a half") ? 90 : 60;
        if (r.dur < 5 || r.dur > 480) return null;
        String rest = m.group(4) == null ? "" : m.group(4);
        Calendar k = Calendar.getInstance(); k.setTimeInMillis(now); k.set(Calendar.HOUR_OF_DAY, 0); k.set(Calendar.MINUTE, 0); k.set(Calendar.SECOND, 0); k.set(Calendar.MILLISECOND, 0);
        long today = k.getTimeInMillis(), day = 86400000L;
        r.from = now + 30 * 60000L; r.to = today + 7 * day;
        Matcher rg = RANGE.matcher(rest);
        if (rg.find()) {
            String w = rg.group(1);
            if (w.equals("today") || w.equals("this afternoon")) r.to = today + day;
            else if (w.equals("tomorrow")) { r.from = Math.max(r.from, today + day); r.to = today + 2 * day; }
            else if (w.equals("next week")) { int dow = (k.get(Calendar.DAY_OF_WEEK) + 5) % 7; r.from = today + (7 - dow) * day; r.to = r.from + 7 * day; }
            else if (w.equals("this week")) { int dow = (k.get(Calendar.DAY_OF_WEEK) + 5) % 7; r.to = today + (7 - dow) * day; }
            else for (int i = 0; i < 7; i++) if (w.endsWith(Replay.DAYS[i])) {
                int dow = k.get(Calendar.DAY_OF_WEEK) - 1, ahead = (i - dow + 7) % 7; if (ahead == 0) ahead = 7;
                r.from = Math.max(r.from, today + ahead * day); r.to = today + (ahead + 1) * day;
            }
            rest = (rest.substring(0, rg.start()) + " " + rest.substring(rg.end())).trim();
        }
        r.title = rest.replaceAll("^(?:a |an |the |my |some )", "").replaceAll("\\s+", " ").trim();
        if (r.to <= r.from) r.to = r.from + 7 * day;
        return r;
    }

    /** the earliest fit of dur minutes on each day between from and to, at most max, as {start, end} ms; events {begin, end, allDay} */
    static ArrayList<long[]> find(ArrayList<Tomorrow.Ev> events, int dur, long from, long to, int max) {
        ArrayList<long[]> out = new ArrayList<long[]>();
        Calendar k = Calendar.getInstance(); k.setTimeInMillis(from); k.set(Calendar.HOUR_OF_DAY, 0); k.set(Calendar.MINUTE, 0); k.set(Calendar.SECOND, 0); k.set(Calendar.MILLISECOND, 0);
        ArrayList<Tomorrow.Ev> E = new ArrayList<Tomorrow.Ev>();
        for (Tomorrow.Ev e : events) if (!e.allDay) E.add(e);
        java.util.Collections.sort(E, new java.util.Comparator<Tomorrow.Ev>() { public int compare(Tomorrow.Ev a, Tomorrow.Ev b) { return Long.compare(a.b, b.b); } });
        for (int d = 0; d < 14 && out.size() < max; d++) {
            long ds = k.getTimeInMillis();
            if (ds >= to) break;
            long at = Math.max(ds + FROM_MIN * 60000L, roundUp(from)), end = Math.min(ds + TO_MIN * 60000L, to);
            for (Tomorrow.Ev e : E) {
                long b = e.b - BUFFER * 60000L, f = e.e + BUFFER * 60000L;
                if (f <= at || b >= end) continue;
                if (b - at >= dur * 60000L) break;
                at = Math.max(at, roundUp(f));
            }
            if (end - at >= dur * 60000L) out.add(new long[]{at, at + dur * 60000L});
            k.add(Calendar.DAY_OF_YEAR, 1);
        }
        return out;
    }

    static long roundUp(long t) { long q = 15 * 60000L; return (t + q - 1) / q * q; }

    static String name(long t) {
        Calendar k = Calendar.getInstance(); k.setTimeInMillis(t);
        return new String[]{"Sun", "Mon", "Tue", "Wed", "Thu", "Fri", "Sat"}[k.get(Calendar.DAY_OF_WEEK) - 1] + " " + Tomorrow.hm(t);
    }

    static final Pattern BOOK = Pattern.compile("^book (?:the |option |slot )?(first|1st|1|second|2nd|2|third|3rd|3)(?: one| option| slot)?$");

    /** 0, 1, 2 for "book the second"; -1 otherwise */
    static int bookIndex(String q) {
        if (q == null) return -1;
        Matcher m = BOOK.matcher(q.trim().toLowerCase(Locale.ROOT));
        if (!m.matches()) return -1;
        String w = m.group(1);
        return w.startsWith("f") || w.equals("1") || w.equals("1st") ? 0 : w.startsWith("s") || w.startsWith("2") ? 1 : 2;
    }

    // ---------------------------------------------------------------------------------------------- the phone (glue)

    private static volatile ArrayList<long[]> last = new ArrayList<long[]>(); private static volatile String lastTitle = "";

    static ArrayList<Tomorrow.Ev> read(Context c, long from, long to) {
        ArrayList<Tomorrow.Ev> L = new ArrayList<Tomorrow.Ev>();
        if (c.checkSelfPermission("android.permission.READ_CALENDAR") != 0) return L;
        android.database.Cursor k = null;
        try {
            android.net.Uri.Builder u = android.provider.CalendarContract.Instances.CONTENT_URI.buildUpon();
            android.content.ContentUris.appendId(u, from - 86400000L); android.content.ContentUris.appendId(u, to + 86400000L);
            k = c.getContentResolver().query(u.build(), new String[]{android.provider.CalendarContract.Instances.TITLE, android.provider.CalendarContract.Instances.BEGIN, android.provider.CalendarContract.Instances.END, android.provider.CalendarContract.Instances.ALL_DAY}, null, null, android.provider.CalendarContract.Instances.BEGIN);
            while (k != null && k.moveToNext() && L.size() < 400) L.add(new Tomorrow.Ev(k.getLong(1), k.getLong(2), k.getInt(3) == 1, k.getString(0)));
        } catch (Throwable e) { Incidents.fail(c, "slots calendar", e); } finally { if (k != null) k.close(); }
        return L;
    }

    static void plate(final Context c, Extra.Out o, final long[] s, final String title) {
        o.plate("BOOK " + name(s[0]).toUpperCase(Locale.ROOT), new Runnable() { public void run() {
            try {
                c.startActivity(new Intent(Intent.ACTION_INSERT).setData(android.provider.CalendarContract.Events.CONTENT_URI)
                        .putExtra(android.provider.CalendarContract.EXTRA_EVENT_BEGIN_TIME, s[0]).putExtra(android.provider.CalendarContract.EXTRA_EVENT_END_TIME, s[1])
                        .putExtra("title", title.isEmpty() ? "" : title).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            } catch (Throwable e) { Incidents.fail(c, "slots book", e); }
        } });
    }

    static void run(Context c, String q, Extra.Out o) {
        int bi = bookIndex(q);
        if (bi >= 0) {
            ArrayList<long[]> L = last;
            if (bi >= L.size()) { o.text("No such option. Ask \"find 45 minutes for ...\" first."); return; }
            o.text("Opening the calendar for " + name(L.get(bi)[0]) + "."); plate(c, o, L.get(bi), lastTitle); return;
        }
        long now = System.currentTimeMillis();
        Req r = parse(q, now);
        if (r == null) { o.text("Nothing to work out."); return; }
        if (c.checkSelfPermission("android.permission.READ_CALENDAR") != 0) { o.text("The calendar permission is off: ask \"fix it\"."); return; }
        ArrayList<long[]> S = find(read(c, r.from, r.to), r.dur, r.from, r.to, 3);
        last = S; lastTitle = r.title;
        if (S.isEmpty()) { o.text("No " + r.dur + " minute gap between 08:00 and 19:00 in that time."); return; }
        StringBuilder b = new StringBuilder(r.dur + " minutes" + (r.title.isEmpty() ? "" : " for " + r.title) + ":\n");
        for (int i = 0; i < S.size(); i++) b.append(i + 1).append(". ").append(name(S.get(i)[0])).append('\u2013').append(Tomorrow.hm(S.get(i)[1])).append('\n');
        if (S.size() > 1) b.append("say \"book the second\" for another");
        o.text(b.toString().trim()); plate(c, o, S.get(0), r.title);
    }
}
