package com.tokyonight.hud.live;

import android.content.Context;

import java.util.ArrayList;
import java.util.Locale;

/**
 * Macros: record a run of taps and swipes once, replay it from Ask or a trigger ("when I plug in at night, run macro bedtime"). Recording reads the touchscreen's
 * raw events as the shell user through Shizuku (`getevent -l`, the same stream the bottom-edge swipe uses): the first finger's coordinates and when it touched
 * and lifted, nothing of what is on screen. Each touch becomes a tap, a long press or a swipe with the wait before it (kept to five seconds, so a macro doesn't
 * replay your pauses). A recording ends by "stop recording" (the last five seconds, which are the taps that came back here to say it, are cut) or by itself
 * after ninety seconds. Replay is `input tap` and `input swipe` as the shell, from the start of the macro to its end, at most sixty steps; it refuses on
 * the lock screen and stops with "stop macro". Macros live in pref mcList (names) and mc_<name> ("kind x1 y1 x2 y2 delay duration" lines). A macro is only as
 * good as the screen it was recorded on: if an app moves a button, the tap misses.
 */
final class Macro {
    private Macro() { }

    static final class Step { String kind; int x1, y1, x2, y2; long delay, dur; }

    /** the touch stream's state machine (pure: lines and times in, steps out) */
    static final class Rec {
        final float maxX, maxY, sw, sh;
        int slot; boolean down, dirty, first; float x, y, x0, y0; long downT, lastUp = -1;
        final ArrayList<Step> steps = new ArrayList<Step>();
        final ArrayList<Long> downAt = new ArrayList<Long>();
        Rec(float maxX, float maxY, float sw, float sh) { this.maxX = maxX; this.maxY = maxY; this.sw = sw; this.sh = sh; }

        static long hex(String v) { try { return Long.parseLong(v, 16); } catch (NumberFormatException e) { return 0; } }

        void line(String ln, long now) {
            String[] f = ln.trim().split("\\s+");
            if (f.length < 3) return;
            String code = f[1], val = f[2];
            if ("ABS_MT_SLOT".equals(code)) { slot = (int) hex(val); return; }
            if ("SYN_REPORT".equals(code)) { if (dirty) frame(now); dirty = false; return; }
            if (slot != 0) return;
            if ("ABS_MT_TRACKING_ID".equals(code)) {
                if ("ffffffff".equals(val)) { if (down) up(now); down = false; }
                else { down = true; first = true; downT = now; }
                dirty = true;
            } else if ("ABS_MT_POSITION_X".equals(code)) { x = hex(val); dirty = true; }
            else if ("ABS_MT_POSITION_Y".equals(code)) { y = hex(val); dirty = true; }
        }

        void frame(long now) { if (down && first) { first = false; x0 = x; y0 = y; } }

        void up(long now) {
            int px0 = Math.round(x0 / maxX * sw), py0 = Math.round(y0 / maxY * sh), px1 = Math.round(x / maxX * sw), py1 = Math.round(y / maxY * sh);
            Step s = new Step();
            s.x1 = px0; s.y1 = py0; s.x2 = px1; s.y2 = py1; s.dur = Math.max(30, now - downT);
            double moved = Math.hypot(px1 - px0, py1 - py0);
            if (moved < 24) { s.x2 = px0; s.y2 = py0; s.kind = s.dur >= 600 ? "swipe" : "tap"; }          // a long press is a swipe that stays
            else { s.kind = "swipe"; s.dur = Math.max(80, Math.min(s.dur, 1500)); }
            s.delay = lastUp < 0 ? 0 : Math.max(0, Math.min(5000, downT - lastUp));
            steps.add(s); downAt.add(downT);
            lastUp = now;
        }

        /** drops the steps that began within tail ms of the end: the taps that came back to stop the recording */
        void trim(long now, long tail) { while (!steps.isEmpty() && now - downAt.get(downAt.size() - 1) < tail) { steps.remove(steps.size() - 1); downAt.remove(downAt.size() - 1); } }
    }

    static String clean(String n) { return n == null ? "" : n.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9 äöüß-]", "").replaceAll("\\s+", " ").trim(); }

    static ArrayList<String> names(Context c) {
        ArrayList<String> L = new ArrayList<String>();
        for (String s : Prefs.of(c).getString("mcList", "").split("\n")) if (!s.isEmpty()) L.add(s);
        return L;
    }

    static String encode(ArrayList<Step> S) {
        StringBuilder b = new StringBuilder();
        for (Step s : S) b.append(s.kind).append('\t').append(s.x1).append('\t').append(s.y1).append('\t').append(s.x2).append('\t').append(s.y2).append('\t').append(s.delay).append('\t').append(s.dur).append('\n');
        return b.toString();
    }

