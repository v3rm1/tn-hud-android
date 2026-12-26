package com.tokyonight.hud.live;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/**
 * What TN-HUD learns on the phone, all of it kept in its own preferences and never sent anywhere:
 *
 *   prediction     the apps for now: usage in this context (Morph), what follows the last app, the weekly rhythm and
 *                  charging, added as weighted evidence; how often the guess held (hit rate of the shown set)
 *   tiles          a Beta(taps, refusals) per context and moment or app opened from start (taps, quick backs); the
 *                  model card shows the means that moved most this week
 *   trips          minutes from home to work and back, by three-hour block, from the departures and arrivals seen
 *   sleep          bedtime and wake-up from the night's screen-off gap (four hours or more), per weekday / weekend
 *   notifications  per app: opened or swiped away (and how fast), as a Beta mean; the panel orders by it and pop-ups
 *                  stop for apps you nearly always dismiss
 *   battery        the drain per hour of day (%/h, not charging), and when the battery would run out at that pace
 *   reach          which side your thumb taps on, so the best guess sits on that side, in the lower row
 *   search         what you open after typing a short query, so "w" ranks the app you meant first
 *   unusual use    an app used today far beyond its daily average over the last two weeks
 */
final class Learn {
    static SharedPreferences sp(Context c) { return Prefs.of(c); }
    static float day() { return System.currentTimeMillis() / 86400000f; }
    static float decay(float v, float since, float half) { return v * (float) Math.pow(0.5, Math.max(0, since) / half); }

    // ================================================================ prediction (the app list's grid for now)
    /** the apps for now, ranked by evidence: context usage 1.0, what follows the last app 0.6, the weekly rhythm 0.4,
     *  charging 0.3 (each a share of its context, so they are comparable) */
    static ArrayList<String> predict(Context c, ArrayList<String> keys, int max) {
        SharedPreferences p = sp(c);
        Morph.load(p);
        final String[] cx = Morph.ctx(c, HudBus.data);
        Morph.totals.clear();
        final HashMap<String, Float> s = new HashMap<String, Float>();
        float chainT = 0, rhyT = 0, chgT = 0;
        HashMap<String, float[]> raw = new HashMap<String, float[]>();
        boolean chg = HudBus.data != null && HudBus.data.charging;
        for (String k : keys) {
            String a = "a:" + k;
            float[] v = {Morph.usage(cx, a), Morph.chain(c, a), Morph.rhythm(a), chg ? Morph.count("Fchg", a) : 0};
            raw.put(k, v); chainT += v[1]; rhyT += v[2]; chgT += v[3];
        }
        float learnt = Math.min(1, Morph.total(cx[0]) / 12f);       // until this context is learnt, Android's Adaptive Battery buckets help
        for (String k : keys) {
            float[] v = raw.get(k);
            int sl = k.indexOf('/'), bk = Habits.bucket(sl > 0 ? k.substring(0, sl) : k);
            float prior = bk == 10 ? 0.3f : bk == 20 ? 0.15f : 0;
            float e = (1 - learnt) * prior + 0.5f * Features.evidence(c, "a:" + k) + v[0] + 0.6f * (chainT > 0 ? Math.min(1, v[1] / chainT * 3) : 0) + 0.4f * (rhyT > 0 ? Math.min(1, v[2] / rhyT * 3) : 0) + 0.3f * (chgT > 0 ? Math.min(1, v[3] / chgT * 3) : 0);
            if (e > 0.05f) s.put(k, e);
        }
        ArrayList<String> L = new ArrayList<String>(s.keySet());
        java.util.Collections.sort(L, new java.util.Comparator<String>() { public int compare(String a, String b) { return Float.compare(s.get(b), s.get(a)); } });
        return new ArrayList<String>(L.subList(0, Math.min(max, L.size())));
    }

    static String[] shownSet = new String[0]; static long shownAt;

    // ---- the "next" row: the three apps most likely to be opened next, shown on the dock and in SYS; its own hit rate (a launch within half an
    //      hour of the row's last build counts a hit when the app was one of the three)
    static volatile ArrayList<HudLauncher.App> nextApps = new ArrayList<HudLauncher.App>(); static volatile long nextAt;
    static String[] nextSet = new String[0]; static long nextSetAt;

