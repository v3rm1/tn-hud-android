package com.tokyonight.hud.live;

import android.graphics.BlurMaskFilter;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Typeface;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Locale;
import java.util.Random;

/**
 * Pure android.graphics renderer. Design space is 1440 units wide; height follows aspect.
 * LOCKED: idle restricted-access HUD (animated). UNLOCKING: 1.4 s breach sequence.
 * STATIC: dashboard, drawn once per event.
 */
public final class HudRenderer {
    public static final int LOCKED = 0, UNLOCKING = 1, STATIC = 2;
    public static final long UNLOCK_MS = 1400;

    static final int BLACK = 0xFF000000, BLUE = 0xFF7AA2F7, CYAN = 0xFF7DCFFF, MAGENTA = 0xFFBB9AF7,
            RED = 0xFFF7768E, YELLOW = 0xFFE0AF68, GREEN = 0xFF9ECE6A, FG = 0xFFC0CAF5,
            COMMENT = 0xFF737AA2, LINE = 0xFF292E42, BORDER = 0xFF3B4261, PANEL = 0xFF0B0E17, ACCENT = MAGENTA, DARK = 0xFF24283B, ORANGE = 0xFFFF9E64, NAUT = 0xFF3D59A1;
    static final float W = 1440f, M = 64f;
    static final String[] HEX = {"7A", "A2", "F7", "BB", "9A", "7D", "C0", "CA", "F5", "E0", "AF", "68"};

    public static final class Data {
        public int battery = 76;
        public boolean charging;
        public long free = 98L << 30, total = 256L << 30;
        public long wallMs = System.currentTimeMillis();
        // diagnostics (null / negative = unknown -> line omitted or shown as "--")
        public float tempC = Float.NaN;
        public int voltMv = -1;
        public String plug;             // AC, USB, WIRELESS or null
        public long ramAvail = -1, ramTotal = -1;
        public int thermal = -1;        // PowerManager.THERMAL_STATUS_*
        public String net;              // WIFI, CELL, ETH, OFFLINE
        public boolean vpn, saver, dnd;
        public String ringer;           // RING, VIBRATE, SILENT
        public long uptimeMs = -1;
        public String os;
        // live telemetry, 1 sample/s, newest at hHead-1
        public static final int N = 60;
        public final float[] hPwr = new float[N], hRx = new float[N], hRam = new float[N];
        public int hLen, hHead;
        public float pwrW = Float.NaN, rxBps, txBps, ramPct;
        public boolean pwrIn;
        public void push(float pw, float rx, float ram) {
            hPwr[hHead] = pw; hRx[hHead] = rx; hRam[hHead] = ram;
            hHead = (hHead + 1) % N; if (hLen < N) hLen++;
        }
        public void clearHistory() { hLen = 0; hHead = 0; }
        // clock
        public boolean h24 = true;
        // weather
        public String wxCity;
        public float wxTemp = Float.NaN, wxHi = Float.NaN, wxLo = Float.NaN, wxWind = Float.NaN;
        public float wxWindDir = Float.NaN, freezeM = Float.NaN;   // where the wind comes from (deg); the freezing level now (m)
        public int wxCode = -1, wxRh = -1;
        public int aqi = -1;                       // European air quality index now (open-meteo air quality), -1 unknown
        public long wxUpd;
        public boolean wxErr;
        // bluetooth
        public String btState;
        public final String[] btName = new String[4];
        public final int[] btLvl = new int[4];
        public int btN;
        // network detail
        public String carrier;
        // now playing
        public boolean mActive, mPlaying;
        public String mTitle, mArtist;
        // lock screen
        public long alarmAt, lastUnlock, fullInMs = -1;
        public String lkRain, lkSun, lkSunLabel;
        public long dryAt;           // raining now: when it stops (0 not raining, -1 not within 6 h)
        public String locTz; public int locOff = Integer.MIN_VALUE;   // the time zone where you are (forecast), and its UTC offset (s)
        // v20 lock: space weather (NOAA SWPC)
        public double kp = Double.NaN, kpNeed = Double.NaN, bz = Double.NaN, swSpeed = Double.NaN, xrFlux = Double.NaN, xrMax = Double.NaN;
        public long xrMaxAt, swUpd;
        public int scR = -1, scS = -1, scG = -1;
        public double[] kpT, kpV;                  // 1-min Kp series (oldest first)
        public int aur = -1; public String aurWhy;
        public double cloud = Double.NaN;          // max(low, mid) cloud cover now, %
        // v20 lock: sky events
        public long[] tw0, tw1;                    // twilight crossings: night before / after today's noon (Astro.twilight)
        public final Sat.Pass[] pass = new Sat.Pass[3];       // 0 ISS, 1 CSS (Tiangong), 2 Starlink train
        public final Sgp4[] passSat = new Sgp4[3];
        public String satState;                    // null when TLEs are loaded
        public double[] met;                       // Astro.meteors()
        public long phT; public int phK = -1; public double phDist = Double.NaN;
        public long apT; public boolean apPeri;
        public long[] cloudT; public float[] cloudV;          // hourly max(low, mid) cloud cover, %
        public int steps = -1, unlocks;
        public final int[] btLvl2 = {-1, -1, -1, -1};
        // sky
        public double obsLat = Double.NaN, obsLon = Double.NaN;
        // calendar
        public final String[] calT = new String[2];
        public final String[] calLoc = new String[2];          // event location, "" if none
        public final long[] calB = new long[2], calE = new long[2];
        public final boolean[] calAll = new boolean[2];
        public int calN;
        public String calState;
        // Kp forecast (3 h bins), hourly forecast
        public double[] kpFcT, kpFcV;
        public long[] hrT; public float[] hrTemp, hrPop;
        public long lockFrameMs = 1000;                       // frame time the Metro lock screen asks for (flips: ~40 ms)
        // calendar module: instances over the visible month grid, sorted by begin
        public static final int EVMAX = 400;
        public int evN;
        public final String[] evT = new String[EVMAX];
        public final long[] evB = new long[EVMAX], evE = new long[EVMAX];
        public final boolean[] evAll = new boolean[EVMAX];
    }

