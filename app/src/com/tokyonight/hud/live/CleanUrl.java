package com.tokyonight.hud.live;

import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Strips tracking query parameters (utm_*, fbclid, gclid, igshid, si, ref, mc_cid, mc_eid, Amazon pd_rd/pf_rd/tag/dib)
 * from URLs before copying or saving to Read Later. Pure Java, unit-tested in HouseTest.
 */
final class CleanUrl {
    private CleanUrl() { }

    static final Pattern URL = Pattern.compile("https?://[^\\s<>\"'\\)]+", Pattern.CASE_INSENSITIVE);

    static boolean isTracker(String key) {
        if (key == null) return false;
        String k = key.toLowerCase(Locale.ROOT);
        return k.startsWith("utm_") || k.startsWith("pd_rd_") || k.startsWith("pf_rd_") || k.startsWith("ref_")
                || k.equals("fbclid") || k.equals("gclid") || k.equals("dclid") || k.equals("msclkid")
                || k.equals("igshid") || k.equals("si") || k.equals("ref") || k.equals("spm")
                || k.equals("mc_cid") || k.equals("mc_eid") || k.equals("tag") || k.equals("psc")
                || k.equals("dib") || k.equals("dib_tag") || k.equals("qid") || k.equals("sr")
                || k.equals("s") || k.equals("t") && false;
    }

    static String cleanOne(String url) {
        if (url == null || url.isEmpty()) return "";
        String frag = "";
        int hi = url.indexOf('#');
        if (hi >= 0) { frag = url.substring(hi); url = url.substring(0, hi); }
        // Amazon /ref=... path tail
        url = url.replaceFirst("/ref=[^/?]+", "");
        int qi = url.indexOf('?');
        if (qi < 0) return url + frag;
        String base = url.substring(0, qi), qs = url.substring(qi + 1);
        StringBuilder kept = new StringBuilder();
        for (String pair : qs.split("&")) {
            if (pair.isEmpty()) continue;
            int eq = pair.indexOf('=');
            String k = eq >= 0 ? pair.substring(0, eq) : pair;
            if (isTracker(k)) continue;
            if (kept.length() > 0) kept.append('&');
            kept.append(pair);
        }
        return kept.length() == 0 ? base + frag : base + "?" + kept + frag;
    }

    /** extracts the first URL from shared text and cleans it, or returns trimmed text if no URL is present */
    static String extractAndClean(String text) {
        if (text == null) return "";
        Matcher m = URL.matcher(text);
        if (m.find()) return cleanOne(m.group());
        return text.trim();
    }
}
