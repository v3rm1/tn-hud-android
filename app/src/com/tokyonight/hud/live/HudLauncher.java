package com.tokyonight.hud.live;

import android.app.Activity;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.LauncherActivityInfo;
import android.content.pm.LauncherApps;
import android.graphics.Color;
import android.graphics.Rect;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.UserHandle;
import android.os.UserManager;
import android.util.TypedValue;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.text.Collator;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/**
 * TN-HUD as the home app: the home itself (MetroStart), the apps and how they open, the panel over it, and what the gestures do
 * (Gestures; the touches themselves are read by the home). The lock screen is the wallpaper's (HudWallpaper); both run in one process
 * and share HudSampler's data.
 */
public class HudLauncher extends Activity implements Jank.Named, App.FullBleed {
    static final int FG = 0xFFC0CAF5, COMMENT = 0xFF737AA2, BLUE = 0xFF7AA2F7, CYAN = 0xFF7DCFFF, LINE = 0xFF3B4261, BG = 0xF5000000,
            ACCENT = 0xFFBB9AF7, GREEN = 0xFF9ECE6A, YELLOW = 0xFFE0AF68, RED = 0xFFF7768E, INK = 0xFF000000, TEXT2 = 0xFFA9B1D6;

    SharedPreferences sp;
    LauncherApps la;
    Typeface mono;
    float dp;
    final Handler h = new Handler(Looper.getMainLooper());

    FrameLayout root;

    static final class App {
        // pin: another app's shortcut put on the home (Pins); cn and info are then that app's
        String label, sortKey, key;
        ComponentName cn;
        UserHandle user;
        boolean work;
        int launches;
        LauncherActivityInfo info;
        android.content.pm.ShortcutInfo pin;
        float score; long last;                                   // frecency: launches decayed with a 14-day time constant
        float now(long t) { return last == 0 ? 0 : score * (float) Math.exp(-(t - last) / (14 * 86400000.0)); }
    }
    final ArrayList<App> apps = new ArrayList<App>();
    boolean resumed;

