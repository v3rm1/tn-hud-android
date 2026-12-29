package com.tokyonight.hud.live;

import android.content.Context;
import android.content.SharedPreferences;
import android.location.Location;
import android.location.LocationManager;

import java.util.Calendar;
import java.util.HashMap;

/**
 * Home and work, as places (not Wi-Fi), and the precise, fresh fix the departure features need. The HUD's own location
 * is rounded to about 1 km and may be two hours old, which is fine for weather but not for "the stop I'm standing at".
 *
 * Home and work: set from settings ("here"), or learnt on the phone: home is where it spends the night (00-05), work
 * where it spends weekday working hours (10-16) away from home, each from three days or more, in cells of about 150 m.
 * Departures (lock screen, Now tile, Departures tile, auto-arrange) only show more than 200 m from both.
 *
 * Fixes: the last known network / fused / GPS fix when it is under 3 minutes old; else one low-power network fix
 * (Wi-Fi and cell, no GPS), at most every 2 minutes, only while something on screen asks for departures.
 * Google's saved Home and Work can't be read: they live in the Google account, with no API for other apps.
 */
final class Places {
    static final long FRESH = 3 * 60000L, ASK_GAP = 2 * 60000L;
    static volatile Location fix;
    static volatile long askedAt;

    static SharedPreferences sp(Context c) { return Prefs.of(c); }

    /** a precise fix under 3 minutes old, or null (asking for one in the background) */
    static volatile long checkedAt;

    static Location fresh(final Context c) {
        long now = System.currentTimeMillis();
        Location f0 = fix;
        if (f0 != null && now - f0.getTime() < FRESH && now - checkedAt < 5000) return f0;   // asked a moment ago
        checkedAt = now;
        LocationManager lm = (LocationManager) c.getSystemService(Context.LOCATION_SERVICE);
        if (lm == null || c.checkSelfPermission("android.permission.ACCESS_COARSE_LOCATION") != 0) return null;
        for (String pv : new String[]{LocationManager.NETWORK_PROVIDER, "fused", LocationManager.GPS_PROVIDER, LocationManager.PASSIVE_PROVIDER}) {
            try { Location l = lm.getLastKnownLocation(pv); if (l != null && (fix == null || l.getTime() > fix.getTime())) fix = Habits.filter(l); } catch (Throwable ignored) { }   // Kalman-filtered
        }
        Location f = fix;
        if (f != null) learn(c, f);
        if (f != null && now - f.getTime() < FRESH) return f;
        if (now - askedAt > ASK_GAP) {
            askedAt = now;
            try {
                if (lm.isProviderEnabled(LocationManager.NETWORK_PROVIDER))
                    lm.requestSingleUpdate(LocationManager.NETWORK_PROVIDER, new android.location.LocationListener() {
                        public void onLocationChanged(Location l) { fix = Habits.filter(l); learn(c, fix); track(c); MetroLock.kickNow(); }
                        public void onStatusChanged(String p, int s, android.os.Bundle b) { }
                        public void onProviderEnabled(String p) { }
                        public void onProviderDisabled(String p) { }
                    }, android.os.Looper.getMainLooper());
            } catch (Throwable ignored) { }
        }
        return null;
    }

    // ---------------------------------------------------------------- loud outside work (pref rgLoud, on by default)
    /** leaving work (more than 200 m from it, after being there): the ringer back to sound (not silent or vibrate; the
     *  volume is left as it is). Only on the way
     *  out, so silencing the phone elsewhere still sticks; nothing happens without a known work place. */
    // ---------------------------------------------------------------- arrivals, leaving times, frequent places
    static volatile String nowAt;                                 // "home", "work" or null, from the last check
    static volatile long arrivedAt; static volatile String arrived;

    static String cell(Location l) { return String.format(java.util.Locale.US, "%.4f,%.4f", Math.round(l.getLatitude() / 0.0014) * 0.0014, Math.round(l.getLongitude() / 0.0024) * 0.0024); }

    static boolean weekend() { int w = Calendar.getInstance().get(Calendar.DAY_OF_WEEK); return w == Calendar.SATURDAY || w == Calendar.SUNDAY; }

