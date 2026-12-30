package com.tokyonight.hud.live;

import android.content.SharedPreferences;

import org.json.JSONObject;

import java.util.Iterator;
import java.util.Map;

/**
 * Settings export / import as typed JSON. Leaves out location (city, coordinates, live-location state),
 * cached data (space weather, cloud, forecasts), diagnostics, counters and one-off flags. What TN-HUD has learnt
 * (places, trips, sleep, habits, the junk filter's words, Wi-Fi and cell maps, climbing) and the recorded paths go in
 * too unless the Backup card's "Include what TN-HUD learnt" is off (pref bkLearnt).
 */
final class Backup {
    static final String[] SKIP_EXACT = {"city", "cityQuery", "lat", "lon", "liveloc", "obsLat", "obsLon", "swUpd", "kp", "bz", "swV", "xr", "xrMax",
            "xrMaxAt", "scR", "scS", "scG", "kpSeries", "kpFc", "kpFcAt", "cloudT", "cloudV", "cmdTap", "vPage", "uiTab", "uiTabV", "lastUnlock", "unlCount", "unlDay", "wgId", "wgLabel", "wgLabelPending"};
    static final String[] SKIP_PREFIX = {"pl_", "plL_", "plDay_", "plNow", "plNamed", "plLog", "plW", "plAcc_", "pfWas", "wk", "cmStop", "cmLeftAt", "ltList", "askQs", "askQlast", "awQs", "bgTexts", "slList", "trPast", "nfLog", "igLog", "rtMade", "dg_", "asked_", "alLast", "steps", "lc_", "lf_", "lt_", "oqDone", "oqRest", "oqNo", "fcChoice", "gsDay", "fsDay_", "psDay", "psN", "psWait", "hmStale", "rsLog", "tsLog", "tsDay", "tsWon", "lkLen", "dsPlant", "btLog", "nmLog", "nmAt"};

    static final String[] LEARNT = {"lnAB", "lnAcc", "lnBat", "lnBed", "lnWake", "lnSleepN", "lnOffAt", "lnDrain", "lnLeft", "lnTrip_", "lnNo_", "lnNx_", "lnTapX",
            "lnQ_", "mfUse", "mfLast", "lnRq", "lnWords", "lnDocs", "lnPlaceNames", "lnHc", "lfDwell_", "lfVisits_", "lfLast_", "lfRhythm_", "lfPlaces", "lfTrips",
            "snCells_", "snCellPlaces", "snDead", "flWifi_", "flWifiPlaces", "flSaved", "flMiss_", "trElev", "trHcElev_", "stepLog", "plVisits", "plLeave_", "psSeen", "dnLog", "kpLog", "lnZ_"};

    /** the app's own data files (not caches): people, money, focus, notes log, plays, rooms, summits, explored places, Steam and BGG lists, key library, signal log */
    static final String[] DATA_FILES = {"people.tsv", "people_pulse.tsv", "money.txt", "focus.tsv", "notelog.tsv", "plays.tsv", "rooms.tsv", "summits.txt", "explored.txt", "steam.tsv", "bgg.tsv", "keylib.tsv", "signal.tsv"};
    static final long MAX_FILE = 1024 * 1024L;

    /** the name of a data file a backup may carry and restore: one of DATA_FILES, or a recipe as "recipes/<id>.json" */
    static boolean fileOk(String name) {
        if (name == null) return false;
        for (String k : DATA_FILES) if (k.equals(name)) return true;
        return name.matches("recipes/[A-Za-z0-9_-]{1,64}\\.json");
    }

    interface Pass { void on(char[] pw); }

    static final String SEAL = "TNHUD-AES1:";

    static boolean sealed(String s) { return s != null && s.startsWith(SEAL); }

    /** AES-256-GCM with a key from the password (PBKDF2-HMAC-SHA256, 210,000 rounds, a random 16-byte salt) */
    static javax.crypto.SecretKey key(char[] pw, byte[] salt) throws Exception {
        javax.crypto.SecretKeyFactory f = javax.crypto.SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256");
        byte[] k = f.generateSecret(new javax.crypto.spec.PBEKeySpec(pw, salt, 210000, 256)).getEncoded();
        return new javax.crypto.spec.SecretKeySpec(k, "AES");
    }

    static String seal(String json, char[] pw) throws Exception {
        java.security.SecureRandom r = new java.security.SecureRandom();
        byte[] salt = new byte[16], iv = new byte[12]; r.nextBytes(salt); r.nextBytes(iv);
        javax.crypto.Cipher c = javax.crypto.Cipher.getInstance("AES/GCM/NoPadding");
        c.init(javax.crypto.Cipher.ENCRYPT_MODE, key(pw, salt), new javax.crypto.spec.GCMParameterSpec(128, iv));
        byte[] ct = c.doFinal(json.getBytes("UTF-8"));
        byte[] all = new byte[16 + 12 + ct.length];
        System.arraycopy(salt, 0, all, 0, 16); System.arraycopy(iv, 0, all, 16, 12); System.arraycopy(ct, 0, all, 28, ct.length);
        return SEAL + android.util.Base64.encodeToString(all, android.util.Base64.NO_WRAP);
    }