    // ------------------------------------------------------------------ lifecycle
    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        Jobs.created(this);
        Jank.install(getApplication());                          // slow frames by screen, for Diagnostics
        sp = Prefs.of(this);
        la = (LauncherApps) getSystemService(Context.LAUNCHER_APPS_SERVICE);
        dp = getResources().getDisplayMetrics().density;
        mono = MetroShade.mono(this);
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
        setContentView(root);
        la.registerCallback(appsChanged, h);
        loadApps();
        handleOpen(getIntent());
        applyLook();
    }

    final Link.Listener linkL = new Link.Listener() { public void onLink() {
        if (panelOpen()) shade.fill();
        if (start != null && start.view.getVisibility() == View.VISIBLE) start.refresh();
        if (start != null) start.shards();                         // new notification: a data shard on start
    } };

    @Override protected void onStart() {
        super.onStart();
        Link.listen(linkL, true);
        if (Link.installed(this)) Link.send(this, "refresh", null, 0);
    }

    /** memory back to Android when home leaves the screen: the map's still layer (a full-screen image, redrawn from the map on the next frame) */
    @Override public void onTrimMemory(int level) {
        super.onTrimMemory(level);
        if (level >= TRIM_MEMORY_UI_HIDDEN) {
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
        shade.metro.opened();
        shade.fill();
        shadeBox.slideIn();
        ShadeService.panelShown(true);                              // the HUD status bar steps aside for the panel's own clock
        windowBlur(true);
    }

    void closePanel() {
        if (!panelOpen()) return;
        ShadeService.panelShown(false);
        final View box = shadeBox.box;
        shade.hideKeyboard(shade.view);
        shadeBox.slideOut(new Runnable() {
            public void run() { box.setVisibility(View.GONE); }
        });
        windowBlur(false);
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
        resumed = true; Carry.home = true; Carry.sync(); Pause.moved(); HomeSeen.since = android.os.SystemClock.uptimeMillis();
        back = launchedAt > 0 && System.currentTimeMillis() - launchedAt < 30 * 60000L;
        launchedAt = 0;
        Forecast.tick(this, true);
        Look.tick(this);
        Look.watch(this, true);
        Unfold.back(this);                                         // a page that grew out of a row folds back into it
        Rue.back(this);                                            // or taken back at once after a suggestion
        Flow.back(this);                                           // left an app within 2.5 s: opened by mistake
        applyLook();
        if (start != null && start.view.getVisibility() == View.VISIBLE) Boot.maybe(this, root);   // the first unlock of the day: the morning boot
        if (start != null) start.view.post(new Runnable() { public void run() { if (start != null) start.bootFx(); } });   // the home boots in
    }

    boolean back; private long launchedAt;                          // home again from an app opened here: the next step may be named (NextWord)
    App holdApp;

    /** every tap's side is counted (reach); a held app in the list opens its menu once the finger lifts */
    @Override public boolean dispatchTouchEvent(MotionEvent e) {
        // tempo; a finger landing, heard
        if (e.getActionMasked() == MotionEvent.ACTION_DOWN) {
            Metro.touchX = e.getRawX();
            Metro.touchY = e.getRawY();
            Flow.touch(e.getEventTime());
            MetroFx.cue(this, MetroFx.TOUCH);
        }
        Senses.touching = e.getActionMasked() == MotionEvent.ACTION_DOWN || e.getActionMasked() == MotionEvent.ACTION_MOVE;   // the hand's steadiness is measured while touching
        if (e.getActionMasked() == MotionEvent.ACTION_DOWN) Senses.touch(this, true);
        else if (e.getActionMasked() == MotionEvent.ACTION_UP || e.getActionMasked() == MotionEvent.ACTION_CANCEL) Senses.touch(this, false);
        int w = getResources().getDisplayMetrics().widthPixels;
        if (e.getActionMasked() == MotionEvent.ACTION_UP && w > 0) { Learn.tap(this, e.getRawX() / w); if (Math.hypot(e.getRawX() - Metro.touchX, e.getRawY() - Metro.touchY) < 8 * dp) Hold.tap(this, e.getEventTime() - e.getDownTime()); }
        if (holdApp != null && (e.getActionMasked() == MotionEvent.ACTION_UP || e.getActionMasked() == MotionEvent.ACTION_CANCEL)) {
            final App a = holdApp; holdApp = null;
            MotionEvent c = MotionEvent.obtain(e); c.setAction(MotionEvent.ACTION_CANCEL); super.dispatchTouchEvent(c); c.recycle();
            appMenu(a);
            return true;
        }
        return super.dispatchTouchEvent(e);
    }

    @Override protected void onPause() {
        resumed = false; Carry.home = false; Carry.sync(); Pause.moved();
        try { HomeSeen.mark(this); } catch (Throwable ignored) { }   // what the home shows now is what you have seen
        Look.watch(this, false);
        if (start != null) { start.sensors(false); if (start.nextWord != null) start.nextWord.clear(); }
        super.onPause();
    }

    /** coming home from an app: stateHidden only applies to forward navigation, so the app's keyboard would stay up */
    @Override public void onWindowFocusChanged(boolean focus) {
        super.onWindowFocusChanged(focus);
        if (focus) {
            InputMethodManager im = (InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);
            if (im != null) im.hideSoftInputFromWindow(getWindow().getDecorView().getWindowToken(), 0);
        }
    }

    @Override protected void onNewIntent(Intent i) {          // home pressed while we are in front
        super.onNewIntent(i);
        InputMethodManager imh = (InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);
        if (imh != null) imh.hideSoftInputFromWindow(getWindow().getDecorView().getWindowToken(), 0);
        if (handleOpen(i)) return;
        if (panelOpen()) closePanel();
        else if (start != null && HomeThread.of(start) != null && HomeThread.of(start).listing()) HomeThread.of(start).apps(false);
        else if (start != null && start.homeView instanceof HomeTimeline && ((HomeTimeline) start.homeView).about != null) ((HomeTimeline) start.homeView).about(null);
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
            if ("panel".equals(what)) openPanel();
            else if ("popup".equals(what)) new Rofi(HudLauncher.this, "").show();
        } }, 200);
        return true;
    }

    @Override public void onBackPressed() {
        if (panelOpen()) closePanel();
        else if (start != null && HomeThread.of(start) != null && HomeThread.of(start).listing()) HomeThread.of(start).apps(false);
        else if (start != null && start.homeView instanceof HomeTimeline && ((HomeTimeline) start.homeView).about != null) ((HomeTimeline) start.homeView).about(null);
        else if (Cyber.closeTop()) { }
        else if (start != null && start.sysOpen()) start.closeSys();
    }

    @Override protected void onDestroy() {
        try { la.unregisterCallback(appsChanged); } catch (Throwable ignored) { }
        super.onDestroy();
    }

    /** run the action mapped to a gesture */
    void run(String gesture) { runAction(Gestures.get(sp, gesture), Gestures.app(sp, gesture)); }

    void runAction(int a, String appKey) {
        if (a != Gestures.NONE) root.performHapticFeedback(1);
        switch (a) {
            case Gestures.DRAWER: showApps(); break;
            case Gestures.NOTIFICATIONS: statusBar(false); break;
            case Gestures.QUICK_SETTINGS: statusBar(true); break;
            case Gestures.TORCH: torch(); break;
            case Gestures.CAMERA:
                try { startActivity(new Intent(android.provider.MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); }
                catch (Exception ignored) { }
                break;
            case Gestures.NEXT_TAB: if (start != null) { start.setHomeView((HomeViews.of(this) + 1) % HomeViews.NAMES.length); Adapt.picked(this, HomeViews.of(this)); } break;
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
    }

    void statusBar(boolean qs) { Shade.statusBar(this, qs); }

    /** torch via CameraManager, state shared with the panel (Toggles) */
    void torch() { Toggles.torch(this); }

    Glass glass() { return new Glass(this, true, mono, true); }

    /** the apps by their letters, on the thread; without one (the terminal alone) the search bar */
    void showApps() { HomeThread th = start == null ? null : HomeThread.of(start); if (th != null) th.apps(true); else new Rofi(this, "").show(); }

    int px(float v) { return Math.round(v * dp); }

    TextView tv(String s, float sp_, int col) {
        TextView t = new TextView(this);
        t.setText(s); t.setTextColor(col); t.setTypeface(mono);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp_);
        return t;
    }

    // ------------------------------------------------------------------ apps
    final LauncherApps.Callback appsChanged = new LauncherApps.Callback() {
        public void onPackageRemoved(String p, UserHandle u) { loadApps(); }
        public void onPackageAdded(String p, UserHandle u) { loadApps(); }
        public void onPackageChanged(String p, UserHandle u) { loadApps(); }
        public void onPackagesAvailable(String[] p, UserHandle u, boolean r) { loadApps(); }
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
            long serial = um != null ? um.getSerialNumberForUser(u) : 0;
            for (App a : Pins.load(this, u, serial, !u.equals(me), L)) apps.add(counted(a));
            for (LauncherActivityInfo i : L) {
                if (i.getComponentName().getClassName().endsWith(".SwitcherAct") && getPackageName().equals(i.getComponentName().getPackageName())) continue;   // only for gesture tools
                if (Link.PKG.equals(i.getComponentName().getPackageName())) continue;   // TN-HUD Link: opened from TN-HUD settings › Permissions
                App a = new App();
                a.cn = i.getComponentName(); a.user = u; a.work = !u.equals(me); a.info = i;
                a.key = a.cn.flattenToShortString() + "#" + serial;
                a.label = String.valueOf(i.getLabel());
                apps.add(counted(a));
            }
        }
        final Collator col = Collator.getInstance();
        Collections.sort(apps, new Comparator<App>() { public int compare(App x, App y) { return col.compare(x.label, y.label); } });
        if (start != null) start.refresh();                       // the tray's names follow the apps
    }

    /** with the name you gave it and how often it was opened */
    private App counted(App a) {
        a.label = sp.getString("ln_" + a.key, a.label);
        a.sortKey = a.label.toUpperCase(Locale.ROOT);
        a.launches = sp.getInt("lc_" + a.key, 0);
        a.last = sp.getLong("lt_" + a.key, 0);
        a.score = sp.getFloat("lf_" + a.key, a.launches);
        if (a.last == 0 && a.launches > 0) a.last = System.currentTimeMillis();
        return a;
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

    void toast(String s) { Metro.toast(this, s); }

    static final int RC_TERMUX = 44;
    Rofi rofi;                                                   // open launcher pop-up, refreshed after a permission grant

    @Override public void onRequestPermissionsResult(int rc, String[] p, int[] r) {
        if (rc == RC_TERMUX) { if (rofi != null) rofi.refresh(); return; }
        super.onRequestPermissionsResult(rc, p, r);
    }

    boolean hidden(App a) { return sp.getBoolean("lh_" + a.key, false); }

    String typed;                                                 // what was typed in the search bar for the app it opens (Learn)
    App splitFrom;                                                // picking the second app of a split pair

    void launch(App a) { launch(a, null, null); }

    /** from v's rect r (an app-list row or a start tile): the app grows out of it (clip reveal). A split pick or a
     *  paused app goes its own way first */
    void launch(final App a, final View v, final Rect r) {
        final String round = Rut.round(this, a.cn.getPackageName());
        if (round == null) { launch1(a, v, r); return; }
        toast(round);                                                // the fourth, fifth time round: a second longer
        h.postDelayed(new Runnable() { public void run() { if (resumed) launch1(a, v, r); } }, 1200);
    }

    private void launch1(final App a, View v, Rect r) {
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
                if (b.work || b.pin != null) throw new IllegalStateException();
                startActivity(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER).setComponent(b.cn)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | 0x00001000 /* LAUNCH_ADJACENT */ | Intent.FLAG_ACTIVITY_MULTIPLE_TASK));
            } catch (Throwable t) { launch0(b, null, null); }
        } }, 700);
    }

    void splitPick(App a) {
        splitFrom = a;
        new Rofi(this, "").beside(a.label).show();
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
        big.setText(a.label.toUpperCase(Locale.getDefault()));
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
            sub.setText(Calm.say(capLine + (n == 0 ? "FIRST TIME TODAY" : "OPENED " + n + "\u00d7 TODAY") + " \u00b7 OPENS IN " + left[0]));
            left[0]--;
            h.postDelayed(this, 1000);
        } });
    }

    void launch0(App a, View v, Rect rr) {
        launchedAt = System.currentTimeMillis();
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
            if (a.pin != null) la.startShortcut(a.pin, r, opts);
            else if (!a.work && Priv.ready() && AppRules.get(this, a.cn.getPackageName()).has(AppRules.FLOAT)) FloatWin.open(this, a.cn, a.label);
            else la.startMainActivity(a.cn, a.user, r, opts);
            long now = System.currentTimeMillis();
            a.score = a.now(now) + 1; a.last = now; a.launches++;
            Morph.record(this, "a:" + a.key);                       // auto-arrange learns what you open, and when
            Learn.launched(this, a.key);
            Flow.opened("a:" + a.key, typed != null ? "search" : "start"); typed = null;
            sp.edit().putInt("lc_" + a.key, a.launches).putFloat("lf_" + a.key, a.score).putLong("lt_" + a.key, now).apply();
        } catch (Throwable t) {
            if (a.pin != null) { Incidents.fail(this, "a pinned shortcut", t); toast(a.label + " no longer opens"); }
            loadApps();
        }
    }

    static final int SC_FLAGS = LauncherApps.ShortcutQuery.FLAG_MATCH_DYNAMIC | LauncherApps.ShortcutQuery.FLAG_MATCH_PINNED | LauncherApps.ShortcutQuery.FLAG_MATCH_MANIFEST;

    /** every app's shortcuts for the pop-up search: {label, ShortcutInfo, app label} (default launcher only) */
    /** those of the apps given, a copy: this is read away from the main thread */
    List<Object[]> allShortcuts(List<App> apps) {
        List<Object[]> out = new ArrayList<Object[]>();
        try {
            if (!la.hasShortcutHostPermission()) return out;
            LauncherApps.ShortcutQuery query = new LauncherApps.ShortcutQuery().setQueryFlags(SC_FLAGS);
            List<android.content.pm.ShortcutInfo> L = la.getShortcuts(query, android.os.Process.myUserHandle());
            if (L == null) return out;
            java.util.HashMap<String, String> names = new java.util.HashMap<String, String>();
            for (App a : apps) if (!a.work && a.pin == null) names.put(a.cn.getPackageName(), a.label);
            for (android.content.pm.ShortcutInfo s : L) {
                if (!s.isEnabled() || s.isPinned()) continue;      // a pinned one is among the apps already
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
        } catch (Throwable ignored) { }
    }

    /** the app sheet (hold an app): a Night City card from the bottom: the app's square, name and stats, its own
     *  shortcuts as rows, then the actions as chips */
    void appMenu(final App a) {
        if (a.pin != null) { Pins.menu(this, a); return; }
        // the same pop-up as a tile's menu on start (Glass): the app's shortcuts first, then what can be done with it
        final boolean hid = hidden(a);
        final List<Object[]> sc = a.work ? new ArrayList<Object[]>() : shortcuts(a);
        final ArrayList<String> items = new ArrayList<String>();
        final ArrayList<Runnable> acts = new ArrayList<Runnable>();
        for (final Object[] s0 : sc) { items.add(String.valueOf(s0[0])); acts.add(new Runnable() { public void run() { startShortcut(s0[1]); } }); }
        items.add("Open"); acts.add(new Runnable() { public void run() { launch(a); } });
        if (!a.work) { items.add("Open floating"); acts.add(new Runnable() { public void run() { FloatWin.open(HudLauncher.this, a.cn, a.label); } }); }
        if (!a.work) { items.add("Split screen with\u2026"); acts.add(new Runnable() { public void run() { splitPick(a); } }); }
        final boolean gt = Prefs.bool(sp, "gt_" + a.key, false);
        items.add(gt ? "Open without a pause" : "Pause before opening"); acts.add(new Runnable() { public void run() { sp.edit().putBoolean("gt_" + a.key, !gt).apply(); } });
        int capM = AppCap.limit(this, a.key, a.cn.getPackageName());
        items.add(capM > 0 ? "Daily limit (" + capM + " min)\u2026" : "Limit today\u2026"); acts.add(new Runnable() { public void run() { AppCap.pick(HudLauncher.this, a); } });
        AppRules.Rule ar = AppRules.get(this, a.cn.getPackageName());
        items.add(ar.empty() ? "App rules\u2026" : "App rules (" + AppRules.summary(ar) + ")\u2026"); acts.add(new Runnable() { public void run() { AppRules.pick(HudLauncher.this, a); } });
        items.add("Inspect\u2026"); acts.add(new Runnable() { public void run() { AppInspectAct.open(HudLauncher.this, a.cn.getPackageName()); } });
        items.add("App info"); acts.add(new Runnable() { public void run() { try { la.startAppDetailsActivity(a.cn, a.user, null, null); } catch (Throwable ignored) { } } });
        items.add("Rename"); acts.add(new Runnable() { public void run() { rename(a); } });
        items.add(hid ? "Unhide" : "Hide from the list"); acts.add(new Runnable() { public void run() { sp.edit().putBoolean("lh_" + a.key, !hid).apply(); } });
        items.add("Reset launch count");
        acts.add(new Runnable() {
            public void run() {
                sp.edit().remove("lc_" + a.key).remove("lf_" + a.key).remove("lt_" + a.key).apply();
                a.launches = 0;
                a.score = 0;
                a.last = 0;
            }
        });
        items.add("Uninstall"); acts.add(new Runnable() { public void run() {
            try { Intent i = new Intent(Intent.ACTION_DELETE, Uri.fromParts("package", a.cn.getPackageName(), null)); i.putExtra("android.intent.extra.USER", a.user); startActivity(i); }
            catch (Exception ignored) { }
        } });
        String crumb = (a.work ? "WORK \u00b7 " : "") + a.launches + " RUNS";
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

    // ---- Metro start screen: live tiles over the HUD (Metro look only); the HUD shows through on request ("peek")
    MetroStart start;

    /** for the slow-frame log */
    public String jankName() {
        MetroStart s = start;
        if (s == null) return "launcher";
        return "start: " + HomeViews.NAMES[HomeViews.of(this)].toLowerCase(Locale.ROOT);
    }

    /** shows or hides the start screen for the current look; called on create and on every resume */
    void applyLook() {
        Metro.loadAccent(sp);
        {
            if (start == null) {
                start = new MetroStart(this);
                root.addView(start.view, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            }
            start.view.setVisibility(View.VISIBLE);
            start.refresh();
            start.sensors(resumed);
        }
    }

}
