package com.tokyonight.hud.live;

import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Shader;
import android.os.Build;
import android.os.SystemClock;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.Locale;

/**
 * The Night City layer of the Metro start screen, kept out of MetroStart:
 *   quickhacks  - a grid of one-tap system actions with an upload bar (torch, ringer, do not disturb, ...)
 *   ripperdoc   - hardware health the sys sheet does not show live: battery wear, capacity, optics, sensors, display
 *   braindance  - a 24 h replay of battery, temperature and network, recorded every 10 min; drag to scrub
 *   netwatch    - a red edge pulse on start while any app has the camera or the microphone open
 *   street cred - a level and XP bar on start, earned from steps and time away from the screen
 * Overlays are full-screen layers on the start screen's root; back or home closes the top one.
 */
final class Cyber {
    private Cyber() { }

    static final int RED = 0xFFF7768E, GREEN = 0xFF9ECE6A, AMBER = 0xFFE0AF68, DIM = 0xFF565F89;

    // ================================================================== braindance recorder + street cred (prefs "cyber")
    static final long BD_STEP = 10 * 60000L, BD_SPAN = 24 * 3600000L;
    static long lastRec;

    /** called from the wallpaper's sampler; stores one point every 10 minutes and earns street cred */
    static void record(Context c, HudRenderer.Data d) {
        long now = System.currentTimeMillis();
        if (now - lastRec < BD_STEP) return;
        lastRec = now;
        SharedPreferences sp = c.getSharedPreferences("cyber", Context.MODE_PRIVATE);
        long prevT = sp.getLong("lastT", 0);
        if (prevT > 0 && now - prevT < BD_STEP - 30000) return;   // another process instance recorded just now
        float xp = sp.getFloat("xp", 0);
        int lastSteps = sp.getInt("lastSteps", -1);
        if (d.steps >= 0) {
            if (lastSteps >= 0 && d.steps >= lastSteps) xp += (d.steps - lastSteps) / 10f;   // 1 XP per 10 steps
            else if (lastSteps >= 0) xp += d.steps / 10f;                                     // the counter reset at midnight
        }
        if (prevT > 0 && now - prevT > 2 * BD_STEP)                 // no samples: the screen was off (half an XP a minute, 12 h at most)
            xp += Math.min(now - prevT, 12 * 3600000L) / 60000f * 0.5f;
        StringBuilder b = new StringBuilder();
        String old = sp.getString("bd", "");
        for (String e : old.split(";")) {
            int k = e.indexOf(',');
            if (k <= 0) continue;
            try { if (now - Long.parseLong(e.substring(0, k)) < BD_SPAN) b.append(e).append(';'); } catch (NumberFormatException ignored) { }
        }
        float net = (d.rxBps + d.txBps) / 1000f;
        b.append(now).append(',').append(d.battery).append(',')
         .append(Float.isNaN(d.tempC) ? "" : String.format(Locale.US, "%.1f", d.tempC)).append(',')
         .append(String.format(Locale.US, "%.0f", net)).append(';');
        sp.edit().putString("bd", b.toString()).putFloat("xp", xp).putInt("lastSteps", d.steps).putLong("lastT", now).apply();
    }

    /** braindance points: {time ms, battery %, temp C (NaN if none), net kB/s} */
    static ArrayList<float[]> points(Context c, long[] t0) {
        ArrayList<float[]> out = new ArrayList<float[]>();
        String s = c.getSharedPreferences("cyber", Context.MODE_PRIVATE).getString("bd", "");
        long base = System.currentTimeMillis() - BD_SPAN;
        t0[0] = base;
        for (String e : s.split(";")) {
            String[] f = e.split(",", -1);
            if (f.length < 4) continue;
            try {
                long t = Long.parseLong(f[0]);
                if (t < base) continue;
                out.add(new float[]{(t - base), Float.parseFloat(f[1]), f[2].isEmpty() ? Float.NaN : Float.parseFloat(f[2]), Float.parseFloat(f[3])});
            } catch (NumberFormatException ignored) { }
        }
        return out;
    }

    static void addXp(Context c, float n) {
        SharedPreferences sp = c.getSharedPreferences("cyber", Context.MODE_PRIVATE);
        sp.edit().putFloat("xp", sp.getFloat("xp", 0) + n).apply();
    }

