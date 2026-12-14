package com.tokyonight.hud.live;

import android.content.Context;
import android.text.InputType;

import java.util.Locale;

/**
 * Smart keyboard helpers for TnKeyboard:
 *   1. Context-aware URL & email domain strip chips.
 *   2. Automatic EN / DE / PL suggestion language switching after 2 consecutive words
 *      belonging exclusively to another bundled FrequencyWords dictionary.
 */
final class KbSmart {
    private KbSmart() { }

    static final String[] LANG_CODE = {"EN", "DE", "PL"};

    /** returns domain/scheme chips for email or URI fields, else null */
    static String[] domainChips(int inputType) {
        int cls = inputType & InputType.TYPE_MASK_CLASS;
        if (cls != InputType.TYPE_CLASS_TEXT) return null;
        int var = inputType & InputType.TYPE_MASK_VARIATION;
        if (var == InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS || var == InputType.TYPE_TEXT_VARIATION_WEB_EMAIL_ADDRESS) {
            return new String[]{"@gmail.com", ".com", ".de", ".org"};
        }
        if (var == InputType.TYPE_TEXT_VARIATION_URI) {
            return new String[]{"https://", ".com", ".de", ".org", "/"};
        }
        return null;
    }

    /** extracts the last two alphabetic words (>=3 chars) before trailing whitespace, or null */
    static String[] lastTwoWords(String line) {
        if (line == null || !line.endsWith(" ")) return null;
        String t = line.trim();
        if (t.isEmpty()) return null;
        String[] parts = t.split("\\s+");
        if (parts.length < 2) return null;
        String a = cleanWord(parts[parts.length - 2]), b = cleanWord(parts[parts.length - 1]);
        if (a.length() < 3 || b.length() < 3) return null;
        return new String[]{a, b};
    }

    private static String cleanWord(String s) {
        if (s == null) return "";
        return s.replaceAll("^[^\\p{L}]+|[^\\p{L}]+$", "").toLowerCase(Locale.ROOT);
    }

    /** returns target lang (0=EN, 1=DE, 2=PL) if both trailing words are exclusively in another language, else -1 */
    static int detectSwitch(Context c, String line, int curLang) {
        String[] pair = lastTwoWords(line);
        if (pair == null) return -1;
        Dict cur = Dict.of(c, curLang);
        if (cur.has(pair[0]) || cur.has(pair[1])) return -1;
        for (int k = 1; k <= 2; k++) {
            int cand = (curLang + k) % 3;
            Dict d = Dict.of(c, cand);
            if (d.has(pair[0]) && d.has(pair[1])) return cand;
        }
        return -1;
    }
}
