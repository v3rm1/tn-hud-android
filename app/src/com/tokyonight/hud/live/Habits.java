package com.tokyonight.hud.live;

import android.content.Context;
import android.content.SharedPreferences;
import android.location.Location;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/**
 * More of what TN-HUD learns on the phone (see Learn), using what Android already offers where it can:
 *
 *   tracking       a Kalman filter over the location fixes (position and its uncertainty), so a jittery network fix
 *                  doesn't count as leaving, plus a speed from the filtered track
 *   transport      still, walking, cycling, by car or by bus / train: filtered speed, the step counter's cadence and a
 *                  car on Bluetooth, with hysteresis (two agreeing readings before it changes)
 *   places         the visit cells clustered (200 m) into places, named by Android's geocoder (street or venue)
 *   quiet routines the ringer turned to vibrate or silent at the same place and hour three times: offered, then done
 *                  automatically on arrival in that hour and undone when you leave
 *   junk filter    a naive Bayes over the words of the notifications you open and the ones you swipe away; likely
 *                  noise sinks to the bottom of the panel and doesn't pop up (never a conversation)
 *   while away     after two hours or more with the screen off: what came in, conversations and the apps you open
 *                  first at the top (Android's own conversation flag and ranking from TN-HUD Link)
 *   doom-scroll    from Android's usage events: 30 minutes in one app, or a burst of app switching, gets a card
 *   language       Android's text classifier tells the reply chips which language a message is in
 *   app buckets    Android's Adaptive Battery buckets (active, working set) as a starting guess for the apps for now
 */
final class Habits {
    static SharedPreferences sp(Context c) { return Prefs.of(c); }

    // ================================================================ tracking: Kalman filter over the fixes
    static double kLat = Double.NaN, kLon, kVar; static long kAt;
    static double lastLat = Double.NaN, lastLon; static long lastAt;
    static volatile float speed = 0;                              // km/h, from the filtered track

    /** a filtered copy of fix l: random-walk model, process noise 1.5 m/s (6 m/s while moving), the fix's accuracy as
     *  measurement noise; reset after a jump over 3 km or half an hour without fixes */
    static synchronized Location filter(Location l) {
        if (l == null) return null;
        long t = l.getTime();
        double acc = Math.max(5, l.hasAccuracy() ? l.getAccuracy() : 50);
        double jump = Double.isNaN(kLat) ? 0 : Transit.metres(kLat, kLon, l.getLatitude(), l.getLongitude());
        // a fix far outside what the estimate and the fix together allow means you moved: start again from it (the
        // smoothing must never hold you hundreds of metres back, e.g. at a bus stop after a walk from home)
        if (Double.isNaN(kLat) || t - kAt > 30 * 60000L || t < kAt || jump > 3000 || jump > 2 * Math.sqrt(kVar + acc * acc) + 25) {
            kLat = l.getLatitude(); kLon = l.getLongitude(); kVar = acc * acc; kAt = t;
        } else if (t > kAt) {
            double dt = (t - kAt) / 1000.0, q = mode >= M_BIKE || mode == M_WALK ? 6 : 1.5;
            kVar += q * q * dt;
            double k = kVar / (kVar + acc * acc);
            kLat += k * (l.getLatitude() - kLat); kLon += k * (l.getLongitude() - kLon);
            kVar *= 1 - k; kAt = t;
        }
        if (!Double.isNaN(lastLat) && t - lastAt >= 60000L && t - lastAt < 20 * 60000L) {
            double v = Transit.metres(lastLat, lastLon, kLat, kLon) / ((t - lastAt) / 1000.0) * 3.6;
            speed = (float) (0.5 * speed + 0.5 * v);
            lastLat = kLat; lastLon = kLon; lastAt = t;
            observe(speed);
        } else if (Double.isNaN(lastLat) || t - lastAt >= 20 * 60000L) { lastLat = kLat; lastLon = kLon; lastAt = t; }
        Location o = new Location(l);
        o.setLatitude(kLat); o.setLongitude(kLon); o.setAccuracy((float) Math.sqrt(kVar));
        return o;
    }

