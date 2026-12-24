package com.tokyonight.hud.live;

import android.content.Context;

import java.util.Locale;

/**
 * Ask's reach across the phone and the web, beyond the model: one place that decides whether a line is one of these requests
 * (handles, pure) and runs it (run), answering through Out so a request can answer later (Termux, a web page) and offer one
 * plate to tap. Each module owns its parsing and its test: Why, Repair, PageWatch, Slots, PcBus, TimeTravel, Contract, Macro, Smart.
 */
final class Extra {
    private Extra() { }

    interface Out { void text(String s); void plate(String label, Runnable act); }

    static boolean handles(String line) {
        if (line == null) return false;
        String l = line.trim().toLowerCase(Locale.ROOT);
        return Smart.parseLeave(l, 0) >= 0 || Replay.when(l, System.currentTimeMillis()) != null || Replay.recall(l) != null || Handoff.parse(l) != null
                || Why.topic(l) != null || Repair.is(l) || Slots.bookIndex(l) >= 0 || Slots.parse(l, System.currentTimeMillis()) != null
                || Demo.handles(Devices.app, line)
                || Contract.parse(line, System.currentTimeMillis()) != null || Contract.is(l)
                || PcBus.parse(line) != null || PcBus.isStatus(l) || TimeTravel.parse(line, System.currentTimeMillis()) != null
                || PageWatch.parse(line) != null || PageWatch.isStop(l) || PageWatch.isList(l);
    }

    static void run(Context c, String q, Out o) {
        String l = q == null ? "" : q.trim().toLowerCase(Locale.ROOT);
        try {
            if (Why.topic(l) != null) { o.text(Why.answer(c, l)); return; }
            if (Repair.is(l)) { Repair.run(c, o); return; }
            if (Demo.handles(c, q)) { Demo.run(c, q, o); return; }
            if (Contract.parse(q, System.currentTimeMillis()) != null || Contract.is(l)) { Contract.run(c, q, o); return; }
            if (PcBus.parse(q) != null || PcBus.isStatus(l)) { PcBus.run(c, q, o); return; }
            if (TimeTravel.parse(q, System.currentTimeMillis()) != null) { TimeTravel.run(c, q, o); return; }
            if (PageWatch.parse(q) != null || PageWatch.isStop(l) || PageWatch.isList(l)) { PageWatch.run(c, q, o); return; }
            if (Slots.bookIndex(l) >= 0 || Slots.parse(l, System.currentTimeMillis()) != null) { Slots.run(c, l, o); return; }
            String s = Smart.answer(c, q);
            o.text(s == null ? "Nothing to work out." : s);
        } catch (Throwable e) { Incidents.fail(c, "ask extra", e); o.text("That failed: " + e.getClass().getSimpleName()); }
    }
}
