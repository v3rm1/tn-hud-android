package com.tokyonight.hud.live;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.ArrayList;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * When / then rules on what the phone sees: "when I plug in, wind down", "when my earbuds connect, morning radio", "when I arrive at home,
 * Bedside scene". Each rule is an event and one entry of the action registry (Actions, the kind that does something rather than opens a
 * page, since a page can't open from the background). They are written in the dock's ask line or to Ask, listed with "triggers" and removed
 * with "remove trigger 2". Events: plugged, unplugged, bt:<name> and btoff:<name> (a Bluetooth device whose name contains it), arrive:<place>,
 * leave:<place>. Rules live in pref trRules ("event \t action id" lines); a rule fires at most once a minute, and the last runs are kept in
 * trLog for the list. Hooks: HudSampler.battery (power), Devices.rx (Bluetooth), Places.track (places).
 */
final class Trigger {
    private Trigger() { }

    static SharedPreferences sp(Context c) { return Prefs.of(c); }

    static ArrayList<String[]> rules(Context c) {
        ArrayList<String[]> L = new ArrayList<String[]>();
        for (String ln : sp(c).getString("trRules", "").split("\n")) { String[] f = ln.split("\t", -1); if (f.length == 2 && !f[0].isEmpty()) L.add(f); }
        return L;
    }

    static void save(Context c, ArrayList<String[]> L) {
        StringBuilder b = new StringBuilder();
        for (String[] f : L) b.append(f[0]).append('\t').append(f[1]).append('\n');
        sp(c).edit().putString("trRules", b.toString()).apply();
    }

    static final int MAX = 12;

    /** adds a rule; returns "" when it is in, else why not */
    static synchronized String add(Context c, String event, String actionName) {
        if (event.startsWith("app?:") || event.startsWith("appoff?:")) {            // an app in front: its package, found now
            boolean off = event.startsWith("appoff?:");
            String[] ap = NetCut.app(c, event.substring(event.indexOf(':') + 1));
            if (ap == null) return "No app called \u201c" + event.substring(event.indexOf(':') + 1) + "\u201d.";
            event = (off ? "appoff:" : "app:") + ap[0].toLowerCase(Locale.ROOT);
        }
        java.util.regex.Matcher nm = Pattern.compile("^(block|cut off|cut|unblock|allow)(?: the)? (.{2,30}?)(?:'s)?(?: network| internet| data)?$").matcher(actionName.trim());
        if (nm.find()) {                                           // an app's network off or on (NetCut)
            String[] ap = NetCut.app(c, nm.group(2));
            if (ap == null) return "No app called \u201c" + nm.group(2) + "\u201d.";
            if (!NetCut.safe(ap[0])) return "TN-HUD won't block " + ap[1] + ".";
            String id = (nm.group(1).startsWith("un") || nm.group(1).equals("allow") ? "net-on:" : "net-off:") + ap[0];
            ArrayList<String[]> R = rules(c);
            for (String[] f : R) if (f[0].equals(event) && f[1].equals(id)) return "That rule is already there.";
            if (R.size() >= MAX) return "Twelve rules is the most; remove one first.";
            R.add(new String[]{event, id});
            save(c, R);
            return "";
        }
        java.util.regex.Matcher mc = Pattern.compile("^(?:run |play )?macro (.{1,30})$").matcher(actionName.trim().toLowerCase(Locale.ROOT));
        if (mc.find()) {                                           // a recorded macro (Macro)
            String name = Macro.clean(mc.group(1));
            if (!Macro.names(c).contains(name)) return "No macro called \u201c" + name + "\u201d. Say \u201cmacros\u201d for the list.";
            ArrayList<String[]> R = rules(c);
            for (String[] f : R) if (f[0].equals(event) && f[1].equals("macro:" + name)) return "That rule is already there.";
            if (R.size() >= MAX) return "Twelve rules is the most; remove one first.";
            R.add(new String[]{event, "macro:" + name});
            save(c, R);
            return "";
        }
        java.util.regex.Matcher mm = Pattern.compile("^(walk|walking|run|dinner|cooking) mix$").matcher(actionName.trim().toLowerCase(Locale.ROOT));
        if (mm.find()) {                                           // a mix that fits something (KeyLib)
            String id = mm.group(1).startsWith("din") || mm.group(1).startsWith("cook") ? "mix:dinner" : "mix:walk";
            ArrayList<String[]> R = rules(c);
            for (String[] f : R) if (f[0].equals(event) && f[1].equals(id)) return "That rule is already there.";
            if (R.size() >= MAX) return "Twelve rules is the most; remove one first.";
            R.add(new String[]{event, id});
            save(c, R);
            return "";
        }
        String dp = Display.profile(actionName);
        if (dp != null) {                                          // text size and animations (Display)
            ArrayList<String[]> R = rules(c);
            for (String[] f : R) if (f[0].equals(event) && f[1].equals("display:" + dp)) return "That rule is already there.";
            if (R.size() >= MAX) return "Twelve rules is the most; remove one first.";
            R.add(new String[]{event, "display:" + dp});
            save(c, R);
            return "";
        }
        Actions.A a = Actions.match(actionName);
        if (a == null) return "No action called “" + actionName + "”. Ask “what can you do” for the list.";
        if (a.kind != Actions.DO) return a.title + " is a page; a rule can only do things (a page can't open from the background).";
        ArrayList<String[]> L = rules(c);
        for (String[] f : L) if (f[0].equals(event) && f[1].equals(a.id)) return "That rule is already there.";
        if (L.size() >= MAX) return "Twelve rules is the most; remove one first.";
        L.add(new String[]{event, a.id});
        save(c, L);
        return "";
    }

