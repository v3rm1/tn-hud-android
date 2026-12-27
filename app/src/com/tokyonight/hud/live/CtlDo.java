package com.tokyonight.hud.live;

import android.content.Context;

import java.io.IOException;
import java.util.ArrayList;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/**
 * What a script in Termux can ask of TN-HUD (Ctl carries it; pref ctlOn, off by default): the phone's state, the home's rows and the
 * day, any entry of the action registry, a question to Ask, and rows of its own on the thread (kept in ctlRows, twelve at most), whose
 * tap runs a command in Termux. Sign-in codes, the clipboard and the messages' words are not told, as with the home on the PC.
 */
final class CtlDo {
    private CtlDo() { }

    private static final int MOST = 12;
    static final String HELP = "tnhud state [NAME]        the phone now, or one line of it\n"
            + "tnhud rows                the home's rows\n"
            + "tnhud day                 what is still to come today\n"
            + "tnhud actions [WORD]      what TN-HUD can do\n"
            + "tnhud run ID              do it\n"
            + "tnhud ask WORDS           open Ask with a question\n"
            + "tnhud say TEXT            speak it\n"
            + "tnhud toast TEXT          show it for a moment\n"
            + "tnhud put NAME TITLE [MORE] [--side TEXT] [--at HH:MM] [--for MINUTES] [--color NAME] [--tap COMMAND]\n"
            + "                          a row on the thread; told again it changes\n"
            + "tnhud drop NAME           take it away\n"
            + "tnhud mine                the rows put there\n"
            + "tnhud wait EVENT          until it happens, * for anything: 'arrive:*'\n"
            + "tnhud listen [EVENT]      each one as it happens\n"
            + "tnhud events              what can be waited for\n";
    static final String EVENTS = "arrive:PLACE  leave:PLACE  plugged  unplugged\nbt:DEVICE  btoff:DEVICE\napp:PACKAGE   an app came to the front\nsong:ARTIST - TITLE\n";

    private static Ctl.Line line;

    static boolean on(Context c) { return Prefs.of(c).getBoolean("ctlOn", false); }

    static synchronized String key(Context c) {
        String k = Prefs.str(c, "ctlKey", "");
        return k.length() == 32 ? k : newKey(c);
    }
    static synchronized String newKey(Context c) {
        byte[] b = new byte[20]; new java.security.SecureRandom().nextBytes(b); String k = PcHome.write32(b);
        Prefs.of(c).edit().putString("ctlKey", k).apply(); stop(); return k;
    }

    /** open while it is switched on; each minute, and when the switch or the key changes */
    static synchronized void tick(Context c0) {
        final Context c = c0.getApplicationContext();
        if (!on(c)) { stop(); return; }
        if (line != null) return;
        try { line = new Ctl.Line(Ctl.PORT, key(c), new Ctl.Desk() { public String ask(String[] w) throws Ctl.No { return answer(c, w); } }); }
        catch (IOException e) { Incidents.fail(c, "the line for scripts", e); }
    }
    static synchronized void stop() { if (line != null) line.close(); line = null; }

    // ---------------------------------------------------------------- the answers

    private static String rest(String[] w) throws Ctl.No {
        if (w.length < 2 || w[1].trim().isEmpty()) throw new Ctl.No(w[0] + " what?");
        return String.join(" ", java.util.Arrays.copyOfRange(w, 1, w.length)).trim();
    }

    private static String answer(final Context c, String[] w) throws Ctl.No {
        switch (w[0]) {
            case "help": return HELP;
            case "events": return EVENTS;
            case "state": return state(c, w.length > 1 ? w[1] : null);
            case "rows": return rows(c);
            case "day": return day(c);
            case "actions": return actions(w.length > 1 ? rest(w) : null);
            case "run": {
                final String id = rest(w); if (Actions.get(id) == null) throw new Ctl.No("no action " + id + ": \"tnhud actions\" lists them");
                String did = main(new java.util.concurrent.Callable<String>() { public String call() { return Actions.run(c, id); } });
                return did == null ? "" : did;
            }
            case "ask": { final String q = rest(w); main(new java.util.concurrent.Callable<String>() { public String call() { c.startActivity(AskAct.open(c, "ask", q)); return ""; } }); return ""; }
            case "say": { final String s = rest(w); main(new java.util.concurrent.Callable<String>() { public String call() { Voice.speak(c, s); return ""; } }); return ""; }
            case "toast": { final String s = rest(w); main(new java.util.concurrent.Callable<String>() { public String call() { Metro.toast(c, s); return ""; } }); return ""; }
            case "put": return put(c, w);
            case "drop": if (!drop(c, rest(w))) throw new Ctl.No("no row " + rest(w)); return "";
            case "mine": { StringBuilder b = new StringBuilder(); for (Ctl.Put p : puts(c)) b.append(p.name).append('\t').append(p.title).append('\n'); return b.toString(); }
            default: throw new Ctl.No("no command " + w[0] + "\n" + HELP);
        }
    }

