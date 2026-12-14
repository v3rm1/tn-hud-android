package com.tokyonight.hud.live;

import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Smart Gmail / Drive / Calendar link extractor for notification cards: detects Google Drive/Docs/Sheets/Slides
 * links and online meeting URLs (Meet/Teams/Zoom/Jitsi) so MetroShade can offer 1-tap OPEN DOC / JOIN chips.
 */
final class LinkExtract {
    private LinkExtract() { }

    static final Pattern DOC_URL = Pattern.compile("https?://(?:docs|drive|sheets|slides)\\.google\\.com/[^\\s<>\"')\\]]+", Pattern.CASE_INSENSITIVE);
    static final Pattern MEET_URL = Pattern.compile("https?://(?:meet\\.google\\.com|teams\\.microsoft\\.com/l/meetup-join|[^\\s/]+\\.zoom\\.us/j|meet\\.jit\\.si)/[^\\s<>\"')\\]]+", Pattern.CASE_INSENSITIVE);
    static final Pattern MAGIC_URL = Pattern.compile("https?://[^\\s<>\"')\\]]*(?:magic|signin|sign-in|login|auth|verify|confirm|sso|token=)[^\\s<>\"')\\]]*", Pattern.CASE_INSENSITIVE);

    /** returns {label, url} if a Google Doc/Drive, meeting, or magic sign-in link is present, else null */
    static String[] find(String title, String text) {
        String s = (title == null ? "" : title) + " " + (text == null ? "" : text);
        Matcher mm = MEET_URL.matcher(s);
        if (mm.find()) return new String[]{"JOIN", trimUrl(mm.group())};
        Matcher dm = DOC_URL.matcher(s);
        if (dm.find()) {
            String u = trimUrl(dm.group());
            String low = u.toLowerCase(Locale.ROOT);
            String lbl = low.contains("sheets.google.com") || low.contains("/spreadsheets/") ? "OPEN SHEET"
                    : low.contains("slides.google.com") || low.contains("/presentation/") ? "OPEN SLIDES"
                    : "OPEN DOC";
            return new String[]{lbl, u};
        }
        Matcher mg = MAGIC_URL.matcher(s);
        if (mg.find()) return new String[]{"SIGN IN", trimUrl(mg.group())};
        return null;
    }

    private static String trimUrl(String u) {
        while (u.length() > 8 && ".,;:!?)".indexOf(u.charAt(u.length() - 1)) >= 0) u = u.substring(0, u.length() - 1);
        return u;
    }
}
