package com.tokyonight.hud.live;

import android.content.Context;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Rows you asked for in words: "glasses of water, 8 a day", "days until Norway", "days since the haircut", "tram 5", "tea, 4 minutes",
 * "steps to 8000". A sentence that fits none of the shapes is read once by the model on the phone, which only says which shape was meant;
 * from then on it is a plain row that costs nothing until the home draws it. Kept in pref rwRows. parse(), date(), value() and is() are
 * pure (SaidTest).
 */
final class Said {
    private Said() { }
    static final int COUNT = 0, UNTIL = 1, SINCE = 2, LINE = 3, SUM = 4, TIMER = 5;
    static final int MOST = 6; private static final long DAY = 86400000L;

    /** n: a goal, minutes; at: the day counted to or from; day, done: how many on which day */
    static final class R {
        int kind;
        String name = "", arg = "";
        int n;
        long at;
        int day, done;
        R(int kind, String name) { this.kind = kind; this.name = name; }
        String key() { return "said:" + name.toLowerCase(Locale.ROOT); }
    }

    // ================================================================ reading a sentence (pure)

    private static final Pattern ASK = Pattern.compile("^(?:please )?(?:(?:new |add an? |make an? )?row(?: for| with| that shows| showing)?[: ]+|(?:put|keep|show) (.+) on (?:my|the) home(?: screen)?$)(.*)$", Pattern.CASE_INSENSITIVE);
    /** "row ...", "put ... on my home": what is to be shown, or null */
    static String asked(String l) {
        Matcher m = ASK.matcher(l.trim());
        if (!m.matches()) return null;
        String s = m.group(1) != null ? m.group(1) : m.group(2);
        return s.trim().isEmpty() ? null : s.trim();
    }

    private static final Pattern UNTIL_ = Pattern.compile("^(?:how many |the )?(?:days?|time) (?:until|till|to|bis) (.+)$|^(?:count ?down|countdown) (?:to|until|for)? ?(.+)$|^(?:tage|wie lange) bis (.+)$", Pattern.CASE_INSENSITIVE),
            SINCE_ = Pattern.compile("^(?:how many |the )?(?:days?|time) since (.+)$|^tage seit (.+)$", Pattern.CASE_INSENSITIVE), PER = Pattern.compile("^(.+?)[, ]+(?:(\\d{1,4})(?: times| x)?|once|twice|every day|daily)(?: (?:a|per|each|every|am|pro) ?(?:day|tag))?$", Pattern.CASE_INSENSITIVE),
            LINE_ = Pattern.compile("^(?:the )?(?:next )?(?:tram|bus|train|line|metro|s-?bahn|u-?bahn|strassenbahn|stra\u00dfenbahn|linie)(?: line)? ?([a-z]{0,3}\\d{1,4}[a-z]?)(?:[ ,].*)?$", Pattern.CASE_INSENSITIVE), MIN = Pattern.compile("^(.*?)[, ]*(\\d{1,3}) ?(?:min|minutes?|minuten)$", Pattern.CASE_INSENSITIVE), COUNT_ = Pattern.compile("^(?:count|counter for|a counter for|z\u00e4hle) (.+)$", Pattern.CASE_INSENSITIVE);

