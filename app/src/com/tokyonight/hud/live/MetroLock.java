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
    int colourOf(String pkg) { return ctx == null ? Metro.colourFor(pkg) : Palette.tile(ctx, MetroIcons.colour(ctx, pkg)); }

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

    /** {big, label, big2, label2}: when it gets dark (or how long it stays dark), and when that ends */
    String[] darkness(HudRenderer.Data d) {
        long now = d.wallMs;
        for (long[] tw : new long[][]{d.tw0, d.tw1}) {
            if (tw == null) continue;
            for (int k = 0; k < 3; k++) {
                long a = tw[3 - k], b = tw[4 + k];
                if (a <= 0 || b <= 0 || now >= b) continue;
                String kind = k == 0 ? "ASTRO DARK" : "NAUTICAL";
                if (now >= a) return new String[]{"now", kind, hm(d, b), "DARK UNTIL"};
                return new String[]{hm(d, a), kind + " AT", hm(d, b), "UNTIL"};
            }
        }
        return new String[]{"--", "DARKNESS", "--", "DARKNESS"};
    }

    // ---- lock-screen interaction (the TN-HUD pull-down accessibility service lays a touch layer over these rects)
    static volatile RectF[] tileR = new RectF[4];
    static final int[] tileKind = new int[4];
    static volatile int digestRep = -1, digestN; static volatile String digestApps = "";   // the lock digest: its card's notification, how many, which apps
    static volatile RectF noteR, areaR, digestR;

    boolean stack() { return prefs == null || prefs.getBoolean("lkStack", true); }

    static volatile int noteShown = -1, noteSel = -1;
    // quick replies under a message (pref lkReply; Android's suggested replies): chip rects in screen pixels, filled while drawn
    static volatile RectF[] replyR = new RectF[0];
    static volatile String[] replyTxt = new String[0];
    static volatile long sentAt; static volatile String sentTo;
    // hold the notification tile: quickhack chips for it (mute the app on the lock screen 1 h, snooze 1 h, mark read)
    static volatile String hackKey; static volatile long hackUntil;
    static final String[] HACKS = {"MUTE 1H", "SNOOZE 1H", "READ"};
    static boolean hacking(String key) { return key != null && key.equals(hackKey) && android.os.SystemClock.uptimeMillis() < hackUntil; }
    static volatile long noteSelUntil;
    static volatile java.util.ArrayList<Integer> noteList = new java.util.ArrayList<Integer>();
    static final long[] flipOff = new long[4], tapAt = new long[4];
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

    static final int T_AUTO = 0, T_WX = 1, T_CLOUD = 2, T_WIND = 3, T_AURORA = 4, T_BZ = 5, T_DARK = 6, T_ISS = 7, T_CSS = 8,
            T_MOON = 9, T_BATT = 10, T_STEPS = 11, T_EVENT = 12, T_XRAY = 13, T_JOB = 14;

    // ---- auto tiles: the four slots set to Auto take the kinds that fit now, scored by plain rules (time of day,
    //      darkness and aurora, the next event, battery, walking, being out), rechecked every minute and on wake; a kind
    //      already shown keeps its slot unless another beats it by 0.15
    static final int[] AUTO_KINDS = {T_WX, T_EVENT, T_JOB, T_BATT, T_STEPS, T_AURORA, T_CLOUD, T_DARK, T_ISS, T_MOON, T_WIND};
    final int[] autoNow = {T_WX, T_JOB, T_DARK, T_ISS};
    long autoAt;

    float autoScore(int k, HudRenderer.Data d, long now) {
        Calendar cal = Calendar.getInstance(); cal.setTimeInMillis(now);
        int hr = cal.get(Calendar.HOUR_OF_DAY);
        boolean morning = hr >= 6 && hr < 10, evening = hr >= 18 && hr < 23, night = hr >= 23 || hr < 6, dark = !isDay(d);
        boolean out = Places.fix != null && ctx != null && Places.at(ctx, Places.fix) == null && !Situ.atHome();
        long nextEv = -1;
        for (int i = 0; i < Math.min(2, d.calN); i++) if (!d.calAll[i] && d.calB[i] > now) { nextEv = (d.calB[i] - now) / 60000; break; }
        switch (k) {
            case T_WX: return morning ? 0.8f : out ? 0.6f : 0.4f;
            case T_EVENT: return nextEv >= 0 && nextEv <= 60 ? 0.95f : nextEv >= 0 && nextEv <= 180 ? 0.8f : 0.05f;
            case T_JOB: return dark ? 0.2f : 0.45f;
            case T_BATT: return !d.charging && d.battery >= 0 && d.battery <= 20 ? 0.9f : d.charging ? 0.55f : 0.1f;
            case T_STEPS: return Situ.moving() ? 0.9f : evening ? 0.4f : 0.15f;
            case T_AURORA: return !dark || lowAurora(d) ? 0.02f : d.aur == 2 ? 0.95f : d.aur == 1 ? 0.6f : 0.3f;
            case T_CLOUD: return dark ? 0.45f : 0.15f;
            case T_DARK: return evening ? 0.5f : dark ? 0.35f : 0.3f;
            case T_ISS: return dark ? 0.4f : 0.15f;
            case T_MOON: return night ? 0.35f : 0.05f;
            case T_WIND: return out ? 0.3f : 0.12f;
            default: return 0;
        }
    }

    int autoKind(int slot, HudRenderer.Data d, long now) {
        long up = android.os.SystemClock.uptimeMillis();
        if (up - autoAt > 60000 || up - wakeAt < 1500) {
            autoAt = up;
            final java.util.HashMap<Integer, Float> sc = new java.util.HashMap<Integer, Float>();
            java.util.HashSet<Integer> was = new java.util.HashSet<Integer>(); for (int k : autoNow) was.add(k);
            for (int k : AUTO_KINDS) sc.put(k, autoScore(k, d, now) + (was.contains(k) ? 0.15f : 0));
            if (ctx != null && Compose.offset == 0) {                  // the moments now would show, by now's own rules
                String[] cx = Morph.ctx(ctx, d);
                for (int mk : MOMENTS) {
                    float v;
                    try { v = Compose.rule(ctx, mk, d, situ, cx); } catch (Throwable e) { continue; }
                    if (v < 0.5f || (Integer) momentFace(d, mk, now)[4] == 0) continue;
                    sc.put(MOMENT + mk, v + 0.05f + (was.contains(MOMENT + mk) ? 0.15f : 0));   // a moment beats a standing tile of the same score
                }
            }
            java.util.ArrayList<Integer> order = new java.util.ArrayList<Integer>(sc.keySet());
            java.util.Collections.sort(order, new java.util.Comparator<Integer>() { public int compare(Integer a, Integer b) { return Float.compare(sc.get(b), sc.get(a)); } });
            java.util.ArrayList<Integer> keep = new java.util.ArrayList<Integer>();      // winners keep the slot they had
            for (int i = 0; i < Math.min(4, order.size()); i++) keep.add(order.get(i));
            int[] next = new int[4];
            boolean[] taken = new boolean[4];
            for (int i = 0; i < 4; i++) if (keep.contains(autoNow[i])) { next[i] = autoNow[i]; taken[i] = true; keep.remove(Integer.valueOf(autoNow[i])); }
            for (int i = 0; i < 4; i++) if (!taken[i]) next[i] = keep.isEmpty() ? autoNow[i] : keep.remove(0);
            System.arraycopy(next, 0, autoNow, 0, 4);
        }
        return autoNow[slot];
    }

    // ---- moments: the kinds that have a lock face, ranked by the rules (Compose). Left out:
    //      what the status line above already says (rain, warnings, planes, stories, fog sea), so nothing shows twice
    static final int MOMENT = 1000;
    static final int[] MOMENTS = {MetroStart.K_REMIND, MetroStart.K_LEAVE, MetroStart.K_DEPART, MetroStart.K_WINDOW, MetroStart.K_SKYLINE, MetroStart.K_GOLDEN,
            MetroStart.K_BED, MetroStart.K_TRAIL, MetroStart.K_WALKED, MetroStart.K_DRIFT, MetroStart.K_PEAKS};

    /** a moment's two lock faces: {bigA, labA, bigB, labB, colour}; colour 0 when it has nothing to say */
    Object[] momentFace(HudRenderer.Data d, int k, long now) {
        Object[] none = {"--", "", "--", "", 0};
        if (ctx == null) return none;
        switch (k) {
            case MetroStart.K_LEAVE: {
                Moments.Leave lv = Moments.leave(ctx, d, false);
                if (lv == null) return none;
                long m = Math.max(0, (lv.by - now) / 60000);
                return new Object[]{m < 60 ? m + "m" : hm(d, lv.by), "LEAVE BY " + hm(d, lv.by), lv.min + "m", lv.mode.toUpperCase(Locale.ROOT) + " \u00B7 " + lv.place.toUpperCase(Locale.getDefault()), m < 10 ? RED : ORANGE};
            }
            case MetroStart.K_REMIND: {                          // arrived where a to-do belongs ("keys @home")
                java.util.ArrayList<String> R = Flow.arrived(ctx, Tasks.open(ctx));
                if (R == null || R.isEmpty()) return none;
                String first = R.get(0).replaceAll("\\s*@\\S+", "").trim().toUpperCase(Locale.getDefault());
                return new Object[]{"TO DO", first, String.valueOf(R.size()), R.size() == 1 ? "HERE" : "THINGS HERE", YELLOW};
            }
            case MetroStart.K_DEPART: {
                java.util.ArrayList<Transit.Dep> D = Transit.deps; String st = Transit.stop;
                java.util.ArrayList<Transit.Dep> cm = Commute.now(ctx);    // at home before the usual leaving time: the usual stop's
                if (cm != null && !cm.isEmpty() && (st == null || D == null || D.isEmpty() || Transit.stopM > 300)) { D = cm; st = Commute.stop; }
                if (st == null || D == null || D.isEmpty()) return none;
                Transit.Dep a = D.get(0), b = D.size() > 1 ? D.get(1) : null;
                long ma = Math.max(0, (a.at - now) / 60000);
                return new Object[]{ma + "m", (a.line + " " + a.dest).trim().toUpperCase(Locale.getDefault()),
                        b == null ? st.toUpperCase(Locale.getDefault()) : Math.max(0, (b.at - now) / 60000) + "m", b == null ? "STOP" : (b.line + " " + b.dest).trim().toUpperCase(Locale.getDefault()), a.delay > 0 ? RED : BLUE};
            }
            case MetroStart.K_WINDOW: {
                if (Sky.rainLine() != null) return none;           // the status line already has the rain
                Outside.Win w = Outside.window(ctx, d);
                if (w == null) return none;
                String why = "dark".equals(w.until) ? "DARK" : "event".equals(w.until) ? "BUSY" : "OPEN";
                return new Object[]{(w.to - w.from) / 60000 + "m", "DRY TILL " + hm(d, w.to), hm(d, w.to), why, GREEN};
            }
            case MetroStart.K_SKYLINE: {
                long[] su = Terrain.sun(ctx);
                if (su == null || su[1] <= now) return none;
                String bh = Terrain.setBehind;
                return new Object[]{hm(d, su[1]), "SUN BEHIND " + (bh == null ? "THE HILLS" : bh.toUpperCase(Locale.getDefault())), su[3] > 0 ? hm(d, su[3]) : "--", "FLAT SUNSET", ORANGE};
            }
            case MetroStart.K_GOLDEN: {
                long[] g = Moments.golden(d);
                if (g == null) return none;
                return new Object[]{hm(d, g[0]), "GOLDEN HOUR", hm(d, g[1]), "ENDS", ORANGE};
            }
            case MetroStart.K_BED: {
                long al = Moments.nextAlarm(ctx);
                if (al <= now) return none;
                long m = (al - now) / 60000;
                return new Object[]{hm(d, al), "ALARM", (String.valueOf(m / 60) + "h" + Metro.d2(m % 60)), "SLEEP IF YOU GO NOW", PURPLE};
            }
            case MetroStart.K_TRAIL: {
                java.util.ArrayList<double[]> r = Tracker.rec;
                if (r == null) return none;
                long m = Math.max(0, (now - Tracker.recStart) / 60000);
                return new Object[]{String.format(Locale.US, "%.1f", Tracker.length(new java.util.ArrayList<double[]>(r))), "KM \u00B7 RECORDING", m + "m", "ON THE WAY", GREEN};
            }
            case MetroStart.K_WALKED: {
                float km = Outside.walked(ctx);
                if (km <= 0) return none;
                Outside.Mark nx = Outside.next(ctx, km);
                return new Object[]{String.format(Locale.US, km >= 100 ? "%.0f" : "%.1f", km), "KM ON FOOT", nx == null ? "--" : Outside.pct(km, nx).replace(" ", ""), nx == null ? "BEYOND THE MOON" : nx.name.toUpperCase(Locale.getDefault()), GREEN};
            }
            case MetroStart.K_DRIFT: {
                java.util.ArrayList<Photo.Spot> W = Photo.walk(ctx);
                if (W == null || W.isEmpty()) return none;
                return new Object[]{String.format(Locale.US, "%.1f", Photo.walkKm), "KM PHOTO WALK", String.valueOf(W.size()), "SPOTS", ORANGE};
            }
            case MetroStart.K_PEAKS: {
                int n = Terrain.visibleCount();
                if (n == 0) return none;
                String tp = Terrain.topPeak(ctx);
                return new Object[]{String.valueOf(n), "PEAKS IN VIEW", "\u25B2", tp == null ? "PEAKS" : tp.toUpperCase(Locale.getDefault()), BLUE};
            }
            default: return none;
        }
    }

    /** aurora is rarely seen below about 55 degrees geomagnetic latitude (e.g. most of Germany): leave it out of "auto" */
    static boolean lowAurora(HudRenderer.Data d) {
        if (Double.isNaN(d.obsLat)) return false;
        try { return Math.abs(SpaceWx.geomagLat(d.obsLat, d.obsLon)) < 55; } catch (Throwable t) { return Math.abs(d.obsLat) < 52; }
    }

    static void kickNow() { Runnable r = kick; if (r != null) r.run(); }

    /** tap on tile i: flip it now */
    static void tapTile(int i) {
        long up = android.os.SystemClock.uptimeMillis();
        synchronized (flipOff) { flipOff[i] += 8000; tapAt[i] = up; }
        kickNow();
    }

    /** swipe on the notification tile: dir +1 next, -1 previous */
    static void stepNote(int dir) {
        java.util.ArrayList<Integer> L = noteList;
        if (L == null || L.isEmpty()) return;
        int pos = Math.max(0, L.indexOf(noteShown));
        noteSel = ((pos + dir) % L.size() + L.size()) % L.size();
        noteSelUntil = android.os.SystemClock.uptimeMillis() + 60000;   // a minute on the one you swiped to, then the newest again
        kickNow();
    }

    /** two faces of a tile kind: {bigA, labA, bigB, labB, colour} */
    /** the next-job tile would count down to the event the status line shows (the first timed one still to end) */
    static boolean jobIsFirst(HudRenderer.Data d, long now) {
        for (int j = 0; j < d.calN && j < 2; j++) if (d.calT[j] != null && !d.calAll[j] && d.calE[j] > now) return j == 0;
        return false;
    }

    Object[] faces(HudRenderer.Data d, int kind, long now) {
        String wx = Float.isNaN(d.wxTemp) ? "--\u00B0" : String.format(Locale.US, "%.0f\u00B0", d.wxTemp).replace('-', '\u2212');
        String sky = Float.isNaN(d.wxTemp) ? "WEATHER" : MetroStart.wmo(d.wxCode).toUpperCase(Locale.getDefault());
        boolean cl = !Double.isNaN(d.cloud);
        String cloud = cl ? String.format(Locale.US, "%.0f%%", d.cloud) : "--";
        String kp = Double.isNaN(d.kp) ? "--" : String.format(Locale.US, "%.1f", d.kp);
        String av = d.aur == 2 ? "GO" : d.aur == 1 ? "MAYBE" : d.aur == 0 ? "NO" : "--";
        String bz = Double.isNaN(d.bz) ? "--" : String.format(Locale.US, "%.1f", d.bz).replace('-', '\u2212');
        String wind = Float.isNaN(d.wxWind) ? "--" : String.format(Locale.US, "%.0f", d.wxWind);
        if (kind >= MOMENT) return momentFace(d, kind - MOMENT, now);
        switch (kind) {
            case T_WX: return new Object[]{wx, sky, Float.isNaN(d.wxHi) ? wx : String.format(Locale.US, "%.0f\u00B0/%.0f\u00B0", d.wxHi, d.wxLo).replace('-', '\u2212'), "HIGH / LOW", Float.isNaN(d.wxTemp) ? 0 : BLUE};
            case T_CLOUD: return new Object[]{cloud, "CLOUD", wx, sky, cl ? (d.cloud < 30 ? GREEN : 0xFF565F89) : 0};
            case T_WIND: return new Object[]{wind, "WIND M/S", d.wxRh < 0 ? "--" : d.wxRh + "%", "HUMIDITY", Float.isNaN(d.wxWind) ? 0 : 0xFF7DCFFF};
            case T_AURORA: return new Object[]{kp, "AURORA \u00B7 " + av, bz, "BZ NT", d.aur == 2 ? GREEN : Double.isNaN(d.kp) ? 0 : PURPLE};
            case T_BZ: return new Object[]{bz, "BZ NT", Double.isNaN(d.swSpeed) ? "--" : String.format(Locale.US, "%.0f", d.swSpeed), "WIND KM/S", Double.isNaN(d.bz) ? 0 : d.bz < 0 ? GREEN : 0xFF565F89};
            case T_DARK: { String[] k = darkness(d); return new Object[]{k[0], k[1], k[2], k[3], isDay(d) ? PURPLE : 0xFF3D59A1}; }
            case T_ISS: case T_CSS: {
                Sat.Pass ps = d.pass[kind == T_ISS ? 0 : 1];
                String nm = kind == T_ISS ? "ISS" : "TIANGONG";
                boolean ok = ps != null && ps.visEnd > now;
                return new Object[]{ok ? hm(d, ps.visStart) : "--", ok ? String.format(Locale.US, "%s \u00B7 %.0f\u00B0", nm, ps.maxEl) : nm,
                        ok ? Sat.compass(ps.azVisStart) + "\u2192" + Sat.compass(ps.azVisEnd) : "--", nm + " PATH", ok ? (kind == T_ISS ? Metro.ACCENT : BLUE) : 0};
            }
            case T_MOON: {
                String[] nm = {"NEW MOON", "FIRST Q", "FULL MOON", "LAST Q"};
                if (d.phK < 0) return new Object[]{"--", "MOON", "--", "MOON", 0};
                long dd = Math.max(0, d.phT - now) / 86400000L;
                return new Object[]{dd + "d", nm[d.phK], datef("EEE").format(new java.util.Date(d.phT)).toLowerCase(Locale.getDefault()), nm[d.phK], 0xFFC0CAF5};
            }
            case T_BATT: return new Object[]{d.battery + "%", d.charging ? "CHARGING" : "BATTERY", Float.isNaN(d.tempC) ? "--" : String.format(Locale.US, "%.0f\u00B0", d.tempC), "BATT TEMP", d.charging ? GREEN : d.battery <= 15 ? RED : 0};
            case T_STEPS: return new Object[]{d.steps < 0 ? "--" : String.valueOf(d.steps), "STEPS", String.valueOf(d.unlocks), "UNLOCKS", d.steps < 0 ? 0 : GREEN};
            case T_EVENT: {
                if (d.calN == 0 || d.calT[0] == null) return new Object[]{"--", "NO EVENTS", "--", "CALENDAR", 0};
                long b = d.calB[0];
                String t = d.calAll[0] ? "today" : hm(d, b);
                return new Object[]{t, "NEXT EVENT", d.calT[0].length() > 6 ? d.calT[0].substring(0, 6) : d.calT[0], d.calT[0].toUpperCase(Locale.getDefault()), ORANGE};
            }
            case T_JOB: {                                         // next timed event as a countdown; flips to where; else an open gig
                int e = -1;
                for (int j = 0; j < d.calN && j < 2; j++) if (d.calT[j] != null && !d.calAll[j] && d.calE[j] > now) { e = j; break; }
                if (e < 0) {
                    String gig = openGig();
                    return gig == null ? new Object[]{"--", "NO JOBS", "--", "TASKS", 0} : new Object[]{"TASK", "OPEN \u00B7 " + gig.toUpperCase(Locale.getDefault()), "GIG", gig.toUpperCase(Locale.getDefault()), YELLOW};
                }
                long b = d.calB[e], m = (b - now) / 60000;
                String big = b <= now ? "NOW" : m < 60 ? Math.max(1, m) + "m" : m < 600 ? (String.valueOf(m / 60) + "h" + Metro.d2(m % 60)) : hm(d, b);
                String what = d.calT[e].isEmpty() ? "(NO TITLE)" : d.calT[e].toUpperCase(Locale.getDefault());
                String where = d.calLoc[e] == null || d.calLoc[e].isEmpty() ? "NO LOCATION" : d.calLoc[e].toUpperCase(Locale.getDefault());
                return new Object[]{big, "NEXT JOB \u00B7 " + what, hm(d, b), where, b > now && m < 15 ? RED : ORANGE};
            }
            case T_XRAY: {
                String cls = "--";
                if (!Double.isNaN(d.xrFlux) && d.xrFlux > 0) {
                    double f = d.xrFlux; String[] L = {"A", "B", "C", "M", "X"}; double base = 1e-8; int i = 0;
                    while (i < 4 && f >= base * 10) { base *= 10; i++; }
                    cls = L[i] + String.format(Locale.US, "%.1f", f / base);
                }
                return new Object[]{cls, "X-RAY", d.scR < 0 ? "--" : "R" + d.scR, "RADIO", Double.isNaN(d.xrFlux) ? 0 : ORANGE};
            }
            default: return new Object[]{"--", "", "--", "", 0};
        }
    }

    /** a mini tile with two faces that flips about its middle every 8 s on its own beat; a tap flips it at once */
    void live(Canvas c, float x, float y, float s, int i, String bigA, String labA, String bigB, String labB, int col) {
        long up = android.os.SystemClock.uptimeMillis(), off, tapped;
        synchronized (flipOff) { off = flipOff[i]; tapped = tapAt[i]; }
        long period = 16000, t = (up + i * 3500L + off) % period, flip = 700, half = period / 2;   // a calm fold every 8 s
        float v; boolean b;
        if (up - tapped < flip) { v = (up - tapped) / (float) flip; b = !(t >= half); schedule(30); }   // tap: flip from the old face
        else if (t < half - flip) { v = 0; b = false; schedule(half - flip - t); }
        else if (t < half) { v = (t - (half - flip)) / (float) flip; b = false; schedule(40); }
        else if (t < period - flip) { v = 0; b = true; schedule(period - flip - t); }
        else { v = (t - (period - flip)) / (float) flip; b = true; schedule(40); }
        float sc = Math.abs((float) Math.cos(v * Math.PI));
        boolean face = v < 0.5f ? b : !b;
        int k = c.save();
        c.scale(1, Math.max(0.02f, sc), u(x + s / 2), u(y + s / 2));
        tile(c, x, y, s, face ? bigB : bigA, face ? labB : labA, col, false);
        c.restoreToCount(k);
    }

    /** one notification as a wide tile in its app's colour */
    void note(Canvas c, int i, float x, float y, float w, float h, String pager) {
        String pkg = i < Link.nPkg.length ? Link.nPkg[i] : "";
        String app = i < Link.nApp.length && Link.nApp[i].length() > 0 && !Link.nApp[i].equals(pkg) ? Link.nApp[i] : label(pkg);
        int cnt = 0; for (String p0 : Link.nPkg) if (pkg.equals(p0)) cnt++;
        int col = colourOf(pkg), fg = MetroIcons.on(col);
        boolean ol = ctx != null && Metro.outline(ctx);
        boolean nc = Metro.nightCity(ctx);
        android.graphics.Path card = new android.graphics.Path();
        if (nc) Metro.ncShape(card, u(x), u(y), u(x + w), u(y + h), u(14), u(6), u(28));
        else card.addRect(u(x), u(y), u(x + w), u(y + h), android.graphics.Path.Direction.CW);
        if (ol) {                                                 // outline look: black card, the app's colour as edge and text
            p.setStyle(Paint.Style.FILL); p.setColor(TILE_BG); c.drawPath(card, p);
            p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(u(1.2f)); p.setColor(col); c.drawPath(card, p);
            p.setStyle(Paint.Style.FILL);
            fg = MetroIcons.lum(col) < 0.22f ? TEXT : col;
        } else {
            p.setStyle(Paint.Style.FILL); p.setColor(col);
            c.drawPath(card, p);
        }
        if (nc) { p.setStyle(Paint.Style.FILL); p.setColor((0xB0 << 24) | (fg & 0xFFFFFF)); c.drawRect(u(x), u(y + h * 0.12f), u(x + 2.5f), u(y + h * 0.42f), p); }
        // ribbon: a bright segment that runs along the bottom edge, so an unread notification feels alive
        long up = android.os.SystemClock.uptimeMillis();
        float ph = (up % 2600) / 2600f, seg = w * 0.32f, sx = x - seg + (w + seg) * ph;
        android.graphics.LinearGradient lg = new android.graphics.LinearGradient(u(sx), 0, u(sx + seg), 0,
                new int[]{0x00FFFFFF, 0xCCFFFFFF, 0x00FFFFFF}, null, android.graphics.Shader.TileMode.CLAMP);
        p.setShader(lg);
        c.drawRect(u(Math.max(x, sx)), u(y + h - 2.5f), u(Math.min(x + w, sx + seg)), u(y + h), p);
        p.setShader(null);
        schedule(80);
        long at = i < Link.nWhen.length ? Link.nWhen[i] : 0;
        String head = app.toUpperCase(Locale.getDefault()) + (cnt > 1 ? " \u00B7 " + cnt : "") + (at > 0 ? " \u00B7 " + hmMs(at) : "");
        if (i == digestRep && digestN > 1) {                       // the digest card: how many, from which apps
            text(c, fit("DIGEST \u00B7 " + digestN + " QUIET", 10, mono, w - 24), x + 12, y + 20, 10, mono, fg, Paint.Align.LEFT, true);
            if (pager != null) text(c, pager, x + w - 12, y + 20, 10, mono, fg, Paint.Align.RIGHT, true);
            text(c, fit(digestN + " from " + digestApps, 18, light, w - 24), x + 12, y + 48, 18, light, fg, Paint.Align.LEFT, false);
            return;
        }
        text(c, fit(head, 10, mono, w - 24), x + 12, y + 20, 10, mono, fg, Paint.Align.LEFT, true);
        if (pager != null) text(c, pager, x + w - 12, y + 20, 10, mono, fg, Paint.Align.RIGHT, true);
        boolean showTitle = prefs == null || prefs.getBoolean("lkNoteTitle", true);
        String title = showTitle && i < Link.nTitle.length && Link.lockTitle(ctx, i).length() > 0 ? Link.lockTitle(ctx, i) : "new notification";
        String body = noteText() && i < Link.nText.length ? Link.lockText(ctx, i).replace('\n', ' ').trim() : "";
        if (body.isEmpty()) { text(c, fit(title, 20, light, w - 24), x + 12, y + 48, 20, light, fg, Paint.Align.LEFT, false); return; }
        text(c, fit(title, 17, regular, w - 24), x + 12, y + 42, 17, regular, fg, Paint.Align.LEFT, false);
        ArrayList<String> L = wrap(body, 14, light, w - 24, 2);    // the message itself, two lines at most
        for (int k = 0; k < L.size(); k++) text(c, L.get(k), x + 12, y + 64 + k * 18, 14, light, fg, Paint.Align.LEFT, false);
    }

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

    boolean replyOn() { return prefs == null || prefs.getBoolean("lkReply", true); }

    /** one notification's card height: room for the reply chips only when this one gets them */
    float noteHeight(int i) {
        float h = noteText() ? 100 : 64;
        if (!replyOn() || i < 0) return h;
        String key = i < Link.nKey.length ? Link.nKey[i] : null;
        boolean hk = hacking(key);
        boolean chips = hk || (i < Link.nReply.length && Link.nReply[i] && !Link.hiddenOnLock(ctx, i));
        return h + (chips ? 30 : 0);
    }

    /** quick-reply chips along the bottom of a message the app lets you answer (sent by TN-HUD Link once the phone is
     *  unlocked); none on a notification whose content the lock screen hides */
    void chips(Canvas c, int i, float x, float y, float w, float h, int fg) {
        String key = i < Link.nKey.length ? Link.nKey[i] : null;
        if (key != null && key.equals(sentTo) && android.os.SystemClock.uptimeMillis() - sentAt < 4000) {
            text(c, "\u21a9 SENT", x + 12, y + h - 10, 11, mono, fg, Paint.Align.LEFT, true);
            return;
        }
        boolean hk = hacking(key);
        if (!hk && !(i < Link.nReply.length && Link.nReply[i])) return;
        if (!hk && Link.hiddenOnLock(ctx, i)) return;
        String[] t = hk ? HACKS : Moments.replies(null, prefs, i, key);   // suggestions for this message, then your own
        RectF[] R = new RectF[t.length];
        float cx = x + 12, cy = y + h - 26;
        p.setTypeface(regular); p.setTextSize(u(12));
        for (int k = 0; k < t.length; k++) {
            float tw = p.measureText(t[k]) / k() + 16;
            if (cx + tw > x + w - 8) { R = java.util.Arrays.copyOf(R, k); t = java.util.Arrays.copyOf(t, k); break; }
            p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(u(1)); p.setColor(fg);
            c.drawRect(u(cx), u(cy), u(cx + tw), u(cy + 20), p);
            p.setStyle(Paint.Style.FILL);
            text(c, t[k], cx + 8, cy + 14, 12, regular, fg, Paint.Align.LEFT, false);
            R[k] = new RectF(u(cx), u(cy - 4), u(cx + tw), u(cy + 24));
            cx += tw + 8;
        }
        replyR = R; replyTxt = t;
    }

    float k() { return k; }

    /** a tap on a reply chip: the index, or -1 */
    static int chipAt(float x, float y) {
        RectF[] R = replyR;
        for (int i = 0; i < R.length; i++) if (R[i] != null && R[i].contains(x, y)) return i;
        return -1;
    }

    /** pref lkNoteText (on by default): the notification tile shows the message, not only who it's from */
    boolean noteText() { return (prefs == null || prefs.getBoolean("lkNoteText", true)) && (prefs == null || prefs.getBoolean("lkNoteTitle", true)); }

    static String i0(int i) { return i < Link.nPkg.length ? Link.nPkg[i] : ""; }

    boolean muted(int i) { return prefs != null && prefs.getLong("lkMute_" + i0(i), 0) > System.currentTimeMillis(); }

    String hmMs(long ms) {
        Calendar k = Calendar.getInstance(); k.setTimeInMillis(ms);
        return (Metro.d2(k.get(Calendar.HOUR_OF_DAY)) + ":" + Metro.d2(k.get(Calendar.MINUTE)));
    }

    /** the first open gig on the gig board (pref msGigs: done \t deadline \t text per line) */
    String openGig() {
        if (prefs == null) return null;
        for (String ln : prefs.getString("msGigs", "").split("\n")) { String[] f = ln.split("\t", 3); if (f.length == 3 && !"1".equals(f[0]) && !f[2].trim().isEmpty()) return f[2].trim(); }
        return null;
    }

    // ---- shard drop: a notification that comes in while the lock screen is up (or wakes it) drops in as a data shard,
    //      types itself out, then settles into the notification tile
    static long lockSeen = -1;
    String shardKey; long shardAt;
    static volatile long peekAt; long peekDone;                    // raise-to-peek: when the phone was last picked up (uptime)

    void shard(Canvas c, int i, float x, float y, float w, float h, long age) {
        float drop = Math.min(1, age / 260f), out = age > 1900 ? Math.min(1, (age - 1900) / 400f) : 0;
        float dy = (1 - drop * drop * (3 - 2 * drop)) * -90;
        int a = Math.round(255 * Math.min(drop * 1.5f, 1) * (1 - out));
        int lay = c.saveLayerAlpha(0, 0, this.w, this.h, a, Canvas.ALL_SAVE_FLAG);
        String pkg = i < Link.nPkg.length ? Link.nPkg[i] : "";
        int col = ctx == null ? Metro.ACCENT : ShardView.appColour(ctx, pkg);      // the app's colour, like its card
        float t = y + dy, cut = 14;
        path.reset();
        path.moveTo(u(x), u(t)); path.lineTo(u(x + w - cut), u(t)); path.lineTo(u(x + w), u(t + cut)); path.lineTo(u(x + w), u(t + h)); path.lineTo(u(x), u(t + h)); path.close();
        p.setStyle(Paint.Style.FILL); p.setColor(0xF5000000); c.drawPath(path, p);
        p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(u(1.2f)); p.setColor(col); p.setShadowLayer(u(8), 0, 0, alpha(col, 0.53f)); c.drawPath(path, p); p.clearShadowLayer();
        p.setStyle(Paint.Style.FILL); c.drawRect(u(x), u(t + 10), u(x + 3), u(t + h - 10), p);
        String app = i < Link.nApp.length && Link.nApp[i].length() > 0 ? Link.nApp[i] : label(pkg);
        text(c, fit(app.toUpperCase(Locale.getDefault()), 11, semi, w - 24), x + 14, t + 20, 11, semi, col, Paint.Align.LEFT, false);
        String title = prefs == null || prefs.getBoolean("lkNoteTitle", true) ? (i < Link.nTitle.length ? Link.lockTitle(ctx, i) : "") : "new notification";
        text(c, fit(title, 18, regular, w - 28), x + 14, t + 44, 18, regular, TEXT, Paint.Align.LEFT, false);
        String body = noteText() && i < Link.nText.length ? Link.lockText(ctx, i).replace('\n', ' ').trim() : "";
        int n = (int) Math.min(body.length(), Math.max(0, (age - 300) / 20));
        ArrayList<String> L = wrap(body.substring(0, n), 14, light, w - 28, 2);
        for (int k = 0; k < L.size(); k++) text(c, L.get(k), x + 14, t + 66 + k * 18, 14, light, SUB, Paint.Align.LEFT, false);
        if (n < body.length()) { p.setColor(col); c.drawRect(u(x + w - 20), u(t + h - 18), u(x + w - 12), u(t + h - 8), p); }
        c.restoreToCount(lay);
        schedule(30);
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

    static float rnd(int i, int salt) { long h = i * 2654435761L + salt * 40503L; h ^= h >>> 13; h *= 0x5bd1e995L; h ^= h >>> 15; return (h & 0xFFFF) / 65535f; }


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

    // ---- daemon status (pref lkDaemon): Do Not Disturb, one mono line under the date.
    //      No alarm: Samsung Clock reports its bedtime reminder as the next alarm, a wrong wake time.
    String daemonCache; long daemonAt;

    String daemons() {
        long up = android.os.SystemClock.uptimeMillis();
        if (daemonCache != null && up - daemonAt < 5000) return daemonCache;
        daemonAt = up;
        StringBuilder b = new StringBuilder();
        try {
            android.app.NotificationManager nm = (android.app.NotificationManager) ctx.getSystemService(android.content.Context.NOTIFICATION_SERVICE);
            if (nm.getCurrentInterruptionFilter() > android.app.NotificationManager.INTERRUPTION_FILTER_ALL) { if (b.length() > 0) b.append(" \u00B7 "); b.append("DND"); }
        } catch (Throwable ignored) { }
        daemonCache = b.toString();
        return daemonCache;
    }

    static volatile int situ;                                     // the situational mode last drawn (Situ)

    // ---- full-screen situations: the next turn, the transport bands, the ambient clock
    static volatile RectF focusR;                                 // the touch area of a full-screen situation
    static volatile float bandTop, bandH;                         // LISTENING: the three bands, screen px
    static volatile RectF keysR;                                  // MOVING: the row of three media keys
    static final int PAPER = 0xFFB8B2A6;                          // ambient: warm paper grey

    void clearAreas() {
        for (int i = 0; i < 4; i++) tileR[i] = null;
        statusR = null; lowR = null; deckR = null; barR = null; daemonR = null; replyR = new RectF[0];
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
            if (matters && !muted(i) && nowMs - w0 < 12 * 3600000L && w0 > bw) { bw = w0; best = i; }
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
    static volatile RectF lowR, daemonR, deckR, barR;
    static final RectF[] deckBtnR = new RectF[3];
    static volatile int daemonMode;                               // tap the daemon line: daemons, weather, air and space weather
    float lyricH;
    java.util.ArrayList<Integer> digestList = new java.util.ArrayList<Integer>();   // the quiet ones in the digest, for Brain.digest                                                 // the lyric lines under the scrub bar (0 when none)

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


    /** the daemon line for the current mode; empty when there is nothing to say */
    String daemonText(HudRenderer.Data d) {
        int m = daemonMode % 3;
        if (m == 1) {
            StringBuilder b = new StringBuilder("WEATHER");
            if (!Float.isNaN(d.tempC)) b.append(" \u00B7 ").append(Math.round(d.tempC)).append("\u00B0");
            if (!Double.isNaN(d.cloud)) b.append(" \u00B7 CLOUD ").append(Math.round(d.cloud)).append(" %");
            return b.toString();
        }
        if (m == 2) {
            StringBuilder b = new StringBuilder("AIR");
            b.append(d.aqi >= 0 ? " \u00B7 AQI " + d.aqi : " \u00B7 AQI --");
            if (!Double.isNaN(d.kp)) b.append(String.format(Locale.US, " \u00B7 KP %.1f", d.kp));
            return b.toString();
        }
        String s = daemons();
        return s.isEmpty() ? "SYS NOMINAL" : s;
    }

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
        float ts = (wd - 3 * 8) / 4f;
        float noteH = (noteText() ? 100 : 64) + (replyOn() ? 30 : 0);   // taller with the message itself and the reply chips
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
                if (matters && !muted(i) && nowMs - w0 < 12 * 3600000L && w0 > bw) { bw = w0; best = i; }
            }
            st = new Object[]{"LATE \u00B7 AT HOME", best >= 0 ? (best < Link.nApp.length && !Link.nApp[best].isEmpty() ? Link.nApp[best] : label(Link.nPkg[best])) + ": " + (best < Link.nTitle.length ? Link.lockTitle(ctx, best) : "") : "nothing waiting", PAPER};
        } else if (sm == Situ.DRIVING) {
            String nx = d.calN > 0 && d.calB[0] > now ? d.calT[0] + " at " + hm(d, d.calB[0]) : Link.mediaActive() && Link.mTitle != null ? Link.mTitle : "eyes on the road";
            st = new Object[]{"DRIVING", nx, BLUE};
        }
        int layout = layout();
        boolean homeLay = layout != L_TILES;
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
        homeLayout = layout != L_TILES;
        if (layout != L_TILES) {                                  // the timeline or the terminal in place of the tiles and the notification card
            for (int i = 0; i < 4; i++) tileR[i] = null;
            noteR = null; noteShown = -1; noteList = new java.util.ArrayList<Integer>(); digestN = 0; replyR = new RectF[0];
            lay = c.saveLayerAlpha(0, 0, w, h, reveal(tilesTop + 40, clockY), Canvas.ALL_SAVE_FLAG);
            data(d, layout);
            float bottom = layout == L_TIMELINE ? timeline(c, d, x, wd, tilesTop, now) : layout == L_TERMINAL ? terminal(c, d, x, wd, tilesTop)
                    : layout == L_ONE ? one(c, d, x, wd, tilesTop, now) : dial(c, d, x, wd, tilesTop, now);
            c.restoreToCount(lay);
            areaR = new RectF(u(x), statusR != null ? statusR.top : u(tilesTop), u(x + wd), u(bottom));
            deckTop = bottom;
        } else {
        lay = c.saveLayerAlpha(0, 0, w, h, reveal(tilesTop + ts / 2, clockY), Canvas.ALL_SAVE_FLAG);
        // ---- live tiles: four slots (Settings > Lock > Metro tiles), "auto" follows the time of day; each tile flips
        //      between two faces on its own beat, or at once when tapped (TN-HUD pull-down service)
        float[] xs = {x, x + ts + 8, x + 2 * (ts + 8), x + 3 * (ts + 8)};
        // one thing once: the event the status line already names (with its countdown) doesn't get a tile as well, and a
        // kind isn't shown twice; such a slot takes the first other kind that has something to say
        boolean evUp = ((String) st[0]).startsWith("CALENDAR") || sm == Situ.MEETING || (sm == Situ.DRIVING && d.calN > 0 && d.calB[0] > now);
        int[] kinds = new int[4];
        for (int i = 0; i < 4; i++) kinds[i] = autoKind(i, d, now);   // no fixed slots: all four follow the moment (only the notification tile stays)
        for (int i = 0; i < 4; i++) if (kinds[i] == T_WX) sideWx = false;   // a weather tile: not beside the clock as well
        int[] spare = {T_STEPS, T_MOON, T_DARK, T_AURORA, T_CLOUD, T_WIND, T_BATT, T_ISS};
        for (int i = 0; i < 4; i++) {
            boolean dup = false;
            for (int j = 0; j < i; j++) if (kinds[j] == kinds[i]) dup = true;
            boolean same = evUp && (kinds[i] == T_EVENT || (kinds[i] == T_JOB && jobIsFirst(d, now)));
            if (!dup && !same) continue;
            for (int sk : spare) {
                boolean used = false;
                for (int j = 0; j < 4; j++) if (kinds[j] == sk) used = true;
                if (!used && (Integer) faces(d, sk, now)[4] != 0) { kinds[i] = sk; break; }   // colour 0: nothing to show
            }
        }
        // each tile flips between two sides; a side that repeats what another tile shows (the cloud tile's back is the
        // weather) is dropped, so the tile stays on its front: no data twice on the lock screen
        Object[][] fs = new Object[4][];
        for (int i = 0; i < 4; i++) fs[i] = faces(d, kinds[i], now);
        for (int i = 0; i < 4; i++) for (int j = 0; j < 4; j++) {
            if (i == j) continue;
            boolean backRepeats = String.valueOf(fs[i][2]).equals(String.valueOf(fs[j][0])) && String.valueOf(fs[i][3]).equals(String.valueOf(fs[j][1]))
                    || j < i && String.valueOf(fs[i][2]).equals(String.valueOf(fs[j][2])) && String.valueOf(fs[i][3]).equals(String.valueOf(fs[j][3]));
            if (backRepeats) { fs[i] = fs[i].clone(); fs[i][2] = fs[i][0]; fs[i][3] = fs[i][1]; }
        }
        for (int i = 0; i < 4; i++) {
            int kind = kinds[i];
            Object[] f = fs[i];
            live(c, xs[i], tilesTop, ts, i, (String) f[0], (String) f[1], (String) f[2], (String) f[3], (Integer) f[4]);
            long up = android.os.SystemClock.uptimeMillis();
            if (heat > 0 && rnd((int) (up / 1700) * 7 + i, 5) < heat * 0.4f && up % 1700 < 110) {   // running hot: a dark flicker
                p.setStyle(Paint.Style.FILL); p.setColor(0xA8000000); c.drawRect(u(xs[i]), u(tilesTop), u(xs[i] + ts), u(tilesTop + ts), p); schedule(30);
            } else if (heat > 0) schedule(1700 - up % 1700);
            tileR[i] = new RectF(u(xs[i]), u(tilesTop), u(xs[i] + ts), u(tilesTop + ts));
            tileKind[i] = kind;
        }

        c.restoreToCount(lay);
        lay = c.saveLayerAlpha(0, 0, w, h, reveal(tilesTop + ts + 40, clockY), Canvas.ALL_SAVE_FLAG);
        // ---- the newest notifications (TN-HUD Link), one at a time in a wide tile in the app's colour; slides to the
        //      next every 5 s; swipe it to step through, tap to open (after unlocking), hold to dismiss
        noteR = null;
        boolean notesOn = (prefs == null || prefs.getBoolean("lkNotes", true)) && sm != Situ.DRIVING;   // driving: no message text
        java.util.ArrayList<Integer> shown = new java.util.ArrayList<Integer>();
        if (notesOn && Link.live()) {
            boolean msgsOnly = prefs != null && prefs.getBoolean("lkNoteMsgs", false);
            int max = prefs == null ? 4 : Math.max(1, prefs.getInt("lkNoteN", 4));
            boolean dig = prefs == null || prefs.getBoolean("lkDigest", true);
            java.util.ArrayList<Integer> rest = new java.util.ArrayList<Integer>();
            digestRep = -1; digestN = 0; digestApps = "";
            for (int i = 0; i < Link.nKey.length; i++) {
                if (muted(i) || (msgsOnly && !(i < Link.nReply.length && Link.nReply[i]))) continue;
                boolean matters = (i < Link.nReply.length && Link.nReply[i]) || (i < Link.nImp.length && Link.nImp[i] >= 4);
                if (ctx != null && i < Link.nPkg.length && Learn.quietSender(ctx, Link.nPkg[i])) matters = false;   // learnt quiet: in the digest
                if (dig && !matters) rest.add(i);
                else if (shown.size() < max) shown.add(i);
            }
            if (stack()) {                                              // the stack holds them all: the important first, then the quiet ones
                java.util.ArrayList<Integer> all = new java.util.ArrayList<Integer>(shown); all.addAll(rest);
                shown.clear(); shown.addAll(all.subList(0, Math.min(200, all.size())));
                if (rest.size() > 0) {                                  // the digest line sums up the quiet ones
                    digestRep = -2; digestN = rest.size(); digestList = new java.util.ArrayList<Integer>(rest);
                    java.util.LinkedHashSet<String> apps = new java.util.LinkedHashSet<String>();
                    for (int r : rest) { String pk = r < Link.nPkg.length ? Link.nPkg[r] : ""; apps.add(r < Link.nApp.length && Link.nApp[r].length() > 0 && !Link.nApp[r].equals(pk) ? Link.nApp[r] : label(pk)); }
                    java.util.ArrayList<String> al = new java.util.ArrayList<String>(apps);
                    digestApps = android.text.TextUtils.join(", ", al.subList(0, Math.min(3, al.size()))) + (al.size() > 3 ? " +" + (al.size() - 3) : "");
                }
                rest.clear();
            }
            int room = max - shown.size();                              // the quiet ones each in their own tile while there is room;
            if (rest.size() <= room) { shown.addAll(rest); rest.clear(); }   // only what doesn't fit goes into the digest
            else if (room >= 2) { shown.addAll(rest.subList(0, room - 1)); rest = new java.util.ArrayList<Integer>(rest.subList(room - 1, rest.size())); }
            if (rest.size() == 1 && shown.size() < max) shown.add(rest.get(0));
            else if (rest.size() > 1) {                               // the digest: the quiet ones that didn't fit, in one card (or the stack's line), after the rest
                digestRep = stack() ? -2 : rest.get(0); digestN = rest.size(); digestList = new java.util.ArrayList<Integer>(rest);
                java.util.LinkedHashSet<String> apps = new java.util.LinkedHashSet<String>();
                for (int r : rest) { String pk = r < Link.nPkg.length ? Link.nPkg[r] : ""; apps.add(r < Link.nApp.length && Link.nApp[r].length() > 0 && !Link.nApp[r].equals(pk) ? Link.nApp[r] : label(pk)); }
                java.util.ArrayList<String> al = new java.util.ArrayList<String>(apps);
                digestApps = android.text.TextUtils.join(", ", al.subList(0, Math.min(3, al.size()))) + (al.size() > 3 ? " +" + (al.size() - 3) : "");
                if (!stack()) { if (shown.size() >= max) shown.remove(shown.size() - 1); shown.add(digestRep); }
            }
        }
        noteList = shown;
        long newest = 0; int ni = -1;                              // shard drop: the newest notification, if it just came in
        for (int i = 0; i < Link.nWhen.length && i < Link.nKey.length; i++) if (Link.nWhen[i] > newest) { newest = Link.nWhen[i]; ni = i; }
        if (peekAt > peekDone && up0 - peekAt < 1500 && ni >= 0 && shown.contains(ni) && System.currentTimeMillis() - newest < 6 * 3600000L) {   // raised: the newest drops in again
            peekDone = peekAt; shardKey = Link.nKey[ni]; shardAt = up0;
            noteSel = shown.indexOf(ni); noteSelUntil = up0 + 3000;
        }
        if (lockSeen < 0) lockSeen = newest;
        else if (newest > lockSeen) {
            lockSeen = newest;
            if (System.currentTimeMillis() - newest < 20000 && shown.contains(ni) && (prefs == null || prefs.getBoolean("lkShard", true)) && !(ctx != null && ni < Link.nPkg.length && Learn.quietSender(ctx, Link.nPkg[ni]))) {
                shardKey = Link.nKey[ni]; shardAt = up0;
                noteSel = shown.indexOf(ni); noteSelUntil = up0 + 15000;   // the tile then shows this one
            }
        }
        float notesH = 0;
        if (!shown.isEmpty() && stack()) {                            // the stack: one card at a time, every notification in it; swipe sideways for the next or the last (it wraps round)
            int n = shown.size();
            long upS = android.os.SystemClock.uptimeMillis();
            boolean manual = upS < noteSelUntil && noteSel >= 0;
            int front = manual ? noteSel % n : 0;                     // left alone, the newest important one is on top
            float ny = tilesTop + ts + 12;
            int fi = shown.get(front);
            noteShown = fi;
            float nh0 = noteHeight(fi);
            note(c, fi, x, ny, wd, nh0, n > 1 ? (front + 1) + "/" + n : null);
            replyR = new RectF[0];
            if (replyOn()) chips(c, fi, x, ny, wd, nh0, MetroIcons.on(colourOf(i0(fi))));
            notesH = nh0;
            long sa = up0 - shardAt;
            if (shardKey != null && sa < 2300) {
                int si = -1; for (int i = 0; i < Link.nKey.length; i++) if (shardKey.equals(Link.nKey[i])) { si = i; break; }
                if (si >= 0) shard(c, si, x, ny, wd, nh0, sa);
            } else shardKey = null;
            noteR = new RectF(u(x), u(ny), u(x + wd), u(ny + notesH));
            if (manual) schedule(1000);
        } else if (!shown.isEmpty()) {
            int n = shown.size();
            long up = android.os.SystemClock.uptimeMillis(), slot = 8000, ph = up % slot;
            int auto = (int) ((up / slot) % n);
            boolean manual = up < noteSelUntil && noteSel >= 0;
            int pos = manual ? noteSel % n : auto, nxt = (pos + 1) % n;
            float v = !manual && n > 1 && ph > slot - 400 ? (ph - (slot - 400)) / 400f : 0;
            v = v * v * (3 - 2 * v);
            schedule(manual ? 1000 : n > 1 ? (v > 0 ? 40 : slot - 400 - ph) : 1000);
            noteShown = shown.get(pos);
            float ny = tilesTop + ts + 12, nh = Math.max(noteHeight(shown.get(pos)), n > 1 ? noteHeight(shown.get(nxt)) : 0);
            notesH = nh;
            int k = c.save();
            c.clipRect(u(x), u(ny), u(x + wd), u(ny + nh));
            note(c, shown.get(pos), x, ny - v * (nh + 8), wd, nh, n > 1 ? (pos + 1) + "/" + n : null);
            replyR = new RectF[0];
            if (replyOn() && v == 0) { int ci = shown.get(pos); chips(c, ci, x, ny, wd, nh, MetroIcons.on(colourOf(i0(ci)))); }
            if (v > 0) note(c, shown.get(nxt), x, ny + (1 - v) * (nh + 8), wd, nh, (nxt + 1) + "/" + n);
            c.restoreToCount(k);
            long sa = up0 - shardAt;
            if (shardKey != null && sa < 2300) {
                int si = -1; for (int i = 0; i < Link.nKey.length; i++) if (shardKey.equals(Link.nKey[i])) { si = i; break; }
                if (si >= 0) shard(c, si, x, ny, wd, nh, sa);
            } else shardKey = null;
            noteR = new RectF(u(x), u(ny), u(x + wd), u(ny + nh));
        } else noteShown = -1;
        areaR = new RectF(u(x), statusR != null ? statusR.top : u(tilesTop), u(x + wd), u(tilesTop + ts + 12 + (notesH > 0 ? notesH : noteH)));   // the status line too: hold it for the owner card

        c.restoreToCount(lay);
        deckTop = tilesTop + ts + 12 + (noteShown >= 0 ? notesH : 0);
        }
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
        daemonR = null; deckR = null; barR = null;
        float lowTop = base + 40;
        if (!homeLay && (prefs == null || prefs.getBoolean("lkDaemon", true))) {   // tap it: daemons, weather, air and space weather
            String dl = daemonText(d);
            text(c, fit(dl, 10, mono, wd - 28), x, base + 54, 10, mono, Metro.ACCENT, Paint.Align.LEFT, true);   // room for "1/3"
            text(c, (daemonMode % 3 + 1) + "/3", x + wd, base + 54, 9, mono, DIM, Paint.Align.RIGHT, false);
            daemonR = new RectF(u(x), u(base + 40), u(x + wd), u(base + 60));
            yo = 16;
        }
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
        digestR = null;
        if (stack() && digestN > 0) {                                 // the stack's overflow: one line on the right, above the devices; tap for the panel
            String dl = "+" + digestN + " QUIET \u00B7 " + digestApps.toUpperCase(Locale.getDefault());
            String said = Brain.digest(ctx, digestList);                // the on-device model's sentence for them, when switched on
            if (said != null) {
                text(c, fit("+" + digestN + " QUIET", 9, mono, wd * 0.9f), x + wd, lowBot + 14, 9, mono, DIM, Paint.Align.RIGHT, true);
                p.setTypeface(regular); p.setTextSize(u(11));
                java.util.ArrayList<String> ln = new java.util.ArrayList<String>();
                StringBuilder cur = new StringBuilder();
                for (String w : said.split(" ")) {                         // two lines at most, right-aligned
                    String tr = cur.length() == 0 ? w : cur + " " + w;
                    if (p.measureText(tr) / k > wd * 0.9f && cur.length() > 0) { ln.add(cur.toString()); cur = new StringBuilder(w); if (ln.size() == 2) break; }
                    else cur = new StringBuilder(tr);
                }
                if (ln.size() < 2 && cur.length() > 0) ln.add(cur.toString());
                for (int li = 0; li < ln.size(); li++) text(c, fit(ln.get(li), 11, regular, wd * 0.9f), x + wd, lowBot + 30 + li * 15, 11, regular, SUB, Paint.Align.RIGHT, false);
                digestR = new RectF(u(x + wd * 0.1f), u(lowBot), u(x + wd), u(lowBot + 24 + ln.size() * 15));
                lowBot += 16 + ln.size() * 15;
            } else {
                text(c, fit(dl, 9, mono, wd * 0.9f), x + wd, lowBot + 14, 9, mono, DIM, Paint.Align.RIGHT, true);
                digestR = new RectF(u(x + wd * 0.3f), u(lowBot), u(x + wd), u(lowBot + 22));
                lowBot += 16;
            }
        }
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

    // ---- the lock's layout (pref lkLayout): the tiles, or the home's timeline, terminal or dial drawn here; 0 follows
    //      the home (Settings > Look > Home)
    static final int L_HOME = 0, L_TILES = 1, L_TIMELINE = 2, L_TERMINAL = 3, L_DIAL = 4, L_ONE = 5;
    static final int H_OPEN = 0, H_PEEK = 1;                      // what a line does when tapped: open (after the unlock), or show its detail here
    static volatile RectF[] homeR = new RectF[0];                 // the timeline's, terminal's or dial's tap areas, what each does, and its Runnable
    static volatile int[] homeKind = new int[0];
    static volatile boolean homeLayout;                           // the lock shows the timeline, the terminal or the dial (a sideways swipe steps the view)
    static volatile Runnable[] homeOpen = new Runnable[0];

    int layout() {
        int l = prefs == null ? L_HOME : prefs.getInt("lkLayout", L_HOME);
        if (l != L_HOME) return l;
        int hs = prefs == null ? MetroStart.HOME_TIMELINE : prefs.getInt("homeStyle", MetroStart.HOME_TIMELINE);
        return hs == MetroStart.HOME_TERMINAL ? L_TERMINAL : hs == MetroStart.HOME_DIAL ? L_DIAL : hs == MetroStart.HOME_ONE ? L_ONE : L_TIMELINE;
    }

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
    static volatile int dataView = -1, dataLayout = -1;
    static volatile long dataAt;
    static volatile boolean building;
    static android.os.Handler worker;

    void data(HudRenderer.Data d, final int layout) {
        final int v = lockViewNow();
        long up = android.os.SystemClock.uptimeMillis();
        if (building || (v == dataView && layout == dataLayout && up - dataAt < 15000)) return;
        building = true; dataAt = up;
        final android.content.Context c = ctx; final HudRenderer.Data d0 = d;
        synchronized (MetroLock.class) {
            if (worker == null) { android.os.HandlerThread ht = new android.os.HandlerThread("tnhud-lockdata", android.os.Process.THREAD_PRIORITY_BACKGROUND); ht.start(); worker = new android.os.Handler(ht.getLooper()); }
        }
        worker.post(new Runnable() { public void run() {
            try {
                if (layout == L_TERMINAL || layout == L_ONE) rowsC = HomeViews.rows(c, MetroStart.self, d0, v);
                if (layout != L_TERMINAL) itemsC = HomeViews.items(c, MetroStart.self, d0, v);
                dataView = v; dataLayout = layout;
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
        kickNow();
    }

    static volatile String[] homeKeys = new String[0];

    /** The timeline on the lock: an axis with NOW on it, the last two things behind you dim above it and what is next below,
     *  each at its time (a dot on the axis in its colour; the sun, the rain, the sky and when to leave as slim lines; a task
     *  fitted into free time as a dashed ghost). Returns its bottom. */
    float timeline(Canvas c, HudRenderer.Data d, float x, float wd, float top, long now) {
        if (ctx == null) return top;
        java.util.ArrayList<HomeData.Item> all = itemsC;
        int first = 0;
        while (first < all.size() && all.get(first).at < now) first++;
        int from = Math.max(0, first - 2);
        java.util.ArrayList<RectF> rs = new java.util.ArrayList<RectF>(); java.util.ArrayList<Runnable> op = new java.util.ArrayList<Runnable>();
        float ax = x + 52, tx = ax + 16, tw = x + wd - tx, y = top + 6;
        float limit = top + 300;                                  // room for the deck under it
        viewHead(c, x, wd, y + 8, "TIMELINE");
        y += 22;
        float axisTop = y - 4;
        boolean nowDrawn = false;
        for (int i = from; i <= all.size(); i++) {
            if (!nowDrawn && (i == first || i == all.size())) {       // the NOW line between what is behind and what is ahead
                nowDrawn = true;
                y += 6;
                text(c, "NOW " + hm(d, now), x, y + 10, 10, mono, Metro.ACCENT, Paint.Align.LEFT, true);
                p.setStyle(Paint.Style.FILL); p.setColor(Metro.ACCENT);
                c.drawRect(u(x + 78), u(y + 6), u(x + wd), u(y + 7.5f), p);
                y += 22;
            }
            if (i == all.size()) break;
            HomeData.Item it = all.get(i);
            boolean slim = HomeData.slim(it.kind), past = it.at < now, ghost = it.kind == HomeData.PLAN;
            float rh = slim ? 22 : it.sub.isEmpty() ? 30 : 44;
            if (y + rh > limit) break;
            int col = past || it.done ? DIM : ghost ? SUB : TEXT;
            text(c, hm(d, it.at), ax - 12, y + 14, 11, mono, past ? DIM : SUB, Paint.Align.RIGHT, false);
            p.setColor(past ? alpha(it.col, 0.45f) : it.col);
            if (ghost) { p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(u(1.2f)); }
            else p.setStyle(Paint.Style.FILL);
            c.drawCircle(u(ax), u(y + 10), u(slim ? 2.5f : 4), p);
            p.setStyle(Paint.Style.FILL);
            if (slim) text(c, fit(it.title + (it.sub.isEmpty() ? "" : " \u00b7 " + it.sub), 12, mono, tw), tx, y + 14, 12, mono, past ? DIM : it.kind == HomeData.LEAVE ? it.col : SUB, Paint.Align.LEFT, false);
            else {
                text(c, fit(it.title, 18, light, tw), tx, y + 17, 18, light, col, Paint.Align.LEFT, false);
                if (!it.sub.isEmpty()) text(c, fit(it.sub, 10, mono, tw), tx, y + 33, 10, mono, past ? DIM : it.due ? RED : SUB, Paint.Align.LEFT, false);
            }
            rs.add(new RectF(u(x), u(y - 2), u(x + wd), u(y + rh - 2))); op.add(it.open);
            y += rh;
        }
        p.setStyle(Paint.Style.FILL); p.setColor(LINE);              // the axis
        c.drawRect(u(ax - 0.5f), u(axisTop), u(ax + 0.5f), u(y), p);
        if (all.isEmpty()) { text(c, building ? "reading the day\u2026" : "nothing on", tx, y + 14, 12, mono, DIM, Paint.Align.LEFT, false); y += 22; }
        setHome(rs, op, null, null);
        schedule(60000 - now % 60000);                            // NOW moves on the minute
        return y + 8;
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
    float terminal(Canvas c, HudRenderer.Data d, float x, float wd, float top) { return terminal(c, d, x, wd, top, 300, true); }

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
    float dial(Canvas c, HudRenderer.Data d, float x, float wd, float top, long now) { return dial(c, d, x, wd, top, now, 118, "DIAL"); }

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