    /** the three most likely next apps, from predict() over the visible apps (cached 30 s); empty before the home is up */
    static ArrayList<HudLauncher.App> next(Context c, HudLauncher l) {
        long now = System.currentTimeMillis();
        if (l == null || now - nextAt < 30000L) return nextApps;
        nextAt = now;
        ArrayList<String> keys = new ArrayList<String>();
        for (HudLauncher.App a : l.apps) if (!l.hidden(a) && !a.cn.getPackageName().startsWith("com.tokyonight.hud")) keys.add(a.key);
        ArrayList<HudLauncher.App> out = new ArrayList<HudLauncher.App>();
        try { for (String k : predict(c, keys, 3)) for (HudLauncher.App a : l.apps) if (a.key.equals(k)) { out.add(a); break; } } catch (Throwable ignored) { }
        nextApps = out;
        String[] set = new String[out.size()];
        for (int i = 0; i < set.length; i++) set[i] = out.get(i).key;
        if (!java.util.Arrays.equals(set, nextSet)) { nextSet = set; nextSetAt = now; }       // the clock runs from when this guess first showed
        return out;
    }

    /** the share of launches the three on the row had right, or -1 before twenty launches */
    static float nextAccuracy(Context c) {
        float h = sp(c).getFloat("lnNxH", 0), n = sp(c).getFloat("lnNxN", 0);
        return n < 20 ? -1 : h / n;
    }

    static void nextScore(Context c, String key) {
        if (nextSet.length == 0 || System.currentTimeMillis() - nextSetAt > 30 * 60000L) return;
        boolean hit = false; for (String k : nextSet) if (k.equals(key)) hit = true;
        SharedPreferences p = sp(c);
        float h = p.getFloat("lnNxH", 0) * 0.98f + (hit ? 1 : 0), n = p.getFloat("lnNxN", 0) * 0.98f + 1;
        p.edit().putFloat("lnNxH", h).putFloat("lnNxN", n).apply();
    }

    /** the dock's "next" row: the likeliest app, its two runners-up as lines (a tap opens it), and how often the three held */
    static HomeData.Row nextRow(final Context c, final MetroStart ms) {
        if (ms == null) return null;
        final ArrayList<HudLauncher.App> L = next(c, ms.l);
        if (L.isEmpty()) return null;
        HomeData.Row r = new HomeData.Row("likely");   // not "next": the next event's row has that key, and two rows with one key made the dock's change decoding scramble for ever
        r.value = L.get(0).label.toLowerCase(Locale.getDefault());
        float acc = nextAccuracy(c);
        r.right = acc < 0 ? "learning" : Math.round(acc * 100) + " % held";
        r.col = Metro.TEXT;
        final HudLauncher.App first = L.get(0);
        r.open = new Runnable() { public void run() { ms.l.launch(first); } };
        for (int i = 0; i < L.size(); i++) {
            final HudLauncher.App a = L.get(i);
            r.detail.add(new Object[]{(i + 1) + "  " + a.label.toLowerCase(Locale.getDefault()), new Runnable() { public void run() { ms.l.launch(a); } }});
        }
        r.detail.add(new Object[]{acc < 0 ? "the three are scored against your next twenty launches" : "one of these three was the next app " + Math.round(acc * 100) + " % of the last fifty launches", null});
        return r;
    }

    /** the grid the app list opened with, to score the next launch against */
    static void shown(ArrayList<String> keys) { shownSet = keys.toArray(new String[0]); shownAt = System.currentTimeMillis(); }