    /** draws the lock screen in another look (MetroLock); kept as an interface so this class stays pure graphics */
    public interface LockPainter { void draw(Canvas c, long clock, Data d); }
    public LockPainter lockPainter;

    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint g = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final String[] grid = new String[25];
    private float s = 1f;

    public HudRenderer() {
        p.setTypeface(Typeface.MONOSPACE);
        Random r = new Random(1940);
        for (int i = 0; i < 25; i++) grid[i] = HEX[r.nextInt(HEX.length)];
    }

    public void setSize(int w, int h) {
        s = w / W;
        g.setStyle(Paint.Style.STROKE);
        g.setMaskFilter(new BlurMaskFilter(Math.max(1f, 12 * s), BlurMaskFilter.Blur.NORMAL));
    }

    // ---------------------------------------------------------------- entry
    public void draw(Canvas c, int mode, long clock, float u, Data d) {
        ts = mode == STATIC ? tsHome : tsLock;
        c.drawColor(BLACK);
        c.save();
        double mins = d.wallMs / 60000.0;  // burn-in drift, ±6 units, ~45 min period
        c.translate((float) (6 * Math.sin(mins / 7.0)) * s, (float) (6 * Math.cos(mins / 11.0)) * s);
        scene(c, mode, clock, u, d);
        c.restore();
    }

    // ---- header font: JetBrains Mono (SIL OFL 1.1), clock in the hologram style

    // ---- star catalogue (ra, dec J2000 deg; V mag; B-V) + constellation polylines
    private float[] stRa, stDec, stMag, stBv;
    private float[][] stLines;

    public void setStars(byte[] b) {
        try {
            java.io.DataInputStream in = new java.io.DataInputStream(new java.io.ByteArrayInputStream(b));
            int n = in.readInt();
            stRa = new float[n]; stDec = new float[n]; stMag = new float[n]; stBv = new float[n];
            for (int i = 0; i < n; i++) { stRa[i] = in.readFloat(); stDec[i] = in.readFloat(); stMag[i] = in.readFloat(); stBv[i] = in.readFloat(); }
            int m = in.readInt();
            stLines = new float[m][];
            for (int i = 0; i < m; i++) { int k = in.readInt(); stLines[i] = new float[k * 2]; for (int j = 0; j < k * 2; j++) stLines[i][j] = in.readFloat(); }
        } catch (Exception e) { stRa = null; stLines = null; }
    }

