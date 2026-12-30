package com.tokyonight.hud.live;

import java.util.*;

/** the keyboard's punctuation, word fixes and word choice (pure arithmetic over text) */
public class KbTest {
    static int fail;
    static void is(String what, Object got, Object want) { if (!String.valueOf(got).equals(String.valueOf(want))) { fail++; System.out.println("FAIL " + what + ": " + got + " (want " + want + ")"); } else System.out.println("ok   " + what); }

    public static void main(String[] a) {
        for (String w : new String[]{"Hello", "don't", "I", "", "żółć", "Straße", "Café", "co-op"}) { String slow = java.text.Normalizer.normalize(w.toLowerCase(java.util.Locale.ROOT), java.text.Normalizer.Form.NFD).replaceAll("\\p{M}+", "").replace("ł", "l").replace("ß", "ss"); if (!Dict.fold(w).equals(slow)) { System.out.println("FAIL fold " + w + ": " + Dict.fold(w)); System.exit(1); } }
        if (!(TnKeyboard.wordOf("see you to-mor") + "|" + TnKeyboard.wordOf("done ") + "|" + TnKeyboard.wordOf("") + "|" + TnKeyboard.wordOf("a\ndon\u2019t") + "|" + TnKeyboard.lineOf("one\ntwo thr") + "|" + TnKeyboard.lineOf("one\n")).equals("to-mor|||don\u2019t|two thr|")) { System.out.println("FAIL the word and the line of a text"); System.exit(1); }
        // double space and the space before punctuation
        is("double space after a word", KbText.punct("see you ", " ", 0, false), "1>. ");
        is("no double space after a full stop", KbText.punct("see you. ", " ", 0, false), "null");
        is("no double space at the start", KbText.punct(" ", " ", 0, false), "null");
        is("double space after a bracket", KbText.punct("(see you) ", " ", 0, false), "1>. ");
        is("space before comma goes", KbText.punct("hello ", ",", 0, false), "1>,");
        is("space before question mark goes", KbText.punct("really ", "?", 0, false), "1>?");
        is("a number then colon keeps its space", KbText.punct("at 10 ", ":", 0, false), "null");
        is("a full stop after two spaces is left", KbText.punct("a  ", ".", 0, false), "null");
        is("a letter is plain", KbText.punct("hell", "o", 0, false), "null");
        is("after a dash no space is taken", KbText.punct("a - ", ",", 0, false), "null");
        // typographic
        is("opening quote English", KbText.punct("he said ", "\"", 0, true), "0>\u201c");
        is("closing quote English", KbText.punct("he said \u201chi", "\"", 0, true), "0>\u201d");
        is("German opens low", KbText.punct("sie sagte ", "\"", 1, true), "0>\u201e");
        is("German closes high", KbText.punct("sie sagte \u201ehallo", "\"", 1, true), "0>\u201c");
        is("quote at the start", KbText.punct("", "\"", 0, true), "0>\u201c");
        is("quotes untouched when typography is off", KbText.punct("he said ", "\"", 0, false), "null");
        is("ellipsis", KbText.punct("well..", ".", 0, true), "2>\u2026");
        is("four dots are not squashed again", KbText.punct("well...", ".", 0, true), "null");
        // I and contractions
        is("i", KbText.fix("i", 0), "I");
        is("im is left: it is German too", KbText.fix("im", 0), "null");
        is("ive", KbText.fix("ive", 0), "I've");
        is("dont", KbText.fix("dont", 0), "don't");
        is("Dont keeps its capital", KbText.fix("Dont", 0), "Don't");
        is("i'm", KbText.fix("i'm", 0), "I'm");
        is("a real word is left", KbText.fix("hello", 0), "null");
        is("German is left", KbText.fix("im", 1), "null");
        is("already right", KbText.fix("I'm", 0), "null");
        is("teh", KbText.fix("teh", 0), "the");
        // umlauts
        HashMap<String, Integer> de = new HashMap<String, Integer>();
        String[] words = {"und", "k\u00f6nnen", "f\u00fcr", "sch\u00f6n", "stra\u00dfe", "m\u00f6chte", "neue", "quelle", "aktuell", "k\u00e4se"};
        for (int i = 0; i < words.length; i++) de.put(words[i], i);
        is("koennen", KbText.umlaut("koennen", de), "k\u00f6nnen");
        is("fuer", KbText.umlaut("fuer", de), "f\u00fcr");
        is("schoen", KbText.umlaut("schoen", de), "sch\u00f6n");
        is("Strasse keeps its capital", KbText.umlaut("Strasse", de), "Stra\u00dfe");
        is("moechte", KbText.umlaut("moechte", de), "m\u00f6chte");
        is("neue is a word already", KbText.umlaut("neue", de), "null");
        is("quelle is a word already", KbText.umlaut("quelle", de), "null");
        is("kaese", KbText.umlaut("kaese", de), "k\u00e4se");
        is("a word with none", KbText.umlaut("xyzzy", de), "null");

        // context
        is("context after a word", Arrays.toString(KbPredict.context("see you ")), "[see, you]".replace("see", "see"));
        is("context at the start", Arrays.toString(KbPredict.context("")), "[, ^]");
        is("context after a full stop", Arrays.toString(KbPredict.context("Done. ")), "[, ^]");
        is("context one word in", Arrays.toString(KbPredict.context("Hello ")), "[^, hello]");

        // ranking
        HashMap<String, Integer> personal = new HashMap<String, Integer>(), bi = new HashMap<String, Integer>(), tri = new HashMap<String, Integer>();
        personal.put("meeting", 12); personal.put("meat", 3); personal.put("mean", 1);
        bi.put(KbPredict.pair("team", "meeting"), 9);
        bi.put(KbPredict.pair("i", "meat"), 0 + 6);
        bi.put(KbPredict.pair("^", "hello"), 4);
        bi.put(KbPredict.pair("see", "you"), 5);
        tri.put(KbPredict.triple("i", "eat", "meat"), 4);
        List<Object[]> dict = new ArrayList<Object[]>();
        dict.add(new Object[]{"me", 0, 20}); dict.add(new Object[]{"more", 0, 80}); dict.add(new Object[]{"meet", 0, 900}); dict.add(new Object[]{"meat", 0, 3000});
        Set<String> sup = new HashSet<String>(); HashMap<String, String> proper = new HashMap<String, String>();
        is("meetings after team", KbPredict.rank("me", "team", "the", personal, bi, tri, dict, proper, sup, 0, 3).get(0), "meeting");
        is("meat after i eat", KbPredict.rank("me", "eat", "i", personal, bi, tri, dict, proper, sup, 0, 3).get(0), "meat");
        is("no context: your word first", KbPredict.rank("me", "", "", personal, bi, tri, dict, proper, sup, 0, 3).get(0), "meeting");
        ArrayList<String> r3 = KbPredict.rank("me", "", "", personal, bi, tri, dict, proper, sup, 0, 3);
        is("three of everything, the list's common words too", r3.size(), 3);
        sup.add("meeting");
        is("a suppressed word never comes", KbPredict.rank("me", "team", "the", personal, bi, tri, dict, proper, sup, 0, 3).contains("meeting"), false);
        is("capital kept as typed", KbPredict.rank("Me", "", "", personal, bi, tri, dict, proper, new HashSet<String>(), 0, 1).get(0), "Meeting");
        proper.put("meeting", "Meeting");
        proper.put("anna", "Anna");
        personal.put("anna", 5);
        is("a name comes back with its capital", KbPredict.rank("an", "", "", personal, bi, tri, dict, proper, new HashSet<String>(), 0, 1).get(0), "Anna");
        bi.put(KbPredict.pair("see", "me"), 1);
        is("next word: one sighting is not enough, a pair seen twice is", KbPredict.rank("", "see", "", personal, bi, tri, dict, proper, new HashSet<String>(), 0, 3).toString(), "[you]");
        is("next word: a pair seen twice", KbPredict.rank("", "see", "", personal, bi, tri, dict, proper, new HashSet<String>(), 0, 3).get(0), "you");
        is("sentence start", KbPredict.rank("", "^", "", personal, bi, tri, dict, proper, new HashSet<String>(), 0, 3).get(0), "hello");
        is("other language counts less", KbPredict.rank("ma", "", "", new HashMap<String, Integer>(), bi, tri, Arrays.<Object[]>asList(new Object[]{"mama", 1, 10}, new Object[]{"many", 0, 10}), proper, new HashSet<String>(), 0, 2).get(0), "many");
        // trimming
        HashMap<String, Integer> big = new HashMap<String, Integer>();
        for (int i = 0; i < 100; i++) big.put("k" + i, i + 1);
        KbPredict.trim(big, 80, 50);
        is("trim keeps the best", big.size() + " " + big.containsKey("k99") + " " + big.containsKey("k1"), "50 true false");
        is("trim halves... a little", big.get("k99"), 75);
        try {
            String kb = new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get("app/src/com/tokyonight/hud/live/TnKeyboard.java")), "UTF-8");
            is("keyboard applies punctuation", kb.contains("KbText.punct(lineBefore(), s, lang"), true);
            is("keyboard fixes words at a separator", kb.contains("fixWord();\n            autoCorrect();"), true);
            is("keyboard ranks with KbPredict", kb.contains("KbPredict.rank(prefix, cx[1], cx[0]"), true);
            is("keyboard learns triples", kb.contains("learnPair(cx[0], cx[1], ww)"), true);
        } catch (java.io.IOException e) { fail++; System.out.println("FAIL read TnKeyboard"); }
        if (fail > 0) { System.out.println(fail + " failed"); System.exit(1); }
        System.out.println("KbTest ok");
    }
}
