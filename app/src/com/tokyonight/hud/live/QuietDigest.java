package com.tokyonight.hud.live;

import android.content.Context;
import android.content.SharedPreferences;

/**
 * Post-Quiet Digest Card for MetroShade: when FocusTimer or QuietSheet ends, records the quiet window
 * so MetroShade can show a collapsible "#000000" summary ("WHILE QUIET 42M · 2 VIP · 8 CHAT · 5 OTHER")
 * with a one-tap "CLEAR NON-VIP" button.
 */
final class QuietDigest {
    private QuietDigest() { }

    static void markStart(Context c) {
        SharedPreferences sp = Prefs.of(c);
        if (sp.getLong("qtDigestStart", 0) == 0) {
            sp.edit().putLong("qtDigestStart", System.currentTimeMillis()).apply();
        }
    }

    static void markEnd(Context c) {
        SharedPreferences sp = Prefs.of(c);
        long now = System.currentTimeMillis();
        long start = sp.getLong("qtDigestStart", 0);
        if (start <= 0 || now - start < 60000L) {
            sp.edit().remove("qtDigestStart").apply();
            return;
        }
        int mins = (int) Math.max(1, (now - start) / 60000L);
        sp.edit().putLong("qtDigestAt", now).putInt("qtDigestMin", mins).apply();
    }

    static boolean ready(Context c) {
        SharedPreferences sp = Prefs.of(c);
        long end = sp.getLong("qtDigestAt", 0);
        if (end <= 0 || System.currentTimeMillis() - end > 60 * 60000L) return false;
        return counts(c)[3] > 0;
    }

    static int minutes(Context c) { return Prefs.num(c, "qtDigestMin", 0); }

    /** returns {vip, chat, other, total} for clearable notifications since quiet started */
    static int[] counts(Context c) {
        long start = Prefs.of(c).getLong("qtDigestStart", 0);
        int vip = 0, chat = 0, other = 0;
        for (int i = 0; i < Link.nKey.length; i++) {
            if (i < Link.nClear.length && !Link.nClear[i]) continue;
            long when = i < Link.nWhen.length ? Link.nWhen[i] : 0;
            if (start > 0 && when > 0 && when < start) continue;
            String title = Moments.str(Link.nTitle, i);
            boolean isVip = Vip.is(c, title);
            boolean isChat = (i < Link.nConv.length && Link.nConv[i]) || (i < Link.nReply.length && Link.nReply[i]);
            if (isVip) vip++;
            else if (isChat) chat++;
            else other++;
        }
        return new int[]{vip, chat, other, vip + chat + other};
    }

    /** dismisses all clearable non-VIP notifications from the quiet window and closes the digest */
    static int clearNonVip(Context c) {
        long start = Prefs.of(c).getLong("qtDigestStart", 0);
        int cleared = 0;
        for (int i = 0; i < Link.nKey.length; i++) {
            if (i < Link.nClear.length && !Link.nClear[i]) continue;
            long when = i < Link.nWhen.length ? Link.nWhen[i] : 0;
            if (start > 0 && when > 0 && when < start) continue;
            if (Vip.is(c, Moments.str(Link.nTitle, i))) continue;
            Link.send(c, "dismiss", Link.nKey[i], 0);
            cleared++;
        }
        dismiss(c);
        return cleared;
    }

    static void dismiss(Context c) {
        Prefs.of(c).edit().remove("qtDigestAt").remove("qtDigestStart").remove("qtDigestMin").apply();
    }
}
