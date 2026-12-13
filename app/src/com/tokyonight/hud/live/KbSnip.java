package com.tokyonight.hud.live;

import android.content.Context;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Keyboard text snippets (";key" expansions) stored in Prefs key "kbSnips" as "key\tvalue" lines.
 * Typing ";key" (or a prefix of it) in TnKeyboard offers the expansion as a strip chip.
 * Built-in dynamic shortcuts: ;date (ISO date), ;time (HH:mm), ;now (EEE d MMM HH:mm), ;shrug.
 * Manage from the terminal dock: "snips", "snip <key> <text>", "unsnip <key>".
 */
final class KbSnip {
    private KbSnip() { }

    static final String PREF = "kbSnips";
    static final Pattern TRIG = Pattern.compile("(?:^|\\s);([a-zA-Z0-9_-]{1,20})$");

    static String cleanKey(String k) {
        if (k == null) return "";
        String s = k.trim().toLowerCase(Locale.ROOT);
        if (s.startsWith(";")) s = s.substring(1);
        return s.replaceAll("[^a-z0-9_-]", "");
    }

    static ArrayList<String[]> all(Context c) {
        ArrayList<String[]> L = new ArrayList<String[]>();
        String raw = Prefs.str(c, PREF, "");
        for (String ln : raw.split("\n")) {
            int t = ln.indexOf('\t');
            if (t > 0 && t + 1 < ln.length()) L.add(new String[]{ln.substring(0, t), ln.substring(t + 1)});
        }
        return L;
    }

    static void save(Context c, ArrayList<String[]> L) {
        StringBuilder b = new StringBuilder();
        for (String[] s : L) {
            if (b.length() > 0) b.append('\n');
            b.append(s[0]).append('\t').append(s[1].replace('\n', ' ').replace('\t', ' '));
        }
        Prefs.of(c).edit().putString(PREF, b.toString()).apply();
    }

    static String put(Context c, String key, String val) {
        String k = cleanKey(key), v = val == null ? "" : val.trim();
        if (k.isEmpty() || v.isEmpty()) return "Usage: snip <key> <text>";
        ArrayList<String[]> L = all(c);
        for (String[] s : L) if (s[0].equals(k)) { s[1] = v; save(c, L); return "Updated ;" + k; }
        L.add(new String[]{k, v});
        save(c, L);
        return "Saved ;" + k;
    }

    static String remove(Context c, String key) {
        String k = cleanKey(key);
        ArrayList<String[]> L = all(c);
        for (int i = 0; i < L.size(); i++) if (L.get(i)[0].equals(k)) { L.remove(i); save(c, L); return "Removed ;" + k; }
        return "No snippet ;" + k;
    }

    static String list(Context c) {
        ArrayList<String[]> L = all(c);
        StringBuilder b = new StringBuilder("Built-ins: ;date  ;time  ;now  ;shrug");
        if (L.isEmpty()) b.append("\nNo custom snippets. Add one: snip mail me@example.com");
        else for (String[] s : L) b.append("\n;").append(s[0]).append("  \u2192  ").append(s[1]);
        return b.toString();
    }

    static String builtin(String k, long now) {
        if ("date".equals(k)) return new SimpleDateFormat("yyyy-MM-dd", Locale.US).format(new Date(now));
        if ("time".equals(k)) return new SimpleDateFormat("HH:mm", Locale.US).format(new Date(now));
        if ("now".equals(k)) return new SimpleDateFormat("EEE d MMM HH:mm", Locale.UK).format(new Date(now));
        if ("shrug".equals(k)) return "\u00af\\_(\u30c4)_/\u00af";
        return null;
    }

    /** matches ";key" at the end of line against user snippets and built-ins (exact first, then shortest prefix) */
    static KbTools.Hit match(Context c, String line) {
        return match(c == null ? new ArrayList<String[]>() : all(c), line, System.currentTimeMillis());
    }

    static KbTools.Hit match(ArrayList<String[]> custom, String line, long now) {
        if (line == null || line.isEmpty()) return null;
        Matcher m = TRIG.matcher(line);
        if (!m.find()) return null;
        String q = m.group(1).toLowerCase(Locale.ROOT);
        int rep = q.length() + 1;                                    // ";<q>"
        for (String[] s : custom) if (s[0].equals(q)) return new KbTools.Hit(rep, s[1]);
        String bi = builtin(q, now);
        if (bi != null) return new KbTools.Hit(rep, bi);
        if (q.length() >= 2) {
            for (String[] s : custom) if (s[0].startsWith(q)) return new KbTools.Hit(rep, s[1]);
            for (String bk : new String[]{"date", "time", "now", "shrug"}) if (bk.startsWith(q)) return new KbTools.Hit(rep, builtin(bk, now));
        }
        return null;
    }
}
