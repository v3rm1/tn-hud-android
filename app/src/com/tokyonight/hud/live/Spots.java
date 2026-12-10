package com.tokyonight.hud.live;

import android.content.Context;
import android.content.SharedPreferences;
import android.location.Location;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Locale;

/**
 * Places beyond home and work, what each place does to the phone, and where the time went.
 *
 *   named places   "a place here…" in settings: a name, the fix (and the Wi-Fi you're on). Recognised like home and
 *                  work (its Wi-Fi, or within 150 m, more for a rough fix); to-dos can name it ("towel @gym"), and the
 *                  learning keys it on its own. Pref plNamed, a line each: name|lat|lon|accuracy|ssid
 *   profiles       per place (home, work, a named place): ringer (leave, learn, sound, vibrate, silent), Do Not
 *                  Disturb (leave, on, off), the home view to show, the lock look (leave, tiles, HUD). Applied on
 *                  arrival; what was there before comes back on leaving. "learn" keeps the ringer you choose at that
 *                  place. Prefs pf<what>_<place>
 *   timeline       each change of place with the time and the battery (pref plLog, 14 days): Insights › Places shows
 *                  per place the time there, screen time, the apps used most and the battery drain per hour
 */
final class Spots {
    static SharedPreferences sp(Context c) { return Prefs.of(c); }

    // ================================================================ named places
    static final class Spot { String name, ssid; double lat, lon; int acc; }

    static ArrayList<Spot> all(Context c) {
        ArrayList<Spot> out = new ArrayList<Spot>();
        for (String ln : sp(c).getString("plNamed", "").split("\n")) {
            String[] f = ln.split("\\|", -1);
            if (f.length < 5 || f[0].isEmpty()) continue;
            try { Spot s = new Spot(); s.name = f[0]; s.lat = Double.parseDouble(f[1]); s.lon = Double.parseDouble(f[2]); s.acc = Integer.parseInt(f[3]); s.ssid = f[4].isEmpty() ? null : f[4]; out.add(s); }
            catch (NumberFormatException ignored) { }
        }
        return out;
    }

    static void save(Context c, ArrayList<Spot> L) {
        StringBuilder b = new StringBuilder();
        for (Spot s : L) { if (b.length() > 0) b.append('\n'); b.append(s.name).append('|').append(s.lat).append('|').append(s.lon).append('|').append(s.acc).append('|').append(s.ssid == null ? "" : s.ssid); }
        sp(c).edit().putString("plNamed", b.toString()).apply();
        Fences.arm(c);
    }

    /** a place name as it is kept: lower case, letters, digits, spaces and dashes only */
    static String clean(String n) { return n == null ? "" : n.trim().toLowerCase(Locale.getDefault()).replaceAll("[^\\p{L}\\p{N} -]", "").replaceAll("\\s+", " "); }

    static void add(Context c, String name, Location l, String ssid) {
        String n = clean(name);
        if (n.isEmpty() || "home".equals(n) || "work".equals(n)) return;
        ArrayList<Spot> L = all(c);
        for (int i = L.size() - 1; i >= 0; i--) if (L.get(i).name.equals(n)) L.remove(i);
        Spot s = new Spot(); s.name = n; s.lat = l.getLatitude(); s.lon = l.getLongitude(); s.acc = l.hasAccuracy() ? Math.round(l.getAccuracy()) : -1; s.ssid = ssid;
        L.add(s); save(c, L);
    }

    static void remove(Context c, String name) {
        ArrayList<Spot> L = all(c);
        for (int i = L.size() - 1; i >= 0; i--) if (L.get(i).name.equals(name)) L.remove(i);
        save(c, L);
        SharedPreferences.Editor e = sp(c).edit();
        for (String k : new String[]{"pfRinger_", "pfDnd_", "pfPivot_", "pfView_", "pfLook_", "pfLearnt_"}) e.remove(k + name);
        e.apply();
    }

