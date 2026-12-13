package com.tokyonight.hud.live;

import android.content.Context;
import android.hardware.camera2.CameraCharacteristics;
import android.hardware.camera2.CameraManager;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;

/**
 * 5-level hardware Torch strength slider (API 33+ CameraManager.turnOnTorchWithStrengthLevel, replacing One UI's
 * Quick Settings flashlight dimmer) plus an SOS Morse signal mode.
 */
final class TorchSheet {
    private TorchSheet() { }

    static volatile boolean sosOn;
    static Handler hh;
    static synchronized Handler H() { if (hh == null) hh = new Handler(Looper.getMainLooper()); return hh; }
    static final int[] SOS_MS = {180, 180, 180, 180, 180, 420, 540, 180, 540, 180, 540, 420, 180, 180, 180, 180, 180, 1200};

    static String backFlashId(CameraManager cm) {
        try {
            for (String id : cm.getCameraIdList()) {
                CameraCharacteristics cc = cm.getCameraCharacteristics(id);
                Boolean flash = cc.get(CameraCharacteristics.FLASH_INFO_AVAILABLE);
                Integer lens = cc.get(CameraCharacteristics.LENS_FACING);
                if (Boolean.TRUE.equals(flash) && (lens == null || lens == CameraCharacteristics.LENS_FACING_BACK)) return id;
            }
        } catch (Throwable ignored) { }
        return null;
    }

    static int maxLevel(CameraManager cm, String id) {
        if (Build.VERSION.SDK_INT < 33 || id == null) return 1;
        try {
            Integer m = cm.getCameraCharacteristics(id).get(CameraCharacteristics.FLASH_INFO_STRENGTH_MAXIMUM_LEVEL);
            return m == null ? 1 : Math.max(1, m);
        } catch (Throwable t) { return 1; }
    }

    static void setLevel(Context c, int pct) {
        stopSos(c);
        try {
            CameraManager cm = (CameraManager) c.getSystemService(Context.CAMERA_SERVICE);
            String id = backFlashId(cm);
            if (id == null) { Metro.toast(c, "No flash found"); return; }
            if (pct <= 0) { cm.setTorchMode(id, false); return; }
            int max = maxLevel(cm, id);
            if (Build.VERSION.SDK_INT >= 33 && max > 1) {
                int lvl = Math.max(1, Math.min(max, Math.round(max * pct / 100f)));
                cm.turnOnTorchWithStrengthLevel(id, lvl);
            } else {
                cm.setTorchMode(id, true);
            }
        } catch (Throwable t) { Metro.toast(c, "Torch unavailable"); }
    }

    static void startSos(final Context c) {
        stopSos(c);
        sosOn = true;
        final CameraManager cm = (CameraManager) c.getSystemService(Context.CAMERA_SERVICE);
        final String id = backFlashId(cm);
        if (id == null) { sosOn = false; return; }
        final int[] step = {0};
        H().post(new Runnable() { public void run() {
            if (!sosOn) return;
            boolean on = (step[0] % 2) == 0;
            try { cm.setTorchMode(id, on); } catch (Throwable ignored) { }
            int wait = SOS_MS[step[0]];
            step[0] = (step[0] + 1) % SOS_MS.length;
            H().postDelayed(this, wait);
        } });
    }

    static void stopSos(Context c) {
        if (!sosOn) return;
        sosOn = false;
        if (hh != null) hh.removeCallbacksAndMessages(null);
        try {
            CameraManager cm = (CameraManager) c.getSystemService(Context.CAMERA_SERVICE);
            String id = backFlashId(cm);
            if (id != null) cm.setTorchMode(id, false);
        } catch (Throwable ignored) { }
    }

    static void show(final Context c) {
        String[] items = {
            "Off", "20% (low)", "40%", "60%", "80%", "100% (max)",
            sosOn ? "Stop SOS signal" : "SOS Morse signal"
        };
        final int[] pcts = {0, 20, 40, 60, 80, 100, -1};
        new Glass(c, true, null).list("Torch strength", "TORCH", items, -1, new Glass.Pick() { public void on(int w) {
            if (w < 0 || w >= pcts.length) return;
            if (pcts[w] < 0) {
                if (sosOn) { stopSos(c); Metro.toast(c, "SOS stopped"); }
                else { startSos(c); Metro.toast(c, "SOS running"); }
            } else {
                setLevel(c, pcts[w]);
                Metro.toast(c, pcts[w] == 0 ? "Torch off" : "Torch " + pcts[w] + "%");
            }
        } }).show();
    }
}
