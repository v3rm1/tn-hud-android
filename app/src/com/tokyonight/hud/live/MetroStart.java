package com.tokyonight.hud.live;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.DashPathEffect;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.SystemClock;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.Locale;

/**
 * The launcher's Metro start screen (pref lnLook = 1): a scrolling grid of live tiles over the HUD wallpaper.
 * Tiles: clock + weather, apps (unread count, latest notification peeking in on medium / wide tiles), aurora
 * (Kp, sparkline, Bz, clouds, next ISS pass), calendar (flips between the next two events), music, system, and
 * an add tile. Data comes from the wallpaper engine (HudBus.data) and from TN-HUD Link, both in this process.
 * Pinned tiles live in pref msTiles as "kind,size,appKey;..."; the colour mode in msTileMode (0 solid, 1 outline, 2 mono).
 */
final class MetroStart {
    static final int K_CLOCK = 0, K_APP = 1, K_AURORA = 2, K_CAL = 3, K_MUSIC = 4, K_SYS = 5, K_ADD = 6;
    static final int S_SMALL = 0, S_MEDIUM = 1, S_WIDE = 2;
    static final String[] KIND_NAME = {"Clock + weather", "App", "Aurora", "Calendar", "Music", "System"};

    static final class Tile {
        int kind, size; String key;
        final RectF r = new RectF();
        Tile(int kind, int size, String key) { this.kind = kind; this.size = size; this.key = key; }
        int w() { return size == S_SMALL ? 1 : size == S_MEDIUM ? 2 : 4; }
        int h() { return size == S_SMALL ? 1 : 2; }
    }

    final HudLauncher l;
    final SharedPreferences sp;
    final float dp, sd;
    final FrameLayout view;
    final StartScroll scroll;
    final Grid grid;
    final TextView sub;
    LinearLayout head;
    final ArrayList<Tile> tiles = new ArrayList<Tile>();
    boolean loaded;

