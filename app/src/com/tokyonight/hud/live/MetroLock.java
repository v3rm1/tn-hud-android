package com.tokyonight.hud.live;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Typeface;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.Locale;

/**
 * The lock screen in the Metro look (pref lkLook = 1), drawn by HudRenderer in place of its HUD lock scene:
 * a dim panorama word, one "detailed status" line (motion, storm, aurora, pass overhead, next event or weather),
 * a row of live mini tiles (weather, aurora, next ISS pass, battery), unread squares per app (TN-HUD Link),
 * the playing track, and a big light clock with the date at the bottom left. Mostly static, so the wallpaper
 * redraws it once a second instead of 20 times. Sizes are in units of a 390-wide phone (the design boards).
 * In place of the tiles and the notification card it can show the home's timeline, terminal or dial (pref lkLayout), or,
 * for the one home, a smaller dial over the terminal's rows (the notifications and the rest).
 */
final class MetroLock implements HudRenderer.LockPainter {
    static final int TEXT = 0xFFC0CAF5, DIM = 0xFF7A82AA, SUB = 0xFFA9B1D6, LINE = 0xFF3B4261, RULE = 0xFF1F2335,
            RED = 0xFFF7768E, GREEN = 0xFF9ECE6A, YELLOW = 0xFFE0AF68, PURPLE = 0xFFBB9AF7,
            BLUE = 0xFF7AA2F7, ORANGE = 0xFFFF9E64, TILE_BG = 0xFF000000, EMPTY_BG = 0xFF000000;

