package com.tokyonight.hud.live;

import android.content.Context;
import android.content.SharedPreferences;

import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Game night (GameNightAct): your BoardGameGeek collection (the games you own, expansions left out) and which fit the
 * people and the time you have.
 *
 *   access     BGG's XML API has wanted an application token since autumn 2025: register an application on
 *              boardgamegeek.com/applications, then put your user name and its token in (prefs bggUser, bggToken).
 *              Only those two are sent, to BGG.
 *   data       the collection (players, playing time, your plays and rating), then the games themselves in twenties for
 *              the community's "best with" and "recommended with" counts and the weight; files/bgg.tsv, refreshed
 *              when you ask.
 *   fit        a game fits n players in t minutes when n is within its box's counts and its shortest time is within t;
 *              ranked by the community's best count, then recommended, then whether its longest time fits too, a
 *              game never played, and your rating.
 */
final class Bgg {
    private Bgg() { }

    static final class Game {
        String id = "", name = "", best = "", rec = "";
        int year, minP, maxP, minT, maxT, plays;
        double rating, weight;
    }

    static File file(Context c) { return new File(c.getFilesDir(), "bgg.tsv"); }

    static SharedPreferences sp(Context c) { return Prefs.of(c); }

    // ---------------------------------------------------------------- parsing (plain regex: the XML is BGG's fixed form)
    static final Pattern ITEM = Pattern.compile("(?s)<item\\s[^>]*objectid=\"(\\d+)\"[^>]*>(.*?)</item>");
    static final Pattern THING = Pattern.compile("(?s)<item\\s[^>]*id=\"(\\d+)\"[^>]*>(.*?)</item>");

    static String attr(String xml, String tag, String a) {
        Matcher m = Pattern.compile("<" + tag + "\\b[^>]*\\b" + a + "=\"([^\"]*)\"").matcher(xml);
        return m.find() ? unescape(m.group(1)) : "";
    }

    static String inner(String xml, String tag) {
        Matcher m = Pattern.compile("(?s)<" + tag + "\\b[^>]*>(.*?)</" + tag + ">").matcher(xml);
        return m.find() ? unescape(m.group(1).trim()) : "";
    }

    static String unescape(String s) {
        return s.replace("&amp;", "&").replace("&quot;", "\"").replace("&#039;", "'").replace("&#39;", "'").replace("&lt;", "<").replace("&gt;", ">").replace("&ndash;", "–").replace("&#8211;", "–");
    }

    static int num(String s) { try { return (int) Math.round(Double.parseDouble(s.trim())); } catch (Throwable e) { return 0; } }

    static double dbl(String s) { try { return Double.parseDouble(s.trim()); } catch (Throwable e) { return 0; } }

    static ArrayList<Game> collection(String xml) {
        ArrayList<Game> out = new ArrayList<Game>();
        Matcher m = ITEM.matcher(xml);
        while (m.find()) {
            String b = m.group(2);
            Game g = new Game();
            g.id = m.group(1);
            g.name = inner(b, "name");
            g.year = num(inner(b, "yearpublished"));
            g.minP = num(attr(b, "stats", "minplayers")); g.maxP = num(attr(b, "stats", "maxplayers"));
            g.minT = num(attr(b, "stats", "minplaytime")); g.maxT = num(attr(b, "stats", "maxplaytime"));
            int pt = num(attr(b, "stats", "playingtime"));
            if (g.minT == 0) g.minT = pt; if (g.maxT == 0) g.maxT = Math.max(pt, g.minT);
            g.plays = num(inner(b, "numplays"));
            g.rating = dbl(attr(b, "rating", "value"));                     // "N/A" when unrated: 0
            if (!g.name.isEmpty()) out.add(g);
        }
        return out;
    }

    /** "best with" and "recommended with" counts and the weight of things, into the games by id */
    static void things(String xml, java.util.Map<String, Game> by) {
        Matcher m = THING.matcher(xml);
        while (m.find()) {
            Game g = by.get(m.group(1));
            if (g == null) continue;
            String b = m.group(2);
            Matcher r = Pattern.compile("<result\\s+name=\"(bestwith|recommmendedwith|recommendedwith)\"\\s+value=\"([^\"]*)\"").matcher(b);
            while (r.find()) {
                String counts = counts(unescape(r.group(2)));
                if (r.group(1).equals("bestwith")) g.best = counts; else g.rec = counts;
            }
            g.weight = dbl(attr(b, "averageweight", "value"));
        }
    }

    /** "Best with 3–4 players" -> "3-4"; "Recommended with 2, 4 players" -> "2,4"; "Best with 5+ players" -> "5-99" */
    static String counts(String s) {
        String t = s.replaceAll("(?i)^.*?with\\s+", "").replaceAll("(?i)\\s*players?.*$", "").replace('–', '-').replace("—", "-").replaceAll("\\s+", "");
        t = t.replaceAll("(\\d+)\\+", "$1-99");
        return t.matches("[0-9,\\-]+") ? t : "";
    }

