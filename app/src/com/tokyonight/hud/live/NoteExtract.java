package com.tokyonight.hud.live;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;

import java.util.ArrayList;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Dock "lastlink" & "lastaddr": scans recent NoteLog entries (newest first) for the most recent URL
 * (cleaned via CleanUrl and copied) or street address (copied and opened in Maps).
 */
final class NoteExtract {
    private NoteExtract() { }

    static final Pattern ADDR = Pattern.compile("\\b([A-ZÄÖÜ][a-zäöüßA-ZÄÖÜ\\-]{2,24}(?:straße|strasse|str\\.|weg|allee|platz|ring|gasse|st\\.?|ave\\.?|rd\\.?|blvd\\.?)\\s+\\d{1,4}[a-zA-Z]?)\\b");

    static String findAddress(String text) {
        if (text == null || text.isEmpty()) return null;
        Matcher m = ADDR.matcher(text);
        return m.find() ? m.group(1).trim() : null;
    }

    static String lastLink(Context c) {
        ArrayList<String[]> all = NoteLog.find(c, "", 200);
        for (String[] p : all) {
            String hay = (p[2] + " " + p[3]).trim();
            String url = CleanUrl.extractAndClean(hay);
            if (url != null) {
                copy(c, "url", url);
                return url + "\n(from " + p[1] + " · copied)";
            }
        }
        return "No link found in recent notifications.";
    }

    static String lastAddr(Context c) {
        ArrayList<String[]> all = NoteLog.find(c, "", 200);
        for (String[] p : all) {
            String hay = (p[2] + " " + p[3]).trim();
            Object[] qd = Quadrate.find(c, hay);
            String addr = qd != null ? String.valueOf(qd[0]) : findAddress(hay);
            if (addr == null) addr = Named.pick(Named.in(c, hay), Named.PLACE);
            if (addr != null) {
                copy(c, "address", addr);
                try {
                    c.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0?q=" + Integrations.urlEnc(addr))).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                } catch (Throwable ignored) { }
                return addr + "\n(from " + p[1] + " · copied & opened in Maps)";
            }
        }
        return "No address found in recent notifications.";
    }

    private static void copy(Context c, String label, String val) {
        try {
            ClipboardManager cm = (ClipboardManager) c.getSystemService(Context.CLIPBOARD_SERVICE);
            if (cm != null) cm.setPrimaryClip(ClipData.newPlainText(label, val));
        } catch (Throwable ignored) { }
    }
}
