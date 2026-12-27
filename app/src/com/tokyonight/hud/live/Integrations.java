package com.tokyonight.hud.live;

import android.app.SearchManager;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.database.Cursor;
import android.net.Uri;
import android.provider.ContactsContract;

import java.util.Locale;

/**
 * Seamless app integrations for Gmail, Google Drive, Claude, Gemini, Obsidian, WhatsApp and Telegram:
 *   - dock "claude <prompt>" / "gem <prompt>": direct prompt dispatch via ACTION_SEND + clipboard fallback
 *   - dock "daily <text>" / "obs <query>": Obsidian daily note append + vault search/open deep-link
 *   - dock "mail <person> [subject]": contact email lookup -> Gmail compose
 *   - dock "drive <query>" / "drive scan": Google Drive search or document scanner
 *   - dock "wa <name> [msg]" / "tg <name>": direct WhatsApp/Telegram chat jump
 *   - thread mute helper (pref "mtThreads") for 1-hour group-chat thread muting in MetroShade
 */
final class Integrations {
    private Integrations() { }

    static final String PKG_CLAUDE = "com.anthropic.claude";
    static final String PKG_GEMINI = "com.google.android.apps.bard";
    static final String PKG_GMAIL = "com.google.android.gm";
    static final String PKG_DRIVE = "com.google.android.apps.docs";
    static final String PKG_OBSIDIAN = "md.obsidian";
    static final String PREF_MUTED = "mtThreads";