    /** follow the place: an arrival (for the next 15 minutes), a departure (its time of day is learnt, per place and
     *  weekday / weekend, the last 14), and visits to other places (counted once every two hours, in ~150 m cells) */
    static void track(Context c) {
        Location f = fresh(c);
        if (f == null) return;
        SharedPreferences p = sp(c);
        String at = at(c, f), was = p.getString("plNow", "");
        if (!(at == null ? "" : at).equals(was)) {
            Spots.log(c, at);                                     // the timeline, for Insights by place
            if (!was.isEmpty()) Spots.left(c, was);               // what the last place's profile changed goes back
            if (at != null) Spots.arrived(c, at);                 // this place's profile
            if (at != null) Trigger.fire(c, "arrive:" + at);
            if (!was.isEmpty()) Trigger.fire(c, "leave:" + was);
            if (at != null) Later.arrived(c, at);                 // notifications snoozed to this place
            if (at != null) { arrivedAt = System.currentTimeMillis(); arrived = at; Learn.arrived(c, at); }
            if (at != null && ("home".equals(at) || "work".equals(at))) MetroFx.pattern(c, MetroFx.ARRIVE);
            if ("home".equals(was)) Commute.leftHome(c);              // the commute's leaving minute, per weekday
            if (!was.isEmpty() && at == null) {
                Learn.left(c, was);
                Calendar k = Calendar.getInstance();
                String key = "plLeave_" + was + (weekend() ? "_W" : "_w");
                String L = p.getString(key, "");
                String nl = (k.get(Calendar.HOUR_OF_DAY) * 60 + k.get(Calendar.MINUTE)) + (L.isEmpty() ? "" : "," + L);
                String[] parts = nl.split(",");
                if (parts.length > 14) nl = android.text.TextUtils.join(",", java.util.Arrays.copyOf(parts, 14));
                p.edit().putString(key, nl).apply();
            }
            p.edit().putString("plNow", at == null ? "" : at).apply();
        }
        nowAt = at;
        try { Quests.at(c, f); } catch (Throwable ignored) { }       // reached this week's side quest
        if (at == null) try { Venue.at(c, f); } catch (Throwable ignored) { }   // at a cinema, theatre, church or library: vibrate
        else if (Venue.active(c)) Venue.leave(c);
        if (at == null) try { Shopping.near(c, f); } catch (Throwable ignored) { }   // at a shop with things on the list
        else Shopping.stayCell = null;
        if (at == null && f.getAccuracy() < 150) {
            String cl = cell(f), lastKey = p.getString("plVisitLast", "");
            long lastAt = p.getLong("plVisitAt", 0);
            if (!cl.equals(lastKey) || System.currentTimeMillis() - lastAt > 2 * 3600000L) {
                HashMap<String, Integer> m = counts(p.getString("plVisits", ""));
                m.put(cl, (m.containsKey(cl) ? m.get(cl) : 0) + 1);
                p.edit().putString("plVisits", join(m)).putString("plVisitLast", cl).putLong("plVisitAt", System.currentTimeMillis()).apply();
            }
        }
    }

    static HashMap<String, Integer> counts(String s) {
        HashMap<String, Integer> m = new HashMap<String, Integer>();
        for (String ln : s.split("\n")) {
            int i = ln.lastIndexOf('|');
            if (i <= 0) continue;
            try { m.put(ln.substring(0, i), Integer.parseInt(ln.substring(i + 1))); } catch (NumberFormatException ignored) { }
        }
        return m;
    }

    static String join(HashMap<String, Integer> m) {
        StringBuilder b = new StringBuilder();
        for (java.util.Map.Entry<String, Integer> e : m.entrySet()) { if (b.length() > 0) b.append('\n'); b.append(e.getKey()).append('|').append(e.getValue()); }
        return b.toString();
    }

    /** "h", "w", a frequent place's cell ("c" + cell, visited on three occasions or more) or "o" (out); for learning */
    static String placeId(Context c) {
        Location f = fix;
        if (f == null || System.currentTimeMillis() - f.getTime() > 10 * 60000L) {   // no fresh fix: the Wi-Fi seen says where
            String w = Flow.wifiPlace(c);
            return w == null ? null : "home".equals(w) ? "h" : "work".equals(w) ? "w" : w;
        }
        String a = at(c, f);
        if ("home".equals(a)) return "h";
        if ("work".equals(a)) return "w";
        if (a != null) return "n" + a;                            // a named place learns on its own
        Habits.Place pl = Habits.at(c, f);                         // a learnt place (visit cells clustered within 200 m)
        return pl != null ? Habits.id(pl) : "o";
    }

    /** arrived at home or work in the last 15 minutes: which, else null */
    static String justArrived() { return arrived != null && System.currentTimeMillis() - arrivedAt < 15 * 60000L ? arrived : null; }