    /** the named place you're at (its Wi-Fi, else near it), or null */
    static String at(Context c, Location l, String ssid) {
        ArrayList<Spot> L = all(c);
        if (ssid != null) for (Spot s : L) if (ssid.equals(s.ssid)) return s.name;
        if (l == null) return null;
        double r = l.hasAccuracy() ? Math.max(150, Math.min(400, l.getAccuracy() * 1.5)) : 150;
        for (Spot s : L) if (Places.metres(l.getLatitude(), l.getLongitude(), s.lat, s.lon) < r) return s.name;
        return null;
    }

    /** every place a profile can belong to */
    static ArrayList<String> places(Context c) {
        ArrayList<String> out = new ArrayList<String>(); out.add("home"); out.add("work");
        for (Spot s : all(c)) out.add(s.name);
        return out;
    }

    // ================================================================ profiles
    static final String[] RINGER = {"", "learn", "sound", "vibrate", "silent"}, DND = {"", "on", "off"}, LOOK = {"", "tiles", "hud"},
            VIEW = {"", "now", "world", "focus", "ops"};                // the home's views (HomeViews.NAMES); "" leaves it
    static volatile long applyingUntil;                           // our own ringer change isn't a choice to learn

    static String get(Context c, String what, String place) { return sp(c).getString("pf" + what + "_" + place, ""); }

    /** one line for settings: what the place's profile does */
    static String describe(Context c, String place) {
        StringBuilder b = new StringBuilder();
        String r = get(c, "Ringer", place), d = get(c, "Dnd", place), pv = get(c, "View", place), lk = get(c, "Look", place);
        if (!r.isEmpty()) b.append("ringer ").append(r.equals("learn") ? "learnt" + (sp(c).contains("pfLearnt_" + place) ? " (" + ringerName(sp(c).getInt("pfLearnt_" + place, 2)) + ")" : "") : r);
        if (!d.isEmpty()) b.append(b.length() > 0 ? " · " : "").append("do not disturb ").append(d);
        if (!pv.isEmpty()) b.append(b.length() > 0 ? " · " : "").append("home shows ").append(pv);
        if (!lk.isEmpty()) b.append(b.length() > 0 ? " · " : "").append("lock ").append(lk);
        return b.length() == 0 ? "nothing changes here" : b.toString();
    }

    static String ringerName(int m) { return m == 0 ? "silent" : m == 1 ? "vibrate" : "sound"; }
    static int ringerMode(String s) { return "silent".equals(s) ? 0 : "vibrate".equals(s) ? 1 : 2; }

    /** arrived: what was there before is kept, then the place's profile applied */
    static void arrived(final Context c, String place) {
        SharedPreferences p = sp(c);
        SharedPreferences.Editor e = p.edit();
        android.media.AudioManager am = (android.media.AudioManager) c.getSystemService(Context.AUDIO_SERVICE);
        String r = get(c, "Ringer", place);
        int want = "learn".equals(r) ? (p.contains("pfLearnt_" + place) ? p.getInt("pfLearnt_" + place, 2) : -1) : r.isEmpty() ? -1 : ringerMode(r);
        if (want >= 0 && am != null && am.getRingerMode() != want) {
            e.putInt("pfWasRinger", am.getRingerMode());
            applyingUntil = System.currentTimeMillis() + 3000;
            try { am.setRingerMode(want); } catch (Throwable ignored) { }
        } else e.remove("pfWasRinger");
        String d = get(c, "Dnd", place);
        if (!d.isEmpty()) {
            boolean now = dndOn(c);
            if (now != "on".equals(d)) { e.putBoolean("pfWasDnd", now); dnd(c, "on".equals(d)); } else e.remove("pfWasDnd");
        } else e.remove("pfWasDnd");
        String lk = get(c, "Look", place);
        if (!lk.isEmpty()) {
            int was = p.getInt("lkLook", 1), w = "hud".equals(lk) ? 0 : 1;
            if (was != w) { e.putInt("pfWasLook", was); e.putInt("lkLook", w); } else e.remove("pfWasLook");
        } else e.remove("pfWasLook");
        e.apply();
        final int v = java.util.Arrays.asList(VIEW).indexOf(get(c, "View", place)) - 1;
        final MetroStart ms = MetroStart.self;
        if (v >= 0 && ms != null) ms.view.post(new Runnable() { public void run() { ms.setHomeView(v); } });
    }

