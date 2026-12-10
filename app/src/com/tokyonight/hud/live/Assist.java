package com.tokyonight.hud.live;

import android.content.Context;
import android.content.Intent;

import java.util.ArrayList;
import java.util.Locale;

/**
 * Ask as the phone's assistant: the hand-offs to other apps, with your defaults (Google Tasks, Google Calendar,
 * Samsung Music; Google Keep for notes; the Claude app for questions too big for the on-device model).
 *   open      an app by its name (best match among the launchable apps), or one of TN-HUD's pages
 *   music     Samsung Music's play-from-search; a mood ("something calm") lets the model pick an artist from your own
 *             library (MediaStore, with the audio permission), else the words go as they are
 *   tasks     Google Tasks' share screen (ShareWithTaskListsActivity), the text filled in
 *   messages  the latest conversations (never secret ones or ones hidden on the lock screen), and a reply through the
 *             notification's own reply action
 */
final class Assist {
    private Assist() { }

    static final String TASKS = "com.google.android.apps.tasks", MUSIC = "com.sec.android.app.music", KEEP = "com.google.android.keep",
            CLAUDE = "com.anthropic.claude", CAL = "com.google.android.calendar";

    static boolean installed(Context c, String pkg) { try { c.getPackageManager().getApplicationInfo(pkg, 0); return true; } catch (Throwable t) { return false; } }

