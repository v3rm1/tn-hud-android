package com.tokyonight.hud.live;

import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;
import android.text.style.StyleSpan;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * "define serendipity" in search: the word's meanings from the Free Dictionary API (api.dictionaryapi.dev, English,
 * no key). Only the word is sent, and only once the query has stood still for 600 ms; answers are kept for the session.
 * Search shows up to three meanings; enter opens the whole entry (every meaning, examples, synonyms) with the
 * pronunciation to play.
 */
final class Words {
    static final Pattern DEFINE = Pattern.compile("(?i)^\\s*(?:define|def|definition of|meaning of|what does)\\s+([\\p{L}'\\- ]{2,40}?)(?:\\s+mean)?\\s*\\??\\s*$");

    static final class Sense { String pos, def, example; ArrayList<String> syn = new ArrayList<String>(); }
    static final class Entry { String word, ipa, audio; ArrayList<Sense> senses = new ArrayList<Sense>(); }

    static final Entry NONE = new Entry();                            // looked up, nothing found
    static final Entry FAIL = new Entry();                            // the dictionary couldn't be reached (kept 30 s)
    static volatile long failedAt;
    static final HashMap<String, Entry> cache = new HashMap<String, Entry>();
    static volatile String pending;
    static volatile boolean busy;

    /** the word a query asks to define, or null */
    static String word(String r) {
        Matcher m = DEFINE.matcher(r);
        if (!m.find()) return null;
        String w = m.group(1).trim().replaceAll("\\s+", " ").toLowerCase(Locale.ROOT);
        return w.length() >= 2 ? w : null;
    }

    static boolean asks(String r) { return word(r) != null; }

    /** rows for "define x"; later runs when the lookup arrives */
    static void rows(String r, final Runnable later, ArrayList<Rofi.Row> out) {
        final String w = word(r);
        if (w == null) return;
        Entry e;
        synchronized (cache) {
            e = cache.get(w);
            if (e == FAIL && System.currentTimeMillis() - failedAt > 30000) { cache.remove(w); e = null; }
        }
        if (e == FAIL) { out.add(new Rofi.Row(Rofi.Row.INFO, "Define " + w, "the dictionary can't be reached; try again in a moment", null, null)); return; }
        if (e == null) {
            lookup(w, later);
            out.add(new Rofi.Row(Rofi.Row.INFO, "Define " + w, "looking it up…", null, null));
            return;
        }
        if (e == NONE) { out.add(new Rofi.Row(Rofi.Row.INFO, w + ": no definition found", "Free Dictionary, English", null, null)); return; }
        for (int i = 0; i < Math.min(3, e.senses.size()); i++) {
            Sense s = e.senses.get(i);
            String head = (i == 0 ? e.word + (e.ipa != null ? " " + e.ipa : "") + " · " : "· ") + s.pos;
            out.add(new Rofi.Row(Rofi.Row.ACTION, head, s.def, "define|" + w, null));
        }
    }

    /** fetch w after the query has stood still for 600 ms (typing "define serendipity" sends one request, not ten) */
    static void lookup(final String w, final Runnable later) {
        pending = w;
        if (busy) return;
        busy = true;
        new Thread(new Runnable() { public void run() {
            try {
                String at;
                do { at = pending; try { Thread.sleep(600); } catch (InterruptedException ignored) { } } while (!at.equals(pending));
                boolean known;
                synchronized (cache) { known = cache.containsKey(at); }
                if (!known) {
                    Entry e = fetch(at);
                    if (e == null) { e = FAIL; failedAt = System.currentTimeMillis(); }
                    synchronized (cache) { cache.put(at, e); }
                }
            } finally { busy = false; }
            if (later != null) later.run();
        } }).start();
    }

    /** the entry, NONE when the dictionary has no such word, null when the network failed */
    static Entry fetch(String w) {
        try {
            String u = "https://api.dictionaryapi.dev/api/v2/entries/en/" + java.net.URLEncoder.encode(w, "UTF-8").replace("+", "%20");
            java.net.HttpURLConnection h = (java.net.HttpURLConnection) new java.net.URL(u).openConnection();
            h.setRequestProperty("User-Agent", "tn-hud-android/1.0"); h.setRequestProperty("Accept-Encoding", "gzip");
            h.setConnectTimeout(8000); h.setReadTimeout(12000);
            if (h.getResponseCode() == 404) return NONE;
            return parse(new org.json.JSONArray(Sky.read(h)));
        } catch (Throwable t) { return null; }
    }