    /** left: what the profile changed goes back as it was */
    static void left(Context c, String place) {
        SharedPreferences p = sp(c);
        SharedPreferences.Editor e = p.edit();
        if (p.contains("pfWasRinger")) {
            android.media.AudioManager am = (android.media.AudioManager) c.getSystemService(Context.AUDIO_SERVICE);
            applyingUntil = System.currentTimeMillis() + 3000;
            try { if (am != null) am.setRingerMode(p.getInt("pfWasRinger", 2)); } catch (Throwable ignored) { }
            e.remove("pfWasRinger");
        }
        if (p.contains("pfWasDnd")) { dnd(c, p.getBoolean("pfWasDnd", false)); e.remove("pfWasDnd"); }
        if (p.contains("pfWasLook")) { e.putInt("lkLook", p.getInt("pfWasLook", 1)); e.remove("pfWasLook"); }
        e.apply();
    }

    /** the ringer was changed by you: at a place whose ringer is "learn", that's its ringer from now on */
    static void ringerChanged(Context c, int mode) {
        if (System.currentTimeMillis() < applyingUntil) return;
        String at = Places.nowAt;
        if (at == null || !"learn".equals(get(c, "Ringer", at))) return;
        sp(c).edit().putInt("pfLearnt_" + at, mode).remove("pfWasRinger").apply();   // your choice: not undone on leaving
    }

    static boolean dndOn(Context c) {
        try { return ((android.app.NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE)).getCurrentInterruptionFilter() > android.app.NotificationManager.INTERRUPTION_FILTER_ALL; }
        catch (Throwable t) { return false; }
    }

