package com.tokyonight.hud.live;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.SharedPreferences;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.regex.Pattern;

/**
 * Local 30-item clipboard history vault with pinned entries and 90-second auto-expiry for OTPs/codes.
 * Stored privately in app SharedPreferences; never synced or backed up.
 */
final class ClipVault {
    private ClipVault() { }

    static final int MAX = 30;
    static final long OTP_TTL = 90_000L;
    static final Pattern OTP_LIKE = Pattern.compile("^(?:\\d{4,8}|[A-Z0-9]{3,4}-[A-Z0-9]{3,4})$");

    static final class Entry {
        final String text;
        final long at;
        final boolean pinned;
        final boolean sensitive;

        Entry(String text, long at, boolean pinned, boolean sensitive) {
            this.text = text; this.at = at; this.pinned = pinned; this.sensitive = sensitive;
        }

        String preview() {
            if (sensitive) return "\u2022\u2022\u2022\u2022\u2022\u2022 OTP";
            String s = text.replace('\n', ' ').replace('\r', ' ').trim();
            return s.length() > 24 ? s.substring(0, 23) + "\u2026" : s;
        }
    }

    static boolean looksSensitive(String s) {
        if (s == null) return false;
        String t = s.trim();
        return OTP_LIKE.matcher(t).matches();
    }

    static String esc(String s) { return s.replace("\\", "\\\\").replace("\t", "\\t").replace("\n", "\\n").replace("\r", ""); }

    static String unesc(String s) {
        StringBuilder b = new StringBuilder(s.length());
        for (int i = 0; i < s.length(); i++) {
            char ch = s.charAt(i);
            if (ch == '\\' && i + 1 < s.length()) {
                char n = s.charAt(++i);
                if (n == 'n') b.append('\n');
                else if (n == 't') b.append('\t');
                else b.append(n);
            } else b.append(ch);
        }
        return b.toString();
    }

    /** captures the current Android clipboard primary clip if non-empty and new */
    static void capture(Context c) {
        if (c == null) return;
        try {
            ClipboardManager cm = (ClipboardManager) c.getSystemService(Context.CLIPBOARD_SERVICE);
            if (cm == null || !cm.hasPrimaryClip()) return;
            ClipData cd = cm.getPrimaryClip();
            if (cd == null || cd.getItemCount() == 0) return;
            boolean markedSensitive = false;
            try {
                if (cd.getDescription() != null && cd.getDescription().getExtras() != null) {
                    markedSensitive = cd.getDescription().getExtras().getBoolean("android.content.extra.IS_SENSITIVE", false);
                }
            } catch (Throwable ignored) { }
            CharSequence cs = cd.getItemAt(0).coerceToText(c);
            if (cs == null) return;
            String text = cs.toString().trim();
            if (text.isEmpty() || text.length() > 4000) return;
            add(c, text, markedSensitive || looksSensitive(text));
        } catch (Throwable ignored) { }
    }

    static synchronized void add(Context c, String text, boolean sensitive) {
        if (c == null || text == null || text.trim().isEmpty()) return;
        ArrayList<Entry> cur = list(c);
        boolean wasPinned = false;
        for (int i = cur.size() - 1; i >= 0; i--) {
            if (cur.get(i).text.equals(text)) {
                wasPinned = cur.get(i).pinned;
                cur.remove(i);
            }
        }
        cur.add(0, new Entry(text, System.currentTimeMillis(), wasPinned && !sensitive, sensitive));
        save(c, cur);
    }

    static synchronized ArrayList<Entry> list(Context c) {
        ArrayList<Entry> out = new ArrayList<Entry>();
        if (c == null) return out;
        SharedPreferences sp = Prefs.of(c);
        String raw = sp.getString("clipVault", "");
        long now = System.currentTimeMillis();
        boolean pruned = false;
        HashSet<String> seen = new HashSet<String>();
        ArrayList<Entry> pinned = new ArrayList<Entry>();
        ArrayList<Entry> recent = new ArrayList<Entry>();
        if (!raw.isEmpty()) {
            for (String line : raw.split("\n")) {
                if (line.isEmpty()) continue;
                String[] parts = line.split("\t", 4);
                if (parts.length < 4) continue;
                long at = 0;
                try { at = Long.parseLong(parts[0]); } catch (Throwable ignored) { }
                boolean pin = "1".equals(parts[1]);
                boolean sens = "1".equals(parts[2]);
                String text = unesc(parts[3]);
                if (text.isEmpty() || !seen.add(text)) continue;
                if (sens && now - at > OTP_TTL) { pruned = true; continue; }
                Entry e = new Entry(text, at, pin, sens);
                if (pin) pinned.add(e); else recent.add(e);
            }
        }
        out.addAll(pinned);
        out.addAll(recent);
        if (pruned) save(c, out);
        return out;
    }

    static synchronized boolean togglePin(Context c, String text) {
        ArrayList<Entry> cur = list(c);
        boolean nowPinned = false;
        for (int i = 0; i < cur.size(); i++) {
            Entry e = cur.get(i);
            if (e.text.equals(text) && !e.sensitive) {
                nowPinned = !e.pinned;
                cur.set(i, new Entry(e.text, e.at, nowPinned, false));
                break;
            }
        }
        save(c, cur);
        return nowPinned;
    }

    static synchronized void clearUnpinned(Context c) {
        ArrayList<Entry> keep = new ArrayList<Entry>();
        for (Entry e : list(c)) if (e.pinned) keep.add(e);
        save(c, keep);
    }

    private static void save(Context c, ArrayList<Entry> items) {
        StringBuilder sb = new StringBuilder();
        int unpinned = 0;
        for (Entry e : items) {
            if (!e.pinned && ++unpinned > MAX) continue;
            if (sb.length() > 0) sb.append('\n');
            sb.append(e.at).append('\t').append(e.pinned ? '1' : '0').append('\t').append(e.sensitive ? '1' : '0').append('\t').append(esc(e.text));
        }
        Prefs.of(c).edit().putString("clipVault", sb.toString()).apply();
    }
}
