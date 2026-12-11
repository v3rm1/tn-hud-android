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
        public void pushMotion(float x, float y, float z, float a, float b, float cc) {
            ax[mHead] = x; ay[mHead] = y; az[mHead] = z; gx[mHead] = a; gy[mHead] = b; gz[mHead] = cc;
            mHead = (mHead + 1) % MN; if (mLen < MN) mLen++;
        }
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
        /** visible (non-empty) tabs -> out[i] = tab index 0..2; returns count */
        public int visibleTabs(int[] out) {
            int n = 0;
            for (int t = 0; t < 3; t++) { boolean any = false; for (boolean b : mods[1 + t]) any |= b; if (any) out[n++] = t; }
            return n;
        }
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
    private final RectF oval = new RectF();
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
    private boolean hSky, hDial, hMotion;
    public static final int HIT_NONE = 0, HIT_SKY = 1, HIT_DIAL = 2, HIT_CLOCK = 3, HIT_MOTION = 4, HIT_CAL = 5, HIT_TAB0 = 10;
    private final float[] tabX0 = new float[3], tabX1 = new float[3];
    private int tabN;
    private float cdy;                                          // content shift below the tab bar

    /** px, py in surface pixels */
    // generic tap targets: {x0, y0, x1, y1, action} in design units + a long argument; last added wins
    private final java.util.ArrayList<float[]> taps = new java.util.ArrayList<float[]>();
    private final java.util.ArrayList<Long> tapArgs = new java.util.ArrayList<Long>();
    private float tdy;                                          // vertical offset of the block being drawn
    public long hitArg;
    public static final int A_SKYMODE = 20, A_CALVIEW = 21, A_UTC = 22, A_CLOCKAPP = 23, A_WX = 24, A_BATT = 25, A_STORAGE = 26,
            A_DEVCARE = 27, A_BT = 28, A_NET = 29, A_EVENT = 30, A_DAY = 31, A_NEWEVENT = 32, A_SEARCH = 33, A_VOICE = 34,
            A_MEMCLEAN = 35, A_TASKDONE = 36, A_TASKADD = 37, A_TASKSAPP = 38, A_NOTE_NEW = 39, A_KEEP_NEW = 40, A_NOTES_APP = 41,
            A_KEEP_APP = 42, A_MEDIA_PREV = 43, A_MEDIA_PLAY = 44, A_MEDIA_NEXT = 45, A_MUSIC_APP = 46, A_SHORTCUT = 47, A_SKYOBJ = 48;

    private void tap(float x0, float y0, float x1, float y1, int act, long arg) {
        taps.add(new float[]{x0, y0 + tdy, x1, y1 + tdy, act}); tapArgs.add(arg);
    }

    /** px, py in surface pixels; returns the action (HIT_NONE if nothing) and sets hitArg */
    public float hitY0, hitY1;                               // rect of the last hit, design units
    /** shortcuts that open system screens (Settings, Device care): gated by the tap setting */
    public static boolean systemAction(int a) { return a == A_BATT || a == A_STORAGE || a == A_DEVCARE || a == A_BT || a == A_NET || a == A_MEMCLEAN; }

    public int hit(float px, float py) {
        float x = px / s, y = py / s;
        for (int i = taps.size() - 1; i >= 0; i--) {
            float[] r = taps.get(i);
            if (x >= r[0] - 8 && x <= r[2] + 8 && y >= r[1] - 8 && y <= r[3] + 8) { hitArg = tapArgs.get(i); hitY0 = r[1]; hitY1 = r[3]; return (int) r[4]; }
        }
        return HIT_NONE;
    }

    /** small square chip (concept tab style); returns its left edge (chips are laid out right to left) */
    private float chipR(Canvas c, String label, float rx, float base, boolean on, int act, long arg) {
        float w = tw(label, 20) + 28, x0 = rx - w, y0 = base - 26, y1 = base + 10;
        fill(on ? ACCENT : BLACK); rect(c, x0, y0, rx, y1);
        if (!on) { stroke(BORDER, 2); rect(c, x0, y0, rx, y1); }
        textC(c, label, x0 + w / 2, base, on ? BLACK : COMMENT, 20);
        tap(x0, y0, rx, y1, act, arg);
        return x0;
    }

    // ---- header font: JetBrains Mono (SIL OFL 1.1), clock in the hologram style
    private Typeface clockTf;
    public void setClockTypeface(Typeface t) { clockTf = t; }

    private float textF(Canvas c, String t, float x, float y, int col, float size) {
        p.setTypeface(clockTf != null ? clockTf : Typeface.MONOSPACE);
        float r = text(c, t, x, y, col, size);
        p.setTypeface(Typeface.MONOSPACE);
        return r;
    }

    private float textFR(Canvas c, String t, float rx, float y, int col, float size) {
        p.setTypeface(clockTf != null ? clockTf : Typeface.MONOSPACE);
        float x = textR(c, t, rx, y, col, size);
        p.setTypeface(Typeface.MONOSPACE);
        return x;
    }

    /** clock glyphs: flat colour over a soft glow (glowCol at 35 %); returns right edge */
    private float holo(Canvas c, String t, float x, float y, float size, int col, int glowCol) {
        Typeface tf = clockTf != null ? clockTf : Typeface.MONOSPACE;
        p.setTypeface(tf); p.setTextSize(size * s);
        float w = p.measureText(t) / s;
        if (glowCol != 0) {
            g.setStyle(Paint.Style.FILL); g.setTypeface(tf); g.setTextSize(size * s); g.setColor(alpha(glowCol, 0.35f));
            c.drawText(t, x * s, y * s, g);
            g.setStyle(Paint.Style.STROKE);
        }
        p.setStyle(Paint.Style.FILL); p.setPathEffect(null); p.setColor(col);
        c.drawText(t, x * s, y * s, p);
        p.setTypeface(Typeface.MONOSPACE);
        return x + w;
    }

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
    private final Calendar loopCal = Calendar.getInstance();

    private boolean metro(Data d) { return lockPainter != null; }   // the one lock (MetroLock) is the only lock

    private void scene(Canvas c, int mode, long clock, float u, Data d) {
        if (mode == LOCKED) { if (metro(d)) lockPainter.draw(c, clock, d); else c.drawColor(BLACK); }
        else if (mode == UNLOCKING) {                       // the unlock: the lock screen slides up like a curtain over home
            dashboard(c, d, 1f, 0);
            float off = ease(seg(u, 0, 450)) * ph;
            if (off < ph && metro(d)) {
                c.save();
                c.clipRect(-20 * s, -20 * s, pw + 20 * s, ph - off);
                c.translate(0, -off);
                c.drawColor(BLACK);
                lockPainter.draw(c, clock, d);
                c.restore();
            }
        }
        else {
            dashboard(c, d, 1f, 0);
            if (d.wallMs < d.tapHintUntil) {                  // double-tap prompt over the tapped row
                float y = Math.max(140, d.tapHintY0 - 10), w = tw("TAP AGAIN TO OPEN", 24) + 48;
                fill(BLACK); rect(c, 720 - w / 2, y - 40, 720 + w / 2, y + 8);
                stroke(CYAN, 2); rect(c, 720 - w / 2, y - 40, 720 + w / 2, y + 8);
                textC(c, "TAP AGAIN TO OPEN", 720, y - 8, CYAN, 24);
            }
        }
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
    static float modH(int m) { switch (m) { case 6: return 150; case 9: return 180; case 2: return 720; case 3: return 570; case 4: return 670; case 5: return 640; case 10: return 440; default: return 150; } }
    /** order with unknown ids dropped and missing ones appended */
    public static int[] cleanOrder(int[] o, int[] def) {
        int[] out = new int[def.length]; int n = 0;
        if (o != null) for (int m : o) { boolean ok = false, dup = false; for (int x : def) ok |= x == m; for (int i = 0; i < n; i++) dup |= out[i] == m; if (ok && !dup) out[n++] = m; }
        for (int x : def) { boolean have = false; for (int i = 0; i < n; i++) have |= out[i] == x; if (!have) out[n++] = x; }
        return out;
    }

    public static final int MOD_CLOCK = 0, MOD_WX = 1, MOD_DEV = 2, MOD_SKY = 3, MOD_SEN = 4, MOD_CAL = 5, MOD_SEARCH = 6,
            MOD_TODO = 7, MOD_NOTES = 8, MOD_MUSIC = 9, MOD_WIDGET = 10, NMOD = 11;
    static final String[] MOD_TAB = {"MIN", "MIN", "DEV", "SKY", "SEN", "CAL", "SRCH", "TODO", "NOTE", "MEDIA", "WDGT"};
    private boolean hClock, hCal;
    private float hCalY0, hCalY1, tabY0, tabY1;

    private void dashboard(Canvas c, Data d, float dec, long seed) {
        wgShown = false;
        frame(c, ACCENT);
        float x0 = M + 40, xr = W - M - 40;
        hSky = false; hDial = false; hMotion = false; hClock = false; hCal = false; tabN = 0; cdy = 0;
        taps.clear(); tapArgs.clear(); tdy = 0;
        d.labShown = false;
        int[] vt = new int[3];
        int nt = d.visibleTabs(vt);
        boolean tabbed = d.splitPages && nt >= 1;
        int pg = Math.max(0, Math.min(nt - 1, d.page));
        boolean[] on = tabbed ? d.mods[1 + vt[pg]] : d.mods[0];
        float pdec = Math.min(dec, d.pageAnim);

        float y = 110;
        if (on[MOD_CLOCK] || on[MOD_WX]) {
            if (on[MOD_CLOCK]) { tap(x0, 110, 840, 470, A_CLOCKAPP, 0); clockBlock(c, d, dec, seed); hClock = true; }
            if (on[MOD_WX]) { tap(xr - 430, 140, xr, 460, A_WX, 0); weatherBlock(c, d, dec, seed); }
            rule(c, x0, xr, 500, frameCol);
            y = 500;
        }
        if (tabbed && nt >= 2) {                               // tab bar
            float gap = 14, x1 = xr, t0 = y + 14, t1 = y + 64;
            for (int i = nt - 1; i >= 0; i--) {
                boolean act = i == pg;
                String tl = String.format(Locale.US, "%02d %s", i + 1, tabLabel(d, vt[i]));
                float bw = Math.max(150, tw(tl, 24) + 36), a0 = x1 - bw;
                if (act) { fill(ACCENT); rect(c, a0, t0, x1, t1); } else { stroke(BORDER, 2); rect(c, a0, t0, x1, t1); }
                textC(c, tl, a0 + bw / 2, t1 - 16, act ? BLACK : COMMENT, 24);
                tabX0[i] = a0; tabX1[i] = x1;
                tap(a0, t0, x1, t1, HIT_TAB0 + i, 0);
                x1 = a0 - gap;
            }
            tabN = nt; tabY0 = t0; tabY1 = t1;
            float px = text(c, "tn@" + d.model.toLowerCase(Locale.US), x0, t1 - 16, MAGENTA, 24);
            px = text(c, ":", px, t1 - 16, COMMENT, 24);
            px = text(c, "~/" + tabLabel(d, vt[pg]).replace("+", "").toLowerCase(Locale.US), px, t1 - 16, BLUE, 24);
            text(c, "$", px, t1 - 16, COMMENT, 24);
            y += 70;
        }
        // content modules, stacked top to bottom; whatever doesn't fit above the dock is counted, not drawn
        float limit = d.noDock ? H - M - 262 : H - 400;
        if (d.scOn && d.scN > 0) {                               // shortcut row sits between the modules and the dock / readouts
            float sy1 = limit - 10, sy0 = sy1 - 96;
            shortcutRow(c, d, sy0, sy1);
            limit = sy0 - 30;
        }
        int[] order = cleanOrder(d.order[tabbed ? 1 + vt[pg] : 0], DEF_ORDER);
        int hidden = 0;
        for (int k = 0; k < order.length; k++) {
            int m = order[k];
            if (!on[m]) continue;
            float hk = modH(m);
            if (y + hk - 30 > limit) { hidden++; continue; }
            if (m == MOD_SEARCH) searchBlock(c, y);
            else if (m == MOD_MUSIC) musicBlock(c, d, y);
            else if (m == MOD_NOTES) notesBlock(c, y);
            else if (m == MOD_WIDGET) widgetBlock(c, d, y, y + hk - 30);
            else if (m == MOD_DEV) { c.save(); c.translate(0, (y - 500) * s); tdy = y - 500; deviceBlock(c, d, pdec, seed + 10); tdy = 0; c.restore(); }
            else if (m == MOD_SKY) sky(c, d, pdec, seed + 60, y + 70);
            else if (m == MOD_SEN) { lab(c, d, pdec, seed + 70, y + 70); d.labShown = true; }
            else calendar(c, d, pdec, seed + 90, y);
            y += hk;
        }
        if (hidden > 0) text(c, "+" + hidden + " MODULE" + (hidden > 1 ? "S" : "") + " HIDDEN · NO ROOM · USE TABS OR TURN SOME OFF IN THE APP", x0, y + 10, COMMENT, 22);
        if (d.noDock) {
            boolean off = d.net == null || "OFFLINE".equals(d.net);
            float b0 = H - M - 210, b1 = b0 + 96;                       // command line (the drawer search is one swipe away)
            fill(0xFF05070D); rect(c, x0, b0, xr, b1);
            stroke(ACCENT, 2); rect(c, x0, b0, xr, b1);
            float cy = (b0 + b1) / 2 + 10;
            float ex = text(c, "\u276F ", x0 + 28, cy, GREEN, 30);
            ex = text(c, "run, open or ask\u2026", ex, cy, COMMENT, 30);
            fill(ACCENT); rect(c, ex + 12, cy - 26, ex + 28, cy + 4);
            String sw = "\u2191 SWIPE";
            float sw0 = xr - 28 - tw(sw, 20) - 16;
            stroke(BORDER, 2); rect(c, sw0, cy - 26, xr - 28, cy + 6);
            textC(c, sw, (sw0 + xr - 28) / 2, cy - 2, COMMENT, 20);
            float sy = b1 + 56;
            float lx = text(c, decode(off ? "SYS//OFFLINE" : "SYS//ONLINE", dec, seed + 300), x0, sy, COMMENT, 22);
            lx = text(c, decode("  " + d.model + " \u00B7 LINK ", dec, seed + 301), lx, sy, COMMENT, 22);
            text(c, decode((off ? "OFFLINE" : d.net) + (d.vpn ? "+VPN" : ""), dec, seed + 302), lx, sy, off ? RED : GREEN, 22);
        }
    }

    // ---- hosted widget slot: the launcher places a real app widget over this frame (rect handed over in pixels)
    public int wgL, wgT, wgR, wgB; public boolean wgShown;

    private void widgetBlock(Canvas c, Data d, float y0, float y1) {
        float x0 = M + 40, xr = W - M - 40, b0 = y0 + 60;
        fieldset(c, x0, b0, xr, y1, "widget", d.widgetLabel, ACCENT);
        if (!d.launcherMode) textC(c, "NEEDS THE TN-HUD LAUNCHER", (x0 + xr) / 2, (b0 + y1) / 2 + 8, COMMENT, 22);
        else if (d.widgetLabel == null) textC(c, "LONG-PRESS HOME \u203A CHOOSE WIDGET", (x0 + xr) / 2, (b0 + y1) / 2 + 8, COMMENT, 22);
        wgL = Math.round((x0 + 6) * s); wgT = Math.round((b0 + 6) * s); wgR = Math.round((xr - 6) * s); wgB = Math.round((y1 - 6) * s);
        wgShown = true;
    }

    /** [01] WHATSAPP-style text blocks, equal width, single tap opens the app */
    private void shortcutRow(Canvas c, Data d, float y0, float y1) {
        float x0 = M + 40, xr = W - M - 40, gap = 16, n = d.scN, w = (xr - x0 - (n - 1) * gap) / n;
        for (int i = 0; i < d.scN; i++) {
            float a = x0 + i * (w + gap), b = a + w;
            boolean ok = d.scOk[i];
            stroke(BORDER, 2); box(c, a, y0, b, y1);
            text(c, Metro.d2(i + 1), a + 16, y0 + 26, COMMENT, 16);
            String l = d.scLabel[i] == null ? "--" : d.scLabel[i];
            String bd = d.scBadge[i] > 0 ? (d.scBadge[i] > 99 ? "99+" : String.valueOf(d.scBadge[i])) : null;
            float bw = bd == null ? 0 : tw(bd, 20) + 12;
            String lf = fit(l, 26, w - 36 - (bw > 0 ? bw + 10 : 0));
            float lw = tw(lf, 26) + (bw > 0 ? bw + 10 : 0), lx = (a + b) / 2 - lw / 2, ly = (y0 + y1) / 2 + 12;
            float le = text(c, lf, lx, ly, ok ? FG : COMMENT, 26);
            if (bd != null) { fill(ACCENT); rect(c, le + 10, ly - 22, le + 10 + bw, ly + 4); textC(c, bd, le + 10 + bw / 2, ly, BLACK, 20); }
            tap(a, y0, b, y1, A_SHORTCUT, i);
        }
    }

    // ---------------------------------------------------------------- media, to-do, notes
    private void sectionTitle(Canvas c, String t, String sub, float y) {
        header(c, sub == null ? t : t + " \u00B7 " + sub, M + 40, y + 30, W - 2 * M - 80);
    }

    private void box(Canvas c, float x0, float y0, float x1, float y1) { rect(c, x0, y0, x1, y1); }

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

    /** terminal label form of a section title: "// SKY · NOW" -> "sky · now" */
    private static String lbl(String t) {
        if (t.startsWith("// ")) t = t.substring(3);
        return t.toLowerCase(Locale.US);
    }

    /** concept status rule: accent for the first 18 %, border colour after */
    private void rule(Canvas c, float x0, float x1, float y, int accent) {
        float m = x0 + (x1 - x0) * 0.18f;
        stroke(BORDER, 2); ln(c, m, y, x1, y);
        stroke(accent, 3); ln(c, x0, y, m, y);
    }

    /** media: what's playing (when the player broadcasts it) + prev / play-pause / next */
    private void musicBlock(Canvas c, Data d, float y) {
        float x0 = M + 40, xr = W - M - 40, b0 = y + 60, b1 = y + 160;
        fieldset(c, x0, b0, xr, b1, "/dev/audio", d.mApp, MAGENTA);
        float bx = xr - 3 * 100 - 10;
        String t = d.mTitle != null ? d.mTitle.toUpperCase(Locale.US) : d.mPlaying ? "PLAYING" : "NOTHING PLAYING";
        text(c, fit(t, 30, bx - x0 - 60), x0 + 28, b0 + 44, d.mTitle != null ? FG : d.mPlaying ? CYAN : COMMENT, 30);
        String a = d.mArtist != null ? d.mArtist.toUpperCase(Locale.US) : d.mPlaying && d.mTitle == null ? "PLAYER SENDS NO TRACK INFO" : "";
        text(c, fit(a, 22, bx - x0 - 60), x0 + 28, b0 + 78, COMMENT, 22);
        tap(x0, b0, bx - 10, b1, A_MUSIC_APP, 0);
        int[] acts = {A_MEDIA_PREV, A_MEDIA_PLAY, A_MEDIA_NEXT};
        for (int i = 0; i < 3; i++) {
            float cx = bx + 50 + i * 100, cy = (b0 + b1) / 2;
            if (i == 1) { fill(MAGENTA); rect(c, cx - 38, cy - 38, cx + 38, cy + 38); }
            else { stroke(BORDER, 2); rect(c, cx - 36, cy - 36, cx + 36, cy + 36); }
            int gc = i == 1 ? BLACK : FG;
            fill(gc);
            if (i == 0) { poly(c, true, cx + 12, cy - 13, cx + 12, cy + 13, cx - 6, cy); rect(c, cx - 12, cy - 13, cx - 7, cy + 13); }
            else if (i == 2) { poly(c, true, cx - 12, cy - 13, cx - 12, cy + 13, cx + 6, cy); rect(c, cx + 7, cy - 13, cx + 12, cy + 13); }
            else if (d.mPlaying) { rect(c, cx - 11, cy - 14, cx - 3, cy + 14); rect(c, cx + 3, cy - 14, cx + 11, cy + 14); }
            else poly(c, true, cx - 8, cy - 15, cx - 8, cy + 15, cx + 15, cy);
            tap(cx - 48, b0, cx + 48, b1, acts[i], 0);
        }
    }

    /** notes: shortcut buttons (Samsung Notes and Keep don't expose note content to other apps) */
    private void notesBlock(Canvas c, float y) {
        float x0 = M + 40, xr = W - M - 40, b0 = y + 62, b1 = y + 122, gap = 16;
        sectionTitle(c, "// NOTES", null, y);
        String[] lb = {"+ SAMSUNG NOTE", "+ KEEP NOTE", "SAMSUNG NOTES", "KEEP"};
        int[] ac = {A_NOTE_NEW, A_KEEP_NEW, A_NOTES_APP, A_KEEP_APP};
        float w = (xr - x0 - 3 * gap) / 4;
        for (int i = 0; i < 4; i++) {
            float a = x0 + i * (w + gap);
            fill(i < 2 ? alpha(ACCENT, 0.10f) : BLACK);
            box(c, a, b0, a + w, b1);
            stroke(i < 2 ? ACCENT : BORDER, 2); box(c, a, b0, a + w, b1);
            textC(c, fit(lb[i], 20, w - 20), a + w / 2, b0 + 38, i < 2 ? FG : COMMENT, 20);
            tap(a, b0, a + w, b1, ac[i], 0);
        }
    }

    /** search bar: opens Google search; mic opens voice search */
    private void searchBlock(Canvas c, float y) {
        float x0 = M + 40, xr = W - M - 40, t0 = y + 30, t1 = y + 110;
        fill(0xFF05070D); rect(c, x0, t0, xr, t1);
        stroke(BORDER, 2); rect(c, x0, t0, xr, t1);
        float ex = text(c, "\u276F ", x0 + 28, t0 + 50, GREEN, 28);
        ex = text(c, "search the web\u2026", ex, t0 + 50, COMMENT, 28);
        fill(ACCENT); rect(c, ex + 10, t0 + 26, ex + 26, t0 + 54);
        float mx = xr - 60, my = t0 + 40;
        stroke(MAGENTA, 3);
        rect(c, mx - 9, my - 22, mx + 9, my + 6);
        oval.set((mx - 18) * s, (my - 14) * s, (mx + 18) * s, (my + 16) * s); c.drawArc(oval, 0, 180, false, p);
        ln(c, mx, my + 16, mx, my + 24);
        tap(x0, t0, xr - 120, t1, A_SEARCH, 0);
        tap(xr - 120, t0, xr, t1, A_VOICE, 0);
    }

    private String tabLabel(Data d, int tab) {
        boolean[] m = d.mods[1 + tab];
        int first = -1, n = 0;
        for (int i = MOD_DEV; i < NMOD; i++) if (m[i] && i != MOD_SEARCH && i != MOD_TODO) { if (first < 0) first = i; n++; }
        return first < 0 ? "MIN" : MOD_TAB[first] + (n > 1 ? "+" : "");
    }

    private void clockBlock(Canvas c, Data d, float dec, long seed) {
        float x0 = M + 40, xr = W - M - 40;
        // ---- clock / date / alarm (left)
        Calendar cal = d.clockUtc ? Calendar.getInstance(java.util.TimeZone.getTimeZone("UTC")) : Calendar.getInstance();
        cal.setTimeInMillis(d.wallMs);
        int hh = cal.get(Calendar.HOUR_OF_DAY), mm = cal.get(Calendar.MINUTE), ss = cal.get(Calendar.SECOND);
        String hm = d.h24 ? (Metro.d2(hh) + ":" + Metro.d2(mm))
                : (String.valueOf((hh + 11) % 12 + 1) + ":" + Metro.d2(mm));
        float cx = holo(c, decode(hm, dec, seed), x0 - 8, 334, 236 * Metro.clockK, FG, ACCENT);   // Settings › Clock size
        holo(c, (":" + Metro.d2(ss)), cx + 4, 334, 84 * Metro.clockK, COMMENT, 0);
        if (!d.h24 && !d.clockUtc) textF(c, hh < 12 ? "AM" : "PM", cx + 12, 258, COMMENT, 38);
        if (d.clockUtc) textF(c, "UTC", cx + 12, 258, MAGENTA, 38);
        String date = (d.clockUtc ? "UTC " : "") + String.format(Locale.US, "%ta %<td %<tb", cal).toUpperCase(Locale.US);
        float de = textF(c, decode(date, dec, seed + 1), x0, 402, FG, 38);
        de = textF(c, decode(String.format(Locale.US, "  WK %02d  DOY %03d", cal.get(Calendar.WEEK_OF_YEAR), cal.get(Calendar.DAY_OF_YEAR)), dec, seed + 6), de, 402, COMMENT, 38);
        float uw = tw("UTC", 20) + 28;
        chipR(c, "UTC", de + 20 + uw, 398, d.clockUtc, A_UTC, 0);
        fill(YELLOW); poly(c, true, x0 + 8, 432, x0 + 18, 442, x0 + 8, 452, x0 - 2, 442);
        textF(c, decode(d.alarm != null ? d.alarm : "NO SCHEDULED OPS", dec, seed + 2), x0 + 30, 452, d.alarm != null ? YELLOW : COMMENT, 30);

    }

    private void weatherBlock(Canvas c, Data d, float dec, long seed) {
        float x0 = M + 40, xr = W - M - 40;
        if (d.wallMs < d.wxHourlyUntil && d.hrT != null) { hourlyStrip(c, d, xr - 430, xr); return; }
        // ---- weather (right)
        textR(c, "wx@" + (d.wxCity != null ? d.wxCity.toLowerCase(Locale.US) : "no-location"), xr, 170, COMMENT, 24);
        if (!Float.isNaN(d.wxTemp)) {
            int tcol = d.wxTemp <= 0 ? CYAN : d.wxTemp >= 25 ? YELLOW : FG;
            textFR(c, decode(String.format(Locale.US, "%.0f°", d.wxTemp), dec, seed + 3), xr, 322, tcol, 168);
            textR(c, decode(wmo(d.wxCode), dec, seed + 4), xr, 372, CYAN, 30);
            String sub = (Float.isNaN(d.wxHi) ? "" : String.format(Locale.US, "H %.0f° L %.0f°", d.wxHi, d.wxLo))
                    + (Float.isNaN(d.wxWind) ? "" : String.format(Locale.US, " · %.0f M/S", d.wxWind))
                    + (d.wxRh < 0 ? "" : (" · " + String.valueOf(d.wxRh) + "%"));
            textR(c, decode(sub, dec, seed + 5), xr, 412, COMMENT, 24);
            Calendar u = Calendar.getInstance(); u.setTimeInMillis(d.wxUpd);
            textR(c, String.format(Locale.US, "UPD %02d:%02d%s", u.get(Calendar.HOUR_OF_DAY), u.get(Calendar.MINUTE), d.wxErr ? " · STALE" : ""),
                    xr, 448, d.wxErr ? RED : COMMENT, 20);
        } else {
            textFR(c, "--°", xr, 322, COMMENT, 168);
            textR(c, d.wxCity == null ? "SET CITY IN TN-HUD APP" : d.wxErr ? "WX LINK DOWN" : "ACQUIRING", xr, 372, d.wxErr ? RED : YELLOW, 26);
        }
    }

    // ---- tapped sky object: rise / highest / set over the next 24 h, current position
    private int siBody = -99; private long siAt; private long[] siEv = new long[3]; private double siMax;

    private void skyInfo(Canvas c, Data d, int body, float xa, float y0, float xb, float y1) {
        double la = d.obsLat, lo = d.obsLon;
        long now = d.wallMs;
        if (body != siBody || now - siAt > 300000L) {
            siBody = body; siAt = now;
            double h0 = body == Astro.MOON ? 0.125 : -0.5667;
            siEv[0] = Astro.crossing(body, now, now + 86400000L, la, lo, h0, true, 600000L);
            siEv[2] = Astro.crossing(body, now, now + 86400000L, la, lo, h0, false, 600000L);
            long bt = 0; double bm = -99;
            for (long t = now; t < now + 86400000L; t += 600000L) { double a = Astro.pos(body, t, la, lo)[0]; if (a > bm) { bm = a; bt = t; } }
            for (long t = bt - 600000L; t <= bt + 600000L; t += 60000L) { double a = Astro.pos(body, t, la, lo)[0]; if (a > bm) { bm = a; bt = t; } }
            siEv[1] = bt; siMax = bm;
        }
        fill(BLACK); rect(c, xa - 10, y0 + 30, xb - 20, y1 - 30);
        String name = body == Astro.MOON ? "MOON" : Astro.PNAME[body];
        double[] q = Astro.pos(body, now, la, lo);
        float y = y0 + 80, lw = 150, vmax = xb - 30 - xa - lw;
        text(c, "// " + name, xa, y0 + 70, CYAN, 26);
        textR(c, "TAP AGAIN TO CLOSE", xb - 30, y0 + 70, COMMENT, 18);
        y += 40;
        String[] card = {"N", "NE", "E", "SE", "S", "SW", "W", "NW"};
        y = row(c, "NOW", String.format(Locale.US, "ALT %+.0f° · AZ %.0f° %s", q[0], q[1], card[(int) Math.round(q[1] / 45) % 8]), q[0] > 0 ? CYAN : COMMENT, xa, y, lw, vmax, 1f, 0);
        y = row(c, "RISES", siEv[0] > 0 ? dayHm(d, siEv[0]) : q[0] > 0 ? "UP ALL DAY" : "DOES NOT RISE", FG, xa, y, lw, vmax, 1f, 0);
        y = row(c, "HIGHEST", siMax > -90 ? String.format(Locale.US, "%s · %.0f°", dayHm(d, siEv[1]), siMax) : "--", siMax > 0 ? YELLOW : COMMENT, xa, y, lw, vmax, 1f, 0);
        y = row(c, "SETS", siEv[2] > 0 ? dayHm(d, siEv[2]) : q[0] > 0 ? "DOES NOT SET" : "--", FG, xa, y, lw, vmax, 1f, 0);
        if (body == Astro.MOON) {
            double[] ph = Astro.moonPhase(now);
            row(c, "LIT", String.format(Locale.US, "%.0f%% · %.0fK KM", ph[0] * 100, Astro.moonDistKm(now) / 1000), FG, xa, y, lw, vmax, 1f, 0);
        } else {
            double[] sn = Astro.pos(Astro.SUN, now, la, lo);
            double a1 = Math.toRadians(q[0]), a2 = Math.toRadians(sn[0]), dz = Math.toRadians(q[1] - sn[1]);
            double el = Math.toDegrees(Math.acos(Math.max(-1, Math.min(1, Math.sin(a1) * Math.sin(a2) + Math.cos(a1) * Math.cos(a2) * Math.cos(dz)))));
            row(c, "FROM SUN", String.format(Locale.US, "%.0f°%s", el, el < 15 ? " · LOST IN THE GLARE" : ""), el < 15 ? COMMENT : FG, xa, y, lw, vmax, 1f, 0);
        }
    }

    private String dayHm(Data d, long t) {
        boolean tomorrow = dayStart(t) != dayStart(d.wallMs);
        return (tomorrow ? "TMRW " : "") + hm(d, t);
    }

    /** next 12 h: temperature line with values every 3 h, precipitation probability bars (tap the weather again to close) */
    private void hourlyStrip(Canvas c, Data d, float xa, float xb) {
        textR(c, "// WX · NEXT 12 H", xb, 170, COMMENT, 24);
        long t0 = d.wallMs - d.wallMs % 3600000L;
        int i0 = -1;
        for (int i = 0; i < d.hrT.length; i++) if (d.hrT[i] >= t0) { i0 = i; break; }
        if (i0 < 0) { textR(c, "NO HOURLY DATA", xb, 300, COMMENT, 24); return; }
        int n = Math.min(12, d.hrT.length - i0);
        if (n < 2) { textR(c, "NO HOURLY DATA", xb, 300, COMMENT, 24); return; }
        float lo = Float.MAX_VALUE, hi = -Float.MAX_VALUE;
        for (int i = 0; i < n; i++) { float v = d.hrTemp[i0 + i]; if (!Float.isNaN(v)) { lo = Math.min(lo, v); hi = Math.max(hi, v); } }
        if (hi - lo < 4) { float m = (hi + lo) / 2; lo = m - 2; hi = m + 2; }
        float y0 = 220, y1 = 330, py0 = 350, py1 = 410, cw = (xb - xa) / n;
        for (int i = 0; i < n; i++) {
            float pop = d.hrPop == null ? Float.NaN : d.hrPop[i0 + i], x = xa + i * cw;
            if (!Float.isNaN(pop)) {
                fill(alpha(CYAN, 0.25f + 0.5f * pop / 100f)); rect(c, x + 4, py1 - (py1 - py0) * pop / 100f, x + cw - 4, py1);
            }
            stroke(LINE, 1); ln(c, x + 4, py1, x + cw - 4, py1);
        }
        path.reset(); boolean st = false;
        for (int i = 0; i < n; i++) {
            float v = d.hrTemp[i0 + i];
            if (Float.isNaN(v)) continue;
            float x = xa + (i + 0.5f) * cw, y = y1 - (v - lo) / (hi - lo) * (y1 - y0);
            if (!st) { path.moveTo(x * s, y * s); st = true; } else path.lineTo(x * s, y * s);
            if (i % 3 == 0) {
                fill(FG); c.drawCircle(x * s, y * s, 5 * s, p);
                textC(c, String.format(Locale.US, "%.0f°", v), x, y - 14, v <= 0 ? CYAN : FG, 24);
                loopCal.setTimeInMillis(d.hrT[i0 + i]); Calendar h = loopCal;
                textC(c, Metro.d2(h.get(Calendar.HOUR_OF_DAY)), x, 448, COMMENT, 20);
            }
        }
        stroke(BLUE, 3); c.drawPath(path, p);
        text(c, "RAIN %", xa, py0 - 6, COMMENT, 16);
    }

    /** device block, drawn in its original coordinates (top = 500) */
    private void deviceBlock(Canvas c, Data d, float dec, long seed) {
        float x0 = M + 40, xr = W - M - 40;
        tap(x0, 540, x0 + 680, 610, A_BATT, 0);
        tap(x0, 640, x0 + 680, 700, A_DEVCARE, 0);
        tap(x0, 730, x0 + 680, 790, A_STORAGE, 0);
        tap(x0, 830, x0 + 680, 1220, A_DEVCARE, 0);
        tap(800, 540, xr, 800, A_BT, 0);
        tap(800, 830, xr, 1220, A_NET, 0);
        // ---- left: bars
        float y0 = 570;
        int lvl = Math.max(0, Math.min(100, d.battery));
        int bc = d.charging ? CYAN : lvl > 50 ? GREEN : lvl > 20 ? YELLOW : RED;
        text(c, decode("CELL", dec, seed + 6), x0, y0, COMMENT, 26);
        float ex = text(c, decode(String.format(Locale.US, "%03d%%", lvl), dec, seed + 7), x0 + 90, y0, FG, 26);
        if (d.charging) text(c, decode(" CHG", dec, seed + 8), ex, y0, CYAN, 26);
        bar(c, x0, y0 + 20, lvl / 100f * dec, bc);
        float ry0 = y0 + 100;
        float ramUsed = d.ramTotal > 0 ? 1f - d.ramAvail / (float) d.ramTotal : 0f;
        text(c, decode("RAM", dec, seed + 9), x0, ry0, COMMENT, 26);
        text(c, decode(d.ramTotal > 0 ? String.format(Locale.US, "%.1f / %.1fG", (d.ramTotal - d.ramAvail) / 1073741824f, d.ramTotal / 1073741824f) : "--",
                dec, seed + 10), x0 + 90, ry0, FG, 26);
        bar(c, x0, ry0 + 20, ramUsed * dec, ramUsed > 0.85f ? RED : BLUE);
        chipR(c, "CLEAN", x0 + 640, ry0, false, A_MEMCLEAN, 0);
        float my = ry0 + 90;
        float used = d.total > 0 ? 1f - d.free / (float) d.total : 0f;
        text(c, decode("STOR", dec, seed + 11), x0, my, COMMENT, 26);
        text(c, decode((Metro.d2(Math.round((1 - used) * 100)) + "% FREE · " + String.valueOf(d.total >> 30) + "G"), dec, seed + 12),
                x0 + 90, my, FG, 26);
        bar(c, x0, my + 20, used * dec, used > 0.9f ? RED : MAGENTA);

        // ---- left: diagnostics
        float dy = 860;
        header(c, "// DIAGNOSTICS", x0, dy, 640);
        dy += 56;
        String[] th = {"NOMINAL", "LIGHT", "MODERATE", "SEVERE", "CRITICAL", "EMERGENCY", "SHUTDOWN"};
        int thc = d.thermal <= 0 ? GREEN : d.thermal == 1 ? YELLOW : RED;
        String therm = (d.thermal >= 0 && d.thermal < th.length ? th[d.thermal] : "--")
                + (Float.isNaN(d.tempC) ? "" : String.format(Locale.US, " · %.1f°C", d.tempC));
        dy = diag(c, "THERM", therm, d.thermal < 0 ? FG : thc, x0, dy, 150, dec, seed + 20);
        String pwr = (d.voltMv > 0 ? String.format(Locale.US, "%.2fV", d.voltMv / 1000f) : "--")
                + (d.health != null ? " · " + d.health : "") + (d.plug != null ? " · " + d.plug : "")
                + (d.saver ? " · SAVER" : "");
        dy = diag(c, "PWR", pwr, d.saver || (d.health != null && !"GOOD".equals(d.health)) ? YELLOW : FG, x0, dy, 150, dec, seed + 21);
        String aud = (d.ringer != null ? d.ringer : "--") + (d.dnd ? " · DND" : "");
        dy = diag(c, "AUDIO", aud, d.dnd || "SILENT".equals(d.ringer) ? MAGENTA : FG, x0, dy, 150, dec, seed + 23);
        if (d.uptimeMs >= 0) {
            long m = d.uptimeMs / 60000;
            dy = diag(c, "UPTIME", (String.valueOf(m / 1440) + "D " + Metro.d2((m / 60) % 24) + "H " + Metro.d2(m % 60) + "M"), FG, x0, dy, 150, dec, seed + 24);
        }
        if (d.os != null) dy = diag(c, "OS", d.os, FG, x0, dy, 150, dec, seed + 25);
        if (d.patch != null) dy = diag(c, "PATCH", d.patch, FG, x0, dy, 150, dec, seed + 26);
        if (d.cpu != null) dy = diag(c, "CPU", d.cpu, FG, x0, dy, 150, dec, seed + 27);

        // ---- right: linked devices
        float xR = 800, wR = xr - xR;
        header(c, "// LINKED DEVICES", xR, 570, wR);
        float by = 626;
        if (d.btState != null) text(c, decode(d.btState, dec, seed + 30), xR, by, d.btN == 0 && d.btState.startsWith("GRANT") ? YELLOW : COMMENT, 24);
        for (int i = 0; i < d.btN && i < 4; i++) {
            String nm = d.btName[i] == null ? "DEVICE" : d.btName[i].toUpperCase(Locale.US);
            nm = fit(nm, 24, 190);
            text(c, decode(nm, dec, seed + 31 + i), xR, by, FG, 24);
            int bl = d.btLvl2[i] >= 0 ? Math.min(d.btLvl[i], d.btLvl2[i]) : d.btLvl[i];
            int col = bl < 0 ? COMMENT : bl > 50 ? GREEN : bl > 20 ? YELLOW : RED;
            int segs = bl < 0 ? 0 : Math.round(bl / 10f * dec);
            for (int k = 0; k < 20; k++) { fill(k < segs * 2 ? col : BORDER); rect(c, xr - 330 + k * 11, by - 20, xr - 330 + k * 11 + 5, by); }
            textR(c, d.btLvl[i] < 0 ? "--" : d.btLvl2[i] >= 0 ? d.btLvl[i] + "\u00B7" + d.btLvl2[i] + "%" : d.btLvl[i] + "%", xr, by, col, 24);
            by += 44;
        }

        // ---- right: network
        float ny = 860;
        header(c, "// NETWORK", xR, ny, wR);
        ny += 56;
        String net = (d.net != null ? d.net : "--") + (d.vpn ? " · VPN" : "");
        ny = diag(c, "LINK", net, "OFFLINE".equals(d.net) ? RED : d.vpn ? GREEN : FG, xR, ny, 130, dec, seed + 40);
        if (d.wifiRssi != Integer.MIN_VALUE || d.linkMbps > 0) {
            String wf = (d.wifiRssi != Integer.MIN_VALUE ? d.wifiRssi + " DBM" : "--") + (d.linkMbps > 0 ? " · ~" + d.linkMbps + " MBPS" : "");
            int wc = d.wifiRssi == Integer.MIN_VALUE ? FG : d.wifiRssi > -60 ? GREEN : d.wifiRssi > -75 ? YELLOW : RED;
            ny = diag(c, "SIGNAL", wf, wc, xR, ny, 130, dec, seed + 41);
        }
        if (d.carrier != null || d.cellLvl >= 0) {
            String cl = (d.carrier != null && d.carrier.length() > 0 ? d.carrier.toUpperCase(Locale.US) : "CELL")
                    + (d.cellLvl >= 0 ? " · LVL " + d.cellLvl + "/4" : "");
            ny = diag(c, "CELL", cl, d.cellLvl < 0 ? FG : d.cellLvl >= 3 ? GREEN : d.cellLvl >= 2 ? YELLOW : RED, xR, ny, 130, dec, seed + 42);
        }
        if (d.totRx >= 0) ny = diag(c, "BOOT", "↓" + bytes(d.totRx) + " ↑" + bytes(d.totTx), FG, xR, ny, 130, dec, seed + 43);
        if (d.mobRx >= 0) ny = diag(c, "MOBILE", "↓" + bytes(d.mobRx) + " ↑" + bytes(d.mobTx), FG, xR, ny, 130, dec, seed + 44);

    }

    // ---------------------------------------------------------------- calendar module
    private static final String[] WD = {"MON", "TUE", "WED", "THU", "FRI", "SAT", "SUN"};

    private static long dayStart(long ms) {
        Calendar c = Calendar.getInstance(); c.setTimeInMillis(ms);
        c.set(Calendar.HOUR_OF_DAY, 0); c.set(Calendar.MINUTE, 0); c.set(Calendar.SECOND, 0); c.set(Calendar.MILLISECOND, 0);
        return c.getTimeInMillis();
    }

    private static long addDays(long day0, int n) {
        Calendar c = Calendar.getInstance(); c.setTimeInMillis(day0); c.add(Calendar.DAY_OF_YEAR, n); return c.getTimeInMillis();
    }

    /** Monday 00:00 of the week containing ms */
    private static long weekStart(long ms) {
        Calendar c = Calendar.getInstance(); c.setTimeInMillis(dayStart(ms));
        int dow = (c.get(Calendar.DAY_OF_WEEK) + 5) % 7;           // Mon = 0
        c.add(Calendar.DAY_OF_YEAR, -dow);
        return c.getTimeInMillis();
    }

    private static int evColor(int c) { return (c & 0x00FFFFFF) == 0 ? 0xFF7AA2F7 : (c | 0xFF000000); }

    private void calendar(Canvas c, Data d, float dec, long seed, float y) {
        float x0 = M + 40, xr = W - M - 40, py = y + 70, ph = 520;
        long now = d.wallMs, today = dayStart(now);
        Calendar cn = Calendar.getInstance(); cn.setTimeInMillis(now);
        String sub = d.calView == 0 ? String.format(Locale.US, "DAY · %ta %<td %<tb", cn).toUpperCase(Locale.US)
                : d.calView == 1 ? ("WEEK " + Metro.d2(cn.get(Calendar.WEEK_OF_YEAR)))
                : String.format(Locale.US, "%tB %<tY", cn).toUpperCase(Locale.US);
        fieldset(c, x0, py, xr, py + ph, "cal", sub.toLowerCase(Locale.US), ACCENT);
        float cxr = chipR(c, "+", xr - 24, py + 8, false, A_NEWEVENT, 0) - 14;
        String[] cv = {"DAY", "WEEK", "MONTH"};
        for (int i = 2; i >= 0; i--) cxr = chipR(c, cv[i], cxr, py + 8, d.calView == i, A_CALVIEW, i) - 8;

        if (d.calState != null && d.calState.startsWith("GRANT")) {
            textC(c, "GRANT CALENDAR ACCESS IN THE TN-HUD APP", (x0 + xr) / 2, py + ph / 2, YELLOW, 26);
            return;
        }
        if (d.calView == 0) calDay(c, d, dec, seed, x0, xr, py, ph, now, today);
        else if (d.calView == 1) calWeek(c, d, dec, x0, xr, py, ph, now, today);
        else calMonth(c, d, x0, xr, py, ph, now, today, cn);
    }

    private void calDay(Canvas c, Data d, float dec, long seed, float x0, float xr, float py, float ph, long now, long today) {
        long tomorrow = addDays(today, 1);
        float lx = x0 + 24, rx = xr - 24, y = py + 46;
        // all-day chips
        float cxp = lx; int allN = 0;
        for (int i = 0; i < d.evN; i++) {
            if (!d.evAll[i] || d.evE[i] <= today || d.evB[i] >= tomorrow) continue;
            allN++;
            if (cxp > rx - 200) continue;
            String t = fit((d.evT[i] == null ? "(NO TITLE)" : d.evT[i]).toUpperCase(Locale.US), 22, 300);
            float w = tw(t, 22) + 28;
            fill(alpha(evColor(d.evCol[i]), 0.28f)); poly(c, true, cxp + 8, y - 28, cxp + w, y - 28, cxp + w, y + 2, cxp, y + 2, cxp, y - 20);
            text(c, t, cxp + 14, y - 6, FG, 22);
            cxp += w + 12;
        }
        if (allN > 0) y += 50;
        // timed events today
        int rows = 0, maxRows = (int) ((py + ph - 30 - y) / 56), shown = 0, total = 0;
        boolean nowDrawn = false;
        for (int i = 0; i < d.evN; i++) {
            if (d.evAll[i] || d.evE[i] <= today || d.evB[i] >= tomorrow) continue;
            total++;
            if (rows >= maxRows) continue;
            boolean past = d.evE[i] <= now, live = d.evB[i] <= now && d.evE[i] > now;
            if (!nowDrawn && !past) {                         // NOW marker before the first event that isn't over
                if (rows < maxRows - 1 && !live) {
                    p.setStyle(Paint.Style.STROKE); p.setColor(CYAN); p.setStrokeWidth(2 * s);
                    p.setPathEffect(new DashPathEffect(new float[]{10 * s, 8 * s}, 0));
                    ln(c, lx + 150, y - 16, rx, y - 16); p.setPathEffect(null);
                    text(c, "NOW " + hm(d, now), lx, y - 8, CYAN, 22);
                    y += 40; rows++;
                }
                nowDrawn = true;
            }
            int col = evColor(d.evCol[i]);
            tap(lx, y - 38, rx, y + 18, A_EVENT, i);
            fill(past ? alpha(col, 0.35f) : col); rect(c, lx + 132, y - 34, lx + 138, y + 10);
            textF(c, hm(d, d.evB[i]), lx, y - 6, past ? COMMENT : FG, 30);
            text(c, "–" + hm(d, d.evE[i]), lx + 2, y + 18, COMMENT, 18);
            String st = live ? "NOW" : past ? "DONE" : rel(d.evB[i] - now);
            float sx = textR(c, st, rx, y - 6, live ? CYAN : past ? LINE : (d.evB[i] - now < 15 * 60000L ? CYAN : COMMENT), 22);
            String t = (d.evT[i] == null || d.evT[i].isEmpty() ? "(NO TITLE)" : d.evT[i]).toUpperCase(Locale.US);
            text(c, decode(fit(t, 28, sx - (lx + 160) - 20), dec, seed + i), lx + 160, y - 6, live ? CYAN : past ? COMMENT : FG, 28);
            if (live) {
                float fr = (now - d.evB[i]) / (float) Math.max(1, d.evE[i] - d.evB[i]);
                fill(LINE); rect(c, lx + 160, y + 10, rx, y + 14);
                fill(CYAN); rect(c, lx + 160, y + 10, lx + 160 + (rx - lx - 160) * fr, y + 14);
            }
            y += 56; rows++; shown++;
        }
        if (total > shown) text(c, "+" + (total - shown) + " MORE TODAY", lx + 160, py + ph - 20, COMMENT, 22);
        if (total == 0) {
            text(c, allN > 0 ? "NO TIMED EVENTS TODAY" : "NO EVENTS TODAY", lx, y + 10, COMMENT, 28);
            for (int i = 0; i < d.evN; i++) if (d.evB[i] >= tomorrow) {     // next upcoming
                Calendar b = Calendar.getInstance(); b.setTimeInMillis(d.evB[i]);
                String when = String.format(Locale.US, "%ta %<td %<tb", b).toUpperCase(Locale.US) + (d.evAll[i] ? "" : " " + hm(d, d.evB[i]));
                text(c, "NEXT · " + when, lx, y + 64, COMMENT, 22);
                text(c, fit((d.evT[i] == null ? "(NO TITLE)" : d.evT[i]).toUpperCase(Locale.US), 28, rx - lx), lx, y + 104, FG, 28);
                break;
            }
        }
    }

    private static String rel(long ms) {
        long m = Math.max(0, ms / 60000);
        return m < 60 ? "IN " + m + "M" : m < 24 * 60 ? ("IN " + String.valueOf(m / 60) + "H " + Metro.d2(m % 60) + "M") : "IN " + (m / 1440) + "D";
    }

    private void calWeek(Canvas c, Data d, float dec, float x0, float xr, float py, float ph, long now, long today) {
        long ws = weekStart(now);
        float gx0 = x0 + 74, gx1 = xr - 16, cw = (gx1 - gx0) / 7, hy = py + 40, ay0 = py + 56, ay1 = py + 84, gy0 = py + 96, gy1 = py + ph - 20;
        int h0 = 7, h1 = 23;
        float perH = (gy1 - gy0) / (h1 - h0);
        // hour grid
        p.setStyle(Paint.Style.STROKE); p.setColor(LINE); p.setStrokeWidth(1.5f * s);
        p.setPathEffect(new DashPathEffect(new float[]{4 * s, 8 * s}, 0));
        for (int h = h0; h <= h1; h += 4) { float yy = gy0 + (h - h0) * perH; ln(c, gx0, yy, gx1, yy); }
        p.setPathEffect(null);
        for (int h = h0 + 1; h < h1; h += 4) textR(c, Metro.d2(h + 3), gx0 - 10, gy0 + (h + 3 - h0) * perH + 8, COMMENT, 18);
        textR(c, "ALL", gx0 - 10, ay1 - 6, COMMENT, 16);
        for (int k = 0; k < 7; k++) {
            long d0 = addDays(ws, k), d1 = addDays(ws, k + 1);
            float cx0 = gx0 + k * cw, cx1 = cx0 + cw - 6;
            boolean isToday = d0 == today;
            Calendar dc = Calendar.getInstance(); dc.setTimeInMillis(d0);
            String hd = WD[k] + " " + dc.get(Calendar.DAY_OF_MONTH);
            tap(cx0, hy - 30, cx1, hy + 8, A_DAY, d0);
            if (isToday) { fill(BLUE); rect(c, cx0, hy - 26, cx1, hy + 6); }
            textC(c, hd, (cx0 + cx1) / 2, hy - 2, isToday ? BLACK : k >= 5 ? MAGENTA : FG, 20);
            stroke(LINE, 1.5f); ln(c, cx0 - 3, gy0, cx0 - 3, gy1);
            int allK = 0;
            for (int i = 0; i < d.evN; i++) {
                if (d.evE[i] <= d0 || d.evB[i] >= d1) continue;
                int col = evColor(d.evCol[i]);
                if (d.evAll[i]) {
                    if (allK < 2) { fill(alpha(col, 0.55f)); rect(c, cx0, ay0 + allK * 14, cx1, ay0 + allK * 14 + 10); }
                    allK++;
                    continue;
                }
                long b = Math.max(d.evB[i], d0), e = Math.min(d.evE[i], d1);
                float hb = (b - d0) / 3600000f, he = (e - d0) / 3600000f;
                if (he <= h0 || hb >= h1) {                   // outside the window: tick at the edge
                    fill(alpha(col, 0.8f)); float ty = hb >= h1 ? gy1 - 4 : gy0; rect(c, cx0 + 4, ty, cx1 - 4, ty + 4);
                    continue;
                }
                float yb = gy0 + (Math.max(hb, h0) - h0) * perH, ye = gy0 + (Math.min(he, h1) - h0) * perH;
                ye = Math.max(ye, yb + 10);
                boolean past = d.evE[i] <= now;
                tap(cx0, yb, cx1, Math.max(ye, yb + 24), A_EVENT, i);
                fill(alpha(col, past ? 0.18f : 0.34f)); rect(c, cx0, yb, cx1, ye - 2);
                fill(past ? alpha(col, 0.5f) : col); rect(c, cx0, yb, cx0 + 5, ye - 2);
                if (ye - yb >= 21) {
                    String t = (d.evT[i] == null ? "" : d.evT[i]).toUpperCase(Locale.US);
                    text(c, fit(t, 16, cw - 18), cx0 + 9, yb + 17, past ? COMMENT : FG, 16);
                }
            }
            if (isToday) {                                    // now line
                float hn = (now - d0) / 3600000f;
                if (hn >= h0 && hn <= h1) {
                    float yn = gy0 + (hn - h0) * perH;
                    stroke(CYAN, 3); ln(c, cx0, yn, cx1, yn);
                    fill(CYAN); c.drawCircle(cx0 * s, yn * s, 6 * s, p);
                }
            }
        }
    }

    private void calMonth(Canvas c, Data d, float x0, float xr, float py, float ph, long now, long today, Calendar cn) {
        Calendar m1 = Calendar.getInstance(); m1.setTimeInMillis(today); m1.set(Calendar.DAY_OF_MONTH, 1);
        int month = m1.get(Calendar.MONTH);
        long gs = weekStart(m1.getTimeInMillis());
        float gx0 = x0 + 74, gx1 = xr - 16, cw = (gx1 - gx0) / 7, hy = py + 40, gy0 = py + 56, gy1 = py + ph - 14, rh = (gy1 - gy0) / 6;
        for (int k = 0; k < 7; k++) textC(c, WD[k].substring(0, 2), gx0 + k * cw + cw / 2, hy, k >= 5 ? MAGENTA : COMMENT, 20);
        for (int r = 0; r < 6; r++) {
            long rowStart = addDays(gs, r * 7);
            loopCal.setTimeInMillis(rowStart); Calendar wc = loopCal;
            textR(c, Metro.d2(wc.get(Calendar.WEEK_OF_YEAR)), gx0 - 14, gy0 + r * rh + 30, LINE, 18);
            for (int k = 0; k < 7; k++) {
                long d0 = addDays(gs, r * 7 + k), d1 = addDays(d0, 1);
                Calendar dc = Calendar.getInstance(); dc.setTimeInMillis(d0);
                boolean inMonth = dc.get(Calendar.MONTH) == month, isToday = d0 == today, past = d0 < today;
                float cx0 = gx0 + k * cw, cy0 = gy0 + r * rh;
                tap(cx0, cy0, cx0 + cw, cy0 + rh, A_DAY, d0);
                stroke(LINE, 1.5f); rect(c, cx0 + 2, cy0 + 2, cx0 + cw - 4, cy0 + rh - 4);
                if (isToday) { fill(ACCENT); rect(c, cx0 + 2, cy0 + 2, cx0 + cw - 4, cy0 + rh - 4); }
                int nc = isToday ? BLACK : !inMonth ? LINE : past ? COMMENT : k >= 5 ? MAGENTA : FG;
                text(c, String.valueOf(dc.get(Calendar.DAY_OF_MONTH)), cx0 + 12, cy0 + 30, nc, 24);
                int dots = 0;
                for (int i = 0; i < d.evN && dots < 5; i++) {
                    if (d.evE[i] <= d0 || d.evB[i] >= d1) continue;
                    if (dots < 4) { fill(isToday ? BLACK : alpha(evColor(d.evCol[i]), inMonth ? 1f : 0.4f)); c.drawCircle((cx0 + 18 + dots * 18) * s, (cy0 + rh - 18) * s, 5 * s, p); }
                    else text(c, "+", cx0 + 14 + 4 * 18, cy0 + rh - 11, isToday ? BLACK : COMMENT, 20);
                    dots++;
                }
            }
        }
    }

    /** open section label: "diagnostics ────────" in the accent colour, rule level with the text */
    private void header(Canvas c, String t, float x, float y, float w) {
        float e = text(c, lbl(t), x, y, ACCENT, 24);
        stroke(BORDER, 2); ln(c, Math.min(e + 16, x + w), y - 8, x + w, y - 8);
    }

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

    private static String bytes(long b) {
        if (b >= 1L << 30) return String.format(Locale.US, "%.1fG", b / 1073741824f);
        if (b >= 1L << 20) return String.format(Locale.US, "%.0fM", b / 1048576f);
        return String.format(Locale.US, "%.0fK", b / 1024f);
    }

    private String fit(String t, float size, float maxw) {
        if (tw(t, size) <= maxw) return t;
        int n = t.length();
        while (n > 1 && tw(t.substring(0, n) + "…", size) > maxw) n--;
        return t.substring(0, n) + "…";
    }

    // ---------------------------------------------------------------- sky now
    private long aAt; private double aLat = Double.NaN, aLon = Double.NaN;
    private long sRise, sSet, sRise2, mRise, mSet, dayLen = -1, dayDelta, nxDay;
    private final float[] dSun = new float[144], dMoon = new float[144];
    private double noonAlt;
    private final float[] pAlt = new float[73], pAz = new float[73];

    private void astroCache(Data d) {
        if (Math.abs(d.wallMs - aAt) < 600000L && d.obsLat == aLat && d.obsLon == aLon) return;
        aAt = d.wallMs; aLat = d.obsLat; aLon = d.obsLon;
        double la = d.obsLat, lo = d.obsLon;
        Calendar c0 = Calendar.getInstance(); c0.setTimeInMillis(d.wallMs);
        c0.set(Calendar.HOUR_OF_DAY, 0); c0.set(Calendar.MINUTE, 0); c0.set(Calendar.SECOND, 0); c0.set(Calendar.MILLISECOND, 0);
        long day0 = c0.getTimeInMillis(), day1 = day0 + 86400000L, dayY = day0 - 86400000L, st = 600000L;
        sRise = Astro.crossing(Astro.SUN, day0, day1, la, lo, -0.833, true, st);
        sSet = Astro.crossing(Astro.SUN, day0, day1, la, lo, -0.833, false, st);
        sRise2 = Astro.crossing(Astro.SUN, day1, day1 + 86400000L, la, lo, -0.833, true, st);
        long yR = Astro.crossing(Astro.SUN, dayY, day0, la, lo, -0.833, true, st), yS = Astro.crossing(Astro.SUN, dayY, day0, la, lo, -0.833, false, st);
        dayLen = sRise > 0 && sSet > sRise ? sSet - sRise : -1;
        dayDelta = dayLen > 0 && yR > 0 && yS > yR ? dayLen - (yS - yR) : 0;
        noonAlt = Astro.culmination(day0, day1, la, lo)[1];
        mRise = Astro.crossing(Astro.MOON, d.wallMs, d.wallMs + 36 * 3600000L, la, lo, -0.833, true, st);
        mSet = Astro.crossing(Astro.MOON, d.wallMs, d.wallMs + 36 * 3600000L, la, lo, -0.833, false, st);
        for (int i = 0; i < 73; i++) { double[] p = Astro.pos(Astro.SUN, day0 + i * 1200000L, la, lo); pAlt[i] = (float) p[0]; pAz[i] = (float) p[1]; }
        for (int i = 0; i < 144; i++) {                                   // 10-min slices for the 24 h dial
            long t = day0 + i * 600000L + 300000L;
            dSun[i] = (float) Astro.pos(Astro.SUN, t, la, lo)[0];
            dMoon[i] = (float) Astro.pos(Astro.MOON, t, la, lo)[0];
        }
        nxDay = day0;
    }

    private void sky(Canvas c, Data d, float dec, long seed, float y0) {
        float x0 = M + 40, xr = W - M - 40, ph = 460;
        long now = d.wallMs;
        if (d.skyMode == 1) {                                   // tonight 22:00 (tomorrow if already past)
            Calendar t = Calendar.getInstance(); t.setTimeInMillis(d.wallMs);
            if (t.get(Calendar.HOUR_OF_DAY) >= 22) t.add(Calendar.DAY_OF_YEAR, 1);
            t.set(Calendar.HOUR_OF_DAY, 22); t.set(Calendar.MINUTE, 0); t.set(Calendar.SECOND, 0); t.set(Calendar.MILLISECOND, 0);
            now = t.getTimeInMillis();
        }
        String title = d.skyMode == 1 ? "// SKY \u00B7 22:00" : d.skyMode == 2 ? "// SKY \u00B7 PLANETS" : "// SKY \u00B7 NOW";
        fieldset(c, x0, y0, xr, y0 + ph, lbl(title), Double.isNaN(d.obsLat) ? "no location" : String.format(Locale.US, "%.2f\u00B0%s %.2f\u00B0%s", Math.abs(d.obsLat), d.obsLat >= 0 ? "N" : "S",
                Math.abs(d.obsLon), d.obsLon >= 0 ? "E" : "W"), d.skyMode == 0 ? ACCENT : BLUE, x0 + 480);
        float cxr = xr - 24;
        String[] sm = {"NOW", "22:00", "PLANETS"};
        for (int i = 2; i >= 0; i--) cxr = chipR(c, sm[i], cxr, y0 + ph + 8, d.skyMode == i, A_SKYMODE, i) - 8;
        float cx = x0 + 230, cy = y0 + ph / 2, R = 196;
        // map frame: horizon, 30/60 deg rings, cardinal ticks
        stroke(LINE, 3); c.drawCircle(cx * s, cy * s, R * s, p);
        p.setPathEffect(new DashPathEffect(new float[]{6 * s, 10 * s}, 0));
        p.setStrokeWidth(2 * s); c.drawCircle(cx * s, cy * s, R * 60 / 90f * s, p); c.drawCircle(cx * s, cy * s, R * 30 / 90f * s, p);
        p.setPathEffect(null);
        stroke(COMMENT, 2); ln(c, cx - 8, cy, cx + 8, cy); ln(c, cx, cy - 8, cx, cy + 8);
        for (int a = 0; a < 360; a += 30) {
            double t = Math.toRadians(a);
            stroke(a % 90 == 0 ? COMMENT : LINE, 3);
            ln(c, cx + (float) Math.sin(t) * R, cy - (float) Math.cos(t) * R, cx + (float) Math.sin(t) * (R + (a % 90 == 0 ? 16 : 9)), cy - (float) Math.cos(t) * (R + (a % 90 == 0 ? 16 : 9)));
        }
        textC(c, "N", cx, cy - R - 24, YELLOW, 22);
        textR(c, "E", cx - R - 22, cy + 8, COMMENT, 22);
        textC(c, "S", cx, cy + R + 40, COMMENT, 22);
        text(c, "W", cx + R + 22, cy + 8, COMMENT, 22);
        float tx = x0 + 480, lw = 150, vmax = xr - 30 - tx - lw;
        if (Double.isNaN(d.obsLat)) {
            textC(c, "AWAITING POSITION", cx, cy + 8, YELLOW, 22);
            text(c, "SET A CITY OR ENABLE LIVE LOCATION IN THE APP", tx, y0 + 80, YELLOW, 22);
            return;
        }

        astroCache(d);
        double la = d.obsLat, lo = d.obsLon;
        // stars + constellation lines (dimmed by daylight / twilight)
        if (d.skyMode != 2 && stRa != null) {
            double lstD = Astro.lst(Astro.jd(now), lo);
            float sa = (float) Astro.pos(Astro.SUN, now, la, lo)[0];
            float vis = sa < -12 ? 1f : sa > 0 ? 0.22f : 0.22f + 0.78f * (-sa / 12f);
            stroke(alpha(0xFF3B4261, vis), 1.6f);
            for (float[] pl : stLines) {
                float px = 0, py = 0; boolean pv = false;
                for (int i = 0; i < pl.length; i += 2) {
                    double[] h = Astro.altAz(pl[i], pl[i + 1], lstD, la);
                    boolean v = h[0] > 0;
                    float[] q = proj(cx, cy, R, (float) Math.max(h[0], 0), (float) h[1]);
                    if (v && pv) ln(c, px, py, q[0], q[1]);
                    px = q[0]; py = q[1]; pv = v;
                }
            }
            for (int i = 0; i < stRa.length; i++) {
                double[] h = Astro.altAz(stRa[i], stDec[i], lstD, la);
                if (h[0] <= 0) continue;
                float[] q = proj(cx, cy, R, (float) h[0], (float) h[1]);
                float bv = stBv[i];
                int col = bv < 0 ? 0xFFB4C8FF : bv < 0.5f ? FG : bv < 1.1f ? 0xFFFFE8C0 : 0xFFFFB98A;
                fill(alpha(col, vis * (stMag[i] < 2 ? 1f : 0.7f)));
                c.drawCircle(q[0] * s, q[1] * s, Math.max(1.3f, 4.6f - stMag[i] * 0.85f) * s, p);
            }
        }
        // sun path today
        fill(alpha(YELLOW, 0.35f));
        for (int i = 0; i < 73; i++) if (pAlt[i] > 0) { float[] q = proj(cx, cy, R, pAlt[i], pAz[i]); c.drawCircle(q[0] * s, q[1] * s, 2.5f * s, p); }
        // planets
        StringBuilder up = new StringBuilder();
        int[] pc = {COMMENT, FG, RED, YELLOW, alpha(YELLOW, 0.7f)};
        String[] ab = {"ME", "VE", "MA", "JU", "SA"};
        String[] cardinal = {"N", "NE", "E", "SE", "S", "SW", "W", "NW"};
        for (int i = 0; i < 5; i++) {
            double[] q = Astro.pos(i, now, la, lo);
            if (q[0] <= 0) continue;
            float[] xy = proj(cx, cy, R, (float) q[0], (float) q[1]);
            fill(pc[i]); c.drawCircle(xy[0] * s, xy[1] * s, 6 * s, p);
            text(c, ab[i], xy[0] + 10, xy[1] - 8, COMMENT, 18);
            tap(xy[0] - 30, xy[1] - 30, xy[0] + 30, xy[1] + 30, A_SKYOBJ, i);
            if (d.skySel == i && d.wallMs < d.skySelUntil) { stroke(CYAN, 2); c.drawCircle(xy[0] * s, xy[1] * s, 16 * s, p); }
            if (up.length() > 0) up.append(" · ");
            up.append(Astro.PNAME[i]).append(String.format(Locale.US, " %.0f° ", q[0])).append(cardinal[(int) Math.round(q[1] / 45) % 8]);
        }
        // moon
        double[] mp = Astro.pos(Astro.MOON, now, la, lo), ph_ = Astro.moonPhase(now);
        if (mp[0] > 0) {
            float[] xy = proj(cx, cy, R, (float) mp[0], (float) mp[1]); moonIcon(c, xy[0], xy[1], 15, ph_[0], ph_[1] > 0.5);
            tap(xy[0] - 34, xy[1] - 34, xy[0] + 34, xy[1] + 34, A_SKYOBJ, Astro.MOON);
            if (d.skySel == Astro.MOON && d.wallMs < d.skySelUntil) { stroke(CYAN, 2); c.drawCircle(xy[0] * s, xy[1] * s, 24 * s, p); }
        }
        if (d.skySel >= 0 && d.wallMs < d.skySelUntil) { skyInfo(c, d, d.skySel, x0 + 480, y0, xr, y0 + ph); return; }
        // sun
        double[] sp = Astro.pos(Astro.SUN, now, la, lo);
        if (sp[0] > -0.833) {
            float[] xy = proj(cx, cy, R, (float) Math.max(0, sp[0]), (float) sp[1]);
            g.setColor(alpha(YELLOW, 0.7f)); g.setStrokeWidth(10 * s); c.drawCircle(xy[0] * s, xy[1] * s, 13 * s, g);
            fill(YELLOW); c.drawCircle(xy[0] * s, xy[1] * s, 12 * s, p);
        }

        // ---- readouts (time-of-day events live on the 24 h dial below; nothing repeated here)
        float y = y0 + 70;
        double k = ph_[0]; boolean wax = ph_[1] > 0.5;
        String pn = k < 0.03 ? "NEW MOON" : k > 0.97 ? "FULL MOON" : wax ? (k < 0.47 ? "WAXING CRESCENT" : k <= 0.53 ? "FIRST QUARTER" : "WAXING GIBBOUS")
                : (k < 0.47 ? "WANING CRESCENT" : k <= 0.53 ? "LAST QUARTER" : "WANING GIBBOUS");
        double D = ph_[2];
        double toFull = Astro.norm(180 - D) / 12.19, toNew = Astro.norm(360 - D) / 12.19;
        String nx = toFull < toNew ? String.format(Locale.US, "FULL %.1fD", toFull) : String.format(Locale.US, "NEW %.1fD", toNew);
        moonIcon(c, tx + lw - 26, y - 9, 11, k, wax);
        y = row(c, "MOON", String.format(Locale.US, "%s %.0f%% · %s", pn, k * 100, nx), FG, tx, y, lw, vmax, dec, seed);
        double[] mg = Astro.moon(Astro.jd(now));
        double km = 6378.14 / Math.sin(Math.toRadians(mg[4]));
        String apsis = km < 362000 ? " · NEAR PERIGEE" : km > 404000 ? " · NEAR APOGEE" : "";
        y = row(c, "MOON POS", String.format(Locale.US, "ALT %+.0f° · AZ %.0f° · %,.0f KM", mp[0], mp[1], km).replace(',', ' ') + apsis,
                mp[0] > 0 ? CYAN : COMMENT, tx, y, lw, vmax, dec, seed + 1);
        y = row(c, "SUN", String.format(Locale.US, "ALT %+.1f° · AZ %.0f° %s", sp[0], sp[1], cardinal[(int) Math.round(sp[1] / 45) % 8]),
                sp[0] > 0 ? YELLOW : sp[0] > -6 ? MAGENTA : FG, tx, y, lw, vmax, dec, seed + 2);
        String dl;
        if (dayLen > 0) {
            long dm = dayLen / 60000, ds = Math.abs(dayDelta) / 1000;
            dl = String.format(Locale.US, "%dH %02dM · %s%dM %02dS VS YESTERDAY", dm / 60, dm % 60, dayDelta < 0 ? "−" : "+", ds / 60, ds % 60);
        } else dl = noonAlt > 0 ? "POLAR DAY" : "POLAR NIGHT";
        y = row(c, "DAY", dl, dayDelta < 0 ? MAGENTA : GREEN, tx, y, lw, vmax, dec, seed + 3);
        double lam = Astro.sun(Astro.jd(now))[2];
        String[] evN = la >= 0 ? new String[]{"SPRING EQUINOX", "SUMMER SOLSTICE", "AUTUMN EQUINOX", "WINTER SOLSTICE"}
                : new String[]{"AUTUMN EQUINOX", "WINTER SOLSTICE", "SPRING EQUINOX", "SUMMER SOLSTICE"};
        int nxt = (int) Math.floor(lam / 90 + 1) % 4;
        double days = Astro.norm(nxt * 90 - lam) / 0.98565;
        y = row(c, "SEASON", String.format(Locale.US, "%s IN %.0fD", evN[nxt], Math.ceil(days)), FG, tx, y, lw, vmax, dec, seed + 4);
        y = row(c, "PLANETS", up.length() > 0 ? up.toString() : "NONE ABOVE HORIZON", up.length() > 0 ? CYAN : COMMENT, tx, y, lw, vmax, dec, seed + 5);
        double j = Astro.jd(now), lst = Astro.lst(j, lo) / 15.0;
        int lh = (int) lst, lm = (int) ((lst - lh) * 60), ls = (int) ((((lst - lh) * 60) - lm) * 60);
        row(c, "LST", String.format(Locale.US, "%02d:%02d:%02d · JD %.4f", lh, lm, ls, j), COMMENT, tx, y, lw, vmax, dec, seed + 6);
    }

    private float row(Canvas c, String k, String v, int col, float x, float y, float lw, float vmax, float dec, long seed) {
        text(c, decode(k, dec, seed), x, y, COMMENT, 22);
        text(c, decode(fit(v, 24, vmax), dec, seed + 50), x + lw, y, col, 24);
        return y + 48;
    }

    private String hm(Data d, long ms) {
        Calendar c = Calendar.getInstance(); c.setTimeInMillis(ms);
        int h = c.get(Calendar.HOUR_OF_DAY), m = c.get(Calendar.MINUTE);
        return d.h24 ? (Metro.d2(h) + ":" + Metro.d2(m)) : String.format(Locale.US, "%d:%02d%s", (h + 11) % 12 + 1, m, h < 12 ? "A" : "P");
    }

    /** azimuthal sky projection: zenith at centre, horizon at R, north up */
    private static float[] proj(float cx, float cy, float R, float alt, float az) {
        float r = R * (90 - alt) / 90f; double t = Math.toRadians(az);
        return new float[]{cx - r * (float) Math.sin(t), cy - r * (float) Math.cos(t)};   // star-chart view: east on the left
    }

    /** lit fraction k, waxing = lit on the right (northern hemisphere view) */
    private void moonIcon(Canvas c, float cx, float cy, float r, double k, boolean waxing) {
        fill(LINE); c.drawCircle(cx * s, cy * s, r * s, p);
        path.reset();
        float sg = waxing ? 1 : -1;
        for (int i = 0; i <= 24; i++) {
            double th = -Math.PI / 2 + Math.PI * i / 24;
            float x = cx + sg * r * (float) Math.cos(th), y = cy + r * (float) Math.sin(th);
            if (i == 0) path.moveTo(x * s, y * s); else path.lineTo(x * s, y * s);
        }
        for (int i = 24; i >= 0; i--) {
            double th = -Math.PI / 2 + Math.PI * i / 24;
            float x = cx + sg * (float) (1 - 2 * k) * r * (float) Math.cos(th), y = cy + r * (float) Math.sin(th);
            path.lineTo(x * s, y * s);
        }
        path.close();
        fill(FG); c.drawPath(path, p);
    }

    private int bandOf(float a) { return a > 6 ? YELLOW : a > -4 ? ORANGE : a > -6 ? BLUE : a > -12 ? NAUT : a > -18 ? LINE : 0; }

    /** 24 h dial: noon at top, midnight at bottom, morning on the left. Ring = sun altitude bands, inner arc = moon up. */
    private void dayDial(Canvas c, Data d, float cx, float cy, float R) {
        stroke(LINE, 2); c.drawCircle(cx * s, cy * s, R * s, p); c.drawCircle(cx * s, cy * s, (R - 26) * s, p);
        if (Double.isNaN(d.obsLat)) { textC(c, "NO LOCATION", cx, cy + 8, YELLOW, 20); stroke(LINE, 3); c.drawCircle(cx * s, cy * s, R * s, p); return; }
        astroCache(d);
        float rb = R - 13;                                     // band radius, 26 wide
        oval.set((cx - rb) * s, (cy - rb) * s, (cx + rb) * s, (cy + rb) * s);
        for (int i = 0; i < 144; ) {                           // merge equal-colour runs into single arcs (no seams)
            int col = bandOf(dSun[i]), j = i + 1;
            while (j < 144 && bandOf(dSun[j]) == col) j++;
            if (col != 0) { stroke(col, 26); c.drawArc(oval, 90 + i * 2.5f, (j - i) * 2.5f, false, p); }   // 0 deg = 3 o'clock; 00:00 at bottom
            i = j;
        }
        float rm = R - 36;                                     // moon-up arc
        oval.set((cx - rm) * s, (cy - rm) * s, (cx + rm) * s, (cy + rm) * s);
        for (int i = 0; i < 144; ) {
            int j = i; while (j < 144 && dMoon[j] > 0) j++;
            if (j > i) { stroke(CYAN, 4); c.drawArc(oval, 90 + i * 2.5f, (j - i) * 2.5f, false, p); i = j; } else i++;
        }
        // hour ticks + labels
        for (int hgt = 0; hgt < 24; hgt++) {
            double t = Math.toRadians(hgt * 15 + 180);
            float r1 = R + 2, r2 = R + (hgt % 6 == 0 ? 12 : 6);
            stroke(hgt % 6 == 0 ? COMMENT : LINE, 2);
            ln(c, cx + (float) Math.sin(t) * r1, cy - (float) Math.cos(t) * r1, cx + (float) Math.sin(t) * r2, cy - (float) Math.cos(t) * r2);
        }
        String[] hl = {"00", "06", "12", "18"};
        for (int i = 0; i < 4; i++) {
            double t = Math.toRadians(i * 90 + 180);
            textC(c, hl[i], cx + (float) Math.sin(t) * (R + 30), cy - (float) Math.cos(t) * (R + 30) + 6, COMMENT, 16);
        }
        // now hand
        Calendar n = Calendar.getInstance(); n.setTimeInMillis(d.wallMs);
        float hr = n.get(Calendar.HOUR_OF_DAY) + n.get(Calendar.MINUTE) / 60f;
        double t = Math.toRadians(hr * 15 + 180);
        float hx2 = cx + (float) Math.sin(t) * (R + 4), hy2 = cy - (float) Math.cos(t) * (R + 4);
        g.setColor(alpha(FG, 0.6f)); g.setStrokeWidth(6 * s); c.drawLine((cx + (float) Math.sin(t) * (R - 30)) * s, (cy - (float) Math.cos(t) * (R - 30)) * s, hx2 * s, hy2 * s, g);
        stroke(FG, 3); ln(c, cx + (float) Math.sin(t) * (R - 30), cy - (float) Math.cos(t) * (R - 30), hx2, hy2);
        fill(FG); c.drawCircle(hx2 * s, hy2 * s, 6 * s, p);
        // centre: countdown to the next sunrise / sunset
        long now = d.wallMs, ev; String lab;
        if (d.dialMoon) {
            if (mRise > now && (mSet <= now || mRise < mSet)) { ev = mRise; lab = "MOONRISE"; } else { ev = mSet > now ? mSet : 0; lab = "MOONSET"; }
        }
        else if (sRise > now) { ev = sRise; lab = "SUNRISE"; }
        else if (sSet > now) { ev = sSet; lab = "SUNSET"; }
        else { ev = sRise2; lab = "SUNRISE"; }
        if (ev > 0) {
            long m = (ev - now) / 60000;
            textC(c, lab, cx, cy - 14, COMMENT, 16);
            textC(c, m >= 60 ? (String.valueOf(m / 60) + "H " + Metro.d2(m % 60) + "M") : m + "M", cx, cy + 12, d.dialMoon ? CYAN : lab.equals("SUNSET") ? ORANGE : YELLOW, 24);
            textC(c, hm(d, ev), cx, cy + 34, COMMENT, 16);
        } else textC(c, d.dialMoon ? "NO MOON EVENT" : noonAlt > 0 ? "POLAR DAY" : "POLAR NIGHT", cx, cy + 8, COMMENT, 18);
    }

    // ---------------------------------------------------------------- sensor lab
    private void lab(Canvas c, Data d, float dec, long seed, float y0) {
        float x0 = M + 40, xr = W - M - 40, ph = 360;
        fieldset(c, x0, y0, xr, y0 + ph, "24h cycle \u00B7 sensor lab", null, ACCENT);
        float cx = x0 + 190, cy = y0 + ph / 2, R = 118;
        dayDial(c, d, cx, cy, R);
        tap(cx - R - 20, cy - R - 20, cx + R + 20, cy + R + 20, HIT_DIAL, 0);

        float tx = x0 + 400, lw = 160, vmax = xr - 30 - tx - lw, y = y0 + 78;
        boolean off = !d.motionOn;
        String fv = off ? "OFF" : Float.isNaN(d.fieldUT) ? "NO SENSOR" : String.format(Locale.US, "%.1f µT", d.fieldUT);
        int fc = Float.isNaN(d.fieldUT) ? FG : d.fieldUT > 80 || d.fieldUT < 20 ? RED : FG;
        float fx = text(c, decode(fv, dec, seed + 1), tx + lw, y, fc, 24);
        text(c, "MAG FIELD", tx, y, COMMENT, 22);
        if (!Float.isNaN(d.fieldUT) && !off) {
            int on = Math.round(Math.min(1f, d.fieldUT / 100f) * 20 * dec);
            for (int i = 0; i < 20; i++) { fill(i < on ? (d.fieldUT > 80 ? RED : MAGENTA) : LINE); rect(c, fx + 24 + i * 14, y - 16, fx + 24 + i * 14 + 9, y - 2); }
        }
        y += 54;
        String pv = off ? "OFF" : Float.isNaN(d.hPa) ? "NO SENSOR" : String.format(Locale.US, "%.1f HPA", d.hPa)
                + (Float.isNaN(d.hPaTrend) ? " · TREND --" : String.format(Locale.US, " %s %+.1f/3H", d.hPaTrend > 0.5f ? "↑" : d.hPaTrend < -0.5f ? "↓" : "→", d.hPaTrend));
        y = row(c, "PRESSURE", pv, !Float.isNaN(d.hPaTrend) && d.hPaTrend < -1.5f ? YELLOW : FG, tx, y, lw, vmax, dec, seed + 2) + 6;
        y = row(c, "ALTITUDE", off || Float.isNaN(d.altM) ? "--" : String.format(Locale.US, "~%.0f M%s", d.altM, d.altQnh ? "" : " (STD ATM)"), FG, tx, y, lw, vmax, dec, seed + 3) + 6;
        y = row(c, "LIGHT", off ? "OFF" : Float.isNaN(d.lux) ? "NO SENSOR" : String.format(Locale.US, "%.0f LX", d.lux), FG, tx, y, lw, vmax, dec, seed + 4) + 6;
        row(c, "TILT", off || Float.isNaN(d.pitch) ? "--" : String.format(Locale.US, "PITCH %+.0f° · ROLL %+.0f°", d.pitch, d.roll), FG, tx, y, lw, vmax, dec, seed + 5);

        // motion graphs
        float y2 = y0 + ph + 40, gap = 40, pw = (xr - x0 - gap) / 2, phh = 180, x1 = x0 + pw + gap;
        tap(x0, y2, xr, y2 + phh, HIT_MOTION, 0);
        String win = " \u00B7 " + d.motionWin + "S";
        int MN = Data.MN;
        if (d.motionOn) {
            float la = Math.abs((float) Math.sqrt(sq(d.ax, d.mHead) + sq(d.ay, d.mHead) + sq(d.az, d.mHead)) - 9.81f) / 9.81f;
            panel(c, x0, y2, pw, phh, "ACCEL XYZ" + win, d.mLen == 0 ? "--" : String.format(Locale.US, "%.2f G", la), FG);
            spark(c, x0, y2, pw, phh, d.az, d.mLen, d.mHead, MN, 12f, -12f, BLUE, dec);
            spark(c, x0, y2, pw, phh, d.ay, d.mLen, d.mHead, MN, 12f, -12f, GREEN, dec);
            spark(c, x0, y2, pw, phh, d.ax, d.mLen, d.mHead, MN, 12f, -12f, RED, dec);
            float om = (float) Math.sqrt(sq(d.gx, d.mHead) + sq(d.gy, d.mHead) + sq(d.gz, d.mHead));
            panel(c, x1, y2, pw, phh, "GYRO XYZ" + win, d.mLen == 0 ? "--" : String.format(Locale.US, "%.2f RAD/S", om), FG);
            spark(c, x1, y2, pw, phh, d.gz, d.mLen, d.mHead, MN, 4f, -4f, BLUE, dec);
            spark(c, x1, y2, pw, phh, d.gy, d.mLen, d.mHead, MN, 4f, -4f, GREEN, dec);
            spark(c, x1, y2, pw, phh, d.gx, d.mLen, d.mHead, MN, 4f, -4f, RED, dec);
        } else {
            panel(c, x0, y2, pw, phh, "ACCEL XYZ", "OFF", COMMENT);
            panel(c, x1, y2, pw, phh, "GYRO XYZ", "OFF", COMMENT);
        }
    }

    private static float sq(float[] a, int head) { float v = a[(head - 1 + a.length) % a.length]; return v * v; }

    private void panel(Canvas c, float x, float y, float w, float h, String title, String value, int col) {
        fieldset(c, x, y, x + w, y + h, title.toLowerCase(Locale.US), null, ACCENT);
        textR(c, value, x + w - 20, y + 40, col, 26);
        p.setStyle(Paint.Style.STROKE); p.setColor(LINE); p.setStrokeWidth(1.5f * s);
        p.setPathEffect(new DashPathEffect(new float[]{4 * s, 10 * s}, 0));
        float gy0 = y + 56, gy1 = y + h - 18;
        ln(c, x + 20, gy0 + (gy1 - gy0) / 3, x + w - 20, gy0 + (gy1 - gy0) / 3);
        ln(c, x + 20, gy0 + 2 * (gy1 - gy0) / 3, x + w - 20, gy0 + 2 * (gy1 - gy0) / 3);
        p.setPathEffect(null);
    }

    /** newest sample at the right edge; vmin..vmax mapped to graph height */
    private void spark(Canvas c, float x, float y, float w, float h, float[] a, int len, int head, int cap,
                       float vmax, float vmin, int col, float dec) {
        int n = Math.round(len * dec);
        if (n < 2) return;
        float gx0 = x + 20, gx1 = x + w - 20, gy0 = y + 56, gy1 = y + h - 18;
        path.reset();
        for (int i = 0; i < n; i++) {
            float v = a[(head - n + i + cap) % cap];
            float t = (v - vmin) / (vmax - vmin); t = t < 0 ? 0 : t > 1 ? 1 : t;
            float px = gx1 - (n - 1 - i) * (gx1 - gx0) / (cap - 1), py = gy1 - t * (gy1 - gy0);
            if (i == 0) path.moveTo(px * s, py * s); else path.lineTo(px * s, py * s);
        }
        g.setColor(alpha(col, 0.5f)); g.setStrokeWidth(6 * s); c.drawPath(path, g);
        stroke(col, 3); c.drawPath(path, p);
        float lv = a[(head - 1 + cap) % cap], lt = (lv - vmin) / (vmax - vmin); lt = lt < 0 ? 0 : lt > 1 ? 1 : lt;
        fill(col); c.drawCircle(gx1 * s, (gy1 - lt * (gy1 - gy0)) * s, 6 * s, p);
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

    private void readouts(Canvas c, String l1, String l2, String tag, int tagCol, boolean cursor, float dec, long seed) {
        float y = H - M - 210, x0 = M + 40;
        float x1 = text(c, "\u276F ", x0, y, GREEN, 30);
        text(c, decode(l1, dec, seed), x1, y, FG, 30);
        float x = text(c, decode(l2, dec, seed + 1), x1, y + 44, COMMENT, 30);
        text(c, decode(tag, dec, seed + 2), x, y + 44, tagCol, 30);
        float x3 = text(c, decode("TN//NIGHT_GRID ", dec, seed + 3), x1, y + 88, COMMENT, 30);
        if (cursor) { fill(tagCol); rect(c, x3, y + 66, x3 + 16, y + 92); }
    }

    // ---------------------------------------------------------------- helpers
    private void bar(Canvas c, float x0, float y, float frac, int col) { bar(c, x0, y, frac, col, 40); }
    /** htop-style meter: n thin ticks, 16 units apart */
    private void bar(Canvas c, float x0, float y, float frac, int col, int n) {
        int on = Math.round(Math.max(0, Math.min(1, frac)) * n);
        for (int i = 0; i < n; i++) { fill(i < on ? col : BORDER); rect(c, x0 + i * 16, y, x0 + i * 16 + 6, y + 24); }
    }
    private float diag(Canvas c, String k, String v, int col, float x, float y, float lw, float dec, long seed) {
        text(c, decode(k, dec, seed), x, y, COMMENT, 24);
        text(c, decode(v, dec, seed + 100), x + lw, y, col, 24);
        return y + 40;
    }
    private static float seg(float u, float a, float b) { float v = (u - a) / (b - a); return v < 0 ? 0 : v > 1 ? 1 : v; }
    private static float ease(float v) { return v * v * (3 - 2 * v); }
    private static int alpha(int col, float a) {
        a = a < 0 ? 0 : a > 1 ? 1 : a;
        return (col & 0x00FFFFFF) | (Math.round(((col >>> 24) & 0xFF) * a) << 24);
    }
    private static String decode(String t, float prog, long seed) {
        if (prog >= 1f) return t;
        char[] o = t.toCharArray();
        int k = (int) (prog * o.length);
        Random r = new Random(seed * 31 + o.length);
        String pool = "0123456789ABCDEF#%&/<>";
        for (int i = k; i < o.length; i++) if (o[i] != ' ') o[i] = pool.charAt(r.nextInt(pool.length()));
        return new String(o);
    }
    private void stroke(int col, float w) { p.setStyle(Paint.Style.STROKE); p.setColor(col); p.setStrokeWidth(w * s); p.setPathEffect(null); }
    private void fill(int col) { p.setStyle(Paint.Style.FILL); p.setColor(col); p.setPathEffect(null); }
    private void ln(Canvas c, float x0, float y0, float x1, float y1) { c.drawLine(x0 * s, y0 * s, x1 * s, y1 * s, p); }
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
    /** centred; returns right edge */
    private float textC(Canvas c, String t, float cx, float y, int col, float size) { return text(c, t, cx - tw(t, size) / 2, y, col, size); }
    /** right-aligned; returns left edge */
    private float textR(Canvas c, String t, float rx, float y, int col, float size) { float x = rx - tw(t, size); text(c, t, x, y, col, size); return x; }
}