    // ================================================================ transport mode
    static final int M_STILL = 0, M_WALK = 1, M_BIKE = 2, M_CAR = 3, M_TRANSIT = 4;
    static final String[] M_NAME = {"STILL", "WALKING", "CYCLING", "DRIVING", "ON A BUS OR TRAIN"};
    static volatile int mode = M_STILL, cand = -1; static volatile long modeAt;

    static void observe(float kmh) {
        int cad = Situ.cadence();
        boolean car = false;
        try { for (Devices.D dv : Devices.connected()) if (dv.kind == Devices.K_CAR) car = true; } catch (Throwable ignored) { }
        int o = kmh < 2.5f && cad < 40 ? M_STILL : cad >= 60 && kmh < 9 ? M_WALK : kmh >= 8 && kmh < 30 && cad < 40 && !car ? M_BIKE
                : kmh >= 25 ? (car ? M_CAR : M_TRANSIT) : car ? M_CAR : cad >= 40 ? M_WALK : M_STILL;
        if (o == mode) { cand = -1; return; }
        if (o == cand) { mode = o; cand = -1; modeAt = System.currentTimeMillis(); } else cand = o;   // two in a row
    }

    /** the transport mode now; still after ten minutes without a moving reading */
    static int mode() {
        if (mode != M_STILL && System.currentTimeMillis() - lastAt > 10 * 60000L && Situ.cadence() < 40) mode = M_STILL;
        return mode;
    }

    // ================================================================ places: visit cells clustered and named
    static final class Place { double lat, lon; int visits; String name; }
    static volatile ArrayList<Place> places; static volatile long placesAt;

    static ArrayList<Place> places(final Context c) {
        if (places != null && System.currentTimeMillis() - placesAt < 6 * 3600000L) return places;
        placesAt = System.currentTimeMillis();
        SharedPreferences p = sp(c);
        HashMap<String, Integer> cells = Places.counts(p.getString("plVisits", ""));
        ArrayList<Map.Entry<String, Integer>> L = new ArrayList<Map.Entry<String, Integer>>(cells.entrySet());
        java.util.Collections.sort(L, new java.util.Comparator<Map.Entry<String, Integer>>() { public int compare(Map.Entry<String, Integer> a, Map.Entry<String, Integer> b) { return b.getValue() - a.getValue(); } });
        final ArrayList<Place> out = new ArrayList<Place>();
        HashMap<String, String> names = new HashMap<String, String>();
        for (String ln : p.getString("lnPlaceNames", "").split("\n")) { int i = ln.indexOf('|'); if (i > 0) names.put(ln.substring(0, i), ln.substring(i + 1)); }
        for (Map.Entry<String, Integer> e : L) {                   // greedy: the busiest cell seeds a place, neighbours within 200 m join it
            String[] ll = e.getKey().split(",");
            if (ll.length != 2) continue;
            double la, lo;
            try { la = Double.parseDouble(ll[0]); lo = Double.parseDouble(ll[1]); } catch (NumberFormatException x) { continue; }
            Place hit = null;
            for (Place pl : out) if (Transit.metres(pl.lat, pl.lon, la, lo) < 200) { hit = pl; break; }
            if (hit == null) { hit = new Place(); hit.lat = la; hit.lon = lo; out.add(hit); }
            else { double w = hit.visits + e.getValue(); hit.lat = (hit.lat * hit.visits + la * e.getValue()) / w; hit.lon = (hit.lon * hit.visits + lo * e.getValue()) / w; }
            hit.visits += e.getValue();
        }
        for (java.util.Iterator<Place> it = out.iterator(); it.hasNext(); ) if (it.next().visits < 3) it.remove();
        for (Place pl : out) pl.name = names.get(id(pl));
        places = out;
        new Thread(new Runnable() { public void run() {            // names from Android's geocoder, once per place
            if (!android.location.Geocoder.isPresent()) return;
            StringBuilder b = new StringBuilder(sp(c).getString("lnPlaceNames", ""));
            boolean any = false;
            for (Place pl : out) {
                if (pl.name != null) continue;
                try {
                    java.util.List<android.location.Address> a = new android.location.Geocoder(c, Locale.getDefault()).getFromLocation(pl.lat, pl.lon, 1);
                    if (a == null || a.isEmpty()) continue;
                    android.location.Address ad = a.get(0);
                    String n = ad.getFeatureName() != null && !ad.getFeatureName().matches("[0-9\\-]+") ? ad.getFeatureName() : ad.getThoroughfare() != null ? ad.getThoroughfare() : ad.getLocality();
                    if (n == null) continue;
                    pl.name = n; any = true;
                    if (b.length() > 0) b.append('\n');
                    b.append(id(pl)).append('|').append(n);
                } catch (Throwable ignored) { }
            }
            if (any) sp(c).edit().putString("lnPlaceNames", b.toString()).apply();
        } }).start();
        return out;
    }

