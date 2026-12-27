package com.tokyonight.hud.live;

import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.content.Context;
import android.content.Intent;
import android.provider.Settings;

import java.util.ArrayList;
import java.util.Set;

/**
 * Bluetooth Device Quick Sheet (hold BT tile in MetroShade): lists connected devices with live battery %
 * from Devices.connected(), lets you toggle HeadEq, 1-tap connect/disconnect paired devices via Shizuku,
 * or open Bluetooth settings.
 */
final class BtSheet {
    private BtSheet() { }

    static void show(final Context c) {
        final ArrayList<String> labels = new ArrayList<String>();
        final ArrayList<Runnable> acts = new ArrayList<Runnable>();
        final ArrayList<String> seen = new ArrayList<String>();

        try {
            for (final Devices.D dv : Devices.connected()) {
                seen.add(dv.name);
                String bat = dv.battery >= 0 ? "  ·  " + dv.battery + "%" : "";
                labels.add(dv.name + bat + "  [CONNECTED]");
                acts.add(new Runnable() { public void run() {
                    if (Priv.ready() && dv.addr != null && !dv.addr.isEmpty()) {
                        Bg.thread(new Runnable() { public void run() {
                            Priv.run("cmd bluetooth_manager disconnect " + dv.addr + " 2>&1");
                        } }).start();
                        Metro.toast(c, "Disconnecting " + dv.name + "…");
                    } else openSettings(c);
                } });
            }
        } catch (Throwable ignored) { }

        boolean eqOn = Prefs.bool(c, "hqOn", false);
        labels.add("Headphone AutoEq: " + (eqOn ? "ON (tap to disable)" : "OFF (tap to enable)"));
        acts.add(new Runnable() { public void run() {
            boolean next = !Prefs.bool(c, "hqOn", false);
            Prefs.of(c).edit().putBoolean("hqOn", next).apply();
            Metro.toast(c, next ? "Headphone EQ enabled" : "Headphone EQ off");
        } });

        try {
            BluetoothAdapter ba = BluetoothAdapter.getDefaultAdapter();
            if (ba != null && ba.isEnabled()) {
                Set<BluetoothDevice> bonded = ba.getBondedDevices();
                if (bonded != null) for (final BluetoothDevice d : bonded) {
                    String nm = d.getName();
                    if (nm == null || nm.isEmpty() || seen.contains(nm)) continue;
                    labels.add(nm + "  [CONNECT]");
                    acts.add(new Runnable() { public void run() {
                        if (Priv.ready()) {
                            Bg.thread(new Runnable() { public void run() {
                                Priv.run("cmd bluetooth_manager connect " + d.getAddress() + " 2>&1");
                            } }).start();
                            Metro.toast(c, "Connecting " + d.getName() + "…");
                        } else openSettings(c);
                    } });
                }
            }
        } catch (Throwable ignored) { }

        labels.add("Bluetooth settings…");
        acts.add(new Runnable() { public void run() { openSettings(c); } });

        try {
            new Glass(c, true, null).list("Bluetooth", "DEVICES", labels.toArray(new String[0]), -1, new Glass.Pick() { public void on(int w) {
                if (w >= 0 && w < acts.size()) acts.get(w).run();
            } }).show();
        } catch (Throwable t) { openSettings(c); }
    }

    private static void openSettings(Context c) {
        if (ShadeService.instance != null) try { ShadeService.instance.close(); } catch (Throwable ignored) { }
        try { c.startActivity(new Intent(Settings.ACTION_BLUETOOTH_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); }
        catch (Throwable ignored) { }
    }
}