    /** removes rule n (from 1, as listed); false when there is none */
    static synchronized boolean remove(Context c, int n) {
        ArrayList<String[]> L = rules(c);
        if (n < 1 || n > L.size()) return false;
        L.remove(n - 1);
        save(c, L);
        return true;
    }

    static synchronized void clear(Context c) { sp(c).edit().remove("trRules").apply(); }

    /** true while a rule's own action runs, so what it does is not taken for something done by hand */
    static volatile boolean firing;

    // ---- rules Ask proposes (RoutineLearn): an event, then the same action by hand within ten minutes, on three days
    static synchronized void saw(Context c, String ev) {
        if (ev.startsWith("app:") || ev.startsWith("appoff:")) return;
        sp(c).edit().putString("rtRecent", RoutineLearn.event(sp(c).getString("rtRecent", ""), ev, System.currentTimeMillis())).apply();
    }

    static synchronized void did(Context c, String action) {
        if (firing) return;
        long now = System.currentTimeMillis();
        String st = RoutineLearn.did(sp(c).getString("rtPairs", ""), sp(c).getString("rtRecent", ""), action, now, now / 86400000L);
        sp(c).edit().putString("rtPairs", st).apply();
    }

    /** {event, action id, days, words for the event, name of the action} */
    static ArrayList<String[]> proposals(Context c) {
        ArrayList<String> keys = new ArrayList<String>();
        for (String[] r : rules(c)) keys.add(r[0] + "\t" + r[1]);
        ArrayList<String[]> out = new ArrayList<String[]>();
        for (RoutineLearn.Pair p : RoutineLearn.propose(sp(c).getString("rtPairs", ""), keys, sp(c).getString("rtHide", ""))) {
            Actions.A a = p.action.startsWith("macro:") ? null : Actions.get(p.action);
            String name = p.action.startsWith("macro:") ? "macro " + p.action.substring(6) : a == null ? null : a.title;
            if (name == null || out.size() >= 2) continue;
            out.add(new String[]{p.event, p.action, String.valueOf(p.days), RoutineLearn.words(p.event), name});
        }
        return out;
    }

    static synchronized String accept(Context c, String event, String action) {
        ArrayList<String[]> R = rules(c);
        for (String[] f : R) if (f[0].equals(event) && f[1].equals(action)) return "That rule is already there.";
        if (R.size() >= MAX) return "Twelve rules is the most; remove one first.";
        R.add(new String[]{event, action});
        save(c, R);
        return "Rule added: when " + RoutineLearn.words(event) + ", " + (action.startsWith("macro:") ? "macro " + action.substring(6) : Actions.get(action) == null ? action : Actions.get(action).title.toLowerCase(Locale.ROOT));
    }

    static void hide(Context c, String event, String action) { sp(c).edit().putString("rtHide", sp(c).getString("rtHide", "") + event + "\t" + action + "\n").apply(); }