    static String id(Place pl) { return String.format(Locale.US, "p%.3f,%.3f", pl.lat, pl.lon); }

    /** the learnt place at l (within 200 m), or null */
    static Place at(Context c, Location l) {
        if (l == null) return null;
        ArrayList<Place> L = places(c);
        if (L == null) return null;
        for (Place pl : L) if (Transit.metres(pl.lat, pl.lon, l.getLatitude(), l.getLongitude()) < 200) return pl;
        return null;
    }

    // ================================================================ quiet routines: the ringer, by place and hour
    static String slot(Context c) {
        Calendar k = Calendar.getInstance();
        String pid = Places.placeId(c);
        if (pid == null || "o".equals(pid)) return null;
        boolean we = k.get(Calendar.DAY_OF_WEEK) == Calendar.SATURDAY || k.get(Calendar.DAY_OF_WEEK) == Calendar.SUNDAY;
        return pid + (we ? "W" : "w") + k.get(Calendar.HOUR_OF_DAY);
    }

    /** the ringer changed: by you (not by TN-HUD a moment ago) to vibrate or silent counts for this place and hour */
    static void ringer(Context c, int mode) {
        SharedPreferences p = sp(c);
        if (System.currentTimeMillis() - p.getLong("lnRingSelf", 0) < 8000) return;
        if (mode == 2) { p.edit().putBoolean("lnRqApplied", false).apply(); return; }   // back to sound by hand: TN-HUD lets go
        String s = slot(c);
        if (s == null) return;
        int day = (int) (System.currentTimeMillis() / 86400000L);
        if (p.getInt("lnRqDay_" + s, -1) == day) return;            // once a day per slot
        int n = p.getInt("lnRq_" + s, 0);
        if (day - p.getInt("lnRqDay_" + s, day) > 30) n = 0;      // a month without it: forgotten
        p.edit().putInt("lnRq_" + s, n + 1).putInt("lnRqDay_" + s, day).apply();
    }

    /** a learnt quiet slot here and now (three times or more) */
    static boolean routineHere(Context c) { String s = slot(c); return s != null && sp(c).getInt("lnRq_" + s, 0) >= 3; }

    /** every minute: in a learnt slot with auto-silence on, the ringer to vibrate (once per slot and day); leaving it, back */
    static void routineTick(Context c) {
        SharedPreferences p = sp(c);
        if (!p.getBoolean("lnAutoQuiet", false)) return;
        android.media.AudioManager am = (android.media.AudioManager) c.getSystemService(Context.AUDIO_SERVICE);
        if (am == null) return;
        String s = slot(c);
        int day = (int) (System.currentTimeMillis() / 86400000L);
        boolean in = s != null && p.getInt("lnRq_" + s, 0) >= 3;
        if (in && am.getRingerMode() == 2 && p.getInt("lnRqDone_" + s, -1) != day) {
            p.edit().putLong("lnRingSelf", System.currentTimeMillis()).putInt("lnRqDone_" + s, day).putBoolean("lnRqApplied", true).putString("lnRqSlot", s).apply();
            try { am.setRingerMode(1); } catch (Throwable ignored) { }
        } else if (!in && p.getBoolean("lnRqApplied", false) && am.getRingerMode() == 1) {
            String was = p.getString("lnRqSlot", "");
            boolean sameSlotPlace = s != null && was.length() > 2 && s.startsWith(was.substring(0, Math.max(1, was.length() - 3)));
            if (s == null || !sameSlotPlace) {                          // left the place: sound again
                p.edit().putLong("lnRingSelf", System.currentTimeMillis()).putBoolean("lnRqApplied", false).apply();
                try { am.setRingerMode(2); } catch (Throwable ignored) { }
            }
        }
    }

