package com.tokyonight.hud.live;

import android.content.Context;
import android.graphics.PixelFormat;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/**
 * Desk Lift-to-Glance (pref "deskGlance", default false):
 * When enabled in Routines, listens passively to the accelerometer in ShadeService.
 * After resting flat on a desk (|z| > 9.0 for >= 3 s), lifting the phone (z < 6.5 and y > 4.0)
 * flashes a 3-second ultra-dim pure-#000000 time + battery + VIP unread peek overlay.
 */
final class DeskGlance implements SensorEventListener {
    private static DeskGlance inst;
    private final ShadeService svc;
    private SensorManager sm;
    private long flatSince, lastGlanceAt;
    private View overlay;
    private final Handler h = new Handler(Looper.getMainLooper());
    private final Runnable hideRun = new Runnable() { public void run() { hide(); } };

    private DeskGlance(ShadeService s) { this.svc = s; }

    static void sync(ShadeService s) {
        if (s == null) return;
        boolean on = Prefs.of(s).getBoolean("deskGlance", false);
        if (on) {
            if (inst == null) { inst = new DeskGlance(s); inst.start(); }
        } else {
            stop();
        }
    }

    static void stop() {
        if (inst != null) { inst.teardown(); inst = null; }
    }

    private void start() {
        try {
            sm = (SensorManager) svc.getSystemService(Context.SENSOR_SERVICE);
            Sensor acc = sm != null ? sm.getDefaultSensor(Sensor.TYPE_ACCELEROMETER) : null;
            if (acc != null) sm.registerListener(this, acc, SensorManager.SENSOR_DELAY_NORMAL);
        } catch (Throwable ignored) { }
    }

    private void teardown() {
        hide();
        try { if (sm != null) sm.unregisterListener(this); } catch (Throwable ignored) { }
    }

    @Override public void onSensorChanged(SensorEvent e) {
        float y = e.values[1], z = e.values[2];
        long now = System.currentTimeMillis();
        if (Math.abs(z) > 9.0f && Math.abs(y) < 2.2f) {
            if (flatSince == 0) flatSince = now;
        } else if (flatSince > 0 && now - flatSince >= 3000L && z < 6.8f && y > 3.8f) {
            flatSince = 0;
            if (now - lastGlanceAt > 12_000L) {
                lastGlanceAt = now;
                show();
            }
        } else if (Math.abs(z) < 7.5f) {
            flatSince = 0;
        }
    }

    @Override public void onAccuracyChanged(Sensor s, int a) { }

    private void show() {
        hide();
        try {
            WindowManager wm = (WindowManager) svc.getSystemService(Context.WINDOW_SERVICE);
            if (wm == null) return;
            float dp = svc.getResources().getDisplayMetrics().density;
            LinearLayout box = new LinearLayout(svc);
            box.setOrientation(LinearLayout.VERTICAL);
            box.setGravity(Gravity.CENTER);
            box.setBackgroundColor(0xFF000000);
            int pad = Math.round(28 * dp);
            box.setPadding(pad, pad, pad, pad);

            String hm = new SimpleDateFormat("HH:mm", Locale.getDefault()).format(new Date());
            TextView clk = new TextView(svc);
            clk.setText(hm);
            clk.setTextColor(0xAAFFFFFF);
            clk.setTextSize(54f);
            clk.setTypeface(MetroShade.light);
            box.addView(clk);

            int vipN = 0;
            for (int i = 0; i < Link.nTitle.length; i++) if (Vip.is(svc, Link.nTitle[i])) vipN++;
            int bat = HudBus.data != null ? HudBus.data.battery : -1;
            String subTxt = (bat >= 0 ? bat + "%" : "")
                    + (vipN > 0 ? "  \u00b7  \u2605 " + vipN + " VIP" : "  \u00b7  " + Link.nKey.length + " ALERTS");
            String trip = FlightRail.activeStrip(svc, HudBus.data);
            if (trip != null) subTxt = trip + "\n" + subTxt;
            TextView sub = new TextView(svc);
            sub.setText(subTxt);
            sub.setTextColor(Metro.ACCENT);
            sub.setTextSize(12f);
            sub.setGravity(Gravity.CENTER);
            sub.setTypeface(MetroShade.mono(svc));
            sub.setPadding(0, Math.round(8 * dp), 0, 0);
            box.addView(sub);

            box.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { hide(); } });

            WindowManager.LayoutParams lp = new WindowManager.LayoutParams(
                    WindowManager.LayoutParams.MATCH_PARENT,
                    WindowManager.LayoutParams.MATCH_PARENT,
                    ShadeService.TYPE_OVERLAY,
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                    PixelFormat.OPAQUE);
            lp.screenBrightness = 0.04f;
            wm.addView(box, lp);
            overlay = box;
            h.postDelayed(hideRun, 3000L);
        } catch (Throwable ignored) { }
    }

    private void hide() {
        h.removeCallbacks(hideRun);
        if (overlay != null) {
            try {
                WindowManager wm = (WindowManager) svc.getSystemService(Context.WINDOW_SERVICE);
                if (wm != null) wm.removeViewImmediate(overlay);
            } catch (Throwable ignored) { }
            overlay = null;
        }
    }
}
