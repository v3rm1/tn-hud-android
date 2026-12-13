package com.tokyonight.hud.live;

import android.content.ClipData;
import android.content.ClipDescription;
import android.content.ClipboardManager;
import android.content.Context;
import android.os.Build;
import android.os.PersistableBundle;

import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * OTP Code Extractor & Sensitive Copy: detects 4-8 digit sign-in / verification codes in incoming notifications
 * (matching the same keywords as NoteLog.secretish) so MetroShade and ShardView can offer a 1-tap COPY chip
 * that marks the clipboard entry IS_SENSITIVE (hidden from clipboard history).
 */
final class OtpHelper {
    private OtpHelper() { }

    static final Pattern KEYWORD = Pattern.compile("\\b(code|otp|tan|pin|passcode|verification|verify|2fa|sicherheitscode|best\u00e4tigungscode|einmalpasswort)\\b", Pattern.CASE_INSENSITIVE);
    static final Pattern DIGITS = Pattern.compile("(?:^|[^0-9])(\\d{4,8})(?:[^0-9]|$)");
    static final Pattern SPLIT_6 = Pattern.compile("(?:^|[^0-9])(\\d{3}[-\\s]\\d{3})(?:[^0-9]|$)");

    /** returns the verification code digits if the notification looks like an OTP, else null */
    static String extract(String title, String text) {
        String s = ((title == null ? "" : title) + " " + (text == null ? "" : text)).trim();
        if (s.isEmpty() || !KEYWORD.matcher(s).find()) return null;
        Matcher m = DIGITS.matcher(s);
        if (m.find()) return m.group(1);
        Matcher m2 = SPLIT_6.matcher(s);
        if (m2.find()) return m2.group(1).replaceAll("[^0-9]", "");
        return null;
    }

    static void copySensitive(Context c, String code) {
        if (c == null || code == null || code.isEmpty()) return;
        try {
            ClipboardManager cm = (ClipboardManager) c.getSystemService(Context.CLIPBOARD_SERVICE);
            if (cm == null) return;
            ClipData cd = ClipData.newPlainText("code", code);
            if (Build.VERSION.SDK_INT >= 33) {
                PersistableBundle ex = new PersistableBundle();
                ex.putBoolean(ClipDescription.EXTRA_IS_SENSITIVE, true);
                cd.getDescription().setExtras(ex);
            }
            cm.setPrimaryClip(cd);
            Metro.toast(c, "Copied code " + code);
        } catch (Throwable ignored) { }
    }
}
