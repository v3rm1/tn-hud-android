package com.tokyonight.hud.live;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.Locale;

/**
 * Behaviour that adapts to the moment (all on the phone):
 *
 *   held pop-ups      while you are busy (a meeting, focus, walking, cycling, driving, the phone face down) pop-ups that
 *                     aren't messages, calls or high importance wait, and come as one card at the next break (the
 *                     screen back on after a while, the meeting over, arriving); pref flHold
 *   free slots        open checklist items, and the next gap of 30 minutes or more in the calendar (15 min around each
 *                     event, within waking hours), offered on now
 *   place reminders   a checklist item that names a learnt place ("milk @rewe", or the place's name in it) is shown
 *                     when you arrive there
 *   delays            the trip leave-now planned, or the stop's next departure while you usually leave, running late
 *   mistaken opens    an app left within 2.5 s of opening it counts against it where it was opened from
 *   tempo             fast taps (or walking) calm the motion for 20 s: no glitch, no sweeps
 *   flip to quiet     face down and still for 3 s: the ringer on vibrate (or Do Not Disturb, through Shizuku) until it is picked up
 *   Wi-Fi places      the Wi-Fi access points seen at each learnt place; with no fresh GPS fix, the best match names
 *                     the place (no GPS, works indoors)
 *   taps saved        an estimate of what now and the grid for now saved you: an app or a live tile opened from now
 *                     that isn't on your own tabs, about two taps; a launch from the grid for now without typing, two
 */
final class Flow {
    static SharedPreferences sp(Context c) { return Prefs.of(c); }

    // ================================================================ held pop-ups
    static final ArrayList<String[]> held = new ArrayList<String[]>();   // {app, title}
    static volatile boolean wasBusy;

    /** busy: in a meeting or focus, moving (walking, cycling, driving), or the phone lies face down */
    static boolean busy(Context c) {
        HudRenderer.Data d = HudBus.data;
        long now = System.currentTimeMillis();
        if (d != null && Situ.meeting(d, now) >= 0) return true;
        if (Moments.focusing(c) || faceDown || Senses.inPocket() || Contract.active(c)) return true;
        int m = Habits.mode();
        return m == Habits.M_WALK || m == Habits.M_BIKE || m == Habits.M_CAR;
    }

    /** a pop-up to hold back now (and remember for the break), or let through */
    static synchronized boolean hold(Context c, android.content.Intent i) {
        if (!sp(c).getBoolean("flHold", true)) return false;
        String key = i.getStringExtra("key");
        if (i.getBooleanExtra("tnUrgent", false)) return false;    // the on-device model found it urgent
        if (Mind.holdForUrgency(c, i)) {                           // focus or Do Not Disturb: a message waits for the model to read it
            held.add(new String[]{i.getStringExtra("app"), i.getStringExtra("title")});
            while (held.size() > 30) held.remove(0);
            return true;
        }
        if (key != null && !key.startsWith("tnhud:") && Contract.active(c)) {                   // a standing contract: only what it allows gets through
            if (Contract.allows(c, i)) return false;
            held.add(new String[]{i.getStringExtra("app"), i.getStringExtra("title")});
            while (held.size() > 30) held.remove(0);
            return true;
        }
        if (key == null || key.startsWith("tnhud:") || i.getBooleanExtra("reply", false)) return false;   // messages always through
        int k = Moments.indexOf(key);
        if (k >= 0 && ((k < Link.nImp.length && Link.nImp[k] >= 4 && !Habits.noise(c, k)) || (k < Link.nConv.length && Link.nConv[k]))) return false;
        if (!busy(c)) return false;
        held.add(new String[]{i.getStringExtra("app"), i.getStringExtra("title")});
        while (held.size() > 30) held.remove(0);
        return true;
    }

    /** every minute and on screen-on: at a break, what was held as one card ({title, text}), else null */
    static synchronized String[] release(Context c, boolean screenBack) {
        boolean b = busy(c);
        boolean brk = (wasBusy && !b) || (screenBack && !b);
        wasBusy = b;
        if (!brk || held.isEmpty()) return null;
        java.util.LinkedHashSet<String> apps = new java.util.LinkedHashSet<String>();
        for (String[] h : held) if (h[0] != null) apps.add(h[0]);
        String[] out = {held.size() + " held while you were busy", android.text.TextUtils.join(" · ", apps)};
        held.clear();
        return out;
    }

    // ================================================================ free slots
    static final class Slot { long from, to; ArrayList<String> todo = new ArrayList<String>(); }
    static volatile Slot slot; static volatile long slotAt;