    /** reused by the per-frame loops (the renderer draws on one thread) */

    private boolean metro(Data d) { return lockPainter != null; }   // the one lock (MetroLock) is the only lock

    private void scene(Canvas c, int mode, long clock, float u, Data d) {
        if (mode == LOCKED && metro(d)) lockPainter.draw(c, clock, d);   // the one lock; anything else is the black backdrop
    }

    // ---------------------------------------------------------------- scenes

    private final ArrayList<Object[]> lt = new ArrayList<Object[]>();
    private void addT(String label, String value, int col) { lt.add(new Object[]{label, value, col}); }

    /** one sky text tile (0 weather, 1 precipitation, 2 aurora, 3 darkness, 4 sun, 5 moon, ...) into lt */
    private void lockTile(int id, Data d) {
        switch (id) {
            case 0: addT("WX" + (d.wxCity != null ? " · " + d.wxCity : ""), Float.isNaN(d.wxTemp) ? "--" : String.format(Locale.US, "%.0f° %s", d.wxTemp, wmo(d.wxCode)), FG); break;
            case 1: addT("PRECIP · NEXT 2H", d.lkRain != null ? d.lkRain : "--", d.lkRain != null && !d.lkRain.startsWith("DRY") ? CYAN : FG); break;
            case 2: auroraTile(d); break;
            case 3: darkTile(d); break;
            case 4: addT(d.lkSunLabel != null ? d.lkSunLabel : "DAYLIGHT", d.lkSun != null ? d.lkSun : "--", YELLOW); break;
            case 5: moonTile(d); break;
            case 6: passTile(d, 0); break;
            case 7: passTile(d, 1); break;
            case 8: meteorTile(d); break;
            case 9: if (d.pass[2] != null) passTile(d, 2); break;
            case 10: calTile(d); break;
            case 11:
                if (d.btN > 0) {
                    int lo = d.btLvl2[0] >= 0 ? Math.min(d.btLvl[0], d.btLvl2[0]) : d.btLvl[0];
                    addT("LINKED" + (d.btN > 1 ? " · +" + (d.btN - 1) + " MORE" : ""), btLine(d, 0), lo < 0 ? FG : lo > 50 ? GREEN : lo > 20 ? YELLOW : RED);
                } else addT("LINKED", d.btState != null ? d.btState : "NONE", COMMENT);
                break;
            default:
                String stp = d.steps >= 0 ? String.format(Locale.US, "%,d", d.steps).replace(',', ' ') : "--";
                addT("STEPS · UNLOCKS" + (d.lastUnlock > 0 ? " · LAST " + ago(d.wallMs - d.lastUnlock) : ""), stp + " · " + d.unlocks, d.steps >= 0 ? GREEN : COMMENT);
        }
    }

    /** the old text HUD's lines for one lock-tile id, as {label, value, colour}; the Metro sky popups use this */
    public java.util.List<Object[]> textLines(int id, Data d) {
        lt.clear();
        try { lockTile(id, d); } catch (Throwable ignored) { }
        return new ArrayList<Object[]>(lt);
    }

    private static String dhm(long ms) {
        long m = Math.max(0, ms / 60000);
        if (m >= 1440) return (String.valueOf(m / 1440) + "D " + String.valueOf((m / 60) % 24) + "H");
        if (m >= 60) return (String.valueOf(m / 60) + "H " + Metro.d2(m % 60) + "M");
        return m + "M";
    }

    private static String tminus(long ms) {
        long m = Math.max(0, (ms + 59999) / 60000);
        return m >= 1440 ? ("T-" + String.valueOf(m / 1440) + "D " + Metro.d2((m / 60) % 24) + "H") : ("T-" + Metro.d2(m / 60) + ":" + Metro.d2(m % 60));
    }

