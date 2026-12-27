package com.tokyonight.hud.live;

import android.content.Context;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Questions that need two sources: "who was I with when I was at the dentist", "what was playing on the walk after the concert", "how
 * much did I spend on the day I met Mia", "how do I sleep after climbing". The second half names a moment, which is looked up on the
 * timeline (Trace); the first half is then answered from what lies around it. The answer says which moment it took and where from, so a
 * wrong one shows. No model is used. parse, find, tell and compare are pure (JoinedTest).
 */
final class Joined {
    private Joined() { }

    static final int WHO = 0, WHERE = 1, DOING = 2, SPENT = 3, PLAYING = 4, WALKED = 5, PHOTOS = 6, WHEN = 7;
    static final int ON = 0, BEFORE = 1, AFTER = 2, DAY = 3;
    private static final long M = Trace.M, H = Trace.H;

    /** ask: what is wanted; rel: where from the moment; kinds: what the moment can be; words: what names it; walk: the walk before or after it is meant */
    static final class Q { int ask, rel, kinds; ArrayList<String> words; String said; int walk = -1; String usual; }

    private static final String[] ASKS = {
            "who was i with|who was there|who (?:called|wrote|rang)(?: me)?|who did i (?:talk|speak|write) to",
            "where was i",
            "what was i doing|what did i do|what happened",
            "how much did i (?:spend|pay)|what did i (?:spend|pay|buy)",
            "what was (?:playing|on)|what (?:song|music|track) was (?:playing|on)|what (?:was i listening|did i listen) to",
            "how (?:far|much) did i (?:walk|run)|did i walk",
            "what (?:photos|pictures) did i take|how many (?:photos|pictures) did i take|show (?:me )?the (?:photos|pictures) i took",
            "when was the last time|when did i last|when was i last"};
    private static final Pattern REL = Pattern.compile("^(right after|after|before|when|while|during|on the day of|on the day when|on the day that|on the day|the day|on the evening of|on) (.+)$");
    private static final Pattern USUAL = Pattern.compile("^how (?:well |much |long |far |many steps )?do i (sleep|spend|walk|use (?:my|the) phone) (?:after|when|on days (?:with|when|of|at)|when i have) (.+)$");
    private static final HashSet<String> SMALL = new HashSet<String>(Arrays.asList(("the a an my our his her i we me was were am is did had have has at in on to of from with for and that this last time been go went going "
            + "bought buy paid pay spent called call rang spoke talked saw see met meet visited visit listened heard played walked ran").split(" ")));

    static Q parse(String line) {
        String l = line.trim().toLowerCase(Locale.ROOT).replaceAll("[?!.]+$", "").replaceAll("\\s+", " ");
        Matcher m = USUAL.matcher(l);
        if (m.matches()) {
            Q q = new Q();
            q.usual = m.group(1).startsWith("use") ? "screen" : m.group(1);
            q.said = m.group(2);
            q.words = words(q.said);
            q.kinds = Trace.EVENT | Trace.AT | Trace.CALL | Trace.PAY;
            return q.words.isEmpty() ? null : q;
        }
        for (int i = 0; i < ASKS.length; i++) {
            m = Pattern.compile("^(?:and )?(?:" + ASKS[i] + ") (.+)$").matcher(l);
            if (!m.matches()) continue;
            Q q = new Q();
            q.ask = i;
            String rest = m.group(1);
            if (i != WHEN) {
                Matcher r = REL.matcher(rest);
                if (!r.matches()) return null;
                String w = r.group(1);
                rest = r.group(2);
                q.rel = w.endsWith("after") ? AFTER : w.equals("before") ? BEFORE : w.contains("day") || w.contains("evening") ? DAY : ON;
                if (w.equals("on") && !rest.matches("(?:the |my )?(?:walk|run|ride|hike).*")) return null;        // "on tuesday": the replay's
                r = Pattern.compile("^(?:the |my )?(?:walk|run|ride|hike) (after|before) (.+)$").matcher(rest);
                if (r.matches()) { q.walk = r.group(1).equals("after") ? AFTER : BEFORE; rest = r.group(2); }
            }
            if (rest.matches("(?:\\d.*|noon|midnight|today|yesterday|tomorrow|lunch|last (?:week|night|month|year)|this .*|(?:mon|tues|wednes|thurs|fri|satur|sun)day.*)")) return null;    // a time, not a moment
            q.said = rest;
            q.words = words(rest);
            q.kinds = kinds(rest);
            boolean walk = rest.matches(".*\\b(?:walk|walked|run|ran|ride|hike|hiked)\\b.*") && q.walk < 0;
            if (walk) { q.kinds = Trace.WALK; q.words.removeAll(Arrays.asList("walk", "run", "ride", "hike", "hiked")); }
            return q.words.isEmpty() && !walk ? null : q;
        }
        return null;
    }

