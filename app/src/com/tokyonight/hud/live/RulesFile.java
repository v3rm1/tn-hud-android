package com.tokyonight.hud.live;

import android.content.Context;
import android.content.pm.PackageManager;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Map;

/**
 * The rules as a text file in the vault, phone/Rules.md (pref rfOn): the "when" rules (Trigger) and the app rules (AppRules), one to a
 * line that begins with "- ". After each sync the file, the phone and what both last agreed on (rfBase) are laid side by side, so a rule
 * added or taken away on either side is on the other too; where both changed one app's rule the file wins. Every other line is yours and
 * stays. While a line can't be read nothing is taken away and the file is left as it is: a slip must not cost a rule.
 *
 * A rule here is a string, "when TAB event TAB action" or "app TAB package TAB rule"; reading, laying together and writing are pure
 * (RulesFileTest), what needs the phone (which apps and actions there are) comes through Names.
 */
final class RulesFile {
    private RulesFile() { }

    static final String FILE = "Rules.md", WHEN = "## When", APPS = "## Apps";
    static final String HEAD = "# Rules for TN-HUD\n\nOne rule to a line that begins with \"- \"; the phone reads them after each sync. Anything else here is left alone.\n\n"
            + "An app's rule can say: 60 Hz, 120 Hz, rotate, portrait, volume 40, floating, screen on, pop-ups wait, no network.\n\n" + WHEN + "\n\n" + APPS + "\n";

    /** what only the phone knows */
    interface Names {
        /** "event TAB action" for the words of a "when" rule; throws Trigger.No */
        String when(String words) throws Trigger.No;
        /** the words for it, without "when" */
        String say(String event, String action);
        /** the package of an app by its name or package, or null */
        String pkg(String app);
        String label(String pkg);
        /** there is an action with this id */
        boolean known(String action);
    }

    // ---------------------------------------------------------------- a line and a rule

    /** the rule on a line; null: the line is none. Throws why it can't be read */
    static String read(String line, Names n) throws Trigger.No {
        String l = line.trim(); if (!l.startsWith("- ")) return null; l = l.substring(2).trim(); if (l.isEmpty()) return null;
        java.util.regex.Matcher raw = java.util.regex.Pattern.compile("^when \\[([^\\[\\]]+)\\], \\[([^\\[\\]]+)\\]$").matcher(l);
        if (raw.find() && !n.known(raw.group(2))) throw new Trigger.No("no action " + raw.group(2));
        if (raw.matches()) return "when\t" + raw.group(1) + "\t" + raw.group(2);
        if (l.toLowerCase(Locale.ROOT).startsWith("when ")) return "when\t" + n.when(l);
        int i = l.indexOf(": "); if (i < 0) throw new Trigger.No("neither \"when \u2026, \u2026\" nor \"app: \u2026\"");
        String app = l.substring(0, i).trim(), pkg = n.pkg(app); if (pkg == null) throw new Trigger.No("no app called " + app);
        return "app\t" + pkg + "\t" + rule(l.substring(i + 2)).encode();
    }

    /** an app's rule from its words */
    static AppRules.Rule rule(String words) throws Trigger.No {
        AppRules.Rule r = new AppRules.Rule();
        for (String w0 : words.split(",")) {
            String w = w0.trim().toLowerCase(Locale.ROOT); if (w.isEmpty()) continue;
            if (w.matches("(60|120) ?hz")) r.hz = Integer.parseInt(w.replaceAll("\\D", ""));
            else if (w.equals("rotate")) r.rot = 1; else if (w.equals("portrait")) r.rot = 0;
            else if (w.matches("volume (\\d{1,2}|100) ?%?")) r.vol = Integer.parseInt(w.replaceAll("\\D", ""));
            else { int k = java.util.Arrays.asList(MORE).indexOf(w); if (k < 0) throw new Trigger.No("\"" + w + "\" is nothing an app's rule can say"); r.more |= 1 << k; }
        }
        if (r.empty()) throw new Trigger.No("the rule says nothing"); return r;
    }
    private static final String[] MORE = {"floating", "screen on", "pop-ups wait", "no network"};   // AppRules.FLOAT, AWAKE, HUSH, OFFLINE