    /** the row a sentence describes, or null. An UNTIL without a date in it has at = 0 */
    static R parse(String s, long now) {
        s = s.trim().replaceAll("\\s+", " ").replaceAll("[.!?]+$", ""); Matcher m;
        if ((m = UNTIL_.matcher(s)).matches()) {
            String w = first(m);
            Object[] d = date(w, now);
            R r = new R(UNTIL, d == null ? w : ((String) d[1]).isEmpty() ? w : (String) d[1]);
            r.at = d == null ? 0 : (Long) d[0];
            return r;
        }
        if ((m = SINCE_.matcher(s)).matches()) {
            String w = first(m);
            Object[] d = past(w, now);
            R r = new R(SINCE, d == null || ((String) d[1]).isEmpty() ? w : (String) d[1]);
            r.at = d == null ? start(now) : (Long) d[0];
            return r;
        }
        if ((m = LINE_.matcher(s)).matches()) { R r = new R(LINE, "line " + m.group(1).toUpperCase(Locale.ROOT)); r.arg = m.group(1).toUpperCase(Locale.ROOT); return r; }
        if ((m = MIN.matcher(s)).matches() && Integer.parseInt(m.group(2)) > 0) {
            R r = new R(TIMER, m.group(1).replaceAll("[, ]+$", "").replaceFirst("(?i)^(?:a )?timer(?: for)? ?", ""));
            if (r.name.isEmpty()) r.name = "timer";
            r.n = Integer.parseInt(m.group(2));
            return r;
        }
        String day = s.toLowerCase(Locale.ROOT);
        if (day.matches(".*(\\d|once|twice|every|daily).*") && day.matches(".*(a|per|each|every|am|pro) ?(day|tag)$|.*(daily| times| x)$") && (m = PER.matcher(s)).matches()) {
            R r = new R(COUNT, m.group(1).replaceFirst("(?i)^count ", "").replaceAll("[, ]+$", ""));
            r.n = m.group(2) != null ? Math.max(1, Integer.parseInt(m.group(2))) : day.contains("twice") ? 2 : 1;
            return r;
        }
        if ((m = COUNT_.matcher(s)).matches()) return new R(COUNT, m.group(1));
        String f = s.toLowerCase(Locale.ROOT).replaceFirst("^(steps|battery|charge) (?:left )?(?:to|until) ", "$1 to ").replaceFirst("^(battery|charge) ", "cell "); if (f.matches(".*[ +/*-].*") && Formula.shaped(f)) { R r = new R(SUM, f); r.arg = f; return r; }
        return null;
    }
    private static String first(Matcher m) { for (int i = 1; i <= m.groupCount(); i++) if (m.group(i) != null) return m.group(i).trim(); return ""; }

