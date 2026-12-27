package com.tokyonight.hud.live;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;

/**
 * TN-HUD in the share sheet: four entries (the Ask one is AskAct's own). Share a line of text to "TN-HUD shopping list" (each line is an item, up
 * to 50 characters), "TN-HUD task" (one new task), or "TN-HUD Obsidian note" (a line in the vault's Notes.md through Termux, as the dock's
 * "note" does). An invisible activity: it does the one thing, says what happened in a toast and closes. The entry is told apart by the alias
 * that was chosen (ShareShop, ShareTask, ShareNote in the manifest, all this class).
 */
public class ShareAct extends Activity {
    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        Intent in = getIntent();
        if (in != null && SendLater.OPEN.equals(in.getAction()) && in.getComponent() != null && in.getComponent().getClassName().equals(ShareAct.class.getName())) {      // not through an alias: only TN-HUD itself
            Integrations.chat(this, in.getStringExtra("pkg"), in.getStringExtra("who"), in.getStringExtra("text"));
            finish();
            return;
        }
        if (in != null && in.getComponent() != null && in.getComponent().getShortClassName().endsWith("ShareMoment")) {      // a photo
            Metro.toast(this, Around.open(this, (android.net.Uri) in.getParcelableExtra(Intent.EXTRA_STREAM)));
            finish();
            return;
        }
        String text = in == null ? null : str(in.getCharSequenceExtra(Intent.EXTRA_TEXT));   // styled text arrives as a CharSequence, not a String
        String subject = in == null ? null : str(in.getCharSequenceExtra(Intent.EXTRA_SUBJECT));
        String how = in != null && in.getComponent() != null ? in.getComponent().getShortClassName() : "";
        String said = say(this, how, text, subject);
        Metro.toast(this, said);
        finish();
    }

    static String str(CharSequence s) { return s == null ? null : s.toString(); }

    static final int MAX = 8000;

    /** does it and says what happened; a text over MAX characters is cut there and the toast says so (a whole web page pasted into a note) */
    static String say(android.content.Context c, String how, String text, String subject) {
        boolean cut = text != null && text.length() > MAX;
        String said = say0(c, how, cut ? text.substring(0, MAX) : text, subject != null && subject.length() > 300 ? subject.substring(0, 300) : subject);
        return cut && !said.isEmpty() ? said + " (cut at " + MAX + " characters)" : said;
    }

    private static String say0(android.content.Context c, String how, String text, String subject) {
        if (text == null || text.trim().isEmpty()) return "Nothing to share.";
        if (how.endsWith("ShareShop")) {
            int n = 0, long0 = 0, seen = 0;
            for (String ln : items(text)) { if (++seen > 100) break;   // a paste of a whole page is not a shopping list
                 if (ln.length() > 50) { long0++; continue; } if (Shopping.add(c, ln, null)) n++; }
            return n > 0 ? n + (n == 1 ? " item" : " items") + " on the shopping list" + (long0 > 0 ? " (" + long0 + " too long to be an item)" : "") : long0 > 0 ? "Too long to be an item: share one thing a line." : "Already on the list.";
        }
        if (how.endsWith("ShareTask")) {
            String t = (subject != null && !subject.trim().isEmpty() && text.length() > 120 ? subject.trim() + " " : "") + text.trim();
            t = t.replaceAll("\\s+", " ");
            if (t.length() > 200) t = t.substring(0, 199) + "…";
            Tasks.add(c, t);
            return "Task added: " + (t.length() > 40 ? t.substring(0, 39) + "…" : t);
        }
        if (how.endsWith("ShareNote")) {
            if (!Vault.on(c)) return "The Obsidian note needs Termux set up for TN-HUD.";
            String t = (subject != null && !subject.trim().isEmpty() ? subject.trim() + ": " : "") + text.trim();
            Vault.note(c, t, null);
            return "Note sent to the vault.";
        }
        if (how.endsWith("ShareCleanUrl")) {
            String clean = CleanUrl.extractAndClean(text);
            if (clean == null) return "No link found.";
            try {
                android.content.ClipboardManager cm = (android.content.ClipboardManager) c.getSystemService(android.content.Context.CLIPBOARD_SERVICE);
                if (cm != null) cm.setPrimaryClip(android.content.ClipData.newPlainText("url", clean));
            } catch (Throwable ignored) { }
            return "Clean link copied.";
        }
        if (how.endsWith("ShareDaily")) {
            String t = (subject != null && !subject.trim().isEmpty() ? subject.trim() + ": " : "") + text.trim();
            return Integrations.appendDaily(c, t);
        }
        if (how.endsWith("ShareFullNote")) {
            return Integrations.saveFullNote(c, subject, text);
        }
        if (how.endsWith("ShareReadLater")) {
            String clean = CleanUrl.extractAndClean(text);
            String title = subject != null && !subject.trim().isEmpty() ? subject.trim() : "";
            String body = clean != null ? (title.isEmpty() ? clean : title + " — " + clean) : (title.isEmpty() ? text.trim() : title + ": " + text.trim());
            body = body.replaceAll("\\s+", " ");
            if (body.length() > 220) body = body.substring(0, 219) + "…";
            Tasks.add(c, "Read: " + body);
            if (Vault.on(c)) Vault.append(c, "ReadLater.md", "- [ ] " + Vault.now() + " " + Vault.one(body), null);
            return Vault.on(c) ? "Saved to Read Later + vault." : "Saved to Read Later.";
        }
        return "";
    }

    /** the lines of a shared text as shopping items: one per line, bullets and numbers off the front */
    static java.util.ArrayList<String> items(String text) {
        java.util.ArrayList<String> L = new java.util.ArrayList<String>();
        for (String ln : text.split("\\r?\\n")) {
            String t = ln.replaceFirst("^\\s*(?:[-*•☐☑]|\\d+[.)])\\s*", "").trim();
            if (!t.isEmpty()) L.add(t);
        }
        return L;
    }
}
