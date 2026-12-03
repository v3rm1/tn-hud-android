package com.tokyonight.hud.live;

import android.content.Context;

import java.util.Calendar;
import java.util.Locale;

/**
 * What the on-device model (Ask) does beyond chatting, all on the phone:
 *   route     a request in plain words becomes one of TN-HUD's own actions (to-do, calendar event, alarm, timer,
 *             a reminder with someone, a Termux command) or a question; the model must answer in a fixed JSON
 *             schema, so it can only pick from these. Nothing runs until you confirm it.
 *   facts     questions about you ("how far did I walk last week?") are answered from a read-only sheet of what
 *             TN-HUD already holds (the daily history, the week in review, learnt routines), and cite it
 *   explain   a notification translated and explained, with the words worth learning
 *   vocab     words from your notifications in the language you are learning, as flash cards
 *   digest    the lock screen's quiet notifications in one sentence (titles only for private ones; secret ones left out)
 */
final class Brain {
    private Brain() { }

    static final String[] INTENTS = {"answer", "data", "todo", "event", "alarm", "timer", "remind", "shell"};

    static org.json.JSONObject schema() throws org.json.JSONException {
        org.json.JSONObject p = new org.json.JSONObject();
        p.put("intent", new org.json.JSONObject().put("type", "string").put("enum", new org.json.JSONArray(java.util.Arrays.asList(INTENTS))));
        for (String s : new String[]{"text", "place", "person", "start", "location", "command", "explanation"}) p.put(s, new org.json.JSONObject().put("type", "string"));
        for (String s : new String[]{"minutes", "hour", "minute"}) p.put(s, new org.json.JSONObject().put("type", "integer"));
        return new org.json.JSONObject().put("type", "object").put("properties", p).put("required", new org.json.JSONArray().put("intent"));
    }

    static String now() {
        return new java.text.SimpleDateFormat("EEEE d MMMM yyyy, HH:mm", Locale.UK).format(new java.util.Date());
    }

    static String places(Context c) {
        StringBuilder b = new StringBuilder("home, work");
        for (Spots.Spot s : Spots.all(c)) if (s.name != null) b.append(", ").append(s.name);
        return b.toString();
    }

    /** the request as {intent, ...}; null when the model gave nothing usable */
    static org.json.JSONObject route(Context c, String said) throws Exception {
        String sys = "You turn a phone user's request into JSON for their launcher. Now: " + now() + ". Their places: " + places(c) + ".\n"
                + "intent: todo (a to-do; text, and place if tied to one of their places), event (a calendar entry; text = title, start = local ISO time like 2026-12-05T19:00, minutes = length, location),"
                + " alarm (hour, minute), timer (minutes), remind (something to bring up with a person when they next get in touch; person, text),"
                + " shell (a Linux/Termux command they describe; command, explanation), data (a question about their own phone, sleep, steps, screen time, walks, battery, routines),"
                + " answer (anything else: a general question or chat). Only use fields that apply. Output JSON only.";
        org.json.JSONArray m = new org.json.JSONArray()
                .put(new org.json.JSONObject().put("role", "system").put("content", sys))
                .put(new org.json.JSONObject().put("role", "user").put("content", said));
        String out = Ask.complete(c, m, schema(), 200);
        try { return new org.json.JSONObject(out); } catch (Throwable t) { return null; }
    }

    /** a read-only sheet of what TN-HUD knows about you, for "data" questions */
    static String facts(Context c) {
        StringBuilder b = new StringBuilder("Today is " + now() + ".\nDaily history (date: bedtime, sleep, steps, screen time, daylight):\n");
        String[] rows = Prefs.of(c).getString("bdHist", "").split(";");
        for (int i = Math.max(0, rows.length - 21); i < rows.length; i++) {
            String[] f = rows[i].split(":");
            if (f.length < 6) continue;
            try {
                float bed = Float.parseFloat(f[1]), sl = Float.parseFloat(f[2]), st = Float.parseFloat(f[3]), sc = Float.parseFloat(f[4]), li = Float.parseFloat(f[5]);
                b.append(f[0]).append(": ")
                        .append(bed >= 0 ? Learn.hm(Math.round(bed)) : "?").append(", ")
                        .append(sl >= 0 ? Report.hm(Math.round(sl)) : "?").append(", ")
                        .append(st >= 0 ? Math.round(st) + " steps" : "? steps").append(", ")
                        .append(sc >= 0 ? Report.hm(Math.round(sc)) : "?").append(", ")
                        .append(li >= 0 ? Report.hm(Math.round(li)) : "?").append('\n');
            } catch (NumberFormatException ignored) { }
        }
        b.append("Week in review (this week, change against last week):\n");
        for (String[] r : Report.week(c)) b.append(r[0]).append(": ").append(r[1]).append(r.length > 2 && !r[2].isEmpty() ? " (" + r[2] + ")" : "").append('\n');
        try { b.append("Walked today: ").append(String.format(Locale.US, "%.1f km", Outside.walked(c))).append('\n'); } catch (Throwable ignored) { }
        try { String fc = Report.forecast(c, HudBus.data); if (fc != null) b.append("Battery: ").append(fc).append('\n'); } catch (Throwable ignored) { }
        try {
            Calendar k = Calendar.getInstance();
            int t1 = Learn.trip(c, "home", "work", k.getTimeInMillis()), t2 = Learn.trip(c, "work", "home", k.getTimeInMillis());
            if (t1 > 0) b.append("Usual trip home to work now: ").append(t1).append(" min\n");
            if (t2 > 0) b.append("Usual trip work to home now: ").append(t2).append(" min\n");
        } catch (Throwable ignored) { }
        b.append("What has been learnt:\n").append(Learn.summary(c));
        return b.toString();
    }