    static int routines(Context c) { int n = 0; for (Map.Entry<String, ?> e : sp(c).getAll().entrySet()) if (e.getKey().startsWith("lnRq_") && e.getValue() instanceof Integer && (Integer) e.getValue() >= 3) n++; return n; }

    // ================================================================ junk filter: naive Bayes over notification words
    static HashMap<String, float[]> words;                       // word -> {opened, dismissed}
    static float docsO, docsX;

    static synchronized void loadWords(SharedPreferences p) {
        if (words != null) return;
        words = new HashMap<String, float[]>();
        docsO = p.getFloat("lnDocsO", 0); docsX = p.getFloat("lnDocsX", 0);
        for (String ln : p.getString("lnWords", "").split("\n")) {
            String[] f = ln.split("\\|");
            if (f.length == 3) try { words.put(f[0], new float[]{Float.parseFloat(f[1]), Float.parseFloat(f[2])}); } catch (NumberFormatException ignored) { }
        }
    }

    static synchronized void saveWords(SharedPreferences p) {
        ArrayList<Map.Entry<String, float[]>> L = new ArrayList<Map.Entry<String, float[]>>(words.entrySet());
        if (L.size() > 1500) {                                     // keep the most seen words
            java.util.Collections.sort(L, new java.util.Comparator<Map.Entry<String, float[]>>() { public int compare(Map.Entry<String, float[]> a, Map.Entry<String, float[]> b) { return Float.compare(b.getValue()[0] + b.getValue()[1], a.getValue()[0] + a.getValue()[1]); } });
            L = new ArrayList<Map.Entry<String, float[]>>(L.subList(0, 1500));
            words.clear(); for (Map.Entry<String, float[]> e : L) words.put(e.getKey(), e.getValue());
        }
        StringBuilder b = new StringBuilder();
        for (Map.Entry<String, float[]> e : L) { if (b.length() > 0) b.append('\n'); b.append(e.getKey()).append('|').append(e.getValue()[0]).append('|').append(e.getValue()[1]); }
        p.edit().putString("lnWords", b.toString()).putFloat("lnDocsO", docsO).putFloat("lnDocsX", docsX).apply();
    }

    static java.util.Set<String> tokens(String s) {
        java.util.LinkedHashSet<String> out = new java.util.LinkedHashSet<String>();
        if (s == null) return out;
        for (String w : s.toLowerCase(Locale.ROOT).split("[^\\p{L}\\p{N}%€$]+")) if (w.length() >= 3 && w.length() <= 24 && out.size() < 40) out.add(w);
        return out;
    }

    /** up to n words seen in notifications (letters only, four or more), a different draw each day: for the vocab cards */
    static synchronized ArrayList<String> wordList(Context c, int n) {
        loadWords(sp(c));
        ArrayList<String> L = new ArrayList<String>();
        for (String w : words.keySet()) if (w.length() >= 4 && w.matches("\\p{L}+")) L.add(w);
        java.util.Collections.shuffle(L, new java.util.Random(Days.day(System.currentTimeMillis())));
        return new ArrayList<String>(L.subList(0, Math.min(n, L.size())));
    }

    /** a notification opened (true) or swiped away: its words, once each */
    static synchronized void learnWords(Context c, String text, boolean opened) {
        SharedPreferences p = sp(c);
        loadWords(p);
        for (String w : tokens(text)) { float[] v = words.get(w); if (v == null) words.put(w, v = new float[2]); v[opened ? 0 : 1] += 1; }
        if (opened) docsO++; else docsX++;
        saveWords(p);
    }

    /** 0..1: how likely you would swipe this away, from its words; -1 before thirty notifications have been learnt */
    static synchronized float junk(Context c, String text) {
        loadWords(sp(c));
        if (docsO + docsX < 30 || docsO < 3 || docsX < 3) return -1;
        double lo = Math.log(docsX / docsO), V = words.size() + 1;
        double tO = 0, tX = 0;
        for (float[] v : words.values()) { tO += v[0]; tX += v[1]; }
        for (String w : tokens(text)) {
            float[] v = words.get(w);
            if (v == null) continue;
            lo += Math.log((v[1] + 1) / (tX + V)) - Math.log((v[0] + 1) / (tO + V));
        }
        return (float) (1 / (1 + Math.exp(-lo)));
    }