    /** an event happened: run the rules for it */
    static void fire(final Context c0, String event) {
        final Context c = c0.getApplicationContext() != null ? c0.getApplicationContext() : c0;
        final String ev = event.toLowerCase(Locale.ROOT);
        if (!ev.startsWith("app")) Ctl.event(ev);               // for a script that waits; the app in front comes from the service
        try { saw(c, ev); } catch (Throwable ignored) { }
        ArrayList<String[]> L;
        try { L = rules(c); } catch (Throwable t) { return; }
        long now = System.currentTimeMillis();
        for (String[] f : L) {
            if (!matches(f[0], ev)) continue;
            String key = "trAt_" + f[0] + "_" + f[1];
            if (now - sp(c).getLong(key, 0) < 60000L) continue;
            sp(c).edit().putLong(key, now).apply();
            String did;
            firing = true;
            try { did = f[1].startsWith("net-") ? NetCut.run(c, f[1]) : f[1].startsWith("mix:") ? KeyLib.run(c, f[1]) : f[1].startsWith("macro:") ? Macro.run(c, f[1].substring(6)) : f[1].startsWith("display:") ? Display.apply(c, f[1].substring(8)) : Actions.run(c, f[1]); } catch (Throwable t) { did = null; } finally { firing = false; }
            note(c, now, f[0], f[1], did);
        }
    }

    /** a rule's event matches what happened: equal, or a device rule whose name is part of the one seen */
    static boolean matches(String rule, String seen) {
        if (rule.equals(seen)) return true;
        return (rule.startsWith("bt:") && seen.startsWith("bt:") || rule.startsWith("btoff:") && seen.startsWith("btoff:")) && seen.contains(rule.substring(rule.indexOf(':') + 1));
    }

    // ---- the app in front, for "when I open Kindle, big text": the newest foreground event of Android's usage log, looked at every three
    //      seconds while the screen is on and while a rule needs it (needs usage access)
    static volatile String fg = ""; static boolean watching;
    static android.os.Handler wh;

    static boolean wantsApps(Context c) {
        if (AppRules.any(c)) return true;
        for (String[] f : rules(c)) if (f[0].startsWith("app:") || f[0].startsWith("appoff:")) return true;
        return false;
    }

    static synchronized void ensureWatch(final Context c0) {
        if (watching || !wantsApps(c0)) return;
        watching = true;
        final Context c = c0.getApplicationContext();
        if (wh == null) { android.os.HandlerThread t = new android.os.HandlerThread("tnhud-appwatch", android.os.Process.THREAD_PRIORITY_BACKGROUND); t.start(); wh = new android.os.Handler(t.getLooper()); }
        wh.post(new Runnable() { public void run() {
            if (!wantsApps(c)) { watching = false; return; }
            try {
                android.os.PowerManager pm = (android.os.PowerManager) c.getSystemService(Context.POWER_SERVICE);
                if (pm != null && pm.isInteractive()) {
                    android.app.usage.UsageStatsManager um = (android.app.usage.UsageStatsManager) c.getSystemService(Context.USAGE_STATS_SERVICE);
                    long now = System.currentTimeMillis();
                    android.app.usage.UsageEvents ev = um.queryEvents(now - 20000L, now);
                    android.app.usage.UsageEvents.Event e = new android.app.usage.UsageEvents.Event();
                    String top = null;
                    while (ev.hasNextEvent()) {
                        ev.getNextEvent(e);
                        if (e.getEventType() != 1) continue;                  // MOVE_TO_FOREGROUND
                        String pk = e.getPackageName();
                        if (pk.equals(c.getPackageName()) || pk.contains("launcher") || pk.contains("systemui") || pk.contains("inputmethod") || pk.contains("honeyboard") || pk.equals("android")) continue;
                        top = pk;
                    }
                    if (top != null && !top.equals(fg)) {
                        String was = fg; fg = top;
                        if (ShadeService.instance == null) AppRules.onForeground(c, was, top);   // the service says so itself, and also when the home is back
                        if (!was.isEmpty()) fire(c, "appoff:" + was);
                        fire(c, "app:" + top);
                    }
                }
            } catch (Throwable ignored) { }
            wh.postDelayed(this, 3000);
        } });
    }

