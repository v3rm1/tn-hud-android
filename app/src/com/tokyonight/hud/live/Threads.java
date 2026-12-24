package com.tokyonight.hud.live;

import android.content.Context;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

/**
 * Cross-app threads and the rehearsal brief. A calendar event's words ("flat viewing", "Anna lunch") are looked for in what else
 * the phone holds right now: notifications (messages, mail) and tasks. When two kinds or more share them, one row joins them:
 * "flat viewing: 1 message . 1 task". Ten minutes before the event it becomes the brief: when to leave, who wrote, what is open,
 * with the lines inside the row. Everything is read on the phone; matching is by shared words (4 letters or more). pure: tokens, match, summary.
 */
final class Threads {
    private Threads() { }

    static final Set<String> STOP = new HashSet<String>(Arrays.asList("meeting", "call", "with", "from", "that", "this", "have", "your", "about", "lunch", "dinner", "coffee",
            "then", "when", "what", "will", "there", "their", "please", "thanks", "thank", "hello", "good", "morning", "tomorrow", "today", "tonight", "again", "just", "some", "event", "reminder"));

    /** the words that can identify a topic: lower case, 4 letters or more, not a filler word */
    static Set<String> tokens(String s) {
        Set<String> out = new HashSet<String>();
        if (s == null) return out;
        for (String w : s.toLowerCase(Locale.ROOT).split("[^\\p{L}\\p{N}]+")) if (w.length() >= 4 && !STOP.contains(w)) out.add(w);
        return out;
    }

    /** one thing the phone holds: kind "message", "task" or "note", the text, an action */
    static final class Piece { final String kind, text; Runnable open; Piece(String kind, String text) { this.kind = kind; this.text = text == null ? "" : text; } }

    /** the pieces that share a word with the topic */
    static ArrayList<Piece> match(String topic, ArrayList<Piece> all) {
        Set<String> t = tokens(topic);
        ArrayList<Piece> out = new ArrayList<Piece>();
        if (t.isEmpty()) return out;
        for (Piece p : all) {
            Set<String> w = tokens(p.text);
            for (String x : t) if (w.contains(x)) { out.add(p); break; }
        }
        return out;
    }

    static int kinds(ArrayList<Piece> L) { Set<String> k = new HashSet<String>(); for (Piece p : L) k.add(p.kind); return k.size(); }

    /** "1 message . 2 tasks" in the order message, task, note */
    static String summary(ArrayList<Piece> L) {
        StringBuilder b = new StringBuilder();
        for (String k : new String[]{"message", "task", "note"}) {
            int n = 0; for (Piece p : L) if (p.kind.equals(k)) n++;
            if (n > 0) { if (b.length() > 0) b.append(" \u00b7 "); b.append(n).append(' ').append(k).append(n > 1 ? "s" : ""); }
        }
        return b.toString();
    }

    /** minutes to the event, rounded down; the row's headline: "in 8 min" or "in 2 h" or "now" */
    static String in(long at, long now) {
        long m = Math.max(0, (at - now) / 60000L);
        return m == 0 ? "now" : m < 90 ? "in " + m + " min" : "in " + (m + 30) / 60 + " h";
    }

    private static volatile long rowAt; private static volatile HomeData.Row rowC;

    /** the row for the next event that has two kinds of pieces (a thread), or the brief when it starts within 15 minutes; cached 20 s */
    static HomeData.Row row(final Context c) {
        long now = System.currentTimeMillis();
        if (now - rowAt < 20000L) return rowC;
        rowAt = now; rowC = null;
        try {
            if (!Prefs.of(c).getBoolean("thOn", true)) return null;
            ArrayList<Piece> all = new ArrayList<Piece>();
            for (int i = 0; i < Link.nTitle.length && i < Link.nText.length; i++) {
                if (Link.nTitle[i] == null) continue;
                Piece p = new Piece("message", (Link.nApp.length > i && Link.nApp[i] != null ? Link.nApp[i] + ": " : "") + Link.nTitle[i] + (Link.nText[i] == null ? "" : " \u2013 " + Link.nText[i]));
                p.open = Stage.openNote(c, i); all.add(p);
            }
            ArrayList<HomeData.Item> items = HomeData.events(c);
            for (HomeData.Item it : items) if (it.kind == HomeData.TASK && !it.done && !it.title.isEmpty()) { Piece p = new Piece("task", it.title); p.open = it.open; all.add(p); }
            HomeData.Item best = null; ArrayList<Piece> bm = null;
            for (HomeData.Item it : items) {
                if (it.id == 0 || it.allDay || it.end < now || it.at > now + 24 * 3600000L || it.title.isEmpty()) continue;
                ArrayList<Piece> m = match(it.title, all);
                if (kinds(m) >= 2 || (it.at - now <= 15 * 60000L && !m.isEmpty())) { if (best == null || it.at < best.at) { best = it; bm = m; } }
            }
            if (best == null) return null;
            boolean brief = best.at - now <= 15 * 60000L;
            HomeData.Row r = new HomeData.Row(brief ? "brief" : "thread");
            r.value = best.title + (brief ? " " + in(best.at, now) : "") + " \u00b7 " + summary(bm);
            r.right = Tomorrow.hm(best.at); r.col = brief ? HomeData.ORANGE : HomeData.CYAN; r.open = best.open;
            for (Piece p : bm) r.detail.add(new Object[]{p.kind + ": " + (p.text.length() > 90 ? p.text.substring(0, 89) + "\u2026" : p.text), p.open});
            if (brief) { int lm = Commute.leaveMin(c); if (lm >= 0) r.detail.add(0, new Object[]{"usual leaving time " + String.format(Locale.US, "%02d:%02d", lm / 60, lm % 60), null}); }
            rowC = r;
        } catch (Throwable e) { Incidents.fail(c, "threads", e); }
        return rowC;
    }
}
