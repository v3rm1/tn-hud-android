package com.tokyonight.hud.live;

import android.app.Activity;
import android.app.WallpaperManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.LauncherActivityInfo;
import android.content.pm.LauncherApps;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffXfermode;
import android.graphics.RectF;
import android.graphics.Rect;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.UserHandle;
import android.os.UserManager;
import android.text.Editable;
import android.text.InputType;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.AbsListView;
import android.widget.BaseAdapter;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;

import java.text.Collator;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/**
 * TN-HUD as a home app. The HUD itself is still drawn by the live wallpaper (one renderer, one set of data jobs);
 * this activity is a transparent shell over it that owns the touches:
 *   tap            -> forwarded to the wallpaper ("tnhud.tap") so HUD targets work exactly as before
 *   swipe left/right -> previous / next HUD tab ("tnhud.page")
 *   swipe up       -> app drawer (text list, icon list or icon grid), search field focused, keyboard up
 *   swipe down     -> notifications (left part of the screen) / quick settings (right part)
 *   long press     -> launcher menu
 * Swipe up / down, two-finger swipe down, double tap and the home button (while home) are remappable (Gestures).
 * Because the wallpaper is told a launcher is in front ("tnhud.launcher"), it ignores its own raw touches.
 */
public class HudLauncher extends Activity implements Jank.Named, App.FullBleed {
    static final int FG = 0xFFC0CAF5, COMMENT = 0xFF7A82AA, BLUE = 0xFF7AA2F7, CYAN = 0xFF7DCFFF, LINE = 0xFF3B4261, BG = 0xF5000000,
            ACCENT = 0xFFBB9AF7, GREEN = 0xFF9ECE6A, YELLOW = 0xFFE0AF68, RED = 0xFFF7768E, INK = 0xFF000000, TEXT2 = 0xFFA9B1D6;

    SharedPreferences sp;
    LauncherApps la;
    Typeface mono;
    float dp;
    final Handler h = new Handler(Looper.getMainLooper());

    FrameLayout root;
    View touch;
    LinearLayout drawer;
    EditText search;
    ListView list;
    TextView count;
    final AppAdapter adapter = new AppAdapter();

    static final class App {
        String label, sortKey, key; ComponentName cn; UserHandle user; boolean work; int launches; LauncherActivityInfo info;
        float score; long last;                                   // frecency: launches decayed with a 14-day time constant
        float now(long t) { return last == 0 ? 0 : score * (float) Math.exp(-(t - last) / (14 * 86400000.0)); }
    }
    final ArrayList<App> apps = new ArrayList<App>();
    final ArrayList<Object> rows = new ArrayList<Object>();       // String = section header, App = row
    static final Object SHOW_HIDDEN = new Object();
    static final String NEWS_HEAD = "WITH NEWS \u00b7 TAP TO CLEAR ALL";
    boolean showHidden, resumed;

