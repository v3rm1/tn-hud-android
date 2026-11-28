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
        for (int i = s.length() - 1; i > 0; i--) { String t = s.substring(0, i) + "…"; if (p.measureText(t) <= u(maxW)) return t; }
        return "…";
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
        if (d.scG >= 1) return new Object[]{"SPACE WEATHER · G" + d.scG, "geomagnetic storm in progress", d.scG >= 3 ? PURPLE : YELLOW};
        if (d.aur == 2) return new Object[]{"AURORA · GO", "look north" + (Double.isNaN(d.kp) ? "" : String.format(Locale.US, ", kp %.1f", d.kp)), GREEN};
        for (int i = 0; i < 3; i++) {
            Sat.Pass ps = d.pass[i];
            if (ps != null && now >= ps.visStart - 180000L && now <= ps.visEnd + 60000L)
                return new Object[]{HudRenderer.PNAMES[i] + " · OVERHEAD", String.format(Locale.US, "max %.0f°, %s to %s", ps.maxEl,
                        Sat.compass(ps.azVisStart), Sat.compass(ps.azVisEnd)).toLowerCase(Locale.US), ACCENT};
        }
        if (d.calN > 0 && d.calT[0] != null) {
            long b = d.calB[0];
            String when = d.calAll[0] ? (b <= now || sameDay(b, now) ? "today" : sameDay(b, now + 86400000L) ? "tomorrow" : new java.text.SimpleDateFormat("EEEE", Locale.getDefault()).format(new java.util.Date(b)).toLowerCase(Locale.getDefault())) + ", all day"
                    : b <= now ? "now, until " + hm(d, d.calE[0])
                    : (sameDay(b, now) ? "today " : sameDay(b, now + 86400000L) ? "tomorrow " : "") + hm(d, b)
                      + ((b - now) < 3600000L ? " · in " + Math.max(1, (b - now) / 60000) + " min" : "");
            return new Object[]{"CALENDAR · " + when.toUpperCase(Locale.getDefault()), d.calT[0].isEmpty() ? "(no title)" : d.calT[0], ORANGE};
        }
        if (!Float.isNaN(d.wxTemp)) return new Object[]{"WEATHER" + (d.wxCity != null ? " · " + d.wxCity.toUpperCase(Locale.getDefault()) : ""),
                MetroStart.wmo(d.wxCode) + (Float.isNaN(d.wxHi) ? "" : String.format(Locale.US, ", high %.0f° low %.0f°", d.wxHi, d.wxLo)), BLUE};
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

    public void draw(Canvas c, long clock, HudRenderer.Data d) {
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
        float sqTop = base - 132, tilesTop = sqTop - 14 - ts;

        // ---- detailed status, above the tiles
        Object[] st = status(d, clock);
        ArrayList<String> L = wrap((String) st[1], 30, light, wd, 2);
        float lastBase = tilesTop - 16;
        float labBase = lastBase - (L.size() - 1) * 34 - 34;
        text(c, fit((String) st[0], 11, mono, wd), x, labBase, 11, mono, (Integer) st[2], Paint.Align.LEFT, true);
        for (int i = 0; i < L.size(); i++) text(c, L.get(i), x, labBase + 34 + i * 34, 30, light, TEXT, Paint.Align.LEFT, false);

        // ---- live mini tiles: weather, aurora, next ISS pass, cloud cover
        String wx = Float.isNaN(d.wxTemp) ? "--\u00B0" : String.format(Locale.US, "%.0f\u00B0", d.wxTemp).replace('-', '\u2212');
        tile(c, x, tilesTop, ts, wx, Float.isNaN(d.wxTemp) ? "WEATHER" : MetroStart.wmo(d.wxCode).toUpperCase(Locale.getDefault()), Float.isNaN(d.wxTemp) ? 0 : BLUE, false);
        String kp = Double.isNaN(d.kp) ? "--" : String.format(Locale.US, "%.1f", d.kp);
        String av = d.aur == 2 ? "GO" : d.aur == 1 ? "MAYBE" : d.aur == 0 ? "NO" : "--";
        tile(c, x + ts + 8, tilesTop, ts, kp, "AURORA \u00B7 " + av, d.aur == 2 ? GREEN : Double.isNaN(d.kp) ? 0 : PURPLE, d.aur == 2);
        Sat.Pass iss = d.pass[0];
        boolean issOk = iss != null && iss.visEnd > now;
        tile(c, x + 2 * (ts + 8), tilesTop, ts, issOk ? hm(d, iss.visStart) : "--", issOk ? String.format(Locale.US, "ISS \u00B7 %.0f\u00B0", iss.maxEl) : "ISS", issOk ? ACCENT : 0, false);
        boolean cl = !Double.isNaN(d.cloud);
        tile(c, x + 3 * (ts + 8), tilesTop, ts, cl ? String.format(Locale.US, "%.0f%%", d.cloud) : "--", "CLOUD", cl ? (d.cloud < 30 ? GREEN : 0xFF565F89) : 0, false);

        // ---- unread per app (TN-HUD Link): coloured squares with a count; nothing when there is nothing
        if (Link.live()) {
            ArrayList<String[]> apps = new ArrayList<String[]>();   // {pkg, name, count}
            synchronized (Link.badges) {
                for (Map.Entry<String, Integer> e : Link.badges.entrySet()) if (e.getValue() != null && e.getValue() > 0)
                    apps.add(new String[]{e.getKey(), appName(e.getKey()), String.valueOf(e.getValue())});
            }
            float bx = x;
            for (int i = 0; i < apps.size() && bx + 30 <= x + wd; i++) {
                String[] a = apps.get(i);
                int ac = colourOf(a[0]);
                p.setStyle(Paint.Style.FILL); p.setColor(ac);
                c.drawRect(u(bx), u(sqTop), u(bx + 30), u(sqTop + 30), p);
                text(c, Metro.sym(a[1]), bx + 15, sqTop + 19, 11, mono, MetroIcons.on(ac), Paint.Align.CENTER, true);
                text(c, a[2], bx + 36, sqTop + 21, 15, regular, TEXT, Paint.Align.LEFT, false);
                p.setTypeface(regular); p.setTextSize(u(15));
                bx += 36 + p.measureText(a[2]) / k + 14;
            }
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
