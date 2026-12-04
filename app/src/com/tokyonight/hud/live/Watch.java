package com.tokyonight.hud.live;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.Locale;

/**
 * For a mechanical wrist watch.
 *
 *   accuracy log   WatchAct: tap as the second hand reaches 12; the watch's offset against network time (SNTP, one
 *                  packet to pool.ntp.org, nothing else sent) is kept (pref wtLog "time,offset,position;…"). "Just set it"
 *                  (wtSet) starts a new run; the rate is the least-squares slope of the run's offsets, in s/day, and
 *                  per resting position (how the watch lay since the check before) from consecutive checks. The home
 *                  clock tile shows the rate and when the offset passes ±30 s.
 *   time by touch  pref wtTouch, with Shizuku: with the screen off, volume down twice within half a second buzzes the
 *                  time to the nearest quarter hour, long pulses for the hour (1–12), then a short one per quarter. The
 *                  raw key events are read with getevent (key codes only); if music is playing, the two presses'
 *                  volume steps are given back.
 */
final class Watch {
    private Watch() { }

    static final String[] POS = {"worn", "dial up", "dial down", "crown down", "crown up", "crown left", "crown right"};
    static final String[] POS_SHORT = {"WORN", "DU", "DD", "CD", "CU", "CL", "CR"};
    static final long DAY = 86400000L;
    static final double LIMIT = 30;                                   // seconds off before the tile says to set it

    // ================================================================ network time
    static volatile long ntpOffset;                                    // network time minus the phone's clock, ms
    static volatile long ntpAt, ntpRtt = -1;                           // when it was measured (elapsed), round trip

    /** the best time there is: the phone's clock corrected by the last SNTP answer (within the last 30 min) */
    static long now() {
        boolean fresh = ntpAt != 0 && android.os.SystemClock.elapsedRealtime() - ntpAt < 30 * 60000L;
        return System.currentTimeMillis() + (fresh ? ntpOffset : 0);
    }
    static boolean synced() { return ntpAt != 0 && android.os.SystemClock.elapsedRealtime() - ntpAt < 30 * 60000L; }

    /** one SNTP exchange (RFC 4330), best of three; blocking, so off the main thread */
    static boolean sync() {
        long bestRtt = Long.MAX_VALUE, bestOff = 0;
        for (int i = 0; i < 3; i++) {
            java.net.DatagramSocket s = null;
            try {
                s = new java.net.DatagramSocket();
                s.setSoTimeout(2500);
                java.net.InetAddress a = java.net.InetAddress.getByName("pool.ntp.org");
                byte[] b = new byte[48];
                b[0] = 0x1B;                                           // LI 0, version 3, client
                long t0 = System.currentTimeMillis(), e0 = android.os.SystemClock.elapsedRealtime();
                put(b, 40, t0);
                s.send(new java.net.DatagramPacket(b, b.length, a, 123));
                java.net.DatagramPacket in = new java.net.DatagramPacket(new byte[48], 48);
                s.receive(in);
                long e3 = android.os.SystemClock.elapsedRealtime(), t3 = t0 + (e3 - e0);
                byte[] r = in.getData();
                if ((r[0] & 0x7) != 4 || r[1] == 0) continue;           // not a server answer, or kiss-of-death
                long t1 = get(r, 32), t2 = get(r, 40);
                long rtt = (t3 - t0) - (t2 - t1), off = ((t1 - t0) + (t2 - t3)) / 2;
                if (rtt >= 0 && rtt < bestRtt) { bestRtt = rtt; bestOff = off; }
            } catch (Throwable ignored) {
            } finally { if (s != null) s.close(); }
        }
        if (bestRtt == Long.MAX_VALUE) return false;
        ntpOffset = bestOff; ntpRtt = bestRtt; ntpAt = android.os.SystemClock.elapsedRealtime();
        return true;
    }

    static final long EPOCH = 2208988800L;                            // 1900 to 1970, s
    static long get(byte[] b, int o) {
        long sec = 0, frac = 0;
        for (int i = 0; i < 4; i++) sec = (sec << 8) | (b[o + i] & 0xFF);
        for (int i = 4; i < 8; i++) frac = (frac << 8) | (b[o + i] & 0xFF);
        return (sec - EPOCH) * 1000 + frac * 1000 / 0x100000000L;
    }
    static void put(byte[] b, int o, long ms) {
        long sec = ms / 1000 + EPOCH, frac = (ms % 1000) * 0x100000000L / 1000;
        for (int i = 3; i >= 0; i--) { b[o + i] = (byte) sec; sec >>= 8; }
        for (int i = 7; i >= 4; i--) { b[o + i] = (byte) frac; frac >>= 8; }
    }

