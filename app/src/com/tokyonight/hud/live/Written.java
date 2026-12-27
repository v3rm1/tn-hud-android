package com.tokyonight.hud.live;

import android.content.Context;
import android.view.inputmethod.InputConnection;

import java.util.Arrays;
import java.util.HashSet;

/**
 * What TN-HUD's keyboard sees of a message: that it was sent (the field went empty and it wasn't you who deleted it), or that it was
 * left half-written. Only in chat apps, never in a private field. Who it is for is the name at the top of the chat, read off the
 * screen once when you begin to write; without the accessibility service, or in a group, it isn't known and nothing is kept.
 * A sent message goes to Awaited, a half-written one to Begun. sent() and name() are pure (WrittenTest).
 */
final class Written {
    static final HashSet<String> CHATS = new HashSet<String>(Arrays.asList("com.whatsapp", "com.whatsapp.w4b", "org.telegram.messenger", "org.telegram.messenger.web",
            "org.thoughtcrime.securesms", "com.facebook.orca", "com.discord", "com.slack", "com.microsoft.teams", "com.google.android.apps.messaging", "com.samsung.android.messaging",
            "com.instagram.android", "com.instagram.barcelona"));
    interface Known { boolean is(String name); }
    private static final int TOP = 5;                                // the lines of a screen a chat's name stands in

    private final Context c;
    private String pkg, first, last; private volatile String who; private long deletedAt; private boolean began;

    Written(Context c) { this.c = c.getApplicationContext(); }

    /** the field went from `was` to nothing: true when that was the app sending it, not a key deleting it */
    static boolean sent(String was, String now, long sinceDelete) { return now.isEmpty() && was != null && !was.trim().isEmpty() && sinceDelete > 400; }

    /** the person whose chat this is: the first of the screen's top lines that is someone you know */
    static String name(String screen, String pkg, Known k) {
        if (screen == null) return null; String[] ln = screen.split("\n"); if (!ln[0].equals("App on screen: " + pkg)) return null;
        for (int i = 1; i < ln.length && i <= TOP; i++) {
            String s = ln[i].replaceFirst("^\\[(BTN|INPUT)\\] ", "").trim();
            if (s.length() >= 2 && s.length() <= 60 && k.is(s)) return s;
        }
        return null;
    }

    /** the keyboard came up in a field */
    void opens(String pkg, boolean secret, InputConnection ic, boolean again) {
        String now = text(ic);
        if (again && pkg != null && pkg.equals(this.pkg)) { moved(ic); return; }      // the same field anew: some apps do that as they send
        closes();
        if (secret || !CHATS.contains(pkg) || !Awaited.on(c) && !Begun.on(c)) return;
        this.pkg = pkg; who = null; began = false; first = last = now;
    }

    /** the text or the cursor moved */
    void moved(InputConnection ic) {
        if (pkg == null) return;
        String now = text(ic); if (now == null || now.equals(last)) return;
        if (sent(last, now, android.os.SystemClock.uptimeMillis() - deletedAt)) { went(last); last = first = now; return; }
        if (!began && !now.isEmpty()) { began = true; look(); }
        last = now;
    }

    void deleted() { deletedAt = android.os.SystemClock.uptimeMillis(); }

    /** the keyboard goes: what still stands in the field was begun and not sent */
    void closes() {
        final String p = pkg, t = last; boolean changed = t != null && !t.equals(first); pkg = null; if (p == null || !began || !changed) return;
        final String w = who; if (w == null) return;
        if (Begun.worth(t)) Begun.put(c, p, w, t); else Begun.drop(c, p, w);
    }

    private void went(final String text) {
        final String p = pkg, w = who;
        Bg.run(new Runnable() { public void run() {
            String to = w != null ? w : top(p); if (to == null) return;
            Begun.drop(c, p, to); Awaited.sent(c, p, to, text);
        } });
    }

    private void look() {
        final String p = pkg;
        Bg.run(new Runnable() { public void run() { String w = top(p); if (p.equals(pkg)) who = w; } });
    }

    private String top(final String p) {
        return name(ShadeService.captureScreenText(), p, new Known() { public boolean is(String s) { return People.byName(c, s) != null || Awaited.talks(p, s); } });
    }

    /** all of the field, or null when the app doesn't say */
    private static String text(InputConnection ic) {
        if (ic == null) return null;
        CharSequence a = ic.getTextBeforeCursor(2000, 0), b = ic.getTextAfterCursor(2000, 0), s = ic.getSelectedText(0);
        return a == null || b == null ? null : a + (s == null ? "" : s.toString()) + b;
    }
}