    private static String dayMon(long ms) {
        Calendar c = Calendar.getInstance(); c.setTimeInMillis(ms);
        return String.format(Locale.US, "%ta %<td %<tb", c).toUpperCase(Locale.US);
    }

    // ---- A1 aurora
    private void auroraTile(Data d) {
        String lab = "AURORA" + (Double.isNaN(d.kp) ? "" : String.format(Locale.US, " · KP %.1f", d.kp))
                + (Double.isNaN(d.kpNeed) ? "" : String.format(Locale.US, " / NEED %.1f", d.kpNeed));
        String w = d.aurWhy != null ? d.aurWhy : "--";
        double[] fc = SpaceWx.kpForecastMax(d.kpFcT, d.kpFcV, d.wallMs, d.wallMs + 12 * 3600000L);
        if (!Double.isNaN(fc[0]) && d.aur >= 0) {
            Calendar a = Calendar.getInstance(); a.setTimeInMillis((long) fc[1]);
            Calendar b = Calendar.getInstance(); b.setTimeInMillis((long) fc[1] + 3 * 3600000L);
            w += String.format(Locale.US, " · FC %.1f %02d\u2013%02d", fc[0], a.get(Calendar.HOUR_OF_DAY), b.get(Calendar.HOUR_OF_DAY));
        }
        if (d.aur == 2) addT(lab, "GO · " + w, GREEN);
        else if (d.aur == 1) addT(lab, "MAYBE · " + w, YELLOW);
        else if (d.aur == 0) addT(lab, "NO · " + w, COMMENT);
        else addT("AURORA", Double.isNaN(d.obsLat) ? "SET A LOCATION" : "AWAITING NOAA DATA", COMMENT);
    }

    // ---- D8 darkness window
    private void darkTile(Data d) {
        long now = d.wallMs;
        String[] kinds = {"ASTRO DARK", "NAUTICAL DARK", "NAUT TWILIGHT"};
        boolean any = false;
        for (long[] t : new long[][]{d.tw0, d.tw1}) {
            if (t == null) continue;
            any = true;
            for (int k = 0; k < 3; k++) {
                long a = t[3 - k], b = t[4 + k];
                if (a <= 0 || b <= 0 || now >= b) continue;
                if (now >= a) { addT(kinds[k] + " \u00B7 NOW", "ENDS " + hm(d, b) + " \u00B7 " + dhm(b - now) + " LEFT", MAGENTA); return; }
                addT(kinds[k] + " \u00B7 " + dhm(b - a), hm(d, a) + " \u2192 " + hm(d, b) + " \u00B7 IN " + dhm(a - now), FG);
                return;
            }
        }
        addT("DARKNESS", any ? "WHITE NIGHT \u00B7 SUN STAYS ABOVE -6\u00B0" : Double.isNaN(d.obsLat) ? "SET A LOCATION" : "--", any ? YELLOW : COMMENT);
    }

    // ---- D10 lunar event
    private void moonTile(Data d) {
        if (d.phK < 0 || d.phT <= 0) { addT("MOON", "--", COMMENT); return; }
        String[] nm = {"NEW MOON", "FIRST QUARTER", "FULL MOON", "LAST QUARTER"};
        boolean sup = (d.phK == 0 || d.phK == 2) && d.phDist < 362000;
        String lab = nm[d.phK] + " · " + dayMon(d.phT) + " " + hm(d, d.phT) + (sup ? " · SUPERMOON" : "");
        String v = "IN " + dhm(d.phT - d.wallMs) + String.format(Locale.US, " · %.0fK KM", d.phDist / 1000);
        if (d.apT > 0) v += " · " + (d.apPeri ? "PERI " : "APO ") + dayMon(d.apT).substring(4);
        addT(lab, v, sup ? YELLOW : FG);
    }

