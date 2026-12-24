package com.tokyonight.hud.live;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import android.view.MotionEvent;
import android.view.View;

import java.util.Locale;

/**
 * Pieces of the launcher's optional Metro look (pref lnLook = 1): colour tiles, cut-corner squares,
 * the small stroke icons and the flat brightness bar. The activity logic stays in HudLauncher.
 */
final class Metro {
    static final int TEXT = 0xFFC0CAF5, DIM = 0xFF7A82AA, SUB = 0xFFA9B1D6, LINE = 0xFF3B4261, RULE = 0xFF1F2335,
            RED = 0xFFF7768E, GREEN = 0xFF9ECE6A, PURPLE = 0xFFBB9AF7, ORANGE = 0xFFE0AF68,
            TILE_BG = 0xFF000000, EMPTY_BG = 0xFF000000, BG = 0xF5000000;

    /** the accent (Settings > Launcher > Metro > Accent): cyan, magenta or amber; read again on every resume / frame */
    static volatile int ACCENT = 0xFF7DCFFF;
    static volatile boolean oneAccent = true;                       // one accent per screen: green, yellow, blue, cyan and violet rows take the accent; red and orange keep their meaning
    static volatile float touchX = -1, touchY = -1;                // where the last finger landed on the home screen, for the page that grows out of it

    /** the colour a row is drawn in: red (needs you) and orange (changing) stay, text and dim stay, every other hue is the accent */
    static int role(int col) { return role(col, oneAccent, ACCENT); }
    static int role(int col, boolean one, int accent) {
        if (!one) return col;
        return col == HomeData.GREEN || col == HomeData.YELLOW || col == HomeData.BLUE || col == HomeData.CYAN || col == HomeData.VIOLET ? accent : col;
    }

    /** the lit edge of a frame: the first fifth of the outline from its top-left corner in full colour with a soft bloom, the rest left to the caller's line */
    static void lit(Canvas c, Path p, int col, float dp, Paint q) {
        android.graphics.PathMeasure pm = new android.graphics.PathMeasure(p, true);
        float len = pm.getLength();
        if (len <= 0) return;
        Path part = new Path();
        pm.getSegment(0, len * 0.2f, part, true);
        Paint.Style st = q.getStyle(); float sw = q.getStrokeWidth(); int oc = q.getColor();
        q.setStyle(Paint.Style.STROKE); q.setStrokeCap(Paint.Cap.ROUND);
        q.setStrokeWidth(6 * dp); q.setColor((col & 0x00FFFFFF) | 0x12000000); c.drawPath(part, q);       // bloom: three widening, fainter strokes
        q.setStrokeWidth(4 * dp); q.setColor((col & 0x00FFFFFF) | 0x20000000); c.drawPath(part, q);
        q.setStrokeWidth(2.4f * dp); q.setColor((col & 0x00FFFFFF) | 0xFF000000); c.drawPath(part, q);
        q.setStrokeCap(Paint.Cap.BUTT); q.setStyle(st); q.setStrokeWidth(sw); q.setColor(oc);
    }
    /** faction accents: Netwatch cyan, Voodoo Boys magenta, Militech amber, Arasaka red; each with its own glow strength */
    static final int[] ACCENTS = {0xFF7DCFFF, 0xFFBB9AF7, 0xFFE0AF68, 0xFFF7768E};
    static final float[] GLOWS = {1f, 1.15f, 0.85f, 1.3f};
    static volatile float GLOW = 1f;

    /** the situation's colour over the accent (pref msSituAcc): violet in quiet hours, amber while saving battery, red on
     *  a low battery, teal while away from home's time zone; set by Compose.tick */
    static final int SA_QUIET = 1, SA_SAVING = 2, SA_LOWBAT = 3, SA_TRAVEL = 4;
    static final int[] SA_COL = {0, 0xFF9D7CD8, 0xFFE0AF68, 0xFFF7768E, 0xFF73DACA};
    static volatile int situAcc;

