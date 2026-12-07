package com.tokyonight.hud.live;

import android.content.Context;
import android.content.SharedPreferences;

import java.io.File;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.Comparator;
import java.util.Locale;

/**
 * Backlog roulette (RouletteAct): your Steam library and tonight's free time give one game to play.
 *
 *   access     a Steam Web API key (steamcommunity.com/dev/apikey) and your SteamID64 or profile name (prefs stKey,
 *              stId); the library and, for the picks, your achievements come from Steam's Web API. Optional: a Twitch
 *              application's client id and secret (prefs igId, igSecret) for IGDB's time to beat ("normally"), asked
 *              by Steam app id only. HowLongToBeat has no API.
 *   tonight    from now (18:00 at the earliest) to your usual bedtime (Learn.sleep, else 23:00), less the calendar's
 *              busy times.
 *   the pick   a game you can finish tonight (its time to beat, less what you played, within tonight's time and a
 *              quarter) first; then one you are in the middle of (played in the last 90 days); then the untouched
 *              backlog, short games before long, shorter evenings favouring what you are already in. The wheel
 *              draws from the top ten, weighted by that.
 */
final class Steam {
    private Steam() { }

    static final class Game {
        long appid; String name = "";
        int playMin, ttbMin = 0, ach = -1;       // ttb 0 unknown, ach -1 unknown
        long last;                               // seconds
    }

    static SharedPreferences sp(Context c) { return Prefs.of(c); }

    static File file(Context c) { return new File(c.getFilesDir(), "steam.tsv"); }

    // ---------------------------------------------------------------- tonight
    /** free minutes from now to bedtime, outside busy times; busy is sorted {start, end} */
    static int freeMinutes(long now, long bed, ArrayList<long[]> busy) {
        Calendar k = Calendar.getInstance(); k.setTimeInMillis(now);
        Calendar six = (Calendar) k.clone(); six.set(Calendar.HOUR_OF_DAY, 18); six.set(Calendar.MINUTE, 0); six.set(Calendar.SECOND, 0);
        long from = Math.max(now, six.getTimeInMillis() > bed ? now : six.getTimeInMillis());
        if (bed <= from) return 0;
        long free = bed - from;
        for (long[] b : busy) {
            long a = Math.max(b[0], from), e = Math.min(b[1], bed);
            if (e > a) free -= e - a;
        }
        return (int) Math.max(0, free / 60000L);
    }

    static long bedtime(Context c, long now) {
        int[] sl = Learn.sleep(c, now);
        int bed = sl != null ? sl[0] : 23 * 60;
        Calendar k = Calendar.getInstance(); k.setTimeInMillis(now);
        k.set(Calendar.HOUR_OF_DAY, 0); k.set(Calendar.MINUTE, 0); k.set(Calendar.SECOND, 0); k.set(Calendar.MILLISECOND, 0);
        long t = k.getTimeInMillis() + bed * 60000L;
        if (bed < 12 * 60) t += 86400000L;                                 // after midnight
        return t;
    }

    // ---------------------------------------------------------------- scoring
    static double score(Game g, int free, long nowSec) {
        int rem = g.ttbMin > 0 ? g.ttbMin - g.playMin : -1;
        boolean recent = g.last > 0 && nowSec - g.last < 90 * 86400L;
        if (g.ttbMin > 0 && g.playMin > g.ttbMin * 1.2) return 0.2;       // done, most likely
        if (rem > 0 && rem <= free * 1.25 && g.playMin >= 30) return 5 + g.playMin / (double) g.ttbMin;
        if (recent && g.playMin >= 60) return 3 + (free < 60 ? 1 : 0) + Math.max(0, 1 - (nowSec - g.last) / (90 * 86400.0));
        if (g.playMin < 30) {
            double s = g.ttbMin > 0 ? 2.5 - Math.min(2, g.ttbMin / 600.0) : 1.5;
            return free < 60 ? s / 2 : s;
        }
        return 1;                                                          // started long ago, left
    }

    static String why(Game g, int free, long nowSec) {
        int rem = g.ttbMin > 0 ? g.ttbMin - g.playMin : -1;
        if (rem > 0 && rem <= free * 1.25 && g.playMin >= 30) return "FINISH IT TONIGHT · ABOUT " + hours(rem) + " LEFT";
        if (g.last > 0 && nowSec - g.last < 90 * 86400L && g.playMin >= 60) return "YOU'RE IN THE MIDDLE OF IT · " + hours(g.playMin) + " IN";
        if (g.playMin < 30) return "NEVER REALLY STARTED" + (g.ttbMin > 0 ? " · " + hours(g.ttbMin) + " TO BEAT" : "");
        return "LEFT " + (g.last > 0 ? new java.text.SimpleDateFormat("MMM yyyy", Locale.UK).format(new java.util.Date(g.last * 1000)).toUpperCase(Locale.UK) : "LONG AGO") + " · " + hours(g.playMin) + " IN";
    }