    private static final String[] MONTHS = {"jan", "feb", "mar|m\u00e4r", "apr", "may|mai", "jun", "jul", "aug", "sep", "oct|okt", "nov", "dec|dez"};
    private static final Pattern DM = Pattern.compile("(?:(?:,|on|the|am|at) )*\\b(\\d{1,2})\\.? ?(?:st|nd|rd|th)? ?(?:of )?(jan|feb|mar|m\u00e4r|apr|may|mai|jun|jul|aug|sep|oct|okt|nov|dec|dez)[a-z]*\\.?(?: (\\d{4}))?\\b", Pattern.CASE_INSENSITIVE), MD = Pattern.compile("(?:(?:,|on|the) )*\\b(jan|feb|mar|apr|may|jun|jul|aug|sep|oct|nov|dec)[a-z]*\\.? (\\d{1,2})(?:st|nd|rd|th)?(?:,? (\\d{4}))?\\b", Pattern.CASE_INSENSITIVE),
            NUM = Pattern.compile("(?:(?:,|on|the|am) )*\\b(\\d{1,2})\\.(\\d{1,2})\\b(?:\\.(\\d{4}|\\d{2})?)?"), ISO = Pattern.compile("(?:(?:,|on) )*\\b(\\d{4})-(\\d{2})-(\\d{2})\\b"), IN = Pattern.compile("(?:, )?\\bin (\\d{1,4}) (day|week|month)s?\\b", Pattern.CASE_INSENSITIVE);
    /** a day named in a text: {the start of that day, the text without it}; without a year the next one there is; null without one */
    static Object[] date(String s, long now) {
        Matcher m; int d, mo, y = 0;
        if ((m = ISO.matcher(s)).find()) { y = Integer.parseInt(m.group(1)); mo = Integer.parseInt(m.group(2)); d = Integer.parseInt(m.group(3)); }
        else if ((m = DM.matcher(s)).find()) { d = Integer.parseInt(m.group(1)); mo = month(m.group(2)); if (m.group(3) != null) y = Integer.parseInt(m.group(3)); }
        else if ((m = MD.matcher(s)).find()) { d = Integer.parseInt(m.group(2)); mo = month(m.group(1)); if (m.group(3) != null) y = Integer.parseInt(m.group(3)); }
        else if ((m = NUM.matcher(s)).find()) {
            d = Integer.parseInt(m.group(1));
            mo = Integer.parseInt(m.group(2));
            if (m.group(3) != null) { y = Integer.parseInt(m.group(3)); if (y < 100) y += 2000; }
        }
        else if ((m = IN.matcher(s)).find()) {
            Calendar k = Calendar.getInstance();
            k.setTimeInMillis(start(now));
            String u = m.group(2).toLowerCase(Locale.ROOT);
            k.add(u.equals("month") ? Calendar.MONTH : Calendar.DAY_OF_YEAR, Integer.parseInt(m.group(1)) * (u.equals("week") ? 7 : 1));
            return new Object[]{k.getTimeInMillis(), rest(s, m)};
        }
        else return null;
        if (mo < 1 || mo > 12 || d < 1 || d > 31) return null;
        Calendar k = Calendar.getInstance();
        k.setTimeInMillis(start(now));
        boolean any = y == 0;
        k.set(any ? k.get(Calendar.YEAR) : y, mo - 1, d);
        if (any && k.getTimeInMillis() < start(now)) k.add(Calendar.YEAR, 1);
        return new Object[]{k.getTimeInMillis(), rest(s, m)};
    }
    private static Object[] past(String s, long now) {
        Object[] d = date(s, now);
        if (d != null && (Long) d[0] > now) {
            Calendar k = Calendar.getInstance();
            k.setTimeInMillis((Long) d[0]);
            k.add(Calendar.YEAR, -1);
            d[0] = k.getTimeInMillis();
        }
        return d;
    }
    private static String rest(String s, Matcher m) {
        return (s.substring(0, m.start()) + s.substring(m.end())).replaceAll("\\s+", " ").replaceAll("^[, ]+|[, ]+$", "").replaceAll("(?i)[, ]+(on|the|at|am)$", "");
    }
    private static int month(String s) { s = s.toLowerCase(Locale.ROOT); for (int i = 0; i < 12; i++) for (String x : MONTHS[i].split("\\|")) if (s.startsWith(x)) return i + 1; return 0; }
    static long start(long t) {
        Calendar k = Calendar.getInstance();
        k.setTimeInMillis(t);
        k.set(Calendar.HOUR_OF_DAY, 0);
        k.set(Calendar.MINUTE, 0);
        k.set(Calendar.SECOND, 0);
        k.set(Calendar.MILLISECOND, 0);
        return k.getTimeInMillis();
    }
    /** the days from one day's start to another's, whatever the clocks do in between */
    static int days(long from, long to) { return Math.round((start(to) - start(from)) / (float) DAY); }

    /** what a counter, a countdown or a time since says now */
    static String value(R r, long now) {
        int n = r.kind == COUNT ? r.day == days(0, now) ? r.done : 0 : days(now, r.at);
        if (r.kind == COUNT) return r.n > 0 ? n + " of " + r.n : n + " today";
        if (r.kind == UNTIL) return r.at == 0 ? "no date yet" : n == 0 ? "today" : n == 1 ? "tomorrow" : n > 0 ? "in " + n + " days" : -n + (n == -1 ? " day ago" : " days ago");
        return n >= 0 ? "today" : -n + (n == -1 ? " day" : " days");
    }

    // ================================================================ kept

