package com.tokyonight.hud.live;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.media.audiofx.AudioEffect;
import android.media.audiofx.DynamicsProcessing;

import java.io.File;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * A correction curve for the headphones that are connected, from AutoEq's published measurements (github.com/jaakkopasanen/AutoEq, "GraphicEQ" files),
 * applied through Android's DynamicsProcessing pre-equaliser on 29 bands (25 Hz to 16 kHz). Off until "headphone eq on" (Ask or the dock's ask line).
 * When a Bluetooth audio device connects, its name is matched to the AutoEq index (fetched once, kept 30 days) and the curve fetched and kept; only
 * public files are requested, no data of yours goes out beyond the file's path. The curve reaches a player two ways: an effect session the player
 * offers (the OPEN_AUDIO_EFFECT_CONTROL_SESSION broadcast, as equaliser apps receive it: Rx), and one global try on session 0, which many builds
 * refuse. The status says which worked. A curve's loudest boost is taken off as preamp so a boost can't clip.
 */
final class HeadEq {
    private HeadEq() { }

    static final String BASE = "https://raw.githubusercontent.com/jaakkopasanen/AutoEq/master/results/";
    static final double[] BANDS = {25, 31.5, 40, 50, 63, 80, 100, 125, 160, 200, 250, 315, 400, 500, 630, 800, 1000, 1250, 1600, 2000, 2500, 3150, 4000, 5000, 6300, 8000, 10000, 12500, 16000};
    static final float LIMIT = 12f;                                    // dB: no band is moved further than this

    static SharedPreferences sp(Context c) { return Prefs.of(c); }
    static boolean on(Context c) { return sp(c).getBoolean("heqOn", false); }

    // ---------------------------------------------------------------- the curve (pure)

    /** "GraphicEQ: 20 -3.2; 21 -3.1; ..." as {frequency, gain} pairs, ascending */
    static ArrayList<double[]> parseGraphic(String txt) {
        ArrayList<double[]> L = new ArrayList<double[]>();
        if (txt == null) return L;
        int i = txt.indexOf(':');
        String body = i >= 0 ? txt.substring(i + 1) : txt;
        for (String part : body.split(";")) {
            String[] f = part.trim().split("\\s+");
            if (f.length < 2) continue;
            try { L.add(new double[]{Double.parseDouble(f[0]), Double.parseDouble(f[1])}); } catch (NumberFormatException ignored) { }
        }
        return L;
    }

    /** the gain at each of BANDS, interpolated on a log-frequency axis and limited to +-LIMIT; the last element is the preamp (dB, 0 or below) */
    static float[] gains(ArrayList<double[]> pts) {
        float[] g = new float[BANDS.length + 1];
        if (pts.isEmpty()) return g;
        float top = 0;
        for (int b = 0; b < BANDS.length; b++) {
            double f = BANDS[b], v;
            if (f <= pts.get(0)[0]) v = pts.get(0)[1];
            else if (f >= pts.get(pts.size() - 1)[0]) v = pts.get(pts.size() - 1)[1];
            else {
                int k = 1; while (pts.get(k)[0] < f) k++;
                double[] a = pts.get(k - 1), c = pts.get(k);
                double t = (Math.log(f) - Math.log(a[0])) / (Math.log(c[0]) - Math.log(a[0]));
                v = a[1] + t * (c[1] - a[1]);
            }
            g[b] = (float) Math.max(-LIMIT, Math.min(LIMIT, v));
            top = Math.max(top, g[b]);
        }
        g[BANDS.length] = -top;
        return g;
    }

    /** the cutoff (upper edge) of a band: the geometric mean with the next, 22 kHz for the last */
    static float cutoff(int b) { return b >= BANDS.length - 1 ? 22000f : (float) Math.sqrt(BANDS[b] * BANDS[b + 1]); }

    // ---------------------------------------------------------------- the index (pure)

