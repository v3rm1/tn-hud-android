package com.tokyonight.hud.live;

import android.content.Context;

import java.util.Locale;

/**
 * Commands typed to Ask, answered at once without the model: sums over the phone's figures ("cell at 22:00"), the short commands
 * (HomeOne.command), "mix <mood>", and pipes ("slots | wa Alex", DockPipe). mine() decides whether a line is one, so that
 * a sentence is still a question; it is pure (ThreadTest).
 */
final class Typed {
    private Typed() { }
    interface Out { void say(String text, boolean done); }

    /** short enough to be a command and not a question, or a pipe */
    static boolean mine(String q) {
        String s = q.trim(); if (s.isEmpty() || s.endsWith("?") || s.indexOf('\n') >= 0) return false;
        return DockPipe.splitPipe(s) != null || s.split("\\s+").length <= 4;
    }

    /** commands that open a sheet over the home: Ask steps aside first */
    static boolean onHome(String q) {
        String w = q.trim().toLowerCase(Locale.ROOT);
        return w.equals("focus") || w.equals("power") || w.equals("mode") || w.equals("pad") || w.equals("scratch") || w.equals("snapshot");
    }

    /** true when the line was a command; the answer comes through out, at once or a moment later */
    static boolean run(final Context c, final String q, final Out out) {
        String sum = Formula.line(c, q); if (sum != null) { out.say(sum, true); return true; }
        final MetroStart ms = MetroStart.self; if (ms == null || !mine(q)) return false;
        String[] pipe = DockPipe.splitPipe(q); String first = pipe == null ? q : pipe[0];
        if (DockPipe.runAsync(ms, first, pipe == null ? null : pipe[1], out)) return true;
        if (pipe == null && q.toLowerCase(Locale.ROOT).startsWith("mix ")) {
            final String mood = q.substring(4).trim(); out.say("mixing\u2026", false);
            Bg.thread(new Runnable() {
                public void run() {
                    String r;
                    try { r = Mix.make(c, mood); } catch (Throwable t) { r = null; }
                    out.say(r == null ? "No mix: it needs your music library and the model running." : r, true);
                }
            }, "tnhud-typed-mix").start();
            return true;
        }
        String a = HomeOne.command(ms, first); if (a == null || a.startsWith("Usage")) return false;
        out.say(pipe == null ? a : DockPipe.sink(ms, pipe[1], a), true); return true;
    }
}
