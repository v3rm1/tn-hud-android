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

    /** an event happened: run the rules for it */
    static void fire(final Context c0, String event) {
        final Context c = c0.getApplicationContext() != null ? c0.getApplicationContext() : c0;
        final String ev = event.toLowerCase(Locale.ROOT);
        ArrayList<String[]> L;
        try { L = rules(c); } catch (Throwable t) { return; }
        long now = System.currentTimeMillis();
        for (String[] f : L) {
            if (!matches(f[0], ev)) continue;
            String key = "trAt_" + f[0] + "_" + f[1];
            if (now - sp(c).getLong(key, 0) < 60000L) continue;
            sp(c).edit().putLong(key, now).apply();
            String did;
            try { did = Actions.run(c, f[1]); } catch (Throwable t) { did = null; }
            note(c, now, f[0], f[1], did);
        }
    }

    /** a rule's event matches what happened: equal, or a device rule whose name is part of the one seen */
    static boolean matches(String rule, String seen) {
        if (rule.equals(seen)) return true;
        return (rule.startsWith("bt:") && seen.startsWith("bt:") || rule.startsWith("btoff:") && seen.startsWith("btoff:")) && seen.contains(rule.substring(rule.indexOf(':') + 1));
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
        return k.equals("bt") ? v + " connects" : k.equals("btoff") ? v + " disconnects" : k.equals("arrive") ? "arrive at " + v : k.equals("leave") ? "leave " + v : ev;
    }

    /** the rules and the last runs, for the answer to "triggers" */
    static String list(Context c) {
        ArrayList<String[]> L = rules(c);
        StringBuilder b = new StringBuilder();
        if (L.isEmpty()) b.append("No triggers. Say “when I plug in, wind down”, “when my buds connect, morning radio” or “when I arrive at home, bedside”.");
        else {
            b.append("Triggers:");
            for (int i = 0; i < L.size(); i++) { Actions.A a = Actions.get(L.get(i)[1]); b.append('\n').append(i + 1).append(". when ").append(say(L.get(i)[0])).append(": ").append(a == null ? L.get(i)[1] : a.title); }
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

    static final Pattern RULE = Pattern.compile("^(?:when|whenever|if|once) (.+?)(?:, then |, | then |: )(?:do |run |start |open |turn on |show )?(.{2,40})$");

    /** an event from the words of a rule, or null: "i plug in", "my buds connect", "i arrive at home", "i leave work" */
    static String event(String w) {
        w = w.replaceAll("^(?:the |my )", "").trim();
        if (w.matches("^(?:i )?(?:plug in|plug it in|plug the phone in|start charging|the charger is (?:connected|plugged in)|charging starts|charger connects)$")) return "plugged";
        if (w.matches("^(?:i )?(?:unplug|unplug it|stop charging|the charger is (?:disconnected|unplugged)|charging stops|charger disconnects)$")) return "unplugged";
        Matcher m = Pattern.compile("^(?:i )?(?:arrive|get back|get|come back|come|am) (?:at |to |in )?(home|work|[a-z][a-z0-9 .'-]{1,24})$").matcher(w);
        if (m.find() && !w.matches(".*\\b(?:connects?|disconnects?)$")) return "arrive:" + m.group(1).replaceFirst("^(?:the |my )", "");
        m = Pattern.compile("^(?:i )?(?:leave|left|go out of|leave the) (home|work|[a-z][a-z0-9 .'-]{1,24})$").matcher(w);
        if (m.find()) return "leave:" + m.group(1).replaceFirst("^(?:the |my )", "");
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
        return null;
    }
}