    static void loadAccent(android.content.SharedPreferences sp) {
        oneAccent = sp == null || sp.getBoolean("msOneAccent", true);
        loadAccent0(sp);
        if (SkyTint.cur != 0 && (sp == null || sp.getBoolean("skyTintOn", true))) ACCENT = blend(ACCENT, SkyTint.cur, SkyTint.MIX);   // the real sky, under the album's and the situation's colours
        if (situAcc != SA_LOWBAT && (sp == null || sp.getBoolean("msArtAcc", true)) && Link.mediaActive() && Link.mArt != null) {
            int a = artAccent(Link.mArt);                          // the album's colour while it plays (a low battery still shows red)
            if (a != 0) { ACCENT = a; return; }
        }
        if (situAcc > 0 && situAcc < SA_COL.length && (sp == null || sp.getBoolean("msSituAcc", true))) {
            ACCENT = blend(ACCENT, SA_COL[situAcc], 0.85f);
            if (situAcc == SA_QUIET || situAcc == SA_SAVING) GLOW = Math.min(GLOW, 0.8f);   // softer at night and on a low budget
        }
    }

    static android.graphics.Bitmap artFor; static int artCol;

    /** the album art's dominant colour, lifted until it reads on black (luminance 0.45 or more); 0 for grey art */
    static int artAccent(android.graphics.Bitmap b) {
        if (b == artFor) return artCol;
        artFor = b; artCol = 0;
        try {
            android.graphics.Bitmap s = android.graphics.Bitmap.createScaledBitmap(b, 48, 48, true);
            int c = MetroIcons.dominant(s);
            if (s != b) s.recycle();
            if (c != 0) { for (int i = 0; i < 10 && MetroIcons.lum(c) < 0.45f; i++) c = blend(c, 0xFFFFFFFF, 0.15f); artCol = c; }
        } catch (Throwable ignored) { }
        return artCol;
    }

    /**
     * Reduce motion (pref msCalm, or Android's animations removed): no slide-in or slide-out of start's tiles, no
     * decode of text, no tilt parallax, no sliding settings pages; now's changes fade instead of moving. Read here
     * from the prefs whenever the accent is loaded, and set at once by the settings switch.
     */
    static volatile boolean calm;

    /** the baseline that centres a line of text on y: JetBrains Mono's capitals are 0.73 of its size, so the capitals and
     *  digits sit centred on y whatever the size (markers, rules and text of different sizes line up) */
    static float mid(android.graphics.Paint p, float y) { return y + p.getTextSize() * 0.365f; }

    /** s fitted into maxW px: the paint's size shrinks to fit, down to 75 % of it and never under 9 sp, and only then
     *  is the text cut short with an ellipsis; the paint keeps the size it settled on, for the drawText that follows */
    static String shrink(android.text.TextPaint p, String s, float maxW) {
        if (s == null || s.isEmpty() || maxW <= 0) return s == null ? "" : s;
        float size = p.getTextSize(), w = p.measureText(s);
        if (w <= maxW) return s;
        float min = Math.max(size * 0.75f, 9 * android.content.res.Resources.getSystem().getDisplayMetrics().scaledDensity);
        if (min < size) { p.setTextSize(Math.max(min, size * maxW / w)); if (p.measureText(s) <= maxW) return s; }
        return android.text.TextUtils.ellipsize(s, p, maxW, android.text.TextUtils.TruncateAt.END).toString();
    }

    /** a one-line TextView shrinks its text to fit (Android's autosize), down to 75 % of its size and never under 9 sp,
     *  before it ellipsizes; set once its size is final (posted), as autosize then owns the size. Not for fields. */
    static void shrinkable(final android.widget.TextView t) {
        if (t == null || t instanceof android.widget.EditText) return;
        t.post(new Runnable() { public void run() {
            float sd = t.getResources().getDisplayMetrics().scaledDensity, sp = t.getTextSize() / sd;
            int max = Math.round(sp), min = Math.max(9, Math.round(sp * 0.75f));
            if (min >= max || t.getLayoutParams() == null || t.getLayoutParams().width == android.view.ViewGroup.LayoutParams.WRAP_CONTENT) return;   // autosize needs a width to fit
            try { t.setAutoSizeTextTypeUniformWithConfiguration(min, max, 1, android.util.TypedValue.COMPLEX_UNIT_SP); } catch (Throwable ignored) { }
        } });
    }