    static void dnd(Context c, boolean on) {
        try {
            android.app.NotificationManager nm = (android.app.NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
            if (nm.isNotificationPolicyAccessGranted()) { nm.setInterruptionFilter(on ? android.app.NotificationManager.INTERRUPTION_FILTER_PRIORITY : android.app.NotificationManager.INTERRUPTION_FILTER_ALL); return; }
        } catch (Throwable ignored) { }
        if (Priv.ready()) Priv.runAsync("cmd notification set_dnd " + (on ? "priority" : "off"), null);
    }

    // ================================================================ the timeline
    /** a change of place ("" for out), with the battery then */
    static void log(Context c, String place) {
        SharedPreferences p = sp(c);
        HudRenderer.Data d = HudBus.data;
        long now = System.currentTimeMillis();
        String e = (now / 60000) + "|" + (place == null ? "" : place) + "|" + (d == null ? -1 : d.battery) + "|" + (d != null && d.charging ? 1 : 0);
        StringBuilder b = new StringBuilder();
        for (String x : p.getString("plLog", "").split("\n")) {
            if (x.isEmpty()) continue;
            try { if (now / 60000 - Long.parseLong(x.substring(0, x.indexOf('|'))) > 14 * 1440) continue; } catch (Throwable t) { continue; }
            b.append(x).append('\n');
        }
        b.append(e);
        p.edit().putString("plLog", b.toString()).apply();
    }

    static final class ByPlace { String place; long minutes, screen; float drain = Float.NaN; String apps = ""; }

    /** the last 7 days by place: time there, screen time, top apps, battery drain per hour (on battery, %/h) */
    static ArrayList<ByPlace> byPlace(Context c) {
        long now = System.currentTimeMillis(), from = now - 7 * 86400000L;
        ArrayList<long[]> iv = new ArrayList<long[]>(); ArrayList<String> ip = new ArrayList<String>();
        ArrayList<String[]> E = new ArrayList<String[]>();
        for (String x : sp(c).getString("plLog", "").split("\n")) { String[] f = x.split("\\|", -1); if (f.length >= 4) E.add(f); }
        HashMap<String, ByPlace> M = new HashMap<String, ByPlace>();
        HashMap<String, float[]> dr = new HashMap<String, float[]>();
        for (int i = 0; i < E.size(); i++) {
            try {
                long a = Long.parseLong(E.get(i)[0]) * 60000L, b = i + 1 < E.size() ? Long.parseLong(E.get(i + 1)[0]) * 60000L : now;
                if (b <= from) continue;
                a = Math.max(a, from);
                String pl = E.get(i)[1].isEmpty() ? "out" : E.get(i)[1];
                iv.add(new long[]{a, b}); ip.add(pl);
                ByPlace bp = M.get(pl); if (bp == null) { bp = new ByPlace(); bp.place = pl; M.put(pl, bp); }
                bp.minutes += (b - a) / 60000;
                if (i + 1 < E.size()) {                            // drain: on battery the whole stay, and it went down
                    int b0 = Integer.parseInt(E.get(i)[2]), b1 = Integer.parseInt(E.get(i + 1)[2]);
                    boolean ch = "1".equals(E.get(i)[3]) || "1".equals(E.get(i + 1)[3]);
                    if (!ch && b0 > 0 && b1 >= 0 && b1 <= b0 && b - a > 20 * 60000L) {
                        float[] s = dr.get(pl); if (s == null) { s = new float[2]; dr.put(pl, s); }
                        s[0] += b0 - b1; s[1] += (b - a) / 3600000f;
                    }
                }
            } catch (Throwable ignored) { }
        }
        // screen time: each app's foreground spells, split over the stays
        HashMap<String, HashMap<String, Long>> apps = new HashMap<String, HashMap<String, Long>>();
        try {
            android.app.usage.UsageStatsManager um = (android.app.usage.UsageStatsManager) c.getSystemService(Context.USAGE_STATS_SERVICE);
            android.app.usage.UsageEvents ev = um.queryEvents(from, now);
            android.app.usage.UsageEvents.Event e = new android.app.usage.UsageEvents.Event();
            HashMap<String, Long> fg = new HashMap<String, Long>();
            while (ev.hasNextEvent()) {
                ev.getNextEvent(e);
                int ty = e.getEventType(); String pk = e.getPackageName();
                if (ty == 1) fg.put(pk, e.getTimeStamp());
                else if (ty == 2 && fg.containsKey(pk)) {
                    long a = fg.remove(pk), b = e.getTimeStamp();
                    for (int k = 0; k < iv.size(); k++) {
                        long o = Math.min(b, iv.get(k)[1]) - Math.max(a, iv.get(k)[0]);
                        if (o <= 0) continue;
                        String pl = ip.get(k);
                        M.get(pl).screen += o;
                        HashMap<String, Long> am = apps.get(pl); if (am == null) { am = new HashMap<String, Long>(); apps.put(pl, am); }
                        am.put(pk, (am.containsKey(pk) ? am.get(pk) : 0) + o);
                    }
                }
            }
        } catch (Throwable ignored) { }
        android.content.pm.PackageManager pm = c.getPackageManager();
        ArrayList<ByPlace> out = new ArrayList<ByPlace>(M.values());
        for (ByPlace bp : out) {
            bp.screen /= 60000;
            float[] s = dr.get(bp.place); if (s != null && s[1] >= 1) bp.drain = s[0] / s[1];
            HashMap<String, Long> am = apps.get(bp.place);
            if (am != null) {
                ArrayList<java.util.Map.Entry<String, Long>> L = new ArrayList<java.util.Map.Entry<String, Long>>(am.entrySet());
                java.util.Collections.sort(L, new java.util.Comparator<java.util.Map.Entry<String, Long>>() { public int compare(java.util.Map.Entry<String, Long> x, java.util.Map.Entry<String, Long> y) { return Long.compare(y.getValue(), x.getValue()); } });
                StringBuilder b = new StringBuilder();
                for (int k = 0, n = 0; k < L.size() && n < 3; k++) {
                    String pk = L.get(k).getKey();
                    if (pk.equals(c.getPackageName())) continue;
                    try { b.append(b.length() > 0 ? ", " : "").append(pm.getApplicationLabel(pm.getApplicationInfo(pk, 0))); n++; } catch (Throwable ignored) { }
                }
                bp.apps = b.toString();
            }
        }
        java.util.Collections.sort(out, new java.util.Comparator<ByPlace>() { public int compare(ByPlace x, ByPlace y) { return Long.compare(y.minutes, x.minutes); } });
        return out;
    }
}
