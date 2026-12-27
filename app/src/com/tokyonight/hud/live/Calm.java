package com.tokyonight.hud.live;

import java.util.Arrays;
import java.util.HashSet;

/**
 * How TN-HUD says things: in plain words, without capitals throughout, breadcrumb slashes, brackets or marks. The screens were
 * written with labels in capitals; every text helper passes them through say(). What people and apps wrote is left alone (it has
 * small letters, or is a single short word). Pure (CalmTest).
 */
final class Calm {
    private Calm() { }

    /** words that stay in capitals */
    private static final HashSet<String> KEEP = new HashSet<String>(Arrays.asList(("AI AM API AQI BGG BPM CO CPU DB DHL DNS DOF DST EQ EV EXIF FYI GB GPS GPU GPX GTFS HDR HR HUD ID IP IQR ISO ISS KB LED LTE MAC MB ML ND NFC NFT NOVA NPF OCR OK OSM OTP PC PDF PM PMI PR QR RAG RAM RAW RGB RMS RSS RTT SIM SMS SSID TN "
            + "TV UI URL USB UTC UV VAT VIP VO VPN WPA XP XT").split(" ")));
    /** names and dates: a capital in front; the short forms of the message apps in full */
    private static final java.util.HashMap<String, String> NAME = new java.util.HashMap<String, String>();
    static {
        for (String w : ("GHOST GEMMA OBSIDIAN SHIZUKU TERMUX SAMSUNG STEAM WHATSAPP TELEGRAM SIGNAL GMAIL GOOGLE GEMINI CLAUDE OPENSTREETMAP SPOTIFY PAYPAL REVOLUT FUJI NORWAY GERMAN ENGLISH FRENCH SPANISH NORWEGIAN BLUETOOTH WI-FI "
                + "MON TUE WED THU FRI SAT SUN MONDAY TUESDAY WEDNESDAY THURSDAY FRIDAY SATURDAY SUNDAY JAN FEB MAR APR JUN JUL AUG SEP SEPT OCT NOV DEC JANUARY FEBRUARY APRIL JUNE JULY AUGUST SEPTEMBER OCTOBER NOVEMBER DECEMBER").split(" ")) NAME.put(w, w.charAt(0) + w.substring(1).toLowerCase(java.util.Locale.ROOT));
        NAME.put("WA", "WhatsApp");
        NAME.put("TG", "Telegram");
        NAME.put("MSG", "Messages");
        NAME.put("NOTIF", "Notification");
        NAME.put("PERMS", "Permissions");
        NAME.put("HZ", "Hz");
        NAME.put("KHZ", "kHz");
        NAME.put("MW", "mW");
        NAME.put("MAH", "mAh");
        NAME.put("KWH", "kWh");
        NAME.put("AVG", "average");
        NAME.put("PRIV", "privacy");
    }
    private static final String MARKS = "\u25a0\u25a1\u25a2\u25a3\u25aa\u25ab\u25ae\u25b2\u25b4\u25b6\u25b8\u25ba\u25bc\u25be\u25c0\u25c2\u25c4\u25cb\u25cf\u25c6\u25c7\u2605\u2606\u2715\u2713\u270e\u25b7\u25c9\u25ce\u258c\u2039\u203a";

    /** s as TN-HUD says it */
    static String say(String s) {
        if (s == null || s.isEmpty()) return s;
        String t = bare(s); if (t.isEmpty()) return s.trim().length() <= 2 ? s : t;
        if (!shouts(t)) return t;
        StringBuilder b = new StringBuilder(t.length()); int i = 0, n = t.length();
        while (i < n) {
            char c = t.charAt(i); if (!Character.isLetterOrDigit(c)) { b.append(c); i++; continue; }
            int j = i; while (j < n && (Character.isLetterOrDigit(t.charAt(j)) || (t.charAt(j) == '-' || t.charAt(j) == '\'') && j + 1 < n && Character.isLetterOrDigit(t.charAt(j + 1)))) j++;
            String w = t.substring(i, j); b.append(w.length() == 1 && b.length() > 0 && ("A".equals(w) || "HSM".contains(w) && after(b)) ? w.toLowerCase(java.util.Locale.ROOT) : word(w)); i = j;
        }
        for (int k = 0; k < b.length(); k++) { char c = b.charAt(k); if (Character.isDigit(c)) break; if (Character.isLetter(c)) { b.setCharAt(k, Character.toUpperCase(c)); break; } }
        return b.toString();
    }

    /** a figure stands in front: the letter is its unit */
    private static boolean after(StringBuilder b) { int k = b.length() - 1; while (k >= 0 && b.charAt(k) == ' ') k--; return k >= 0 && Character.isDigit(b.charAt(k)); }

    /** nothing but capitals, and more than one short word of them */
    static boolean shouts(String t) {
        int up = 0;
        for (int i = 0; i < t.length(); i++) { char c = t.charAt(i); if (Character.isLowerCase(c)) return false; if (Character.isUpperCase(c)) up++; }
        return up >= 2;
    }

    private static String word(String w) {
        if (KEEP.contains(w) || w.length() == 1) return w; String nm = NAME.get(w); if (nm != null) return nm;
        if (w.indexOf('-') > 0) { StringBuilder b = new StringBuilder(); for (String p : w.split("-")) b.append(b.length() == 0 ? "" : "-").append(word(p)); return b.toString(); }
        boolean digits = false, first = Character.isDigit(w.charAt(0)); for (int i = 0; i < w.length(); i++) digits |= Character.isDigit(w.charAt(i));
        if (digits && !first || w.matches("[2-6]G")) return w;      // X-T50, 5G
        return w.toLowerCase(java.util.Locale.ROOT);
    }

    /** without the slashes, the marks round it and the brackets */
    private static String bare(String s) {
        String t = s; int crumb = t.lastIndexOf("// "); if (crumb >= 0) t = t.substring(crumb + 3);
        int a = 0, b = t.length();
        while (a < b && (MARKS.indexOf(t.charAt(a)) >= 0 || t.charAt(a) == ' ')) a++;
        while (b > a && (MARKS.indexOf(t.charAt(b - 1)) >= 0 || t.charAt(b - 1) == ' ' && b < t.length())) b--;
        if (a > 0 || b < t.length()) t = t.substring(a, b);
        if (t.length() > 2 && t.charAt(0) == '[' && t.indexOf(']') == t.length() - 1) t = t.substring(1, t.length() - 1).trim();
        return t;
    }
}