    static String words(AppRules.Rule r) {
        ArrayList<String> L = new ArrayList<String>(); if (r.hz > 0) L.add(r.hz + " Hz"); if (r.rot >= 0) L.add(r.rot == 1 ? "rotate" : "portrait"); if (r.vol >= 0) L.add("volume " + r.vol);
        for (int i = 0; i < MORE.length; i++) if (r.has(1 << i)) L.add(MORE[i]); return String.join(", ", L);
    }

    /** a rule as a line: in words when they say exactly it, else as it is kept */
    static String line(String rule, Names n) {
        String[] f = rule.split("\t", -1); String in = f[0].equals("app") ? n.label(f[1]) + ": " + words(AppRules.parse(f[2])) : "when " + n.say(f[1], f[2]);
        try { if (rule.equals(read("- " + in, n))) return "- " + in; } catch (Trigger.No other) { in = null; }
        return f[0].equals("app") ? "- " + f[1] + ": " + words(AppRules.parse(f[2])) : "- when [" + f[1] + "], [" + f[2] + "]";
    }

    // ---------------------------------------------------------------- the file

    static final class Read { final LinkedHashSet<String> rules = new LinkedHashSet<String>(); final ArrayList<String> bad = new ArrayList<String>(); }

    static Read parse(String text, Names n) {
        Read r = new Read(); java.util.HashSet<String> apps = new java.util.HashSet<String>();
        for (String l : text.split("\n")) try {
            String x = read(l, n); if (x == null) continue;
            if (x.startsWith("app\t") && !apps.add(of(x))) throw new Trigger.No("this app has a rule already"); r.rules.add(x);
        } catch (Trigger.No why) { r.bad.add(l.trim().substring(2).trim() + ": " + why.getMessage()); }
        return r;
    }
    private static String of(String rule) { return rule.split("\t", -1)[1]; }

    /** the rules both sides end up with; base: what they last agreed on; whole: every line of the file could be read */
    static LinkedHashSet<String> join(LinkedHashSet<String> base, LinkedHashSet<String> file, LinkedHashSet<String> phone, boolean whole) {
        LinkedHashSet<String> r = new LinkedHashSet<String>(); Map<String, String> app = new LinkedHashMap<String, String>();
        for (String x : phone) if (file.contains(x) || !base.contains(x) || !whole) put(r, app, x);
        for (String x : file) if (phone.contains(x) || !base.contains(x)) put(r, app, x);       // after the phone's: the file wins an app both changed
        r.addAll(app.values()); return r;
    }
    private static void put(LinkedHashSet<String> r, Map<String, String> app, String x) { if (x.startsWith("app\t")) app.put(of(x), x); else r.add(x); }

    /** the file with these rules: a line whose rule went goes, a new rule follows the last of its kind, all else stays */
    static String write(String text, LinkedHashSet<String> want, Names n) {
        ArrayList<String> L = new ArrayList<String>(java.util.Arrays.asList(text.split("\n", -1))); LinkedHashSet<String> left = new LinkedHashSet<String>(want);
        for (int i = 0; i < L.size(); i++) try { String x = read(L.get(i), n); if (x != null && !left.remove(x)) L.remove(i--); } catch (Trigger.No keep) { continue; }
        for (String x : left) {
            boolean app = x.startsWith("app\t"); String head = app ? APPS : WHEN; int at = -1;
            for (int i = 0; i < L.size(); i++) if (L.get(i).trim().equalsIgnoreCase(head)) at = i;
            if (at < 0) { while (!L.isEmpty() && L.get(L.size() - 1).trim().isEmpty()) L.remove(L.size() - 1); if (!L.isEmpty()) L.add(""); L.add(head); L.add(""); at = L.size() - 2; }
            int to = at + 1; for (int i = at + 1; i < L.size() && !L.get(i).startsWith("#"); i++) if (L.get(i).trim().startsWith("- ")) to = i + 1;
            L.add(to, line(x, n));
        }
        return String.join("\n", L);
    }

