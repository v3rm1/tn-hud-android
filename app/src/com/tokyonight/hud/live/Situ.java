package com.tokyonight.hud.live;

import android.content.SharedPreferences;

import java.util.Calendar;
import java.util.Locale;

/**
 * Situational lock screen (pref lkSitu, on by default): what the phone is doing decides what the lock screen is.
 *   NAVIGATING  a turn-by-turn notification is up (Google Maps, Waze, OsmAnd, Organic Maps): the whole screen is the
 *               next turn, a huge arrow with the distance and the street; tap opens the navigation
 *   DRIVING     a car's Bluetooth is connected: the track and the next event, notifications as one line, no message text
 *   TIMER       a timer is running (Samsung or Google Clock's notification, or one TN-HUD started): one huge countdown
 *   TRANSIT     standing (not walking) within 120 m of a stop, away from home: the stop's next departures in real time
 *               (Entur, Norway)
 *   MOVING      walking briskly or running (step cadence from the step counter): time, steps and cadence in the status line
 *   LISTENING   headphones are on (Bluetooth or wired) and something is playing: the status line leads with the track
 *               and the headphones' battery (the media keys sit under the clock)
 *   MEETING     a timed calendar event is on now: its title and the time left, as a countdown
 *   AMBIENT     on home Wi-Fi late (lkAmbFrom..lkAmbTo, 21 to 7): a dim muted slate, the status line names the one notification
 *               that matters (a message or a high-importance one)
 * Only NAVIGATING, TIMER and TRANSIT take the whole lock screen; the others lead the status line above your tiles.
 *   NIGHT       elsewhere between lkNightFrom and lkNightTo (23 to 6): the lock screen turns dim red
 *   NORMAL      otherwise
 * The first that applies wins. Nothing changes the ringer or Do Not Disturb by itself.
 */
final class Situ {
    static final int NORMAL = 0, NAVIGATING = 1, DRIVING = 2, MEETING = 3, NIGHT = 4, LISTENING = 5, AMBIENT = 6, TIMER = 7, TRANSIT = 8, MOVING = 9;
    static final String[] NAME = {"", "NAVIGATING", "DRIVING", "IN A MEETING", "NIGHT", "LISTENING", "AMBIENT", "TIMER", "TRANSIT", "MOVING"};
    static final String[] CLOCK_PKGS = {"com.sec.android.app.clockpackage", "com.google.android.deskclock", "com.android.deskclock"};
    static final String[] NAV_PKGS = {"com.google.android.apps.maps", "com.waze", "net.osmand", "net.osmand.plus", "app.organicmaps", "com.here.app.maps"};

    static boolean on(SharedPreferences p) { return p == null || p.getBoolean("lkSitu", true); }

    /**
     * The context the phone shows: the raw reading (below) held steady. A context is entered after it has held for a few seconds
     * and left after it has been gone a few seconds (walking pauses at a crossing, the earbuds drop for a moment, the stop's
     * departures reload), so the lock screen and the home do not flicker between two faces. Navigation and a running timer are
     * the exception: they come and go at once, as their own notifications do. Pure: Hold (SituTest).
     */
    static final class Hold {
        int shown = NORMAL, cand = NORMAL; long since, candSince;

        static boolean instant(int m) { return m == NAVIGATING || m == TIMER; }

        /** seconds a reading must hold before it is entered */
        static long enter(int m) { return instant(m) ? 0 : m == MOVING || m == TRANSIT ? 6000 : m == DRIVING || m == LISTENING ? 5000 : m == MEETING ? 2000 : 0; }

        /** seconds it must be gone before it is left */
        static long exit(int m) { return instant(m) ? 0 : m == MOVING ? 15000 : m == TRANSIT ? 20000 : m == DRIVING ? 10000 : m == LISTENING ? 8000 : 0; }

        /** feed the raw reading; returns the context to show */
        int step(int raw, long now) {
            if (raw == shown) { cand = raw; candSince = now; return shown; }
            if (raw != cand) { cand = raw; candSince = now; }
            long need = Math.max(enter(raw), exit(shown));
            if (now - candSince >= need) { shown = raw; since = now; }
            return shown;
        }
    }

    private static final Hold HOLD = new Hold();
    static volatile int morphFrom = NORMAL; static volatile long morphAt;

    /** 0 to 1 over 400 ms from the moment the context changed: the lock screen's morph; 1 when settled */
    static float morph(long uptime) { long t = uptime - morphAt; return morphAt == 0 || t >= 400 ? 1f : Math.max(0f, t / 400f); }