    // ================================================================ the log
    static final class Check { long t; double off; int pos; }   // off: watch minus true time, s

    static ArrayList<Check> log(Context c) {
        ArrayList<Check> L = new ArrayList<Check>();
        for (String e : Prefs.of(c).getString("wtLog", "").split(";")) {
            String[] f = e.split(",");
            if (f.length < 3) continue;
            try { Check k = new Check(); k.t = Long.parseLong(f[0]); k.off = Double.parseDouble(f[1]); k.pos = Integer.parseInt(f[2]); L.add(k); }
            catch (NumberFormatException ignored) { }
        }
        return L;
    }

    static void save(Context c, ArrayList<Check> L) {
        StringBuilder sb = new StringBuilder();
        int from = Math.max(0, L.size() - 400);                       // a long history, bounded
        for (int i = from; i < L.size(); i++) {
            Check k = L.get(i);
            sb.append(k.t).append(',').append(String.format(Locale.US, "%.2f", k.off)).append(',').append(k.pos).append(';');
        }
        Prefs.of(c).edit().putString("wtLog", sb.toString()).apply();
    }

    static void add(Context c, long t, double off, int pos) {
        ArrayList<Check> L = log(c);
        Check k = new Check(); k.t = t; k.off = off; k.pos = pos; L.add(k);
        save(c, L);
    }

    static void markSet(Context c) { Prefs.of(c).edit().putLong("wtSet", System.currentTimeMillis()).apply(); }

    /** the checks since the watch was last set */
    static ArrayList<Check> run(Context c) {
        long set = Prefs.of(c).getLong("wtSet", 0);
        ArrayList<Check> out = new ArrayList<Check>();
        for (Check k : log(c)) if (k.t >= set) out.add(k);
        return out;
    }

    /** s/day, the least-squares slope over the run; NaN with fewer than two checks or under 12 hours */
    static double rate(ArrayList<Check> R) {
        if (R.size() < 2 || R.get(R.size() - 1).t - R.get(0).t < DAY / 2) return Double.NaN;
        double n = R.size(), sx = 0, sy = 0, sxx = 0, sxy = 0, t0 = R.get(0).t;
        for (Check k : R) { double x = (k.t - t0) / (double) DAY; sx += x; sy += k.off; sxx += x * x; sxy += x * k.off; }
        double den = n * sxx - sx * sx;
        return den == 0 ? Double.NaN : (n * sxy - sx * sy) / den;
    }

    /** per resting position: {rate s/day, days measured}, from consecutive checks (an interval of at least 4 h) */
    static double[][] byPos(ArrayList<Check> R) {
        double[] gain = new double[POS.length], days = new double[POS.length];
        for (int i = 1; i < R.size(); i++) {
            Check a = R.get(i - 1), b = R.get(i);
            double d = (b.t - a.t) / (double) DAY;
            if (d < 4 / 24.0 || b.pos < 0 || b.pos >= POS.length) continue;
            gain[b.pos] += b.off - a.off; days[b.pos] += d;
        }
        double[][] out = new double[POS.length][];
        for (int p = 0; p < POS.length; p++) out[p] = days[p] > 0 ? new double[]{gain[p] / days[p], days[p]} : null;
        return out;
    }

    /** when the offset passes ±LIMIT s at this rate (wall ms), or 0 */
    static long dueAt(ArrayList<Check> R, double rate) {
        if (Double.isNaN(rate) || Math.abs(rate) < 0.05 || R.isEmpty()) return 0;
        Check last = R.get(R.size() - 1);
        double room = (rate > 0 ? LIMIT - last.off : -LIMIT - last.off) / rate;   // days from the last check
        if (room <= 0) return last.t;
        return last.t + (long) (room * DAY);
    }

    static String signed(double s, int dec) {
        return (s >= 0 ? "+" : "−") + String.format(Locale.US, "%." + dec + "f", Math.abs(s));
    }