    static synchronized ArrayList<R> all(Context c) {
        ArrayList<R> L = new ArrayList<R>();
        try {
            org.json.JSONArray a = new org.json.JSONArray(Prefs.of(c).getString("rwRows", "[]"));
            for (int i = 0; i < a.length(); i++) {
                org.json.JSONObject o = a.getJSONObject(i);
                R r = new R(o.optInt("k"), o.optString("name"));
                r.arg = o.optString("arg");
                r.n = o.optInt("n");
                r.at = o.optLong("at");
                r.day = o.optInt("day");
                r.done = o.optInt("done");
                L.add(r);
            }
        }
        catch (Throwable t) { Incidents.fail(c, "rows", t); } return L;
    }
    static synchronized void save(Context c, ArrayList<R> L) {
        org.json.JSONArray a = new org.json.JSONArray();
        try {
            for (R r : L) a.put(new org.json.JSONObject().put("k", r.kind).put("name", r.name).put("arg", r.arg).put("n", r.n).put("at", r.at).put("day", r.day).put("done", r.done));
        } catch (Throwable t) {
            Incidents.fail(c, "rows", t);
            return;
        }
        Prefs.of(c).edit().putString("rwRows", a.toString()).apply();
    }
    /** adds it, or puts it in the place of the one with its name; what was done, in words */
    static synchronized String add(Context c, R r) {
        if (r.kind == TIMER) { Kitchen.startTimer(c, r.name, r.n); return r.name + ": " + r.n + " minutes, on the thread."; }
        ArrayList<R> L = all(c);
        for (int i = L.size() - 1; i >= 0; i--) if (L.get(i).key().equals(r.key())) L.remove(i);
        if (L.size() >= MOST) return "There are " + MOST + " rows of yours already. Remove one first: tap it, then remove.";
        L.add(r);
        save(c, L);
        return "On your home: " + r.name + (r.kind == LINE || r.kind == SUM ? "" : ", " + value(r, System.currentTimeMillis())) + ".";
    }
    static synchronized void change(Context c, String key, int by, long at, boolean remove) {
        ArrayList<R> L = all(c);
        long now = System.currentTimeMillis();
        for (int i = L.size() - 1; i >= 0; i--) {
            R r = L.get(i);
            if (!r.key().equals(key)) continue;
            if (remove) L.remove(i);
            else if (by != 0) { int d = days(0, now); r.done = Math.max(0, (r.day == d ? r.done : 0) + by); r.day = d; } else r.at = at;
        }
        save(c, L);
    }

    /** blocking: the row for a sentence, by its shape, by an event of its name, or by the model; what became of it */
    static String make(Context c, String s) {
        long now = System.currentTimeMillis();
        R r = parse(s, now);
        if (r == null) r = read(c, s, now);
        if (r == null) return "That fits no row yet. Try \u201cglasses of water, 8 a day\u201d, \u201cdays until Norway, 12 Feb\u201d, \u201ctram 5\u201d or \u201csteps to 8000\u201d.";
        if (r.kind == UNTIL && r.at == 0) { r.at = event(c, r.name, now); if (r.at == 0) return "When is it? Say it with the day: \u201cdays until " + r.name + ", 12 Feb\u201d."; } return add(c, r);
    }
    /** when the calendar has something of this name, in the next year; 0 without */
    private static long event(Context c, String name, long now) {
        if (c.checkSelfPermission("android.permission.READ_CALENDAR") != 0) return 0; android.database.Cursor q = null;
        try {
            android.net.Uri u = android.provider.CalendarContract.Instances.CONTENT_URI.buildUpon().appendPath(String.valueOf(now)).appendPath(String.valueOf(now + 366 * DAY)).build();
            q = c.getContentResolver().query(u, new String[]{"begin", "allDay"}, "title LIKE ?", new String[]{"%" + name + "%"}, "begin ASC");
            return q != null && q.moveToFirst() ? start(q.getLong(0) + (q.getInt(1) != 0 ? 12 * 3600000L : 0)) : 0;
        }
        catch (Throwable t) { return 0; } finally { if (q != null) q.close(); }
    }
    /** the model says which shape was meant; its answer is read as a sentence again, so nothing it makes up gets further than parse() */
    private static R read(Context c, String s, long now) {
        try {
            if (!Mind.readyNow(c)) return null;
            String sys = "Rewrite what the user wants to see on their phone's home screen as ONE line in exactly one of these shapes, in English, names kept as they are:\n<thing>, <number> a day\ndays until <thing>, <day> <month>\ndays since <thing>, <day> <month>\ntram <line>\n<thing>, <number> minutes\nsteps to <number>\ncell at <hh:mm>\nnone\nAnswer none when no shape fits. Output JSON only.";
            org.json.JSONObject sch = new org.json.JSONObject().put("type", "object").put("properties", new org.json.JSONObject().put("line", new org.json.JSONObject().put("type", "string"))).put("required", new org.json.JSONArray().put("line"));
            org.json.JSONArray m = new org.json.JSONArray().put(new org.json.JSONObject().put("role", "system").put("content", sys)).put(new org.json.JSONObject().put("role", "user").put("content", s));
            String l = new org.json.JSONObject(Ask.complete(c, m, sch, 40)).optString("line", "");
            return l.trim().equalsIgnoreCase("none") ? null : parse(l, now);
        } catch (Throwable t) { Incidents.fail(c, "say a row", t); return null; }
    }