    /** an app launched (from the app list, with the query typed, or "" ): the hit rate, and search memory */
    static void launched(Context c, String key, String query) {
        SharedPreferences p = sp(c);
        if (System.currentTimeMillis() - shownAt < 5 * 60000L && shownSet.length > 0) {
            boolean hit = false; int rank = -1;
            for (int i = 0; i < shownSet.length; i++) if (shownSet[i].equals(key)) { hit = true; if (rank < 0) rank = i; }
            Card.guess(c, rank);                                       // the report card: today's hits and the rank that held
            float h = p.getFloat("lnAccH", 0), n = p.getFloat("lnAccN", 0);
            h = h * 0.98f + (hit ? 1 : 0); n = n * 0.98f + 1;            // about the last fifty launches
            p.edit().putFloat("lnAccH", h).putFloat("lnAccN", n).apply();
            shownSet = new String[0];
        }
        nextScore(c, key);
        if (HudBus.data != null && HudBus.data.charging) { Morph.load(p); synchronized (Morph.class) { Morph.bump("Fchg", "a:" + key, Morph.today()); } Morph.save(p); }
        if (query != null && !query.isEmpty() && query.length() <= 4) remember(c, query, key);
    }

    /** the share of launches the grid for now had right, or -1 before twenty launches */
    static float accuracy(Context c) {
        float h = sp(c).getFloat("lnAccH", 0), n = sp(c).getFloat("lnAccN", 0);
        return n < 20 ? -1 : h / n;
    }

    // ================================================================ tiles: Thompson sampling over taps and refusals
    static HashMap<String, float[]> ab;                           // "ctx|tile" -> {taps, refusals, day}

    static synchronized void loadAB(SharedPreferences p) {
        if (ab != null) return;
        ab = new HashMap<String, float[]>();
        for (String ln : p.getString("lnAB", "").split("\n")) {
            String[] f = ln.split("\\|");
            if (f.length != 5) continue;
            try { ab.put(f[0] + "|" + f[1], new float[]{Float.parseFloat(f[2]), Float.parseFloat(f[3]), Float.parseFloat(f[4])}); } catch (NumberFormatException ignored) { }
        }
    }

    static synchronized void saveAB(SharedPreferences p) {
        StringBuilder b = new StringBuilder();
        for (Map.Entry<String, float[]> e : ab.entrySet()) {
            float[] v = e.getValue();
            if (v[0] + v[1] < 0.1f) continue;
            if (b.length() > 0) b.append('\n');
            b.append(e.getKey()).append('|').append(v[0]).append('|').append(v[1]).append('|').append((int) v[2]);
        }
        p.edit().putString("lnAB", b.toString()).apply();
        if (day() - p.getFloat("lnABSnapD", 0) >= 7) p.edit().putString("lnABSnap", b.toString()).putFloat("lnABSnapD", day()).apply();   // a week's baseline for the report card
    }

    static synchronized float[] ab(String k) {
        float[] v = ab.get(k);
        if (v == null) return new float[]{0, 0};
        float since = day() - v[2];
        return new float[]{decay(v[0], since, 30), decay(v[1], since, 30)};
    }

    static synchronized void addAB(Context c, String tile, float yes, float no) {
        SharedPreferences p = sp(c);
        loadAB(p);
        String k = Morph.ctx(c, HudBus.data)[1] + "|" + tile;        // place, part of day, weekday / weekend
        float[] v = ab(k);
        Card.calib(c, "t", (1 + v[0]) / (2 + v[0] + v[1]), yes > 0);   // the Beta mean before this outcome
        ab.put(k, new float[]{v[0] + yes, v[1] + no, day()});
        saveAB(p);
    }

    static void tileYes(Context c, String tile, float w) { addAB(c, tile, w, 0); }
    static void tileNo(Context c, String tile, float w) { addAB(c, tile, 0, w); }

    // ================================================================ trips between home and work
    static int block(long ms) { Calendar k = Calendar.getInstance(); k.setTimeInMillis(ms); return k.get(Calendar.HOUR_OF_DAY) / 3; }

    static void left(Context c, String place) { sp(c).edit().putString("lnLeftFrom", place).putLong("lnLeftAt", System.currentTimeMillis()).apply(); }

