package com.tokyonight.hud.live;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Locale;
import java.util.Random;

/**
 * arXiv drift (pref lkDrift): a slow band of generated text on the lock screen, made from today's arXiv abstracts in
 * multi-agent systems, machine learning, AI, game theory and optimisation (cs.MA, cs.LG, cs.AI, cs.GT, math.OC), the
 * multi-agent and reinforcement-learning ones first. A word-level Markov chain (order 2) recombines the abstracts;
 * every word remembers the paper it came from, so a frozen line can be clipped to Zotero as that paper.
 *
 * Clips go to the Zotero app when it is installed (shared link, saved by Zotero's translator after unlocking, synced by
 * the app); without it, to Zotero's web API with a key from settings.
 *
 * Network: one arXiv API query a day, only on an unmetered network (about 100-200 KB). Nothing runs with the screen off;
 * generating text costs next to nothing. Zotero: one POST per clip to the web API, with the key set in settings.
 */
final class Drift {
    static final String QUERY = "(cat:cs.MA OR cat:cs.LG OR cat:cs.AI OR cat:cs.GT OR cat:math.OC) AND "
            + "(abs:%22multi-agent%22 OR abs:%22multiagent%22 OR abs:%22reinforcement learning%22 OR abs:MARL OR abs:%22agent-based%22 OR abs:%22game theory%22 OR abs:cooperative)";

    interface Done { void on(boolean ok, String msg); }

    static final class Paper { String id, title, summary, url; String[] authors; }

    static final ArrayList<Paper> papers = new ArrayList<Paper>();
    static volatile boolean loading;
    static long loadedAt;

    static boolean on(SharedPreferences p) { return p == null || p.getBoolean("lkDrift", true); }

    static File cache(Context c) { return new File(c.getFilesDir(), "arxiv-drift.json"); }

    /** papers from the cache; a fresh fetch when it is a day old and the network is unmetered */
    static void ensure(final Context c) {
        if (loading) return;
        File f = cache(c);
        if (papers.isEmpty() && f.exists()) { loading = true; new Thread(new Runnable() { public void run() { try { read(c); } finally { loading = false; } } }).start(); return; }
        long age = System.currentTimeMillis() - (f.exists() ? f.lastModified() : 0);
        if (age < 20 * 3600000L || !unmetered(c) || System.currentTimeMillis() - loadedAt < 30 * 60000L) return;
        loading = true; loadedAt = System.currentTimeMillis();
        new Thread(new Runnable() { public void run() { try { fetch(c); } catch (Throwable ignored) { } finally { loading = false; } } }).start();
    }

    static boolean unmetered(Context c) {
        try { return !((android.net.ConnectivityManager) c.getSystemService(Context.CONNECTIVITY_SERVICE)).isActiveNetworkMetered(); } catch (Throwable e) { return false; }
    }

    static void fetch(Context c) throws Exception {
        java.net.HttpURLConnection h = (java.net.HttpURLConnection) new java.net.URL("https://export.arxiv.org/api/query?search_query="
                + QUERY.replace(" ", "+") + "&sortBy=submittedDate&sortOrder=descending&max_results=80").openConnection();
        h.setConnectTimeout(15000); h.setReadTimeout(30000);
        h.setRequestProperty("User-Agent", "TN-HUD (lock screen arXiv drift)");
        ArrayList<Paper> L = new ArrayList<Paper>();
        java.io.InputStream in = h.getInputStream();
        try {
            org.xmlpull.v1.XmlPullParser x = android.util.Xml.newPullParser();
            x.setInput(in, "UTF-8");
            Paper cur = null; ArrayList<String> au = null; String tag = null; boolean inAuthor = false;
            for (int ev = x.getEventType(); ev != org.xmlpull.v1.XmlPullParser.END_DOCUMENT; ev = x.next()) {
                if (ev == org.xmlpull.v1.XmlPullParser.START_TAG) {
                    tag = x.getName();
                    if ("entry".equals(tag)) { cur = new Paper(); au = new ArrayList<String>(); }
                    else if ("author".equals(tag)) inAuthor = true;
                    else if ("link".equals(tag) && cur != null && "alternate".equals(x.getAttributeValue(null, "rel"))) cur.url = x.getAttributeValue(null, "href");
                } else if (ev == org.xmlpull.v1.XmlPullParser.TEXT && cur != null && tag != null) {
                    String t = x.getText().replaceAll("\\s+", " ").trim();
                    if (t.isEmpty()) continue;
                    if ("id".equals(tag)) cur.id = t;
                    else if ("title".equals(tag)) cur.title = cur.title == null ? t : cur.title + " " + t;
                    else if ("summary".equals(tag)) cur.summary = cur.summary == null ? t : cur.summary + " " + t;
                    else if ("name".equals(tag) && inAuthor) au.add(t);
                } else if (ev == org.xmlpull.v1.XmlPullParser.END_TAG) {
                    if ("author".equals(x.getName())) inAuthor = false;
                    if ("entry".equals(x.getName()) && cur != null) {
                        cur.authors = au.toArray(new String[0]);
                        if (cur.url == null) cur.url = cur.id;
                        if (cur.title != null && cur.summary != null) L.add(cur);
                        cur = null;
                    }
                    tag = null;
                }
            }
        } finally { in.close(); }
        if (L.isEmpty()) return;
        JSONArray a = new JSONArray();
        for (Paper p : L) {
            JSONObject o = new JSONObject();
            o.put("id", p.id); o.put("title", p.title); o.put("summary", p.summary); o.put("url", p.url);
            JSONArray au = new JSONArray(); for (String s : p.authors) au.put(s); o.put("authors", au);
            a.put(o);
        }
        java.io.FileOutputStream out = new java.io.FileOutputStream(cache(c));
        try { out.write(a.toString().getBytes("UTF-8")); } finally { out.close(); }
        set(L);
    }

