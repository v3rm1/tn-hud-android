package com.tokyonight.hud.live;

import android.content.Context;

import java.util.Locale;

/**
 * Ask's reach across the phone and the web, beyond the model. route decides, once, which module a line is for (pure); run hands it
 * over. Answers go through Out, so a request can answer later (Termux, a web page) and offer one plate to tap. Each module owns its
 * phrases and its test.
 */
final class Extra {
    private Extra() { }

    interface Out { void text(String s); void plate(String label, Runnable act); }

    enum Route { WHY, REPAIR, DEMO, CONTRACT, PC, TIME_TRAVEL, PAGE_WATCH, SLOTS, HANDOFF, REPLAY, WHAT_IF, BACKWARD, TIES, TRIAL, ROW, LAST, LATER, NTFY, FILES, PLUG, JOINED, TOLL, ALIKE, PULLED, HOLDS, HINDSIGHT, MOMENT, ROUTINE, CMD, TRUST, ADAPT, FORECAST, COST, SERVICE, BEST, MONTH, STORIES, HOUR, SHORT }

    /** the module a line is for, or null when it is none of these requests; the order matters: the first match wins */
    static Route route(String line) {
        if (line == null) return null;
        String l = low(line);
        long now = System.currentTimeMillis();
        if (Cmd.parse(line) != null) return Route.CMD;
        if (Trust.parse(line) != null) return Route.TRUST;
        if (Adapt.asked(line)) return Route.ADAPT;
        if (Forecast.asked(line) != 0) return Route.FORECAST;
        if (Norm.parse(line, now) != null) return Route.COST;
        if (Month.asked(line)) return Route.MONTH;
        if (Story.asked(line)) return Route.STORIES;
        if (Make.parse(line) != null) return Route.HOUR;
        if (l.matches("(?:the )?short version(?: of (?:this|that|the clipboard|what i copied))?|(?:make it|tell it) short|short first")) return Route.SHORT;
        if (Said.asked(line) != null) return Route.ROW;
        if (LastUntil.parse(line) != -1) return Route.LAST;
        if (Routine.asked(line) != null) return Route.ROUTINE;
        if (SendLater.parse(line, now) != null) return Route.LATER;
        if (Ntfy.parse(line) != null) return Route.NTFY;
        if (PlugIn.parse(line) != null) return Route.PLUG;
        if (FileDrop.parse(line) != null) return Route.FILES;
        if (Joined.parse(line) != null) return Route.JOINED;
        if (Toll.parse(line) != null) return Route.TOLL;
        if (Alike.asked(line)) return Route.ALIKE;
        if (Pulled.asked(line)) return Route.PULLED;
        if (Holds.parse(line) != null) return Route.HOLDS;
        if (Hindsight.asked(line)) return Route.HINDSIGHT;
        if (Around.asked(line)) return Route.MOMENT;
        if (Why.topic(l) != null) return Route.WHY;
        if (Repair.is(l)) return Route.REPAIR;
        if (Demo.handles(line)) return Route.DEMO;
        if (Contract.is(l) || Contract.parse(line, now) != null) return Route.CONTRACT;
        if (PcBus.isStatus(l) || PcBus.parse(line) != null) return Route.PC;
        if (TimeTravel.parse(line, now) != null) return Route.TIME_TRAVEL;
        if (PageWatch.isStop(l) || PageWatch.isList(l) || PageWatch.parse(line) != null) return Route.PAGE_WATCH;
        if (Slots.bookIndex(l) >= 0 || Slots.parse(l, now) != null) return Route.SLOTS;
        if (Smart.parseLeave(l, 0) >= 0) return Route.WHAT_IF;
        if (Backward.parse(l) != null) return Route.BACKWARD;
        if (Ties.asked(l)) return Route.TIES;
        if (Trial.isStop(l) || Trial.isStatus(l) || Trial.parse(l) != null) return Route.TRIAL;
        if (Handoff.parse(l) != null) return Route.HANDOFF;
        if (Replay.when(l, now) != null || Replay.recall(l) != null) return Route.REPLAY;
        if (Interval.parse(line) != null) return Route.SERVICE;
        if (Best.parse(line) != null) return Route.BEST;
        return null;
    }

    static boolean handles(String line) { return route(line) != null; }