    static ArrayList<Step> decode(String t) {
        ArrayList<Step> S = new ArrayList<Step>();
        for (String ln : t.split("\n")) {
            String[] f = ln.split("\t");
            if (f.length < 7) continue;
            try {
                Step s = new Step();
                s.kind = f[0];
                s.x1 = Integer.parseInt(f[1]);
                s.y1 = Integer.parseInt(f[2]);
                s.x2 = Integer.parseInt(f[3]);
                s.y2 = Integer.parseInt(f[4]);
                s.delay = Long.parseLong(f[5]);
                s.dur = Long.parseLong(f[6]);
                S.add(s);
            } catch (NumberFormatException ignored) { }
        }
        return S;
    }

    static synchronized void save(Context c, String name, ArrayList<Step> S) {
        ArrayList<String> L = names(c);
        if (!L.contains(name)) L.add(name);
        StringBuilder b = new StringBuilder(); for (String n : L) b.append(n).append('\n');
        Prefs.of(c).edit().putString("mcList", b.toString()).putString("mc_" + name, encode(S)).apply();
    }

    // ---------------------------------------------------------------- recording

    static volatile Rec rec; static volatile Priv.Stream stream; static volatile String recName = ""; static volatile boolean running;
    static android.os.Handler hh;
    static synchronized android.os.Handler H() { if (hh == null) hh = new android.os.Handler(android.os.Looper.getMainLooper()); return hh; }   // made when first needed: the tests load this class without Android

    /** {device, maxX, maxY}: the touchscreen (a multi-touch device, preferring one named "touchscreen"), or null */
    static Object[] device() {
        String info = Priv.run("getevent -pl");
        if (info == null) return null;
        String dev = null, cur = null, name = ""; float bx = 4095, by = 4095, cx = -1, cy = -1; boolean named = false;
        for (String ln : (info + "\nadd device /end").split("\n")) {
            String t = ln.trim();
            if (t.startsWith("add device")) {
                if (cur != null && cx > 0 && cy > 0) { boolean isScreen = name.contains("touchscreen"); if (dev == null || (isScreen && !named)) { dev = cur; bx = cx; by = cy; named = isScreen; } }
                cur = t.substring(t.indexOf('/')).trim(); name = ""; cx = -1; cy = -1; continue;
            }
            if (t.startsWith("name:")) name = t.toLowerCase(Locale.ROOT);
            else if (t.startsWith("ABS_MT_POSITION_X")) cx = EdgeSwipe.max(t);
            else if (t.startsWith("ABS_MT_POSITION_Y")) cy = EdgeSwipe.max(t);
        }
        return dev == null ? null : new Object[]{dev, bx, by};
    }

    static float[] screen() {
        String o = Priv.run("wm size 2>&1");
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("(\\d{3,5})x(\\d{3,5})").matcher(o == null ? "" : o);
        String last = null; float w = 0, h = 0;
        while (m.find()) { w = Float.parseFloat(m.group(1)); h = Float.parseFloat(m.group(2)); }
        return w > 0 ? new float[]{w, h} : null;
    }

    /** starts recording; the answer in words (blocking: shell commands) */
    static synchronized String start(final Context c, String name) {
        if (!Priv.ready()) return "Shizuku isn't running or allowed for TN-HUD.";
        name = clean(name);
        if (name.isEmpty()) return "Name it: \u201crecord macro bedtime\u201d.";
        if (rec != null) return "Already recording \u201c" + recName + "\u201d. Say \u201cstop recording\u201d.";
        Object[] d = device(); float[] sc = screen();
        if (d == null || sc == null) return "Couldn't find the touchscreen or the screen size.";
        rec = new Rec((Float) d[1], (Float) d[2], sc[0], sc[1]); recName = name; 
        final Rec r = rec;
        stream = Priv.stream("getevent -l " + d[0], new Priv.Line() { public void on(String ln) { r.line(ln, System.currentTimeMillis()); } }, null);
        H().postDelayed(autoStop, 90000L);
        return "Recording \u201c" + name + "\u201d: do it now, then come back and say \u201cstop recording\u201d (the last five seconds are cut). It stops by itself after 90 seconds.";
    }

    static final Runnable autoStop = new Runnable() { public void run() { if (rec != null && app != null) { String s = stop(app, false); Metro.toast(app, s); } } };
    static Context app;