    /** the next free gap (30 min or more, within 2 h) with the open checklist items, from the calendar (36 h of it) */
    static Slot slot(final Context c, final ArrayList<String> todo) {
        if (todo.isEmpty()) return null;
        if (System.currentTimeMillis() - slotAt < 10 * 60000L) { Slot s = slot; if (s != null) s.todo = todo; return s; }
        slotAt = System.currentTimeMillis();
        Bg.thread(new Runnable() { public void run() {
            long now = System.currentTimeMillis();
            ArrayList<long[]> busy = new ArrayList<long[]>();
            if (c.checkSelfPermission(android.Manifest.permission.READ_CALENDAR) == 0) {
                android.database.Cursor q = null;
                try {
                    android.net.Uri.Builder u = android.provider.CalendarContract.Instances.CONTENT_URI.buildUpon();
                    android.content.ContentUris.appendId(u, now - 3600000L); android.content.ContentUris.appendId(u, now + 36 * 3600000L);
                    q = c.getContentResolver().query(u.build(), new String[]{android.provider.CalendarContract.Instances.BEGIN, android.provider.CalendarContract.Instances.END,
                            android.provider.CalendarContract.Instances.ALL_DAY, android.provider.CalendarContract.Instances.AVAILABILITY}, null, null, null);
                    while (q != null && q.moveToNext()) {
                        if (q.getInt(2) != 0 || q.getInt(3) == android.provider.CalendarContract.Events.AVAILABILITY_FREE) continue;
                        busy.add(new long[]{q.getLong(0) - 15 * 60000L, q.getLong(1) + 15 * 60000L});
                    }
                } catch (Throwable ignored) { } finally { if (q != null) q.close(); }
            }
            java.util.Collections.sort(busy, new java.util.Comparator<long[]>() { public int compare(long[] a, long[] b) { return Long.compare(a[0], b[0]); } });
            int[] sl = Learn.sleep(c, now);
            int wake = sl != null ? sl[1] : 8 * 60, bed = sl != null ? sl[0] - 30 : 22 * 60;
            Slot best = null;
            long t = now;
            for (int i = 0; i <= busy.size() && best == null; i++) {
                long end = i < busy.size() ? busy.get(i)[0] : now + 36 * 3600000L;
                long[] w = awake(t, wake, bed);
                long a = Math.max(t, w[0]), z = Math.min(end, w[1]);
                if (z - a >= 30 * 60000L && a - now <= 2 * 3600000L) { best = new Slot(); best.from = a; best.to = z; }
                if (i < busy.size()) t = Math.max(t, busy.get(i)[1]);
            }
            if (best != null) best.todo = todo;
            slot = best;
        } }).start();
        return slot;
    }

    /** today's (or tomorrow's) waking window containing or after t */
    static long[] awake(long t, int wake, int bed) {
        Calendar k = Calendar.getInstance(); k.setTimeInMillis(t);
        k.set(Calendar.HOUR_OF_DAY, 0); k.set(Calendar.MINUTE, 0); k.set(Calendar.SECOND, 0); k.set(Calendar.MILLISECOND, 0);
        long d0 = k.getTimeInMillis();
        long a = d0 + wake * 60000L, z = d0 + Math.min(bed, 24 * 60 + 120) * 60000L;
        if (t >= z) { a += 86400000L; z += 86400000L; }
        return new long[]{a, z};
    }

    // ================================================================ place reminders
    static volatile String lastPlace; static volatile ArrayList<String> reminders = new ArrayList<String>(); static volatile long remindAt;

    /** the open checklist items that name this place, when you have just arrived there (shown 20 min) */
    static ArrayList<String> arrived(Context c, ArrayList<String> todo) {
        android.location.Location f = Places.fix;
        Habits.Place pl = Habits.at(c, f);
        String at = Places.nowAt != null ? Places.nowAt : pl != null ? pl.name : name(c, wifiPlace(c));
        if (at != null && !at.equals(lastPlace)) {
            lastPlace = at;
            ArrayList<String> L = new ArrayList<String>();
            String a = at.toLowerCase(Locale.getDefault());
            for (String it : todo) {
                String s = it.toLowerCase(Locale.getDefault());
                int x = s.indexOf('@');
                if ((x >= 0 && a.contains(s.substring(x + 1).trim())) || (a.length() >= 3 && s.contains(a))) L.add(it);
            }
            reminders = L; remindAt = System.currentTimeMillis();
        } else if (at == null) lastPlace = null;
        return System.currentTimeMillis() - remindAt < 20 * 60000L ? reminders : new ArrayList<String>();
    }