    static float xp(Context c) { return c.getSharedPreferences("cyber", Context.MODE_PRIVATE).getFloat("xp", 0); }
    static int level(float xp) { return (int) Math.floor(Math.sqrt(xp / 40f)) + 1; }
    static float levelFrac(float xp) {
        int lv = level(xp);
        float a = 40f * (lv - 1) * (lv - 1), b = 40f * lv * lv;
        return Math.max(0, Math.min(1, (xp - a) / (b - a)));
    }

    /** street cred: "CRED 7" and a thin XP bar, top right of start */
    static final class Cred extends View {
        final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        final float dp;
        final HudLauncher l;
        Cred(HudLauncher l) { super(l); this.l = l; dp = l.getResources().getDisplayMetrics().density; }
        @Override protected void onDraw(Canvas c) {
            float x = xp(getContext()), W = getWidth();
            int lv = level(x);
            p.setTypeface(l.mono); p.setTextSize(9 * dp); p.setTextAlign(Paint.Align.RIGHT);
            p.setColor(Metro.ACCENT);
            c.drawText("STREET CRED " + lv, W, 10 * dp, p);
            float bw = 72 * dp, y = 14 * dp;
            p.setColor(0xFF15161E); c.drawRect(W - bw, y, W, y + 2 * dp, p);
            p.setColor(Metro.ACCENT); c.drawRect(W - bw, y, W - bw + bw * levelFrac(x), y + 2 * dp, p);
        }
    }

    // ================================================================== netwatch: camera or microphone in use
    static final class Netwatch extends View {
        final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        final HudLauncher l;
        final float dp;
        final java.util.HashSet<String> camBusy = new java.util.HashSet<String>();
        boolean mic, on;
        android.hardware.camera2.CameraManager cm;
        android.hardware.camera2.CameraManager.AvailabilityCallback cb;
        final Runnable poll = new Runnable() { public void run() { pollMic(); if (on) postDelayed(this, 2000); } };

        Netwatch(HudLauncher l) {
            super(l); this.l = l; dp = l.getResources().getDisplayMetrics().density;
            setWillNotDraw(false);
        }

        void watch(boolean w) {
            if (w == on) return;
            on = w;
            removeCallbacks(poll);
            try {
                if (cm == null) cm = (android.hardware.camera2.CameraManager) l.getSystemService(Context.CAMERA_SERVICE);
                if (w) {
                    if (cb == null) cb = new android.hardware.camera2.CameraManager.AvailabilityCallback() {
                        @Override public void onCameraAvailable(String id) { camBusy.remove(id); invalidate(); }
                        @Override public void onCameraUnavailable(String id) { camBusy.add(id); invalidate(); }
                    };
                    camBusy.clear();
                    cm.registerAvailabilityCallback(cb, getHandler());
                    post(poll);
                } else if (cb != null) { cm.unregisterAvailabilityCallback(cb); camBusy.clear(); mic = false; }
            } catch (Throwable ignored) { }
            invalidate();
        }

        void pollMic() {
            boolean m = false;
            try {                                                   // API 24: any app recording right now
                android.media.AudioManager am = (android.media.AudioManager) l.getSystemService(Context.AUDIO_SERVICE);
                Object list = am.getClass().getMethod("getActiveRecordingConfigurations").invoke(am);
                m = list instanceof java.util.List && !((java.util.List) list).isEmpty();
            } catch (Throwable ignored) { }
            if (m != mic) { mic = m; invalidate(); }
            if (busy()) invalidate();
        }

        boolean busy() { return on && (mic || !camBusy.isEmpty()); }

        @Override protected void onDraw(Canvas c) {
            if (!busy()) return;
            float W = getWidth(), H = getHeight();
            float a = 0.55f + 0.45f * (float) Math.sin(SystemClock.uptimeMillis() / 380.0);   // slow pulse, no flicker
            int col = (Math.round(0x90 * a) << 24) | (RED & 0xFFFFFF);
            float e = 10 * dp;
            p.setShader(new LinearGradient(0, 0, e, 0, col, 0, Shader.TileMode.CLAMP)); c.drawRect(0, 0, e, H, p);
            p.setShader(new LinearGradient(W, 0, W - e, 0, col, 0, Shader.TileMode.CLAMP)); c.drawRect(W - e, 0, W, H, p);
            p.setShader(new LinearGradient(0, 0, 0, e, col, 0, Shader.TileMode.CLAMP)); c.drawRect(0, 0, W, e, p);
            p.setShader(new LinearGradient(0, H, 0, H - e, col, 0, Shader.TileMode.CLAMP)); c.drawRect(0, H - e, W, H, p);
            p.setShader(null);
            String what = (!camBusy.isEmpty() ? "CAM" : "") + (!camBusy.isEmpty() && mic ? " + " : "") + (mic ? "MIC" : "");
            p.setTypeface(l.mono); p.setTextSize(10 * dp); p.setTextAlign(Paint.Align.CENTER); p.setColor(RED);
            c.drawText("NETWATCH · " + what + " IN USE", W / 2, H - 14 * dp, p);
            postInvalidateDelayed(50);
        }
    }