    static int mode(SharedPreferences p, HudRenderer.Data d, long now) {
        int raw = raw(p, d, now);
        synchronized (HOLD) {
            int before = HOLD.shown;
            int m = HOLD.step(raw, now);
            if (m != before) { morphFrom = before; morphAt = android.os.SystemClock.uptimeMillis(); }
            return m;
        }
    }

    static int raw(SharedPreferences p, HudRenderer.Data d, long now) {
        if (!on(p)) return NORMAL;
        if (nav() >= 0) return NAVIGATING;
        if (p == null || p.getBoolean("lkSituCar", true)) for (Devices.D dv : Devices.connected()) if (dv.kind == Devices.K_CAR) return DRIVING;
        if ((p == null || p.getBoolean("lkSituTimer", true)) && timerEnd() > now) return TIMER;
        int cad = cadence();
        if ((p == null || p.getBoolean("lkSituTransit", true)) && cad < 60 && atStop()) return TRANSIT;
        if ((p == null || p.getBoolean("lkSituMove", true)) && moving()) return MOVING;
        if ((p == null || p.getBoolean("lkSituListen", true)) && Link.mediaActive() && headphones()) return LISTENING;
        if (meeting(d, now) >= 0) return MEETING;
        if ((p == null || p.getBoolean("lkSituAmbient", true)) && atHome() && between(now, p == null ? 21 : p.getInt("lkAmbFrom", 21), p == null ? 7 : p.getInt("lkAmbTo", 7))) return AMBIENT;
        if (night(p, now)) return NIGHT;
        return NORMAL;
    }

    /** the notification index of a navigation app's ongoing guidance, or -1 */
    static int nav() {
        String[] pk = Link.nPkg;
        for (int i = 0; i < pk.length; i++) for (String n : NAV_PKGS) if (n.equals(pk[i]) && i < Link.nTitle.length && Link.nTitle[i] != null && !Link.nTitle[i].isEmpty()) return i;
        return -1;
    }

    /** the calendar slot (0 or 1) of a timed event happening now, or -1 */
    static int meeting(HudRenderer.Data d, long now) {
        if (d == null) return -1;
        for (int i = 0; i < Math.min(2, d.calN); i++)
            if (!d.calAll[i] && d.calB[i] <= now && now < d.calE[i]) return i;
        return -1;
    }

    static boolean night(SharedPreferences p, long now) {
        if (p != null && !p.getBoolean("lkSituNight", true)) return false;
        return between(now, p == null ? 23 : p.getInt("lkNightFrom", 23), p == null ? 6 : p.getInt("lkNightTo", 6));
    }

    static boolean between(long now, int from, int to) {
        Calendar k = Calendar.getInstance(); k.setTimeInMillis(now);
        int hr = k.get(Calendar.HOUR_OF_DAY);
        return from > to ? (hr >= from || hr < to) : (hr >= from && hr < to);
    }

    /** standing at a stop: a fresh precise fix more than 200 m from home and work, a stop within 120 m with departures */
    static boolean atStop() {
        android.content.Context c = Devices.app;
        if (c == null) return false;
        android.location.Location f = Places.fresh(c);
        return f != null && Places.away(c, f) && Transit.near(f.getLatitude(), f.getLongitude()) && Transit.stopM <= 120 && !Transit.deps.isEmpty();
    }

    /** on the Wi-Fi the carry check knows as home */
    static boolean atHome() {
        android.content.Context c = Devices.app;
        if (c == null) return false;
        String h = Devices.home(c), w = Devices.wifiNow;
        return h != null && h.equals(w);
    }

    /** Bluetooth earbuds or headphones connected, or a wired headset */
    static boolean headphones() {
        for (Devices.D dv : Devices.connected()) if (Devices.ears(dv)) return true;
        try {
            android.media.AudioManager am = (android.media.AudioManager) Devices.app.getSystemService(android.content.Context.AUDIO_SERVICE);
            return am != null && am.isWiredHeadsetOn();
        } catch (Throwable e) { return false; }
    }

    // ---- the next turn, read from the navigation notification's words
    static final int T_STRAIGHT = 0, T_LEFT = 1, T_RIGHT = 2, T_SLIGHT_L = 3, T_SLIGHT_R = 4, T_SHARP_L = 5, T_SHARP_R = 6, T_UTURN = 7, T_ROUND = 8, T_ARRIVE = 9;