    /** what the words can name, from the verb in them */
    private static int kinds(String s) {
        if (s.matches(".*\\b(?:bought|paid|spent|pay|buy)\\b.*")) return Trace.PAY | Trace.NOTE;
        if (s.matches(".*\\b(?:called|call|rang|spoke|talked)\\b.*")) return Trace.CALL;
        if (s.matches(".*\\b(?:wrote|messaged|texted)\\b.*")) return Trace.WROTE;
        if (s.matches(".*\\b(?:listened|heard|played)\\b.*")) return Trace.PLAY;
        if (s.matches(".*\\b(?:saw|met|see|meet)\\b.*")) return Trace.EVENT;
        if (s.matches(".*\\b(?:at|visited|went to)\\b.*")) return Trace.EVENT | Trace.AT | Trace.PAY;
        return Trace.EVENT | Trace.AT | Trace.PAY | Trace.CALL;
    }

    static ArrayList<String> words(String s) {
        ArrayList<String> L = new ArrayList<String>();
        for (String w : s.toLowerCase(Locale.ROOT).split("[^\\p{L}\\p{N}]+")) if (w.length() > 1 && !SMALL.contains(w) && !L.contains(w)) L.add(w);
        return L;
    }

    /** every word is in the text, whole or as the start of one */
    static boolean has(String text, List<String> words) {
        String[] T = text.toLowerCase(Locale.ROOT).split("[^\\p{L}\\p{N}]+");
        for (String w : words) {
            boolean in = false;
            for (String t : T) in |= t.equals(w) || w.length() > 3 && t.startsWith(w);
            if (!in) return false;
        }
        return true;
    }

    /** the moments the words can mean, the newest first; none that is still to come */
    static ArrayList<Trace.Bit> find(List<Trace.Bit> L, Q q, long now) {
        ArrayList<Trace.Bit> R = new ArrayList<Trace.Bit>();
        for (int i = L.size() - 1; i >= 0; i--) {
            Trace.Bit x = L.get(i);
            if ((x.kind & q.kinds) != 0 && x.at <= now && has(x.what + " " + x.more, q.words)) R.add(x);
        }
        return R;
    }

    /** the span to look at: {from, to} */
    static long[] span(Q q, Trace.Bit x, long dayStart) {
        long end = Math.max(x.end, x.at + H);
        return q.rel == DAY ? new long[]{dayStart, dayStart + Trace.D - 1} : q.rel == AFTER ? new long[]{x.end + 1, x.end + 3 * H} : q.rel == BEFORE ? new long[]{x.at - 3 * H, x.at - 1}
                : new long[]{x.at - (x.end > x.at ? 0 : 45 * M), end};
    }

    // ---------------------------------------------------------------- saying it

    private static String hm(long t, Locale l) { return new SimpleDateFormat("HH:mm", l).format(new Date(t)); }
    static String when(long t, Locale l) { return new SimpleDateFormat("EEE d MMM HH:mm", l).format(new Date(t)); }
    static String source(int kind) {
        return kind == Trace.EVENT ? "calendar" : kind == Trace.CALL ? "call log" : kind == Trace.PAY ? "payments" : kind == Trace.WALK ? "your walks" : kind == Trace.AT ? "places" : kind == Trace.PLAY ? "music log" : "notifications";
    }