    final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.SUBPIXEL_TEXT_FLAG);
    final Path path = new Path();
    final RectF r = new RectF();
    boolean ambientMode;
    { p.setFontFeatureSettings("tnum"); }
    Typeface light = Typeface.DEFAULT, regular = Typeface.DEFAULT, semi = Typeface.DEFAULT_BOLD, mono = Typeface.MONOSPACE;
    float k = 1, w, h;                                            // k = px per design unit (390 units across)

    /** with the app's letters (MetroShade.fonts) */
    static MetroLock create(android.content.Context c) {
        MetroShade.fonts(c);
        MetroLock m = new MetroLock();
        m.ctx = c.getApplicationContext() != null ? c.getApplicationContext() : c;
        m.prefs = Prefs.of(m.ctx);
        m.setTypefaces(MetroShade.light, MetroShade.regular, MetroShade.semi, MetroShade.regular);
        return m;
    }

    android.content.Context ctx;

    void setTypefaces(Typeface l, Typeface r0, Typeface s, Typeface m) {
        if (l != null) light = l; if (r0 != null) regular = r0; if (s != null) semi = s; if (m != null) mono = m;
    }

    void size(int pw, int ph) { w = pw; h = ph; k = pw / 390f; }

    float u(float v) { return v * k; }

    /** text never runs into text drawn before it this frame (TextFit): it shrinks into the room left, down to 75 % of
     *  its size and never under 9 units, then is cut short; faint decoration (the day name behind) neither shrinks nor
     *  blocks */
    final TextFit tfit = new TextFit();

    void text(Canvas c, String s, float x, float y, float size, Typeface tf, int col, Paint.Align a, boolean bold) {
        p.setStyle(Paint.Style.FILL); p.setTypeface(tf); p.setTextSize(u(size)); p.setColor(col); p.setTextAlign(a); p.setFakeBoldText(bold);
        if ((col >>> 24) >= 0x40) { tfit.fit(p, s, u(x), u(y), a, u(size), Math.max(u(9), u(size) * 0.75f), true); s = tfit.out; }
        if (size >= 60 && col == TEXT) p.setShadowLayer(u(3.5f), 0, 0, Metro.accent(0x50));   // neon clock: a tight halo
        c.drawText(s, u(x), u(y), p);
        p.clearShadowLayer();
        p.setFakeBoldText(false); p.setTextAlign(Paint.Align.LEFT);
    }

    String fit(String s, float size, Typeface tf, float maxW) {
        p.setTypeface(tf); p.setTextSize(u(size));
        if (p.measureText(s) <= u(maxW)) return s;
        for (int i = s.length() - 1; i > 0; i--) { String t = s.substring(0, i) + "\u2026"; if (p.measureText(t) <= u(maxW)) return t; }
        return "\u2026";
    }

    ArrayList<String> wrap(String s, float size, Typeface tf, float maxW, int maxLines) {
        ArrayList<String> out = new ArrayList<String>();
        p.setTypeface(tf); p.setTextSize(u(size));
        StringBuilder cur = new StringBuilder();
        String[] words = s.split("\\s+");
        int i = 0;
        for (; i < words.length; i++) {
            String t = cur.length() == 0 ? words[i] : cur + " " + words[i];
            if (cur.length() == 0 || p.measureText(t) <= u(maxW)) { cur.setLength(0); cur.append(t); continue; }
            out.add(cur.toString()); cur.setLength(0); cur.append(words[i]);
            if (out.size() == maxLines - 1) { i++; break; }
        }
        if (out.size() == maxLines - 1) for (; i < words.length; i++) cur.append(' ').append(words[i]);
        if (cur.length() > 0) out.add(fit(cur.toString(), size, tf, maxW));
        return out;
    }

    static int alpha(int col, float a) { return (Math.round(a * 255) << 24) | (col & 0xFFFFFF); }

    String hm(HudRenderer.Data d, long ms) {
        Calendar c = Calendar.getInstance(); c.setTimeInMillis(ms);
        return d.h24 ? (Metro.d2(c.get(Calendar.HOUR_OF_DAY)) + ":" + Metro.d2(c.get(Calendar.MINUTE)))
                : (String.valueOf((c.get(Calendar.HOUR) + 11) % 12 + 1) + ":" + Metro.d2(c.get(Calendar.MINUTE)));
    }

    static boolean sameDay(long a, long b) {
        Calendar x = Calendar.getInstance(), y = Calendar.getInstance(); x.setTimeInMillis(a); y.setTimeInMillis(b);
        return x.get(Calendar.YEAR) == y.get(Calendar.YEAR) && x.get(Calendar.DAY_OF_YEAR) == y.get(Calendar.DAY_OF_YEAR);
    }

    long next;                                                    // ms until the next frame this screen wants
    void schedule(long ms) {
        long minMs = ambientMode ? 1000L : 16L;                       // LTPO ambient/dim clamp so display drops to low Hz
        next = Math.min(next, Math.max(minMs, ms));
    }

    /** sun above -6 degrees (or 06-20 h without a location) */
    static boolean isDay(HudRenderer.Data d) {
        if (Double.isNaN(d.obsLat)) { int hr = Calendar.getInstance().get(Calendar.HOUR_OF_DAY); return hr >= 6 && hr < 20; }
        return Astro.pos(Astro.SUN, d.wallMs, d.obsLat, d.obsLon)[0] > -6;
    }

    // ---- lock-screen interaction (the TN-HUD pull-down accessibility service lays a touch layer over these rects)
    static volatile RectF noteR, areaR;

    static volatile int noteShown = -1;
    // quick replies under a message (pref lkReply; Android's suggested replies): chip rects in screen pixels, filled while drawn
    // hold the notification tile: quickhack chips for it (mute the app on the lock screen 1 h, snooze 1 h, mark read)
    static volatile java.util.ArrayList<Integer> noteList = new java.util.ArrayList<Integer>();
    static volatile Runnable kick;
    static volatile long lastDraw;
    long wakeAt;

    /** wake reveal: elements fade in from the clock outward over ~0.7 s; 255 = fully shown */
    int reveal(float yUnits, float clockY) {
        long t = android.os.SystemClock.uptimeMillis() - wakeAt - (long) (Math.abs(clockY - yUnits) * 1.1f);
        if (t >= 360) return 255;
        schedule(30);
        return t <= 0 ? 0 : Math.round(255 * (t / 360f) * (t / 360f) * (3 - 2 * t / 360f));
    }
    android.content.SharedPreferences prefs;

    // ---- motion on the lock's home layouts (Motion): after waking, the dial sweeps in and its hand turns to now, the
    //      next thing and the terminal's values decode, rows arrive one after another; a value that
    //      changed decodes. Motion's switch (calm, fxMotion) is read at most every 2 s.
    static volatile boolean fxOn; static volatile long fxAt;
    static final Motion.Changes lockChg = new Motion.Changes();

    boolean fx() {
        long t = android.os.SystemClock.uptimeMillis();
        if (t - fxAt > 2000) { fxAt = t; fxOn = ctx != null && Motion.on(ctx); }
        return fxOn;
    }

    /** 0..1 (eased) for an element starting delay ms after waking and taking dur ms; asks for frames until done */
    float wakeQ(long delay, long dur) {
        if (!fx()) return 1;
        long t = android.os.SystemClock.uptimeMillis() - wakeAt - delay;
        if (t >= dur) return 1;
        schedule(16);
        return t <= 0 ? 0 : Motion.out(t / (float) dur);
    }

    /** a date format, made once per pattern and locale on the drawing thread (the lock draws many times a second) */
    static final ThreadLocal<java.util.HashMap<String, java.text.SimpleDateFormat>> DATEF = new ThreadLocal<java.util.HashMap<String, java.text.SimpleDateFormat>>() {
        @Override protected java.util.HashMap<String, java.text.SimpleDateFormat> initialValue() { return new java.util.HashMap<String, java.text.SimpleDateFormat>(); }
    };

    static java.text.SimpleDateFormat datef(String pattern) {
        String key = pattern + "|" + Locale.getDefault() + "|" + java.util.TimeZone.getDefault().getID();
        java.util.HashMap<String, java.text.SimpleDateFormat> m = DATEF.get();
        java.text.SimpleDateFormat f = m.get(key);
        if (f == null) { f = new java.text.SimpleDateFormat(pattern, Locale.getDefault()); m.put(key, f); }
        return f;
    }

    static void kickNow() { Runnable r = kick; if (r != null) r.run(); }

    float k() { return k; }

    /** pref lkNoteText (on by default): the notification tile shows the message, not only who it's from */

    // ---- rain on the lock screen (pref msRain): streaks or snow through the band around the clock
    float rainNow; boolean rainSnow;

    void weather(HudRenderer.Data d) {
        rainNow = 0; rainSnow = false;
        if (d.wxCode < 0 || d.wallMs - d.wxUpd > 3 * 3600000L || (prefs != null && !prefs.getBoolean("msRain", true))) return;
        int w0 = d.wxCode;
        if (w0 >= 51 && w0 <= 57) rainNow = 0.4f;
        else if (w0 == 61 || w0 == 80) rainNow = 0.6f;
        else if (w0 == 63 || w0 == 81) rainNow = 0.8f;
        else if (w0 == 65 || w0 == 66 || w0 == 67 || w0 == 82 || w0 >= 95) rainNow = 1f;
        else if ((w0 >= 71 && w0 <= 77) || w0 == 85 || w0 == 86) { rainNow = w0 == 75 || w0 == 86 ? 1f : 0.6f; rainSnow = true; }
    }

    // ---- low cells (pref msHeat): at 15 % or less, not charging, the cells flash red; tiles flicker when it runs hot
    float heat;

    // ---- owner card (SIN card): hold the status line; any tap closes it. Text from lkOwnerName, lkOwnerIce, lkOwnerNote
    static volatile long cardUntil;
    static volatile RectF statusR;

    void card(Canvas c, float x, float top, float wd) {
        String name = prefs == null ? "" : prefs.getString("lkOwnerName", "").trim();
        String ice = prefs == null ? "" : prefs.getString("lkOwnerIce", "").trim();
        String note = prefs == null ? "" : prefs.getString("lkOwnerNote", "").trim();
        float hgt = 220, cut = 18;
        path.reset();
        path.moveTo(u(x), u(top)); path.lineTo(u(x + wd - cut), u(top)); path.lineTo(u(x + wd), u(top + cut)); path.lineTo(u(x + wd), u(top + hgt));
        path.lineTo(u(x + 60), u(top + hgt)); path.lineTo(u(x + 52), u(top + hgt - 8)); path.lineTo(u(x), u(top + hgt - 8)); path.close();
        p.setStyle(Paint.Style.FILL); p.setColor(0xF7000000); c.drawPath(path, p);
        p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(u(1.4f)); p.setColor(Metro.ACCENT); p.setShadowLayer(u(10), 0, 0, Metro.accent(0x99)); c.drawPath(path, p); p.clearShadowLayer();
        p.setStyle(Paint.Style.FILL);
        String id = String.format(Locale.US, "SIN %04X-%04X", (name.hashCode() >>> 16) & 0xFFFF, name.hashCode() & 0xFFFF);
        text(c, "OWNER CARD", x + 16, top + 22, 11, semi, Metro.ACCENT, Paint.Align.LEFT, false);
        text(c, id, x + wd - 24, top + 22, 10, mono, DIM, Paint.Align.RIGHT, true);
        if (name.isEmpty() && ice.isEmpty() && note.isEmpty()) {
            text(c, "no owner card yet", x + 16, top + 70, 26, light, TEXT, Paint.Align.LEFT, false);
            text(c, "SETTINGS \u203A LOCK SCREEN \u203A OWNER CARD", x + 16, top + 96, 10, mono, DIM, Paint.Align.LEFT, true);
        } else {
            text(c, fit(name.isEmpty() ? "owner" : name, 34, light, wd - 32), x + 16, top + 68, 34, light, TEXT, Paint.Align.LEFT, false);
            text(c, "EMERGENCY CONTACT", x + 16, top + 94, 10, mono, DIM, Paint.Align.LEFT, true);
            text(c, fit(ice.isEmpty() ? "--" : ice, 20, regular, wd - 32), x + 16, top + 116, 20, regular, Metro.ACCENT, Paint.Align.LEFT, false);
            ArrayList<String> L = wrap(note, 14, light, wd - 32, 2);
            for (int i = 0; i < L.size(); i++) text(c, L.get(i), x + 16, top + 142 + i * 18, 14, light, SUB, Paint.Align.LEFT, false);
        }
        p.setColor(alpha(TEXT, 0.5f));                               // barcode from the ID
        int hsh = (name + ice).hashCode();
        float bx = x + 16;
        for (int i = 0; i < 40 && bx < x + wd * 0.55f; i++) { float bw = 1 + ((hsh >>> (i % 30)) & 3); c.drawRect(u(bx), u(top + hgt - 40), u(bx + bw), u(top + hgt - 20), p); bx += bw + 1.6f; }
        text(c, "TAP TO CLOSE", x + wd - 16, top + hgt - 22, 10, mono, DIM, Paint.Align.RIGHT, true);
    }

    static volatile int situ;                                     // the situational mode last drawn (Situ)

    // ---- the situations' colours (the screens they once had are modes of the dial now: Stage)
    static final int PAPER = 0xFFB8B2A6;                          // ambient: warm paper grey

    // ---- the lower deck (ShadeService's second touch layer): status line and media deck, all in screen px

    static volatile float scrubF = -1;                            // 0..1 while the track is being scrubbed

    /** the lock screen, morphing: a change of context fades the new face in over 400 ms with a small rise */
    public void draw(Canvas c, long clock, HudRenderer.Data d) {
        float mq = Situ.morph(android.os.SystemClock.uptimeMillis());
        if (mq >= 1f || !Motion.on(ctx)) { draw0(c, clock, d); return; }
        int sc = c.saveLayerAlpha(0, 0, c.getWidth(), c.getHeight(), Math.round(255 * (0.25f + 0.75f * mq)));
        c.translate(0, (1 - mq) * (1 - mq) * c.getHeight() * 0.015f);
        draw0(c, clock, d);
        c.restoreToCount(sc);
        schedule(16);
    }

    void draw0(Canvas c, long clock, HudRenderer.Data d) {
        next = 1000;
        long up0 = android.os.SystemClock.uptimeMillis();
        if (up0 - lastDraw > 3000) wakeAt = up0;                     // first frame after the screen came on
        lastDraw = up0;
        Metro.loadAccent(prefs);
        size(c.getWidth(), c.getHeight());
        tfit.begin(u(6), c.getWidth() - u(6));                       // a new frame: no text placed yet
        if (Senses.inPocket()) { c.drawColor(0xFF000000); d.lockFrameMs = 1000; return; }   // in a pocket: nothing to see, nothing drawn
        boolean topo = (prefs == null || prefs.getBoolean("lkTopo", true)) && ctx != null && Topo.drawLock(ctx, c, c.getWidth(), c.getHeight(), Metro.ACCENT);   // the terrain around you
        if (topo) schedule(250);                                   // the pulse where you are (4 frames a second)
        if (!topo && (prefs == null || prefs.getBoolean("lkSignature", true))) Signature.draw(c, d, c.getWidth(), c.getHeight(), Metro.ACCENT);   // the day's flow field, faint
        long now = d.wallMs;
        float H = h / k;                                          // screen height in design units
        float x = 16, wd = 358;
        // One UI's keyguard owns the top (status bar, notification cards) and the bottom (shortcuts, charging
        // text, unlock hint), so everything here is anchored to the clock at 70 % of the height and kept free
        // of what the system already shows: no battery (status bar), no alarm (Samsung Clock registers its
        // bedtime reminder as the "next alarm", which would show a wrong wake time), no unlock hint.

        weather(d);
        heat = (prefs == null || prefs.getBoolean("msHeat", true)) && !Float.isNaN(d.tempC) ? Math.max(0, Math.min(1, (d.tempC - 39) / 7f)) : 0;
        int sm = Situ.mode(prefs, d, now);                        // situational lock: what the phone is doing leads
        int mi = sm == Situ.MEETING ? Situ.meeting(d, now) : -1;  // read once: the sampler may refresh the calendar meanwhile
        if (sm == Situ.MEETING && mi < 0) sm = Situ.NORMAL;       // the meeting ended between the two reads
        situ = sm;
        // what the phone is doing (navigating, a timer, at a stop, moving, a track) is a mode of the dial and the rows (Stage)
        Stage stg = ctx == null ? null : Stage.now(ctx, d);
        stageNow = stg;
        // ---- layout, top down: clock and date under the status bar, the detailed status, the four tiles, the newest
        //      notification, then the lower deck (status line, track, charging cells), all well above the fingerprint
        //      sensor and One UI's bottom strip
        float ck = Metro.clockK(prefs) * 0.8f;                    // Settings \u203a Clock size; the lock screen's a size down (more room under it)
        float base = 104 + 80 * ck;                               // clock baseline: the smaller the clock, the higher the rest
        ambientMode = sm == Situ.AMBIENT;
        float tilesTop = Math.max(52, base - 72), clockY = base - 40;
        statusR = new RectF(u(x), u(tilesTop - 10), u(x + wd), u(tilesTop + 20));   // the date: hold it for the owner card
        homeR = new RectF[0]; homeOpen = new Runnable[0]; homeKind = new int[0];
        homeLayout = true;                                        // the one home: a smaller dial over the terminal's rows
        noteR = null; noteShown = -1; noteList = new java.util.ArrayList<Integer>();
        int lay = c.saveLayerAlpha(0, 0, w, h, reveal(tilesTop + 40, clockY), Canvas.ALL_SAVE_FLAG);
        data(d);
        float[] orb = LockHome.orbitPx(now, 1f); c.translate(u(orb[0]), u(orb[1]));      // a step a minute, so nothing burns in
        float bottom = LockClean.draw(this, c, d, x, wd, tilesTop, now);
        c.restoreToCount(lay);
        areaR = new RectF(u(x), statusR != null ? statusR.top : u(tilesTop), u(x + wd), Math.min(u(bottom), h * LOCK_BOTTOM));   // the touch layer never reaches the sensor
        if (android.os.SystemClock.uptimeMillis() < cardUntil) {     // owner card, over the tiles and notifications
            card(c, x, Math.max(40, tilesTop - 60), wd);
            schedule(cardUntil - android.os.SystemClock.uptimeMillis());
        }
        // Razor-thin 2 dp daylight horizon bar at bottom (ties lock screen to TN-HUD Null watch face)
        {
            Calendar hc = Calendar.getInstance();
            hc.setTimeInMillis(clock);
            float dayFrac = Math.max(0f, Math.min(1f, (hc.get(Calendar.HOUR_OF_DAY) * 60 + hc.get(Calendar.MINUTE)) / 1440f));
            float hy = c.getHeight() - u(8);
            float hl = u(x), hr = u(x + wd);
            p.setStyle(Paint.Style.FILL);
            p.setColor(0xFF161C2E);
            c.drawRect(hl, hy, hr, hy + Math.max(2f, u(2)), p);
            float hx = hl + (hr - hl) * dayFrac;
            p.setColor(SubAppChrome.nightTint(ctx, HomeData.CYAN));
            c.drawRect(hl, hy, hx, hy + Math.max(2f, u(2)), p);
            p.setColor(Metro.BRIGHT);
            c.drawRect(hx - Math.max(1f, u(1)), hy - u(2), hx + Math.max(1f, u(1)), hy + u(4), p);
        }
        d.lockFrameMs = next;
    }

    // ---- the lock's layout: the one home's dial and rows, drawn here
    static final int H_OPEN = 0, H_PEEK = 1, H_NOW = 2;            // H_NOW: acts at once, no unlock (a row's music keys)
    static volatile Stage stageNow;
    /** nothing on the lock (and none of its touch layer) below this share of the height: the under-display fingerprint
     *  sensor sits at about 80 % on a Galaxy S24 Ultra, and a finger resting there must not tap a row (407) */
    static final float LOCK_BOTTOM = 0.70f;
    static volatile long lockPingAt = -100000;
    static java.util.HashSet<String> lockAlerts;                  // the rows that needed you last frame: a new one pings                               // what the phone is doing (Stage), read each frame
    static volatile RectF track;                                  // the line of the track that plays, px: a finger along it seeks
    static volatile RectF[] homeR = new RectF[0];                 // the timeline's, terminal's or dial's tap areas, what each does, and its Runnable
    static volatile int[] homeKind = new int[0];
    static volatile boolean homeLayout;                           // the lock shows the timeline, the terminal or the dial (a sideways swipe steps the view)
    static volatile Runnable[] homeOpen = new Runnable[0];

    // ---- the view on the lock: the home's, until a sideways swipe on the lock steps through them (for two minutes)
    static volatile int lockView = -1; static volatile long lockViewAt;

    int lockViewNow() { return lockView >= 0 && android.os.SystemClock.uptimeMillis() - lockViewAt < 120000 ? lockView : HomeViews.of(ctx); }

    /** a swipe on the lock's timeline, terminal or dial: the next view (dir 1) or the one before (-1), on the lock only */
    static void stepView(android.content.Context c, int dir) {
        int cur = lockView >= 0 && android.os.SystemClock.uptimeMillis() - lockViewAt < 120000 ? lockView : HomeViews.of(c);
        int n = HomeViews.NAMES.length;
        lockView = ((cur + dir) % n + n) % n; lockViewAt = android.os.SystemClock.uptimeMillis();
        MetroFx.cue(c, MetroFx.WIPE);
        peekRow = null;
        dataAt = 0;                                               // read again for that view
        kickNow();
    }

    // ---- the data, built off the wallpaper's draw thread (calendar and call log queries, the planner): the frame draws
    //      what was built last and asks for a rebuild at most every 15 s; a finished build redraws the lock
    static volatile java.util.ArrayList<HomeData.Item> itemsC = new java.util.ArrayList<HomeData.Item>();
    static volatile java.util.ArrayList<HomeData.Row> rowsC = new java.util.ArrayList<HomeData.Row>();
    static volatile int dataView = -1;
    static volatile long dataAt, dataLinkAt;
    static volatile boolean building;
    static android.os.Handler worker;

    void data(HudRenderer.Data d) {
        final int v = lockViewNow();
        long up = android.os.SystemClock.uptimeMillis();
        if (building || (v == dataView && up - dataAt < 30000 && Link.at == dataLinkAt)) return;
        building = true; dataAt = up; dataLinkAt = Link.at;
        final android.content.Context c = ctx; final HudRenderer.Data d0 = d;
        synchronized (MetroLock.class) {
            if (worker == null) { android.os.HandlerThread ht = new android.os.HandlerThread("tnhud-lockdata", android.os.Process.THREAD_PRIORITY_BACKGROUND); ht.start(); worker = new android.os.Handler(ht.getLooper()); }
        }
        worker.post(new Runnable() { public void run() {
            try {
                java.util.ArrayList<HomeData.Row> rr = HomeViews.rows(c, MetroStart.self, d0, v);
                if (!Prefs.of(c).getBoolean("lkNames", false)) HomeData.hideNames(rr);   // who wrote and what: not for anyone holding the phone
                rowsC = rr;
                itemsC = HomeViews.items(c, MetroStart.self, d0, v);
                dataView = v;
            } catch (Throwable t) { android.util.Log.w("tnhud", "lock: data failed", t); }
            building = false;
            kickNow();
        } });
    }

    // ---- since you last looked: the terminal's values at the last unlock (pref lkSeen, "key\tvalue" lines); each line
    //      then shows how its first number moved ("+2", "-12"), or "new" when its text changed
    static void markSeen(android.content.Context c) {
        java.util.ArrayList<HomeData.Row> R = rowsC;
        if (R == null || R.isEmpty()) return;
        StringBuilder b = new StringBuilder();
        for (HomeData.Row r : R) b.append(r.key.replace('\t', ' ').replace('\n', ' ')).append('\t').append(r.value.replace('\t', ' ').replace('\n', ' ')).append('\n');
        Prefs.of(c).edit().putString("lkSeen", b.toString()).apply();
        seenC = null;
    }

    static java.util.HashMap<String, String> seenC;

    java.util.HashMap<String, String> seen() {
        java.util.HashMap<String, String> m = seenC;
        if (m != null) return m;
        m = new java.util.HashMap<String, String>();
        if (prefs != null) for (String ln : prefs.getString("lkSeen", "").split("\n")) { String[] f = ln.split("\t", 2); if (f.length == 2) m.put(f[0], f[1]); }
        seenC = m;
        return m;
    }

    static final java.util.regex.Pattern NUM = java.util.regex.Pattern.compile("-?\\d+(?:\\.\\d+)?");

    /** how a line moved since the last unlock: "+2", "-12", "new", or null when it is the same (or wasn't there) */
    static String delta(String was, String now) {
        if (was == null || now == null || was.equals(now)) return null;
        java.util.regex.Matcher a = NUM.matcher(was), b = NUM.matcher(now);
        if (a.find() && b.find()) {
            double x = Double.parseDouble(a.group()), y = Double.parseDouble(b.group());
            if (x == y) return "new";
            double dlt = y - x;
            String n = dlt == Math.rint(dlt) ? String.valueOf((long) dlt) : String.format(Locale.US, "%.1f", dlt);
            return (dlt > 0 ? "+" : "") + n.replace('-', '\u2212');
        }
        return "new";
    }

    // ---- peek: a terminal line tapped shows its detail lines on the lock (reading needs no unlock; a detail line that
    //      acts, or a second tap on the line, opens it after the unlock)
    static volatile String peekRow; static volatile long peekRowAt;

    static void peek(int i) {
        String[] keys = homeKeys;
        if (i < 0 || i >= keys.length) return;
        peekRow = keys[i].equals(peekRow) ? null : keys[i]; peekRowAt = android.os.SystemClock.uptimeMillis();
        if (peekRow != null) Glances.peeked = true;
        kickNow();
    }

    static volatile String[] homeKeys = new String[0];

    // ---- a notification that just came in: the first row, typing itself in, for a minute (and again for five seconds
    //      when the phone is picked up). Held, it offers mute the app for an hour, snooze an hour, mark read (after the unlock).
    static volatile long newAt, peekNewUntil, hackUntil;
    static volatile String newKey;

    HomeData.Row newRow(HudRenderer.Data d) {
        long now = System.currentTimeMillis();
        int best = -1; long bw = 0;
        for (int i = 0; i < Link.nKey.length && i < Link.nWhen.length; i++) {
            if (!HomeData.feedWorthy(i)) continue;
            String pkg = i < Link.nPkg.length ? Link.nPkg[i] : "";
            if (prefs != null && prefs.getLong("lkMute_" + pkg, 0) > now) continue;
            if (Link.nWhen[i] > bw) { bw = Link.nWhen[i]; best = i; }
        }
        if (best < 0) return null;
        boolean fresh = now - bw < 60000L, peeked = android.os.SystemClock.uptimeMillis() < peekNewUntil, held = android.os.SystemClock.uptimeMillis() < hackUntil;
        if (!fresh && !peeked && !held) return null;
        final int i = best;
        final String key = Link.nKey[i], pkg = i < Link.nPkg.length ? Link.nPkg[i] : "";
        if (!key.equals(newKey)) { newKey = key; newAt = now; }
        if (peeked && now - newAt > 60000L) newAt = now - 60000L;      // a pick-up shows it whole
        boolean compactNotes = prefs == null || prefs.getBoolean("lkCompactNotes", true);
        if (compactNotes) return null;                                   // trimmed lock screen: counts only, no full notification banner
        boolean names = prefs != null && prefs.getBoolean("lkNames", false);
        String app = i < Link.nApp.length && Link.nApp[i].length() > 0 ? Link.nApp[i] : label(pkg);
        String who = People.msgSender(i);
        HomeData.Row r = new HomeData.Row("new");
        r.shown = app.toLowerCase(Locale.getDefault());
        r.value = !names && HomeData.comms(i) ? "new message" : (who != null ? who + ": " : i < Link.nTitle.length ? Link.lockTitle(ctx, i) + ": " : "") + (i < Link.nText.length && Link.lockText(ctx, i) != null ? Link.lockText(ctx, i) : "");
        r.right = Ops.dur(now - bw) + " ago"; r.col = Metro.ACCENT;
        r.open = Stage.openNote(ctx, i);
        final android.content.Context cc = ctx.getApplicationContext();
        r.detail.add(new Object[]{"mute " + app.toLowerCase(Locale.getDefault()) + " for an hour", new Runnable() { public void run() { Prefs.of(cc).edit().putLong("lkMute_" + pkg, System.currentTimeMillis() + 3600000L).apply(); hackUntil = 0; } }});
        r.detail.add(new Object[]{"snooze it for an hour", new Runnable() { public void run() { Link.send(cc, "snooze", key, 60); hackUntil = 0; } }});
        if (i < Link.nClear.length && Link.nClear[i]) r.detail.add(new Object[]{"mark it read", new Runnable() { public void run() { Link.send(cc, "dismiss", key, 0); hackUntil = 0; } }});
        if (fresh) schedule(Math.max(1000, 60000L - (now - bw)));
        return r;
    }

    void setHome(java.util.ArrayList<RectF> rs, java.util.ArrayList<Runnable> op, java.util.ArrayList<Integer> kinds, java.util.ArrayList<String> keys) {
        homeR = rs.toArray(new RectF[0]); homeOpen = op.toArray(new Runnable[0]);
        int[] k0 = new int[rs.size()]; for (int i = 0; i < k0.length; i++) k0[i] = kinds == null ? H_OPEN : kinds.get(i);
        homeKind = k0;
        homeKeys = keys == null ? new String[rs.size()] : keys.toArray(new String[0]);
        if (keys == null) java.util.Arrays.fill(homeKeys, "");
    }

    /** The figures that need you on the lock: a line for each (its name, value, a note on the right and how it moved since
     *  you last looked), alerts in red. A tapped line shows its detail lines under it. Returns its bottom. */

    java.util.ArrayList<HomeData.Row> only;                       // the rows LockClean gives to show

    /** rowsH: the height the rows may take; head: the prompt line on top (the one layout has the dial's head instead) */
    float rows(Canvas c, HudRenderer.Data d, float x, float wd, float top, float rowsH) {
        if (ctx == null) return top;
        java.util.ArrayList<HomeData.Row> all = new java.util.ArrayList<HomeData.Row>();
        HomeData.Row nw = newRow(d);                               // a notification that just came in types itself in on top
        if (nw != null) all.add(0, nw);
        for (HomeData.Row r0 : only) if (!r0.stage) all.add(r0);
        java.util.HashSet<String> al = new java.util.HashSet<String>();
        for (HomeData.Row r0 : all) if (r0.alert) al.add(r0.key);
        if (lockAlerts != null) for (String k0 : al) if (!lockAlerts.contains(k0)) { lockPingAt = android.os.SystemClock.uptimeMillis(); schedule(16); MetroFx.cue(ctx, MetroFx.PING); break; }
        lockAlerts = al;
        java.util.ArrayList<RectF> rs = new java.util.ArrayList<RectF>(); java.util.ArrayList<Runnable> op = new java.util.ArrayList<Runnable>();
        java.util.ArrayList<Integer> kinds = new java.util.ArrayList<Integer>(); java.util.ArrayList<String> keys = new java.util.ArrayList<String>();
        java.util.HashMap<String, String> was = seen();
        if (peekRow != null && android.os.SystemClock.uptimeMillis() - peekRowAt > 30000) peekRow = null;   // a peek closes by itself
        float y = top + 14, limit = top + rowsH;
        int ri = 0;
        for (HomeData.Row r : all) {
            if (y + 22 > limit) break;
            lockChg.see(r.key, r.value);
            // the weather is beside the clock, the charge in the cells under this, and the log's newest line is your own unlock
            // and the playing track is in the deck under it
            if (r.key.equals("rain") || r.key.equals("log")) continue;   // the rain is beside the clock; the log's newest line is your own unlock
            String dl = r.stage || r == nw ? null : delta(was.get(r.key), r.value);
            String nm = fit(r.label(), 12, mono, wd * 0.34f); text(c, nm, x, y, 12, mono, DIM, Paint.Align.LEFT, false); p.setTypeface(mono); p.setTextSize(u(12)); float kw = p.measureText(nm) / k + 10;
            String right = (dl != null ? dl + (r.right.isEmpty() ? "" : "  ") : "") + r.right;
            p.setTypeface(mono); p.setTextSize(u(10));
            float kx = x + wd;                                      // buttons (music) at the right: they act at once, no unlock
            if (r.keys != null && r.keyRun != null) {
                for (int q = r.keys.length - 1; q >= 0; q--) {
                    float bx = kx - 26;
                    Metro.ncShape(path, u(bx), u(y - 17), u(kx), u(y + 7), u(5), u(2), u(7));
                    p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(Math.max(1, u(1))); p.setColor(q == 1 ? Metro.role(r.col) : LINE); c.drawPath(path, p); p.setStyle(Paint.Style.FILL);
                    text(c, r.keys[q], bx + 13, y - 1, 13, regular, q == 1 ? Metro.role(r.col) : TEXT, Paint.Align.CENTER, false);
                    rs.add(new RectF(u(bx - 3), u(y - 20), u(kx + 3), u(y + 10))); op.add(r.keyRun[q]); kinds.add(H_NOW); keys.add("");
                    kx = bx - 6;
                }
                p.setTypeface(mono); p.setTextSize(u(10));
            }
            float keysW = x + wd - kx;
            float rw = right.isEmpty() ? 0 : Math.min(p.measureText(right) / k, wd * 0.34f) + 8;
            float wq = wakeQ(120 + ri++ * 45L, 260), cq = lockChg.q(r.key, 500);   // arriving after the wake; changed just now
            if (cq < 1) schedule(16);
            boolean lkPriv = ctx != null && Prefs.bool(ctx, "lkPrivate", false);
            boolean compactNotes = ctx == null || Prefs.bool(ctx, "lkCompactNotes", true);
            String rawV = LockHome.maskRow(r.key, r.value, lkPriv);
            if (compactNotes && ("chats".equals(r.key) || "new".equals(r.key))) {
                boolean onlyChats = "chats".equals(r.key);
                int cnt = 0;
                for (int ni = 0; ni < Link.nKey.length; ni++) {
                    if (HomeData.feedWorthy(ni) && (!onlyChats || HomeData.comms(ni))) cnt++;
                }
                rawV = cnt == 0 ? "all clear" : cnt + (onlyChats ? (cnt == 1 ? " chat" : " chats") : (cnt == 1 ? " notification" : " notifications"));
            }
            String val = r == nw ? rawV.substring(0, Math.max(1, Math.min(rawV.length(), (int) ((System.currentTimeMillis() - newAt) / 30) + 1))) : rawV;   // typed in, 30 ms a letter
            if (r == nw && val.length() < rawV.length()) schedule(30);
            text(c, Motion.decode(fit(val, 13, mono, wd - kw - rw - keysW), Math.min(wq, cq)), x + kw - (1 - wq) * 12, y, 13, mono, r.alert ? RED : cq < 1 ? Metro.ACCENT : HomeClean.colour(r), Paint.Align.LEFT, false);
            if (rw > 0) {
                float rr = x + wd - keysW;
                if (dl != null && !r.right.isEmpty()) {
                    text(c, fit(r.right, 10, mono, rw - 8), rr, y, 10, mono, SUB, Paint.Align.RIGHT, false);
                    p.setTypeface(mono); p.setTextSize(u(10));
                    text(c, dl, rr - p.measureText("  " + r.right) / k, y, 10, mono, Metro.ACCENT, Paint.Align.RIGHT, true);
                } else text(c, fit(right, 10, mono, rw - 8), rr, y, 10, mono, dl != null ? Metro.ACCENT : SUB, Paint.Align.RIGHT, dl != null);
            }
            boolean hacks = r == nw && android.os.SystemClock.uptimeMillis() < hackUntil;
            boolean peekable = !r.detail.isEmpty() && !hacks;
            rs.add(new RectF(u(x), u(y - 16), u(x + wd - keysW), u(y + 6))); op.add(r.open); kinds.add(peekable && !r.key.equals(peekRow) ? H_PEEK : H_OPEN); keys.add(r.key);
            y += 22;
            if (hacks) {                                           // held: what to do with it, each after the unlock
                for (Object[] dt : r.detail) {
                    text(c, fit((String) dt[0], 11, mono, wd - kw), x + kw - 12, y - 2, 11, mono, TEXT, Paint.Align.LEFT, false);
                    rs.add(new RectF(u(x), u(y - 16), u(x + wd), u(y + 4))); op.add((Runnable) dt[1]); kinds.add(H_OPEN); keys.add("");
                    y += 18;
                }
                schedule(hackUntil - android.os.SystemClock.uptimeMillis());
            } else if (peekable && r.key.equals(peekRow)) {        // the peek: its detail lines, indented, until tapped again
                for (Object[] dt : r.detail) {
                    if (y + 18 > limit + 120) break;
                    Runnable act = dt.length > 1 ? (Runnable) dt[1] : null;
                    text(c, fit((String) dt[0], 11, mono, wd - kw), x + kw - 12, y - 2, 11, mono, act != null ? TEXT : SUB, Paint.Align.LEFT, false);
                    if (act != null) { rs.add(new RectF(u(x), u(y - 16), u(x + wd), u(y + 4))); op.add(act); kinds.add(H_OPEN); keys.add(""); }
                    y += 18;
                }
                schedule(30000);
            }
        }
        lockChg.done();
        setHome(rs, op, kinds, keys);
        return y - 6;
    }

    /** an app's label from the package manager (cached), else the last part of its package name */
    final java.util.HashMap<String, String> labels = new java.util.HashMap<String, String>();
    String label(String pkg) {
        String l = labels.get(pkg);
        if (l != null) return l;
        try { l = String.valueOf(ctx.getPackageManager().getApplicationLabel(ctx.getPackageManager().getApplicationInfo(pkg, 0))); }
        catch (Throwable t) { l = appName(pkg); }
        labels.put(pkg, l);
        return l;
    }

    /** an app's name for its square: the newest notification's app label, else the last package segment */
    static String appName(String pkg) {
        for (int i = 0; i < Link.nPkg.length && i < Link.nApp.length; i++) if (pkg.equals(Link.nPkg[i]) && Link.nApp[i].length() > 0) return Link.nApp[i];
        int dot = pkg.lastIndexOf('.');
        return dot >= 0 ? pkg.substring(dot + 1) : pkg;
    }
}
