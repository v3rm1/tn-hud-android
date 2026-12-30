package com.tokyonight.hud.live;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.regex.Pattern;

/**
 * Found in three taps: instead of a list or typing, three or four words that split everything on the phone into parts as telling as can be,
 * weighed by what you usually want here and now. Each tap leaves one part; where no words are left that tell anything, the letters do ("a to f").
 * words, letters and tags are pure (HalvesTest).
 */
final class Halves {
    private Halves() { }
    static final int FEW = 6, WORDS = 4;
    static final class Thing { final String name; final double worth; final Object what; final HashSet<String> tags; Thing(String name, double worth, Object what, HashSet<String> tags) { this.name = name; this.worth = worth; this.what = what; this.tags = tags; } }
    /** a word and what it leaves */
    static final class Part { final String word; final ArrayList<Thing> has = new ArrayList<Thing>(); Part(String word) { this.word = word; } }

    private static double sum(List<Thing> L) { double s = 0; for (Thing t : L) s += t.worth; return s; }
    /** the words to choose between, the one that tells most first; empty when none tells anything */
    static ArrayList<Part> words(List<Thing> L, HashSet<String> said) {
        ArrayList<Part> R = new ArrayList<Part>(); HashSet<String> all = new HashSet<String>(); for (Thing t : L) all.addAll(t.tags); all.removeAll(said);
        ArrayList<Thing> rest = new ArrayList<Thing>(L); double whole = sum(L);
        while (R.size() < WORDS && !rest.isEmpty()) {
            Part b = null; double most = 0.02;
            for (String w : new java.util.TreeSet<String>(all)) {
                Part p = new Part(w); double fresh = 0; for (Thing t : L) if (t.tags.contains(w)) p.has.add(t); for (Thing t : rest) if (t.tags.contains(w)) fresh += t.worth;
                if (p.has.size() == L.size() || fresh <= 0) continue;
                double q = fresh / whole, v = -q * Math.log(q) - Math.max(0, sum(p.has) / whole - 0.45); if (v > most) { most = v; b = p; }
            }
            if (b == null) break;
            R.add(b); all.remove(b.word); rest.removeAll(b.has);
        }
        return R;
    }
    /** the split that tells more: by words, or by letters where words leave most of it aside */
    static ArrayList<Part> split(List<Thing> L, HashSet<String> said) { ArrayList<Part> w = words(L, said), a = letters(L); return w.size() >= 2 && tells(L, w) + 0.25 >= tells(L, a) ? w : a; }
    private static double tells(List<Thing> L, List<Part> P) { double all = sum(L), h = 0; ArrayList<Thing> rest = new ArrayList<Thing>(L); for (Part p : P) { double q = 0; for (Thing t : p.has) if (rest.contains(t)) q += t.worth; q /= all; if (q > 0) h -= q * Math.log(q); rest.removeAll(p.has); } double q = sum(rest) / all; return q > 0 ? h - q * Math.log(q) : h; }
    /** what none of the words holds */
    static ArrayList<Thing> others(List<Thing> L, List<Part> parts) { ArrayList<Thing> r = new ArrayList<Thing>(L); for (Part p : parts) r.removeAll(p.has); return r; }
    /** up to four stretches of the alphabet, about as much in each */
    static ArrayList<Part> letters(List<Thing> L) {
        java.util.TreeMap<Character, ArrayList<Thing>> by = new java.util.TreeMap<Character, ArrayList<Thing>>();
        for (Thing t : L) { String f = Dict.fold(t.name.trim()); char c = f.isEmpty() || !Character.isLetter(f.charAt(0)) ? '#' : f.charAt(0); ArrayList<Thing> b = by.get(c); if (b == null) by.put(c, b = new ArrayList<Thing>()); b.add(t); }
        ArrayList<Part> R = new ArrayList<Part>(); int left = L.size(), parts = Math.min(WORDS, by.size()); char from = 0, to = 0; ArrayList<Thing> now = new ArrayList<Thing>(); int keys = by.size();
        for (java.util.Map.Entry<Character, ArrayList<Thing>> e : by.entrySet()) {
            if (now.isEmpty()) from = e.getKey(); to = e.getKey(); now.addAll(e.getValue()); keys--;
            int need = parts - R.size(); if (need > 1 && now.size() * need >= left || keys == 0 || keys < need) { Part p = new Part(from == to ? String.valueOf(from) : from + " to " + to); p.has.addAll(now); R.add(p); left -= now.size(); now.clear(); }
        }
        return R;
    }
    static ArrayList<Thing> best(List<Thing> L, int n) { ArrayList<Thing> r = new ArrayList<Thing>(L); java.util.Collections.sort(r, new java.util.Comparator<Thing>() { public int compare(Thing a, Thing b) { int k = Double.compare(b.worth, a.worth); return k != 0 ? k : a.name.compareToIgnoreCase(b.name); } }); return r.size() > n ? new ArrayList<Thing>(r.subList(0, n)) : r; }