    // ================================================================ delays
    /** {minutes late, line, departure ms} for the trip leave-now planned, or the stop's next departure when you usually
     *  leave about now; null when on time */
    static long[] delay(Context c, Moments.Leave lv) {
        if (lv != null && lv.trip != null && lv.trip.delay >= 3) return new long[]{lv.trip.delay, 0, lv.trip.leave};
        if (Places.leavingSoon(c) == null) return null;
        for (Transit.Dep d : Transit.deps) if (d.at > System.currentTimeMillis() && d.delay >= 5) return new long[]{d.delay, 1, d.at};
        return null;
    }

    // ================================================================ mistaken opens
    static String openedKey, openedFrom; static long openedAt;

    static void opened(String key, String from) { openedKey = key; openedFrom = from; openedAt = android.os.SystemClock.uptimeMillis(); }

    /** back on the launcher: an app left within 2.5 s was opened by mistake; three times from the same place, a hint */
    static void back(Context c) {
        if (openedKey == null) return;
        long dt = android.os.SystemClock.uptimeMillis() - openedAt;
        String k = openedKey, from = openedFrom;
        openedKey = null;
        if (dt > 2500) return;
        Morph.record(c, "-" + k);                                // counts against it here
        if ("start".equals(from)) Learn.tileNo(c, k, 1);
        SharedPreferences p = sp(c);
        int n = p.getInt("flMiss_" + from + "_" + k, 0) + 1;
        p.edit().putInt("flMiss_" + from + "_" + k, n).apply();
        if (n == 3) Metro.toast(c, "Opened by mistake a few times from " + from);
    }

    // ================================================================ tempo
    static long lastDown; static float gap = 1000;

    static void touch(long t) {
        if (lastDown > 0) { float g = Math.min(3000, t - lastDown); gap = gap * 0.6f + g * 0.4f; }
        lastDown = t;
        if (gap < 350 || Situ.cadence() >= 60) Metro.calmUntil = android.os.SystemClock.uptimeMillis() + 20000;   // in a hurry: calm
    }

    // ================================================================ flip to quiet
    static volatile boolean faceDown; static volatile long downSince; static volatile boolean flipped;
    static android.hardware.SensorEventListener prox, grav;
    static android.os.PowerManager.WakeLock checkLock;

    /**
     * Flip to quiet (pref flFlip; flFlipMode 0 vibrate, 1 Do Not Disturb through Shizuku). The proximity sensor is a
     * wake-up sensor, so it is heard with the screen off: covered starts a short check (a wake lock of at most 8 s) of the
     * gravity sensor; the screen facing down and still for 3 s switches the ringer to vibrate (or Do Not Disturb on), and
     * uncovering it puts back what it was, unless you changed it meanwhile. A ringer already on vibrate or silent, or a
     * Do Not Disturb you set, is left alone. (Before, a non-wake-up gravity sensor alone stopped reporting once the screen
     * went off, so nothing happened.)
     */
    static void startFlip(final Context c) {
        if (prox != null || !sp(c).getBoolean("flFlip", true)) return;
        final android.hardware.SensorManager sm = (android.hardware.SensorManager) c.getSystemService(Context.SENSOR_SERVICE);
        if (sm == null) return;
        android.hardware.Sensor p = null;
        try { p = sm.getDefaultSensor(android.hardware.Sensor.TYPE_PROXIMITY, true); } catch (Throwable ignored) { }
        if (p == null) p = sm.getDefaultSensor(android.hardware.Sensor.TYPE_PROXIMITY);
        final android.hardware.Sensor g = sm.getDefaultSensor(android.hardware.Sensor.TYPE_GRAVITY) != null
                ? sm.getDefaultSensor(android.hardware.Sensor.TYPE_GRAVITY) : sm.getDefaultSensor(android.hardware.Sensor.TYPE_ACCELEROMETER);
        if (p == null || g == null) return;
        final Context app = c.getApplicationContext();
        final float range = p.getMaximumRange();
        prox = new android.hardware.SensorEventListener() {
            public void onSensorChanged(android.hardware.SensorEvent e) {
                boolean near = e.values[0] < Math.min(3f, range);
                if (near) check(app, sm, g);
                else { stopCheck(sm); faceDown = false; if (flipped) unflip(app); }
            }
            public void onAccuracyChanged(android.hardware.Sensor x, int a) { }
        };
        try { sm.registerListener(prox, p, android.hardware.SensorManager.SENSOR_DELAY_NORMAL); } catch (Throwable t) { prox = null; }
    }

