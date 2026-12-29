package com.tokyonight.hud.live;

import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.graphics.Canvas;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.os.BatteryManager;
import android.os.Handler;
import android.os.Looper;
import android.service.dreams.DreamService;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;

/**
 * Charging screen saver (Samsung: Settings › Display › Screen saver › TN-HUD): a nightstand at night and a desk
 * deck by day (DreamFace). The room's light picks the brightness and, when it is dark, the night face; face down
 * or in a pocket (proximity) the screen goes black. Tap: full brightness for ten seconds (a notification opens
 * after the unlock, the music keys act); swipe up or press back to leave. Redrawn once a minute, or each second
 * while it is bright; nothing runs that wouldn't run anyway (no GPS, no network).
 */
public class HudDream extends DreamService implements SensorEventListener {
    final Handler h = new Handler(Looper.getMainLooper());
    DreamFace face;
    LifeFace life;
    PathFace paths;
    PlantFace plant; WheelFace wheel; MovementFace movement;
    long lifeNext = 1000;
    int faceOverride = -1;                                        // -1 = pref dsFaceMode, 0 = clock, 1 = life, 2 = paths, 3 = plant, 4 = circles, 5 = movement
    boolean active;
    String[] chargeCache; long chargeAt;

    /** the Life face now: always, or by day (not at night, in a dark room or in quiet hours) */
    boolean lifeNow() {
        if (faceOverride >= 0) return faceOverride == 1;
        int m = Prefs.of(this).getInt("dsFaceMode", 0);
        return m == 2 || (m == 1 && !dark() && !Learn.quiet(this, System.currentTimeMillis()));
    }

    /** the Paths face now (PathFace): always (4), or by day (3) */
    boolean pathsNow() {
        if (faceOverride >= 0) return faceOverride == 2;
        int m = Prefs.of(this).getInt("dsFaceMode", 0);
        return m == 4 || (m == 3 && !dark() && !Learn.quiet(this, System.currentTimeMillis()));
    }
    /** the Plant face now: always (6), or by night, when the others keep the nightstand (5) */
    boolean plantNow() {
        if (faceOverride >= 0) return faceOverride == 3;
        int m = Prefs.of(this).getInt("dsFaceMode", 0);
        return m == 6 || m == 5 && (dark() || Learn.quiet(this, System.currentTimeMillis()));
    }
    /** circles (7) or the movement (8): which is on, 0 none */
    int drawnNow() { int m = Prefs.of(this).getInt("dsFaceMode", 0); return faceOverride >= 0 ? faceOverride >= 4 ? faceOverride : 0 : m == 7 ? 4 : m == 8 ? 5 : 0; }
    View view;
    SensorManager sm;
    float lux = -1; boolean near;
    long brightUntil;

    final Runnable tick = new Runnable() { public void run() {
        if (!active) return;
        if (view != null) view.invalidate();
        applyBrightness();
        if (near && Prefs.of(HudDream.this).getBoolean("dsPocket", true)) return;   // zero wakeups while covered
        long now = System.currentTimeMillis();
        h.postDelayed(this, lifeNow() || pathsNow() || plantNow() || drawnNow() > 0 ? lifeNext : now < brightUntil ? 1000 : sunrise() > 0 ? 10000 : 60000 - now % 60000 + 50);
    } };

    boolean dark() { return lux >= 0 && lux < 3; }

    /** 0..1 over the 15 minutes before the alarm (and 5 after): the wake light's level; 0 otherwise */
    float sunrise() {
        if (!Prefs.of(this).getBoolean("dsSunrise", true)) return 0;
        long al = Moments.nextAlarm(this), left = al - System.currentTimeMillis();
        if (al <= 0 || left > 15 * 60000L || left < -5 * 60000L) return 0;
        return Math.max(0.02f, Math.min(1, 1 - left / (15 * 60000f)));
    }

    void applyBrightness() {
        try {
            WindowManager.LayoutParams lp = getWindow().getAttributes();
            float b = System.currentTimeMillis() < brightUntil ? 1f : dark() ? 0.01f : lux >= 0 && lux < 40 ? 0.08f : -1f;
            float s = near ? 0 : sunrise();
            if (s > 0 && b >= 0) b = Math.max(b, 0.02f + 0.68f * s * s);   // the wake light: slow at first, like dawn
            if (lp.screenBrightness != b) { lp.screenBrightness = b; getWindow().setAttributes(lp); }
        } catch (Throwable ignored) { }
    }