    static void read(Context c) {
        try {
            java.io.FileInputStream in = new java.io.FileInputStream(cache(c));
            byte[] b = new byte[(int) cache(c).length()];
            int n = 0; while (n < b.length) { int k = in.read(b, n, b.length - n); if (k < 0) break; n += k; }
            in.close();
            JSONArray a = new JSONArray(new String(b, 0, n, "UTF-8"));
            ArrayList<Paper> L = new ArrayList<Paper>();
            for (int i = 0; i < a.length(); i++) {
                JSONObject o = a.getJSONObject(i);
                Paper p = new Paper(); p.id = o.optString("id"); p.title = o.optString("title"); p.summary = o.optString("summary"); p.url = o.optString("url");
                JSONArray au = o.optJSONArray("authors"); p.authors = new String[au == null ? 0 : au.length()];
                for (int k = 0; k < p.authors.length; k++) p.authors[k] = au.getString(k);
                L.add(p);
            }
            set(L);
        } catch (Throwable ignored) { }
    }

    // ---------------------------------------------------------------- the chain
    /** "w1 w2" -> successors; each successor carries its paper */
    static HashMap<String, ArrayList<int[]>> chain = new HashMap<String, ArrayList<int[]>>();
    static ArrayList<String> vocab = new ArrayList<String>();
    static HashMap<String, Integer> vix = new HashMap<String, Integer>();
    static ArrayList<String[]> starts = new ArrayList<String[]>();
    static final Random rnd = new Random();

    static int word(String w) { Integer i = vix.get(w); if (i == null) { i = vocab.size(); vocab.add(w); vix.put(w, i); } return i; }

    static synchronized void set(ArrayList<Paper> L) {
        papers.clear(); papers.addAll(L);
        chain = new HashMap<String, ArrayList<int[]>>(); vocab = new ArrayList<String>(); vix = new HashMap<String, Integer>(); starts = new ArrayList<String[]>();
        for (int pi = 0; pi < L.size(); pi++) {
            String[] w = L.get(pi).summary.replaceAll("\\$[^$]*\\$", "x").split(" ");   // inline maths becomes "x"
            for (int i = 0; i + 2 < w.length; i++) {
                if (i == 0 || w[i - 1].endsWith(".")) starts.add(new String[]{w[i], w[i + 1]});
                String key = w[i] + " " + w[i + 1];
                ArrayList<int[]> s = chain.get(key);
                if (s == null) { s = new ArrayList<int[]>(); chain.put(key, s); }
                s.add(new int[]{word(w[i + 2]), pi});
            }
        }
        lines.clear(); lineSrc.clear();
    }

    // the stream: finished lines (each with the paper most of its words came from), and the line being written
    static final ArrayList<String> lines = new ArrayList<String>();
    static final ArrayList<Integer> lineSrc = new ArrayList<Integer>();
    static String w1, w2; static StringBuilder curLine = new StringBuilder(); static int[] votes = new int[0];

    /** the next word of the stream, or null without papers */
    static synchronized String next() {
        if (starts.isEmpty()) return null;
        if (votes.length != papers.size()) votes = new int[papers.size()];
        ArrayList<int[]> s = w1 == null ? null : chain.get(w1 + " " + w2);
        if (s == null || s.isEmpty() || rnd.nextInt(60) == 0) {   // a dead end (or now and then a jump): a new sentence
            String[] st = starts.get(rnd.nextInt(starts.size()));
            w1 = st[0]; w2 = st[1];
            return w1 + " " + w2;
        }
        int[] pick = s.get(rnd.nextInt(s.size()));
        votes[pick[1]]++;
        w1 = w2; w2 = vocab.get(pick[0]);
        return w2;
    }