    MetroStart(HudLauncher launcher) {
        l = launcher;
        sp = l.sp;
        dp = l.dp;
        sd = l.getResources().getDisplayMetrics().scaledDensity;
        MetroShade.fonts(l);

        view = new FrameLayout(l);
        view.setBackgroundColor(0xFF000000);
        view.setFitsSystemWindows(true);

        scroll = new StartScroll(l);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setOverScrollMode(View.OVER_SCROLL_NEVER);
        LinearLayout col = new LinearLayout(l);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(px(16), 0, px(16), px(80));

        head = new LinearLayout(l);
        head.setGravity(Gravity.BOTTOM);
        TextView title = l.ctv("start", 64, Metro.TEXT, MetroShade.light);
        title.setLetterSpacing(-0.02f);
        title.setOnLongClickListener(new View.OnLongClickListener() { public boolean onLongClick(View v) { startMenu(); return true; } });
        head.addView(title);
        TextView sky = l.ctv(" \u00B7 sky", 64, Metro.LINE, MetroShade.light);
        sky.setLetterSpacing(-0.02f);
        sky.setSingleLine(true);
        sky.setContentDescription("Sky: show the HUD");
        sky.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { l.peekHud(true); } });
        head.addView(sky);
        TextView sys = l.ctv(" \u00B7 sys", 64, Metro.LINE, MetroShade.light);
        sys.setLetterSpacing(-0.02f);
        sys.setSingleLine(true); sys.setEllipsize(null); sys.setHorizontallyScrolling(true);   // panorama: runs off the edge
        sys.setContentDescription("System: open the panel");
        sys.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { l.openPanel(); } });
        head.addView(sys, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        LinearLayout.LayoutParams hl = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        hl.leftMargin = -px(2); hl.topMargin = px(6);
        col.addView(head, hl);
        sub = l.tv("", 11, Metro.DIM);
        sub.setPadding(0, px(4), 0, px(12));
        col.addView(sub);
        grid = new Grid(l);
        col.addView(grid, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        scroll.addView(col);
        view.addView(scroll, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        // ---- bottom: hint and the round "all apps" arrow, over a fade to black
        LinearLayout foot = new LinearLayout(l);
        foot.setGravity(Gravity.BOTTOM);
        foot.setPadding(px(16), 0, px(16), px(14));
        foot.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{0x00000000, 0xFF000000, 0xFF000000}));
        TextView hint = l.tv("\u2190 apps \u00b7 \u21e3 panel \u00b7 hold to edit", 11, Metro.DIM);
        hint.setPadding(0, 0, 0, px(12));
        foot.addView(hint, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView arrow = l.tv("\u2192", 18, Metro.TEXT);
        arrow.setGravity(Gravity.CENTER);
        GradientDrawable ring = new GradientDrawable(); ring.setShape(GradientDrawable.OVAL); ring.setStroke(Math.max(1, px(1)), Metro.TEXT);
        arrow.setBackground(ring);
        arrow.setContentDescription("All apps");
        arrow.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { l.openDrawer(); } });
        foot.addView(arrow, new LinearLayout.LayoutParams(px(44), px(44)));
        view.addView(foot, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, px(72), Gravity.BOTTOM));
    }

    int px(float v) { return Math.round(v * dp); }

    // ------------------------------------------------------------------ tiles: load, defaults, save, edit
    void load() {
        tiles.clear();
        String s = sp.getString("msTiles", null);
        if (s == null) { defaults(); return; }
        for (String e : s.split(";")) {
            String[] f = e.split(",", 3);
            if (f.length < 2) continue;
            try {
                int k = Integer.parseInt(f[0]), z = Integer.parseInt(f[1]);
                String key = f.length > 2 && f[2].length() > 0 ? f[2] : null;
                if (k == K_APP && (key == null || app(key) == null)) continue;      // uninstalled app: drop the tile
                if (k >= K_CLOCK && k < K_ADD) tiles.add(new Tile(k, z, key));
            } catch (NumberFormatException ignored) { }
        }
        loaded = true;
    }

    void save() {
        StringBuilder b = new StringBuilder();
        for (Tile t : tiles) {
            if (b.length() > 0) b.append(';');
            b.append(t.kind).append(',').append(t.size).append(',').append(t.key == null ? "" : t.key);
        }
        sp.edit().putString("msTiles", b.toString()).apply();
    }

    /** first start: the concept's layout, with apps that are installed (small app slots fall back to frequent apps) */
    void defaults() {
        if (l.apps.isEmpty()) return;                              // apps not loaded yet: try again on the next refresh
        tiles.add(new Tile(K_CLOCK, S_WIDE, null));
        HudLauncher.App msg = byPkg("com.whatsapp", "org.telegram.messenger", "org.thoughtcrime.securesms", "com.google.android.apps.messaging", "com.samsung.android.messaging");
        if (msg != null) tiles.add(new Tile(K_APP, S_MEDIUM, msg.key));
        ArrayList<String> used = new ArrayList<String>();
        if (msg != null) used.add(msg.key);
        HudLauncher.App[] small = {
                byPkg(resolvePkg(new Intent(Intent.ACTION_DIAL)), "com.google.android.dialer", "com.samsung.android.dialer"),
                byPkg("com.google.android.gm", "com.samsung.android.email.provider", "com.microsoft.office.outlook"),
                byPkg("com.termux"),
                byPkg("com.github.android")};
        int n = 0;
        for (HudLauncher.App a : small) if (a != null && !used.contains(a.key)) { tiles.add(new Tile(K_APP, S_SMALL, a.key)); used.add(a.key); n++; }
        for (HudLauncher.App a : frequent()) { if (n >= 4) break; if (!used.contains(a.key)) { tiles.add(new Tile(K_APP, S_SMALL, a.key)); used.add(a.key); n++; } }
        tiles.add(new Tile(K_AURORA, S_WIDE, null));
        tiles.add(new Tile(K_CAL, S_MEDIUM, null));
        tiles.add(new Tile(K_MUSIC, S_MEDIUM, null));
        HudLauncher.App cam = byPkg(resolvePkg(new Intent(android.provider.MediaStore.ACTION_IMAGE_CAPTURE)), "com.sec.android.app.camera", "com.google.android.GoogleCamera");
        HudLauncher.App map = byPkg("com.google.android.apps.maps", "net.osmand", "app.organicmaps");
        if (cam != null && !used.contains(cam.key)) tiles.add(new Tile(K_APP, S_SMALL, cam.key));
        if (map != null && !used.contains(map.key)) tiles.add(new Tile(K_APP, S_SMALL, map.key));
        tiles.add(new Tile(K_SYS, S_SMALL, null));
        loaded = true;
        save();
    }

    String resolvePkg(Intent i) {
        try {
            android.content.pm.ResolveInfo r = l.getPackageManager().resolveActivity(i, 0);
            if (r != null && r.activityInfo != null && !"android".equals(r.activityInfo.packageName)) return r.activityInfo.packageName;
        } catch (Throwable ignored) { }
        return null;
    }

    HudLauncher.App byPkg(String... pkgs) {
        for (String p : pkgs) {
            if (p == null) continue;
            for (HudLauncher.App a : l.apps) if (!a.work && a.cn.getPackageName().equals(p)) return a;
        }
        return null;
    }

    ArrayList<HudLauncher.App> frequent() {
        final long now = System.currentTimeMillis();
        ArrayList<HudLauncher.App> fr = new ArrayList<HudLauncher.App>();
        for (HudLauncher.App a : l.apps) if (a.now(now) > 0.05f && !l.hidden(a)) fr.add(a);
        java.util.Collections.sort(fr, new java.util.Comparator<HudLauncher.App>() {
            public int compare(HudLauncher.App x, HudLauncher.App y) { return Float.compare(y.now(now), x.now(now)); }
        });
        return fr;
    }

    HudLauncher.App app(String key) {
        if (key == null) return null;
        for (HudLauncher.App a : l.apps) if (a.key.equals(key)) return a;
        return null;
    }

    boolean has(int kind) { for (Tile t : tiles) if (t.kind == kind) return true; return false; }

    void pin(String key) {
        for (Tile t : tiles) if (t.kind == K_APP && key.equals(t.key)) return;
        tiles.add(new Tile(K_APP, S_SMALL, key));
        save(); refresh();
    }

    /** apps, refreshed by the launcher whenever its list or Link changes */
    void refresh() {
        if (!loaded || tiles.isEmpty() && sp.getString("msTiles", null) == null) load();
        int n = tiles.size();
        sub.setText(Build.MODEL.toLowerCase(Locale.ROOT).replace(' ', '-') + " \u00b7 " + n + " tile" + (n == 1 ? "" : "s") + " \u00b7 pinned");
        grid.requestLayout();
        grid.invalidate();
    }

    void tileMenu(final Tile t) {
        final ArrayList<String> items = new ArrayList<String>();
        final ArrayList<Runnable> acts = new ArrayList<Runnable>();
        final HudLauncher.App a = t.kind == K_APP ? app(t.key) : null;
        if (a != null) {
            items.add("Open " + a.label); acts.add(new Runnable() { public void run() { l.launch(a); } });
        }
        if (t.kind == K_MUSIC && Link.mPkg != null) {
            items.add("Open player"); acts.add(new Runnable() { public void run() { openPkg(Link.mPkg); } });
        }
        int[] allowed = t.kind == K_APP ? new int[]{S_SMALL, S_MEDIUM, S_WIDE}
                : t.kind == K_CAL || t.kind == K_MUSIC ? new int[]{S_MEDIUM, S_WIDE}
                : t.kind == K_SYS ? new int[]{S_SMALL} : new int[]{S_WIDE};
        String[] nm = {"Size: small", "Size: medium", "Size: wide"};
        for (final int z : allowed) if (z != t.size) {
            items.add(nm[z]); acts.add(new Runnable() { public void run() { t.size = z; save(); refresh(); } });
        }
        final int i = tiles.indexOf(t);
        if (i > 0) { items.add("Move earlier"); acts.add(new Runnable() { public void run() { tiles.remove(i); tiles.add(i - 1, t); save(); refresh(); } }); }
        if (i < tiles.size() - 1) { items.add("Move later"); acts.add(new Runnable() { public void run() { tiles.remove(i); tiles.add(i + 1, t); save(); refresh(); } }); }
        items.add("Unpin"); acts.add(new Runnable() { public void run() { tiles.remove(t); save(); refresh(); } });
        String head = a != null ? a.label : KIND_NAME[t.kind];
        l.glass().list(head, items.toArray(new String[0]), -1, new Glass.Pick() { public void on(int w) { acts.get(w).run(); } }).show();
    }

    void addMenu() {
        final ArrayList<String> items = new ArrayList<String>();
        final ArrayList<Integer> kinds = new ArrayList<Integer>();
        items.add("App\u2026"); kinds.add(K_APP);
        for (int k = K_CLOCK; k < K_ADD; k++) if (k != K_APP && !has(k)) { items.add(KIND_NAME[k]); kinds.add(k); }
        l.glass().list("Pin a tile", items.toArray(new String[0]), -1, new Glass.Pick() { public void on(int w) {
            int k = kinds.get(w);
            if (k == K_APP) { pickApp(); return; }
            tiles.add(new Tile(k, k == K_SYS ? S_SMALL : k == K_CAL || k == K_MUSIC ? S_MEDIUM : S_WIDE, null));
            save(); refresh();
        } }).show();
    }

    void pickApp() {
        final ArrayList<HudLauncher.App> L = new ArrayList<HudLauncher.App>();
        for (HudLauncher.App a : l.apps) if (!l.hidden(a)) L.add(a);
        String[] names = new String[L.size()];
        for (int i = 0; i < names.length; i++) names[i] = L.get(i).label + (L.get(i).work ? " (work)" : "");
        l.glass().list("Pin an app", names, -1, new Glass.Pick() { public void on(int w) { pin(L.get(w).key); } }).show();
    }

    void startMenu() {
        final String[] items = {"Pin a tile\u2026", "Tile colours: solid", "Tile colours: outline", "Tile colours: mono", "Reset tiles", "Show the HUD", "HUD settings"};
        l.glass().list("start", items, sp.getInt("msTileMode", 0) + 1, new Glass.Pick() { public void on(int w) {
            if (w == 0) addMenu();
            else if (w <= 3) { sp.edit().putInt("msTileMode", w - 1).apply(); grid.invalidate(); }
            else if (w == 4) { sp.edit().remove("msTiles").apply(); tiles.clear(); loaded = false; load(); refresh(); }
            else if (w == 5) l.peekHud(true);
            else l.openSettings();
        } }).show();
    }

    void openPkg(String pkg) {
        try { Intent i = l.getPackageManager().getLaunchIntentForPackage(pkg); if (i != null) l.startActivity(i); } catch (Exception ignored) { }
    }

    void startIntent(Intent i) {
        try { l.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); } catch (Exception ignored) { }
    }

    void tap(Tile t) {
        switch (t.kind) {
            case K_APP: {
                final HudLauncher.App a = app(t.key);
                if (a != null) { grid.turnstileOut(); grid.postDelayed(new Runnable() { public void run() { l.launch(a); } }, 180); }
                break;
            }
            case K_CLOCK: startIntent(new Intent(android.provider.AlarmClock.ACTION_SHOW_ALARMS)); break;
            case K_AURORA: l.peekHud(true); break;                 // the HUD itself has the full sky picture
            case K_CAL: startIntent(Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_CALENDAR)); break;
            case K_MUSIC:
                if (Link.mediaActive()) { Link.send(l, "media", "toggle", 0); grid.postDelayed(new Runnable() { public void run() { grid.invalidate(); } }, 400); }
                else startIntent(Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_MUSIC));
                break;
            case K_SYS: startIntent(new Intent(Intent.ACTION_POWER_USAGE_SUMMARY)); break;
            default: addMenu(); break;
        }
    }

    // ------------------------------------------------------------------ scroll container: pull down at the top, swipe left
    final class StartScroll extends ScrollView {
        float x0, y0; boolean atTop;
        StartScroll(Context c) { super(c); }
        /** panorama motion: the big header and its sub line scroll at about half the speed of the tiles */
        @Override protected void onScrollChanged(int x, int y, int ox, int oy) {
            super.onScrollChanged(x, y, ox, oy);
            float py = y * 0.45f;
            if (head != null) head.setTranslationY(py);
            sub.setTranslationY(py * 0.8f);
        }
        @Override public boolean dispatchTouchEvent(MotionEvent e) {
            if (e.getActionMasked() == MotionEvent.ACTION_DOWN) { x0 = e.getRawX(); y0 = e.getRawY(); atTop = getScrollY() == 0; }
            else if (e.getActionMasked() == MotionEvent.ACTION_UP) {
                float dx = e.getRawX() - x0, dy = e.getRawY() - y0;
                String g = null;
                if (atTop && dy > 120 * dp && dy > 1.4f * Math.abs(dx))
                    g = x0 > getResources().getDisplayMetrics().widthPixels * 0.6f ? Gestures.DOWN_RIGHT : Gestures.DOWN_LEFT;
                boolean apps = dx < -110 * dp && Math.abs(dx) > 1.6f * Math.abs(dy);
                if (g != null || apps) {
                    MotionEvent c = MotionEvent.obtain(e); c.setAction(MotionEvent.ACTION_CANCEL); super.dispatchTouchEvent(c); c.recycle();
                    if (apps) l.openDrawer(); else l.run(g);
                    return true;
                }
            }
            return super.dispatchTouchEvent(e);
        }
    }

    // ------------------------------------------------------------------ the tile grid
    static final long PEEK_MS = 7000, FLIP_MS = 9000;

    final class Grid extends View {
        final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        final Path path = new Path();
        final RectF tmp = new RectF();
        float cell, gap;
        int rowsN;
        final Tile add = new Tile(K_ADD, S_SMALL, null);
        Tile pressed;
        float dx0, dy0; boolean longFired;
        final Runnable longPress = new Runnable() { public void run() {
            longFired = true; performHapticFeedback(0);
            Tile t = pressed; pressed = null; invalidate();
            if (t == null) startMenu(); else if (t.kind == K_ADD) addMenu(); else tileMenu(t);
        } };
        final Runnable tick = new Runnable() { public void run() { invalidate(); } };

        Grid(Context c) { super(c); }

        /** lays the tiles out row by row, each at the first free spot that fits it (4 columns) */
        void layout(float width) {
            gap = 8 * dp;
            cell = (width - 3 * gap) / 4;
            ArrayList<boolean[]> occ = new ArrayList<boolean[]>();
            ArrayList<Tile> all = new ArrayList<Tile>(tiles);
            all.add(add);
            rowsN = 0;
            for (Tile t : all) {
                int w = t.w(), h = t.h();
                boolean placed = false;
                for (int r = 0; !placed; r++) {
                    while (occ.size() < r + h) occ.add(new boolean[4]);
                    for (int c = 0; c + w <= 4 && !placed; c++) {
                        boolean free = true;
                        for (int y = r; y < r + h && free; y++) for (int x = c; x < c + w; x++) if (occ.get(y)[x]) { free = false; break; }
                        if (!free) continue;
                        for (int y = r; y < r + h; y++) for (int x = c; x < c + w; x++) occ.get(y)[x] = true;
                        float l0 = c * (cell + gap), t0 = r * (cell + gap);
                        t.r.set(l0, t0, l0 + w * cell + (w - 1) * gap, t0 + h * cell + (h - 1) * gap);
                        rowsN = Math.max(rowsN, r + h);
                        placed = true;
                    }
                }
            }
        }

        @Override protected void onMeasure(int ws, int hs) {
            int w = MeasureSpec.getSize(ws);
            layout(w);
            setMeasuredDimension(w, Math.round(rowsN * cell + Math.max(0, rowsN - 1) * gap));
        }

        Tile at(float x, float y) {
            for (Tile t : tiles) if (t.r.contains(x, y)) return t;
            return add.r.contains(x, y) ? add : null;
        }

        @Override public boolean onTouchEvent(MotionEvent e) {
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    dx0 = e.getX(); dy0 = e.getY(); longFired = false;
                    pressed = at(dx0, dy0);
                    invalidate();
                    postDelayed(longPress, ViewConfiguration.getLongPressTimeout());
                    return true;
                case MotionEvent.ACTION_MOVE:
                    if (Math.hypot(e.getX() - dx0, e.getY() - dy0) > ViewConfiguration.get(getContext()).getScaledTouchSlop()) {
                        removeCallbacks(longPress);
                        if (pressed != null) { pressed = null; invalidate(); }
                    }
                    return true;
                case MotionEvent.ACTION_UP: {
                    removeCallbacks(longPress);
                    Tile t = pressed; pressed = null; invalidate();
                    if (!longFired && t != null) { playSoundEffect(android.view.SoundEffectConstants.CLICK); tap(t); }
                    return true;
                }
                case MotionEvent.ACTION_CANCEL:
                    removeCallbacks(longPress);
                    pressed = null; invalidate();
                    return true;
            }
            return true;
        }

        // ---- colours: solid (tile colour, black text), outline (coloured border and text), mono (accent on the big ones)
        int[] scheme(Tile t, int base) {
            boolean dark = base == 0 || base == Metro.TILE_BG;
            int mode = sp.getInt("msTileMode", 0);
            if (mode == 1) return dark ? new int[]{Metro.EMPTY_BG, Metro.TEXT, Metro.LINE} : new int[]{Metro.EMPTY_BG, MetroIcons.lum(base) > 0.3f ? base : Metro.TEXT, base};
            if (mode == 2) {
                boolean hero = t.kind == K_CLOCK || t.kind == K_AURORA || (t.kind == K_APP && t.size != S_SMALL);
                return hero ? new int[]{Metro.ACCENT, 0xFF000000, Metro.ACCENT} : new int[]{Metro.TILE_BG, Metro.TEXT, Metro.LINE};
            }
            return dark ? new int[]{Metro.TILE_BG, Metro.TEXT, Metro.LINE} : new int[]{base, t.kind == K_APP ? MetroIcons.on(base) : 0xFF000000, base};
        }

        int baseColour(Tile t) {
            switch (t.kind) {
                case K_CLOCK: return 0xFF7AA2F7;
                case K_AURORA: return 0xFFBB9AF7;
                case K_CAL: return 0xFFFF9E64;
                case K_MUSIC: return 0xFF7DCFFF;
                case K_SYS: return 0;
                default: {
                    HudLauncher.App a = app(t.key);
                    if (a == null) return 0;
                    MetroIcons.Art art = l.metroArt(a);
                    return art != null ? art.colour : MetroIcons.colour(l, a.cn.getPackageName());   // the app's own icon colour
                }
            }
        }

        /** tile outline; the wide clock has its top-right corner cut, the wide aurora its bottom-left */
        Path shape(Tile t, RectF r) {
            path.reset();
            float c = 22 * dp;
            if (t.kind == K_CLOCK && t.size == S_WIDE) {
                path.moveTo(r.left, r.top); path.lineTo(r.right - c, r.top); path.lineTo(r.right, r.top + c); path.lineTo(r.right, r.bottom); path.lineTo(r.left, r.bottom);
            } else if (t.kind == K_AURORA && t.size == S_WIDE) {
                path.moveTo(r.left, r.top); path.lineTo(r.right, r.top); path.lineTo(r.right, r.bottom); path.lineTo(r.left + c, r.bottom); path.lineTo(r.left, r.bottom - c);
            } else path.addRect(r, Path.Direction.CW);
            path.close();
            return path;
        }

        long nextWake;

        // ---- motion: turnstile in (tiles swing in from a hinge on the left edge, column by column, row by row),
        //      turnstile out before an app opens, and the press tilt
        final android.graphics.Camera cam = new android.graphics.Camera();
        final android.graphics.Matrix mtx = new android.graphics.Matrix();
        long enterAt, exitAt;

        void turnstileIn() { exitAt = 0; enterAt = SystemClock.uptimeMillis(); invalidate(); }
        void turnstileOut() { exitAt = SystemClock.uptimeMillis(); invalidate(); }

        /** applies the tile's motion transform; false when it is fully swung away (nothing to draw) */
        boolean motion(Canvas c, Tile t, long up) {
            int col = Math.round(t.r.left / (cell + gap)), row = Math.round(t.r.top / (cell + gap));
            float deg = 0;
            if (exitAt > 0) {
                float q = HudLauncher.smooth((up - exitAt - (row * 18 + col * 28)) / 160f);
                deg = 88 * q;
                if (q < 1) nextWake = 0; else return false;
                if (q <= 0) deg = 0;
            } else if (enterAt > 0) {
                float q = HudLauncher.smooth((up - enterAt - (row * 22 + col * 34)) / 300f);
                if (q < 1) nextWake = 0;
                if (q <= 0) return false;
                deg = -80 * (1 - q);
            }
            if (deg != 0) {
                cam.save(); cam.rotateY(deg); cam.getMatrix(mtx); cam.restore();
                float cy = t.r.centerY();
                mtx.preTranslate(0, -cy); mtx.postTranslate(0, cy);  // hinge: the screen's left edge
                c.concat(mtx);
            }
            if (pressed == t) c.scale(0.96f, 0.96f, t.r.centerX(), t.r.centerY());   // tilt
            return true;
        }

        @Override protected void onDraw(Canvas c) {
            removeCallbacks(tick);
            long now = System.currentTimeMillis();
            nextWake = 60000 - now % 60000;                         // the clock tile changes on the minute
            if (!loaded) { load(); if (loaded) post(new Runnable() { public void run() { refresh(); } }); }
            HudRenderer.Data d = HudBus.data;
            long up = SystemClock.uptimeMillis();
            for (int i = 0; i < tiles.size(); i++) {
                Tile t = tiles.get(i);
                int k = c.save();
                if (motion(c, t, up)) drawTile(c, t, i, d, now);
                c.restoreToCount(k);
            }
            int k = c.save();
            if (motion(c, add, up)) drawAdd(c);
            c.restoreToCount(k);
            if (exitAt > 0 && up - exitAt > 900) exitAt = 0;      // the app didn't open: bring the tiles back
            if (isShown()) {
                if (nextWake <= 16) postInvalidateOnAnimation(); else postDelayed(tick, nextWake);
            }
        }

        void drawAdd(Canvas c) {
            RectF r = add.r;
            p.setStyle(Paint.Style.FILL); p.setColor(Metro.EMPTY_BG); c.drawRect(r, p);
            p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(Math.max(1, dp)); p.setColor(Metro.LINE);
            p.setPathEffect(new DashPathEffect(new float[]{4 * dp, 3 * dp}, 0));
            tmp.set(r); tmp.inset(dp / 2, dp / 2); c.drawRect(tmp, p);
            p.setPathEffect(null);
            p.setStyle(Paint.Style.FILL);
            text(c, "+", r.centerX(), r.centerY() + 6 * sd, 18, l.mono, Metro.DIM, Paint.Align.CENTER);
            if (pressed == add) { p.setColor(0x33FFFFFF); c.drawRect(r, p); }
        }

        void drawTile(Canvas c, Tile t, int idx, HudRenderer.Data d, long now) {
            RectF r = t.r;
            int[] sc = scheme(t, baseColour(t));
            int bg = sc[0], fg = sc[1], bd = sc[2];
            Path sh = shape(t, r);
            p.setStyle(Paint.Style.FILL); p.setColor(bg); c.drawPath(sh, p);
            p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(Math.max(1, dp)); p.setColor(bd); c.drawPath(sh, p);
            p.setStyle(Paint.Style.FILL);
            int n = c.save();
            c.clipPath(sh);
            switch (t.kind) {
                case K_CLOCK: clock(c, t, d, fg, now); break;
                case K_AURORA: aurora(c, t, d, fg); break;
                case K_CAL: calendar(c, t, d, fg, bg, idx, now); break;
                case K_MUSIC: music(c, t, fg, now); break;
                case K_SYS: sys(c, t, d, fg); break;
                default: appTile(c, t, fg, bg, idx, now); break;
            }
            c.restoreToCount(n);
            if (pressed == t) { p.setColor(0x33FFFFFF); c.drawPath(sh, p); }
        }

        // ---- text helpers (sizes in sp)
        void text(Canvas c, String s, float x, float y, float size, Typeface tf, int col, Paint.Align a) {
            p.setStyle(Paint.Style.FILL);
            p.setTypeface(tf); p.setTextSize(size * sd); p.setColor(col); p.setTextAlign(a); p.setFakeBoldText(false);
            c.drawText(s, x, y, p);
            p.setTextAlign(Paint.Align.LEFT);
        }

        void bold(Canvas c, String s, float x, float y, float size, int col, Paint.Align a) {
            p.setStyle(Paint.Style.FILL);
            p.setTypeface(l.mono); p.setTextSize(size * sd); p.setColor(col); p.setTextAlign(a); p.setFakeBoldText(true);
            c.drawText(s, x, y, p);
            p.setFakeBoldText(false); p.setTextAlign(Paint.Align.LEFT);
        }

        String fit(String s, float size, Typeface tf, float maxW) {
            p.setTypeface(tf); p.setTextSize(size * sd);
            if (p.measureText(s) <= maxW) return s;
            for (int k = s.length() - 1; k > 0; k--) { String t = s.substring(0, k) + "\u2026"; if (p.measureText(t) <= maxW) return t; }
            return "\u2026";
        }

        /** greedy word wrap into at most maxLines lines; the last one is ellipsised */
        ArrayList<String> wrap(String s, float size, Typeface tf, float maxW, int maxLines) {
            ArrayList<String> out = new ArrayList<String>();
            p.setTypeface(tf); p.setTextSize(size * sd);
            String[] words = s.split("\\s+");
            StringBuilder cur = new StringBuilder();
            int i = 0;
            for (; i < words.length; i++) {
                String tryS = cur.length() == 0 ? words[i] : cur + " " + words[i];
                if (p.measureText(tryS) <= maxW || cur.length() == 0) { cur.setLength(0); cur.append(tryS); continue; }
                out.add(cur.toString()); cur.setLength(0); cur.append(words[i]);
                if (out.size() == maxLines - 1) { i++; break; }
            }
            if (out.size() == maxLines - 1) for (; i < words.length; i++) cur.append(' ').append(words[i]);
            if (cur.length() > 0) out.add(fit(cur.toString(), size, tf, maxW));
            return out;
        }

        float pad() { return 10 * dp; }
        int dim(int col, float a) { return (Math.round(a * 255) << 24) | (col & 0xFFFFFF); }

        /** 0 = face, 1 = back; animated with a hold-transition-hold-transition cycle; schedules the next frame */
        float phase(long now, long period, int idx, float hold) {
            long t = (now + idx * 1300L) % period;
            float u = t / (float) period, a = hold, b = 0.5f, cA = 0.5f + hold, cB = 1f;
            float v;
            long wake;
            if (u < a) { v = 0; wake = (long) ((a - u) * period); }
            else if (u < b) { v = HudLauncher.smooth((u - a) / (b - a)); wake = 0; }
            else if (u < cA) { v = 1; wake = (long) ((cA - u) * period); }
            else { v = 1 - HudLauncher.smooth((u - cA) / (cB - cA)); wake = 0; }
            nextWake = Math.min(nextWake, wake);
            return v;
        }

        // ---- clock + weather
        void clock(Canvas c, Tile t, HudRenderer.Data d, int fg, long now) {
            RectF r = t.r;
            float x = r.left + 14 * dp, y = r.top + 12 * dp;
            Calendar k = Calendar.getInstance();
            boolean h24 = android.text.format.DateFormat.is24HourFormat(l);
            String time = new java.text.SimpleDateFormat(h24 ? "HH:mm" : "h:mm", Locale.getDefault()).format(k.getTime());
            boolean wide = t.size == S_WIDE;
            float ts = wide ? 76 : 44;
            p.setTypeface(MetroShade.light); p.setTextSize(ts * sd);
            Paint.FontMetrics fm = p.getFontMetrics();
            float base = y - fm.ascent * 0.78f;
            text(c, time, x, base, ts, MetroShade.light, fg, Paint.Align.LEFT);
            String date = new java.text.SimpleDateFormat("EEEE d MMMM", Locale.getDefault()).format(k.getTime()).toLowerCase(Locale.getDefault())
                    + " \u00b7 w" + k.get(Calendar.WEEK_OF_YEAR);
            text(c, fit(date, 11, l.mono, (wide ? r.width() * 0.62f : r.width() - 28 * dp)), x, base + 20 * sd, 11, l.mono, dim(fg, 0.85f), Paint.Align.LEFT);
            bold(c, "CLOCK", x, r.bottom - 8 * dp, 10, dim(fg, 0.7f), Paint.Align.LEFT);
            if (!wide || d == null) return;
            float xr = r.right - 14 * dp;
            String temp = Float.isNaN(d.wxTemp) ? "--\u00b0" : String.format(Locale.US, "%.0f\u00b0", d.wxTemp).replace('-', '\u2212');
            text(c, temp, xr, r.top + 12 * dp + 36 * sd, 40, MetroShade.light, fg, Paint.Align.RIGHT);
            String l1 = Float.isNaN(d.wxTemp) ? (d.wxCity == null ? "set a city" : "acquiring") : wmo(d.wxCode) + (d.wxRh < 0 ? "" : " " + d.wxRh + "%");
            String l2 = Float.isNaN(d.wxWind) ? (d.wxCity == null ? "" : d.wxCity.toLowerCase(Locale.getDefault())) : String.format(Locale.US, "wind %.0f m/s", d.wxWind);
            text(c, l1, xr, r.bottom - 26 * dp, 11, l.mono, dim(fg, 0.85f), Paint.Align.RIGHT);
            text(c, l2, xr, r.bottom - 10 * dp, 11, l.mono, dim(fg, 0.85f), Paint.Align.RIGHT);
        }

        // ---- aurora: Kp, verdict, 6 h sparkline with the needed-Kp line, Bz / clouds / next ISS pass
        void aurora(Canvas c, Tile t, HudRenderer.Data d, int fg) {
            RectF r = t.r;
            float x = r.left + 14 * dp, top = r.top + 12 * dp;
            double kp = d == null ? Double.NaN : d.kp;
            text(c, Double.isNaN(kp) ? "--" : String.format(Locale.US, "%.1f", kp), x, top + 46 * sd, 58, MetroShade.light, fg, Paint.Align.LEFT);
            String v = d == null || d.aur < 0 ? (d != null && Double.isNaN(d.obsLat) ? "SET LOCATION" : "AWAITING") : d.aur == 2 ? "GO" : d.aur == 1 ? "MAYBE" : "NO";
            bold(c, "AURORA \u00b7 " + v, x, r.bottom - 12 * dp, 11, fg, Paint.Align.LEFT);
            float gx0 = r.left + 14 * dp + 120 * dp + 12 * dp, gx1 = r.right - 14 * dp, gy0 = top, gy1 = r.bottom - 34 * dp;
            if (gx1 - gx0 < 40 * dp) return;
            if (d != null && d.kpT != null && d.kpV != null && d.kpV.length > 1) {
                long t1 = d.wallMs, t0 = t1 - 6 * 3600000L;
                path.reset(); boolean first = true;
                for (int i = 0; i < d.kpT.length && i < d.kpV.length; i++) {
                    if (d.kpT[i] < t0) continue;
                    float px = gx0 + (float) ((d.kpT[i] - t0) / (double) (t1 - t0)) * (gx1 - gx0);
                    float py = gy1 - (float) Math.max(0, Math.min(9, d.kpV[i])) / 9f * (gy1 - gy0);
                    if (first) { path.moveTo(px, py); first = false; } else path.lineTo(px, py);
                }
                p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(2 * dp); p.setColor(fg); p.setStrokeJoin(Paint.Join.ROUND);
                c.drawPath(path, p);
                if (!Double.isNaN(d.kpNeed)) {
                    float ny = gy1 - (float) Math.min(9, d.kpNeed) / 9f * (gy1 - gy0);
                    p.setStrokeWidth(Math.max(1, dp)); p.setColor(dim(fg, 0.5f));
                    p.setPathEffect(new DashPathEffect(new float[]{3 * dp, 4 * dp}, 0));
                    c.drawLine(gx0, ny, gx1, ny, p);
                    p.setPathEffect(null);
                }
                p.setStyle(Paint.Style.FILL);
            }
            ArrayList<String> bits = new ArrayList<String>();
            if (d != null && !Double.isNaN(d.bz)) bits.add(String.format(Locale.US, "bz %.1f nT", d.bz).replace('-', '\u2212'));
            if (d != null && !Double.isNaN(d.cloud)) bits.add(String.format(Locale.US, "cloud %.0f%%", d.cloud));
            if (d != null && d.pass[0] != null && d.pass[0].visEnd > d.wallMs) bits.add("iss " + hm(d.pass[0].visStart));
            float bx = gx0, step = bits.isEmpty() ? 0 : (gx1 - gx0) / bits.size();
            for (int i = 0; i < bits.size(); i++) {
                Paint.Align a = bits.size() == 1 ? Paint.Align.LEFT : i == 0 ? Paint.Align.LEFT : i == bits.size() - 1 ? Paint.Align.RIGHT : Paint.Align.CENTER;
                float xx = a == Paint.Align.LEFT ? bx : a == Paint.Align.RIGHT ? gx1 : gx0 + (gx1 - gx0) / 2;
                text(c, fit(bits.get(i), 11, l.mono, step - 4 * dp), xx, r.bottom - 12 * dp, 11, l.mono, fg, a);
            }
        }

        String hm(long ms) {
            return new java.text.SimpleDateFormat(android.text.format.DateFormat.is24HourFormat(l) ? "HH:mm" : "h:mm", Locale.getDefault()).format(new java.util.Date(ms));
        }

        // ---- calendar: next event, flipping to the one after
        void calendar(Canvas c, Tile t, HudRenderer.Data d, int fg, int bg, int idx, long now) {
            RectF r = t.r;
            int n = d == null ? 0 : d.calN;
            int face = 0;
            float scale = 1;
            if (n >= 2) {
                float v = phase(now, FLIP_MS, idx, 0.45f);       // 0..1, the flip turns over at 0.5
                scale = Math.abs((float) Math.cos(v * Math.PI));
                face = v < 0.5f ? 0 : 1;
            }
            int k = c.save();
            c.scale(1, Math.max(0.02f, scale), r.centerX(), r.centerY());
            float x = r.left + 12 * dp, w = r.width() - 24 * dp;
            if (n == 0) {
                ArrayList<String> L = wrap(d != null && d.calState != null ? d.calState.toLowerCase(Locale.getDefault()) : "no events in the next two days", 15, MetroShade.semi, w, 3);
                for (int i = 0; i < L.size(); i++) text(c, L.get(i), x, r.top + 10 * dp + 15 * sd + i * 19 * sd, 15, MetroShade.semi, fg, Paint.Align.LEFT);
            } else {
                String title = d.calT[face] == null || d.calT[face].isEmpty() ? "(no title)" : d.calT[face];
                ArrayList<String> L = wrap(title, 15, MetroShade.semi, w, 2);
                for (int i = 0; i < L.size(); i++) text(c, L.get(i), x, r.top + 10 * dp + 15 * sd + i * 19 * sd, 15, MetroShade.semi, fg, Paint.Align.LEFT);
                long b = d.calB[face];
                String when, rel;
                if (d.calAll[face]) { when = b <= now || sameDay(b, now) ? "today" : sameDay(b, now + 86400000L) ? "tomorrow" : dayName(b); rel = "all day"; }
                else {
                    when = (sameDay(b, now) ? "today " : sameDay(b, now + 86400000L) ? "tomorrow " : dayName(b) + " ") + hm(b);
                    long m = (b - now) / 60000;
                    rel = b <= now ? "now" : m < 60 ? "in " + m + " min" : m < 24 * 60 ? "in " + (m / 60) + " h " + (m % 60) + " min" : "";
                }
                float my = r.centerY() + 6 * sd;
                text(c, fit(when, 11, l.mono, w), x, my, 11, l.mono, fg, Paint.Align.LEFT);
                if (rel.length() > 0) text(c, rel, x, my + 15 * sd, 11, l.mono, fg, Paint.Align.LEFT);
            }
            bold(c, face == 1 ? "CALENDAR \u00b7 NEXT" : "CALENDAR", x, r.bottom - 10 * dp, 10, fg, Paint.Align.LEFT);
            if (face == 0) bold(c, String.valueOf(Calendar.getInstance().get(Calendar.DAY_OF_MONTH)), r.right - 12 * dp, r.bottom - 10 * dp, 10, fg, Paint.Align.RIGHT);
            c.restoreToCount(k);
        }

        boolean sameDay(long a, long b) {
            Calendar x = Calendar.getInstance(), y = Calendar.getInstance(); x.setTimeInMillis(a); y.setTimeInMillis(b);
            return x.get(Calendar.YEAR) == y.get(Calendar.YEAR) && x.get(Calendar.DAY_OF_YEAR) == y.get(Calendar.DAY_OF_YEAR);
        }

        String dayName(long ms) { return new java.text.SimpleDateFormat("EEE", Locale.getDefault()).format(new java.util.Date(ms)).toLowerCase(Locale.getDefault()); }

        // ---- music: play state, title, artist, progress
        void music(Canvas c, Tile t, int fg, long now) {
            RectF r = t.r;
            float x = r.left + 12 * dp, w = r.width() - 24 * dp;
            p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(Math.max(1, dp)); p.setColor(dim(fg, 0.25f));
            int k = c.save();
            c.rotate(45, r.right, r.top);
            c.drawRect(r.right - 55 * dp, r.top - 55 * dp, r.right + 55 * dp, r.top + 55 * dp, p);
            c.restoreToCount(k);
            p.setStyle(Paint.Style.FILL);
            boolean on = Link.mediaActive();
            bold(c, on && Link.mState == 3 ? "\u275a\u275a" : "\u25b6", x, r.top + 10 * dp + 20 * sd, 22, fg, Paint.Align.LEFT);
            String title = on ? Link.mTitle : "nothing playing";
            String artist = on ? (Link.mArtist != null ? Link.mArtist : Link.mApp != null ? Link.mApp : "") : "tap to open music";
            float by = r.bottom - 14 * dp;
            text(c, fit(artist, 12, MetroShade.light, w), x, by - 6 * dp, 12, MetroShade.light, fg, Paint.Align.LEFT);
            text(c, fit(title, 15, MetroShade.semi, w), x, by - 6 * dp - 16 * sd, 15, MetroShade.semi, fg, Paint.Align.LEFT);
            float frac = 0;
            if (on && Link.mDur > 0) {
                long pos = Link.mPos + (Link.mState == 3 && Link.mPosAt > 0 ? (long) ((SystemClock.elapsedRealtime() - Link.mPosAt) * Link.mSpeed) : 0);
                frac = Math.max(0, Math.min(1, pos / (float) Link.mDur));
                if (Link.mState == 3) nextWake = Math.min(nextWake, 5000);
            }
            p.setColor(dim(0xFF7F7F7F, 0.35f)); c.drawRect(x, r.bottom - 10 * dp, x + w, r.bottom - 8 * dp, p);
            p.setColor(fg); c.drawRect(x, r.bottom - 10 * dp, x + w * frac, r.bottom - 8 * dp, p);
        }

        // ---- system: battery, free memory
        void sys(Canvas c, Tile t, HudRenderer.Data d, int fg) {
            RectF r = t.r;
            float x = r.left + 8 * dp;
            String a = d == null ? "bat --" : "bat " + d.battery + "%" + (d.charging ? "+" : "");
            String b = d == null || d.ramAvail < 0 ? "mem --" : String.format(Locale.US, "mem %.1fG", d.ramAvail / 1073741824.0);
            text(c, a, x, r.top + 8 * dp + 10 * sd, 10, l.mono, fg, Paint.Align.LEFT);
            text(c, b, x, r.top + 8 * dp + 23 * sd, 10, l.mono, fg, Paint.Align.LEFT);
            bold(c, "SYS", x, r.bottom - 8 * dp, 10, fg, Paint.Align.LEFT);
        }

        final Paint gp = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        final RectF gr = new RectF();

        /** the app's glyph (adaptive foreground) tinted in the text colour, else its icon as is; centred on cx, cy */
        boolean glyph(Canvas c, HudLauncher.App a, float cx, float cy, float size, int fg) {
            MetroIcons.Art art = l.metroArt(a);
            if (art == null) return false;
            gr.set(cx - size / 2, cy - size / 2, cx + size / 2, cy + size / 2);
            if (art.glyph != null) {
                gp.setColorFilter(new android.graphics.PorterDuffColorFilter(fg, android.graphics.PorterDuff.Mode.SRC_IN));
                c.drawBitmap(art.glyph, null, gr, gp);
            } else {
                gp.setColorFilter(null);
                c.drawBitmap(art.art, null, gr, gp);
            }
            return true;
        }

        // ---- app: icon glyph and label, unread count in the corner; medium / wide tiles peek at the latest notification
        void appTile(Canvas c, Tile t, int fg, int bg, int idx, long now) {
            RectF r = t.r;
            HudLauncher.App a = app(t.key);
            if (a == null) return;
            String pkg = a.cn.getPackageName();
            String label = a.label.toUpperCase(Locale.getDefault());
            int badge = a.work ? 0 : Link.badge(pkg);
            boolean playing = !a.work && Link.mediaActive() && pkg.equals(Link.mPkg);
            if (t.size == S_SMALL) {
                float w = r.width() - 16 * dp;
                if (!glyph(c, a, r.centerX(), r.top + r.height() * 0.42f, r.height() * 0.42f, fg))
                    text(c, fit(a.label.toLowerCase(Locale.getDefault()), 22, MetroShade.light, w), r.left + 8 * dp, r.top + 8 * dp + 19 * sd, 22, MetroShade.light, fg, Paint.Align.LEFT);
                bold(c, fit(label, 10, l.mono, w - (badge > 0 ? 22 * dp : 0)), r.left + 8 * dp, r.bottom - 8 * dp, 10, fg, Paint.Align.LEFT);
                if (badge > 0) bold(c, badge > 99 ? "99+" : String.valueOf(badge), r.right - 8 * dp, r.bottom - 8 * dp, 10, fg, Paint.Align.RIGHT);
                else if (playing) bold(c, "\u25B8", r.right - 8 * dp, r.bottom - 8 * dp, 12, fg, Paint.Align.RIGHT);
                return;
            }
            int note = -1, count = 0;
            for (int i = 0; i < Link.nKey.length; i++) if (i < Link.nPkg.length && pkg.equals(Link.nPkg[i])) { if (note < 0) note = i; count++; }
            float v = note >= 0 && !a.work ? phase(now, PEEK_MS, idx, 0.42f) : 0;
            float x = r.left + 12 * dp, w = r.width() - 24 * dp, hgt = r.height();
            int k = c.save();
            c.translate(0, -v * hgt);
            // face: glyph in the middle, label and unread count along the bottom
            if (!glyph(c, a, r.centerX(), r.top + hgt * 0.44f, hgt * 0.40f, fg))
                text(c, fit(a.label.toLowerCase(Locale.getDefault()), 30, MetroShade.light, w), x, r.top + 10 * dp + 26 * sd, 30, MetroShade.light, fg, Paint.Align.LEFT);
            int n = badge > 0 ? badge : count;
            String num = n > 0 ? String.valueOf(Math.min(n, 999)) : null;
            if (playing && Link.mTitle != null) text(c, fit("\u25B8 " + Link.mTitle, 11, l.mono, w), x, r.bottom - 28 * dp, 11, l.mono, fg, Paint.Align.LEFT);
            bold(c, fit(label, 11, l.mono, w - (num != null ? 44 * dp : 0)), x, r.bottom - 10 * dp, 11, fg, Paint.Align.LEFT);
            if (num != null) text(c, num, r.right - 12 * dp, r.bottom - 8 * dp, 30, MetroShade.light, fg, Paint.Align.RIGHT);
            // back: latest notification
            if (note >= 0) {
                float y = r.top + hgt + 10 * dp;
                String title = note < Link.nTitle.length ? Link.nTitle[note] : "";
                String body = note < Link.nText.length ? Link.nText[note] : "";
                if (title.length() > 0) { y += 13 * sd; text(c, fit(title, 13, MetroShade.semi, w), x, y, 13, MetroShade.semi, fg, Paint.Align.LEFT); }
                for (String line : wrap(body, 13, MetroShade.light, w, 2)) { y += 16 * sd; text(c, line, x, y, 13, MetroShade.light, fg, Paint.Align.LEFT); }
                long at = note < Link.nWhen.length ? Link.nWhen[note] : 0;
                String foot = (count > 1 ? "+" + (count - 1) + " MORE" : label) + (at > 0 ? " \u00B7 " + hm(at) : "");
                bold(c, fit(foot, 10, l.mono, w), x, r.bottom + hgt - 10 * dp, 10, fg, Paint.Align.LEFT);
            }
            c.restoreToCount(k);
        }

        /** short lowercase name for a small tile: first word, "phone" style names kept as the concept's "tel" */
        String shortName(String label) {
            String w = label.trim().split("\\s+")[0].toLowerCase(Locale.getDefault());
            if (w.equals("phone") || w.equals("telefon") || w.equals("t\u00e9l\u00e9phone")) return "tel";
            return w.length() > 6 ? w.substring(0, 5) : w;
        }
    }

    static String wmo(int code) {
        switch (code) {
            case 0: return "clear";
            case 1: return "mainly clear";
            case 2: return "partly cloudy";
            case 3: return "overcast";
            case 45: case 48: return "fog";
            case 51: case 53: case 55: return "drizzle";
            case 56: case 57: return "freezing drizzle";
            case 61: return "light rain";
            case 63: return "rain";
            case 65: return "heavy rain";
            case 66: case 67: return "freezing rain";
            case 71: return "light snow";
            case 73: return "snow";
            case 75: return "heavy snow";
            case 77: return "snow grains";
            case 80: case 81: case 82: return "showers";
            case 85: case 86: return "snow showers";
            case 95: return "thunderstorm";
            case 96: case 99: return "thunder, hail";
            default: return "--";
        }
    }
}