    static boolean in(String counts, int n) {
        if (counts == null || counts.isEmpty()) return false;
        for (String part : counts.split(",")) {
            String[] r = part.split("-");
            try {
                int a = Integer.parseInt(r[0]), b = r.length > 1 ? Integer.parseInt(r[1]) : a;
                if (n >= a && n <= b) return true;
            } catch (NumberFormatException ignored) { }
        }
        return false;
    }

    // ---------------------------------------------------------------- fitting
    static double score(Game g, int n, int t) {
        if (g.minP > 0 && n < g.minP) return -1;
        if (g.maxP > 0 && n > g.maxP) return -1;
        if (g.minT > 0 && g.minT > t) return -1;
        double s = 0;
        if (in(g.best, n)) s += 3; else if (in(g.rec, n)) s += 1.5;
        if (g.maxT > 0 && g.maxT <= t) s += 1;
        if (g.plays == 0) s += 0.7;
        if (g.rating > 0) s += (g.rating - 5) / 5.0;
        return s;
    }

    static ArrayList<Game> fit(ArrayList<Game> all, final int n, final int t) {
        ArrayList<Game> out = new ArrayList<Game>();
        for (Game g : all) if (score(g, n, t) >= 0) out.add(g);
        Collections.sort(out, new Comparator<Game>() { public int compare(Game a, Game b) { return Double.compare(score(b, n, t), score(a, n, t)); } });
        return out;
    }

    // ---------------------------------------------------------------- storage and fetching
    static ArrayList<Game> load(Context c) {
        ArrayList<Game> out = new ArrayList<Game>();
        File f = file(c);
        if (!f.exists()) return out;
        try {
            for (String ln : new String(Quadrate.read(f), "UTF-8").split("\n")) {
                String[] x = ln.split("\t", -1);
                if (x.length < 12) continue;
                Game g = new Game();
                g.id = x[0]; g.name = x[1]; g.year = num(x[2]); g.minP = num(x[3]); g.maxP = num(x[4]); g.minT = num(x[5]); g.maxT = num(x[6]);
                g.plays = num(x[7]); g.rating = dbl(x[8]); g.best = x[9]; g.rec = x[10]; g.weight = dbl(x[11]);
                out.add(g);
            }
        } catch (Throwable ignored) { }
        return out;
    }

    static void save(Context c, ArrayList<Game> G) throws Exception {
        StringBuilder b = new StringBuilder();
        for (Game g : G) b.append(g.id).append('\t').append(g.name.replace('\t', ' ')).append('\t').append(g.year).append('\t').append(g.minP).append('\t').append(g.maxP)
                .append('\t').append(g.minT).append('\t').append(g.maxT).append('\t').append(g.plays).append('\t').append(g.rating).append('\t').append(g.best)
                .append('\t').append(g.rec).append('\t').append(g.weight).append('\n');
        java.io.FileOutputStream o = new java.io.FileOutputStream(file(c)); o.write(b.toString().getBytes("UTF-8")); o.close();
    }

    static String get(String url, String token) throws Exception {
        for (int i = 0; i < 8; i++) {
            java.net.HttpURLConnection h = (java.net.HttpURLConnection) new java.net.URL(url).openConnection();
            h.setRequestProperty("User-Agent", "tn-hud-android/1.0");
            h.setRequestProperty("Authorization", "Bearer " + token);
            h.setConnectTimeout(15000); h.setReadTimeout(60000);
            int code = h.getResponseCode();
            if (code == 202 || code == 429) { Thread.sleep(5000L * (i + 1)); continue; }   // queued, or too quick
            if (code == 401 || code == 403) throw new SecurityException("BGG refused the token");
            if (code != 200) throw new java.io.IOException("BGG " + code);
            return Sky.read(h);
        }
        throw new java.io.IOException("BGG kept the request queued");
    }

    /** the whole collection again (worker thread); the number of games */
    static int refresh(Context c) throws Exception {
        String user = sp(c).getString("bggUser", ""), token = sp(c).getString("bggToken", "");
        if (user.isEmpty() || token.isEmpty()) throw new IllegalStateException("No BGG user name or token");
        String xml = get("https://boardgamegeek.com/xmlapi2/collection?username=" + java.net.URLEncoder.encode(user, "UTF-8") + "&own=1&stats=1&excludesubtype=boardgameexpansion", token);
        ArrayList<Game> G = collection(xml);
        java.util.HashMap<String, Game> by = new java.util.HashMap<String, Game>();
        for (Game g : G) by.put(g.id, g);
        ArrayList<String> ids = new ArrayList<String>(by.keySet());
        for (int i = 0; i < ids.size(); i += 20) {
            StringBuilder q = new StringBuilder();
            for (int j = i; j < Math.min(ids.size(), i + 20); j++) { if (q.length() > 0) q.append(','); q.append(ids.get(j)); }
            Thread.sleep(2500);
            try { things(get("https://boardgamegeek.com/xmlapi2/thing?stats=1&id=" + q, token), by); } catch (SecurityException e) { throw e; } catch (Throwable ignored) { }
        }
        save(c, G);
        sp(c).edit().putLong("bggAt", System.currentTimeMillis()).apply();
        return G.size();
    }
}
