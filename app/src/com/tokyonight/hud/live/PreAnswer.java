package com.tokyonight.hud.live;

import android.content.Context;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.Locale;

/**
 * Pre-answered tomorrow: between 04:00 and 07:30, once a day, when the battery is over 40 % or charging, the phone's own model
 * answers the questions you usually ask in the morning (Ask's FOR NOW, ranked for 08:00) and keeps the answers. At 08:30 the
 * FOR NOW row already shows the answer, and asking that question gets it at once, marked "prepared 05:10". Answers are kept for
 * the day only. Nothing leaves the phone. norm, put, get and due are pure (PreAnswerTest).
 */
final class PreAnswer {
    private PreAnswer() { }

    static String norm(String q) { return q == null ? "" : q.toLowerCase(Locale.ROOT).replaceAll("[?!.]+$", "").replaceAll("\\s+", " ").trim(); }

    /** store lines "day \t question \t answer(\n as \\n) \t hh:mm"; today's only, at most max */
    static String put(String store, String day, String q, String answer, String hm, int max) {
        ArrayList<String> L = new ArrayList<String>();
        String nq = norm(q);
        for (String ln : (store == null ? "" : store).split("\n")) {
            String[] f = ln.split("\t", -1);
            if (f.length == 4 && f[0].equals(day) && !f[1].equals(nq)) L.add(ln);
        }
        L.add(day + "\t" + nq + "\t" + answer.replace("\\", "\\\\").replace("\n", "\\n").replace("\t", " ") + "\t" + hm);
        while (L.size() > max) L.remove(0);
        StringBuilder b = new StringBuilder();
        for (String s : L) { if (b.length() > 0) b.append('\n'); b.append(s); }
        return b.toString();
    }

    /** {answer, hh:mm} prepared today for the question, or null */
    static String[] get(String store, String day, String q) {
        String nq = norm(q);
        for (String ln : (store == null ? "" : store).split("\n")) {
            String[] f = ln.split("\t", -1);
            if (f.length == 4 && f[0].equals(day) && f[1].equals(nq)) return new String[]{f[2].replace("\\n", "\n").replace("\\\\", "\\"), f[3]};
        }
        return null;
    }

    static boolean due(int hour, int minute, int battery, boolean charging, String lastDay, String today) {
        int m = hour * 60 + minute;
        return m >= 4 * 60 && m <= 7 * 60 + 30 && (charging || battery > 40) && !today.equals(lastDay);
    }

    static String[] cached(Context c, String q) { return get(Prefs.str(c, "paCache", ""), Smart.day(), q); }

    private static volatile boolean busy;

    static void tick(final Context c0) {
        try {
            if (busy || !Prefs.of(c0).getBoolean("paOn", true)) return;
            Calendar k = Calendar.getInstance(); HudRenderer.Data d = HudBus.data;
            if (d == null || !due(k.get(Calendar.HOUR_OF_DAY), k.get(Calendar.MINUTE), d.battery, d.charging, Prefs.str(c0, "paDay", ""), Smart.day())) return;
            if (!Ask.on(c0)) return;
            busy = true;
            final Context c = c0.getApplicationContext();
            Bg.run(new Runnable() { public void run() {
                try {
                    if (!Mind.ready(c)) return;
                    Calendar t = Calendar.getInstance(); t.set(Calendar.HOUR_OF_DAY, 8); t.set(Calendar.MINUTE, 0);
                    ArrayList<AskSuggest.Sug> L = AskSuggest.rank(Prefs.str(c, "askQlog", ""), Prefs.str(c, "askQhide", ""), t.getTimeInMillis(), 3);
                    for (AskSuggest.Sug s : L) {
                        if (cached(c, s.q) != null) continue;
                        String facts = "";
                        try { facts = Brain.factsPrompt(c, s.q); } catch (Throwable e) { facts = ""; }
                        Rag.Result rg = null;
                        try { rg = Rag.context(c, s.q, false, false); } catch (Throwable e) { rg = null; }
                        String sys = "Answer the user's question in at most two short sentences, using only the facts given. If they do not answer it, output exactly: nothing to add.";
                        org.json.JSONObject schema = new org.json.JSONObject().put("type", "object").put("properties", new org.json.JSONObject().put("answer", new org.json.JSONObject().put("type", "string"))).put("required", new org.json.JSONArray().put("answer"));
                        org.json.JSONArray m = new org.json.JSONArray().put(new org.json.JSONObject().put("role", "system").put("content", sys))
                                .put(new org.json.JSONObject().put("role", "user").put("content", facts + (rg == null ? "" : "\n\n" + Rag.prompt(rg)) + "\n\nQuestion: " + s.q));
                        String a = new org.json.JSONObject(Ask.complete(c, m, schema, 160)).optString("answer", "").trim();
                        if (a.isEmpty() || a.toLowerCase(Locale.ROOT).startsWith("nothing to add")) continue;
                        Calendar n = Calendar.getInstance();
                        Prefs.of(c).edit().putString("paCache", put(Prefs.str(c, "paCache", ""), Smart.day(), s.q, a, String.format(Locale.US, "%02d:%02d", n.get(Calendar.HOUR_OF_DAY), n.get(Calendar.MINUTE)), 6)).apply();
                    }
                    Prefs.of(c).edit().putString("paDay", Smart.day()).apply();
                } catch (Throwable e) { Incidents.fail(c, "pre-answer", e); } finally { busy = false; }
            } });
        } catch (Throwable e) { Incidents.fail(c0, "pre-answer tick", e); busy = false; }
    }
}
