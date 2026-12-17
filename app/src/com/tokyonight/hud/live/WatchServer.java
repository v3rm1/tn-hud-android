package com.tokyonight.hud.live;

import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothServerSocket;
import android.bluetooth.BluetoothSocket;
import android.content.Context;
import android.media.AudioManager;
import android.os.Vibrator;

import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.io.PrintWriter;
import java.util.Locale;
import java.util.UUID;

/**
 * S24 Ultra <-> Galaxy Watch 6 Bluetooth RFCOMM Bridge (zero GMS dependency).
 * Listens for newline-delimited JSON commands from TN-HUD WatchApp (com.tokyonight.hud.watchapp)
 * over paired Bluetooth RFCOMM and dispatches live telemetry, Privacy Kill Switch, 80%/100% Battery
 * Protect, Ringer Mode, Obsidian Voice Note, GHOST Query, Remote Shutter, and Find-Phone Ping.
 */
final class WatchServer {
    private WatchServer() { }

    static final UUID SERVICE_UUID = UUID.fromString("7a2f1c90-4b8e-4d21-9e6a-0c8b20771001");
    static final String PREF_ON = "watchBridgeOn";

    private static volatile boolean running;
    private static volatile BluetoothServerSocket serverSock;
    private static Thread acceptThread;

    static synchronized void start(final Context c) {
        if (running) return;
        if (!Prefs.of(c).getBoolean(PREF_ON, true)) return;
        final Context app = c.getApplicationContext();
        running = true;
        acceptThread = new Thread(new Runnable() {
            public void run() { loop(app); }
        }, "tnhud-watch-bt");
        acceptThread.setDaemon(true);
        acceptThread.start();
    }

    static synchronized void stop() {
        running = false;
        try { if (serverSock != null) serverSock.close(); } catch (Throwable ignored) { }
        serverSock = null;
        if (acceptThread != null) { acceptThread.interrupt(); acceptThread = null; }
    }

    private static void loop(Context c) {
        while (running) {
            try {
                BluetoothAdapter ba = BluetoothAdapter.getDefaultAdapter();
                if (ba == null || !ba.isEnabled()) {
                    Thread.sleep(15_000L);
                    continue;
                }
                BluetoothServerSocket ss = ba.listenUsingRfcommWithServiceRecord("TNHUD_WATCH", SERVICE_UUID);
                serverSock = ss;
                while (running) {
                    BluetoothSocket sock = ss.accept();
                    if (sock != null) handleClient(c, sock);
                }
            } catch (Throwable ignored) {
                try { if (serverSock != null) serverSock.close(); } catch (Throwable ignored2) { }
                serverSock = null;
                if (!running) break;
                try { Thread.sleep(10_000L); } catch (InterruptedException ie) { break; }
            }
        }
    }

    private static void handleClient(Context c, BluetoothSocket sock) {
        try {
            BufferedReader in = new BufferedReader(new InputStreamReader(sock.getInputStream(), "UTF-8"));
            PrintWriter out = new PrintWriter(new OutputStreamWriter(sock.getOutputStream(), "UTF-8"), true);
            String line;
            while (running && (line = in.readLine()) != null) {
                line = line.trim();
                if (line.isEmpty()) continue;
                JSONObject resp = dispatch(c, line);
                out.println(resp.toString());
            }
        } catch (Throwable ignored) {
        } finally {
            try { sock.close(); } catch (Throwable ignored) { }
        }
    }

    private static JSONObject dispatch(Context c, String raw) {
        String reply = "";
        try {
            JSONObject req = new JSONObject(raw);
            String cmd = req.optString("cmd", "status");
            if ("kill_social".equals(cmd)) {
                boolean killed = PrivacyShield.socialKilled(c);
                reply = killed ? PrivacyShield.restoreSocial(c) : PrivacyShield.killSocial(c);
            } else if ("battery_80".equals(cmd)) {
                reply = BatteryGuard.toggleProtect80(c);
            } else if ("ringer".equals(cmd)) {
                AudioManager am = (AudioManager) c.getSystemService(Context.AUDIO_SERVICE);
                if (am != null) {
                    int cur = am.getRingerMode();
                    int nxt = cur == AudioManager.RINGER_MODE_NORMAL ? AudioManager.RINGER_MODE_VIBRATE
                            : cur == AudioManager.RINGER_MODE_VIBRATE ? AudioManager.RINGER_MODE_SILENT
                            : AudioManager.RINGER_MODE_NORMAL;
                    am.setRingerMode(nxt);
                    reply = "Ringer: " + ringerName(nxt);
                } else {
                    reply = "Audio unavailable";
                }
            } else if ("obsidian".equals(cmd)) {
                String text = req.optString("text", "").trim();
                if (!text.isEmpty()) {
                    Vault.note(c, "[Watch] " + text, null);
                    reply = "Saved to Obsidian Notes.md";
                } else {
                    reply = "Empty note";
                }
            } else if ("ghost".equals(cmd)) {
                String q = req.optString("q", "").trim();
                if (!q.isEmpty()) {
                    String calc = AskWeb.calc(q);
                    if (calc != null) {
                        reply = calc;
                    } else {
                        String[] res = AskWeb.webSearch(q);
                        String ans = (res != null && res.length > 0 && res[0] != null) ? res[0] : "";
                        if (ans.length() > 260) ans = ans.substring(0, 260) + "\u2026";
                        reply = !ans.isEmpty() ? ans : ("Queued on phone: " + q);
                    }
                } else {
                    reply = "Empty query";
                }
            } else if ("shutter".equals(cmd)) {
                if (Priv.ready()) {
                    Priv.run("input keyevent 27");
                    reply = "Shutter fired";
                } else {
                    reply = "Shutter needs Shizuku";
                }
            } else if ("ping".equals(cmd)) {
                try {
                    Vibrator v = (Vibrator) c.getSystemService(Context.VIBRATOR_SERVICE);
                    if (v != null) v.vibrate(new long[]{0, 250, 120, 250, 120, 400}, -1);
                } catch (Throwable ignored) { }
                MetroFx.cue(c, MetroFx.PING);
                reply = "Phone pinged";
            }
        } catch (Throwable t) {
            reply = "Err: " + t.getMessage();
        }
        return statusJson(c, reply);
    }

    private static String ringerName(int mode) {
        if (mode == AudioManager.RINGER_MODE_SILENT) return "SILENT";
        if (mode == AudioManager.RINGER_MODE_VIBRATE) return "VIBRATE";
        return "LOUD";
    }

    private static JSONObject statusJson(Context c, String reply) {
        JSONObject j = new JSONObject();
        try {
            BatteryGuard.Telemetry t = BatteryGuard.read(c);
            j.put("bat", t.level);
            j.put("chg", t.charging);
            j.put("w", Float.isNaN(t.watts) ? 0.0 : Double.parseDouble(String.format(Locale.US, "%.1f", Math.abs(t.watts))));
            j.put("temp", Float.isNaN(t.tempC) ? 0.0 : Double.parseDouble(String.format(Locale.US, "%.1f", t.tempC)));
            j.put("cap80", BatteryGuard.isProtect80(c));
            j.put("kill", PrivacyShield.socialKilled(c));
            j.put("unread", Link.nKey != null ? Link.nKey.length : 0);
            AudioManager am = (AudioManager) c.getSystemService(Context.AUDIO_SERVICE);
            j.put("ringer", am != null ? ringerName(am.getRingerMode()) : "LOUD");
            if (reply != null && !reply.isEmpty()) j.put("reply", reply);
        } catch (Throwable ignored) { }
        return j;
    }
}
