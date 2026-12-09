package com.tokyonight.hud.live;

import android.app.ActivityManager;
import android.location.Address;
import android.location.Geocoder;
import android.location.Location;
import android.location.LocationListener;
import android.location.LocationManager;
import android.media.audiofx.Visualizer;
import android.media.session.MediaSessionManager;
import java.util.List;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.telephony.TelephonyManager;
import android.text.format.DateFormat;
import java.lang.reflect.Method;
import java.net.URL;
import org.json.JSONObject;
import android.app.AlarmManager;
import android.app.NotificationManager;
import android.media.AudioManager;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.TrafficStats;
import android.os.PowerManager;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.BatteryManager;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.os.StatFs;
import android.os.SystemClock;
import java.util.Calendar;
import java.util.Locale;

/**
 * Everything TN-HUD knows about the phone and the sky, gathered in one place: battery, power, memory, storage, network,
 * Bluetooth, steps, unlocks, calendar, media, sensors, location and weather, space weather, orbits and astronomy.
 * Split out of the live wallpaper so the data no longer depends on a wallpaper being drawn: whoever shows the data
 * (the Metro start screen and sys sheet, the lock screen drawn by the wallpaper, the screen saver) acquires the
 * sampler while it's on screen and releases it after; with nobody watching, it stops (receivers, sensors, location).
 * Listeners hear about new data; HudBus.data is this sampler's Data.
 */
final class HudSampler {
    private static HudSampler shared;

    /** the app-wide sampler (preview engines make their own) */
    static synchronized HudSampler get(Context c) {
        if (shared == null) { shared = new HudSampler(c.getApplicationContext(), false); HudBus.data = shared.d; }
        return shared;
    }

    final Context ctx;
    final boolean preview;
    final Handler h = new Handler(Looper.getMainLooper());
    int mode = HudRenderer.STATIC;            // what the wallpaper engine is drawing (lock screen or not); set by it
    boolean visible, registered;              // visible: someone is showing the data
    final java.util.HashSet<String> users = new java.util.HashSet<String>();
    final java.util.ArrayList<Runnable> listeners = new java.util.ArrayList<Runnable>();

    HudSampler(Context ctx, boolean preview) { this.ctx = ctx; this.preview = preview; }

    /** the wallpaper engine, when it draws the HUD: drawing-only settings and its tab switching */
    interface Host {
        void drawPrefs(SharedPreferences sp, float[] textScales);
        void autoView();
        boolean launcherMode();
    }
    Host host;

    static final boolean[][] DEF_MODS = {
        {true, true, true, true, true, false, false, false, false, false, false}, {true, true, true, false, false, false, true, false, false, true, false},
        {true, true, false, true, true, false, false, false, false, false, false}, {true, true, false, false, false, true, false, false, true, false, false}};

    Intent app(String pkg) {
        try { return pkg == null ? null : ctx.getPackageManager().getLaunchIntentForPackage(pkg); } catch (Throwable t) { return null; }
    }

    /** start sampling for tag (idempotent); the first user starts everything */
    void acquire(String tag) {
        boolean first = users.isEmpty();
        users.add(tag);
        visible = true;
        if (first) start();
        else { h.removeCallbacks(pulse); h.post(pulse); }
    }

    /** stop sampling for tag; the last one stops everything */
    void release(String tag) {
        if (!users.remove(tag) || !users.isEmpty()) return;
        visible = false;
        stop();
    }

    boolean has(String tag) { return users.contains(tag); }

    void listen(Runnable r, boolean on) { if (on) { if (!listeners.contains(r)) listeners.add(r); } else listeners.remove(r); }

    /** new data: tell whoever shows it */
    void changed() { for (Runnable r : new java.util.ArrayList<Runnable>(listeners)) r.run(); }

    /** the sampler's own beat while nobody draws at a higher rate: every second with the sys sheet open, else every 5 s */
    final Runnable pulse = new Runnable() { public void run() {
        if (!visible) return;
        // the system's state (memory, network, ringer, DND, carrier: a dozen binder calls) is read on the sampler's own
        // thread, then sampled and shown on the main one; read here it held the main thread for a moment every 5 s,
        // landing on frames of a swipe (2.8 % of the main thread on 339)
        work().post(new Runnable() { public void run() {
            refresh();
            h.post(new Runnable() { public void run() { if (!visible) return; sample(); changed(); } });
        } });
        h.postDelayed(this, HudBus.fastSample || users.contains("wallpaper") ? 1000 : 5000);
    } };

    static android.os.Handler work;
    static synchronized android.os.Handler work() {
        if (work == null) {
            android.os.HandlerThread t = new android.os.HandlerThread("tnhud-sample", android.os.Process.THREAD_PRIORITY_BACKGROUND);
            t.start();
            work = new android.os.Handler(t.getLooper());
        }
        return work;
    }

    void start() {
        if (!preview) Alerts.ensureJob(ctx);
        Link.listen(linkL, true);
        if (Link.installed(ctx)) Link.send(ctx, "refresh", null, 0);
        IntentFilter f = new IntentFilter();
        f.addAction(Intent.ACTION_BATTERY_CHANGED);
        f.addAction(Intent.ACTION_TIME_TICK);
        f.addAction(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED);
        f.addAction(AudioManager.RINGER_MODE_CHANGED_ACTION);
        f.addAction(ConnectivityManager.CONNECTIVITY_ACTION);
        f.addAction(NotificationManager.ACTION_INTERRUPTION_FILTER_CHANGED);
        Intent sticky = ctx.registerReceiver(rx, f);           // system broadcasts only -> no export flag needed
        registered = true;
        loadSpace();
        setMediaRx(true);
        if (sticky != null) battery(sticky);
        refresh();
        h.removeCallbacks(pulse); h.post(pulse);
    }

    void stop() {
        h.removeCallbacks(pulse);
        Link.listen(linkL, false);
        setSensors(false); setViz(false); setPassive(false); setMediaRx(false); setLab(false);
        if (stepOn && sm != null) { try { sm.unregisterListener(stepL); } catch (Throwable ignored) { } stepOn = false; }
        if (registered) { try { ctx.unregisterReceiver(rx); } catch (Exception ignored) { } registered = false; }
    }

