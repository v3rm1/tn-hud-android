package com.tokyonight.hud.live;

import android.animation.ValueAnimator;
import android.app.Activity;
import android.app.WallpaperManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Bundle;
import android.text.InputType;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import java.net.URL;
import java.util.ArrayList;
import java.util.Locale;

/**
 * Settings, built to Material 3 specs with framework views only (no AndroidX):
 * large top app bar, filled cards, list items with M3 switches, filled / tonal / outlined buttons,
 * filter chips, outlined text field, ripples, 48 dp targets, edge-to-edge, light + dark, optional dynamic colour.
 * Here are the screen, its pages and the parts cards are made of; the cards themselves are in SettingsHome, SettingsWhere and
 * SettingsPhone, and SettingsTree sorts them into groups.
 */
public class SetWallpaper extends Activity implements App.FullBleed {
    final SettingsPhone onPhone = new SettingsPhone(this);
    final SettingsWhere where = new SettingsWhere(this);
    final SettingsHome atHome = new SettingsHome(this);
    // ---- M3 colour roles
    int primary, error, surface, onSurface, onSurfaceVar,
            surf, outline, outlineVar;
    float dp;
    boolean dark;
    SharedPreferences sp;
    LinearLayout col;
    TextView cityStatus, locStatus;
    final ArrayList<Runnable> onResumeHooks = new ArrayList<Runnable>();

