package com.tokyonight.hud.live;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.Iterator;
import java.util.Locale;

/**
 * Keyless lexical lookups for the terminal dock (and pipe chains):
 *   syn <word>   Datamuse synonyms (api.datamuse.com)
 *   etym <word>  Wiktionary etymology paragraph (en.wiktionary.org)
 */
final class WordLookup {
    private WordLookup() { }

    /** blocking synonym lookup via keyless Datamuse API */
    static String synonyms(String word) {
        if (word == null || word.trim().isEmpty()) return "Usage: syn <word>";
        String w = word.trim().toLowerCase(Locale.ROOT);
        String raw = DbRail.httpGet("https://api.datamuse.com/words?rel_syn=" + Integrations.urlEnc(w) + "&max=14");
        if (raw == null) return "Datamuse unreachable (offline or timeout).";
        try {
            JSONArray arr = new JSONArray(raw);
            if (arr.length() == 0) return "No synonyms found for: " + w;
            StringBuilder b = new StringBuilder("SYN " + w.toUpperCase(Locale.ROOT) + ": ");
            for (int i = 0; i < arr.length(); i++) {
                String sw = arr.getJSONObject(i).optString("word", "");
                if (sw.isEmpty()) continue;
                if (i > 0) b.append(", ");
                b.append(sw);
            }
            return b.toString();
        } catch (Throwable t) {
            return "Synonym parse error.";
        }
    }

    /** extracts the concise Etymology paragraph from a plain-text Wiktionary article (pure Java, testable) */
    static String extractEtymology(String plainText) {
        if (plainText == null || plainText.isEmpty()) return null;
        String[] lines = plainText.split("\n");
        boolean inEtym = false;
        StringBuilder out = new StringBuilder();
        for (String ln : lines) {
            String t = ln.trim();
            if (!inEtym) {
                if (t.equalsIgnoreCase("Etymology") || t.equalsIgnoreCase("Etymology 1")) inEtym = true;
                continue;
            }
            if (t.isEmpty()) {
                if (out.length() > 0) break;
                continue;
            }
            if (t.equals("Pronunciation") || t.equals("Noun") || t.equals("Verb") || t.equals("Adjective") || t.equals("Adverb")) break;
            if (out.length() > 0) out.append(' ');
            out.append(t);
            if (out.length() >= 280) break;
        }
        String res = out.toString().trim();
        if (res.length() > 300) res = res.substring(0, 299) + "\u2026";
        return res.isEmpty() ? null : res;
    }

    /** blocking etymology lookup via keyless English Wiktionary API */
    static String etymology(String word) {
        if (word == null || word.trim().isEmpty()) return "Usage: etym <word>";
        String w = word.trim().toLowerCase(Locale.ROOT);
        String url = "https://en.wiktionary.org/w/api.php?action=query&titles=" + Integrations.urlEnc(w)
                + "&prop=extracts&explaintext=1&exsectionformat=plain&format=json";
        String raw = DbRail.httpGet(url);
        if (raw == null) return "Wiktionary unreachable (offline or timeout).";
        try {
            JSONObject pages = new JSONObject(raw).getJSONObject("query").getJSONObject("pages");
            Iterator<String> it = pages.keys();
            while (it.hasNext()) {
                JSONObject p = pages.getJSONObject(it.next());
                String ex = p.optString("extract", "");
                String et = extractEtymology(ex);
                if (et != null) return "ETYM " + w.toUpperCase(Locale.ROOT) + "\n" + et;
            }
            return "No etymology section found for: " + w;
        } catch (Throwable t) {
            return "Etymology parse error.";
        }
    }

    /** blocking 3-line Wikipedia concept summary via keyless REST API */
    static String wiki(String topic) {
        if (topic == null || topic.trim().isEmpty()) return "Usage: wiki <topic>";
        String slug = topic.trim().replace(' ', '_');
        String raw = DbRail.httpGet("https://en.wikipedia.org/api/rest_v1/page/summary/" + Integrations.urlEnc(slug));
        if (raw == null) return "Wikipedia unreachable or topic not found: " + topic;
        try {
            JSONObject o = new JSONObject(raw);
            String title = o.optString("title", topic.trim());
            String ex = o.optString("extract", "").replace('\n', ' ').trim();
            if (ex.isEmpty()) return "No summary for: " + topic;
            if (ex.length() > 340) ex = ex.substring(0, 339) + "\u2026";
            return "WIKI \u00b7 " + title.toUpperCase(Locale.getDefault()) + "\n" + ex;
        } catch (Throwable t) {
            return "Wikipedia parse error.";
        }
    }
}
