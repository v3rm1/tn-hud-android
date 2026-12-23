package com.tokyonight.hud.live;

import java.util.ArrayList;
import java.util.HashSet;

/**
 * Rules Ask proposes: when the same thing (plugging in, earbuds connecting, arriving somewhere) is followed, within ten minutes,
 * by the same action you start by hand, on three different days, "when X, do Y" is offered as a rule. Pure: the state is one
 * string, a line per pair "event \t action \t days \t lastDay", and the recent events one string "event \t ms" per line.
 */
final class RoutineLearn {
    private RoutineLearn() { }

    static final long WINDOW = 10 * 60000L;
    static final int NEED = 3;
    static final int MAX_PAIRS = 40;

    static final class Pair {
        final String event, action; final int days;
        Pair(String event, String action, int days) { this.event = event; this.action = action; this.days = days; }
    }

    /** the recent events with the new one added; older than the window or beyond six are dropped */
    static String event(String recent, String event, long now) {
        StringBuilder b = new StringBuilder();
        int n = 0;
        String[] L = recent == null ? new String[0] : recent.split("\n");
        for (int i = Math.max(0, L.length - 5); i < L.length; i++) {
            String[] f = L[i].split("\t");
            if (f.length != 2) continue;
            try { if (now - Long.parseLong(f[1]) <= WINDOW && !f[0].equals(event)) { b.append(L[i]).append('\n'); n++; } } catch (NumberFormatException ignored) { }
        }
        return b.append(event).append('\t').append(now).append('\n').toString();
    }

    /** an action started by hand at now: the pair with every recent event, counted once a day */
    static String did(String state, String recent, String action, long now, long day) {
        String s = state == null ? "" : state;
        if (recent == null) return s;
        for (String ln : recent.split("\n")) {
            String[] f = ln.split("\t");
            if (f.length != 2) continue;
            try { if (now - Long.parseLong(f[1]) > WINDOW || now < Long.parseLong(f[1])) continue; } catch (NumberFormatException e) { continue; }
            s = bump(s, f[0], action, day);
        }
        return s;
    }

    private static String bump(String state, String event, String action, long day) {
        ArrayList<String> out = new ArrayList<String>();
        boolean seen = false;
        for (String ln : state.split("\n")) {
            String[] f = ln.split("\t");
            if (f.length != 4) continue;
            if (f[0].equals(event) && f[1].equals(action)) {
                seen = true;
                int d = Integer.parseInt(f[2]); long last = Long.parseLong(f[3]);
                if (last != day) { d++; last = day; }
                out.add(event + "\t" + action + "\t" + d + "\t" + last);
            } else out.add(ln);
        }
        if (!seen) out.add(event + "\t" + action + "\t1\t" + day);
        while (out.size() > MAX_PAIRS) {                                   // the weakest, oldest pair goes
            int w = 0;
            for (int i = 1; i < out.size(); i++) if (Integer.parseInt(out.get(i).split("\t")[2]) < Integer.parseInt(out.get(w).split("\t")[2])) w = i;
            out.remove(w);
        }
        StringBuilder b = new StringBuilder();
        for (String l : out) b.append(l).append('\n');
        return b.toString();
    }

    /** the pairs seen on enough days that are not rules yet and not dismissed; most days first */
    static ArrayList<Pair> propose(String state, java.util.Collection<String> ruleKeys, String hidden) {
        ArrayList<Pair> out = new ArrayList<Pair>();
        HashSet<String> off = new HashSet<String>();
        if (hidden != null) for (String h : hidden.split("\n")) if (!h.isEmpty()) off.add(h);
        if (state == null) return out;
        for (String ln : state.split("\n")) {
            String[] f = ln.split("\t");
            if (f.length != 4) continue;
            int d = Integer.parseInt(f[2]);
            String key = f[0] + "\t" + f[1];
            if (d < NEED || off.contains(key) || ruleKeys.contains(key)) continue;
            out.add(new Pair(f[0], f[1], d));
        }
        java.util.Collections.sort(out, new java.util.Comparator<Pair>() { public int compare(Pair a, Pair b) { return b.days - a.days; } });
        return out;
    }

    /** the event in words: "you plug in", "Galaxy Buds connect", "you arrive at home" */
    static String words(String event) {
        if (event.equals("plugged")) return "you plug in";
        if (event.equals("unplugged")) return "you unplug";
        int i = event.indexOf(':');
        String n = i >= 0 ? event.substring(i + 1) : event;
        if (event.startsWith("bt:")) return n + " connects";
        if (event.startsWith("btoff:")) return n + " disconnects";
        if (event.startsWith("arrive:")) return "you arrive at " + n;
        if (event.startsWith("leave:")) return "you leave " + n;
        return event;
    }
}
