package com.tokyonight.hud.live;

import android.content.Context;
import java.util.ArrayList;
import java.util.regex.Pattern;

/**
 * Facts in the keyboard strip: when the last message in the chat you are typing in asks something ("when is the dentist?",
 * "what's your address?", "free Friday?"), the phone's own memory (Rag) is searched for it and the best matches come up as
 * chips that insert themselves, plus DRAFT, a reply written from them. question() and clean() are pure.
 */
final class KbFacts {
    private KbFacts() { }

    /** only what a friend could be told: no clipboard, notifications, phone log, money or earlier answers */
    static final String ALLOWED = ",calendar,contacts,plans,places,people,parcels,tasks,vault,";

    private static final Pattern START = Pattern.compile("(?i)^(when|where|what|which|who|whom|whose|how|why|are you|are we|is it|is there|do you|does it|did you|can you|could you|would you|will you|have you|has it|shall we|wann|wo|was|welche[rnms]?|wer|wie|warum|kannst du|könntest du|hast du|bist du|habt ihr|seid ihr|sind wir|hättest du|wirst du|kommst du|hast|bist|kannst)\\b");

    /** the question in a message: its last sentence that ends in "?", or the whole short message that opens like one; null if none */
    static String question(String msg) {
        if (msg == null) return null;
        String m = msg.trim().replace('\n', ' ');
        if (m.length() < 4 || m.length() > 400) return null;
        int q = m.lastIndexOf('?');
        if (q >= 0) {
            int s = Math.max(m.lastIndexOf('.', q - 1), Math.max(m.lastIndexOf('!', q - 1), m.lastIndexOf('?', q - 1))) + 1;
            String t = m.substring(s, q + 1).trim();
            return t.length() >= 4 ? t : m.substring(0, q + 1).trim();
        }
        return m.length() <= 120 && START.matcher(m).find() ? m : null;
    }

    /** a snippet as a chip label: one line, cut with an ellipsis */
    static String clean(String s, int max) {
        if (s == null) return "";
        String t = s.replaceAll("\\s+", " ").trim();
        return t.length() <= max ? t : t.substring(0, Math.max(1, max - 1)).trim() + "\u2026";
    }

    static volatile String forQ = "";
    static volatile ArrayList<String[]> res = new ArrayList<String[]>();      // {label, text to insert}
    static volatile boolean busy;

    /** the latest message in this app's notifications */
    static String lastMessage(String pkg) {
        try {
            if (pkg == null) return null;
            int best = -1; long at = -1;
            for (int i = 0; i < Link.nKey.length; i++) if (pkg.equals(i < Link.nPkg.length ? Link.nPkg[i] : null) && i < Link.nText.length && i < Link.nWhen.length && Link.nWhen[i] >= at && Link.nText[i] != null) {
                at = Link.nWhen[i];
                best = i;
            }
            return best >= 0 && System.currentTimeMillis() - at < 6 * 3600000L ? Link.nText[best] : null;
        } catch (Throwable e) { return null; }
    }

    /** the facts for what was last asked in this app; empty until the background search is done (the strip is redrawn then) */
    static ArrayList<String[]> get(final TnKeyboard kb, String pkg) {
        String q = question(lastMessage(pkg));
        if (q == null) return new ArrayList<String[]>();
        if (q.equals(forQ)) return res;
        if (busy) return new ArrayList<String[]>();
        busy = true;
        final String qq = q; final Context c = kb.getApplicationContext();
        Bg.thread(new Runnable() { public void run() {
            ArrayList<String[]> out = new ArrayList<String[]>();
            try {
                Rag.Result r = Rag.context(c, qq, true, false);
                if (r != null) for (RagIndex.Hit h : r.hits) {
                    if (!ALLOWED.contains("," + h.doc.src + ",") || out.size() >= 2) continue;
                    String body = h.doc.text.isEmpty() ? h.doc.title : h.doc.title + ": " + h.doc.text;
                    out.add(new String[]{clean(h.doc.title.isEmpty() ? body : h.doc.title, 28), clean(body, 160), h.doc.src});
                }
            } catch (Throwable ignored) { }
            res = out; forQ = qq; busy = false;
            kb.h.post(new Runnable() { public void run() { kb.refreshStrip(); } });
        } }, "tnhud-kb-facts").start();
        return new ArrayList<String[]>();
    }
}