    static int turn(String s) {
        String t = s == null ? "" : s.toLowerCase(Locale.ROOT);
        if (t.contains("u-turn") || t.contains("make a u")) return T_UTURN;
        if (t.contains("roundabout") || t.contains("rotary") || t.contains("traffic circle")) return T_ROUND;
        if (t.contains("arrive") || t.contains("destination") || t.contains("you have arrived")) return T_ARRIVE;
        boolean l = t.contains("left"), r = t.contains("right");
        if (t.contains("sharp")) return l ? T_SHARP_L : r ? T_SHARP_R : T_STRAIGHT;
        if (t.contains("slight") || t.contains("keep") || t.contains("bear") || t.contains("fork")) return l ? T_SLIGHT_L : r ? T_SLIGHT_R : T_STRAIGHT;
        if (l && !r) return T_LEFT;
        if (r && !l) return T_RIGHT;
        return T_STRAIGHT;
    }

    /** "250 m" / "1.2 km" / "0.3 mi" in the text, or "" */
    static String distance(String s) {
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("(\\d+(?:[.,]\\d+)?)\\s?(km|m|mi|ft|yd)\\b").matcher(s == null ? "" : s);
        return m.find() ? m.group(1) + " " + m.group(2) : "";
    }

    // ---- timers: the clock app's countdown notification (its "when" is the moment it rings)
    static int timerNote = -1;                                    // the notification behind the countdown, or -1

    /** when the clock app's running timer rings (from its notification), or 0 */
    static long timerEnd() {
        long now = System.currentTimeMillis();
        timerNote = -1;
        for (int i = 0; i < Link.nPkg.length && i < Link.nWhen.length; i++)
            for (String c : CLOCK_PKGS) if (c.equals(Link.nPkg[i]) && Link.nWhen[i] > now + 1000 && Link.nWhen[i] - now < 24 * 3600000L) { timerNote = i; return Link.nWhen[i]; }
        return 0;
    }

    // ---- steps: the step counter's events (batched by the sensor while the screen is off, flushed on wake) give the
    //      cadence at once when the phone is looked at mid-walk
    static final long[] stT = new long[256]; static final int[] stN = new int[256];
    static int stHead, stLen;
    static long moveSince, moveSteps0; static int lastCount = -1;

    static final android.hardware.SensorEventListener steps = new android.hardware.SensorEventListener() {
        public void onSensorChanged(android.hardware.SensorEvent e) {
            synchronized (stT) {
                long t = e.timestamp / 1000000L;                      // elapsed realtime, ms
                int n = (int) e.values[0];
                stT[stHead] = t; stN[stHead] = n; stHead = (stHead + 1) % stT.length; stLen = Math.min(stT.length, stLen + 1);
                lastCount = n;
            }
        }
        public void onAccuracyChanged(android.hardware.Sensor s, int a) { }
    };

    static void watchSteps(android.content.Context c, boolean on) {
        android.hardware.SensorManager sm = (android.hardware.SensorManager) c.getSystemService(android.content.Context.SENSOR_SERVICE);
        if (sm == null) return;
        android.hardware.Sensor st = sm.getDefaultSensor(19 /* TYPE_STEP_COUNTER */);
        if (st == null || c.checkSelfPermission("android.permission.ACTIVITY_RECOGNITION") != 0) return;
        if (on) sm.registerListener(steps, st, android.hardware.SensorManager.SENSOR_DELAY_NORMAL, 10000000);   // batched up to 10 s
        else sm.unregisterListener(steps);
    }

    static void flushSteps(android.content.Context c) {
        try { android.hardware.SensorManager sm = (android.hardware.SensorManager) c.getSystemService(android.content.Context.SENSOR_SERVICE); if (steps != null) sm.flush(steps); } catch (Throwable ignored) { }
    }

    /** steps per minute over the last 30 s (0 without data) */
    static int cadence() {
        long now = android.os.SystemClock.elapsedRealtime();
        synchronized (stT) {
            if (stLen < 2) return 0;
            int last = (stHead - 1 + stT.length) % stT.length;
            if (now - stT[last] > 20000) return 0;               // no steps lately: standing still
            int n1 = stN[last]; long t1 = stT[last];
            for (int k = 1; k < stLen; k++) {
                int i = (last - k + stT.length) % stT.length;
                if (t1 - stT[i] >= 30000 || k == stLen - 1) { long dt = Math.max(1, t1 - stT[i]); return dt < 10000 ? 0 : (int) ((n1 - stN[i]) * 60000L / dt); }
            }
        }
        return 0;
    }