    static String open(String sealed, char[] pw) throws Exception {
        byte[] all = android.util.Base64.decode(sealed.substring(SEAL.length()).trim(), android.util.Base64.NO_WRAP);
        if (all.length < 29) throw new IllegalArgumentException("short");
        byte[] salt = java.util.Arrays.copyOfRange(all, 0, 16), iv = java.util.Arrays.copyOfRange(all, 16, 28);
        javax.crypto.Cipher c = javax.crypto.Cipher.getInstance("AES/GCM/NoPadding");
        c.init(javax.crypto.Cipher.DECRYPT_MODE, key(pw, salt), new javax.crypto.spec.GCMParameterSpec(128, iv));
        return new String(c.doFinal(all, 28, all.length - 28), "UTF-8");
    }

    static boolean learnt(String k) { for (String p : LEARNT) if (k.startsWith(p)) return true; return false; }

    static boolean skip(String k) {
        for (String s : SKIP_EXACT) if (s.equals(k)) return true;
        for (String p : SKIP_PREFIX) if (k.startsWith(p)) return true;
        return false;
    }

    static String export(android.content.Context c, SharedPreferences sp) {
        try {
            JSONObject root = new JSONObject(), p = new JSONObject();
            boolean withLearnt = sp.getBoolean("bkLearnt", true);
            for (Map.Entry<String, ?> e : sp.getAll().entrySet()) {
                if (skip(e.getKey()) || e.getValue() == null || (!withLearnt && learnt(e.getKey()))) continue;
                Object v = e.getValue();
                String t = v instanceof Boolean ? "b" : v instanceof Integer ? "i" : v instanceof Long ? "l" : v instanceof Float ? "f" : v instanceof String ? "s" : null;
                if (t == null) continue;
                JSONObject o = new JSONObject();
                o.put("t", t);
                o.put("v", v instanceof Float ? (double) (Float) v : v);
                p.put(e.getKey(), o);
            }
            root.put("app", "tn-hud-live");
            root.put("format", 1);
            root.put("prefs", p);
            if (withLearnt) {                                     // the recorded paths, as their text
                JSONObject tr = new JSONObject();
                java.io.File[] fs = new java.io.File(c.getFilesDir(), "tracks").listFiles();
                if (fs != null) for (java.io.File f : fs) {
                    tr.put(f.getName(), Disk.text(f));
                }
                root.put("tracks", tr);
            }
            if (withLearnt) {                                     // your own data files (people, money, recipes, ...), as their text
                JSONObject fl = new JSONObject();
                for (String k : DATA_FILES) putFile(c, fl, k);
                java.io.File[] rs = new java.io.File(c.getFilesDir(), "recipes").listFiles();
                if (rs != null) for (java.io.File r : rs) putFile(c, fl, "recipes/" + r.getName());
                if (fl.length() > 0) root.put("files", fl);
            }
            return root.toString(2);
        } catch (Exception e) { Incidents.fail(c, "backup export", e); return "{}"; }
    }

    private static void putFile(android.content.Context c, JSONObject into, String name) {
        try {
            java.io.File f = new java.io.File(c.getFilesDir(), name);
            if (fileOk(name) && f.isFile() && f.length() <= MAX_FILE) into.put(name, Disk.text(f));
        } catch (Exception e) { Incidents.fail(c, "backup " + name, e); }
    }

    /** returns how many settings were applied; throws on a file that isn't a TN-HUD backup */
    static int apply(android.content.Context c, SharedPreferences sp, String json) throws Exception {
        JSONObject root = new JSONObject(json);
        if (!"tn-hud-live".equals(root.optString("app"))) throw new Exception("not a TN-HUD settings file");
        JSONObject p = root.getJSONObject("prefs");
        SharedPreferences.Editor ed = sp.edit();
        int n = 0;
        for (Iterator<String> it = p.keys(); it.hasNext(); ) {
            String k = it.next();
            if (skip(k)) continue;
            JSONObject o = p.optJSONObject(k);
            if (o == null) continue;
            String t = o.optString("t");
            if ("b".equals(t)) ed.putBoolean(k, o.getBoolean("v"));
            else if ("i".equals(t)) ed.putInt(k, o.getInt("v"));
            else if ("l".equals(t)) ed.putLong(k, o.getLong("v"));
            else if ("f".equals(t)) ed.putFloat(k, (float) o.getDouble("v"));
            else if ("s".equals(t)) ed.putString(k, o.getString("v"));
            else continue;
            n++;
        }
        ed.apply();
        JSONObject tr = root.optJSONObject("tracks");
        if (tr != null) {
            java.io.File d = new java.io.File(c.getFilesDir(), "tracks"); d.mkdirs();
            for (Iterator<String> it = tr.keys(); it.hasNext(); ) {
                String k = it.next();
                if (!k.matches("\\d+\\.trk")) continue;
                java.io.FileOutputStream o = new java.io.FileOutputStream(new java.io.File(d, k)); o.write(tr.getString(k).getBytes("UTF-8")); o.close();
                n++;
            }
            Tracker.cache = null;
        }
        JSONObject fl = root.optJSONObject("files");
        if (fl != null) for (Iterator<String> it = fl.keys(); it.hasNext(); ) {
            String k = it.next();
            if (!fileOk(k)) continue;                                 // only the known names: a backup can't write anywhere else
            java.io.File f = new java.io.File(c.getFilesDir(), k);
            f.getParentFile().mkdirs();
            Disk.write(f, fl.getString(k));
            n++;
        }
        Morph.use = null; Learn.ab = null; Habits.words = null; Habits.places = null;   // read again from what came back
        return n;
    }
}