    static Entry parse(org.json.JSONArray a) throws org.json.JSONException {
        Entry e = new Entry();
        for (int i = 0; i < a.length(); i++) {
            org.json.JSONObject o = a.getJSONObject(i);
            if (e.word == null) e.word = o.optString("word", null);
            if (e.ipa == null && !o.optString("phonetic").isEmpty()) e.ipa = o.optString("phonetic");
            org.json.JSONArray ph = o.optJSONArray("phonetics");
            for (int k = 0; ph != null && k < ph.length(); k++) {
                org.json.JSONObject p = ph.getJSONObject(k);
                if (e.ipa == null && !p.optString("text").isEmpty()) e.ipa = p.optString("text");
                String au = p.optString("audio");
                if (e.audio == null && !au.isEmpty()) e.audio = au.startsWith("//") ? "https:" + au : au;
            }
            org.json.JSONArray ms = o.optJSONArray("meanings");
            for (int k = 0; ms != null && k < ms.length(); k++) {
                org.json.JSONObject m = ms.getJSONObject(k);
                org.json.JSONArray ds = m.optJSONArray("definitions");
                for (int d = 0; ds != null && d < ds.length(); d++) {
                    org.json.JSONObject x = ds.getJSONObject(d);
                    Sense s = new Sense();
                    s.pos = m.optString("partOfSpeech", "");
                    s.def = x.optString("definition", "");
                    s.example = x.optString("example", "").isEmpty() ? null : x.optString("example");
                    org.json.JSONArray sy = x.optJSONArray("synonyms");
                    if ((sy == null || sy.length() == 0) && d == 0) sy = m.optJSONArray("synonyms");
                    for (int y = 0; sy != null && y < sy.length() && s.syn.size() < 6; y++) s.syn.add(sy.getString(y));
                    if (!s.def.isEmpty()) e.senses.add(s);
                }
            }
        }
        if (e.word == null || e.senses.isEmpty()) return NONE;
        if (e.audio != null && !e.audio.startsWith("https://")) e.audio = null;   // only fetched over https
        return e;
    }

    /** the whole entry in a pop-up: meanings grouped by part of speech, examples, synonyms; play and copy */
    static void open(final HudLauncher l, String w) {
        final Entry e;
        synchronized (cache) { e = cache.get(w); }
        if (e == null || e == NONE || e == FAIL) return;
        Glass g = new Glass(l, true, null);
        SpannableStringBuilder b = new SpannableStringBuilder();
        if (e.ipa != null) { b.append(e.ipa); b.setSpan(new ForegroundColorSpan(g.dim), 0, b.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE); b.append("\n"); }
        String pos = null; int n = 0;
        final StringBuilder plain = new StringBuilder(e.word);
        for (Sense s : e.senses) {
            if (!s.pos.equals(pos)) {
                pos = s.pos; n = 0;
                b.append("\n");
                int at = b.length();
                b.append(pos.toUpperCase(Locale.ROOT));
                b.setSpan(new ForegroundColorSpan(g.accent), at, b.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                b.append("\n");
                plain.append("\n").append(pos);
            }
            if (++n > 5) continue;                                    // five meanings per part of speech is plenty
            b.append(n + ". " + s.def + "\n");
            plain.append("\n").append(n).append(". ").append(s.def);
            if (s.example != null) {
                int at = b.length();
                b.append("   “" + s.example + "”\n");
                b.setSpan(new StyleSpan(android.graphics.Typeface.ITALIC), at, b.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                b.setSpan(new ForegroundColorSpan(g.dim), at, b.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            }
            if (!s.syn.isEmpty()) {
                int at = b.length();
                b.append("   ≈ " + android.text.TextUtils.join(", ", s.syn) + "\n");
                b.setSpan(new ForegroundColorSpan(g.dim), at, b.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            }
        }
        android.widget.TextView t = g.text(b, 15, g.fg);
        t.setLineSpacing(0, 1.12f);
        t.setTextIsSelectable(true);
        t.setPadding(g.px(18), g.px(6), g.px(18), g.px(8));
        final boolean sound = e.audio != null;
        String[] btn = sound ? new String[]{"Play", "Copy", "Close"} : new String[]{"Copy", "Close"};
        g.sheet(e.word, "dictionary", t, btn, new Glass.Pick() { public void on(int i) {
            if (!sound) i++;
            if (i == 0) play(e.audio);
            else if (i == 1) {
                ((android.content.ClipboardManager) l.getSystemService(android.content.Context.CLIPBOARD_SERVICE)).setPrimaryClip(android.content.ClipData.newPlainText("definition", plain.toString()));
                l.toast("Copied");
            }
        } }).show();
    }

    static void play(String url) {
        try {
            final android.media.MediaPlayer mp = new android.media.MediaPlayer();
            mp.setAudioStreamType(android.media.AudioManager.STREAM_MUSIC);
            mp.setDataSource(url);
            mp.setOnPreparedListener(new android.media.MediaPlayer.OnPreparedListener() { public void onPrepared(android.media.MediaPlayer m) { m.start(); } });
            mp.setOnCompletionListener(new android.media.MediaPlayer.OnCompletionListener() { public void onCompletion(android.media.MediaPlayer m) { m.release(); } });
            mp.setOnErrorListener(new android.media.MediaPlayer.OnErrorListener() { public boolean onError(android.media.MediaPlayer m, int a, int b) { m.release(); return true; } });
            mp.prepareAsync();
        } catch (Throwable ignored) { }
    }
}
