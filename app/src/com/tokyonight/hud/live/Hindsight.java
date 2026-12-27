package com.tokyonight.hud.live;

import android.content.Context;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.TreeMap;

/**
 * Settings tried on your past: for each app, what holding its pop-ups until 9:00, 12:00 or 18:00 (Holds) would have done over the
 * notifications still kept: how many fewer would have come down, and how many you went to within ten minutes, which would have waited.
 * Only a clear win is brought up: ten or more spared, and at most one in twenty that you went to at once. Asked with "what should I
 * hold"; on Sunday evening the best one is a row, where what pulled you in (Pulled) has none. Nothing changes until you tap it.
 * trial, best and say are pure (HindsightTest).
 */
final class Hindsight {
    private Hindsight() { }
    private static final long SOON = 10 * Trace.M; private static final int[] HOURS = {9, 12, 18};

    static final class Win { String app; int hour, spared, quick; long wait; }

    // ---------------------------------------------------------------- pure

    /** a notification: when, its hour, and when its app was opened next (0: not) */
    static final class Note { long at, opened; int hour; long due; Note(long at, int hour, long opened) { this.at = at; this.hour = hour; this.opened = opened; } }

    static Win trial(String app, List<Note> L, int until) {
        Win w = new Win(); w.app = app; w.hour = until; long wait = 0;
        for (Note n : L) {
            if (n.hour < Holds.FROM || n.hour >= until) continue;
            w.spared++;
            if (n.opened > 0 && n.opened - n.at <= SOON) { w.quick++; wait += n.due - n.at; }
        }
        w.wait = w.quick == 0 ? 0 : wait / w.quick / Trace.M;
        return w;
    }

    static boolean clear(Win w) { return w.spared >= 10 && w.quick * 20 <= w.spared; }

    /** the hour that spares the most and is still a clear win, or null */
    static Win best(String app, List<Note> L, long[][] due) {
        Win b = null;
        for (int h = 0; h < HOURS.length; h++) {
            for (int i = 0; i < L.size(); i++) L.get(i).due = due[i][h];
            Win w = trial(app, L, HOURS[h]);
            if (clear(w) && (b == null || w.spared > b.spared)) b = w;
        }
        return b;
    }

    static String line(Win w) {
        return w.app + " held until " + w.hour + ":00: " + w.spared + " fewer pop-ups, " + (w.quick == 0 ? "none you went to at once" : w.quick + (w.quick == 1 ? " you went to at once would have waited " : " you went to at once would have waited ") + Depart.span(w.wait));
    }

    static boolean asked(String line) { return line.trim().toLowerCase(Locale.ROOT).matches("what should i (?:hold|mute|silence)\\??|(?:try|test) (?:my )?settings on (?:my|the) past|what (?:settings )?would have helped\\??"); }

    // ---------------------------------------------------------------- on the phone

    /** the clear wins, the largest first; {days looked at} in span[0]. Blocking */
    static ArrayList<Win> wins(Context c, int[] span) {
        long now = System.currentTimeMillis(), first = now;
        ArrayList<Trace.Use> U = Trace.uses(c, now - 14 * Trace.D, now);
        long since = U.isEmpty() ? now : U.get(0).at;                          // before Android's record begins an opening can't be seen
        TreeMap<String, ArrayList<Long>> by = new TreeMap<String, ArrayList<Long>>();
        for (String[] n : NoteLog.since(c, now - 14 * Trace.D)) {
            long at = Long.parseLong(n[0]);
            if (at < since) continue;
            first = Math.min(first, at);
            ArrayList<Long> L = by.get(n[1]);
            if (L == null) by.put(n[1], L = new ArrayList<Long>());
            L.add(at);
        }
        span[0] = Math.max(1, (int) Math.round((now - first) / (double) Trace.D));
        TreeMap<String, ArrayList<Long>> opened = new TreeMap<String, ArrayList<Long>>();
        for (Trace.Use u : U) {
            String l = Trace.label(c, u.pkg); ArrayList<Long> L = opened.get(l);
            if (L == null) opened.put(l, L = new ArrayList<Long>());
            L.add(u.at);
        }
        ArrayList<Win> R = new ArrayList<Win>(); ArrayList<Holds.Hold> held = Holds.all(c);
        for (java.util.Map.Entry<String, ArrayList<Long>> e : by.entrySet()) {
            if (!opened.containsKey(e.getKey()) || Holds.waits(held, e.getKey(), null, Holds.FROM) >= 0) continue;     // never opened: its use can't be judged by its name
            ArrayList<Note> L = new ArrayList<Note>(); long[][] due = new long[e.getValue().size()][HOURS.length];
            for (int i = 0; i < e.getValue().size(); i++) {
                long at = e.getValue().get(i), next = 0;
                for (long o : opened.get(e.getKey())) if (o >= at && (next == 0 || o < next)) next = o;
                Calendar k = Calendar.getInstance(); k.setTimeInMillis(at);
                L.add(new Note(at, k.get(Calendar.HOUR_OF_DAY), next));
                for (int h = 0; h < HOURS.length; h++) due[i][h] = Spend.dayStart(at) + HOURS[h] * Trace.H;
            }
            Win w = best(e.getKey(), L, due);
            if (w != null) R.add(w);
        }
        Collections.sort(R, new Comparator<Win>() { public int compare(Win a, Win b) { return b.spared - a.spared; } });
        return R;
    }

