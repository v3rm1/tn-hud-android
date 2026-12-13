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
 * cursor with the model on the phone, with an UNDO for the next twenty seconds. No dictionary, no autocorrect, no swipe typing: it is a plain,
 * fast keyboard that learns your words.
 *
 * Getting back to Gboard: the key left of the comma switches to the last keyboard, SYS has a "keys" line that switches both ways, and a keyboard that
 * restarts three times in a minute puts Gboard back through Shizuku (setting kbGuard).
 */
public class TnKeyboard extends InputMethodService {
    static final String ID = "com.tokyonight.hud.live/.TnKeyboard";
    static final String GBOARD = "com.google.android.inputmethod.latin/com.android.inputmethod.latin.LatinIME";

    static final int CHAR = 0, SHIFT = 1, DEL = 2, SYM = 3, ENTER = 4, SPACE = 5, SWITCH = 6, LETTERS = 7, MORE = 8, SEND = 9, MOD = 10;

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
        ALT.put("0", "°"); ALT.put("1", "½"); ALT.put("$", "€£¥"); ALT.put("%", "‰"); ALT.put("=", "≠≈±");
    }

    SharedPreferences sp;
    KbView kb; LinearLayout strip; HorizontalScrollView stripScroll; LinearLayout stripBox;
    final Handler h = new Handler(Looper.getMainLooper());
    EditorInfo info; boolean password, noLearn, numeric, email;
    int layer;                       // 0 letters, 1 symbols, 2 more symbols, 3 number pad
    int shift;                       // 0 off, 1 once, 2 caps lock
    boolean german, termux, ctrl, alt;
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
            try { c.startActivity(new android.content.Intent(android.provider.Settings.ACTION_INPUT_METHOD_SETTINGS).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)); } catch (Throwable ignored) { }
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
        german = sp.getInt("kbLang", 0) == 1;
        guard();
        loadWords();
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
            new Thread(new Runnable() { public void run() { Priv.run("ime set " + GBOARD + " 2>&1"); } }).start();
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
            java.util.Collections.sort(L, new java.util.Comparator<java.util.Map.Entry<String, Integer>>() { public int compare(java.util.Map.Entry<String, Integer> a, java.util.Map.Entry<String, Integer> b) { return b.getValue() - a.getValue(); } });
            words.clear();
            for (int i = 0; i < 3000 && i < L.size(); i++) words.put(L.get(i).getKey(), L.get(i).getValue());
        }
        StringBuilder b = new StringBuilder();
        for (java.util.Map.Entry<String, Integer> e : words.entrySet()) b.append(e.getKey()).append('\t').append(e.getValue()).append('\n');
        Prefs.of(c).edit().putString("kbWords", b.toString()).apply();
    }

    /** a finished word is learnt (letters only, two or more) */
    void learn(String w) {
        if (noLearn || password || w == null || w.length() < 2 || !w.matches("\\p{L}[\\p{L}'\\u2019-]*")) return;
        String k = w.toLowerCase(Locale.getDefault());
        synchronized (TnKeyboard.class) { Integer n = words(this).get(k); words.put(k, n == null ? 1 : Math.min(n + 1, 1000)); if (++sinceSave >= 25) { sinceSave = 0; saveWords(this); } }
    }

    /** up to three words that start with what is typed, the commonest first (the typed word itself last when it is a word of yours) */
    ArrayList<String> candidates(String prefix) {
        ArrayList<String> out = new ArrayList<String>();
        if (prefix.length() < 1 || noLearn || password) return out;
        final String p = prefix.toLowerCase(Locale.getDefault());
        final HashMap<String, Integer> m;
        synchronized (TnKeyboard.class) { m = new HashMap<String, Integer>(words(this)); }
        ArrayList<String> L = new ArrayList<String>();
        for (String w : m.keySet()) if (w.startsWith(p) && !w.equals(p)) L.add(w);
        java.util.Collections.sort(L, new java.util.Comparator<String>() { public int compare(String a, String b) { return m.get(b) - m.get(a); } });
        for (String w : L) { if (out.size() >= 3) break; out.add(prefix.length() > 0 && Character.isUpperCase(prefix.charAt(0)) ? Character.toUpperCase(w.charAt(0)) + w.substring(1) : w); }
        return out;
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
        ctrl = false; alt = false;
        layer = numeric ? 3 : 0;
        shift = 0;
        autoCaps();
        inline.clear();
        if (kb != null) { kb.build(); kb.requestLayout(); kb.invalidate(); }
        loadContext();
        refreshStrip();
    }

    @Override public void onFinishInputView(boolean finishingInput) {
        super.onFinishInputView(finishingInput);
        synchronized (TnKeyboard.class) { saveWords(this); sinceSave = 0; }
        Typing.save(this);
        inline.clear();
    }

    @Override public void onUpdateSelection(int os, int oe, int ns, int ne, int cs, int ce) {
        super.onUpdateSelection(os, oe, ns, ne, cs, ce);
        refreshStrip();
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
            ViewStyle chip = new ViewStyle.Builder().setBackgroundColor(0xFF1A1B26).build();
            TextViewStyle title = new TextViewStyle.Builder().setTextColor(0xFFC0CAF5).setTextSize(14).build();
            TextViewStyle sub = new TextViewStyle.Builder().setTextColor(0xFF7A82AA).setTextSize(11).build();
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
        if (hold != null) t.setOnLongClickListener(new View.OnLongClickListener() { public boolean onLongClick(View v) { v.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS); hold.run(); return true; } });
        t.setText(text); t.setTextColor(col); t.setTypeface(MetroShade.mono(this)); t.setTextSize(14);
        t.setPadding(Math.round(12 * dp), 0, Math.round(12 * dp), 0);
        t.setGravity(android.view.Gravity.CENTER);
        t.setSingleLine(true);
        t.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { v.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP); tap.run(); } });
        return t;
    }

    String wordBefore() {
        InputConnection ic = getCurrentInputConnection();
        if (ic == null) return "";
        CharSequence b = ic.getTextBeforeCursor(40, 0);
        if (b == null) return "";
        int i = b.length();
        while (i > 0 && (Character.isLetter(b.charAt(i - 1)) || b.charAt(i - 1) == '\'' || b.charAt(i - 1) == '’' || b.charAt(i - 1) == '-')) i--;
        return b.subSequence(i, b.length()).toString();
    }

    void refreshStrip() {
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
        final InputConnection ic = getCurrentInputConnection();
        String w = wordBefore();
        final String line = lineBefore();
        final KbTools.Hit hit = numeric ? null : KbTools.hit(line);              // "=12*7" or "5 km in miles": the answer as a chip
        if (hit != null) stripBox.addView(chipView("= " + hit.text, HomeData.GREEN, new Runnable() { public void run() {
            InputConnection c2 = getCurrentInputConnection();
            if (c2 == null) return;
            c2.beginBatchEdit(); c2.deleteSurroundingText(hit.replace, 0); c2.commitText(hit.text, 1); c2.endBatchEdit();
            afterText();
        } }));
        ArrayList<String> L = candidates(w);
        for (final String c : L) stripBox.addView(chipView(c, Metro.TEXT, new Runnable() { public void run() { replaceWord(c + " "); } }));
        if (System.currentTimeMillis() - rewriteAt < 20000L && !rewriteUndo.isEmpty()) {
            stripBox.addView(chipView("UNDO", HomeData.ORANGE, new Runnable() { public void run() { undoRewrite(); } }));
        } else if (L.isEmpty() && hit == null) {
            boolean plain = !email && !numeric && !termux;
            if (plain && line.trim().isEmpty()) {                                    // nothing typed: replies Android offers here, then what the phone knows
                for (final String r : smartReplies()) stripBox.addView(chipView(r, Metro.TEXT, new Runnable() { public void run() { insert(r); } }));
                for (final String[] x : ctx) stripBox.addView(chipView(x[0], Metro.SUB, new Runnable() { public void run() { insert(x[1]); } }));
                stripBox.addView(chipView("DATE", Metro.DIM, new Runnable() { public void run() { insert(new java.text.SimpleDateFormat("d MMM yyyy", Locale.getDefault()).format(new java.util.Date())); } }));
                stripBox.addView(chipView("TIME", Metro.DIM, new Runnable() { public void run() { insert(new java.text.SimpleDateFormat("HH:mm", Locale.getDefault()).format(new java.util.Date())); } }));
            } else if (Ask.on(this) && ic != null && !termux) {
                CharSequence b = ic.getTextBeforeCursor(60, 0);
                if (b != null && b.toString().trim().length() >= 12) stripBox.addView(chipView("ASK \u203a rewrite", Metro.ACCENT, new Runnable() { public void run() { rewrite(ASK_REWRITE); } }, new Runnable() { public void run() { askMenu(); } }));
            }
        }
    }

    /** the text of the line before the cursor (up to 120 characters) */
    String lineBefore() {
        InputConnection ic = getCurrentInputConnection();
        if (ic == null) return "";
        CharSequence b = ic.getTextBeforeCursor(120, 0);
        if (b == null) return "";
        String t = b.toString();
        return t.substring(t.lastIndexOf('\n') + 1);
    }

    void insert(String text) {
        InputConnection ic = getCurrentInputConnection();
        if (ic == null) return;
        ic.commitText(text, 1);
        afterText();
    }

    /** the replies Android suggests for the newest conversation notification of the app being typed in, up to three */
    ArrayList<String> smartReplies() {
        ArrayList<String> out = new ArrayList<String>();
        try {
            String pkg = info == null ? null : info.packageName;
            if (pkg == null) return out;
            int best = -1; long at = -1;
            for (int i = 0; i < Link.nKey.length; i++) if (pkg.equals(i < Link.nPkg.length ? Link.nPkg[i] : null) && i < Link.nReply.length && Link.nReply[i]) {
                long w = i < Link.nWhen.length ? Link.nWhen[i] : 0;
                if (w >= at) { at = w; best = i; }
            }
            if (best >= 0) for (String r : Moments.replies(this, sp, best, null)) out.add(r);
        } catch (Throwable ignored) { }
        return out;
    }

    // ---- what the phone knows, as chips: your ETA, your free times, your home address (looked up off the main thread, kept 90 s)

    static volatile ArrayList<String[]> ctx = new ArrayList<String[]>(); static volatile long ctxAt; static volatile boolean ctxBusy;

    void loadContext() {
        long now = System.currentTimeMillis();
        if (ctxBusy || now - ctxAt < 90000L) return;
        ctxBusy = true; ctxAt = now;
        final Context c = getApplicationContext();
        new Thread(new Runnable() { public void run() {
            ArrayList<String[]> out = new ArrayList<String[]>();
            try {
                long t = System.currentTimeMillis();
                long[] eta = Moments.navEta();
                if (eta != null) out.add(new String[]{"ETA", "I'll be there in " + eta[1] + " min (" + Day.hm(eta[0]) + ")"});
                else {
                    Moments.Leave lv = Moments.leave(c, HudBus.data, false);
                    if (lv != null && lv.by > t - 5 * 60000L) out.add(new String[]{"LEAVE", "I'm leaving at " + Day.hm(lv.by)});
                }
            } catch (Throwable ignored) { }
            try { String f = freeTimes(c); if (f != null) out.add(new String[]{"FREE", f}); } catch (Throwable ignored) { }
            try { String a = homeAddress(c); if (a != null && !a.isEmpty()) out.add(new String[]{"HOME", a}); } catch (Throwable ignored) { }
            ctx = out; ctxAt = System.currentTimeMillis();
            h.post(new Runnable() { public void run() { refreshStrip(); } });
            ctxBusy = false;
        } }, "tnhud-kb-context").start();
    }

    /** "I'm free today 14:00-16:00 and tomorrow 10:00-12:00": the gaps of 45 minutes or more in the day plan, or null */
    static String freeTimes(Context c) {
        long now = System.currentTimeMillis(), day0 = HomeData.dayStart();
        ArrayList<HomeData.Item> today = HomeData.day(c, MetroStart.self, HudBus.data);
        ArrayList<HomeData.Item> tom = HomeData.dayOff(c, 1);
        StringBuilder b = new StringBuilder();
        String t1 = gapText(today, now, day0 + 22 * 3600000L), t2 = gapText(tom, day0 + 86400000L + 8 * 3600000L - 5 * 60000L, day0 + 86400000L + 20 * 3600000L);
        if (t1 != null) b.append("today ").append(t1);
        if (t2 != null) b.append(b.length() > 0 ? " and " : "").append("tomorrow ").append(t2);
        return b.length() == 0 ? null : "I'm free " + b;
    }

    static String gapText(ArrayList<HomeData.Item> L, long from, long to) {
        ArrayList<HomeData.Item> ev = new ArrayList<HomeData.Item>();
        for (HomeData.Item it : L) if (it.kind == HomeData.EVENT && !it.allDay && it.end > it.at) ev.add(it);
        if (from >= to) return null;
        StringBuilder b = new StringBuilder(); int n = 0;
        for (long[] g : DayPlan.gaps(ev, from, to)) {
            if (g[1] - g[0] < 45 * 60000L || n >= 2) continue;
            b.append(n > 0 ? ", " : "").append(Day.hm(g[0])).append("-").append(Day.hm(g[1])); n++;
        }
        return n == 0 ? null : b.toString();
    }

    /** the home's street address (a reverse lookup by Android's geocoder, kept for a place that has not moved) */
    static String homeAddress(Context c) {
        double[] h0 = Places.place(c, "home");
        if (h0 == null) return null;
        SharedPreferences p = Prefs.of(c);
        String key = String.format(Locale.ROOT, "%.4f,%.4f", h0[0], h0[1]), have = p.getString("kbHomeAddr", "");
        if (have.startsWith(key + "|")) return have.substring(key.length() + 1);
        try {
            java.util.List<android.location.Address> L = new android.location.Geocoder(c, Locale.getDefault()).getFromLocation(h0[0], h0[1], 1);
            if (L == null || L.isEmpty()) return null;
            String a = L.get(0).getAddressLine(0);
            if (a != null) p.edit().putString("kbHomeAddr", key + "|" + a).apply();
            return a;
        } catch (Throwable t) { return null; }
    }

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
        m.setOnMenuItemClickListener(new android.widget.PopupMenu.OnMenuItemClickListener() { public boolean onMenuItemClick(android.view.MenuItem it) { rewrite(ASK_MENU[it.getItemId()][1]); return true; } });
        try { m.show(); } catch (Throwable ignored) { }
    }

    void replaceWord(String text) {
        InputConnection ic = getCurrentInputConnection();
        if (ic == null) return;
        String w = wordBefore();
        ic.beginBatchEdit();
        if (!w.isEmpty()) ic.deleteSurroundingText(w.length(), 0);
        ic.commitText(text, 1);
        ic.endBatchEdit();
        learn(text.trim());
        afterText();
    }

    volatile boolean rewriting;

    void rewrite(final String instruction) {
        final InputConnection ic = getCurrentInputConnection();
        if (ic == null || rewriting) return;
        CharSequence b = ic.getTextBeforeCursor(600, 0);
        if (b == null) return;
        String all = b.toString();
        int nl = all.lastIndexOf('\n');
        final String text = all.substring(nl + 1);
        if (text.trim().length() < 4) return;
        rewriting = true;
        stripBox.removeAllViews();
        stripBox.addView(chipView("rewriting…", Metro.DIM, new Runnable() { public void run() { } }));
        new Thread(new Runnable() { public void run() {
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
                    CharSequence now = c2.getTextBeforeCursor(text.length(), 0);
                    if (now != null && now.toString().equals(text)) {                // still what was asked about
                        c2.beginBatchEdit(); c2.deleteSurroundingText(text.length(), 0); c2.commitText(res, 1); c2.endBatchEdit();
                        rewriteUndo = text; rewriteAt = System.currentTimeMillis();
                        h.postDelayed(new Runnable() { public void run() { refreshStrip(); } }, 20500);
                    }
                }
                refreshStrip();
            } });
        } }, "tnhud-kb-rewrite").start();
    }

    void undoRewrite() {
        InputConnection ic = getCurrentInputConnection();
        if (ic == null || rewriteUndo.isEmpty()) return;
        CharSequence b = ic.getTextBeforeCursor(700, 0);
        String all = b == null ? "" : b.toString();
        int nl = all.lastIndexOf('\n');
        String cur = all.substring(nl + 1);
        ic.beginBatchEdit(); ic.deleteSurroundingText(cur.length(), 0); ic.commitText(rewriteUndo, 1); ic.endBatchEdit();
        rewriteUndo = ""; rewriteAt = 0;
        refreshStrip();
    }

    // ---- typing

    void afterText() { if (shift == 1) shift = 0; autoCaps(); if (kb != null) kb.invalidate(); refreshStrip(); }

    void commit(String s) {
        InputConnection ic = getCurrentInputConnection();
        if (ic == null) return;
        if (!noLearn && !password) Typing.key(this, System.currentTimeMillis(), (s.equals(" ") || s.equals(".") || s.equals(",") || s.equals("!") || s.equals("?") || s.equals(":") || s.equals(";")) && !wordBefore().isEmpty());
        if ((ctrl || alt) && s.length() == 1) {                                  // Termux: Ctrl or Alt held for this one key
            int kc = KeyEvent.keyCodeFromString("KEYCODE_" + s.toUpperCase(Locale.ROOT));
            if (kc > 0) { sendKey(kc); return; }
        }
        boolean up = shift != 0 && layer == 0 && s.length() == 1 && Character.isLetter(s.charAt(0));
        String out = up ? s.toUpperCase(Locale.getDefault()) : s;
        if (s.equals(" ") || s.equals(".") || s.equals(",") || s.equals("!") || s.equals("?") || s.equals(":") || s.equals(";")) learn(wordBefore());
        ic.commitText(out, 1);
        if (s.equals(".") || s.equals("!") || s.equals("?")) { if (shift != 2) shift = 1; if (kb != null) kb.invalidate(); refreshStrip(); }
        else afterText();
        if (shift == 1 && !(s.equals(".") || s.equals("!") || s.equals("?"))) { shift = 0; autoCaps(); if (kb != null) kb.invalidate(); }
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

    /** a key with Shift held: moves the cursor and selects as it goes */
    void sendShifted(int code) {
        InputConnection ic = getCurrentInputConnection();
        if (ic == null) return;
        long t = android.os.SystemClock.uptimeMillis();
        ic.sendKeyEvent(new KeyEvent(t, t, KeyEvent.ACTION_DOWN, code, 0, KeyEvent.META_SHIFT_ON | KeyEvent.META_SHIFT_LEFT_ON));
        ic.sendKeyEvent(new KeyEvent(t, t, KeyEvent.ACTION_UP, code, 0, KeyEvent.META_SHIFT_ON | KeyEvent.META_SHIFT_LEFT_ON));
    }

    void del() {
        InputConnection ic = getCurrentInputConnection();
        if (ic == null) return;
        CharSequence sel = ic.getSelectedText(0);
        if (sel != null && sel.length() > 0) ic.commitText("", 1);
        else sendDownUpKeyEvents(KeyEvent.KEYCODE_DEL);
        autoCaps(); if (kb != null) kb.invalidate(); refreshStrip();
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
            tp.setTypeface(MetroShade.mono(c));
            tp.setTextAlign(Paint.Align.CENTER);
            build();
        }

        void build() {
            rows.clear();
            boolean nr = sp.getBoolean("kbNumRow", false);
            if (termux && layer != 3) {                                       // Termux: the keys a terminal needs
                ArrayList<Key> tr = new ArrayList<Key>();
                String[][] t = {{"esc", "" + KeyEvent.KEYCODE_ESCAPE}, {"tab", "" + KeyEvent.KEYCODE_TAB}};
                for (String[] x : t) { Key k = new Key(x[0], "", SEND, 1.2f); k.code = Integer.parseInt(x[1]); k.small = true; tr.add(k); }
                Key c1 = new Key("ctrl", "ctrl", MOD, 1.2f); c1.small = true; tr.add(c1);
                Key a1 = new Key("alt", "alt", MOD, 1.2f); a1.small = true; tr.add(a1);
                String[][] ar = {{"\u2190", "" + KeyEvent.KEYCODE_DPAD_LEFT}, {"\u2193", "" + KeyEvent.KEYCODE_DPAD_DOWN}, {"\u2191", "" + KeyEvent.KEYCODE_DPAD_UP}, {"\u2192", "" + KeyEvent.KEYCODE_DPAD_RIGHT}};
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
            b.add(new Key("⌨", "", SWITCH, 1f));
            b.add(new Key(",", ",", CHAR, 1f));
            b.add(new Key(german ? "DE · space" : "EN · space", " ", SPACE, 4f));
            b.add(new Key(".", ".", CHAR, 1f));
            if (email) b.add(new Key("@", "@", CHAR, 1f));
            b.add(new Key("↵", "", ENTER, 1.5f));
            rows.add(b);
        }

        ArrayList<Key> chars(String s, float w) {
            ArrayList<Key> r = new ArrayList<Key>();
            for (int i = 0; i < s.length(); i++) { String c = String.valueOf(s.charAt(i)); Key k = new Key(c, c, CHAR, w); k.alt = ALT.containsKey(c) ? ALT.get(c) : ""; r.add(k); }
            return r;
        }

        float rowH(int i) { ArrayList<Key> r = rows.get(i); return (!r.isEmpty() && r.get(0).small ? 34 : 46) * dp; }

        @Override protected void onMeasure(int ws, int hs) {
            float h = 6 * dp;
            for (int i = 0; i < rows.size(); i++) h += rowH(i);
            int cap = Math.round(getResources().getDisplayMetrics().heightPixels * 0.5f);
            setMeasuredDimension(MeasureSpec.getSize(ws), Math.min(Math.round(h), cap));
        }

        void layout() {
            float W = getWidth(), H = getHeight(), tot = 0;
            for (int i = 0; i < rows.size(); i++) tot += rowH(i);
            float sc = (H - 6 * dp) / tot, y = 3 * dp;
            for (int i = 0; i < rows.size(); i++) {
                ArrayList<Key> row = rows.get(i);
                float rh = rowH(i) * sc, sum = 0;
                for (Key k : row) sum += k.w;
                boolean inset = layer == 0 && row.size() == 9;
                float pad = inset ? 0.5f * (W - 4 * dp) / (sum + 1) : 0;
                float unit = (W - 4 * dp - 2 * pad) / sum, x = 2 * dp + pad;
                for (Key k : row) { k.r.set(x + dp, y + dp, x + k.w * unit - dp, y + rh - dp); x += k.w * unit; }
                y += rh;
            }
        }

        void cutPath(RectF q, float k) {
            path.reset();
            path.moveTo(q.left, q.top); path.lineTo(q.right - k, q.top); path.lineTo(q.right, q.top + k);
            path.lineTo(q.right, q.bottom); path.lineTo(q.left + k, q.bottom); path.lineTo(q.left, q.bottom - k); path.close();
        }

        @Override protected void onDraw(Canvas c) {
            layout();
            for (ArrayList<Key> row : rows) for (Key k : row) {
                boolean on = down.indexOfValue(k) >= 0, special = k.kind != CHAR && k.kind != SPACE;
                RectF r = k.r;
                cutPath(r, 6 * dp);
                p.setStyle(Paint.Style.FILL); p.setColor(on ? HomeTimeline.withA(Metro.ACCENT, 0x44) : special ? 0xFF14151F : 0xFF0C0D14); c.drawPath(path, p);
                p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(Math.max(1f, dp)); p.setColor(on || ((k.kind == MOD) && (k.out.equals("ctrl") ? ctrl : alt)) ? Metro.ACCENT : k.kind == SHIFT && shift != 0 ? Metro.ACCENT : Metro.RULE); c.drawPath(path, p);
                String t = k.label;
                if (k.kind == CHAR && layer == 0 && shift != 0 && t.length() == 1) t = t.toUpperCase(Locale.getDefault());
                tp.setStyle(Paint.Style.FILL);
                boolean armed = k.kind == MOD && (k.out.equals("ctrl") ? ctrl : alt);
                tp.setColor(armed ? Metro.ACCENT : k.kind == SHIFT && shift != 0 ? Metro.ACCENT : k.kind == SPACE ? Metro.DIM : k.kind == ENTER ? Metro.ACCENT : special ? Metro.SUB : Metro.TEXT);
                float size = k.kind == SPACE ? 11 : t.length() > 2 ? 12 : k.small ? 14 : 19;
                tp.setTextSize(size * dp);
                c.drawText(t, r.centerX(), r.centerY() + tp.getTextSize() * 0.35f, tp);
                if (k.kind == SHIFT && shift == 2) { p.setStyle(Paint.Style.FILL); p.setColor(Metro.ACCENT); c.drawRect(r.centerX() - 8 * dp, r.bottom - 6 * dp, r.centerX() + 8 * dp, r.bottom - 4 * dp, p); }
                if (k.alt.length() > 0 && k.kind == CHAR && !on) { tp.setTextSize(8 * dp); tp.setColor(Metro.DIM); c.drawText(k.alt.substring(0, 1), r.right - 7 * dp, r.top + 11 * dp, tp); }
            }
            if (popUp && popFor != null) {                                    // the accents above the key
                float cw = 38 * dp, w = cw * popChars.length(), x0 = Math.max(2 * dp, Math.min(getWidth() - w - 2 * dp, popFor.r.centerX() - w / 2)), y0 = popFor.r.top - 50 * dp;
                if (y0 < 0) y0 = 0;
                RectF q = new RectF(x0, y0, x0 + w, y0 + 46 * dp);
                cutPath(q, 6 * dp);
                p.setStyle(Paint.Style.FILL); p.setColor(0xFF000000); c.drawPath(path, p);
                p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(Math.max(1f, 1.5f * dp)); p.setColor(Metro.ACCENT); c.drawPath(path, p);
                for (int i = 0; i < popChars.length(); i++) {
                    if (i == popSel) { p.setStyle(Paint.Style.FILL); p.setColor(HomeTimeline.withA(Metro.ACCENT, 0x55)); c.drawRect(x0 + i * cw + dp, y0 + dp, x0 + (i + 1) * cw - dp, y0 + 46 * dp - dp, p); }
                    String t = String.valueOf(popChars.charAt(i));
                    if (shift != 0 && layer == 0) t = t.toUpperCase(Locale.getDefault());
                    tp.setStyle(Paint.Style.FILL); tp.setColor(i == popSel ? Metro.TEXT : Metro.SUB); tp.setTextSize(21 * dp);
                    c.drawText(t, x0 + i * cw + cw / 2, y0 + 30 * dp, tp);
                }
                popX0 = x0; popCw = cw;
            }
        }
        float popX0, popCw;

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
            if (k.kind == SPACE) { german = !german; sp.edit().putInt("kbLang", german ? 1 : 0).apply(); build(); down.clear(); performHapticFeedback(HapticFeedbackConstants.LONG_PRESS); invalidate(); return; }
            if (a.isEmpty()) return;
            popFor = k; popChars = a; popSel = 0; popUp = true; performHapticFeedback(HapticFeedbackConstants.LONG_PRESS); invalidate();
        }

        @Override public boolean onTouchEvent(MotionEvent e) {
            int act = e.getActionMasked(), idx = e.getActionIndex(), id = e.getPointerId(idx);
            switch (act) {
                case MotionEvent.ACTION_DOWN: case MotionEvent.ACTION_POINTER_DOWN: {
                    Key k = keyAt(e.getX(idx), e.getY(idx));
                    if (k == null) return true;
                    down.put(id, k); downAt.put(id, new float[]{e.getX(idx), e.getY(idx)});
                    lastDown = k;
                    performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
                    if (k.kind == SPACE) { spaceStartX = e.getX(idx); spaceLastX = spaceStartX; cursorMode = false; }
                    if (k.kind == DEL) { repeat = k; repeaterRan = false; selMode = false; delStartX = e.getX(idx); delLastX = delStartX; h.postDelayed(repeater, 420); }
                    else if ((k.kind == CHAR && !k.alt.isEmpty()) || k.kind == SPACE) h.postDelayed(longPress, 380);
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
                            if (!cursorMode && Math.abs(x - spaceStartX) > 14 * dp) { cursorMode = true; h.removeCallbacks(longPress); spaceLastX = x; }
                            if (cursorMode) {
                                int steps = (int) ((x - spaceLastX) / (10 * dp));
                                for (int n = 0; n < Math.abs(steps); n++) sendDownUpKeyEvents(steps > 0 ? KeyEvent.KEYCODE_DPAD_RIGHT : KeyEvent.KEYCODE_DPAD_LEFT);
                                if (steps != 0) { spaceLastX += steps * 10 * dp; performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK); refreshStrip(); }
                                continue;
                            }
                        }
                        if (k.kind == DEL) {                                       // a swipe left on backspace selects what it passes, to be deleted by the next press
                            float x = e.getX(i);
                            if (!selMode && delStartX - x > 18 * dp) { selMode = true; h.removeCallbacks(repeater); repeat = null; delLastX = x; }
                            if (selMode) {
                                int steps = (int) ((delLastX - x) / (11 * dp));
                                for (int n = 0; n < Math.abs(steps); n++) sendShifted(steps > 0 ? KeyEvent.KEYCODE_DPAD_LEFT : KeyEvent.KEYCODE_DPAD_RIGHT);
                                if (steps != 0) { delLastX -= steps * 11 * dp; performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK); }
                                continue;
                            }
                        }
                        Key nk = keyAt(e.getX(i), e.getY(i));
                        if (nk != null && nk != k && !k.r.contains(e.getX(i), e.getY(i))) {   // slid off onto another key: that one counts
                            h.removeCallbacks(longPress); h.removeCallbacks(repeater); repeat = null;
                            down.put(pid, nk); lastDown = nk; invalidate();
                        }
                    }
                    return true;
                }
                case MotionEvent.ACTION_UP: case MotionEvent.ACTION_POINTER_UP: {
                    Key k = down.get(id);
                    down.remove(id); downAt.remove(id);
                    h.removeCallbacks(longPress);
                    if (k == null) { invalidate(); return true; }
                    if (k.kind == SPACE && cursorMode) { cursorMode = false; refreshStrip(); invalidate(); return true; }
                    if (k.kind == DEL && selMode) { selMode = false; invalidate(); return true; }
                    if (k.kind == DEL) { h.removeCallbacks(repeater); boolean rep = repeat == k && repeaterRan; repeat = null; repeaterRan = false; if (!rep) del(); invalidate(); return true; }
                    if (popUp && k == popFor) { String s = String.valueOf(popChars.charAt(popSel)); popUp = false; popFor = null; commit(shift != 0 && layer == 0 ? s.toUpperCase(Locale.getDefault()) : s); invalidate(); return true; }
                    press(k);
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
                    if (b != null && b.length() == 2 && b.charAt(1) == ' ' && Character.isLetterOrDigit(b.charAt(0)) && sp.getBoolean("kbDotSpace", true) && !numeric) { ic.deleteSurroundingText(1, 0); commit(". "); shift = shift == 2 ? 2 : 1; invalidate(); }   // a second space is a full stop
                    else commit(" ");
                    break;
                }
                case SHIFT: shift = shift == 0 ? 1 : shift == 1 ? 2 : 0; break;
                case SYM: layer = 1; build(); break;
                case MORE: layer = layer == 1 ? 2 : 1; build(); break;
                case LETTERS: layer = 0; build(); autoCaps(); break;
                case SEND: sendKey(k.code); break;
                case MOD: if (k.out.equals("ctrl")) ctrl = !ctrl; else alt = !alt; break;
                case ENTER: enter(); break;
                case SWITCH: switchAway(); break;
            }
            invalidate();
        }
    }

    @Override public void onDestroy() {
        synchronized (TnKeyboard.class) { saveWords(this); }
        Typing.save(this);
        super.onDestroy();
    }
}
