package com.tokyonight.hud.live;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.Locale;

/**
 * Live Deutsche Bahn / regional rail departure board with delay causes and platform swaps
 * via keyless https://v6.db.transport.rest (defaults to Mannheim Hbf, EVA 8000244).
 */
final class DbRail {
    private DbRail() { }

    static final String DEFAULT_ID = "8000244";
    static final String DEFAULT_NAME = "Mannheim Hbf";
    static final String BASE = "https://v6.db.transport.rest";

    static String httpGet(String urlStr) {
        HttpURLConnection conn = null;
        try {
            conn = (HttpURLConnection) new URL(urlStr).openConnection();
            conn.setConnectTimeout(5000);
            conn.setReadTimeout(6000);
            conn.setRequestProperty("User-Agent", "TN-HUD-Android");
            conn.setRequestProperty("Accept", "application/json");
            if (conn.getResponseCode() != 200) return null;
            BufferedReader r = new BufferedReader(new InputStreamReader(conn.getInputStream(), "UTF-8"));
            StringBuilder sb = new StringBuilder();
            for (String l; (l = r.readLine()) != null; ) sb.append(l);
            r.close();
            return sb.toString();
        } catch (Throwable t) {
            return null;
        } finally {
            if (conn != null) conn.disconnect();
        }
    }

    /** resolves a station name to {id, name}, defaulting to Mannheim Hbf */
    static String[] resolveStop(String query) {
        if (query == null || query.trim().isEmpty()) return new String[]{DEFAULT_ID, DEFAULT_NAME};
        String raw = httpGet(BASE + "/locations?query=" + Integrations.urlEnc(query.trim()) + "&results=1&poi=false&addresses=false");
        if (raw == null) return new String[]{DEFAULT_ID, DEFAULT_NAME};
        try {
            JSONArray arr = new JSONArray(raw);
            if (arr.length() > 0) {
                JSONObject o = arr.getJSONObject(0);
                String id = o.optString("id", ""), nm = o.optString("name", query.trim());
                if (!id.isEmpty()) return new String[]{id, nm};
            }
        } catch (Throwable ignored) { }
        return null;
    }

    /** formats ISO-8601 time "2026-12-14T12:34:00+01:00" to "12:34" (pure Java, testable) */
    static String hhmm(String iso) {
        if (iso == null) return "--:--";
        int t = iso.indexOf('T');
        return t >= 0 && iso.length() >= t + 6 ? iso.substring(t + 1, t + 6) : "--:--";
    }

    /** formats delay seconds + platform swap cleanly (pure Java, testable) */
    static String statusTag(int delaySec, String plat, String plannedPlat) {
        StringBuilder b = new StringBuilder();
        if (delaySec >= 60) b.append('+').append(delaySec / 60).append('m');
        else if (delaySec <= -60) b.append(delaySec / 60).append('m');
        else b.append("OK");
        if (plat != null && !plat.isEmpty()) {
            if (plannedPlat != null && !plannedPlat.isEmpty() && !plat.equals(plannedPlat)) {
                b.append(" PL ").append(plannedPlat).append("->").append(plat).append('!');
            } else {
                b.append(" PL ").append(plat);
            }
        }
        return b.toString();
    }

    /** blocking lookup: next departures at station with delay reasons and platform swaps */
    static String departures(String stationQuery) {
        String[] stop = resolveStop(stationQuery);
        if (stop == null) return "Station not found: " + stationQuery;
        String raw = httpGet(BASE + "/stops/" + stop[0] + "/departures?duration=90&results=8&remarks=true");
        if (raw == null) return "DB rail unreachable (offline or timeout).";
        try {
            JSONObject root = new JSONObject(raw);
            JSONArray deps = root.optJSONArray("departures");
            if (deps == null || deps.length() == 0) return stop[1] + ": no departures in next 90m.";
            StringBuilder out = new StringBuilder();
            out.append("DB LIVE \u00b7 ").append(stop[1].toUpperCase(Locale.getDefault())).append('\n');
            int shown = 0;
            for (int i = 0; i < deps.length() && shown < 7; i++) {
                JSONObject d = deps.optJSONObject(i);
                if (d == null) continue;
                JSONObject line = d.optJSONObject("line");
                String ln = line != null ? line.optString("name", "?") : "?";
                String dir = d.optString("direction", "");
                if (dir.length() > 22) dir = dir.substring(0, 21) + "\u2026";
                String when = hhmm(d.optString("when", d.optString("plannedWhen", "")));
                int delay = d.isNull("delay") ? 0 : d.optInt("delay", 0);
                boolean cancelled = d.optBoolean("cancelled", false);
                String plat = d.optString("platform", ""), pPlat = d.optString("plannedPlatform", "");
                String tag = cancelled ? "CANCELLED" : statusTag(delay, plat, pPlat);
                out.append(when).append("  ").append(String.format(Locale.US, "%-8s", ln)).append(' ').append(tag).append("  ").append(dir).append('\n');
                JSONArray rems = d.optJSONArray("remarks");
                if (rems != null) {
                    for (int r = 0; r < rems.length(); r++) {
                        JSONObject rm = rems.optJSONObject(r);
                        if (rm == null) continue;
                        String type = rm.optString("type", "");
                        if (!"warning".equals(type) && !"status".equals(type)) continue;
                        String txt = rm.optString("summary", rm.optString("text", "")).replace('\n', ' ').trim();
                        if (!txt.isEmpty()) {
                            if (txt.length() > 64) txt = txt.substring(0, 63) + "\u2026";
                            out.append("   \u21b3 ").append(txt).append('\n');
                            break;
                        }
                    }
                }
                shown++;
            }
            return out.toString().trim();
        } catch (Throwable t) {
            return "DB rail parse error.";
        }
    }

    /** blocking enrichment for TrackLink: checks if a train number (e.g. "ICE 71") is departing Mannheim Hbf soon */
    static String trainStatus(String trainCode) {
        if (trainCode == null || trainCode.trim().isEmpty()) return null;
        String needle = trainCode.replaceAll("\\s+", "").toUpperCase(Locale.US);
        String raw = httpGet(BASE + "/stops/" + DEFAULT_ID + "/departures?duration=180&results=30&remarks=true");
        if (raw == null) return null;
        try {
            JSONArray deps = new JSONObject(raw).optJSONArray("departures");
            if (deps == null) return null;
            for (int i = 0; i < deps.length(); i++) {
                JSONObject d = deps.optJSONObject(i);
                if (d == null) continue;
                JSONObject line = d.optJSONObject("line");
                String ln = line != null ? line.optString("name", "") : "";
                if (!ln.replaceAll("\\s+", "").toUpperCase(Locale.US).equals(needle)) continue;
                String when = hhmm(d.optString("when", d.optString("plannedWhen", "")));
                int delay = d.isNull("delay") ? 0 : d.optInt("delay", 0);
                boolean cancelled = d.optBoolean("cancelled", false);
                String tag = cancelled ? "CANCELLED" : statusTag(delay, d.optString("platform", ""), d.optString("plannedPlatform", ""));
                return ln + " · " + when + " · " + tag;
            }
        } catch (Throwable ignored) { }
        return null;
    }
}