    // ---- D9 meteors
    private void meteorTile(Data d) {
        if (d.met == null) { addT("METEORS", "NO MAJOR SHOWER ACTIVE", COMMENT); return; }
        int i = (int) d.met[0];
        String lab = "METEORS · " + Astro.SHOWER_NAME(i) + (d.met[4] > 1 ? " · +" + (int) (d.met[4] - 1) : "");
        double dp = d.met[3];
        String pk = Math.abs(dp) < 0.5 ? "PEAK NOW" : dp > 0 ? "PEAK IN " + Math.round(dp) + "D" : "PEAK +" + Math.round(-dp) + "D";
        double alt = d.met[2];
        String rad = Double.isNaN(alt) ? "" : alt > 0 ? String.format(Locale.US, " · RAD %.0f°", alt) : " · RAD BELOW HZN";
        String zhr = ("ZHR " + String.valueOf(Astro.SHOWER_ZHR(i)));
        addT(lab, zhr + rad + " · " + pk, Math.abs(dp) < 1.5 ? CYAN : FG);
    }

    // ---- B4/B5 satellite passes
    static final String[] PNAMES = {"ISS", "TIANGONG", "STARLINK"};

    private void passTile(Data d, int k) {
        Sat.Pass p0 = d.pass[k];
        String lab = k == 2 && p0 != null ? "STARLINK TRAIN · " + p0.label + " · " + p0.count + " SATS" : PNAMES[k] + " · NEXT VISIBLE PASS";
        if (p0 == null || p0.visEnd < d.wallMs) {
            addT(PNAMES[k] + (k == 2 ? " TRAIN" : "") + " · PASSES", d.satState != null ? d.satState : Double.isNaN(d.obsLat) ? "SET A LOCATION" : "NONE VISIBLE · 36H", COMMENT);
            return;
        }
        String dir = Sat.compass(p0.azVisStart) + "→" + Sat.compass(p0.azVisEnd);
        long dur = p0.visEnd - p0.visStart;
        if (d.wallMs >= p0.visStart) {
            double[] o = new double[4];
            if (d.passSat[k] != null && Sat.look(d.passSat[k], d.wallMs, d.obsLat, d.obsLon, o))
                addT(PNAMES[k] + " · VISIBLE NOW", String.format(Locale.US, "EL %.0f° · AZ %.0f° %s · %s", o[0], o[1], Sat.compass(o[1]),
                        o[3] > 0 ? "SUNLIT" : "IN SHADOW"), o[3] > 0 ? CYAN : COMMENT);
            else addT(PNAMES[k] + " · VISIBLE NOW", dir, CYAN);
            return;
        }
        long to = p0.visStart - d.wallMs;
        String v = tminus(to) + String.format(Locale.US, " · %.0f° · ", p0.maxEl) + dir + " · " + Math.max(1, Math.round(dur / 60000.0)) + "M";
        addT(lab.replace("NEXT VISIBLE PASS", hm(d, p0.visStart)), v, to < 600000L ? CYAN : p0.maxEl >= 40 ? FG : alpha(FG, 0.8f));
    }

    private void calTile(Data d) {
        if (d.calN == 0) { addT("CALENDAR", d.calState != null ? d.calState : "NO EVENTS NEXT 48H", d.calState != null && d.calState.startsWith("GRANT") ? YELLOW : COMMENT); return; }
        long b = d.calB[0], e = d.calE[0];
        String lab; int col = FG;
        if (d.calAll[0]) lab = "TODAY · ALL DAY";
        else if (b <= d.wallMs) { lab = "NOW · ENDS " + hm(d, e); col = CYAN; }
        else {
            long m = (b - d.wallMs) / 60000;
            lab = "NEXT · " + (m < 60 ? "IN " + m + "M" : m < 24 * 60 && MetroLock.sameDay(d.wallMs, b) ? hm(d, b) : "TOMORROW " + hm(d, b));
            if (m <= 15) col = CYAN;
        }
        addT(lab, d.calT[0] == null || d.calT[0].isEmpty() ? "(NO TITLE)" : d.calT[0].toUpperCase(Locale.US), col);
    }

    private static String ago(long ms) {
        long m = Math.max(0, ms / 60000);
        if (m < 60) return m + "M";
        if (m < 1440) return (String.valueOf(m / 60) + "H " + Metro.d2(m % 60) + "M");
        return (m / 1440) + "D";
    }

