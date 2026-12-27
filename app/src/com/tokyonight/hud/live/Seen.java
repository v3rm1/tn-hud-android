package com.tokyonight.hud.live;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** What can be done with the text of a screen: a code, a time to meet, an address, a link, a number to call. Pure but for what it calls (SeenTest). */
final class Seen {
    static final int CODE = 0, TIME = 1, PLACE = 2, LINK = 3, PHONE = 4;
    final int kind; final String what, line; final long at;
    Seen(int kind, String what, String line, long at) { this.kind = kind; this.what = what; this.line = line; this.at = at; }

    private static final Pattern CLOCK = Pattern.compile("(?:\\b(at|from|by|till|until|um|ab|bis|gegen|@)\\s+)?\\b([01]?\\d|2[0-3])(?:[:.]([0-5]\\d))\\s*(am|pm|uhr|h)?\\b|\\b(at|um|gegen)\\s+(\\d{1,2})\\s*(am|pm|uhr|o'?clock)?\\b|\\b(\\d{1,2})\\s*(am|pm|uhr)\\b", Pattern.CASE_INSENSITIVE),
            URL = Pattern.compile("https?://[^\\s<>\"')\\]]+", Pattern.CASE_INSENSITIVE), TEL = Pattern.compile("(?<![\\d./:-])(?:\\+|00)?\\d[\\d ()/-]{7,18}\\d(?![\\d./:-])");
    private static final String[][] DAYS = {{"sun", "sonntag"}, {"mon", "montag"}, {"tue", "dienstag"}, {"wed", "mittwoch"}, {"thu", "donnerstag"}, {"fri", "freitag"}, {"sat", "samstag"}};

    /** the start of the day a text names (today, tomorrow, a weekday, a date), or 0 */
    static long day(String s, long now) {
        String l = " " + s.toLowerCase(Locale.ROOT) + " ";
        long d0 = Said.start(now);
        if (l.matches("(?s).*\\W(tomorrow|morgen)\\W.*") && !l.contains("guten morgen")) return add(d0, 1);
        if (l.matches("(?s).*\\W(today|tonight|this evening|heute)\\W.*")) return d0;
        Calendar k = Calendar.getInstance();
        k.setTimeInMillis(now);
        int today = k.get(Calendar.DAY_OF_WEEK) - 1;
        for (int i = 0; i < 7; i++) if (l.matches("(?s).*\\W(" + DAYS[i][0] + "(day|s|sday|nesday|rsday|urday)?|" + DAYS[i][1] + ")\\W.*")) return add(d0, (i - today + 7) % 7 == 0 ? 7 : (i - today + 7) % 7);
        Object[] d = Said.date(s, now); return d == null ? 0 : (Long) d[0];
    }
    private static long add(long d0, int n) { Calendar k = Calendar.getInstance(); k.setTimeInMillis(d0); k.add(Calendar.DAY_OF_YEAR, n); return k.getTimeInMillis(); }

    /** when a line proposes to meet, or 0. A bare time (when a message came) isn't one: it needs a day, or a word like "at" and something said around it */
    static long time(String line, long now) {
        if (line.length() < 6 || line.length() > 180) return 0; Matcher m = CLOCK.matcher(line); long d = day(line, now);
        while (m.find()) {
            int h, i = 0;
            String ap;
            boolean said;
            if (m.group(2) != null) {
                h = Integer.parseInt(m.group(2));
                i = Integer.parseInt(m.group(3));
                ap = m.group(4);
                said = m.group(1) != null || ap != null;
            } else if (m.group(6) != null) {
                h = Integer.parseInt(m.group(6));
                ap = m.group(7);
                said = true;
            } else {
                h = Integer.parseInt(m.group(8));
                ap = m.group(9);
                said = true;
            }
            if (h > 23 || d == 0 && !(said && line.trim().split("\\s+").length >= 3)) continue;
            ap = ap == null ? "" : ap.toLowerCase(Locale.ROOT);
            if (ap.equals("pm") && h < 12) h += 12;
            if (ap.equals("am") && h == 12) h = 0;
            Calendar k = Calendar.getInstance();
            k.setTimeInMillis(d == 0 ? Said.start(now) : d);
            k.set(Calendar.HOUR_OF_DAY, h);
            k.set(Calendar.MINUTE, i);
            if (k.getTimeInMillis() <= now && ap.isEmpty() && h < 12 && (d == 0 || d == Said.start(now))) k.add(Calendar.HOUR_OF_DAY, 12);
            if (k.getTimeInMillis() > now) return k.getTimeInMillis();
        }
        return 0;
    }

    /** the likeliest first, one of each: from the last line up, since that is the newest in a conversation */
    static ArrayList<Seen> in(String text, long now) {
        ArrayList<Seen> L = new ArrayList<Seen>(); String[] ln = text.split("\n"); boolean[] had = new boolean[5];
        for (int i = ln.length - 1; i >= 0; i--) {
            String s = ln[i].replaceFirst("^\\[(BTN|INPUT)\\] ", "").trim();
            if (s.isEmpty()) continue;
            String code = had[CODE] ? null : OtpHelper.extract("", s);
            if (code != null) { had[CODE] = true; L.add(new Seen(CODE, code, s, 0)); continue; }
            long t = had[TIME] ? 0 : time(s, now);
            if (t > 0) { had[TIME] = true; L.add(new Seen(TIME, s, s, t)); }
            String a = had[PLACE] ? null : NoteExtract.findAddress(s);
            if (a != null) { had[PLACE] = true; L.add(new Seen(PLACE, a, s, 0)); }
            Matcher u = had[LINK] ? null : URL.matcher(s);
            if (u != null && u.find()) {
                had[LINK] = true;
                L.add(new Seen(LINK, u.group().replaceAll("[.,;:!?]+$", ""), s, 0));
            } else if (!had[PHONE] && a == null && t == 0) {
                Matcher p = TEL.matcher(s);
                if (p.find() && p.group().matches("^(\\+|0).*") && p.group().replaceAll("\\D", "").length() >= 8) {
                    had[PHONE] = true;
                    L.add(new Seen(PHONE, p.group().trim(), s, 0));
                }
            }
        }
        final int[] rank = {0, 1, 2, 4, 3}; java.util.Collections.sort(L, new java.util.Comparator<Seen>() { public int compare(Seen x, Seen y) { return rank[x.kind] - rank[y.kind]; } }); return L;
    }
}
