package com.tokyonight.hud.live;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Typeface;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.Locale;
import java.util.Map;

/**
 * The lock screen in the Metro look (pref lkLook = 1), drawn by HudRenderer in place of its HUD lock scene:
 * a dim panorama word, one "detailed status" line (motion, storm, aurora, pass overhead, next event or weather),
 * a row of live mini tiles (weather, aurora, next ISS pass, battery), unread squares per app (TN-HUD Link),
 * the playing track, and a big light clock with the date at the bottom left. Mostly static, so the wallpaper
 * redraws it once a second instead of 20 times. Sizes are in units of a 390-wide phone (the design boards).
 */
final class MetroLock implements HudRenderer.LockPainter {
    static final int TEXT = 0xFFC0CAF5, DIM = 0xFF737AA2, SUB = 0xFFA9B1D6, LINE = 0xFF3B4261, RULE = 0xFF1F2335,
            ACCENT = 0xFF7DCFFF, RED = 0xFFF7768E, GREEN = 0xFF9ECE6A, YELLOW = 0xFFE0AF68, PURPLE = 0xFFBB9AF7,
            BLUE = 0xFF7AA2F7, ORANGE = 0xFFFF9E64, TILE_BG = 0xFF0B0E17, EMPTY_BG = 0xFF05070D;

