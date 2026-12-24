package com.tokyonight.hud.live;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;

import java.util.ArrayList;
import java.util.Locale;

/**
 * Two home rows put together: hold a row, drag it onto another, and the answer the two make shows (rain onto the next
 * event: will it be wet on the way there). What a pair means follows from what each row is about (topic); a pair without a
 * meaning of its own goes to Ask with both rows' words. The answers are pure functions of what the phone already knows.
 */
final class Combine {
    private Combine() { }

    enum Topic { SKY, EVENT, CELL, NIGHT, TASK, CHAT, STEPS, TRIP, OTHER }
    enum Kind { WET, OUTSIDE, LASTS, LASTS_TRIP, LASTS_NIGHT, FITS, INVITE, STEPS_LEFT, ASK }

    static Topic topic(String key) {
        String k = key.replaceFirst("~\\d+$", "");
        if (k.equals("rain") || k.equals("wx") || k.equals("wear") || k.equals("dry-window") || k.equals("dry-spell") || k.equals("cloud") || k.equals("wind")) return Topic.SKY;
        if (k.equals("next") || k.equals("on") || k.equals("free") || k.equals("free-slot") || k.equals("calendar")) return Topic.EVENT;
        if (k.equals("cell") || k.equals("battery") || k.equals("charging")) return Topic.CELL;
        if (k.equals("bedtime")) return Topic.NIGHT;
        if (k.equals("due") || k.equals("reminder-here")) return Topic.TASK;
        if (k.equals("chats") || k.equals("unanswered")) return Topic.CHAT;
        if (k.equals("steps") || k.equals("walked-so-far")) return Topic.STEPS;
        if (k.equals("departures") || k.equals("transit") || k.equals("leave") || k.equals("leave-now") || k.equals("trip")) return Topic.TRIP;
        return Topic.OTHER;
    }

    static boolean are(Topic a, Topic b, Topic x, Topic y) { return a == x && b == y || a == y && b == x; }

    static Kind kind(Topic a, Topic b) {
        if (are(a, b, Topic.SKY, Topic.EVENT) || are(a, b, Topic.SKY, Topic.TRIP)) return Kind.WET;
        if (are(a, b, Topic.SKY, Topic.TASK) || are(a, b, Topic.SKY, Topic.STEPS)) return Kind.OUTSIDE;
        if (are(a, b, Topic.CELL, Topic.EVENT)) return Kind.LASTS;
        if (are(a, b, Topic.CELL, Topic.TRIP)) return Kind.LASTS_TRIP;
        if (are(a, b, Topic.CELL, Topic.NIGHT)) return Kind.LASTS_NIGHT;
        if (are(a, b, Topic.TASK, Topic.EVENT)) return Kind.FITS;
        if (are(a, b, Topic.CHAT, Topic.EVENT)) return Kind.INVITE;
        if (are(a, b, Topic.STEPS, Topic.EVENT)) return Kind.STEPS_LEFT;
        return Kind.ASK;
    }

    /** what the pair will answer, shown while the row hangs over the other */
    static String hint(Topic a, Topic b) {
        switch (kind(a, b)) {
            case WET: return "wet on the way?";
            case OUTSIDE: return "the driest hours";
            case LASTS: case LASTS_TRIP: case LASTS_NIGHT: return "will it last?";
            case FITS: return "does it fit?";
            case INVITE: return "offer a free time";
            case STEPS_LEFT: return "walk before it?";
            default: return "ask about both";
        }
    }

    // ---------------------------------------------------------------------------------------------- the answers

    static String wet(Depart.In in, long leave, long arrive, String title) {
        int pop = Depart.rain(in, leave, arrive);
        String way = "On the way to " + title + ", " + Tomorrow.hm(leave) + " to " + Tomorrow.hm(arrive);
        if (pop < 0) return "No forecast reaches " + Tomorrow.hm(leave) + ".";
        return pop < 20 ? way + ": dry." : way + ": " + pop + " % chance of rain. " + (pop >= 50 ? "Take a jacket." : "A light one is enough.");
    }