    static String factsPrompt(Context c) {
        return "Answer the user's question about themselves using only these figures from their phone. Quote the numbers you use; "
                + "if the figures don't answer it, say what is missing. Be brief.\n\n" + facts(c);
    }

    static String explainPrompt(Context c) {
        return "The user is learning " + lang(c) + " and reads in English. For the message they give: translate it into English, "
                + "then list up to five useful words or phrases from it (with the article for nouns and the English meaning), "
                + "then one short note on grammar if something stands out. If the message is already English, just explain it plainly. Be brief.";
    }

    static String lang(Context c) {
        String[] L = {"German", "Norwegian", "French", "Spanish"};
        return L[Math.max(0, Math.min(L.length - 1, Prefs.of(c).getInt("askLang", 0)))];
    }

    /** up to six words in the language being learnt, from the words seen in notifications: [{word, meaning, example}] */
    static org.json.JSONArray vocab(Context c) throws Exception {
        java.util.ArrayList<String> w = Habits.wordList(c, 120);
        String sys = "From this list of words seen in the user's phone notifications, pick up to six " + lang(c) + " words worth learning "
                + "(skip names, brands, English words and very common words). For each: the word as a learner should learn it "
                + "(nouns with their article), its English meaning, and a short simple example sentence in " + lang(c) + ". Output JSON only.";
        org.json.JSONObject item = new org.json.JSONObject().put("type", "object").put("properties", new org.json.JSONObject()
                .put("word", new org.json.JSONObject().put("type", "string")).put("meaning", new org.json.JSONObject().put("type", "string"))
                .put("example", new org.json.JSONObject().put("type", "string"))).put("required", new org.json.JSONArray().put("word").put("meaning"));
        org.json.JSONObject sch = new org.json.JSONObject().put("type", "object").put("properties", new org.json.JSONObject()
                .put("cards", new org.json.JSONObject().put("type", "array").put("items", item))).put("required", new org.json.JSONArray().put("cards"));
        org.json.JSONArray m = new org.json.JSONArray()
                .put(new org.json.JSONObject().put("role", "system").put("content", sys))
                .put(new org.json.JSONObject().put("role", "user").put("content", android.text.TextUtils.join(", ", w)));
        org.json.JSONObject o = new org.json.JSONObject(Ask.complete(c, m, sch, 600));
        return o.optJSONArray("cards") == null ? new org.json.JSONArray() : o.getJSONArray("cards");
    }

    // ---------------------------------------------------------------- the lock screen's digest in words

    static volatile String digestKey, digestLine;
    static volatile boolean digesting;
    static volatile long digestTried;

    /** one sentence for the quiet notifications listed (indexes into Link); null until worked out */
    static String digest(final Context c, final java.util.List<Integer> quiet) {
        if (c == null || quiet == null || quiet.size() < 2 || !Ask.on(c) || !Prefs.of(c).getBoolean("askDigest", false)) return null;
        StringBuilder k = new StringBuilder();
        for (int i : quiet) if (i < Link.nKey.length) k.append(Link.nKey[i]).append('\u0001').append(i < Link.nWhen.length ? Link.nWhen[i] : 0).append('\n');
        final String key = k.toString();
        if (key.equals(digestKey)) return digestLine;
        if (digesting || System.currentTimeMillis() - digestTried < 5 * 60000L) return null;   // a failed try waits five minutes
        digestTried = System.currentTimeMillis();
        digesting = true;
        final StringBuilder list = new StringBuilder();
        for (int i : quiet) {
            if (i >= Link.nKey.length || Link.hiddenOnLock(c, i)) continue;    // secret or hidden on the lock screen: left out
            String app = i < Link.nApp.length ? Link.nApp[i] : "", t = Moments.str(Link.nTitle, i), x = Moments.str(Link.nText, i);
            boolean priv = i < Link.nVis.length && Link.nVis[i] == 0;
            list.append("- ").append(app).append(": ").append(t).append(priv ? "" : " — " + x).append('\n');
        }
        new Thread(new Runnable() { public void run() {
            String out = null;
            try {
                if (list.length() > 0 && Ask.blocker(c) == null) {
                    if (Ask.health() < 0) Ask.start(c);                  // the switch says the model may start for this
                    for (int t = 0; t < 90 && Ask.health() != 200; t++) Thread.sleep(1000);
                    org.json.JSONArray m = new org.json.JSONArray()
                            .put(new org.json.JSONObject().put("role", "system").put("content", "Summarise these phone notifications in one short sentence of at most 18 words, grouping similar ones and keeping times and numbers. No preamble."))
                            .put(new org.json.JSONObject().put("role", "user").put("content", list.toString()));
                    out = Ask.complete(c, m, null, 60).trim().replace('\n', ' ');
                }
            } catch (Throwable ignored) { }
            if (out != null && !out.isEmpty()) { digestLine = out; digestKey = key; }
            digesting = false;
            MetroLock.kickNow();
        } }).start();
        return null;
    }
}