    /** a number with at least two digits ("07"), as String.format("%02d") without its cost on the draw paths */
    static String d2(long v) { return v >= 0 && v < 10 ? "0" + v : String.valueOf(v); }

    static boolean calm(android.content.Context c) {
        boolean off = false;
        try { off = android.provider.Settings.Global.getFloat(c.getContentResolver(), android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f; } catch (Throwable ignored) { }
        calm = off || Prefs.of(c).getBoolean("msCalm", false);
        return calm;
    }

    /** the clocks' size (pref clockSize: 0 small, 1 medium, 2 large), as a factor on their usual size; the screen
     *  saver keeps its own. Small by default: a glance at the phone shouldn't be the way to tell the time. */
    static final float[] CLOCK_K = {0.55f, 0.75f, 1f};
    static volatile float clockK = CLOCK_K[0];
    static float clockK(android.content.SharedPreferences sp) { return CLOCK_K[Math.max(0, Math.min(2, sp == null ? 0 : sp.getInt("clockSize", 0)))]; }

    static void loadAccent0(android.content.SharedPreferences sp) {
        clockK = clockK(sp);
        if (sp != null) calm = calm || sp.getBoolean("msCalm", false);
        int i = sp == null ? 0 : sp.getInt("msAccent", 0);
        i = Math.max(0, Math.min(ACCENTS.length - 1, i));
        ACCENT = ACCENTS[i]; GLOW = GLOWS[i];
        STREET = 1f;
        if (sp == null || !sp.getBoolean("msCycle", true)) return;
        // corpo / street cycle: by day the corpo cyan with a softer glow and sparse decor, after dark the faction's
        // street neon (Netwatch's own cyan turns Voodoo magenta at night); dusk and dawn blend between the two
        float s = street();
        int night = i == 0 ? ACCENTS[1] : ACCENTS[i];
        STREET = s;
        ACCENT = blend(CORPO, night, s);
        GLOW = 0.75f + (GLOWS[i] * 1.1f - 0.75f) * s;
    }

    // ---- decode (Glitch FX, pref msGlitch): text scrambles through glyphs and resolves left to right
    static final String GLYPHS = "01<>/\\[]{}#$%&*+=?ABCDEF";

    static volatile long calmUntil;                               // in a hurry (Flow.touch): motion calms down

    static boolean glitch(android.content.Context c) {
        if (android.os.SystemClock.uptimeMillis() < calmUntil || calm(c)) return false;
        return Prefs.of(c).getBoolean("msGlitch", true);
    }

    /** s with the part past q (0..1) scrambled; spaces and dots stay */
    static String scramble(String s, float q, long seed) {
        if (q >= 1 || s == null || calm) return s;
        int shown = (int) (Math.max(0, q) * s.length());
        StringBuilder b = new StringBuilder(s.length());
        for (int i = 0; i < s.length(); i++) {
            char ch = s.charAt(i);
            if (i < shown || ch == ' ' || ch == '\u00b7' || ch == '\n') b.append(ch);
            else b.append(GLYPHS.charAt((int) (((seed * 31 + i * 17) & 0x7FFFFFFF) % GLYPHS.length())));
        }
        return b.toString();
    }

    static final int DECODE_TAG = 0x7F0A7E57;

    /** a TextView decodes into t after delay ms (spans come back at the end); a newer call or set() cancels it */
    /** the size of every page title (the app list, the dialler, insights), in sp */
    static final float TITLE = 46f;

    static void decode(final android.widget.TextView tv, final CharSequence t, long delay) {
        cancelDecode(tv);
        if (t == null || t.length() == 0 || t.length() > 80 || !glitch(tv.getContext())) { tv.setText(t); return; }
        final String s = t.toString();
        final long dur = Math.min(520, 180 + s.length() * 22);
        android.animation.ValueAnimator a = android.animation.ValueAnimator.ofFloat(0, 1);
        a.setDuration(dur); a.setStartDelay(delay);
        a.addUpdateListener(new android.animation.ValueAnimator.AnimatorUpdateListener() {
            public void onAnimationUpdate(android.animation.ValueAnimator v) {
                float q = (Float) v.getAnimatedValue();
                tv.setText(q >= 1 ? t : scramble(s, q, android.os.SystemClock.uptimeMillis() / 45));
            }
        });
        a.addListener(new android.animation.AnimatorListenerAdapter() {
            @Override public void onAnimationEnd(android.animation.Animator x) { tv.setText(t); tv.setTag(DECODE_TAG, null); }
        });
        tv.setText(scramble(s, 0, android.os.SystemClock.uptimeMillis() / 45));
        tv.setTag(DECODE_TAG, a);
        a.start();
    }

    static void cancelDecode(android.widget.TextView tv) {
        Object o = tv.getTag(DECODE_TAG);
        if (o instanceof android.animation.ValueAnimator) { tv.setTag(DECODE_TAG, null); ((android.animation.ValueAnimator) o).removeAllListeners(); ((android.animation.ValueAnimator) o).cancel(); }
    }

    /** outline look everywhere (Tile colours: outline): squares and tiles drawn as coloured outlines on black, text in the colour */
    static boolean outline(android.content.Context c) { return Prefs.of(c).getInt("msTileMode", 0) == 1; }

    /** the corpo (daytime) accent */
    static final int CORPO = 0xFF7DCFFF;
    /** 0 = corpo day (sun 6 degrees or more up) .. 1 = street night (sun 6 degrees or more down) */
    static volatile float STREET = 1f;

    static float street() {
        double alt;
        HudRenderer.Data d = HudBus.data;
        long now = System.currentTimeMillis();
        if (d != null && !Double.isNaN(d.obsLat)) alt = Astro.pos(Astro.SUN, now, d.obsLat, d.obsLon)[0];
        else {                                                    // no location yet: a sun that rises at 06 and sets at 18
            java.util.Calendar k = java.util.Calendar.getInstance();
            double h = k.get(java.util.Calendar.HOUR_OF_DAY) + k.get(java.util.Calendar.MINUTE) / 60.0;
            alt = 45 * Math.sin((h - 6) / 12 * Math.PI);
        }
        return (float) Math.max(0, Math.min(1, (6 - alt) / 12));
    }

    static int blend(int a, int b, float t) {
        int r = Math.round(((a >> 16) & 0xFF) + (((b >> 16) & 0xFF) - ((a >> 16) & 0xFF)) * t);
        int g = Math.round(((a >> 8) & 0xFF) + (((b >> 8) & 0xFF) - ((a >> 8) & 0xFF)) * t);
        int bl = Math.round((a & 0xFF) + ((b & 0xFF) - (a & 0xFF)) * t);
        return 0xFF000000 | (r << 16) | (g << 8) | bl;
    }

    /** Metro toast: a full-width black band with an accent edge that drops in from the top of the activity
     *  and leaves after 2 s; outside an activity (the panel over apps) it falls back to Android's toast */
    static final int BRIGHT = 0xFFE2E8FF;

    static void toast(android.content.Context c, String msg) {
        if (!(c instanceof android.app.Activity)) {
            if (ShadeService.instance != null) { ShadeService.instance.showHudToast(msg); return; }
            android.widget.Toast.makeText(c, msg, android.widget.Toast.LENGTH_SHORT).show();
            return;
        }
        android.app.Activity a = (android.app.Activity) c;
        final android.view.ViewGroup root = (android.view.ViewGroup) a.getWindow().getDecorView();
        float dp = c.getResources().getDisplayMetrics().density;
        MetroShade.fonts(c);
        final android.widget.TextView t = new android.widget.TextView(c);
        t.setText("// " + msg); t.setTextColor(BRIGHT); t.setTypeface(MetroShade.mono(c));
        t.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 11.5f);
        t.setLetterSpacing(0.05f);
        t.setPadding(Math.round(14 * dp), Math.round(10 * dp), Math.round(14 * dp), Math.round(10 * dp));
        t.setBackground(new Glass.Cut(0xFF000000, ACCENT, Math.round(8 * dp), Math.max(1, Math.round(dp)), ACCENT, Math.round(4 * dp), Math.round(14 * dp)));
        android.widget.FrameLayout.LayoutParams lp = new android.widget.FrameLayout.LayoutParams(android.view.ViewGroup.LayoutParams.WRAP_CONTENT,
                android.view.ViewGroup.LayoutParams.WRAP_CONTENT, android.view.Gravity.BOTTOM | android.view.Gravity.CENTER_HORIZONTAL);
        lp.bottomMargin = Math.round(74 * dp);
        lp.leftMargin = Math.round(16 * dp);
        lp.rightMargin = Math.round(16 * dp);
        root.addView(t, lp);
        t.setAlpha(0f); t.setTranslationY(10 * dp);
        t.animate().alpha(1f).translationY(0).setDuration(Motion.dur(t.getContext(), 150)).setInterpolator(new android.view.animation.DecelerateInterpolator(2f)).start();
        t.postDelayed(new Runnable() { public void run() {
            t.animate().translationY(8 * dp).alpha(0).setDuration(Motion.dur(t.getContext(), 150)).withEndAction(new Runnable() { public void run() { root.removeView(t); } }).start();
        } }, 2200);
    }

