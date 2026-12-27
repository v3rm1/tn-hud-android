package com.tokyonight.hud.live;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;

import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Send to the PC: "send this to my pc" (what is on the clipboard), "send https://... to my pc", "note to pc: buy cable". One line in the
 * vault's phone/ToPC.md; the vault is synced by git through Termux, so the PC sees it after its next pull. Kept in the vault queue when
 * Termux is not there, so nothing is lost. With an ntfy topic for the PC (Ntfy) it goes there instead, at once. pure: parse.
 */
final class Handoff {
    private Handoff() { }

    static final Pattern P1 = Pattern.compile("^(?:send|push|beam|share|put) (.{1,300}?) (?:to|on|onto) (?:my |the )?(?:pc|computer|laptop|desktop|mac)$");
    static final Pattern P2 = Pattern.compile("^(?:note|link|text|reminder) (?:to|for|on) (?:my |the )?(?:pc|computer|laptop|desktop|mac)[:,]? (.{1,300})$");

    /** "" for what is on the clipboard, the text to send, or null when q is not a hand-off */
    static String parse(String q) {
        if (q == null) return null;
        String l = q.trim().replaceAll("[.!]+$", "");
        Matcher m = P1.matcher(l.toLowerCase(Locale.ROOT));
        if (m.matches()) {
            String w = m.group(1);
            if (w.equals("this") || w.equals("it") || w.equals("that") || w.equals("clipboard") || w.equals("the clipboard") || w.equals("my clipboard") || w.equals("this link") || w.equals("the link")) return "";
            int s = l.toLowerCase(Locale.ROOT).indexOf(w);
            return l.substring(s, s + w.length());
        }
        m = P2.matcher(l);
        return m.matches() ? m.group(1).trim() : null;
    }

    static String line(String now, String text) { return "- " + now + " " + text.replace('\r', ' ').replace('\n', ' ').trim(); }

    /** to the PC, on a thread of its own: by ntfy, or through the vault without it; then what became of it */
    static void send(final Context c, final String text, final Extra.Out o) {
        Bg.thread(new Runnable() { public void run() { o.text(deliver(c, text)); } }, "tnhud-topc").start();
    }

    /** the same, blocking */
    private static String deliver(Context c, String text) {
        String why = null;
        if (Ntfy.toPc(c)) {
            why = Ntfy.send(c, Ntfy.pc(c), text);
            if (why.isEmpty()) return "Sent to the PC by ntfy.";
            Incidents.log(c, "NTFY", "not sent: " + why);
        }
        Vault.keep(c, "ToPC.md", line(Vault.now(), text));
        Vault.flush(c);
        return (why == null ? "" : "ntfy: " + why + ". ") + "Sent to phone/ToPC.md in the vault" + (Vault.on(c) ? "; the PC has it after its next pull." : ": Termux is not set up, so it waits in the queue.");
    }

    static String answer(final Context c, String q) {
        String t = parse(q);
        if (t == null) return null;
        if (t.isEmpty()) {
            try {
                ClipboardManager cm = (ClipboardManager) c.getSystemService(Context.CLIPBOARD_SERVICE);
                ClipData cd = cm == null || !cm.hasPrimaryClip() ? null : cm.getPrimaryClip();
                CharSequence cs = cd == null || cd.getItemCount() == 0 ? null : cd.getItemAt(0).coerceToText(c);
                t = cs == null ? "" : cs.toString().trim();
            } catch (Throwable e) { Incidents.fail(c, "handoff clipboard", e); }
            if (t.isEmpty()) return "The clipboard is empty.";
            if (ClipVault.looksSensitive(t)) return "That looks like a code or password: not sent.";
        }
        if (android.os.Looper.myLooper() != android.os.Looper.getMainLooper()) return deliver(c, t);
        send(c, t, new Extra.Out() { public void text(String said) { Metro.toast(c, said); } public void plate(String label, Runnable act) { } });
        return "Sending to the PC\u2026";
    }
}