    /** walking briskly (95+ steps a minute) or running; the session starts with the first such minute */
    static boolean moving() {
        int c = cadence();
        long now = android.os.SystemClock.elapsedRealtime();
        if (c >= 95) { if (moveSince == 0) { moveSince = now; moveSteps0 = lastCount; } return true; }
        if (moveSince > 0 && now - moveSince > 0 && c < 40) moveSince = 0;
        return false;
    }

    /** the next turn as a thick arrow centred on (cx, cy), s px across; lock screen and start share it */
    static void arrow(android.graphics.Canvas c, android.graphics.Paint p, int kind, float cx, float cy, float s, int col) {
        p.setStyle(android.graphics.Paint.Style.STROKE); p.setStrokeWidth(s * 0.09f); p.setStrokeCap(android.graphics.Paint.Cap.ROUND); p.setStrokeJoin(android.graphics.Paint.Join.ROUND); p.setColor(col);
        float g = s / 2, hd = s * 0.2f;
        android.graphics.Path a = new android.graphics.Path();
        float ex, ey, ang;                                         // where the head sits and which way it points (degrees, 0 = up)
        switch (kind) {
            case Situ.T_LEFT: case Situ.T_RIGHT: case Situ.T_SHARP_L: case Situ.T_SHARP_R: case Situ.T_SLIGHT_L: case Situ.T_SLIGHT_R: {
                float side = kind == Situ.T_LEFT || kind == Situ.T_SHARP_L || kind == Situ.T_SLIGHT_L ? -1 : 1;
                float turnA = kind == Situ.T_SLIGHT_L || kind == Situ.T_SLIGHT_R ? 45 : kind == Situ.T_SHARP_L || kind == Situ.T_SHARP_R ? 135 : 90;
                a.moveTo((cx), (cy + g)); a.lineTo((cx), (cy));
                double r = Math.toRadians(turnA);
                ex = cx + side * (float) Math.sin(r) * g * 0.85f; ey = cy - (float) Math.cos(r) * g * 0.85f;
                a.lineTo((ex), (ey)); ang = side * turnA;
                break;
            }
            case Situ.T_UTURN:
                a.moveTo((cx + g * 0.35f), (cy + g)); a.lineTo((cx + g * 0.35f), (cy - g * 0.2f));
                a.quadTo((cx + g * 0.35f), (cy - g * 0.75f), (cx), (cy - g * 0.75f)); a.quadTo((cx - g * 0.35f), (cy - g * 0.75f), (cx - g * 0.35f), (cy - g * 0.2f));
                a.lineTo((cx - g * 0.35f), (cy + g * 0.3f)); ex = cx - g * 0.35f; ey = cy + g * 0.3f; ang = 180;
                break;
            case Situ.T_ROUND:
                c.drawCircle((cx), (cy - g * 0.1f), (g * 0.38f), p);
                a.moveTo((cx), (cy + g)); a.lineTo((cx), (cy + g * 0.28f));
                a.moveTo((cx + g * 0.27f), (cy - g * 0.37f)); a.lineTo((cx + g * 0.7f), (cy - g * 0.8f)); ex = cx + g * 0.7f; ey = cy - g * 0.8f; ang = 45;
                break;
            case Situ.T_ARRIVE:
                c.drawCircle((cx), (cy - g * 0.25f), (g * 0.32f), p);
                a.moveTo((cx), (cy + g * 0.07f)); a.lineTo((cx), (cy + g)); c.drawPath(a, p);
                p.setStrokeCap(android.graphics.Paint.Cap.BUTT); p.setStyle(android.graphics.Paint.Style.FILL);
                return;
            default:
                a.moveTo((cx), (cy + g)); a.lineTo((cx), (cy - g * 0.85f)); ex = cx; ey = cy - g * 0.85f; ang = 0;
        }
        c.drawPath(a, p);
        double ar = Math.toRadians(ang);                           // the head: two strokes back from the tip
        for (int sgn = -1; sgn <= 1; sgn += 2) {
            double b = ar + Math.PI + sgn * Math.toRadians(35);
            c.drawLine((ex), (ey), (ex + (float) Math.sin(b) * hd), (ey - (float) Math.cos(b) * hd), p);
        }
        p.setStrokeCap(android.graphics.Paint.Cap.BUTT); p.setStyle(android.graphics.Paint.Style.FILL);
    }

    /** "32 MIN LEFT" / "1 H 05 LEFT" */
    static String left(long ms) {
        long m = Math.max(0, (ms + 59999) / 60000);
        return m < 60 ? m + " MIN LEFT" : (m / 60) + " H " + String.format(Locale.US, "%02d", m % 60) + " LEFT";
    }
}