    static final String[][] NAME = {{"reach", "reach someone"}, {"read", "look up or read"}, {"make", "make or write"}, {"watch", "watch"}, {"hear", "listen"}, {"plan", "plan"}, {"go", "get around"}, {"money", "money and shops"}, {"switch", "set or switch"}, {"body", "health and sport"}, {"play", "play"}, {"home", "home and kitchen"}, {"photo", "photos"}, {"file", "files and work"}, {"past", "days and habits"}};
    static String name(String tag) { for (String[] n : NAME) if (n[0].equals(tag)) return n[1]; return tag; }
    private static final Object[][] KNOW = {
            {"reach", "whatsapp|signal|telegram|messag|messenger|phone|contacts|mail|outlook|teams|discord|slack|zoom|meet|call|chat|inbox|people|dossier|reply|instagram|facebook|mastodon"},
            {"read", "news|read|book|kindle|paper|wiki|reddit|browser|chrome|firefox|search|weather|dictionary|translat|obsidian|arxiv|notes|history|insight|explain|vocab"},
            {"make", "camera|note|record|draw|scan|write|docs|obsidian|editor|lightroom|voice|studio|postcard|shopping|recipe"},
            {"watch", "youtube|netflix|video|tv|film|movie|stream|twitch|gallery|photo|prime|disney|mediathek"},
            {"hear", "music|spotify|podcast|audio|radio|sound|tidal|headphone|ear|mix|album|rewind"},
            {"plan", "calendar|task|remind|alarm|clock|timer|plan|trip|week|agenda|event|todo|solve|errand|side quest|weekend"},
            {"go", "maps|bahn|db |navigator|transit|tram|bus|train|flight|uber|bolt|bike|path|walk|depart|travel|osm|route|peak|summit|parking|ticket"},
            {"money", "bank|pay|wallet|shop|amazon|rewe|lidl|spend|budget|money|ebay|zalando|paypal|bills|month's end|insurance|kaufland|dm "},
            {"switch", "settings|wi-fi|bluetooth|setting|display|sound|battery|torch|nfc|hotspot|vpn|wallpaper|permission|quiet|focus|mode|tile|keyboard|security|privacy|accounts|storage|doctor|update|backup"},
            {"body", "health|fitness|sleep|steps|run|strava|garmin|sport|heart|body|workout|yoga|doctolib"},
            {"play", "game|chess|puzzle|steam|play |roulette|boardgame|bgg"},
            {"home", "home|kitchen|recipe|smart|light|ferment|pantry|grocer|dinner|hue|ikea|vacuum|wash"},
            {"photo", "camera|gallery|photo|picture|lightroom|fuji|exif|contact sheet|snapseed|film"},
            {"file", "file|drive|docs|sheet|pdf|office|word|excel|dropbox|termux|github|server|cloud|scan|zotero|papers|download"},
            {"past", "habit|insight|chronicle|year|learnt|changes|normal|score|rings|river|delta|orbit|phases|replay|report|figures|develop"}};
    private static final Pattern[] P = new Pattern[KNOW.length]; static { for (int i = 0; i < P.length; i++) P[i] = Pattern.compile("(?i)(?:^|[^\\p{L}])(?:" + KNOW[i][1] + ")"); }
    /** what a thing is for, by its words and Android's own sort of app (ApplicationInfo.category, -1 when not said) */
    static HashSet<String> tags(String words, int category) {
        HashSet<String> r = new HashSet<String>(); for (int i = 0; i < P.length; i++) if (P[i].matcher(words).find()) r.add((String) KNOW[i][0]);
        String c = category == 0 ? "play" : category == 1 ? "hear" : category == 2 ? "watch" : category == 3 ? "photo" : category == 4 ? "reach" : category == 5 ? "read" : category == 6 ? "go" : category == 7 && r.isEmpty() ? "file" : null; if (c != null) r.add(c);
        return r;
    }
}