    final BroadcastReceiver rx = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) {
            String a = i.getAction();
            if (Intent.ACTION_BATTERY_CHANGED.equals(a)) { if (battery(i)) changed(); }
            else { refresh(); changed(); }
        }
    };

    final HudRenderer.Data d = new HudRenderer.Data();
    long lastSample, lastRx, lastTx, lastMotion, lastWxTry;
    boolean sensorsOn, wxBusy;
    String wxFor;
    SensorManager sm;
    final float[] lastA = new float[3], lastG = new float[3];
    final SensorEventListener sel = new SensorEventListener() {
        public void onSensorChanged(SensorEvent e) {
            float[] t = e.sensor.getType() == Sensor.TYPE_GYROSCOPE ? lastG : lastA;
            t[0] = e.values[0]; t[1] = e.values[1]; t[2] = e.values[2];
            if (t == lastA) tilt(e.values[0], e.values[1]);
        }
        public void onAccuracyChanged(Sensor sn, int a) { }
    };

    // ---- lock-screen depth: gravity, smoothed, against a baseline that slowly follows how the phone is held;
    //      a clear change asks the lock screen for a frame (at most 25 a second)
    float gx = Float.NaN, gy, bx, by; long tiltKick;

    void tilt(float ax, float ay) {
        if (Float.isNaN(gx)) { gx = ax; gy = ay; bx = ax; by = ay; }
        gx += (ax - gx) * 0.2f; gy += (ay - gy) * 0.2f;
        bx += (gx - bx) * 0.01f; by += (gy - by) * 0.01f;
        float tx = Math.max(-1, Math.min(1, -(gx - bx) / 3f)), ty = Math.max(-1, Math.min(1, (gy - by) / 3f));
        if (Math.abs(tx - d.tiltX) + Math.abs(ty - d.tiltY) < 0.02f) return;
        d.tiltX = tx; d.tiltY = ty;
        long up = android.os.SystemClock.uptimeMillis();
        if (up - tiltKick > 40 && up - MetroLock.lastDraw < 2000) { tiltKick = up; MetroLock.kickNow(); }   // only while the lock screen is up
    }

    // ---- sensor lab: magnetometer, barometer, light (home screen only)
    final float[] lastM = new float[3];
    float lastP = Float.NaN, lastL = Float.NaN, hx, hy, wxMsl = Float.NaN, decl;
    boolean labOn, declOk;
    double declLat = Double.NaN, declLon = Double.NaN;
    long lastPSave;
    final SensorEventListener labL = new SensorEventListener() {
        public void onSensorChanged(SensorEvent e) {
            int t = e.sensor.getType();
            if (t == Sensor.TYPE_MAGNETIC_FIELD) { lastM[0] = e.values[0]; lastM[1] = e.values[1]; lastM[2] = e.values[2]; }
            else if (t == Sensor.TYPE_PRESSURE) lastP = e.values[0];
            else if (t == Sensor.TYPE_LIGHT) lastL = e.values[0];
        }
        public void onAccuracyChanged(Sensor sn, int a) { }
    };

    void setLab(boolean want) {
        if (sm == null) sm = (SensorManager) ctx.getSystemService(Context.SENSOR_SERVICE);
        if (sm == null) return;
        if (want && !labOn) {
            Sensor m = sm.getDefaultSensor(Sensor.TYPE_MAGNETIC_FIELD), pr = sm.getDefaultSensor(Sensor.TYPE_PRESSURE), li = sm.getDefaultSensor(Sensor.TYPE_LIGHT);
            d.hasMag = m != null;
            if (m != null) sm.registerListener(labL, m, SensorManager.SENSOR_DELAY_UI);
            if (pr != null) sm.registerListener(labL, pr, SensorManager.SENSOR_DELAY_NORMAL);
            if (li != null) sm.registerListener(labL, li, SensorManager.SENSOR_DELAY_NORMAL);
            java.util.Arrays.fill(lastM, 0f); lastP = Float.NaN; lastL = Float.NaN; hx = 0; hy = 0;
            labOn = true;
        } else if (!want && labOn) {
            sm.unregisterListener(labL); labOn = false;
        }
    }

    /** heading (true if declination known), field, tilt, pressure/altitude, light */
    void labCompute() {
        if (!labOn) { d.heading = Float.NaN; d.fieldUT = Float.NaN; d.hPa = Float.NaN; d.lux = Float.NaN; d.pitch = Float.NaN; return; }
        boolean haveA = lastA[0] != 0 || lastA[1] != 0 || lastA[2] != 0, haveM = lastM[0] != 0 || lastM[1] != 0 || lastM[2] != 0;
        d.fieldUT = haveM ? (float) Math.sqrt(lastM[0] * lastM[0] + lastM[1] * lastM[1] + lastM[2] * lastM[2]) : (d.hasMag ? Float.NaN : Float.NaN);
        float[] Rm = new float[9], I = new float[9], o = new float[3];
        if (haveA && haveM && SensorManager.getRotationMatrix(Rm, I, lastA, lastM)) {
            SensorManager.getOrientation(Rm, o);
            d.pitch = (float) Math.toDegrees(o[1]); d.roll = (float) Math.toDegrees(o[2]);
            float az;
            if (Math.abs(d.pitch) > 45 || Math.abs(d.roll) > 45) {          // held upright: direction the back camera faces
                float[] R2 = new float[9], o2 = new float[3];
                SensorManager.remapCoordinateSystem(Rm, SensorManager.AXIS_X, SensorManager.AXIS_Z, R2);
                SensorManager.getOrientation(R2, o2); az = (float) Math.toDegrees(o2[0]);
            } else az = (float) Math.toDegrees(o[0]);                        // lying flat: direction the top edge points
            if (!Double.isNaN(d.obsLat) && (d.obsLat != declLat || d.obsLon != declLon)) {
                try {
                    decl = new android.hardware.GeomagneticField((float) d.obsLat, (float) d.obsLon, 0f, System.currentTimeMillis()).getDeclination();
                    declOk = true; declLat = d.obsLat; declLon = d.obsLon;
                } catch (Throwable ignored) { }
            }
            if (declOk) az += decl;
            d.headTrue = declOk;
            double t = Math.toRadians(az);                                   // circular low-pass
            hx = hx * 0.75f + 0.25f * (float) Math.cos(t); hy = hy * 0.75f + 0.25f * (float) Math.sin(t);
            d.heading = (float) ((Math.toDegrees(Math.atan2(hy, hx)) + 360) % 360);
        } else { d.heading = Float.NaN; }
        d.hPa = lastP;
        if (!Float.isNaN(lastP)) {
            boolean qnh = !Float.isNaN(wxMsl) && wxMsl > 900;
            d.altM = SensorManager.getAltitude(qnh ? wxMsl : SensorManager.PRESSURE_STANDARD_ATMOSPHERE, lastP);
            d.altQnh = qnh;
        } else d.altM = Float.NaN;
        d.lux = lastL;
    }

    /** pressure history in prefs (one point / 10 min, 4 h kept) -> 3 h tendency */
    void pressureTrend() {
        if (Float.isNaN(lastP)) { d.hPaTrend = Float.NaN; return; }
        long now = System.currentTimeMillis();
        SharedPreferences sp = Prefs.of(ctx);
        String h = sp.getString("pHist", "");
        StringBuilder keep = new StringBuilder();
        long bestDt = Long.MAX_VALUE; float best = Float.NaN;
        for (String e : h.split(";")) {
            int i = e.indexOf(',');
            if (i <= 0) continue;
            try {
                long t = Long.parseLong(e.substring(0, i)); float v = Float.parseFloat(e.substring(i + 1));
                if (now - t > 4 * 3600000L) continue;
                keep.append(t).append(',').append(v).append(';');
                long dt = Math.abs((now - t) - 3 * 3600000L);
                if (dt < 45 * 60000L && dt < bestDt) { bestDt = dt; best = v; }
            } catch (Exception ignored) { }
        }
        d.hPaTrend = Float.isNaN(best) ? Float.NaN : lastP - best;
        if (now - lastPSave > 10 * 60000L) {
            lastPSave = now;
            keep.append(now).append(',').append(String.format(Locale.US, "%.2f", lastP)).append(';');
            sp.edit().putString("pHist", keep.toString()).apply();
        }
    }

    void setSensors(boolean want) { setSensors(want, true); }

    boolean gyroOn;

    /** the accelerometer, and the gyroscope only when gyro (the home screen's motion graph): the lock screen's tilt and
     *  its motion alert need gravity alone, and the gyroscope costs more power than the accelerometer */
    void setSensors(boolean want, boolean gyro) {
        if (sm == null) sm = (SensorManager) ctx.getSystemService(Context.SENSOR_SERVICE);
        if (sm == null) return;
        if (want && sensorsOn && (gyro && sm.getDefaultSensor(Sensor.TYPE_GYROSCOPE) != null) != gyroOn) { sm.unregisterListener(sel); sensorsOn = false; }   // switching with or without
        if (want && !sensorsOn) {
            Sensor a = sm.getDefaultSensor(Sensor.TYPE_ACCELEROMETER), g = gyro ? sm.getDefaultSensor(Sensor.TYPE_GYROSCOPE) : null;
            if (a != null) sm.registerListener(sel, a, SensorManager.SENSOR_DELAY_UI);
            if (g != null) sm.registerListener(sel, g, SensorManager.SENSOR_DELAY_UI);
            gyroOn = g != null;
            sensorsOn = a != null || g != null;
            java.util.Arrays.fill(lastA, 0f); java.util.Arrays.fill(lastG, 0f); stillSince = 0;
            d.clearMotion();
        } else if (!want && sensorsOn) {
            sm.unregisterListener(sel); sensorsOn = false;
        }
    }

    // ---- now playing
    MediaSessionManager msm;
    long mPosBase, mPosAt, vizFailAt;
    float mSpeed = 1f;
    Visualizer viz;
    byte[] fft;

    // Track info from players' public "now playing" broadcasts (no notification access needed).
    String bTitle, bArtist, bApp;
    long bDur, bPos, bPosAt, bSeen;
    boolean bPlaying, mediaRxOn;

    final BroadcastReceiver mediaRx = new BroadcastReceiver() {
        @Override public void onReceive(Context ctx, Intent i) {
            String a = i.getAction();
            if (a == null) return;
            long now = SystemClock.elapsedRealtime();
            boolean spotify = a.startsWith("com.spotify.music.");
            if (a.endsWith("metadatachanged") || a.endsWith("metachanged")) {
                String t = i.getStringExtra("track");
                if (t == null) t = i.getStringExtra("title");
                if (t != null) {
                    bTitle = t; bArtist = i.getStringExtra("artist");
                    Object len = i.getExtras() == null ? null : i.getExtras().get(spotify ? "length" : "duration");
                    bDur = len instanceof Number ? ((Number) len).longValue() : 0;
                    bApp = spotify ? "SPOTIFY" : a.startsWith("com.sec.") || a.startsWith("com.samsung.") ? "SAMSUNG MUSIC" : null;
                    bPos = 0; bPosAt = now;
                }
            }
            if (i.hasExtra("playing")) bPlaying = i.getBooleanExtra("playing", bPlaying);
            Object pos = i.getExtras() == null ? null : i.getExtras().get(spotify ? "playbackPosition" : "position");
            if (pos instanceof Number) { bPos = ((Number) pos).longValue(); bPosAt = now; }
            bSeen = now;
            if (visible && mode == HudRenderer.STATIC) { updateMedia(); changed(); }
        }
    };

    void setMediaRx(boolean on) {
        if (on && !mediaRxOn) {
            IntentFilter f = new IntentFilter();
            for (String p : new String[]{"com.spotify.music", "com.android.music", "com.sec.android.app.music", "com.samsung.sec.android.MusicPlayer"}) {
                f.addAction(p + ".metadatachanged"); f.addAction(p + ".metachanged");
                f.addAction(p + ".playbackstatechanged"); f.addAction(p + ".playstatechanged");
            }
            try {   // app broadcasts on Android 14 need RECEIVER_EXPORTED (0x2); method is API 26+
                ctx.registerReceiver(mediaRx, f, Context.RECEIVER_EXPORTED);
                mediaRxOn = true;
            } catch (Throwable e) {
                try { ctx.registerReceiver(mediaRx, f); mediaRxOn = true; } catch (Throwable ignored) { }
            }
        } else if (!on && mediaRxOn) {
            try { ctx.unregisterReceiver(mediaRx); } catch (Throwable ignored) { }
            mediaRxOn = false;
        }
    }

    void updateMedia() {
        if (Link.mediaActive()) {                          // companion: real metadata from any player's media session
            d.mAccess = true; d.mActive = true; d.mPlaying = Link.mState == 3;
            d.mTitle = Link.mTitle; d.mArtist = Link.mArtist; d.mApp = Link.mApp == null ? null : Link.mApp.toUpperCase(Locale.US);
            d.mDur = Link.mDur; mPosBase = Link.mPos; mPosAt = Link.mPosAt; mSpeed = Link.mState == 3 ? Link.mSpeed : 0f;
            return;
        }
        boolean musicActive = false;
        try { musicActive = ((AudioManager) ctx.getSystemService(Context.AUDIO_SERVICE)).isMusicActive(); } catch (Throwable ignored) { }
        long now = SystemClock.elapsedRealtime();
        boolean recent = bTitle != null && now - bSeen < 15 * 60000L;
        d.mAccess = bTitle != null;                       // false -> renderer shows the broadcast hint
        if (musicActive || (recent && bPlaying)) {
            d.mActive = true; d.mPlaying = musicActive;
        } else if (recent) {
            d.mActive = true; d.mPlaying = false;         // paused, keep panel for a while
        } else {
            d.mActive = false; d.mPlaying = false;
        }
        if (recent) {
            d.mTitle = bTitle; d.mArtist = bArtist; d.mApp = bApp; d.mDur = bDur;
            mPosBase = bPos; mPosAt = bPosAt; mSpeed = 1f;
        } else {
            d.mTitle = null; d.mArtist = null; d.mApp = null; d.mDur = 0; mPosBase = 0; mPosAt = 0;
        }
    }

    // ---- lock screen data
    boolean lockMotion = true, stepOn;
    long alertUntil, stillSince;
    long[] pT, sunR, sunS;
    float[] pV;
    Sensor stepS;

    final SensorEventListener stepL = new SensorEventListener() {
        public void onSensorChanged(SensorEvent e) { onSteps((long) e.values[0]); }
        public void onAccuracyChanged(Sensor sn, int a) { }
    };

    int dayKey(long ms) {
        Calendar c = Calendar.getInstance(); c.setTimeInMillis(ms);
        return c.get(Calendar.YEAR) * 1000 + c.get(Calendar.DAY_OF_YEAR);
    }

    void countUnlock() {
        SharedPreferences sp = Prefs.of(ctx);
        long now = System.currentTimeMillis();
        if (now - sp.getLong("lastUnlock", 0) < 2000) return;          // another engine instance already counted it
        int day = dayKey(now);
        int n = sp.getInt("unlDay", 0) == day ? sp.getInt("unlCount", 0) : 0;
        sp.edit().putInt("unlDay", day).putInt("unlCount", n + 1).putLong("lastUnlock", now).apply();
        d.unlocks = n + 1; d.lastUnlock = now;
    }

    void ensureSteps() {
        if (Build.VERSION.SDK_INT >= 29 && ctx.checkSelfPermission("android.permission.ACTIVITY_RECOGNITION") != PackageManager.PERMISSION_GRANTED) {
            d.steps = -1; d.stepsState = "GRANT IN APP"; return;
        }
        if (!stepOn) {
            if (sm == null) sm = (SensorManager) ctx.getSystemService(Context.SENSOR_SERVICE);
            stepS = sm == null ? null : sm.getDefaultSensor(Sensor.TYPE_STEP_COUNTER);
            if (stepS == null) { d.steps = -1; d.stepsState = "NO STEP SENSOR"; return; }
            // hardware counter, batched up to 60 s: no wakeups of its own
            stepOn = sm.registerListener(stepL, stepS, SensorManager.SENSOR_DELAY_NORMAL, 60000000);
            if (!stepOn) { d.steps = -1; d.stepsState = "STEP SENSOR BUSY"; return; }
        }
        SharedPreferences sp = Prefs.of(ctx);
        if (sp.getInt("stepDay", 0) != dayKey(System.currentTimeMillis())) d.steps = 0;
        else if (d.steps < 0) d.steps = (int) Math.max(0, sp.getLong("stepOff", 0) + sp.getLong("stepLast", 0) - sp.getLong("stepBase", 0));
    }

    void onSteps(long v) {
        SharedPreferences sp = Prefs.of(ctx);
        int day = dayKey(System.currentTimeMillis());
        long base = sp.getLong("stepBase", -1), last = sp.getLong("stepLast", -1), off = sp.getLong("stepOff", 0);
        int sday = sp.getInt("stepDay", 0);
        if (sday != day) {                                           // new day: yesterday's total into the log (the week tile)
            if (sday != 0 && last >= 0 && base >= 0) Moments.stepLog(sp, sday, Math.max(0, off + last - base));
            base = (last >= 0 && last <= v) ? last : v; off = 0; sday = day;
        }
        else if (last >= 0 && v < last) { off += last - base; base = 0; }                        // counter reset by reboot
        else if (base < 0) base = v;
        d.steps = (int) Math.max(0, off + v - base);
        sp.edit().putInt("stepDay", sday).putLong("stepBase", base).putLong("stepLast", v).putLong("stepOff", off).apply();
    }

    long iso(String s, int offSec) {
        Calendar u = Calendar.getInstance(java.util.TimeZone.getTimeZone("UTC"));
        u.clear();
        u.set(Integer.parseInt(s.substring(0, 4)), Integer.parseInt(s.substring(5, 7)) - 1, Integer.parseInt(s.substring(8, 10)),
                Integer.parseInt(s.substring(11, 13)), Integer.parseInt(s.substring(14, 16)));
        return u.getTimeInMillis() - offSec * 1000L;
    }

    void parseExtras(JSONObject fj) {
        int off = fj.optInt("utc_offset_seconds", 0);
        if (fj.has("utc_offset_seconds") && fj.has("timezone")) { d.locOff = off; d.locTz = fj.optString("timezone", null); }
        try {
            JSONObject dl = fj.getJSONObject("daily");
            org.json.JSONArray r = dl.getJSONArray("sunrise"), st = dl.getJSONArray("sunset");
            long[] a = new long[r.length()], b = new long[st.length()];
            for (int i = 0; i < a.length; i++) a[i] = r.isNull(i) ? 0 : iso(r.getString(i), off);
            for (int i = 0; i < b.length; i++) b[i] = st.isNull(i) ? 0 : iso(st.getString(i), off);
            sunR = a; sunS = b;
        } catch (Exception e) { sunR = null; sunS = null; }
        try {
            JSONObject m = fj.getJSONObject("minutely_15");
            org.json.JSONArray t = m.getJSONArray("time"), pr = m.getJSONArray("precipitation");
            long[] tt = new long[t.length()]; float[] vv = new float[t.length()];
            for (int i = 0; i < tt.length; i++) { tt[i] = iso(t.getString(i), off); vv[i] = (float) pr.optDouble(i, 0); }
            pT = tt; pV = vv;
        } catch (Exception e) { pT = null; pV = null; }
        try {
            JSONObject hr = fj.getJSONObject("hourly");
            org.json.JSONArray t = hr.getJSONArray("time"), lo = hr.getJSONArray("cloud_cover_low"), mi = hr.getJSONArray("cloud_cover_mid");
            long[] tt = new long[t.length()]; float[] vv = new float[t.length()];
            for (int i = 0; i < tt.length; i++) { tt[i] = iso(t.getString(i), off); vv[i] = (float) Math.max(lo.optDouble(i, Double.NaN), mi.optDouble(i, Double.NaN)); }
            cT = tt; cV = vv; d.cloudT = tt; d.cloudV = vv;
            org.json.JSONArray fz = hr.optJSONArray("freezing_level_height");   // the snow line for the map, at this hour
            if (fz != null) { long nw = System.currentTimeMillis(); for (int i = 0; i < tt.length && i < fz.length(); i++) if (Math.abs(tt[i] - nw) <= 1800000L) d.freezeM = (float) fz.optDouble(i, Double.NaN); }
            StringBuilder a = new StringBuilder(), b = new StringBuilder();
            for (int i = 0; i < tt.length; i++) { if (i > 0) { a.append(','); b.append(','); } a.append(tt[i] / 1000); b.append(Float.isNaN(vv[i]) ? "NaN" : String.valueOf(Math.round(vv[i]))); }
            Prefs.of(ctx).edit().putString("cloudT", a.toString()).putString("cloudV", b.toString()).apply();
        } catch (Exception e) { cT = null; cV = null; }
        try {
            JSONObject hr = fj.getJSONObject("hourly");
            org.json.JSONArray t = hr.getJSONArray("time"), te = hr.getJSONArray("temperature_2m");
            org.json.JSONArray pp = hr.optJSONArray("precipitation_probability");
            long[] tt = new long[t.length()]; float[] tv = new float[t.length()], pv = new float[t.length()];
            for (int i = 0; i < tt.length; i++) {
                tt[i] = iso(t.getString(i), off);
                tv[i] = te.isNull(i) ? Float.NaN : (float) te.optDouble(i, Double.NaN);
                pv[i] = pp == null || pp.isNull(i) ? Float.NaN : (float) pp.optDouble(i, Double.NaN);
            }
            d.hrT = tt; d.hrTemp = tv; d.hrPop = pv;
        } catch (Exception e) { d.hrT = null; }
    }

    long[] cT; float[] cV;

    // ================================================================ v20: space weather, satellites, sky events
    long spAt, spTry, xrAt, tleAt, tleTry, astroAt;
    boolean spBusy, tleBusy, astroBusy;
    double astroLat = Double.NaN, astroLon = Double.NaN;
    java.util.List<Sgp4> sats;
    long satsAt;

    boolean online() {
        try {
            ConnectivityManager cm = (ConnectivityManager) ctx.getSystemService(Context.CONNECTIVITY_SERVICE);
            Network n = cm.getActiveNetwork();
            NetworkCapabilities nc = n == null ? null : cm.getNetworkCapabilities(n);
            return nc != null && nc.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET);
        } catch (Exception e) { return false; }
    }

    /** 1 Hz from sample(): cheap schedule checks; network and heavy maths on worker threads */
    void v20Tick() {
        long now = System.currentTimeMillis();
        if (now - dgAt > 300000L) flushDiag(now);
        if (mode == HudRenderer.STATIC && visible && host != null && now - avAt > 20000L) { avAt = now; host.autoView(); }
        if (sats == null) loadTle();
        if (visible && !spBusy && now - spAt > 15 * 60000L && now - spTry > 5 * 60000L && online()) fetchSpace(now - xrAt > 30 * 60000L);
        if (visible && !tleBusy && now - tleAt > 24 * 3600000L && now - tleTry > 3600000L && online()) fetchTle();
        boolean moved = !Double.isNaN(d.obsLat) && (Double.isNaN(astroLat) || Math.abs(d.obsLat - astroLat) > 0.05 || Math.abs(d.obsLon - astroLon) > 0.05);
        if (!astroBusy && (now - astroAt > 10 * 60000L || moved || satsAt > astroAt)) astroJob();
        // aurora verdict, recomputed every second from cached inputs
        d.cloud = Double.NaN;
        if (cT != null) for (int i = 0; i < cT.length; i++) if (now >= cT[i] && now < cT[i] + 3600000L) { d.cloud = cV[i]; break; }
        if (d.swUpd == 0 || now - d.swUpd > 3 * 3600000L) { d.aur = -1; d.aurWhy = null; }
        else if (!Double.isNaN(d.obsLat)) {
            double ml = SpaceWx.geomagLat(d.obsLat, d.obsLon);
            d.kpNeed = SpaceWx.kpNeeded(ml);
            double sa = Astro.pos(Astro.SUN, now, d.obsLat, d.obsLon)[0];
            String[] w = new String[1];
            d.aur = SpaceWx.aurora(d.kp, d.bz, sa, d.cloud, ml, w); d.aurWhy = w[0];
        }
    }

    void fetchSpace(final boolean xray) {
        spBusy = true; spTry = System.currentTimeMillis();
        new Thread(new Runnable() { public void run() {
            String kp = null, sc = null, mag = null, spd = null, xr = null;
            try { kp = SetWallpaper.get(new URL(SpaceWx.U_KP)); } catch (Throwable ignored) { }
            try { sc = SetWallpaper.get(new URL(SpaceWx.U_SCALES)); } catch (Throwable ignored) { }
            try { mag = SetWallpaper.get(new URL(SpaceWx.U_MAG)); } catch (Throwable ignored) { }
            try { spd = SetWallpaper.get(new URL(SpaceWx.U_SPEED)); } catch (Throwable ignored) { }
            if (xray) try { xr = SetWallpaper.get(new URL(SpaceWx.U_XRAY)); } catch (Throwable ignored) { }
            String fc = null;
            if (System.currentTimeMillis() - fcAt > 3 * 3600000L) try { fc = SetWallpaper.get(new URL(SpaceWx.U_KPFC)); } catch (Throwable ignored) { }
            double[][] fcp = null;
            try { if (fc != null) fcp = SpaceWx.kpForecast(fc); } catch (Throwable ignored) { }
            StringBuilder miss = new StringBuilder();
            if (kp == null) miss.append("KP "); if (sc == null) miss.append("SCALES "); if (mag == null) miss.append("MAG ");
            if (spd == null) miss.append("WIND "); if (xray && xr == null) miss.append("XRAY ");
            if (System.currentTimeMillis() - fcAt > 3 * 3600000L && fcp == null) miss.append("FORECAST ");
            diag("sw", miss.length() == 0 ? null : "failed: " + miss.toString().trim());
            final double[][] ffc = fcp;
            double[][] k = null; int[] scl = null; double bz = Double.NaN, v = Double.NaN; double[] x = null;
            try { if (kp != null) k = SpaceWx.kp(kp); } catch (Throwable ignored) { }
            try { if (sc != null) scl = SpaceWx.scales(sc); } catch (Throwable ignored) { }
            try { if (mag != null) bz = SpaceWx.latest(mag, "Bz", "bz_gsm"); } catch (Throwable ignored) { }
            try { if (spd != null) v = SpaceWx.latest(spd, "WindSpeed", "proton_speed", "speed"); } catch (Throwable ignored) { }
            try { if (xr != null) x = SpaceWx.xray(xr); } catch (Throwable ignored) { }
            final double[][] fk = k; final int[] fs = scl; final double fbz = bz, fv = v; final double[] fx = x;
            h.post(new Runnable() { public void run() {
                spBusy = false;
                long now = System.currentTimeMillis();
                boolean any = false;
                if (fk != null && fk[0].length > 0) { d.kpT = fk[0]; d.kpV = fk[1]; d.kp = fk[1][fk[1].length - 1]; any = true; }
                if (fs != null && fs[2] >= 0) { d.scR = fs[0]; d.scS = fs[1]; d.scG = fs[2]; any = true; }
                if (!Double.isNaN(fbz)) { d.bz = fbz; any = true; }
                if (!Double.isNaN(fv)) { d.swSpeed = fv; any = true; }
                if (fx != null && !Double.isNaN(fx[0])) { d.xrFlux = fx[0]; d.xrMax = fx[1]; d.xrMaxAt = (long) fx[2]; xrAt = now; }
                if (ffc != null && ffc[0].length > 0) {
                    d.kpFcT = ffc[0]; d.kpFcV = ffc[1]; fcAt = now;
                    StringBuilder a = new StringBuilder();
                    for (int i = 0; i < ffc[0].length; i++) { if (i > 0) a.append(','); a.append((long) (ffc[0][i] / 1000)).append(':').append(Math.round(ffc[1][i] * 100)); }
                    Prefs.of(ctx).edit().putString("kpFc", a.toString()).putLong("kpFcAt", now).apply();
                }
                if (any) { spAt = now; d.swUpd = now; saveSpace(); }
                if (visible) changed();
            }});
        }}).start();
    }

    void saveSpace() {
        SharedPreferences.Editor e = Prefs.of(ctx).edit();
        e.putLong("swUpd", d.swUpd).putFloat("kp", (float) d.kp).putFloat("bz", (float) d.bz).putFloat("swV", (float) d.swSpeed)
         .putFloat("xr", (float) d.xrFlux).putFloat("xrMax", (float) d.xrMax).putLong("xrMaxAt", d.xrMaxAt)
         .putInt("scR", d.scR).putInt("scS", d.scS).putInt("scG", d.scG);
        if (d.kpT != null) {
            StringBuilder b = new StringBuilder();
            int i0 = Math.max(0, d.kpT.length - 400);
            for (int i = i0; i < d.kpT.length; i++) b.append((long) (d.kpT[i] / 1000)).append(':').append(Math.round(d.kpV[i] * 100)).append(',');
            e.putString("kpSeries", b.toString());
        }
        e.apply();
    }

    long fcAt;

    void loadSpace() {
        SharedPreferences sp = Prefs.of(ctx);
        String fcs = sp.getString("kpFc", null);
        if (fcs != null && fcs.length() > 0) {
            String[] p = fcs.split(",");
            double[] t = new double[p.length], v = new double[p.length]; int n = 0;
            for (String q : p) { int c = q.indexOf(':'); if (c <= 0) continue;
                try { t[n] = Long.parseLong(q.substring(0, c)) * 1000.0; v[n] = Integer.parseInt(q.substring(c + 1)) / 100.0; n++; } catch (Exception ignored) { } }
            d.kpFcT = java.util.Arrays.copyOf(t, n); d.kpFcV = java.util.Arrays.copyOf(v, n);
            fcAt = sp.getLong("kpFcAt", 0);
        }
        d.swUpd = sp.getLong("swUpd", 0); spAt = d.swUpd; xrAt = d.swUpd;
        if (d.swUpd == 0) return;
        d.kp = sp.getFloat("kp", Float.NaN); d.bz = sp.getFloat("bz", Float.NaN); d.swSpeed = sp.getFloat("swV", Float.NaN);
        d.xrFlux = sp.getFloat("xr", Float.NaN); d.xrMax = sp.getFloat("xrMax", Float.NaN); d.xrMaxAt = sp.getLong("xrMaxAt", 0);
        d.scR = sp.getInt("scR", -1); d.scS = sp.getInt("scS", -1); d.scG = sp.getInt("scG", -1);
        String ks = sp.getString("kpSeries", null);
        if (ks != null && ks.length() > 0) {
            String[] p = ks.split(",");
            double[] t = new double[p.length], v = new double[p.length]; int n = 0;
            for (String q : p) {
                int c = q.indexOf(':');
                if (c <= 0) continue;
                try { t[n] = Long.parseLong(q.substring(0, c)) * 1000.0; v[n] = Integer.parseInt(q.substring(c + 1)) / 100.0; n++; } catch (Exception ignored) { }
            }
            d.kpT = java.util.Arrays.copyOf(t, n); d.kpV = java.util.Arrays.copyOf(v, n);
        }
    }

    java.io.File tleFile() { return new java.io.File(ctx.getFilesDir(), "tle.txt"); }

    void loadTle() {
        sats = new java.util.ArrayList<Sgp4>();
        try {
            java.io.File fl = tleFile();
            if (!fl.exists()) { d.satState = "AWAITING CELESTRAK"; return; }
            byte[] b = new byte[(int) fl.length()];
            java.io.FileInputStream in = new java.io.FileInputStream(fl);
            int n = 0; while (n < b.length) { int k = in.read(b, n, b.length - n); if (k < 0) break; n += k; }
            in.close();
            sats = Sat.parseTle(new String(b, 0, n, "UTF-8"));
            tleAt = fl.lastModified(); satsAt = System.currentTimeMillis();
            d.satState = sats.isEmpty() ? "NO ORBIT DATA" : null;
        } catch (Exception e) { d.satState = "NO ORBIT DATA"; }
    }

    /** CelesTrak: space stations + last 30 days of launches, once a day (their guidance: hourly at most) */
    void fetchTle() {
        tleBusy = true; tleTry = System.currentTimeMillis();
        new Thread(new Runnable() { public void run() {
            String a = null, b = null;
            try { a = SetWallpaper.get(new URL(SpaceWx.U_TLE_STATIONS)); } catch (Throwable ignored) { }
            try { b = SetWallpaper.get(new URL(SpaceWx.U_TLE_RECENT)); } catch (Throwable ignored) { }
            String all = (a != null && a.contains("\n1 ") ? a : "") + "\n" + (b != null && b.contains("\n1 ") ? b : "");
            final java.util.List<Sgp4> L = Sat.parseTle(all);
            boolean ok = !L.isEmpty();
            diag("tle", ok ? (a == null || b == null ? "partial: " + (a == null ? "stations " : "") + (b == null ? "recent launches" : "") : null) : "failed");
            if (ok) {
                try {
                    java.io.FileOutputStream o = new java.io.FileOutputStream(tleFile());
                    o.write(all.getBytes("UTF-8")); o.close();
                } catch (Exception ignored) { }
            }
            final boolean fok = ok;
            h.post(new Runnable() { public void run() {
                tleBusy = false;
                if (fok) { sats = L; tleAt = System.currentTimeMillis(); satsAt = tleAt; d.satState = null; }
            }});
        }}).start();
    }

    /** twilight, lunar events, meteors, satellite passes; ~100 ms of maths on a worker thread */
    void astroJob() {
        if (Double.isNaN(d.obsLat)) return;
        astroBusy = true; astroAt = System.currentTimeMillis();
        final double lat = d.obsLat, lon = d.obsLon;
        astroLat = lat; astroLon = lon;
        final java.util.List<Sgp4> L = sats;
        new Thread(new Runnable() { public void run() {
            final long now = System.currentTimeMillis();
            Calendar c = Calendar.getInstance(); c.setTimeInMillis(now);
            c.set(Calendar.HOUR_OF_DAY, 0); c.set(Calendar.MINUTE, 0); c.set(Calendar.SECOND, 0); c.set(Calendar.MILLISECOND, 0);
            long d0 = c.getTimeInMillis();
            final long[] tw0 = Astro.twilight(d0 - 86400000L, lat, lon), tw1 = Astro.twilight(d0, lat, lon);
            long best = Long.MAX_VALUE; int bk = -1;
            for (int q = 0; q < 4; q++) { long t = Astro.phaseEvent(now, q * 90); if (t > 0 && t < best) { best = t; bk = q; } }
            final long phT = best == Long.MAX_VALUE ? 0 : best; final int phK = bk;
            final double phDist = phT > 0 ? Astro.moonDistKm(phT) : Double.NaN;
            double[] pe = Astro.apsis(now, true), ap = Astro.apsis(now, false);
            final boolean peri = pe[0] > 0 && (ap[0] <= 0 || pe[0] < ap[0]);
            final double[] aps = peri ? pe : ap;
            final double[] met = Astro.meteors(now, lat, lon);
            final Sat.Pass[] P = new Sat.Pass[3]; final Sgp4[] PS = new Sgp4[3];
            if (L != null && !L.isEmpty()) {
                try {
                    Sat.Grid G = new Sat.Grid(now - 15 * 60000L, 36 * 3600000L, lat, lon);
                    for (Sgp4 s : L) {
                        int k = s.norad == 25544 ? 0 : s.norad == 48274 ? 1 : -1;
                        if (k < 0 || PS[k] != null) continue;
                        PS[k] = s; P[k] = Sat.nextVisible(s, G);
                    }
                    int[] cnt = new int[64];
                    java.util.List<Sgp4> tr = Sat.trains(L, now, cnt);
                    for (int i = 0; i < tr.size(); i++) {
                        Sat.Pass p = Sat.nextVisible(tr.get(i), G);
                        if (p != null && (P[2] == null || p.visStart < P[2].visStart)) {
                            String id = tr.get(i).intl;
                            p.label = id.length() >= 5 ? id.substring(0, 2) + "-" + id.substring(2, 5) : id;
                            p.count = i < cnt.length ? cnt[i] : 0;
                            P[2] = p; PS[2] = tr.get(i);
                        }
                    }
                } catch (Throwable ignored) { }
            }
            h.post(new Runnable() { public void run() {
                astroBusy = false;
                d.tw0 = tw0; d.tw1 = tw1; d.phT = phT; d.phK = phK; d.phDist = phDist;
                d.apT = (long) aps[0]; d.apPeri = peri; d.apDist = aps[1];
                d.met = met;
                for (int i = 0; i < 3; i++) { d.pass[i] = P[i]; d.passSat[i] = PS[i]; }
                if (visible) changed();
            }});
        }}).start();
    }

    String hhmm(long ms) {
        Calendar c = Calendar.getInstance(); c.setTimeInMillis(ms);
        int h = c.get(Calendar.HOUR_OF_DAY), m = c.get(Calendar.MINUTE);
        return d.h24 ? String.format(Locale.US, "%02d:%02d", h, m) : String.format(Locale.US, "%d:%02d %s", (h + 11) % 12 + 1, m, h < 12 ? "AM" : "PM");
    }

    static final java.util.regex.Pattern MEET = java.util.regex.Pattern.compile("https?://[^\\s<>\"]*(teams\\.microsoft\\.com|teams\\.live\\.com|zoom\\.us|meet\\.google\\.com|webex\\.com|whereby\\.com|meet\\.jit\\.si)[^\\s<>\"]*");

    /** the first video-meeting link in an event's location or description, or null */
    static String meetLink(String loc, String desc) {
        for (String t : new String[]{loc, desc}) {
            if (t == null) continue;
            java.util.regex.Matcher m = MEET.matcher(t);
            if (m.find()) return m.group();
        }
        return null;
    }

    String dur(long ms) {
        long m = Math.max(0, ms / 60000);
        return m >= 60 ? String.format(Locale.US, "%dH %02dM", m / 60, m % 60) : m + "M";
    }

    void computeLock() {
        long now = System.currentTimeMillis();
        if (pT != null && pV != null) {
            boolean snow = !Float.isNaN(d.wxTemp) && d.wxTemp <= 0;
            String r = "DRY NEXT 2H";
            for (int i = 0; i < pT.length; i++) {
                if (pT[i] + 15 * 60000L < now) continue;
                if (pT[i] > now + 2 * 3600000L) break;
                if (pV[i] >= 0.1f) {
                    long m = (pT[i] - now) / 60000;
                    r = m <= 0 ? (snow ? "SNOW NOW" : "RAIN NOW") : (snow ? "SNOW IN " : "RAIN IN ") + m + " MIN";
                    break;
                }
            }
            d.lkRain = r;
            // a dry spell: raining now, so when does it stop, and for how long (15-minute steps, up to 6 h ahead)
            d.dryAt = 0; d.dryMin = 0;
            int at = -1;
            for (int i = 0; i < pT.length; i++) if (pT[i] <= now && pT[i] + 15 * 60000L > now) { at = i; break; }
            if (at >= 0 && pV[at] >= 0.1f) {
                d.dryAt = -1;
                for (int i = at + 1; i < pT.length && pT[i] <= now + 6 * 3600000L; i++) {
                    if (pV[i] >= 0.1f) continue;
                    int j = i; while (j < pT.length && pV[j] < 0.1f && j - i < 12) j++;
                    d.dryAt = pT[i]; d.dryMin = (j - i) * 15;
                    break;
                }
            }
        } else { d.lkRain = null; d.dryAt = 0; }
        d.lkSun = null; d.lkSunLabel = null;
        if (sunR != null && sunS != null && sunR.length > 0 && sunS.length > 0) {
            if (sunR[0] > 0 && now < sunR[0]) { d.lkSunLabel = "SUNRISE " + hhmm(sunR[0]); d.lkSun = "IN " + dur(sunR[0] - now); }
            else if (sunS[0] > 0 && now < sunS[0]) { d.lkSunLabel = "SUNSET " + hhmm(sunS[0]); d.lkSun = dur(sunS[0] - now) + " OF DAYLIGHT"; }
            else if (sunR.length > 1 && sunR[1] > now) { d.lkSunLabel = "SUNRISE " + hhmm(sunR[1]); d.lkSun = "IN " + dur(sunR[1] - now); }
        }
    }

    String appName(String pkg) {
        if (pkg == null) return null;
        switch (pkg) {
            case "com.spotify.music": return "SPOTIFY";
            case "com.google.android.apps.youtube.music": return "YT MUSIC";
            case "com.google.android.youtube": return "YOUTUBE";
            case "com.sec.android.app.music": return "SAMSUNG MUSIC";
            case "deezer.android.app": return "DEEZER";
            case "com.aspiro.tidal": return "TIDAL";
            case "com.apple.android.music": return "APPLE MUSIC";
            case "com.soundcloud.android": return "SOUNDCLOUD";
            case "au.com.shiftyjelly.pocketcasts": return "POCKET CASTS";
            case "no.nrk.mobil.radio": return "NRK RADIO";
            case "com.audible.application": return "AUDIBLE";
            case "grit.storytel.app": return "STORYTEL";
        }
        int i = pkg.lastIndexOf('.');
        return (i >= 0 ? pkg.substring(i + 1) : pkg).toUpperCase(Locale.US);
    }

    void setViz(boolean want) {
        if (want && viz == null) {
            if (ctx.checkSelfPermission("android.permission.RECORD_AUDIO") != PackageManager.PERMISSION_GRANTED) {
                d.specOk = false; d.specState = "GRANT AUDIO ACCESS IN APP"; return;
            }
            long now = SystemClock.elapsedRealtime();
            if (vizFailAt != 0 && now - vizFailAt < 30000) return;          // back off after a failure
            try {
                Visualizer v = new Visualizer(0);                             // global output mix
                int[] rg = Visualizer.getCaptureSizeRange();
                int cs = Math.min(Math.max(512, rg[0]), rg[1]);
                v.setCaptureSize(cs);
                v.setScalingMode(Visualizer.SCALING_MODE_NORMALIZED);
                v.setEnabled(true);
                viz = v; fft = new byte[cs]; d.specState = null;
            } catch (Throwable e) {
                viz = null; vizFailAt = now; d.specOk = false; d.specState = "SPECTRUM BLOCKED BY SYSTEM";
            }
        } else if (!want && viz != null) {
            try { viz.setEnabled(false); viz.release(); } catch (Throwable ignored) { }
            viz = null; d.specOk = false;
            java.util.Arrays.fill(d.spec, 0f);
        }
    }

    void pollViz() {
        if (viz == null) return;
        try { if (viz.getFft(fft) != Visualizer.SUCCESS) return; } catch (Throwable e) { return; }
        int n = fft.length / 2, B = d.spec.length;
        for (int b = 0; b < B; b++) {
            int k0 = (int) Math.max(1, Math.pow(n - 1, b / (double) B));
            int k1 = (int) Math.max(k0 + 1, Math.pow(n - 1, (b + 1) / (double) B));
            float m = 0;
            for (int k = k0; k < k1 && k < n; k++) {
                float re = fft[2 * k], im = fft[2 * k + 1];
                float mg = (float) Math.sqrt(re * re + im * im);
                if (mg > m) m = mg;
            }
            float v = (float) (Math.log1p(m * (1 + b * 0.12f)) / Math.log1p(128));
            v = v < 0 ? 0 : v > 1 ? 1 : v;
            d.spec[b] = Math.max(v, d.spec[b] * 0.82f);                    // fast attack, slow decay
        }
        d.specOk = true;
    }

    // ---- location for weather: passive-first, cached, rare low-power one-shot
    // a fix up to 2 h old is good enough for weather and the sky; an active network fix at most every 3 h
    static final long FIX_MAX_AGE = 120 * 60000L, ACTIVE_MIN_GAP = 180 * 60000L, MOVE_REFRESH_GAP = 10 * 60000L;
    static final float MOVE_M = 5000f;
    LocationManager lm;
    boolean passiveOn, geoBusy, liveLoc;
    Location fix;
    long lastActiveReq, lastGeo;
    double wxLat = Double.NaN, wxLon = Double.NaN, geoLat = Double.NaN, geoLon = Double.NaN;
    String geoName;

    final LocationListener passive = new LocationListener() {
        public void onLocationChanged(Location l) { onFix(l); }
        public void onStatusChanged(String p, int s, Bundle b) { }
        public void onProviderEnabled(String p) { }
        public void onProviderDisabled(String p) { }
    };
    final LocationListener oneShot = new LocationListener() {
        public void onLocationChanged(Location l) { onFix(l); if (visible && mode == HudRenderer.STATIC) { refresh(); changed(); } }
        public void onStatusChanged(String p, int s, Bundle b) { }
        public void onProviderEnabled(String p) { }
        public void onProviderDisabled(String p) { }
    };

    boolean locPerm() {
        return ctx.checkSelfPermission("android.permission.ACCESS_COARSE_LOCATION") == PackageManager.PERMISSION_GRANTED;
    }

    void setPassive(boolean want) {
        if (lm == null) lm = (LocationManager) ctx.getSystemService(Context.LOCATION_SERVICE);
        if (lm == null) return;
        if (want && !passiveOn) {
            try {   // piggybacks on fixes other apps already requested: no radio/GPS cost of its own
                lm.requestLocationUpdates(LocationManager.PASSIVE_PROVIDER, 15 * 60000L, 1000f, passive, Looper.getMainLooper());
                passiveOn = true;
            } catch (Throwable ignored) { }
        } else if (!want && passiveOn) {
            try { lm.removeUpdates(passive); } catch (Throwable ignored) { }
            passiveOn = false;
        }
    }

    void onFix(Location l) {
        if (l == null) return;
        if (fix == null || l.getTime() > fix.getTime()) fix = l;
        long now = System.currentTimeMillis();
        if (!Double.isNaN(wxLat)) {
            float[] r = new float[1];
            Location.distanceBetween(wxLat, wxLon, l.getLatitude(), l.getLongitude(), r);
            if (r[0] > MOVE_M && now - lastWxTry > MOVE_REFRESH_GAP) d.wxUpd = 0;   // moved: weather due now
        }
    }

    /** newest known fix; schedules a single low-power network fix only if everything is stale. */
    Location resolveLocation() {
        long now = System.currentTimeMillis();
        String[] provs = {LocationManager.NETWORK_PROVIDER, LocationManager.PASSIVE_PROVIDER, "fused"};
        for (String pv : provs) {
            try { Location l = lm.getLastKnownLocation(pv); if (l != null && (fix == null || l.getTime() > fix.getTime())) fix = l; }
            catch (Throwable ignored) { }
        }
        if (fix != null && now - fix.getTime() < FIX_MAX_AGE) return fix;
        boolean lowPower = d.saver || (!d.charging && d.battery <= 20);   // then live off passive fixes only
        if (visible && !lowPower && now - lastActiveReq > ACTIVE_MIN_GAP) {
            lastActiveReq = now;
            try {
                if (lm.isProviderEnabled(LocationManager.NETWORK_PROVIDER))
                    lm.requestSingleUpdate(LocationManager.NETWORK_PROVIDER, oneShot, Looper.getMainLooper());
            } catch (Throwable ignored) { }
        }
        return fix != null && now - fix.getTime() < 24 * FIX_MAX_AGE ? fix : null;   // stale but usable
    }

    void reverseGeocode(final double lat, final double lon) {
        if (geoBusy || !Geocoder.isPresent()) return;
        long now = System.currentTimeMillis();
        if (geoName != null && now - lastGeo < MOVE_REFRESH_GAP) return;
        geoBusy = true; lastGeo = now;
        new Thread(new Runnable() { public void run() {
            String nm = null;
            try {
                List<Address> a = new Geocoder(ctx, Locale.US).getFromLocation(lat, lon, 1);
                if (a != null && !a.isEmpty()) {
                    Address ad = a.get(0);
                    nm = ad.getLocality() != null ? ad.getLocality() : ad.getSubAdminArea() != null ? ad.getSubAdminArea() : ad.getAdminArea();
                }
            } catch (Throwable ignored) { }
            final String fn = nm;
            h.post(new Runnable() { public void run() {
                geoBusy = false;
                if (fn != null) { geoName = fn.toUpperCase(Locale.US); geoLat = lat; geoLon = lon; }
                if (visible && mode == HudRenderer.STATIC) changed();
            }});
        }}).start();
    }

    void prefs() {
        SharedPreferences sp = Prefs.of(ctx);
        d.motionOn = sp.getBoolean("motion", true);
        d.lkSpec = sp.getBoolean("lockSpec", true);
        lockMotion = sp.getBoolean("lockMotion", true);
        d.nightDim = sp.getBoolean("nightDim", true);
        d.nightDimAmt = Math.max(30, Math.min(70, sp.getInt("nightDimPct", 40))) / 100f;
        d.noDock = (host != null && host.launcherMode()) || sp.getBoolean("noDock", false);
        d.widgetLabel = sp.getInt("wgId", -1) >= 0 ? sp.getString("wgLabel", "WIDGET") : null;
        loadShortcuts(sp);
        d.splitPages = sp.getBoolean("splitPages", true);
        for (int col = 0; col < 4; col++)
            for (int m = 0; m < HudRenderer.NMOD; m++) d.mods[col][m] = sp.getBoolean("mod_" + col + "_" + m, DEF_MODS[col][m]);
        d.calView = Math.max(0, Math.min(2, sp.getInt("calView", 0)));
        for (int v = 0; v < 4; v++) d.order[v] = HudRenderer.cleanOrder(ints(sp.getString("order_" + v, null)), HudRenderer.DEF_ORDER);
        d.lkOrder = HudRenderer.cleanOrder(ints(sp.getString("lkOrder", null)), HudRenderer.LK_DEF);
        for (int i = 0; i < d.lkOn.length; i++) d.lkOn[i] = sp.getBoolean("lkOn_" + i, HudRenderer.LK_ON_DEF[i]);
        d.lkClock = sp.getBoolean("lkClock", true); d.lkNight = sp.getBoolean("lkNight", true);
        d.metroLock = sp.getInt("lkLook", 1) == 1;
        float[] tsc = HudRenderer.textScales(sp.getInt("textScale", 0), sp.getInt("textScaleLock", -1), sp.getInt("textScaleDream", -1),
                ctx.getResources().getConfiguration().fontScale);
        d.lkKp = sp.getBoolean("lkKp", true); d.lkWind = sp.getBoolean("lkWind", true);
        d.lkTime = sp.getBoolean("lkTime", true); d.lkCharge = sp.getBoolean("lkCharge", true);
        if (host != null) host.drawPrefs(sp, tsc);
        d.skyMode = sp.getInt("skyMode", 0);
        d.clockUtc = sp.getBoolean("clockUtc", false);
        d.dialMoon = sp.getBoolean("dialMoon", false);
        int mw = sp.getInt("motionWin", 15);
        if (mw != d.motionWin) { d.motionWin = mw; d.clearMotion(); }
        int today = dayKey(System.currentTimeMillis());
        d.unlocks = sp.getInt("unlDay", 0) == today ? sp.getInt("unlCount", 0) : 0;
        d.lastUnlock = sp.getLong("lastUnlock", 0);
        liveLoc = sp.getBoolean("liveloc", false) && locPerm();
        setPassive(liveLoc);
        double lat = Double.NaN, lon = Double.NaN;
        String key = null;
        if (liveLoc) {
            Location l = resolveLocation();
            if (l != null) {
                lat = Math.round(l.getLatitude() * 100) / 100.0;       // ~1 km grid: privacy + stable cache key
                lon = Math.round(l.getLongitude() * 100) / 100.0;
                float[] r = new float[1];
                if (!Double.isNaN(geoLat)) Location.distanceBetween(geoLat, geoLon, lat, lon, r);
                if (geoName == null || r[0] > MOVE_M) reverseGeocode(lat, lon);
                d.wxCity = (geoName != null ? geoName : String.format(Locale.US, "%.2f, %.2f", lat, lon)) + " · LIVE";
                key = "live";
            }
        }
        if (key == null) {                                            // manual city fallback
            String city = sp.getString("city", null);
            if (city != null) {
                try { lat = Double.parseDouble(sp.getString("lat", "")); lon = Double.parseDouble(sp.getString("lon", "")); key = city; }
                catch (Exception ignored) { }
            }
            d.wxCity = key != null ? city : liveLoc ? "LOCATING" : null;
        }
        d.obsLat = key == null ? Double.NaN : lat; d.obsLon = key == null ? Double.NaN : lon;
        {
            String ls = key == null ? (liveLoc ? "LIVE · NO FIX YET" : "NONE") : "live".equals(key) ? "LIVE · " + d.wxCity.replace(" · LIVE", "") : "CITY · " + key;
            if (!Double.isNaN(d.obsLat) && (sp.getFloat("obsLat", Float.NaN) != (float) d.obsLat || sp.getFloat("obsLon", Float.NaN) != (float) d.obsLon))
                sp.edit().putFloat("obsLat", (float) d.obsLat).putFloat("obsLon", (float) d.obsLon).apply();
            if (!ls.equals(sp.getString("dg_loc", null))) sp.edit().putString("dg_loc", ls).apply();
        }
        if (key == null) return;
        if (!key.equals(wxFor)) { d.wxTemp = Float.NaN; d.wxErr = false; d.wxUpd = 0; lastWxTry = 0; }
        long now = System.currentTimeMillis();
        boolean due = now - d.wxUpd > 30 * 60000L && now - lastWxTry > (d.wxErr ? 5 : 1) * 60000L;
        if (due && !wxBusy) {
            wxLat = lat; wxLon = lon;
            fetchWeather(lat, lon, key);
        }
    }

    String[] scPkg = new String[HudRenderer.Data.SCMAX];

    // ---------------------------------------------------------------- v31 helpers
    long frameNs, frames, dgAt, avAt; boolean avOverride; int avLast = -1;
    String errText(Throwable t) {
        String m = t.getMessage();
        return t.getClass().getSimpleName() + (m == null ? "" : ": " + (m.length() > 80 ? m.substring(0, 80) : m));
    }

    /** per-source status for the Diagnostics card: time of the attempt and null (ok) or an error */
    void diag(String src, String err) {
        SharedPreferences.Editor e = Prefs.of(ctx).edit();
        long now = System.currentTimeMillis();
        e.putLong("dg_" + src + "_try", now);
        if (err == null) { e.putLong("dg_" + src + "_ok", now); e.remove("dg_" + src + "_err"); } else e.putString("dg_" + src + "_err", err);
        e.apply();
    }

    void flushDiag(long now) {
        if (dgAt > 0 && frames > 0) {
            float mins = Math.max(1, (now - dgAt) / 60000f);
            Prefs.of(ctx).edit()
                    .putFloat("dg_frameMs", frameNs / 1e6f / frames).putFloat("dg_framesH", frames / mins * 60f).putLong("dg_perfAt", now).apply();
        }
        dgAt = now; frameNs = 0; frames = 0;
    }

    boolean headphones() {
        try {
            AudioManager am = (AudioManager) ctx.getSystemService(Context.AUDIO_SERVICE);
            for (android.media.AudioDeviceInfo i : am.getDevices(AudioManager.GET_DEVICES_OUTPUTS)) {
                int t = i.getType();
                if (t == 8 /* A2DP */ || t == 3 /* WIRED_HEADSET */ || t == 4 /* WIRED_HEADPHONES */ || t == 22 /* USB_HEADSET */
                        || t == 26 /* BLE_HEADSET */ || t == 27 /* BLE_SPEAKER */) return true;
            }
        } catch (Throwable ignored) { }
        return false;
    }

    final Link.Listener linkL = new Link.Listener() { public void onLink() {
        updateMedia(); scBadges();
        if (visible) changed();
    } };

    void scBadges() {
        for (int i = 0; i < HudRenderer.Data.SCMAX; i++) {
            String p = scPkg[i];
            if (Shortcuts.DIAL.equals(p)) {
                try { p = ((android.telecom.TelecomManager) ctx.getSystemService(Context.TELECOM_SERVICE)).getDefaultDialerPackage(); } catch (Throwable t) { p = null; }
            }
            d.scBadge[i] = Link.badge(p);
        }
    }

    void loadShortcuts(SharedPreferences sp) {
        String[][] e = Shortcuts.load(sp);
        d.scOn = sp.getBoolean("scOn", true);
        d.scN = e.length;
        for (int i = 0; i < HudRenderer.Data.SCMAX; i++) {
            scPkg[i] = i < e.length ? e[i][0] : null;
            d.scLabel[i] = i < e.length ? e[i][1] : null;
            d.scOk[i] = i < e.length && (Shortcuts.DIAL.equals(e[i][0]) || app(e[i][0]) != null);
        }
        scBadges();
    }

    int[] ints(String csv) {
        if (csv == null || csv.isEmpty()) return null;
        String[] p = csv.split(",");
        int[] o = new int[p.length]; int n = 0;
        for (String q : p) try { o[n++] = Integer.parseInt(q.trim()); } catch (Exception ignored) { }
        return java.util.Arrays.copyOf(o, n);
    }

    void fetchWeather(final double lat, final double lon, final String city) {
        wxBusy = true; lastWxTry = System.currentTimeMillis();
        new Thread(new Runnable() { public void run() {
            JSONObject js = null;
            String err = null;
            try {
                js = new JSONObject(SetWallpaper.get(new URL(String.format(Locale.US,
                    "https://api.open-meteo.com/v1/forecast?latitude=%.2f&longitude=%.2f"
                    + "&current=temperature_2m,relative_humidity_2m,weather_code,wind_speed_10m,wind_direction_10m,pressure_msl"
                    + "&daily=temperature_2m_max,temperature_2m_min,sunrise,sunset&minutely_15=precipitation"
                    + "&hourly=cloud_cover_low,cloud_cover_mid,temperature_2m,precipitation_probability,freezing_level_height"
                    + "&wind_speed_unit=ms&timezone=auto&forecast_days=2", lat, lon))));
            } catch (Throwable t) { err = errText(t); }
            diag("wx", err);
            int aq = -1;                                          // air quality, for the acid rain and smog chips on start
            try {
                JSONObject a = new JSONObject(SetWallpaper.get(new URL(String.format(Locale.US,
                    "https://air-quality-api.open-meteo.com/v1/air-quality?latitude=%.2f&longitude=%.2f&current=european_aqi", lat, lon))));
                aq = a.getJSONObject("current").optInt("european_aqi", -1);
            } catch (Throwable ignored) { }
            final int aqi = aq;
            final JSONObject fj = js;
            h.post(new Runnable() { public void run() {
                wxBusy = false;
                try {
                    if (fj == null) throw new Exception();
                    JSONObject cur = fj.getJSONObject("current");
                    d.wxTemp = (float) cur.getDouble("temperature_2m");
                    d.wxRh = cur.optInt("relative_humidity_2m", -1);
                    d.wxCode = cur.optInt("weather_code", -1);
                    d.wxWind = (float) cur.optDouble("wind_speed_10m", Double.NaN);
                    d.wxWindDir = (float) cur.optDouble("wind_direction_10m", Double.NaN);
                    wxMsl = (float) cur.optDouble("pressure_msl", Double.NaN);
                    JSONObject dl = fj.optJSONObject("daily");
                    if (dl != null) {
                        d.wxHi = (float) dl.getJSONArray("temperature_2m_max").getDouble(0);
                        d.wxLo = (float) dl.getJSONArray("temperature_2m_min").getDouble(0);
                    }
                    d.aqi = aqi;
                    d.wxUpd = System.currentTimeMillis(); d.wxErr = false; wxFor = city;
                    parseExtras(fj); computeLock();
                } catch (Exception e) { d.wxErr = true; wxFor = city; }
                if (visible && mode == HudRenderer.STATIC) changed();
            }});
        }}).start();
    }

    /** next two calendar events within 48 h (visible calendars, not declined); timed events preferred */
    void calScan() {
        d.calN = 0;
        if (ctx.checkSelfPermission("android.permission.READ_CALENDAR") != PackageManager.PERMISSION_GRANTED) { d.calState = "GRANT IN APP"; return; }
        d.calState = null;
        long now = System.currentTimeMillis();
        android.database.Cursor cur = null;
        try {
            android.net.Uri.Builder b = android.provider.CalendarContract.Instances.CONTENT_URI.buildUpon();
            android.content.ContentUris.appendId(b, now - 24 * 3600000L);
            android.content.ContentUris.appendId(b, now + 48 * 3600000L);
            String[] proj = {"title", "begin", "end", "allDay", "eventLocation", "description"};
            cur = ctx.getContentResolver().query(b.build(), proj, "visible=1 AND selfAttendeeStatus!=2", null, "begin ASC");
            java.util.ArrayList<Object[]> timed = new java.util.ArrayList<Object[]>(), allDay = new java.util.ArrayList<Object[]>();
            while (cur != null && cur.moveToNext()) {
                long bg = cur.getLong(1), en = cur.getLong(2);
                boolean ad = cur.getInt(3) != 0;
                if (ad) {                                   // all-day instances are stored in UTC midnights
                    java.util.TimeZone tz = java.util.TimeZone.getDefault();
                    bg -= tz.getOffset(bg); en -= tz.getOffset(en);
                }
                if (en <= now) continue;
                Object[] o = {cur.getString(0), bg, en, ad, cur.getString(4), cur.getString(5)};
                if (ad) allDay.add(o); else timed.add(o);
            }
            timed.addAll(allDay);
            for (int i = 0; i < timed.size() && d.calN < 2; i++) {
                Object[] o = timed.get(i);
                d.calLink[d.calN] = meetLink((String) o[4], (String) o[5]);   // a Teams / Zoom / Meet / Webex link, for "join"
                d.calT[d.calN] = (String) o[0]; d.calLoc[d.calN] = o[4] == null ? "" : ((String) o[4]).trim(); d.calB[d.calN] = (Long) o[1]; d.calE[d.calN] = (Long) o[2]; d.calAll[d.calN] = (Boolean) o[3];
                d.calN++;
            }
        } catch (Throwable e) { d.calState = "CALENDAR UNAVAILABLE"; }
        finally { if (cur != null) cur.close(); }
        calRange();
    }

    /** all instances in the 6-week grid around this month, with calendar colours, sorted by start */
    void calRange() {
        d.evN = 0;
        Calendar m1 = Calendar.getInstance();
        m1.set(Calendar.DAY_OF_MONTH, 1); m1.set(Calendar.HOUR_OF_DAY, 0); m1.set(Calendar.MINUTE, 0); m1.set(Calendar.SECOND, 0); m1.set(Calendar.MILLISECOND, 0);
        m1.add(Calendar.DAY_OF_YEAR, -((m1.get(Calendar.DAY_OF_WEEK) + 5) % 7));
        long gs = m1.getTimeInMillis();
        m1.add(Calendar.DAY_OF_YEAR, 42);
        long ge = m1.getTimeInMillis();
        android.database.Cursor cur = null;
        try {
            android.net.Uri.Builder b = android.provider.CalendarContract.Instances.CONTENT_URI.buildUpon();
            android.content.ContentUris.appendId(b, gs - 86400000L);
            android.content.ContentUris.appendId(b, ge + 86400000L);
            cur = ctx.getContentResolver().query(b.build(), new String[]{"title", "begin", "end", "allDay", "displayColor", "event_id"},
                    "visible=1 AND selfAttendeeStatus!=2", null, "begin ASC");
            java.util.TimeZone tz = java.util.TimeZone.getDefault();
            while (cur != null && cur.moveToNext() && d.evN < HudRenderer.Data.EVMAX) {
                long bg = cur.getLong(1), en = cur.getLong(2);
                boolean ad = cur.getInt(3) != 0;
                if (ad) { bg -= tz.getOffset(bg); en -= tz.getOffset(en); }       // all-day instances are UTC midnights
                if (en <= gs || bg >= ge) continue;
                int i = d.evN++;
                d.evT[i] = cur.getString(0); d.evB[i] = bg; d.evE[i] = en; d.evAll[i] = ad;
                d.evCol[i] = cur.isNull(4) ? 0 : cur.getInt(4);
                d.evId[i] = cur.getLong(5);
            }
        } catch (Throwable ignored) { d.evN = 0; }
        finally { if (cur != null) cur.close(); }
    }

    // Bluetooth: each bonded device's connection and battery are binder calls into the Bluetooth service (they held
    // the main thread on every refresh), so the scan runs on a background thread and its result is copied in on the main one
    static Handler bt;
    boolean btBusy;

    void btScan() {
        if (btBusy) return;
        btBusy = true;
        if (bt == null) {
            android.os.HandlerThread t = new android.os.HandlerThread("tnhud-bt", android.os.Process.THREAD_PRIORITY_BACKGROUND);
            t.start();
            bt = new Handler(t.getLooper());
        }
        bt.post(new Runnable() { public void run() {
            final String[] name = new String[4];
            final int[] lvl = new int[4], lvl2 = {-1, -1, -1, -1};
            final int[] n = {0};
            final String state = btRead(name, lvl, lvl2, n);
            h.post(new Runnable() { public void run() {
                btBusy = false;
                System.arraycopy(name, 0, d.btName, 0, 4); System.arraycopy(lvl, 0, d.btLvl, 0, 4); System.arraycopy(lvl2, 0, d.btLvl2, 0, 4);
                d.btN = n[0]; d.btState = state;
            } });
        } });
    }

    /** the connected devices (up to four, earbud pairs as one) into the arrays; returns the state line, or null */
    String btRead(String[] name, int[] lvl, int[] lvl2, int[] n) {
        try {
            if (Build.VERSION.SDK_INT >= 31 && ctx.checkSelfPermission("android.permission.BLUETOOTH_CONNECT") != PackageManager.PERMISSION_GRANTED)
                return "GRANT NEARBY DEVICES IN APP";
            BluetoothAdapter ba = BluetoothAdapter.getDefaultAdapter();
            if (ba == null) return "NO BLUETOOTH";
            if (!ba.isEnabled()) return "BLUETOOTH OFF";
            Method gl = null, ic = null;
            try { gl = BluetoothDevice.class.getMethod("getBatteryLevel"); } catch (Throwable ignored) { }
            try { ic = BluetoothDevice.class.getMethod("isConnected"); } catch (Throwable ignored) { }
            for (BluetoothDevice dev : ba.getBondedDevices()) {
                if (n[0] >= 4) break;
                boolean conn = false; int lv = -1;
                if (ic != null) try { conn = (Boolean) ic.invoke(dev); } catch (Throwable ignored) { }
                if (gl != null) try { lv = (Integer) gl.invoke(dev); } catch (Throwable ignored) { }
                if (!conn && lv < 0) continue;
                String nm = dev.getName();
                int same = -1;
                for (int j = 0; j < n[0]; j++) if (nm != null && nm.equals(name[j])) same = j;
                if (same >= 0) { if (lvl2[same] < 0) lvl2[same] = lv; continue; }   // L/R earbuds
                name[n[0]] = nm; lvl[n[0]] = lv; n[0]++;
            }
            return n[0] == 0 ? "NO DEVICES CONNECTED" : null;
        } catch (Throwable e) { n[0] = 0; return "BT UNAVAILABLE"; }
    }

    boolean battery(Intent i) {
        int lvl = i.getIntExtra(BatteryManager.EXTRA_LEVEL, -1), sc = i.getIntExtra(BatteryManager.EXTRA_SCALE, 100);
        if (lvl < 0 || sc <= 0) return false;
        int st = i.getIntExtra(BatteryManager.EXTRA_STATUS, -1);
        int pct = Math.round(100f * lvl / sc);
        boolean chg = st == BatteryManager.BATTERY_STATUS_CHARGING || st == BatteryManager.BATTERY_STATUS_FULL;
        boolean changed = pct != d.battery || chg != d.charging;
        int t = i.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, Integer.MIN_VALUE);
        d.tempC = t == Integer.MIN_VALUE ? Float.NaN : t / 10f;
        d.voltMv = i.getIntExtra(BatteryManager.EXTRA_VOLTAGE, -1);
        switch (i.getIntExtra(BatteryManager.EXTRA_HEALTH, -1)) {
            case BatteryManager.BATTERY_HEALTH_GOOD: d.health = "GOOD"; break;
            case BatteryManager.BATTERY_HEALTH_OVERHEAT: d.health = "OVERHEAT"; break;
            case BatteryManager.BATTERY_HEALTH_DEAD: d.health = "DEAD"; break;
            case BatteryManager.BATTERY_HEALTH_OVER_VOLTAGE: d.health = "OVERVOLT"; break;
            case BatteryManager.BATTERY_HEALTH_COLD: d.health = "COLD"; break;
            default: d.health = null;
        }
        int pl = i.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0);
        d.plug = pl == BatteryManager.BATTERY_PLUGGED_AC ? "AC" : pl == BatteryManager.BATTERY_PLUGGED_USB ? "USB"
                : pl == BatteryManager.BATTERY_PLUGGED_WIRELESS ? "WIRELESS" : null;
        d.battery = pct; d.charging = chg;
        return changed;
    }

    synchronized void refresh() {                                   // the pulse's worker and the main thread's events both call it
        d.wallMs = System.currentTimeMillis();
        d.uptimeMs = SystemClock.elapsedRealtime();
        try {
            ActivityManager am = (ActivityManager) ctx.getSystemService(Context.ACTIVITY_SERVICE);
            ActivityManager.MemoryInfo mi = new ActivityManager.MemoryInfo(); am.getMemoryInfo(mi);
            d.ramAvail = mi.availMem; d.ramTotal = mi.totalMem;
        } catch (Exception ignored) { }
        try {
            PowerManager pm = (PowerManager) ctx.getSystemService(Context.POWER_SERVICE);
            d.saver = pm.isPowerSaveMode();
            d.thermal = Build.VERSION.SDK_INT >= 29 ? pm.getCurrentThermalStatus() : -1;
        } catch (Throwable ignored) { d.thermal = -1; }
        try {
            ConnectivityManager cm = (ConnectivityManager) ctx.getSystemService(Context.CONNECTIVITY_SERVICE);
            Network n = cm.getActiveNetwork();
            NetworkCapabilities nc = n == null ? null : cm.getNetworkCapabilities(n);
            if (nc == null) { d.net = "OFFLINE"; d.vpn = false; d.wifiRssi = Integer.MIN_VALUE; d.linkMbps = -1; }
            else {
                d.vpn = nc.hasTransport(NetworkCapabilities.TRANSPORT_VPN);
                d.linkMbps = nc.getLinkDownstreamBandwidthKbps() / 1000;
                d.wifiRssi = Integer.MIN_VALUE;
                if (nc.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) && Build.VERSION.SDK_INT >= 29) {
                    try { int r = nc.getSignalStrength();
                          if (r != Integer.MIN_VALUE && r < 0) d.wifiRssi = r; } catch (Throwable ignored) { }
                }
                d.net = nc.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ? "WIFI"
                        : nc.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) ? "CELL"
                        : nc.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) ? "ETH" : d.vpn ? "VPN" : "LINK";
            }
        } catch (Exception ignored) { d.net = null; }
        try {
            AudioManager au = (AudioManager) ctx.getSystemService(Context.AUDIO_SERVICE);
            int rm = au.getRingerMode();
            d.ringer = rm == AudioManager.RINGER_MODE_SILENT ? "SILENT" : rm == AudioManager.RINGER_MODE_VIBRATE ? "VIBRATE" : "RING";
        } catch (Exception ignored) { d.ringer = null; }
        try {
            NotificationManager nm = (NotificationManager) ctx.getSystemService(Context.NOTIFICATION_SERVICE);
            int fl = nm.getCurrentInterruptionFilter();
            d.dnd = fl != NotificationManager.INTERRUPTION_FILTER_ALL && fl != NotificationManager.INTERRUPTION_FILTER_UNKNOWN;
        } catch (Exception ignored) { d.dnd = false; }
        d.h24 = DateFormat.is24HourFormat(ctx);
        try {
            TelephonyManager tm = (TelephonyManager) ctx.getSystemService(Context.TELEPHONY_SERVICE);
            if (tm != null && tm.getSimState() == TelephonyManager.SIM_STATE_READY) {
                d.carrier = tm.getNetworkOperatorName();
                d.cellLvl = -1;
                if (Build.VERSION.SDK_INT >= 28) {
                    android.telephony.SignalStrength ss = tm.getSignalStrength();
                    if (ss != null) d.cellLvl = ss.getLevel();
                }
            } else { d.carrier = null; d.cellLvl = -1; }
        } catch (Throwable ignored) { }
        long trx = TrafficStats.getTotalRxBytes(), ttx = TrafficStats.getTotalTxBytes();
        d.totRx = trx == TrafficStats.UNSUPPORTED ? -1 : trx; d.totTx = ttx;
        long mrx = TrafficStats.getMobileRxBytes(), mtx = TrafficStats.getMobileTxBytes();
        d.mobRx = mrx == TrafficStats.UNSUPPORTED ? -1 : mrx; d.mobTx = mtx;
        btScan();
        ensureSteps();
        calScan();
        prefs();
        if (d.os == null) {
            String os = "ANDROID " + Build.VERSION.RELEASE;
            String oneui = oneUi();
            d.os = oneui != null ? os + " \u00B7 ONE UI " + oneui : os + " \u00B7 SDK " + Build.VERSION.SDK_INT;
            d.patch = Build.VERSION.SECURITY_PATCH;
            String soc = null;
            try { if (Build.VERSION.SDK_INT >= 31) soc = (String) Build.class.getField("SOC_MODEL").get(null); } catch (Throwable ignored) { }
            if (soc == null || soc.length() == 0 || "unknown".equalsIgnoreCase(soc)) soc = Build.HARDWARE;
            d.cpu = Runtime.getRuntime().availableProcessors() + " CORES \u00B7 " + (soc == null ? "?" : soc.toUpperCase(Locale.US));
        }
        d.model = Build.MODEL == null ? "UNKNOWN" : Build.MODEL.toUpperCase(Locale.US);
        try {
            StatFs fs = new StatFs(Environment.getDataDirectory().getPath());
            d.free = fs.getAvailableBytes(); d.total = fs.getTotalBytes();
        } catch (Exception ignored) { }
        try {
            AlarmManager am = (AlarmManager) ctx.getSystemService(Context.ALARM_SERVICE);
            AlarmManager.AlarmClockInfo ai = am == null ? null : am.getNextAlarmClock();
            if (ai == null) { d.alarm = null; d.alarmAt = 0; }
            else {
                d.alarmAt = ai.getTriggerTime();
                Calendar c = Calendar.getInstance(); c.setTimeInMillis(ai.getTriggerTime());
                d.alarm = String.format(Locale.US, "ALARM %ta %<tH:%<tM", c).toUpperCase(Locale.US);
            }
        } catch (Exception ignored) { }
    }

    /** Samsung exposes Build.VERSION.SEM_PLATFORM_INT (e.g. 170000 -> One UI 8.0). */
    String oneUi() {
        try {
            int v = Build.VERSION.class.getField("SEM_PLATFORM_INT").getInt(null);
            int x = v - 90000;
            if (x <= 0) return null;
            int major = x / 10000, minor = (x % 10000) / 100;
            return major + "." + minor;
        } catch (Throwable e) { return null; }
    }

    /** 1 Hz telemetry sample; cheap binder/file reads only. */
    void sample() {
        long now = SystemClock.elapsedRealtime();
        if (lastSample != 0 && now - lastSample < 900) return;
        try { Cyber.record(ctx, d); } catch (Throwable ignored) { }   // braindance + street cred, every 10 min
        float dt = lastSample == 0 ? 0f : (now - lastSample) / 1000f;
        if (dt > 5f) { d.clearHistory(); dt = 0f; }
        long rx = TrafficStats.getTotalRxBytes(), tx = TrafficStats.getTotalTxBytes();
        if (dt > 0 && rx != TrafficStats.UNSUPPORTED && rx >= lastRx && tx >= lastTx) {
            d.rxBps = (rx - lastRx) / dt; d.txBps = (tx - lastTx) / dt;
        } else { d.rxBps = 0; d.txBps = 0; }
        lastRx = rx; lastTx = tx; lastSample = now;
        try {
            BatteryManager bm = (BatteryManager) ctx.getSystemService(Context.BATTERY_SERVICE);
            int cur = bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CURRENT_NOW);   // µA on spec, mA on some devices
            if (cur != Integer.MIN_VALUE && cur != 0 && d.voltMv > 0) {
                long ua = Math.abs((long) cur);
                if (ua < 20000) ua *= 1000;
                d.pwrW = ua / 1e6f * d.voltMv / 1000f; d.pwrIn = d.charging;
            } else d.pwrW = Float.NaN;
        } catch (Throwable e) { d.pwrW = Float.NaN; }
        try {
            ActivityManager am = (ActivityManager) ctx.getSystemService(Context.ACTIVITY_SERVICE);
            ActivityManager.MemoryInfo mi = new ActivityManager.MemoryInfo(); am.getMemoryInfo(mi);
            d.ramAvail = mi.availMem; d.ramTotal = mi.totalMem;
            d.ramPct = mi.totalMem > 0 ? 100f * (1f - mi.availMem / (float) mi.totalMem) : 0f;
        } catch (Exception ignored) { }
        if (Build.VERSION.SDK_INT >= 30) {
            try {
                PowerManager pm = (PowerManager) ctx.getSystemService(Context.POWER_SERVICE);
                float hr = pm.getThermalHeadroom(0);
                if (!Float.isNaN(hr)) d.headroom = hr;      // NaN when polled too often -> keep last
            } catch (Throwable ignored) { }
        }
        d.push(Float.isNaN(d.pwrW) ? 0f : d.pwrW, d.rxBps, d.txBps, d.ramPct, Float.isNaN(d.tempC) ? 20f : d.tempC);
        updateMedia();
        computeLock();
        v20Tick();
        if (labOn) pressureTrend();
        d.fullInMs = -1;
        if (d.charging && Build.VERSION.SDK_INT >= 28) {
            try {
                BatteryManager bm2 = (BatteryManager) ctx.getSystemService(Context.BATTERY_SERVICE);
                long t = bm2.computeChargeTimeRemaining();
                d.fullInMs = t > 0 ? t : -1;
            } catch (Throwable ignored) { }
        }
    }

}