    /** on the main thread, where the screens live */
    private static String main(java.util.concurrent.Callable<String> r) throws Ctl.No {
        FutureTask<String> f = new FutureTask<String>(r); Ask.Main.H.post(f);
        try { return f.get(8, TimeUnit.SECONDS); }
        catch (ExecutionException e) { throw new Ctl.No("that failed: " + e.getCause()); }
        catch (TimeoutException e) { throw new Ctl.No("no answer within 8 seconds"); }
        catch (InterruptedException e) { Thread.currentThread().interrupt(); throw new Ctl.No("stopped"); }
    }

    private static String state(Context c, String one) throws Ctl.No {
        java.util.LinkedHashMap<String, String> m = new java.util.LinkedHashMap<String, String>(); HudRenderer.Data d = HudBus.data; long now = System.currentTimeMillis();
        if (d != null) { m.put("battery", String.valueOf(d.battery)); m.put("charging", d.charging ? "yes" : "no"); m.put("steps", d.steps < 0 ? "" : String.valueOf(d.steps)); }
        m.put("place", Places.nowAt == null ? "" : Places.nowAt); m.put("app", Carry.home ? "home" : ShadeService.fgPkg);
        m.put("song", Link.live() && Link.mTitle != null && Link.mState == 3 ? song() : ""); m.put("focus", FocusTimer.running(c) ? Day.hm(FocusTimer.until(c)) : "");
        String next = ""; for (HomeData.Item e : HomeData.events(c)) if (!e.allDay && e.at > now && next.isEmpty()) next = Day.hm(e.at) + " " + e.title;
        m.put("next", next); m.put("view", HomeViews.NAMES[HomeViews.of(c)].toLowerCase(java.util.Locale.ROOT));
        if (one != null) { if (!m.containsKey(one)) throw new Ctl.No("no " + one + ": " + String.join(" ", m.keySet())); return m.get(one); }
        StringBuilder b = new StringBuilder(); for (java.util.Map.Entry<String, String> e : m.entrySet()) b.append(e.getKey()).append('=').append(e.getValue()).append('\n'); return b.toString();
    }
    static String song() { return (Link.mArtist == null || Link.mArtist.isEmpty() ? "" : Link.mArtist + " - ") + Link.mTitle; }

    private static String rows(Context c) {
        StringBuilder b = new StringBuilder();
        for (HomeData.Row r : HomeViews.rows(c, MetroStart.self, HudBus.data, HomeViews.of(c))) if (!PcHome.secret(r.key)) b.append(r.label()).append('\t').append(r.value).append('\t').append(r.right).append('\n');
        return b.toString();
    }
    private static String day(Context c) {
        StringBuilder b = new StringBuilder(); long now = System.currentTimeMillis();
        for (HomeData.Item e : HomeData.events(c)) if (e.allDay || e.end > now) b.append(e.allDay ? "all day" : Day.hm(e.at) + "-" + Day.hm(e.end)).append('\t').append(e.title).append('\t').append(e.loc == null ? "" : e.loc.replace('\n', ' ')).append('\n');
        return b.toString();
    }
    private static String actions(String q) {
        StringBuilder b = new StringBuilder(); String l = q == null ? "" : q.toLowerCase(java.util.Locale.ROOT);
        for (Actions.A a : Actions.ALL) if ((a.id + " " + a.title + " " + a.words).toLowerCase(java.util.Locale.ROOT).contains(l)) b.append(a.id).append('\t').append(a.title).append('\n');
        return b.toString();
    }

    // ---------------------------------------------------------------- the scripts' rows