    /** at home or work and within 15 minutes before (or 5 after) the time you usually leave it: which place, else null */
    static String leavingSoon(Context c) {
        String at = nowAt;
        if (at == null) return null;
        String L = sp(c).getString("plLeave_" + at + (weekend() ? "_W" : "_w"), "");
        if (L.isEmpty()) return null;
        String[] parts = L.split(",");
        if (parts.length < 3) return null;                         // three departures before it guesses
        int[] v = new int[parts.length];
        for (int i = 0; i < v.length; i++) try { v[i] = Integer.parseInt(parts[i]); } catch (NumberFormatException e) { v[i] = -1; }
        int med = median(v);
        if (v.length >= 6) {                                       // a routine that moved: the last three agree, away from the rest
            int[] last = java.util.Arrays.copyOf(v, 3), rest = java.util.Arrays.copyOfRange(v, 3, v.length);
            int ml = median(last), mr = median(rest);
            boolean same = true;
            for (int x : last) if (Math.abs(x - ml) > 30) same = false;
            if (same && Math.abs(ml - mr) > 40) med = ml;           // re-learnt from the new pattern
        }
        Calendar k = Calendar.getInstance();
        int nowM = k.get(Calendar.HOUR_OF_DAY) * 60 + k.get(Calendar.MINUTE);
        return nowM >= med - 15 && nowM <= med + 5 ? at : null;
    }

    static int median(int[] a) { int[] b = a.clone(); java.util.Arrays.sort(b); return b[b.length / 2]; }

    static void loud(Context c) {
        track(c);
        SharedPreferences p = sp(c);
        if (!p.getBoolean("rgLoud", true) || place(c, "work") == null) return;
        Location f = fresh(c);
        if (f == null) return;
        boolean atWork = "work".equals(at(c, f));
        boolean was = p.getBoolean("rgAtWork", false);
        if (atWork != was) p.edit().putBoolean("rgAtWork", atWork).apply();
        if (!was || atWork) return;
        try {
            android.media.AudioManager am = (android.media.AudioManager) c.getSystemService(Context.AUDIO_SERVICE);
            if (am.getRingerMode() != android.media.AudioManager.RINGER_MODE_NORMAL) am.setRingerMode(android.media.AudioManager.RINGER_MODE_NORMAL);
            Metro.toast(c, "Left work: ringer on");
        } catch (Throwable ignored) { }                            // (from silent, Android may want Do Not Disturb access)
    }

    // ---------------------------------------------------------------- home and work
    /** {lat, lon} of "home" or "work": set in settings, else learnt; null when unknown */
    static double[] place(Context c, String which) {
        SharedPreferences p = sp(c);
        String set = p.getString("pl_" + which, "");
        if (!set.isEmpty()) { String[] f = set.split(","); try { return new double[]{Double.parseDouble(f[0]), Double.parseDouble(f[1])}; } catch (Exception ignored) { } }
        String best = null; int bn = 2;
        for (String ln : p.getString("plL_" + which, "").split("\n")) {
            int k = ln.lastIndexOf('|'); if (k <= 0) continue;
            try { int n = Integer.parseInt(ln.substring(k + 1)); if (n > bn) { bn = n; best = ln.substring(0, k); } } catch (NumberFormatException ignored) { }
        }
        if (best == null) return null;
        String[] f = best.split(",");
        return new double[]{Double.parseDouble(f[0]), Double.parseDouble(f[1])};
    }

    /** the one of them closest to a position: home may be in two countries (Trust); null when none is known */
    static double[] near(Context c, String which, Location l) {
        double[] best = place(c, which);
        if (l == null) return best;
        for (Spots.Spot s : Spots.all(c)) {
            if (!s.name.equals(which) || Double.isNaN(s.lat)) continue;
            if (best == null || metres(l.getLatitude(), l.getLongitude(), s.lat, s.lon) < metres(l.getLatitude(), l.getLongitude(), best[0], best[1])) best = new double[]{s.lat, s.lon};
        }
        return best;
    }

    static void set(Context c, String which, Location l) {
        if (l == null) sp(c).edit().remove("pl_" + which).remove("plAcc_" + which).apply();
        else sp(c).edit().putString("pl_" + which, l.getLatitude() + "," + l.getLongitude()).putInt("plAcc_" + which, l.hasAccuracy() ? Math.round(l.getAccuracy()) : -1).apply();
        Fences.arm(c);
    }

    /** set from coordinates (an address looked up); accuracy -1 means "from an address" */
    static void set(Context c, String which, double lat, double lon) {
        sp(c).edit().putString("pl_" + which, lat + "," + lon).putInt("plAcc_" + which, -1).apply();
        Fences.arm(c);
    }

    interface Got { void on(Location l); }

