package com.tokyonight.hud.live;

import android.content.Context;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Locale;

/**
 * The night's messages as one dock row, a line for each person: from four to eleven in the morning, the conversations that arrived since ten
 * the evening before and are still waiting are grouped by sender, and Ask's model (on the phone) writes one short line for each person from
 * what they sent. A tap on a person's line takes a reply (the reply chips, as on the timeline's chat cards) or opens the notification; a swipe
 * left clears that person's notifications. Without the model, or until it has answered, the line is the latest message. A summary is kept by a
 * hash of the messages it was made from, so a rebuild with the same messages doesn't ask again. Nothing leaves the phone.
 */
final class Digest {
    private Digest() { }

    static final HashMap<String, String> done = new HashMap<String, String>();   // hash of a person's messages -> the model's line
    static volatile boolean busy;
    static volatile long refreshAt;

    static final class P { String who; ArrayList<String> texts = new ArrayList<String>(); ArrayList<String> keys = new ArrayList<String>(); int last = -1; long lastAt; String hash; }

    /** the hours the row is up: 04:00 to 11:00 */
    static boolean window(long now) {
        Calendar k = Calendar.getInstance(); k.setTimeInMillis(now);
        int h = k.get(Calendar.HOUR_OF_DAY);
        return h >= 4 && h < 11;
    }

    /** since when the night counts: 22:00 the evening before */
    static long since(long now) {
        Calendar k = Calendar.getInstance(); k.setTimeInMillis(now);
        k.set(Calendar.HOUR_OF_DAY, 0); k.set(Calendar.MINUTE, 0); k.set(Calendar.SECOND, 0); k.set(Calendar.MILLISECOND, 0);
        return k.getTimeInMillis() - 2 * 3600000L;
    }

    /** the people who wrote since then, oldest sender first (a person with a notification still up) */
    static ArrayList<P> people(long now) {
        LinkedHashMap<String, P> m = new LinkedHashMap<String, P>();
        long from = since(now);
        for (int i = 0; i < Link.nKey.length; i++) {
            if (!HomeData.feedWorthy(i) || !HomeData.comms(i)) continue;
            long at = i < Link.nWhen.length ? Link.nWhen[i] : 0;
            if (at < from) continue;
            String who = People.msgSender(i);
            if (who == null || who.isEmpty()) who = i < Link.nTitle.length ? Link.nTitle[i] : "";
            if (who.isEmpty()) continue;
            P p = m.get(who);
            if (p == null) { p = new P(); p.who = who; m.put(who, p); }
            String tx = i < Link.nText.length ? Link.nText[i] : "";
            if (!tx.isEmpty()) p.texts.add(tx);
            p.keys.add(Link.nKey[i]);
            if (at >= p.lastAt) { p.lastAt = at; p.last = i; }
        }
        ArrayList<P> L = new ArrayList<P>(m.values());
        for (P p : L) p.hash = Integer.toHexString((p.who + "\n" + android.text.TextUtils.join("\n", p.texts)).hashCode());
        return L;
    }

    static String first(String s) {
        s = s == null ? "" : s.replaceAll("\\s+", " ").trim();
        return s.length() > 70 ? s.substring(0, 69) + "…" : s;
    }

    /** the line for a person: the model's, else the latest message */
    static String line(P p) {
        String s;
        synchronized (done) { s = done.get(p.hash); }
        if (s != null && !s.isEmpty()) return s;
        return p.texts.isEmpty() ? "wrote" : first(p.texts.get(p.texts.size() - 1));
    }

    static Digest.P[] none = new Digest.P[0];