    static String hours(int min) { return min < 60 ? min + " MIN" : min < 600 ? String.format(Locale.ROOT, "%.1f H", min / 60.0).replace(".0 ", " ") : (min / 60) + " H"; }

    static ArrayList<Game> ranked(ArrayList<Game> G, final int free, final long nowSec) {
        ArrayList<Game> out = new ArrayList<Game>(G);
        Collections.sort(out, new Comparator<Game>() { public int compare(Game a, Game b) { return Double.compare(score(b, free, nowSec), score(a, free, nowSec)); } });
        return out;
    }

    /** a weighted draw among the top ten */
    static Game spin(ArrayList<Game> ranked, int free, long nowSec, java.util.Random r) {
        if (ranked.isEmpty()) return null;
        int n = Math.min(10, ranked.size());
        double sum = 0;
        for (int i = 0; i < n; i++) sum += score(ranked.get(i), free, nowSec);
        double x = r.nextDouble() * sum;
        for (int i = 0; i < n; i++) { x -= score(ranked.get(i), free, nowSec); if (x <= 0) return ranked.get(i); }
        return ranked.get(0);
    }

    // ---------------------------------------------------------------- parsing
    static ArrayList<Game> owned(String json) throws Exception {
        ArrayList<Game> out = new ArrayList<Game>();
        org.json.JSONArray a = new org.json.JSONObject(json).getJSONObject("response").optJSONArray("games");
        if (a == null) return out;
        for (int i = 0; i < a.length(); i++) {
            org.json.JSONObject j = a.getJSONObject(i);
            Game g = new Game();
            g.appid = j.getLong("appid"); g.name = j.optString("name", "App " + g.appid);
            g.playMin = j.optInt("playtime_forever"); g.last = j.optLong("rtime_last_played");
            out.add(g);
        }
        return out;
    }

    static int achieved(String json) throws Exception {
        org.json.JSONArray a = new org.json.JSONObject(json).getJSONObject("playerstats").optJSONArray("achievements");
        if (a == null || a.length() == 0) return -1;
        int n = 0;
        for (int i = 0; i < a.length(); i++) if (a.getJSONObject(i).optInt("achieved") == 1) n++;
        return Math.round(100f * n / a.length());
    }

    // ---------------------------------------------------------------- storage
    static ArrayList<Game> load(Context c) {
        ArrayList<Game> out = new ArrayList<Game>();
        File f = file(c);
        if (!f.exists()) return out;
        try {
            for (String ln : new String(Quadrate.read(f), "UTF-8").split("\n")) {
                String[] x = ln.split("\t", -1);
                if (x.length < 6) continue;
                Game g = new Game();
                g.appid = Long.parseLong(x[0]); g.name = x[1]; g.playMin = Integer.parseInt(x[2]); g.last = Long.parseLong(x[3]); g.ttbMin = Integer.parseInt(x[4]); g.ach = Integer.parseInt(x[5]);
                out.add(g);
            }
        } catch (Throwable ignored) { }
        return out;
    }

    static void save(Context c, ArrayList<Game> G) throws Exception {
        StringBuilder b = new StringBuilder();
        for (Game g : G) b.append(g.appid).append('\t').append(g.name.replace('\t', ' ')).append('\t').append(g.playMin).append('\t').append(g.last).append('\t').append(g.ttbMin).append('\t').append(g.ach).append('\n');
        java.io.FileOutputStream o = new java.io.FileOutputStream(file(c)); o.write(b.toString().getBytes("UTF-8")); o.close();
    }

    // ---------------------------------------------------------------- fetching (worker thread)
    static String steamId(Context c, String key) throws Exception {
        String id = sp(c).getString("stId", "").trim();
        id = id.replaceAll("^https?://steamcommunity\\.com/(id|profiles)/", "").replaceAll("/.*$", "");
        if (id.matches("\\d{17}")) return id;
        org.json.JSONObject r = new org.json.JSONObject(Sky.get("https://api.steampowered.com/ISteamUser/ResolveVanityURL/v1/?key=" + key + "&vanityurl=" + java.net.URLEncoder.encode(id, "UTF-8"))).getJSONObject("response");
        if (r.optInt("success") != 1) throw new IllegalStateException("No Steam profile called " + id);
        String sid = r.getString("steamid");
        sp(c).edit().putString("stId", sid).apply();
        return sid;
    }