    /** a fix now: the cached one when fresh, else GPS and the network are asked and the first answer wins (30 s at
     *  most, then null). For "home is here": one press is enough */
    static void now(final Context c, final Got got) {
        Location f = fresh(c);
        if (f != null) { got.on(f); return; }
        final LocationManager lm = (LocationManager) c.getSystemService(Context.LOCATION_SERVICE);
        if (lm == null) { got.on(null); return; }
        final boolean[] done = {false};
        final android.os.Handler hh = new android.os.Handler(android.os.Looper.getMainLooper());
        final android.location.LocationListener L = new android.location.LocationListener() {
            public void onLocationChanged(Location l) {
                if (done[0] || l == null) return;
                if (l.hasAccuracy() && l.getAccuracy() > 150 && LocationManager.NETWORK_PROVIDER.equals(l.getProvider())) { fix = Habits.filter(l); return; }   // a rough network fix: wait for GPS
                done[0] = true;
                try { lm.removeUpdates(this); } catch (Throwable ignored) { }
                fix = Habits.filter(l);
                got.on(l);
            }
            public void onStatusChanged(String p, int s, android.os.Bundle b) { }
            public void onProviderEnabled(String p) { }
            public void onProviderDisabled(String p) { }
        };
        boolean any = false;
        for (String pv : new String[]{LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER}) {
            try { if (lm.isProviderEnabled(pv)) { lm.requestLocationUpdates(pv, 0, 0, L, android.os.Looper.getMainLooper()); any = true; } } catch (Throwable ignored) { }
        }
        if (!any) { got.on(null); return; }
        hh.postDelayed(new Runnable() { public void run() {
            if (done[0]) return;
            done[0] = true;
            try { lm.removeUpdates(L); } catch (Throwable ignored) { }
            Location f2 = fix;                                     // a rough fix is better than none
            got.on(f2 != null && System.currentTimeMillis() - f2.getTime() < 60000L ? f2 : null);
        } }, 30000);
    }

    /** the Wi-Fi that means this place: home's is the carry check's (set or learnt from nights), work's is set with
     *  "work is here" or learnt from weekday hours */
    static String wifiOf(Context c, String which) {
        if ("home".equals(which)) return Devices.home(c);
        SharedPreferences p = sp(c);
        String set = p.getString("plWifi_work", "");
        if (!set.isEmpty()) return set;
        String best = null; int bn = 2;
        for (String ln : p.getString("plWN", "").split("\n")) {
            int k = ln.lastIndexOf('|'); if (k <= 0) continue;
            try { int n = Integer.parseInt(ln.substring(k + 1)); if (n > bn) { bn = n; best = ln.substring(0, k); } } catch (NumberFormatException ignored) { }
        }
        return best;
    }

    /** a line for settings: how TN-HUD knows the place, or that it doesn't yet */
    static String describe(Context c, String which) {
        SharedPreferences p = sp(c);
        String cap = which.substring(0, 1).toUpperCase(java.util.Locale.ROOT) + which.substring(1);
        String how;
        if (!p.getString("pl_" + which, "").isEmpty()) { int a = p.getInt("plAcc_" + which, -1); how = a < 0 ? "set from an address" : "set here (\u00b1" + a + " m)"; }
        else {
            int bn = 0;
            for (String ln : p.getString("plL_" + which, "").split("\n")) {
                int k = ln.lastIndexOf('|');
                if (k <= 0) continue;
                try { bn = Math.max(bn, Integer.parseInt(ln.substring(k + 1))); } catch (NumberFormatException ignored) { }
            }
            how = bn > 2 ? "learnt (" + bn + " days)" : bn > 0 ? "learning (" + bn + " of 3 days)" : "not known yet";
        }
        String w = wifiOf(c, which);
        return cap + ": " + how + (w == null ? "" : " \u00b7 Wi-Fi " + w);
    }

    /** on the place's Wi-Fi: count this fix towards the place (once a day), so it is learnt without night-time fixes */
    static void learnOnWifi(Context c, String which) {
        if (!sp(c).getString("pl_" + which, "").isEmpty()) return;
        Location f = fix;
        if (f == null || !f.hasAccuracy() || f.getAccuracy() > 150 || System.currentTimeMillis() - f.getTime() > 30 * 60000L) return;
        count(c, which, f);
    }

