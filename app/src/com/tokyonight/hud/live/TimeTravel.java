package com.tokyonight.hud.live;

import android.content.Context;

import java.util.Calendar;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Time-travel questions over the vault's git history, read through Termux: "what was on my todo list on 1 december", "what did my
 * notes look like last tuesday" (the file as it was at the end of that day), and "what changed in my todos since monday" (the diff).
 * Files: todos, notes, shopping (phone/Todos.md, Notes.md, Shopping.md); without one, everything in phone/ is summarised by file.
 * parse() and dateOf() are pure (PcBusTest); the git commands are built here and run by Termux.
 */
final class TimeTravel {
    private TimeTravel() { }

    static final String[] MONTHS = {"jan", "feb", "mar", "apr", "may", "jun", "jul", "aug", "sep", "oct", "nov", "dec"};

    /** {kind "asof" or "since", file name or "", day start ms}; null when q is not such a question */
    static final class Q { String kind, file; long day; }

    static final Pattern ASOF = Pattern.compile("^(?:what|how) (?:was|were|did|looked?)(?: on| in)? (?:my |the )?(.*?)(?: look(?:ed)? like)?(?: list)? (?:as of|on|at|in|back on|last|from|before) (.+?)\\??$|^(?:as of|on) (.+?),? what (?:was|were) (?:on |in )?(?:my |the )?(.*?)\\??$");
    static final Pattern SINCE = Pattern.compile("^what(?:'s| has| have)? changed(?: in| on| with)?(?: my| the)? ?(.*?) since (.+?)\\??$");

    static String fileOf(String w) {
        String s = w == null ? "" : w.toLowerCase(Locale.ROOT);
        if (s.contains("todo") || s.contains("to-do") || s.contains("task")) return "Todos.md";
        if (s.contains("shop") || s.contains("grocer")) return "Shopping.md";
        if (s.contains("note")) return "Notes.md";
        return "";
    }

    /** the start of the day a phrase names: yesterday, N days ago, last/this weekday, "1 dec", "dec 1", 2026-12-01; -1 when it is not understood */
    static long dateOf(String w, long now) {
        if (w == null) return -1;
        String s = w.toLowerCase(Locale.ROOT).trim().replaceAll("[.,]+$", "");
        Calendar k = Calendar.getInstance(); k.setTimeInMillis(now); k.set(Calendar.HOUR_OF_DAY, 0); k.set(Calendar.MINUTE, 0); k.set(Calendar.SECOND, 0); k.set(Calendar.MILLISECOND, 0);
        long today = k.getTimeInMillis(), day = 86400000L;
        if (s.equals("yesterday")) return today - day;
        if (s.equals("today")) return today;
        if (s.equals("last week")) return today - 7 * day;
        if (s.equals("last month")) { k.add(Calendar.MONTH, -1); return k.getTimeInMillis(); }
        Matcher m = Pattern.compile("^(\\d{1,3}) days? ago$").matcher(s);
        if (m.matches()) return today - Integer.parseInt(m.group(1)) * day;
        m = Pattern.compile("^(\\d{1,2}) weeks? ago$").matcher(s);
        if (m.matches()) return today - 7L * Integer.parseInt(m.group(1)) * day;
        m = Pattern.compile("^(\\d{4})-(\\d{2})-(\\d{2})$").matcher(s);
        if (m.matches()) { k.set(Integer.parseInt(m.group(1)), Integer.parseInt(m.group(2)) - 1, Integer.parseInt(m.group(3))); return k.getTimeInMillis(); }
        int dow0 = k.get(Calendar.DAY_OF_WEEK) - 1;
        for (int i = 0; i < 7; i++) if (s.equals(Replay.DAYS[i]) || s.equals("last " + Replay.DAYS[i]) || s.equals("on " + Replay.DAYS[i])) { int back = (dow0 - i + 7) % 7; return today - (back == 0 ? 7 : back) * day; }
        m = Pattern.compile("^(?:the )?(\\d{1,2})(?:st|nd|rd|th)?(?: of)? ([a-z]{3})[a-z]*(?: (\\d{4}))?$").matcher(s);
        Matcher m2 = Pattern.compile("^([a-z]{3})[a-z]* (\\d{1,2})(?:st|nd|rd|th)?(?:,? (\\d{4}))?$").matcher(s);
        int d = -1, mo = -1, y = k.get(Calendar.YEAR); String yy = null;
        if (m.matches()) { d = Integer.parseInt(m.group(1)); mo = month(m.group(2)); yy = m.group(3); }
        else if (m2.matches()) { mo = month(m2.group(1)); d = Integer.parseInt(m2.group(2)); yy = m2.group(3); }
        if (d < 1 || d > 31 || mo < 0) return -1;
        if (yy != null) y = Integer.parseInt(yy);
        k.set(y, mo, d);
        if (yy == null && k.getTimeInMillis() > today) k.add(Calendar.YEAR, -1);
        return k.getTimeInMillis();
    }

