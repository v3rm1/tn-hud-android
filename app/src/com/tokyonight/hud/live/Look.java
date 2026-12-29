package com.tokyonight.hud.live;

import android.content.Context;
import android.graphics.Paint;

import java.util.List;

/**
 * What the look is worked out from, all within Tokyo Night's colours on black:
 *
 *   own       the ring's and the thread's colours from your own days (pref lkHues): each quarter of an hour takes the colours of where you
 *             usually are then, asleep, up at home, at work, out, home in the evening, mixed as your days mix them
 *   life      a trip, days off and weeks at home shift these colours and the accent a little (Lives)
 *   gain      how strong everything on the home is (lkGain): the room's light, and at night how long you usually look
 *   load      the fuller the rest of the day, the less colour (lkCalm): on a full one only the next thing keeps its own
 *   weight    the clock is light by day and heavier in the dark, when thin strokes are hard to read
 *   pace      how often the light runs down the thread: seldom late in the evening, more often before you leave
 *   grain     the part of the ring that is over as fine strokes, as many as there was going on (dlGrain)
 *   soft      how blurred a guess is: a sure one is crisp
 *
 * All but the last part is pure (LookTest).
 */
final class Look {
    private Look() { }
    static final int SLOTS = 96; private static final long M = 60000L, D = 86400000L;
    static final int SLEEP = 0xFF3D59A1, MORNING = 0xFFE0AF68, HOME = 0xFF73DACA, WORK = 0xFF7AA2F7, OUT = 0xFFFF9E64, EVENING = 0xFFBB9AF7, ELSE = 0xFFF7768E;
    static final int[] LIFE = {0, 0xFF73DACA, 0xFFFF9E64, 0xFF9ECE6A};

    /** the colour of a place at a minute of the day; bed, wake: minutes of the day, bed -1 when not known */
    static int kind(String place, int minute, int bed, int wake) {
        if (place.equals("home")) {
            boolean night = bed < 0 ? minute < 360 || minute >= 1410 : bed > wake ? minute >= bed || minute < wake : minute >= bed && minute < wake;
            return night ? SLEEP : minute < 720 ? MORNING : minute < 1020 ? HOME : EVENING;
        }
        return place.equals("work") ? WORK : place.equals("out") ? OUT : ELSE;
    }

    /** a colour for each quarter of a day of this sort, or null while fewer than five such days are known */
    static int[] own(List<Ahead.Stay> stays, boolean weekend, int bed, int wake, long now) {
        double[][] n = new double[SLOTS][7]; int[] all = {SLEEP, MORNING, HOME, WORK, OUT, EVENING, ELSE}; java.util.HashSet<Long> days = new java.util.HashSet<Long>();
        for (Ahead.Stay s : stays) {
            if (s.end < now - 42 * D || s.weight <= 0) continue;
            for (long t = Math.max(s.at, now - 42 * D); t < s.end; t += 15 * M) {
                if (Usual.weekend(t) != weekend) continue;
                int m = Usual.minute(t), c = kind(s.place, m, bed, wake);
                for (int k = 0; k < all.length; k++) if (all[k] == c) n[m / 15][k] += s.weight;
                days.add(Spend.dayStart(t));
            }
        }
        if (days.size() < 5) return null;
        int[] r = new int[SLOTS];
        for (int q = 0; q < SLOTS; q++) {
            double[] v = new double[7]; double sum = 0;
            for (int d = -3; d <= 3; d++) { double w = 4 - Math.abs(d), a = 0; double[] x = n[(q + d + SLOTS) % SLOTS]; for (double z : x) a += z; if (a > 0) for (int k = 0; k < 7; k++) v[k] += w * x[k] / a; }
            for (int k = 0; k < 7; k++) { v[k] = v[k] * v[k]; sum += v[k]; }                    // the usual place leads, a rare one hardly shows
            if (sum == 0) { r[q] = 0; continue; }
            double cr = 0, cg = 0, cb = 0;
            for (int k = 0; k < 7; k++) { cr += v[k] / sum * (all[k] >> 16 & 255); cg += v[k] / sum * (all[k] >> 8 & 255); cb += v[k] / sum * (all[k] & 255); }
            r[q] = 0xFF000000 | (int) Math.round(cr) << 16 | (int) Math.round(cg) << 8 | (int) Math.round(cb);
        }
        for (int q = 0; q < SLOTS; q++) if (r[q] == 0) return null;                                 // a part of the day nothing is known of: the usual colours
        return r;
    }
    /** between two quarters */
    static int at(int[] own, float hour) { float q = hour * 4 - 0.5f; int i = (int) Math.floor(q); return SkyTint.blend(own[(i + SLOTS) % SLOTS], own[(i + 1) % SLOTS], q - i); }

