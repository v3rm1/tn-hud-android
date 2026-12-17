package com.tokyonight.hud.watchapp;

import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothSocket;
import android.os.Handler;
import android.os.Looper;

import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.io.PrintWriter;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Galaxy Watch 6 -> S24 Ultra Bluetooth RFCOMM client.
 * Connects to TN-HUD Live's WatchServer over paired Bluetooth without Play Services.
 */
final class WatchBridge {
    static final UUID SERVICE_UUID = UUID.fromString("7a2f1c90-4b8e-4d21-9e6a-0c8b20771001");
    private static final ExecutorService EXEC = Executors.newSingleThreadExecutor();
    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    interface Callback {
        void onResult(JSONObject resp, String err);
    }

    static void send(final JSONObject payload, final Callback cb) {
        EXEC.execute(new Runnable() {
            public void run() {
                JSONObject res = null;
                String err = null;
                BluetoothSocket sock = null;
                try {
                    BluetoothAdapter ba = BluetoothAdapter.getDefaultAdapter();
                    if (ba == null || !ba.isEnabled()) {
                        err = "Bluetooth off";
                    } else {
                        Set<BluetoothDevice> bonded = ba.getBondedDevices();
                        if (bonded == null || bonded.isEmpty()) {
                            err = "No paired phone";
                        } else {
                            for (BluetoothDevice dev : bonded) {
                                try {
                                    BluetoothSocket s = dev.createRfcommSocketToServiceRecord(SERVICE_UUID);
                                    s.connect();
                                    sock = s;
                                    break;
                                } catch (Throwable ignored) { }
                            }
                            if (sock == null) {
                                err = "S24 Ultra bridge offline";
                            } else {
                                PrintWriter out = new PrintWriter(new OutputStreamWriter(sock.getOutputStream(), "UTF-8"), true);
                                BufferedReader in = new BufferedReader(new InputStreamReader(sock.getInputStream(), "UTF-8"));
                                out.println(payload.toString());
                                String line = in.readLine();
                                if (line != null && !line.trim().isEmpty()) {
                                    res = new JSONObject(line.trim());
                                } else {
                                    err = "Empty reply";
                                }
                            }
                        }
                    }
                } catch (Throwable t) {
                    err = t.getMessage() != null ? t.getMessage() : "BT error";
                } finally {
                    try { if (sock != null) sock.close(); } catch (Throwable ignored) { }
                }
                final JSONObject fRes = res;
                final String fErr = err;
                MAIN.post(new Runnable() {
                    public void run() { if (cb != null) cb.onResult(fRes, fErr); }
                });
            }
        });
    }

    static void command(String cmd, Callback cb) {
        JSONObject j = new JSONObject();
        try { j.put("cmd", cmd); } catch (Throwable ignored) { }
        send(j, cb);
    }

    static void commandArg(String cmd, String key, String val, Callback cb) {
        JSONObject j = new JSONObject();
        try { j.put("cmd", cmd); j.put(key, val); } catch (Throwable ignored) { }
        send(j, cb);
    }
}