    /** arrived at a place: the trip from the last one, if it took under three hours, into its block's running mean */
    static void arrived(Context c, String place) {
        SharedPreferences p = sp(c);
        String from = p.getString("lnLeftFrom", null);
        long at = p.getLong("lnLeftAt", 0), now = System.currentTimeMillis();
        if (from == null || from.equals(place) || now - at > 3 * 3600000L || now - at < 3 * 60000L) return;
        Life.trip(c, from, place, at, now);                        // each trip kept, for the commute stats
        String k = "lnTrip_" + from + "_" + place + "_" + block(at);
        float m = (now - at) / 60000f, old = p.getFloat(k, -1);
        int n = p.getInt(k + "_n", 0);
        p.edit().putFloat(k, old < 0 ? m : old * 0.7f + m * 0.3f).putInt(k + "_n", n + 1).remove("lnLeftFrom").apply();
    }

    /** learnt minutes from one place to another leaving at time ms (that block, else any block with two trips), or -1 */
    static int trip(Context c, String from, String to, long ms) {
        SharedPreferences p = sp(c);
        String base = "lnTrip_" + from + "_" + to + "_";
        int b = block(ms);
        if (p.getInt(base + b + "_n", 0) >= 2) return Math.round(p.getFloat(base + b, -1));
        float sum = 0; int n = 0;
        for (int i = 0; i < 8; i++) if (p.getInt(base + i + "_n", 0) >= 2) { sum += p.getFloat(base + i, 0); n++; }
        return n > 0 ? Math.round(sum / n) : -1;
    }

    static int tripsKnown(Context c) {
        int n = 0;
        for (Map.Entry<String, ?> e : sp(c).getAll().entrySet()) if (e.getKey().startsWith("lnTrip_") && e.getKey().endsWith("_n")) n += (Integer) e.getValue();
        return n;
    }

    // ================================================================ sleep window
    static void screen(Context c, boolean on) {
        SharedPreferences p = sp(c);
        long now = System.currentTimeMillis();
        if (!on) { p.edit().putLong("lnOffAt", now).apply(); return; }
        long off = p.getLong("lnOffAt", 0);
        if (off == 0 || now - off < 4 * 3600000L || now - off > 14 * 3600000L) return;
        Calendar k = Calendar.getInstance(); k.setTimeInMillis(off);
        int bed = k.get(Calendar.HOUR_OF_DAY) * 60 + k.get(Calendar.MINUTE);
        if (bed < 19 * 60 && bed > 4 * 60) return;                 // a daytime gap, not a night
        if (bed < 12 * 60) bed += 24 * 60;                          // past midnight: keep it after the evening
        k.setTimeInMillis(now);
        int wake = k.get(Calendar.HOUR_OF_DAY) * 60 + k.get(Calendar.MINUTE);
        String w = weekendNight(off) ? "W" : "w";
        Body.night(c, bed, wake);                                   // the night, for the habit history
        int n = p.getInt("lnSleepN" + w, 0);
        float b0 = p.getFloat("lnBed" + w, bed), w0 = p.getFloat("lnWake" + w, wake);
        float a = n < 4 ? 0.5f : 0.2f;
        p.edit().putFloat("lnBed" + w, b0 + a * (bed - b0)).putFloat("lnWake" + w, w0 + a * (wake - w0)).putInt("lnSleepN" + w, n + 1).apply();
    }

    /** Friday and Saturday nights count as weekend nights */
    static boolean weekendNight(long offMs) {
        Calendar k = Calendar.getInstance(); k.setTimeInMillis(offMs - 6 * 3600000L);   // the evening the night started on
        int d = k.get(Calendar.DAY_OF_WEEK);
        return d == Calendar.FRIDAY || d == Calendar.SATURDAY;
    }

    /** {bedtime, wake-up} in minutes of the day for tonight (bedtime may be past 24 h), or null before five nights */
    static int[] sleep(Context c, long ms) {
        SharedPreferences p = sp(c);
        String w = weekendNight(ms) ? "W" : "w";
        if (p.getInt("lnHcN" + w, 0) >= 3) return new int[]{Math.round(p.getFloat("lnHcBed" + w, 23 * 60)), Math.round(p.getFloat("lnHcWake" + w, 6 * 60))};   // Samsung Health's sleep, via Health Connect
        if (p.getInt("lnSleepN" + w, 0) < 5) return null;
        return new int[]{Math.round(p.getFloat("lnBed" + w, 23 * 60)), Math.round(p.getFloat("lnWake" + w, 6 * 60))};
    }