    /** {"78%", "1h 20m" or "full" or "--", "24.8 W · 34°", wear, smart-overnight/desk line, "24.8"} — cached 30 s */
    String[] charge() {
        long now = System.currentTimeMillis();
        if (chargeCache != null && now - chargeAt < 30000L) return chargeCache;
        chargeAt = now;
        String a = "--%", b = "--", w = null, wear = null, desk = null, wNum = "0";
        Intent bi = registerReceiver(null, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
        try {
            int lvl = bi.getIntExtra(BatteryManager.EXTRA_LEVEL, -1), sc = bi.getIntExtra(BatteryManager.EXTRA_SCALE, 100);
            int pct = lvl >= 0 && sc > 0 ? Math.round(100f * lvl / sc) : -1;
            if (pct >= 0) a = pct + "%";
            BatteryManager bm = (BatteryManager) getSystemService(Context.BATTERY_SERVICE);
            try {
                long t = android.os.Build.VERSION.SDK_INT >= 28 ? bm.computeChargeTimeRemaining() : -1;
                if (t > 0) { long mm = t / 60000; b = mm >= 60 ? (mm / 60) + "h " + (mm % 60) + "m" : mm + " min"; }
                else if (pct >= 100) b = "full";
            } catch (Throwable ignored) { }
            float volts = bi.getIntExtra(BatteryManager.EXTRA_VOLTAGE, 0) / 1000f, temp = bi.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) / 10f;
            int ua = bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CURRENT_NOW);
            float watts = Math.abs(ua) / 1e6f * volts;
            if (Math.abs(ua) > 1000 && Math.abs(ua) < 20000000) {
                w = String.format(java.util.Locale.US, "%.1f W", watts);
                wNum = String.format(java.util.Locale.US, "%.1f", watts);
            }
            if (temp > 0) w = (w == null ? "" : w + " \u00b7 ") + String.format(java.util.Locale.US, "%.1f\u00b0C", temp) + (temp >= 40 ? " \u00b7 HOT" : "");
            int cyc = bi.getIntExtra("android.os.extra.CYCLE_COUNT", -1);
            long cc = bm.getLongProperty(BatteryManager.BATTERY_PROPERTY_CHARGE_COUNTER);
            if (cyc > 0 || (cc > 0 && pct > 0)) wear = (cyc > 0 ? cyc + " CYCLES" : "") + (cc > 0 && pct > 0 ? (cyc > 0 ? " \u00b7 " : "") + "ABOUT " + (cc / 10 / pct) + " MAH WHEN FULL" : "");
            boolean smart = Prefs.of(this).getBoolean("batOvernight", false);
            int guard = -1;
            try { guard = android.provider.Settings.Global.getInt(getContentResolver(), "protect_battery", -1); } catch (Throwable ignored) { }
            long al = Moments.nextAlarm(this);
            if (smart && al > now && al - now < 16 * 3600_000L) {
                String alHm = new java.text.SimpleDateFormat(android.text.format.DateFormat.is24HourFormat(this) ? "HH:mm" : "h:mm", java.util.Locale.getDefault()).format(new java.util.Date(al));
                desk = (guard == 1 ? "SMART HOLD 80% \u203a " : "TOP-UP 100% BY ") + alHm;
            } else if (guard == 1) {
                desk = "80% CHARGE GUARD ACTIVE";
            } else if (volts > 0) {
                desk = String.format(java.util.Locale.US, "%.2f V \u00b7 %d MA", volts, Math.round(Math.abs(ua) / 1000f));
            }
        } catch (Throwable ignored) { }
        return chargeCache = new String[]{a, b, w, wear, desk, wNum};
    }

    @Override public void onAttachedToWindow() {
        super.onAttachedToWindow();
        setInteractive(true);                                     // taps peek and act; swipe up or back leaves
        setFullscreen(true);
        setScreenBright(false);
        face = new DreamFace(this);
        life = new LifeFace(this);
        int fm = Prefs.of(this).getInt("dsFaceMode", 0);
        if (fm == 3 || fm == 4) paths = new PathFace(this);
        view = new View(this) {
            float y0, x0;
            @Override protected void onDraw(Canvas c) {
                c.drawColor(0xFF000000);
                if (near && Prefs.of(HudDream.this).getBoolean("dsPocket", true)) return;   // face down: nothing lit
                if (paths != null && pathsNow()) lifeNext = paths.draw(c, getWidth(), getHeight(), dark() && System.currentTimeMillis() >= brightUntil);
                else if (drawnNow() > 0) {
                    boolean dim = dark() && System.currentTimeMillis() >= brightUntil;
                    if (drawnNow() == 4) { if (wheel == null) wheel = new WheelFace(HudDream.this); lifeNext = wheel.draw(c, getWidth(), getHeight(), dim); }
                    else { if (movement == null) movement = new MovementFace(HudDream.this); lifeNext = movement.draw(c, getWidth(), getHeight(), dim); }
                }
                else if (plantNow()) { if (plant == null) plant = new PlantFace(HudDream.this); lifeNext = plant.draw(c, getWidth(), getHeight(), dark() && System.currentTimeMillis() >= brightUntil); }
                else if (lifeNow()) lifeNext = life.draw(c, getWidth(), getHeight(), dark() && System.currentTimeMillis() >= brightUntil);
                else {
                    String[] ch = charge();
                    face.draw(c, getWidth(), getHeight(), HudBus.data, dark() && System.currentTimeMillis() >= brightUntil, ch);
                    drawTelemetryFrame(c, getWidth(), getHeight(), ch, dark() && System.currentTimeMillis() >= brightUntil);
                }
                float s = sunrise();
                if (s > 0) {                                      // dawn from the bottom of the screen: deep red, then amber, then warm white
                    int col = s < 0.4f ? 0xFFB3343F : s < 0.8f ? 0xFFFF9E64 : 0xFFFFE3B0;
                    android.graphics.Paint gp = new android.graphics.Paint();
                    gp.setShader(new android.graphics.RadialGradient(getWidth() / 2f, getHeight() * 1.05f, getHeight() * (0.4f + 0.7f * s),
                            (Math.round(230 * s) << 24) | (col & 0xFFFFFF), 0, android.graphics.Shader.TileMode.CLAMP));
                    c.drawRect(0, 0, getWidth(), getHeight(), gp);
                }
            }
            @Override public boolean onTouchEvent(MotionEvent e) {
                if (e.getActionMasked() == MotionEvent.ACTION_DOWN) { x0 = e.getX(); y0 = e.getY(); return true; }
                if (e.getActionMasked() == MotionEvent.ACTION_UP) {
                    float dp0 = getResources().getDisplayMetrics().density;
                    float dx = e.getX() - x0, dy = e.getY() - y0;
                    if (y0 - e.getY() > 160 * dp0) { finish(); return true; }   // swipe up: leave
                    if (Math.abs(dx) > 96 * dp0 && Math.abs(dx) > 1.5f * Math.abs(dy)) {   // swipe sideways: cycle CLOCK / LIFE / PATHS
                        int curF = drawnNow() > 0 ? drawnNow() : plantNow() ? 3 : pathsNow() ? 2 : lifeNow() ? 1 : 0;
                        faceOverride = (curF + (dx < 0 ? 1 : 5)) % 6;
                        if (faceOverride == 2 && paths == null) paths = new PathFace(HudDream.this);
                        brightUntil = System.currentTimeMillis() + 10000;
                        h.removeCallbacks(tick); h.post(tick);
                        return true;
                    }
                    boolean wasBright = System.currentTimeMillis() < brightUntil;
                    brightUntil = System.currentTimeMillis() + 10000;
                    chargeAt = 0;                                         // refresh telemetry on tap
                    if (paths != null && pathsNow()) paths.tap(e.getX(), e.getY(), getWidth(), getHeight());   // Paths: a new target where you touched
                    else if (lifeNow()) life.tap(e.getX(), e.getY(), getWidth(), getHeight());   // Life: an R-pentomino where you touched
                    else if (drawnNow() == 4) { if (wheel != null) wheel.next(); }        // another walk
                    else if (drawnNow() == 5) { if (movement != null) movement.tap(); }
                    else if (plantNow()) { }
                    else if (wasBright) face.tap(e.getX(), e.getY(), new Runnable() { public void run() { finish(); } });   // acting needs a bright screen first
                    h.removeCallbacks(tick); h.post(tick);
                }
                return true;
            }
        };
        view.setBackgroundColor(0xFF000000);
        setContentView(view);
    }

    @Override public void onDreamingStarted() {
        super.onDreamingStarted();
        active = true;
        sm = (SensorManager) getSystemService(SENSOR_SERVICE);
        if (sm != null) {
            Sensor l = sm.getDefaultSensor(Sensor.TYPE_LIGHT), p = sm.getDefaultSensor(Sensor.TYPE_PROXIMITY);
            if (l != null) sm.registerListener(this, l, SensorManager.SENSOR_DELAY_NORMAL);
            if (p != null) sm.registerListener(this, p, SensorManager.SENSOR_DELAY_NORMAL);
        }
        h.post(tick);
    }

    @Override public void onSensorChanged(SensorEvent e) {
        if (!active) return;
        boolean was = dark(), wasNear = near;
        if (e.sensor.getType() == Sensor.TYPE_LIGHT) lux = e.values[0];
        else near = e.values[0] < Math.min(3f, e.sensor.getMaximumRange());
        if (was != dark() || wasNear != near) {
            applyBrightness();
            if (view != null) view.invalidate();
            if (wasNear && !near) { h.removeCallbacks(tick); h.post(tick); }
        }
    }

    @Override public void onAccuracyChanged(Sensor s, int a) { }

    /** Faint corner framing ticks + razor-thin wattage/charge progress bar (cyan -> green 80% -> amber >38 C, burn-in safe) */
    private void drawTelemetryFrame(Canvas c, int W, int H, String[] ch, boolean dimMode) {
        if (W <= 0 || H <= 0) return;
        float dp0 = getResources().getDisplayMetrics().density;
        float[] orb = LockHome.orbitPx(System.currentTimeMillis(), dp0);
        android.graphics.Paint p = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
        int al = dimMode ? 55 : 135;
        float pad = 18 * dp0, arm = 12 * dp0;
        p.setStyle(android.graphics.Paint.Style.STROKE);
        p.setStrokeWidth(Math.max(1f, 1.2f * dp0));
        p.setColor((al << 24) | (HomeData.CYAN & 0xFFFFFF));
        float l = pad + orb[0], r = W - pad + orb[0], t = pad + orb[1], b = H - pad + orb[1];
        c.drawLine(l, t + arm, l, t, p); c.drawLine(l, t, l + arm, t, p);
        c.drawLine(r - arm, t, r, t, p); c.drawLine(r, t, r, t + arm, p);
        c.drawLine(l, b - arm, l, b, p); c.drawLine(l, b, l + arm, b, p);
        c.drawLine(r - arm, b, r, b, p); c.drawLine(r, b, r, b - arm, p);

        // Razor-thin charge progress bar near bottom
        BatteryGuard.Telemetry tel = BatteryGuard.read(this);
        if (tel.level >= 0) {
            boolean cap80 = BatteryGuard.isProtect80(this);
            int barCol = (!Float.isNaN(tel.tempC) && tel.tempC >= 38f) ? HomeData.ORANGE
                    : (cap80 && tel.level >= 80) ? HomeData.GREEN : HomeData.CYAN;
            float bw = W - 2 * pad, by = H - 28 * dp0 + orb[1];
            p.setStyle(android.graphics.Paint.Style.FILL);
            p.setColor(((dimMode ? 35 : 70) << 24) | 0x242B42);
            c.drawRect(l, by, l + bw, by + 2 * dp0, p);
            p.setColor(((dimMode ? 95 : 210) << 24) | (barCol & 0xFFFFFF));
            c.drawRect(l, by, l + bw * Math.max(0.02f, Math.min(1f, tel.level / 100f)), by + 2 * dp0, p);
        }
    }

    void stopAll() { active = false; h.removeCallbacks(tick); if (sm != null) sm.unregisterListener(this); }

    @Override public void onDreamingStopped() { stopAll(); super.onDreamingStopped(); }

    @Override public void onDetachedFromWindow() { stopAll(); super.onDetachedFromWindow(); }
}