    static synchronized String stop(Context c, boolean trim) {
        app = c.getApplicationContext();
        Rec r = rec;
        if (r == null) return "Not recording.";
        H().removeCallbacks(autoStop);
        Priv.Stream s = stream; if (s != null) s.destroy();
        long now = System.currentTimeMillis();
        if (trim) r.trim(now, 5000L);
        rec = null; stream = null;
        if (r.steps.isEmpty()) return "Nothing was recorded.";
        if (r.steps.size() > 60) { while (r.steps.size() > 60) r.steps.remove(r.steps.size() - 1); }
        save(c, recName, r.steps);
        return "Saved macro \u201c" + recName + "\u201d: " + r.steps.size() + (r.steps.size() == 1 ? " step" : " steps") + ". Run it with \u201crun macro " + recName + "\u201d.";
    }

    // ---------------------------------------------------------------- replay

    static volatile boolean cancel;

    static String run(final Context c, String name) {
        name = clean(name);
        if (!Priv.ready()) return "Shizuku isn't running or allowed for TN-HUD.";
        if (running) return "A macro is already running. Say \u201cstop macro\u201d.";
        try { Trigger.did(c, "macro:" + name); } catch (Throwable ignored) { }
        String t = Prefs.of(c).getString("mc_" + name, "");
        if (t.isEmpty()) return "No macro called \u201c" + name + "\u201d. Say \u201cmacros\u201d for the list.";
        try {
            android.app.KeyguardManager km = (android.app.KeyguardManager) c.getSystemService(Context.KEYGUARD_SERVICE);
            if (km != null && km.isKeyguardLocked()) return "Unlock the phone first: taps can't reach an app through the lock screen.";
        } catch (Throwable ignored) { }
        final ArrayList<Step> S = decode(t);
        if (S.isEmpty()) return "The macro \u201c" + name + "\u201d is empty.";
        running = true; cancel = false;
        final String nm = name;
        Bg.thread(new Runnable() { public void run() {
            try {
                int n = 0;
                for (Step s : S) {
                    if (cancel || n++ >= 60) break;
                    try { Thread.sleep(Math.min(5000L, s.delay)); } catch (InterruptedException ignored) { }
                    if (cancel) break;
                    Priv.run(s.kind.equals("tap") ? "input tap " + s.x1 + " " + s.y1 : "input swipe " + s.x1 + " " + s.y1 + " " + s.x2 + " " + s.y2 + " " + Math.max(30, s.dur));
                }
            } finally { running = false; }
        } }, "tnhud-macro").start();
        return "Running \u201c" + nm + "\u201d: " + S.size() + " steps.";
    }

    static String list(Context c) {
        ArrayList<String> L = names(c);
        if (L.isEmpty()) return "No macros. Say \u201crecord macro bedtime\u201d, do the taps, then \u201cstop recording\u201d.";
        StringBuilder b = new StringBuilder("Macros:");
        for (String n : L) b.append("\n").append(n).append(" (").append(decode(Prefs.of(c).getString("mc_" + n, "")).size()).append(" steps)");
        return b.toString();
    }

    static String delete(Context c, String name) {
        name = clean(name);
        ArrayList<String> L = names(c);
        if (!L.remove(name)) return "No macro called \u201c" + name + "\u201d.";
        StringBuilder b = new StringBuilder(); for (String n : L) b.append(n).append('\n');
        Prefs.of(c).edit().putString("mcList", b.toString()).remove("mc_" + name).apply();
        return "Deleted \u201c" + name + "\u201d.";
    }

    /** Brain.quickParse: {"intent","macro","how",record|stop|run|cancel|list|delete,"name",n} or null */
    static Object[] parse(String l) {
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("^(?:start )?(?:record|recording|make|create) (?:a )?macro (?:called |named )?(.{1,30})$").matcher(l);
        if (m.find()) return new Object[]{"intent", "macro", "how", "record", "name", m.group(1)};
        if (l.matches("^stop recording(?: macro)?$|^save (?:the )?macro$|^end recording$")) return new Object[]{"intent", "macro", "how", "stop"};
        m = java.util.regex.Pattern.compile("^(?:run|play|do|start|replay) (?:the )?macro (.{1,30})$").matcher(l);
        if (m.find()) return new Object[]{"intent", "macro", "how", "run", "name", m.group(1)};
        if (l.matches("^(?:stop|cancel) (?:the )?macro$")) return new Object[]{"intent", "macro", "how", "cancel"};
        if (l.matches("^(?:macros|list macros|my macros|show macros)$")) return new Object[]{"intent", "macro", "how", "list"};
        m = java.util.regex.Pattern.compile("^(?:delete|remove|forget) (?:the )?macro (.{1,30})$").matcher(l);
        if (m.find()) return new Object[]{"intent", "macro", "how", "delete", "name", m.group(1)};
        return null;
    }
}