    /** the home clock tile's line: "watch +4.2 s/d · ±30 s sun", or null without a rate */
    static String line(Context c) {
        SharedPreferences sp = Prefs.of(c);
        String key = sp.getString("wtLog", "") + "|" + sp.getLong("wtSet", 0);
        long t = System.currentTimeMillis();
        if (key.equals(lineKey) && t - lineAt < 60000) return lineVal;  // the tile redraws often; the log changes rarely
        lineVal = line0(c); lineKey = key; lineAt = t;
        return lineVal;
    }
    static String lineKey, lineVal; static long lineAt;

    static String line0(Context c) {
        ArrayList<Check> R = run(c);
        double r = rate(R);
        if (Double.isNaN(r)) return null;
        String s = "watch " + signed(r, 1) + " s/d";
        long due = dueAt(R, r);
        if (due > 0) {
            if (due <= System.currentTimeMillis()) return s + " · set it now";
            if (due - System.currentTimeMillis() < 6 * DAY) {
                Calendar k = Calendar.getInstance(); k.setTimeInMillis(due);
                return s + " · set it " + new java.text.SimpleDateFormat("EEE", Locale.getDefault()).format(k.getTime()).toLowerCase(Locale.getDefault());
            }
        }
        return s;
    }

    // ================================================================ time by touch
    /** hour 1–12 and quarters 0–3, to the nearest quarter hour */
    static int[] quarters(Calendar k) {
        int mins = k.get(Calendar.HOUR_OF_DAY) * 60 + k.get(Calendar.MINUTE) + (k.get(Calendar.SECOND) >= 30 ? 1 : 0);
        int q = Math.round(mins / 15f) % 96, h = (q / 4) % 12;
        return new int[]{h == 0 ? 12 : h, q % 4};
    }

    /** the pulses: long (320 ms) per hour, a pause, short (70 ms) per quarter */
    static void buzz(Context c, Calendar k) {
        int[] hq = quarters(k);
        int n = 1 + hq[0] * 2 + (hq[1] > 0 ? 1 + hq[1] * 2 - 1 : 0);
        long[] t = new long[n + 1]; int[] a = new int[n + 1];
        int i = 1;
        for (int h = 0; h < hq[0]; h++) { t[i] = 320; a[i++] = 255; if (h < hq[0] - 1) { t[i] = 260; a[i++] = 0; } }
        if (hq[1] > 0) {
            t[i] = 750; a[i++] = 0;
            for (int q = 0; q < hq[1]; q++) { t[i] = 70; a[i++] = 255; if (q < hq[1] - 1) { t[i] = 260; a[i++] = 0; } }
        }
        long[] tt = new long[i]; int[] aa = new int[i];
        System.arraycopy(t, 0, tt, 0, i); System.arraycopy(a, 0, aa, 0, i);
        tt[0] = 120;                                                   // a beat after the second press
        MetroFx.wave(c, tt, aa);
    }

    /** the key watcher: getevent on all input devices while the screen is off */
    static final class Touch {
        final ShadeService s;
        Priv.Stream st;
        long lastDown, firedAt;
        Touch(ShadeService s) { this.s = s; }

        boolean running() { return st != null && !st.ended; }

        void start() {
            if (running()) return;
            st = Priv.stream("getevent -ql", new Priv.Line() { public void on(String ln) { line(ln); } }, null);
        }

        void stop() { if (st != null) { st.destroy(); st = null; } lastDown = 0; }

        /** "/dev/input/event3: EV_KEY KEY_VOLUMEDOWN DOWN" */
        void line(String ln) {
            if (!ln.contains("KEY_VOLUMEDOWN") || !ln.trim().endsWith("DOWN")) return;
            long t = android.os.SystemClock.uptimeMillis();
            if (t - firedAt < 2500) return;
            if (lastDown != 0 && t - lastDown < 500) {
                lastDown = 0; firedAt = t;
                s.hh.post(new Runnable() { public void run() { fire(); } });
            } else lastDown = t;
        }

        void fire() {
            try {
                android.media.AudioManager am = (android.media.AudioManager) s.getSystemService(Context.AUDIO_SERVICE);
                if (am != null && am.isMusicActive())                  // the presses lowered the music: give it back
                    for (int i = 0; i < 2; i++) am.adjustStreamVolume(android.media.AudioManager.STREAM_MUSIC, android.media.AudioManager.ADJUST_RAISE, 0);
            } catch (Throwable ignored) { }
            buzz(s, Calendar.getInstance());
        }
    }

    static boolean touchOn(SharedPreferences sp) { return sp.getBoolean("wtTouch", false); }
}