    /** likely noise: a junk score over 0.9, and never a conversation or a message you can answer */
    static boolean noise(Context c, int i) {
        if (!sp(c).getBoolean("lnNoteLearn", true)) return false;
        if (i < Link.nConv.length && Link.nConv[i]) return false;
        if (i < Link.nReply.length && Link.nReply[i]) return false;
        return junk(c, Moments.str(Link.nTitle, i) + " " + Moments.str(Link.nText, i)) > 0.9f;
    }

    // ================================================================ while away
    static volatile long awaySince, awayShownUntil;

    /** the screen came on after two hours or more off: what arrived meanwhile is the digest for the next 20 minutes */
    static void back(long offAt) {
        long now = System.currentTimeMillis();
        if (offAt > 0 && now - offAt >= 2 * 3600000L) { awaySince = offAt; awayShownUntil = now + 20 * 60000L; }
    }

    /** the notifications that came in while away, most important first: conversations, then apps you open first,
     *  then Android's ranking; likely noise left out */
    static ArrayList<Integer> digest(final Context c) {
        ArrayList<Integer> L = new ArrayList<Integer>();
        if (System.currentTimeMillis() > awayShownUntil) return L;
        for (int i = 0; i < Link.nKey.length && i < Link.nWhen.length; i++) {
            if (Link.nWhen[i] < awaySince || (i < Link.nClear.length && !Link.nClear[i]) || noise(c, i)) continue;
            L.add(i);
        }
        final HashMap<Integer, Float> sc = new HashMap<Integer, Float>();
        for (int i : L) {
            float s = (i < Link.nConv.length && Link.nConv[i] ? 2 : 0) + (i < Link.nReply.length && Link.nReply[i] ? 1 : 0)
                    + Learn.notePriority(c, Moments.str(Link.nPkg, i)) - (i < Link.nRank.length ? Link.nRank[i] * 0.01f : 0);
            sc.put(i, s);
        }
        java.util.Collections.sort(L, new java.util.Comparator<Integer>() { public int compare(Integer a, Integer b) { return Float.compare(sc.get(b), sc.get(a)); } });
        return L;
    }

    // ================================================================ doom-scroll: Android's usage events
    /** {title, text} for a nudge once per session: 30 min (pref lnScrollMin) in one app, or 25 app switches in 15 min */
    static String[] scroll(Context c) {
        SharedPreferences p = sp(c);
        if (!p.getBoolean("lnScroll", true)) return null;
        try {
            android.app.usage.UsageStatsManager um = (android.app.usage.UsageStatsManager) c.getSystemService(Context.USAGE_STATS_SERVICE);
            long now = System.currentTimeMillis();
            android.app.usage.UsageEvents ev = um.queryEvents(now - 90 * 60000L, now);
            android.app.usage.UsageEvents.Event e = new android.app.usage.UsageEvents.Event();
            String fg = null; long since = 0; int switches = 0;
            java.util.Set<String> distinct = new java.util.HashSet<String>();
            while (ev.hasNextEvent()) {
                ev.getNextEvent(e);
                int t = e.getEventType();
                if (t == 1) {                                       // MOVE_TO_FOREGROUND (ACTIVITY_RESUMED)
                    String pk = e.getPackageName();
                    if (pk.equals(c.getPackageName()) || pk.contains("launcher") || pk.contains("systemui") || pk.contains("inputmethod") || pk.contains("honeyboard")
                            || pk.contains("permissioncontroller") || pk.equals("android") || pk.startsWith("com.android.") || pk.contains("resolver")) continue;   // the home screen, the shade, keyboards and dialogs aren't apps you switch to
                    if (!pk.equals(fg)) {
                        long ts = e.getTimeStamp();
                        if (ts > now - 10 * 60000L && fg != null && ts - since < 60000L) { switches++; distinct.add(pk); }   // straight from one app to another within a minute
                        fg = pk; since = ts;
                    }
                } else if (t == 16 || t == 26) { fg = null; }        // SCREEN_NON_INTERACTIVE, DEVICE_SHUTDOWN
            }
            if (fg == null || fg.equals(c.getPackageName()) || fg.contains("launcher") || fg.contains("systemui")) return null;
            String key = fg + "@" + since;
            if (key.equals(p.getString("lnScrollNudged", ""))) return null;
            long mn = (now - since) / 60000;
            String label = fg;
            try { label = c.getPackageManager().getApplicationLabel(c.getPackageManager().getApplicationInfo(fg, 0)).toString(); } catch (Throwable ignored) { }
            if (mn >= p.getInt("lnScrollMin", 30)) {
                p.edit().putString("lnScrollNudged", key).apply();
                return new String[]{mn + " min in " + label, "Still worth it? A break, a walk, a glass of water."};
            }
            if (switches >= 30 && distinct.size() >= 4 && now - p.getLong("lnSwitchNudged", 0) > 2 * 3600000L) {   // 30 quick hops among 4+ apps in 10 min
                p.edit().putLong("lnSwitchNudged", now).apply();
                return new String[]{switches + " quick app switches in 10 min", "Looking for something? Focus on one thing for a bit."};
            }
        } catch (Throwable ignored) { }
        return null;
    }

