package com.tokyonight.hud.live;

import java.util.Calendar;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Side quests by mood (QuestAct, or search "romantic dinner", "quiet evening", "a walk"…). Each mood is an OpenStreetMap
 * query and a score: open at the time it's for (from the place's opening_hours, a small parser for the common forms),
 * new to you, not a chain, the right feel (a wine bar for a quiet evening, French or Italian for a romantic dinner, a
 * big park or a viewpoint for a walk), at a fitting distance. The three best, with a little chance mixed in, are offered.
 */
final class Moods {
    private Moods() { }

    static final int QUIET = 0, DINNER = 1, WALK = 2, COFFEE = 3, NEW = 4;
    static final String[] NAMES = {"quiet evening", "romantic dinner", "a walk", "coffee & a book", "something new"};
    static final String[] CHIPS = {"QUIET", "DINNER", "WALK", "COFFEE", "NEW"};
    static final int[] RADIUS = {1500, 2500, 3000, 1500, 1500};

    /** the mood (and a cuisine for dinner) from what you typed or said, or null */
    static Object[] parse(String s) {
        String l = " " + s.toLowerCase(Locale.ROOT) + " ";
        String cuisine = null;
        Matcher m = Pattern.compile("\\b(italian|french|japanese|sushi|indian|thai|greek|spanish|tapas|vietnamese|korean|lebanese|turkish|mexican|chinese|georgian|persian|portuguese|seafood|steak|vegan|vegetarian)\\b").matcher(l);
        if (m.find()) cuisine = m.group(1).equals("tapas") ? "spanish" : m.group(1);
        if (cuisine != null || l.matches(".*\\b(dinner|romantic|date night|date|restaurant|eat out|dine|candle).*")) return new Object[]{DINNER, cuisine};
        if (l.matches(".*\\b(walk|stroll|wander|fresh air|nature|park|river|outside|hike)\\b.*")) return new Object[]{WALK, null};
        if (l.matches(".*\\b(coffee|caf[eé]|book|read|laptop|work somewhere|cake)\\b.*")) return new Object[]{COFFEE, null};
        if (l.matches(".*\\b(quiet|calm|relax|chill|unwind|wine|tea|cosy|cozy|low[- ]key|alone)\\b.*")) return new Object[]{QUIET, null};
        if (l.matches(".*\\b(new|explore|surprise|anything|bored|adventure)\\b.*")) return new Object[]{NEW, null};
        return null;
    }

    /** the Overpass filters for a mood, around "(around:r,lat,lon)" */
    static String query(int mood, String ar) {
        switch (mood) {
            case QUIET: return "nwr" + ar + "[amenity~\"^(bar|pub|cafe)$\"][name];nwr" + ar + "[tourism=viewpoint][name];nwr" + ar + "[leisure=garden][name];";
            case DINNER: return "nwr" + ar + "[amenity=restaurant][name];";
            case WALK: return "nwr" + ar + "[leisure~\"^(park|nature_reserve|garden)$\"][name];nwr" + ar + "[tourism=viewpoint][name];nwr" + ar + "[natural~\"^(wood|water)$\"][name];";
            case COFFEE: return "nwr" + ar + "[amenity=cafe][name];nwr" + ar + "[shop=books][name];";
            default: return null;
        }
    }

    static final String ROMANTIC = "french|italian|japanese|mediterranean|spanish|greek|portuguese|georgian|lebanese|persian|vietnamese|regional|german|fine_dining|wine|seafood|sushi";
    static final String FAST = "burger|pizza|kebab|chicken|fast_food|sandwich|friture|fish_and_chips|doner|currywurst";

    /** how well a place fits, higher is better; NaN when it doesn't belong */
    static double score(int mood, org.json.JSONObject t, double metres, int open, boolean visited, String cuisine) {
        String a = t.optString("amenity"), cu = t.optString("cuisine").toLowerCase(Locale.ROOT), all = t.toString().toLowerCase(Locale.ROOT);
        boolean chain = t.has("brand") || t.has("brand:wikidata");
        if (open < 0) return Double.NaN;                                  // closed then
        double s = open > 0 ? 3 : 0;                                      // known open beats unknown
        s += visited ? 0 : 1.5;
        s -= chain ? 2 : 0;
        switch (mood) {
            case QUIET:
                if (all.contains("sport") || all.contains("karaoke") || all.contains("nightclub") || all.contains("live_music")) return Double.NaN;
                if (all.contains("wine") || all.contains("tea") || all.contains("cocktail") || all.contains("lounge")) s += 2;
                if (a.equals("pub")) s -= 0.5;
                if (!t.optString("tourism").isEmpty() || !t.optString("leisure").isEmpty()) s += isEvening() ? -1 : 0.5;
                break;
            case DINNER:
                if (cu.matches(".*(" + FAST + ").*") || t.optString("amenity").equals("fast_food")) return Double.NaN;
                if (cuisine != null && !cu.contains(cuisine)) return Double.NaN;
                if (cu.matches(".*(" + ROMANTIC + ").*")) s += 2;
                if (t.has("website") || t.has("contact:website")) s += 0.5;
                if (t.has("reservation") && !t.optString("reservation").equals("no")) s += 0.5;
                break;
            case WALK:
                if (metres < 500) return Double.NaN;
                if (t.optString("leisure").equals("nature_reserve") || !t.optString("natural").isEmpty()) s += 1.5;
                if (t.optString("tourism").equals("viewpoint")) s += 1;
                s += Math.min(1.5, metres / 1500);                            // a walk wants some distance
                break;
            case COFFEE:
                if (t.optString("shop").equals("books")) s += 0.5;
                if (all.contains("coffee_shop") || all.contains("roaster") || all.contains("specialty")) s += 1;
                break;
            default: break;
        }
        if (mood != WALK) s -= metres / 1500.0;                            // closer is easier
        return s;
    }