    static final Pattern LINE = Pattern.compile("^- \\[(.+?)\\]\\(\\./(.+?)\\) by (.+?) on (.+)$");
    static final String[] SOURCES = {"oratory1990", "crinacle", "Rtings", "Innerfidelity", "HypetheSonics"};

    static HashSet<String> tokens(String s) {
        HashSet<String> t = new HashSet<String>();
        for (String w : s.toLowerCase(Locale.ROOT).replaceAll("\\(.*?\\)", " ").split("[^a-z0-9]+")) if (!w.isEmpty() && !w.equals("the") && !w.equals("wireless") && !w.equals("bluetooth")) t.add(w);
        return t;
    }

    /** the index line that fits a device's name best: {profile name, path, source}, or null below a 0.6 overlap of words */
    static String[] match(String index, String device) {
        HashSet<String> want = tokens(device);
        if (want.isEmpty() || index == null) return null;
        String[] best = null; double bs = 0;
        for (String ln : index.split("\n")) {
            Matcher m = LINE.matcher(ln);
            if (!m.find()) continue;
            HashSet<String> have = tokens(m.group(1));
            if (have.isEmpty()) continue;
            int inter = 0; for (String w : want) if (have.contains(w)) inter++;
            double s = inter / (double) (want.size() + have.size() - inter);
            for (int i = 0; i < SOURCES.length; i++) if (SOURCES[i].equals(m.group(3))) { s += 0.05 * (SOURCES.length - i) / SOURCES.length; break; }   // a tie goes to the better-known measurer
            if (s > bs) { bs = s; best = new String[]{m.group(1), m.group(2), m.group(3)}; }
        }
        return bs >= 0.6 ? best : null;
    }

    /** the URL of a profile's GraphicEQ file, from its index path ("crinacle/711%20in-ear/1Custom%20SA02") */
    static String url(String path) {
        String last = path.substring(path.lastIndexOf('/') + 1);
        return BASE + path + "/" + last + "%20GraphicEQ.txt";
    }

    // ---------------------------------------------------------------- applying

    static final HashMap<Integer, DynamicsProcessing> sessions = new HashMap<Integer, DynamicsProcessing>();
    static volatile float[] cur; static volatile String curName = ""; static String lastResult = "";

    static DynamicsProcessing make(int session, float[] g) {
        if (android.os.Build.VERSION.SDK_INT < 28) return null;
        DynamicsProcessing.Config cfg = new DynamicsProcessing.Config.Builder(DynamicsProcessing.VARIANT_FAVOR_FREQUENCY_RESOLUTION, 2, true, BANDS.length, false, 0, false, 0, false).build();
        DynamicsProcessing dp = new DynamicsProcessing(0, session, cfg);
        for (int b = 0; b < BANDS.length; b++) dp.setPreEqBandAllChannelsTo(b, new DynamicsProcessing.EqBand(true, cutoff(b), g[b]));
        dp.setInputGainAllChannelsTo(g[BANDS.length]);
        dp.setEnabled(true);
        return dp;
    }

    /** a player offered an effect session */
    static synchronized void open(Context c, int session) {
        if (!on(c) || cur == null || session <= 0) return;
        try {
            DynamicsProcessing old = sessions.remove(session);
            if (old != null) old.release();
            DynamicsProcessing dp = make(session, cur);
            if (dp != null) { sessions.put(session, dp); lastResult = curName + " on a player's session"; }
        } catch (Throwable t) { lastResult = "a player's session refused it (" + t.getClass().getSimpleName() + ")"; }
    }

    static synchronized void close(int session) {
        DynamicsProcessing dp = sessions.remove(session);
        if (dp != null) try { dp.release(); } catch (Throwable ignored) { }
    }

    static synchronized void releaseAll() {
        for (DynamicsProcessing dp : sessions.values()) try { dp.release(); } catch (Throwable ignored) { }
        sessions.clear();
    }