    /** the accent with the given alpha (0..255) */
    static int accent(int alpha) { return (alpha << 24) | (ACCENT & 0xFFFFFF); }

    /** Tokyo Night colours an app tile can take, chosen by package name so an app keeps its colour */
    static final int[] PALETTE = {0xFF9ECE6A, 0xFF7DCFFF, 0xFFBB9AF7, 0xFF7AA2F7, 0xFFE0AF68, 0xFFF7768E, 0xFFFF9E64, 0xFF2AC3DE, 0xFF73DACA};

    private Metro() { }

    /** padding = base + system bar insets (fitsSystemWindows would replace the base padding with the insets) */
    static void insetPadding(final View v, final int l, final int t, final int r, final int b) {
        v.setFitsSystemWindows(false);
        v.setPadding(l, t, r, b);
        v.setOnApplyWindowInsetsListener(new View.OnApplyWindowInsetsListener() {
            public android.view.WindowInsets onApplyWindowInsets(View x, android.view.WindowInsets in) {
                x.setPadding(l + in.getSystemWindowInsetLeft(), t + in.getSystemWindowInsetTop(), r + in.getSystemWindowInsetRight(), b + in.getSystemWindowInsetBottom());
                return in;
            }
        });
        v.requestApplyInsets();
    }

    static int colourFor(String pkg) {
        if (pkg == null) return PALETTE[0];
        return PALETTE[(pkg.hashCode() & 0x7FFFFFFF) % PALETTE.length];
    }