    /** "BUDS3 38·46%" when a device reports two halves (L/R earbuds) */
    private String btLine(Data d, int i) {
        String nm = d.btName[i] == null ? "DEVICE" : d.btName[i].toUpperCase(Locale.US);
        String lv = d.btLvl[i] < 0 ? "--" : d.btLvl2[i] >= 0 ? d.btLvl[i] + "·" + d.btLvl2[i] + "%" : d.btLvl[i] + "%";
        return fit(nm, 30, 560 - tw(" " + lv, 30)) + " " + lv;
    }

    // ---- hosted widget slot: the launcher places a real app widget over this frame (rect handed over in pixels)

    // ---- tapped sky object: rise / highest / set over the next 24 h, current position

    // ---------------------------------------------------------------- calendar module

    static String wmo(int code) {
        switch (code) {
            case 0: return "CLEAR";
            case 1: return "MAINLY CLEAR";
            case 2: return "PARTLY CLOUDY";
            case 3: return "OVERCAST";
            case 45: case 48: return "FOG";
            case 51: case 53: case 55: return "DRIZZLE";
            case 56: case 57: return "FREEZING DRIZZLE";
            case 61: return "LIGHT RAIN";
            case 63: return "RAIN";
            case 65: return "HEAVY RAIN";
            case 66: case 67: return "FREEZING RAIN";
            case 71: return "LIGHT SNOW";
            case 73: return "SNOW";
            case 75: return "HEAVY SNOW";
            case 77: return "SNOW GRAINS";
            case 80: case 81: case 82: return "SHOWERS";
            case 85: case 86: return "SNOW SHOWERS";
            case 95: return "THUNDERSTORM";
            case 96: case 99: return "THUNDER · HAIL";
            default: return "--";
        }
    }

    private String fit(String t, float size, float maxw) {
        if (tw(t, size) <= maxw) return t;
        int n = t.length();
        while (n > 1 && tw(t.substring(0, n) + "…", size) > maxw) n--;
        return t.substring(0, n) + "…";
    }

    // ---------------------------------------------------------------- sky now

    private String hm(Data d, long ms) {
        Calendar c = Calendar.getInstance(); c.setTimeInMillis(ms);
        int h = c.get(Calendar.HOUR_OF_DAY), m = c.get(Calendar.MINUTE);
        return d.h24 ? (Metro.d2(h) + ":" + Metro.d2(m)) : String.format(Locale.US, "%d:%02d%s", (h + 11) % 12 + 1, m, h < 12 ? "A" : "P");
    }

    // ---------------------------------------------------------------- parts

    // ---------------------------------------------------------------- helpers
    private static int alpha(int col, float a) {
        a = a < 0 ? 0 : a > 1 ? 1 : a;
        return (col & 0x00FFFFFF) | (Math.round(((col >>> 24) & 0xFF) * a) << 24);
    }
    // ---- user text size: scales body text (< 40 units); display numerals (clock, temperature, Kp) keep their size
    private float ts = 1f;
    private float tsHome = 1f, tsLock = 1f;
    /** separate sizes; draw() picks home for the dashboard, lock for the lock screen and the unlock sequence */
    public void setTextScales(float home, float lock) { tsHome = clampTs(home); tsLock = clampTs(lock); }
    static float clampTs(float k) { return Math.max(0.85f, Math.min(1.25f, k)); }
    public static float textScaleFor(int pref, float systemScale) { return clampTs(pref == 0 ? systemScale : pref / 100f); }
    /** prefs: textScale (0 = system, else %); textScaleLock / textScaleDream (-1 = same as home, else %) */
    public static float[] textScales(int home, int lock, int dream, float systemScale) {
        float h = textScaleFor(home, systemScale);
        return new float[]{h, lock < 0 ? h : clampTs(lock / 100f), dream < 0 ? h : clampTs(dream / 100f)};
    }
    private float z(float size) { return size < 40 ? size * ts : size; }
    private float tw(String t, float size) { p.setTextSize(z(size) * s); return p.measureText(t) / s; }
}