    /** how strong the home is drawn: 1 as it is made, below in the dark, above in the sun. lux below 0: not known; look: how long you usually look then, in seconds, 0: not known */
    static float gain(float lux, float look) {
        if (lux < 0) return 1;
        double l = Math.log10(Math.max(1, lux)); float g = (float) (l < 0.5 ? 0.76 : l < 2 ? 0.76 + (l - 0.5) / 1.5 * 0.24 : l < 3 ? 1 : 1 + Math.min(1, l - 3) * 0.35);
        if (g < 0.97f && look > 0) g += look < 15 ? 0.06f : look > 90 ? -0.06f : 0;                 // a short look has to be read at once, a long one rests the eyes
        return Math.max(0.68f, Math.min(1.35f, g));
    }

    /** how full what is left of the day is, 0 free to 1 full */
    static float load(int things) { return Math.max(0, Math.min(1, (things - 2) / 7f)); }
    /** a colour as calm as the day is full */
    static int calm(int col, float load) { return SkyTint.blend(col, Metro.SUB, 0.85f * load); }

    /** the clock's weight at a height of the sun, 0 day to 1 night (Metro.street) */
    static int weight(float night) { return Math.round((300 + 120 * Math.max(0, Math.min(1, night))) / 20f) * 20; }

    /** rounds of the light, 1 as usual. toBed: minutes until your bedtime, -1 not known; leaving: you are about to */
    static float pace(int toBed, boolean leaving) { return leaving ? 1.6f : toBed >= 0 && toBed <= 120 ? 0.5f + 0.5f * toBed / 120f : 1; }

    /** how far the letters of a guess are blurred, in dp */
    static float soft(float share) { return Math.max(0, Math.min(1, (0.9f - share) / 0.6f)) * 1.1f; }

    /** strokes for a stretch of the ring that is over: {degrees from its start, how long 0..1}, close and long where much was going on, wide and short where little */
    static float[][] grain(float[] busy, float until) {
        java.util.ArrayList<float[]> R = new java.util.ArrayList<float[]>(); int n = busy.length; float[] v = busy.clone(); float most = 0.001f;
        for (int k = 0; k < 3; k++) { float[] u = new float[n]; for (int q = 0; q < n; q++) u[q] = v[q] / 2 + (v[Math.max(0, q - 1)] + v[Math.min(n - 1, q + 1)]) / 4; v = u; }        // one quarter runs into the next
        for (float x : v) most = Math.max(most, x);
        for (int q = 0; q < n; q++) {
            float b = (float) Math.sqrt(v[q] / most); int m = 2 + Math.round(3 * b);
            for (int i = 0; i < m; i++) { float a = (q + (i + 0.5f) / m) * 360f / n; if (a < until) R.add(new float[]{a, 0.15f + 0.85f * b}); }
        }
        return R.toArray(new float[0][]);
    }

    // ---------------------------------------------------------------- on the phone

    static volatile int[] spent;                                  // from seven in the evening: what each quarter of today went to (Answers)
    static volatile boolean fine = true, calms = true;             // read once a minute, not in each frame
    static volatile int[] own; static volatile int life; static volatile float night, calm; static volatile float[] busy; static volatile long busyDay;
    private static float lux = -1; private static float shown = 1; private static android.hardware.SensorEventListener eye;

    static boolean pref(Context c, String k) { return Prefs.of(c).getBoolean(k, true); }

    /** from Forecast.build: the colours of a day like today */
    static void learn(Context c, Forecast.Model m, long now) {
        int[] s = Learn.sleep(c, now);
        own = pref(c, "lkHues") ? own(m.stays, Usual.weekend(now), s == null ? -1 : s[0] % 1440, s == null ? -1 : s[1] % 1440, now) : null;
        int b = m.life == null ? 0 : Lives.best(m.life);
        life = pref(c, "lkHues") && m.life != null && m.days >= 8 && m.life[b] >= 0.6 ? b : 0;
    }
    /** from Forecast.refresh: what went on today by the quarter: apps opened, events, walks */
    static void day(List<Long> opens, List<long[]> events, List<long[]> walks, long now) {
        long a = Spend.dayStart(now); float[] v = new float[SLOTS];
        for (long t : opens) if (t >= a && t < now) v[(int) Math.min(SLOTS - 1, (t - a) / (15 * M))]++;
        for (List<long[]> L : java.util.Arrays.asList(events, walks)) for (long[] e : L) for (long t = Math.max(a, e[0]); t < Math.min(now, e[1]); t += 15 * M) v[(int) Math.min(SLOTS - 1, (t - a) / (15 * M))] += 3;
        busy = v; busyDay = a;
    }

    /** each minute, and as the home comes back */
    static void tick(Context c) {
        long now = System.currentTimeMillis(); int[] s = Learn.sleep(c, now); night = Metro.street();
        int to = s == null ? -1 : ((s[0] % 1440 - Usual.minute(now)) % 1440 + 1440) % 1440;
        photos(c, now);
        Film.tick(c);
        DayThread.pace = pace(to, Forecast.leaving()); DayThread.shine = Taste.light(c);
        fine = pref(c, "dlGrain"); calms = pref(c, "lkCalm");
    }