    /** the driest two hours in a row still to come before `end` */
    static String outside(Depart.In in, long now, long end) {
        int best = -1; float bp = 999;
        for (int i = 0; i + 1 < in.hrT.length && i + 1 < in.hrPop.length; i++) {
            if (in.hrT[i] + 3600000L <= now || in.hrT[i] + 7200000L > end) continue;
            float p = Math.max(in.hrPop[i], in.hrPop[i + 1]);
            if (p < bp - 0.5f) { bp = p; best = i; }
        }
        if (best < 0) return "No forecast for the rest of the day.";
        return "Best outside: " + Tomorrow.hm(Math.max(now, in.hrT[best])) + " to " + Tomorrow.hm(in.hrT[best] + 7200000L) + ", " + Math.round(bp) + " % chance of rain.";
    }

    static String lasts(Depart.In in, long now, long until, String what) {
        if (in.battery < 0 || in.band == null) return "Charging, or the drain isn't known yet.";
        double h = (until - now) / 3600000.0;
        int lo = Sure.left(in.battery, h, in.band[0]), hi = Sure.left(in.battery, h, in.band[1]);
        String t = what + " (" + Tomorrow.hm(until) + ")";
        return lo >= 10 ? "Yes: " + lo + (hi > lo ? " to " + hi : "") + " % left by " + t + "."
                : hi <= 5 ? "No: empty before " + t + ", around " + Tomorrow.hm(now + Math.round(in.band[0] * 3600000)) + " to " + Tomorrow.hm(now + Math.round(in.band[1] * 3600000)) + ". Charge first."
                : "Close: between " + lo + " and " + hi + " % by " + t + ". A short charge makes it safe.";
    }

    /** the open tasks against the time before the next event (free: {from, to}) */
    static String fits(ArrayList<String> tasks, long[] free) {
        if (tasks.isEmpty()) return "Nothing is due.";
        if (free == null) return "No free time left today.";
        StringBuilder b = new StringBuilder("Free " + Tomorrow.hm(free[0]) + " to " + Tomorrow.hm(free[1]) + ":\n");
        long left = free[1] - free[0];
        for (int i = 0; i < tasks.size() && i < 6; i++) {
            long len = DayPlan.length(tasks.get(i));
            boolean ok = len <= left;
            if (ok) left -= len;
            b.append(ok ? "fits: " : "no room: ").append(tasks.get(i)).append(" (").append(Depart.span(len / 60000L)).append(")\n");
        }
        return b.toString().trim();
    }

    static String invite(ArrayList<long[]> gaps, String who) {
        ArrayList<String> G = new ArrayList<String>();
        for (long[] g : gaps) if (g[1] - g[0] >= 45 * 60000L && G.size() < 2) G.add(Tomorrow.hm(g[0]) + " to " + Tomorrow.hm(g[1]));
        return G.isEmpty() ? null : (who == null || who.isEmpty() ? "Hi" : "Hi " + who) + ", I'm free today from " + G.get(0) + (G.size() > 1 ? " or " + G.get(1) : "") + ". Does that suit you?";
    }

    static String stepsLeft(int steps, long now, long[] free) {
        int need = 10000 - steps;
        if (need <= 0) return "10,000 done already.";
        int min = (int) Math.ceil(need / 100.0);                       // a brisk walk: a hundred a minute
        String s = String.format(Locale.UK, "%,d steps to 10,000: %s of walking. ", need, Depart.span(min));
        if (free == null) return s + "No free time left today.";
        long have = (free[1] - free[0]) / 60000L;
        return s + (have >= min ? "It fits before " + Tomorrow.hm(free[1]) + "." : "Until " + Tomorrow.hm(free[1]) + " there is time for about " + String.format(Locale.UK, "%,d", have * 100) + ".");
    }

    // ---------------------------------------------------------------------------------------------- on the phone