    final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.SUBPIXEL_TEXT_FLAG);
    final Path path = new Path();
    final RectF r = new RectF();
    Typeface light = Typeface.DEFAULT, regular = Typeface.DEFAULT, semi = Typeface.DEFAULT_BOLD, mono = Typeface.MONOSPACE;
    float k = 1, w, h;                                            // k = px per design unit (390 units across)

    /** loads Chakra Petch and Share Tech Mono from the app's assets */
    static MetroLock create(android.content.Context c) {
        MetroShade.fonts(c);
        MetroLock m = new MetroLock();
        m.ctx = c.getApplicationContext() != null ? c.getApplicationContext() : c;
        Typeface mono = null;
        try { mono = Typeface.createFromAsset(c.getAssets(), "ShareTechMono-Regular.ttf"); } catch (Exception ignored) { }
        m.setTypefaces(MetroShade.light, MetroShade.regular, MetroShade.semi, mono);
        return m;
    }

    android.content.Context ctx;
    int colourOf(String pkg) { return ctx == null ? Metro.colourFor(pkg) : MetroIcons.colour(ctx, pkg); }

    void setTypefaces(Typeface l, Typeface r0, Typeface s, Typeface m) {
        if (l != null) light = l; if (r0 != null) regular = r0; if (s != null) semi = s; if (m != null) mono = m;
    }

    void size(int pw, int ph) { w = pw; h = ph; k = pw / 390f; }

    float u(float v) { return v * k; }

    void text(Canvas c, String s, float x, float y, float size, Typeface tf, int col, Paint.Align a, boolean bold) {
        p.setStyle(Paint.Style.FILL); p.setTypeface(tf); p.setTextSize(u(size)); p.setColor(col); p.setTextAlign(a); p.setFakeBoldText(bold);
        c.drawText(s, u(x), u(y), p);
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
        return d.h24 ? String.format(Locale.US, "%02d:%02d", c.get(Calendar.HOUR_OF_DAY), c.get(Calendar.MINUTE))
                : String.format(Locale.US, "%d:%02d", (c.get(Calendar.HOUR) + 11) % 12 + 1, c.get(Calendar.MINUTE));
    }

    static boolean sameDay(long a, long b) {
        Calendar x = Calendar.getInstance(), y = Calendar.getInstance(); x.setTimeInMillis(a); y.setTimeInMillis(b);
        return x.get(Calendar.YEAR) == y.get(Calendar.YEAR) && x.get(Calendar.DAY_OF_YEAR) == y.get(Calendar.DAY_OF_YEAR);
    }

    /** "detailed status": the one thing worth knowing now; {label, text, colour} */
    Object[] status(HudRenderer.Data d, long clock) {
        long now = d.wallMs;
        if (d.alertLeft > 0) return new Object[]{"MOTION", "picked up after lying still", (clock / 300) % 2 == 0 ? RED : YELLOW};
        if (d.scG >= 1) return new Object[]{"SPACE WEATHER \u00B7 G" + d.scG, "geomagnetic storm in progress", d.scG >= 3 ? PURPLE : YELLOW};
        if (d.aur == 2) return new Object[]{"AURORA \u00B7 GO", "look north" + (Double.isNaN(d.kp) ? "" : String.format(Locale.US, ", kp %.1f", d.kp)), GREEN};
        for (int i = 0; i < 3; i++) {
            Sat.Pass ps = d.pass[i];
            if (ps != null && now >= ps.visStart - 180000L && now <= ps.visEnd + 60000L)
                return new Object[]{HudRenderer.PNAMES[i] + " \u00B7 OVERHEAD", String.format(Locale.US, "max %.0f\u00B0, %s to %s", ps.maxEl,
                        Sat.compass(ps.azVisStart), Sat.compass(ps.azVisEnd)).toLowerCase(Locale.US), ACCENT};
        }
        if (d.calN > 0 && d.calT[0] != null) {
            long b = d.calB[0];
            String when = d.calAll[0] ? (b <= now || sameDay(b, now) ? "today" : sameDay(b, now + 86400000L) ? "tomorrow" : new java.text.SimpleDateFormat("EEEE", Locale.getDefault()).format(new java.util.Date(b)).toLowerCase(Locale.getDefault())) + ", all day"
                    : b <= now ? "now, until " + hm(d, d.calE[0])
                    : (sameDay(b, now) ? "today " : sameDay(b, now + 86400000L) ? "tomorrow " : "") + hm(d, b)
                      + ((b - now) < 3600000L ? " \u00B7 in " + Math.max(1, (b - now) / 60000) + " min" : "");
            return new Object[]{"CALENDAR \u00B7 " + when.toUpperCase(Locale.getDefault()), d.calT[0].isEmpty() ? "(no title)" : d.calT[0], ORANGE};
        }
        if (!Float.isNaN(d.wxTemp)) return new Object[]{"WEATHER" + (d.wxCity != null ? " \u00B7 " + d.wxCity.toUpperCase(Locale.getDefault()) : ""),
                MetroStart.wmo(d.wxCode) + (Float.isNaN(d.wxHi) ? "" : String.format(Locale.US, ", high %.0f\u00B0 low %.0f\u00B0", d.wxHi, d.wxLo)), BLUE};
        return new Object[]{"LOCKED", "nothing new", DIM};
    }

    /** mini tile: solid colour, black text (or dark with a hairline when there is nothing to show) */
    void tile(Canvas c, float x, float y, float s, String big, String lab, int col, boolean cut) {
        boolean on = col != 0;
        path.reset();
        float cc = cut ? 10 : 0;
        path.moveTo(u(x), u(y)); path.lineTo(u(x + s - cc), u(y)); path.lineTo(u(x + s), u(y + cc)); path.lineTo(u(x + s), u(y + s)); path.lineTo(u(x), u(y + s)); path.close();
        p.setStyle(Paint.Style.FILL); p.setColor(on ? col : TILE_BG); c.drawPath(path, p);
        if (!on) { p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(Math.max(1, u(1))); p.setColor(LINE); c.drawPath(path, p); }
        int fg = on ? 0xFF000000 : TEXT;
        text(c, fit(big, 30, light, s - 14), x + 8, y + 34, 30, light, fg, Paint.Align.LEFT, false);
        text(c, fit(lab, 10, mono, s - 14), x + 8, y + s - 8, 10, mono, fg, Paint.Align.LEFT, true);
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

    /** a mini tile with two faces that flips about its middle every 8 s (its own phase) */
    void live(Canvas c, float x, float y, float s, long clock, int i, String bigA, String labA, String bigB, String labB, int col) {
        long period = 8000, t = (clock + i * 1700L) % period, flip = 420;
        long half = period / 2;
        float v; boolean b;
        if (t < half - flip) { v = 0; b = false; schedule(half - flip - t); }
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
    void note(Canvas c, int i, float x, float y, float w, float h) {
        String pkg = i < Link.nPkg.length ? Link.nPkg[i] : "";
        String app = i < Link.nApp.length && Link.nApp[i].length() > 0 ? Link.nApp[i] : appName(pkg);
        int cnt = 0; for (String p0 : Link.nPkg) if (pkg.equals(p0)) cnt++;
        int col = colourOf(pkg), fg = MetroIcons.on(col);
        p.setStyle(Paint.Style.FILL); p.setColor(col);
        c.drawRect(u(x), u(y), u(x + w), u(y + h), p);
        long at = i < Link.nWhen.length ? Link.nWhen[i] : 0;
        String head = app.toUpperCase(Locale.getDefault()) + (cnt > 1 ? " \u00B7 " + cnt : "") + (at > 0 ? " \u00B7 " + hmMs(at) : "");
        text(c, fit(head, 10, mono, w - 24), x + 12, y + 20, 10, mono, fg, Paint.Align.LEFT, true);
        String title = i < Link.nTitle.length && Link.nTitle[i].length() > 0 ? Link.nTitle[i] : "new notification";
        text(c, fit(title, 20, light, w - 24), x + 12, y + 48, 20, light, fg, Paint.Align.LEFT, false);
    }

    String hmMs(long ms) {
        Calendar k = Calendar.getInstance(); k.setTimeInMillis(ms);
        return String.format(Locale.US, "%02d:%02d", k.get(Calendar.HOUR_OF_DAY), k.get(Calendar.MINUTE));
    }

    public void draw(Canvas c, long clock, HudRenderer.Data d) {
        next = 1000;
        size(c.getWidth(), c.getHeight());
        long now = d.wallMs;
        float H = h / k;                                          // screen height in design units
        float x = 16, wd = 358;
        // One UI's keyguard owns the top (status bar, notification cards) and the bottom (shortcuts, charging
        // text, unlock hint), so everything here is anchored to the clock at 70 % of the height and kept free
        // of what the system already shows: no battery (status bar), no alarm (Samsung Clock registers its
        // bedtime reminder as the "next alarm", which would show a wrong wake time), no unlock hint.

        // ---- panorama word, bleeding off the left edge (decoration; notification cards may cover it)
        text(c, "locked", -6, 132, 128, light, RULE, Paint.Align.LEFT, false);

        float base = H * 0.70f;                                   // clock baseline
        float ts = (wd - 3 * 8) / 4f;
        float tilesTop = base - 82 - 14 - 64 - 12 - ts;            // tiles, then the notification tile, then the clock

        // ---- detailed status, above the tiles
        Object[] st = status(d, clock);
        ArrayList<String> L = wrap((String) st[1], 30, light, wd, 2);
        float lastBase = tilesTop - 16;
        float labBase = lastBase - (L.size() - 1) * 34 - 34;
        text(c, fit((String) st[0], 11, mono, wd), x, labBase, 11, mono, (Integer) st[2], Paint.Align.LEFT, true);
        for (int i = 0; i < L.size(); i++) text(c, L.get(i), x, labBase + 34 + i * 34, 30, light, TEXT, Paint.Align.LEFT, false);

        // ---- live tiles: a day set (weather, cloud, darkness at, next pass) or a night set (aurora, cloud, darkness,
        //      next pass); each tile flips between two faces on its own beat, so the row keeps moving
        boolean daytime = isDay(d);
        String wx = Float.isNaN(d.wxTemp) ? "--\u00B0" : String.format(Locale.US, "%.0f\u00B0", d.wxTemp).replace('-', '\u2212');
        String sky = Float.isNaN(d.wxTemp) ? "WEATHER" : MetroStart.wmo(d.wxCode).toUpperCase(Locale.getDefault());
        String hilo = Float.isNaN(d.wxHi) ? wx : String.format(Locale.US, "%.0f\u00B0/%.0f\u00B0", d.wxHi, d.wxLo).replace('-', '\u2212');
        String kp = Double.isNaN(d.kp) ? "--" : String.format(Locale.US, "%.1f", d.kp);
        String av = d.aur == 2 ? "GO" : d.aur == 1 ? "MAYBE" : d.aur == 0 ? "NO" : "--";
        String bz = Double.isNaN(d.bz) ? "--" : String.format(Locale.US, "%.1f", d.bz).replace('-', '\u2212');
        boolean cl = !Double.isNaN(d.cloud);
        String[] dk = darkness(d);
        Sat.Pass iss = d.pass[0], css = d.pass[1];
        boolean issOk = iss != null && iss.visEnd > now, cssOk = css != null && css.visEnd > now;
        float x1 = x + ts + 8, x2 = x + 2 * (ts + 8), x3 = x + 3 * (ts + 8);
        if (daytime) {
            live(c, x, tilesTop, ts, clock, 0, wx, sky, hilo, "HIGH / LOW", Float.isNaN(d.wxTemp) ? 0 : BLUE);
            live(c, x1, tilesTop, ts, clock, 1, cl ? String.format(Locale.US, "%.0f%%", d.cloud) : "--", "CLOUD",
                    Float.isNaN(d.wxWind) ? "--" : String.format(Locale.US, "%.0f", d.wxWind), "WIND M/S", cl ? 0xFF565F89 : 0);
            live(c, x2, tilesTop, ts, clock, 2, dk[0], dk[1], dk[2], dk[3], PURPLE);
        } else {
            live(c, x, tilesTop, ts, clock, 0, kp, "AURORA \u00B7 " + av, bz, "BZ NT", d.aur == 2 ? GREEN : Double.isNaN(d.kp) ? 0 : PURPLE);
            live(c, x1, tilesTop, ts, clock, 1, cl ? String.format(Locale.US, "%.0f%%", d.cloud) : "--", "CLOUD", wx, sky, cl ? (d.cloud < 30 ? GREEN : 0xFF565F89) : 0);
            live(c, x2, tilesTop, ts, clock, 2, dk[0], dk[1], dk[2], dk[3], 0xFF3D59A1);
        }
        live(c, x3, tilesTop, ts, clock, 3, issOk ? hm(d, iss.visStart) : "--", issOk ? String.format(Locale.US, "ISS \u00B7 %.0f\u00B0", iss.maxEl) : "ISS",
                cssOk ? hm(d, css.visStart) : "--", "TIANGONG", issOk ? ACCENT : 0);

        // ---- the newest notifications (TN-HUD Link), one at a time in a wide tile in the app's colour: app, count, time
        //      and title (no message text on the lock screen); slides to the next every 5 s
        if (Link.live() && Link.nKey.length > 0) {
            int n = Math.min(4, Link.nKey.length);
            long slot = 5000, ph = clock % slot;
            int idx = (int) ((clock / slot) % n), nxt = (idx + 1) % n;
            float v = n > 1 && ph > slot - 400 ? (ph - (slot - 400)) / 400f : 0;
            v = v * v * (3 - 2 * v);
            schedule(n > 1 ? (v > 0 ? 40 : slot - 400 - ph) : 1000);
            float ny = tilesTop + ts + 12, nh = 64;
            int k = c.save();
            c.clipRect(u(x), u(ny), u(x + wd), u(ny + nh));
            note(c, idx, x, ny - v * (nh + 8), wd, nh);
            if (v > 0) note(c, nxt, x, ny + (1 - v) * (nh + 8), wd, nh);
            c.restoreToCount(k);
        }

        // ---- clock, day and date, then the playing track
        Calendar cal = Calendar.getInstance(); cal.setTimeInMillis(now);
        String time = d.h24 ? String.format(Locale.US, "%02d:%02d", cal.get(Calendar.HOUR_OF_DAY), cal.get(Calendar.MINUTE))
                : String.format(Locale.US, "%d:%02d", (cal.get(Calendar.HOUR) + 11) % 12 + 1, cal.get(Calendar.MINUTE));
        text(c, time, x - 4, base, 104, light, TEXT, Paint.Align.LEFT, false);
        String day = new java.text.SimpleDateFormat("EEEE", Locale.getDefault()).format(cal.getTime()).toLowerCase(Locale.getDefault());
        String date = new java.text.SimpleDateFormat("d MMMM", Locale.getDefault()).format(cal.getTime()).toLowerCase(Locale.getDefault());
        text(c, day, x, base + 34, 28, light, TEXT, Paint.Align.LEFT, false);
        p.setTypeface(light); p.setTextSize(u(28));
        text(c, date, x + p.measureText(day + " ") / k, base + 34, 28, light, DIM, Paint.Align.LEFT, false);
        if (Link.mediaActive() && Link.mTitle != null) {
            String tr = (Link.mState == 3 ? "playing \u00B7 " : "paused \u00B7 ") + Link.mTitle + (Link.mArtist != null ? " \u00B7 " + Link.mArtist : "");
            text(c, fit(tr, 13, regular, wd), x, base + 62, 13, regular, SUB, Paint.Align.LEFT, false);
            if (Link.mDur > 0) {
                long pos = Link.mPos + (Link.mState == 3 && Link.mPosAt > 0 ? (long) ((android.os.SystemClock.elapsedRealtime() - Link.mPosAt) * Link.mSpeed) : 0);
                float f = Math.max(0, Math.min(1, pos / (float) Link.mDur));
                p.setStyle(Paint.Style.FILL);
                p.setColor(LINE); c.drawRect(u(x), u(base + 70), u(x + wd), u(base + 72), p);
                p.setColor(ACCENT); c.drawRect(u(x), u(base + 70), u(x + wd * f), u(base + 72), p);
            }
        }
        d.lockFrameMs = next;
        if (d.alertLeft > 0 && (clock / 300) % 2 == 0) {
            p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(u(3)); p.setColor(RED);
            c.drawRect(u(2), u(2), w - u(2), h - u(2), p);
            p.setStyle(Paint.Style.FILL);
        }
    }

    /** an app's name for its square: the newest notification's app label, else the last package segment */
    static String appName(String pkg) {
        for (int i = 0; i < Link.nPkg.length && i < Link.nApp.length; i++) if (pkg.equals(Link.nPkg[i]) && Link.nApp[i].length() > 0) return Link.nApp[i];
        int dot = pkg.lastIndexOf('.');
        return dot >= 0 ? pkg.substring(dot + 1) : pkg;
    }
}
