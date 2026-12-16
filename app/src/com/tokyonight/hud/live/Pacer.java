package com.tokyonight.hud.live;

import android.content.Context;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.VibrationEffect;
import android.os.Vibrator;

/**
 * Pocket Haptic Cadence & Interval Pacer:
 *   - Screen-off vibration metronome for running cadence (160/170/175/180/185 SPM)
 *     or HIIT intervals (40s work / 20s rest, 30s / 15s) with zero audio ducking.
 */
final class Pacer {
    private Pacer() { }

    private static Handler h;
    private static Handler mainH() {
        if (h == null && Looper.getMainLooper() != null) h = new Handler(Looper.getMainLooper());
        return h;
    }
    private static volatile boolean running;
    private static volatile String activeLabel = "";
    private static Runnable loop;

    static boolean running() { return running; }
    static String label() { return activeLabel; }

    static void stop(Context c) {
        running = false;
        activeLabel = "";
        if (loop != null && mainH() != null) { mainH().removeCallbacks(loop); loop = null; }
        if (c != null) Metro.toast(c, "Haptic Pacer stopped");
    }

    static void startCadence(final Context c, final int spm) {
        stop(null);
        running = true;
        activeLabel = spm + " SPM";
        final long intervalMs = Math.max(250L, Math.round(60_000.0 / spm));
        final Context app = c.getApplicationContext();
        loop = new Runnable() {
            int beat = 0;
            public void run() {
                if (!running) return;
                buzz(app, (beat++ % 4 == 0) ? 35 : 18, (beat % 4 == 1) ? 210 : 120);
                if (mainH() != null) mainH().postDelayed(this, intervalMs);
            }
        };
        if (mainH() != null) mainH().post(loop);
        Metro.toast(c, "Haptic Pacer ON: " + spm + " SPM");
    }

    static void startInterval(final Context c, final int workSec, final int restSec) {
        stop(null);
        running = true;
        activeLabel = workSec + "s/" + restSec + "s HIIT";
        final Context app = c.getApplicationContext();
        loop = new Runnable() {
            boolean work = true;
            public void run() {
                if (!running) return;
                if (work) {
                    buzzPattern(app, new long[]{0, 120, 80, 120});   // double pulse = WORK
                    if (mainH() != null) mainH().postDelayed(this, workSec * 1000L);
                } else {
                    buzzPattern(app, new long[]{0, 260});            // single long pulse = REST
                    if (mainH() != null) mainH().postDelayed(this, restSec * 1000L);
                }
                work = !work;
            }
        };
        if (mainH() != null) mainH().post(loop);
        Metro.toast(c, "HIIT Pacer ON: " + workSec + "s work / " + restSec + "s rest");
    }

    static void showSheet(final Context c) {
        String[] items = running
                ? new String[]{"\u25a0 STOP PACER (" + activeLabel + ")", "Cadence: 165 SPM", "Cadence: 175 SPM", "Cadence: 180 SPM", "HIIT: 40s work / 20s rest", "HIIT: 30s work / 15s rest"}
                : new String[]{"Cadence: 165 SPM", "Cadence: 175 SPM", "Cadence: 180 SPM", "HIIT: 40s work / 20s rest", "HIIT: 30s work / 15s rest"};
        final boolean wasRun = running;
        new Glass(c, true, null).list("Haptic Pacer", running ? "ACTIVE · " + activeLabel : "SCREEN-OFF BUZZ", items, -1, new Glass.Pick() {
            public void on(int w) {
                int idx = wasRun ? w - 1 : w;
                if (wasRun && w == 0) { stop(c); return; }
                if (idx == 0) startCadence(c, 165);
                else if (idx == 1) startCadence(c, 175);
                else if (idx == 2) startCadence(c, 180);
                else if (idx == 3) startInterval(c, 40, 20);
                else if (idx == 4) startInterval(c, 30, 15);
            }
        }).show();
    }

    private static void buzz(Context c, long ms, int amp) {
        try {
            Vibrator v = (Vibrator) c.getSystemService(Context.VIBRATOR_SERVICE);
            if (v == null) return;
            if (Build.VERSION.SDK_INT >= 26) v.vibrate(VibrationEffect.createOneShot(ms, amp));
            else v.vibrate(ms);
        } catch (Throwable ignored) { }
    }

    private static void buzzPattern(Context c, long[] pat) {
        try {
            Vibrator v = (Vibrator) c.getSystemService(Context.VIBRATOR_SERVICE);
            if (v == null) return;
            if (Build.VERSION.SDK_INT >= 26) v.vibrate(VibrationEffect.createWaveform(pat, -1));
            else v.vibrate(pat, -1);
        } catch (Throwable ignored) { }
    }
}