    static synchronized void note(Context c, long at, String event, String id, String did) {
        StringBuilder b = new StringBuilder();
        b.append(at).append('\t').append(say(event)).append(" › ").append(did == null ? "did not run: " + id : did).append('\n');
        String[] old = sp(c).getString("trLog", "").split("\n");
        for (int i = 0; i < old.length && i < 7; i++) if (!old[i].isEmpty()) b.append(old[i]).append('\n');
        sp(c).edit().putString("trLog", b.toString()).apply();
    }

    /** an event in words: "plugged in", "earbuds connect", "arrive at home" */
    static String say(String ev) {
        if (ev.equals("plugged")) return "plugged in";
        if (ev.equals("unplugged")) return "unplugged";
        int i = ev.indexOf(':');
        if (i < 0) return ev;
        String k = ev.substring(0, i), v = ev.substring(i + 1);
        if (k.equals("app") || k.equals("appoff")) return (k.equals("app") ? "open " : "close ") + v;
        return k.equals("bt") ? v + " connects" : k.equals("btoff") ? v + " disconnects" : k.equals("arrive") ? "arrive at " + v : k.equals("leave") ? "leave " + v : ev;
    }

    /** the rules and the last runs, for the answer to "triggers" */
    static String list(Context c) {
        ArrayList<String[]> L = rules(c);
        StringBuilder b = new StringBuilder();
        if (L.isEmpty()) b.append("No triggers. Say “when I plug in, wind down”, “when my buds connect, morning radio” or “when I arrive at home, bedside”.");
        else {
            b.append("Triggers:");
            for (int i = 0; i < L.size(); i++) { b.append('\n').append(i + 1).append(". when ").append(say(L.get(i)[0])).append(": ").append(title(c, L.get(i)[1])); }
        }
        String lg = sp(c).getString("trLog", "");
        if (!lg.isEmpty()) {
            b.append("\nLast runs:");
            java.text.SimpleDateFormat df = new java.text.SimpleDateFormat("EEE HH:mm", Locale.UK);
            int n = 0;
            for (String ln : lg.split("\n")) { String[] f = ln.split("\t", 2); if (f.length < 2 || n++ >= 4) continue; try { b.append("\n").append(df.format(new java.util.Date(Long.parseLong(f[0])))).append("  ").append(f[1]); } catch (NumberFormatException ignored) { } }
        }
        return b.toString();
    }

    static final Pattern RULE = Pattern.compile("^(?:when|whenever|if|once|as soon as|every time|each time) (.+?)(?:, then |, | then |: )(?:do |run |start |open |turn on |show )?(.{2,40})$");