    /** weekdays 10-16, on a Wi-Fi that isn't home's: one count a day towards work's Wi-Fi */
    static void learnWorkWifi(Context c, String ssid) {
        if (ssid == null || ssid.equals(Devices.home(c))) return;
        Calendar k = Calendar.getInstance();
        int hr = k.get(Calendar.HOUR_OF_DAY), dow = k.get(Calendar.DAY_OF_WEEK);
        if (hr < 10 || hr >= 16 || dow == Calendar.SATURDAY || dow == Calendar.SUNDAY) return;
        SharedPreferences p = sp(c);
        String day = k.get(Calendar.YEAR) + "-" + k.get(Calendar.DAY_OF_YEAR);
        if ((day + ssid).equals(p.getString("plWDay", ""))) return;
        HashMap<String, Integer> m = new HashMap<String, Integer>();
        for (String ln : p.getString("plWN", "").split("\n")) {
            int i = ln.lastIndexOf('|');
            if (i <= 0) continue;
            try { m.put(ln.substring(0, i), Integer.parseInt(ln.substring(i + 1))); } catch (NumberFormatException ignored) { }
        }
        m.put(ssid, (m.containsKey(ssid) ? m.get(ssid) : 0) + 1);
        StringBuilder b = new StringBuilder();
        for (java.util.Map.Entry<String, Integer> e : m.entrySet()) { if (b.length() > 0) b.append('\n'); b.append(e.getKey().replace('\n', ' ')).append('|').append(e.getValue()); }
        p.edit().putString("plWN", b.toString()).putString("plWDay", day + ssid).apply();
        learnOnWifi(c, "work");
    }

    static double metres(double a1, double o1, double a2, double o2) { return Transit.metres(a1, o1, a2, o2); }

    /** more than 200 m from home and from work (an unknown place doesn't count) */
    /** away from home and work (a named place still counts as away: departures and the rest show there) */
    static boolean away(Context c, Location l) { String a = at(c, l); return a == null || !("home".equals(a) || "work".equals(a)); }

    /** how near counts as there: 200 m, more for a rough fix (up to 400 m) */
    static double radius(Location l) { return l != null && l.hasAccuracy() ? Math.max(200, Math.min(400, l.getAccuracy() * 1.5)) : 200; }

    /** "home", "work" or null for where l is */
    static String at(Context c, Location l) {
        String s = Devices.wifiNow;                               // on the place's own Wi-Fi: there, whatever the fix says
        if (s != null) for (String w : new String[]{"home", "work"}) if (s.equals(wifiOf(c, w))) return w;
        if (l == null) return Spots.at(c, null, s);
        for (String w : new String[]{"home", "work"}) {
            double[] pl = place(c, w);
            if (pl != null && metres(l.getLatitude(), l.getLongitude(), pl[0], pl[1]) < radius(l)) return w;
        }
        return Spots.at(c, l, s);                                 // a place you named
    }

    /** one count a day per cell: nights (00-05) for home, weekday 10-16 away from home for work */
    static void learn(Context c, Location l) {
        if (l == null || l.getAccuracy() > 150 || System.currentTimeMillis() - l.getTime() > FRESH) return;
        Calendar k = Calendar.getInstance();
        int hr = k.get(Calendar.HOUR_OF_DAY), dow = k.get(Calendar.DAY_OF_WEEK);
        String which = hr < 5 ? "home" : hr >= 10 && hr < 16 && dow != Calendar.SATURDAY && dow != Calendar.SUNDAY ? "work" : null;
        if (which == null) return;
        if (which.equals("work")) { double[] h = place(c, "home"); if (h != null && metres(l.getLatitude(), l.getLongitude(), h[0], h[1]) < 400) return; }
        count(c, which, l);
    }

    static void count(Context c, String which, Location l) {
        Calendar k = Calendar.getInstance();
        SharedPreferences p = sp(c);
        String day = k.get(Calendar.YEAR) + "-" + k.get(Calendar.DAY_OF_YEAR);
        String cell = String.format(java.util.Locale.US, "%.4f,%.4f", Math.round(l.getLatitude() / 0.0014) * 0.0014, Math.round(l.getLongitude() / 0.0024) * 0.0024);   // about 150 m
        if ((day + cell).equals(p.getString("plDay_" + which, ""))) return;
        HashMap<String, Integer> m = new HashMap<String, Integer>();
        for (String ln : p.getString("plL_" + which, "").split("\n")) {
            int i = ln.lastIndexOf('|'); if (i <= 0) continue;
            try { m.put(ln.substring(0, i), Integer.parseInt(ln.substring(i + 1))); } catch (NumberFormatException ignored) { }
        }
        m.put(cell, (m.containsKey(cell) ? m.get(cell) : 0) + 1);
        StringBuilder b = new StringBuilder();
        for (java.util.Map.Entry<String, Integer> e : m.entrySet()) { if (b.length() > 0) b.append('\n'); b.append(e.getKey()).append('|').append(e.getValue()); }
        p.edit().putString("plL_" + which, b.toString()).putString("plDay_" + which, day + cell).apply();
    }
}