    static int month(String m3) { for (int i = 0; i < 12; i++) if (MONTHS[i].equals(m3)) return i; return -1; }

    static Q parse(String q, long now) {
        if (q == null) return null;
        String l = q.trim().toLowerCase(Locale.ROOT).replaceAll("[.!]+$", "");
        Matcher m = SINCE.matcher(l);
        if (m.matches()) { Q r = new Q(); r.kind = "since"; r.file = fileOf(m.group(1)); r.day = dateOf(m.group(2), now); return r.day < 0 ? null : r; }
        m = ASOF.matcher(l);
        if (m.matches()) {
            String what = m.group(1) != null ? m.group(1) : m.group(4), when = m.group(2) != null ? m.group(2) : m.group(3);
            String f = fileOf(what);
            if (f.isEmpty()) return null;
            Q r = new Q(); r.kind = "asof"; r.file = f; r.day = dateOf(when, now);
            return r.day < 0 ? null : r;
        }
        return null;
    }

    static String date(long t) { Calendar k = Calendar.getInstance(); k.setTimeInMillis(t); return String.format(Locale.US, "%04d-%02d-%02d", k.get(Calendar.YEAR), k.get(Calendar.MONTH) + 1, k.get(Calendar.DAY_OF_MONTH)); }

    /** the shell command: the file as it was at the end of that day, or what changed in phone/ (or one file) since the start of it */
    static String command(String root, Q q) {
        String day = date(q.day), next = date(q.day + 86400000L + 3600000L);
        String r = "cd " + Vault.q(root) + " && ";
        if (q.kind.equals("asof")) {
            return r + "c=$(git rev-list -1 --before=" + Vault.q(next + " 00:00") + " HEAD) && [ -n \"$c\" ] && echo \"as of $(git log -1 --format=%cd --date=short $c)\" && git show \"$c:phone/" + q.file + "\" | tail -n 40";
        }
        String path = q.file.isEmpty() ? "phone/" : "phone/" + q.file;
        return r + "c=$(git rev-list -1 --before=" + Vault.q(day + " 00:00") + " HEAD) && [ -n \"$c\" ] && git diff --stat \"$c\" HEAD -- " + path + " | tail -n 12 && git diff -U0 \"$c\" HEAD -- " + path + " | grep '^[+-][^+-]' | head -n 40";
    }

    static String tidy(String out, Q q) {
        String o = out == null ? "" : out.trim();
        if (o.isEmpty()) return q.kind.equals("asof") ? "The vault has no history for that file before then." : "Nothing changed (or the vault has no history that far back).";
        return o.length() > 2500 ? o.substring(0, 2500) + "\n\u2026" : o;
    }

    static void run(final Context c, String q, final Extra.Out o) {
        final Q t = parse(q, System.currentTimeMillis());
        if (t == null) { o.text("Nothing to work out."); return; }
        if (!Vault.on(c)) { o.text("Termux and the vault are not set up (ask \"fix it\")."); return; }
        o.text("Reading the vault's history\u2026");
        try {
            Termux.run(c, command(Vault.ROOT, t), new Termux.Result() { public void on(String out, String err, int exit, String e) {
                o.text(e != null ? "Termux refused: " + e : tidy(out, t));
            } });
        } catch (Throwable e) { Incidents.fail(c, "time travel", e); o.text("Could not run Termux."); }
    }
}