    /** the answer for two rows in a panel; read off the main thread */
    static void show(final MetroStart ms, final HomeData.Row a, final HomeData.Row b) {
        final Context c = ms.l;
        final Kind k = kind(topic(a.key), topic(b.key));
        if (k == Kind.ASK) {
            c.startActivity(AskAct.open(c, "text", "What do these two things on my phone mean together? " + a.label() + ": " + a.value + (a.right.isEmpty() ? "" : " (" + a.right + ")") + ". " + b.label() + ": " + b.value + (b.right.isEmpty() ? "" : " (" + b.right + ")") + "."));
            return;
        }
        final HudRenderer.Data d = HudBus.data;
        Bg.run(new Runnable() { public void run() {
            final String[] r = new String[2];                          // the answer, and a text to copy
            try { answer(c, d, k, r); } catch (Throwable t) { Incidents.fail(c, "combine rows", t); r[0] = "That couldn't be worked out."; }
            ms.view.post(new Runnable() { public void run() {
                if (ms.l.isFinishing()) return;
                ms.l.glass().message(a.label() + " + " + b.label(), r[0], r[1] == null ? new String[]{"OK"} : new String[]{"Close", "Copy"}, new Glass.Pick() { public void on(int w) {
                    if (w != 1 || r[1] == null) return;
                    ((ClipboardManager) c.getSystemService(Context.CLIPBOARD_SERVICE)).setPrimaryClip(ClipData.newPlainText("invitation", r[1]));
                    Metro.toast(c, "Copied: paste it into the chat");
                } }).show();
            } });
        } });
    }

    private static void answer(Context c, HudRenderer.Data d, Kind k, String[] r) {
        long now = System.currentTimeMillis(), evening = HomeData.dayStart() + 22 * 3600000L;
        Depart.In in = Depart.read(c, d);
        ArrayList<HomeData.Item> ev = new ArrayList<HomeData.Item>();
        HomeData.Item next = null;
        for (HomeData.Item it : HomeData.events(c)) { if (it.allDay) continue; ev.add(it); if (next == null && it.at > now) next = it; }
        ArrayList<long[]> gaps = DayPlan.gaps(ev, now, evening);
        long[] free = gaps.isEmpty() ? null : gaps.get(0);
        switch (k) {
            case WET: {
                if (next != null) { r[0] = wet(in, next.at - in.travel * 60000L, next.at, next.title); return; }
                Depart.Out o = Depart.at(in, now, now);
                r[0] = wet(in, o.leave, o.arrive, in.dest.isEmpty() ? "wherever you go now" : in.dest); return;
            }
            case OUTSIDE: r[0] = outside(in, now, evening); return;
            case LASTS: r[0] = next == null ? lasts(in, now, evening, "the evening") : lasts(in, now, Math.max(next.end, next.at), "the end of " + next.title); return;
            case LASTS_TRIP: { Depart.Out o = Depart.at(in, now, now); r[0] = lasts(in, now, o.arrive + (o.arrive - now), "the way there and back"); return; }
            case LASTS_NIGHT: { long al = Moments.nextAlarm(c); r[0] = lasts(in, now, al > now ? al : HomeData.dayAt(1) + 7 * 3600000L, al > now ? "your alarm" : "the morning"); return; }
            case FITS: {
                ArrayList<String> T = new ArrayList<String>(Tasks.open(c));
                ArrayList<String> vt = Vault.todos(c);
                if (vt != null) T.addAll(vt);
                r[0] = fits(T, free); return;
            }
            case INVITE: {
                String who = null;
                for (int i = 0; i < Link.nKey.length && who == null; i++) if (HomeData.feedWorthy(i) && HomeData.comms(i)) who = People.msgSender(i);
                r[1] = invite(gaps, who == null ? null : who.trim().split("\\s+")[0]);
                r[0] = r[1] == null ? "No free stretch of 45 minutes left today." : r[1]; return;
            }
            default: r[0] = d == null || d.steps < 0 ? "No steps counted yet." : stepsLeft(d.steps, now, free);
        }
    }
}