    static void run(Context c, String q, Out o) {
        try {
            Route r = route(q);
            if (r == null) { o.text("Nothing to work out."); return; }
            switch (r) {
                case ROW: o.text(Said.make(c, Said.asked(q))); return;
                case LAST: o.text(LastUntil.answer(c, q)); return;
                case LATER: SendLater.run(c, q, o); return;
                case NTFY: Ntfy.run(c, q, o); return;
                case PLUG: PlugIn.ask(c, q, o); return;
                case FILES: FileDrop.run(c, q, o); return;
                case JOINED: Joined.run(c, q, o); return;
                case TOLL: Toll.run(c, q, o); return;
                case ALIKE: Alike.run(c, o); return;
                case PULLED: Pulled.run(c, o); return;
                case HOLDS: Holds.run(c, q, o); return;
                case HINDSIGHT: Hindsight.run(c, o); return;
                case MOMENT: o.text(Around.open(c, Around.last(c))); return;
                case TRUST: Trust.run(c, q, o); return;
                case ADAPT: Adapt.run(c, q, o); return;
                case FORECAST: Forecast.run(c, q, o); return;
                case COST: { final long[] w = Norm.parse(q, System.currentTimeMillis()); final Context c0 = c; Trace.later(c, o, new Trace.Work() { public String run() { String s = Norm.of(c0, w[0], w[1], null, 0); return s == null ? "That is over for today." : s; } }); return; }
                case SERVICE: o.text(Interval.run(c, q)); return;
                case BEST: Best.run(c, q, o); return;
                case HOUR: Make.run(c, q, o); return;
                case STORIES: { final Context c1 = c; Trace.later(c, o, new Trace.Work() { public String run() { return Story.say(c1); } }); return; }
                case SHORT: {
                    android.content.ClipData d = ((android.content.ClipboardManager) c.getSystemService(Context.CLIPBOARD_SERVICE)).getPrimaryClip(); final CharSequence t = d == null || d.getItemCount() == 0 ? null : d.getItemAt(0).coerceToText(c); final Context c2 = c; String s = t == null ? "" : t.toString(), b = Gist.brief(s);
                    if (b == null) { o.text(s.trim().isEmpty() ? "Nothing is copied." : "What you copied is short already."); return; } o.text(b); final String all = s; o.plate("slide for more", new Runnable() { public void run() { c2.startActivity(TellAct.gist(c2, null, all).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)); } }); return;
                }
                case MONTH: { final Context c0 = c; Trace.later(c, o, new Trace.Work() { public String run() { return Month.say(Month.read(c0)); } }); return; }
                case CMD: Cmd.run(c, q, o); return;
                case ROUTINE: Routine.run(c, q, o); return;
                case WHY: o.text(Why.answer(c, low(q))); return;
                case REPAIR: Repair.run(c, o); return;
                case DEMO: Demo.run(c, q, o); return;
                case CONTRACT: Contract.run(c, q, o); return;
                case PC: PcBus.run(c, q, o); return;
                case TIME_TRAVEL: TimeTravel.run(c, q, o); return;
                case PAGE_WATCH: PageWatch.run(c, q, o); return;
                case SLOTS: Slots.run(c, low(q), o); return;
                case WHAT_IF: say(o, Smart.answer(c, q)); return;
                case BACKWARD: say(o, Backward.answer(c, q)); return;
                case TIES: say(o, Ties.answer(c)); return;
                case TRIAL: Trial.run(c, q, o); return;
                case HANDOFF: say(o, Handoff.answer(c, q)); return;
                case REPLAY: say(o, Replay.answer(c, q)); return;
            }
        } catch (Throwable e) { Incidents.fail(c, "ask extra", e); o.text("That failed: " + e.getClass().getSimpleName()); }
    }

    private static String low(String s) { return s.trim().toLowerCase(Locale.ROOT); }

    private static void say(Out o, String s) { o.text(s == null ? "Nothing to work out." : s); }

    /** the background work of these modules, from the service's tick; each keeps its own pace */
    static void tick(Context c) {
        try {
            Replay.tick(c);
            PageWatch.tick(c);
            PcBus.poll(c);
            PreAnswer.tick(c);
            Demo.refresh(c);
            Proof.tick(c);
            Depart.last = Depart.read(c, HudBus.data);
            SendLater.tick(c);
            Forecast.tick(c, false);
            Adapt.tick(c);
            Foresee.tick(c);
            Look.tick(c);
            Taste.tick(c);
            Norm.tick(c);
            Lengths.tick(c); Pace.tick(c);
            Odds.tick(c);
            PcHome.tick(c);
            CtlDo.tick(c);
        } catch (Throwable e) { Incidents.fail(c, "extra tick", e); }
    }
}