    @Override protected void onCreate(Bundle b) {
        boolean night = (getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES;
        setTheme(night ? android.R.style.Theme_Material_NoActionBar : android.R.style.Theme_Material_Light_NoActionBar);
        super.onCreate(b);
        Jank.install(getApplication());                          // its own resume then registers this window too
        sp = Prefs.of(this);
        dp = getResources().getDisplayMetrics().density;
        if (b == null) sp.edit().putInt("uiTab", 0).apply();     // a fresh start opens the root list; a recreate stays put
        build();
    }

    @Override public void onBackPressed() { if (tab > 0) select(0); else super.onBackPressed(); }

    @Override protected void onResume() { super.onResume(); SettingLog.start(sp, deps); for (Runnable r : onResumeHooks) r.run(); }   // what you change here is logged for the panel's set row
    @Override protected void onPause() { SettingLog.stop(sp); super.onPause(); }

    @Override public void onRequestPermissionsResult(int rc, String[] p, int[] r) { for (Runnable x : onResumeHooks) x.run(); }

    // ------------------------------------------------------------------ colour scheme
    SharedPreferences.OnSharedPreferenceChangeListener sndPreview;

    void scheme() {
        dark = true;                                               // TN-HUD is black everywhere, whatever the system theme
        if (dark) {   // tonal-spot scheme generated from seed #7AA2F7 (Tokyo Night blue)
            primary = 0xFFB7C6EE;
            error = 0xFFFA746F; surface = 0xFF0D0E12; onSurface = 0xFFE3E5F0;
            onSurfaceVar = 0xFFA9ABB5; surf = 0xFF17191F; 
            outline = 0xFF73757F; outlineVar = 0xFF454850;
        } else {
            primary = 0xFF4A5E8B;
            error = 0xFFA83836; surface = 0xFFFAF9FE; onSurface = 0xFF2F323A;
            onSurfaceVar = 0xFF5C5F68; surf = 0xFFEDEDF6; 
            outline = 0xFF787A84; outlineVar = 0xFFB0B1BC;
        }
        // Tiles: flat black (or white) with the accent; no tonal surfaces
        Metro.loadAccent(sp);
        int acc = dark ? Metro.ACCENT : blend(Metro.ACCENT, 0xFF000000, 0.35f);
        primary = acc;
        surface = dark ? 0xFF000000 : 0xFFFFFFFF; onSurface = dark ? 0xFFFFFFFF : 0xFF000000;
        onSurfaceVar = dark ? 0xFF9AA0B8 : 0xFF5C5F68;
        surf = dark ? 0xFF000000 : 0xFFF2F2F2; 
        outline = dark ? 0xFF9AA0B8 : 0xFF5C5F68; outlineVar = dark ? 0xFF2A2C38 : 0xFFCCCCCC;
    }

    static int blend(int a, int b, float t) {
        int r = (int) (((a >> 16) & 255) * (1 - t) + ((b >> 16) & 255) * t), g = (int) (((a >> 8) & 255) * (1 - t) + ((b >> 8) & 255) * t),
                bl = (int) ((a & 255) * (1 - t) + (b & 255) * t);
        return 0xFF000000 | (r << 16) | (g << 8) | bl;
    }

    static int withAlpha(int c, float a) { return (c & 0x00FFFFFF) | (Math.round(255 * a) << 24); }

    int px(float v) { return Math.round(v * dp); }

    final ArrayList<Object[]> defaults = new ArrayList<Object[]>();   // {key, headline, defaultVal}

    static void openGroup(Context c, String group) {
        if (c == null) return;
        c.startActivity(new Intent(c, SetWallpaper.class).putExtra("group", group).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
    }

    // ------------------------------------------------------------------ screen
    void build() {
        defaults.clear();
        scheme();
        onResumeHooks.clear();
        getWindow().setStatusBarColor(Color.TRANSPARENT);
        getWindow().setNavigationBarColor(Color.TRANSPARENT);
        int ui = View.SYSTEM_UI_FLAG_LAYOUT_STABLE | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION;
        if (!dark) ui |= View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR | (Build.VERSION.SDK_INT >= 26 ? 0x10 : 0);   // light nav bar
        getWindow().getDecorView().setSystemUiVisibility(ui);

        final LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(surface);
        final FrameLayout host = new FrameLayout(this);
        root.addView(host, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        pageViews.clear(); pageCols.clear(); pageWraps.clear(); sections.clear();

        atHome.wallpaperPage(host);
        atHome.launcherCards(host);
        onPhone.takeoverCard();
        onPhone.debloatCard();
        onPhone.learningCard();
        onPhone.modelCard();
        atHome.homeCards();
        atHome.pagerCard();
        atHome.homeAppCard();
        atHome.panelCard();
        atHome.gesturesCard();
        atHome.lockPage(host);
        where.placesCard();
        onPhone.alertsCard();
        atHome.saverPage(host);
        onPhone.permissionsPage(host);
        onPhone.aboutPage(host);
        onPhone.keyboardCard();
        onPhone.pcHomeCard();
        onPhone.scriptsCard();
        onPhone.feelCard();
        onPhone.backupCard();
        onPhone.diagnosticsCard();
        onPhone.aboutCard();

        tree0.tree(host);                                              // the cards, regrouped: a text-first root list and one page per group
        root.setOnApplyWindowInsetsListener(new View.OnApplyWindowInsetsListener() {
            public WindowInsets onApplyWindowInsets(View v, WindowInsets in) {
                insetTop = in.getSystemWindowInsetTop();
                for (LinearLayout c : pageCols) c.setPadding(px(16), insetTop, px(16), px(24) + in.getSystemWindowInsetBottom());
                for (Runnable r : barPlace) r.run();
                return in;
            }
        });
        onResumeHooks.add(new Runnable() { public void run() { deps.applyDeps(); } });   // services and Shizuku come and go
        if (prefL != null) sp.unregisterOnSharedPreferenceChangeListener(prefL);
        prefL = new SharedPreferences.OnSharedPreferenceChangeListener() {
            public void onSharedPreferenceChanged(SharedPreferences p, String k) {
                if (k != null && deps.depKeys.contains(k)) deps.applyDeps();
            }
        };
        sp.registerOnSharedPreferenceChangeListener(prefL);
        sectionBars();
        setContentView(root);
        if (sp.getInt("uiTabV", 0) < 4) sp.edit().putInt("uiTab", 0).putInt("uiTabV", 4).apply();   // the groups changed (402): the root first
        String want = getIntent() == null ? null : getIntent().getStringExtra("group");   // a deep link: open this group's page
        if (want != null && tree0.group(want) > 0) sp.edit().putInt("uiTab", tree0.group(want)).apply();
        select(Math.max(0, Math.min(pageViews.size() - 1, sp.getInt("uiTab", 0))));
        for (Runnable r : onResumeHooks) r.run();
        final String wish = getIntent() == null ? null : getIntent().getStringExtra("ask");   // from search: a setting in plain words
        if (wish != null && !wish.trim().isEmpty()) root.post(new Runnable() { public void run() { tree0.askFind(wish.trim()); } });
    }

    // ---- the cards, one method each, in page order; a card another section adds rows to is a field
    LinearLayout home, notes, motion, secu, look, colour, feel, now, cards, busy, sbar, phone, sens, world, devs, ears, cam, wrist, days, errands, lr, cm;
    Runnable lrRefresh;

    SharedPreferences.OnSharedPreferenceChangeListener prefL;

    // ------------------------------------------------------------------ pages + navigation bar
    final ArrayList<View> pageViews = new ArrayList<View>();
    final SettingDeps deps = new SettingDeps(this);
    final SettingsTree tree0 = new SettingsTree(this);
    final ArrayList<LinearLayout> pageCols = new ArrayList<LinearLayout>();
    int tab = -1;

    final ArrayList<FrameLayout> pageWraps = new ArrayList<FrameLayout>();
    final ArrayList<Runnable> barPlace = new ArrayList<Runnable>();     // re-place each page's bar (insets changed)
    final java.util.HashSet<Integer> barred = new java.util.HashSet<Integer>();
    int insetTop;

    /** scroll page pg so that y sits just under the status bar and, where the page has one, its section bar */
    void scrollUnderBar(int pg, int y) {
        int top = insetTop + (barred.contains(pg) ? px(BAR_H) : 0);
        ((ScrollView) pageViews.get(pg)).smoothScrollTo(0, Math.max(0, y - top));
    }

    static final int BAR_H = 44;

    /**
     * Each page with two or more sections gets a section bar: indexed tabs ("01 TILE LOOK") under the subtitle that
     * stick below the status bar once the page scrolls past them. The tab of the section on screen is lit (an accent
     * bar with a cut end) and kept in view; tap a tab to scroll to its section. A scrim covers the status bar while pinned.
     */
    void sectionBars() {
        barPlace.clear(); barred.clear();
        for (int pi = 0; pi < pageCols.size(); pi++) {
            final int page = pi;
            final ArrayList<Object[]> secs = new ArrayList<Object[]>();
            for (Object[] sct : sections) if ((Integer) sct[0] == page) secs.add(sct);
            if (secs.size() < 2) continue;                          // one section: nothing to jump between
            barred.add(page);
            final LinearLayout colP = pageCols.get(pi);
            final ScrollView sv = (ScrollView) pageViews.get(pi);
            final FrameLayout wrap = pageWraps.get(pi);
            final View hold = new View(this);                       // keeps the bar's place in the page
            colP.addView(hold, 2, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, px(BAR_H) + px(10)));
            final android.widget.HorizontalScrollView hs = new android.widget.HorizontalScrollView(this);
            hs.setHorizontalScrollBarEnabled(false);
            final LinearLayout strip = new LinearLayout(this);
            strip.setGravity(Gravity.CENTER_VERTICAL);
            strip.setPadding(px(16), 0, px(16), 0);
            hs.addView(strip, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, px(BAR_H)));
            final boolean[] pinned = {false};
            final Drawable barBg = new Drawable() {                  // opaque, and a hairline with an accent tick once pinned
                final Paint q = new Paint(Paint.ANTI_ALIAS_FLAG);
                @Override public void draw(Canvas c) {
                    android.graphics.Rect r = getBounds();
                    c.drawColor(surface);
                    if (!pinned[0]) return;
                    float y = r.bottom - Math.max(1, dp);
                    q.setStrokeWidth(Math.max(1, dp)); q.setColor(outlineVar); c.drawLine(r.left, y, r.right, y, q);
                }
                @Override public void setAlpha(int al) { }
                @Override public void setColorFilter(android.graphics.ColorFilter cf) { }
                @Override public int getOpacity() { return android.graphics.PixelFormat.OPAQUE; }
            };
            hs.setBackground(barBg);
            final View scrim = new View(this);
            scrim.setBackgroundColor(surface);
            wrap.addView(hs, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, px(BAR_H), Gravity.TOP));
            wrap.addView(scrim, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, Gravity.TOP));
            final TextView[] tabs = new TextView[secs.size()];
            final Typeface mono = MetroShade.mono(this);
            for (int i = 0; i < secs.size(); i++) {
                final View card0 = (View) secs.get(i)[2];
                TextView tb = text((String) secs.get(i)[1], 14, onSurfaceVar, false);
                tb.setTypeface(mono);
                tb.setGravity(Gravity.CENTER_VERTICAL);
                tb.setPadding(px(10), 0, px(14), 0);
                tb.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
                    v.performHapticFeedback(1);
                    if (card0 instanceof ViewGroup) {
                        ViewGroup vg = (ViewGroup) card0;
                        for (int ci = 1; ci < vg.getChildCount(); ci++) vg.getChildAt(ci).setVisibility(View.VISIBLE);
                    }
                    scrollUnderBar(page, card0.getTop() - px(8));
                } });
                tb.setContentDescription("Section " + secs.get(i)[1]);
                strip.addView(tb, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, px(BAR_H)));
                tabs[i] = tb;
            }
            final int[] lit = {-1};
            final Runnable place = new Runnable() { public void run() {
                int sy = sv.getScrollY(), y = hold.getTop() - sy;
                boolean pin = y <= insetTop;
                hs.setTranslationY(Math.max(insetTop, y));
                scrim.getLayoutParams().height = insetTop; scrim.setVisibility(pin ? View.VISIBLE : View.GONE);
                if (pin != pinned[0]) { pinned[0] = pin; barBg.invalidateSelf(); }
                // the section on screen: the last one whose top has passed under the bar (the last one at the very end)
                int line = sy + insetTop + px(BAR_H) + px(24), on = 0;
                for (int i = 0; i < secs.size(); i++) if (((View) secs.get(i)[2]).getTop() <= line) on = i;
                if (!sv.canScrollVertically(1) && sy > 0) on = secs.size() - 1;
                if (on == lit[0]) return;
                lit[0] = on;
                for (int i = 0; i < tabs.length; i++) {
                    boolean a = i == on;
                    tabs[i].setTextColor(a ? onSurface : onSurfaceVar);
                    tabs[i].setBackground(a ? tabMark() : null);
                    tabs[i].setSelected(a);
                }
                final TextView at = tabs[on];
                hs.post(new Runnable() { public void run() { hs.smoothScrollTo(Math.max(0, at.getLeft() - px(40)), 0); } });
            } };
            sv.setOnScrollChangeListener(new View.OnScrollChangeListener() { public void onScrollChange(View v, int x, int y, int ox, int oy) { place.run(); } });
            colP.addOnLayoutChangeListener(new View.OnLayoutChangeListener() { public void onLayoutChange(View v, int l, int t, int r, int b, int ol, int ot, int or, int ob) { place.run(); } });
            barPlace.add(place);
            place.run();
        }
    }

    /** the lit tab's mark: an accent bar along its foot with the right end cut up, as the header's rule */
    Drawable tabMark() {
        return new Drawable() {
            final Paint q = new Paint(Paint.ANTI_ALIAS_FLAG);
            final android.graphics.Path p = new android.graphics.Path();
            @Override public void draw(Canvas c) {
                android.graphics.Rect r = getBounds();
                float h = 3 * dp, y = r.bottom - h - 2 * dp, x0 = r.left + 6 * dp, x1 = r.right - 6 * dp;
                p.reset(); p.moveTo(x0, y); p.lineTo(x1 - h, y); p.lineTo(x1, y + h); p.lineTo(x0, y + h); p.close();
                q.setStyle(Paint.Style.FILL); q.setColor(primary); c.drawPath(p, q);
                q.setColor(withAlpha(primary, 0.10f)); c.drawRect(x0, r.top + 6 * dp, x1, y, q);
            }
            @Override public void setAlpha(int a) { }
            @Override public void setColorFilter(android.graphics.ColorFilter f) { }
            @Override public int getOpacity() { return android.graphics.PixelFormat.TRANSLUCENT; }
        };
    }

    /** a label inside a card that opens a run of related rows: "// NOTIFICATIONS", mono, in the accent */
    void subhead(LinearLayout parent, String title) {
        TextView t = text("// " + title.toUpperCase(Locale.getDefault()), 11, primary, false);
        t.setTypeface(MetroShade.mono(this));
        t.setPadding(0, px(18), 0, px(4));
        parent.addView(t);
    }

    void page(FrameLayout host, String title, String subtitle) {
        ScrollView sv = new ScrollView(this);
        sv.setClipToPadding(false);
        sv.setBackgroundColor(surface);
        col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        sv.addView(col);
        MetroShade.fonts(this);
        LinearLayout hd = new LinearLayout(this);                 // the title
        hd.setOrientation(LinearLayout.VERTICAL);
        hd.setPadding(0, px(28), 0, px(6));
        TextView h = text(title.isEmpty() ? "Settings" : title, 34, onSurface, false);
        h.setTypeface(MetroShade.light);
        h.setIncludeFontPadding(false);
        LinearLayout hr = new LinearLayout(this); hr.setGravity(Gravity.BOTTOM); hr.addView(h, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        // a sub page: back to the list
        if (!title.isEmpty()) {
            TextView bk = text("all settings", 14, onSurfaceVar, false);
            bk.setPadding(px(12), 0, 0, px(4));
            hr.addView(bk);
            hd.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { select(0); } });
        }
        hd.addView(hr);
        col.addView(hd);
        TextView sub = text(subtitle, 13, onSurfaceVar, false);
        sub.setPadding(0, px(6), 0, px(18));
        col.addView(sub);
        FrameLayout wrap = new FrameLayout(this);
        wrap.addView(sv, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        wrap.setVisibility(View.GONE);
        host.addView(wrap, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        pageViews.add(sv); pageCols.add(col); pageWraps.add(wrap);
    }

    void select(int k) {
        if (k == tab && pageWraps.get(k).getVisibility() == View.VISIBLE) { ((ScrollView) pageViews.get(k)).smoothScrollTo(0, 0); return; }
        final int dir = k >= tab ? 1 : -1;
        tab = k;
        sp.edit().putInt("uiTab", k).apply();
        for (int i = 0; i < pageWraps.size(); i++) pageWraps.get(i).setVisibility(i == k ? View.VISIBLE : View.GONE);
        if (k < pageViews.size() && !Metro.calm(this)) {           // parallax (the heading slower) and decode (not with reduce motion)
            final View pv = pageViews.get(k); ((ScrollView) pv).scrollTo(0, 0);
            android.view.animation.DecelerateInterpolator dec = new android.view.animation.DecelerateInterpolator(1.8f);
            pv.setTranslationX(dir * px(56)); pv.animate().translationX(0).setDuration(280).setInterpolator(dec).start();
            LinearLayout col = pageCols.get(k);
            for (int i = 0; i < Math.min(2, col.getChildCount()); i++) {
                View hv = col.getChildAt(i);
                hv.setTranslationX(-dir * px(28)); hv.animate().translationX(0).setDuration(320).setInterpolator(dec).start();
            }
        }
        if (k == 0 && tree0.search != null) { tree0.search.setText(""); tree0.search.clearFocus(); }
    }

    /** single-select chip row stored as an int pref */
    View chipItem(String headline, String supporting, final String key, final int def, final int[] val, final String[] lab) {
        defaults.add(new Object[]{key, headline, def});
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(0, px(10), 0, px(6));
        box.addView(text(headline, 16, onSurface, false));
        if (supporting != null) box.addView(text(supporting, 14, onSurfaceVar, false));
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        final TextView[] ch = new TextView[val.length];
        final Runnable paint = new Runnable() { public void run() {
            int cur = sp.getInt(key, def);
            for (int i = 0; i < ch.length; i++) {
                boolean on = val[i] == cur;
                ch[i].setText((on ? "\u25aa " : "") + lab[i].toUpperCase(Locale.getDefault()));
                ch[i].setTextColor(on ? primary : onSurfaceVar);
                ch[i].setBackground(ripple(new Glass.Cut(0xFF000000, on ? primary : outlineVar, px(5), on ? Math.max(2, Math.round(1.4f * dp)) : Math.max(1, px(1)), 0, 0, 0), 0, primary));
                ch[i].setContentDescription(headline + ": " + lab[i] + (on ? ", selected" : ""));
            }
        } };
        for (int i = 0; i < val.length; i++) {
            final int v = val[i];
            ch[i] = text("", 11, onSurfaceVar, false);
            ch[i].setTypeface(MetroShade.mono(this)); ch[i].setLetterSpacing(0.06f);
            ch[i].setGravity(Gravity.CENTER);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, px(34), 1f);
            lp.rightMargin = px(6); lp.topMargin = px(8); lp.bottomMargin = px(4);
            row.addView(ch[i], lp);
            ch[i].setOnClickListener(new View.OnClickListener() { public void onClick(View x) { sp.edit().putInt(key, v).apply(); paint.run(); } });
        }
        box.addView(row);
        paint.run();
        deps.reg(key, box, box);
        return box;
    }

    // ------------------------------------------------------------------ backup + diagnostics (v31 -> SettingsSystem)
    static final int RC_EXPORT = 9101, RC_IMPORT = 9102, RC_EXPORT_ENC = 9103, RC_PAGER = 9104;
    TextView backupStatus;
    char[] backupPass;

    void askPassword(String title, boolean twice, Backup.Pass then) { SettingsSystem.askPassword(this, title, twice, then); }

    @Override protected void onActivityResult(int rc, int res, Intent data) {
        super.onActivityResult(rc, res, data);
        SettingsSystem.handleActivityResult(this, rc, res, data);
    }

    String diagText() { return SettingsSystem.diagText(this); }

    // ------------------------------------------------------------------ permissions (v24)
    static final String P_COARSE = "android.permission.ACCESS_COARSE_LOCATION", P_FINE = "android.permission.ACCESS_FINE_LOCATION";

    boolean has(String p) { return checkSelfPermission(p) == 0; }

    Glass glass() { return new Glass(this, dark, null); }

    /** a setting with many choices: shows the current one, a tap opens the list */
    View pickItem(final String headline, final String key, final int def, final String[] names) {
        LinearLayout r = new LinearLayout(this);
        r.setOrientation(LinearLayout.VERTICAL);
        r.setPadding(0, px(10), 0, px(10));
        r.addView(text(headline, 16, onSurface, false));
        final TextView cur = text("", 14, primary, false);
        r.addView(cur);
        final Runnable paint = new Runnable() { public void run() { int v = sp.getInt(key, def); cur.setText(v >= 0 && v < names.length ? names[v] : names[0]); } };
        paint.run();
        r.setBackground(ripple(new ColorDrawable(Color.TRANSPARENT), 0, onSurface));
        r.setClickable(true);
        r.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
            glass().list(headline, names, sp.getInt(key, def), new Glass.Pick() { public void on(int w) { sp.edit().putInt(key, w).apply(); paint.run(); } }).show();
        } });
        deps.reg(key, r, r);
        return r;
    }

    void appSettings() {
        try {
            startActivity(new Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, android.net.Uri.fromParts("package", getPackageName(), null)));
        } catch (Exception ignored) { }
    }

    static String ago(long ms) {
        long m = Math.max(0, ms / 60000);
        if (m < 1) return "under a minute";
        if (m < 60) return m + " min";
        if (m < 2880) return (m / 60) + " h";
        return (m / 1440) + " days";
    }

    // ------------------------------------------------------------------ components
    TextView text(String t, float spSize, int color, boolean medium) {
        TextView v = new TextView(this);
        v.setText(Calm.say(t)); v.setTextColor(color); v.setTextSize(TypedValue.COMPLEX_UNIT_SP, spSize);
        MetroShade.fonts(this);                                      // the launcher's family, not the system's
        v.setTypeface(medium ? MetroShade.semi : MetroShade.regular);
        v.setLineSpacing(0, 1.15f);
        return v;
    }

    TextView body(String t) { TextView v = text(t, 14, onSurfaceVar, false); v.setPadding(0, px(6), 0, px(6)); return v; }

    Drawable shape(int fill, float radiusDp, int strokeCol, float strokeDp) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(fill); g.setCornerRadius(0);                   // Metro: square everything
        if (strokeDp > 0) g.setStroke(Math.max(1, px(strokeDp)), strokeCol);
        return g;
    }

    /** a drawable with a tint over it, for a finger that is down: it draws the row's own one, which Android can't copy (Glass.Cut has no constant state) */
    private static final class Pressed extends Drawable {
        private final Drawable under; private final int tint;
        Pressed(Drawable under, int tint) { this.under = under; this.tint = tint; }
        @Override public void draw(android.graphics.Canvas c) { android.graphics.Rect was = new android.graphics.Rect(under.getBounds()); under.setBounds(getBounds()); under.draw(c); under.setBounds(was); int n = c.save(); c.clipRect(getBounds()); c.drawColor(tint); c.restoreToCount(n); }
        @Override public void setAlpha(int a) { }
        @Override public void setColorFilter(android.graphics.ColorFilter f) { }
        @Override public int getOpacity() { return android.graphics.PixelFormat.TRANSLUCENT; }
    }

    Drawable ripple(Drawable content, float radiusDp, int stateColor) {
        // Metro press: a flat tint while the finger is down, no ripple
        android.graphics.drawable.StateListDrawable sl = new android.graphics.drawable.StateListDrawable();
        sl.addState(new int[]{android.R.attr.state_pressed}, new Pressed(content, withAlpha(stateColor, 0.18f)));
        sl.addState(new int[0], content);
        return sl;
    }

    /** M3 filled card with title (titleMedium) and optional supporting text */
    final java.util.ArrayList<Object[]> sections = new java.util.ArrayList<Object[]>();   // {page index, title, card} for the jump chips

    LinearLayout card(String title, String supporting) {
        final LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        sections.add(new Object[]{pageCols.size() - 1, title, c});
        c.setPadding(px(8), px(14), px(4), px(16));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = px(12);
        col.addView(c, lp);
        LinearLayout hdr = new LinearLayout(this);
        hdr.setOrientation(LinearLayout.HORIZONTAL);
        hdr.setGravity(Gravity.CENTER_VERTICAL);
        TextView ct0 = text(title, 20, Metro.TEXT, false);
        ct0.setTypeface(MetroShade.light);
        final TextView chev = text("fold", 13, onSurfaceVar, false);
        chev.setTypeface(MetroShade.mono(this));
        chev.setPadding(px(12), 0, 0, 0);
        hdr.addView(ct0, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        hdr.addView(chev);
        final boolean[] collapsed = {false};
        hdr.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
            collapsed[0] = !collapsed[0];
            chev.setText(collapsed[0] ? "open" : "fold");
            chev.setTextColor(collapsed[0] ? primary : onSurfaceVar);
            for (int i = 1; i < c.getChildCount(); i++) c.getChildAt(i).setVisibility(collapsed[0] ? View.GONE : View.VISIBLE);
        } });
        c.addView(hdr);
        if (supporting != null) { TextView s2 = text(supporting, 13, onSurfaceVar, false); s2.setPadding(0, px(4), 0, px(8)); c.addView(s2); }
        return c;
    }

    void divider(LinearLayout parent) {
        View v = new View(this); v.setBackgroundColor(outlineVar);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, px(1)));
        lp.topMargin = px(4); lp.bottomMargin = px(4);
        parent.addView(v, lp);
    }

    LinearLayout row() {
        LinearLayout r = new LinearLayout(this);
        r.setOrientation(LinearLayout.HORIZONTAL);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setPadding(0, px(8), 0, px(4));
        return r;
    }

    TextView button(String label, int kind, View.OnClickListener l) {
        // sleek Tokyo Night chamfered button (0 filled accent, 1 tinted tonal + accent border, 2 outlined)
        TextView b = text(label, 15, kind == 2 ? onSurface : primary, false);
        b.setTypeface(MetroShade.mono(this));
        b.setGravity(Gravity.CENTER);
        b.setMinHeight(px(38)); b.setMinimumHeight(px(38));
        b.setPadding(px(14), 0, px(16), 0);
        int edge = kind == 2 ? outlineVar : primary;
        b.setBackground(ripple(new Glass.Cut(0, edge, px(6), Math.max(1, px(1)), 0, 0, 0), 0, primary));
        b.setClickable(true); b.setFocusable(true);
        b.setOnClickListener(l);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, px(38));
        lp.topMargin = px(4); lp.bottomMargin = px(4);
        b.setLayoutParams(lp);
        return b;
    }

    /** M3 list item (56/72 dp) with trailing switch; the whole row toggles */
    /** a switch's value; a key that an older TN-HUD stored as something else (a string) is dropped and reads as its default, instead of crashing this screen */
    boolean bool(String key, boolean def) { return Prefs.bool(sp, key, def); }

    View switchItem(String headline, String supporting, final String key, boolean def, final Runnable after) {
        defaults.add(new Object[]{key, headline, def});
        LinearLayout r = new LinearLayout(this);
        r.setOrientation(LinearLayout.HORIZONTAL);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setMinimumHeight(px(supporting == null ? 56 : 72));
        r.setPadding(0, px(8), 0, px(8));
        LinearLayout tx = new LinearLayout(this); tx.setOrientation(LinearLayout.VERTICAL);
        tx.addView(text(headline, 16, onSurface, false));
        if (supporting != null) tx.addView(text(supporting, 14, onSurfaceVar, false));
        r.addView(tx, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        final M3Switch sw = new M3Switch(this, bool(key, def));
        LinearLayout.LayoutParams sl = new LinearLayout.LayoutParams(px(64), px(48)); sl.leftMargin = px(12);
        r.addView(sw, sl);
        r.setBackground(ripple(new ColorDrawable(Color.TRANSPARENT), 8, onSurface));
        r.setClickable(true);
        r.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                boolean on = !sw.on; sw.set(on);
                sp.edit().putBoolean(key, on).apply();
                if (after != null) after.run();
                where.updateLocStatus();
            }
        });
        r.setContentDescription(headline);
        deps.reg(key, r, tx);
        return r;
    }

    View multiItem(final String headline, String supporting, final String[] labels, final String[] keys, final boolean[] defs, final Runnable after) {
        LinearLayout r = new LinearLayout(this);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setMinimumHeight(px(72));
        r.setPadding(0, px(8), 0, px(8));
        LinearLayout tx = new LinearLayout(this); tx.setOrientation(LinearLayout.VERTICAL);
        tx.addView(text(headline, 16, onSurface, false));
        if (supporting != null) tx.addView(text(supporting, 14, onSurfaceVar, false));
        r.addView(tx, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        final TextView n = text("", 14, primary, false); n.setPadding(px(16), 0, 0, 0);
        final Runnable count = new Runnable() { public void run() {
            int k = 0; for (int i = 0; i < keys.length; i++) if (sp.getBoolean(keys[i], defs == null || defs[i])) k++;
            n.setText(k + " of " + keys.length + " \u203a");
        } };
        count.run();
        r.addView(n);
        r.setBackground(ripple(new ColorDrawable(Color.TRANSPARENT), 8, onSurface));
        r.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
            boolean[] on = new boolean[keys.length];
            for (int i = 0; i < keys.length; i++) on[i] = sp.getBoolean(keys[i], defs == null || defs[i]);
            glass().multi(headline, labels, on, new String[]{"Cancel", "Save"}, new Glass.Multi() { public void on(boolean[] c) {
                SharedPreferences.Editor e = sp.edit(); for (int i = 0; i < keys.length; i++) e.putBoolean(keys[i], c[i]); e.apply();
                count.run(); if (after != null) after.run();
            } }).show();
        } });
        r.setContentDescription(headline);
        deps.reg(keys[0], r, tx);
        return r;
    }

    /** M3 outlined text field: 56 dp, 4 dp corners, label resting on the outline */
    EditText outlinedField(LinearLayout parent, String label, String value) {
        FrameLayout f = new FrameLayout(this);
        f.setPadding(0, px(8), 0, 0);
        final EditText e = new EditText(this);
        e.setText(value); e.setSingleLine(true); Metro.shrinkable(e);
        e.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_WORDS);
        e.setImeOptions(EditorInfo.IME_ACTION_DONE);
        e.setTextColor(onSurface); e.setHintTextColor(onSurfaceVar);
        e.setTextSize(TypedValue.COMPLEX_UNIT_SP, 18);
        e.setHint("e.g. Sandefjord");
        e.setPadding(px(16), 0, px(16), 0);
        final GradientDrawable bg = (GradientDrawable) shape(Color.TRANSPARENT, 4, outline, 1);
        e.setBackground(bg);
        e.setOnFocusChangeListener(new View.OnFocusChangeListener() {
            public void onFocusChange(View v, boolean has) { bg.setStroke(px(has ? 2 : 1), has ? primary : outline); }
        });
        f.addView(e, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, px(56)));
        TextView lab = text(label, 12, primary, false);
        lab.setBackgroundColor(surf);
        lab.setPadding(px(4), 0, px(4), 0);
        FrameLayout.LayoutParams ll = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        ll.leftMargin = px(12); ll.topMargin = -px(8);
        f.addView(lab, ll);
        parent.addView(f);
        return e;
    }

    /** the settings switch: the word on, bright over a line, or off */
    class M3Switch extends View {
        boolean on; float t; final Paint pt = new Paint(Paint.ANTI_ALIAS_FLAG);

        M3Switch(Context c, boolean initial) { super(c); on = initial; t = initial ? 1 : 0; setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO); }

        void set(boolean v) {
            on = v; ValueAnimator a = ValueAnimator.ofFloat(t, v ? 1 : 0); a.setDuration(180);
            a.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() { public void onAnimationUpdate(ValueAnimator an) { t = (Float) an.getAnimatedValue(); invalidate(); } }); a.start();
        }

        @Override protected void onDraw(Canvas c) {
            float r = getWidth() - 4 * dp, w = 30 * dp, y = getHeight() / 2f;
            pt.setTypeface(MetroShade.regular);
            pt.setTextSize(15 * getResources().getDisplayMetrics().scaledDensity);
            pt.setTextAlign(Paint.Align.RIGHT);
            pt.setColor(blend(0xFF565F89, primary, t));
            c.drawText(t > 0.5f ? "on" : "off", r, y + 5 * dp, pt);
            pt.setStrokeWidth(Math.max(1, 1.4f * dp));
            pt.setColor(outlineVar);
            c.drawLine(r - w, y + 13 * dp, r, y + 13 * dp, pt);
            pt.setColor(primary); if (t > 0.01f) c.drawLine(r - w, y + 13 * dp, r - w + w * t, y + 13 * dp, pt);
        }
    }

    // ---- assistant, bin days, weather app & geocode (extracted to SettingsPlaces)
    View assistantItem() { return SettingsPlaces.assistantItem(this); }
    View binItem() { return SettingsPlaces.binItem(this); }
    View wxAppItem() { return SettingsPlaces.wxAppItem(this); }
    String appLabel(String pkg, String def) { return SettingsPlaces.appLabel(this, pkg, def); }

    // ------------------------------------------------------------------ actions
    void applyWallpaper() {
        Intent i = new Intent(WallpaperManager.ACTION_CHANGE_LIVE_WALLPAPER);
        i.putExtra(WallpaperManager.EXTRA_LIVE_WALLPAPER_COMPONENT, new ComponentName(this, HudWallpaper.class));
        try { startActivity(i); } catch (Exception e) { startActivity(new Intent(WallpaperManager.ACTION_LIVE_WALLPAPER_CHOOSER)); }
    }

    void geocode(String q) { SettingsPlaces.geocode(this, q); }
    static String get(URL u) throws Exception { return SettingsPlaces.get(u); }
}