    static void run(final Context c, final Extra.Out o) {
        Trace.later(c, o, new Trace.Work() { public String run() {
            int[] days = new int[1]; ArrayList<Win> L = wins(c, days);
            if (L.isEmpty()) return "Over the last " + days[0] + (days[0] == 1 ? " day" : " days") + " no app is a clear case for waiting.";
            StringBuilder b = new StringBuilder("Tried on the last " + days[0] + (days[0] == 1 ? " day:" : " days:"));
            for (int i = 0; i < L.size() && i < 4; i++) b.append('\n').append(line(L.get(i)));
            final Win w = L.get(0);
            o.plate("HOLD " + w.app.toUpperCase(Locale.ROOT) + " UNTIL " + w.hour + ":00", new Runnable() { public void run() { Metro.toast(c, Holds.add(c, w.app, null, w.hour)); } });
            return b.append("\nFor another: \"hold ").append(L.get(L.size() > 1 ? 1 : 0).app.toLowerCase(Locale.ROOT)).append(" until ").append(L.get(L.size() > 1 ? 1 : 0).hour).append(":00\".").toString();
        } });
    }

    // ---------------------------------------------------------------- Sunday evening's row

    private static volatile Object[] row; private static volatile int rowDay; private static volatile boolean busy;      // {title, sub, app, who, hour}

    static boolean on(Context c) { return Prefs.of(c).getBoolean("hsOn", true); }

    static ArrayList<HomeData.Item> items(final Context c) {
        ArrayList<HomeData.Item> R = new ArrayList<HomeData.Item>();
        Calendar k = Calendar.getInstance(); final int today = Days.day(k.getTimeInMillis());
        if (!on(c) || k.get(Calendar.DAY_OF_WEEK) != Calendar.SUNDAY || k.get(Calendar.HOUR_OF_DAY) < 18 || Prefs.of(c).getInt("hsGone", 0) == today) return R;
        if (rowDay != today && !busy) {
            busy = true;
            final Context app = c.getApplicationContext();
            Bg.thread(new Runnable() { public void run() { try { row = work(app); rowDay = today; Link.changed(); } catch (RuntimeException e) { rowDay = today; Incidents.fail(app, "hindsight", e); } finally { busy = false; } } }, "tnhud-hindsight").start();
        }
        final Object[] r = row;
        if (r == null || rowDay != today) return R;
        HomeData.Item e = new HomeData.Item();
        e.kind = HomeData.SCRIPT;
        e.script = "hindsight";
        e.at = HomeData.dayStart() + 18 * Trace.H;
        e.end = HomeData.dayAt(1) - 1;
        e.title = (String) r[0];
        e.sub = (String) r[1];
        e.side = "a week";
        e.col = DayThread.ink(DayThread.hour(e.at));
        e.clear = new Runnable() { public void run() { Prefs.of(c).edit().putInt("hsGone", today).apply(); Link.changed(); } };
        final Runnable gone = e.clear;
        e.open = new Runnable() { public void run() { Metro.toast(c, Holds.add(c, (String) r[2], (String) r[3], (Integer) r[4])); gone.run(); } };
        e.own = new Options.Opts();
        e.own.add("hold until " + r[4] + ":00", e.open);
        e.own.add("leave it", e.clear);
        R.add(e);
        return R;
    }

    private static Object[] work(Context c) {
        ArrayList<Pulled.Pull> P = Pulled.week(c); ArrayList<Object[]> C = Pulled.causes(P);
        if (!C.isEmpty() && (Integer) C.get(0)[2] >= 3) {
            Object[] o = C.get(0);
            return new Object[]{Pulled.name((String) o[0], (String) o[1]) + " started " + o[2] + " of " + P.size() + " long scrolls", Depart.span((Long) o[3]) + " in the feeds after it", o[0], o[1], 18};
        }
        ArrayList<Win> W = wins(c, new int[1]);
        if (W.isEmpty()) return null;
        Win w = W.get(0);
        return new Object[]{w.app + " until " + w.hour + ":00: " + w.spared + " fewer pop-ups", line(w), w.app, null, w.hour};
    }
}