    static int refresh(Context c) throws Exception {
        String key = sp(c).getString("stKey", "").trim();
        if (key.isEmpty()) throw new IllegalStateException("No Steam Web API key");
        String sid = steamId(c, key);
        ArrayList<Game> G = owned(Sky.get("https://api.steampowered.com/IPlayerService/GetOwnedGames/v1/?key=" + key + "&steamid=" + sid + "&include_appinfo=1&format=json"));
        if (G.isEmpty()) throw new IllegalStateException("Steam returned no games: is the profile's game details setting public?");
        java.util.HashMap<Long, Game> old = new java.util.HashMap<Long, Game>();
        for (Game g : load(c)) old.put(g.appid, g);
        for (Game g : G) { Game o = old.get(g.appid); if (o != null) { g.ttbMin = o.ttbMin; g.ach = o.ach; } }
        try { igdb(c, G); } catch (Throwable ignored) { }
        save(c, G);
        sp(c).edit().putLong("stAt", System.currentTimeMillis()).apply();
        return G.size();
    }

    /** achievements of one game, kept */
    static int achievements(Context c, Game g) {
        try {
            String key = sp(c).getString("stKey", ""), sid = sp(c).getString("stId", "");
            g.ach = achieved(Sky.get("https://api.steampowered.com/ISteamUserStats/GetPlayerAchievements/v1/?key=" + key + "&steamid=" + sid + "&appid=" + g.appid));
        } catch (Throwable e) { g.ach = -2; }                              // none, or private
        return g.ach;
    }

    static String post(String url, String body, String clientId, String token) throws Exception {
        java.net.HttpURLConnection h = (java.net.HttpURLConnection) new java.net.URL(url).openConnection();
        h.setRequestMethod("POST"); h.setDoOutput(true); h.setConnectTimeout(15000); h.setReadTimeout(30000);
        if (clientId != null) h.setRequestProperty("Client-ID", clientId);
        if (token != null) h.setRequestProperty("Authorization", "Bearer " + token);
        h.setRequestProperty("Accept", "application/json");
        h.getOutputStream().write(body.getBytes("UTF-8"));
        return Sky.read(h);
    }

    /** IGDB's time to beat for the games still unknown, when a Twitch application is set */
    static void igdb(Context c, ArrayList<Game> G) throws Exception {
        String id = sp(c).getString("igId", "").trim(), secret = sp(c).getString("igSecret", "").trim();
        if (id.isEmpty() || secret.isEmpty()) return;
        String token = new org.json.JSONObject(post("https://id.twitch.tv/oauth2/token?client_id=" + id + "&client_secret=" + secret + "&grant_type=client_credentials", "", null, null)).getString("access_token");
        ArrayList<Game> todo = new ArrayList<Game>();
        for (Game g : G) if (g.ttbMin == 0) todo.add(g);
        for (int i = 0; i < todo.size(); i += 200) {
            StringBuilder uids = new StringBuilder();
            java.util.HashMap<String, Game> byUid = new java.util.HashMap<String, Game>();
            for (int j = i; j < Math.min(todo.size(), i + 200); j++) { if (uids.length() > 0) uids.append(','); uids.append('"').append(todo.get(j).appid).append('"'); byUid.put(String.valueOf(todo.get(j).appid), todo.get(j)); }
            org.json.JSONArray ex = new org.json.JSONArray(post("https://api.igdb.com/v4/external_games", "fields game,uid; where uid = (" + uids + ") & external_game_source = 1; limit 500;", id, token));
            java.util.HashMap<Long, Game> byGame = new java.util.HashMap<Long, Game>();
            StringBuilder gids = new StringBuilder();
            for (int k = 0; k < ex.length(); k++) {
                org.json.JSONObject e = ex.getJSONObject(k);
                Game g = byUid.get(e.optString("uid"));
                if (g == null || !e.has("game")) continue;
                byGame.put(e.getLong("game"), g);
                if (gids.length() > 0) gids.append(','); gids.append(e.getLong("game"));
            }
            if (gids.length() == 0) continue;
            Thread.sleep(300);
            org.json.JSONArray tt = new org.json.JSONArray(post("https://api.igdb.com/v4/game_time_to_beats", "fields game_id,normally,hastily; where game_id = (" + gids + "); limit 500;", id, token));
            for (int k = 0; k < tt.length(); k++) {
                org.json.JSONObject t = tt.getJSONObject(k);
                Game g = byGame.get(t.optLong("game_id"));
                long s = t.optLong("normally", t.optLong("hastily", 0));
                if (g != null && s > 0) g.ttbMin = (int) (s / 60);
            }
            Thread.sleep(300);
        }
        for (Game g : todo) if (g.ttbMin == 0) g.ttbMin = -1;              // asked, unknown: not asked again
    }
}