    /** two-letter tile symbol from a label: first letter upper case, next letter lower case ("WhatsApp" -> "Wh") */
    static String sym(String label) {
        StringBuilder b = new StringBuilder(2);
        if (label != null) {
            for (int i = 0; i < label.length() && b.length() < 2; i++) {
                char c = label.charAt(i);
                if (Character.isLetterOrDigit(c)) b.append(b.length() == 0 ? Character.toUpperCase(c) : Character.toLowerCase(c));
            }
        }
        return b.length() == 0 ? "?" : b.toString();
    }

    /** a drawer section header: the frequent row ("\u2605 FREQ") or a single letter / "#" */
    static boolean isSection(String s) { return s.length() == 1 || s.startsWith("\u2605") || s.startsWith("\u00a7"); }

    /** jump-grid key of a drawer section header: "\u2605 FREQ" -> "\u2605", a letter -> lower case, the rest -> "#" */
    static String jumpKey(String header) {
        if (header.startsWith("\u2605")) return "\u2605";
        if (header.length() == 1 && Character.isLetter(header.charAt(0))) {
            String l = header.toLowerCase(Locale.ROOT);
            char c = l.charAt(0);
            return c >= 'a' && c <= 'z' ? l : "#";
        }
        return "#";
    }

    static final String[] JUMP = {"\u2605", "#", "a", "b", "c", "d", "e", "f", "g", "h", "i", "j", "k", "l", "m",
            "n", "o", "p", "q", "r", "s", "t", "u", "v", "w", "x", "y", "z", "\u2318"};

