package com.tokyonight.hud.live;

import android.content.Context;

import java.util.ArrayList;
import java.util.Locale;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.regex.Pattern;

/**
 * Ask over your notes: "what did I write about the sourdough starter", "search my notes for dentist". The words that matter go to Termux as a grep
 * over the Obsidian vault's Markdown files (the vault TN-HUD already syncs with, Vault.ROOT; nothing from .git or .obsidian), the best six files and
 * a few matching lines of each come back, and the model on the phone answers from those lines and names the notes they came from; without the
 * model the lines themselves are the answer. Nothing leaves the phone. Needs Termux set up for TN-HUD (Vault.on).
 */
final class NoteAsk {
    private NoteAsk() { }

    static final java.util.HashSet<String> STOP = new java.util.HashSet<String>(java.util.Arrays.asList(
            "the", "and", "for", "with", "what", "did", "does", "was", "were", "how", "about", "write", "wrote", "written", "note", "notes", "save", "saved", "have", "had",
            "my", "mine", "you", "your", "are", "this", "that", "from", "into", "when", "where", "who", "which", "can", "any", "all", "vault", "obsidian", "search", "find",
            "look", "for", "tell", "know", "says", "said", "mention", "mentioned", "und", "der", "die", "das", "was", "wie", "ich", "mein", "meine", "über"));

    /** the grep pattern for a question: its words of three letters or more, minus the filler, as an alternation (letters and digits only, so nothing in it is regex); "" when none */
    static String pattern(String q) {
        ArrayList<String> w = new ArrayList<String>();
        for (String x : q.toLowerCase(Locale.getDefault()).split("[^\\p{L}\\p{N}]+")) if (x.length() >= 3 && !STOP.contains(x) && !w.contains(x)) w.add(x);
        StringBuilder b = new StringBuilder();                      // (no android.text.TextUtils: the tests run on the plain JDK)
        for (int i = 0; i < w.size() && i < 6; i++) b.append(i > 0 ? "|" : "").append(w.get(i));
        return b.toString();
    }

    static String shell(String pat) {
        String q = Vault.q(pat);
        return "cd " + Vault.q(Vault.ROOT) + " && grep -rIil --include='*.md' --exclude-dir=.git --exclude-dir=.obsidian -E " + q + " . | head -6 | while IFS= read -r f; do echo \"### $f\"; grep -i -m3 -n -E " + q + " \"$f\" | cut -c1-220; done";
    }

    /** the answer in words (blocking: Termux and the model; off the main thread) */
    static String ask(Context c, String question) {
        if (!Vault.on(c)) return "Searching the notes needs Termux set up for TN-HUD.";
        String pat = pattern(question);
        if (pat.isEmpty()) return "Say what to look for: “search my notes for dentist”.";
        final String[] got = {null};
        final CountDownLatch done = new CountDownLatch(1);
        try {
            Termux.run(c, shell(pat), new Termux.Result() { public void on(String out, String err, int exit, String e) { got[0] = out == null ? "" : out; done.countDown(); } });
            if (!done.await(25, TimeUnit.SECONDS)) return "Termux didn't answer in time.";
        } catch (Throwable t) { return "Termux refused: " + t.getMessage(); }
        String out = got[0] == null ? "" : got[0].trim();
        if (out.isEmpty()) return "Nothing in your notes mentions " + pat.replace("|", ", ") + ".";
        ArrayList<String> files = new ArrayList<String>();
        for (String ln : out.split("\n")) if (ln.startsWith("### ")) files.add(ln.substring(4).replaceFirst("^\\./", ""));
        String from = "From: " + android.text.TextUtils.join(", ", files.subList(0, Math.min(4, files.size())));
        String model = null;
        try {
            if (Ask.on(c) && Mind.ready(c)) {
                String sys = "Answer the user's question from their own notes below, briefly and plainly. Name the note (its file name) the answer comes from. If the notes do not answer it, say so; do not invent anything.";
                org.json.JSONArray m = new org.json.JSONArray()
                        .put(new org.json.JSONObject().put("role", "system").put("content", sys))
                        .put(new org.json.JSONObject().put("role", "user").put("content", "Question: " + question + "\n\nNotes (a ### line is a file, then matching lines with their numbers):\n" + (out.length() > 3500 ? out.substring(0, 3500) : out)));
                model = Ask.complete(c, m, null, 260).trim();
            }
        } catch (Throwable ignored) { }
        if (model != null && !model.isEmpty()) return model + "\n" + from;
        return out.length() > 900 ? out.substring(0, 900) + "…" : out;
    }

    /** Brain.quickParse: {"intent","notes","q",question} or null */
    static Object[] parse(String l) {
        java.util.regex.Matcher m = Pattern.compile("^(?:search|find|look (?:in|through)|ask) (?:my |the )?(?:notes|vault|obsidian)(?: for| about| on)? (.{2,80})$|^what did i (?:write|note|save|say|jot down)(?: down)? (?:about|on|regarding) (.{2,80})$|^(?:what do|what does) my notes (?:say|have)(?: about| on)? (.{2,80})$|^(?:my )?notes (?:on|about) (.{2,80})$").matcher(l);
        if (m.find()) for (int i = 1; i <= 4; i++) if (m.group(i) != null) return new Object[]{"intent", "notes", "q", m.group(i)};
        return null;
    }
}