    /** the dock row, or null outside the morning or with nothing waiting */
    static HomeData.Row row(final Context c, final MetroStart ms) {
        long now = System.currentTimeMillis();
        if (ms == null || !window(now)) return null;
        final ArrayList<P> L = people(now);
        int n = 0; for (P p : L) n += p.keys.size();
        if (L.isEmpty() || n < 2) return null;
        HomeData.Row r = new HomeData.Row("night");
        r.shown = "overnight";
        r.value = L.size() == 1 ? L.get(0).who.toLowerCase(Locale.getDefault()) : L.size() + " people";
        r.right = n + " messages";
        r.col = HomeData.CYAN; r.score = 0.9f;                  // the morning's first thing
        for (final P p : L) {
            final int j = p.last;
            final ArrayList<String> keys = p.keys;
            r.detail.add(new Object[]{p.who.toLowerCase(Locale.getDefault()) + (p.keys.size() > 1 ? " · " + p.keys.size() : "") + ": " + line(p),
                    new Runnable() { public void run() {
                        if (j >= 0 && j < Link.nKey.length) { if (j < Link.nReply.length && Link.nReply[j]) HomeOne.replySheet(ms, j); else ms.openNote(j); }
                    } },
                    new Runnable() { public void run() { for (String k : keys) Link.send(c, "dismiss", k, 0); } }});
        }
        summarise(c, ms, L);
        return r;
    }

    /** asks the model for the lines still missing, once at a time, and redraws the home when they are in */
    static void summarise(final Context c, final MetroStart ms, final ArrayList<P> L) {
        if (!Ask.on(c) || busy) return;
        final ArrayList<P> need = new ArrayList<P>();
        synchronized (done) { for (P p : L) if (!done.containsKey(p.hash) && !p.texts.isEmpty() && need.size() < 6) need.add(p); }
        if (need.isEmpty()) return;
        busy = true;
        new Thread(new Runnable() { public void run() {
            try {
                if (!Mind.ready(c)) return;
                StringBuilder u = new StringBuilder();
                for (P p : need) { u.append("### ").append(p.who).append('\n'); for (int i = Math.max(0, p.texts.size() - 5); i < p.texts.size(); i++) u.append("- ").append(first(p.texts.get(i)).replace('\n', ' ')).append('\n'); }
                String sys = "You summarise overnight messages. For each person (### name), write one line of at most 12 words saying what they want or tell the user, "
                        + "plainly, in the third person (\"asks if Friday still works\"). Do not invent; do not repeat the name. Output JSON only: items, each with who (the name as given) and line.";
                org.json.JSONObject it = new org.json.JSONObject().put("type", "object").put("properties", new org.json.JSONObject()
                        .put("who", new org.json.JSONObject().put("type", "string")).put("line", new org.json.JSONObject().put("type", "string")))
                        .put("required", new org.json.JSONArray().put("who").put("line"));
                org.json.JSONObject schema = new org.json.JSONObject().put("type", "object").put("properties", new org.json.JSONObject()
                        .put("items", new org.json.JSONObject().put("type", "array").put("items", it))).put("required", new org.json.JSONArray().put("items"));
                org.json.JSONArray m = new org.json.JSONArray()
                        .put(new org.json.JSONObject().put("role", "system").put("content", sys))
                        .put(new org.json.JSONObject().put("role", "user").put("content", u.toString()));
                org.json.JSONArray a = new org.json.JSONObject(Ask.complete(c, m, schema, 400)).optJSONArray("items");
                if (a == null) return;
                synchronized (done) {
                    for (int i = 0; i < a.length(); i++) {
                        org.json.JSONObject o = a.optJSONObject(i);
                        if (o == null) continue;
                        String line = first(Bonds.clean(o.optString("line", "")));
                        if (line.isEmpty()) continue;
                        for (P p : need) if (p.who.equalsIgnoreCase(o.optString("who", "").trim())) done.put(p.hash, line);
                    }
                }
                if (ms != null && ms.homeView != null) ms.l.runOnUiThread(new Runnable() { public void run() { HomeData.momRowsAt = 0; ms.homeView.refresh(true); } });
            } catch (Throwable ignored) {
            } finally { busy = false; }
        } }, "tnhud-digest").start();
    }
}