    private static synchronized ArrayList<Ctl.Put> puts(Context c) {
        ArrayList<Ctl.Put> L = new ArrayList<Ctl.Put>(); long now = System.currentTimeMillis();
        for (String s : Prefs.str(c, "ctlRows", "").split("\n")) { Ctl.Put p = Ctl.Put.read(s); if (p != null && p.until > now) L.add(p); }
        return L;
    }
    private static synchronized void keep(Context c, ArrayList<Ctl.Put> L) {
        StringBuilder b = new StringBuilder(); for (Ctl.Put p : L) b.append(p.keep()).append('\n');
        Prefs.of(c).edit().putString("ctlRows", b.toString()).apply(); Link.changed();
    }
    private static synchronized String put(Context c, String[] w) throws Ctl.No {
        ArrayList<Ctl.Put> L = puts(c); Ctl.Put was = null; for (Ctl.Put p : L) if (w.length > 1 && p.name.equals(w[1].trim())) was = p;
        Ctl.Put p = Ctl.put(w, was, System.currentTimeMillis(), HomeData.dayAt(1) - 1);
        if (was != null) L.set(L.indexOf(was), p); else if (L.size() >= MOST) throw new Ctl.No("twelve rows is the most: drop one first"); else L.add(p);
        keep(c, L); return "";
    }
    private static synchronized boolean drop(Context c, String name) {
        ArrayList<Ctl.Put> L = puts(c); boolean had = false; for (int i = L.size() - 1; i >= 0; i--) if (L.get(i).name.equals(name)) { L.remove(i); had = true; }
        if (had) keep(c, L); return had;
    }

    private static final int[] INK = {HomeData.RED, HomeData.ORANGE, HomeData.YELLOW, HomeData.GREEN, HomeData.CYAN, HomeData.BLUE, HomeData.VIOLET};

    /** on the thread, at the time each was put there or asked for */
    static ArrayList<HomeData.Item> items(final Context c) {
        ArrayList<HomeData.Item> L = new ArrayList<HomeData.Item>(); if (!on(c)) return L; long end = HomeData.dayAt(1);
        for (final Ctl.Put p : puts(c)) {
            if (p.at >= end) continue;
            HomeData.Item e = new HomeData.Item();
            e.kind = HomeData.SCRIPT;
            e.script = p.name;
            e.at = Math.max(p.at, HomeData.dayStart());
            e.end = p.until;
            e.title = p.title;
            e.sub = p.sub;
            e.side = p.side.isEmpty() ? null : p.side;
            int k = java.util.Arrays.asList(Ctl.COLOURS).indexOf(p.color); e.col = k < 0 ? DayThread.ink(DayThread.hour(e.at)) : INK[k];
            e.own = new Options.Opts(); e.open = p.tap.isEmpty() ? null : new Runnable() { public void run() { tap(c, p); } };
            if (e.open != null) e.own.add("run it", e.open);
            e.own.add("copy", Options.copy(c, (p.title + " " + p.sub).trim())); e.clear = new Runnable() { public void run() { drop(c, p.name); } }; e.own.add("remove", e.clear); L.add(e);
        }
        return L;
    }
    private static void tap(final Context c, final Ctl.Put p) {
        if (!Termux.installed(c) || !Termux.allowed(c)) { Metro.toast(c, "Termux isn't set up for TN-HUD"); return; }
        try {
            Termux.run(c, p.tap, new Termux.Result() { public void on(String out, String err, int exit, String why) {
                String say = why != null ? why : exit != 0 ? p.name + " failed: " + (err.trim().isEmpty() ? "exit " + exit : err.trim()) : out.trim();
                if (!say.isEmpty()) Metro.toast(c, say.length() > 160 ? say.substring(0, 159) + "\u2026" : say);
            } });
        } catch (RuntimeException e) { Incidents.fail(c, "a script's row", e); Metro.toast(c, "Termux refused the command"); }
    }

    /** puts the command and its key into Termux and tries it once; done gets what it said */
    static void install(final Context c, final Vault.Done done) {
        if (!Termux.installed(c) || !Termux.allowed(c)) { done.on("Termux isn't set up for TN-HUD (Settings, Permissions)"); return; }
        String sh;
        try (java.io.InputStream in = c.getAssets().open("tnhud.sh")) {
            java.io.ByteArrayOutputStream b = new java.io.ByteArrayOutputStream();
            byte[] x = new byte[8192];
            for (int n; (n = in.read(x)) > 0; ) b.write(x, 0, n);
            sh = b.toString("UTF-8");
        }
        catch (IOException e) { Incidents.fail(c, "the tnhud command", e); done.on("The command could not be read"); return; }
        tick(c);
        String cmd = "umask 077 && mkdir -p ~/.config/tnhud && printf '%s' " + Vault.q(key(c)) + " > ~/.config/tnhud/key && printf '%s' " + Vault.q(sh) + " > $PREFIX/bin/tnhud && chmod 700 $PREFIX/bin/tnhud && tnhud state";
        try {
            Termux.run(c, cmd, new Termux.Result() { public void on(String out, String err, int exit, String why) {
                done.on(why != null ? why : exit == 0 ? "It works. In Termux: tnhud help" : "It did not work: " + (err.trim().isEmpty() ? "exit " + exit : err.trim()));
            } });
        } catch (RuntimeException e) { Incidents.fail(c, "the tnhud command", e); done.on("Termux refused. " + Termux.SETUP); }
    }
}
