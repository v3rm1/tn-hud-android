package com.tokyonight.hud.live;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONObject;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.util.Iterator;
import java.util.Map;

/**
 * Obsidian Vault Config Snapshot: exports and restores TN-HUD preferences, X-T50 film recipes,
 * snippets, VIPs, AppCaps, and routines to <Vault.ROOT>/Backups/tnhud-snapshot.json so obsync
 * versions the entire launcher setup. Sensitive location coordinates and clipboard history are excluded.
 */
final class SnapshotSync {
    private SnapshotSync() { }

    static File file() { return new File(new File(Vault.ROOT, "Backups"), "tnhud-snapshot.json"); }

    private static boolean excluded(String k) {
        if (k == null) return true;
        return k.startsWith("clip") || k.startsWith("plLat") || k.startsWith("plLon")
                || k.startsWith("plWifi") || k.startsWith("spot_") || k.startsWith("fx_")
                || k.contains("Token") || k.contains("Key") || k.equals("scratchDraft");
    }

    static String exportSnapshot(Context c) {
        if (c == null) return "No context";
        try {
            File f = file();
            File dir = f.getParentFile();
            if (dir != null && !dir.exists()) dir.mkdirs();
            SharedPreferences sp = Prefs.of(c);
            JSONObject root = new JSONObject();
            root.put("exportedAt", Vault.now());
            JSONObject prefs = new JSONObject();
            int count = 0;
            for (Map.Entry<String, ?> e : sp.getAll().entrySet()) {
                String k = e.getKey();
                Object v = e.getValue();
                if (excluded(k) || v == null) continue;
                JSONObject item = new JSONObject();
                if (v instanceof Boolean) { item.put("t", "b"); item.put("v", v); }
                else if (v instanceof Integer) { item.put("t", "i"); item.put("v", v); }
                else if (v instanceof Long) { item.put("t", "l"); item.put("v", v); }
                else if (v instanceof Float) { item.put("t", "f"); item.put("v", ((Float) v).doubleValue()); }
                else if (v instanceof String) { item.put("t", "s"); item.put("v", v); }
                else continue;
                prefs.put(k, item);
                count++;
            }
            root.put("prefs", prefs);
            FileOutputStream out = new FileOutputStream(f);
            out.write(root.toString(2).getBytes("UTF-8"));
            out.close();
            return "Exported " + count + " keys to Backups/tnhud-snapshot.json";
        } catch (Throwable t) {
            return "Snapshot export failed: " + t.getMessage();
        }
    }

    static String restoreSnapshot(Context c) {
        if (c == null) return "No context";
        try {
            File f = file();
            if (!f.exists()) return "No Backups/tnhud-snapshot.json found in Obsidian vault";
            byte[] buf = new byte[(int) Math.min(f.length(), 1_048_576)];
            FileInputStream in = new FileInputStream(f);
            int n = in.read(buf); in.close();
            JSONObject root = new JSONObject(new String(buf, 0, Math.max(0, n), "UTF-8"));
            JSONObject prefs = root.optJSONObject("prefs");
            if (prefs == null) return "Snapshot file has no prefs object";
            SharedPreferences.Editor ed = Prefs.of(c).edit();
            int count = 0;
            Iterator<String> it = prefs.keys();
            while (it.hasNext()) {
                String k = it.next();
                if (excluded(k)) continue;
                JSONObject item = prefs.optJSONObject(k);
                if (item == null) continue;
                String t = item.optString("t", "");
                if ("b".equals(t)) ed.putBoolean(k, item.optBoolean("v"));
                else if ("i".equals(t)) ed.putInt(k, item.optInt("v"));
                else if ("l".equals(t)) ed.putLong(k, item.optLong("v"));
                else if ("f".equals(t)) ed.putFloat(k, (float) item.optDouble("v"));
                else if ("s".equals(t)) ed.putString(k, item.optString("v"));
                else continue;
                count++;
            }
            ed.apply();
            return "Restored " + count + " keys from " + root.optString("exportedAt", "snapshot");
        } catch (Throwable t) {
            return "Snapshot restore failed: " + t.getMessage();
        }
    }

    static void showSheet(final Context c) {
        if (c == null) return;
        File f = file();
        String status = f.exists()
                ? "Snapshot exists (" + (f.length() / 1024) + " KB) in Backups/tnhud-snapshot.json.\nLocations & clipboard are always excluded."
                : "No snapshot in Obsidian vault yet.\nExport saves settings, film recipes, snippets, VIPs, and AppCaps.";
        new Glass(c, true, null).message("Vault Config Snapshot", status, new String[]{"Close", "Restore", "Export"}, new Glass.Pick() {
            public void on(int w) {
                if (w == 2) Metro.toast(c, exportSnapshot(c));
                else if (w == 1) {
                    new Glass(c, true, null).message("Confirm Restore", "Overwrite current TN-HUD settings from Backups/tnhud-snapshot.json?", new String[]{"Cancel", "Restore"}, new Glass.Pick() {
                        public void on(int w2) { if (w2 == 1) Metro.toast(c, restoreSnapshot(c)); }
                    }).show();
                }
            }
        }).show();
    }
}