    // ================================================================== overlays
    static FrameLayout top;                                         // the open overlay, if any

    static boolean closeTop() {
        if (top == null) return false;
        final View v = top; top = null;
        v.animate().alpha(0).translationY(v.getHeight() * 0.04f).setDuration(160).withEndAction(new Runnable() { public void run() {
            if (v.getParent() instanceof ViewGroup) ((ViewGroup) v.getParent()).removeView(v);
        } }).start();
        return true;
    }

    /** a full-screen dark layer with a big light title and a shell prompt; returns the content column */
    static LinearLayout layer(final MetroStart s, String title, String prompt) {
        closeTop();
        HudLauncher l = s.l;
        float dp = l.getResources().getDisplayMetrics().density;
        FrameLayout f = new FrameLayout(l);
        f.setBackgroundColor(0xF2050608);
        f.setClickable(true);
        ScrollView sv = new ScrollView(l);
        sv.setVerticalScrollBarEnabled(false);
        sv.setOverScrollMode(View.OVER_SCROLL_NEVER);
        LinearLayout col = new LinearLayout(l);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(Math.round(20 * dp), Math.round(56 * dp), Math.round(20 * dp), Math.round(32 * dp));
        TextView t = new TextView(l);
        t.setText(title); t.setTextColor(Metro.TEXT); t.setTypeface(MetroShade.light);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 48); t.setIncludeFontPadding(false);
        col.addView(t);
        TextView pr = new TextView(l);
        pr.setText("tn@" + Build.MODEL.toLowerCase(Locale.ROOT).replace(' ', '-') + ":~$ " + prompt);
        pr.setTextColor(Metro.ACCENT); pr.setTypeface(l.mono); pr.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        pr.setPadding(0, Math.round(6 * dp), 0, Math.round(18 * dp));
        col.addView(pr);
        sv.addView(col);
        f.addView(sv, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        s.view.addView(f, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        f.setAlpha(0); f.setTranslationY(24 * dp);
        f.animate().alpha(1).translationY(0).setDuration(220).setInterpolator(new android.view.animation.DecelerateInterpolator(2f)).start();
        MetroFx.both(f, MetroFx.SHEET);
        top = f;
        return col;
    }

    static TextView text(Context c, String s, float sp, int col, android.graphics.Typeface tf) {
        TextView t = new TextView(c);
        t.setText(s); t.setTextColor(col); t.setTypeface(tf); t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        return t;
    }

    // ---------------------------------------------------------------- quickhacks
    static final String[][] HACKS = {
        {"short circuit", "torch on / off", "2"},
        {"sonic shock", "ringer: sound / vibrate", "2"},
        {"system reset", "do not disturb on / off", "3"},
        {"reboot optics", "auto brightness on / off", "2"},
        {"cyberpsychosis", "auto-rotate on / off", "3"},
        {"ping", "wi-fi networks", "1"},
        {"contagion", "bluetooth devices", "1"},
        {"breach protocol", "termux command line", "4"},
    };

    static boolean torchOn;
    static android.hardware.camera2.CameraManager.TorchCallback torchCb;

    static void quickhacks(final MetroStart s) {
        final HudLauncher l = s.l;
        final float dp = l.getResources().getDisplayMetrics().density;
        trackTorch(l);
        LinearLayout col = layer(s, "quickhack", "hack --list --ram 8");
        for (int i = 0; i < HACKS.length; i++) {
            final int k = i;
            final LinearLayout row = new LinearLayout(l);
            row.setOrientation(LinearLayout.VERTICAL);
            row.setPadding(Math.round(12 * dp), Math.round(10 * dp), Math.round(12 * dp), Math.round(10 * dp));
            row.setBackgroundColor(0xFF0B0C12);
            LinearLayout line = new LinearLayout(l);
            line.setOrientation(LinearLayout.HORIZONTAL);
            TextView name = text(l, HACKS[i][0], 20, Metro.TEXT, MetroShade.semi);
            line.addView(name, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            line.addView(text(l, "RAM " + HACKS[i][2], 11, Metro.ACCENT, l.mono));
            row.addView(line);
            row.addView(text(l, HACKS[i][1] + state(l, k), 12, Metro.SUB, l.mono));
            final View bar = new View(l);
            bar.setBackgroundColor(Metro.ACCENT);
            bar.setPivotX(0); bar.setScaleX(0);
            LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Math.round(2 * dp));
            blp.topMargin = Math.round(6 * dp);
            row.addView(bar, blp);
            row.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
                MetroFx.both(v, MetroFx.TICK);
                bar.animate().scaleX(1).setDuration(450).setInterpolator(new android.view.animation.DecelerateInterpolator()).withEndAction(new Runnable() { public void run() {
                    hack(s, k);
                } }).start();
            } });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.bottomMargin = Math.round(6 * dp);
            col.addView(row, lp);
        }
        daemons(s, col);
    }

    /** Termux daemons under the quickhacks: the snippets, and your ~/.shortcuts scripts */
    static void daemons(final MetroStart s, LinearLayout col) {
        final HudLauncher l = s.l;
        float dp = l.getResources().getDisplayMetrics().density;
        TextView h = text(l, "daemons \u00b7 termux", 26, Metro.TEXT, MetroShade.light);
        h.setPadding(0, Math.round(18 * dp), 0, Math.round(8 * dp));
        col.addView(h);
        java.util.ArrayList<String[]> L = new java.util.ArrayList<String[]>();
        for (String[] sn : TermuxKit.SNIPPETS) L.add(sn);
        L.add(new String[]{"your scripts", "everything in ~/.shortcuts", null, "list"});
        for (final String[] sn : L) {
            LinearLayout row = new LinearLayout(l);
            row.setOrientation(LinearLayout.VERTICAL);
            row.setPadding(Math.round(12 * dp), Math.round(8 * dp), Math.round(12 * dp), Math.round(8 * dp));
            row.setBackgroundColor(0xFF0B0C12);
            row.addView(text(l, "$ " + sn[0], 16, Metro.TEXT, l.mono));
            row.addView(text(l, sn[1] + ("session".equals(sn[3]) ? " \u00b7 opens Termux" : ""), 11, Metro.SUB, l.mono));
            row.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
                MetroFx.both(v, MetroFx.TICK);
                if ("list".equals(sn[3])) TermuxKit.scripts(l); else TermuxKit.runAndShow(l, sn);
            } });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.bottomMargin = Math.round(4 * dp);
            col.addView(row, lp);
        }
    }

    static String state(Context c, int k) {
        try {
            switch (k) {
                case 0: return torchOn ? " · on" : " · off";
                case 1: {
                    int m = ((android.media.AudioManager) c.getSystemService(Context.AUDIO_SERVICE)).getRingerMode();
                    return m == android.media.AudioManager.RINGER_MODE_NORMAL ? " · sound" : m == android.media.AudioManager.RINGER_MODE_VIBRATE ? " · vibrate" : " · silent";
                }
                case 2: {
                    android.app.NotificationManager nm = (android.app.NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
                    return nm.getCurrentInterruptionFilter() > android.app.NotificationManager.INTERRUPTION_FILTER_ALL ? " · on" : " · off";
                }
                case 3: return android.provider.Settings.System.getInt(c.getContentResolver(), android.provider.Settings.System.SCREEN_BRIGHTNESS_MODE, 0) == 1 ? " · on" : " · off";
                case 4: return android.provider.Settings.System.getInt(c.getContentResolver(), android.provider.Settings.System.ACCELEROMETER_ROTATION, 0) == 1 ? " · on" : " · off";
            }
        } catch (Throwable ignored) { }
        return "";
    }

    static void trackTorch(Context c) {
        if (torchCb != null) return;
        try {
            android.hardware.camera2.CameraManager cm = (android.hardware.camera2.CameraManager) c.getSystemService(Context.CAMERA_SERVICE);
            torchCb = new android.hardware.camera2.CameraManager.TorchCallback() {
                @Override public void onTorchModeChanged(String id, boolean enabled) { torchOn = enabled; }
            };
            cm.registerTorchCallback(torchCb, new android.os.Handler(android.os.Looper.getMainLooper()));
        } catch (Throwable ignored) { }
    }

    static String flashId(android.hardware.camera2.CameraManager cm) throws Exception {
        for (String id : cm.getCameraIdList()) {
            Boolean f = cm.getCameraCharacteristics(id).get(android.hardware.camera2.CameraCharacteristics.FLASH_INFO_AVAILABLE);
            if (f != null && f) return id;
        }
        return null;
    }

    static void hack(MetroStart s, int k) {
        HudLauncher l = s.l;
        android.content.ContentResolver cr = l.getContentResolver();
        try {
            switch (k) {
                case 0: {
                    android.hardware.camera2.CameraManager cm = (android.hardware.camera2.CameraManager) l.getSystemService(Context.CAMERA_SERVICE);
                    String id = flashId(cm);
                    if (id != null) cm.setTorchMode(id, !torchOn);
                    break;
                }
                case 1: {
                    android.media.AudioManager am = (android.media.AudioManager) l.getSystemService(Context.AUDIO_SERVICE);
                    am.setRingerMode(am.getRingerMode() == android.media.AudioManager.RINGER_MODE_NORMAL ? android.media.AudioManager.RINGER_MODE_VIBRATE : android.media.AudioManager.RINGER_MODE_NORMAL);
                    break;
                }
                case 2: {
                    android.app.NotificationManager nm = (android.app.NotificationManager) l.getSystemService(Context.NOTIFICATION_SERVICE);
                    if (!nm.isNotificationPolicyAccessGranted()) { s.startIntent(new Intent(android.provider.Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS)); break; }
                    boolean dnd = nm.getCurrentInterruptionFilter() > android.app.NotificationManager.INTERRUPTION_FILTER_ALL;
                    nm.setInterruptionFilter(dnd ? android.app.NotificationManager.INTERRUPTION_FILTER_ALL : android.app.NotificationManager.INTERRUPTION_FILTER_PRIORITY);
                    break;
                }
                case 3: case 4: {
                    if (!android.provider.Settings.System.canWrite(l)) {
                        s.startIntent(new Intent(android.provider.Settings.ACTION_MANAGE_WRITE_SETTINGS, android.net.Uri.parse("package:" + l.getPackageName())));
                        break;
                    }
                    String key = k == 3 ? android.provider.Settings.System.SCREEN_BRIGHTNESS_MODE : android.provider.Settings.System.ACCELEROMETER_ROTATION;
                    android.provider.Settings.System.putInt(cr, key, android.provider.Settings.System.getInt(cr, key, 0) == 1 ? 0 : 1);
                    break;
                }
                case 5: s.startIntent(new Intent("android.settings.panel.action.WIFI")); break;
                case 6: s.startIntent(new Intent(android.provider.Settings.ACTION_BLUETOOTH_SETTINGS)); break;
                case 7: closeTop(); new Rofi(l, "$ ").show(); return;
            }
            MetroFx.pattern(l, MetroFx.HACK);
        } catch (Throwable e) { l.toast("hack failed: " + e.getClass().getSimpleName()); }
        closeTop();
        s.refresh();
    }

    // ---------------------------------------------------------------- ripperdoc
    static void ripperdoc(MetroStart s) {
        HudLauncher l = s.l;
        float dp = l.getResources().getDisplayMetrics().density;
        LinearLayout col = layer(s, "ripperdoc", "cyberware --diagnose");
        Intent b = l.registerReceiver(null, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
        HudRenderer.Data d = HudBus.data;
        // battery: health, cycles (API 34 extra), charge counter
        if (b != null) {
            int h = b.getIntExtra(android.os.BatteryManager.EXTRA_HEALTH, 0);
            String hs = h == android.os.BatteryManager.BATTERY_HEALTH_GOOD ? "good" : h == android.os.BatteryManager.BATTERY_HEALTH_OVERHEAT ? "overheat"
                    : h == android.os.BatteryManager.BATTERY_HEALTH_DEAD ? "dead" : h == android.os.BatteryManager.BATTERY_HEALTH_COLD ? "cold" : "unknown";
            int cyc = b.getIntExtra("android.os.extra.CYCLE_COUNT", -1);
            int lv = b.getIntExtra(android.os.BatteryManager.EXTRA_LEVEL, -1), sc = b.getIntExtra(android.os.BatteryManager.EXTRA_SCALE, 100);
            float wear = cyc > 0 ? Math.min(1, cyc / 800f) : 0;
            slot(l, col, dp, "power cell", "battery · " + hs + (cyc > 0 ? " · " + cyc + " cycles" : "") + " · " + (lv * 100 / Math.max(1, sc)) + "%",
                    1 - wear, h == android.os.BatteryManager.BATTERY_HEALTH_GOOD && wear < 0.6f ? "OK" : "WORN");
            try {                                              // charge counter scaled to a full charge
                android.os.BatteryManager bm = (android.os.BatteryManager) l.getSystemService(Context.BATTERY_SERVICE);
                long cc = bm.getLongProperty(android.os.BatteryManager.BATTERY_PROPERTY_CHARGE_COUNTER);
                if (cc > 0 && lv > 0) slot(l, col, dp, "cell capacity", String.format(Locale.US, "about %d mAh when full", cc / 10 / lv), 1 - wear, "OK");
            } catch (Throwable ignored) { }
        }
        try {
            android.hardware.camera2.CameraManager cm = (android.hardware.camera2.CameraManager) l.getSystemService(Context.CAMERA_SERVICE);
            slot(l, col, dp, "kiroshi optics", cm.getCameraIdList().length + " cameras online", 1, "OK");
        } catch (Throwable ignored) { }
        try {
            android.hardware.SensorManager sm = (android.hardware.SensorManager) l.getSystemService(Context.SENSOR_SERVICE);
            slot(l, col, dp, "sensory array", sm.getSensorList(android.hardware.Sensor.TYPE_ALL).size() + " sensors", 1, "OK");
        } catch (Throwable ignored) { }
        try {                                                       // the display: resolution and refresh rate
            android.view.Display dsp = ((android.view.WindowManager) l.getSystemService(Context.WINDOW_SERVICE)).getDefaultDisplay();
            android.util.DisplayMetrics m = new android.util.DisplayMetrics(); dsp.getRealMetrics(m);
            slot(l, col, dp, "optic nerve", m.widthPixels + " \u00d7 " + m.heightPixels + " \u00b7 " + Math.round(dsp.getRefreshRate()) + " Hz \u00b7 " + m.densityDpi + " dpi", 1, "OK");
        } catch (Throwable ignored) { }
        col.addView(text(l, "live readouts (power, memory, storage, thermal, uptime) are in the sys sheet", 11, DIM, l.mono));
    }

    static void slot(HudLauncher l, LinearLayout col, float dp, String name, String info, float cond, String tag) {
        LinearLayout row = new LinearLayout(l);
        row.setOrientation(LinearLayout.VERTICAL);
        row.setPadding(0, Math.round(8 * dp), 0, Math.round(10 * dp));
        LinearLayout line = new LinearLayout(l);
        line.addView(text(l, name, 20, Metro.TEXT, MetroShade.light), new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        int tc = "OK".equals(tag) || "PEAK".equals(tag) ? GREEN : "WORN".equals(tag) || "LOW".equals(tag) ? AMBER : RED;
        line.addView(text(l, "[" + tag + "]", 12, tc, l.mono));
        row.addView(line);
        row.addView(text(l, info, 12, Metro.SUB, l.mono));
        final float c = Math.max(0, Math.min(1, cond));
        final int bc = tc;
        View meter = new View(l) {                                   // htop-style condition ticks
            final Paint p = new Paint();
            @Override protected void onDraw(Canvas cv) {
                int n = 32; float w = getWidth() / (float) n;
                for (int i = 0; i < n; i++) {
                    p.setColor(i < Math.round(c * n) ? bc : 0xFF15161E);
                    cv.drawRect(i * w, 0, i * w + w * 0.6f, getHeight(), p);
                }
            }
        };
        LinearLayout.LayoutParams mlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Math.round(6 * dp));
        mlp.topMargin = Math.round(6 * dp);
        row.addView(meter, mlp);
        col.addView(row);
    }

    // ---------------------------------------------------------------- braindance
    static void braindance(MetroStart s) {
        HudLauncher l = s.l;
        float dp = l.getResources().getDisplayMetrics().density;
        LinearLayout col = layer(s, "braindance", "bd --replay 24h");
        long[] t0 = new long[1];
        ArrayList<float[]> pts = points(l, t0);
        if (pts.size() < 2) {
            col.addView(text(l, "recording… a point every 10 min while the screen is on. come back in an hour.", 13, Metro.SUB, l.mono));
            return;
        }
        col.addView(new Replay(l, pts, t0[0]), new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Math.round(420 * dp)));
        col.addView(text(l, "drag across to scrub · gaps are screen-off time", 11, DIM, l.mono));
    }

    static final class Replay extends View {
        final ArrayList<float[]> pts; final long base;
        final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        final HudLauncher l; final float dp;
        float scrub = -1;

        Replay(HudLauncher l, ArrayList<float[]> pts, long base) {
            super(l); this.l = l; this.pts = pts; this.base = base; dp = l.getResources().getDisplayMetrics().density;
        }

        @Override public boolean onTouchEvent(MotionEvent e) {
            getParent().requestDisallowInterceptTouchEvent(true);
            scrub = Math.max(0, Math.min(1, e.getX() / getWidth()));
            if (e.getActionMasked() == MotionEvent.ACTION_DOWN) MetroFx.both(this, MetroFx.TICK);
            invalidate();
            return true;
        }

        @Override protected void onDraw(Canvas c) {
            float W = getWidth(), lane = (getHeight() - 40 * dp) / 3f;
            String[] names = {"battery %", "temp °C", "net kB/s"};
            int[] cols = {GREEN, AMBER, Metro.ACCENT};
            for (int k = 0; k < 3; k++) {
                float top = k * (lane + 8 * dp), bot = top + lane - 14 * dp;
                float mn = Float.MAX_VALUE, mx = -Float.MAX_VALUE;
                for (float[] q : pts) { float v = q[k + 1]; if (!Float.isNaN(v)) { mn = Math.min(mn, v); mx = Math.max(mx, v); } }
                if (k == 0) { mn = 0; mx = 100; }
                if (mx <= mn) mx = mn + 1;
                p.setStyle(Paint.Style.FILL); p.setColor(0xFF0B0C12); c.drawRect(0, top, W, bot, p);
                p.setTypeface(l.mono); p.setTextSize(10 * dp); p.setTextAlign(Paint.Align.LEFT); p.setColor(DIM);
                c.drawText(names[k] + String.format(Locale.US, "  %.0f–%.0f", mn, mx), 0, bot + 12 * dp, p);
                Path path = new Path(); boolean pen = false; float lastT = -1;
                for (float[] q : pts) {
                    float v = q[k + 1];
                    if (Float.isNaN(v)) { pen = false; continue; }
                    float x = q[0] / BD_SPAN * W, y = bot - (v - mn) / (mx - mn) * (bot - top - 4 * dp);
                    if (!pen || q[0] - lastT > 2.5f * BD_STEP) path.moveTo(x, y); else path.lineTo(x, y);
                    pen = true; lastT = q[0];
                }
                p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(1.6f * dp); p.setColor(cols[k]); c.drawPath(path, p);
                p.setStyle(Paint.Style.FILL);
            }
            if (scrub >= 0) {
                float x = scrub * W;
                p.setColor(Metro.TEXT); c.drawRect(x - dp * 0.5f, 0, x + dp * 0.5f, getHeight() - 30 * dp, p);
                float[] best = null; float bd = Float.MAX_VALUE, at = scrub * BD_SPAN;
                for (float[] q : pts) if (Math.abs(q[0] - at) < bd) { bd = Math.abs(q[0] - at); best = q; }
                if (best != null) {
                    long ago = (long) (BD_SPAN - best[0]) / 60000;
                    String s = "-" + (ago / 60) + "h " + (ago % 60) + "m · " + Math.round(best[1]) + "% · "
                            + (Float.isNaN(best[2]) ? "--" : String.format(Locale.US, "%.1f°C", best[2])) + " · " + Math.round(best[3]) + " kB/s";
                    p.setTextSize(12 * dp); p.setColor(Metro.ACCENT); p.setTextAlign(Paint.Align.CENTER);
                    c.drawText(s, Math.max(p.measureText(s) / 2, Math.min(W - p.measureText(s) / 2, x)), getHeight() - 8 * dp, p);
                }
            } else {
                p.setTextSize(10 * dp); p.setColor(DIM); p.setTextAlign(Paint.Align.LEFT); c.drawText("-24h", 0, getHeight() - 8 * dp, p);
                p.setTextAlign(Paint.Align.RIGHT); c.drawText("now", W, getHeight() - 8 * dp, p);
            }
        }
    }
}