    static void stopFlip(Context c) {
        android.hardware.SensorManager sm = (android.hardware.SensorManager) c.getSystemService(Context.SENSOR_SERVICE);
        stopCheck(sm);
        if (sm != null && prox != null) sm.unregisterListener(prox);
        prox = null;
    }

    /** covered: watch gravity for up to 8 s; face down and still for 3 s flips */
    static void check(final Context app, final android.hardware.SensorManager sm, android.hardware.Sensor g) {
        if (grav != null || flipped) return;
        try {
            android.os.PowerManager pm = (android.os.PowerManager) app.getSystemService(Context.POWER_SERVICE);
            checkLock = pm.newWakeLock(android.os.PowerManager.PARTIAL_WAKE_LOCK, "tnhud:flip");
            checkLock.acquire(8000);
        } catch (Throwable ignored) { }
        final long start = android.os.SystemClock.uptimeMillis();
        downSince = 0;
        grav = new android.hardware.SensorEventListener() {
            float lx, ly, lz;
            public void onSensorChanged(android.hardware.SensorEvent e) {
                long now = android.os.SystemClock.uptimeMillis();
                float x = e.values[0], y = e.values[1], z = e.values[2];
                boolean down = z < -9.0f && Math.abs(x) < 2.5f && Math.abs(y) < 2.5f;   // the screen faces the table, lying flat
                boolean still = Math.abs(x - lx) + Math.abs(y - ly) + Math.abs(z - lz) < 0.6f;
                lx = x; ly = y; lz = z;
                if (!down) downSince = 0;
                else if (!still || downSince == 0) downSince = now;            // still being put down: count from when it settles
                faceDown = down;
                if (down && downSince > 0 && now - downSince >= 3000) { stopCheck(sm); flip(app); }
                else if (now - start > 7500) stopCheck(sm);              // in a pocket or a bag: not this
            }
            public void onAccuracyChanged(android.hardware.Sensor x, int a) { }
        };
        try { sm.registerListener(grav, g, 100000); } catch (Throwable t) { grav = null; }
    }

    static void stopCheck(android.hardware.SensorManager sm) {
        if (grav != null && sm != null) sm.unregisterListener(grav);
        grav = null;
        try { if (checkLock != null && checkLock.isHeld()) checkLock.release(); } catch (Throwable ignored) { }
        checkLock = null;
    }

    static void flip(Context app) {
        if (!sp(app).getBoolean("flFlip", true) || Moments.focusing(app)) return;
        android.media.AudioManager am = (android.media.AudioManager) app.getSystemService(Context.AUDIO_SERVICE);
        android.app.NotificationManager nm = (android.app.NotificationManager) app.getSystemService(Context.NOTIFICATION_SERVICE);
        boolean dndAlready = nm != null && nm.getCurrentInterruptionFilter() > android.app.NotificationManager.INTERRUPTION_FILTER_ALL;
        if (dndAlready) return;                                         // never takes over a Do Not Disturb you set
        if (sp(app).getInt("flFlipMode", 0) == 1) {
            if (!Priv.ready()) return;
            flipped = true; sp(app).edit().putInt("flFlipDid", 1).apply();
            Priv.runAsync("cmd notification set_dnd priority", null);
            Flip.down(app);
        } else {
            if (am == null || am.getRingerMode() != android.media.AudioManager.RINGER_MODE_NORMAL) return;   // already quiet: yours
            try { am.setRingerMode(android.media.AudioManager.RINGER_MODE_VIBRATE); } catch (Throwable t) { return; }
            flipped = true; sp(app).edit().putInt("flFlipDid", 0).apply();
            Flip.down(app);
        }
        MetroFx.wave(app, new long[]{0, 30}, new int[]{0, 160});        // one short tick: it heard you
    }

    static void unflip(Context app) {
        flipped = false;
        Flip.up(app);                                                   // the ledger: how long, and the row of what came in
        if (Moments.focusing(app)) return;
        if (sp(app).getInt("flFlipDid", 0) == 1) { Priv.runAsync("cmd notification set_dnd off", null); return; }
        if (Venue.active(app)) return;                                  // in a cinema or a church: vibrate stays until you leave
        android.media.AudioManager am = (android.media.AudioManager) app.getSystemService(Context.AUDIO_SERVICE);
        try { if (am != null && am.getRingerMode() == android.media.AudioManager.RINGER_MODE_VIBRATE) am.setRingerMode(android.media.AudioManager.RINGER_MODE_NORMAL); } catch (Throwable ignored) { }
    }