    /** a square with its top-right corner cut off, filled or outlined */
    static final class Cut extends Drawable {
        final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        final Path path = new Path();
        final float cut;

        Cut(int colour, float cutPx, float strokePx) {
            p.setColor(colour);
            if (strokePx > 0) { p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(strokePx); } else p.setStyle(Paint.Style.FILL);
            cut = cutPx;
        }

        @Override protected void onBoundsChange(Rect b) {
            float s = p.getStyle() == Paint.Style.STROKE ? p.getStrokeWidth() / 2 : 0;
            float l = b.left + s, t = b.top + s, r = b.right - s, bt = b.bottom - s;
            path.reset();
            path.moveTo(l, t); path.lineTo(r - cut, t); path.lineTo(r, t + cut); path.lineTo(r, bt); path.lineTo(l, bt); path.close();
        }

        @Override public void draw(Canvas c) { c.drawPath(path, p); }
        @Override public void setAlpha(int a) { p.setAlpha(a); }
        @Override public void setColorFilter(ColorFilter f) { p.setColorFilter(f); }
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }

    /** hex chip: flat top and bottom, pointed left and right ends; fill and / or outline */
    static final class Hex extends Drawable {
        final Paint f = new Paint(Paint.ANTI_ALIAS_FLAG), st = new Paint(Paint.ANTI_ALIAS_FLAG);
        final Path path = new Path();
        final float frac;

        Hex(int fill, int stroke, float strokePx, float cutFrac) {
            f.setColor(fill); f.setStyle(Paint.Style.FILL);
            st.setColor(stroke); st.setStyle(Paint.Style.STROKE); st.setStrokeWidth(strokePx);
            frac = cutFrac;
        }

        @Override protected void onBoundsChange(Rect b) {
            float s = st.getStrokeWidth() / 2;
            float l = b.left + s, t = b.top + s, r = b.right - s, bt = b.bottom - s, cy = (t + bt) / 2;
            float cut = Math.min((bt - t) * frac, (r - l) * 0.3f);
            path.reset();
            path.moveTo(l + cut, t); path.lineTo(r - cut, t); path.lineTo(r, cy); path.lineTo(r - cut, bt); path.lineTo(l + cut, bt); path.lineTo(l, cy); path.close();
        }

        @Override public void draw(Canvas c) {
            if (Color.alpha(f.getColor()) > 0) c.drawPath(path, f);
            if (st.getStrokeWidth() > 0 && Color.alpha(st.getColor()) > 0) c.drawPath(path, st);
        }
        @Override public void setAlpha(int a) { f.setAlpha(a); st.setAlpha(a); }
        @Override public void setColorFilter(ColorFilter cf) { f.setColorFilter(cf); st.setColorFilter(cf); }
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }

    /** Night City button outline: a square with the top-right and bottom-left corners cut, an accent tick in the cut */
    /**
     * start's Night City tile shape (MetroStart.shape) for any rect: top-right corner cut by k, a small notch nt deep on
     * the bottom edge ending nl from the left, and the bottom-left corner clipped; lock screen and screen saver use it too
     */
    private static Path chipPath;                                  // made on first use: Metro is loaded by tests that have no android classes
    /** the button every page draws: a plain rectangle chip becomes the deck's chamfered one (draw thread only) */
    static void chip(android.graphics.Canvas c, android.graphics.Paint q, android.graphics.RectF r, float dp) {
        if (chipPath == null) chipPath = new Path();
        ncShape(chipPath, r.left, r.top, r.right, r.bottom, 6 * dp, 2 * dp, 8 * dp);
        c.drawPath(chipPath, q);
    }

    /** path becomes q with its top right and bottom left corners cut by k */
    static void cutRect(Path path, android.graphics.RectF q, float k) {
        path.reset();
        path.moveTo(q.left, q.top); path.lineTo(q.right - k, q.top); path.lineTo(q.right, q.top + k);
        path.lineTo(q.right, q.bottom); path.lineTo(q.left + k, q.bottom); path.lineTo(q.left, q.bottom - k); path.close();
    }