    /** grows the stream to about chars per line; keeps the last keep lines */
    static synchronized void step(int chars, int keep) {
        String w = next();
        if (w == null) return;
        if (curLine.length() + w.length() + 1 > chars) {
            int best = 0; for (int i = 1; i < votes.length; i++) if (votes[i] > votes[best]) best = i;
            lines.add(curLine.toString()); lineSrc.add(votes.length == 0 ? -1 : best);
            java.util.Arrays.fill(votes, 0);
            curLine = new StringBuilder();
            while (lines.size() > keep) { lines.remove(0); lineSrc.remove(0); }
        }
        if (curLine.length() > 0) curLine.append(' ');
        curLine.append(w);
    }

    // ---------------------------------------------------------------- Zotero
    /** the paper as a preprint in Zotero (unfiled, or the collection in pref zoCollection), tagged tn-hud; done gets the result on any thread */
    static void clip(final Context c, final Paper p, final String phrase, final Done done) {
        final SharedPreferences sp = c.getSharedPreferences("hud", Context.MODE_PRIVATE);
        final String user = sp.getString("zoUser", ""), key = sp.getString("zoKey", ""), coll = sp.getString("zoCollection", "");
        if (user.isEmpty() || key.isEmpty()) { done.on(false, "Set your Zotero user ID and key in settings"); return; }
        new Thread(new Runnable() { public void run() {
            try {
                JSONObject it = new JSONObject();
                it.put("itemType", "preprint"); it.put("title", p.title); it.put("abstractNote", p.summary); it.put("url", p.url);
                it.put("repository", "arXiv");
                String aid = p.id == null ? "" : p.id.replaceAll(".*/abs/", "");
                if (!aid.isEmpty()) it.put("archiveID", "arXiv:" + aid);
                it.put("extra", "Clipped from TN-HUD's lock screen: “" + phrase + "”");
                JSONArray cr = new JSONArray();
                for (String a : p.authors) {
                    JSONObject o = new JSONObject(); o.put("creatorType", "author");
                    int k = a.lastIndexOf(' ');
                    if (k > 0) { o.put("firstName", a.substring(0, k)); o.put("lastName", a.substring(k + 1)); } else o.put("name", a);
                    cr.put(o);
                }
                it.put("creators", cr);
                JSONArray tags = new JSONArray(); tags.put(new JSONObject().put("tag", "tn-hud")); it.put("tags", tags);
                if (!coll.isEmpty()) it.put("collections", new JSONArray().put(coll));
                java.net.HttpURLConnection h = (java.net.HttpURLConnection) new java.net.URL("https://api.zotero.org/users/" + user + "/items").openConnection();
                h.setRequestMethod("POST"); h.setDoOutput(true);
                h.setConnectTimeout(15000); h.setReadTimeout(20000);
                h.setRequestProperty("Zotero-API-Key", key); h.setRequestProperty("Zotero-API-Version", "3");
                h.setRequestProperty("Content-Type", "application/json");
                java.io.OutputStream out = h.getOutputStream();
                out.write(new JSONArray().put(it).toString().getBytes("UTF-8")); out.close();
                int code = h.getResponseCode();
                java.io.InputStream in = code < 400 ? h.getInputStream() : h.getErrorStream();
                StringBuilder b = new StringBuilder();
                if (in != null) { java.io.BufferedReader r = new java.io.BufferedReader(new java.io.InputStreamReader(in, "UTF-8")); String ln; while ((ln = r.readLine()) != null) b.append(ln); r.close(); }
                boolean ok = code == 200 && b.indexOf("\"successful\"") >= 0 && b.indexOf("\"successful\":{}") < 0;
                done.on(ok, ok ? "Clipped to Zotero" : "Zotero said " + code);
            } catch (Throwable t) { done.on(false, "Zotero unreachable"); }
        } }).start();
    }

    static final String ZOTERO_APP = "org.zotero.android";

    static boolean zoteroApp(Context c) {
        try { c.getPackageManager().getPackageInfo(ZOTERO_APP, 0); return true; } catch (Throwable e) { return false; }
    }

    /** the paper's arXiv page shared to the Zotero app, which saves it with its own translator (after unlocking) */
    static void clipToApp(final Context c, final Paper p) {
        UnlockAct.run(c, new Runnable() { public void run() {
            Intent i = new Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, p.url).putExtra(Intent.EXTRA_SUBJECT, p.title)
                    .setPackage(ZOTERO_APP).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            try { c.startActivity(i); } catch (Throwable e) { Metro.toast(c, "Zotero didn't take the link"); }
        } });
    }

    static String shortTitle(Paper p) { String t = p.title == null ? "" : p.title; return t.length() > 60 ? t.substring(0, 59) + "…" : t; }

    static String lower(String s) { return s.toLowerCase(Locale.ROOT); }
}