    /** quiet hours: from half an hour before the learnt bedtime until the learnt wake-up, else 23:00 to 06:00 */
    static boolean quiet(Context c, long ms) {
        Calendar k = Calendar.getInstance(); k.setTimeInMillis(ms);
        int m = k.get(Calendar.HOUR_OF_DAY) * 60 + k.get(Calendar.MINUTE);
        int[] s = sleep(c, ms);
        if (s == null) return m >= 23 * 60 || m < 6 * 60;
        int from = s[0] - 30, to = s[1];
        int mm = m < 12 * 60 ? m + 24 * 60 : m;                      // the night on one axis: evening .. next morning
        return mm >= from && mm < to + 24 * 60;
    }

    // ================================================================ notifications: opened or dismissed, per app
    static void noteOpen(Context c, String pkg, long postedAt) {
        float w = System.currentTimeMillis() - postedAt < 10 * 60000L ? 1f : 0.5f;   // opened soon counts more
        noteAdd(c, pkg, w, 0);
    }

    static void noteDismiss(Context c, String pkg) { noteAdd(c, pkg, 0, 1); }

    /** what a notification's going says, by Android's reason for it: {opened, dismissed}, or null for nothing. front: its app was in front then (pure) */
    static float[] gone(int why, boolean front) {
        switch (why) {
            case 1: return new float[]{1, 0};                          // REASON_CLICK: tapped in Android's own panel or lock screen
            case 2: return new float[]{0, 1};                          // REASON_CANCEL: swiped away there
            case 3: return new float[]{0, 0.25f};                      // REASON_CANCEL_ALL: went with all the others
            case 8: return front ? new float[]{0.5f, 0} : null;        // REASON_APP_CANCEL: read in the app itself; else the app tidied up
            default: return null;
        }
    }

    static void noteGone(Context c, String pkg, int why, long postedAt) {
        if (pkg == null) return;
        float[] w = gone(why, pkg.equals(ShadeService.fgPkg) && !Carry.home);
        if (w == null || pkg.startsWith("com.tokyonight.hud")) return;
        if (why == 1) noteOpen(c, pkg, postedAt); else noteAdd(c, pkg, w[0], w[1]);
    }

    static void noteAdd(Context c, String pkg, float o, float x) {
        if (pkg == null) return;
        SharedPreferences p = sp(c);
        Card.calib(c, "n", notePriority(c, pkg), o > 0);              // what was expected, then what happened
        float a = p.getFloat("lnNo_" + pkg, 0) + o, b = p.getFloat("lnNx_" + pkg, 0) + x;
        if (p.getLong("lnNf_" + pkg, 0) == 0) p.edit().putLong("lnNf_" + pkg, System.currentTimeMillis()).apply();   // first seen: quiet only after a week
        if (a + b > 60) { a *= 0.9f; b *= 0.9f; }                   // the recent behaviour weighs most
        p.edit().putFloat("lnNo_" + pkg, a).putFloat("lnNx_" + pkg, b).apply();
    }

    /** 0..1: how often this app's notifications get opened (Beta mean with a flat prior) */
    static float notePriority(Context c, String pkg) {
        SharedPreferences p = sp(c);
        float a = p.getFloat("lnNo_" + pkg, 0), b = p.getFloat("lnNx_" + pkg, 0);
        return (a + 1) / (a + b + 2);
    }