    // ================================================================ on the home

    static ArrayList<HomeData.Row> rows(final Context c, HudRenderer.Data d) {
        ArrayList<HomeData.Row> out = new ArrayList<HomeData.Row>(); if (Prefs.of(c).getString("rwRows", "").length() < 5) return out; final long now = System.currentTimeMillis();
        for (final R r : all(c)) {
            HomeData.Row x = new HomeData.Row(r.key()); x.shown = r.name; x.score = 1; final String key = r.key();
            if (r.kind == LINE) {
                Transit.Dep n = null;
                for (Transit.Dep y : Transit.deps) if (y.line != null && y.line.equalsIgnoreCase(r.arg) && y.at > now && (n == null || y.at < n.at)) n = y;
                x.value = n == null ? "not from here" : Day.hm(n.at);
                x.right = n == null ? "" : Depart.span(Math.max(0, (n.at - now) / 60000L));
            }
            else if (r.kind == SUM) { try { x.value = Formula.say(Formula.eval(r.arg, Formula.env(c, d))); } catch (Formula.Bad e) { x.value = "not known now"; } }
            else x.value = value(r, now);
            if (r.kind == COUNT) {
                if (r.n > 0 && r.day == days(0, now) && r.done >= r.n) x.col = HomeData.GREEN;
                x.keys = new String[]{"one more"};
                x.keyRun = new Runnable[]{new Runnable() { public void run() { change(c, key, 1, 0, false); } }};
            }
            if (r.kind == SINCE) { x.keys = new String[]{"today"}; x.keyRun = new Runnable[]{new Runnable() { public void run() { change(c, key, 0, start(System.currentTimeMillis()), false); } }}; }
            out.add(x);
        }
        return out;
    }
    static boolean is(String key) { return key.startsWith("said:"); }

    static Options.Opts options(final MetroStart ms, final HomeData.Row x) {
        final Options.Opts o = new Options.Opts(); final Context c = ms.l; final Runnable soon = new Runnable() { public void run() { if (ms.homeView != null) ms.homeView.refresh(true); } };
        for (int i = 0; x.keys != null && i < x.keys.length; i++) { final Runnable r = x.keyRun[i]; o.add(x.keys[i], new Runnable() { public void run() { r.run(); soon.run(); } }); }
        for (R r : all(c)) if (r.key().equals(x.key) && r.kind == COUNT) o.add("one less", new Runnable() { public void run() { change(c, x.key, -1, 0, false); soon.run(); } });
        o.add("say it anew", new Runnable() { public void run() { ask(ms, x.key); } }); o.add("remove", new Runnable() { public void run() { change(c, x.key, 0, 0, true); soon.run(); } }); return o;
    }

    /** asks for the sentence; was: the row it takes the place of, or null */
    static void ask(final MetroStart ms, final String was) {
        final Context c = ms.l; final android.widget.EditText et = ms.l.glass().field(""); et.setHint("glasses of water, 8 a day"); et.setSingleLine(true); Metro.shrinkable(et);
        android.app.Dialog d = ms.l.glass().sheet("What do you want to see?", "days until Norway, 12 Feb \u00b7 tram 5 \u00b7 steps to 8000", ms.l.glass().padded(et), new String[]{"Cancel", "Show it"}, new Glass.Pick() { public void on(int k) {
            final String s = et.getText().toString().trim(); if (k != 1 || s.isEmpty()) return;
            Bg.thread(new Runnable() {
                public void run() {
                    R r = parse(s, System.currentTimeMillis());
                    if (was != null && r != null) change(c, was, 0, 0, true);
                    final String a = make(c, s);
                    ms.view.post(new Runnable() { public void run() { Metro.toast(c, a); if (ms.homeView != null) ms.homeView.refresh(true); } });
                }
            }, "tnhud-said").start();
        } });
        if (d.getWindow() != null) d.getWindow().setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE); d.show();
    }
}
