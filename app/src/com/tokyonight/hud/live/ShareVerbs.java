package com.tokyonight.hud.live;

import java.util.ArrayList;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * What can be done with a piece of text, from what is in it: a date or time (calendar), an amount to pay (bill), a request
 * (to-do), an address (navigate). Pure: the shared-text sheet of Ask and the Inbox cards show the matching one-tap verbs.
 */
final class ShareVerbs {
    private ShareVerbs() { }

    static final class Verb {
        final String id, label; final String arg;
        Verb(String id, String label, String arg) { this.id = id; this.label = label; this.arg = arg; }
    }

    private static final Pattern TIME = Pattern.compile("(?i)\\b(?:[01]?\\d|2[0-3])[:.][0-5]\\d\\b|\\b(?:1[0-2]|[1-9]) ?(?:am|pm)\\b|\\b(?:um|at) (?:[01]?\\d|2[0-3])(?: ?uhr)?\\b");
    private static final Pattern DAY = Pattern.compile("(?i)\\b(?:today|tomorrow|tonight|monday|tuesday|wednesday|thursday|friday|saturday|sunday|heute|morgen|montag|dienstag|mittwoch|donnerstag|freitag|samstag|sonntag|next week|nächste woche|jan(?:uary)?|feb(?:ruary)?|mar(?:ch)?|apr(?:il)?|may|jun(?:e)?|jul(?:y)?|aug(?:ust)?|sep(?:t|tember)?|oct(?:ober)?|nov(?:ember)?|dec(?:ember)?|januar|februar|märz|mai|juni|juli|oktober|dezember)\\b|\\b\\d{1,2}[./]\\d{1,2}(?:[./]\\d{2,4})?\\b");
    private static final Pattern MONEY = Pattern.compile("(?i)(?:[€£$] ?\\d[\\d.,]*|\\b\\d[\\d.,]* ?(?:€|eur|euro|euros|gbp|usd|£|\\$)\\b)");
    private static final Pattern DUE = Pattern.compile("(?i)\\b(?:due|pay|payment|invoice|rechnung|fällig|zahlen|überweis\\w*|iban|bill|reminder|mahnung)\\b");
    private static final Pattern ASK = Pattern.compile("(?i)\\b(?:please|pls|can you|could you|remember to|don't forget|dont forget|need to|have to|bitte|vergiss nicht|denk daran|kannst du|musst|müssen)\\b");
    private static final Pattern ADDR = Pattern.compile("\\b[A-ZÄÖÜ][\\p{L}.'-]+(?: [A-ZÄÖÜ]?[\\p{L}.'-]+)? ?(?:[Ss]tra(?:ß|ss)e|[Ss]tr\\.|[Ss]treet|[Rr]oad|[Aa]venue|[Ll]ane|[Pp]latz|[Ww]eg|[Aa]llee|[Gg]asse|[Rr]ing)\\.? ?\\d{1,4}[a-z]?(?:,? ?\\d{4,5} [A-ZÄÖÜ][\\p{L}-]+)?");
    private static final Pattern URL = Pattern.compile("https?://\\S+");

    /** the verbs that fit the text, most specific first (the plain ones, summarise and save, are always there and not listed) */
    static ArrayList<Verb> of(String text) {
        ArrayList<Verb> out = new ArrayList<Verb>();
        if (text == null) return out;
        String t = text.length() > 2000 ? text.substring(0, 2000) : text;
        boolean date = TIME.matcher(t).find() && DAY.matcher(t).find() || hasDateWords(t);
        boolean money = MONEY.matcher(t).find() && DUE.matcher(t).find();
        boolean ask = ASK.matcher(t).find();
        Matcher a = ADDR.matcher(t);
        if (date) out.add(new Verb("sort", "ADD TO CALENDAR", "event"));
        if (money) out.add(new Verb("sort", "ADD AS BILL", "bill"));
        if (ask && !date && !money) out.add(new Verb("sort", "ADD AS TO-DO", "task"));
        if (a.find()) out.add(new Verb("navigate", "NAVIGATE \u00b7 " + cut(a.group().trim(), 28), a.group().trim()));
        return out;
    }

    /** a day word with a clock time, or a clock time with "at"/"um", is an appointment; a bare day word alone is not */
    private static boolean hasDateWords(String t) { return TIME.matcher(t).find() && (DAY.matcher(t).find() || Pattern.compile("(?i)\\b(?:at|um)\\b").matcher(t).find()); }

    static boolean hasUrl(String t) { return t != null && URL.matcher(t).find(); }

    private static String cut(String s, int n) { return s.length() <= n ? s : s.substring(0, n - 1) + "\u2026"; }
}