    /** an action id in words: a registry entry's title, or "block Spotify" for a network rule */
    static String title(Context c, String id) {
        if (id.startsWith("net-")) {
            String pkg = id.substring(id.indexOf(':') + 1), l = pkg;
            try { android.content.pm.PackageManager pm = c.getPackageManager(); l = String.valueOf(pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0))); } catch (Throwable ignored) { }
            return (id.startsWith("net-off:") ? "block " : "unblock ") + l + "'s network";
        }
        if (id.startsWith("display:")) return Display.title(id.substring(8));
        if (id.startsWith("macro:")) return "macro " + id.substring(6);
        if (id.startsWith("mix:")) return id.equals("mix:dinner") ? "dinner mix" : "walk mix";
        Actions.A a = Actions.get(id);
        return a == null ? id : a.title;
    }

    /** the title of the action a rule's words name, for the answer that it was added */
    static String titleOf(Context c, String words) {
        if (words.trim().toLowerCase(Locale.ROOT).matches("^(?:run |play )?macro .{1,30}$")) return "macro " + Macro.clean(words.replaceFirst("(?i)^(?:run |play )?macro ", ""));
        if (words.trim().toLowerCase(Locale.ROOT).matches("^(walk|walking|run|dinner|cooking) mix$")) return words.trim().toLowerCase(Locale.ROOT).matches("^(dinner|cooking) mix$") ? "dinner mix" : "walk mix";
        String dp = Display.profile(words);
        if (dp != null) return Display.title(dp);
        Actions.A a = Actions.match(words);
        if (a != null) return a.title;
        java.util.regex.Matcher nm = Pattern.compile("^(block|cut off|cut|unblock|allow)(?: the)? (.{2,30}?)(?:'s)?(?: network| internet| data)?$").matcher(words.trim());
        if (nm.find()) return (nm.group(1).startsWith("un") || nm.group(1).equals("allow") ? "unblock " : "block ") + nm.group(2) + "'s network";
        return words;
    }

    /** the action first: "silence the phone when I get home", "wind down every time I plug in" */
    static final Pattern RULE_BACK = Pattern.compile("^(?:please )?(?:do |run |start |open |turn on |show )?(.{2,40}?),? (?:when|whenever|if|once|as soon as|every time|each time) (.+)$");

    /** places by other names: "the office" is work, "my flat" is home */
    static String placeWord(String p) {
        String w = p.trim().replaceFirst("^(?:the |my |our )", "");
        if (w.matches("office|workplace|work place|the office|job|uni|university|campus")) return "work";
        if (w.matches("flat|apartment|house|place|home|my place|back home")) return "home";
        return w;
    }

    /** an event from the words of a rule, or null: "i plug in", "my buds connect", "i arrive at home", "i leave work" */
    static String event(String w) {
        w = w.replaceAll("^(?:the |my )", "").trim();
        if (w.matches("^(?:i )?(?:plug in|plug it in|plug the phone in|start charging|the charger is (?:connected|plugged in)|charging starts|charger connects)$")) return "plugged";
        if (w.matches("^(?:i )?(?:unplug|unplug it|stop charging|the charger is (?:disconnected|unplugged)|charging stops|charger disconnects)$")) return "unplugged";
        Matcher am = Pattern.compile("^(?:i )?(open|start|launch|use) (.{2,30})$|^(?:i )?(close|quit|exit|leave) (?:the )?(.{2,30}) app$|^(?:i )?(close|quit|exit) (.{2,30})$").matcher(w);
        if (am.find()) return am.group(1) != null ? "app?:" + am.group(2) : am.group(3) != null ? "appoff?:" + am.group(4) : "appoff?:" + am.group(6);
        Matcher m = Pattern.compile("^(?:i )?(?:arrive|get back|get|come back|come|am) (?:at |to |in )?(home|work|[a-z][a-z0-9 .'-]{1,24})$").matcher(w);
        if (m.find() && !w.matches(".*\\b(?:connects?|disconnects?)$")) return "arrive:" + placeWord(m.group(1));
        m = Pattern.compile("^(?:i )?(?:leave|left|go out of|leave the) (home|work|[a-z][a-z0-9 .'-]{1,24})$").matcher(w);
        if (m.find()) return "leave:" + placeWord(m.group(1));
        m = Pattern.compile("^(.{2,28}?) (?:connects?|is connected|pairs|gets connected)$").matcher(w);
        if (m.find()) return "bt:" + m.group(1);
        m = Pattern.compile("^(.{2,28}?) (?:disconnects?|is disconnected|drops|gets disconnected)$").matcher(w);
        if (m.find()) return "btoff:" + m.group(1);
        return null;
    }

    /** Brain.quickParse: {"intent","trigger","how","add","event",e,"act",name} / {"how","list"} / {"how","remove","n",n} / {"how","clear"}, or null */
    static Object[] parse(String l) {
        if (l.matches("^(?:triggers|my triggers|list triggers|show triggers|show my triggers|what are my triggers|rules)$")) return new Object[]{"intent", "trigger", "how", "list"};
        Matcher m = Pattern.compile("^(?:remove|delete|drop) (?:my )?trigger (\\d{1,2})$").matcher(l);
        if (m.find()) return new Object[]{"intent", "trigger", "how", "remove", "n", Integer.parseInt(m.group(1))};
        if (l.matches("^(?:clear|remove|delete) (?:all |my )?triggers$")) return new Object[]{"intent", "trigger", "how", "clear"};
        m = RULE.matcher(l);
        if (m.find()) {
            String ev = event(m.group(1));
            if (ev != null) return new Object[]{"intent", "trigger", "how", "add", "event", ev, "act", m.group(2).trim()};
        }
        m = RULE_BACK.matcher(l);
        if (m.find() && !m.group(1).matches("^(?:what|how|who|when|where|why|which|is|are|do|does|did|can|could|will|would|should)\\b.*")) {
            String ev = event(m.group(2));
            if (ev != null) return new Object[]{"intent", "trigger", "how", "add", "event", ev, "act", m.group(1).trim()};
        }
        return null;
    }
}