    // ------------------------------------------------------------------ lifecycle
    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        Jobs.created(this);
        Jank.install(getApplication());                          // slow frames by screen, for Diagnostics
        sp = Prefs.of(this);
        la = (LauncherApps) getSystemService(Context.LAUNCHER_APPS_SERVICE);
        dp = getResources().getDisplayMetrics().density;
        try { mono = Typeface.createFromAsset(getAssets(), "JetBrainsMono-Regular.ttf"); } catch (Exception e) { mono = Typeface.MONOSPACE; }
        MetroShade.fonts(this);                                   // JetBrains Mono for the Metro look
        // Opaque and black: the Metro start screen is home, and the wallpaper (which only draws the lock screen now) is never
        // behind it, so no transition (app launch, recents, a paused launcher) can show it. The data that used to come from
        // the wallpaper comes from HudSampler, which start acquires while it's on screen.
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS);
        getWindow().clearFlags(WindowManager.LayoutParams.FLAG_SHOW_WALLPAPER);
        getWindow().setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(Color.BLACK));
        getWindow().setStatusBarColor(Color.TRANSPARENT);
        getWindow().setNavigationBarColor(Color.TRANSPARENT);
        root = new FrameLayout(this);
        root.setSystemUiVisibility(View.SYSTEM_UI_FLAG_LAYOUT_STABLE | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION);
        touch = new GestureLayer(this);
        root.addView(touch, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        buildDrawer();
        setContentView(root);
        la.registerCallback(appsChanged, h);
        loadApps();
        host = new android.appwidget.AppWidgetHost(this, 4711);
        awm = android.appwidget.AppWidgetManager.getInstance(this);
        handleOpen(getIntent());
        applyLook();
    }

    final Link.Listener linkL = new Link.Listener() { public void onLink() {
        if (drawer.getVisibility() == View.VISIBLE) adapter.notifyDataSetChanged();
        if (panelOpen()) shade.fill();
        if (start != null && start.view.getVisibility() == View.VISIBLE) start.refresh();
        if (start != null) start.shards();                         // new notification: a data shard on start
    } };

    @Override protected void onStart() {
        super.onStart();
        Link.listen(linkL, true);
        if (Link.installed(this)) Link.send(this, "refresh", null, 0);
        try { host.startListening(); } catch (Throwable ignored) { }
        HudBus.listen(new HudBus.WidgetListener() { public void onWidgetRect(int[] r) { placeWidget(r); } });
    }

    /** memory back to Android when home leaves the screen: the icon cache cut to a quarter (a third of the A-Z list
     *  re-renders on return, off the main thread), all of it when Android runs short; the map's still layer (a
     *  full-screen image, redrawn from the map on the next frame) */
    @Override public void onTrimMemory(int level) {
        super.onTrimMemory(level);
        if (level >= TRIM_MEMORY_UI_HIDDEN) {
            icons.trimToSize(level >= TRIM_MEMORY_BACKGROUND ? 0 : icons.maxSize() / 4);
            if (start != null && start.topoBg != null) start.topoBg.still = null;
        }
    }

    /** the page a home row or card opens grows out of it (Unfold) */
    @Override public void startActivity(Intent i, Bundle o) {
        Bundle u = Unfold.open(this, i);
        super.startActivity(i, u != null ? u : o);
    }

    @Override protected void onStop() {
        Unfold.clear();
        Link.listen(linkL, false);
        HudBus.listen(null);
        try { host.stopListening(); } catch (Throwable ignored) { }
        super.onStop();
    }

    // ------------------------------------------------------------------ HUD notification panel (Shade; needs TN-HUD Link)
    Shade shade;

    boolean panelOpen() { return shade != null && shadeBox != null && shadeBox.box.getVisibility() == View.VISIBLE; }
    PanelBox shadeBox;


    /** frosts the HUD wallpaper behind the launcher window while the panel is open (Android 12+, blur enabled) */
    void windowBlur(boolean on) {
        if (!Glass.blurAvailable(this) || Build.VERSION.SDK_INT < 31) return;
        try {
            android.view.Window w = getWindow();
            if (on) w.addFlags(0x4 /* FLAG_BLUR_BEHIND */); else w.clearFlags(0x4);
            WindowManager.LayoutParams a = w.getAttributes();
            if (Build.VERSION.SDK_INT >= 31) a.setBlurBehindRadius(on ? px(32) : 0);
            w.setAttributes(a);
        } catch (Throwable ignored) { }
    }

    void openPanel() {
        MetroStart.learnt(this, "hintN_panel");
        if (shade == null) {
            shade = new Shade(this, new Shade.Host() { public void closeShade() { closePanel(); } }, mono, false);
            shadeBox = new PanelBox(this, shade.view, new Runnable() { public void run() { closePanel(); } }, false);
            shadeBox.box.setVisibility(View.GONE);
            root.addView(shadeBox.box, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        }
        if (Link.installed(this)) Link.send(this, "refresh", null, 0);
        MetroShade.decUntil = android.os.SystemClock.uptimeMillis() + 700; MetroShade.decN = 0;   // decode in as it opens
        shade.fill();
        shadeBox.slideIn();
        ShadeService.panelShown(true);                              // the HUD status bar steps aside for the panel's own clock
        windowBlur(true);
        command("tnhud.drawer", 0, 0, 1);
        if (wView != null) wView.setVisibility(View.GONE);
    }

    void closePanel() {
        if (!panelOpen()) return;
        ShadeService.panelShown(false);
        final View box = shadeBox.box;
        shade.hideKeyboard(shade.view);
        shadeBox.slideOut(new Runnable() {
            public void run() { box.setVisibility(View.GONE); placeWidget(lastRect); }
        });
        windowBlur(false);
        command("tnhud.drawer", 0, 0, 0);
    }

    // ------------------------------------------------------------------ hosted widget (stage 3)
    android.appwidget.AppWidgetHost host;
    android.appwidget.AppWidgetManager awm;
    android.appwidget.AppWidgetHostView wView;
    int pendingId = -1;
    static final int RC_BIND = 41, RC_CONFIGURE = 42;

    /** move / show / hide the widget over the HUD's widget frame (rect in screen pixels, null = slot not on screen) */
    int[] lastRect;

    void placeWidget(int[] r) {
        lastRect = r;
        int id = sp.getInt("wgId", -1);
        if (r == null || id < 0 || drawer.getVisibility() == View.VISIBLE || !hudPeek) { if (wView != null) wView.setVisibility(View.GONE); return; }
        android.appwidget.AppWidgetProviderInfo info = awm.getAppWidgetInfo(id);
        if (info == null) { sp.edit().remove("wgId").remove("wgLabel").apply(); return; }
        if (wView == null || wView.getAppWidgetId() != id) {
            if (wView != null) root.removeView(wView);
            wView = host.createView(getApplicationContext(), id, info);
            wView.setAppWidget(id, info);
            root.addView(wView, 1);                               // above the gesture layer, below the drawer
        }
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(r[2] - r[0], r[3] - r[1]);
        lp.leftMargin = r[0]; lp.topMargin = r[1];
        wView.setLayoutParams(lp);
        wView.setVisibility(View.VISIBLE);
        int wd = Math.round((r[2] - r[0]) / dp), hd = Math.round((r[3] - r[1]) / dp);
        try { wView.updateAppWidgetSize(null, wd, hd, wd, hd); } catch (Throwable ignored) { }
    }

    void pickWidget() {
        final List<android.appwidget.AppWidgetProviderInfo> L = awm.getInstalledProviders();
        final android.content.pm.PackageManager pm = getPackageManager();
        Collections.sort(L, new Comparator<android.appwidget.AppWidgetProviderInfo>() {
            public int compare(android.appwidget.AppWidgetProviderInfo a, android.appwidget.AppWidgetProviderInfo b) {
                return wLabel(a, pm).compareToIgnoreCase(wLabel(b, pm));
            }
        });
        String[] names = new String[L.size()];
        for (int i = 0; i < names.length; i++) names[i] = wLabel(L.get(i), pm);
        glass().list("Widget for the HUD slot", names, -1, new Glass.Pick() {
            public void on(int w) { bindWidget(L.get(w)); }
        }).show();
    }

    String wLabel(android.appwidget.AppWidgetProviderInfo i, android.content.pm.PackageManager pm) {
        String app;
        try { app = String.valueOf(pm.getApplicationLabel(pm.getApplicationInfo(i.provider.getPackageName(), 0))); } catch (Exception e) { app = i.provider.getPackageName(); }
        String w = String.valueOf(i.loadLabel(pm));
        return app.equals(w) ? app : app + " \u00B7 " + w;
    }

    void bindWidget(android.appwidget.AppWidgetProviderInfo info) {
        removeWidget();
        pendingId = host.allocateAppWidgetId();
        sp.edit().putString("wgLabelPending", wLabel(info, getPackageManager()).toUpperCase(Locale.ROOT)).apply();
        if (awm.bindAppWidgetIdIfAllowed(pendingId, info.provider)) configureWidget(info);
        else {
            Intent i = new Intent(android.appwidget.AppWidgetManager.ACTION_APPWIDGET_BIND)
                    .putExtra(android.appwidget.AppWidgetManager.EXTRA_APPWIDGET_ID, pendingId)
                    .putExtra(android.appwidget.AppWidgetManager.EXTRA_APPWIDGET_PROVIDER, info.provider);
            try { startActivityForResult(i, RC_BIND); } catch (Exception e) { host.deleteAppWidgetId(pendingId); pendingId = -1; }
        }
    }

    void configureWidget(android.appwidget.AppWidgetProviderInfo info) {
        if (info.configure != null) {
            try { host.startAppWidgetConfigureActivityForResult(this, pendingId, 0, RC_CONFIGURE, null); return; }
            catch (Throwable t) { /* no configure screen reachable: use as is */ }
        }
        commitWidget();
    }

    void commitWidget() {
        sp.edit().putInt("wgId", pendingId).putString("wgLabel", sp.getString("wgLabelPending", "WIDGET")).apply();
        pendingId = -1;
        command("tnhud.launcher", 0, 0, 1);                       // the wallpaper re-reads prefs and redraws the slot
    }

    void removeWidget() {
        int id = sp.getInt("wgId", -1);
        if (id >= 0) { try { host.deleteAppWidgetId(id); } catch (Throwable ignored) { } }
        sp.edit().remove("wgId").remove("wgLabel").apply();
        if (wView != null) { root.removeView(wView); wView = null; }
        command("tnhud.launcher", 0, 0, 1);
    }

    @Override protected void onActivityResult(int rc, int res, Intent data) {
        super.onActivityResult(rc, res, data);
        if (pendingId < 0) return;
        if (res != RESULT_OK) { host.deleteAppWidgetId(pendingId); pendingId = -1; return; }
        if (rc == RC_BIND) configureWidget(awm.getAppWidgetInfo(pendingId));
        else if (rc == RC_CONFIGURE) commitWidget();
    }

    static boolean rebound;

    /** after an update: what changed since the last version seen, from assets/whatsnew.txt, once */
    void whatsNew() {
        try {
            int v = getPackageManager().getPackageInfo(getPackageName(), 0).versionCode, seen = sp.getInt("wnSeen", 0);
            if (seen >= v) return;
            sp.edit().putInt("wnSeen", v).apply();
            if (seen == 0) return;                                  // a fresh install: nothing is "new"
            java.io.InputStream in = getAssets().open("whatsnew.txt");
            java.io.ByteArrayOutputStream o = new java.io.ByteArrayOutputStream(); byte[] b = new byte[8192]; int n;
            while ((n = in.read(b)) > 0) o.write(b, 0, n); in.close();
            StringBuilder out = new StringBuilder();
            for (String sec : o.toString("UTF-8").split("\n\\s*\n")) {
                String[] ln = sec.trim().split("\n");
                int sv; try { sv = Integer.parseInt(ln[0].trim()); } catch (Exception e) { continue; }
                if (sv <= seen || sv > v) continue;
                for (int k = 1; k < ln.length; k++) out.append("\u203a ").append(ln[k].trim()).append('\n');
            }
            if (out.length() > 0) glass().message("What's new", out.toString().trim(), new String[]{"OK"}, null).show();
        } catch (Throwable ignored) { }
    }

    @Override protected void onResume() {
        h.postDelayed(new Runnable() { public void run() { whatsNew(); } }, 800);
        if (!rebound) {                                             // first resume after a start or update: the pull-down service bound?
            rebound = true;
            h.postDelayed(new Runnable() { public void run() { if (ShadeService.instance == null) ShadeService.rebind(HudLauncher.this); } }, 4000);
            Care.prewarm(this);
        }
        super.onResume();
        resumed = true; Carry.home = true; Carry.sync();
        Unfold.back(this);                                         // a page that grew out of a row folds back into it
        Flow.back(this);                                           // left an app within 2.5 s: opened by mistake
        command("tnhud.launcher", 0, 0, 1);
        applyLook();
        if (start != null && start.view.getVisibility() == View.VISIBLE) Boot.maybe(this, root);   // the first unlock of the day: the morning boot
        if (start != null) start.view.post(new Runnable() { public void run() { if (start != null) start.bootFx(); } });   // the home boots in
        h.postDelayed(new Runnable() { public void run() { command("tnhud.launcher", 0, 0, 1); sendCovered(); } }, 400);   // window token may not exist yet
    }

    App holdApp;

    /** every tap's side is counted (reach); a held app in the list opens its menu once the finger lifts */
    @Override public boolean dispatchTouchEvent(MotionEvent e) {
        if (e.getActionMasked() == MotionEvent.ACTION_DOWN) { Metro.touchX = e.getRawX(); Metro.touchY = e.getRawY(); Flow.touch(e.getEventTime()); MetroFx.cue(this, MetroFx.TOUCH); }   // tempo; a finger landing, heard
        Senses.touching = e.getActionMasked() == MotionEvent.ACTION_DOWN || e.getActionMasked() == MotionEvent.ACTION_MOVE;   // the hand's steadiness is measured while touching
        if (e.getActionMasked() == MotionEvent.ACTION_DOWN) Senses.touch(this, true);
        else if (e.getActionMasked() == MotionEvent.ACTION_UP || e.getActionMasked() == MotionEvent.ACTION_CANCEL) Senses.touch(this, false);
        int w = getResources().getDisplayMetrics().widthPixels;
        if (e.getActionMasked() == MotionEvent.ACTION_UP && w > 0) Learn.tap(this, e.getRawX() / w);
        if (holdApp != null && (e.getActionMasked() == MotionEvent.ACTION_UP || e.getActionMasked() == MotionEvent.ACTION_CANCEL)) {
            final App a = holdApp; holdApp = null;
            MotionEvent c = MotionEvent.obtain(e); c.setAction(MotionEvent.ACTION_CANCEL); super.dispatchTouchEvent(c); c.recycle();
            appMenu(a);
            return true;
        }
        return super.dispatchTouchEvent(e);
    }

    /** a long press on an app in the list: let go for its menu */
    void hold(App a) { holdApp = a; }

    @Override protected void onPause() {
        resumed = false; Carry.home = false; Carry.sync();
        try { HomeSeen.mark(this); } catch (Throwable ignored) { }   // what the home shows now is what you have seen
        if (start != null) start.sensors(false);
        command("tnhud.launcher", 0, 0, 0);
        super.onPause();
    }

    /** coming home from an app: stateHidden only applies to forward navigation, so the app's keyboard would stay up */
    @Override public void onWindowFocusChanged(boolean focus) {
        super.onWindowFocusChanged(focus);
        if (focus && (search == null || !search.hasFocus())) {
            InputMethodManager im = (InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);
            if (im != null) im.hideSoftInputFromWindow(getWindow().getDecorView().getWindowToken(), 0);
        }
    }

    @Override protected void onNewIntent(Intent i) {          // home pressed while we are in front
        super.onNewIntent(i);
        InputMethodManager imh = (InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);
        if (imh != null && (search == null || !search.hasFocus())) imh.hideSoftInputFromWindow(getWindow().getDecorView().getWindowToken(), 0);
        if (handleOpen(i)) return;
        if (panelOpen()) closePanel();
        else if (jump != null && jump.getVisibility() == View.VISIBLE) closeJump();
        else if (drawer.getVisibility() == View.VISIBLE && letter != null) { letter = null; filter(); }
        else if (drawer.getVisibility() == View.VISIBLE) closeDrawer();
        else if (hudPeek) peekHud(false);
        else if (Cyber.closeTop()) { }
        else if (start != null && start.sysOpen()) start.closeSys();
        else if (resumed && hasWindowFocus() && (i.getFlags() & Intent.FLAG_ACTIVITY_BROUGHT_TO_FRONT) == 0) run(Gestures.HOME_PRESS);   // already home
    }

    /** quick settings tiles and the shade start the launcher with "tnhud.open": panel / popup */
    static final String TOKEN = Long.toHexString(new java.security.SecureRandom().nextLong());   // this process's own: proves an open came from us

    boolean handleOpen(Intent i) {
        final String what = i == null ? null : i.getStringExtra("tnhud.open");
        if (what == null) return false;
        i.removeExtra("tnhud.open");
        h.postDelayed(new Runnable() { public void run() {
            if ("panel".equals(what)) { if (drawer.getVisibility() == View.VISIBLE) closeDrawer(); openPanel(); }
            else if ("popup".equals(what)) new Rofi(HudLauncher.this, "").show();
        } }, 200);
        return true;
    }

    @Override public void onBackPressed() {
        if (panelOpen()) closePanel();
        else if (jump != null && jump.getVisibility() == View.VISIBLE) closeJump();
        else if (drawer.getVisibility() == View.VISIBLE && letter != null) { letter = null; filter(); }
        else if (drawer.getVisibility() == View.VISIBLE) closeDrawer();
        else if (hudPeek) peekHud(false);
        else if (Cyber.closeTop()) { }
        else if (start != null && start.sysOpen()) start.closeSys();
    }

    @Override protected void onDestroy() {
        try { la.unregisterCallback(appsChanged); } catch (Throwable ignored) { }
        iconExec.shutdownNow();
        super.onDestroy();
    }

    void command(String action, int x, int y, int z) {
        try {
            View d = getWindow().getDecorView();
            if (d.getWindowToken() != null) WallpaperManager.getInstance(this).sendWallpaperCommand(d.getWindowToken(), action, x, y, z, null);
        } catch (Throwable ignored) { }
    }

    // ------------------------------------------------------------------ gestures on the HUD
    final class GestureLayer extends View {
        float x0, y0; long t0; boolean longFired, two;
        float lastTapX, lastTapY; long lastTapT;
        final android.graphics.Path trail = new android.graphics.Path();
        final android.graphics.Paint tp = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
        float trailA;
        final Runnable fade = new Runnable() { public void run() {
            trailA -= 0.08f;
            if (trailA > 0) { invalidate(); postDelayed(this, 16); } else { trailA = 0; trail.reset(); invalidate(); }
        } };

        @Override protected void onDraw(android.graphics.Canvas c) {
            if (trailA <= 0 || !sp.getBoolean("lnTrail", true)) return;
            tp.setStyle(android.graphics.Paint.Style.STROKE); tp.setStrokeCap(android.graphics.Paint.Cap.ROUND); tp.setStrokeJoin(android.graphics.Paint.Join.ROUND);
            tp.setColor(CYAN); tp.setAlpha((int) (60 * trailA)); tp.setStrokeWidth(14 * dp); c.drawPath(trail, tp);
            tp.setAlpha((int) (230 * trailA)); tp.setStrokeWidth(3 * dp); c.drawPath(trail, tp);
        }

        final int slop = ViewConfiguration.get(HudLauncher.this).getScaledTouchSlop();
        final Runnable longPress = new Runnable() { public void run() { longFired = true; performHapticFeedback(0); launcherMenu(); } };

        GestureLayer(Context c) { super(c); }

        @Override public boolean onTouchEvent(MotionEvent e) {
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    x0 = e.getRawX(); y0 = e.getRawY(); t0 = e.getEventTime(); longFired = false; two = false;
                    removeCallbacks(fade);
                    trail.reset(); trail.moveTo(e.getX(), e.getY()); trailA = 0;
                    postDelayed(longPress, ViewConfiguration.getLongPressTimeout() + 150);
                    return true;
                case MotionEvent.ACTION_POINTER_DOWN:
                    two = true; removeCallbacks(longPress);
                    return true;
                case MotionEvent.ACTION_MOVE:
                    if (Math.hypot(e.getRawX() - x0, e.getRawY() - y0) > slop) removeCallbacks(longPress);
                    if (!two) {
                        for (int k = 0; k < e.getHistorySize(); k++) trail.lineTo(e.getHistoricalX(k), e.getHistoricalY(k));
                        trail.lineTo(e.getX(), e.getY());
                        if (Math.hypot(e.getRawX() - x0, e.getRawY() - y0) > slop) { trailA = 1; invalidate(); }
                    }
                    return true;
                case MotionEvent.ACTION_UP: {
                    removeCallbacks(longPress);
                    if (longFired) return true;
                    float dx = e.getRawX() - x0, dy = e.getRawY() - y0, ad = 48 * dp;
                    if (trailA > 0) postDelayed(fade, 260);
                    if (two) {
                        if (dy > ad && Math.abs(dy) > 1.4f * Math.abs(dx)) run(Gestures.TWO_DOWN);
                    } else if (Math.hypot(dx, dy) < slop * 1.5f && e.getEventTime() - t0 < 400) {
                        boolean dbl = Gestures.get(sp, Gestures.DOUBLE_TAP) != Gestures.NONE && e.getEventTime() - lastTapT < 320
                                && Math.hypot(x0 - lastTapX, y0 - lastTapY) < 48 * dp;
                        if (dbl) { lastTapT = 0; run(Gestures.DOUBLE_TAP); }
                        else { lastTapT = e.getEventTime(); lastTapX = x0; lastTapY = y0; command("tnhud.tap", (int) x0, (int) y0, 0); }
                    } else if (Math.abs(dy) > ad && Math.abs(dy) > 1.4f * Math.abs(dx)) {
                        if (dy < 0) run(Gestures.SWIPE_UP);
                        else run(x0 > getResources().getDisplayMetrics().widthPixels * 0.6f ? Gestures.DOWN_RIGHT : Gestures.DOWN_LEFT);
                    } else if (Math.abs(dx) > ad && Math.abs(dx) > 1.4f * Math.abs(dy)) {
                        command("tnhud.page", 0, 0, dx < 0 ? 1 : -1);
                    }
                    return true;
                }
                case MotionEvent.ACTION_CANCEL:
                    removeCallbacks(longPress);
                    return true;
            }
            return true;
        }
    }

    /** run the action mapped to a gesture */
    void run(String gesture) { runAction(Gestures.get(sp, gesture), Gestures.app(sp, gesture)); }

    void runAction(int a, String appKey) {
        if (a != Gestures.NONE) touch.performHapticFeedback(1);
        switch (a) {
            case Gestures.DRAWER: openDrawer(); break;
            case Gestures.NOTIFICATIONS: statusBar(false); break;
            case Gestures.QUICK_SETTINGS: statusBar(true); break;
            case Gestures.TORCH: torch(); break;
            case Gestures.CAMERA:
                try { startActivity(new Intent(android.provider.MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); }
                catch (Exception ignored) { }
                break;
            case Gestures.NEXT_TAB: command("tnhud.page", 0, 0, 1); break;
            case Gestures.HUD_SETTINGS: openSettings(); break;
            case Gestures.HUD_NOTIFICATIONS: openPanel(); break;
            case Gestures.COMMAND_LINE: new Rofi(this, "").show(); break;
            case Gestures.CALL_PROMPT: try { startActivity(new Intent(this, DialerAct.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); } catch (Throwable ignored) { } break;   // the phone app
            case Gestures.INSIGHTS: startActivity(new Intent(this, InsightAct.class).putExtra("page", 0)); break;
            case Gestures.PATHS: startActivity(new Intent(this, TracksAct.class)); break;
            case Gestures.MAP: { MetroStart m = MetroStart.self; if (m != null) m.showMap(); break; }
            case Gestures.SWITCHER:
                if (ShadeService.instance != null) ShadeService.instance.showSwitcher();
                else toast("The app switcher needs the TN-HUD pull-down service (Settings \u203a Permissions)");
                break;
            case Gestures.OPEN_APP: {
                for (App x : apps) if (x.key.equals(appKey)) { launch(x); return; }
                break;
            }
            case Gestures.TN_ACTION: {                               // an entry of the registry (Actions)
                String did = Actions.run(this, appKey);
                if (did != null && Actions.get(appKey) != null && Actions.intent(this, Actions.get(appKey)) == null) toast(did);
                break;
            }
            default: break;
        }
    }

    /** the settings app runs in its own task (the launcher's task is the home task, which Android keeps separate) */
    void openSettings() {
        try { startActivity(new Intent(this, SetWallpaper.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)); }
        catch (Exception ignored) { }
        h.postDelayed(new Runnable() { public void run() { if (drawer.getVisibility() == View.VISIBLE) { drawer.setVisibility(View.GONE); hideKeyboard(); command("tnhud.drawer", 0, 0, 0); } } }, 300);
    }

    void statusBar(boolean qs) { Shade.statusBar(this, qs); }

    /** torch via CameraManager, state shared with the panel (Toggles) */
    void torch() { Toggles.torch(this); }

    View.OnClickListener panelIntent(final String action) {
        return new View.OnClickListener() { public void onClick(View v) {
            try { startActivity(new Intent(action)); } catch (Exception e) { statusBar(true); }
        } };
    }

    Glass glass() { return new Glass(this, true, mono, true); }

    void launcherMenu() {
        final boolean hasW = sp.getInt("wgId", -1) >= 0;
        final String[] items = hasW ? new String[]{"HUD settings", "Choose widget\u2026", "Remove widget", "Home app", "Android settings"}
                : new String[]{"HUD settings", "Choose widget\u2026", "Home app", "Android settings"};
        glass().list(null, items, -1, new Glass.Pick() {
            public void on(int w) {
                String it = items[w];
                try {
                    if (it.startsWith("HUD")) openSettings();
                    else if (it.startsWith("Choose")) pickWidget();
                    else if (it.startsWith("Remove")) removeWidget();
                    else if (it.startsWith("Home")) startActivity(new Intent(android.provider.Settings.ACTION_HOME_SETTINGS));
                    else startActivity(new Intent(android.provider.Settings.ACTION_SETTINGS));
                } catch (Exception ignored) { }
            }
        }).show();
    }

    // ------------------------------------------------------------------ drawer
    int px(float v) { return Math.round(v * dp); }

    TextView tv(String s, float sp_, int col) {
        TextView t = new TextView(this);
        t.setText(s); t.setTextColor(col); t.setTypeface(mono);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp_);
        return t;
    }

    void buildDrawer() {
        drawer = new LinearLayout(this);
        drawer.setOrientation(LinearLayout.VERTICAL);
        drawer.setVisibility(View.GONE);
        drawer.setFitsSystemWindows(true);
        root.addView(drawer, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        buildDrawerChrome();
    }

    /** (re)build the drawer's header, query field and list */
    void buildDrawerChrome() {
        drawer.removeAllViews();
        drawer.setBackgroundColor(0xFF000000);
        // Edge-to-edge horizontally and bottom-safe (status bar/cutout top inset only, zero 48 dp bottom dead zone)
        drawer.setFitsSystemWindows(false);
        int sbRes = getResources().getIdentifier("status_bar_height", "dimen", "android");
        final int fallbackTop = sbRes > 0 ? getResources().getDimensionPixelSize(sbRes) : px(28);
        drawer.setPadding(px(4), fallbackTop + px(2), px(4), px(4));
        drawer.setOnApplyWindowInsetsListener(new View.OnApplyWindowInsetsListener() {
            public android.view.WindowInsets onApplyWindowInsets(View x, android.view.WindowInsets in) {
                int topI;
                int botI;
                if (android.os.Build.VERSION.SDK_INT >= 30) {
                    android.graphics.Insets sb = in.getInsets(android.view.WindowInsets.Type.statusBars() | android.view.WindowInsets.Type.displayCutout());
                    android.graphics.Insets ime = in.getInsets(android.view.WindowInsets.Type.ime());
                    topI = sb.top > 0 ? sb.top : fallbackTop;
                    botI = ime.bottom;
                } else {
                    topI = in.getSystemWindowInsetTop() > 0 ? in.getSystemWindowInsetTop() : fallbackTop;
                    int b0 = in.getSystemWindowInsetBottom();
                    botI = b0 > px(120) ? b0 : 0;
                }
                x.setPadding(px(4), topI + px(2), px(4), botI > 0 ? botI : px(4));
                return in;
            }
        });
        drawer.requestApplyInsets();
        buildMetroTop();

        // shortcuts of the top match
        scStrip = new LinearLayout(this);
        scStrip.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable sb = new GradientDrawable(); sb.setColor(0); sb.setStroke(px(1), LINE);
        scStrip.setBackground(sb);
        scStrip.setPadding(px(10), px(6), px(10), px(6));
        scStrip.setVisibility(View.GONE);
        LinearLayout.LayoutParams sclp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        sclp.topMargin = px(8); sclp.rightMargin = px(12);
        drawer.addView(scStrip, sclp);
        nowBox = new LinearLayout(this);                          // apps for this moment, a 4 x 2 grid, while nothing is typed
        nowBox.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams nlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        nlp.topMargin = px(10); nlp.rightMargin = px(12);
        drawer.addView(nowBox, nlp);
        search.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
            public void onTextChanged(CharSequence s, int a, int b, int c) { }
            public void afterTextChanged(Editable s) { filter(); }
        });
        search.setOnEditorActionListener(openTop);

        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.HORIZONTAL);
        list = new DrawerList(this);
        list.setDivider(null);
        StateListDrawable sel = new StateListDrawable();             // a press tint only: no "selected" row left lit after a hold or a filter
        sel.addState(new int[]{android.R.attr.state_pressed}, new android.graphics.drawable.ColorDrawable(0x22_BB9AF7));
        sel.addState(new int[0], new android.graphics.drawable.ColorDrawable(0));
        list.setSelector(sel);
        list.setVerticalScrollBarEnabled(false);
        list.setOverScrollMode(View.OVER_SCROLL_NEVER);
        list.setAdapter(adapter);
        list.setOnItemClickListener(new android.widget.AdapterView.OnItemClickListener() {
            public void onItemClick(android.widget.AdapterView<?> p, View v, int pos, long id) {
                Object o = rows.get(pos);
                if (o instanceof App) launch((App) o, v, new Rect(0, 0, v.getWidth(), v.getHeight()));
                else if (o instanceof Rofi.Row) doRow((Rofi.Row) o);
                else if (o == SHOW_HIDDEN) { showHidden = !showHidden; filter(); }
                else if (NEWS_HEAD.equals(o)) clearNews();
                else if (o instanceof String && ((String) o).startsWith("\u00a7")) {
                    int g = AppGroups.groupOf((String) o);
                    if (g >= 0) { toggleFold(g); filter(); } else groupJump();
                }
                else if (o instanceof String && Metro.isSection((String) o)) openJump();
            }
        });
        list.setOnItemLongClickListener(new android.widget.AdapterView.OnItemLongClickListener() {
            public boolean onItemLongClick(android.widget.AdapterView<?> p, View v, int pos, long id) {
                Object o = rows.get(pos);
                if (o instanceof App) { v.performHapticFeedback(0); hold((App) o); }
                else if (o instanceof String && ((String) o).startsWith("\u00a7")) { v.performHapticFeedback(0); groupMenu(AppGroups.groupOf((String) o)); }
                return true;
            }
        });
        list.setOnScrollListener(new AbsListView.OnScrollListener() {
            public void onScrollStateChanged(AbsListView v, int s) { if (s == SCROLL_STATE_TOUCH_SCROLL) hideKeyboard(); }
            public void onScroll(AbsListView v, int a, int b, int c) { }
        });
        body.addView(list, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f));
        scrub = new Scrub(this);                                    // A-Z down the right edge: slide to filter, slide left onto an app and lift to open
        body.addView(scrub, new LinearLayout.LayoutParams(px(28), ViewGroup.LayoutParams.MATCH_PARENT));
        body.setClipChildren(false); drawer.setClipChildren(true);
        {                                                          // rows sweep in from the right, one after another
            android.view.animation.AnimationSet in = new android.view.animation.AnimationSet(true);
            in.addAnimation(new android.view.animation.AlphaAnimation(0f, 1f));
            in.addAnimation(new android.view.animation.TranslateAnimation(px(70), 0, 0, 0));
            in.setDuration(260);
            in.setInterpolator(new android.view.animation.DecelerateInterpolator(2f));
            android.view.animation.LayoutAnimationController lc = new android.view.animation.LayoutAnimationController(in, 0.06f);
            list.setLayoutAnimation(lc);
        }
        drawerBody = body;
        drawer.addView(body, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        tapeView = new DrawerTapeView(this);
        drawer.addView(tapeView, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        updateDrawerMode();
    }

    LinearLayout drawerBody;
    DrawerTapeView tapeView;
    TextView tapeToggle;

    boolean isFolded(int g) { return sp.getString("lnFold", "").contains("," + g + ","); }

    void toggleFold(int g) {
        String s = sp.getString("lnFold", ""), k = "," + g + ",";
        if (s.contains(k)) s = s.replace(k, ",");
        else s = (s.isEmpty() ? "," : s) + g + ",";
        if (s.equals(",")) s = "";
        sp.edit().putString("lnFold", s).apply();
    }

    void updateDrawerMode() {
        if (tapeView == null || drawerBody == null) return;
        boolean showTape = sp.getBoolean("lnTape", true);
        tapeView.setVisibility(showTape ? View.VISIBLE : View.GONE);
        drawerBody.setVisibility(showTape ? View.GONE : View.VISIBLE);
        if (nowBox != null && showTape) nowBox.setVisibility(View.GONE);
        if (tapeToggle != null) tapeToggle.setText(showTape ? "LIST" : "DECK");
        if (showTape) tapeView.syncData(search == null ? "" : search.getText().toString().trim());
    }

    boolean listAtTop() {
        return list.getChildCount() == 0 || (list.getFirstVisiblePosition() == 0 && list.getChildAt(0).getTop() >= list.getPaddingTop());
    }

    /** open the drawer with a prefix already typed ("$ " for Termux, ">" for the command line) and the keyboard up */
    /** from start's app bar: start rises a screen and the app list comes up from below, keyboard up, with prefix typed */
    boolean drawerUp;

    void openDrawerUp(String prefix) { drawerUp = true; if (prefix == null || prefix.isEmpty()) openDrawer(); else openDrawerWith(prefix); }

    void openDrawerWith(final String prefix) {
        openDrawer();
        search.setText(prefix);
        search.setSelection(prefix.length());
        search.requestFocus();
        search.postDelayed(new Runnable() { public void run() {
            android.view.inputmethod.InputMethodManager im = (android.view.inputmethod.InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
            if (im != null) im.showSoftInput(search, 0);
        } }, 120);
    }

    boolean drawerOpening;

    void openDrawer() {
        AppPower.refresh(this);
        drawerOpening = true;
        drawerDecUntil = android.os.SystemClock.uptimeMillis() + 700; drawerDecN = 0;   // rows decode in as the list opens
        if (jump != null) jump.setVisibility(View.GONE);
        showHidden = false;
        letter = null;
        search.setText("");
        filter();
        drawerOpening = false;
        drawer.requestApplyInsets();
        checkIconSig();
        if (sp.getBoolean("msDrawerIcons", false)) prefetchIcons();
        if (drawerUp) {                                             // up: start pushed off the top by a screen, the list rising behind it
            float hgt = getResources().getDisplayMetrics().heightPixels;
            android.view.animation.DecelerateInterpolator dec = new android.view.animation.DecelerateInterpolator(2.2f);
            drawer.setAlpha(1f); drawer.setScaleX(1f); drawer.setScaleY(1f); drawer.setTranslationX(0); drawer.setTranslationY(hgt);
            drawer.setVisibility(View.VISIBLE);
            drawer.animate().translationY(0).setDuration(280).setInterpolator(dec).start();
            if (start != null && start.view.getVisibility() == View.VISIBLE)
                start.view.animate().translationY(-hgt).setDuration(280).setInterpolator(dec).start();
            if (tapeView != null && tapeView.getVisibility() == View.VISIBLE) tapeView.playOpenAnim();
            else list.scheduleLayoutAnimation();
            if (start != null) start.sensors(false);
        } else {
            float w = getResources().getDisplayMetrics().widthPixels;
            boolean cyber = tapeView != null && tapeView.getVisibility() == View.VISIBLE && !Metro.calm;
            drawer.setAlpha(0f); drawer.setTranslationY(0);
            drawer.setTranslationX(cyber ? w * 0.14f : w * 0.35f);
            drawer.setScaleX(cyber ? 0.96f : 1f); drawer.setScaleY(cyber ? 0.96f : 1f);
            drawer.setVisibility(View.VISIBLE);
            drawer.animate().alpha(1f).translationX(0).scaleX(1f).scaleY(1f)
                    .setDuration(cyber ? 210 : 240)
                    .setInterpolator(new android.view.animation.DecelerateInterpolator(2.2f)).start();
            if (start != null && start.view.getVisibility() == View.VISIBLE)
                start.view.animate().translationX(-w * 0.18f).alpha(0.3f).setDuration(220).setInterpolator(new android.view.animation.DecelerateInterpolator(2f)).start();
            if (tapeView != null && tapeView.getVisibility() == View.VISIBLE) tapeView.playOpenAnim();
            else list.scheduleLayoutAnimation();
            if (start != null) start.sensors(false);
        }
        command("tnhud.drawer", 0, 0, 1);
        if (wView != null) wView.setVisibility(View.GONE);
        if (sp.getBoolean("lnKeyboard", false)) {                   // the keyboard only when asked for (pref, or a tap on the field)
            search.requestFocus();
            h.postDelayed(new Runnable() { public void run() {
                InputMethodManager im = (InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);
                if (im != null) im.showSoftInput(search, InputMethodManager.SHOW_IMPLICIT);
            } }, 120);
        } else { search.clearFocus(); drawer.setFocusableInTouchMode(true); drawer.requestFocus(); }
    }

    void closeDrawer() {
        splitFrom = null;
        hideKeyboard();
        if (jump != null) jump.setVisibility(View.GONE);
        if (drawer.getVisibility() != View.VISIBLE) return;     // pop-up commands run with the drawer closed
        if (drawerUp) {                                             // down again: the list sinks, start comes back from the top
            drawerUp = false;
            float hgt = getResources().getDisplayMetrics().heightPixels;
            drawer.animate().translationY(hgt).setDuration(260).setInterpolator(new android.view.animation.AccelerateDecelerateInterpolator()).withEndAction(new Runnable() {
                public void run() { drawer.setVisibility(View.GONE); drawer.setTranslationY(0); placeWidget(lastRect); }
            }).start();
            if (start != null) { start.view.animate().translationY(0).setDuration(260).setInterpolator(new android.view.animation.AccelerateDecelerateInterpolator()).start(); start.sensors(true); }
        } else {
            float w = getResources().getDisplayMetrics().widthPixels;
            boolean cyber = tapeView != null && tapeView.getVisibility() == View.VISIBLE && !Metro.calm;
            drawer.animate().alpha(0f).translationX(cyber ? w * 0.14f : w * 0.35f)
                    .scaleX(cyber ? 0.96f : 1f).scaleY(cyber ? 0.96f : 1f)
                    .setDuration(cyber ? 160 : 180)
                    .setInterpolator(new android.view.animation.AccelerateInterpolator()).withEndAction(new Runnable() {
                public void run() { drawer.setVisibility(View.GONE); drawer.setTranslationX(0); drawer.setScaleX(1f); drawer.setScaleY(1f); placeWidget(lastRect); }
            }).start();
            if (start != null) { start.view.animate().translationX(0).alpha(1f).setDuration(220).setInterpolator(new android.view.animation.DecelerateInterpolator(2f)).start(); start.sensors(true); }
        }
        command("tnhud.drawer", 0, 0, 0);
    }

    void hideKeyboard() {
        InputMethodManager im = (InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);
        if (im != null) im.hideSoftInputFromWindow(search.getWindowToken(), 0);
    }

    // ------------------------------------------------------------------ apps
    final LauncherApps.Callback appsChanged = new LauncherApps.Callback() {
        public void onPackageRemoved(String p, UserHandle u) { dropDisk(p); loadApps(); }
        public void onPackageAdded(String p, UserHandle u) { dropDisk(p); loadApps(); }
        public void onPackageChanged(String p, UserHandle u) { dropDisk(p); loadApps(); }
        public void onPackagesAvailable(String[] p, UserHandle u, boolean r) { for (String x : p) dropDisk(x); loadApps(); }
        public void onPackagesUnavailable(String[] p, UserHandle u, boolean r) { loadApps(); }
    };

    void loadApps() {
        apps.clear();
        UserManager um = (UserManager) getSystemService(Context.USER_SERVICE);
        UserHandle me = android.os.Process.myUserHandle();
        List<UserHandle> users = um != null ? um.getUserProfiles() : Collections.singletonList(me);
        for (UserHandle u : users) {
            List<LauncherActivityInfo> L;
            try { L = la.getActivityList(null, u); } catch (Throwable t) { continue; }
            for (LauncherActivityInfo i : L) {
                if (i.getComponentName().getClassName().endsWith(".SwitcherAct") && getPackageName().equals(i.getComponentName().getPackageName())) continue;   // only for gesture tools
                if (Link.PKG.equals(i.getComponentName().getPackageName())) continue;   // TN-HUD Link: opened from TN-HUD settings › Permissions
                App a = new App();
                a.cn = i.getComponentName(); a.user = u; a.work = !u.equals(me); a.info = i;
                a.key = a.cn.flattenToShortString() + "#" + (um != null ? um.getSerialNumberForUser(u) : 0);
                String custom = sp.getString("ln_" + a.key, null);
                a.label = custom != null ? custom : String.valueOf(i.getLabel());
                a.sortKey = a.label.toUpperCase(Locale.ROOT);
                a.launches = sp.getInt("lc_" + a.key, 0);
                a.last = sp.getLong("lt_" + a.key, 0);
                a.score = sp.getFloat("lf_" + a.key, a.launches);
                if (a.last == 0 && a.launches > 0) a.last = System.currentTimeMillis();
                apps.add(a);
            }
        }
        final Collator col = Collator.getInstance();
        Collections.sort(apps, new Comparator<App>() { public int compare(App x, App y) { return col.compare(x.label, y.label); } });
        iconGen++; icons.evictAll(); iconPending.clear();          // package changes may come with new icons
        synchronized (metroArts) { metroArts.clear(); }
        filter();
        if (start != null) start.refresh();                       // the tray's names follow the apps
    }

    static String norm(String s) {
        return java.text.Normalizer.normalize(s, java.text.Normalizer.Form.NFD).replaceAll("\\p{M}", "").toLowerCase(Locale.ROOT);
    }

    /**
     * match score: 4 prefix, 3 word prefix, 2 substring or initials ("gm" = Google Maps), 1 loose (letters in order,
     * or one typo in a word start, for queries of 3+ letters), 0 none
     */
    static int score(String label, String q) {
        if (q.isEmpty()) return 0;
        String l = norm(label);
        if (l.startsWith(q)) return 4;
        String[] words = l.split("[\\s\\-_.:]+");
        for (String w : words) if (w.startsWith(q)) return 3;
        if (l.contains(q)) return 2;
        if (q.length() >= 2 && words.length >= q.length()) {
            StringBuilder ini = new StringBuilder();
            for (String w : words) if (!w.isEmpty()) ini.append(w.charAt(0));
            if (ini.toString().startsWith(q)) return 2;
        }
        if (q.length() < 3) return 0;
        int k = 0;
        for (int i = 0; i < l.length() && k < q.length(); i++) if (l.charAt(i) == q.charAt(k)) k++;
        if (k == q.length() && l.length() <= q.length() * 3) return 1;
        if (q.length() >= 4) for (String w : words) if (w.length() >= q.length() - 1 && oneTypo(w.substring(0, Math.min(w.length(), q.length())), q)) return 1;
        return 0;
    }

    /** edit distance <= 1 (one substitution, insertion or deletion) */
    static boolean oneTypo(String a, String b) {
        if (Math.abs(a.length() - b.length()) > 1) return false;
        int i = 0, j = 0, d = 0;
        while (i < a.length() && j < b.length()) {
            if (a.charAt(i) == b.charAt(j)) { i++; j++; continue; }
            if (++d > 1) return false;
            if (a.length() > b.length()) i++; else if (b.length() > a.length()) j++; else { i++; j++; }
        }
        return d + (a.length() - i) + (b.length() - j) <= 1;
    }

    void filter() {
        rows.clear();
        String raw = search == null ? "" : search.getText().toString().trim();
        if (raw.startsWith("$")) {                                  // "$ command": enter runs it in Termux (pop-up shows the output)
            rows.add("// ENTER RUNS IN TERMUX");
            count.setText("$");
            showShortcuts(null);
            adapter.notifyDataSetChanged();
            search.setOnEditorActionListener(runTerm);
            return;
        }
        if (raw.startsWith("/")) {                                  // smart filters: /new, /capped, /work
            String sf = raw.substring(1).trim().toLowerCase(Locale.ROOT);
            ArrayList<App> hits = new ArrayList<App>();
            long weekAgo = System.currentTimeMillis() - 7 * 86400000L;
            android.content.pm.PackageManager pm = getPackageManager();
            String head = "// FILTERS: /new  /capped  /work";
            if (sf.startsWith("n")) {
                head = "// UPDATED IN LAST 7 DAYS";
                for (App a : apps) {
                    if (hidden(a)) continue;
                    try {
                        android.content.pm.PackageInfo pi = pm.getPackageInfo(a.cn.getPackageName(), 0);
                        if (pi.lastUpdateTime >= weekAgo || pi.firstInstallTime >= weekAgo) hits.add(a);
                    } catch (Throwable ignored) { }
                }
            } else if (sf.startsWith("w")) {
                head = "// WORK PROFILE";
                for (App a : apps) if (!hidden(a) && a.work) hits.add(a);
            } else {
                head = sf.isEmpty() ? "// /new · /capped · /work  (SHOWING CAPPED)" : "// DAILY-CAPPED APPS";
                for (App a : apps) if (!hidden(a) && AppCap.limit(this, a.key, a.cn.getPackageName()) > 0) hits.add(a);
            }
            rows.add(head);
            rows.addAll(hits);
            style = ST_TEXT;
            count.setText(hits.size() + " apps");
            showShortcuts(null);
            adapter.notifyDataSetChanged();
            return;
        }
        String q = norm(raw);
        lastQ = q;
        if (!q.isEmpty()) letter = null;
        boolean grouped = sp.getInt("lnOrder", 0) == 1;
        if (letter != null && letter.startsWith("\u00a7") != grouped) letter = null;   // a letter left from the other order
        boolean letterMode = q.isEmpty() && letter != null;
        boolean showHidden = q.length() > 0 && sp.getBoolean("lnSearchHidden", true);
        int visible = 0;
        style = sp.getBoolean("msDrawerIcons", false) && q.isEmpty() ? ST_GRID_BARE : ST_TEXT;   // icons only, unless searching
        ArrayList<App> nowApps = new ArrayList<App>();
        if (letterMode) {                                           // the scrubber's letter: only its apps, most used first
            ArrayList<App> m = new ArrayList<App>();
            final long now = System.currentTimeMillis();
            int lg = grouped ? AppGroups.groupOf(letter + "\t") : -1;   // by group: the strip holds groups, "\u00a7" + number
            for (App a : apps) if (!hidden(a) && (grouped ? AppGroups.of(this, a) == lg : firstLetter(a).equals(letter))) m.add(a);
            Collections.sort(m, new Comparator<App>() { public int compare(App x, App y) { return Float.compare(y.now(now), x.now(now)); } });
            rows.add(grouped ? AppGroups.header(lg, AppGroups.hidden(this, lg)) : letter);
            rows.addAll(m);
            visible = m.size();
        } else if (q.isEmpty()) {
            if (sp.getBoolean("lnFrequent", true)) {
                ArrayList<App> fr = new ArrayList<App>();
                final long now = System.currentTimeMillis();
                for (App a : apps) if (a.now(now) > 0.05f && !hidden(a)) fr.add(a);
                Collections.sort(fr, new Comparator<App>() { public int compare(App x, App y) { return Float.compare(y.now(now), x.now(now)); } });
                if (Morph.on(sp)) {                                 // auto-arrange: what you open in this context, else the most frequent
                    ArrayList<String> keys = new ArrayList<String>(); for (App a : apps) if (!hidden(a)) keys.add(a.key);
                    ArrayList<App> fn = new ArrayList<App>();
                    for (String k : Morph.topApps(this, keys, 5)) for (App a : apps) if (a.key.equals(k)) { fn.add(a); break; }
                    if (fn.size() >= 3) fr = fn;
                }
                if (Morph.on(sp)) {
                    ArrayList<String> keys = new ArrayList<String>(); for (App a : apps) if (!hidden(a)) keys.add(a.key);
                    ArrayList<App> fn = new ArrayList<App>();
                    for (String k : Learn.predict(this, keys, 10)) for (App a : apps) if (a.key.equals(k)) { fn.add(a); break; }
                    for (App a : fr) if (fn.size() < 10 && !fn.contains(a)) fn.add(a);
                    fr = fn;
                }
                nowApps.addAll(fr.subList(0, Math.min(5, fr.size())));
                ArrayList<String> sk = new ArrayList<String>(); for (App a : nowApps) sk.add(a.key);
                if (drawer != null && drawer.getVisibility() == View.VISIBLE || drawerOpening) Learn.shown(sk);   // scored against the next launch   // the grid above the list, not rows in it
            }
            String cur = null;
            int nHidden = 0;
            for (App a : apps) if (hidden(a)) nHidden++;
            final ArrayList<App> news = new ArrayList<App>();                 // apps with something new float to the top, once
            if (sp.getBoolean("lnNews", true)) for (App a : apps) if (!hidden(a) && !a.work && badgeText(a) != null) news.add(a);
            if (!news.isEmpty()) { rows.add(NEWS_HEAD); rows.addAll(news); visible += news.size(); }
            if (sp.getInt("lnOrder", 0) == 1) {                    // by group: the groups in their fixed order, A-Z inside each
                ArrayList<ArrayList<App>> G = new ArrayList<ArrayList<App>>();
                for (int g = 0; g < AppGroups.NAMES.length; g++) G.add(new ArrayList<App>());
                for (App a : apps) {
                    if (news.contains(a)) continue;
                    if (hidden(a) && !showHidden) continue;
                    int g = AppGroups.of(this, a);
                    if (AppGroups.hidden(this, g) && !hidden(a)) { nHidden++; if (!showHidden) continue; }   // a hidden group: under "show hidden"
                    visible++;
                    G.get(g).add(a);
                }
                String mode = ModeEngine.active(this);
                if (!mode.isEmpty()) {
                    ArrayList<App> ld = new ArrayList<App>();
                    for (App a : apps) if (!hidden(a) && DrawerTapeView.matchesLoadout(mode, a)) ld.add(a);
                    if (!ld.isEmpty()) { rows.add("\u2605 LOADOUT \u00b7 " + mode); rows.addAll(ld); }
                }
                for (int g : AppGroups.order(this)) if (!G.get(g).isEmpty()) {
                    boolean folded = isFolded(g);
                    String hdr = AppGroups.header(g, AppGroups.hidden(this, g)) + (folded ? " \u25b8 " : " \u25be ") + G.get(g).size();
                    rows.add(hdr);
                    if (!folded) rows.addAll(G.get(g));
                }
            } else for (App a : apps) {
                if (news.contains(a)) continue;
                if (hidden(a) && !showHidden) continue;
                visible++;
                String L = a.sortKey.isEmpty() ? "#" : a.sortKey.substring(0, 1);
                if (!Character.isLetter(L.charAt(0))) L = "#";
                if (!L.equals(cur)) { rows.add(L); cur = L; }
                rows.add(a);
            }
            if (nHidden > 0) rows.add(SHOW_HIDDEN);
            hiddenCount = nHidden;
        } else {
            ArrayList<App> m = new ArrayList<App>();
            final ArrayList<Integer> sc = new ArrayList<Integer>();
            for (App a : apps) {
                if (hidden(a) && !showHidden) continue;
                int s = score(a.label, q);
                float mem = Learn.memory(this, q, a.key);            // what this query ended in before
                if (s > 0 || mem > 0) { m.add(a); sc.add(Math.max(1, s) * 100000 + Math.round(mem * 250000) + Math.min(99999, Math.round(a.now(System.currentTimeMillis()) * 100))); }
            }
            Integer[] idx = new Integer[m.size()];
            for (int i = 0; i < idx.length; i++) idx[i] = i;
            java.util.Arrays.sort(idx, new Comparator<Integer>() { public int compare(Integer a, Integer b) { return sc.get(b) - sc.get(a); } });
            for (Integer i : idx) rows.add(m.get(i));
            visible = m.size();
            ArrayList<Rofi.Row> ex = Search.rows(this, raw, true, new Runnable() { public void run() {
                h.post(new Runnable() { public void run() { if (drawer != null && drawer.getVisibility() == View.VISIBLE) filter(); } }); } });
            firstExtra = ex.isEmpty() ? null : ex.get(0);
            if (m.isEmpty() && ex.isEmpty()) rows.add("NO MATCH · ENTER SEARCHES THE WEB");
            if (!ex.isEmpty()) { rows.add("// ALSO"); rows.addAll(ex); }
        }
        cols = 5;
        if (style == ST_GRID_BARE) {                                         // grid: runs of apps become rows of 'cols' cells
            ArrayList<Object> g = new ArrayList<Object>();
            ArrayList<App> run = new ArrayList<App>();
            for (Object o : rows) {
                if (o instanceof App) { run.add((App) o); if (run.size() == cols) { g.add(run.toArray(new App[0])); run.clear(); } continue; }
                if (!run.isEmpty()) { g.add(run.toArray(new App[0])); run.clear(); }
                g.add(o);
            }
            if (!run.isEmpty()) g.add(run.toArray(new App[0]));
            rows.clear(); rows.addAll(g);
        }
        fillNow(nowApps);
        letters.clear();
        for (App a : apps) if (!hidden(a)) letters.add(grouped ? "\u00a7" + AppGroups.of(this, a) : firstLetter(a));
        if (scrub != null) scrub.setVisibility(grouped ? View.GONE : View.VISIBLE);
        if (scrub != null) scrub.invalidate();
        int total = 0;
        for (App a : apps) if (!hidden(a)) total++;
        lastVisible = visible;
        count.setText(" \u00B7 " + visible); search.setHint("search " + total + " apps");
        showShortcuts(q.isEmpty() ? null : topApp());
        adapter.notifyDataSetChanged();
        list.setSelection(0);
        boolean noMatch = !q.isEmpty() && visible == 0;
        search.setOnEditorActionListener(noMatch ? webSearch : openTop);
        updateDrawerMode();
    }

    void toast(String s) { Metro.toast(this, s); }

    static final int RC_TERMUX = 44;
    Rofi rofi;                                                   // open launcher pop-up, refreshed after a permission grant

    @Override public void onRequestPermissionsResult(int rc, String[] p, int[] r) {
        if (rc == RC_TERMUX) { if (rofi != null) rofi.refresh(); return; }
        super.onRequestPermissionsResult(rc, p, r);
    }

    final TextView.OnEditorActionListener openTop = new TextView.OnEditorActionListener() {
        public boolean onEditorAction(TextView v, int id, KeyEvent ev) {
            App a = topApp();
            if (a != null) launch(a);
            return true;
        }
    };
    final TextView.OnEditorActionListener runTerm = new TextView.OnEditorActionListener() {
        public boolean onEditorAction(TextView v, int id, KeyEvent ev) {
            String line = search.getText().toString().trim();
            closeDrawer();
            Rofi r = new Rofi(HudLauncher.this, line);
            r.show();
            r.runTerm();
            return true;
        }
    };
    Rofi.Row firstExtra;                                         // no app matched: enter does the first other result

    final TextView.OnEditorActionListener webSearch = new TextView.OnEditorActionListener() {
        public boolean onEditorAction(TextView v, int id, KeyEvent ev) {
            if (firstExtra != null) { doRow(firstExtra); return true; }
            try {
                Intent i = new Intent(Intent.ACTION_WEB_SEARCH).putExtra(android.app.SearchManager.QUERY, search.getText().toString());
                startActivity(i);
                closeDrawer();
            } catch (Exception ignored) { }
            return true;
        }
    };

    boolean hidden(App a) { return sp.getBoolean("lh_" + a.key, false); }
    int hiddenCount;

    App splitFrom;                                                // picking the second app of a split pair

    void launch(App a) { launch(a, null, null); }

    /** from v's rect r (an app-list row or a start tile): the app grows out of it (clip reveal). A split pick or a
     *  paused app goes its own way first */
    void launch(final App a, View v, Rect r) {
        if (splitFrom != null) {
            final App f = splitFrom;
            splitFrom = null;
            if (f == a) { toast("Pick a different app"); splitFrom = f; return; }
            launchPair(f, a);
            return;
        }
        if (gated(a)) { gate(a, v, r); return; }
        Motion.target(this, v, new Runnable() { public void run() { launch0(a, v, r); } });   // brackets close on it, then the app
    }

    /** two apps side by side: the first full screen, then the second next to it (FLAG_ACTIVITY_LAUNCH_ADJACENT) */
    void launchPair(final App a, final App b) {
        launch0(a, null, null);
        h.postDelayed(new Runnable() { public void run() {
            try {
                if (b.work) throw new IllegalStateException();
                startActivity(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER).setComponent(b.cn)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | 0x00001000 /* LAUNCH_ADJACENT */ | Intent.FLAG_ACTIVITY_MULTIPLE_TASK));
            } catch (Throwable t) { launch0(b, null, null); }
        } }, 700);
    }

    void splitPick(App a) {
        splitFrom = a;
        if (drawer.getVisibility() != View.VISIBLE) openDrawer();
        toast("Pick the app to open beside " + a.label);
    }

    // ---- a pause before distracting apps (hold an app: Pause before opening or Limit today): 3 s, its name decoding, today's count
    boolean gated(App a) { return Prefs.bool(sp, "gt_" + a.key, false) || AppCap.approachingOrOver(this, a.key, a.cn.getPackageName()); }

    int gateCount(App a) { return sp.getInt("gtD_" + a.key, 0) == Moments.dayKey(java.util.Calendar.getInstance()) ? sp.getInt("gtN_" + a.key, 0) : 0; }

    void gate(final App a, final View v, final Rect r) {
        final Glass g = glass();
        LinearLayout box = new LinearLayout(this); box.setOrientation(LinearLayout.VERTICAL); box.setPadding(g.px(18), g.px(8), g.px(18), g.px(8));
        final TextView big = g.text(a.label.toUpperCase(Locale.getDefault()), 30, g.accent); big.setSingleLine(true); Metro.shrinkable(big);
        final int n = gateCount(a);
        final TextView sub = g.text("", 13, g.dim);
        box.addView(big); box.addView(sub);
        final boolean[] gone = {false};
        final android.app.Dialog d = g.sheet("breathe", box, new String[]{"Don't open"}, new Glass.Pick() { public void on(int w) { gone[0] = true; } });
        d.setOnDismissListener(new android.content.DialogInterface.OnDismissListener() { public void onDismiss(android.content.DialogInterface x) { gone[0] = true; } });
        d.show();
        Metro.decode(big, a.label.toUpperCase(Locale.getDefault()), 0);
        final int cap = AppCap.limit(this, a.key, a.cn.getPackageName()), used = cap > 0 ? AppCap.usedTodayMin(this, a.cn.getPackageName()) : 0;
        final String capLine = cap > 0 && used * 100 >= cap * 80 ? AppCap.bar(used, cap) + "\n" + AppCap.pauseQuote(this, a.label, used, cap) + "\n" : "";
        final int[] left = {3};
        h.post(new Runnable() { public void run() {
            if (gone[0]) return;
            if (left[0] == 0) {
                gone[0] = true;
                try { d.dismiss(); } catch (Throwable ignored) { }
                sp.edit().putInt("gtD_" + a.key, Moments.dayKey(java.util.Calendar.getInstance())).putInt("gtN_" + a.key, n + 1).apply();
                launch0(a, v, r);
                return;
            }
            sub.setText(capLine + (n == 0 ? "FIRST TIME TODAY" : "OPENED " + n + "\u00d7 TODAY") + " \u00b7 OPENS IN " + left[0]);
            left[0]--;
            h.postDelayed(this, 1000);
        } });
    }

    void launch0(App a, View v, Rect rr) {
        try {
            Rect r = new Rect();
            Bundle opts = null;
            if (v != null && rr != null && v.getWidth() > 0) {          // the app grows out of the row or tile
                try {
                    opts = android.app.ActivityOptions.makeClipRevealAnimation(v, rr.left, rr.top, rr.width(), rr.height()).toBundle();
                    int[] xy = new int[2]; v.getLocationOnScreen(xy);
                    r.set(xy[0] + rr.left, xy[1] + rr.top, xy[0] + rr.right, xy[1] + rr.bottom);
                } catch (Throwable ignored) { opts = null; }
            }
            la.startMainActivity(a.cn, a.user, r, opts);
            long now = System.currentTimeMillis();
            a.score = a.now(now) + 1; a.last = now; a.launches++;
            Morph.record(this, "a:" + a.key);                       // auto-arrange learns what you open, and when
            boolean fromList = drawer != null && drawer.getVisibility() == View.VISIBLE;
            boolean inGrid = false; for (String k0 : Learn.shownSet) if (k0.equals(a.key)) inGrid = true;
            if (fromList && inGrid && (lastQ == null || lastQ.isEmpty())) Flow.saved(this, 2);   // no letters typed, no scrolling
            Learn.launched(this, a.key, fromList ? (lastQ == null ? "" : lastQ) : null);
            Flow.opened("a:" + a.key, fromList ? "the app list" : "start");
            sp.edit().putInt("lc_" + a.key, a.launches).putFloat("lf_" + a.key, a.score).putLong("lt_" + a.key, now).apply();
            h.postDelayed(new Runnable() { public void run() { drawer.setVisibility(View.GONE); hideKeyboard(); command("tnhud.drawer", 0, 0, 0); } }, 250);
        } catch (Throwable t) {
            loadApps();
        }
    }

    static final int SC_FLAGS = LauncherApps.ShortcutQuery.FLAG_MATCH_DYNAMIC | LauncherApps.ShortcutQuery.FLAG_MATCH_PINNED | LauncherApps.ShortcutQuery.FLAG_MATCH_MANIFEST;

    /** every app's shortcuts for the pop-up search: {label, ShortcutInfo, app label} (default launcher only) */
    List<Object[]> allShortcuts() {
        List<Object[]> out = new ArrayList<Object[]>();
        try {
            if (!la.hasShortcutHostPermission()) return out;
            LauncherApps.ShortcutQuery query = new LauncherApps.ShortcutQuery().setQueryFlags(SC_FLAGS);
            List<android.content.pm.ShortcutInfo> L = la.getShortcuts(query, android.os.Process.myUserHandle());
            if (L == null) return out;
            java.util.HashMap<String, String> names = new java.util.HashMap<String, String>();
            for (App a : apps) if (!a.work) names.put(a.cn.getPackageName(), a.label);
            for (android.content.pm.ShortcutInfo s : L) {
                if (!s.isEnabled()) continue;
                CharSequence lb = s.getShortLabel();
                String an = names.get(s.getPackage());
                if (lb == null || an == null) continue;
                out.add(new Object[]{lb.toString(), s, an});
            }
        } catch (Throwable ignored) { }
        return out;
    }

    /** an app's own shortcuts, up to five: {label, ShortcutInfo} (default launcher only) */
    List<Object[]> shortcuts(App a) {
        List<Object[]> out = new ArrayList<Object[]>();
        try {
            if (!la.hasShortcutHostPermission()) return out;
            LauncherApps.ShortcutQuery query = new LauncherApps.ShortcutQuery().setPackage(a.cn.getPackageName()).setActivity(a.cn).setQueryFlags(SC_FLAGS);
            List<android.content.pm.ShortcutInfo> L = la.getShortcuts(query, a.user);
            if (L == null) return out;
            for (android.content.pm.ShortcutInfo s : L) {
                if (!s.isEnabled()) continue;
                CharSequence lb = s.getShortLabel();
                out.add(new Object[]{lb == null ? "?" : lb.toString(), s});
                if (out.size() >= 5) break;
            }
        } catch (Throwable ignored) { }
        return out;
    }

    void startShortcut(Object info) {
        try {
            la.startShortcut((android.content.pm.ShortcutInfo) info, new Rect(), null);
            h.postDelayed(new Runnable() { public void run() { drawer.setVisibility(View.GONE); hideKeyboard(); command("tnhud.drawer", 0, 0, 0); } }, 250);
        } catch (Throwable ignored) { }
    }

    /** the app sheet (hold an app): a Night City card from the bottom: the app's square, name and stats, its own
     *  shortcuts as rows, then the actions as chips */
    void appMenu(final App a) {
        // the same pop-up as a tile's menu on start (Glass): the app's shortcuts first, then what can be done with it
        final boolean hid = hidden(a), orig = sp.getBoolean("lo_" + a.key, false);
        final List<Object[]> sc = a.work ? new ArrayList<Object[]>() : shortcuts(a);
        final ArrayList<String> items = new ArrayList<String>();
        final ArrayList<Runnable> acts = new ArrayList<Runnable>();
        for (final Object[] s0 : sc) { items.add(String.valueOf(s0[0])); acts.add(new Runnable() { public void run() { startShortcut(s0[1]); } }); }
        items.add("Open"); acts.add(new Runnable() { public void run() { launch(a); } });
        if (!a.work) { items.add("Open floating"); acts.add(new Runnable() { public void run() { FloatWin.open(HudLauncher.this, a.cn, a.label); } }); }
        if (!a.work) { items.add("Split screen with\u2026"); acts.add(new Runnable() { public void run() { splitPick(a); } }); }
        final boolean gt = Prefs.bool(sp, "gt_" + a.key, false);
        items.add(gt ? "Open without a pause" : "Pause before opening"); acts.add(new Runnable() { public void run() { sp.edit().putBoolean("gt_" + a.key, !gt).apply(); filter(); } });
        int capM = AppCap.limit(this, a.key, a.cn.getPackageName());
        items.add(capM > 0 ? "Daily limit (" + capM + " min)\u2026" : "Limit today\u2026"); acts.add(new Runnable() { public void run() { AppCap.pick(HudLauncher.this, a); } });
        AppRules.Rule ar = AppRules.get(this, a.cn.getPackageName());
        items.add(ar.empty() ? "App rules (Hz / rotate / vol)\u2026" : "App rules (" + AppRules.summary(ar) + ")\u2026"); acts.add(new Runnable() { public void run() { AppRules.pick(HudLauncher.this, a); } });
        items.add("Icon\u2026"); acts.add(new Runnable() { public void run() { IconStyle.pickOverride(HudLauncher.this, a); } });
        items.add("Inspect\u2026"); acts.add(new Runnable() { public void run() { AppInspectAct.open(HudLauncher.this, a.cn.getPackageName()); } });
        items.add("App info"); acts.add(new Runnable() { public void run() { try { la.startAppDetailsActivity(a.cn, a.user, null, null); } catch (Throwable ignored) { } } });
        items.add("Rename"); acts.add(new Runnable() { public void run() { rename(a); } });
        if (sp.getInt("lnOrder", 0) == 1) { items.add("Move to group\u2026"); acts.add(new Runnable() { public void run() { groupPick(a); } }); }
        items.add(hid ? "Unhide" : "Hide from the list"); acts.add(new Runnable() { public void run() { sp.edit().putBoolean("lh_" + a.key, !hid).apply(); filter(); } });
        items.add(orig ? "Use the drawer's icon style" : "Keep the original icon"); acts.add(new Runnable() { public void run() { setOriginalIcon(a, !orig); } });
        items.add("Reset launch count"); acts.add(new Runnable() { public void run() { sp.edit().remove("lc_" + a.key).remove("lf_" + a.key).remove("lt_" + a.key).apply(); a.launches = 0; a.score = 0; a.last = 0; filter(); } });
        items.add("Uninstall"); acts.add(new Runnable() { public void run() {
            try { Intent i = new Intent(Intent.ACTION_DELETE, Uri.fromParts("package", a.cn.getPackageName(), null)); i.putExtra("android.intent.extra.USER", a.user); startActivity(i); }
            catch (Exception ignored) { }
        } });
        int tier = rarity(a);
        String crumb = (a.work ? "WORK \u00b7 " : "") + (tier >= 0 ? RARITY_NAME[tier].toUpperCase(Locale.ROOT) + " \u00b7 " : "") + a.launches + " RUNS";
        glass().list(a.label, crumb, items.toArray(new String[0]), -1, new Glass.Pick() { public void on(int w) { acts.get(w).run(); } }).show();
    }


    void rename(final App a) {
        Glass g = glass();
        final EditText e = g.field(a.label);
        e.setSelectAllOnFocus(true); e.setSingleLine(true); Metro.shrinkable(e);
        android.app.Dialog d = g.sheet("Rename", g.padded(e), new String[]{"Original", "Cancel", "Save"}, new Glass.Pick() {
            public void on(int w) {
                if (w == 1) return;
                String s = w == 0 ? "" : e.getText().toString().trim();
                if (s.isEmpty()) sp.edit().remove("ln_" + a.key).apply(); else sp.edit().putString("ln_" + a.key, s).apply();
                loadApps();
            }
        });
        if (d.getWindow() != null) d.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE);
        d.show();
    }


    // ------------------------------------------------------------------ drawer styles and icons
    static final int ST_TEXT = 0, ST_GRID_BARE = 3;                   // text rows, or icons only (msDrawerIcons)
    int style, cols = 4;

    /** pull down at the top closes the drawer; done in dispatch so it also works when a grid cell took the DOWN */
    final class DrawerList extends ListView {
        float y0; boolean atTop;
        DrawerList(Context c) { super(c); }
        // the scrubber's letter bubble needs its parent unclipped; the list itself stays inside its own bounds, so rows
        // scrolled off the top never draw over the grid for now above it
        @Override protected void onSizeChanged(int w, int h, int ow, int oh) { super.onSizeChanged(w, h, ow, oh); setClipBounds(new Rect(0, 0, w, h)); }
        @Override public boolean dispatchTouchEvent(MotionEvent e) {
            if (e.getActionMasked() == MotionEvent.ACTION_DOWN) { y0 = e.getRawY(); atTop = listAtTop(); }
            else if (e.getActionMasked() == MotionEvent.ACTION_UP && atTop && e.getRawY() - y0 > 120 * dp) {
                MotionEvent c = MotionEvent.obtain(e); c.setAction(MotionEvent.ACTION_CANCEL); super.dispatchTouchEvent(c); c.recycle();
                closeDrawer(); return true;
            }
            return super.dispatchTouchEvent(e);
        }
    }

    /** icons are rendered once to bitmaps (shareable between the frequent row and the A-Z list), off the main thread */
    final android.util.LruCache<String, Bitmap> icons = new android.util.LruCache<String, Bitmap>(
            (int) Math.min(24L << 20, Runtime.getRuntime().maxMemory() / 8)) {   // 24 MB: about 300 icons; was 64
        @Override protected int sizeOf(String k, Bitmap b) { return b.getByteCount(); }
    };
    final java.util.HashSet<String> iconPending = new java.util.HashSet<String>();
    final java.util.concurrent.ExecutorService iconExec = java.util.concurrent.Executors.newSingleThreadExecutor();
    int iconGen;

    int iconPx() { return px(52); }

    void loadIcon(final App a, final ImageView into) {
        if (a.info == null || !iconPending.add(a.key)) return;
        final int gen = iconGen, size = iconPx(), dpi = getResources().getDisplayMetrics().densityDpi;
        final boolean frame = iconSigFrame;
        final boolean original = sp.getBoolean("lo_" + a.key, false);   // per-app: keep the app's own icon, no pack or colour
        final int fx = original ? 0 : iconTint();
        final LauncherActivityInfo info = a.info;
        final boolean work = a.work;
        final String sig = iconSig, key = a.key, pkg = a.cn.getPackageName();
        final ComponentName cn = a.cn;
        iconExec.execute(new Runnable() { public void run() {
            Bitmap bm = null;
            String ov = IconStyle.overrideOf(HudLauncher.this, key);
            int mode = IconStyle.mode(HudLauncher.this);
            boolean isLive = !original && ov.isEmpty() && LiveIcons.kindOf(pkg) != LiveIcons.NONE;
            java.io.File f = iconFile(sig, pkg, key);
            if (!isLive && ov.isEmpty()) try { if (f.exists()) bm = BitmapFactory.decodeFile(f.getPath()); } catch (Throwable ignored) { }
            if (bm == null || bm.getWidth() != size) {
                try {
                    int appCol = MetroIcons.colour(HudLauncher.this, pkg);
                    if (appCol == 0) appCol = Metro.ACCENT;
                    if ("sigil".equals(ov)) {
                        bm = IconStyle.sigil(HudLauncher.this, a.label, size, appCol);
                    } else if (isLive) {
                        bm = LiveIcons.draw(HudLauncher.this, pkg, size, appCol);
                    }
                    if (bm == null) {
                        IconPacks pack = original || work ? null : pack();
                        Drawable d = null;
                        if (ov.startsWith("res:")) {
                            int rid = getResources().getIdentifier(ov.substring(4), "drawable", getPackageName());
                            if (rid != 0) d = getDrawable(rid);
                        }
                        if (d == null) d = ownIcon(cn);
                        if (d == null && pack != null) d = pack.icon(cn, dpi);
                        if (d == null && !original) d = termuxIcon(pkg);
                        Drawable src = d != null ? d : info.getBadgedIcon(dpi);
                        if (!original && mode == IconStyle.DUOTONE) bm = IconStyle.renderDuotone(src, size, appCol);
                        else {
                            bm = renderIcon(src, size, frame && loadFrames(), fx, work);
                            if (!original && mode == IconStyle.BLUEPRINT && bm != null) IconStyle.decorateBlueprint(bm, size, appCol);
                        }
                    }
                    if (bm != null && !isLive && ov.isEmpty()) saveIcon(f, bm);
                } catch (Throwable ignored) { }
            }
            final Bitmap fb = bm;
            h.post(new Runnable() { public void run() {
                if (gen != iconGen) return;
                iconPending.remove(a.key);
                if (fb == null) return;
                icons.put(a.key, fb);
                if (into != null && a.key.equals(into.getTag())) into.setImageBitmap(fb);
                else if (into == null && drawer.getVisibility() == View.VISIBLE) {
                    if (tapeView != null && tapeView.getVisibility() == View.VISIBLE) tapeView.invalidate();
                    else refreshSoon();
                }
            } });
        } });
    }

    // ---- TN-HUD icon frames (same art and ADW rules as TN-HUD-Icons: back, icon at 0.92 cut by the mask, upon)
    static final float FRAME_SCALE = 0.92f;
    Bitmap fBack, fMask, fUpon;
    boolean framesTried;

    /** worker thread only */
    boolean loadFrames() {
        if (!framesTried) {
            framesTried = true;
            try {
                fBack = BitmapFactory.decodeStream(getAssets().open("frame/iconback.png"));
                fMask = BitmapFactory.decodeStream(getAssets().open("frame/iconmask.png"));
                fUpon = BitmapFactory.decodeStream(getAssets().open("frame/iconupon.png"));
            } catch (Exception e) { fBack = fMask = fUpon = null; }
        }
        return fBack != null && fMask != null && fUpon != null;
    }

    /** adaptive icons are drawn full-bleed (both layers, no system mask) inside a frame, so the octagon is the only shape */
    static boolean drawFullBleed(Drawable d, Canvas c, RectF r, Paint p) { return IconRender.drawFullBleed(d, c, r, p); }

    /** fx 3: outline (outlinize, with a thin chamfered edge instead of the frame's ring); else as drawn */
    Bitmap renderIcon(Drawable d, int size, boolean frame, int fx, boolean work) {
        boolean line = fx == 3;
        if (d == null) return null;
        Bitmap out = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(out);
        Paint ip = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        if (!frame) {
            int n = c.saveLayer(0, 0, size, size, ip, Canvas.ALL_SAVE_FLAG);
            d.setBounds(0, 0, size, size); d.draw(c);
            c.restoreToCount(n);
            if (line) outlinize(out, size, false);
            return out;
        }
        RectF full = new RectF(0, 0, size, size);
        Paint fp = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        c.drawBitmap(fBack, null, full, fp);
        Bitmap layer = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
        Canvas lc = new Canvas(layer);
        float in = size * (1 - FRAME_SCALE) / 2;
        RectF ir = new RectF(in, in, size - in, size - in);
        if (work || !drawFullBleed(d, lc, ir, ip)) {               // keep the work badge: draw the badged icon as is
            int n = lc.saveLayer(ir, ip, Canvas.ALL_SAVE_FLAG);
            d.setBounds(Math.round(ir.left), Math.round(ir.top), Math.round(ir.right), Math.round(ir.bottom)); d.draw(lc);
            lc.restoreToCount(n);
        }
        int lineCol = line ? outlinize(layer, size, true) : 0;
        Paint mp = new Paint(Paint.FILTER_BITMAP_FLAG);
        mp.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.DST_OUT));    // opaque mask pixels cut the icon
        lc.drawBitmap(fMask, null, full, mp);
        c.drawBitmap(layer, 0, 0, fp);
        layer.recycle();
        if (!line) { c.drawBitmap(fUpon, null, full, fp); return out; }
        // outline: the frame's chamfered tile as a thin line in the icon's colour, like the outline tiles
        Paint ep = new Paint(Paint.ANTI_ALIAS_FLAG);
        ep.setStyle(Paint.Style.STROKE); ep.setStrokeWidth(Math.max(1.5f, size / 40f)); ep.setColor(lineCol);
        float a = size * 24 / 432f + ep.getStrokeWidth() / 2, b = size - a, k = (b - a) * 0.20f;
        android.graphics.Path p = new android.graphics.Path();
        p.moveTo(a + k, a); p.lineTo(b, a); p.lineTo(b, b - k); p.lineTo(b - k, b); p.lineTo(a, b); p.lineTo(a, a + k); p.close();
        c.drawPath(p, ep);
        return out;
    }

    boolean iconSigFrame; int iconSigTint = -1, iconSigMode = -1; String iconSigPack = null, iconSig = "";
    /** frame / colour / mode / pack changes re-render every icon (and drop the disk cache of the old style) */
    void checkIconSig() {
        boolean f = sp.getBoolean("lnIconFrame", true);
        int t = iconTint(), m = IconStyle.mode(this);
        String pk = sp.getString("lnIconPack", "");
        if (f != iconSigFrame || t != iconSigTint || m != iconSigMode || !pk.equals(iconSigPack)) {
            iconSigFrame = f; iconSigTint = t; iconSigMode = m; iconSigPack = pk;
            iconSig = "v3_" + (f ? "f" : "n") + t + "_m" + m + "_" + Integer.toHexString(pk.hashCode()) + "_" + iconPx();
            iconGen++; icons.evictAll(); iconPending.clear();
            final String keep = iconSig;
            iconExec.execute(new Runnable() { public void run() {
                packLoaded = null; packObj = null;
                java.io.File[] all = iconRoot().listFiles();
                if (all != null) for (java.io.File d : all) if (!d.getName().equals(keep)) rmTree(d);
            } });
        }
    }

    // ---- icon pack (loaded on the icon thread) and the rendered-icon disk cache
    String packLoaded; IconPacks packObj;
    /** icon thread only */
    IconPacks pack() {
        String pk = iconSigPack == null ? "" : iconSigPack;
        if (!pk.equals(packLoaded)) { packLoaded = pk; packObj = IconPacks.load(this, pk); }
        return packObj;
    }

    java.io.File iconRoot() { return new java.io.File(getCacheDir(), "icons"); }
    /** the icon of one of TN-HUD's own app-list entries, by its name; null for other apps. LauncherApps gives an
     *  activity-alias its target's icon (Insights, Paths and Contacts are aliases), so they are looked up here. */
    Drawable ownIcon(ComponentName cn) {
        if (!getPackageName().equals(cn.getPackageName())) return null;
        String c = cn.getClassName();
        String n = c.endsWith(".Contacts") ? "ic_app_contacts"
                : c.endsWith(".DialerAct") ? "ic_app_dialler"
                : c.endsWith(".Insights") || c.endsWith(".InsightAct") ? "ic_app_insights"
                : c.endsWith(".Paths") || c.endsWith(".TracksAct") ? "ic_app_paths"
                : c.endsWith(".SetWallpaper") ? "ic_app_settings"
                : c.endsWith(".ChronicleAct") ? "ic_app_chronicle"
                : c.endsWith(".AskAct") ? "ic_app_ask"
                : c.endsWith(".DossierAct") ? "ic_app_dossier"
                : c.endsWith(".FujiAct") ? "ic_app_camera"
                : c.endsWith(".Kitchen") || c.endsWith(".KitchenAct") ? "ic_app_kitchen"
                : c.endsWith(".Ferments") || c.endsWith(".FermentAct") ? "ic_app_ferments"
                : c.endsWith(".Inbox") || c.endsWith(".InboxAct") ? "ic_app_inbox"
                : c.endsWith(".PhotoDeck") ? "ic_app_xt50"
                : c.endsWith(".DailyBrief") || c.endsWith(".BriefAct") ? "ic_app_brief"
                : c.endsWith(".BatteryDeck") || c.endsWith(".BatteryAct") ? "ic_app_battery"
                : c.endsWith(".Routines") || c.endsWith(".RoutinesAct") ? "ic_app_routines"
                : c.endsWith(".NoteHistory") || c.endsWith(".NoteHistoryAct") ? "ic_app_history"
                : c.endsWith(".VoiceDaily") || c.endsWith(".VoiceDailyAct") ? "ic_app_voice"
                : c.endsWith(".AppsAct") ? "ic_app_apps"
                : c.endsWith(".SwitcherAct") ? "ic_app_switcher"
                : null;
        if (n == null) return null;
        try { return getDrawable(getResources().getIdentifier(n, "drawable", getPackageName())); } catch (Throwable t) { return null; }
    }

    /** Termux, Termux:Boot, :Float, :API, :Widget, :Styling and :Tasker all ship the same icon: each gets its own
     *  TN-HUD tile (an icon pack's own icon for them still wins); null for other apps. */
    Drawable termuxIcon(String pkg) { return IconRender.termuxIcon(this, pkg); }

    int selfVersion = -1;
    int selfVersion() {
        if (selfVersion < 0) try { selfVersion = getPackageManager().getPackageInfo(getPackageName(), 0).versionCode; } catch (Throwable t) { selfVersion = 0; }
        return selfVersion;
    }

    java.io.File iconFile(String sig, String pkg, String key) {
        if (pkg.equals(getPackageName()) || pkg.startsWith("com.termux")) key = key + "@" + selfVersion();   // TN-HUD's own entries and the Termux tiles: drawn again when an update changes their icons
        return new java.io.File(new java.io.File(new java.io.File(iconRoot(), sig), pkg), Integer.toHexString(key.hashCode()) + ".png");
    }

    static void saveIcon(java.io.File f, Bitmap b) { IconRender.saveIcon(f, b); }
    static void rmTree(java.io.File f) { IconRender.rmTree(f); }

    /** an updated / removed package's icons are rendered again */
    void dropDisk(final String pkg) {
        iconExec.execute(new Runnable() { public void run() {
            java.io.File[] all = iconRoot().listFiles();
            if (all != null) for (java.io.File d : all) rmTree(new java.io.File(d, pkg));
        } });
    }

    /** per-app "keep the original icon" from the app menu */
    void setOriginalIcon(final App a, boolean on) {
        sp.edit().putBoolean("lo_" + a.key, on).apply();
        final java.io.File f = iconFile(iconSig, a.cn.getPackageName(), a.key);
        iconExec.execute(new Runnable() { public void run() { f.delete(); } });
        icons.remove(a.key); iconPending.remove(a.key);
        refreshSoon();
    }

    final Runnable refresh = new Runnable() { public void run() { adapter.notifyDataSetChanged(); if (nowList != null) fillNow(nowList); } };   // colours and icons as they arrive
    void refreshSoon() { h.removeCallbacks(refresh); h.postDelayed(refresh, 120); }

    void prefetchIcons() { for (App a : apps) if (icons.get(a.key) == null && !hidden(a)) loadIcon(a, null); }

    void bindIcon(ImageView iv, App a) {
        iv.setTag(a.key);
        Bitmap b = icons.get(a.key);
        iv.setImageBitmap(b);
        if (b == null) loadIcon(a, iv);
    }

    /** icon colour: outline line art (3) while the Metro tiles are drawn as outlines or by state (a quiet tile is an outline too),
     *  else the icon as it is (0). 344 moved the tile colours from Outline to State once, which turned the line art off. */
    int iconTint() { int m = sp.getInt("msTileMode", 0); return m == 1 || m == 3 ? 3 : 0; }

    /**
     * Outline version of an icon, to sit with the outline tiles: only its edges (in brightness and in alpha), drawn as thin
     * lines in one muted colour from the icon's dominant hue, on nothing; no fill, no glow. Returns the line colour.
     * framed: the silhouette's own edge is left out (the frame draws the shape), so full-bleed backgrounds don't box the icon in.
     */
    static int outlinize(Bitmap b, int size, boolean framed) { return IconRender.outlinize(b, size, framed); }
    static int lum(int p) { return IconRender.lum(p); }

    String badgeText(App a) {
        int n = a.work ? 0 : !a.cn.getPackageName().equals(getPackageName()) && Learn.muted(this, a.cn.getPackageName()) ? 0 : a.cn.getPackageName().equals(getPackageName()) ? (Link.live() ? Subs.badge(this, a.cn.getClassName()) : 0) : Link.badge(a.cn.getPackageName());   // TN-HUD's own entries: each its own count (Subs)
        if (n <= 0 || !sp.getBoolean("lkBadges", true)) return null;
        return n > 99 ? "99+" : String.valueOf(n);
    }

    StateListDrawable pressBg(boolean top) {
        StateListDrawable sl = new StateListDrawable();
        sl.addState(new int[]{android.R.attr.state_pressed}, new android.graphics.drawable.ColorDrawable(0x33BB9AF7));
        if (top) { GradientDrawable g = new GradientDrawable(); g.setColor(0x1ABB9AF7); g.setStroke(px(1), ACCENT); sl.addState(new int[0], g); }
        return sl;
    }

    // ------------------------------------------------------------------ fzf look
    LinearLayout scStrip;
    String lastQ = "";

    static void span(android.text.SpannableStringBuilder b, String t, int col) {
        int s0 = b.length(); b.append(t);
        b.setSpan(new android.text.style.ForegroundColorSpan(col), s0, b.length(), 0);
    }

    /** "› shortcuts: WhatsApp" + up to 3 numbered shortcuts of the top match */
    void showShortcuts(final App a) {
        scStrip.removeAllViews();
        List<Object[]> L = a == null || a.work ? null : shortcuts(a);
        if (L == null || L.isEmpty()) { scStrip.setVisibility(View.GONE); return; }
        scStrip.setVisibility(View.VISIBLE);
        scStrip.addView(tv("\u203A shortcuts: " + a.label, 11, ACCENT));
        LinearLayout r = new LinearLayout(this);
        for (int i = 0; i < Math.min(3, L.size()); i++) {
            final Object info = L.get(i)[1];
            android.text.SpannableStringBuilder b = new android.text.SpannableStringBuilder();
            span(b, (i + 1) + " ", COMMENT); span(b, (String) L.get(i)[0], FG);
            TextView t = tv("", 12, FG);
            t.setText(b);
            t.setSingleLine(true); Metro.shrinkable(t); t.setEllipsize(TextUtils.TruncateAt.END);
            t.setPadding(0, px(8), px(14), px(8));
            t.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { startShortcut(info); } });
            r.addView(t, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        }
        scStrip.addView(r);
    }

    static final int T_HEAD = 0, T_GRID = 1, T_HIDDEN = 2, T_MHEAD = 3, T_MAPP = 4, T_ROW = 5;

    /** a search result other than an app: copy rows copy and stay, the rest open and close the list */
    void doRow(Rofi.Row r) {
        if (r.kind == Rofi.Row.INFO) return;
        Search.run(this, r);
        if (r.kind != Rofi.Row.CALC && r.kind != Rofi.Row.CONVERT)
            h.postDelayed(new Runnable() { public void run() { drawer.setVisibility(View.GONE); hideKeyboard(); command("tnhud.drawer", 0, 0, 0); } }, 250);
    }

    final class AppAdapter extends BaseAdapter {
        public int getCount() { return rows.size(); }
        public Object getItem(int i) { return rows.get(i); }
        public long getItemId(int i) { return i; }
        public int getViewTypeCount() { return 6; }
        public int getItemViewType(int i) {
            Object o = rows.get(i);
            if (o == SHOW_HIDDEN) return T_HIDDEN;
            if (o instanceof Rofi.Row) return T_ROW;
            if (o instanceof App) return T_MAPP;
            if (o instanceof String && Metro.isSection((String) o)) return T_MHEAD;
            if (o instanceof App[]) return T_GRID;
            return T_HEAD;
        }
        public boolean isEnabled(int i) {
            Object o = rows.get(i);
            return o instanceof App || o instanceof Rofi.Row || o == SHOW_HIDDEN || NEWS_HEAD.equals(o) || (o instanceof String && Metro.isSection((String) o));
        }

        public View getView(int i, View v, ViewGroup parent) {
            Object o = rows.get(i);
            boolean query = search.getText().length() > 0;
            if (o instanceof App) return metroRow((App) o, (LinearLayout) v, query && i == firstApp());
            if (o instanceof Rofi.Row) {                           // contacts, events, conversions, pages, settings
                Rofi.Row r = (Rofi.Row) o;
                TextView t = (TextView) v;
                if (t == null) { t = tv("", 19, FG); t.setMinHeight(px(52)); t.setGravity(Gravity.CENTER_VERTICAL); t.setPadding(px(4), 0, px(8), 0); t.setSingleLine(true); Metro.shrinkable(t); t.setEllipsize(TextUtils.TruncateAt.END); }
                String head = (r.kind == Rofi.Row.SETTING ? "\u2699 " : r.kind == Rofi.Row.CONTACT ? "@ " : r.kind == Rofi.Row.EVENT ? "\u25F7 " : r.kind == Rofi.Row.ACTION ? "\u25B6 " : r.kind == Rofi.Row.PAGE ? "\u25C6 " : "") + r.label;
                android.text.SpannableString ss = new android.text.SpannableString(head + (r.sub == null ? "" : "   " + r.sub));
                ss.setSpan(new android.text.style.ForegroundColorSpan(COMMENT), head.length(), ss.length(), 0);
                ss.setSpan(new android.text.style.RelativeSizeSpan(0.6f), head.length(), ss.length(), 0);
                t.setText(ss); t.setTextColor(r.kind == Rofi.Row.INFO ? COMMENT : FG);
                return t;
            }
            if (o instanceof String && Metro.isSection((String) o)) return metroHeader((String) o, (LinearLayout) v);
            if (o == SHOW_HIDDEN) {
                TextView t = (TextView) v;
                if (t == null) { t = tv("", 19, FG); t.setMinHeight(px(52)); t.setGravity(Gravity.CENTER_VERTICAL); t.setPadding(px(4), 0, px(8), 0); }
                t.setText(showHidden ? "− HIDE HIDDEN APPS" : "+ SHOW " + hiddenCount + " HIDDEN APP" + (hiddenCount > 1 ? "S" : ""));
                t.setTextColor(COMMENT);
                return t;
            }
            if (o instanceof App[]) return gridRow((App[]) o, (LinearLayout) v, query && i == firstApp());
            TextView t = (TextView) v;
            if (t == null) { t = tv("", 13, COMMENT); t.setPadding(px(4), px(14), 0, px(4)); }
            t.setText((String) o);
            String hs = (String) o;
            t.setTextColor(hs.startsWith("NO MATCH") || hs.startsWith("UNKNOWN") || hs.startsWith("NOTHING") ? COMMENT : ACCENT);
            return t;
        }
    }

    /** one grid row of the icons-only list: 'cols' equal cells, each icon (+ badge) */
    View gridRow(final App[] cells, LinearLayout r, boolean firstIsTop) {
        boolean labels = false;
        if (r == null || r.getChildCount() != cols || !Boolean.valueOf(labels).equals(r.getTag())) {
            r = new LinearLayout(HudLauncher.this);
            r.setTag(labels);
            r.setPadding(0, px(4), px(4), px(4));
            for (int k = 0; k < cols; k++) {
                LinearLayout cell = new LinearLayout(this);
                cell.setOrientation(LinearLayout.VERTICAL);
                cell.setGravity(Gravity.CENTER_HORIZONTAL);
                int vp = sp.getBoolean("msCompact", true) ? 4 : 8;     // compact: icon rows 8 dp closer
                cell.setPadding(px(2), px(vp), px(2), px(labels ? 6 : vp));
                FrameLayout box = new FrameLayout(this);
                ImageView iv = new ImageView(this);
                iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
                int is = cols >= 6 ? 44 : cols == 5 ? 48 : 52;
                box.addView(iv, new FrameLayout.LayoutParams(px(is), px(is), Gravity.CENTER));
                TextView bd = tv("", 10, 0xFF000000);
                GradientDrawable bg = new GradientDrawable(); bg.setColor(ACCENT); bg.setCornerRadius(0);
                bd.setBackground(bg);
                bd.setPadding(px(4), 0, px(4), 0);
                bd.setGravity(Gravity.CENTER);
                box.addView(bd, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, px(15), Gravity.TOP | Gravity.END));
                cell.addView(box, new LinearLayout.LayoutParams(px(is + 12), px(is + 6)));
                TextView t = tv("", cols >= 6 ? 10 : 11, FG);
                t.setSingleLine(true); Metro.shrinkable(t); t.setEllipsize(TextUtils.TruncateAt.END);
                t.setGravity(Gravity.CENTER);
                t.setPadding(0, px(4), 0, 0);
                t.setVisibility(labels ? View.VISIBLE : View.GONE);
                cell.addView(t, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
                r.addView(cell, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            }
        }
        for (int k = 0; k < cols; k++) {
            LinearLayout cell = (LinearLayout) r.getChildAt(k);
            FrameLayout box = (FrameLayout) cell.getChildAt(0);
            ImageView iv = (ImageView) box.getChildAt(0);
            TextView bd = (TextView) box.getChildAt(1), t = (TextView) cell.getChildAt(1);
            if (k >= cells.length) {
                cell.setVisibility(View.INVISIBLE); cell.setOnClickListener(null); cell.setOnLongClickListener(null); cell.setClickable(false);
                iv.setTag(null);
                continue;
            }
            final App a = cells[k];
            cell.setVisibility(View.VISIBLE);
            bindIcon(iv, a);
            String b = badgeText(a);
            bd.setText(b == null ? "" : b); bd.setVisibility(b == null ? View.GONE : View.VISIBLE);
            if (b == null) { bd.setOnClickListener(null); bd.setClickable(false); }
            else bd.setOnClickListener(new View.OnClickListener() { public void onClick(View x) { x.performHapticFeedback(1); news(a); } });   // the badge: what is new in this app
            t.setText(a.label);
            t.setTextColor(a.work ? BLUE : hidden(a) ? COMMENT : FG);
            iv.setAlpha(hidden(a) ? 0.45f : 1f);
            cell.setBackground(!(iconTint() == 3 && iconSigFrame) ? new Metro.Chamfer(Metro.outline(this) ? (a.work ? BLUE : LINE) : 0x00000000, Math.max(1, px(1))) : pressBg(firstIsTop && k == 0));   // outline icons in a frame carry their own edge
            cell.setContentDescription(a.label + (b == null ? "" : ", " + b + " unread"));
            cell.setOnClickListener(new View.OnClickListener() { public void onClick(View x) { launch(a); } });
            cell.setOnLongClickListener(new View.OnLongClickListener() { public boolean onLongClick(View x) { x.performHapticFeedback(0); hold(a); return true; } });
        }
        return r;
    }

    /** the "with news" header tapped: clear the notifications of every app in that section (asked first) */
    void clearNews() {
        final ArrayList<App> L = new ArrayList<App>();
        for (Object o : rows) if (o instanceof App && badgeText((App) o) != null) L.add((App) o);
        if (L.isEmpty()) return;
        glass().list("clear the news of " + L.size() + (L.size() == 1 ? " app?" : " apps?"), new String[]{"clear all", "cancel"}, -1, new Glass.Pick() { public void on(int w) {
            if (w != 0) return;
            for (App a : L) {
                String pkg = a.cn.getPackageName();
                if (pkg.equals(getPackageName())) Subs.clear(HudLauncher.this, a.cn.getClassName());
                else for (int i = 0; i < Link.nPkg.length; i++) if (pkg.equals(Link.nPkg[i]) && i < Link.nClear.length && Link.nClear[i]) Link.send(HudLauncher.this, "dismiss", Link.nKey[i], 0);
            }
            h.postDelayed(new Runnable() { public void run() { filter(); } }, 600);
        } }).show();
    }

    /** what is new in an app (its badge tapped): its notifications, a tap opens one; the app itself when it has none to list */
    void news(final App a) {
        final ArrayList<String> rowsT = new ArrayList<String>();
        final ArrayList<android.app.PendingIntent> pis = new ArrayList<android.app.PendingIntent>();
        String pkg = a.cn.getPackageName();
        if (pkg.equals(getPackageName())) {
            for (Object[] o : Subs.list(this, a.cn.getClassName())) { rowsT.add((String) o[0]); pis.add((android.app.PendingIntent) o[1]); }
        } else for (int i = 0; i < Link.nPkg.length; i++) if (pkg.equals(Link.nPkg[i])) {
            String t = i < Link.nTitle.length ? Link.nTitle[i] : "", x = i < Link.nText.length ? Link.nText[i] : "";
            rowsT.add(t + (x.isEmpty() ? "" : " \u00b7 " + x)); pis.add(i < Link.nIntent.length ? Link.nIntent[i] : null);
        }
        if (rowsT.isEmpty()) { launch(a); return; }
        final int n = rowsT.size();
        final boolean own = pkg.equals(getPackageName());
        if (!own) { rowsT.add("mute " + a.label.toLowerCase(Locale.getDefault()) + " for a day"); rowsT.add("mute " + a.label.toLowerCase(Locale.getDefault()) + " for good"); }
        final String pk = pkg;
        glass().list(a.label.toLowerCase(Locale.getDefault()) + " \u00b7 " + n + " new", rowsT.toArray(new String[0]), -1, new Glass.Pick() { public void on(int w) {
            if (w >= n) {                                          // the mute rows
                if (w == n) { Learn.muteDay(HudLauncher.this, pk); Metro.toast(HudLauncher.this, a.label + " muted for a day"); }
                else { Learn.setQuiet(HudLauncher.this, pk, true); Metro.toast(HudLauncher.this, a.label + " muted (hold one of its notifications in the panel for loud again)"); }
                filter();
                return;
            }
            android.app.PendingIntent p = pis.get(w);
            if (p == null) { launch(a); return; }
            try { p.send(); } catch (Throwable t) { launch(a); }
        } }).show();
    }

    App topApp() {
        for (Object o : rows) { if (o instanceof App) return (App) o; if (o instanceof App[] && ((App[]) o).length > 0) return ((App[]) o)[0]; }
        return null;
    }

    int firstApp() { for (int i = 0; i < rows.size(); i++) if (rows.get(i) instanceof App || rows.get(i) instanceof App[]) return i; return -1; }

    // ------------------------------------------------------------------ Metro look
    int lastVisible;

    /** text view in a given face, without the extra font padding (big light type sits tight) */
    TextView ctv(String s, float sp_, int col, Typeface tf) {
        TextView t = tv(s, sp_, col);
        t.setTypeface(tf);
        t.setIncludeFontPadding(false);
        return t;
    }

    TextView monoBold(String s, float sp_, int col) {
        TextView t = tv(s, sp_, col);
        t.setTypeface(mono, Typeface.BOLD);
        return t;
    }

    /** Single slim 40 dp top command bar: [ search apps… × ] [ LIST/DECK ] [ ⚙ ] — zero wasted vertical space */
    void buildMetroTop() {
        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);

        final LinearLayout sWrap = new LinearLayout(this);
        sWrap.setOrientation(LinearLayout.HORIZONTAL);
        sWrap.setGravity(Gravity.CENTER_VERTICAL);
        sWrap.setBackground(new Glass.Cut(0xFF000000, Metro.LINE, px(6), Math.max(1, px(1)), 0, 0, 0));

        TextView prompt = ctv(">_", 11.5f, HomeData.CYAN, MetroShade.mono(this));
        prompt.setPadding(px(9), 0, px(5), 0);
        sWrap.addView(prompt);

        search = new EditText(this);
        search.setSingleLine(true); Metro.shrinkable(search);
        search.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS | InputType.TYPE_TEXT_VARIATION_FILTER);
        search.setImeOptions(EditorInfo.IME_ACTION_GO | EditorInfo.IME_FLAG_NO_EXTRACT_UI);
        search.setTypeface(MetroShade.mono(this));
        search.setTextColor(Metro.BRIGHT);
        search.setHintTextColor(Metro.DIM);
        search.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
        search.setBackground(null);
        search.setPadding(px(2), 0, px(4), 0);
        search.setOnFocusChangeListener(new View.OnFocusChangeListener() {
            public void onFocusChange(View v, boolean hasFocus) {
                sWrap.setBackground(new Glass.Cut(0xFF000000, hasFocus ? HomeData.CYAN : Metro.LINE, px(6), Math.max(1, px(hasFocus ? 1.4f : 1f)), 0, 0, 0));
            }
        });
        sWrap.addView(search, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f));

        final TextView sClr = tv("\u00d7", 17, Metro.DIM);
        sClr.setGravity(Gravity.CENTER);
        sClr.setPadding(px(8), 0, px(10), 0);
        sClr.setVisibility(View.GONE);
        sClr.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { search.setText(""); search.requestFocus(); } });
        sWrap.addView(sClr, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.MATCH_PARENT));
        search.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
            public void onTextChanged(CharSequence s, int a, int b, int c) { }
            public void afterTextChanged(Editable s) { sClr.setVisibility(s != null && s.length() > 0 ? View.VISIBLE : View.GONE); }
        });
        bar.addView(sWrap, new LinearLayout.LayoutParams(0, px(36), 1f));

        count = ctv("", 10, LINE, MetroShade.mono(this));
        count.setVisibility(View.GONE);                             // kept non-null for filter() updates

        tapeToggle = ctv(sp.getBoolean("lnTape", true) ? "LIST" : "DECK", 10, Metro.ACCENT, MetroShade.mono(this));
        tapeToggle.setGravity(Gravity.CENTER);
        tapeToggle.setPadding(px(9), px(4), px(9), px(4));
        tapeToggle.setBackground(new Glass.Cut(0xFF000000, Metro.ACCENT, px(5), Math.max(1, px(1)), 0, 0, 0));
        tapeToggle.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
            v.performHapticFeedback(1);
            sp.edit().putBoolean("lnTape", !sp.getBoolean("lnTape", true)).apply();
            filter();
        } });
        LinearLayout.LayoutParams tl = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, px(34));
        tl.leftMargin = px(6);
        bar.addView(tapeToggle, tl);

        TextView set = tv("\u2699", 18, Metro.SUB);
        set.setContentDescription("HUD settings");
        set.setGravity(Gravity.CENTER);
        set.setBackground(new Glass.Cut(0xFF000000, Metro.LINE, px(5), Math.max(1, px(1)), 0, 0, 0));
        set.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { openSettings(); } });
        LinearLayout.LayoutParams gl = new LinearLayout.LayoutParams(px(34), px(34));
        gl.leftMargin = px(4);
        bar.addView(set, gl);

        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        blp.bottomMargin = px(4);
        drawer.addView(bar, blp);
    }

    /** letter header: outlined accent square with the letter at its foot, a hairline to the right; tap opens the jump grid */
    View metroHeader(String o, LinearLayout r) {
        if (r == null) {
            r = new LinearLayout(this);
            r.setGravity(Gravity.CENTER_VERTICAL);
            r.setMinimumHeight(px(sp.getBoolean("msCompact", true) ? 48 : 60));
            TextView sq = ctv("", 26, Metro.ACCENT, MetroShade.condM);
            sq.setGravity(Gravity.CENTER);
            sq.setIncludeFontPadding(false);
            r.addView(sq, new LinearLayout.LayoutParams(px(52), px(40)));
            View rule = new View(this);
            rule.setBackgroundColor(Metro.RULE);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, Math.max(1, px(1)), 1f); lp.leftMargin = px(10);
            r.addView(rule, lp);
        }
        boolean grp = o.startsWith("\u00a7");
        boolean loadout = o.startsWith("\u2605 LOADOUT");
        String shown = grp ? AppGroups.title(o) : loadout ? o : o.startsWith("\u2605") ? "\u2605" : o.toLowerCase(Locale.getDefault());
        TextView sq0 = (TextView) r.getChildAt(0);
        sq0.setLayoutParams(new LinearLayout.LayoutParams(grp || loadout ? ViewGroup.LayoutParams.WRAP_CONTENT : px(52), px(40)));
        sq0.setTextSize(loadout ? 14 : grp ? 18 : 26);
        sq0.setPadding(grp || loadout ? px(12) : 0, 0, grp || loadout ? px(14) : 0, 0);
        if (android.os.SystemClock.uptimeMillis() < drawerDecUntil) Metro.decode(sq0, shown, drawerDecN++ * 25L); else { Metro.cancelDecode(sq0); sq0.setText(shown); }
        int hCol = loadout ? ModeEngine.colorOf(ModeEngine.active(this)) : grp ? HudFrame.groupCol(AppGroups.groupOf(o)) : Metro.ACCENT;
        sq0.setTextColor(hCol);
        sq0.setBackground(new Metro.Cut(hCol, px(9), Math.max(1, px(1.5f))));   // a cut-corner chip, like the app frames
        r.setContentDescription(grp ? "Group " + shown + ", open the group list" : "Section " + shown + ", open the letter grid");
        return r;
    }

    /** app row: real app icon when searching, else cut-corner symbol; light name, optional mono status line */
    View metroRow(App a, LinearLayout r, boolean top) {
        if (r == null) {
            r = new LinearLayout(this);
            r.setGravity(Gravity.CENTER_VERTICAL);
            boolean compact = sp.getBoolean("msCompact", true);
            r.setMinimumHeight(px(compact ? 44 : 56));
            int sz = px(compact ? 34 : 44);
            FrameLayout slot = new FrameLayout(this);
            TextView tile = monoBold("", compact ? 13 : 15, 0xFF000000);
            tile.setGravity(Gravity.CENTER);
            slot.addView(tile, new FrameLayout.LayoutParams(sz, sz));
            ImageView iv = new ImageView(this);
            iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
            iv.setVisibility(View.GONE);
            slot.addView(iv, new FrameLayout.LayoutParams(sz, sz));
            r.addView(slot, new LinearLayout.LayoutParams(sz, sz));
            LinearLayout col = new LinearLayout(this);
            col.setOrientation(LinearLayout.VERTICAL);
            TextView name = ctv("", compact ? 18 : 22, FG, MetroShade.light);
            name.setSingleLine(true); Metro.shrinkable(name); name.setEllipsize(TextUtils.TruncateAt.END);
            col.addView(name);
            TextView sub = tv("", 11, COMMENT);
            sub.setSingleLine(true); Metro.shrinkable(sub); sub.setEllipsize(TextUtils.TruncateAt.END);
            sub.setPadding(0, px(2), 0, 0);
            col.addView(sub);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f); lp.leftMargin = px(12);
            r.addView(col, lp);
        }
        boolean hid = hidden(a);
        FrameLayout slot = (FrameLayout) r.getChildAt(0);
        TextView tile = (TextView) slot.getChildAt(0);
        ImageView iv = (ImageView) slot.getChildAt(1);
        boolean searching = lastQ != null && !lastQ.isEmpty();
        if (searching) {
            tile.setVisibility(View.GONE);
            iv.setVisibility(View.VISIBLE);
            iv.setAlpha(hid ? 0.45f : 1f);
            bindIcon(iv, a);
        } else {
            iv.setVisibility(View.GONE);
            tile.setVisibility(View.VISIBLE);
            MetroIcons.Art art = metroArt(a);                       // the app's icon colour; text, no icon
            int tc = art != null ? Palette.tile(this, art.colour) : Metro.TILE_BG;
            tile.setText(Metro.sym(a.label));
            if (Metro.outline(this)) {                              // outline look: the app's colour as the edge and the letters
                int oc = tc == Metro.TILE_BG ? Metro.colourFor(a.cn.getPackageName()) : MetroIcons.lum(tc) < 0.22f ? Metro.blend(tc, FG, 0.5f) : tc;
                tile.setTextColor(oc);
                tile.setBackground(new Metro.Cut(oc, px(9), Math.max(1, px(1.5f))));
            } else {
                tile.setTextColor(art != null && tc != Metro.TILE_BG ? MetroIcons.on(tc) : FG);
                tile.setBackground(new Metro.Cut(tc, px(9), 0));
            }
            tile.setAlpha(hid ? 0.45f : 1f);
        }
        LinearLayout col = (LinearLayout) r.getChildAt(1);
        TextView name = (TextView) col.getChildAt(0), sub = (TextView) col.getChildAt(1);
        CharSequence nm = quickMatch(a.label.toLowerCase(Locale.getDefault()), top);
        if (android.os.SystemClock.uptimeMillis() < drawerDecUntil && (lastQ == null || lastQ.isEmpty())) Metro.decode(name, nm, drawerDecN++ * 25L);
        else { Metro.cancelDecode(name); name.setText(nm); }
        int tier = sp.getBoolean("lnRarity", true) && !hid ? rarity(a) : -1;
        name.setTextColor(top ? Metro.ACCENT : hid ? COMMENT : tier >= 3 ? RARITY[tier] : FG);
        r.setBackground(top ? new Metro.Brackets(dp) : tier >= 0 ? new Rarity(RARITY[tier], tier, dp) : null);   // the top match sits in accent brackets
        android.text.SpannableStringBuilder sb = new android.text.SpannableStringBuilder();
        int hc = DrawerTapeView.heatCol(a, System.currentTimeMillis());
        if (hc != 0) addPart(sb, "\u25cf " + (hc == HomeData.CYAN ? "active" : "today"), hc);
        if (tier >= 3) addPart(sb, RARITY_NAME[tier], RARITY[tier]);
        String b = badgeText(a);
        if (b != null) addPart(sb, b + " new", Metro.ACCENT);
        if (!a.work && Link.mediaActive() && a.cn.getPackageName().equals(Link.mPkg))
            addPart(sb, (Link.mState == 3 ? "\u25b6 " : "\u2016 ") + Link.mTitle, Metro.PURPLE);
        if (a.work) addPart(sb, "work", Metro.PURPLE);
        String pw = a.work ? null : AppPower.line(a.cn.getPackageName());
        if (pw != null) addPart(sb, pw, Metro.ORANGE);                // a heavy user of the battery
        if (gated(a)) addPart(sb, "paused", COMMENT);
        if (hid) addPart(sb, "hidden", COMMENT);
        sub.setText(sb);
        sub.setVisibility(sb.length() == 0 ? View.GONE : View.VISIBLE);
        if (b == null) { sub.setOnClickListener(null); sub.setClickable(false); }
        else sub.setOnClickListener(new View.OnClickListener() { public void onClick(View x) { x.performHapticFeedback(1); news(a); } });   // "n new": what is new in this app
        r.setContentDescription(a.label + (b == null ? "" : ", " + b + " unread"));
        return r;
    }

    long drawerDecUntil; int drawerDecN;

    // ---- the drawer's thumb parts: apps for now (a 4 x 2 grid) and the A-Z scrubber
    String letter;                                                // the scrubber's letter, or null for everything
    LinearLayout nowBox;
    Scrub scrub;
    final java.util.HashSet<String> letters = new java.util.HashSet<String>();

    static String firstLetter(App a) {
        String L = a.sortKey.isEmpty() ? "#" : a.sortKey.substring(0, 1);
        return Character.isLetter(L.charAt(0)) ? L : "#";
    }

    /** "MORNING · HOME": the moment the grid is for */
    String momentName() {
        int hr = java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY);
        String t = hr < 5 ? "NIGHT" : hr < 11 ? "MORNING" : hr < 17 ? "DAY" : hr < 22 ? "EVENING" : "NIGHT";
        android.location.Location fx = Places.fix;
        String at = fx == null ? null : Places.at(this, fx);
        Habits.Place pl = at == null && fx != null ? Habits.at(this, fx) : null;
        String where = at != null ? at : Situ.atHome() ? "home" : pl != null && pl.name != null ? pl.name : null;
        int md = Habits.mode();
        return t + (where != null ? " \u00b7 " + where.toUpperCase(Locale.getDefault()) : "") + (md != Habits.M_STILL ? " \u00b7 " + Habits.M_NAME[md] : "");
    }

    ArrayList<App> nowList;

    void fillNow(ArrayList<App> L) {
        if (nowBox == null) return;
        nowList = L;
        if (sp.getBoolean("lnTape", true)) { nowBox.removeAllViews(); nowBox.setVisibility(View.GONE); return; }
        nowBox.removeAllViews();
        nowBox.setVisibility(L.isEmpty() ? View.GONE : View.VISIBLE);
        if (L.isEmpty()) return;
        TextView hd = tv("NOW // " + momentName(), 10, Metro.ACCENT);
        hd.setLetterSpacing(0.12f);
        hd.setPadding(0, 0, 0, px(6));
        nowBox.addView(hd);
        L = Learn.thumbOrder(this, L, sp.getBoolean("msDrawerIcons", false) ? 5 : 4);   // the best guesses nearest the thumb
        if (sp.getBoolean("msDrawerIcons", false)) {             // icons-only list: the same icons and frames as the rows below, 2 x 5
            for (int r0 = 0; r0 < L.size() && r0 < 10; r0 += 5) {
                App[] cells = L.subList(r0, Math.min(L.size(), r0 + 5)).toArray(new App[0]);
                int keep = cols; cols = 5;
                nowBox.addView(gridRow(cells, null, false));
                cols = keep;
            }
            return;
        }
        LinearLayout row = null;
        for (int i = 0; i < 8; i++) {
            if (i % 4 == 0) { row = new LinearLayout(this); nowBox.addView(row, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)); }
            if (i >= L.size()) { row.addView(new View(this), new LinearLayout.LayoutParams(0, px(1), 1f)); continue; }
            final App a = L.get(i);
            LinearLayout cell = new LinearLayout(this);
            cell.setOrientation(LinearLayout.VERTICAL);
            cell.setGravity(Gravity.CENTER_HORIZONTAL);
            cell.setPadding(0, px(4), 0, px(8));
            TextView tile = monoBold(Metro.sym(a.label), 16, 0xFF000000);
            tile.setGravity(Gravity.CENTER);
            MetroIcons.Art art = metroArt(a);
            int tc = art != null ? Palette.tile(this, art.colour) : Metro.TILE_BG;
            if (Metro.outline(this)) { int oc = tc == Metro.TILE_BG ? Metro.colourFor(a.cn.getPackageName()) : MetroIcons.lum(tc) < 0.22f ? Metro.blend(tc, FG, 0.5f) : tc;   /* grey icons: a quiet palette colour, not white */ tile.setTextColor(oc); tile.setBackground(new Metro.Cut(oc, px(10), Math.max(1, px(1.5f)))); }
            else { tile.setTextColor(art != null && tc != Metro.TILE_BG ? MetroIcons.on(tc) : FG); tile.setBackground(new Metro.Cut(tc, px(10), 0)); }
            int ts = sp.getBoolean("msCompact", true) ? 44 : 54;
            cell.addView(tile, new LinearLayout.LayoutParams(px(ts), px(ts)));
            TextView nm = tv(a.label, 10, FG);
            nm.setSingleLine(true); Metro.shrinkable(nm); nm.setEllipsize(TextUtils.TruncateAt.END);
            nm.setGravity(Gravity.CENTER);
            nm.setPadding(px(2), px(4), px(2), 0);
            cell.addView(nm, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            cell.setContentDescription(a.label);
            cell.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { MetroFx.both(v, MetroFx.TICK); launch(a); } });
            cell.setOnLongClickListener(new View.OnLongClickListener() { public boolean onLongClick(View v) { v.performHapticFeedback(0); hold(a); return true; } });
            row.addView(cell, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        }
    }

    /** the A-Z strip on the drawer's right edge. Touch and slide: the list filters to the letter under the thumb (a tick
     *  on each change, the letter big beside the thumb). Slide left off the strip onto an app and lift: it opens. Lift on
     *  the strip: the letter stays (back or the star clears it). */
    final class Scrub extends View {
        final String[] AZ = {"★", "A", "B", "C", "D", "E", "F", "G", "H", "I", "J", "K", "L", "M", "N", "O", "P", "Q", "R", "S", "T", "U", "V", "W", "X", "Y", "Z", "#"};
        String[] L = AZ, show = AZ;                                // keys (letters, or "\u00a7" + group) and what the strip shows

        /** A-Z, or by group the groups in your order that have apps and aren't hidden, each by a short name */
        void keys() {
            if (sp.getInt("lnOrder", 0) != 1) { L = AZ; show = AZ; return; }
            ArrayList<String> k = new ArrayList<String>(), sh = new ArrayList<String>();
            k.add("★"); sh.add("★");
            for (int g : AppGroups.order(HudLauncher.this)) if (letters.contains("\u00a7" + g) && !AppGroups.hidden(HudLauncher.this, g)) { k.add("\u00a7" + g); sh.add(AppGroups.SHORT[g]); }
            L = k.toArray(new String[0]); show = sh.toArray(new String[0]);
        }
        final Paint q = new Paint(Paint.ANTI_ALIAS_FLAG);
        int cur = -1, hot = -1; boolean touching, picking;
        View lit;
        Scrub(Context c) { super(c); setContentDescription("Letters: slide to filter the apps"); }

        int at(float y) { return Math.max(0, Math.min(L.length - 1, (int) (y / Math.max(1, getHeight()) * L.length))); }

        @Override protected void onDraw(Canvas c) {
            if (!touching) keys();
            float step = getHeight() / (float) L.length;
            q.setStyle(Paint.Style.FILL);
            q.setTypeface(MetroShade.mono(getContext())); q.setTextAlign(Paint.Align.CENTER); q.setTextSize(11 * dp);
            String sel = letter == null ? "★" : letter;
            for (int i = 0; i < L.length; i++) {
                boolean has = i == 0 || letters.contains(L[i]), on = L[i].equals(sel);
                q.setColor(on ? Metro.ACCENT : has ? FG : LINE);
                q.setTextSize((show[i].length() > 1 ? 9 : 11) * dp);
                c.drawText(show[i], getWidth() / 2f, step * i + step / 2 + 4 * dp, q);
            }
            if (touching && cur >= 0 && !picking) {                 // the letter big beside the thumb
                String big = L[cur].startsWith("\u00a7") ? AppGroups.NAMES[AppGroups.groupOf(L[cur] + "\t")] : L[cur];
                q.setTypeface(MetroShade.semi); q.setTextSize((big.length() > 2 ? 20 : 34) * dp);
                float cy = step * cur + step / 2, bw = Math.max(56 * dp, q.measureText(big) + 24 * dp), bx = -bw - 14 * dp;
                q.setColor(0xF2000000);
                android.graphics.Path p = new android.graphics.Path();
                p.moveTo(bx, cy - bw / 2); p.lineTo(bx + bw - 12 * dp, cy - bw / 2); p.lineTo(bx + bw, cy - bw / 2 + 12 * dp); p.lineTo(bx + bw, cy + bw / 2); p.lineTo(bx, cy + bw / 2); p.close();
                c.drawPath(p, q);
                q.setStyle(Paint.Style.STROKE); q.setStrokeWidth(Math.max(1, dp)); q.setColor(Metro.ACCENT); c.drawPath(p, q);
                q.setStyle(Paint.Style.FILL); q.setTypeface(MetroShade.semi); q.setTextSize((big.length() > 2 ? 20 : 34) * dp); q.setColor(Metro.TEXT);
                c.drawText(big, bx + bw / 2, cy + (big.length() > 2 ? 7 : 12) * dp, q);
            }
        }

        void pick(int i) {
            if (i == cur) return;
            cur = i;
            String want = i == 0 ? null : L[i];
            if (want != null && !letters.contains(want)) { invalidate(); return; }   // an empty letter: nothing to show
            letter = want;
            filter();
            performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK);
            invalidate();
        }

        View under(float rx, float ry) {
            int[] o = new int[2]; list.getLocationOnScreen(o);
            int pos = list.pointToPosition((int) (rx - o[0]), (int) (ry - o[1]));
            if (pos < 0 || pos >= rows.size() || !(rows.get(pos) instanceof App)) { hot = -1; return null; }
            hot = pos;
            return list.getChildAt(pos - list.getFirstVisiblePosition());
        }

        void light(View v) { if (lit != null && lit != v) lit.setPressed(false); lit = v; if (v != null) v.setPressed(true); }

        @Override public boolean onTouchEvent(MotionEvent e) {
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    hideKeyboard(); search.clearFocus();
                    getParent().requestDisallowInterceptTouchEvent(true);
                    touching = true; picking = false; cur = -1;
                    pick(at(e.getY()));
                    return true;
                case MotionEvent.ACTION_MOVE:
                    if (e.getX() < -20 * dp) {                       // off the strip, over the list: the app under the thumb
                        if (!picking) { picking = true; invalidate(); }
                        View v = under(e.getRawX(), e.getRawY());
                        if (v != lit && v != null) performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK);
                        light(v);
                    } else {
                        if (picking) { picking = false; light(null); }
                        pick(at(e.getY()));
                    }
                    return true;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    boolean go = e.getActionMasked() == MotionEvent.ACTION_UP && picking && hot >= 0 && hot < rows.size() && rows.get(hot) instanceof App;
                    light(null);
                    touching = false; picking = false;
                    invalidate();
                    if (go) launch((App) rows.get(hot));
                    hot = -1;
                    return true;
            }
            return super.onTouchEvent(e);
        }
    }


    // ---- inventory: each app gets an item rarity from how much it is used (frecency rank among the apps in use)
    static final int[] RARITY = {0xFF737AA2, 0xFF9ECE6A, 0xFF7AA2F7, 0xFFBB9AF7, 0xFFFF9E64};
    static final String[] RARITY_NAME = {"common", "uncommon", "rare", "epic", "legendary"};
    final java.util.HashMap<String, Integer> rarityOf = new java.util.HashMap<String, Integer>();
    long rarityAt;

    /** 0 common (unused) .. 4 legendary: top 3 apps (at most 5 % of those in use), epic top 15 %, rare top 40 %, the rest uncommon */
    int rarity(App a) {
        long now = System.currentTimeMillis();
        if (now - rarityAt > 60000 || rarityOf.isEmpty()) {
            rarityAt = now;
            rarityOf.clear();
            final long t = now;
            ArrayList<App> used = new ArrayList<App>();
            for (App x : apps) if (x.now(t) > 0.05f) used.add(x);
            java.util.Collections.sort(used, new java.util.Comparator<App>() {
                public int compare(App x, App y) { return Float.compare(y.now(t), x.now(t)); }
            });
            int n = used.size(), leg = Math.max(1, Math.min(3, Math.round(n * 0.05f)));
            for (int i = 0; i < n; i++)
                rarityOf.put(used.get(i).key, i < leg ? 4 : i < Math.round(n * 0.15f) ? 3 : i < Math.round(n * 0.40f) ? 2 : 1);
        }
        Integer v = rarityOf.get(a.key);
        return v == null ? 0 : v;
    }

    /** row background for a rarity: a glow from the left that fades out, and an edge strip at the right end (common: a dim strip only) */
    static final class Rarity extends android.graphics.drawable.Drawable {
        final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        final int col, tier; final float dp;
        Rarity(int col, int tier, float dp) { this.col = col; this.tier = tier; this.dp = dp; }
        @Override public void draw(Canvas c) {
            android.graphics.Rect b = getBounds();
            float top = b.top + 6 * dp, bot = b.bottom - 6 * dp;
            if (tier > 0) {
                int a = tier == 4 ? 0x30 : tier == 3 ? 0x24 : 0x16;
                p.setShader(new android.graphics.LinearGradient(b.left, 0, b.left + b.width() * 0.6f, 0, (a << 24) | (col & 0xFFFFFF), col & 0xFFFFFF, android.graphics.Shader.TileMode.CLAMP));
                c.drawRect(b.left, top, b.left + b.width() * 0.6f, bot, p);
                p.setShader(null);
            }
            p.setColor(tier == 0 ? (0x66 << 24) | (col & 0xFFFFFF) : col);
            c.drawRect(b.right - 3 * dp, top, b.right, bot, p);           // the edge strip, at the row's right end
        }
        @Override public void setAlpha(int a) { p.setAlpha(a); }
        @Override public void setColorFilter(android.graphics.ColorFilter f) { p.setColorFilter(f); }
        @Override public int getOpacity() { return android.graphics.PixelFormat.TRANSLUCENT; }
    }

    /** quick-access filter: the query's letters in the accent, bold and underlined (substring first, else in order) */
    CharSequence quickMatch(String lab, boolean top) {
        String q = lastQ, nl = norm(lab);
        if (q == null || q.isEmpty() || nl.length() != lab.length()) return lab;
        boolean[] hit = new boolean[lab.length()];
        int at = nl.indexOf(q);
        if (at >= 0) for (int i = at; i < at + q.length(); i++) hit[i] = true;
        else { int k = 0; for (int i = 0; i < nl.length() && k < q.length(); i++) if (nl.charAt(i) == q.charAt(k)) { hit[i] = true; k++; } if (k < q.length()) return lab; }
        android.text.SpannableStringBuilder b = new android.text.SpannableStringBuilder(lab);
        for (int i = 0; i < hit.length; i++) if (hit[i]) {
            b.setSpan(new android.text.style.ForegroundColorSpan(Metro.ACCENT), i, i + 1, 0);
            b.setSpan(new android.text.style.UnderlineSpan(), i, i + 1, 0);
            b.setSpan(new android.text.style.StyleSpan(Typeface.BOLD), i, i + 1, 0);
        }
        return b;
    }

    static void addPart(android.text.SpannableStringBuilder sb, String s, int col) {
        if (sb.length() > 0) sb.append("  \u00b7  ");
        int st = sb.length();
        sb.append(s);
        sb.setSpan(new android.text.style.ForegroundColorSpan(col), st, sb.length(), 0);
    }

    // ---- letter jump grid: \u2605 # a-z \u2318, 4 columns; letters with apps filled in accent with a count, empty ones dimmed
    FrameLayout jump;
    LinearLayout jumpGrid;
    TextView jumpInfo;
    final java.util.HashMap<String, Integer> jumpPos = new java.util.HashMap<String, Integer>();

    void buildJump() {
        jump = new FrameLayout(this);
        jump.setBackgroundColor(0xEB000000);
        jump.setVisibility(View.GONE);
        View.OnClickListener close = new View.OnClickListener() { public void onClick(View v) { closeJump(); } };
        jump.setOnClickListener(close);
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        Metro.insetPadding(col, px(16), px(18), px(16), px(18));
        col.setOnClickListener(close);
        LinearLayout head = new LinearLayout(this);
        head.setGravity(Gravity.BOTTOM);
        head.addView(ctv("jump to", 28, FG, MetroShade.light), new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        jumpInfo = tv("", 11, COMMENT);
        head.addView(jumpInfo);
        LinearLayout.LayoutParams hl = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        hl.bottomMargin = px(14);
        col.addView(head, hl);
        android.widget.ScrollView sv = new android.widget.ScrollView(this);
        sv.setVerticalScrollBarEnabled(false);
        sv.setOverScrollMode(View.OVER_SCROLL_NEVER);
        jumpGrid = new LinearLayout(this);
        jumpGrid.setOrientation(LinearLayout.VERTICAL);
        sv.addView(jumpGrid);
        col.addView(sv, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        TextView foot = tv("\u2605 = frequent \u00b7 back or tap outside closes", 10, COMMENT);
        foot.setPadding(0, px(10), 0, 0);
        col.addView(foot);
        jump.addView(col, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        root.addView(jump, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
    }

    void fillJump() {
        java.util.HashMap<String, Integer> counts = new java.util.HashMap<String, Integer>();
        jumpPos.clear();
        String cur = null;
        for (int i = 0; i < rows.size(); i++) {
            Object o = rows.get(i);
            if (o instanceof String && Metro.isSection((String) o)) {
                cur = Metro.jumpKey((String) o);
                if (!jumpPos.containsKey(cur)) jumpPos.put(cur, i);
            } else if (o instanceof App && cur != null) {
                Integer c = counts.get(cur);
                counts.put(cur, c == null ? 1 : c + 1);
            }
        }
        int letters = 0;
        for (String k : counts.keySet()) if (!"\u2605".equals(k)) letters++;
        jumpInfo.setText(lastVisible + " apps \u00b7 " + letters + " letters");
        jumpGrid.removeAllViews();
        int n = Metro.JUMP.length;
        for (int r0 = 0; r0 < n; r0 += 4) {
            LinearLayout row = new LinearLayout(this);
            for (int c = 0; c < 4; c++) {
                int k = r0 + c;
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, px(82), 1f);
                if (c < 3) lp.rightMargin = px(8);
                if (k >= n) { row.addView(new View(this), lp); continue; }
                final String key = Metro.JUMP[k];
                Integer cnt = counts.get(key);
                int num = cnt == null ? 0 : cnt;
                boolean on = num > 0, special = "\u2605".equals(key) || "\u2318".equals(key);
                boolean ol = Metro.outline(this);
                int bg = !on ? Metro.EMPTY_BG : special || ol ? Metro.TILE_BG : Metro.ACCENT;
                int fg = !on ? LINE : special || ol ? Metro.ACCENT : 0xFF000000;
                int bd = !on ? Metro.RULE : Metro.ACCENT;
                FrameLayout cell = new FrameLayout(this);
                cell.setBackground(new Metro.Hex(bg, bd, Math.max(1, px(1)), 0.3f));   // hex chips
                TextView ch = ctv(key, 44, fg, MetroShade.condM);
                ch.setGravity(Gravity.CENTER);
                cell.addView(ch, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER));
                if (on) {
                    TextView nt = monoBold(String.valueOf(num), 10, fg);
                    FrameLayout.LayoutParams nl = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP | Gravity.CENTER_HORIZONTAL);
                    nl.topMargin = px(5);
                    cell.addView(nt, nl);
                    cell.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { jumpTo(key); } });
                    cell.setContentDescription(key + ", " + num + " apps");
                } else {
                    cell.setClickable(true);                      // an empty letter swallows the tap instead of closing the grid
                    cell.setContentDescription(key + ", no apps");
                }
                cell.setAlpha(0f); cell.setScaleX(0.85f); cell.setScaleY(0.85f);       // cells pop in, left to right, top to bottom
                cell.animate().alpha(1f).scaleX(1f).scaleY(1f).setStartDelay(k * 12L).setDuration(160).start();
                row.addView(cell, lp);
            }
            LinearLayout.LayoutParams rl = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            rl.bottomMargin = px(8);
            jumpGrid.addView(row, rl);
        }
    }

    void openJump() {
        hideKeyboard();
        if (jump == null) buildJump();
        fillJump();
        jump.setAlpha(0f); jump.setScaleX(1.04f); jump.setScaleY(1.04f);
        jump.setVisibility(View.VISIBLE);
        jump.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(140).start();
    }

    void closeJump() {
        jump.animate().alpha(0f).setDuration(100).withEndAction(new Runnable() { public void run() { jump.setVisibility(View.GONE); } }).start();
    }

    /** by group: a tap on a group's header lists the groups with their counts; a pick scrolls to it */
    void groupJump() {
        final ArrayList<String> names = new ArrayList<String>(); final ArrayList<Integer> pos = new ArrayList<Integer>();
        for (int i = 0; i < rows.size(); i++) {
            Object o = rows.get(i);
            if (!(o instanceof String) || !((String) o).startsWith("\u00a7")) continue;
            int n = 0;
            for (int j = i + 1; j < rows.size() && rows.get(j) instanceof App; j++) n++;
            names.add(AppGroups.title((String) o) + " \u00b7 " + n); pos.add(i);
        }
        glass().list("groups", names.toArray(new String[0]), -1, new Glass.Pick() { public void on(int w) { list.setSelectionFromTop(pos.get(w), 0); } }).show();
    }

    /** hold a group's header: move it up or down among the groups shown, hide or show it, or go back to the usual order */
    void groupMenu(final int g) {
        if (g < 0) return;
        final ArrayList<Integer> shown = new ArrayList<Integer>();
        for (Object o : rows) if (o instanceof String && ((String) o).startsWith("\u00a7")) shown.add(AppGroups.groupOf((String) o));
        final boolean hid = AppGroups.hidden(this, g);
        final ArrayList<String> items = new ArrayList<String>(); final ArrayList<Runnable> acts = new ArrayList<Runnable>();
        int at = shown.indexOf(g);
        if (at > 0) { items.add("Move up"); acts.add(new Runnable() { public void run() { AppGroups.move(HudLauncher.this, g, -1, shown); filter(); } }); }
        if (at >= 0 && at < shown.size() - 1) { items.add("Move down"); acts.add(new Runnable() { public void run() { AppGroups.move(HudLauncher.this, g, 1, shown); filter(); } }); }
        items.add(hid ? "Show this group" : "Hide this group"); acts.add(new Runnable() { public void run() { AppGroups.setHidden(HudLauncher.this, g, !hid); filter(); } });
        if (!sp.getString("lgOrder", "").isEmpty()) { items.add("Usual order"); acts.add(new Runnable() { public void run() { sp.edit().remove("lgOrder").apply(); filter(); } }); }
        if (!sp.getString("lgHidden", "").isEmpty()) { items.add("Show all groups"); acts.add(new Runnable() { public void run() { sp.edit().remove("lgHidden").apply(); filter(); } }); }
        glass().list(AppGroups.NAMES[g], items.toArray(new String[0]), -1, new Glass.Pick() { public void on(int w) { acts.get(w).run(); } }).show();
    }

    /** hold an app › Move to group…: your choice wins over the guess (pref lg_<package>; "guess again" clears it) */
    void groupPick(final App a) {
        final String pk = a.cn.getPackageName();
        final String gk = pk.startsWith("com.tokyonight.") ? "lg_" + a.cn.flattenToShortString() : "lg_" + pk;
        final int own = sp.getInt(gk, -1);
        String[] L = new String[AppGroups.NAMES.length + 1];
        for (int g = 0; g < AppGroups.NAMES.length; g++) L[g] = AppGroups.NAMES[g];
        L[AppGroups.NAMES.length] = "guess again";
        glass().list("move " + a.label.toLowerCase(Locale.getDefault()) + " to", L, own >= 0 ? own : AppGroups.of(this, a), new Glass.Pick() { public void on(int w) {
            if (w >= AppGroups.NAMES.length) sp.edit().remove(gk).apply(); else sp.edit().putInt(gk, w).apply();
            filter();
        } }).show();
    }

    void jumpTo(String key) {
        Integer p = jumpPos.get(key);
        if (p != null) list.setSelectionFromTop(p, 0);
        closeJump();
    }

    // ---- Metro start screen: live tiles over the HUD (Metro look only); the HUD shows through on request ("peek")
    MetroStart start;

    /** for the slow-frame log: the app list, else start's view */
    public String jankName() {
        if (drawer != null && drawer.getVisibility() == View.VISIBLE) return "app list";
        MetroStart s = start;
        if (s == null) return "launcher";
        return "start: " + HomeViews.NAMES[HomeViews.of(this)].toLowerCase(Locale.ROOT);
    }
    boolean hudPeek;

    /** shows or hides the start screen for the current look; called on create and on every resume */
    void applyLook() {
        Metro.loadAccent(sp);
        {
            if (start != null && start.clean != HomeClean.on(this)) { start.sensors(false); root.removeView(start.view); start = null; }   // the other home was chosen in Settings
            if (start == null) {
                start = new MetroStart(this);
                root.addView(start.view, 1, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            }
            if (drawer.getVisibility() != View.VISIBLE) { start.view.setTranslationX(0); start.view.setTranslationY(0); start.view.setAlpha(1f); drawerUp = false; }   // after a launch from the drawer
            start.view.setVisibility(hudPeek ? View.GONE : View.VISIBLE);
            start.refresh();
            start.sensors(resumed && !hudPeek && drawer.getVisibility() != View.VISIBLE);
            sendCovered();
            if (!hudPeek && wView != null) wView.setVisibility(View.GONE);
        }
    }

    /** Metro look: hide the start screen so the HUD (and its gestures) is reachable; home or back brings it back */
    void peekHud(boolean on) {
        if (start == null) return;
        hudPeek = on;
        sendCovered();
        start.sensors(!on);
        final View v = start.view;
        if (on) {
            v.animate().alpha(0f).setDuration(140).withEndAction(new Runnable() { public void run() { v.setVisibility(View.GONE); v.setAlpha(1f); placeWidget(lastRect); } }).start();
        } else {
            v.setAlpha(0f); v.setVisibility(View.VISIBLE);
            v.animate().alpha(1f).setDuration(140).start();
            start.refresh();
            if (wView != null) wView.setVisibility(View.GONE);
        }
    }

    /** tells the wallpaper whether the opaque start screen hides it (it then stops redrawing the HUD) */
    void sendCovered() { command("tnhud.covered", 0, 0, start != null && !hudPeek ? 1 : 0); }

    // ---- Metro app colour (from the app icon), worked out once per app on the icon thread
    final HashMap<String, MetroIcons.Art> metroArts = new HashMap<String, MetroIcons.Art>();
    final java.util.HashSet<String> metroPending = new java.util.HashSet<String>();

    MetroIcons.Art metroArt(final App a) {
        synchronized (metroArts) { MetroIcons.Art x = metroArts.get(a.key); if (x != null) return x; }
        if (a.info == null || !metroPending.add(a.key)) return null;
        final LauncherActivityInfo info = a.info;
        final int dpi = getResources().getDisplayMetrics().densityDpi, size = px(88);
        iconExec.execute(new Runnable() { public void run() {
            MetroIcons.Art x = null;
            try { x = new MetroIcons.Art(); x.colour = MetroIcons.colour(HudLauncher.this, a.cn.getPackageName()); } catch (Throwable ignored) { }
            final MetroIcons.Art fx = x;
            h.post(new Runnable() { public void run() {
                metroPending.remove(a.key);
                if (fx == null) return;
                synchronized (metroArts) { metroArts.put(a.key, fx); }
                if (drawer.getVisibility() == View.VISIBLE) refreshSoon();
            } });
        } });
        return null;
    }

    static float smooth(float v) { v = Math.max(0, Math.min(1, v)); return v * v * (3 - 2 * v); }
}
