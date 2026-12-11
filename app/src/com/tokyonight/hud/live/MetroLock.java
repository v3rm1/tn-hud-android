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
        if (d.alertLeft > 0) return new Object[]{"MOTION", "picked up after lying still", (clock / 300) % 2 == 0 ? RED : YELLOW};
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
    void schedule(long ms) { next = Math.min(next, Math.max(16, ms)); }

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


    /** charging: the battery as cyberware cells refilling, and the time to full */
    void recharge(Canvas c, HudRenderer.Data d, float x, float wd, float y) {
        int cells = 12, lit = Math.round(d.battery / 100f * cells);
        float gap = 3, cw = (wd * 0.55f - gap * (cells - 1)) / cells;
        long t = android.os.SystemClock.uptimeMillis();
        int pulse = (int) ((t / 220) % cells);                    // the next cell to fill flickers softly
        for (int i = 0; i < cells; i++) {
            p.setStyle(Paint.Style.FILL);
            p.setColor(i < lit ? Metro.ACCENT : i == lit && pulse % 2 == 0 ? alpha(Metro.ACCENT, 0.35f) : LINE);
            c.drawRect(u(x + i * (cw + gap)), u(y - 9), u(x + i * (cw + gap) + cw), u(y), p);
        }
        String full = d.fullInMs > 0 ? String.format(Locale.US, " \u00b7 FULL %d:%02d", d.fullInMs / 3600000, (d.fullInMs / 60000) % 60) : "";
        text(c, "RECHARGE " + d.battery + "%" + full, x + wd * 0.55f + 10, y, 10, mono, Metro.ACCENT, Paint.Align.LEFT, true);
        schedule(440);
    }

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

    void lowCells(Canvas c, HudRenderer.Data d, float x, float wd, float y) {
        int cells = 12, lit = Math.max(1, Math.round(d.battery / 100f * cells));
        boolean on = (android.os.SystemClock.uptimeMillis() / 600) % 2 == 0;
        float gap = 3, cw = (wd * 0.55f - gap * (cells - 1)) / cells;
        for (int i = 0; i < cells; i++) {
            p.setStyle(Paint.Style.FILL);
            p.setColor(i < lit ? (on ? RED : alpha(RED, 0.35f)) : LINE);
            c.drawRect(u(x + i * (cw + gap)), u(y - 9), u(x + i * (cw + gap) + cw), u(y), p);
        }
        text(c, "LOW CELLS " + d.battery + "%", x + wd * 0.55f + 10, y, 10, mono, on ? RED : alpha(RED, 0.6f), Paint.Align.LEFT, true);
        schedule(300);
    }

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
        text(c, "TAP TO CLOSE", x + wd - 16, top + hgt - 22, 9, mono, DIM, Paint.Align.RIGHT, true);
    }

    static volatile int situ;                                     // the situational mode last drawn (Situ)

    // ---- full-screen situations: the next turn, the transport bands, the ambient clock
    static volatile RectF focusR;                                 // the touch area of a full-screen situation
    static volatile float bandTop, bandH;                         // LISTENING: the three bands, screen px
    static volatile RectF keysR;                                  // MOVING: the row of three media keys
    static final int PAPER = 0xFFB8B2A6;                          // ambient: warm paper grey

    void clearAreas() {
        statusR = null; lowR = null; deckR = null; barR = null;
        noteR = null; noteShown = -1; noteList = new java.util.ArrayList<Integer>();
    }

    String clockText(HudRenderer.Data d, long now) {
        Calendar cal = Calendar.getInstance(); cal.setTimeInMillis(now);
        return d.h24 ? (Metro.d2(cal.get(Calendar.HOUR_OF_DAY)) + ":" + Metro.d2(cal.get(Calendar.MINUTE)))
                : (String.valueOf((cal.get(Calendar.HOUR) + 11) % 12 + 1) + ":" + Metro.d2(cal.get(Calendar.MINUTE)));
    }

    void focus(Canvas c, HudRenderer.Data d, int sm, long now) {
        clearAreas();
        float x = 16, wd = 358, H = h / k;
        if (sm == Situ.NAVIGATING) {
            int ni = Situ.nav();
            String title = ni >= 0 ? Link.lockTitle(ctx, ni) : "", body = ni >= 0 && ni < Link.nText.length && Link.lockText(ctx, ni) != null ? Link.lockText(ctx, ni) : "";
            String all = title + " " + body, dist = Situ.distance(all);
            String step = dist.isEmpty() ? title : title.contains(dist) ? body : title;
            if (step.isEmpty()) step = body;
            text(c, clockText(d, now), x, 96, 28, light, SUB, Paint.Align.LEFT, false);
            text(c, "NAVIGATING \u00B7 " + (ni >= 0 ? label(Link.nPkg[ni]).toUpperCase(Locale.getDefault()) : ""), x + wd, 96, 10, mono, Metro.ACCENT, Paint.Align.RIGHT, true);
            arrow(c, Situ.turn(all), 195, 290, 170, Metro.ACCENT);
            if (!dist.isEmpty()) text(c, dist, 195, 470, 76, light, TEXT, Paint.Align.CENTER, false);
            ArrayList<String> L = wrap(step, 26, light, wd, 3);
            for (int i = 0; i < L.size(); i++) text(c, L.get(i), 195, 520 + i * 32, 26, light, SUB, Paint.Align.CENTER, false);
            text(c, "TAP THE ARROW TO OPEN \u00B7 SWIPE UP TO UNLOCK", 195, Math.min(H * 0.80f, 640), 9, mono, DIM, Paint.Align.CENTER, true);
            noteShown = ni; noteR = new RectF(u(x + 70), u(200), u(x + wd - 70), u(400));   // the arrow only
            focusR = noteR; areaR = noteR;
            schedule(1000);
            return;
        }
        if (sm == Situ.LISTENING) {
            String dev = "";
            for (Devices.D dv : Devices.connected()) if (Devices.ears(dv)) { dev = Devices.shortName(dv.name).toUpperCase(Locale.getDefault()) + (dv.battery >= 0 ? " " + dv.battery + " %" : ""); break; }
            text(c, clockText(d, now), x, 96, 28, light, SUB, Paint.Align.LEFT, false);
            text(c, ("LISTENING" + (dev.isEmpty() ? "" : " \u00B7 " + dev)), x + wd, 96, 10, mono, Metro.ACCENT, Paint.Align.RIGHT, true);
            text(c, fit(Link.mTitle == null ? "" : Link.mTitle, 24, light, wd), x, 140, 24, light, TEXT, Paint.Align.LEFT, false);
            text(c, fit(Link.mArtist == null ? "" : Link.mArtist, 14, regular, wd), x, 162, 14, regular, DIM, Paint.Align.LEFT, false);
            float top = 214, bottom = Math.min(H * 0.66f, 560), bh = (bottom - top) / 3;   // three bands in the middle; the bottom stays free for unlocking
            String[] lab = {"PREVIOUS", Link.mState == 3 ? "PAUSE" : "PLAY", "NEXT"};
            for (int i = 0; i < 3; i++) {
                float by = top + i * bh;
                Metro.ncShape(path, u(x), u(by + 4), u(x + wd), u(by + bh - 4), u(18), u(6), u(40));
                p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(Math.max(1, u(1.2f))); p.setColor(i == 1 ? Metro.ACCENT : LINE); c.drawPath(path, p); p.setStyle(Paint.Style.FILL);
                bigGlyph(c, i, 195, by + bh / 2 - 6, 62, Link.mState == 3, i == 1 ? Metro.ACCENT : TEXT);
                text(c, lab[i], 195, by + bh - 16, 10, mono, i == 1 ? Metro.ACCENT : DIM, Paint.Align.CENTER, true);
            }
            if (Link.mDur > 0) {                                  // the track's position along the middle band's top edge
                long pos = Link.mPos + (Link.mState == 3 && Link.mPosAt > 0 ? (long) ((android.os.SystemClock.elapsedRealtime() - Link.mPosAt) * Link.mSpeed) : 0);
                float f = Math.max(0, Math.min(1, pos / (float) Link.mDur));
                p.setColor(Metro.ACCENT); c.drawRect(u(x + 40), u(top + bh + 3), u(x + 40 + (wd - 80) * f), u(top + bh + 5), p);
            }
            text(c, "SWIPE UP TO UNLOCK", 195, bottom + 26, 9, mono, DIM, Paint.Align.CENTER, true);
            bandTop = u(top); bandH = u(bh);
            focusR = new RectF(u(x), u(top), u(x + wd), u(bottom)); areaR = focusR;
            schedule(Link.mState == 3 ? 1000 : 2000);
            return;
        }
        if (sm == Situ.TIMER) {                                   // one huge countdown
            long end = Situ.timerEnd(), left = Math.max(0, end - System.currentTimeMillis());
            long sec = (left + 999) / 1000;
            String big = sec >= 3600 ? (String.valueOf(sec / 3600) + ":" + Metro.d2((sec / 60) % 60) + ":" + Metro.d2(sec % 60)) : (Metro.d2(sec / 60) + ":" + Metro.d2(sec % 60));
            text(c, clockText(d, now), x, 96, 28, light, SUB, Paint.Align.LEFT, false);
            text(c, "TIMER", x + wd, 96, 10, mono, Metro.ACCENT, Paint.Align.RIGHT, true);
            float z = sec >= 3600 ? 96 : 140;
            text(c, big, 195, 330, z, light, sec <= 10 ? RED : TEXT, Paint.Align.CENTER, false);
            text(c, "RINGS AT " + hm(d, end), 195, 410, 12, mono, DIM, Paint.Align.CENTER, true);
            if (Situ.timerNote >= 0) {
                noteShown = Situ.timerNote; noteR = new RectF(u(x), u(200), u(x + wd), u(430));
                text(c, "TAP TO OPEN THE CLOCK", 195, 450, 9, mono, DIM, Paint.Align.CENTER, true);
                focusR = noteR; areaR = noteR;
            } else { focusR = null; areaR = new RectF(u(x), u(470), u(x + wd), u(480)); }
            schedule(1000 - System.currentTimeMillis() % 1000);
            return;
        }
        if (sm == Situ.TRANSIT) {                                 // a departure board for the stop you are at
            text(c, clockText(d, now), x, 96, 28, light, SUB, Paint.Align.LEFT, false);
            text(c, "DEPARTURES \u00B7 " + Math.round(Transit.stopM) + " M AWAY", x + wd, 96, 10, mono, Metro.ACCENT, Paint.Align.RIGHT, true);
            text(c, fit(Transit.stop == null ? "" : Transit.stop.toLowerCase(Locale.getDefault()), 36, light, wd), x, 150, 36, light, TEXT, Paint.Align.LEFT, false);
            float y = 196;
            java.util.ArrayList<Transit.Dep> L = Transit.deps;
            for (int i = 0; i < Math.min(5, L.size()); i++) {
                Transit.Dep dp = L.get(i);
                boolean first = i == 0;
                float rh = first ? 86 : 58;
                Metro.ncShape(path, u(x), u(y), u(x + 64), u(y + rh - 10), u(8), u(3), u(14));
                p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(Math.max(1, u(1.2f))); p.setColor(first ? Metro.ACCENT : LINE); c.drawPath(path, p); p.setStyle(Paint.Style.FILL);
                text(c, fit(dp.line, first ? 28 : 20, semi, 56), x + 32, y + (rh - 10) / 2 + (first ? 10 : 7), first ? 28 : 20, semi, first ? Metro.ACCENT : TEXT, Paint.Align.CENTER, false);
                text(c, fit(dp.dest, first ? 20 : 16, light, wd - 64 - 110), x + 76, y + (first ? 30 : 22), first ? 20 : 16, light, TEXT, Paint.Align.LEFT, false);
                text(c, dp.mode + (dp.live ? " \u00B7 LIVE" : " \u00B7 PLANNED"), x + 76, y + (first ? 50 : 38), 9, mono, dp.live ? GREEN : DIM, Paint.Align.LEFT, true);
                text(c, Transit.until(dp.at, d.h24), x + wd, y + (first ? 44 : 30), first ? 40 : 22, light, first ? Metro.ACCENT : SUB, Paint.Align.RIGHT, false);
                y += rh;
            }
            text(c, "ENTUR \u00B7 REAL TIME", x, y + 14, 9, mono, DIM, Paint.Align.LEFT, false);
            focusR = null; areaR = new RectF(u(x), u(y + 20), u(x + wd), u(y + 30));
            schedule(15000);
            return;
        }
        if (sm == Situ.MOVING) {                                  // walking briskly or running: the session, then media keys
            int cad = Situ.cadence();
            boolean run = cad >= 140;
            long dur = Situ.moveSince > 0 ? android.os.SystemClock.elapsedRealtime() - Situ.moveSince : 0;
            int st0 = (int) Math.max(0, Situ.lastCount - Situ.moveSteps0);
            float stride = run ? 1.05f : 0.75f;                   // metres per step, a fair guess
            text(c, clockText(d, now), x, 96, 28, light, SUB, Paint.Align.LEFT, false);
            text(c, run ? "RUNNING" : "WALKING", x + wd, 96, 10, mono, Metro.ACCENT, Paint.Align.RIGHT, true);
            long ds = dur / 1000;
            text(c, (String.valueOf(ds / 60) + ":" + Metro.d2(ds % 60)), x - 4, 230, 110, light, TEXT, Paint.Align.LEFT, false);
            float cw = (wd - 16) / 3;
            String[][] stats = {{String.valueOf(st0), "STEPS"}, {String.valueOf(cad), "PER MIN"}, {String.format(Locale.US, "%.2f", st0 * stride / 1000f), "KM (EST.)"}};
            for (int i = 0; i < 3; i++) {
                float sx = x + i * (cw + 8);
                text(c, stats[i][0], sx, 290, 32, light, i == 1 ? Metro.ACCENT : TEXT, Paint.Align.LEFT, false);
                text(c, stats[i][1], sx, 308, 9, mono, DIM, Paint.Align.LEFT, true);
            }
            if (d.steps >= 0) text(c, "TODAY " + d.steps + " STEPS", x, 338, 10, mono, DIM, Paint.Align.LEFT, false);
            keysR = null;
            if (Link.mediaActive()) {
                text(c, fit(Link.mTitle, 18, light, wd), x, 384, 18, light, SUB, Paint.Align.LEFT, false);
                float kw = (wd - 16) / 3, ky = 400, kh = 96;
                for (int i = 0; i < 3; i++) {
                    float kx = x + i * (kw + 8);
                    Metro.ncShape(path, u(kx), u(ky), u(kx + kw), u(ky + kh), u(12), u(4), u(24));
                    p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(Math.max(1, u(1.2f))); p.setColor(i == 1 ? Metro.ACCENT : LINE); c.drawPath(path, p); p.setStyle(Paint.Style.FILL);
                    bigGlyph(c, i, kx + kw / 2, ky + kh / 2, 46, Link.mState == 3, i == 1 ? Metro.ACCENT : TEXT);
                }
                keysR = new RectF(u(x), u(ky), u(x + wd), u(ky + kh));
                focusR = keysR; areaR = keysR;
            } else { focusR = null; areaR = new RectF(u(x), u(400), u(x + wd), u(410)); }
            schedule(1000);
            return;
        }
        // AMBIENT: a quiet clock and the one notification that matters
        int col = alpha(PAPER, 0.85f);
        String t = clockText(d, now);
        text(c, t, x - 4, 250, 120 * Metro.clockK(prefs), light, col, Paint.Align.LEFT, false);
        Calendar cal = Calendar.getInstance(); cal.setTimeInMillis(now);
        String date = datef("EEEE d MMMM").format(cal.getTime()).toLowerCase(Locale.getDefault());
        text(c, date, x, 286, 22, light, alpha(PAPER, 0.55f), Paint.Align.LEFT, false);
        if (d.charging) text(c, "charging \u00B7 " + d.battery + " %", x, 312, 12, mono, alpha(PAPER, 0.45f), Paint.Align.LEFT, false);
        int best = -1; long bw = 0, nowMs = System.currentTimeMillis();
        for (int i = 0; i < Link.nKey.length; i++) {
            boolean matters = (i < Link.nReply.length && Link.nReply[i]) || (i < Link.nImp.length && Link.nImp[i] >= 4);
            long w0 = i < Link.nWhen.length ? Link.nWhen[i] : 0;
            if (matters && nowMs - w0 < 12 * 3600000L && w0 > bw) { bw = w0; best = i; }
        }
        if (best >= 0) {
            float ny = 380;
            String app = (best < Link.nApp.length && !Link.nApp[best].isEmpty() ? Link.nApp[best] : label(Link.nPkg[best])).toUpperCase(Locale.getDefault());
            p.setStyle(Paint.Style.FILL); p.setColor(alpha(PAPER, 0.35f)); c.drawRect(u(x), u(ny - 14), u(x + 2), u(ny + 76), p);
            text(c, app + " \u00B7 " + hmMs(bw), x + 12, ny, 10, mono, alpha(PAPER, 0.6f), Paint.Align.LEFT, true);
            text(c, fit(best < Link.nTitle.length ? Link.lockTitle(ctx, best) : "", 22, light, wd - 12), x + 12, ny + 28, 22, light, col, Paint.Align.LEFT, false);
            ArrayList<String> L = wrap(best < Link.nText.length && Link.lockText(ctx, best) != null ? Link.lockText(ctx, best) : "", 16, light, wd - 12, 2);
            for (int i = 0; i < L.size(); i++) text(c, L.get(i), x + 12, ny + 52 + i * 20, 16, light, alpha(PAPER, 0.6f), Paint.Align.LEFT, false);
            noteShown = best; noteR = new RectF(u(x), u(ny - 20), u(x + wd), u(ny + 96));
            java.util.ArrayList<Integer> nl = new java.util.ArrayList<Integer>(); nl.add(best); noteList = nl;
            focusR = noteR; areaR = noteR;
        } else { focusR = null; areaR = new RectF(u(x), u(330), u(x + wd), u(340)); }
        schedule(60000 - now % 60000);
    }

    /** a media glyph, large: 0 previous, 1 play / pause, 2 next */
    void bigGlyph(Canvas c, int kind, float cx, float cy, float s, boolean playing, int col) {
        p.setStyle(Paint.Style.FILL); p.setColor(col);
        float g = s * 0.5f;
        Path t = new Path();
        if (kind == 1 && playing) { c.drawRect(u(cx - g * 0.8f), u(cy - g), u(cx - g * 0.25f), u(cy + g), p); c.drawRect(u(cx + g * 0.25f), u(cy - g), u(cx + g * 0.8f), u(cy + g), p); return; }
        if (kind == 1) { t.moveTo(u(cx - g * 0.7f), u(cy - g)); t.lineTo(u(cx + g), u(cy)); t.lineTo(u(cx - g * 0.7f), u(cy + g)); t.close(); c.drawPath(t, p); return; }
        float dir = kind == 2 ? 1 : -1;
        t.moveTo(u(cx - dir * g * 0.8f), u(cy - g)); t.lineTo(u(cx + dir * g * 0.4f), u(cy)); t.lineTo(u(cx - dir * g * 0.8f), u(cy + g)); t.close(); c.drawPath(t, p);
        float bx = cx + dir * g * 0.5f;
        c.drawRect(u(Math.min(bx, bx + dir * g * 0.22f)), u(cy - g), u(Math.max(bx, bx + dir * g * 0.22f)), u(cy + g), p);
    }

    /** the next turn as a thick arrow centred on (cx, cy), s units across (Situ.arrow, in px) */
    void arrow(Canvas c, int kind, float cx, float cy, float s, int col) { Situ.arrow(c, p, kind, u(cx), u(cy), u(s), col); }

    /** carry check, then the devices with the phone and their batteries, then the ones last seen elsewhere */
    void devices(Canvas c, float x, float wd, float y) {
        java.util.ArrayList<Devices.D> miss = Devices.missingNow();
        for (Devices.D dv : miss) {
            String away = Devices.away(dv);
            text(c, fit("NOT WITH YOU \u00B7 " + dv.name.toUpperCase(Locale.getDefault()) + " \u00B7 SEEN " + Devices.ago(dv.lastSeen).toUpperCase(Locale.ROOT) + (away.isEmpty() ? "" : " \u00B7 " + away.toUpperCase(Locale.ROOT)), 10, mono, wd),
                    x, y, 10, mono, RED, Paint.Align.LEFT, true);
            y += 16;
        }
        java.util.ArrayList<Devices.D> con = Devices.connected();
        if (!con.isEmpty()) {                                     // a row of chips: name and a battery gauge
            float cx = x, cw = Math.min(118, (wd - 8 * (con.size() - 1)) / Math.max(1, Math.min(3, con.size())));
            for (int i = 0; i < Math.min(3, con.size()); i++) {
                Devices.D dv = con.get(i);
                int col = dv.battery >= 0 && dv.battery <= 15 ? RED : dv.battery >= 0 && dv.battery <= 30 ? YELLOW : TEXT;
                Metro.ncShape(path, u(cx), u(y - 12), u(cx + cw), u(y + 12), u(6), u(3), u(10));
                p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(Math.max(1, u(1))); p.setColor(LINE); c.drawPath(path, p);
                p.setStyle(Paint.Style.FILL);
                text(c, fit(Devices.shortName(dv.name).toUpperCase(Locale.getDefault()), 9, mono, cw - 46), cx + 6, y + 3, 9, mono, SUB, Paint.Align.LEFT, false);
                if (dv.battery >= 0) {
                    float gx = cx + cw - 38, gw = 18;
                    p.setColor(LINE); c.drawRect(u(gx), u(y - 3), u(gx + gw), u(y + 3), p);
                    p.setColor(col); c.drawRect(u(gx), u(y - 3), u(gx + gw * dv.battery / 100f), u(y + 3), p);
                    text(c, dv.battery + "", cx + cw - 6, y + 3, 9, mono, col, Paint.Align.RIGHT, false);
                }
                cx += cw + 8;
            }
            y += 30;
        }
        int shown = 0;                                            // usual companions that aren't here: where they were last
        for (Devices.D dv : Devices.list()) {
            if (dv.connected || miss.contains(dv) || !dv.usual() || dv.kind == Devices.K_CAR || shown >= 2) continue;
            String away = Devices.away(dv);
            text(c, fit(dv.name.toLowerCase(Locale.getDefault()) + " \u00B7 " + Devices.ago(dv.lastSeen) + (away.isEmpty() ? "" : " \u00B7 " + away), 10, mono, wd), x, y, 10, mono, DIM, Paint.Align.LEFT, false);
            y += 15; shown++;
        }
    }

    // ---- the lower deck (ShadeService's second touch layer): status line and media deck, all in screen px
    static volatile RectF lowR, deckR, barR;
    static final RectF[] deckBtnR = new RectF[3];
    float lyricH;

    /** the line being sung, typing itself out, and the next one dimmed; the height used */
    float lyrics(Canvas c, float x, float tw, float y) {
        boolean playing = Link.mState == 3;
        Lyrics.Lrc ly = Lyrics.now(ctx);
        if (ly == null) { if (playing && Lyrics.busy != null) schedule(1000); return 0; }
        long pos = Link.mPos + (playing && Link.mPosAt > 0 ? (long) ((android.os.SystemClock.elapsedRealtime() - Link.mPosAt) * Link.mSpeed) : 0);
        int i = Lyrics.index(ly, pos);
        String cur = i >= 0 ? ly.line[i] : "", nxt = i + 1 < ly.line.length ? ly.line[i + 1] : "";
        if (cur.isEmpty()) cur = "\u266A";                             // before the first line, and the breaks between verses
        long since = pos - (i >= 0 ? ly.at[i] : 0);
        int n = Metro.calm || !playing ? cur.length() : (int) Math.max(1, Math.min(cur.length(), since / 28 + 1));   // typed in, 28 ms a letter
        text(c, fit(cur.substring(0, n), 13, regular, tw), x, y, 13, regular, TEXT, Paint.Align.LEFT, false);
        if (!nxt.isEmpty()) text(c, fit(nxt, 11, regular, tw), x, y + 16, 11, regular, DIM, Paint.Align.LEFT, false);
        if (playing) schedule(n < cur.length() ? 40 : i + 1 < ly.at.length ? Math.max(40, Math.min(1000, (long) ((ly.at[i + 1] - pos) / Math.max(0.1f, Link.mSpeed)))) : 1000);
        return nxt.isEmpty() ? 16 : 32;
    }

    static volatile float scrubF = -1;                            // 0..1 while the track is being scrubbed

    /** a media glyph in a chamfered square: 0 previous, 1 play / pause, 2 next */
    void deckBtn(Canvas c, int kind, float x, float y, float s, boolean playing, int col) {
        Metro.ncShape(path, u(x), u(y), u(x + s), u(y + s), u(6), u(3), u(8));
        p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(Math.max(1, u(1))); p.setColor(LINE); c.drawPath(path, p);
        p.setStyle(Paint.Style.FILL); p.setColor(col);
        float cx = x + s / 2, cy = y + s / 2, g = s * 0.2f;
        Path t = new Path();
        if (kind == 1 && playing) { c.drawRect(u(cx - g), u(cy - g), u(cx - g * 0.35f), u(cy + g), p); c.drawRect(u(cx + g * 0.35f), u(cy - g), u(cx + g), u(cy + g), p); return; }
        if (kind == 1) { t.moveTo(u(cx - g * 0.7f), u(cy - g)); t.lineTo(u(cx + g), u(cy)); t.lineTo(u(cx - g * 0.7f), u(cy + g)); t.close(); c.drawPath(t, p); return; }
        float dir = kind == 2 ? 1 : -1;
        t.moveTo(u(cx - dir * g * 0.7f), u(cy - g)); t.lineTo(u(cx + dir * g * 0.5f), u(cy)); t.lineTo(u(cx - dir * g * 0.7f), u(cy + g)); t.close(); c.drawPath(t, p);
        c.drawRect(u(cx + dir * g * 0.55f - (dir > 0 ? 0 : g * 0.25f)), u(cy - g), u(cx + dir * g * 0.55f + (dir > 0 ? g * 0.25f : 0)), u(cy + g), p);
    }

    public void draw(Canvas c, long clock, HudRenderer.Data d) {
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
        // only what needs the whole screen takes it; the rest leads the status line above your tiles
        if (sm == Situ.NAVIGATING || sm == Situ.TIMER || sm == Situ.TRANSIT) { focus(c, d, sm, now); d.lockFrameMs = next; return; }
        focusR = null; keysR = null;
        // ---- layout, top down: clock and date under the status bar, the detailed status, the four tiles, the newest
        //      notification, then the lower deck (status line, track, charging cells), all well above the fingerprint
        //      sensor and One UI's bottom strip
        float ck = Metro.clockK(prefs) * 0.8f;                    // Settings \u203a Clock size; the lock screen's a size down (more room under it)
        float base = 104 + 80 * ck;                               // clock baseline: the smaller the clock, the higher the rest
        if (depth) {                                              // the day name behind the clock, drifting with the tilt
            String dn = datef("EEEE").format(new java.util.Date(now)).toLowerCase(Locale.getDefault());
            text(c, dn, x - 14 + tx * 18, base - 12 + ty * 12, 150, light, alpha(Metro.ACCENT, 0.07f), Paint.Align.LEFT, false);
        }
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
        boolean statusOn = !homeLay || !filler || sm == Situ.MEETING || sm == Situ.MOVING || sm == Situ.LISTENING || sm == Situ.AMBIENT || sm == Situ.DRIVING;
        int lv = homeLay && ctx != null ? lockViewNow() : -1;
        // beside the clock: the next event and the weather, unless something under it already says them
        boolean sideNext = !(homeLay ? lv == HomeViews.NOW || lv == HomeViews.FOCUS : stl.startsWith("CALENDAR") || sm == Situ.MEETING);
        boolean sideWx = !(homeLay ? lv == HomeViews.WORLD : stl.startsWith("WEATHER"));
        ArrayList<String> L = statusOn ? wrap((String) st[1], 30, light, wd, 2) : new ArrayList<String>();
        float labBase = base + 76;                                // the status label, then its one or two lines
        float tilesTop = statusOn ? labBase + L.size() * 34 + 16 : base + 64;
        float clockY = base - 40;
        int lay = c.saveLayerAlpha(0, 0, w, h, reveal(tilesTop - 60, clockY), Canvas.ALL_SAVE_FLAG);
        // ---- detailed status, above the tiles
        if (statusOn) {
            text(c, fit((String) st[0], 11, mono, wd), x, labBase, 11, mono, (Integer) st[2], Paint.Align.LEFT, true);
            airChip(c, d, x + wd, labBase);
            statusR = new RectF(u(x), u(labBase - 30), u(x + wd), u(tilesTop - 4));
            for (int i = 0; i < L.size(); i++) text(c, L.get(i), x, labBase + 34 + i * 34, 30, light, TEXT, Paint.Align.LEFT, false);
        } else statusR = new RectF(u(x), u(tilesTop - 10), u(x + wd), u(tilesTop + 20));   // the view's name: hold it for the owner card

        c.restoreToCount(lay);
        float deckTop;                                            // where the lower deck starts (its rows at deckTop + 14 and below)
        homeR = new RectF[0]; homeOpen = new Runnable[0]; homeKind = new int[0];
        homeLayout = true;                                        // the one home: a smaller dial over the terminal's rows
        noteR = null; noteShown = -1; noteList = new java.util.ArrayList<Integer>();
        lay = c.saveLayerAlpha(0, 0, w, h, reveal(tilesTop + 40, clockY), Canvas.ALL_SAVE_FLAG);
        data(d);
        float bottom = one(c, d, x, wd, tilesTop, now);
        c.restoreToCount(lay);
        areaR = new RectF(u(x), statusR != null ? statusR.top : u(tilesTop), u(x + wd), u(bottom));
        deckTop = bottom;
        // ---- clock, day and date (top), then the lower deck under the notification: status line, track, cells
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
                String wear = prefs != null && prefs.getBoolean("lkWear", true) && Wear.morning() ? Wear.line(d) : null;   // mornings: what to wear in place of the sky
                String wx = Float.isNaN(d.wxTemp) || !sideWx ? null : String.format(Locale.US, "%.0f\u00b0", d.wxTemp).replace('-', '\u2212') + "  "
                        + (wear != null ? wear : MetroStart.wmo(d.wxCode) + (d.lkRain != null && !d.lkRain.isEmpty() ? " \u00b7 " + d.lkRain.toLowerCase(Locale.getDefault()) : ""));
                if (wx == null && wear != null && !Float.isNaN(d.wxTemp)) wx = wear;   // the weather is shown elsewhere: what to wear still isn't
                String bins = Bins.tonight(ctx);                          // evenings: which bins go out
                if (bins != null) { if (nx == null) nx = bins; else wx = bins; }
                float ly = base - 104 * ck * 0.72f + 14;
                if (nx != null) { text(c, fit(nx, 13, mono, rw), rx, ly, 13, mono, nx == bins ? Metro.ACCENT : TEXT, Paint.Align.LEFT, false); ly += 20; }
                if (wx != null) text(c, fit(wx, 13, mono, rw), rx, ly, 13, mono, wx == bins ? Metro.ACCENT : layers ? Layers.temp(d.wxTemp, SUB) : SUB, Paint.Align.LEFT, false);
            }
        }
        String day = datef("EEEE").format(cal.getTime()).toLowerCase(Locale.getDefault());
        String date = datef("d MMMM").format(cal.getTime()).toLowerCase(Locale.getDefault());
        text(c, day, x, base + 34, 28, light, layers ? Layers.temp(d.wxTemp, TEXT) : TEXT, Paint.Align.LEFT, false);   // the day name: the temperature
        p.setTypeface(light); p.setTextSize(u(28));
        text(c, date, x + p.measureText(day + " ") / k, base + 34, 28, light, layers && ctx != null ? Layers.load(ctx, DIM) : DIM, Paint.Align.LEFT, false);   // the date: today's calendar
        float clockBase = base;
        base = deckTop - 40;                                      // the deck's own rows sit at base + 54 and below
        float yo = 0;                                             // the status line pushes the track and the cells down
        deckR = null; barR = null;
        float lowTop = base + 40;
        base += yo;
        boolean media = Link.mediaActive() && Link.mTitle != null;
        if (media) {                                              // media deck: the track, three keys, and a bar to scrub
            float bs = 26, bx = x + wd - 3 * bs - 2 * 6, tw = bx - x - 8;
            String tr = (Link.mState == 3 ? "playing \u00B7 " : "paused \u00B7 ") + Link.mTitle + (Link.mArtist != null ? " \u00B7 " + Link.mArtist : "");
            text(c, fit(tr, 13, regular, tw), x, base + 62, 13, regular, SUB, Paint.Align.LEFT, false);
            for (int i = 0; i < 3; i++) {
                float bxi = bx + i * (bs + 6);
                deckBtn(c, i, bxi, base + 46, bs, Link.mState == 3, i == 1 ? Metro.ACCENT : TEXT);
                deckBtnR[i] = new RectF(u(bxi - 3), u(base + 42), u(bxi + bs + 3), u(base + 46 + bs + 4));
            }
            if (Link.mDur > 0) {
                long pos = Link.mPos + (Link.mState == 3 && Link.mPosAt > 0 ? (long) ((android.os.SystemClock.elapsedRealtime() - Link.mPosAt) * Link.mSpeed) : 0);
                float f = scrubF >= 0 ? scrubF : Math.max(0, Math.min(1, pos / (float) Link.mDur));
                p.setStyle(Paint.Style.FILL);
                p.setColor(LINE); c.drawRect(u(x), u(base + 70), u(x + tw), u(base + 72), p);
                p.setColor(Metro.ACCENT); c.drawRect(u(x), u(base + 70), u(x + tw * f), u(base + 72), p);
                if (scrubF >= 0) {                                // scrubbing: a head and the time it lands on
                    c.drawRect(u(x + tw * f - 1.5f), u(base + 65), u(x + tw * f + 1.5f), u(base + 77), p);
                    long ms = (long) (scrubF * Link.mDur);
                    text(c, (String.valueOf(ms / 60000) + ":" + Metro.d2((ms / 1000) % 60) + " / " + String.valueOf(Link.mDur / 60000) + ":" + Metro.d2((Link.mDur / 1000) % 60)), x, base + 88, 10, mono, Metro.ACCENT, Paint.Align.LEFT, true);
                    schedule(40);
                }
                barR = new RectF(u(x), u(base + 63), u(x + tw), u(base + 82));
            }
            deckR = new RectF(u(x), u(base + 42), u(x + wd), u(base + 82));
            lyricH = scrubF < 0 && Link.mDur > 0 ? lyrics(c, x, tw, base + 92) : 0;
        }
        float cellsY = base + (media ? 86 + lyricH + (scrubF >= 0 ? 10 : 0) : 62);
        boolean cells = d.charging || (d.battery >= 0 && d.battery <= 15 && (prefs == null || prefs.getBoolean("msHeat", true)));
        if (d.charging) recharge(c, d, x, wd, cellsY);
        else if (cells) lowCells(c, d, x, wd, cellsY);
        float lowBot = cells ? cellsY + 4 : media && lyricH > 0 ? base + 92 + lyricH - 16 + 6 : cellsY - 18;   // under the last lyric line, not over it
        lowR = lowBot > lowTop + 4 ? new RectF(u(x), u(lowTop), u(x + wd), u(lowBot)) : null;
        if (ctx != null && Devices.on(ctx)) devices(c, x, wd, lowBot + 22);
        base = clockBase;
        if (android.os.SystemClock.uptimeMillis() < cardUntil) {     // owner card, over the tiles and notifications
            card(c, x, Math.max(40, tilesTop - 60), wd);
            schedule(cardUntil - android.os.SystemClock.uptimeMillis());
        }
        d.lockFrameMs = next;
        if (d.alertLeft > 0 && (clock / 300) % 2 == 0) {
            p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(u(3)); p.setColor(RED);
            c.drawRect(u(2), u(2), w - u(2), h - u(2), p);
            p.setStyle(Paint.Style.FILL);
        }
    }

    // ---- the lock's layout: the one home's dial and rows, drawn here
    static final int H_OPEN = 0, H_PEEK = 1;                      // what a line does when tapped: open (after the unlock), or show its detail here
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
        peekRow = null;
        dataAt = 0;                                               // read again for that view
        kickNow();
    }

    // ---- the data, built off the wallpaper's draw thread (calendar and call log queries, the planner): the frame draws
    //      what was built last and asks for a rebuild at most every 15 s; a finished build redraws the lock
    static volatile java.util.ArrayList<HomeData.Item> itemsC = new java.util.ArrayList<HomeData.Item>();
    static volatile java.util.ArrayList<HomeData.Row> rowsC = new java.util.ArrayList<HomeData.Row>();
    static volatile int dataView = -1;
    static volatile long dataAt;
    static volatile boolean building;
    static android.os.Handler worker;

    void data(HudRenderer.Data d) {
        final int v = lockViewNow();
        long up = android.os.SystemClock.uptimeMillis();
        if (building || (v == dataView && up - dataAt < 15000)) return;
        building = true; dataAt = up;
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

    /** rowsH: the height the rows may take; head: the prompt line on top (the one layout has the dial's head instead) */
    float terminal(Canvas c, HudRenderer.Data d, float x, float wd, float top, float rowsH, boolean head) {
        if (ctx == null) return top;
        java.util.ArrayList<HomeData.Row> all = rowsC;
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
        boolean cells = d.charging || (d.battery >= 0 && d.battery <= 15);
        int ri = 0;
        for (HomeData.Row r : all) {
            if (y + 22 > limit) break;
            lockChg.see(r.key, r.value);
            // the weather is beside the clock, the charge in the cells under this, and the log's newest line is your own unlock
            // and the playing track is in the deck under it
            if (r.key.equals("rain") || r.key.equals("log") || r.key.equals("music") || (cells && r.key.equals("cell"))) continue;
            String dl = delta(was.get(r.key), r.value);
            text(c, fit(r.key.toUpperCase(Locale.ROOT), 10, mono, kw - 6), x, y, 10, mono, r.alert ? RED : DIM, Paint.Align.LEFT, true);
            String right = (dl != null ? dl + (r.right.isEmpty() ? "" : "  ") : "") + r.right;
            p.setTypeface(mono); p.setTextSize(u(10));
            float rw = right.isEmpty() ? 0 : Math.min(p.measureText(right) / k, wd * 0.34f) + 8;
            float wq = wakeQ(120 + ri++ * 45L, 260), cq = lockChg.q(r.key, 500);   // arriving after the wake; changed just now
            if (cq < 1) schedule(16);
            text(c, Motion.decode(fit(r.value, 13, mono, wd - kw - rw), Math.min(wq, cq)), x + kw - (1 - wq) * 12, y, 13, mono, r.alert ? RED : cq < 1 ? Metro.ACCENT : r.col, Paint.Align.LEFT, false);
            if (rw > 0) {
                if (dl != null && !r.right.isEmpty()) {
                    text(c, fit(r.right, 10, mono, rw - 8), x + wd, y, 10, mono, SUB, Paint.Align.RIGHT, false);
                    p.setTypeface(mono); p.setTextSize(u(10));
                    text(c, dl, x + wd - p.measureText("  " + r.right) / k, y, 10, mono, Metro.ACCENT, Paint.Align.RIGHT, true);
                } else text(c, fit(right, 10, mono, rw - 8), x + wd, y, 10, mono, dl != null ? Metro.ACCENT : SUB, Paint.Align.RIGHT, dl != null);
            }
            boolean peekable = !r.detail.isEmpty();
            rs.add(new RectF(u(x), u(y - 16), u(x + wd), u(y + 6))); op.add(r.open); kinds.add(peekable && !r.key.equals(peekRow) ? H_PEEK : H_OPEN); keys.add(r.key);
            y += 22;
            if (peekable && r.key.equals(peekRow)) {               // the peek: its detail lines, indented, until tapped again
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
        if (all.isEmpty()) { text(c, building ? "reading\u2026" : "nothing to report", x + kw, y, 12, mono, DIM, Paint.Align.LEFT, false); y += 22; }
        // the prompt: a tap unlocks and Ask listens (Ask on), the cursor after it (still: the lock redraws once a second)
        boolean ask = Ask.on(ctx);
        float cx0 = x;
        if (ask) {
            text(c, "ask>", x, y, 12, mono, Metro.ACCENT, Paint.Align.LEFT, false);
            p.setTypeface(mono); p.setTextSize(u(12)); cx0 = x + p.measureText("ask> ") / k;
            text(c, "tap to speak", cx0 + 12, y, 10, mono, DIM, Paint.Align.LEFT, false);
            final android.content.Context cc = ctx;
            rs.add(new RectF(u(x), u(y - 18), u(x + wd), u(y + 8))); kinds.add(H_OPEN); keys.add("");
            op.add(new Runnable() { public void run() { cc.startActivity(AskAct.open(cc, "listen", null)); } });
        }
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
        viewHead(c, x, wd, top + 14, style);
        boolean small = R < 100;
        float cx = x + wd / 2, cy = top + 30 + R + 8;
        long a = HomeData.dayStart();
        RectF ring = new RectF(u(cx - R), u(cy - R), u(cx + R), u(cy + R));
        p.setStyle(Paint.Style.STROKE); p.setStrokeCap(Paint.Cap.BUTT);
        p.setStrokeWidth(u(10)); p.setColor(RULE); c.drawOval(ring, p);   // the day
        float wq = wakeQ(0, 650);                                 // after waking the day sweeps in and the hand turns to now
        float nowDeg = (now - a) / 86400000f * 360f;
        p.setColor(alpha(LINE, 0.8f)); c.drawArc(ring, -90, nowDeg * wq, false, p);   // behind you
        HomeData.Item next = null;
        for (HomeData.Item it : all) {
            float s0 = (it.at - a) / 86400000f * 360f;
            if (s0 > 360 * wq) { /* not swept in yet */ }
            else if (it.kind == HomeData.EVENT && !it.allDay && it.end > it.at) {   // an event: its arc
                float sw = Math.max(2f, (it.end - it.at) / 86400000f * 360f);
                p.setStrokeWidth(u(10)); p.setColor(it.end < now ? alpha(it.col, 0.4f) : it.col);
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
            text(c, Metro.d2(hh), cx + (R - 22) * (float) Math.cos(ang), cy + (R - 22) * (float) Math.sin(ang) + 4, 9, mono, DIM, Paint.Align.CENTER, false);
        }
        double na = Math.toRadians(nowDeg * wq - 90);             // the hand
        p.setStrokeWidth(u(2)); p.setColor(Metro.ACCENT); p.setStrokeCap(Paint.Cap.ROUND);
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
        if (nj >= 0) {                                            // a notification read on the lock
            String who = People.msgSender(nj);
            String head = (nj < Link.nApp.length && Link.nApp[nj].length() > 0 ? Link.nApp[nj] : "") + (who != null ? " \u00b7 " + who : "");
            text(c, fit(head.toUpperCase(Locale.ROOT), 9, mono, 2 * (R - 30)), cx, cy - (small ? 22 : 34), 9, mono, Metro.ACCENT, Paint.Align.CENTER, true);
            String body = (nj < Link.nTitle.length && who == null ? Link.nTitle[nj] + ": " : "") + (nj < Link.nText.length ? Link.nText[nj] : "");
            ArrayList<String> L = wrap(body, small ? 11 : 13, light, small ? 2 * (R - 30) : 170, small ? 3 : 4);
            for (int i = 0; i < L.size(); i++) text(c, L.get(i), cx, cy - (small ? 6 : 12) + i * (small ? 13 : 17), small ? 11 : 13, light, TEXT, Paint.Align.CENTER, false);
        } else if ("ring".equals(pk)) {                           // the ring tapped: the day's reading
            long free = 0, end = a + 22 * 3600000L; int left = 0;
            java.util.ArrayList<HomeData.Item> timed = new java.util.ArrayList<HomeData.Item>();
            for (HomeData.Item it : all) if (it.kind == HomeData.EVENT && !it.allDay) { timed.add(it); if (it.at > now) left++; }
            if (now < end) for (long[] g : DayPlan.gaps(timed, now, end)) free += g[1] - g[0];
            text(c, "TODAY", cx, cy - (small ? 16 : 22), small ? 9 : 10, mono, Metro.ACCENT, Paint.Align.CENTER, true);
            text(c, Ops.dur(free) + " free", cx, cy + 4, small ? 15 : 19, light, TEXT, Paint.Align.CENTER, false);
            text(c, left + (left == 1 ? " event" : " events") + " left \u00b7 cell " + d.battery + "%", cx, cy + (small ? 20 : 26), small ? 9 : 10, mono, SUB, Paint.Align.CENTER, false);
        } else if (next != null) {
            long in = next.at - now;
            float fs = small ? 13 : 17;
            text(c, "IN " + Ops.dur(in).toUpperCase(Locale.ROOT), cx, cy - (small ? 16 : 22), small ? 9 : 10, mono, next.due ? RED : Metro.ACCENT, Paint.Align.CENTER, true);
            ArrayList<String> L = wrap(next.title, fs, light, small ? 2 * (R - 34) : 150, 2);
            float dq = wakeQ(150, 500);
            for (int i = 0; i < L.size(); i++) text(c, Motion.decode(L.get(i), dq), cx, cy + 2 + i * ls, fs, light, TEXT, Paint.Align.CENTER, false);
            text(c, hm(d, next.at), cx, cy + 4 + L.size() * ls, small ? 9 : 10, mono, SUB, Paint.Align.CENTER, false);
        } else text(c, building ? "reading\u2026" : "nothing ahead", cx, cy + 4, 13, mono, DIM, Paint.Align.CENTER, false);
        float cr = R - 26;                                        // the centre opens the next thing; the ring reads the day
        if (next != null) { rs.add(new RectF(u(cx - cr), u(cy - cr), u(cx + cr), u(cy + cr))); op.add(next.open); ks.add(H_OPEN); ky.add(""); }
        rs.add(new RectF(u(cx - R - 20), u(cy - R - 20), u(cx + R + 20), u(cy + R + 20))); op.add(null); ks.add(H_PEEK); ky.add("ring");
        setHome(rs, op, ks, ky);
        schedule(60000 - now % 60000);
        return cy + R + (small ? 20 : 26);
    }

    /** The one layout: a smaller dial (the day, its events, the hand and the next thing) over the terminal's rows, which
     *  carry the notifications, the chats and the rest, then the ask> prompt. Both keep their taps. Returns its bottom. */
    float one(Canvas c, HudRenderer.Data d, float x, float wd, float top, long now) {
        if (ctx == null) return top;
        float y = dial(c, d, x, wd, top, now, 74, "ONE");
        RectF[] r0 = homeR; Runnable[] o0 = homeOpen; int[] k0 = homeKind; String[] s0 = homeKeys;
        float bottom = terminal(c, d, x, wd, y, 176, false);
        int n0 = r0.length, n1 = homeR.length;                   // the dial's tap areas, then the terminal's
        RectF[] rs = new RectF[n0 + n1]; Runnable[] op = new Runnable[n0 + n1]; int[] ks = new int[n0 + n1]; String[] ky = new String[n0 + n1];
        System.arraycopy(r0, 0, rs, 0, n0); System.arraycopy(homeR, 0, rs, n0, n1);
        System.arraycopy(o0, 0, op, 0, n0); System.arraycopy(homeOpen, 0, op, n0, n1);
        System.arraycopy(k0, 0, ks, 0, n0); System.arraycopy(homeKind, 0, ks, n0, n1);
        System.arraycopy(s0, 0, ky, 0, n0); System.arraycopy(homeKeys, 0, ky, n0, n1);
        homeR = rs; homeOpen = op; homeKind = ks; homeKeys = ky;
        return bottom;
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
