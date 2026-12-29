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
 * leave:<place>, ntfy:<topic>|<words> (Ntfy), walked:<km> and ran:<km> (Tracker, when a path ends) and bed:<minute> (Learn, the morning
 * after), before:<minutes>:<what> and wind (Foresee, what the day's forecast expects). An action can also be another app's (PlugIn), a pop-up ("tell me") or a line to the PC ("tell my pc ..."). Rules live in pref trRules ("event \t action id" lines); a rule fires at most once a minute, and the last runs are kept in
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

    /** why words name no rule, said to you */
    static final class No extends Exception { No(String why) { super(why); } }

    /** adds a rule; returns "" when it is in, else why not */
    static synchronized String add(Context c, String event, String actionName) {
        try {
            String[] r = {happening(c, event), action(c, actionName)};
            ArrayList<String[]> L = rules(c);
            for (String[] f : L) if (f[0].equals(r[0]) && f[1].equals(r[1])) return "That rule is already there.";
            if (L.size() >= MAX) return "Twelve rules is the most; remove one first.";
            L.add(r);
            save(c, L);
            return "";
        } catch (No why) { return why.getMessage(); }
    }

    /** an event as a rule keeps it: an app that is only named becomes its package */
    static String happening(Context c, String event) throws No {
        if (!event.startsWith("app?:") && !event.startsWith("appoff?:")) return event;
        String name = event.substring(event.indexOf(':') + 1);
        return (event.startsWith("appoff?:") ? "appoff:" : "app:") + app(c, name)[0].toLowerCase(Locale.ROOT);
    }

    private static String[] app(Context c, String name) throws No {
        String[] ap = NetCut.app(c, name);
        if (ap == null) throw new No("No app called \u201c" + name + "\u201d.");
        return ap;
    }

    static final Pattern TELL = Pattern.compile("^(?:tell me|notify me|let me know|alert me)(?: that)?(?: (.{2,60}))?$"), TELL_PC = Pattern.compile("^(?:tell|send|notify) my (?:pc|computer|laptop|desktop|mac):? (.{1,60})$");

    /** the id of the action some words name: an app's network (NetCut), a recorded macro, a mix that fits something (KeyLib), text size
     *  and the like (Display), or an entry of the registry that does something */
    static String action(Context c, String words) throws No {
        String w = words.trim(), l = w.toLowerCase(Locale.ROOT);
        Matcher m = Pattern.compile("^(block|cut off|cut|unblock|allow)(?: the)? (.{2,30}?)(?:'s)?(?: network| internet| data)?$").matcher(w);
        if (m.find()) {
            String[] ap = app(c, m.group(2));
            if (!NetCut.safe(ap[0])) throw new No("TN-HUD won't block " + ap[1] + ".");
            return (m.group(1).startsWith("un") || m.group(1).equals("allow") ? "net-on:" : "net-off:") + ap[0];
        }
        m = Pattern.compile("^(?:run |play )?macro (.{1,30})$").matcher(l);
        if (m.find()) {
            String name = Macro.clean(m.group(1));
            if (!Macro.names(c).contains(name)) throw new No("No macro called \u201c" + name + "\u201d. Say \u201cmacros\u201d for the list.");
            return "macro:" + name;
        }
        m = Pattern.compile("^(walk|walking|run|dinner|cooking) mix$").matcher(l);
        if (m.find()) return m.group(1).startsWith("din") || m.group(1).startsWith("cook") ? "mix:dinner" : "mix:walk";
        m = TELL.matcher(l);
        if (m.find()) return "tell:" + (m.group(1) == null ? "me" : m.group(1));
        m = TELL_PC.matcher(l);
        if (m.find()) return "pc:" + m.group(1);
        String plug = PlugIn.name(l);
        PlugIn.Plug p = PlugIn.find(PlugIn.all(c), plug != null ? plug : l);
        if (plug != null && p == null) throw new No("No plug-in for \u201c" + plug + "\u201d yet. Say \u201cadd plug-in\u201d first.");
        if (plug != null || p != null && p.words.equalsIgnoreCase(w)) return "plug:" + p.key;
        String dp = Display.profile(w);
        if (dp != null) return "display:" + dp;
        Actions.A a = Actions.match(w);
        if (a == null) throw new No("No action called \u201c" + words + "\u201d. Ask \u201cwhat can you do\u201d for the list.");
        if (a.kind != Actions.DO) throw new No(a.title + " is a page; a rule can only do things (a page can't open from the background).");
        return a.id;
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
        if (!ev.matches("(?:un)?plugged|(?:bt|btoff|arrive|leave):.*")) return;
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
    static void fire(final Context c0, final String event) {
        final Context c = c0.getApplicationContext() != null ? c0.getApplicationContext() : c0;
        final String ev = event.toLowerCase(Locale.ROOT);
        if (!ev.startsWith("app")) Ctl.event(ev);               // for a script that waits; the app in front comes from the service
        try { saw(c, ev); } catch (Throwable ignored) { }
        Rehearse.note(c, ev);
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
            try {
                did = run(c, f[1], event);
            } catch (Throwable t) {
                did = null;
            } finally {
                firing = false;
            }
            note(c, now, f[0], f[1], did);
        }
    }

    /** an action set off from elsewhere (Offer); noted among the last runs */
    static String outside(Context c, String id, String by) {
        String did;
        firing = true;
        try { did = run(c, id, by); } catch (RuntimeException e) { Incidents.fail(c, "action from " + by, e); did = null; } finally { firing = false; }
        note(c, System.currentTimeMillis(), by, id, did);
        return did;
    }

    /** does what a rule says, after an event; the words for it, or null when it did not run */
    private static String run(final Context c, String id, String seen) {
        String what = id.substring(id.indexOf(':') + 1);
        if (id.startsWith("net-")) return NetCut.run(c, id);
        if (id.startsWith("mix:")) return KeyLib.run(c, id);
        if (id.startsWith("macro:")) return Macro.run(c, what);
        if (id.startsWith("display:")) return Display.apply(c, what);
        if (id.startsWith("plug:")) return PlugIn.run(c, what);
        if (id.startsWith("pc:")) {
            Handoff.send(c, what, new Extra.Out() { public void text(String s) { Incidents.log(c, "RULES", s); } public void plate(String label, Runnable act) { } });
            return "to the PC: " + what;
        }
        if (!id.startsWith("tell:")) return Actions.run(c, id);
        int bar = seen.startsWith("ntfy:") ? seen.indexOf('|') : -1;
        String head = bar < 0 ? say(seen) : "ntfy " + seen.substring(5, bar), text = !what.equals("me") ? what : bar < 0 ? "Your rule for this ran." : seen.substring(bar + 1);
        Alerts.notify(c, ("tell" + head).hashCode(), Character.toUpperCase(head.charAt(0)) + head.substring(1), text);
        return "told you: " + text;
    }

    /** a rule's event matches what happened: equal, a device rule whose name is part of the one seen, a message on the topic with the
     *  rule's words in it, a path at least as long, or a night begun no later */
    static boolean matches(String rule, String seen) {
        if (rule.equals(seen)) return true;
        if (rule.startsWith("ntfy:") && seen.startsWith("ntfy:")) {
            String r = rule.toLowerCase(Locale.ROOT), s = seen.toLowerCase(Locale.ROOT);
            int i = r.indexOf('|'), j = s.indexOf('|');
            return j > 0 && s.substring(0, j).equals(i < 0 ? r : r.substring(0, i)) && (i < 0 || s.indexOf(r.substring(i + 1), j) > 0);
        }
        if (rule.startsWith("walked:") && seen.matches("(?:walked|ran):.+") || rule.startsWith("ran:") && seen.startsWith("ran:")) return number(seen) >= number(rule);
        if (rule.startsWith("bed:") && seen.startsWith("bed:")) return number(seen) <= number(rule);
        return (rule.startsWith("bt:") && seen.startsWith("bt:") || rule.startsWith("btoff:") && seen.startsWith("btoff:")) && seen.contains(rule.substring(rule.indexOf(':') + 1));
    }

    private static double number(String event) { return Double.parseDouble(event.substring(event.indexOf(':') + 1)); }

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
        if (wh == null) {
            android.os.HandlerThread t = new android.os.HandlerThread("tnhud-appwatch", android.os.Process.THREAD_PRIORITY_BACKGROUND);
            t.start();
            wh = new android.os.Handler(t.getLooper());
        }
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

    /** the same with "when" before it, where that is said */
    static String when(String ev) { return (ev.startsWith("before:") ? "" : "when ") + say(ev); }

    /** an event in words: "plugged in", "earbuds connect", "arrive at home" */
    static String say(String ev) {
        if (Foresee.is(ev)) return Foresee.say(ev);
        if (ev.equals("plugged")) return "plugged in";
        if (ev.equals("unplugged")) return "unplugged";
        int i = ev.indexOf(':');
        if (i < 0) return ev;
        String k = ev.substring(0, i), v = ev.substring(i + 1);
        if (k.equals("ntfy")) return "ntfy " + v.replaceFirst("\\|", " says ");
        if (k.equals("walked") || k.equals("ran")) return "I " + (k.equals("ran") ? "run " : "walk ") + v + " km";
        if (k.equals("bed")) { int t = (int) number(ev); return String.format(Locale.UK, "I am in bed before %d:%02d", t / 60 % 24, t % 60); }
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
            for (int i = 0; i < L.size(); i++) { b.append('\n').append(i + 1).append(". ").append(when(L.get(i)[0])).append(": ").append(title(c, L.get(i)[1])); }
        }
        String lg = sp(c).getString("trLog", "");
        if (!lg.isEmpty()) {
            b.append("\nLast runs:");
            java.text.SimpleDateFormat df = new java.text.SimpleDateFormat("EEE HH:mm", Locale.UK);
            int n = 0;
            for (String ln : lg.split("\n")) {
                String[] f = ln.split("\t", 2);
                if (f.length < 2 || n++ >= 4) continue;
                try {
                    b.append("\n").append(df.format(new java.util.Date(Long.parseLong(f[0])))).append("  ").append(f[1]);
                } catch (NumberFormatException ignored) { }
            }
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
        if (id.startsWith("tell:")) return id.equals("tell:me") ? "tell me" : "tell me " + id.substring(5);
        if (id.startsWith("pc:")) return "tell my PC " + id.substring(3);
        if (id.startsWith("plug:")) { PlugIn.Plug p = PlugIn.get(c, id.substring(5)); return p == null ? "a plug-in that is gone" : "plug-in " + p.words; }
        if (id.startsWith("mix:")) return id.equals("mix:dinner") ? "dinner mix" : "walk mix";
        Actions.A a = Actions.get(id);
        return a == null ? id : a.title;
    }

    /** the title of the action a rule's words name, for the answer that it was added */
    static String titleOf(Context c, String words) {
        try { return title(c, action(c, words)); } catch (No none) { return words; }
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
        String soon = Foresee.event(w);
        if (soon != null) return soon;
        w = w.replaceAll("^(?:the |my )", "").trim();
        Matcher own = Pattern.compile("^(?:a message on )?ntfy ([-_a-z0-9]{1,64})(?: (?:sends|gets a message|says|contains|mentions)(?: ([^|\\[\\]]{1,60}))?)?$").matcher(w);
        if (own.find()) return "ntfy:" + own.group(1) + (own.group(2) == null || own.group(2).matches("something|anything") ? "" : "|" + own.group(2));
        own = Pattern.compile("^(?:i |i've |i have )?(walk|walked|run|ran)(?: over| more than| at least)? (\\d{1,2}(?:[.,]\\d)?) ?(?:km|k|kilomet(?:er|re)s?)(?: or more)?$").matcher(w);
        if (own.find()) return (own.group(1).startsWith("w") ? "walked:" : "ran:") + own.group(2).replace(',', '.');
        own = Pattern.compile("^(?:i |i'm |i am |i was )?(?:go to bed|get to bed|in bed) (?:before|by) (\\d{1,2})(?:[:.](\\d\\d))? ?(am|pm)?$").matcher(w);
        if (own.find()) return bed(Integer.parseInt(own.group(1)), own.group(2) == null ? 0 : Integer.parseInt(own.group(2)), own.group(3));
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

    /** "bed:minute", minutes after midnight running on past 24 hours, as Learn counts a night; null when no night begins then */
    private static String bed(int h, int m, String half) {
        if (h > 23 || m > 59) return null;
        if (half != null || h >= 7 && h <= 12) h = h % 12 + ("am".equals(half) || half == null && h == 12 ? 0 : 12);     // "11" is 23:00, "12" midnight
        if (h < 7) h += 24;
        return h < 19 ? null : "bed:" + (h * 60 + m);
    }

    /** Brain.quickParse: {"intent","trigger","how","add","event",e,"act",name} / {"how","list"} / {"how","remove","n",n} / {"how","clear"}, or null */
    static Object[] parse(String l) {
        if (l.matches("^(?:triggers|my triggers|list triggers|show triggers|show my triggers|what are my triggers|rules)$")) return new Object[]{"intent", "trigger", "how", "list"};
        Matcher m = Pattern.compile("^(?:remove|delete|drop) (?:my )?trigger (\\d{1,2})$").matcher(l);
        if (m.find()) return new Object[]{"intent", "trigger", "how", "remove", "n", Integer.parseInt(m.group(1))};
        m = Pattern.compile("^(?:test|try|rehearse) (?:my )?(?:trigger|rule) (\\d{1,2})$").matcher(l);
        if (m.find()) return new Object[]{"intent", "trigger", "how", "test", "n", Integer.parseInt(m.group(1))};
        if (l.matches("^(?:clear|remove|delete) (?:all |my )?triggers$")) return new Object[]{"intent", "trigger", "how", "clear"};
        for (Pattern p : new Pattern[]{Foresee.RULE, Foresee.RULE_BACK}) {
            m = p.matcher(l);
            String ev = m.find() ? Foresee.event(m.group(p == Foresee.RULE ? 1 : 2)) : null;
            if (ev != null) return new Object[]{"intent", "trigger", "how", "add", "event", ev, "act", m.group(p == Foresee.RULE ? 2 : 1).trim()};
        }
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
