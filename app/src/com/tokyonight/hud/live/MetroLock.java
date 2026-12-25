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
    final RectF r = new RectF(), dialRing = new RectF(), dialOuter = new RectF();
    boolean ambientMode;
    { p.setFontFeatureSettings("tnum"); }
    Typeface light = Typeface.DEFAULT, regular = Typeface.DEFAULT, semi = Typeface.DEFAULT_BOLD, mono = Typeface.MONOSPACE;
    float k = 1, w, h;                                            // k = px per design unit (390 units across)

    /** loads JetBrains Mono from the app's assets */
    static MetroLock create(android.content.Context c) {
        MetroShade.fonts(c);
        MetroLock m = new MetroLock();
        m.ctx = c.getApplicationContext() != null ? c.getApplicationContext() : c;
        m.prefs = Prefs.of(m.ctx);
        Typeface mono = null;
        try { mono = Typeface.createFromAsset(c.getAssets(), "JetBrainsMono-Regular.ttf"); } catch (Exception ignored) { }
        m.setTypefaces(MetroShade.light, MetroShade.regular, MetroShade.semi, mono);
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

    /** "detailed status": the one thing worth knowing now; {label, text, colour} */
    Object[] status(HudRenderer.Data d, long clock) {
        long now = d.wallMs;
        int br = prefs == null ? 0 : prefs.getInt("brN", 0);
        if (br > 0 && prefs.getBoolean("lkBreach", true))
            return new Object[]{"FAILED UNLOCKS \u00B7 " + br + " FAILED ATTEMPT" + (br == 1 ? "" : "S"), "last at " + hmMs(prefs.getLong("brAt", 0)) + ", logged", (clock / 500) % 2 == 0 ? RED : ORANGE};
        java.util.ArrayList<Object[]> wn = Sky.warns;                // a severe official warning comes first
        if (!wn.isEmpty() && (Integer) wn.get(0)[2] >= 3) return new Object[]{"WARNING \u00B7 " + String.valueOf(wn.get(0)[0]).toUpperCase(Locale.getDefault()), "from " + wn.get(0)[1], RED};
        if (d.scG >= 1) return new Object[]{"SPACE WEATHER \u00B7 G" + d.scG, "geomagnetic storm in progress", d.scG >= 3 ? PURPLE : YELLOW};
        if (d.aur == 2) return new Object[]{"AURORA \u00B7 GO", "look north" + (Double.isNaN(d.kp) ? "" : String.format(Locale.US, ", kp %.1f", d.kp)), GREEN};
        for (int i = 0; i < 3; i++) {
            Sat.Pass ps = d.pass[i];
            if (ps != null && now >= ps.visStart - 180000L && now <= ps.visEnd + 60000L)
                return new Object[]{HudRenderer.PNAMES[i] + " \u00B7 OVERHEAD", String.format(Locale.US, "max %.0f\u00B0, %s to %s", ps.maxEl,
                        Sat.compass(ps.azVisStart), Sat.compass(ps.azVisEnd)).toLowerCase(Locale.US), Metro.ACCENT};
        }
        String gr = Tracker.rec != null && ctx != null ? Trails.ghost(ctx) : null;   // racing your best on a route you know
        if (gr != null) return new Object[]{"GHOST \u00B7 " + gr, "your best time on this route", GREEN};
        String rl = Sky.rainLine();                                  // rain on the way (the weather service's radar)
        if (rl != null && Sky.rain[0] - System.currentTimeMillis() < 45 * 60000L) return new Object[]{rl, Sky.rainSub(), 0xFF7AA2F7};
        String pl = Sky.planeLine();                                 // a plane overhead
        if (pl != null) return new Object[]{pl, "OpenSky", 0xFF7DCFFF};
        Stories.Story sy = Stories.story;                            // the place you're passing
        if (sy != null) return new Object[]{"\u25C6 " + sy.title.toUpperCase(Locale.getDefault()) + " \u00B7 " + Math.round(sy.dist) + " M", "Wikipedia", 0xFFBB9AF7};
        String fs = Season.fogLine();                                // a fog sea in the morning
        if (fs != null && java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY) < 11) return new Object[]{fs, "inversion forecast", 0xFFC0CAF5};
        String pc = ctx == null ? null : Topo.postcardLine(ctx);     // the morning's postcard of yesterday
        if (pc != null) return new Object[]{pc, "yesterday's paths", GREEN};
        if (prefs != null && prefs.getBoolean("lkHike", true)) {     // after a hike: the day's totals for the rest of the day
            float[] hk = ctx == null ? null : Topo.hikeToday(ctx);
            if (hk != null) { int mn = Math.round(hk[2] / 60000f);
                return new Object[]{String.format(Locale.US, "HIKE \u00B7 %.1f KM \u00B7 \u2191 %d M \u00B7 %d:%02d", hk[0], Math.round(hk[1]), mn / 60, mn % 60), "today's paths", GREEN}; }
        }
        if (d.calN > 0 && d.calT[0] != null) {
            long b = d.calB[0];
            String when = d.calAll[0] ? (b <= now || sameDay(b, now) ? "today" : sameDay(b, now + 86400000L) ? "tomorrow" : datef("EEEE").format(new java.util.Date(b)).toLowerCase(Locale.getDefault())) + ", all day"
                    : b <= now ? "now, until " + hm(d, d.calE[0])
                    : (sameDay(b, now) ? "today " : sameDay(b, now + 86400000L) ? "tomorrow " : "") + hm(d, b)
                      + ((b - now) < 3600000L ? " \u00B7 in " + Math.max(1, (b - now) / 60000) + " min"
                         : (b - now) < 10 * 3600000L ? String.format(Locale.US, " \u00B7 in %dh%02d", (b - now) / 3600000L, (b - now) / 60000 % 60) : "");   // the countdown here, not in a tile too
            return new Object[]{"CALENDAR \u00B7 " + when.toUpperCase(Locale.getDefault()), d.calT[0].isEmpty() ? "(no title)" : d.calT[0], ORANGE};
        }
        if (!Float.isNaN(d.wxTemp)) return new Object[]{"WEATHER" + (d.wxCity != null ? " \u00B7 " + d.wxCity.toUpperCase(Locale.getDefault()) : ""),
                MetroStart.wmo(d.wxCode) + (Float.isNaN(d.wxHi) ? "" : String.format(Locale.US, ", high %.0f\u00B0 low %.0f\u00B0", d.wxHi, d.wxLo)), BLUE};
        return new Object[]{"LOCKED", "nothing new", DIM};
    }

    /** mini tile: solid colour, black text (or dark with a hairline when there is nothing to show) */
    void tile(Canvas c, float x, float y, float s, String big, String lab, int col, boolean cut) {
        boolean on = col != 0;
        boolean nc = Metro.nightCity(ctx);                         // start's Night City tile: cut corner, notch, edge strip
        if (nc) Metro.ncShape(path, u(x), u(y), u(x + s), u(y + s), u(10), u(5), u(Math.min(s * 0.3f, 24)));
        else {
            path.reset();
            float cc = cut ? 10 : 0;
            path.moveTo(u(x), u(y)); path.lineTo(u(x + s - cc), u(y)); path.lineTo(u(x + s), u(y + cc)); path.lineTo(u(x + s), u(y + s)); path.lineTo(u(x), u(y + s)); path.close();
        }
        boolean ol = ctx != null && Metro.outline(ctx);
        p.setStyle(Paint.Style.FILL); p.setColor(on && !ol ? col : TILE_BG); c.drawPath(path, p);
        if (!on || ol) { p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(Math.max(1, u(ol && on ? 1.5f : 1))); p.setColor(on ? col : LINE); c.drawPath(path, p); }
        int fg = on && !ol ? 0xFF000000 : on ? col : TEXT;
        if (nc) { p.setStyle(Paint.Style.FILL); p.setColor((0xB0 << 24) | (fg & 0xFFFFFF)); c.drawRect(u(x), u(y + s * 0.12f), u(x + 2), u(y + s * 0.42f), p); }
        float z = 30;
        p.setTypeface(light);
        while (z > 14) { p.setTextSize(u(z)); if (p.measureText(big) <= u(s - 14)) break; z -= 1; }   // shrink to fit
        tfit.clip(u(x + 4), u(x + s - 6));                          // and never past the tile's edge
        text(c, big, x + 8, y + 34, z, light, fg, Paint.Align.LEFT, false);
        text(c, fit(lab, 10, mono, s - 14), x + 8, y + s - 8, 10, mono, fg, Paint.Align.LEFT, true);
        tfit.unclip();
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



    String hmMs(long ms) {
        Calendar k = Calendar.getInstance(); k.setTimeInMillis(ms);
        return (Metro.d2(k.get(Calendar.HOUR_OF_DAY)) + ":" + Metro.d2(k.get(Calendar.MINUTE)));
    }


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

    /** acid rain (raining, AQI 40+) or smog (AQI 60+), right-aligned at xr on baseline y */
    void airChip(Canvas c, HudRenderer.Data d, float xr, float y) {
        if (d.aqi < 0 || d.wallMs - d.wxUpd > 3 * 3600000L) return;
        String s; int col;
        if (rainNow > 0 && !rainSnow && d.aqi >= 40) { s = "ACID RAIN \u00B7 AQI " + d.aqi; col = YELLOW; }
        else if (d.aqi >= 60) { s = "SMOG \u00B7 AQI " + d.aqi; col = ORANGE; }
        else return;
        p.setTypeface(semi); p.setTextSize(u(10));
        float tw = p.measureText(s) / k;
        p.setStyle(Paint.Style.FILL); p.setColor(col);
        c.drawRect(u(xr - tw - 12), u(y - 11), u(xr), u(y + 3), p);
        text(c, s, xr - 6, y, 10, semi, 0xFF000000, Paint.Align.RIGHT, false);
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
    static volatile RectF lowR, deckR, barR;
    static final RectF[] deckBtnR = new RectF[3];
    float lyricH;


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

        boolean depth = prefs == null || prefs.getBoolean("lkDepth", true);
        float tx = depth ? d.tiltX : 0, ty = depth ? d.tiltY : 0;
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
        if (depth && !(ctx != null && LockClean.on(ctx))) {        // the day name behind the clock, drifting with the tilt
            String dn = datef("EEEE").format(new java.util.Date(now)).toLowerCase(Locale.getDefault());
            text(c, dn, x - 14 + tx * 18, base - 12 + ty * 12, 150, light, alpha(Metro.ACCENT, 0.07f), Paint.Align.LEFT, false);
        }
        ambientMode = sm == Situ.AMBIENT;
        Object[] st = status(d, clock);
        if (sm == Situ.NAVIGATING) {
            int ni0 = Situ.nav();
            String step = Link.lockTitle(ctx, ni0) + (ni0 < Link.nText.length && Link.lockText(ctx, ni0) != null && !Link.lockText(ctx, ni0).isEmpty() ? " \u00B7 " + Link.lockText(ctx, ni0) : "");
            long[] nv = Moments.navEta();
            st = new Object[]{"NAVIGATING \u00B7 " + label(Link.nPkg[ni0]).toUpperCase(Locale.getDefault()) + (nv != null ? " \u00B7 ARRIVE " + hm(d, nv[0]) + " \u00B7 " + nv[1] + " MIN" : ""), step, Metro.ACCENT};
        } else if (sm == Situ.MEETING) {
            st = new Object[]{"IN A MEETING \u00B7 ENDS " + hm(d, d.calE[mi]) + " \u00B7 " + Situ.left(d.calE[mi] - now), d.calT[mi] == null ? "busy" : d.calT[mi], YELLOW};
            schedule(60000 - now % 60000);
        } else if (sm == Situ.LISTENING) {
            String dev = "";
            for (Devices.D dv : Devices.connected()) if (Devices.ears(dv)) { dev = " \u00B7 " + Devices.shortName(dv.name).toUpperCase(Locale.getDefault()) + (dv.battery >= 0 ? " " + dv.battery + " %" : ""); break; }
            st = new Object[]{"LISTENING" + dev, Link.mTitle == null ? "" : Link.mTitle + (Link.mArtist != null ? " \u00B7 " + Link.mArtist : ""), Metro.ACCENT};
        } else if (sm == Situ.MOVING) {
            int cad = Situ.cadence();
            long ds = Situ.moveSince > 0 ? (android.os.SystemClock.elapsedRealtime() - Situ.moveSince) / 1000 : 0;
            int st0 = (int) Math.max(0, Situ.lastCount - Situ.moveSteps0);
            st = new Object[]{(cad >= 140 ? "RUNNING" : "WALKING") + String.format(Locale.US, " \u00B7 %d:%02d", ds / 60, ds % 60), st0 + " steps \u00B7 " + cad + " a minute", GREEN};
            schedule(1000);
        } else if (sm == Situ.AMBIENT) {
            int best = -1; long bw = 0, nowMs = System.currentTimeMillis();
            for (int i = 0; i < Link.nKey.length; i++) {
                boolean matters = (i < Link.nReply.length && Link.nReply[i]) || (i < Link.nImp.length && Link.nImp[i] >= 4);
                long w0 = i < Link.nWhen.length ? Link.nWhen[i] : 0;
                if (matters && nowMs - w0 < 12 * 3600000L && w0 > bw) { bw = w0; best = i; }
            }
            st = new Object[]{"LATE \u00B7 AT HOME", best >= 0 ? (best < Link.nApp.length && !Link.nApp[best].isEmpty() ? Link.nApp[best] : label(Link.nPkg[best])) + ": " + (best < Link.nTitle.length ? Link.lockTitle(ctx, best) : "") : "nothing waiting", PAPER};
        } else if (sm == Situ.DRIVING) {
            String nx = d.calN > 0 && d.calB[0] > now ? d.calT[0] + " at " + hm(d, d.calB[0]) : Link.mediaActive() && Link.mTitle != null ? Link.mTitle : "eyes on the road";
            st = new Object[]{"DRIVING", nx, BLUE};
        }
        final boolean homeLay = true;                             // the lock always shows the one home (the tiles are gone)
        // the timeline, terminal and dial already show the next event and the weather: with them the status line keeps only
        // what they don't (a situation, an alert); the next event, the weather, "picked up" and "locked" go
        String stl = (String) st[0];
        boolean filler = stl.startsWith("CALENDAR") || stl.startsWith("WEATHER") || stl.startsWith("MOTION") || stl.startsWith("LOCKED");
        boolean statusOn = stg == null && (!filler || sm == Situ.MEETING || sm == Situ.AMBIENT || sm == Situ.DRIVING);   // a stage says it in the dial
        int lv = homeLay && ctx != null ? lockViewNow() : -1;
        // beside the clock: the next event and the weather, unless something under it already says them
        boolean sideNext = !(homeLay ? lv == HomeViews.NOW || lv == HomeViews.FOCUS : stl.startsWith("CALENDAR") || sm == Situ.MEETING);
        boolean sideWx = !(homeLay ? lv == HomeViews.WORLD : stl.startsWith("WEATHER"));
        boolean hideClock = ctx != null && Prefs.bool(ctx, "lkHideClock", true);
        ArrayList<String> L = !hideClock && statusOn ? wrap((String) st[1], 30, light, wd, 2) : new ArrayList<String>();
        float labBase = base + 76;                                // the status label, then its one or two lines
        float tilesTop = hideClock ? Math.max(52, base - 72) : (statusOn ? labBase + L.size() * 34 + 16 : base + 64);
        float clockY = base - 40;
        int lay = c.saveLayerAlpha(0, 0, w, h, reveal(tilesTop - 60, clockY), Canvas.ALL_SAVE_FLAG);
        // ---- detailed status, above the tiles
        if (!hideClock && statusOn) {
            text(c, fit((String) st[0], 11, mono, wd), x, labBase, 11, mono, (Integer) st[2], Paint.Align.LEFT, true);
            airChip(c, d, x + wd, labBase);
            statusR = new RectF(u(x), u(labBase - 30), u(x + wd), u(tilesTop - 4));
            for (int i = 0; i < L.size(); i++) text(c, L.get(i), x, labBase + 34 + i * 34, 30, light, TEXT, Paint.Align.LEFT, false);
        } else statusR = new RectF(u(x), u(tilesTop - 10), u(x + wd), u(tilesTop + 20));   // the view's name: hold it for the owner card

        c.restoreToCount(lay);
        homeR = new RectF[0]; homeOpen = new Runnable[0]; homeKind = new int[0];
        homeLayout = true;                                        // the one home: a smaller dial over the terminal's rows
        noteR = null; noteShown = -1; noteList = new java.util.ArrayList<Integer>();
        lay = c.saveLayerAlpha(0, 0, w, h, reveal(tilesTop + 40, clockY), Canvas.ALL_SAVE_FLAG);
        data(d);
        float bottom = one(c, d, x, wd, tilesTop, now);
        c.restoreToCount(lay);
        areaR = new RectF(u(x), statusR != null ? statusR.top : u(tilesTop), u(x + wd), Math.min(u(bottom), h * LOCK_BOTTOM));   // the touch layer never reaches the sensor
        // ---- clock, day and date (top) — hidden when lkHideClock is on for a Home-like lock screen
        if (!hideClock) {
        Calendar cal = Calendar.getInstance(); cal.setTimeInMillis(now);
        String time = d.h24 ? (Metro.d2(cal.get(Calendar.HOUR_OF_DAY)) + ":" + Metro.d2(cal.get(Calendar.MINUTE)))
                : (String.valueOf((cal.get(Calendar.HOUR) + 11) % 12 + 1) + ":" + Metro.d2(cal.get(Calendar.MINUTE)));
        boolean layers = Layers.on(ctx);
        int sunC = layers ? Layers.sunNow(d) : 0;
        if (sunC != 0) {                                          // colour layer: an outline in the sun's colour (its height where you are)
            p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(u(3f)); p.setStrokeJoin(Paint.Join.ROUND);
            p.setTypeface(light); p.setTextSize(u(104 * ck)); p.setColor(sunC); p.setTextAlign(Paint.Align.LEFT);
            c.drawText(time, u(x - 4), u(base), p);
            p.setStyle(Paint.Style.FILL);
        } else text(c, time, x - 4 + 1.4f, base + 0.9f, 104 * ck, light, alpha(PURPLE, 0.45f), Paint.Align.LEFT, false);   // holo: a faint offset copy
        text(c, time, x - 4, base, 104 * ck, light, TEXT, Paint.Align.LEFT, false);
        if (ck < 1) {                                             // the room a smaller clock leaves at its right: what's next, and the weather
            p.setTypeface(light); p.setTextSize(u(104 * ck));
            float rx = x - 4 + p.measureText(time) / k + 18, rw = x + wd - rx;
            if (rw > 110) {
                String nx = null;
                long wall = System.currentTimeMillis();
                for (int e = 0; e < d.calN && e < 2 && nx == null && sideNext; e++) if (d.calT[e] != null && d.calE[e] > wall)
                    nx = (d.calB[e] <= wall ? "now" : d.calAll[e] ? "today" : hm(d, d.calB[e])) + "  " + d.calT[e].toLowerCase(Locale.getDefault());
                String wx = Float.isNaN(d.wxTemp) || !sideWx ? null : String.format(Locale.US, "%.0f\u00b0", d.wxTemp).replace('-', '\u2212') + "  "
                        + MetroStart.wmo(d.wxCode) + (d.lkRain != null && !d.lkRain.isEmpty() ? " \u00b7 " + d.lkRain.toLowerCase(Locale.getDefault()) : "");   // what to wear and the bins are rows now
                float ly = base - 104 * ck * 0.72f + 14;
                if (nx != null) { text(c, fit(nx, 13, mono, rw), rx, ly, 13, mono, TEXT, Paint.Align.LEFT, false); ly += 20; }
                if (wx != null) text(c, fit(wx, 13, mono, rw), rx, ly, 13, mono, layers ? Layers.temp(d.wxTemp, SUB) : SUB, Paint.Align.LEFT, false);
            }
        }
        String day = datef("EEEE").format(cal.getTime()).toLowerCase(Locale.getDefault());
        String date = datef("d MMMM").format(cal.getTime()).toLowerCase(Locale.getDefault());
        text(c, day, x, base + 34, 28, light, layers ? Layers.temp(d.wxTemp, TEXT) : TEXT, Paint.Align.LEFT, false);   // the day name: the temperature
        p.setTypeface(light); p.setTextSize(u(28));
        text(c, date, x + p.measureText(day + " ") / k, base + 34, 28, light, layers && ctx != null ? Layers.load(ctx, DIM) : DIM, Paint.Align.LEFT, false);   // the date: today's calendar
        String gl = ctx == null ? "" : Glyphs.line(ctx, d);                 // do not disturb, focus, VPN, the alarm: small, at the date's right
        if (!gl.isEmpty()) text(c, fit(gl, 10, mono, wd * 0.45f), x + wd, base + 34, 10, mono, Metro.ACCENT, Paint.Align.RIGHT, true);
        }
        lowR = null; deckR = null; barR = null;                   // the lower deck is gone: the track, the devices, the cells are rows and the dial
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
    static volatile long lockWipeAt, lockPingAt = -100000, tapeAt, bigAt; static volatile String tapeTitle, bigNow = "", bigWas;
    static volatile int lockHeroIdx;                              // lock dial centre tap cycles next 3 upcoming events without unlocking
    static java.util.HashSet<String> lockAlerts;                  // the rows that needed you last frame: a new one pings                               // what the phone is doing (Stage), read each frame
    static volatile float[] ringScrub;                            // the stage ring a drag seeks on (music): {cx, cy, inner, outer} px                      // what a line does when tapped: open (after the unlock), or show its detail here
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
        lockWipeAt = lockViewAt;                                  // the new view wipes in round the dial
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

    /** the view's name over the block, with where it is among the four (a swipe steps through them) */
    void viewHead(Canvas c, float x, float wd, float y, String style) {
        int v = lockViewNow();
        text(c, HomeViews.NAMES[v] + " \u00b7 " + style, x, y, 10, mono, lockView >= 0 && v == lockView ? Metro.ACCENT : DIM, Paint.Align.LEFT, true);
        viewDots(c, x + wd, y);
    }

    /** four short bars ending at xr, the view on show bright */
    void viewDots(Canvas c, float xr, float y) {
        int v = lockViewNow(), n = HomeViews.NAMES.length;
        p.setStyle(Paint.Style.FILL);
        for (int i = 0; i < n; i++) {
            p.setColor(i == v ? Metro.ACCENT : LINE);
            c.drawRect(u(xr - (n - i) * 12), u(y - 6), u(xr - (n - i) * 12 + 8), u(y - 3), p);
        }
    }

    void setHome(java.util.ArrayList<RectF> rs, java.util.ArrayList<Runnable> op, java.util.ArrayList<Integer> kinds, java.util.ArrayList<String> keys) {
        homeR = rs.toArray(new RectF[0]); homeOpen = op.toArray(new Runnable[0]);
        int[] k0 = new int[rs.size()]; for (int i = 0; i < k0.length; i++) k0[i] = kinds == null ? H_OPEN : kinds.get(i);
        homeKind = k0;
        homeKeys = keys == null ? new String[rs.size()] : keys.toArray(new String[0]);
        if (keys == null) java.util.Arrays.fill(homeKeys, "");
    }

    /** The terminal on the lock: a prompt, then one line per thing (key, value, a note on the right and how it moved since
     *  you last looked), alerts in red. A tapped line shows its detail lines under it. Returns its bottom. */

    boolean bare;                                                 // the clean lock (LockClean) draws the dial without its boxes and head
    java.util.ArrayList<HomeData.Row> only;                       // and gives the rows to show, plainly; null: all of them

    /** rowsH: the height the rows may take; head: the prompt line on top (the one layout has the dial's head instead) */
    float terminal(Canvas c, HudRenderer.Data d, float x, float wd, float top, float rowsH, boolean head) {
        if (ctx == null) return top;
        java.util.ArrayList<HomeData.Row> all = new java.util.ArrayList<HomeData.Row>();
        if (only == null) try { all.addAll(Stage.rows(ctx, d)); } catch (Throwable ignored) { }   // what the phone is doing, live each frame
        HomeData.Row nw = newRow(d);                               // a notification that just came in types itself in on top
        if (nw != null) all.add(0, nw);
        for (HomeData.Row r0 : only != null ? only : rowsC) if (!r0.stage) all.add(r0);
        java.util.HashSet<String> al = new java.util.HashSet<String>();
        for (HomeData.Row r0 : all) if (r0.alert) al.add(r0.key);
        if (lockAlerts != null) for (String k0 : al) if (!lockAlerts.contains(k0)) { lockPingAt = android.os.SystemClock.uptimeMillis(); schedule(16); MetroFx.cue(ctx, MetroFx.PING); break; }
        lockAlerts = al;
        java.util.ArrayList<RectF> rs = new java.util.ArrayList<RectF>(); java.util.ArrayList<Runnable> op = new java.util.ArrayList<Runnable>();
        java.util.ArrayList<Integer> kinds = new java.util.ArrayList<Integer>(); java.util.ArrayList<String> keys = new java.util.ArrayList<String>();
        java.util.HashMap<String, String> was = seen();
        if (peekRow != null && android.os.SystemClock.uptimeMillis() - peekRowAt > 30000) peekRow = null;   // a peek closes by itself
        float y = top + 14, kw = 64, limit = top + rowsH;
        if (head) {
            String model = android.os.Build.MODEL.toLowerCase(Locale.ROOT).replace(' ', '-');
            text(c, fit("tn@" + model + ":~$ " + HomeViews.NAMES[lockViewNow()].toLowerCase(Locale.ROOT) + " --live", 11, mono, wd - 60), x, y, 11, mono, Metro.ACCENT, Paint.Align.LEFT, false);
            viewDots(c, x + wd, y);
            y += 22;
        }
        int ri = 0;
        for (HomeData.Row r : all) {
            if (y + 22 > limit) break;
            lockChg.see(r.key, r.value);
            // the weather is beside the clock, the charge in the cells under this, and the log's newest line is your own unlock
            // and the playing track is in the deck under it
            if (r.key.equals("rain") || r.key.equals("log")) continue;   // the rain is beside the clock; the log's newest line is your own unlock
            String dl = r.stage || r == nw ? null : delta(was.get(r.key), r.value);
            if (only != null) text(c, fit(r.label(), 12, mono, kw - 6), x, y, 12, mono, DIM, Paint.Align.LEFT, false);
            else text(c, fit(r.label().toUpperCase(Locale.ROOT), 10, mono, kw - 6), x, y, 10, mono, r.alert ? RED : r.stage || r == nw ? Metro.role(r.col) : DIM, Paint.Align.LEFT, true);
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
            text(c, Motion.decode(fit(val, 13, mono, wd - kw - rw - keysW), Math.min(wq, cq)), x + kw - (1 - wq) * 12, y, 13, mono, r.alert ? RED : cq < 1 ? Metro.ACCENT : only != null ? HomeClean.colour(r) : Metro.role(r.col), Paint.Align.LEFT, false);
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
                    text(c, fit("\u2514 " + dt[0], 11, mono, wd - kw), x + kw - 12, y - 2, 11, mono, TEXT, Paint.Align.LEFT, false);
                    rs.add(new RectF(u(x), u(y - 16), u(x + wd), u(y + 4))); op.add((Runnable) dt[1]); kinds.add(H_OPEN); keys.add("");
                    y += 18;
                }
                schedule(hackUntil - android.os.SystemClock.uptimeMillis());
            } else if (peekable && r.key.equals(peekRow)) {        // the peek: its detail lines, indented, until tapped again
                for (Object[] dt : r.detail) {
                    if (y + 18 > limit + 120) break;
                    Runnable act = dt.length > 1 ? (Runnable) dt[1] : null;
                    text(c, fit("\u2514 " + dt[0], 11, mono, wd - kw), x + kw - 12, y - 2, 11, mono, act != null ? TEXT : SUB, Paint.Align.LEFT, false);
                    if (act != null) { rs.add(new RectF(u(x), u(y - 16), u(x + wd), u(y + 4))); op.add(act); kinds.add(H_OPEN); keys.add(""); }
                    y += 18;
                }
                schedule(30000);
            }
        }
        lockChg.done();
        if (only != null) { setHome(rs, op, kinds, keys); return y - 6; }
        if (all.isEmpty()) { text(c, building ? "reading\u2026" : "nothing to report", x + kw, y, 12, mono, DIM, Paint.Align.LEFT, false); y += 22; }
        // the prompt: a tap unlocks and Ask listens (Ask on), the cursor after it (still: the lock redraws once a second)
        // no ask> line on the lock (407): it sat over the fingerprint sensor, so an unlock landed in Ask; the cursor stays, inert
        float cx0 = x;
        p.setStyle(Paint.Style.FILL); p.setColor(Metro.ACCENT); c.drawRect(u(cx0), u(y - 11), u(cx0 + 7), u(y + 1), p);
        setHome(rs, op, kinds, keys);
        return y + 4;
    }

    /** The dial on the lock: the day as a 24-hour ring (midnight at the top), the timed events as arcs in their colour, the
     *  other moments as ticks (sun, rain, tasks, when to leave), the hours behind you dim, a hand at NOW, the
     *  notifications as dots where they came in, and in the middle the next thing and how long until it. A tap in the
     *  middle opens the next thing (after the unlock); a tap on the ring shows the day's reading there (free time, events
     *  left, the cell) for five seconds; a tap on a dot reads that notification there. Returns its bottom. */

    float dial(Canvas c, HudRenderer.Data d, float x, float wd, float top, long now, float R, String style) {
        if (ctx == null) return top;
        java.util.ArrayList<HomeData.Item> all = itemsC;
        if (!bare) viewHead(c, x, wd, top + 14, style);
        String modeTag = LockHome.activeModeTag(ctx, now);
        String am = ModeEngine.active(ctx);
        boolean pKill = PrivacyShield.socialKilled(ctx);
        StringBuilder pill = new StringBuilder();
        if (am != null && !am.isEmpty()) pill.append("\u25cf ").append(am);
        else if (!modeTag.isEmpty()) pill.append(modeTag);
        if (pKill) pill.append(pill.length() > 0 ? " \u00b7 PRIV KILL" : "\u25cf PRIV KILL");
        String flightStrip = FlightRail.activeStrip(ctx, d);
        if (flightStrip != null) pill.append(pill.length() > 0 ? " \u00b7 " + flightStrip : flightStrip);
        if (pill.length() > 0 && !bare) {
            int pCol = am != null && !am.isEmpty() ? ModeEngine.colorOf(am) : pKill ? HomeData.RED : HomeData.ORANGE;
            String ps = pill.toString();
            p.setTypeface(mono); p.setTextSize(u(8.5f));
            float pw = p.measureText(ps) + u(14);
            RectF pr = new RectF(u(x + wd / 2f) - pw / 2f, u(top + 4), u(x + wd / 2f) + pw / 2f, u(top + 19));
            p.setStyle(Paint.Style.FILL); p.setColor(0xFF000000); c.drawRect(pr, p);
            p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(Math.max(1f, u(1))); p.setColor(pCol); c.drawRect(pr, p);
            text(c, ps, x + wd / 2f, top + 14.5f, 10f, mono, pCol, Paint.Align.CENTER, true);
        }
        boolean small = R < 100;
        float[] orb = LockHome.orbitPx(now, 1f);
        float cx = x + wd / 2 + orb[0], cy = top + 30 + R + 8 + orb[1];
        long a = HomeData.dayStart();
        int vHue = HudFrame.viewCol(lockViewNow());
        dialRing.set(u(cx - R), u(cy - R), u(cx + R), u(cy + R));
        RectF ring = dialRing;
        p.setStyle(Paint.Style.STROKE); p.setStrokeCap(Paint.Cap.BUTT);
        p.setStrokeWidth(u(5)); p.setColor(RULE); c.drawOval(ring, p);   // thinner day ring
        SolarTrack.draw(c, p, ring, u(2f), 360f);
        float wq = ambientMode ? 1f : wakeQ(0, 650);                  // after waking the day sweeps in and the hand turns to now
        float nowDeg = (now - a) / 86400000f * 360f;
        long upD = android.os.SystemClock.uptimeMillis();
        float wq2 = fx() && !ambientMode ? Math.max(0, Math.min(1, (upD - lockWipeAt) / 450f)) : 1;   // a view switch: the day fills in behind a bright head
        if (wq2 < 1) schedule(16);
        p.setColor(alpha(vHue, 0.35f)); c.drawArc(ring, -90, nowDeg * Math.min(wq, wq2), false, p);   // behind you in active view hue
        if (wq2 < 1) for (int k = 0; k < 4; k++) { p.setColor(alpha(vHue, 1f - k * 0.25f)); c.drawArc(ring, wq2 * 360 - 90 - k * 6, 6, false, p); }
        if (upD - lockPingAt < 700 && fx()) {                     // a new alert: one ring outward
            float pq = (upD - lockPingAt) / 700f, pe = 1 - (1 - pq) * (1 - pq) * (1 - pq);
            p.setStrokeWidth(u(1.5f)); p.setColor(alpha(RED, 1 - pq));
            c.drawCircle(u(cx), u(cy), u(16 + (R + 14) * pe), p);
            p.setStrokeWidth(u(5)); schedule(16);
        }
        HomeData.Item next = null;
        for (HomeData.Item it : all) {
            float s0 = (it.at - a) / 86400000f * 360f;
            if (s0 > 360 * wq) { /* not swept in yet */ }
            else if (it.kind == HomeData.EVENT && !it.allDay && it.end > it.at) {   // an event: its arc
                float sw = Math.max(2f, (it.end - it.at) / 86400000f * 360f);
                p.setStrokeWidth(u(6)); p.setColor(it.end < now ? alpha(it.col, 0.4f) : it.col);
                if (it.due) p.setColor(RED);
                c.drawArc(ring, -90 + s0, sw, false, p);
            } else {                                              // anything else: a tick outside the ring
                double ang = Math.toRadians(s0 - 90);
                float r0 = R + 9, r1 = R + (HomeData.slim(it.kind) ? 15 : 19);
                p.setStrokeWidth(u(it.kind == HomeData.PLAN ? 1.2f : 2.2f)); p.setColor(it.at < now ? alpha(it.col, 0.4f) : it.col);
                c.drawLine(u(cx + r0 * (float) Math.cos(ang)), u(cy + r0 * (float) Math.sin(ang)), u(cx + r1 * (float) Math.cos(ang)), u(cy + r1 * (float) Math.sin(ang)), p);
            }
            if (next == null && it.at >= now && it.kind != HomeData.SUN && it.kind != HomeData.PLAN) next = it;
        }
        for (int hh = 0; hh < 24; hh += 6) {                      // 00, 06, 12, 18
            double ang = Math.toRadians(hh * 15 - 90);
            float hq = wakeQ(150 + hh / 6 * 90L, 200);            // waking: the hours light up one after another
            if (hq <= 0) continue;
            text(c, Metro.d2(hh), cx + (R - 22) * (float) Math.cos(ang), cy + (R - 22) * (float) Math.sin(ang) + 4, 10, mono, hq < 1 ? alpha(Metro.ACCENT, hq) : DIM, Paint.Align.CENTER, false);
        }
        float hsp = fx() ? Math.max(0, Math.min(1, (upD - wakeAt) / 900f)) : 1;   // waking: the hand swings past now and settles
        if (hsp < 1) schedule(16);
        double na = Math.toRadians(nowDeg * Motion.spring(hsp) - 90);   // the hand in active view hue
        p.setStrokeWidth(u(2)); p.setColor(vHue); p.setStrokeCap(Paint.Cap.ROUND);
        c.drawLine(u(cx + (R - 34) * (float) Math.cos(na)), u(cy + (R - 34) * (float) Math.sin(na)), u(cx + (R + 12) * (float) Math.cos(na)), u(cy + (R + 12) * (float) Math.sin(na)), p);
        p.setStrokeCap(Paint.Cap.BUTT); p.setStyle(Paint.Style.FILL);
        // the notifications as dots inside the ring, where they came in; a tap reads one here
        java.util.ArrayList<RectF> rs = new java.util.ArrayList<RectF>(); java.util.ArrayList<Runnable> op = new java.util.ArrayList<Runnable>();
        java.util.ArrayList<Integer> ks = new java.util.ArrayList<Integer>(); java.util.ArrayList<String> ky = new java.util.ArrayList<String>();
        String pk = peekRow;
        if (pk != null && android.os.SystemClock.uptimeMillis() - peekRowAt > (pk.equals("ring") ? 5000 : 30000)) { peekRow = pk = null; }
        else if (pk != null) schedule(1000);
        for (int i = 0; i < Link.nKey.length && i < Link.nWhen.length && i < 30; i++) {
            if (Link.nWhen[i] < a || Link.nWhen[i] >= a + 86400000L || !HomeData.feedWorthy(i)) continue;
            double ang = Math.toRadians((Link.nWhen[i] - a) / 86400000f * 360f * wq - 90);
            float dx = cx + (R - 13) * (float) Math.cos(ang), dy = cy + (R - 13) * (float) Math.sin(ang);
            boolean on = ("n:" + Link.nKey[i]).equals(pk);
            p.setColor(on ? TEXT : Metro.ACCENT); c.drawCircle(u(dx), u(dy), u(on ? 3.2f : 2.2f), p);
            final int ni = i; final android.content.Context cx0 = ctx;
            Runnable openIt = on && cx0 != null && i < Link.nIntent.length && Link.nIntent[i] != null ? new Runnable() { public void run() {   // read here, a second tap opens it after the unlock
                try { Shade.open(cx0, Shade.pkg(ni), Shade.clear(ni), Link.nIntent[ni]); } catch (Throwable ignored) { }
            } } : null;
            rs.add(new RectF(u(dx - 11), u(dy - 11), u(dx + 11), u(dy + 11))); op.add(openIt); ks.add(openIt != null ? H_OPEN : H_PEEK); ky.add("n:" + Link.nKey[i]);
        }
        int nj = -1;
        if (pk != null && pk.startsWith("n:")) for (int i = 0; i < Link.nKey.length; i++) if (pk.equals("n:" + Link.nKey[i])) { nj = i; break; }
        float ls = small ? 15 : 20;
        Stage sg = stageNow;
        ringScrub = null;
        if (sg != null) {                                         // the stage's progress: a ring outside the day's ticks
            float sr = R + 24;
            dialOuter.set(u(cx - sr), u(cy - sr), u(cx + sr), u(cy + sr));
            RectF so = dialOuter;
            p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(u(4)); p.setColor(RULE); c.drawOval(so, p);
            float f = sg.kind == Stage.MUSIC && scrubF >= 0 ? scrubF : sg.ring;
            if (sg.kind == Stage.MUSIC && Link.mTitle != null && !Link.mTitle.equals(tapeTitle)) { if (tapeTitle != null && fx()) MetroFx.cue(ctx, MetroFx.TAPE); tapeTitle = Link.mTitle; tapeAt = upD; }
            if (sg.kind == Stage.MUSIC && scrubF < 0 && fx() && upD - tapeAt < 600) { float lq = (upD - tapeAt) / 600f; f = f * (1 - (1 - lq) * (1 - lq) * (1 - lq)); schedule(16); }   // a new track: the tape counts up to where it is
            if (sg.kind == Stage.MUSIC) {                         // the player: a tape lit to the position, a split playhead, keys in its bottom arc
                p.setStrokeWidth(u(6)); p.setColor(0xFF000000); c.drawOval(so, p);
                for (int i = 0; i < 72; i++) {
                    float a0 = i * 5;
                    if (a0 > 360 * wq) break;
                    p.setColor(a0 / 360f < Math.max(0, f) ? alpha(sg.col, i % 6 == 0 ? 1f : 0.8f) : RULE);
                    c.drawArc(so, a0 - 90 + 0.8f, 3.4f, false, p);
                }
                if (f >= 0) {
                    double ha = Math.toRadians(f * 360 - 90), hr = Math.toRadians(f * 360 - 90 - 1.4), hc = Math.toRadians(f * 360 - 90 + 1.4);
                    p.setStrokeWidth(u(1.6f));
                    p.setColor(alpha(RED, 0.6f)); c.drawLine(u(cx + (sr - 7) * (float) Math.cos(hr)), u(cy + (sr - 7) * (float) Math.sin(hr)), u(cx + (sr + 7) * (float) Math.cos(hr)), u(cy + (sr + 7) * (float) Math.sin(hr)), p);
                    p.setColor(alpha(HomeData.CYAN, 0.6f)); c.drawLine(u(cx + (sr - 7) * (float) Math.cos(hc)), u(cy + (sr - 7) * (float) Math.sin(hc)), u(cx + (sr + 7) * (float) Math.cos(hc)), u(cy + (sr + 7) * (float) Math.sin(hc)), p);
                    p.setColor(TEXT); c.drawLine(u(cx + (sr - 8) * (float) Math.cos(ha)), u(cy + (sr - 8) * (float) Math.sin(ha)), u(cx + (sr + 8) * (float) Math.cos(ha)), u(cy + (sr + 8) * (float) Math.sin(ha)), p);
                }
                boolean playing = Link.mState == 3;
                for (int q = 0; q < 3; q++) {                    // previous, play/pause, next: at once, no unlock
                    double ka = Math.toRadians(Stage.KEY_DEG[q] - 90);
                    float kx = cx + sr * (float) Math.cos(ka), kyy = cy + sr * (float) Math.sin(ka), kz = 24;
                    Metro.ncShape(path, u(kx - kz / 2), u(kyy - kz / 2), u(kx + kz / 2), u(kyy + kz / 2), u(5), u(2), u(7));
                    p.setStyle(Paint.Style.FILL); p.setColor(0xFF000000); c.drawPath(path, p);
                    p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(Math.max(1, u(q == 1 ? 1.5f : 1f))); p.setColor(q == 1 ? sg.col : LINE); c.drawPath(path, p);
                    keyGlyph(c, q, kx, kyy, 5.5f, playing, q == 1 ? sg.col : TEXT);
                    rs.add(new RectF(u(kx - kz / 2 - 5), u(kyy - kz / 2 - 5), u(kx + kz / 2 + 5), u(kyy + kz / 2 + 5))); op.add(Stage.media(ctx, Stage.KEY_CMD[q])); ks.add(H_NOW); ky.add("");
                    p.setStyle(Paint.Style.STROKE);
                }
            } else if (f >= 0) { p.setColor(sg.col); c.drawArc(so, -90, 360 * f * wq, false, p); }
            p.setStyle(Paint.Style.FILL);
            if (sg.kind == Stage.MUSIC && Link.mDur > 0) ringScrub = new float[]{u(cx), u(cy), u(sr - 14), u(sr + 16)};   // drag it to seek
            schedule(sg.kind == Stage.TIMER || sg.kind == Stage.MUSIC || sg.kind == Stage.MOVING ? (scrubF >= 0 ? 40 : 1000) : 5000);
        }
        if (sg != null && pk == null) {                           // what the phone is doing: its three lines in the middle
            String bg = sg.kind == Stage.MUSIC && scrubF >= 0 ? Stage.mmss((long) (scrubF * Link.mDur)) : sg.big;
            text(c, fit(sg.label.toUpperCase(Locale.getDefault()), small ? 9 : 10, mono, 2 * (R - 26)), cx, cy - (small ? 18 : 24), small ? 9 : 10, mono, sg.col, Paint.Align.CENTER, true);
            float bs = bg.length() > 6 ? (small ? 24 : 30) : (small ? 30 : 38);
            String fb = fit(bg, bs, light, 2 * (R - 22));
            if (!fb.equals(bigNow)) { bigWas = bigNow; bigNow = fb; bigAt = upD; }
            float oq = fx() ? Math.min(1, (upD - bigAt) / 260f) : 1;
            if (oq < 1) {                                         // a counter's digits roll into place
                p.setStyle(Paint.Style.FILL); p.setTypeface(light); p.setTextSize(u(bs)); p.setColor(TEXT); p.setTextAlign(Paint.Align.CENTER);
                Motion.odometer(c, p, fb, bigWas, oq, u(cx), u(cy + bs * 0.36f));
                schedule(16);
            } else text(c, fb, cx, cy + bs * 0.36f, bs, light, TEXT, Paint.Align.CENTER, false);
            text(c, fit(sg.sub.toUpperCase(Locale.getDefault()), 10, mono, 2 * (R - 24)), cx, cy + bs * 0.36f + 16, 10, mono, SUB, Paint.Align.CENTER, false);
        } else if (LockHome.sidePeekActive()) {                   // side box tapped: 4s expanded telemetry peek
            text(c, LockHome.sidePeekHead, cx, cy - 14, 10, mono, vHue, Paint.Align.CENTER, true);
            ArrayList<String> L = wrap(LockHome.sidePeekBody, 11, mono, 2 * (R - 26), 2);
            for (int i = 0; i < L.size(); i++) text(c, L.get(i), cx, cy + 4 + i * 14, 11, mono, TEXT, Paint.Align.CENTER, false);
            schedule(500);
        } else if (nj >= 0) {                                     // a notification read on the lock (compact-safe)
            boolean compact = ctx != null && Prefs.bool(ctx, "lkCompactNotes", true);
            String appNm = nj < Link.nApp.length && Link.nApp[nj].length() > 0 ? Link.nApp[nj] : "NOTIFICATION";
            if (compact) {
                int cnt = 0;
                String npkg = nj < Link.nPkg.length ? Link.nPkg[nj] : "";
                for (int i = 0; i < Link.nPkg.length; i++) if (npkg.equals(Link.nPkg[i])) cnt++;
                long ageM = nj < Link.nWhen.length && Link.nWhen[nj] > 0 ? Math.max(0, (now - Link.nWhen[nj]) / 60000L) : 0;
                text(c, fit(appNm.toUpperCase(Locale.ROOT), 10, mono, 2 * (R - 28)), cx, cy - 8, 10, mono, vHue, Paint.Align.CENTER, true);
                text(c, cnt + (cnt == 1 ? " NOTE" : " NOTES") + (ageM > 0 ? " \u00b7 " + ageM + "M AGO" : " \u00b7 NOW"), cx, cy + 12, 11, mono, TEXT, Paint.Align.CENTER, false);
            } else {
                String who = People.msgSender(nj);
                String head = appNm + (who != null ? " \u00b7 " + who : "");
                text(c, fit(head.toUpperCase(Locale.ROOT), 10, mono, 2 * (R - 30)), cx, cy - (small ? 22 : 34), 10, mono, Metro.ACCENT, Paint.Align.CENTER, true);
                String body = (nj < Link.nTitle.length && who == null ? Link.nTitle[nj] + ": " : "") + (nj < Link.nText.length ? Link.nText[nj] : "");
                ArrayList<String> L = wrap(body, small ? 11 : 13, light, small ? 2 * (R - 30) : 170, small ? 3 : 4);
                for (int i = 0; i < L.size(); i++) text(c, L.get(i), cx, cy - (small ? 6 : 12) + i * (small ? 13 : 17), small ? 11 : 13, light, TEXT, Paint.Align.CENTER, false);
            }
        } else if ("ring".equals(pk)) {                           // the ring tapped: the day's reading
            long free = 0, end = a + 22 * 3600000L; int left = 0;
            java.util.ArrayList<HomeData.Item> timed = new java.util.ArrayList<HomeData.Item>();
            for (HomeData.Item it : all) if (it.kind == HomeData.EVENT && !it.allDay) { timed.add(it); if (it.at > now) left++; }
            if (now < end) for (long[] g : DayPlan.gaps(timed, now, end)) free += g[1] - g[0];
            text(c, "TODAY", cx, cy - (small ? 16 : 22), small ? 9 : 10, mono, Metro.ACCENT, Paint.Align.CENTER, true);
            text(c, Ops.dur(free) + " free", cx, cy + 4, small ? 15 : 19, light, TEXT, Paint.Align.CENTER, false);
            String cellInfo = "cell " + d.battery + "%";
            if (d.charging) {
                StringBuilder cb = new StringBuilder();
                if (!Float.isNaN(d.pwrW) && Math.abs(d.pwrW) >= 0.2f) cb.append(String.format(Locale.US, "%.1fW", Math.abs(d.pwrW)));
                if (d.fullInMs > 0) { if (cb.length() > 0) cb.append(" \u00b7 "); cb.append("FULL ").append(hm(d, now + d.fullInMs)); }
                if (cb.length() > 0) cellInfo = cb.toString();
            }
            text(c, left + (left == 1 ? " event" : " events") + " left \u00b7 " + cellInfo, cx, cy + (small ? 20 : 26), small ? 9 : 10, mono, SUB, Paint.Align.CENTER, false);
        } else if (next != null) {
            boolean ringClock = ctx != null && Prefs.bool(ctx, "lkHideClock", true);
            final HomeData.Item mg = MeetingGuard.imminent(all, now);
            ArrayList<HomeData.Item> up = new ArrayList<HomeData.Item>();
            for (HomeData.Item it : all) if (it.kind == HomeData.EVENT && !it.allDay && it.end > now && up.size() < 3) up.add(it);
            HomeData.Item shown = mg != null ? mg : up.isEmpty() ? next : up.get(Math.abs(lockHeroIdx) % up.size());
            long in = shown.at - now;
            String tag = mg != null ? "JOIN + QUIET" : (in <= 0 ? "ON NOW" : "IN " + Ops.dur(in).toUpperCase(Locale.ROOT));
            if (mg == null && up.size() > 1) tag += " \u00b7 " + ((Math.abs(lockHeroIdx) % up.size()) + 1) + "/" + up.size();
            boolean lkPriv = ctx != null && Prefs.bool(ctx, "lkPrivate", false);
            String shownTitle = lkPriv ? "BUSY" : shown.title;
            if (ringClock) {
                String preAlm = LockHome.preAlarmTag(d != null ? d.alarmAt : 0, now);
                text(c, hm(d, now), cx, cy - 6, 30, light, TEXT, Paint.Align.CENTER, false);
                text(c, !preAlm.isEmpty() ? preAlm : tag, cx, cy + 12, 10, mono, !preAlm.isEmpty() ? HomeData.ORANGE : mg != null ? GREEN : shown.due ? RED : vHue, Paint.Align.CENTER, true);
                text(c, fit(shownTitle, 11, mono, 2 * (R - 28)), cx, cy + 26, 11, mono, SUB, Paint.Align.CENTER, false);
            } else {
                float fs = small ? 13 : 17;
                text(c, tag, cx, cy - (small ? 16 : 22), small ? 9 : 10, mono, mg != null ? GREEN : shown.due ? RED : Metro.ACCENT, Paint.Align.CENTER, true);
                ArrayList<String> L = wrap(shownTitle, fs, light, small ? 2 * (R - 34) : 150, 2);
                float dq = wakeQ(150, 500);
                for (int i = 0; i < L.size(); i++) text(c, Motion.decode(L.get(i), dq), cx, cy + 2 + i * ls, fs, light, TEXT, Paint.Align.CENTER, false);
                String subLine = hm(d, shown.at);
                if (d.charging && !Float.isNaN(d.pwrW) && Math.abs(d.pwrW) >= 0.2f) subLine += String.format(Locale.US, " \u00b7 %.1fW", Math.abs(d.pwrW));
                text(c, subLine, cx, cy + 4 + L.size() * ls, small ? 9 : 10, mono, SUB, Paint.Align.CENTER, false);
            }
        } else {
            boolean ringClock = ctx != null && Prefs.bool(ctx, "lkHideClock", true);
            String idle = building ? "reading\u2026" : "nothing ahead";
            if (!building && d.charging) {
                StringBuilder cb = new StringBuilder();
                if (!Float.isNaN(d.pwrW) && Math.abs(d.pwrW) >= 0.2f) cb.append(String.format(Locale.US, "%.1f W", Math.abs(d.pwrW)));
                if (d.fullInMs > 0) { if (cb.length() > 0) cb.append(" \u00b7 "); cb.append("FULL ").append(hm(d, now + d.fullInMs)); }
                if (cb.length() > 0) idle = cb.toString();
            }
            if (ringClock) {
                String preAlm = LockHome.preAlarmTag(d != null ? d.alarmAt : 0, now);
                text(c, hm(d, now), cx, cy + 2, 32, light, TEXT, Paint.Align.CENTER, false);
                text(c, !preAlm.isEmpty() ? preAlm : idle, cx, cy + 22, 10, mono, !preAlm.isEmpty() ? HomeData.ORANGE : d.charging ? Metro.ACCENT : DIM, Paint.Align.CENTER, false);
            } else {
                text(c, idle, cx, cy + 4, 13, mono, d.charging ? Metro.ACCENT : DIM, Paint.Align.CENTER, false);
            }
        }
        float cr = R - 26;                                        // the centre cycles the next 3 events without unlocking (or extends active Kitchen timer +5M / opens stage / joins imminent meeting)
        final HomeData.Item mgTap = MeetingGuard.imminent(all, now);
        java.util.ArrayList<String[]> kTimers = ctx != null && sg != null && sg.kind == Stage.TIMER ? Kitchen.timers(ctx) : null;
        if (kTimers != null && !kTimers.isEmpty()) {
            final int ktId = Integer.parseInt(kTimers.get(0)[0]);
            text(c, "TAP +5M", cx, cy + 36, 10, mono, HomeData.GREEN, Paint.Align.CENTER, true);
            rs.add(new RectF(u(cx - cr), u(cy - cr), u(cx + cr), u(cy + cr)));
            op.add(new Runnable() { public void run() { Kitchen.extend(ctx, ktId, 5); Stage.cachedAt = 0; MetroLock.kickNow(); } });
            ks.add(H_NOW); ky.add("kt5");
        } else if (sg != null && sg.open != null) { rs.add(new RectF(u(cx - cr), u(cy - cr), u(cx + cr), u(cy + cr))); op.add(sg.open); ks.add(H_OPEN); ky.add(""); }
        else if (mgTap != null) { rs.add(new RectF(u(cx - cr), u(cy - cr), u(cx + cr), u(cy + cr))); op.add(new Runnable() { public void run() { MeetingGuard.joinAndQuiet(ctx, mgTap); } }); ks.add(H_OPEN); ky.add(""); }
        else if (next != null) { rs.add(new RectF(u(cx - cr), u(cy - cr), u(cx + cr), u(cy + cr))); op.add(new Runnable() { public void run() { lockHeroIdx = (lockHeroIdx + 1) % 3; } }); ks.add(H_NOW); ky.add("hero"); }
        if (!bare) LockHome.drawSideBoxes(this, c, d, x, wd, cy, R, now, rs, op, ks, ky);
        if (!bare) LockHome.drawCornerChips(this, c, d, x, wd, cy, R, all, now, rs, op, ks, ky);
        float fpSafe = (c.getHeight() * LOCK_BOTTOM) / Math.max(0.01f, u(1f)) - 14f;
        float bot = cy + R + (sg != null ? (sg.kind == Stage.MUSIC ? 44 : 32) : 34);
        String eta = d != null ? LockHome.chargeEta(d.battery, d.charging, d.pwrW, d.fullInMs, now) : "";
        if (!bare && !eta.isEmpty() && bot + 14 <= fpSafe) {
            text(c, eta, cx, bot + 10, 10, mono, vHue, Paint.Align.CENTER, true);
            bot += 16;
        }
        bot = Math.min(bot, fpSafe);
        rs.add(new RectF(u(cx - R - 20), u(cy - R - 20), u(cx + R + 20), u(cy + R + 20))); op.add(null); ks.add(H_PEEK); ky.add("ring");
        setHome(rs, op, ks, ky);
        schedule(60000 - now % 60000);
        return bot;   // room for bottom corner chips, player keys, or charge ETA
    }

    /** The one layout: a smaller dial (the day, its events, the hand and the next thing) over the terminal's rows, which
     *  carry the notifications, the chats and the rest, then the ask> prompt. Both keep their taps. Returns its bottom. */
    float one(Canvas c, HudRenderer.Data d, float x, float wd, float top, long now) {
        if (ctx == null) return top;
        if (LockClean.on(ctx)) return LockClean.draw(this, c, d, x, wd, top, now);
        float rad = Prefs.bool(ctx, "lkHideClock", true) ? 94 : 84;
        float y = dial(c, d, x, wd, top, now, rad, "ONE");
        RectF[] r0 = homeR; Runnable[] o0 = homeOpen; int[] k0 = homeKind; String[] s0 = homeKeys;
        float bottom = terminal(c, d, x, wd, y, Math.max(110, h / k * LOCK_BOTTOM - y), false);   // the rows stop well above the fingerprint sensor
        int n0 = r0.length, n1 = homeR.length;                   // the dial's tap areas, then the terminal's
        RectF[] rs = new RectF[n0 + n1]; Runnable[] op = new Runnable[n0 + n1]; int[] ks = new int[n0 + n1]; String[] ky = new String[n0 + n1];
        System.arraycopy(r0, 0, rs, 0, n0); System.arraycopy(homeR, 0, rs, n0, n1);
        System.arraycopy(o0, 0, op, 0, n0); System.arraycopy(homeOpen, 0, op, n0, n1);
        System.arraycopy(k0, 0, ks, 0, n0); System.arraycopy(homeKind, 0, ks, n0, n1);
        System.arraycopy(s0, 0, ky, 0, n0); System.arraycopy(homeKeys, 0, ky, n0, n1);
        homeR = rs; homeOpen = op; homeKind = ks; homeKeys = ky;
        return bottom;
    }

    /** a transport glyph centred on (x, y) in design units, g its half height: 0 previous, 1 play or pause, 2 next */
    void keyGlyph(Canvas c, int kind, float x, float y, float g, boolean playing, int col) {
        p.setStyle(Paint.Style.FILL); p.setColor(col);
        Path t = new Path();
        if (kind == 1 && playing) { c.drawRect(u(x - g * 0.8f), u(y - g), u(x - g * 0.25f), u(y + g), p); c.drawRect(u(x + g * 0.25f), u(y - g), u(x + g * 0.8f), u(y + g), p); return; }
        if (kind == 1) { t.moveTo(u(x - g * 0.6f), u(y - g)); t.lineTo(u(x + g), u(y)); t.lineTo(u(x - g * 0.6f), u(y + g)); t.close(); c.drawPath(t, p); return; }
        float dir = kind == 2 ? 1 : -1;
        t.moveTo(u(x - dir * g * 0.7f), u(y - g)); t.lineTo(u(x + dir * g * 0.45f), u(y)); t.lineTo(u(x - dir * g * 0.7f), u(y + g)); t.close(); c.drawPath(t, p);
        float bx = x + dir * g * 0.55f;
        c.drawRect(u(Math.min(bx, bx + dir * g * 0.3f)), u(y - g), u(Math.max(bx, bx + dir * g * 0.3f)), u(y + g), p);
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