    static volatile int[] photo; private static long photoDay;
    /** in the evening the main colours of today's photos, by hue the palette's, tint the ring and the thread (lkPhoto) */
    private static void photos(final Context c, long now) {
        final long day = Spend.dayStart(now);
        if (!pref(c, "lkPhoto") || Usual.minute(now) < 17 * 60) { photo = null; return; }
        if (photoDay / 3600000L == now / 3600000L) return;                                      // once an hour: more may have come
        photoDay = now;
        Bg.run(new Runnable() { public void run() {
            java.util.ArrayList<Trace.Bit> L = Trace.read(c, Trace.PHOTO, day, System.currentTimeMillis()); int n = Math.min(12, L.size()), k = 0; int[] px = new int[n * 32 * 32];
            for (int i = 0; i < n; i++) {
                android.graphics.Bitmap b = Chronicle.thumb(c, L.get(L.size() - 1 - i * L.size() / n).id, 96); if (b == null) continue;
                android.graphics.Bitmap s = android.graphics.Bitmap.createScaledBitmap(b, 32, 32, true); if (s.getConfig() == android.graphics.Bitmap.Config.HARDWARE) s = s.copy(android.graphics.Bitmap.Config.ARGB_8888, false);
                s.getPixels(px, k, 32, 0, 0, 32, 32); k += 1024;
            }
            int[] m = Works.main(java.util.Arrays.copyOf(px, k), 4); photo = m.length == 0 ? null : m;
        } });
    }

    private static android.graphics.Typeface clock; private static int clockOf;
    /** the clock's letters now */
    static android.graphics.Typeface clock(Context c) {
        if (android.os.Build.VERSION.SDK_INT < 28) return MetroShade.light;
        int w = weight(night);
        if (clock == null || w != clockOf) { clock = android.graphics.Typeface.create(android.graphics.Typeface.create("sans-serif", android.graphics.Typeface.NORMAL), w, false); clockOf = w; }
        return clock;
    }

    /** the eye is open while the home is in front */
    static void watch(final HudLauncher l, boolean on) {
        android.hardware.SensorManager sm = (android.hardware.SensorManager) l.getSystemService(Context.SENSOR_SERVICE);
        if (sm == null) return;
        if (eye != null) { sm.unregisterListener(eye); eye = null; }
        if (!on || !pref(l, "lkGain")) { if (on) strength(l, 1); return; }
        android.hardware.Sensor s = sm.getDefaultSensor(android.hardware.Sensor.TYPE_LIGHT);
        if (s == null) return;
        eye = new android.hardware.SensorEventListener() {
            public void onSensorChanged(android.hardware.SensorEvent e) { lux = lux < 0 ? e.values[0] : lux + (e.values[0] - lux) * 0.3f; strength(l, gain(lux, Prefs.of(l).getFloat("lkLen" + Usual.minute(System.currentTimeMillis()) / 240, 0)) * Taste.gain(l)); }
            public void onAccuracyChanged(android.hardware.Sensor a, int b) { }
        };
        sm.registerListener(eye, s, android.hardware.SensorManager.SENSOR_DELAY_NORMAL);
    }
    /** every colour of the home times so much; black stays black, and at 1 nothing is laid over it */
    private static void strength(HudLauncher l, float g) {
        android.view.View v = l.start == null ? null : l.start.homeBox;
        if (v == null || Math.abs(g - shown) < 0.03f && !(Math.abs(g - 1) < 0.03f && shown != 1)) return;
        shown = Math.abs(g - 1) < 0.03f ? 1 : g;
        l.start.view.setForeground(shown < 1 ? new android.graphics.drawable.ColorDrawable(Math.round(255 * (1 - shown)) << 24) : null);            // on black, so much black over it is the same as each colour times so much, and needs no layer
        if (shown <= 1) { v.setLayerType(android.view.View.LAYER_TYPE_NONE, null); return; }                  // only above 1, in the sun, does it take one: a full-screen buffer, and everything drawn twice
        Paint p = new Paint(); p.setColorFilter(new android.graphics.ColorMatrixColorFilter(new float[]{g, 0, 0, 0, 0, 0, g, 0, 0, 0, 0, 0, g, 0, 0, 0, 0, 0, 1, 0}));
        v.setLayerType(android.view.View.LAYER_TYPE_HARDWARE, p);
    }
    /** a visit is over: how long you look at this time of day */
    static void looked(Context c, long at, long end) {
        if (at <= 0 || end <= at) return;
        String k = "lkLen" + Usual.minute(at) / 240; float was = Prefs.of(c).getFloat(k, 0), s = Math.min(600, (end - at) / 1000f);
        Prefs.of(c).edit().putFloat(k, was == 0 ? s : was * 0.9f + s * 0.1f).apply();
    }
}
