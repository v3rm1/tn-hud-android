package com.tokyonight.hud.live;

import android.graphics.BlurMaskFilter;
import android.graphics.Canvas;
import android.graphics.DashPathEffect;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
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
    static final int[][] PATH = {{0, 2}, {3, 2}, {3, 0}, {1, 0}, {1, 4}};

    public static final class Data {
        public int battery = 76;
        public boolean charging;
        public String alarm;
        public String model = "SM-S928B";
        public long free = 98L << 30, total = 256L << 30;
        public long wallMs = System.currentTimeMillis();
        // diagnostics (null / negative = unknown -> line omitted or shown as "--")
        public float tempC = Float.NaN;
        public int voltMv = -1;
        public String health;           // GOOD, OVERHEAT, ...
        public String plug;             // AC, USB, WIRELESS or null
        public long ramAvail = -1, ramTotal = -1;
        public int thermal = -1;        // PowerManager.THERMAL_STATUS_*
        public String net;              // WIFI, CELL, ETH, OFFLINE
        public boolean vpn, saver, dnd;
        public String ringer;           // RING, VIBRATE, SILENT
        public long uptimeMs = -1;
        public String os, patch, cpu;
        // live telemetry, 1 sample/s, newest at hHead-1
        public static final int N = 60;
        public final float[] hPwr = new float[N], hRx = new float[N], hTx = new float[N], hRam = new float[N], hTmp = new float[N];
        public int hLen, hHead;
        public float pwrW = Float.NaN, rxBps, txBps, ramPct, headroom = Float.NaN;
        public boolean pwrIn;
        public void push(float pw, float rx, float tx, float ram, float tmp) {
            hPwr[hHead] = pw; hRx[hHead] = rx; hTx[hHead] = tx; hRam[hHead] = ram; hTmp[hHead] = tmp;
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
        public int wifiRssi = Integer.MIN_VALUE, linkMbps = -1, cellLvl = -1;
        public String carrier;
        public long totRx = -1, totTx = -1, mobRx = -1, mobTx = -1;
        // motion, 4 Hz, 15 s window
        public static final int MN = 60;
        public final float[] ax = new float[MN], ay = new float[MN], az = new float[MN], gx = new float[MN], gy = new float[MN], gz = new float[MN];
        public int mLen, mHead;
        public boolean motionOn = true;
        public void clearMotion() { mLen = 0; mHead = 0; }
        // now playing
        public boolean mActive, mPlaying, mAccess = true;
        public String mTitle, mArtist, mApp;
        public long mPos, mDur;
        // lock screen
        public long alarmAt, alertLeft, lastUnlock, fullInMs = -1;
        public boolean lkSpec = true;
        public String lkRain, lkSun, lkSunLabel, stepsState;
        public long dryAt; public int dryMin;          // raining now: when it stops (0 not raining, -1 not within 6 h) and for how long (min)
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
        public long apT; public boolean apPeri; public double apDist = Double.NaN;
        // v22 user layout: content-module order per view ([0] single, [1..3] tabs); lock tile order + visibility
        public final int[][] order = new int[4][];
        public long[] cloudT; public float[] cloudV;          // hourly max(low, mid) cloud cover, %
        public int steps = -1, unlocks;
        public final int[] btLvl2 = {-1, -1, -1, -1};
        // sky / sensor lab
        public double obsLat = Double.NaN, obsLon = Double.NaN;
        public float heading = Float.NaN, fieldUT = Float.NaN, hPa = Float.NaN, hPaTrend = Float.NaN, altM = Float.NaN, lux = Float.NaN,
                pitch = Float.NaN, roll = Float.NaN;
        public boolean headTrue, altQnh, hasMag;
        // calendar
        public final String[] calT = new String[2];
        public final String[] calLoc = new String[2];          // event location, "" if none
        public final String[] calLink = new String[2];         // a video-meeting link in the event, or null
        public float tiltX, tiltY;                             // -1..1, lock-screen depth (accelerometer, smoothed, relative to how it is held)
        public final long[] calB = new long[2], calE = new long[2];
        public final boolean[] calAll = new boolean[2];
        public int calN;
        public String calState;
        // pages, taps
        public int page, pages = 1, skyMode, motionWin = 15;
        public boolean splitPages = true, clockUtc, dialMoon;
        public boolean noDock;
        public long tapHintUntil; public float tapHintY0;
        // shortcut row: up to 4 text blocks pinned near the bottom of the home screen
        public static final int SCMAX = 4;
        public int scN; public boolean scOn = true;
        public final String[] scLabel = new String[SCMAX];
        public final boolean[] scOk = new boolean[SCMAX];
        public final int[] scBadge = new int[SCMAX];          // unread count from the companion app
        // v31: Kp forecast (3 h bins), hourly forecast strip, sky object info
        public double[] kpFcT, kpFcV;
        public long[] hrT; public float[] hrTemp, hrPop;
        public long wxHourlyUntil;
        public int skySel = -1; public long skySelUntil;
        public long lockFrameMs = 1000;                       // frame time the Metro lock screen asks for (flips: ~40 ms)
        public boolean launcherMode; public String widgetLabel;                                // favourites bar removed: modules use its space, readouts at the bottom                      // overlay opacity at full night dimming, 0.3 .. 0.7
        public float pageAnim = 1f, tapAnim = 1f;
        public boolean virtualPages, labShown;
        /** [0] single page, [1..3] tabs; columns = MOD_* */
        public final boolean[][] mods = {
            {true, true, true, true, true, false, false, false, false, false, false},
            {true, true, true, false, false, false, true, false, false, true, false},
            {true, true, false, true, true, false, false, false, false, false, false},
            {true, true, false, false, false, true, false, false, true, false, false}};
        // calendar module: instances over the visible month grid, sorted by begin
        public int calView;                                   // 0 day, 1 week, 2 month
        public static final int EVMAX = 400;
        public int evN;
        public final String[] evT = new String[EVMAX];
        public final long[] evB = new long[EVMAX], evE = new long[EVMAX];
        public final boolean[] evAll = new boolean[EVMAX];
        public final int[] evCol = new int[EVMAX];
        public final long[] evId = new long[EVMAX];
    }

    /** draws the lock screen in another look (MetroLock); kept as an interface so this class stays pure graphics */
    public interface LockPainter { void draw(Canvas c, long clock, Data d); }
    public LockPainter lockPainter;

    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint g = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private final String[] grid = new String[25];
    private float s = 1f, H = 3120f;
    private int pw, ph;
    private float[] bx, bw, bh;

    public HudRenderer() {
        p.setTypeface(Typeface.MONOSPACE);
        Random r = new Random(1940);
        for (int i = 0; i < 25; i++) grid[i] = HEX[r.nextInt(HEX.length)];
    }

    public void setSize(int w, int h) {
        pw = w; ph = h; s = w / W; H = h / s;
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
        float a = glitchAmt(mode, clock, u);
        if (mode == LOCKED && d.alertLeft > 0 && (clock / 120) % 3 == 0) a = Math.max(a, 0.6f);
        if (mode == STATIC && d.pageAnim < 0.3f) a = Math.max(a, 0.55f * (1 - d.pageAnim / 0.3f));
        if (mode == STATIC && d.tapAnim < 1f) a = Math.max(a, 0.3f * (1 - d.tapAnim));
        if (a > 0 && !(metro(d) && mode != STATIC)) glitch(c, mode, clock, u, d, a);   // Metro: no glitch, the curtain just slides
        c.restore();
    }

    // ---- tap targets (design units), refreshed on every dashboard draw
    public static final int HIT_NONE = 0, HIT_SKY = 1, HIT_DIAL = 2, HIT_CLOCK = 3, HIT_MOTION = 4, HIT_CAL = 5, HIT_TAB0 = 10;

    /** px, py in surface pixels */
    // generic tap targets: {x0, y0, x1, y1, action} in design units + a long argument; last added wins
    private final java.util.ArrayList<float[]> taps = new java.util.ArrayList<float[]>();
    private float tdy;                                          // vertical offset of the block being drawn
    public long hitArg;
    public static final int A_SKYMODE = 20, A_CALVIEW = 21, A_UTC = 22, A_CLOCKAPP = 23, A_WX = 24, A_BATT = 25, A_STORAGE = 26,
            A_DEVCARE = 27, A_BT = 28, A_NET = 29, A_EVENT = 30, A_DAY = 31, A_NEWEVENT = 32, A_SEARCH = 33, A_VOICE = 34,
            A_MEMCLEAN = 35, A_TASKDONE = 36, A_TASKADD = 37, A_TASKSAPP = 38, A_NOTE_NEW = 39, A_KEEP_NEW = 40, A_NOTES_APP = 41,
            A_KEEP_APP = 42, A_MEDIA_PREV = 43, A_MEDIA_PLAY = 44, A_MEDIA_NEXT = 45, A_MUSIC_APP = 46, A_SHORTCUT = 47, A_SKYOBJ = 48;


    /** px, py in surface pixels; returns the action (HIT_NONE if nothing) and sets hitArg */



    // ---- header font: JetBrains Mono (SIL OFL 1.1), clock in the hologram style
    private Typeface clockTf;
    public void setClockTypeface(Typeface t) { clockTf = t; }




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

    private float glitchAmt(int mode, long clock, float u) {
        if (mode == LOCKED) return (clock % 7000) < 140 ? 0.5f : 0f;
        if (mode == UNLOCKING) {
            if (u < 260) return 1f - u / 520f;
            if (u > 640 && u < 780) return 0.7f;
            if (u > 950 && u < 1050) return 0.4f;
        }
        return 0f;
    }

    private void glitch(Canvas c, int mode, long clock, float u, Data d, float amt) {
        Random r = new Random((clock / 50) * 7919L + (long) (u / 50));
        int n = 3 + r.nextInt(4);
        for (int i = 0; i < n; i++) {
            float y = r.nextFloat() * H, hh = 8 + r.nextInt(90), dx = (r.nextFloat() * 2 - 1) * 80 * amt;
            c.save();
            c.clipRect(-20 * s, y * s, pw + 20 * s, (y + hh) * s);
            c.drawColor(BLACK);
            c.translate(dx * s, 0);
            scene(c, mode, clock, u, d);
            c.restore();
            fill(alpha(i % 2 == 0 ? RED : CYAN, 0.6f * amt));
            rect(c, -20, y, W + 20, y + 3);
        }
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
            lab = "NEXT · " + (m < 60 ? "IN " + m + "M" : m < 24 * 60 && sameDay(d.wallMs, b) ? hm(d, b) : "TOMORROW " + hm(d, b));
            if (m <= 15) col = CYAN;
        }
        addT(lab, d.calT[0] == null || d.calT[0].isEmpty() ? "(NO TITLE)" : d.calT[0].toUpperCase(Locale.US), col);
    }

    private static boolean sameDay(long a, long b) {
        Calendar x = Calendar.getInstance(), y = Calendar.getInstance(); x.setTimeInMillis(a); y.setTimeInMillis(b);
        return x.get(Calendar.YEAR) == y.get(Calendar.YEAR) && x.get(Calendar.DAY_OF_YEAR) == y.get(Calendar.DAY_OF_YEAR);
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

    // ---------------------------------------------------------------- modules
    /** reorderable content modules (clock + weather form the fixed header) and their heights */
    public static final int[] DEF_ORDER = {6, 9, 10, 2, 3, 4, 5, 8};

    public static final int MOD_CLOCK = 0, MOD_WX = 1, MOD_DEV = 2, MOD_SKY = 3, MOD_SEN = 4, MOD_CAL = 5, MOD_SEARCH = 6,
            MOD_TODO = 7, MOD_NOTES = 8, MOD_MUSIC = 9, MOD_WIDGET = 10, NMOD = 11;


    // ---- hosted widget slot: the launcher places a real app widget over this frame (rect handed over in pixels)





    /** concept "fieldset": square border, label notched into the top edge (e.g. "htop --mini"); returns the label's right edge */
    private float fieldset(Canvas c, float x0, float y0, float x1, float y1, String label, String sub, int col) {
        return fieldset(c, x0, y0, x1, y1, label, sub, col, x0 + 30);
    }

    /** same, label starting at lx (clear of artwork that reaches the top edge) */
    private float fieldset(Canvas c, float x0, float y0, float x1, float y1, String label, String sub, int col, float lx) {
        stroke(BORDER, 2); rect(c, x0, y0, x1, y1);
        if (label == null) return x0;
        String sb = sub == null ? null : " \u00B7 " + sub;
        float wl = tw(label, 24) + (sb == null ? 0 : tw(sb, 24));
        wl = Math.min(wl, Math.max(0, x1 - 260 - lx));
        fill(BLACK); rect(c, lx - 12, y0 - 14, lx + wl + 12, y0 + 14);
        float e = text(c, label, lx, y0 + 9, col, 24);
        if (sb != null) e = text(c, fit(sb, 24, lx + wl - e), e, y0 + 9, COMMENT, 24);
        return e;
    }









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
    private long sRise, sSet, sRise2, mRise, mSet, dayLen = -1, dayDelta, nxDay;




    private String hm(Data d, long ms) {
        Calendar c = Calendar.getInstance(); c.setTimeInMillis(ms);
        int h = c.get(Calendar.HOUR_OF_DAY), m = c.get(Calendar.MINUTE);
        return d.h24 ? (Metro.d2(h) + ":" + Metro.d2(m)) : String.format(Locale.US, "%d:%02d%s", (h + 11) % 12 + 1, m, h < 12 ? "A" : "P");
    }









    // ---------------------------------------------------------------- parts
    private int frameCol = ACCENT;
    private void frame(Canvas c, int accent) {
        frameCol = accent;
        float k = 44, b = H - M;
        stroke(accent, 3); poly(c, false, M, M + k, M, M, M + k, M);
        stroke(BORDER, 2);
        poly(c, false, W - M - k, M, W - M, M, W - M, M + k);
        poly(c, false, M, b - k, M, b, M + k, b);
        poly(c, false, W - M - k, b, W - M, b, W - M, b - k);
    }


    // ---------------------------------------------------------------- helpers
    private void bar(Canvas c, float x0, float y, float frac, int col) { bar(c, x0, y, frac, col, 40); }
    /** htop-style meter: n thin ticks, 16 units apart */
    private void bar(Canvas c, float x0, float y, float frac, int col, int n) {
        int on = Math.round(Math.max(0, Math.min(1, frac)) * n);
        for (int i = 0; i < n; i++) { fill(i < on ? col : BORDER); rect(c, x0 + i * 16, y, x0 + i * 16 + 6, y + 24); }
    }
    private static int alpha(int col, float a) {
        a = a < 0 ? 0 : a > 1 ? 1 : a;
        return (col & 0x00FFFFFF) | (Math.round(((col >>> 24) & 0xFF) * a) << 24);
    }
    private void stroke(int col, float w) { p.setStyle(Paint.Style.STROKE); p.setColor(col); p.setStrokeWidth(w * s); p.setPathEffect(null); }
    private void fill(int col) { p.setStyle(Paint.Style.FILL); p.setColor(col); p.setPathEffect(null); }
    private void rect(Canvas c, float l, float t, float r, float b) { c.drawRect(l * s, t * s, r * s, b * s, p); }
    private void poly(Canvas c, boolean close, float... xy) {
        path.reset(); path.moveTo(xy[0] * s, xy[1] * s);
        for (int i = 2; i < xy.length; i += 2) path.lineTo(xy[i] * s, xy[i + 1] * s);
        if (close) path.close();
        c.drawPath(path, p);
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
    private float text(Canvas c, String t, float x, float y, int col, float size) {
        p.setStyle(Paint.Style.FILL); p.setPathEffect(null); p.setColor(col); p.setTextSize(z(size) * s);
        c.drawText(t, x * s, y * s, p);
        return x + p.measureText(t) / s;
    }
}