    /** the curve for the connected headphones is in hand: try the global session, and remember it for the sessions players offer */
    static synchronized void use(Context c, String name, float[] g) {
        cur = g; curName = name;
        releaseAll();
        try {
            DynamicsProcessing dp = make(0, g);
            if (dp != null) { sessions.put(0, dp); lastResult = name + " applied globally"; return; }
            lastResult = "needs Android 9 or later";
        } catch (Throwable t) { lastResult = name + ": no global effect here (" + t.getClass().getSimpleName() + "); it applies to players that offer a session"; }
    }

    static String status(Context c) {
        if (!on(c)) return "Headphone EQ is off. Say “headphone eq on”.";
        String t = sp(c).getString("heqLast", "");
        return "Headphone EQ is on. " + (curName.isEmpty() ? (t.isEmpty() ? "No headphones matched yet; it looks when Bluetooth audio connects." : t) : lastResult + (sessions.size() > 0 ? "." : ". No player has offered a session yet."));
    }

    static void off(Context c) {
        sp(c).edit().putBoolean("heqOn", false).apply();
        releaseAll(); cur = null; curName = "";
    }

    // ---------------------------------------------------------------- the lookup (off the main thread)

    static File indexFile(Context c) { return new File(c.getFilesDir(), "heq-index.txt"); }

    static String index(Context c) throws Exception {
        File f = indexFile(c);
        if (f.exists() && System.currentTimeMillis() - f.lastModified() < 30 * 86400000L) {
            java.io.FileInputStream in = new java.io.FileInputStream(f);
            try {
                java.io.ByteArrayOutputStream o = new java.io.ByteArrayOutputStream();
                byte[] b = new byte[16384];
                int n;
                while ((n = in.read(b)) > 0) o.write(b, 0, n);
                return o.toString("UTF-8");
            } finally {
                in.close();
            }
        }
        String t = Bins.get(BASE + "INDEX.md");
        java.io.FileOutputStream o = new java.io.FileOutputStream(f);
        try { o.write(t.getBytes("UTF-8")); } finally { o.close(); }
        return t;
    }

    /** a Bluetooth audio device connected: find and apply its curve in the background */
    static void connected(final Context c0, final String device) {
        final Context c = c0.getApplicationContext();
        if (!on(c) || device == null || device.isEmpty()) return;
        Bg.thread(new Runnable() { public void run() {
            try {
                String[] hit = match(index(c), device);
                if (hit == null) { sp(c).edit().putString("heqLast", "No AutoEq profile fits “" + device + "”.").apply(); return; }
                String key = hit[1], txt = Cache.get(c, "heq", key);
                if (txt == null) { txt = Bins.get(url(hit[1])); Cache.put(c, "heq", key, txt, 24); }
                float[] g = gains(parseGraphic(txt));
                use(c, hit[0] + " (" + hit[2] + ")", g);
                sp(c).edit().putString("heqLast", hit[0] + " by " + hit[2]).apply();
            } catch (Throwable t) { sp(c).edit().putString("heqLast", "Couldn't fetch a profile for “" + device + "”.").apply(); }
        } }, "tnhud-heq").start();
    }

    static void disconnected(Context c) { if (on(c)) { releaseAll(); cur = null; curName = ""; lastResult = ""; } }

    /** a player's effect session opening or closing (the broadcast equaliser apps receive) */
    public static class Rx extends BroadcastReceiver {
        @Override public void onReceive(Context c, Intent i) {
            int s = i.getIntExtra(AudioEffect.EXTRA_AUDIO_SESSION, -1);
            if (AudioEffect.ACTION_OPEN_AUDIO_EFFECT_CONTROL_SESSION.equals(i.getAction())) open(c, s);
            else if (AudioEffect.ACTION_CLOSE_AUDIO_EFFECT_CONTROL_SESSION.equals(i.getAction())) close(s);
        }
    }
}
