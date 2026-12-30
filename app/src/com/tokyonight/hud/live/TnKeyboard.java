package com.tokyonight.hud.live;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.inputmethodservice.InputMethodService;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.InputType;
import android.util.Size;
import android.util.SparseArray;
import android.view.HapticFeedbackConstants;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowInsets;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InlineSuggestion;
import android.view.inputmethod.InlineSuggestionsRequest;
import android.view.inputmethod.InlineSuggestionsResponse;
import android.view.inputmethod.InputConnection;
import android.view.inputmethod.InputMethodManager;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.inline.InlineContentView;
import android.widget.inline.InlinePresentationSpec;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;

import androidx.autofill.inline.UiVersions;
import androidx.autofill.inline.common.TextViewStyle;
import androidx.autofill.inline.common.ViewStyle;
import androidx.autofill.inline.v1.InlineSuggestionUi;

/**
 * TN-HUD's keyboard. Tokyo Night keys drawn on one canvas, English (QWERTY) and German (QWERTZ) layouts with the accents on a long press, a number row,
 * symbol layers, a number pad for number and phone fields, backspace that repeats, auto-capital, two thumbs at once, and a strip above the keys.
 *
 * The strip is where Google Password Manager (or whatever autofill service is chosen) shows its logins and one-time codes: the service hands the
 * keyboard inline suggestions (Android 11 and later, onCreateInlineSuggestionsRequest / onInlineSuggestionsResponse) and each is shown as the view it
 * made, the way Gboard does; a tap fills the field. When there are none, the strip offers words (your own, learnt on the phone: nothing in the box is
 * sent anywhere, a password field or a field that asks for no personalisation is never learnt) and an ASK chip that rewrites the sentence before the
 * cursor with the model on the phone, with an UNDO for the next twenty seconds. English, German and Polish word lists, autocorrect (off by default),
 * no swipe typing.
 *
 * Choosing words (KbPredict): the three chips are the best of your own words, the lists and what followed the last two words, in one score; with nothing
 * typed they are the likely next words, and what you open sentences with. Names (a capital in the middle of a sentence, and the contacts' names, read once
 * a day) come back with their capital. Punctuation and small fixes (KbText, setting kbPunct, on): a second space is ". ", the space a suggestion left comes
 * off before a comma or full stop, "dont" is "don't", "i" is "I", and in German "koennen" is "können"; kbTypo adds typographic quotes and ….
 *
 * Getting back to Gboard: the key left of the comma switches to the last keyboard, SYS has a "keys" line that switches both ways, and a keyboard that
 * restarts three times in a minute puts Gboard back through Shizuku (setting kbGuard).
 */
public class TnKeyboard extends InputMethodService {
    static final String ID = "com.tokyonight.hud.live/.TnKeyboard";
    static final String GBOARD = "com.google.android.inputmethod.latin/com.android.inputmethod.latin.LatinIME";

    static final int CHAR = 0, SHIFT = 1, DEL = 2, SYM = 3, ENTER = 4, SPACE = 5, SWITCH = 6, LETTERS = 7, MORE = 8, SEND = 9, MOD = 10, EMOJI = 11, ECAT = 12;

    static final class Key {
        String label; String out; int kind; float w = 1f; String alt = ""; int code; boolean small; final RectF r = new RectF();
        Key(String label, String out, int kind, float w) { this.label = label; this.out = out; this.kind = kind; this.w = w; }
    }

    static final HashMap<String, String> ALT = new HashMap<String, String>();
    static {
        ALT.put("a", "äàáâãå"); ALT.put("e", "éèêë"); ALT.put("i", "ïíìî");
        ALT.put("o", "öòóôõø"); ALT.put("u", "üùúû"); ALT.put("s", "ß"); ALT.put("n", "ñ");
        ALT.put("c", "ç"); ALT.put("y", "ýÿ"); ALT.put(".", ",?!:;'\"-"); ALT.put(",", ".;:"); ALT.put("-", "–—_");
        ALT.put("?", "¿"); ALT.put("!", "¡"); ALT.put("'", "’‘`"); ALT.put("\"", "„“”«»");
        ALT.put("0", "°⁰∅"); ALT.put("1", "¹¼½¾"); ALT.put("2", "²⅔"); ALT.put("3", "³¾");
        ALT.put("4", "⁴€£"); ALT.put("5", "⁵‰"); ALT.put("6", "⁶^"); ALT.put("7", "⁷±");
        ALT.put("8", "⁸×÷"); ALT.put("9", "⁹≈≠"); ALT.put("$", "€£¥"); ALT.put("%", "‰"); ALT.put("=", "≠≈±");
    }

    /** the long-press characters of a key for the layout in use: Polish puts its own letters first (a gives \u0105, s gives \u015b), the rest as before */
    String altFor(String c) {
        String base = ALT.containsKey(c) ? ALT.get(c) : "";
        if (lang != 2 || !PL.containsKey(c)) return base;
        StringBuilder b = new StringBuilder(PL.get(c));
        for (int i = 0; i < base.length(); i++) if (b.indexOf(String.valueOf(base.charAt(i))) < 0) b.append(base.charAt(i));
        return b.toString();
    }

    static final HashMap<String, String> PL = new HashMap<String, String>();
    static {
        PL.put("a", "\u0105");
        PL.put("c", "\u0107");
        PL.put("e", "\u0119");
        PL.put("l", "\u0142");
        PL.put("n", "\u0144");
        PL.put("o", "\u00f3");
        PL.put("s", "\u015b");
        PL.put("z", "\u017a\u017c");
    }

    SharedPreferences sp;
    final KbVoice voice = new KbVoice();
    KbView kb; HorizontalScrollView stripScroll; LinearLayout stripBox;
    final Handler h = new Handler(Looper.getMainLooper());
    EditorInfo info; boolean password, noLearn, numeric, email;
    int layer;                       // 0 letters, 1 symbols, 2 more symbols, 3 number pad
    int shift;                       // 0 off, 1 once, 2 caps lock
    boolean german, termux, ctrl, alt;
    int lang;                       // 0 English, 1 German (QWERTZ), 2 Polish: the layout, the accents on a long press and the word list
    int prevLang = -1; long autoLangAt;
    String delUndo = ""; long delUndoAt;
    boolean clipMode;
    float dp;

    /** the keyboard in use (Settings.Secure default_input_method), as an id "package/class" */
    static String current(Context c) {
        try { String v = android.provider.Settings.Secure.getString(c.getContentResolver(), "default_input_method"); return v == null ? "" : v; } catch (Throwable t) { return ""; }
    }

    static String name(String id) {
        return id.startsWith("com.tokyonight.hud.live/") ? "tn-hud" : id.startsWith("com.google.android.inputmethod.latin") ? "gboard" : id.isEmpty() ? "?" : id.substring(0, id.indexOf('/') < 0 ? id.length() : id.indexOf('/'));
    }

    static boolean mine(Context c) { return current(c).startsWith("com.tokyonight.hud.live/"); }