    static String sendToAi(Context c, String pkg, String name, String prompt) {
        String p = prompt == null ? "" : prompt.trim();
        if (p.isEmpty()) {
            Intent launch = c.getPackageManager().getLaunchIntentForPackage(pkg);
            if (launch != null) { launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK); c.startActivity(launch); return "Opening " + name + "."; }
            return name + " is not installed.";
        }
        try {
            ClipboardManager cm = (ClipboardManager) c.getSystemService(Context.CLIPBOARD_SERVICE);
            if (cm != null) cm.setPrimaryClip(ClipData.newPlainText("prompt", p));
        } catch (Throwable ignored) { }
        try {
            Intent send = new Intent(Intent.ACTION_SEND).setType("text/plain").setPackage(pkg)
                    .putExtra(Intent.EXTRA_TEXT, p).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            c.startActivity(send);
            return "Sent to " + name + ".";
        } catch (Throwable t) {
            try {
                Intent launch = c.getPackageManager().getLaunchIntentForPackage(pkg);
                if (launch != null) { launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK); c.startActivity(launch); return "Copied prompt & opened " + name + "."; }
            } catch (Throwable ignored) { }
            return name + " is not installed.";
        }
    }

    static String slugOf(String title) {
        String s = title == null ? "" : title.trim().toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9\\s-]", "").replaceAll("\\s+", "-");
        if (s.length() > 48) s = s.substring(0, 48);
        s = s.replaceAll("^-+|-+$", "");
        return s.isEmpty() ? "note-" + Vault.today() : s;
    }

    static String saveFullNote(Context c, String title, String body) {
        if (body == null || body.trim().isEmpty()) return "Nothing to save.";
        if (!Vault.on(c)) return "Obsidian full note needs Termux set up for TN-HUD.";
        String heading = title != null && !title.trim().isEmpty() ? title.trim() : body.trim().split("\\r?\\n")[0];
        if (heading.length() > 60) heading = heading.substring(0, 60).trim();
        String file = "Notes/" + slugOf(heading) + ".md";
        Vault.append(c, file, "# " + Vault.one(heading) + "\n\n" + body.trim() + "\n", null);
        openObsidian(c, file);
        return "Saved " + file;
    }

    /** dock "slots", "slots tomorrow", "slots week": formats >=1h open calendar blocks and copies to clipboard */
    static String freeSlots(Context c, String arg) {
        String w = arg == null ? "" : arg.trim().toLowerCase(Locale.ROOT);
        int days = "week".equals(w) ? 5 : 1;
        int startOff = "tomorrow".equals(w) ? 1 : 0;
        java.text.SimpleDateFormat df = new java.text.SimpleDateFormat("EEE", Locale.UK);
        long now = System.currentTimeMillis();
        StringBuilder out = new StringBuilder();
        for (int off = startOff; off < startOff + days; off++) {
            java.util.Calendar cal = java.util.Calendar.getInstance();
            cal.setTimeInMillis(HomeData.dayStart());
            cal.add(java.util.Calendar.DAY_OF_YEAR, off);
            long day0 = cal.getTimeInMillis();
            long from = Math.max(off == 0 ? now : day0 + 9 * 3600000L, day0 + 9 * 3600000L);
            long to = day0 + 18 * 3600000L;
            if (from >= to) continue;
            java.util.ArrayList<HomeData.Item> ev = new java.util.ArrayList<HomeData.Item>();
            for (HomeData.Item e : HomeData.eventsOn(c, day0)) if (!e.allDay && e.end > e.at) ev.add(e);
            StringBuilder dayLine = new StringBuilder();
            for (long[] g : DayPlan.gaps(ev, from, to)) {
                if (g[1] - g[0] < 60 * 60000L) continue;
                if (dayLine.length() > 0) dayLine.append(", ");
                dayLine.append(Day.hm(g[0])).append("\u2013").append(Day.hm(g[1]));
            }
            if (dayLine.length() > 0) {
                if (out.length() > 0) out.append('\n');
                out.append(df.format(new java.util.Date(day0))).append(": ").append(dayLine);
            }
        }
        String res = out.toString();
        if (res.isEmpty()) return "No 1h+ free slots found.";
        try {
            ClipboardManager cm = (ClipboardManager) c.getSystemService(Context.CLIPBOARD_SERVICE);
            if (cm != null) cm.setPrimaryClip(ClipData.newPlainText("slots", res));
        } catch (Throwable ignored) { }
        return res + "\n(copied to clipboard)";
    }

    static String appendDaily(Context c, String text) {
        if (text == null || text.trim().isEmpty()) return "Usage: daily <note>";
        if (!Vault.on(c)) return "Obsidian daily note needs Termux set up for TN-HUD.";
        Vault.append(c, "Daily/" + Vault.today() + ".md", "- " + Vault.now() + " " + Vault.one(text), null);
        return "Added to Daily/" + Vault.today() + ".md";
    }

    static String urlEnc(String s) {
        try { return java.net.URLEncoder.encode(s, "UTF-8").replace("+", "%20"); }
        catch (Throwable t) { return s; }
    }

    static String buildObsidianUri(String query) {
        String q = query == null ? "" : query.trim();
        if (q.isEmpty()) return "obsidian://open";
        if (q.endsWith(".md") || q.contains("/")) return "obsidian://open?vault=" + urlEnc(Vault.ROOT.substring(Vault.ROOT.lastIndexOf('/') + 1)) + "&file=" + urlEnc(Vault.vaultPath(q));
        return "obsidian://search?query=" + urlEnc(q);
    }

    static String openObsidian(Context c, String query) {
        try {
            c.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(buildObsidianUri(query))).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            return query == null || query.trim().isEmpty() ? "Opening Obsidian." : "Searching Obsidian for " + query.trim();
        } catch (Throwable t) {
            try {
                Intent i = c.getPackageManager().getLaunchIntentForPackage(PKG_OBSIDIAN);
                if (i != null) { i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK); c.startActivity(i); return "Opening Obsidian."; }
            } catch (Throwable ignored) { }
            return "Obsidian is not installed.";
        }
    }

    static String buildMailtoUri(String email, String subject) {
        String base = "mailto:" + (email == null ? "" : email.trim());
        return subject == null || subject.trim().isEmpty() ? base : base + "?subject=" + urlEnc(subject.trim());
    }

    static String gmailCompose(Context c, String arg) {
        String a = arg == null ? "" : arg.trim();
        if (a.isEmpty()) return "Usage: mail <person or email> [subject]";
        int sp = a.indexOf(' ');
        String who = sp > 0 ? a.substring(0, sp).trim() : a;
        String subj = sp > 0 ? a.substring(sp + 1).trim() : "";
        String email = who.contains("@") ? who : findEmail(c, who);
        if (email == null) return "No email found for " + who;
        try {
            Intent i = new Intent(Intent.ACTION_SENDTO, Uri.parse(buildMailtoUri(email, subj))).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            i.setPackage(PKG_GMAIL);
            c.startActivity(i);
            return "Composing to " + email;
        } catch (Throwable t) {
            try {
                c.startActivity(new Intent(Intent.ACTION_SENDTO, Uri.parse(buildMailtoUri(email, subj))).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                return "Composing to " + email;
            } catch (Throwable ignored) { return "No mail app found."; }
        }
    }

    private static String findEmail(Context c, String needle) {
        String q = needle.toLowerCase(Locale.ROOT);
        try {
            Cursor cur = c.getContentResolver().query(ContactsContract.CommonDataKinds.Email.CONTENT_URI,
                    new String[]{ContactsContract.CommonDataKinds.Email.DISPLAY_NAME, ContactsContract.CommonDataKinds.Email.ADDRESS},
                    null, null, null);
            if (cur != null) {
                try {
                    while (cur.moveToNext()) {
                        String nm = cur.getString(0), em = cur.getString(1);
                        if (em != null && nm != null && nm.toLowerCase(Locale.ROOT).contains(q)) return em.trim();
                    }
                } finally { cur.close(); }
            }
        } catch (Throwable ignored) { }
        return null;
    }

    static String drive(Context c, String arg) {
        String q = arg == null ? "" : arg.trim();
        if ("scan".equalsIgnoreCase(q)) {
            try {
                Intent i = new Intent("com.google.android.apps.docs.doclist.documentopener.SCAN").setPackage(PKG_DRIVE).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                c.startActivity(i);
                return "Opening Drive scanner.";
            } catch (Throwable ignored) { }
        }
        if (!q.isEmpty() && !"scan".equalsIgnoreCase(q)) {
            try {
                Intent i = new Intent(Intent.ACTION_SEARCH).setPackage(PKG_DRIVE).putExtra(SearchManager.QUERY, q).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                c.startActivity(i);
                return "Searching Drive for " + q;
            } catch (Throwable ignored) { }
        }
        try {
            Intent i = c.getPackageManager().getLaunchIntentForPackage(PKG_DRIVE);
            if (i != null) { i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK); c.startActivity(i); return "Opening Google Drive."; }
        } catch (Throwable ignored) { }
        return "Google Drive is not installed.";
    }

    static String cleanPhone(String raw) {
        if (raw == null) return "";
        String d = raw.replaceAll("[^0-9+]", "");
        if (d.startsWith("00")) d = "+" + d.substring(2);
        return d.startsWith("+") ? d.substring(1) : d;
    }

    static String chatJump(Context c, boolean whatsapp, String arg) {
        String a = arg == null ? "" : arg.trim();
        if (a.isEmpty()) return whatsapp ? "Usage: wa <name> [message]" : "Usage: tg <name or @handle>";
        int sp = a.indexOf(' ');
        String who = sp > 0 ? a.substring(0, sp).trim() : a;
        String msg = sp > 0 ? a.substring(sp + 1).trim() : "";
        if (!whatsapp && who.startsWith("@")) {
            try {
                c.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse("https://t.me/" + who.substring(1))).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                return "Opening Telegram " + who;
            } catch (Throwable ignored) { return "Could not open Telegram."; }
        }
        String phone = findPhone(c, who);
        if (phone == null) return "No phone number found for " + who;
        String digits = cleanPhone(phone);
        String url = whatsapp
                ? "https://wa.me/" + digits + (msg.isEmpty() ? "" : "?text=" + Uri.encode(msg))
                : "https://t.me/+" + digits;
        try {
            c.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            return "Opening " + (whatsapp ? "WhatsApp" : "Telegram") + " for " + who;
        } catch (Throwable t) { return "Could not open chat."; }
    }

    /** the chat with someone, with a text ready in it: WhatsApp takes it along, for another app it is copied. Nothing is sent */
    static void chat(Context c, String pkg, String who, String text) {
        if (pkg.startsWith("com.whatsapp") && write(c, who, text).startsWith("Opening")) return;
        Intent i = c.getPackageManager().getLaunchIntentForPackage(pkg); if (i == null) { Metro.toast(c, "The app is gone"); return; }
        if (!text.isEmpty()) { Options.copy(c, text).run(); Metro.toast(c, "Copied: paste it in the chat with " + who); }
        Options.go(c, i);
    }

    /** WhatsApp with a message ready for a number or a full name; you send it there */
    static String write(Context c, String who, String text) {
        String num = Options.digits(who) ? who : findPhone(c, who.trim()); if (num == null) return "No phone number found for " + who;
        try {
            c.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse("https://wa.me/" + cleanPhone(num) + (text.isEmpty() ? "" : "?text=" + Uri.encode(text)))).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            return "Opening WhatsApp for " + who;
        } catch (Throwable t) {
            return "Could not open the chat.";
        }
    }

    private static String findPhone(Context c, String needle) {
        String q = needle.toLowerCase(Locale.ROOT);
        try {
            Cursor cur = c.getContentResolver().query(ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                    new String[]{ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME, ContactsContract.CommonDataKinds.Phone.NUMBER},
                    null, null, null);
            if (cur != null) {
                try {
                    while (cur.moveToNext()) {
                        String nm = cur.getString(0), num = cur.getString(1);
                        if (num != null && nm != null && nm.toLowerCase(Locale.ROOT).contains(q)) return num.trim();
                    }
                } finally { cur.close(); }
            }
        } catch (Throwable ignored) { }
        return null;
    }

    static void muteThread(Context c, String threadKey, long durMs) {
        if (c == null || threadKey == null || threadKey.trim().isEmpty()) return;
        String clean = threadKey.replace('|', ' ').replace('\n', ' ').trim();
        long now = System.currentTimeMillis(), until = now + durMs;
        StringBuilder b = new StringBuilder();
        for (String ln : Prefs.str(c, PREF_MUTED, "").split("\n")) {
            String[] p = ln.split("\\|", 2);
            if (p.length == 2 && !p[1].equals(clean)) {
                try { if (Long.parseLong(p[0]) > now) b.append(ln).append('\n'); } catch (NumberFormatException ignored) { }
            }
        }
        b.append(until).append('|').append(clean);
        Prefs.of(c).edit().putString(PREF_MUTED, b.toString()).apply();
    }

    static boolean isThreadMuted(Context c, String threadKey) {
        if (c == null || threadKey == null || threadKey.trim().isEmpty()) return false;
        String clean = threadKey.replace('|', ' ').replace('\n', ' ').trim();
        long now = System.currentTimeMillis();
        for (String ln : Prefs.str(c, PREF_MUTED, "").split("\n")) {
            String[] p = ln.split("\\|", 2);
            if (p.length == 2 && p[1].equals(clean)) {
                try { if (Long.parseLong(p[0]) > now) return true; } catch (NumberFormatException ignored) { }
            }
        }
        return false;
    }
}