    static Path ncShape(Path path, float l, float t, float r, float b, float k, float nt, float nl) {
        path.reset();
        float c = nt * 0.66f;
        path.moveTo(l, t); path.lineTo(r - k, t); path.lineTo(r, t + k);
        path.lineTo(r, b); path.lineTo(l + nl + nt, b); path.lineTo(l + nl, b - nt);
        path.lineTo(l + c, b - nt); path.lineTo(l, b - nt - c);
        path.close();
        return path;
    }

    static boolean nightCity(Context c) { return c != null && Prefs.of(c).getInt("msTileStyle", 1) == 1; }

    static final class Chamfer extends Drawable {
        final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG), a = new Paint(Paint.ANTI_ALIAS_FLAG);
        final Path path = new Path();
        final float sw;
        Chamfer(int col, float strokePx) {
            sw = strokePx;
            p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(strokePx); p.setColor(col);
            a.setStyle(Paint.Style.STROKE); a.setStrokeWidth(strokePx); a.setColor(ACCENT);
            a.setColor(accent(0xB0));                         // a plain tick, no glow
        }
        @Override protected void onBoundsChange(Rect b) {
            float s = sw / 2 + sw * 2, l = b.left + s, t = b.top + s, r = b.right - s, bt = b.bottom - s, c = (r - l) * 0.24f;
            path.reset();
            path.moveTo(l, t); path.lineTo(r - c, t); path.lineTo(r, t + c); path.lineTo(r, bt); path.lineTo(l + c, bt); path.lineTo(l, bt - c); path.close();
        }
        @Override public void draw(Canvas cv) {
            cv.drawPath(path, p);
            Rect b = getBounds();
            float s = sw / 2 + sw * 2, r = b.right - s, t = b.top + s, c = (b.width() - 2 * s) * 0.24f, g = sw * 2.2f;
            cv.drawLine(r - c + g, t - g * 0.2f, r + g * 0.2f, t + c - g, a);   // the accent tick, just outside the cut
        }
        @Override public void setAlpha(int al) { p.setAlpha(al); }
        @Override public void setColorFilter(ColorFilter f) { p.setColorFilter(f); }
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }

    static final int I_WIFI = 0, I_BT = 1, I_MOON = 2, I_RED = 3, I_GLASS = 4;

    /** small stroke icons drawn on a 24-unit grid */
    static final class Ico extends Drawable {
        final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        final int kind;
        final float size;

        Ico(int kind, int colour, float sizePx) {
            this.kind = kind; size = sizePx;
            p.setColor(colour); p.setStyle(Paint.Style.STROKE); p.setStrokeCap(Paint.Cap.ROUND); p.setStrokeJoin(Paint.Join.ROUND);
        }

        @Override public int getIntrinsicWidth() { return Math.round(size); }
        @Override public int getIntrinsicHeight() { return Math.round(size); }

        @Override public void draw(Canvas c) {
            Rect b = getBounds();
            float k = Math.min(b.width(), b.height()) / 24f;
            int n = c.save();
            c.translate(b.left + (b.width() - 24 * k) / 2, b.top + (b.height() - 24 * k) / 2);
            c.scale(k, k);
            p.setStrokeWidth(kind == I_GLASS ? 2.2f : 2f);
            switch (kind) {
                case I_WIFI:
                    for (int r = 4; r <= 12; r += 4) c.drawArc(new RectF(12 - r, 20 - r, 12 + r, 20 + r), 225, 90, false, p);
                    c.drawCircle(12, 20, 0.6f, p);
                    break;
                case I_BT: {
                    Path q = new Path();
                    q.moveTo(7, 7); q.lineTo(17, 17); q.lineTo(12, 22); q.lineTo(12, 2); q.lineTo(17, 7); q.lineTo(7, 17);
                    c.drawPath(q, p);
                    break;
                }
                case I_MOON: {
                    Path a = new Path(), m = new Path();
                    a.addCircle(11, 13, 8, Path.Direction.CW);
                    m.addCircle(16.5f, 8, 6.5f, Path.Direction.CW);
                    a.op(m, Path.Op.DIFFERENCE);
                    c.drawPath(a, p);
                    break;
                }
                case I_RED:
                    c.drawCircle(12, 12, 4, p);
                    c.drawLine(12, 2, 12, 5, p); c.drawLine(12, 19, 12, 22, p); c.drawLine(2, 12, 5, 12, p); c.drawLine(19, 12, 22, 12, p);
                    break;
                default:
                    c.drawCircle(10.5f, 10.5f, 6.5f, p);
                    c.drawLine(15.5f, 15.5f, 21, 21, p);
                    break;
            }
            c.restoreToCount(n);
        }

        @Override public void setAlpha(int a) { p.setAlpha(a); }
        @Override public void setColorFilter(ColorFilter f) { p.setColorFilter(f); }
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }

    /** quick-access frame: accent corner brackets around a row (the app list's top match) */
    static final class Brackets extends Drawable {
        final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        final float len, w;
        Brackets(float dp) { len = 12 * dp; w = 2 * dp; p.setStyle(Paint.Style.FILL); }
        @Override public void draw(Canvas c) {
            Rect b = getBounds();
            p.setColor(ACCENT);
            float l = b.left, t = b.top, r = b.right, bt = b.bottom;
            c.drawRect(l, t, l + len, t + w, p); c.drawRect(l, t, l + w, t + len, p);
            c.drawRect(r - len, t, r, t + w, p); c.drawRect(r - w, t, r, t + len, p);
            c.drawRect(l, bt - w, l + len, bt, p); c.drawRect(l, bt - len, l + w, bt, p);
            c.drawRect(r - len, bt - w, r, bt, p); c.drawRect(r - w, bt - len, r, bt, p);
            p.setColor((ACCENT & 0xFFFFFF) | 0x14000000); c.drawRect(l, t, r, bt, p);
        }
        @Override public void setAlpha(int a) { p.setAlpha(a); }
        @Override public void setColorFilter(ColorFilter f) { p.setColorFilter(f); }
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }

    interface BarListener { void onBar(float v, boolean done); }

    /** flat bar: 2 dp track, accent fill up to the value, a light 10 x 20 dp thumb */
    static final class Bar extends View {
        final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        final float dp;
        float value;
        BarListener l;

        Bar(Context c, float dp) { super(c); this.dp = dp; }

        @Override protected void onDraw(Canvas c) {
            float w = getWidth(), mid = getHeight() / 2f, x = Math.max(5 * dp, Math.min(w - 5 * dp, value * w));
            p.setColor(LINE); c.drawRect(0, mid - dp, w, mid + dp, p);
            p.setColor(ACCENT); c.drawRect(0, mid - dp, x, mid + dp, p);
            p.setColor(TEXT); c.drawRect(x - 5 * dp, mid - 10 * dp, x + 5 * dp, mid + 10 * dp, p);
        }

        @Override public boolean onTouchEvent(MotionEvent e) {
            int a = e.getActionMasked();
            if (a == MotionEvent.ACTION_DOWN) getParent().requestDisallowInterceptTouchEvent(true);
            if (a == MotionEvent.ACTION_DOWN || a == MotionEvent.ACTION_MOVE || a == MotionEvent.ACTION_UP) {
                value = Math.max(0.01f, Math.min(1f, e.getX() / Math.max(1, getWidth())));
                invalidate();
                if (l != null) l.onBar(value, a == MotionEvent.ACTION_UP);
            }
            return true;
        }
    }

    /** a code onto the clipboard, marked sensitive (Android 13+ hides it from the copy preview, and keyboards that honour
     *  the flag leave it out of their clipboard history) */
    static void copySecret(android.content.Context c, String code) {
        android.content.ClipData cd = android.content.ClipData.newPlainText("code", code);
        try {
            android.os.PersistableBundle x = new android.os.PersistableBundle();
            x.putBoolean("android.content.extra.IS_SENSITIVE", true);
            cd.getDescription().setExtras(x);
        } catch (Throwable ignored) { }
        ((android.content.ClipboardManager) c.getSystemService(android.content.Context.CLIPBOARD_SERVICE)).setPrimaryClip(cd);
    }
}
