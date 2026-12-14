package com.tokyonight.hud.live;

import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.content.Context;
import android.content.Intent;
import android.media.AudioDeviceInfo;
import android.media.AudioManager;
import android.provider.Settings;

import java.util.ArrayList;
import java.util.Set;

/**
 * Tokyo Night Media Output / Bluetooth audio switcher sheet (replaces One UI's rounded Media Output popup).
 * Lists active output, connected/paired Bluetooth audio devices with live battery % from Devices, and Phone speaker.
 */
final class MediaOut {
    private MediaOut() { }

    static String activeOutput(Context c) {
        try {
            AudioManager am = (AudioManager) c.getSystemService(Context.AUDIO_SERVICE);
            if (am == null) return "Phone speaker";
            for (AudioDeviceInfo d : am.getDevices(AudioManager.GET_DEVICES_OUTPUTS)) {
                int t = d.getType();
                if (t == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP || t == AudioDeviceInfo.TYPE_BLE_HEADSET || t == AudioDeviceInfo.TYPE_BLE_SPEAKER) {
                    CharSequence pn = d.getProductName();
                    if (pn != null && pn.length() > 0) return pn.toString();
                }
            }
        } catch (Throwable ignored) { }
        return "Phone speaker";
    }

    static void show(final Context c) {
        final ArrayList<String> labels = new ArrayList<String>();
        final ArrayList<Runnable> acts = new ArrayList<Runnable>();
        String active = activeOutput(c);
        labels.add("Active: " + active + " (" + Ops.mediaVol(c) + ")");
        acts.add(new Runnable() { public void run() { openSystemOutput(c); } });
        if (Link.mAllPkg.length >= 2) {
            for (int i = 0; i < Link.mAllPkg.length && i < Link.mAllApp.length; i++) {
                final String mp = Link.mAllPkg[i], ma = Link.mAllApp[i];
                if (mp.equals(Link.mPkg)) continue;
                labels.add("Switch player: " + ma);
                acts.add(new Runnable() { public void run() { Link.pickMedia(c, mp); Metro.toast(c, "Switched controls to " + ma); } });
            }
        }

        try {
            for (final Devices.D dv : Devices.connected()) {
                String lbl = dv.name + (dv.battery >= 0 ? "  \u00b7  " + dv.battery + "%" : "") + "  [CONNECTED]";
                labels.add(lbl);
                acts.add(new Runnable() { public void run() { openSystemOutput(c); } });
            }
        } catch (Throwable ignored) { }

        try {
            BluetoothAdapter ba = BluetoothAdapter.getDefaultAdapter();
            if (ba != null && ba.isEnabled()) {
                Set<BluetoothDevice> bonded = ba.getBondedDevices();
                if (bonded != null) for (final BluetoothDevice d : bonded) {
                    String nm = d.getName();
                    if (nm == null || nm.isEmpty()) continue;
                    boolean dup = false;
                    for (String ex : labels) if (ex.startsWith(nm)) { dup = true; break; }
                    if (dup) continue;
                    labels.add(nm + "  [PAIRED]");
                    acts.add(new Runnable() { public void run() {
                        if (Priv.ready()) {
                            new Thread(new Runnable() { public void run() {
                                Priv.run("cmd bluetooth_manager connect " + d.getAddress() + " 2>&1");
                            } }).start();
                            Metro.toast(c, "Connecting " + d.getName() + "\u2026");
                        } else openBtSettings(c);
                    } });
                }
            }
        } catch (Throwable ignored) { }

        if (SleepFade.active()) {
            labels.add("Cancel sleep fade (pauses " + Day.hm(SleepFade.endAt) + ")");
            acts.add(new Runnable() { public void run() { Metro.toast(c, SleepFade.stop(c)); } });
        } else {
            labels.add("Sleep fade-out (20 min)");
            acts.add(new Runnable() { public void run() { Metro.toast(c, SleepFade.start(c, 20)); } });
        }
        labels.add("System audio output\u2026");
        acts.add(new Runnable() { public void run() { openSystemOutput(c); } });
        labels.add("Bluetooth settings\u2026");
        acts.add(new Runnable() { public void run() { openBtSettings(c); } });

        new Glass(c, true, null).list("Media output", "AUDIO", labels.toArray(new String[0]), 0, new Glass.Pick() { public void on(int w) {
            if (w >= 0 && w < acts.size()) acts.get(w).run();
        } }).show();
    }

    static void openSystemOutput(Context c) {
        try { c.startActivity(new Intent(Settings.Panel.ACTION_VOLUME).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); }
        catch (Throwable t) { openBtSettings(c); }
    }

    static void openBtSettings(Context c) {
        try { c.startActivity(new Intent(Settings.ACTION_BLUETOOTH_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); }
        catch (Throwable ignored) { }
    }
}
