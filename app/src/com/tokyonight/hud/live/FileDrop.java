package com.tokyonight.hud.live;

import android.content.ClipData;
import android.content.ContentUris;
import android.content.Context;
import android.content.Intent;
import android.database.Cursor;
import android.net.Uri;
import android.provider.MediaStore;

import java.util.ArrayList;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Files to the PC with LocalSend (localsend.org), the open file sharing over your own Wi-Fi: "send the last photo to my pc", "send the
 * last 3 screenshots to my pc", "send the last download to my laptop", "send file budget to my pc". LocalSend opens with them loaded and
 * the PC is tapped there: it has no way for another app to choose the receiver. parse is pure (FileDropTest).
 */
final class FileDrop {
    private FileDrop() { }

    static final String PKG = "org.localsend.localsend_app";
    private static final int MOST = 20;

    private static final String PC = " (?:to|on|onto) (?:my |the )?(?:pc|computer|laptop|desktop|mac)$";
    private static final Pattern LAST = Pattern.compile("^(?:send|push|beam|share|put) (?:the |my )?(?:last|latest|newest) (?:(\\d{1,2}|two|three|four|five|ten) )?(photo|picture|screenshot|video|download|file)s?" + PC);
    private static final Pattern NAMED = Pattern.compile("^(?:send|push|beam|share|put) (?:the |my )?file (.{2,80}?)" + PC);

    /** what is meant: kind is photo, screenshot, video, download or named */
    static final class Ask { String kind, name; int n = 1; }

    static Ask parse(String line) {
        String l = line.trim().toLowerCase(Locale.ROOT).replaceAll("[.!]+$", "");
        Ask a = new Ask();
        Matcher m = LAST.matcher(l);
        if (m.matches()) {
            a.kind = m.group(2).equals("picture") ? "photo" : m.group(2).equals("file") ? "download" : m.group(2);
            if (m.group(1) != null) {
                int w = java.util.Arrays.asList("two", "three", "four", "five").indexOf(m.group(1));
                a.n = w >= 0 ? w + 2 : m.group(1).equals("ten") ? 10 : Math.max(1, Math.min(MOST, Integer.parseInt(m.group(1))));
            }
            return a;
        }
        m = NAMED.matcher(l);
        if (!m.matches()) return null;
        a.kind = "named";
        a.name = m.group(1).trim();
        return a;
    }

    /** the files meant, newest first */
    private static ArrayList<Files.Found> find(Context c, Ask a) {
        Uri t = a.kind.equals("video") ? MediaStore.Video.Media.EXTERNAL_CONTENT_URI : a.kind.equals("download") ? MediaStore.Downloads.EXTERNAL_CONTENT_URI
                : a.kind.equals("named") ? MediaStore.Files.getContentUri("external") : MediaStore.Images.Media.EXTERNAL_CONTENT_URI;
        String path = MediaStore.MediaColumns.RELATIVE_PATH, name = MediaStore.MediaColumns.DISPLAY_NAME, where = MediaStore.MediaColumns.SIZE + " > 0";
        String[] with = null;
        if (a.kind.equals("photo")) where += " AND " + path + " LIKE 'DCIM/%' AND " + path + " NOT LIKE '%Screenshots%'";
        else if (a.kind.equals("screenshot")) where += " AND " + path + " LIKE '%Screenshots%'";
        else if (a.kind.equals("named")) { where += " AND " + name + " LIKE ? ESCAPE '\\'"; with = new String[]{Files.like(a.name)}; }
        ArrayList<Files.Found> L = new ArrayList<Files.Found>();
        Cursor k = c.getContentResolver().query(t, new String[]{MediaStore.MediaColumns._ID, name, MediaStore.MediaColumns.MIME_TYPE, path, MediaStore.MediaColumns.SIZE, MediaStore.MediaColumns.DATE_ADDED},
                where, with, MediaStore.MediaColumns.DATE_ADDED + " DESC");
        if (k == null) return L;
        try {
            while (k.moveToNext() && L.size() < a.n) if (k.getString(1) != null) L.add(new Files.Found(k.getString(1), k.getString(2), Files.where(k.getString(3)), k.getLong(4), k.getLong(5) * 1000L, ContentUris.withAppendedId(t, k.getLong(0))));
        } finally { k.close(); }
        return L;
    }

    static boolean installed(Context c) { return Assist.installed(c, PKG); }

    static void send(Context c, java.util.List<Files.Found> L) {
        ArrayList<Uri> U = new ArrayList<Uri>();
        ClipData d = null;
        String mime = null;
        for (Files.Found f : L) {
            U.add(f.uri);
            if (d == null) d = ClipData.newRawUri(f.name, f.uri); else d.addItem(new ClipData.Item(f.uri));
            String own = f.mime == null ? "*/*" : f.mime;
            mime = mime == null || mime.equals(own) ? own : "*/*";
        }
        Intent i = new Intent(U.size() == 1 ? Intent.ACTION_SEND : Intent.ACTION_SEND_MULTIPLE).setType(mime).setPackage(PKG).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        if (U.size() == 1) i.putExtra(Intent.EXTRA_STREAM, U.get(0)); else i.putParcelableArrayListExtra(Intent.EXTRA_STREAM, U);
        i.setClipData(d);
        Options.go(c, i);
    }

    static void run(final Context c, String line, Extra.Out o) {
        Ask a = parse(line);
        if (!installed(c)) { o.text("LocalSend isn't installed: it carries files to the PC over your Wi-Fi (localsend.org, also on the PC)."); return; }
        if (!Files.all() && !a.kind.equals("photo") && !a.kind.equals("screenshot")) { o.text("For that TN-HUD needs \"All files access\": type \"file \" and a name in the search bar, it offers the switch."); return; }
        final ArrayList<Files.Found> L = find(c, a);
        if (L.isEmpty()) { o.text(a.name != null ? "No file called \"" + a.name + "\"." : "No " + a.kind + " found."); return; }
        StringBuilder b = new StringBuilder("In LocalSend, tap your PC:");
        for (Files.Found f : L) b.append('\n').append(f.name).append(", ").append(new java.text.SimpleDateFormat("EEE d MMM HH:mm", Locale.UK).format(new java.util.Date(f.at)));
        o.text(b.toString());
        o.plate("AGAIN", new Runnable() { public void run() { send(c, L); } });
        send(c, L);
    }
}