    /** an app whose notifications you nearly always swipe away (eight or more, under 15 % opened): no pop-ups */
    static boolean quietSender(Context c, String pkg) {
        SharedPreferences p = sp(c);
        if (pkg != null && p.getLong("lnNmu_" + pkg, 0) > System.currentTimeMillis()) return true;   // muted for a day
        if (pkg == null || p.getBoolean("lnNk_" + pkg, false)) return false;   // you said: not quiet
        if (p.getBoolean("lnNq_" + pkg, false)) return true;                    // you said: quiet
        if (!p.getBoolean("lnNoteLearn", true)) return false;
        float a = p.getFloat("lnNo_" + pkg, 0), b = p.getFloat("lnNx_" + pkg, 0);
        long first = p.getLong("lnNf_" + pkg, 0);
        return a + b >= 8 && notePriority(c, pkg) < 0.15f && first > 0 && System.currentTimeMillis() - first > 7 * 86400000L;   // a week of it first
    }

    /** muted: said quiet, or muted for a day from the app list's news; its badge stays out of the drawer */
    static boolean muted(Context c, String pkg) {
        SharedPreferences p = sp(c);
        return pkg != null && (p.getBoolean("lnNq_" + pkg, false) || p.getLong("lnNmu_" + pkg, 0) > System.currentTimeMillis());
    }

    static void muteDay(Context c, String pkg) { sp(c).edit().putLong("lnNmu_" + pkg, System.currentTimeMillis() + 86400000L).apply(); }

    /** hold a notification in the panel: quiet (true) or loud again (false); undoes what was learnt */
    static void setQuiet(Context c, String pkg, boolean quiet) {
        sp(c).edit().putBoolean("lnNk_" + pkg, !quiet).putBoolean("lnNq_" + pkg, quiet).apply();
    }

    // ================================================================ battery: drain per hour of day
    static void battery(Context c, HudRenderer.Data d) {
        if (d == null || d.battery < 0) return;
        SharedPreferences p = sp(c);
        long now = System.currentTimeMillis(), at = p.getLong("lnBatAt", 0);
        if (now - at < 10 * 60000L) return;
        int last = p.getInt("lnBatLvl", -1);
        boolean was = p.getBoolean("lnBatChg", true);
        SharedPreferences.Editor e = p.edit().putLong("lnBatAt", now).putInt("lnBatLvl", d.battery).putBoolean("lnBatChg", d.charging);
        if (!d.charging && !was && last >= d.battery && now - at < 3 * 3600000L) {
            float rate = (last - d.battery) / ((now - at) / 3600000f);
            if (rate <= 40) {
                int h = Calendar.getInstance().get(Calendar.HOUR_OF_DAY);
                float old = p.getFloat("lnDrain" + h, -1);
                e.putFloat("lnDrain" + h, old < 0 ? rate : old * 0.8f + rate * 0.2f);
            }
        }
        e.apply();
    }

    /** the drain at hour h (%/h): that hour's mean, else the mean of the hours known, else 4 */
    static float drain(SharedPreferences p, int h) {
        float v = p.getFloat("lnDrain" + h, -1);
        if (v >= 0) return v;
        float s = 0; int n = 0;
        for (int i = 0; i < 24; i++) { float x = p.getFloat("lnDrain" + i, -1); if (x >= 0) { s += x; n++; } }
        return n > 0 ? s / n : 4f;
    }

    /** when the battery would reach 3 % at the learnt pace (ms), -1 while charging or beyond two days */
    static long batteryUntil(Context c, HudRenderer.Data d) {
        if (d == null || d.charging || d.battery < 0) return -1;
        SharedPreferences p = sp(c);
        float lvl = d.battery;
        Calendar k = Calendar.getInstance();
        for (int q = 0; q < 48 * 4; q++) {
            lvl -= drain(p, k.get(Calendar.HOUR_OF_DAY)) / 4f;
            k.add(Calendar.MINUTE, 15);
            if (lvl <= 3) return k.getTimeInMillis();
        }
        return -1;
    }

    static int drainHours(Context c) { int n = 0; for (int i = 0; i < 24; i++) if (sp(c).getFloat("lnDrain" + i, -1) >= 0) n++; return n; }

    // ================================================================ reach: which side the thumb taps
    static float tapX = 0.5f; static int taps;

    static void tap(Context c, float fx) {
        if (taps == 0) { tapX = sp(c).getFloat("lnTapX", 0.5f); taps = 1; }
        tapX = tapX * 0.99f + fx * 0.01f;
        if (++taps % 50 == 0) sp(c).edit().putFloat("lnTapX", tapX).apply();
    }