    /** the answer from what lies in the span; around: everything in it, with: who the calendar names for events in it, by id */
    static String tell(Q q, List<Trace.Bit> around, Map<Long, List<String>> with, Locale l) {
        StringBuilder b = new StringBuilder();
        LinkedHashSet<String> a = new LinkedHashSet<String>();
        double sum = 0; int n = 0;
        for (Trace.Bit x : around) {
            if (q.ask == WHO) {
                if (x.kind == Trace.EVENT) { List<String> p = with.get(x.id); a.add(x.what + (p == null || p.isEmpty() ? "" : ", with " + join(p, 6)) + " (calendar)"); }
                else if (x.kind == Trace.CALL && !x.more.equals("missed")) a.add(x.what + ": " + x.more + " at " + hm(x.at, l));
                else if (x.kind == Trace.WROTE) a.add(x.what + " wrote in " + x.more);
            } else if (q.ask == WHERE) {
                if (x.kind == Trace.AT) a.add(x.what + ", from " + hm(x.at, l));
                else if (x.kind == Trace.EVENT && !x.more.isEmpty()) a.add(x.more.replace('\n', ' ') + " (the calendar's place for " + x.what + ")");
                else if (x.kind == Trace.PAY) a.add("paid at " + x.what + " at " + hm(x.at, l));
            } else if (q.ask == SPENT && x.kind == Trace.PAY) {
                a.add(String.format(l, "%.2f %s at %s, %s", x.n, x.more.equals("EUR") ? "\u20ac" : x.more, x.what.isEmpty() ? "a shop" : x.what, hm(x.at, l)));
                if (x.more.equals("EUR")) { sum += x.n; n++; }
            } else if (q.ask == PLAYING && x.kind == Trace.PLAY) a.add(hm(x.at, l) + "  " + x.what + ", " + x.more);
            else if (q.ask == WALKED && x.kind == Trace.WALK) { a.add(String.format(l, "%s of %.1f km from %s", x.what, x.n, hm(x.at, l))); sum += x.n; n++; }
            else if (q.ask == PHOTOS && x.kind == Trace.PHOTO) n++;
            else if (q.ask == DOING && x.kind != Trace.NOTE && x.kind != Trace.PHOTO && x.kind != Trace.PLAY && x.kind != Trace.WROTE)
                a.add(hm(x.at, l) + "  " + (x.kind == Trace.PAY ? String.format(l, "paid %.2f at %s", x.n, x.what) : x.kind == Trace.CALL ? x.more + ": " + x.what : x.kind == Trace.WALK ? String.format(l, "%s, %.1f km", x.what, x.n) : x.kind == Trace.AT ? "at " + x.what : x.what));
        }
        if (q.ask == PHOTOS) return n == 0 ? "No photo from then." : n + (n == 1 ? " photo." : " photos.");
        if (a.isEmpty()) return q.ask == WHO ? "Nothing on the phone says who." : q.ask == SPENT ? "No payment then." : q.ask == PLAYING ? "Nothing was playing then, or it was not logged." : q.ask == WALKED ? "No walk kept from then." : "Nothing is kept from then.";
        int k = 0;
        for (String s : a) { if (k++ >= 8) { b.append("\nand ").append(a.size() - 8).append(" more"); break; } b.append(b.length() == 0 ? "" : "\n").append(s); }
        if (n > 1) b.append(String.format(l, q.ask == SPENT ? "\nTogether %.2f \u20ac." : "\nTogether %.1f km.", sum));
        return b.toString();
    }