    // ================================================================ language: Android's text classifier
    static final Map<Integer, String> lang = new java.util.concurrent.ConcurrentHashMap<Integer, String>();

    /** the language of text ("de", "en", "nb"...) from Android's text classifier (API 29), looked up on a worker thread;
     *  null until known */
    static String language(final Context c, final String text) {
        if (text == null || text.length() < 4 || android.os.Build.VERSION.SDK_INT < 29) return null;
        final int h = text.hashCode();
        String l = lang.get(h);
        if (l != null) return l.isEmpty() ? null : l;
        lang.put(h, "");
        new Thread(new Runnable() { public void run() {
            try {
                Class<?> tcm = Class.forName("android.view.textclassifier.TextClassificationManager");
                Object m = c.getSystemService(tcm);
                Object tc = tcm.getMethod("getTextClassifier").invoke(m);
                Class<?> rb = Class.forName("android.view.textclassifier.TextLanguage$Request$Builder");
                Object req = rb.getMethod("build").invoke(rb.getConstructor(CharSequence.class).newInstance(text));
                Object res = tc.getClass().getMethod("detectLanguage", Class.forName("android.view.textclassifier.TextLanguage$Request")).invoke(tc, req);
                int n = (Integer) res.getClass().getMethod("getLocaleHypothesisCount").invoke(res);
                if (n > 0) {
                    Object loc = res.getClass().getMethod("getLocale", int.class).invoke(res, 0);
                    String code = (String) loc.getClass().getMethod("getLanguage").invoke(loc);
                    float conf = (Float) res.getClass().getMethod("getConfidenceScore", Class.forName("android.icu.util.ULocale")).invoke(res, loc);
                    if (code != null && conf >= 0.5f) lang.put(h, code);
                }
            } catch (Throwable ignored) { }
        } }).start();
        return null;
    }

    // ================================================================ Adaptive Battery's app buckets (through Shizuku)
    static volatile HashMap<String, Integer> buckets = new HashMap<String, Integer>(); static volatile long bucketsAt;

    /** Android's standby bucket of each app (10 active, 20 working set, 30 frequent, 40 rare), read every 6 h */
    static int bucket(String pkg) {
        if (System.currentTimeMillis() - bucketsAt > 6 * 3600000L && Priv.ready()) {
            bucketsAt = System.currentTimeMillis();
            new Thread(new Runnable() { public void run() {
                String o = Priv.run("dumpsys usagestats | grep ' u=0 bucket='");
                if (o == null) return;
                HashMap<String, Integer> m = new HashMap<String, Integer>();
                java.util.regex.Matcher x = java.util.regex.Pattern.compile("package=(\\S+) u=0 bucket=(\\d+)").matcher(o);
                while (x.find()) try { m.put(x.group(1), Integer.parseInt(x.group(2))); } catch (NumberFormatException ignored) { }
                if (!m.isEmpty()) buckets = m;
            } }).start();
        }
        Integer b = buckets.get(pkg);
        return b == null ? 0 : b;
    }
}