    // ================================================================ Wi-Fi places
    /** at a known place with a good fix: the access points seen there are learnt for it */
    static void learnWifi(Context c) {
        if (!Prefs.of(c).getBoolean("flWifi", true)) return;   // switched off in Insights › Setup
        android.location.Location f = Places.fix;
        if (f == null || System.currentTimeMillis() - f.getTime() > 5 * 60000L || f.getAccuracy() > 60) return;
        String id = Places.nowAt != null ? Places.nowAt : null;   // "home", "work", or a learnt place's id
        Habits.Place pl = id == null ? Habits.at(c, f) : null;
        if (id == null && pl != null) id = Habits.id(pl);
        if (id == null) return;
        java.util.List<String> seen = scan(c);
        if (seen.isEmpty()) return;
        SharedPreferences p = sp(c);
        java.util.HashMap<String, Integer> m = Places.counts(p.getString("flWifi_" + id, "").replace(",", "\n"));
        for (String b : seen) m.put(b, (m.containsKey(b) ? m.get(b) : 0) + 1);
        ArrayList<java.util.Map.Entry<String, Integer>> L = new ArrayList<java.util.Map.Entry<String, Integer>>(m.entrySet());
        java.util.Collections.sort(L, new java.util.Comparator<java.util.Map.Entry<String, Integer>>() { public int compare(java.util.Map.Entry<String, Integer> a, java.util.Map.Entry<String, Integer> b) { return b.getValue() - a.getValue(); } });
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < Math.min(16, L.size()); i++) { if (sb.length() > 0) sb.append(','); sb.append(L.get(i).getKey()).append('|').append(L.get(i).getValue()); }
        java.util.Set<String> names = new java.util.HashSet<String>(java.util.Arrays.asList(p.getString("flWifiPlaces", "").split("\n")));
        names.add(id); names.remove("");
        p.edit().putString("flWifi_" + id, sb.toString()).putString("flWifiPlaces", android.text.TextUtils.join("\n", names)).apply();
    }

    static java.util.List<String> scan(Context c) {
        ArrayList<String> out = new ArrayList<String>();
        try {
            android.net.wifi.WifiManager w = (android.net.wifi.WifiManager) c.getApplicationContext().getSystemService(Context.WIFI_SERVICE);
            java.util.List<android.net.wifi.ScanResult> r = w.getScanResults();   // the system's last scan; no new scan asked for
            if (r != null) for (android.net.wifi.ScanResult s : r) if (s.BSSID != null && s.level > -85) out.add(s.BSSID);
        } catch (Throwable ignored) { }
        return out;
    }

    static volatile String wifiAt; static volatile long wifiAtT;

    /** a place id's name: home, work, or the learnt place's name */
    static String name(Context c, String id) {
        if (id == null || !id.startsWith("p")) return id;
        java.util.ArrayList<Habits.Place> L = Habits.places(c);
        if (L != null) for (Habits.Place pl : L) if (Habits.id(pl).equals(id)) return pl.name;
        return null;
    }

    /** the learnt place whose access points best match what is seen now (Jaccard over the strongest 16, 0.3 or more) */
    static String wifiPlace(Context c) {
        if (System.currentTimeMillis() - wifiAtT < 60000L) return wifiAt;
        wifiAtT = System.currentTimeMillis();
        java.util.Set<String> now = new java.util.HashSet<String>(scan(c));
        String best = null; float bs = 0.3f;
        if (!now.isEmpty()) for (String id : sp(c).getString("flWifiPlaces", "").split("\n")) {
            if (id.isEmpty()) continue;
            java.util.Set<String> k = Places.counts(sp(c).getString("flWifi_" + id, "").replace(",", "\n")).keySet();
            if (k.isEmpty()) continue;
            int inter = 0; for (String b : k) if (now.contains(b)) inter++;
            float j = inter / (float) (k.size() + now.size() - inter);
            if (j > bs) { bs = j; best = id; }
        }
        wifiAt = best;
        return best;
    }

    // ================================================================ taps saved
    static void saved(Context c, int taps) {
        SharedPreferences p = sp(c);
        int wk = (int) (Moments.weekStart() / 86400000L);
        int n = p.getInt("flSavedWk", -1) == wk ? p.getInt("flSaved", 0) : 0;
        p.edit().putInt("flSavedWk", wk).putInt("flSaved", n + taps).apply();
    }

    static int savedThisWeek(Context c) {
        SharedPreferences p = sp(c);
        return p.getInt("flSavedWk", -1) == (int) (Moments.weekStart() / 86400000L) ? p.getInt("flSaved", 0) : 0;
    }
}