    static boolean isEvening() { return Calendar.getInstance().get(Calendar.HOUR_OF_DAY) >= 17; }

    /** the time a mood is for: dinner before 17:00 means tonight at 19:30, otherwise now */
    static Calendar when(int mood, Calendar now) {
        Calendar k = (Calendar) now.clone();
        if (mood == DINNER && k.get(Calendar.HOUR_OF_DAY) < 17) { k.set(Calendar.HOUR_OF_DAY, 19); k.set(Calendar.MINUTE, 30); }
        if (mood == QUIET && k.get(Calendar.HOUR_OF_DAY) < 17) { k.set(Calendar.HOUR_OF_DAY, 19); k.set(Calendar.MINUTE, 0); }
        return k;
    }

    // ---------------------------------------------------------------- opening_hours, the common forms
    static final String[] DAYS = {"su", "mo", "tu", "we", "th", "fr", "sa"};   // Calendar.SUNDAY = 1

    /** 1 open, -1 closed, 0 unknown (no tag, or a form this doesn't read), at time k; for an hour from then at least */
    static int open(String oh, Calendar k) {
        if (oh == null || oh.trim().isEmpty()) return 0;
        String s = oh.trim().toLowerCase(Locale.ROOT);
        if (s.equals("24/7")) return 1;
        int dow = k.get(Calendar.DAY_OF_WEEK) - 1, min = k.get(Calendar.HOUR_OF_DAY) * 60 + k.get(Calendar.MINUTE);
        int prev = (dow + 6) % 7;
        Boolean result = null;                                           // later rules override earlier ones, as in the spec
        for (String rule : s.split(";")) {
            rule = rule.trim();
            if (rule.isEmpty()) continue;
            Matcher m = Pattern.compile("^((?:(?:mo|tu|we|th|fr|sa|su)(?:\\s*-\\s*(?:mo|tu|we|th|fr|sa|su))?\\s*,?\\s*)+)?\\s*(.*)$").matcher(rule);
            if (!m.find()) return 0;
            String days = m.group(1), times = m.group(2).trim();
            if (times.startsWith("ph") || rule.contains("[") || rule.matches(".*\\b(jan|feb|mar|apr|may|jun|jul|aug|sep|oct|nov|dec|week|sh)\\b.*")) continue;   // holidays, months, nth weekdays: skipped
            boolean today = days == null || covers(days, dow), yesterday = days == null || covers(days, prev);
            if (times.equals("off") || times.equals("closed")) { if (today && days != null) result = false; continue; }
            Matcher t = Pattern.compile("(\\d{1,2}):(\\d{2})\\s*-\\s*(\\d{1,2}):(\\d{2})\\+?").matcher(times);
            boolean any = false, inside = false;
            while (t.find()) {
                any = true;
                int a = Integer.parseInt(t.group(1)) * 60 + Integer.parseInt(t.group(2)), b = Integer.parseInt(t.group(3)) * 60 + Integer.parseInt(t.group(4));
                if (b <= a) {                                             // past midnight: today from a, tomorrow until b
                    if (today && min >= a) inside = true;
                    if (yesterday && min < b) inside = true;
                } else if (today && min >= a && min + 60 <= b) inside = true;
            }
            if (!any) return 0;
            if (today) result = inside;
            else if (inside) result = true;                              // only yesterday's late hours apply
        }
        return result == null ? -1 : result ? 1 : -1;
    }

    static boolean covers(String days, int dow) {
        for (String part : days.split(",")) {
            part = part.trim();
            if (part.isEmpty()) continue;
            String[] r = part.split("\\s*-\\s*");
            int a = idx(r[0]), b = r.length > 1 ? idx(r[1]) : a;
            if (a < 0 || b < 0) continue;
            for (int i = a; ; i = (i + 1) % 7) { if (i == dow) return true; if (i == b) break; }
        }
        return false;
    }

    static int idx(String d) { for (int i = 0; i < 7; i++) if (DAYS[i].equals(d.trim())) return i; return -1; }

    /** "until 23:00" for a row, from the rule for today, or "" */
    static String until(String oh, Calendar k) {
        if (oh == null) return "";
        if (oh.trim().equals("24/7")) return "open 24/7";
        int min = k.get(Calendar.HOUR_OF_DAY) * 60 + k.get(Calendar.MINUTE);
        Matcher t = Pattern.compile("(\\d{1,2}):(\\d{2})\\s*-\\s*(\\d{1,2}):(\\d{2})").matcher(oh);
        String best = "";
        while (t.find()) {
            int a = Integer.parseInt(t.group(1)) * 60 + Integer.parseInt(t.group(2)), b = Integer.parseInt(t.group(3)) * 60 + Integer.parseInt(t.group(4));
            if ((b > a && min >= a && min < b) || (b <= a && (min >= a || min < b))) best = "until " + t.group(3) + ":" + t.group(4);
        }
        return best;
    }
}