    private static String join(List<String> L, int most) {
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < L.size() && i < most; i++) b.append(i == 0 ? "" : ", ").append(L.get(i));
        return b.append(L.size() > most ? " and " + (L.size() - most) + " more" : "").toString();
    }

    /** a figure on the days with something against the other days of the same sort (weekday or weekend) */
    static String compare(String what, String said, List<Double> with, List<Double> without) {
        if (with.size() < 3) return with.isEmpty() ? "No day with \u201c" + said + "\u201d among the days kept." : "Only " + with.size() + (with.size() == 1 ? " day" : " days") + " with \u201c" + said + "\u201d so far; three are needed.";
        if (without.size() < 5) return "Too few other days to compare with yet.";
        double a = Trace.median(with), b = Trace.median(without);
        String unit = what.equals("spend") ? " \u20ac" : what.equals("walk") ? " steps" : "";
        String x = unit.isEmpty() ? time(a) : Math.round(a) + unit, y = unit.isEmpty() ? time(b) : Math.round(b) + unit;
        return "Usually " + x + (what.equals("sleep") ? " of sleep the night after" : what.equals("screen") ? " on the phone" : "") + ", against " + y + " otherwise.\nFrom " + with.size() + " days with \u201c" + said + "\u201d and " + without.size() + " without, weekdays and weekends kept apart. It says what goes together, not why.";
    }
    private static String time(double min) { int m = (int) Math.round(min); return m / 60 + " h " + m % 60; }

    // ---------------------------------------------------------------- on the phone

    static void run(final Context c, String line, Extra.Out o) {
        final Q q = parse(line);
        Trace.later(c, o, new Trace.Work() { public String run() { return q.usual != null ? usual(c, q) : answer(c, q); } });
    }

    static String answer(Context c, Q q) {
        long now = System.currentTimeMillis(); Locale l = Locale.UK;
        ArrayList<Trace.Bit> F = find(Trace.read(c, q.kinds, now - 400 * Trace.D, now), q, now);
        if (F.isEmpty()) return "Nothing on the phone matches \u201c" + q.said + "\u201d." + ((q.kinds & Trace.PAY) != 0 && (q.kinds & Trace.EVENT) == 0 ? " A payment only names the shop, not what you bought: try the shop." : "");
        Trace.Bit x = F.get(0);
        String head = (x.kind == Trace.WALK ? "Your last " + x.what : x.what.isEmpty() ? source(x.kind) : x.what) + ", " + when(x.at, l) + " (" + source(x.kind) + ")";
        if (q.ask == WHEN) {
            StringBuilder b = new StringBuilder(head);
            for (int i = 1; i < F.size() && i < 4; i++) b.append(i == 1 ? "\nBefore that: " : "; ").append(when(F.get(i).at, l));
            return b.append('.').toString();
        }
        if (q.walk >= 0) {
            Trace.Bit w = null;
            for (Trace.Bit y : Trace.read(c, Trace.WALK, x.at - 12 * H, x.end + 12 * H)) if (q.walk == AFTER ? w == null && y.at >= x.end - 10 * M : y.end <= x.at + 10 * M) w = y;
            if (w == null) return head + "\nNo walk is kept " + (q.walk == AFTER ? "after" : "before") + " it that day.";
            x = w;
            head += "\nthen the " + w.what + " at " + hm(w.at, l) + String.format(l, ", %.1f km", w.n);
        }
        long[] s = span(q, x, Spend.dayStart(x.at));
        ArrayList<Trace.Bit> A = Trace.read(c, Trace.EVENT | Trace.CALL | Trace.WROTE | Trace.PAY | Trace.PHOTO | Trace.PLAY | Trace.WALK | Trace.AT, s[0], s[1]);
        HashMap<Long, List<String>> with = new HashMap<Long, List<String>>();
        if (q.ask == WHO) for (Trace.Bit y : A) if (y.kind == Trace.EVENT) with.put(y.id, EventSheet.attendees(c, y.id));
        String more = F.size() > 1 ? "\nThe newest of " + F.size() + "; the one before was " + when(F.get(1).at, l) + "." : "";
        return head + ":\n" + tell(q, A, with, l) + more;
    }

    private static String usual(Context c, Q q) {
        Ties.Table t = Ties.table(c);
        if (t.key.length == 0) return "No days are kept yet.";
        long from = Days.start(t.key[0]), now = System.currentTimeMillis();
        HashSet<Integer> days = new HashSet<Integer>();
        for (Trace.Bit x : find(Trace.read(c, q.kinds, from, now), q, now)) days.add(Days.day(x.at));
        HashMap<Integer, Double> paid = new HashMap<Integer, Double>();
        for (Trace.Bit x : Trace.read(c, Trace.PAY, from, now)) if (x.more.equals("EUR")) { int d = Days.day(x.at); Double was = paid.get(d); paid.put(d, (was == null ? 0 : was) + x.n); }
        ArrayList<Double> with = new ArrayList<Double>(), without = new ArrayList<Double>(); boolean[] sort = new boolean[2];
        for (int i = 0; i < t.key.length; i++) if (days.contains(t.key[i])) sort[t.weekend[i] ? 1 : 0] = true;
        for (int i = 0; i < t.key.length; i++) {
            double v = Double.NaN;
            if (q.usual.equals("spend")) v = paid.containsKey(t.key[i]) ? paid.get(t.key[i]) : 0;
            else if (!q.usual.equals("sleep")) v = t.day[i][q.usual.equals("walk") ? 2 : 3];
            else if (t.next[i]) v = t.day[i + 1][Ties.SLEEP];           // the night after belongs to the next day's row
            if (Double.isNaN(v) || !sort[t.weekend[i] ? 1 : 0]) continue;
            (days.contains(t.key[i]) ? with : without).add(v);
        }
        return compare(q.usual, q.said, with, without);
    }
}