    /** 1 right-handed, -1 left-handed, 0 not clear */
    static int hand(Context c) {
        if (taps == 0) { tapX = sp(c).getFloat("lnTapX", 0.5f); taps = 1; }
        return tapX > 0.56f ? 1 : tapX < 0.44f ? -1 : 0;
    }

    /** a ranked list laid out in rows of n: the best row lowest (nearest the thumb), the best of a row on the thumb's side */
    static <T> ArrayList<T> thumbOrder(Context c, ArrayList<T> L, int n) {
        int hd = hand(c);
        if (hd == 0 || L.size() <= n) {
            if (hd >= 0 || L.size() == 0) return L;
        }
        ArrayList<ArrayList<T>> rows = new ArrayList<ArrayList<T>>();
        for (int i = 0; i < L.size(); i += n) rows.add(new ArrayList<T>(L.subList(i, Math.min(L.size(), i + n))));
        if (rows.size() > 1 && rows.get(rows.size() - 1).size() == n) java.util.Collections.reverse(rows);   // best row at the bottom
        ArrayList<T> out = new ArrayList<T>();
        for (ArrayList<T> r : rows) { if (hd > 0) java.util.Collections.reverse(r); out.addAll(r); }
        return out;
    }

    // ================================================================ search memory
    static void remember(Context c, String q, String key) {
        SharedPreferences p = sp(c);
        String k = "lnQ_" + q.toLowerCase(Locale.ROOT);
        String cur = p.getString(k, "");
        float n = 0;
        StringBuilder b = new StringBuilder();
        for (String e : cur.split(",")) {
            int i = e.lastIndexOf('=');
            if (i <= 0) continue;
            float v = 0; try { v = Float.parseFloat(e.substring(i + 1)) * 0.9f; } catch (NumberFormatException ignored) { }
            if (e.substring(0, i).equals(key)) n = v; else if (v > 0.2f) { if (b.length() > 0) b.append(','); b.append(e.substring(0, i)).append('=').append(v); }
        }
        if (b.length() > 0) b.append(',');
        b.append(key).append('=').append(n + 1);
        p.edit().putString(k, b.toString()).apply();
    }

    /** 0..1: how often this query ended in this app */
    static float memory(Context c, String q, String key) {
        if (q == null || q.isEmpty() || q.length() > 4) return 0;
        String cur = sp(c).getString("lnQ_" + q.toLowerCase(Locale.ROOT), "");
        for (String e : cur.split(",")) {
            int i = e.lastIndexOf('=');
            if (i > 0 && e.substring(0, i).equals(key)) try { return Math.min(1, Float.parseFloat(e.substring(i + 1)) / 3f); } catch (NumberFormatException ignored) { }
        }
        return 0;
    }

    // ================================================================ unusual use
    static final class Unusual { String pkg, label; long today; float ratio; }
    static volatile Unusual unusual; static volatile long unusualAt;

    /** the app used today at least twice its daily average of the last 14 days and for 30 min or more; worked out on a
     *  worker thread at most every 30 min */
    static Unusual unusual(final Context c) {
        if (System.currentTimeMillis() - unusualAt < 30 * 60000L) return unusual;
        unusualAt = System.currentTimeMillis();
        Bg.thread(new Runnable() { public void run() {
            Unusual best = null;
            try {
                android.app.usage.UsageStatsManager um = (android.app.usage.UsageStatsManager) c.getSystemService(Context.USAGE_STATS_SERVICE);
                Calendar k = Calendar.getInstance();
                Days.midnight(k);
                long t0 = k.getTimeInMillis(), now = System.currentTimeMillis();
                Map<String, android.app.usage.UsageStats> today = um.queryAndAggregateUsageStats(t0, now);
                Map<String, android.app.usage.UsageStats> past = um.queryAndAggregateUsageStats(t0 - 14 * 86400000L, t0);
                if (today != null && past != null) for (Map.Entry<String, android.app.usage.UsageStats> e : today.entrySet()) {
                    String pkg = e.getKey();
                    if (pkg.equals(c.getPackageName()) || pkg.contains("launcher")) continue;
                    long t = e.getValue().getTotalTimeInForeground();
                    if (t < 30 * 60000L) continue;
                    android.app.usage.UsageStats ps = past.get(pkg);
                    float avg = ps == null ? 0 : ps.getTotalTimeInForeground() / 14f;
                    if (avg < 5 * 60000L) continue;                    // new or rare apps have no usual to compare with
                    float r = t / avg;
                    if (r >= 2 && (best == null || r > best.ratio)) { best = new Unusual(); best.pkg = pkg; best.today = t; best.ratio = r; }
                }
                if (best != null) best.label = c.getPackageManager().getApplicationLabel(c.getPackageManager().getApplicationInfo(best.pkg, 0)).toString();
            } catch (Throwable ignored) { }
            unusual = best;
        } }).start();
        return unusual;
    }