    // ---------------------------------------------------------------- on the phone

    static boolean on(Context c) { return Prefs.of(c).getBoolean("rfOn", false); }

    static String say(Context c) {
        if (!on(c)) return "Off."; String bad = Prefs.str(c, "rfBad", ""); long at = Prefs.lng(Prefs.of(c), "rfAt", 0);
        return at == 0 ? "Not read yet: after the next sync." : "phone/Rules.md, read " + Day.hm(at) + (bad.isEmpty() ? "." : ". Not understood:\n" + bad);
    }

    /** the phone's rules now */
    private static LinkedHashSet<String> now(Context c) {
        LinkedHashSet<String> r = new LinkedHashSet<String>(); for (String[] f : Trigger.rules(c)) r.add("when\t" + f[0] + "\t" + f[1]);
        for (String p : Prefs.str(c, AppRules.LIST, "").split("\n")) if (!p.trim().isEmpty()) r.add("app\t" + p.trim() + "\t" + AppRules.get(c, p.trim()).encode()); return r;
    }

    static void sync(final Context c0) {
        final Context c = c0.getApplicationContext(); if (!on(c) || !Vault.on(c)) return;
        final String f = Vault.q(Vault.DIR + FILE);
        try {
            Termux.run(c, "[ -d " + Vault.q(Vault.ROOT) + " ] || exit 4; [ -e " + f + " ] || exit 3; cat " + f, new Termux.Result() { public void on(final String out, String err, int exit, String e) {
                if (e == null && (exit == 0 || exit == 3) && out.length() < 60000) {                // (Termux cuts what is very long: half a file must not pass for a whole one)
                    final String text = exit == 3 ? null : out; Bg.run(new Runnable() { public void run() { together(c, text); } }); }
                else Incidents.log(c, "RULES", "Rules.md was not read: " + (e != null ? e : exit == 4 ? "no vault" : err.trim()));
            } });
        } catch (RuntimeException e) { Incidents.fail(c, "the rules file", e); }
    }

    private static synchronized void together(Context c, String was) {
        Names n = names(c); boolean fresh = was == null || was.trim().isEmpty(); String text = fresh ? HEAD : was; Read r = parse(text, n);
        // no file yet, or it was deleted: a new one from the phone's rules
        LinkedHashSet<String> base = new LinkedHashSet<String>();
        if (!fresh) for (String x : Prefs.str(c, "rfBase", "").split("\n")) if (!x.isEmpty()) base.add(x);
        LinkedHashSet<String> phone = now(c), want = join(base, r.rules, phone, r.bad.isEmpty()); trim(want, r.bad);
        if (!want.equals(phone)) apply(c, phone, want);
        String next = r.bad.isEmpty() ? write(text, want, n) : text;
        String bad = String.join("\n", r.bad), old = Prefs.str(c, "rfBad", "");
        LinkedHashSet<String> both = new LinkedHashSet<String>(want); if (!r.bad.isEmpty()) both.retainAll(r.rules);      // until the file is right again only what stands in both is agreed on
        if (!r.bad.isEmpty()) for (String x : base) if (want.contains(x)) both.add(x);
        final String agreed = String.join("\n", both);
        if (fresh || !next.trim().equals(was.trim())) keep(c, was, next, agreed); else Prefs.of(c).edit().putString("rfBase", agreed).apply();
        Prefs.of(c).edit().putString("rfBad", bad).putLong("rfAt", System.currentTimeMillis()).apply();
        if (!bad.isEmpty() && !bad.equals(old)) Alerts.notify(c, 7975, "Rules.md: " + (r.bad.size() == 1 ? "a line" : r.bad.size() + " lines") + " not understood", bad);
    }
    /** no more "when" rules than Trigger keeps */
    private static void trim(LinkedHashSet<String> want, ArrayList<String> bad) {
        int k = 0;
        for (java.util.Iterator<String> i = want.iterator(); i.hasNext(); ) {
            String x = i.next();
            if (x.startsWith("when\t") && ++k > Trigger.MAX) {
                i.remove();
                if (k == Trigger.MAX + 1) bad.add("more than " + Trigger.MAX + " \"when\" rules: the last are left out");
            }
        }
    }