    /** {label, intent} of the best-matching app or TN-HUD page, or null */
    static Object[] app(Context c, String name) {
        String n = name.toLowerCase(Locale.getDefault()).replaceAll("^the |\\s+app$", "").trim();
        if (n.isEmpty()) return null;
        for (int i = 0; i < Search.PAGES.length; i++) {
            String pg = Search.PAGES[i][0].toLowerCase(Locale.ROOT);
            if (pg.equals(n) || pg.startsWith(n + " ") || (n.length() >= 4 && pg.contains(n))) {
                Class<?> a = i == 0 ? InsightAct.class : i == 1 ? TracksAct.class : i == 2 ? PeakAct.class : i == 4 ? WatchAct.class : i == 5 ? ShopAct.class
                        : i == 6 ? QuestAct.class : i == 7 ? TripAct.class : i == 8 ? WeekendAct.class : i == 9 ? WeekAheadAct.class : i == 10 ? PostcardAct.class : i == 11 ? FujiAct.class : i == 12 ? MeterAct.class : i == 13 ? FujiAct.class : i == 16 ? SummitAct.class : i == 17 ? AlignAct.class : i == 18 ? KitchenAct.class : i == 19 ? FermentAct.class : i == 20 ? MusicAct.class : i == 21 ? RewindAct.class : i == 22 ? GameNightAct.class : i == 23 ? RouletteAct.class : i == 24 ? IsoAct.class : i == 25 ? RoomsAct.class : i == 26 ? SignalAct.class : i == 27 ? SquareAct.class : i == 28 ? ErrandAct.class : i == 29 ? KitchenAct.class : SetWallpaper.class;
                if (i == 14 || i == 15) return new Object[]{Search.PAGES[i][0], new Intent(c, BuzzAct.class).putExtra("to", i == 14 ? "home" : "work")};
                if (i == 29) return new Object[]{Search.PAGES[i][0], new Intent(c, a).putExtra("page", "groceries")};
                return new Object[]{Search.PAGES[i][0], new Intent(c, a)};
            }
        }
        android.content.pm.PackageManager pm = c.getPackageManager();
        Intent q = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER);
        android.content.pm.ResolveInfo best = null; int bs = 0;
        for (android.content.pm.ResolveInfo ri : pm.queryIntentActivities(q, 0)) {
            String l = String.valueOf(ri.loadLabel(pm)).toLowerCase(Locale.getDefault());
            int s = l.equals(n) ? 4 : l.startsWith(n) ? 3 : (" " + l).contains(" " + n) ? 2 : l.contains(n) ? 1 : 0;
            if (s > bs) { bs = s; best = ri; }
        }
        if (best == null) return null;
        Intent i = pm.getLaunchIntentForPackage(best.activityInfo.packageName);
        if (i == null) i = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER).setClassName(best.activityInfo.packageName, best.activityInfo.name);
        return new Object[]{String.valueOf(best.loadLabel(pm)), i};
    }

    static final String MOODS = "(?i).*\\b(calm|relax|relaxing|chill|focus|study|sleep|upbeat|happy|party|energetic|sad|mellow|workout|gym|run|running|dinner|romantic|morning|rainy|cosy|cozy|something)\\b.*";

    /** play in Samsung Music (or any player); blocking when the model picks from your library */
    static String music(Context c, String what) {
        String q = what.trim(), said = q;
        if (q.matches(MOODS) || q.toLowerCase(Locale.ROOT).matches("(?:a )?mix\\b.*")) {
            String mix = Mix.make(c, q.replaceFirst("(?i)^(?:a )?mix\\s*(?:for|of)?\\s*", ""));   // a queue from several artists, as a playlist
            if (mix != null) return mix;
        }
        if (q.matches(MOODS)) {
            String a = pickArtist(c, q);
            if (a != null) { q = a; said = q + " (for “" + what.trim() + "”)"; }
        }
        Intent i = new Intent(android.provider.MediaStore.INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH).putExtra(android.app.SearchManager.QUERY, q)
                .putExtra(android.provider.MediaStore.EXTRA_MEDIA_FOCUS, "vnd.android.cursor.item/*").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        try { c.startActivity(new Intent(i).setPackage(MUSIC)); return "Playing " + said; }
        catch (Throwable t) {
            try { c.startActivity(i); return "Playing " + said; } catch (Throwable t2) { return "No music app takes a search"; }
        }
    }

    /** an artist from your own library that fits a mood, chosen by the model; null without the permission or the model */
    static String pickArtist(Context c, String mood) {
        String perm = android.os.Build.VERSION.SDK_INT >= 33 ? "android.permission.READ_MEDIA_AUDIO" : "android.permission.READ_EXTERNAL_STORAGE";
        if (c.checkSelfPermission(perm) != 0 || !Ask.on(c)) return null;
        java.util.LinkedHashMap<String, Integer> n = new java.util.LinkedHashMap<String, Integer>();
        android.database.Cursor k = null;
        try {
            k = c.getContentResolver().query(android.provider.MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, new String[]{android.provider.MediaStore.Audio.Media.ARTIST},
                    android.provider.MediaStore.Audio.Media.IS_MUSIC + "!=0", null, null);
            while (k != null && k.moveToNext()) {
                String a = k.getString(0);
                if (a == null || a.isEmpty() || a.equals("<unknown>")) continue;
                n.put(a, (n.containsKey(a) ? n.get(a) : 0) + 1);
            }
        } catch (Throwable t) { return null; } finally { if (k != null) k.close(); }
        if (n.isEmpty()) return null;
        ArrayList<java.util.Map.Entry<String, Integer>> E = new ArrayList<java.util.Map.Entry<String, Integer>>(n.entrySet());
        java.util.Collections.sort(E, new java.util.Comparator<java.util.Map.Entry<String, Integer>>() {
            public int compare(java.util.Map.Entry<String, Integer> a, java.util.Map.Entry<String, Integer> b) { return b.getValue() - a.getValue(); } });
        org.json.JSONArray en = new org.json.JSONArray();
        for (int i = 0; i < E.size() && i < 80; i++) en.put(E.get(i).getKey());
        try {
            if (!Mind.readyNow(c)) return null;
            org.json.JSONObject schema = new org.json.JSONObject().put("type", "object").put("properties", new org.json.JSONObject()
                    .put("artist", new org.json.JSONObject().put("type", "string").put("enum", en))).put("required", new org.json.JSONArray().put("artist"));
            org.json.JSONArray m = new org.json.JSONArray()
                    .put(new org.json.JSONObject().put("role", "system").put("content", "Pick the one artist from the user's music library that best fits what they asked for. Output JSON only: artist."))
                    .put(new org.json.JSONObject().put("role", "user").put("content", mood));
            String a = new org.json.JSONObject(Ask.complete(c, m, schema, 30)).optString("artist", "");
            return a.isEmpty() ? null : a;
        } catch (Throwable t) { return null; }
    }

    /** Google Tasks' own add screen with the text (else any app that takes shared text) */
    static Intent task(Context c, String text) {
        Intent i = new Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        if (installed(c, TASKS)) return i.setClassName(TASKS, "com.google.android.apps.tasks.ui.ShareWithTaskListsActivity");
        return Intent.createChooser(i, "Add the to-do to").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
    }

    static Intent note(Context c, String text) {
        Intent i = new Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        return installed(c, KEEP) ? i.setPackage(KEEP) : Intent.createChooser(i, "Keep the note in").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
    }

    /** a walk in Komoot (it takes map points): its planner at that place, or null without Komoot */
    static Intent komoot(Context c, double lat, double lon, String name) {
        if (!installed(c, "de.komoot.android")) return null;
        return new Intent(Intent.ACTION_VIEW, android.net.Uri.parse(String.format(Locale.US, "geo:%.6f,%.6f?q=%.6f,%.6f(%s)", lat, lon, lat, lon, android.net.Uri.encode(name))))
                .setPackage("de.komoot.android").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
    }

    static Intent claude(Context c, String text) {
        Intent i = new Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        return installed(c, CLAUDE) ? i.setPackage(CLAUDE) : null;
    }

    /** the conversations' latest messages, newest first: {index, who, app, text}; never secret or lock-hidden ones */
    static ArrayList<Object[]> messages(Context c, String person) {
        ArrayList<Object[]> L = new ArrayList<Object[]>();
        String p = person == null ? "" : person.toLowerCase(Locale.getDefault()).trim();
        for (int i = 0; i < Link.nKey.length; i++) {
            boolean conv = (i < Link.nConv.length && Link.nConv[i]) || (i < Link.nReply.length && Link.nReply[i]);
            if (!conv || (i < Link.nVis.length && Link.nVis[i] < 0) || Link.hiddenOnLock(c, i)) continue;
            String who = Bonds.partner(i);
            if (who == null) who = i < Link.nTitle.length ? Link.nTitle[i] : "";
            if (!p.isEmpty() && (who == null || !who.toLowerCase(Locale.getDefault()).contains(p))) continue;
            String text = i < Link.nText.length && Link.nText[i] != null ? Link.nText[i] : "";
            L.add(new Object[]{i, who, i < Link.nApp.length ? Link.nApp[i] : "", text, i < Link.nWhen.length ? Link.nWhen[i] : 0L});
        }
        java.util.Collections.sort(L, new java.util.Comparator<Object[]>() { public int compare(Object[] a, Object[] b) { return Long.compare((Long) b[4], (Long) a[4]); } });
        return L;
    }

    /** volume (media) or brightness, 0-100; a line for the transcript */
    static String level(Context c, String what, int lv) {
        lv = Math.max(0, Math.min(100, lv));
        if ("brightness".equals(what)) {
            if (!android.provider.Settings.System.canWrite(c)) return "Brightness needs the modify-settings permission (Settings › Apps › TN-HUD › Modify system settings)";
            android.provider.Settings.System.putInt(c.getContentResolver(), android.provider.Settings.System.SCREEN_BRIGHTNESS_MODE, android.provider.Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL);
            android.provider.Settings.System.putInt(c.getContentResolver(), android.provider.Settings.System.SCREEN_BRIGHTNESS, Math.max(1, lv * 255 / 100));
            return "Brightness " + lv + " %";
        }
        android.media.AudioManager am = (android.media.AudioManager) c.getSystemService(Context.AUDIO_SERVICE);
        if (am == null) return "No volume control";
        int max = am.getStreamMaxVolume(android.media.AudioManager.STREAM_MUSIC);
        am.setStreamVolume(android.media.AudioManager.STREAM_MUSIC, Math.round(max * lv / 100f), android.media.AudioManager.FLAG_SHOW_UI);
        return "Volume " + lv + " %";
    }
}