    // ================================================================ what has been learnt, for settings
    static String summary(Context c) {
        StringBuilder b = new StringBuilder();
        float acc = accuracy(c);
        b.append("Apps for now: ").append(acc < 0 ? "still learning (twenty launches from the app list)" : Math.round(acc * 100) + " % of launches were in the grid").append('\n');
        int[] s = sleep(c, System.currentTimeMillis());
        b.append("Sleep: ").append(s == null ? "still learning (five nights)" : hm(s[0]) + " to " + hm(s[1]) + ", quiet hours follow it").append('\n');
        int tr = tripsKnown(c);
        b.append("Trips between home and work: ").append(tr == 0 ? "none seen yet" : tr + " timed").append('\n');
        int dh = drainHours(c);
        b.append("Battery: ").append(dh == 0 ? "still learning" : "drain known for " + dh + " of 24 hours").append('\n');
        int hd = hand(c);
        b.append("Thumb: ").append(hd > 0 ? "right" : hd < 0 ? "left" : "not clear yet").append('\n');
        loadAB(sp(c));
        int n; synchronized (Learn.class) { n = ab.size(); }
        b.append("Tile feedback: ").append(n).append(" tile and place pairs").append('\n');
        java.util.ArrayList<Habits.Place> pl = Habits.places(c);
        StringBuilder nm = new StringBuilder();
        if (pl != null) for (Habits.Place x : pl) if (x.name != null && nm.length() < 60) nm.append(nm.length() > 0 ? ", " : "").append(x.name);
        b.append("Places: ").append(pl == null || pl.isEmpty() ? "none yet" : pl.size() + (nm.length() > 0 ? " (" + nm + ")" : "")).append('\n');
        int rq = Habits.routines(c);
        b.append("Quiet routines: ").append(rq == 0 ? "none yet" : rq + " learnt" + (sp(c).getBoolean("lnAutoQuiet", false) ? ", applied" : ", not applied")).append('\n');
        b.append("Moving: ").append(Habits.M_NAME[Habits.mode()].toLowerCase(Locale.ROOT)).append('\n');
        b.append("Now saved you about ").append(Flow.savedThisWeek(c)).append(" taps this week").append('\n');
        b.append("Hand: ").append(Senses.tremor > 0.4f ? "a little unsteady lately" : "steady").append('\n');
        b.append("Learning from ").append(Features.current(c).size()).append(" features of the moment").append('\n');
        b.append("Health Connect: ").append(!Health.available() ? "needs Android 14" : Health.granted(c) ? "sleep and steps read" : "not allowed");
        return b.toString();
    }

    static String hm(int m) { m = ((m % 1440) + 1440) % 1440; return String.format(Locale.US, "%02d:%02d", m / 60, m % 60); }

    /** the usual bedtime today as ms, or 23:00 when it isn't learnt yet */
    static long bedtime(Context c, long a) {
        int[] s = sleep(c, System.currentTimeMillis());
        int bed = s == null ? 23 * 60 : s[0];
        if (bed < 12 * 60) bed += 24 * 60;                           // after midnight
        return a + bed * 60000L;
    }
}
