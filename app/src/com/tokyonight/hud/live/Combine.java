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

    /** the pair's row name */
    static String name(Kind k) {
        switch (k) {
            case WET: return "rain+next"; case OUTSIDE: return "rain+walk"; case LASTS: return "cell+next"; case LASTS_TRIP: return "cell+trip"; case LASTS_NIGHT: return "cell+night";
            case FITS: return "due+free"; case INVITE: return "chats+free"; case STEPS_LEFT: return "steps+free"; default: return "";
        }
    }

    // ---------------------------------------------------------------------------------------------- on the phone

    /** full: the answer; brief: it in a row; matters: whether that row has something to say now; copy: a text to copy, or null */
    static final class Ans { String full, brief = "", copy; boolean matters; }

    static java.util.LinkedHashSet<String> kept(Context c) {
        java.util.LinkedHashSet<String> S = new java.util.LinkedHashSet<String>();
        for (String x : Prefs.str(c, "cbKeep", "").split(",")) if (!x.isEmpty()) S.add(x);
        return S;
    }

    static void keep(Context c, Kind k, boolean on) {
        java.util.LinkedHashSet<String> S = kept(c);
        if (on) S.add(k.name()); else S.remove(k.name());
        Prefs.of(c).edit().putString("cbKeep", android.text.TextUtils.join(",", S)).apply();
        at = 0;
    }

    private static volatile ArrayList<HomeData.Row> cache = new ArrayList<HomeData.Row>(); private static volatile long at; private static volatile boolean busy;

    /** the kept pairs whose answer matters now, worked out every two minutes off the main thread */
    static ArrayList<HomeData.Row> rows(Context c0, final HudRenderer.Data d) {
        final Context c = c0;
        long now = System.currentTimeMillis();
        if (now - at > 120000L && !busy) {
            busy = true; at = now;
            Bg.run(new Runnable() { public void run() {
                ArrayList<HomeData.Row> R = new ArrayList<HomeData.Row>();
                try {
                    for (String n : kept(c)) {
                        final Kind k = Kind.valueOf(n); Ans a = answer(c, d, k);
                        if (!a.matters) continue;
                        HomeData.Row r = new HomeData.Row(name(k)); r.value = a.brief; r.col = HomeData.CYAN; r.sure = k == Kind.FITS || k == Kind.INVITE ? Sure.MEASURED : Sure.FORECAST;
                        r.open = new Runnable() { public void run() { if (MetroStart.self != null) show(MetroStart.self, k, name(k)); } };
                        R.add(r);
                    }
                } catch (Throwable e) { Incidents.fail(c, "kept pairs", e); } finally { cache = R; busy = false; }
            } });
        }
        return new ArrayList<HomeData.Row>(cache);
    }

    /** a pair without an answer of its own goes to Ask */
    static void ask(MetroStart ms, HomeData.Row a, HomeData.Row b) {
        ms.l.startActivity(AskAct.open(ms.l, "text", "What do these two things on my phone mean together? " + a.label() + ": " + a.value + (a.right.isEmpty() ? "" : " (" + a.right + ")") + ". " + b.label() + ": " + b.value + (b.right.isEmpty() ? "" : " (" + b.right + ")") + "."));
    }

    interface Got { void on(Ans a); }

    /** the answer, read off the main thread and handed back on it */
    static void work(final MetroStart ms, final Kind k, final Got got) {
        final Context c = ms.l; final HudRenderer.Data d = HudBus.data;
        Bg.run(new Runnable() { public void run() {
            Ans r;
            try { r = answer(c, d, k); } catch (Throwable t) { Incidents.fail(c, "combine rows", t); r = new Ans(); r.full = "That couldn't be worked out."; }
            final Ans a = r;
            ms.view.post(new Runnable() { public void run() { if (!ms.l.isFinishing()) got.on(a); } });
        } });
    }

    static void show(final MetroStart ms, final Kind k, final String title) { work(ms, k, new Got() { public void on(Ans a) { panel(ms, k, title, a); } }); }

    /** the answer in a panel; Keep makes the pair a row of its own */
    static void panel(final MetroStart ms, final Kind k, String title, final Ans a) {
        final Context c = ms.l; final boolean has = kept(c).contains(k.name());
        String keep = has ? "Stop keeping" : "Keep as a row";
        ms.l.glass().message(title, a.full, a.copy == null ? new String[]{keep, "OK"} : new String[]{keep, "Copy", "OK"}, new Glass.Pick() { public void on(int w) {
            if (w == 0) {
                keep(c, k, !has);
                Metro.toast(c, has ? name(k) + " is gone from the rows" : name(k) + " shows in the rows when it matters");
                if (ms.homeView != null) ms.homeView.refresh(true);
            } else if (w == 1 && a.copy != null) {
                ((ClipboardManager) c.getSystemService(Context.CLIPBOARD_SERVICE)).setPrimaryClip(ClipData.newPlainText("invitation", a.copy));
                Metro.toast(c, "Copied: paste it into the chat");
            }
        } }).show();
    }

    /** the answer's first sentence, for one line */
    static String line(Ans a) { String s = a.full.replace('\n', ' '); int i = s.indexOf(". "); return i > 0 ? s.substring(0, i + 1) : s; }

    private static Ans answer(Context c, HudRenderer.Data d, Kind k) {
        Ans r = new Ans();
        long now = System.currentTimeMillis(), evening = HomeData.dayStart() + 22 * 3600000L;
        Depart.In in = Depart.read(c, d);
        ArrayList<HomeData.Item> ev = new ArrayList<HomeData.Item>();
        HomeData.Item next = null;
        for (HomeData.Item it : HomeData.events(c)) { if (it.allDay) continue; ev.add(it); if (next == null && it.at > now) next = it; }
        ArrayList<long[]> gaps = DayPlan.gaps(ev, now, evening);
        long[] free = gaps.isEmpty() ? null : gaps.get(0);
        switch (k) {
            case WET: {
                Depart.Out o = Depart.at(in, now, now);
                long from = next != null ? next.at - in.travel * 60000L : o.leave, to = next != null ? next.at : o.arrive;
                String where = next != null ? next.title : in.dest.isEmpty() ? "wherever you go now" : in.dest;
                int pop = Depart.rain(in, from, to);
                r.full = wet(in, from, to, where); r.brief = pop + " % on the way to " + where; r.matters = next != null && pop >= 30; return r;
            }
            case OUTSIDE: r.full = outside(in, now, evening);
            r.brief = r.full.replaceFirst("^Best outside: ", "").replaceFirst(" chance of rain\\.$", "");
            r.matters = r.full.startsWith("Best") && Depart.rain(in, now, evening) >= 30;
            return r;
            case LASTS: return charge(r, in, now, next == null ? evening : Math.max(next.end, next.at), next == null ? "the evening" : "the end of " + next.title);
            case LASTS_TRIP: { Depart.Out o = Depart.at(in, now, now); return charge(r, in, now, o.arrive + (o.arrive - now), "the way there and back"); }
            case LASTS_NIGHT: { long al = Moments.nextAlarm(c); return charge(r, in, now, al > now ? al : HomeData.dayAt(1) + 7 * 3600000L, al > now ? "your alarm" : "the morning"); }
            case FITS: {
                ArrayList<String> T = new ArrayList<String>(Tasks.open(c));
                ArrayList<String> vt = Vault.todos(c);
                if (vt != null) T.addAll(vt);
                r.full = fits(T, free);
                for (String l : r.full.split("\n")) if (!r.matters && l.startsWith("fits: ")) { r.brief = l.substring(6) + " before " + Tomorrow.hm(free[1]); r.matters = true; }
                return r;
            }
            case INVITE: {
                String who = null;
                for (int i = 0; i < Link.nKey.length && who == null; i++) if (HomeData.feedWorthy(i) && HomeData.comms(i)) who = People.msgSender(i);
                String first = who == null ? null : who.trim().split("\\s+")[0];
                r.copy = invite(gaps, first); r.full = r.copy == null ? "No free stretch of 45 minutes left today." : r.copy;
                r.matters = r.copy != null && first != null; r.brief = "offer " + first + " a free time"; return r;
            }
            default: {
                r.full = d == null || d.steps < 0 ? "No steps counted yet." : stepsLeft(d.steps, now, free);
                int need = d == null || d.steps < 0 ? 0 : 10000 - d.steps;
                r.brief = String.format(Locale.UK, "%,d to go, %s of walking", need, Depart.span((need + 99) / 100));
                r.matters = need > 0 && free != null && now > HomeData.dayStart() + 15 * 3600000L;
                return r;
            }
        }
    }

    /** the battery's answers: a row only when the charge may run short */
    private static Ans charge(Ans r, Depart.In in, long now, long until, String what) {
        r.full = lasts(in, now, until, what);
        if (in.battery < 0 || in.band == null) return r;
        double h = (until - now) / 3600000.0;
        int lo = Sure.left(in.battery, h, in.band[0]), hi = Sure.left(in.battery, h, in.band[1]);
        r.matters = lo < 15; r.brief = lo + " to " + hi + " % by " + what; return r;
    }
}