    /** makes TN-HUD's keyboard the one in use, or Gboard again (Shizuku); the answer in words. Blocking. */
    static String use(Context c, boolean tnhud) {
        if (!Priv.ready()) {
            try {
                c.startActivity(new android.content.Intent(android.provider.Settings.ACTION_INPUT_METHOD_SETTINGS).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK));
            } catch (Throwable ignored) { }
            return "Shizuku isn't running, so Android's keyboard settings are open: turn TN-HUD keyboard on and pick it.";
        }
        String id = tnhud ? ID : GBOARD;
        String out = Priv.run("ime enable " + id + " 2>&1; ime set " + id + " 2>&1");
        String now = name(current(c));
        return (tnhud ? now.equals("tn-hud") : now.equals("gboard")) ? "The keyboard is " + now + "." : "The phone didn't switch (" + (out == null ? "no answer" : out.trim().replaceAll("\\s+", " ")) + ").";
    }

    // ---- the words (learnt here, kept in pref kbWords)
    static final HashMap<String, Integer> words = new HashMap<String, Integer>();
    static boolean loaded; static int sinceSave;
    String rewriteUndo = ""; long rewriteAt;

    @Override public void onCreate() {
        super.onCreate();
        sp = Prefs.of(this);
        dp = getResources().getDisplayMetrics().density;
        lang = Math.max(0, Math.min(2, sp.getInt("kbLang", 0))); german = lang == 1;
        guard();
        loadWords();
        // the three word lists, read once, off the main thread
        Bg.thread(new Runnable() {
            public void run() { for (int k = 0; k < 3; k++) Dict.of(TnKeyboard.this, k); seedNames(TnKeyboard.this); }
        }, "tnhud-kb-dict").start();
    }

    /** a keyboard that comes up three times within a minute is crashing: Gboard goes back (Shizuku), once */
    void guard() {
        long now = System.currentTimeMillis();
        String[] t = sp.getString("kbGuard", "").split(",");
        StringBuilder b = new StringBuilder(); int recent = 1;
        b.append(now);
        for (String x : t) { try { long v = Long.parseLong(x); if (now - v < 60000L) { recent++; b.append(',').append(v); } } catch (NumberFormatException ignored) { } }
        sp.edit().putString("kbGuard", b.toString()).apply();
        if (recent >= 4 && Priv.ready()) {
            sp.edit().putString("kbGuard", "").apply();
            Bg.thread(new Runnable() { public void run() { Priv.run("ime set " + GBOARD + " 2>&1"); } }).start();
        }
    }

    static synchronized void loadWords() { /* filled lazily by words(Context) */ }

    static synchronized HashMap<String, Integer> words(Context c) {
        if (!loaded) {
            loaded = true;
            for (String ln : Prefs.of(c).getString("kbWords", "").split("\n")) {
                int t = ln.indexOf('\t');
                if (t > 0) try { words.put(ln.substring(0, t), Integer.parseInt(ln.substring(t + 1))); } catch (NumberFormatException ignored) { }
            }
        }
        return words;
    }

    static synchronized void saveWords(Context c) {
        if (words.size() > 4000) {                                      // the rare ones go
            ArrayList<java.util.Map.Entry<String, Integer>> L = new ArrayList<java.util.Map.Entry<String, Integer>>(words.entrySet());
            java.util.Collections.sort(L, new java.util.Comparator<java.util.Map.Entry<String, Integer>>() {
                public int compare(java.util.Map.Entry<String, Integer> a, java.util.Map.Entry<String, Integer> b) {
                    return b.getValue() - a.getValue();
                }
            });
            words.clear();
            for (int i = 0; i < 3000 && i < L.size(); i++) words.put(L.get(i).getKey(), L.get(i).getValue());
        }
        StringBuilder b = new StringBuilder();
        for (java.util.Map.Entry<String, Integer> e : words.entrySet()) b.append(e.getKey()).append('\t').append(e.getValue()).append('\n');
        Prefs.of(c).edit().putString("kbWords", b.toString()).apply();
    }

    // ---- rejected autocorrect pairs & suppressed suggestions (persisted in pref kbReject / kbSuppress)
    static final java.util.HashSet<String> rejectPairs = new java.util.HashSet<String>();
    static final java.util.HashSet<String> suppressed = new java.util.HashSet<String>();
    static boolean rejectLoaded;

    static synchronized void loadRejects(Context c) {
        if (rejectLoaded) return;
        rejectLoaded = true;
        for (String ln : Prefs.of(c).getString("kbReject", "").split("\n")) {
            String t = ln.trim();
            if (!t.isEmpty()) rejectPairs.add(t);
        }
        for (String ln : Prefs.of(c).getString("kbSuppress", "").split("\n")) {
            String t = ln.trim();
            if (!t.isEmpty()) suppressed.add(t);
        }
    }

    static synchronized void saveRejects(Context c) {
        StringBuilder r = new StringBuilder();
        int n = 0;
        for (String s : rejectPairs) { if (++n > 800) break; r.append(s).append('\n'); }
        StringBuilder sup = new StringBuilder();
        n = 0;
        for (String s : suppressed) { if (++n > 800) break; sup.append(s).append('\n'); }
        Prefs.of(c).edit().putString("kbReject", r.toString()).putString("kbSuppress", sup.toString()).apply();
    }

    /** a finished word is learnt immediately (letters only, two or more) */
    void learn(String w) {
        if (noLearn || password || w == null || w.length() < 2 || !w.matches("\\p{L}[\\p{L}'\\u2019-]*")) return;
        String k = w.toLowerCase(Locale.getDefault());
        synchronized (TnKeyboard.class) {
            loadRejects(this);
            suppressed.remove(k);
            Integer n = words(this).get(k);
            words.put(k, n == null ? 1 : Math.min(n + 1, 1000));
            if (++sinceSave >= 5) { sinceSave = 0; Bg.run(new Runnable() { public void run() { saveWords(TnKeyboard.this); } }); }
        }
    }

    /** explicitly lock a typed word into personal dictionary and persist immediately */
    void learnStrong(String w) {
        if (noLearn || password || w == null || w.length() < 2) return;
        String k = w.toLowerCase(Locale.getDefault());
        synchronized (TnKeyboard.class) {
            loadRejects(this);
            suppressed.remove(k);
            Integer n = words(this).get(k);
            words.put(k, Math.max(4, n == null ? 4 : Math.min(n + 2, 1000)));
            sinceSave = 0;
            saveWords(this);
            saveRejects(this);
        }
    }

    /** forget/suppress a bad suggestion chip (long-press chip) */
    void suppressWord(String w) {
        if (w == null || w.trim().isEmpty()) return;
        String k = w.trim().toLowerCase(Locale.getDefault());
        synchronized (TnKeyboard.class) {
            loadRejects(this);
            words(this).remove(k);
            suppressed.add(k);
            saveWords(this);
            saveRejects(this);
        }
    }

    /** what a word no list knows was meant to be, the likeliest first: from the lists and your own words, by how easily the slip happens on these keys, how common the word is and what stands before it (Near) */
    ArrayList<String> meant(String w, String line) {
        String fold = Dict.fold(w); HashMap<String, Near.Word> m = new HashMap<String, Near.Word>(); Dict d = Dict.of(this, lang); String prev = KbPredict.context(line.substring(0, Math.max(0, line.length() - w.length())))[1];
        for (String x : d.correct(w, 12)) { Near.Word n = new Near.Word(x); Integer r = d.rank.get(x); n.rank = r == null ? -1 : r; m.put(x, n); }
        synchronized (TnKeyboard.class) {
            loadRejects(this); loadBi(this);
            if (fold.length() >= 4) for (java.util.Map.Entry<String, Integer> e : words(this).entrySet()) {
                String x = e.getKey(); if (e.getValue() < 2 || Math.abs(x.length() - fold.length()) > 1) continue;
                String f = Dict.fold(x); if (f.equals(fold) || Dict.distance(fold, f, 1) != 1) continue;
                Near.Word n = m.get(x); if (n == null) m.put(x, n = new Near.Word(x)); n.mine = e.getValue();
            }
            for (java.util.Iterator<Near.Word> i = m.values().iterator(); i.hasNext(); ) { Near.Word n = i.next(); if (suppressed.contains(n.w) || rejectPairs.contains(fold + "\t" + Dict.fold(n.w))) { i.remove(); continue; } Integer k = bi.get(KbPredict.pair(prev, n.w)); n.after = k == null ? 0 : k; }
        }
        return Near.rank(fold, new ArrayList<Near.Word>(m.values()), german);
    }

    static String cased(String w, String typed) { return Dict.cased(w, typed); }

    /** what to offer while a word is being typed: the best three of your own words, the word lists and what followed the last words (KbPredict), after a fix that is nearly certain (don't, können) */
    ArrayList<String> suggest(String prefix, String line) {
        ArrayList<String> out = new ArrayList<String>();
        if (prefix.isEmpty() || noLearn || password || numeric) return out;
        synchronized (TnKeyboard.class) { loadRejects(this); loadBi(this); }
        String[] cx = KbPredict.context(line.substring(0, Math.max(0, line.length() - prefix.length())));
        ArrayList<Object[]> dict = new ArrayList<Object[]>();
        for (int k = 0; k < 3; k++) {
            Dict d = Dict.of(this, (lang + k) % 3);
            for (String w : d.complete(prefix, k == 0 ? 8 : 3)) dict.add(new Object[]{w, (lang + k) % 3, d.rank.get(w) == null ? 30000 : d.rank.get(w)});
        }
        synchronized (TnKeyboard.class) { out.addAll(KbPredict.rank(prefix, cx[1], cx[0], words(this), bi, tri, dict, proper, suppressed, lang, 3)); }        // in place: copies of all the tables at each key cost more than the ranking
        // fixes that are nearly sure, first: the typed word as a contraction or with its umlauts
        if (sp.getBoolean("kbPunct", true) && !email) {
            String fx = KbText.fix(prefix, lang);
            if (fx == null && lang == 1) fx = KbText.umlaut(prefix, Dict.of(this, 1).rank);
            if (fx != null) { out.remove(fx); out.add(0, fx); }
        }
        if (prefix.length() >= 3 && !known(prefix)) {
            ArrayList<String> M = meant(prefix, line);
            for (int i = 0; i < M.size() && i < 2; i++) { String c = cased(M.get(i), prefix); if (out.contains(c)) continue; if (i == 0 && prefix.length() >= 4) out.add(Math.min(1, out.size()), c); else out.add(c); }
        }
        while (out.size() > 3) out.remove(out.size() - 1);
        return out;
    }

    /** a word you or a list knows (so it isn't corrected) */
    boolean known(String w) {
        String l = w.toLowerCase(Locale.getDefault());
        synchronized (TnKeyboard.class) { if (words(this).containsKey(l)) return true; }
        for (int k = 0; k < 3; k++) if (Dict.of(this, k).has(l)) return true;
        return false;
    }

    // ---- the next word, from what you have typed after each word (pairs kept in pref kbBi, at most 4000)

    static final HashMap<String, Integer> bi = new HashMap<String, Integer>();
    static boolean biLoaded; static int biUnsaved;

    static synchronized void loadBi(Context c) {
        if (biLoaded) return;
        biLoaded = true;
        for (String ln : Prefs.of(c).getString("kbBi", "").split("\n")) {
            String[] f = ln.split("\t");
            if (f.length == 3) try { bi.put(f[0] + "\t" + f[1], Integer.parseInt(f[2])); } catch (NumberFormatException ignored) { }
        }
        for (String ln : Prefs.of(c).getString("kbTri", "").split("\n")) {
            String[] f = ln.split("\t");
            if (f.length == 4) try { tri.put(f[0] + "\t" + f[1] + "\t" + f[2], Integer.parseInt(f[3])); } catch (NumberFormatException ignored) { }
        }
        for (String ln : Prefs.of(c).getString("kbProper", "").split("\n")) {
            String[] f = ln.split("\t");
            if (f.length == 2 && !f[0].isEmpty()) proper.put(f[0], f[1]);
        }
    }

    static synchronized void saveBi(Context c) {
        biUnsaved = 0;
        KbPredict.trim(bi, 4000, 3000);                              // the rare pairs go, the rest are halved a little so a new habit can overtake an old one
        KbPredict.trim(tri, 6000, 4500);
        StringBuilder b = new StringBuilder();
        for (java.util.Map.Entry<String, Integer> e : bi.entrySet()) b.append(e.getKey()).append('\t').append(e.getValue()).append('\n');
        StringBuilder t3 = new StringBuilder();
        for (java.util.Map.Entry<String, Integer> e : tri.entrySet()) t3.append(e.getKey()).append('\t').append(e.getValue()).append('\n');
        StringBuilder pr = new StringBuilder();
        for (java.util.Map.Entry<String, String> e : proper.entrySet()) pr.append(e.getKey()).append('\t').append(e.getValue()).append('\n');
        Prefs.of(c).edit().putString("kbBi", b.toString()).putString("kbTri", t3.toString()).putString("kbProper", pr.toString()).apply();
    }

    static final HashMap<String, Integer> tri = new HashMap<String, Integer>();             // "word before that, word before, word" -> times
    static final HashMap<String, String> proper = new HashMap<String, String>();            // lower case -> as written (a name: a capital in the middle of a sentence, or a contact's)

    /** w followed prev (and prev2 before that); prev is "^" at the start of a sentence, so what you open sentences with is learnt too */
    void learnPair(String prev2, String prev, String w) {
        if (noLearn || password || prev.isEmpty() || w.length() < 2) return;
        String lw = w.toLowerCase(Locale.getDefault());
        synchronized (TnKeyboard.class) {
            loadBi(this);
            String k = KbPredict.pair(prev, lw);
            Integer n = bi.get(k); bi.put(k, n == null ? 1 : Math.min(n + 1, 500));
            if (!prev2.isEmpty()) { String k3 = KbPredict.triple(prev2, prev, lw); Integer m = tri.get(k3); tri.put(k3, m == null ? 1 : Math.min(m + 1, 300)); }
            if (++biUnsaved >= 30) { biUnsaved = 0; Bg.run(new Runnable() { public void run() { saveBi(TnKeyboard.this); } }); }
        }
    }

    /** a word written with a capital in the middle of a sentence is a name: it is offered with its capital from then on */
    void learnProper(String w, boolean sentenceStart) {
        if (lang == 1) return;                                      // German capitalises every noun: no information
        if (noLearn || password || sentenceStart || w == null || w.length() < 2 || !Character.isUpperCase(w.charAt(0)) || !w.matches("\\p{L}[\\p{L}'\u2019-]*") || w.equals(w.toUpperCase(Locale.getDefault()))) return;
        synchronized (TnKeyboard.class) { loadBi(this); String k = w.toLowerCase(Locale.getDefault()); if (!w.equals(proper.get(k))) { proper.put(k, w); biUnsaved += 5; } }
    }

    /** the first names and surnames in the contacts, once a day: offered with their capitals, and counted as words you know (so they are not "corrected") */
    static void seedNames(Context c) {
        try {
            if (!Prefs.of(c).getBoolean("kbNames", true) || c.checkSelfPermission("android.permission.READ_CONTACTS") != 0) return;
            long now = System.currentTimeMillis();
            if (now - Prefs.of(c).getLong("kbNamesAt", 0) < 86400000L) return;
            Prefs.of(c).edit().putLong("kbNamesAt", now).apply();
            android.database.Cursor q = null;
            java.util.HashSet<String> names = new java.util.HashSet<String>();
            try {
                q = c.getContentResolver().query(android.provider.ContactsContract.Data.CONTENT_URI, new String[]{"data2", "data3"}, "mimetype=?", new String[]{"vnd.android.cursor.item/name"}, null);
                while (q != null && q.moveToNext() && names.size() < 1500) for (int i = 0; i < 2; i++) {
                    String n = q.getString(i);
                    if (n != null && n.trim().length() >= 2 && n.trim().matches("\\p{L}[\\p{L}'\u2019-]*")) names.add(n.trim());
                }
            } finally { if (q != null) q.close(); }
            synchronized (TnKeyboard.class) {
                loadBi(c); words(c);
                for (String n : names) { String k = n.toLowerCase(Locale.getDefault()); if (!proper.containsKey(k)) proper.put(k, n); if (!words.containsKey(k)) words.put(k, 3); }
                saveBi(c); saveWords(c);
            }
        } catch (Throwable ignored) { }
    }

    /** up to three likely next words after the text before the cursor: what followed its last two words, then its last one, then (at the start of a sentence) what you open sentences with */
    ArrayList<String> nextWords(String line) {
        if (noLearn || password) return new ArrayList<String>();
        String[] cx = KbPredict.context(line);
        ArrayList<String> r;
        synchronized (TnKeyboard.class) { loadBi(this); loadRejects(this); r = KbPredict.rank("", cx[1], cx[0], new HashMap<String, Integer>(), bi, tri, null, proper, suppressed, lang, 3); }
        if (cx[1].equals(KbPredict.START)) for (int i = 0; i < r.size(); i++) r.set(i, Character.toUpperCase(r.get(i).charAt(0)) + r.get(i).substring(1));   // a sentence begins with a capital
        return r;
    }

    // ---- autocorrect (off by default, setting kbAuto): a finished word that no list knows becomes its nearest word when there is one a slip away; backspace at once puts it back

    String autoOrig = "", autoNew = ""; long autoAt;

    /** true for ALL-CAPS acronyms (HUD, SSH) or CamelCase/internal-caps (OneUI, GitHub) that should never be autocorrected */
    private static boolean isSpecialCasing(String w) {
        boolean allUpper = true;
        int uppers = 0;
        for (int i = 0; i < w.length(); i++) {
            char ch = w.charAt(i);
            if (!Character.isLetter(ch)) return true; // apostrophes, hyphens, digits -> never auto-mangle
            if (Character.isUpperCase(ch)) {
                uppers++;
                if (i > 0) return true; // internal capital (CamelCase or ALL-CAPS)
            } else {
                allUpper = false;
            }
        }
        return allUpper && uppers >= 2;
    }

    /** called before a separator is committed: conservative autocorrect that respects your personal lexicon & rejections */
    void autoCorrect() {
        if (!sp.getBoolean("kbAuto", false) || noLearn || password || numeric || email || termux) return;
        InputConnection ic = getCurrentInputConnection();
        String w = wordBefore();
        if (ic == null || w.length() < 4 || known(w) || isSpecialCasing(w)) return;
        // Skip mid-sentence capitalized proper nouns (names, brands, places)
        if (Character.isUpperCase(w.charAt(0))) {
            String ln = lineBefore();
            String beforeW = ln.substring(0, Math.max(0, ln.length() - w.length())).trim();
            if (!beforeW.isEmpty()) {
                char prevCh = beforeW.charAt(beforeW.length() - 1);
                if (prevCh != '.' && prevCh != '!' && prevCh != '?' && prevCh != '\n') return;
            }
        }
        synchronized (TnKeyboard.class) { loadRejects(this); }
        String foldW = Dict.fold(w);
        String pick = null;
        for (String cand : meant(w, lineBefore())) if (Dict.distance(foldW, Dict.fold(cand), 2) <= 1) { pick = cand; break; }
        if (pick == null) return;
        String fix = cased(pick, w);
        if (fix.equals(w)) return;
        ic.beginBatchEdit(); ic.deleteSurroundingText(w.length(), 0); ic.commitText(fix, 1); ic.endBatchEdit();
        autoOrig = w; autoNew = fix; autoAt = System.currentTimeMillis();
    }

    /** backspace right after an autocorrect: restores your typed word, locks it in your dictionary, and permanently blocks that wrong pair */
    boolean undoAuto() {
        if (autoNew.isEmpty() || System.currentTimeMillis() - autoAt > 8000L) { autoNew = ""; return false; }
        InputConnection ic = getCurrentInputConnection();
        if (ic == null) return false;
        CharSequence b = ic.getTextBeforeCursor(autoNew.length() + 1, 0);
        if (b == null || b.length() < autoNew.length() + 1 || !b.subSequence(0, autoNew.length()).toString().equals(autoNew)) { autoNew = ""; return false; }
        ic.beginBatchEdit(); ic.deleteSurroundingText(autoNew.length() + 1, 0); ic.commitText(autoOrig + b.subSequence(autoNew.length(), b.length()), 1); ic.endBatchEdit();
        synchronized (TnKeyboard.class) {
            loadRejects(this);
            rejectPairs.add(Dict.fold(autoOrig) + "\t" + Dict.fold(autoNew));
        }
        learnStrong(autoOrig);
        autoNew = ""; autoOrig = "";
        afterText();
        return true;
    }

    // ---- the model's next words, after a pause (setting kbModel, off by default): only when Ask's model is already loaded, with its own limit (not Mind's twenty an hour):
    //      one call at a time, a second apart at least, at most 150 an hour, never in a password field, never under 20 % battery unless charging

    ArrayList<String> modelChips = new ArrayList<String>(); String modelFor = ""; volatile boolean modelBusy; static long modelLast; static final ArrayList<Long> modelCalls = new ArrayList<Long>();
    final Runnable pauseRun = new Runnable() { public void run() { askModel(); } };

    void schedulePause() {
        h.removeCallbacks(pauseRun);
        if (modelChips.size() > 0) { modelChips.clear(); modelFor = ""; }
        if (sp.getBoolean("kbModel", false) && !password && !noLearn && !numeric && !email && !termux) h.postDelayed(pauseRun, 700);
    }

    void askModel() {
        if (modelBusy || Ask.conn == null || !Ask.on(this)) return;
        final String line = lineBefore();
        if (line.trim().length() < 4 || !line.endsWith(" ")) return;                  // after a finished word
        long now = System.currentTimeMillis();
        HudRenderer.Data d = HudBus.data;
        if (d != null && d.battery < 20 && !d.charging) return;
        synchronized (modelCalls) {
            while (!modelCalls.isEmpty() && now - modelCalls.get(0) > 3600000L) modelCalls.remove(0);
            if (modelCalls.size() >= 150 || now - modelLast < 1000L) return;
            modelCalls.add(now); modelLast = now;
        }
        modelBusy = true;
        final String tail = line.length() > 160 ? line.substring(line.length() - 160) : line;
        Bg.thread(new Runnable() { public void run() {
            ArrayList<String> got = new ArrayList<String>();
            try {
                org.json.JSONObject it = new org.json.JSONObject().put("type", "string");
                org.json.JSONObject schema = new org.json.JSONObject().put("type", "object").put("properties", new org.json.JSONObject().put("items", new org.json.JSONObject().put("type", "array").put("items", it))).put("required", new org.json.JSONArray().put("items"));
                org.json.JSONArray m = new org.json.JSONArray()
                        .put(new org.json.JSONObject().put("role", "system").put("content", "Give the three most likely next words (one to three words each) after the user's text, in the same language. Output JSON only: items."))
                        .put(new org.json.JSONObject().put("role", "user").put("content", tail));
                org.json.JSONArray a = new org.json.JSONObject(Ask.complete(TnKeyboard.this, m, schema, 40)).optJSONArray("items");
                if (a != null) for (int i = 0; i < a.length() && got.size() < 3; i++) { String x = a.optString(i, "").trim(); if (!x.isEmpty() && x.length() <= 30) got.add(x); }
            } catch (Throwable ignored) { }
            final ArrayList<String> res = got;
            h.post(new Runnable() { public void run() {
                modelBusy = false;
                if (!lineBefore().equals(line) || res.isEmpty()) return;               // you typed on: the answer is stale
                modelChips = res; modelFor = line; refreshStrip();
            } });
        } }, "tnhud-kb-model").start();
    }

    // ---- the window

    @Override public View onCreateInputView() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(0xFF000000);
        // the keyboard draws behind the navigation bar (Android 15 and later put every window edge to edge): its bottom row, the space bar and the
        // bar's own hide-keyboard button must not sit under it, so the bar's height is padding under the keys
        root.setOnApplyWindowInsetsListener(new View.OnApplyWindowInsetsListener() { public WindowInsets onApplyWindowInsets(View v, WindowInsets ins) {
            int bottom = android.os.Build.VERSION.SDK_INT >= 30 ? ins.getInsets(WindowInsets.Type.navigationBars() | WindowInsets.Type.tappableElement()).bottom : ins.getSystemWindowInsetBottom();
            v.setPadding(0, 0, 0, bottom);
            return ins;
        } });
        try { getWindow().getWindow().setNavigationBarColor(0xFF000000); } catch (Throwable ignored) { }
        stripScroll = new HorizontalScrollView(this);
        stripScroll.setHorizontalScrollBarEnabled(false);
        stripScroll.setFillViewport(true);
        stripBox = new LinearLayout(this);
        stripBox.setOrientation(LinearLayout.HORIZONTAL);
        stripBox.setGravity(android.view.Gravity.CENTER_VERTICAL);
        stripBox.setPadding(Math.round(4 * dp), 0, Math.round(4 * dp), 0);
        stripScroll.addView(stripBox, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.MATCH_PARENT));
        root.addView(stripScroll, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Math.round(44 * dp)));
        kb = new KbView(this);
        root.addView(kb, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        return root;
    }

    @Override public boolean onEvaluateFullscreenMode() { return false; }

    @Override public void onStartInputView(EditorInfo ei, boolean restarting) {
        super.onStartInputView(ei, restarting);
        info = ei;
        int cls = ei.inputType & InputType.TYPE_MASK_CLASS, var = ei.inputType & InputType.TYPE_MASK_VARIATION;
        password = cls == InputType.TYPE_CLASS_TEXT && (var == InputType.TYPE_TEXT_VARIATION_PASSWORD || var == InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD || var == InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD)
                || cls == InputType.TYPE_CLASS_NUMBER && (var == InputType.TYPE_NUMBER_VARIATION_PASSWORD);
        noLearn = password || (ei.imeOptions & 0x01000000) != 0 || (ei.inputType & InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS) != 0;   // IME_FLAG_NO_PERSONALIZED_LEARNING
        numeric = cls == InputType.TYPE_CLASS_NUMBER || cls == InputType.TYPE_CLASS_PHONE || cls == InputType.TYPE_CLASS_DATETIME;
        email = cls == InputType.TYPE_CLASS_TEXT && (var == InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS || var == InputType.TYPE_TEXT_VARIATION_WEB_EMAIL_ADDRESS || var == InputType.TYPE_TEXT_VARIATION_URI);
        termux = "com.termux".equals(ei.packageName);
        ctrl = false; alt = false; clipMode = false;
        layer = numeric ? 3 : 0;
        if (kb != null) { kb.emojiMode = false; kb.forgetWord(); }
        shift = 0;
        autoCaps();
        inline.clear();
        if (!password) ClipVault.capture(this);
        if (kb != null) { kb.build(); kb.requestLayout(); kb.invalidate(); }
        loadContext();
        refreshStrip();
        if (written == null) written = new Written(this);
        written.opens(ei.packageName, noLearn || numeric || email, getCurrentInputConnection(), restarting);
    }
    private Written written;

    @Override public void onFinishInputView(boolean finishingInput) {
        voice.stop(null); voice.macroMode = false;
        if (written != null) written.closes();
        super.onFinishInputView(finishingInput);
        if (wrote && info != null) Asked.wrote(this, info.packageName); wrote = false;
        synchronized (TnKeyboard.class) { saveWords(this); saveRejects(this); sinceSave = 0; }
        Typing.save(this); Thumb.save(this);
        h.removeCallbacks(pauseRun); h.removeCallbacks(stripRun);
        synchronized (TnKeyboard.class) { saveBi(this); }
        inline.clear();
    }

    @Override public void onUpdateSelection(int os, int oe, int ns, int ne, int cs, int ce) {
        super.onUpdateSelection(os, oe, ns, ne, cs, ce);
        if (written != null) written.moved(getCurrentInputConnection());
        stripSoon();
    }

    void autoCaps() {
        InputConnection ic = getCurrentInputConnection();
        if (ic == null || info == null || shift == 2) return;
        if (layer == 0 && (info.inputType & InputType.TYPE_MASK_CLASS) == InputType.TYPE_CLASS_TEXT) shift = ic.getCursorCapsMode(info.inputType) != 0 ? 1 : 0;
    }

    // ---- the strip: autofill's own suggestions, else words and chips

    final ArrayList<View> inline = new ArrayList<View>();

    @Override public InlineSuggestionsRequest onCreateInlineSuggestionsRequest(Bundle uiExtras) {
        try {
            ViewStyle chip = new ViewStyle.Builder().setBackgroundColor(0xFF000000).build();
            TextViewStyle title = new TextViewStyle.Builder().setTextColor(0xFFC0CAF5).setTextSize(14).build();
            TextViewStyle sub = new TextViewStyle.Builder().setTextColor(0xFF737AA2).setTextSize(12).build();
            Bundle style = UiVersions.newStylesBuilder().addStyle(InlineSuggestionUi.newStyleBuilder().setChipStyle(chip).setTitleStyle(title).setSubtitleStyle(sub).build()).build();
            InlinePresentationSpec spec = new InlinePresentationSpec.Builder(new Size(Math.round(80 * dp), Math.round(36 * dp)), new Size(Math.round(360 * dp), Math.round(44 * dp))).setStyle(style).build();
            ArrayList<InlinePresentationSpec> specs = new ArrayList<InlinePresentationSpec>();
            specs.add(spec);
            return new InlineSuggestionsRequest.Builder(specs).setMaxSuggestionCount(6).build();
        } catch (Throwable t) { return null; }
    }

    @Override public boolean onInlineSuggestionsResponse(InlineSuggestionsResponse resp) {
        final List<InlineSuggestion> L = resp.getInlineSuggestions();
        inline.clear();
        if (L == null || L.isEmpty()) { refreshStrip(); return true; }
        final int n = L.size();
        final View[] got = new View[n];
        final int[] left = {n};
        for (int i = 0; i < n; i++) {
            final int k = i;
            try {
                L.get(i).inflate(this, new Size(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT), getMainExecutor(), new java.util.function.Consumer<InlineContentView>() { public void accept(InlineContentView v) {
                    got[k] = v;
                    if (--left[0] == 0) { for (View x : got) if (x != null) inline.add(x); refreshStrip(); }
                } });
            } catch (Throwable t) { if (--left[0] == 0) { for (View x : got) if (x != null) inline.add(x); refreshStrip(); } }
        }
        return true;
    }

    TextView chipView(String text, int col, final Runnable tap) { return chipView(text, col, tap, null); }

    TextView chipView(String text, int col, final Runnable tap, final Runnable hold) {
        TextView t = new TextView(this);
        if (hold != null) t.setOnLongClickListener(new View.OnLongClickListener() {
            public boolean onLongClick(View v) { v.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS); hold.run(); return true; }
        });
        int c0 = SubAppChrome.nightTint(this, col);
        t.setText(text); t.setTextColor(c0); t.setTypeface(MetroShade.code(this)); t.setTextSize(12f);
        t.setPadding(Math.round(10 * dp), Math.round(5 * dp), Math.round(10 * dp), Math.round(5 * dp));
        t.setGravity(android.view.Gravity.CENTER);
        t.setSingleLine(true);
        boolean pill = col != Metro.TEXT && col != Metro.DIM;
        t.setBackground(Glass.tactileCut(pill ? c0 : Metro.LINE, Math.round(Glass.CUT * dp), Math.max(1, Math.round(dp))));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.rightMargin = Math.round(6 * dp);
        t.setLayoutParams(lp);
        t.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { v.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP); tap.run(); } });
        return t;
    }

    /** the letters at the end of a text: the word being typed */
    static String wordOf(CharSequence b) {
        int i = b.length(), least = Math.max(0, i - 40);
        while (i > least && (Character.isLetter(b.charAt(i - 1)) || b.charAt(i - 1) == '\'' || b.charAt(i - 1) == '\u2019' || b.charAt(i - 1) == '-')) i--;
        return b.subSequence(i, b.length()).toString();
    }
    static String lineOf(CharSequence b) { String t = b.toString(); return t.substring(t.lastIndexOf('\n') + 1); }

    /** the strip once for a key, just after its frame: the key and the cursor's move both ask for it, and it waits for the app's text */
    void stripSoon() { h.removeCallbacks(stripRun); h.postDelayed(stripRun, 40); }
    private final Runnable stripRun = new Runnable() { public void run() { refreshStrip(); } };

    String wordBefore() {
        InputConnection ic = getCurrentInputConnection();
        if (ic == null) return "";
        CharSequence b = ic.getTextBeforeCursor(40, 0);
        if (b == null) return "";
        return wordOf(b);
    }

    void refreshStrip() {
        h.removeCallbacks(stripRun);
        if (stripBox == null) return;
        stripBox.removeAllViews();
        if (!inline.isEmpty()) {                                          // what the autofill service offers, as the views it made
            for (View v : inline) {
                if (v.getParent() instanceof ViewGroup) ((ViewGroup) v.getParent()).removeView(v);
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                lp.rightMargin = Math.round(6 * dp);
                stripBox.addView(v, lp);
            }
            return;
        }
        if (password) { stripBox.addView(chipView("password field: nothing is kept", Metro.DIM, new Runnable() { public void run() { } })); return; }
        if (voice.listening) {
            stripBox.addView(chipView("MIC \u00b7 STOP", HomeData.RED, new Runnable() { public void run() { voice.stop(TnKeyboard.this); } }));
            if (!voice.partial.isEmpty()) stripBox.addView(chipView(voice.partial, Metro.ACCENT, new Runnable() { public void run() { } }));
            return;
        }
        if (voice.macroMode) {
            stripBox.addView(chipView("\u00d7 MACROS", Metro.DIM, new Runnable() { public void run() { voice.macroMode = false; refreshStrip(); } }));
            for (final String nm : Macro.names(this)) stripBox.addView(chipView(nm, HomeData.ORANGE, new Runnable() { public void run() {
                voice.macroMode = false; refreshStrip();
                Metro.toast(TnKeyboard.this, Macro.run(TnKeyboard.this, nm));
            } }));
            return;
        }
        if (selectionChips()) return;
        if (clipMode) {
            ClipVault.capture(this);
            stripBox.addView(chipView("\u00d7 CLIP", Metro.DIM, new Runnable() { public void run() { clipMode = false; refreshStrip(); } }));
            ArrayList<ClipVault.Entry> entries = ClipVault.list(this);
            if (entries.isEmpty()) {
                stripBox.addView(chipView("clipboard empty", Metro.DIM, new Runnable() { public void run() { } }));
            } else {
                for (final ClipVault.Entry ce : entries) {
                    String lbl = (ce.pinned ? "\u2605 " : "") + ce.preview();
                    int col = ce.sensitive ? HomeData.ORANGE : ce.pinned ? HomeData.CYAN : Metro.TEXT;
                    stripBox.addView(chipView(lbl, col, new Runnable() { public void run() {
                        clipMode = false;
                        insert(ce.text);
                    } }, ce.sensitive ? null : new Runnable() { public void run() {
                        boolean p = ClipVault.togglePin(TnKeyboard.this, ce.text);
                        Metro.toast(TnKeyboard.this, p ? "Pinned to clipboard vault" : "Unpinned");
                        refreshStrip();
                    } }));
                }
            }
            return;
        }
        final InputConnection ic = getCurrentInputConnection();
        CharSequence before = ic == null ? null : ic.getTextBeforeCursor(120, 0); if (before == null) before = "";      // read once: each read waits for the app
        String w = wordOf(before);
        final String line = lineOf(before);
        if (email && info != null) {
            String[] doms = KbSmart.domainChips(info.inputType);
            if (doms != null) for (final String dm : doms) stripBox.addView(chipView(dm, HomeData.CYAN, new Runnable() { public void run() { insert(dm); } }));
        }
        if (w.isEmpty() && line.endsWith(" ") && !numeric && !password && !email) {
            int sw = KbSmart.detectSwitch(this, line, lang);
            if (sw >= 0 && sw != lang) {
                prevLang = lang; lang = sw; german = lang == 1; autoLangAt = System.currentTimeMillis();
                if (kb != null) { kb.build(); kb.invalidate(); }
            }
        }
        if (prevLang >= 0 && System.currentTimeMillis() - autoLangAt < 15000L) {
            final int back = prevLang;
            stripBox.addView(chipView(KbSmart.LANG_CODE[lang] + " \u21c4 " + KbSmart.LANG_CODE[back], HomeData.VIOLET, new Runnable() { public void run() {
                lang = back; german = lang == 1; prevLang = -1; autoLangAt = 0;
                if (kb != null) { kb.build(); kb.invalidate(); }
                refreshStrip();
            } }));
        }
        if (!delUndo.isEmpty() && System.currentTimeMillis() - delUndoAt < 6000L) {
            final String restore = delUndo;
            stripBox.addView(chipView("UNDO DELETE", HomeData.ORANGE, new Runnable() { public void run() {
                delUndo = ""; delUndoAt = 0;
                insert(restore);
            } }));
        }
        final KbTools.Hit hit = numeric ? null : KbTools.hit(this, line);        // "=12*7", units, date/tz math, cached fx, or ;snippet
        if (hit != null) stripBox.addView(chipView("= " + hit.text, HomeData.GREEN, new Runnable() { public void run() {
            InputConnection c2 = getCurrentInputConnection();
            if (c2 == null) return;
            c2.beginBatchEdit(); c2.deleteSurroundingText(hit.replace, 0); c2.commitText(hit.text, 1); c2.endBatchEdit();
            afterText();
        } }));
        ArrayList<String> L = suggest(w, line);
        if (!L.isEmpty() && w.length() >= 1) {                                  // the word as typed first (tap locks it into personal dictionary immediately)
            final String typed = w;
            stripBox.addView(chipView("\u201c" + w + "\u201d", Metro.DIM, new Runnable() { public void run() { learnStrong(typed); replaceWord(typed + " "); } }));
        }
        for (final String c : L) stripBox.addView(chipView(c, Metro.TEXT, new Runnable() { public void run() { replaceWord(c + " "); } }, new Runnable() { public void run() {
            suppressWord(c);
            Metro.toast(TnKeyboard.this, "Won't suggest \"" + c + "\"");
            refreshStrip();
        } }));
        if (w.isEmpty() && (line.endsWith(" ") || line.isEmpty()) && !numeric && !password) {                // a word is done (or a sentence is starting): the words that came next before, then the model's
            for (final String nx : nextWords(line)) stripBox.addView(chipView(nx, Metro.TEXT, new Runnable() {
                public void run() { String[] cx = KbPredict.context(line); learnPair(cx[0], cx[1], nx); insert(nx + " "); }
            }));
            if (modelFor.equals(line)) for (final String mw : modelChips) stripBox.addView(chipView("\u203a " + mw, Metro.ACCENT, new Runnable() { public void run() { insert(mw + " "); } }));
        }
        if (System.currentTimeMillis() - rewriteAt < 20000L && !rewriteUndo.isEmpty()) {
            stripBox.addView(chipView("UNDO", HomeData.ORANGE, new Runnable() { public void run() { undoRewrite(); } }));
        } else if (L.isEmpty() && hit == null && !(w.isEmpty() && line.endsWith(" ") && stripBox.getChildCount() > 0)) {
            boolean plain = !email && !numeric && !termux;
            if (plain && line.trim().isEmpty()) {                                    // nothing typed: replies Android offers here, then what the phone knows
                if (sp.getBoolean("kbFacts", true) && !noLearn) {                      // the chat asks something the phone knows: the answer, ready to insert
                    final String pkg0 = info == null ? null : info.packageName;
                    final ArrayList<String[]> facts = KbFacts.get(this, pkg0);
                    for (final String[] fx : facts) stripBox.addView(chipView(KbFacts.clean(fx[1], 34), HomeData.GREEN, new Runnable() { public void run() { insert(fx[1]); } }));
                    if (!facts.isEmpty() && Ask.on(this)) stripBox.addView(chipView("DRAFT \u203a", Metro.ACCENT, new Runnable() {
                        public void run() { draft(KbFacts.question(KbFacts.lastMessage(pkg0)), facts); }
                    }));
                }
                for (final String r : smartReplies()) stripBox.addView(chipView(r, Metro.TEXT, new Runnable() { public void run() { insert(r); } }));
                for (final String[] x : KbContext.ctx) stripBox.addView(chipView(x[0], Metro.SUB, new Runnable() { public void run() { insert(x[1]); } }));
                stripBox.addView(chipView("DATE", Metro.DIM, new Runnable() {
                    public void run() { insert(new java.text.SimpleDateFormat("d MMM yyyy", Locale.getDefault()).format(new java.util.Date())); }
                }));
                stripBox.addView(chipView("TIME", Metro.DIM, new Runnable() {
                    public void run() { insert(new java.text.SimpleDateFormat("HH:mm", Locale.getDefault()).format(new java.util.Date())); }
                }));
            } else if (Ask.on(this) && ic != null && !termux) {
                CharSequence b = before.subSequence(Math.max(0, before.length() - 60), before.length());
                if (b.toString().trim().length() >= 12) stripBox.addView(chipView("ASK \u203a rewrite", Metro.ACCENT, new Runnable() {
                    public void run() { rewrite(ASK_REWRITE); }
                }, new Runnable() {
                    public void run() { askMenu(); }
                }));
            }
        }
        if (!password && !numeric) {
            stripBox.addView(chipView("CLIP", HomeData.CYAN, new Runnable() { public void run() { clipMode = true; refreshStrip(); } }));
            if (KbVoice.supported(this)) stripBox.addView(chipView("MIC", Metro.ACCENT, new Runnable() { public void run() { voice.toggle(TnKeyboard.this); } }));
            if (Priv.ready() && !Macro.names(this).isEmpty()) stripBox.addView(chipView("MACRO", HomeData.ORANGE, new Runnable() { public void run() { voice.macroMode = true; refreshStrip(); } }));
        }
    }

    /** the text of the line before the cursor (up to 120 characters) */
    String lineBefore() {
        InputConnection ic = getCurrentInputConnection();
        if (ic == null) return "";
        CharSequence b = ic.getTextBeforeCursor(120, 0);
        if (b == null) return "";
        return lineOf(b);
    }

    void insert(String text) {
        wrote = !password;
        InputConnection ic = getCurrentInputConnection();
        if (ic == null) return;
        ic.commitText(text, 1); if (kb != null) kb.forgetWord();
        afterText();
    }

    ArrayList<String> smartReplies() { return KbContext.smartReplies(this, sp, info == null ? null : info.packageName); }

    void loadContext() { KbContext.load(this); }

    // ---- ASK: the sentence before the cursor, put another way, on the phone (hold the chip for the choices)

    static final String ASK_REWRITE = "Rewrite the user's text so it is clearer and a little shorter, in the same language, the same voice and with the same meaning.";
    static final String[][] ASK_MENU = {
            {"Rewrite", ASK_REWRITE},
            {"Translate to German", "Translate the user's text to German, keeping the tone."},
            {"Translate to English", "Translate the user's text to English, keeping the tone."},
            {"Fix typos only", "Correct only spelling, typing mistakes and obvious grammar slips in the user's text, in the same language. Change nothing else."},
            {"Shorter", "Make the user's text much shorter, keeping the meaning and the language."},
            {"More formal", "Rewrite the user's text in a more formal, polite register, in the same language and with the same meaning."},
            {"More casual", "Rewrite the user's text in a relaxed, casual register, in the same language and with the same meaning."}};

    void askMenu() {
        if (stripBox == null || stripBox.getChildCount() == 0) return;
        View anchor = stripBox.getChildAt(stripBox.getChildCount() - 1);
        android.widget.PopupMenu m = new android.widget.PopupMenu(this, anchor);
        for (int i = 0; i < ASK_MENU.length; i++) m.getMenu().add(0, i, i, ASK_MENU[i][0]);
        m.setOnMenuItemClickListener(new android.widget.PopupMenu.OnMenuItemClickListener() {
            public boolean onMenuItemClick(android.view.MenuItem it) { rewrite(ASK_MENU[it.getItemId()][1]); return true; }
        });
        try { m.show(); } catch (Throwable ignored) { }
    }

    void replaceWord(String text) {
        InputConnection ic = getCurrentInputConnection();
        if (ic == null) return;
        String w = wordBefore();
        String ln0 = lineBefore();
        String[] cx = KbPredict.context(ln0.substring(0, Math.max(0, ln0.length() - w.length())));      // what came before the word, so a chosen word teaches the pairs too
        ic.beginBatchEdit();
        if (!w.isEmpty()) ic.deleteSurroundingText(w.length(), 0);
        ic.commitText(text, 1);
        ic.endBatchEdit();
        learn(text.trim());
        if (text.trim().matches("\\p{L}[\\p{L}'\u2019-]*")) learnPair(cx[0], cx[1], text.trim());
        afterText();
    }

    volatile boolean rewriting;

    void rewrite(final String instruction) {
        final InputConnection ic = getCurrentInputConnection();
        if (ic == null || rewriting) return;
        CharSequence sel0 = ic.getSelectedText(0);
        final boolean onSel = sel0 != null && sel0.toString().trim().length() >= 4;      // text selected: that is what is worked on, and replaced
        final String text;
        if (onSel) text = sel0.toString().length() > 1500 ? sel0.toString().substring(0, 1500) : sel0.toString();
        else {
            CharSequence b = ic.getTextBeforeCursor(600, 0);
            if (b == null) return;
            String all = b.toString();
            int nl = all.lastIndexOf('\n');
            text = all.substring(nl + 1);
            if (text.trim().length() < 4) return;
        }
        rewriting = true;
        stripBox.removeAllViews();
        stripBox.addView(chipView("rewriting…", Metro.DIM, new Runnable() { public void run() { } }));
        Bg.thread(new Runnable() { public void run() {
            String out = null;
            try {
                if (Mind.ready(TnKeyboard.this)) {
                    org.json.JSONArray m = new org.json.JSONArray()
                            .put(new org.json.JSONObject().put("role", "system").put("content", instruction + " Output only the resulting text, nothing else."))
                            .put(new org.json.JSONObject().put("role", "user").put("content", text));
                    out = Ask.complete(TnKeyboard.this, m, null, 220).trim();
                }
            } catch (Throwable ignored) { }
            final String res = out;
            h.post(new Runnable() { public void run() {
                rewriting = false;
                InputConnection c2 = getCurrentInputConnection();
                if (res != null && !res.isEmpty() && c2 != null && !res.equals(text)) {
                    CharSequence now = onSel ? c2.getSelectedText(0) : c2.getTextBeforeCursor(text.length(), 0);
                    if (now != null && now.toString().equals(text)) {                // still what was asked about
                        c2.beginBatchEdit(); if (!onSel) c2.deleteSurroundingText(text.length(), 0); c2.commitText(res, 1); c2.endBatchEdit();     // a selection is replaced by the commit
                        rewriteUndo = text; rewriteRes = res; rewriteAt = System.currentTimeMillis();
                        h.postDelayed(new Runnable() { public void run() { refreshStrip(); } }, 20500);
                    }
                }
                refreshStrip();
            } });
        } }, "tnhud-kb-rewrite").start();
    }

    String rewriteRes = "";

    /** a reply to the question just asked, written on the phone from the facts found for it, put at the cursor */
    void draft(final String question, final ArrayList<String[]> facts) {
        if (question == null || rewriting) return;
        rewriting = true;
        stripBox.removeAllViews();
        stripBox.addView(chipView("drafting\u2026", Metro.DIM, new Runnable() { public void run() { } }));
        Bg.thread(new Runnable() { public void run() {
            String out = null;
            try {
                if (Mind.ready(TnKeyboard.this)) {
                    StringBuilder fx = new StringBuilder();
                    for (String[] f : facts) fx.append("- ").append(f[1]).append('\n');
                    org.json.JSONArray m = new org.json.JSONArray()
                            .put(new org.json.JSONObject().put("role", "system").put("content", "Write a short, friendly chat reply the user could send to the message, in the message's language, using only the facts given. If the facts do not answer it, say the user will check. Output only the reply."))
                            .put(new org.json.JSONObject().put("role", "user").put("content", "Message: " + question + "\nFacts:\n" + fx));
                    out = Ask.complete(TnKeyboard.this, m, null, 120).trim();
                }
            } catch (Throwable ignored) { }
            final String res = out;
            h.post(new Runnable() { public void run() {
                rewriting = false;
                InputConnection c2 = getCurrentInputConnection();
                if (res != null && !res.isEmpty() && c2 != null) c2.commitText(res, 1);
                refreshStrip();
            } });
        } }, "tnhud-kb-draft").start();
    }

    /** text is selected: the choices for it (rewrite, shorter, polite, fix, translate, summarise) replace it in place; true when shown */
    boolean selectionChips() {
        InputConnection ic = getCurrentInputConnection();
        if (ic == null || password || numeric || email || termux || !Ask.on(this) || rewriting) return false;
        CharSequence sel = ic.getSelectedText(0);
        if (sel == null || sel.toString().trim().length() < 4) return false;
        final String other = lang == 1 ? "English" : "German";
        stripBox.addView(chipView("REWRITE", Metro.ACCENT, new Runnable() { public void run() { rewrite(ASK_REWRITE); } }));
        stripBox.addView(chipView("SHORTER", Metro.ACCENT, new Runnable() { public void run() { rewrite(ASK_MENU[4][1]); } }));
        stripBox.addView(chipView("POLITE", Metro.ACCENT, new Runnable() { public void run() { rewrite(ASK_MENU[5][1]); } }));
        stripBox.addView(chipView("FIX", Metro.ACCENT, new Runnable() { public void run() { rewrite(ASK_MENU[3][1]); } }));
        stripBox.addView(chipView(other.substring(0, 2).toUpperCase(Locale.ROOT) + " \u203a", Metro.ACCENT, new Runnable() {
            public void run() { rewrite("Translate the user's text to " + other + ", keeping the tone."); }
        }));
        if (sel.length() > 200) stripBox.addView(chipView("SUMMARISE", Metro.ACCENT, new Runnable() {
            public void run() { rewrite("Summarise the user's text in one or two short sentences, in the same language."); }
        }));
        return true;
    }

    void undoRewrite() {
        InputConnection ic = getCurrentInputConnection();
        if (ic == null || rewriteUndo.isEmpty()) return;
        CharSequence b = ic.getTextBeforeCursor(700, 0);
        String all = b == null ? "" : b.toString();
        int nl = all.lastIndexOf('\n');
        String cur = all.substring(nl + 1);
        if (!rewriteRes.isEmpty() && all.endsWith(rewriteRes)) cur = rewriteRes;          // only what the model wrote, not the line round a selection
        ic.beginBatchEdit(); ic.deleteSurroundingText(cur.length(), 0); ic.commitText(rewriteUndo, 1); ic.endBatchEdit();
        rewriteUndo = ""; rewriteRes = ""; rewriteAt = 0;
        refreshStrip();
    }

    // ---- typing

    void afterText() { if (shift == 1) shift = 0; autoCaps(); if (kb != null) kb.invalidate(); stripSoon(); schedulePause(); }

    private boolean wrote;                                        // something was written since the keyboard came up
    void commit(String s) {
        wrote = !password;
        InputConnection ic = getCurrentInputConnection();
        if (ic == null) return;
        if (!noLearn && !password) Typing.key(this, System.currentTimeMillis(), (s.equals(" ") || s.equals(".") || s.equals(",") || s.equals("!") || s.equals("?") || s.equals(":") || s.equals(";")) && !wordBefore().isEmpty());
        if ((ctrl || alt) && s.length() == 1) {                                  // Termux: Ctrl or Alt held for this one key
            int kc = KeyEvent.keyCodeFromString("KEYCODE_" + s.toUpperCase(Locale.ROOT));
            if (kc > 0) { sendKey(kc); return; }
        }
        if (prose() && s.length() == 1 && layer == 0) {                                 // punctuation: a second space is ". ", a suggestion's space comes off before , . ! ? : ;, and (kbTypo) quotes and …
            KbText.Edit e = KbText.punct(lineBefore(), s, lang, sp.getBoolean("kbTypo", false));
            if (e != null) {
                if (s.equals(" ")) { ic.deleteSurroundingText(1, 0); commit("."); commit(" "); return; }
                if (".,;:!?".contains(s)) ic.deleteSurroundingText(e.del, 0);          // then the key goes on as usual
                else { ic.beginBatchEdit(); ic.deleteSurroundingText(e.del, 0); ic.commitText(e.ins, 1); ic.endBatchEdit(); afterText(); return; }
            }
        }
        boolean up = shift != 0 && layer == 0 && s.length() == 1 && Character.isLetter(s.charAt(0));
        String out = up ? s.toUpperCase(Locale.getDefault()) : s;
        if (s.equals(" ") || s.equals(".") || s.equals(",") || s.equals("!") || s.equals("?") || s.equals(":") || s.equals(";")) {
            fixWord();
            autoCorrect();
            String ww = wordBefore();
            if (!ww.isEmpty()) {
                String ln = lineBefore(), pre = ln.substring(0, Math.max(0, ln.length() - ww.length()));
                String[] cx = KbPredict.context(pre);
                learnPair(cx[0], cx[1], ww);
                learnProper(ww, cx[1].equals(KbPredict.START));
            }
            learn(ww);
        }
        ic.commitText(out, 1);
        if (s.equals(".") || s.equals("!") || s.equals("?")) { if (shift != 2) shift = 1; if (kb != null) kb.invalidate(); stripSoon(); }
        else afterText();
        if (shift == 1 && !(s.equals(".") || s.equals("!") || s.equals("?"))) { shift = 0; autoCaps(); if (kb != null) kb.invalidate(); }
    }

    /** prose fields only: not a password, address, number or Termux field, and the setting is on (kbPunct, on by default) */
    boolean prose() {
        return sp.getBoolean("kbPunct", true) && !password && !email && !numeric && !termux && info != null && (info.inputType & InputType.TYPE_MASK_CLASS) == InputType.TYPE_CLASS_TEXT;
    }

    /** the finished word as a contraction ("dont" to "don't", "i" to "I") or, in German, with its umlauts ("koennen" to "können"); backspace right after puts back what was typed */
    void fixWord() {
        if (!prose()) return;
        InputConnection ic = getCurrentInputConnection();
        String w = wordBefore();
        if (ic == null || w.isEmpty()) return;
        String fx = KbText.fix(w, lang);
        if (fx == null && lang == 1 && !known(w)) fx = KbText.umlaut(w, Dict.of(this, 1).rank);
        if (fx == null || fx.equals(w)) return;
        synchronized (TnKeyboard.class) { loadRejects(this); if (rejectPairs.contains(Dict.fold(w) + "\t" + Dict.fold(fx)) && !fx.equals("I")) return; }
        ic.beginBatchEdit(); ic.deleteSurroundingText(w.length(), 0); ic.commitText(fx, 1); ic.endBatchEdit();
        autoOrig = w; autoNew = fx; autoAt = System.currentTimeMillis();
    }

    /** a key down and up with Ctrl or Alt held when they are armed (they let go after the key) */
    void sendKey(int code) {
        InputConnection ic = getCurrentInputConnection();
        if (ic == null) return;
        long t = android.os.SystemClock.uptimeMillis();
        int meta = (ctrl ? KeyEvent.META_CTRL_ON | KeyEvent.META_CTRL_LEFT_ON : 0) | (alt ? KeyEvent.META_ALT_ON | KeyEvent.META_ALT_LEFT_ON : 0);
        ic.sendKeyEvent(new KeyEvent(t, t, KeyEvent.ACTION_DOWN, code, 0, meta));
        ic.sendKeyEvent(new KeyEvent(t, t, KeyEvent.ACTION_UP, code, 0, meta));
        ctrl = false; alt = false;
        if (kb != null) kb.invalidate();
    }

    /** word-by-word selection (Ctrl+Shift+Left/Right) for backspace swipe-delete */
    void sendWordSelect(int code) {
        InputConnection ic = getCurrentInputConnection();
        if (ic == null) return;
        long t = android.os.SystemClock.uptimeMillis();
        int meta = KeyEvent.META_SHIFT_ON | KeyEvent.META_SHIFT_LEFT_ON | KeyEvent.META_CTRL_ON | KeyEvent.META_CTRL_LEFT_ON;
        ic.sendKeyEvent(new KeyEvent(t, t, KeyEvent.ACTION_DOWN, code, 0, meta));
        ic.sendKeyEvent(new KeyEvent(t, t, KeyEvent.ACTION_UP, code, 0, meta));
    }

    void del() {
        if (written != null) written.deleted();
        InputConnection ic = getCurrentInputConnection();
        if (ic == null) return;
        if (undoAuto()) return;
        CharSequence sel = ic.getSelectedText(0);
        if (sel != null && sel.length() > 0) {
            if (sel.length() >= 2 && !password) { delUndo = sel.toString(); delUndoAt = System.currentTimeMillis(); }
            ic.commitText("", 1);
        } else sendDownUpKeyEvents(KeyEvent.KEYCODE_DEL);
        autoCaps(); if (kb != null) kb.invalidate(); stripSoon();
    }

    void enter() {
        InputConnection ic = getCurrentInputConnection();
        if (ic == null || info == null) return;
        int a = info.imeOptions & EditorInfo.IME_MASK_ACTION;
        if ((info.imeOptions & EditorInfo.IME_FLAG_NO_ENTER_ACTION) == 0 && a != EditorInfo.IME_ACTION_NONE && a != EditorInfo.IME_ACTION_UNSPECIFIED) ic.performEditorAction(a);
        else sendDownUpKeyEvents(KeyEvent.KEYCODE_ENTER);
        learn(wordBefore());
        shift = shift == 2 ? 2 : 0; autoCaps(); if (kb != null) kb.invalidate(); refreshStrip();
    }

    /** the last keyboard (Gboard, usually); else Android's picker */
    void switchAway() {
        try {
            InputMethodManager imm = (InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);
            android.os.IBinder tok = getWindow().getWindow().getAttributes().token;
            if (!imm.switchToLastInputMethod(tok)) imm.showInputMethodPicker();
        } catch (Throwable t) { }
    }

    // ================================================================ the keys

    final class KbView extends View {
        final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG), tp = new Paint(Paint.ANTI_ALIAS_FLAG);
        final ArrayList<ArrayList<Key>> rows = new ArrayList<ArrayList<Key>>();
        final SparseArray<Key> down = new SparseArray<Key>();       // pointer id -> the key it is on
        final SparseArray<float[]> downAt = new SparseArray<float[]>();
        final Path path = new Path();
        Key popFor; String popChars = ""; int popSel; boolean popUp;
        Key repeat;
        final Runnable repeater = new Runnable() { public void run() { if (repeat != null && repeat.kind == DEL) { repeaterRan = true; del(); h.postDelayed(this, 45); } } };
        final Runnable longPress = new Runnable() { public void run() { Key k = lastDown; if (k != null && down.indexOfValue(k) >= 0) openPopup(k); } };
        Key lastDown;
        float spaceStartX, spaceLastX, delStartX, delLastX; boolean cursorMode, selMode;

        KbView(Context c) {
            super(c);
            tp.setTypeface(MetroShade.code(c));
            tp.setTextAlign(Paint.Align.CENTER);
            build();
        }

        boolean emojiMode; int ecat = 1; float escroll, gridBottom; float normalH; final Paint ep = new Paint(Paint.ANTI_ALIAS_FLAG);
        boolean gridTouch, gridMoved; float gy0, gscroll0; int gridPtr = -1;

        ArrayList<String> emojiList() {
            if (ecat == 0) { ArrayList<String> L = new ArrayList<String>(); for (String x : sp.getString("kbEmoji", "").split(" ")) if (!x.isEmpty()) L.add(x); return L; }
            return Emoji.tab(ecat);
        }

        void build() {
            rows.clear();
            if (emojiMode) {                                               // the panel: the tabs along the bottom, the grid above them
                ArrayList<Key> t = new ArrayList<Key>();
                t.add(new Key("ABC", "", LETTERS, 1.2f));
                for (int i = 0; i < Emoji.TAB.length; i++) { Key k = new Key(Emoji.TAB[i], "", ECAT, 1f); k.code = i; t.add(k); }
                t.add(new Key("\u232b", "", DEL, 1.2f));
                rows.add(t);
                return;
            }
            boolean nr = sp.getBoolean("kbNumRow", false);
            if (termux && layer != 3) {                                       // Termux: the keys a terminal needs
                ArrayList<Key> tr = new ArrayList<Key>();
                String[][] t = {{"esc", "" + KeyEvent.KEYCODE_ESCAPE}, {"tab", "" + KeyEvent.KEYCODE_TAB}};
                for (String[] x : t) { Key k = new Key(x[0], "", SEND, 1.2f); k.code = Integer.parseInt(x[1]); k.small = true; tr.add(k); }
                Key c1 = new Key("ctrl", "ctrl", MOD, 1.2f); c1.small = true; tr.add(c1);
                Key a1 = new Key("alt", "alt", MOD, 1.2f); a1.small = true; tr.add(a1);
                String[][] ar = {
                    {"\u2190", "" + KeyEvent.KEYCODE_DPAD_LEFT}, {"\u2193", "" + KeyEvent.KEYCODE_DPAD_DOWN}, {"\u2191", "" + KeyEvent.KEYCODE_DPAD_UP}, {"\u2192", "" + KeyEvent.KEYCODE_DPAD_RIGHT}
                };
                for (String[] x : ar) { Key k = new Key(x[0], "", SEND, 1f); k.code = Integer.parseInt(x[1]); k.small = true; tr.add(k); }
                for (Key k : chars("|~/-", 1)) { k.small = true; k.alt = ""; tr.add(k); }
                rows.add(tr);
            }
            if (layer == 3) {
                String ph = info != null && (info.inputType & InputType.TYPE_MASK_CLASS) == InputType.TYPE_CLASS_PHONE ? "+*#" : ",.-";
                String[][] g = {{"1", "2", "3"}, {"4", "5", "6"}, {"7", "8", "9"}};
                for (String[] r : g) { ArrayList<Key> row = new ArrayList<Key>(); for (String s : r) row.add(new Key(s, s, CHAR, 1)); rows.add(row); }
                ArrayList<Key> last = new ArrayList<Key>();
                last.add(new Key(ph.substring(0, 1), ph.substring(0, 1), CHAR, 1)); last.add(new Key("0", "0", CHAR, 1)); last.add(new Key(ph.substring(1, 2), ph.substring(1, 2), CHAR, 1));
                rows.add(last);
                ArrayList<Key> act = new ArrayList<Key>();
                act.add(new Key("⌫", "", DEL, 1)); act.add(new Key("abc", "", LETTERS, 1)); act.add(new Key("↵", "", ENTER, 1));
                rows.add(act);
                return;
            }
            if (layer == 0) {
                if (nr) { ArrayList<Key> nrow = chars("1234567890", 1); for (Key k : nrow) k.small = true; rows.add(nrow); }
                ArrayList<Key> top = chars(german ? "qwertzuiop" : "qwertyuiop", 1);
                if (!nr) for (int i = 0; i < top.size(); i++) top.get(i).alt = "1234567890".charAt(i) + top.get(i).alt;   // no number row: the digit is the first of the long press
                rows.add(top);
                ArrayList<Key> r2 = chars("asdfghjkl", 1);
                rows.add(r2);
                ArrayList<Key> r3 = new ArrayList<Key>();
                r3.add(new Key("⇧", "", SHIFT, 1.5f));
                r3.addAll(chars(german ? "yxcvbnm" : "zxcvbnm", 1));
                r3.add(new Key("⌫", "", DEL, 1.5f));
                rows.add(r3);
            } else if (layer == 1) {
                rows.add(chars("1234567890", 1));
                rows.add(chars("@#$_&-+()/", 1));
                ArrayList<Key> r3 = new ArrayList<Key>();
                r3.add(new Key("=\\<", "", MORE, 1.5f));
                r3.addAll(chars("*\"':;!?", 1));
                r3.add(new Key("⌫", "", DEL, 1.5f));
                rows.add(r3);
            } else {
                rows.add(chars("~`|•√π÷×¶∆", 1));
                rows.add(chars("£€¥^°={}\\%", 1));
                ArrayList<Key> r3 = new ArrayList<Key>();
                r3.add(new Key("?123", "", MORE, 1.5f));
                r3.addAll(chars("[]<>§✓©", 1));
                r3.add(new Key("⌫", "", DEL, 1.5f));
                rows.add(r3);
            }
            ArrayList<Key> b = new ArrayList<Key>();
            b.add(new Key(layer == 0 ? "?123" : "abc", "", layer == 0 ? SYM : LETTERS, 1.4f));
            b.add(new Key("\ud83d\ude00", "", EMOJI, 1f));   // the emoji panel (a long press switches to the last keyboard, Gboard)
            b.add(new Key(",", ",", CHAR, 1f));
            b.add(new Key(Dict.LANGS[lang].toUpperCase(Locale.ROOT) + " \u00b7 space", " ", SPACE, 4f));
            b.add(new Key(".", ".", CHAR, 1f));
            if (email) b.add(new Key("@", "@", CHAR, 1f));
            b.add(new Key("↵", "", ENTER, 1.5f));
            rows.add(b);
        }

        ArrayList<Key> chars(String s, float w) {
            ArrayList<Key> r = new ArrayList<Key>();
            for (int i = 0; i < s.length(); i++) { String c = String.valueOf(s.charAt(i)); Key k = new Key(c, c, CHAR, w); k.alt = altFor(c); r.add(k); }
            return r;
        }

        float rowH(int i) {                                                 // the key height setting (kbHeight 0 small, 1 medium, 2 large)
            int hgt = Math.max(0, Math.min(2, sp.getInt("kbHeight", 1)));
            ArrayList<Key> r = rows.get(i);
            return (!r.isEmpty() && r.get(0).small ? new int[]{32, 36, 40}[hgt] : new int[]{46, 52, 58}[hgt]) * dp;
        }

        @Override protected void onMeasure(int ws, int hs) {
            float h = 6 * dp;
            for (int i = 0; i < rows.size(); i++) h += rowH(i);
            int cap = Math.round(getResources().getDisplayMetrics().heightPixels * 0.5f);
            if (emojiMode && normalH > 0) h = normalH;                         // the panel is as tall as the letters were
            else if (!emojiMode) normalH = h;
            setMeasuredDimension(MeasureSpec.getSize(ws), Math.min(Math.round(h), cap));
        }

        void layout() {
            float W = getWidth(), H = getHeight(), tot = 0;
            if (emojiMode) {                                                   // one row of tabs at the bottom
                float rh = rowH(0), y = H - rh - 3 * dp, sum = 0;
                ArrayList<Key> row = rows.get(0);
                for (Key k : row) sum += k.w;
                float unit = (W - 4 * dp) / sum, x = 2 * dp;
                for (Key k : row) { k.r.set(x + 2.5f * dp, y + 2.5f * dp, x + k.w * unit - 2.5f * dp, y + rh - 2.5f * dp); x += k.w * unit; }
                gridBottom = y;
                return;
            }
            for (int i = 0; i < rows.size(); i++) tot += rowH(i);
            float sc = (H - 6 * dp) / tot, y = 3 * dp;
            for (int i = 0; i < rows.size(); i++) {
                ArrayList<Key> row = rows.get(i);
                float rh = rowH(i) * sc, sum = 0;
                for (Key k : row) sum += k.w;
                boolean inset = layer == 0 && row.size() == 9;
                float pad = inset ? 0.5f * (W - 4 * dp) / (sum + 1) : 0;
                float unit = (W - 4 * dp - 2 * pad) / sum, x = 2 * dp + pad;
                for (Key k : row) { k.r.set(x + 2.5f * dp, y + 2.5f * dp, x + k.w * unit - 2.5f * dp, y + rh - 2.5f * dp); x += k.w * unit; }
                y += rh;
            }
        }

        void cutPath(RectF q, float k) {
            path.reset();
            path.moveTo(q.left, q.top); path.lineTo(q.right - k, q.top); path.lineTo(q.right, q.top + k);
            path.lineTo(q.right, q.bottom); path.lineTo(q.left + k, q.bottom); path.lineTo(q.left, q.bottom - k); path.close();
        }

        int emojiCols() { return Math.max(6, Math.round(getWidth() / (48 * dp))); }

        void drawGrid(Canvas c) {
            ArrayList<String> L = emojiList();
            int cols = emojiCols(); float cs = getWidth() / (float) cols, top = 3 * dp, gh = gridBottom - top;
            if (L.isEmpty()) { tp.setStyle(Paint.Style.FILL); tp.setColor(Metro.DIM); tp.setTextSize(12 * dp); c.drawText("nothing here yet: pick some", getWidth() / 2f, top + gh / 2, tp); return; }
            int rowsN = (L.size() + cols - 1) / cols;
            float content = rowsN * cs, maxS = Math.max(0, content - gh);
            escroll = Math.max(0, Math.min(maxS, escroll));
            ep.setTextAlign(Paint.Align.CENTER); ep.setTextSize(cs * 0.55f);
            c.save(); c.clipRect(0, top, getWidth(), gridBottom);
            int r0 = Math.max(0, (int) (escroll / cs)), r1 = Math.min(rowsN - 1, (int) ((escroll + gh) / cs));
            for (int r = r0; r <= r1; r++) for (int q = 0; q < cols; q++) {
                int i = r * cols + q;
                if (i >= L.size()) break;
                float cx = q * cs + cs / 2, cy = top + r * cs - escroll + cs / 2;
                c.drawText(L.get(i), cx, cy + ep.getTextSize() * 0.35f, ep);
            }
            c.restore();
            if (maxS > 0) {
                p.setStyle(Paint.Style.FILL);
                p.setColor(HomeTimeline.withA(Metro.ACCENT, 0x60));
                float th = Math.max(12 * dp, gh * gh / content), ty = top + (gh - th) * (escroll / maxS);
                c.drawRect(getWidth() - 3 * dp, ty, getWidth() - dp, ty + th, p);
            }
        }

        /** the emoji at a point of the grid, or null */
        String emojiAt(float x, float y) {
            if (y < 3 * dp || y >= gridBottom) return null;
            ArrayList<String> L = emojiList();
            int cols = emojiCols(); float cs = getWidth() / (float) cols;
            int i = (int) ((y - 3 * dp + escroll) / cs) * cols + (int) (x / cs);
            return i >= 0 && i < L.size() && x >= 0 && x < getWidth() ? L.get(i) : null;
        }

        @Override protected void onDraw(Canvas c) {
            layout();
            if (emojiMode) drawGrid(c);
            for (ArrayList<Key> row : rows) for (Key k : row) {
                boolean on = down.indexOfValue(k) >= 0 || (k.kind == ECAT && emojiMode && k.code == ecat), special = k.kind != CHAR && k.kind != SPACE;
                RectF r = k.r;
                cutPath(r, 6 * dp);
                p.setStyle(Paint.Style.FILL); p.setColor(on ? HomeTimeline.withA(Metro.ACCENT, 0x33) : 0xFF000000); c.drawPath(path, p);
                int keyBorder = on || ((k.kind == MOD) && (k.out.equals("ctrl") ? ctrl : alt)) ? Metro.ACCENT
                        : k.kind == ENTER ? HomeData.CYAN
                        : k.kind == SHIFT && shift != 0 ? HomeData.VIOLET
                        : k.kind == DEL ? HomeTimeline.withA(HomeData.RED, 0x88)
                        : (k.kind == SYM || k.kind == LETTERS || k.kind == MORE) ? HomeTimeline.withA(HomeData.BLUE, 0x88)
                        : 0xFF1A2034;
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeWidth(Math.max(1f, (k.kind == ENTER ? 1.4f : 1f) * dp));
                p.setColor(k.kind == SPACE && cursorMode ? HomeData.CYAN : keyBorder);
                c.drawPath(path, p);
                if (k.kind == SPACE && !cursorMode) {
                    p.setStyle(Paint.Style.FILL); p.setColor(HomeTimeline.withA(HomeData.CYAN, 0xAA));
                    c.drawRect(r.centerX() - 12 * dp, r.bottom - 3.5f * dp, r.centerX() + 12 * dp, r.bottom - 2 * dp, p);
                }
                String t = k.kind == SPACE && cursorMode ? "\u25c0 CURSOR \u25b6" : k.label;
                if (k.kind == CHAR && layer == 0 && shift != 0 && t.length() == 1) t = t.toUpperCase(Locale.getDefault());
                tp.setStyle(Paint.Style.FILL);
                boolean armed = k.kind == MOD && (k.out.equals("ctrl") ? ctrl : alt);
                int keyFg = armed ? Metro.ACCENT
                        : k.kind == ENTER ? HomeData.CYAN
                        : k.kind == SHIFT ? HomeData.VIOLET
                        : k.kind == DEL ? HomeData.RED
                        : (k.kind == SYM || k.kind == LETTERS || k.kind == MORE) ? HomeData.BLUE
                        : k.kind == SPACE ? (cursorMode ? HomeData.CYAN : Metro.DIM)
                        : special ? Metro.SUB : Metro.TEXT;
                tp.setColor(keyFg);
                float size = k.kind == SPACE ? 11 : (k.kind == ECAT || k.kind == EMOJI) ? 20 : t.length() > 2 ? 12 : k.small ? 14 : 19;
                if (k.kind == ECAT || k.kind == EMOJI) {
                    ep.setTextAlign(Paint.Align.CENTER);
                    ep.setTextSize(size * dp);
                    c.drawText(t, r.centerX(), r.centerY() + ep.getTextSize() * 0.35f, ep);
                    continue;
                }
                tp.setTextSize(size * dp);
                c.drawText(t, r.centerX(), r.centerY() + tp.getTextSize() * 0.35f, tp);
                if (k.kind == SHIFT && shift == 2) {
                    p.setStyle(Paint.Style.FILL);
                    p.setColor(Metro.ACCENT);
                    c.drawRect(r.centerX() - 8 * dp, r.bottom - 6 * dp, r.centerX() + 8 * dp, r.bottom - 4 * dp, p);
                }
                if (k.alt.length() > 0 && k.kind == CHAR && !on) { tp.setTextSize(10 * dp); tp.setColor(Metro.DIM); c.drawText(k.alt.substring(0, 1), r.right - 7 * dp, r.top + 11 * dp, tp); }
            }
            if (!popUp && !password && !emojiMode && down.size() == 1 && Prefs.bool(sp, "kbPreview", true)) {
                Key pk = down.valueAt(0);
                if (pk != null && pk.kind == CHAR && pk.label.length() == 1) {
                    float pw = 38 * dp, ph = 46 * dp;
                    float px0 = Math.max(2 * dp, Math.min(getWidth() - pw - 2 * dp, pk.r.centerX() - pw / 2f));
                    float py0 = Math.max(2 * dp, pk.r.top - ph - 6 * dp);
                    RectF q = new RectF(px0, py0, px0 + pw, py0 + ph);
                    cutPath(q, 6 * dp);
                    p.setStyle(Paint.Style.FILL); p.setColor(0xFF000000); c.drawPath(path, p);
                    p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(Math.max(1.5f, 1.5f * dp)); p.setColor(Metro.ACCENT); c.drawPath(path, p);
                    String pt = (layer == 0 && shift != 0) ? pk.label.toUpperCase(Locale.getDefault()) : pk.label;
                    tp.setStyle(Paint.Style.FILL); tp.setColor(Metro.TEXT); tp.setTextSize(22 * dp);
                    c.drawText(pt, q.centerX(), q.centerY() + tp.getTextSize() * 0.35f, tp);
                }
            }
            if (popUp && popFor != null) {                                    // the accents above the key
                float cw = 38 * dp, w = cw * popChars.length(), x0 = Math.max(2 * dp, Math.min(getWidth() - w - 2 * dp, popFor.r.centerX() - w / 2)), y0 = popFor.r.top - 50 * dp;
                if (y0 < 0) y0 = 0;
                RectF q = new RectF(x0, y0, x0 + w, y0 + 46 * dp);
                cutPath(q, 6 * dp);
                p.setStyle(Paint.Style.FILL); p.setColor(0xFF000000); c.drawPath(path, p);
                p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(Math.max(1f, 1.5f * dp)); p.setColor(Metro.ACCENT); c.drawPath(path, p);
                for (int i = 0; i < popChars.length(); i++) {
                    if (i == popSel) {
                        p.setStyle(Paint.Style.FILL);
                        p.setColor(HomeTimeline.withA(Metro.ACCENT, 0x55));
                        c.drawRect(x0 + i * cw + dp, y0 + dp, x0 + (i + 1) * cw - dp, y0 + 46 * dp - dp, p);
                    }
                    String t = String.valueOf(popChars.charAt(i));
                    if (shift != 0 && layer == 0) t = t.toUpperCase(Locale.getDefault());
                    tp.setStyle(Paint.Style.FILL); tp.setColor(i == popSel ? Metro.TEXT : Metro.SUB); tp.setTextSize(21 * dp);
                    c.drawText(t, x0 + i * cw + cw / 2, y0 + 30 * dp, tp);
                }
                popX0 = x0; popCw = cw;
            }
        }
        float popX0, popCw;

        // ---- where the fingers really land (Thumb)
        private final ArrayList<Object[]> touches = new ArrayList<Object[]>(); private Object[] dropped; private final StringBuilder word = new StringBuilder(); private long wordAt, droppedAt;
        private boolean letter(Key k) { return k != null && k.kind == CHAR && k.out.length() == 1 && k.out.charAt(0) >= 'a' && k.out.charAt(0) <= 'z'; }
        private boolean thumbs() { return layer == 0 && !noLearn && !password && !emojiMode && Thumb.on(TnKeyboard.this); }
        /** the key a new touch was meant for: the one drawn there, or near its edge a neighbour that fits better */
        private Key meant(float x, float y) {
            Key hit = keyAt(x, y); if (!letter(hit) || !thumbs()) return hit;
            float hx = (x - hit.r.centerX()) / hit.r.width(), hy = (y - hit.r.centerY()) / hit.r.height(); if (Math.abs(hx) < Thumb.CORE_X && Math.abs(hy) < Thumb.CORE_Y) return hit;
            ArrayList<Key> L = new ArrayList<Key>(); for (ArrayList<Key> row : rows) for (Key k : row) if (letter(k)) L.add(k);
            char[] c = new char[L.size()]; float[] dx = new float[c.length], dy = new float[c.length]; for (int i = 0; i < c.length; i++) { Key k = L.get(i); c[i] = k.out.charAt(0); dx[i] = (x - k.r.centerX()) / k.r.width(); dy[i] = (y - k.r.centerY()) / k.r.height(); }
            Dict d = Dict.cache[lang]; double[] next = null;
            if (d != null && System.currentTimeMillis() - wordAt < 4000) synchronized (TnKeyboard.class) { next = Thumb.next(c, word.toString(), d.f, words); }
            return L.get(Thumb.at(c, dx, dy, L.indexOf(hit), Thumb.own(TnKeyboard.this), next));
        }
        /** a key was pressed at that place: what it says of the fingers is learnt once the word stands, or when it is put right */
        private void noted(Key k, float[] at) {
            long now = System.currentTimeMillis(); if (!thumbs()) { forgetWord(); return; }
            if (k.kind == DEL) { dropped = touches.isEmpty() ? null : touches.remove(touches.size() - 1); droppedAt = now; if (word.length() > 0) word.setLength(word.length() - 1); wordAt = now; return; }
            if (k.kind == SPACE || k.kind == ENTER || k.kind == CHAR && !letter(k)) { if (autoNew.isEmpty() || now - autoAt > 1000) for (Object[] t : touches) Thumb.learn(TnKeyboard.this, (Character) t[0], (Float) t[1], (Float) t[2]); forgetWord(); wordAt = now; return; }
            if (!letter(k) || at == null) return;
            if (dropped != null && now - droppedAt < 3000 && (Character) dropped[0] != k.out.charAt(0)) Thumb.learn(TnKeyboard.this, k.out.charAt(0), ((Float) dropped[3] - k.r.centerX()) / k.r.width(), ((Float) dropped[4] - k.r.centerY()) / k.r.height());
            dropped = null; word.append(k.out); wordAt = now;
            touches.add(new Object[]{k.out.charAt(0), (at[0] - k.r.centerX()) / k.r.width(), (at[1] - k.r.centerY()) / k.r.height(), at[0], at[1]}); if (touches.size() > 40) touches.remove(0);
        }
        void forgetWord() { touches.clear(); dropped = null; word.setLength(0); wordAt = 0; }

        Key keyAt(float x, float y) {
            Key near = null; float best = 1e9f;
            for (ArrayList<Key> row : rows) for (Key k : row) {
                if (k.r.contains(x, y)) return k;
                float dx = Math.max(Math.max(k.r.left - x, 0), x - k.r.right), dy = Math.max(Math.max(k.r.top - y, 0), y - k.r.bottom), d = dx * dx + dy * dy;
                if (d < best) { best = d; near = k; }
            }
            return best < (14 * dp) * (14 * dp) ? near : null;
        }

        void openPopup(Key k) {
            String a = k.kind == CHAR ? k.alt : "";
            if (k.kind == EMOJI) { switchAway(); return; }
            if (k.kind == SPACE) {
                lang = (lang + 1) % 3;
                german = lang == 1;
                sp.edit().putInt("kbLang", lang).apply();
                build();
                down.clear();
                performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
                invalidate();
                return;
            }
            if (a.isEmpty()) return;
            popFor = k; popChars = a; popSel = 0; popUp = true; performHapticFeedback(HapticFeedbackConstants.LONG_PRESS); invalidate();
        }

        /** the emoji grid: a drag scrolls, a tap on one types it; returns true when the touch was the grid's */
        boolean gridEvent(MotionEvent e) {
            int act = e.getActionMasked(), idx = e.getActionIndex();
            if (act == MotionEvent.ACTION_DOWN && e.getY(idx) < gridBottom) { gridTouch = true; gridMoved = false; gy0 = e.getY(); gscroll0 = escroll; gridPtr = e.getPointerId(idx); return true; }
            if (!gridTouch) return false;
            if (act == MotionEvent.ACTION_MOVE) {
                float dy = e.getY() - gy0;
                if (Math.abs(dy) > 8 * dp) gridMoved = true;
                if (gridMoved) { escroll = gscroll0 - dy; invalidate(); }
                return true;
            }
            if (act == MotionEvent.ACTION_UP || act == MotionEvent.ACTION_CANCEL) {
                gridTouch = false;
                if (act == MotionEvent.ACTION_UP && !gridMoved) {
                    String em = emojiAt(e.getX(), e.getY());
                    if (em != null) {
                        performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
                        insert(em);
                        ArrayList<String> r = new ArrayList<String>();
                        for (String x : sp.getString("kbEmoji", "").split(" ")) if (!x.isEmpty()) r.add(x);
                        sp.edit().putString("kbEmoji", android.text.TextUtils.join(" ", Emoji.recent(r, em, 24))).apply();
                    }
                }
                invalidate();
                return true;
            }
            return true;
        }

        @Override public boolean onTouchEvent(MotionEvent e) {
            if (emojiMode && gridEvent(e)) return true;
            int act = e.getActionMasked(), idx = e.getActionIndex(), id = e.getPointerId(idx);
            switch (act) {
                case MotionEvent.ACTION_DOWN: case MotionEvent.ACTION_POINTER_DOWN: {
                    Key k = meant(e.getX(idx), e.getY(idx));
                    if (k == null) return true;
                    down.put(id, k); downAt.put(id, new float[]{e.getX(idx), e.getY(idx)});
                    lastDown = k;
                    performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
                    if (k.kind == SPACE) { spaceStartX = e.getX(idx); spaceLastX = spaceStartX; cursorMode = false; }
                    if (k.kind == DEL) { repeat = k; repeaterRan = false; selMode = false; delStartX = e.getX(idx); delLastX = delStartX; h.postDelayed(repeater, 420); }
                    else if ((k.kind == CHAR && !k.alt.isEmpty()) || k.kind == SPACE || k.kind == EMOJI) h.postDelayed(longPress, 380);
                    invalidate();
                    return true;
                }
                case MotionEvent.ACTION_MOVE: {
                    for (int i = 0; i < e.getPointerCount(); i++) {
                        int pid = e.getPointerId(i); Key k = down.get(pid);
                        if (k == null) continue;
                        if (popUp && k == popFor) {                              // sliding along the accents
                            int s = (int) ((e.getX(i) - popX0) / popCw);
                            s = Math.max(0, Math.min(popChars.length() - 1, s));
                            if (s != popSel) { popSel = s; performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK); invalidate(); }
                            continue;
                        }
                        if (k.kind == SPACE) {                                     // a swipe along the space bar moves the cursor
                            float x = e.getX(i);
                            if (!cursorMode && Math.abs(x - spaceStartX) > 12 * dp) { cursorMode = true; h.removeCallbacks(longPress); spaceLastX = x; invalidate(); }
                            if (cursorMode) {
                                int steps = (int) ((x - spaceLastX) / (10 * dp));
                                for (int n = 0; n < Math.abs(steps); n++) sendDownUpKeyEvents(steps > 0 ? KeyEvent.KEYCODE_DPAD_RIGHT : KeyEvent.KEYCODE_DPAD_LEFT);
                                if (steps != 0) { spaceLastX += steps * 10 * dp; performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK); refreshStrip(); }
                                continue;
                            }
                        }
                        if (k.kind == DEL) {                                       // swipe left on backspace selects word-by-word and deletes on release (with UNDO DELETE)
                            float x = e.getX(i);
                            if (!selMode && delStartX - x > 18 * dp) { selMode = true; h.removeCallbacks(repeater); repeat = null; delLastX = x; }
                            if (selMode) {
                                int steps = (int) ((delLastX - x) / (26 * dp));
                                for (int n = 0; n < Math.abs(steps); n++) sendWordSelect(steps > 0 ? KeyEvent.KEYCODE_DPAD_LEFT : KeyEvent.KEYCODE_DPAD_RIGHT);
                                if (steps != 0) { delLastX -= steps * 26 * dp; performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK); }
                                continue;
                            }
                        }
                        Key nk = keyAt(e.getX(i), e.getY(i));
                        float[] from = downAt.get(pid);
                        if (nk != null && nk != k && !k.r.contains(e.getX(i), e.getY(i)) && (from == null || nk != keyAt(from[0], from[1]))) {   // slid off onto another key: that one counts
                            h.removeCallbacks(longPress); h.removeCallbacks(repeater); repeat = null;
                            down.put(pid, nk); downAt.put(pid, new float[]{e.getX(i), e.getY(i)}); lastDown = nk; invalidate();
                        }
                    }
                    return true;
                }
                case MotionEvent.ACTION_UP: case MotionEvent.ACTION_POINTER_UP: {
                    Key k = down.get(id);
                    float[] at = downAt.get(id); down.remove(id); downAt.remove(id);
                    h.removeCallbacks(longPress);
                    if (k == null) { invalidate(); return true; }
                    if (k.kind == SPACE && cursorMode) { cursorMode = false; forgetWord(); refreshStrip(); invalidate(); return true; }
                    if (k.kind == DEL && selMode) { selMode = false; del(); invalidate(); return true; }
                    if (k.kind == DEL) { h.removeCallbacks(repeater); boolean rep = repeat == k && repeaterRan; repeat = null; repeaterRan = false; if (!rep) { del(); noted(k, at); } else forgetWord(); invalidate(); return true; }
                    if (popUp && k == popFor) {
                        String s = String.valueOf(popChars.charAt(popSel));
                        popUp = false;
                        popFor = null; forgetWord();
                        commit(shift != 0 && layer == 0 ? s.toUpperCase(Locale.getDefault()) : s);
                        invalidate();
                        return true;
                    }
                    press(k); noted(k, at);
                    invalidate();
                    return true;
                }
                case MotionEvent.ACTION_CANCEL:
                    h.removeCallbacks(longPress); h.removeCallbacks(repeater); repeat = null; down.clear(); downAt.clear(); popUp = false; popFor = null; invalidate();
                    return true;
            }
            return true;
        }
        boolean repeaterRan;

        void press(Key k) {
            switch (k.kind) {
                case CHAR: commit(k.out); break;
                case SPACE: {
                    InputConnection ic = getCurrentInputConnection();
                    CharSequence b = ic == null ? null : ic.getTextBeforeCursor(2, 0);
                    // a second space is a full stop
                    if (b != null && b.length() == 2 && b.charAt(1) == ' ' && Character.isLetterOrDigit(b.charAt(0)) && sp.getBoolean("kbDotSpace", true) && !numeric) {
                        ic.deleteSurroundingText(1, 0);
                        commit(". ");
                        shift = shift == 2 ? 2 : 1;
                        invalidate();
                    }
                    else commit(" ");
                    break;
                }
                case SHIFT: shift = shift == 0 ? 1 : shift == 1 ? 2 : 0; break;
                case SYM: layer = 1; build(); break;
                case MORE: layer = layer == 1 ? 2 : 1; build(); break;
                case LETTERS: emojiMode = false; layer = 0; build(); requestLayout(); autoCaps(); break;
                case EMOJI: emojiMode = true; ecat = sp.getString("kbEmoji", "").isEmpty() ? 1 : 0; escroll = 0; build(); requestLayout(); break;
                case ECAT: ecat = k.code; escroll = 0; break;
                case SEND: sendKey(k.code); break;
                case MOD: if (k.out.equals("ctrl")) ctrl = !ctrl; else alt = !alt; break;
                case ENTER: enter(); break;
                case SWITCH: switchAway(); break;
            }
            invalidate();
        }
    }

    @Override public void onDestroy() {
        voice.stop(null);
        synchronized (TnKeyboard.class) { saveWords(this); }
        Typing.save(this);
        super.onDestroy();
    }
}