    private static void apply(Context c, LinkedHashSet<String> phone, LinkedHashSet<String> want) {
        ArrayList<String[]> W = new ArrayList<String[]>(); java.util.HashSet<String> apps = new java.util.HashSet<String>();
        for (String x : want) {
            String[] f = x.split("\t", -1);
            if (f[0].equals("when")) W.add(new String[]{f[1], f[2]});
            else { apps.add(f[1]); if (!phone.contains(x)) AppRules.save(c, f[1], AppRules.parse(f[2])); }
        }
        for (String x : phone) if (x.startsWith("app\t") && !apps.contains(of(x))) AppRules.save(c, of(x), null);
        Trigger.save(c, W); Trigger.ensureWatch(c);
    }

    /** written only if the file is still what was read, then on its way to the other computers; agreed on only once it is written */
    private static void keep(final Context c, String was, String next, final String agreed) {
        String f = Vault.q(Vault.DIR + FILE), same = was == null ? "[ ! -e " + f + " ]" : "[ \"$(cat " + f + ")\" = " + Vault.q(was.replaceAll("\\n+$", "")) + " ]";
        Termux.run(c, "mkdir -p " + Vault.q(Vault.DIR) + " && " + same + " && printf '%s\\n' " + Vault.q(next.replaceAll("\\n+$", "")) + " > " + f + ".new && mv " + f + ".new " + f + " && (nohup ~/bin/obsync >/dev/null 2>&1 &)", new Termux.Result() { public void on(String o, String err, int exit, String e) {
            if (e == null && exit == 0) Prefs.of(c).edit().putString("rfBase", agreed).apply();
            else Incidents.log(c, "RULES", "Rules.md was not written, the next sync tries again: " + (e != null ? e : err.trim()));
        } });
    }

    private static Names names(final Context c) {
        final PackageManager pm = c.getPackageManager();
        return new Names() {
            public String when(String words) throws Trigger.No {
                Object[] p = Trigger.parse(words.toLowerCase(Locale.ROOT)); if (p == null || !"add".equals(p[3])) throw new Trigger.No("not a rule TN-HUD knows");
                return Trigger.happening(c, (String) p[5]) + "\t" + Trigger.action(c, (String) p[7]);
            }
            public String say(String event, String action) {
                String e = event.startsWith("app:") ? "I open " + label(event.substring(4)) : event.startsWith("appoff:") ? "I close " + label(event.substring(7)) : event.matches("(ntfy|walked|ran|bed|before):.+|wind") ? Trigger.say(event) : RoutineLearn.words(event).replaceFirst("^you ", "I ");
                return e + ", " + Trigger.title(c, action).toLowerCase(Locale.ROOT);
            }
            public String pkg(String app) {
                if (app.matches("[A-Za-z0-9_]+(\\.[A-Za-z0-9_]+)+")) try { pm.getApplicationInfo(app, 0); return app; } catch (PackageManager.NameNotFoundException gone) { return null; }
                String[] a = NetCut.app(c, app); return a == null ? null : a[0];
            }
            public boolean known(String action) { Actions.A a = Actions.get(action); return a != null && a.kind == Actions.DO || action.matches("(net-on|net-off|macro|mix|display|tell|pc):.+") || action.startsWith("plug:") && PlugIn.get(c, action.substring(5)) != null; }
            public String label(String pkg) { try { return String.valueOf(pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0))); } catch (PackageManager.NameNotFoundException gone) { return pkg; } }
        };
    }
}
