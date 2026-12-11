package com.tokyonight.hud.live;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.SystemClock;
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
 * The launcher's start screen (pref lnLook = 1): the home (pref homeStyle: the timeline, the terminal, the dial or all three in one, each
 * showing the view picked in the numbered bar, pref homeSector) over the terrain map, with the header's readout, the
 * condition and the ticker, the footer's tray, the sys sheet and the notification shards. Data comes from the wallpaper
 * engine (HudBus.data) and from TN-HUD Link, both in this process.
 * The kinds (K_*) name the moments that Compose ranks for the lock screen and the pull-down; tap opens one.
 */
final class MetroStart {
    // the kinds of moment (numbers kept from the tiles they once were: Morph's learnt usage keys them as "k:<kind>")
    static final int K_CLOCK = 0, K_APP = 1, K_AURORA = 2, K_CAL = 3, K_MUSIC = 4, K_SYS = 5, K_PHOTOS = 9;
    static final int K_DOC = 51, K_BD = 52;                       // the sys sheet's diagnostics and replay rows (Cyber)
    static final int K_FEED = 61, K_SHELL = 62, K_THREAT = 63, K_MAP = 66;   // the notifications, a Termux command's output, the alert level, the minimap
    static final int K_TIMER = 70, K_RINGER = 71, K_CHECK = 74, K_NETW = 75;  // a Samsung Clock timer, the ringer, the old checklists (Tasks.migrate), Netwatch
    // the situation (Situ), the nearest stop's departures, the Bluetooth devices; a meeting link (key "url|title"), a
    // live conversation (key: its notification)
    static final int K_SITU = 76, K_DEPART = 77, K_DEVS = 78, K_JOIN = 79, K_CHAT = 80;
    static final int K_BED = 81, K_CODE = 82, K_PARCEL = 83, K_RAIL = 84, K_DRY = 85, K_TRAVEL = 86;   // found in notifications, the alarm, the forecast (Moments)
    static final int K_LEAVE = 87, K_FLIGHT = 88, K_CHARGE = 89, K_UNANS = 90, K_GOLDEN = 91, K_WEEK = 92, K_FOCUS = 93, K_UNUSUAL = 94, K_AWAY = 95, K_ROUTINE = 96, K_GO = 97, K_NAV = 98, K_PATHS = 99, K_SLOT = 100, K_REMIND = 101, K_DELAY = 102, K_PARK = 103, K_TRIP = 104, K_LOAD = 105, K_FOCUSWIN = 106, K_SNOOP = 107, K_UPDATES = 108, K_ASK = 109, K_DEAD = 110, K_LOOPS = 111, K_TRAIL = 112, K_INSIGHT = 113, K_PEAKS = 114, K_RAIN = 115, K_WARN = 116, K_ENERGY = 117, K_SHIFT = 118, K_FLOOR = 119, K_SPEND = 120, K_SUBS = 121, K_PLANE = 122, K_SKYLINE = 123, K_EXPLORE = 124, K_STORY = 125, K_GIG = 126, K_DRIFT = 127, K_SEASON = 128, K_WINDOW = 129, K_WALKED = 130, K_BRIEF = 132, K_SHUT = 133, K_REPORT = 134, K_RECON = 135, K_YEAR = 136, K_SOCIAL = 137, K_FTIMER = 138, K_HOLIDAY = 139, K_VOCAB = 140, K_RECIPE = 141, K_ASSIGN = 142, K_METER = 143;
    static final int K_LOG = 148;                                 // the sys sheet's incident log row
    static final int K_ASKSYS = 149;                              // the sys sheet's Ask row: the model loaded or asleep, the last answer's cost
    static final int K_SEC = 144, K_VITALS = 145, K_DAYLINE = 146;   // the command centre's (Ops): security posture, device vitals, today's timeline
    // the sky (the HUD's sky data) and the phone (its telemetry, the sys sheet's rows)
    static final int K_WIND = 10, K_BZ = 11, K_CLOUD = 12, K_XRAY = 13, K_DARK = 14, K_MOON = 15, K_METEOR = 16, K_ISS = 17, K_CSS = 18, K_TRAIN = 19, K_WX = 20;
    static final int K_BATT = 30, K_POWER = 31, K_TEMP = 32, K_RAM = 33, K_DISK = 34, K_NET = 35, K_BT = 36, K_UP = 37, K_STEPS = 39, K_OS = 40;

    static String kindName(int k) {
        switch (k) {
            case K_WIND: return "Solar wind"; case K_BZ: return "Bz"; case K_CLOUD: return "Cloud cover"; case K_XRAY: return "X-ray flares";
            case K_DARK: return "Darkness window"; case K_MOON: return "Moon phase"; case K_METEOR: return "Meteor shower";
            case K_FEED: return "Notification feed"; case K_SHELL: return "Termux shell";
            case K_THREAT: return "Alert level"; case K_MAP: return "Minimap";
            case K_DOC: return "Diagnostics"; case K_BD: return "Replay";
            case K_ISS: return "ISS pass"; case K_CSS: return "Tiangong pass"; case K_TRAIN: return "Starlink train"; case K_WX: return "Weather";
            case K_BATT: return "Battery"; case K_POWER: return "Power"; case K_TEMP: return "Battery temperature"; case K_RAM: return "Memory";
            case K_DISK: return "Storage"; case K_NET: return "Network"; case K_BT: return "Bluetooth"; case K_UP: return "Uptime";
            case K_STEPS: return "Steps"; case K_OS: return "Android";
            case K_PHOTOS: return "Photos";
            case K_TIMER: return "Timer"; case K_RINGER: return "Ringer";
            case K_CHECK: return "Checklist"; case K_NETW: return "Network";
            case K_SITU: return "Now"; case K_DEPART: return "Departures"; case K_DEVS: return "Devices";
            case K_JOIN: return "Join meeting"; case K_CHAT: return "Conversation";
            case K_BED: return "Bedtime"; case K_CODE: return "Sign-in code"; case K_PARCEL: return "Parcel"; case K_RAIL: return "Ticket";
            case K_DRY: return "Dry spell"; case K_TRAVEL: return "Travel";
            case K_LEAVE: return "Leave now"; case K_FLIGHT: return "Flight"; case K_CHARGE: return "Charging";
            case K_UNANS: return "Unanswered"; case K_GOLDEN: return "Golden hour"; case K_WEEK: return "Week"; case K_FOCUS: return "Focus"; case K_UNUSUAL: return "Unusual use"; case K_AWAY: return "While away"; case K_ROUTINE: return "Quiet routine"; case K_GO: return "Go home / to work"; case K_NAV: return "Arrival"; case K_PATHS: return "Paths"; case K_SLOT: return "Free slot"; case K_REMIND: return "Reminder here"; case K_DELAY: return "Delay";
            case K_PARK: return "Parked car"; case K_TRIP: return "Trip"; case K_LOAD: return "Meeting load"; case K_FOCUSWIN: return "Focus window";
            case K_SEC: return "Security"; case K_VITALS: return "Vitals"; case K_DAYLINE: return "Today";
            case K_RECIPE: return "Film recipe"; case K_ASSIGN: return "Photo assignment"; case K_METER: return "Light meter";
            case K_SNOOP: return "Privacy"; case K_UPDATES: return "Updates"; case K_ASK: return "Teach"; case K_DEAD: return "Signal ahead"; case K_LOOPS: return "Quick checks"; case K_TRAIL: return "Trail"; case K_INSIGHT: return "Insights"; case K_PEAKS: return "Peaks"; case K_RAIN: return "Rain"; case K_WARN: return "Warnings"; case K_ENERGY: return "Alertness"; case K_SHIFT: return "Habit shift"; case K_FLOOR: return "Floor"; case K_SPEND: return "Spending"; case K_SUBS: return "Subscriptions"; case K_PLANE: return "Plane overhead"; case K_SKYLINE: return "Skyline"; case K_EXPLORE: return "Explorer"; case K_STORY: return "Nearby story"; case K_GIG: return "Gigs"; case K_DRIFT: return "Photo walk"; case K_SEASON: return "Season"; case K_WINDOW: return "Dry window"; case K_WALKED: return "Walked so far"; case K_BRIEF: return "Morning briefing"; case K_SHUT: return "Evening shutdown"; case K_REPORT: return "Week in review"; case K_RECON: return "Reconnect"; case K_YEAR: return "A year ago"; case K_SOCIAL: return "Social battery"; case K_FTIMER: return "Focus timer"; case K_HOLIDAY: return "Holidays"; case K_VOCAB: return "Vocab";
            default: return k >= 0 && k < KIND_NAME.length ? KIND_NAME[k] : "Tile";
        }
    }

    static final String[] KIND_NAME = {"Clock + weather", "App", "Aurora", "Calendar", "Music", "System"};

    final HudLauncher l;
    final SharedPreferences sp;
    final float dp, sd;
    final FrameLayout view;
    final StartScroll scroll;
    final TextView sub;
    TextView cond, ticker;                                        // the header's condition (right of the readout) and the ticker line under it
    SectorBar sector;                                             // the views, numbered, each with how many things want a look
    static final int HOME_TIMELINE = 0, HOME_TERMINAL = 1, HOME_DIAL = 3, HOME_ONE = 4;   // pref homeStyle: the day on an axis, the phone as rows, the dial, all three in one (2 was the pivots)
    HomeView homeView;                                            // the home's content (null only if it failed to build)
    View homeBox;                                                 // what start's column holds for it
    boolean homeBusy;                                             // a thumb is circling the dial: the page leaves its touches alone
    int[] homeBadge = new int[4];                                 // per view (NOW, WORLD, FOCUS, OPS): things that want a look

    /** the home shows another view, picked by hand (the bar, the ticker, a scene, a place): it holds for 30 minutes
     *  against autoView */
    void setHomeView(int v) { viewManualAt = System.currentTimeMillis(); showView(v); }

    /** the home boots in (Motion): rings sweep, text decodes, cards and rows arrive in turn */
    void bootFx() {
        if (homeBox == null || view.getVisibility() != View.VISIBLE) return;
        Motion.boot(l);
        if (Motion.booting()) MetroFx.sound(l, MetroFx.SWEEP);   // the rings sweep in
        redraw(homeBox);
    }

    static void redraw(View v) {
        v.invalidate();
        if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) redraw(((ViewGroup) v).getChildAt(i));
    }

    long viewManualAt, touchAt;

    /** the home shows another view: NOW, WORLD, FOCUS or OPS (pref homeSector) */
    void showView(int v) {
        if (v == HomeViews.of(l) || homeView == null) return;
        sp.edit().putInt("homeSector", v).apply();
        scroll.scrollTo(0, 0);
        homeView.refresh(true);
        bootFx();                                                 // the new view boots in
        if (sector != null) sector.invalidate();
        if (cond != null) hud(HudBus.data);                       // the header follows the view: the condition, and the ticker's items
        if (ticker != null && !tickerOff) { view.removeCallbacks(tickerRun); view.post(tickerRun); }
        view.post(new Runnable() { public void run() { if (homeView != null) homeView.scrollToNow(); } });
    }
    android.content.SharedPreferences.OnSharedPreferenceChangeListener homeL;
    TextView hint;

    /** the footer's gesture hint goes once both gestures it teaches have been used 8 times each (its row then goes to the home) */
    static void learnt(Context c, String key) {                    // key: hintN_swipe or hintN_panel
        android.content.SharedPreferences p = Prefs.of(c);
        int n = p.getInt(key, 0);
        if (n < 8) p.edit().putInt(key, n + 1).apply();
    }

    static boolean hintLearnt(Context c) {
        android.content.SharedPreferences p = Prefs.of(c);
        return p.getInt("hintN_swipe", 0) >= 8 && p.getInt("hintN_panel", 0) >= 8;
    }

    static volatile MetroStart self;
    Topo.Home topoBg;                                              // the terrain, faint, behind the home

    /** The map's own view, under the home. It used to be the background of the whole start view, which every scroll
     *  step redrew so the map could fade as the tiles pass over it (Topo.Home.draw was 9.7 % of the main thread on
     *  339). Now the fade is this view's alpha (mapFade), and the map is redrawn only when it changes (topoTick, the
     *  reveal). No overlapping rendering: the alpha applies to each draw instead of an offscreen copy of the screen. */
    static final class MapLayer extends View {
        MapLayer(Context c) { super(c); }
        @Override public boolean hasOverlappingRendering() { return false; }
    }
    MapLayer mapView;

    /** the map's strength for how far start is scrolled (Topo.homeDim) and how far it is revealed */
    void mapFade() { if (mapView != null) mapView.setAlpha(1 - 0.7f * Math.max(0, Math.min(1, Topo.homeDim)) * (1 - Topo.reveal)); }

    boolean revealing, mapLatched; android.animation.ValueAnimator revealAnim;

    /** the gesture action "Show the map": the home fades away until the next touch */
    void showMap() { if (!sp.getBoolean("msTopoHome", true) || sysOpen) return; revealMap(true); mapLatched = true; }

    /** hold empty space on start: everything on it fades away and the terrain shows at full strength; let go to bring
     *  it back */
    void revealMap(final boolean on) {
        if (on == revealing) return;
        revealing = on;
        scroll.requestDisallowInterceptTouchEvent(on);
        if (revealAnim != null) revealAnim.cancel();
        revealAnim = android.animation.ValueAnimator.ofFloat(Topo.reveal, on ? 1f : 0f);
        revealAnim.setDuration(on ? 260 : 200);
        revealAnim.setInterpolator(new android.view.animation.DecelerateInterpolator(1.6f));
        revealAnim.addUpdateListener(new android.animation.ValueAnimator.AnimatorUpdateListener() { public void onAnimationUpdate(android.animation.ValueAnimator a) {
            float v = (Float) a.getAnimatedValue();
            Topo.reveal = v;
            for (int i = 0; i < view.getChildCount(); i++) if (view.getChildAt(i) != mapView) view.getChildAt(i).setAlpha(1 - v);
            mapFade();
            if (mapView != null) mapView.invalidate();
        } });
        revealAnim.start();
    }
    /** while start shows: its background redrawn 4 times a second when something on the map moves */
    long topoSig;
    final Runnable topoTick = new Runnable() { public void run() {
        if (view == null) return;
        if (view.getWindowVisibility() != View.VISIBLE) return;    // home not on screen (another app, screen off): the loop
                                                                   // stops until the window shows again (the listener at
                                                                   // view.post below); it used to wake the main thread every
                                                                   // second all day
        boolean on = view.isShown() && sp.getBoolean("msTopoHome", true);
        int mv = on ? Topo.moving() : 0;                         // 2: a walk recording, 1: only your position
        long sig = (Tracker.rec == null ? -1 : Tracker.rec.size()) * 31L + (Places.fix == null ? 0 : Places.fix.getTime());
        if (mv > 0 && mapView != null && sig != topoSig) { topoSig = sig; mapView.invalidate(); }   // redrawn only when the walk grew or the fix moved
        view.postDelayed(this, mv == 2 ? 1000 : 10000);               // a walk recording draws itself once a second; a position alone every ten
    } };

    MetroStart(HudLauncher launcher) {
        self = this;
        l = launcher;
        sp = l.sp;
        dp = l.dp;
        sd = l.getResources().getDisplayMetrics().scaledDensity;
        MetroShade.fonts(l);

        view = new FrameLayout(l);
        view.setBackgroundColor(0xFF000000);
        mapView = new MapLayer(l);                                // the map behind everything, in its own view (see MapLayer)
        mapView.setBackground(topoBg != null ? topoBg : (topoBg = new Topo.Home(l)));
        view.addView(mapView, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        view.post(topoTick);                                      // the map's moving parts
        view.post(tickerRun);
        view.getViewTreeObserver().addOnWindowVisibilityChangeListener(new android.view.ViewTreeObserver.OnWindowVisibilityChangeListener() {
            public void onWindowVisibilityChanged(int v) { if (v == View.VISIBLE) { view.removeCallbacks(topoTick); view.post(topoTick); view.removeCallbacks(tickerRun); view.post(tickerRun); } }
        });
        view.setFitsSystemWindows(true);

        scroll = new StartScroll(l);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setOverScrollMode(View.OVER_SCROLL_NEVER);
        final LinearLayout col = new LinearLayout(l);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(px(16), 0, px(16), px(128));                  // room for the footer (hint, app bar), set to its height once laid out

        sub = l.tv("", 11, Metro.DIM);
        sub.setPadding(0, px(4), 0, px(4));
        LinearLayout subRow = new LinearLayout(l);                 // the readout, and the phone's condition at its right end
        subRow.setGravity(Gravity.CENTER_VERTICAL);
        subRow.setPadding(0, px(26), 0, 0);                        // below the level bar
        subRow.addView(sub, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        cond = l.tv("", 11, Metro.DIM);
        cond.setPadding(px(8), px(4), 0, px(4));
        cond.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { v.performHapticFeedback(1); showCondition(); } });
        subRow.addView(cond);
        col.addView(subRow);
        ticker = l.tv("", 11, Metro.SUB);                          // one line cycling through what is next (the ticker)
        ticker.setSingleLine(true); Metro.shrinkable(ticker); ticker.setEllipsize(android.text.TextUtils.TruncateAt.END);
        ticker.setPadding(0, 0, 0, px(4));
        ticker.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { v.performHapticFeedback(1); tickerOpen(); } });
        col.addView(ticker);
        sector = new SectorBar(l);
        col.addView(sector, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, px(26)));
        int hs = sp.getInt("homeStyle", HOME_TIMELINE);
        try { homeBox = hs == HOME_TERMINAL ? HomeTerminal.make(this) : hs == HOME_DIAL ? (homeView = new HomeDial(this)) : hs == HOME_ONE ? HomeOne.make(this) : (homeView = new HomeTimeline(this)); }
        catch (Throwable t) { homeBox = homeView = new HomeTimeline(this); }   // the terminal or the dial failed to build: the timeline
        col.addView(homeBox, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        homeL = new android.content.SharedPreferences.OnSharedPreferenceChangeListener() { public void onSharedPreferenceChanged(android.content.SharedPreferences s, String k) {
            if ("homeStyle".equals(k)) l.runOnUiThread(new Runnable() { public void run() { try { l.recreate(); } catch (Throwable ignored) { } } });   // the new style takes over
        } };
        sp.registerOnSharedPreferenceChangeListener(homeL);
        scroll.addView(col);
        view.post(new Runnable() { public void run() { if (homeView != null) homeView.scrollToNow(); } });
        view.addView(scroll, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        // ---- footer, within thumb reach: the hint, then the search bar and the round "all apps" arrow, over a fade to black
        LinearLayout foot = new LinearLayout(l);
        foot.setOrientation(LinearLayout.VERTICAL);
        foot.setGravity(Gravity.BOTTOM);
        foot.setPadding(px(16), px(18), px(16), px(6));
        foot.setOnApplyWindowInsetsListener(new View.OnApplyWindowInsetsListener() { public android.view.WindowInsets onApplyWindowInsets(View v, android.view.WindowInsets in) {
            int b = in.getSystemWindowInsetBottom();                 // the navigation bar, or the gesture handle's strip
            if (Build.VERSION.SDK_INT >= 29) b = Math.max(b, in.getMandatorySystemGestureInsets().bottom);   // the strip where a swipe up always means home
            v.setPadding(px(16), px(18), px(16), px(6) + b);
            return in;
        } });
        // a short fade, then solid black under the hint and the app bar (nothing showing through behind the buttons)
        foot.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{0x00000000, 0xFF000000, 0xFF000000, 0xFF000000, 0xFF000000}));
        hint = l.tv("", 11, Metro.DIM);
        hint.setPadding(0, 0, 0, px(8));
        foot.addView(hint);
        hintText();
        // the bottom edge: three short pill marks with names under them; tap the left one for shortcut A, the middle for the
        // app list, the right one for shortcut B (hold a side to change it)
        tray = new Edge();
        foot.addView(tray, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, px(46)));
        view.addView(foot, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM));
        foot.addOnLayoutChangeListener(new View.OnLayoutChangeListener() {   // the home's end scrolls clear of the footer, and no further
            public void onLayoutChange(View v, int a, int b, int c, int d, int e, int f, int g, int h) {
                int pb = v.getHeight() + px(4);
                if (col.getPaddingBottom() != pb) col.setPadding(px(16), 0, px(16), pb);
            }
        });
        netwatch = new Cyber.Netwatch(l);
        view.addView(netwatch, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        cred = new Cyber.Cred(l);
        FrameLayout.LayoutParams clp = new FrameLayout.LayoutParams(px(120), px(18), Gravity.TOP | Gravity.END);
        clp.rightMargin = px(16); clp.topMargin = px(2);
        view.addView(cred, clp);
    }

    Edge tray;

    /** Ask, listening, with what the home's view shows as context */
    void askHere() {
        if (!Ask.on(l)) { Metro.toast(l, "Ask is off: TN-HUD settings \u203a Learning & model \u203a On-device model"); return; }
        Ask.warm(l);
        int v = HomeViews.of(l);
        Brain.view(HomeViews.NAMES[v].toLowerCase(Locale.ROOT), viewContext(v));
        l.startActivity(AskAct.open(l, "listen", null));
    }

    /** the view's lines as "- name: value", the way the terminal shows them */
    String viewContext(int v) {
        StringBuilder out = new StringBuilder();
        try {
            for (HomeData.Row r : HomeViews.rows(l, this, HudBus.data, v)) {
                if (out.length() > 3000) break;
                String w = (r.value + (r.right.isEmpty() ? "" : " \u00b7 " + r.right)).trim();
                out.append("- ").append(r.key).append(w.isEmpty() ? "" : ": " + w).append('\n');
            }
        } catch (Throwable ignored) { }
        return out.toString();
    }

    void fillTray() { if (tray != null) tray.invalidate(); }

    /** the bottom edge of start: three buttons (shortcut A, the app list, shortcut B), each a short pill mark with its name
     *  under it; the shortcuts' marks in the app's own colour, the app list's in the accent */
    final class Edge extends View {
        final android.graphics.Paint q = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
        float x0, y0; boolean held; float show;                    // show: extra label opacity after a tap, fading out
        final Runnable hold = new Runnable() { public void run() {
            int z = zone(x0);
            held = true; performHapticFeedback(0);
            if (z == 1) { askHere(); return; }                    // the app list's mark, held: ask about the view on show
            pickTray(z == 0 ? 0 : 1);
        } };
        Edge() {
            super(l);
            setContentDescription("Left shortcut, all apps, right shortcut. Hold a side to change it; hold the middle to ask about this view.");
        }
        int zone(float x) { float w = getWidth(); return x < w / 3f ? 0 : x > w * 2f / 3f ? 2 : 1; }
        String name(int z) {
            if (z == 1) return "apps";
            HudLauncher.App a = app(sp.getString(z == 0 ? "msTrayA" : "msTrayB", defaultTray(z == 0 ? 0 : 1)));
            return a == null ? "hold to choose" : a.label.toLowerCase(java.util.Locale.getDefault());
        }
        /** a shortcut's mark: the app's own colour; the right one steps to the next palette colour if both would match */
        int sideColour(int z) {
            HudLauncher.App a = app(sp.getString("msTrayA", defaultTray(0))), b = app(sp.getString("msTrayB", defaultTray(1)));
            int ca = a == null ? Metro.LINE : Metro.colourFor(a.cn.getPackageName());
            if (z == 0) return ca;
            if (b == null) return Metro.LINE;
            int cb = Metro.colourFor(b.cn.getPackageName());
            if (cb == ca) for (int i = 0; i < Metro.PALETTE.length; i++) if (Metro.PALETTE[i] == cb) { cb = Metro.PALETTE[(i + 1) % Metro.PALETTE.length]; break; }
            return cb;
        }
        @Override protected void onDraw(android.graphics.Canvas c) {
            float w = getWidth(), h = getHeight();
            float la = Math.max(0.8f, show);
            for (int z = 0; z < 3; z++) {
                float cx = w * (z * 2 + 1) / 6f;
                q.setStyle(android.graphics.Paint.Style.FILL);
                q.setColor(z == 1 ? Metro.blend(Metro.ACCENT, 0xFF000000, 0.35f) : sideColour(z));
                float half = (z == 1 ? 14 : 10) * dp;
                c.drawRoundRect(cx - half, h * 0.32f, cx + half, h * 0.32f + 3 * dp, 1.5f * dp, 1.5f * dp, q);
                if (la <= 0.01f) continue;
                q.setTypeface(MetroShade.light); q.setTextSize(13 * getResources().getDisplayMetrics().scaledDensity);
                q.setTextAlign(android.graphics.Paint.Align.CENTER);
                q.setColor(Metro.DIM); q.setAlpha(Math.round(255 * la));
                String t = String.valueOf(android.text.TextUtils.ellipsize(name(z), new android.text.TextPaint(q), w / 3f - 12 * dp, android.text.TextUtils.TruncateAt.END));
                c.drawText(t, cx, h * 0.32f + 22 * dp, q);
                q.setAlpha(255);
            }
        }
        @Override public boolean onTouchEvent(MotionEvent e) {
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN: x0 = e.getX(); y0 = e.getY(); held = false; postDelayed(hold, 450); return true;
                case MotionEvent.ACTION_MOVE:
                    if (Math.hypot(e.getX() - x0, e.getY() - y0) > ViewConfiguration.get(l).getScaledTouchSlop()) removeCallbacks(hold);
                    return true;
                case MotionEvent.ACTION_UP: {
                    removeCallbacks(hold);
                    if (held) return true;
                    if (Math.hypot(e.getX() - x0, e.getY() - y0) > ViewConfiguration.get(l).getScaledTouchSlop() * 2) return true;   // moved: not a tap
                    go(zone(x0));
                    return true;
                }
                case MotionEvent.ACTION_CANCEL: removeCallbacks(hold); return true;
            }
            return true;
        }
        void go(int z) {
            MetroFx.both(this, MetroFx.TICK);
            if (z == 1) { l.openDrawerUp(""); return; }
            HudLauncher.App a = app(sp.getString(z == 0 ? "msTrayA" : "msTrayB", defaultTray(z == 0 ? 0 : 1)));
            if (a == null) pickTray(z == 0 ? 0 : 1); else { Morph.record(l, "a:" + a.key); l.launch(a); }
        }
        void reveal() {
            android.animation.ValueAnimator va = android.animation.ValueAnimator.ofFloat(1f, 1f, 0f);
            va.setDuration(2600);
            va.addUpdateListener(new android.animation.ValueAnimator.AnimatorUpdateListener() { public void onAnimationUpdate(android.animation.ValueAnimator v) { show = (Float) v.getAnimatedValue(); invalidate(); } });
            va.start();
        }
    }

    String defaultTray(int i) {
        HudLauncher.App a = i == 0 ? byPkg("com.tokyonight.hud.live", "com.samsung.android.dialer", "com.google.android.dialer")
                : byPkg("com.sec.android.app.camera", "com.google.android.GoogleCamera");
        if (i == 0) { HudLauncher.App d = byPkg("com.samsung.android.dialer", "com.google.android.dialer"); if (d != null) a = d; }
        return a == null ? "" : a.key;
    }

    void pickTray(final int slot) {
        final ArrayList<HudLauncher.App> L = new ArrayList<HudLauncher.App>();
        for (HudLauncher.App a : l.apps) if (!l.hidden(a)) L.add(a);
        String[] names = new String[L.size()];
        for (int i = 0; i < names.length; i++) names[i] = L.get(i).label + (L.get(i).work ? " (work)" : "");
        l.glass().list(slot == 0 ? "left shortcut" : "right shortcut", names, -1, new Glass.Pick() { public void on(int w) {
            sp.edit().putString(slot == 0 ? "msTrayA" : "msTrayB", L.get(w).key).apply();
            fillTray();
        } }).show();
    }

    int px(float v) { return Math.round(v * dp); }

    /** the footer's hint: the gestures start teaches, until they are learnt */
    void hintText() {
        if (hint == null) return;
        hint.setVisibility(hintLearnt(l) ? View.GONE : View.VISIBLE);
        hint.setText("\u2192 sys   \u21e3 panel");
    }

    /** the home read again: the accent, the readout, the tray, the condition and the view itself (the launcher calls it on
     *  showing start and when Link or the apps change) */
    void refresh() {
        Metro.loadAccent(sp);
        homeRefresh(HudBus.data);
    }

    /** start's share of the data: the sampler runs while start is on screen; new data (at most every 5 s) updates the
     *  moments' context and the header's condition and counts */
    long dataAt;
    final Runnable dataIn = new Runnable() { public void run() {
        long up = SystemClock.uptimeMillis();
        if (up - dataAt < 5000) return;
        dataAt = up;
        view.post(new Runnable() { public void run() {
            final HudRenderer.Data d = HudBus.data;
            worker().post(new Runnable() { public void run() {     // the rules' context reads places and the learnt model: off the main thread
                try { Compose.tick(l, d, startSitu(d, System.currentTimeMillis())); } catch (Throwable t) { android.util.Log.w("tnhud", "start: tick failed", t); }
            } });
            hud(d);
        } });
    } };

    android.os.Handler workH;

    /** start's one background thread (Compose.tick); made on the main thread */
    android.os.Handler worker() {
        if (workH == null) {
            android.os.HandlerThread ht = new android.os.HandlerThread("tnhud-start", android.os.Process.THREAD_PRIORITY_BACKGROUND);
            ht.start();
            workH = new android.os.Handler(ht.getLooper());
        }
        return workH;
    }

    void sensors(boolean on) {
        HudSampler hs = HudSampler.get(l);
        if (on) { hs.listen(dataIn, true); hs.acquire("start"); } else { hs.release("start"); hs.listen(dataIn, false); }
        if (on) breach();
        if (!on && shard != null) { view.removeView(shard); shard = null; }
        if (netwatch != null) netwatch.watch(on && sp.getBoolean("msNetwatch", true));
        if (cred != null) { cred.setVisibility(sp.getBoolean("msCred", true) ? View.VISIBLE : View.GONE); cred.invalidate(); }
    }

    HudLauncher.App byPkg(String... pkgs) {
        for (String p : pkgs) {
            if (p == null) continue;
            for (HudLauncher.App a : l.apps) if (!a.work && a.cn.getPackageName().equals(p)) return a;
        }
        return null;
    }

    HudLauncher.App app(String key) {
        if (key == null) return null;
        for (HudLauncher.App a : l.apps) if (a.key.equals(key)) return a;
        return null;
    }

    boolean carNow() { for (Devices.D dv : Devices.connected()) if (dv.kind == Devices.K_CAR) return true; return false; }

    Cyber.Netwatch netwatch;
    Cyber.Cred cred;

    void openNote(int i) {
        try {
            android.app.PendingIntent pi = i < Link.nIntent.length ? Link.nIntent[i] : null;
            if (pi != null || Shade.clear(i)) Shade.open(l, Shade.pkg(i), Shade.clear(i), pi);
            else startIntent(l.getPackageManager().getLaunchIntentForPackage(Link.nPkg[i]));
            if (i < Link.nClear.length && Link.nClear[i]) Link.send(l, "dismiss", Link.nKey[i], 0);
        } catch (Throwable ignored) { }
    }

    void openWeather() { openWeather(l); }

    /** the weather app: the one that's installed from a list of common ones, else a web search */
    static void openWeather(Context c) {
        String[] pk = {"com.sec.android.daemonapp", "com.google.android.apps.weather", "com.accuweather.android", "com.weather.Weather",
                "org.breezyweather", "com.yr.android", "no.nrk.yr", "com.windyty.android", "de.mdiener.rain.usa"};
        for (String p : pk) {
            try { Intent i = c.getPackageManager().getLaunchIntentForPackage(p); if (i != null) { c.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); return; } } catch (Exception ignored) { }
        }
        try { c.startActivity(new Intent(Intent.ACTION_WEB_SEARCH).putExtra(android.app.SearchManager.QUERY, "weather").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); } catch (Exception ignored) { }
    }

    void openPkg(String pkg) {
        try { Intent i = l.getPackageManager().getLaunchIntentForPackage(pkg); if (i != null) l.startActivity(i); } catch (Exception ignored) { }
    }

    HudRenderer textHud;

    /** a sky moment's readout: the old text HUD's lines for that subject, in a Metro sheet */
    void skyText(int kind) {
        HudRenderer.Data d = HudBus.data;
        if (d == null) return;
        java.util.ArrayList<Object[]> rows = skyRows(kind, d);
        if (rows.isEmpty()) rows.add(new Object[]{kindName(kind).toUpperCase(Locale.ROOT), "NO DATA YET", 0xFF565F89});
        skySheet(kind, rows);
    }

    /** a sky moment's readout rows: {label, value, colour} */
    java.util.ArrayList<Object[]> skyRows(int kind, HudRenderer.Data d) {
        if (textHud == null) textHud = new HudRenderer();
        java.util.ArrayList<Object[]> rows = new java.util.ArrayList<Object[]>();
        int[] ids;
        switch (kind) {
            case K_AURORA: ids = new int[]{2}; break;
            case K_DARK: ids = new int[]{3, 4}; break;
            case K_MOON: ids = new int[]{5}; break;
            case K_ISS: ids = new int[]{6}; break;
            case K_CSS: ids = new int[]{7}; break;
            case K_METEOR: ids = new int[]{8}; break;
            case K_TRAIN: ids = new int[]{9}; break;
            case K_CLOUD: ids = new int[]{1, 3}; break;
            default: ids = new int[]{2}; break;                    // wind, Bz, X-ray: the aurora line, plus the raw space weather
        }
        for (int id : ids) rows.addAll(textHud.textLines(id, d));
        int cy = 0xFF7DCFFF, fg = 0xFFC0CAF5;
        if (kind == K_WIND || kind == K_BZ || kind == K_XRAY || kind == K_AURORA) {
            rows.add(new Object[]{"KP", Double.isNaN(d.kp) ? "--" : String.format(Locale.US, "%.1f", d.kp) + (Double.isNaN(d.kpNeed) ? "" : String.format(Locale.US, " \u00b7 NEED %.0f HERE", d.kpNeed)), cy});
            rows.add(new Object[]{"SOLAR WIND", Double.isNaN(d.swSpeed) ? "--" : String.format(Locale.US, "%.0f KM/S", d.swSpeed), fg});
            rows.add(new Object[]{"BZ", Double.isNaN(d.bz) ? "--" : String.format(Locale.US, "%.1f NT \u00b7 %s", d.bz, d.bz < 0 ? "SOUTH (GOOD)" : "NORTH"), d.bz < 0 ? 0xFF9ECE6A : fg});
            if (!Double.isNaN(d.xrFlux)) rows.add(new Object[]{"X-RAY FLUX", String.format(Locale.US, "%.1e W/M\u00b2", d.xrFlux), fg});
            if (d.scR >= 0) rows.add(new Object[]{"NOAA SCALES", "R" + d.scR + " \u00b7 S" + Math.max(0, d.scS) + " \u00b7 G" + Math.max(0, d.scG), fg});
        }
        if (kind == K_CLOUD && !Double.isNaN(d.cloud)) rows.add(0, new Object[]{"CLOUD NOW", String.format(Locale.US, "%.0f%%", d.cloud), fg});
        return rows;
    }

    void skySheet(int kind, java.util.ArrayList<Object[]> rows) {
        LinearLayout body = new LinearLayout(l);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(px(16), px(4), px(16), px(12));
        for (Object[] r : rows) {
            TextView lab = l.tv(String.valueOf(r[0]), 11, Metro.SUB);
            lab.setTypeface(l.mono);
            lab.setPadding(0, px(8), 0, 0);
            body.addView(lab);
            TextView val = l.tv(String.valueOf(r[1]), 17, (Integer) r[2]);
            val.setTypeface(l.mono);
            body.addView(val);
        }
        MetroFx.both(view, MetroFx.TICK);
        l.glass().sheet(kindName(kind), body, new String[]{"close"}, new Glass.Pick() { public void on(int w) { } }).show();
    }

    /** the situation for start: the lock screen's rules (Situ), limited to what matters with the phone in hand */
    int startSitu(HudRenderer.Data d, long now) {
        if (!sp.getBoolean("msSitu", true)) return 0;
        int m = Situ.mode(sp, d, now);
        return m == Situ.NAVIGATING || m == Situ.DRIVING || m == Situ.TIMER || m == Situ.TRANSIT || m == Situ.MOVING || m == Situ.MEETING ? m : 0;
    }

    /** a tap on the situation tile: open what it is about */
    void situTap() {
        int m = startSitu(HudBus.data, System.currentTimeMillis());
        int ni = m == Situ.NAVIGATING ? Situ.nav() : m == Situ.TIMER ? Situ.timerNote : -1;
        if (ni >= 0 && ni < Link.nIntent.length && Link.nIntent[ni] != null) { try { Shade.open(l, Shade.pkg(ni), Shade.clear(ni), Link.nIntent[ni]); return; } catch (Throwable ignored) { } }
        if (m == Situ.TIMER) startIntent(new Intent("android.intent.action.SHOW_TIMERS"));
        else if (m == Situ.MEETING) startIntent(Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_CALENDAR));
        else if (m == Situ.DRIVING && Link.mPkg != null) openPkg(Link.mPkg);
        else if (m == Situ.TRANSIT) { android.location.Location f = Places.fresh(l); if (f != null) { Transit.triedAt = 0; Transit.near(f.getLatitude(), f.getLongitude()); } }
    }


    static String dec(String s) { try { return s == null ? "" : java.net.URLDecoder.decode(s, "UTF-8"); } catch (Exception e) { return s == null ? "" : s; } }


    /** a to-do into the free slot: Google Calendar's new-event screen, filled in (it saves to your Google calendar) */
    void blockSlot(String what, long from, long to) { DayPlan.block(l, what, from, to); }

    void startIntent(Intent i) {
        try { l.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); } catch (Exception ignored) { }
    }

    /** a moment opened (from the lock screen or the pull-down, or a sys row): what it is about */
    void tap(int kind, String key) {
        if (kind != K_SITU) { Morph.record(l, Morph.key(kind, key)); Learn.tileYes(l, Morph.key(kind, key), 1); Flow.saved(l, kind == K_APP ? 2 : 1); }
        switch (kind) {
            case K_APP: { HudLauncher.App a = app(key); if (a != null) l.launch(a); break; }
            case K_CLOCK: startIntent(new Intent(android.provider.AlarmClock.ACTION_SHOW_ALARMS)); break;   // the clock app's alarms (Samsung Clock)
            case K_AURORA: setHomeView(HomeViews.WORLD); break;  // the world view has the sky
            case K_WX: openWeather(); break;
            case K_PHOTOS: {
                Intent g = l.getPackageManager().getLaunchIntentForPackage(Postcard.GALLERY);   // Samsung Gallery, else the phone's gallery app
                startIntent(g != null ? g : Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_GALLERY));
                break;
            }
            case K_CAL: startIntent(Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_CALENDAR)); break;
            case K_MUSIC:
                if (Link.mediaActive()) Link.send(l, "media", "toggle", 0);
                else startIntent(Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_MUSIC));
                break;
            case K_SYS: case K_BATT: case K_POWER: case K_TEMP: startIntent(new Intent(Intent.ACTION_POWER_USAGE_SUMMARY)); break;
            case K_NET: startIntent(new Intent("android.settings.panel.action.INTERNET_CONNECTIVITY")); break;
            case K_BT: startIntent(new Intent(android.provider.Settings.ACTION_BLUETOOTH_SETTINGS)); break;
            case K_DISK: startIntent(new Intent(android.provider.Settings.ACTION_INTERNAL_STORAGE_SETTINGS)); break;
            case K_RAM: case K_UP: case K_OS: startIntent(new Intent(android.provider.Settings.ACTION_DEVICE_INFO_SETTINGS)); break;
            case K_THREAT: openSys(); break;                       // the details are in the sys sheet
            case K_MAP: {
                HudRenderer.Data d = HudBus.data;
                if (d != null && !Double.isNaN(d.obsLat)) startIntent(new Intent(Intent.ACTION_VIEW, android.net.Uri.parse(String.format(Locale.US, "geo:%.6f,%.6f?z=17", d.obsLat, d.obsLon))));
                else openPkg("com.google.android.apps.maps");
                break;
            }
            case K_FTIMER: {                                      // focus for the minutes set, or end it now
                if (FocusTimer.running(l)) { FocusTimer.finish(l, false); Metro.toast(l, "Focus off"); }
                else if (FocusTimer.start(l, FocusTimer.minutes(key))) Metro.toast(l, "Focus until " + Day.hm(FocusTimer.until(l)));
                else { Metro.toast(l, "Allow Do Not Disturb access for TN-HUD"); startIntent(new Intent("android.settings.NOTIFICATION_POLICY_ACCESS_SETTINGS")); }
                refresh();
                break;
            }
            case K_SITU: situTap(); break;
            case K_BED: startIntent(new Intent(android.provider.AlarmClock.ACTION_SHOW_ALARMS)); break;
            case K_CODE: {
                String[] cd = Moments.code();
                if (cd != null) {
                    Metro.copySecret(l, cd[0]);
                    Metro.toast(l, "Copied " + cd[0]);
                }
                break;
            }
            case K_PARCEL: {
                int pi = Moments.parcel();
                if (pi < 0) break;
                String pc = Moments.pickupNote(pi) ? Moments.pickup(pi)[0] : null;   // a pickup code: on the clipboard as well
                if (pc != null) { Metro.copySecret(l, pc); Metro.toast(l, "Copied " + pc); }
                openNote(pi);
                break;
            }
            case K_LEAVE: {
                Moments.Leave lv = Moments.leave(l, HudBus.data, false);
                if (lv != null) startIntent(Moments.navigate(lv.place, lv.ll, lv.mode));   // straight into Maps' navigation in the mode that fits
                break;
            }
            case K_GO: {                                          // Maps' own Home / Work shortcut, else navigation to TN-HUD's
                String to = "work".equals(Places.leavingSoon(l)) ? "home" : "work";
                HudLauncher.App mp = byPkg("com.google.android.apps.maps");
                boolean done = false;
                if (mp != null) for (Object[] sc : l.shortcuts(mp)) {
                    String lb = String.valueOf(sc[0]).toLowerCase(Locale.ROOT);
                    if (lb.contains(to) || (to.equals("home") && (lb.contains("zuhause") || lb.contains("hjem"))) || (to.equals("work") && (lb.contains("arbeit") || lb.contains("jobb")))) { l.startShortcut(sc[1]); done = true; break; }
                }
                if (!done) { double[] pl = Places.place(l, to); if (pl != null) startIntent(Moments.navigate(to, pl, Habits.mode() == Habits.M_BIKE ? "bike" : HudBus.data != null && Devices.connected().size() > 0 && carNow() ? "drive" : "walk")); }
                break;
            }
            case K_FLIGHT: { Moments.Flight fl = Moments.flight(); if (fl != null) openNote(fl.note); break; }
            case K_CHARGE: startIntent(new Intent(Intent.ACTION_POWER_USAGE_SUMMARY)); break;
            case K_UNANS: {
                Moments.Unans u = Moments.unanswered(l);
                if (u == null) break;
                if (u.note >= 0) openNote(u.note); else if (u.number != null) startIntent(new Intent(Intent.ACTION_DIAL, android.net.Uri.parse("tel:" + u.number)));
                break;
            }
            case K_GOLDEN: startIntent(new Intent(android.provider.MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA)); break;
            case K_NAV: openPkg(Situ.nav() >= 0 ? Link.nPkg[Situ.nav()] : "com.google.android.apps.maps"); break;
            case K_PATHS: if (sysOpen) closeSys(); startIntent(new Intent(l, TracksAct.class)); break;
            case K_INSIGHT: if (sysOpen) closeSys(); startIntent(new Intent(l, InsightAct.class).putExtra("page", 0)); break;
            case K_PEAKS: case K_SKYLINE: startIntent(new Intent(l, PeakAct.class)); break;
            case K_STORY: { Stories.Story st = Stories.story; if (st != null) startIntent(new Intent(Intent.ACTION_VIEW, android.net.Uri.parse(st.url))); break; }
            case K_EXPLORE: {
                int[] sh = Explore.share(l);
                l.glass().message("Explorer", (sh == null ? "Reading the streets around you\u2026" : sh[0] + " of " + sh[1] + " blocks with streets or paths around here explored (" + Math.round(sh[0] * 100f / Math.max(1, sh[1])) + " %).")
                        + "\nNew today: " + Explore.newToday(l) + ". This week: " + Explore.newThisWeek(l) + ".\nA block is about 150 m; one counts once you've been in it with a good GPS fix.", new String[]{"OK"}, null).show();
                break;
            }
            case K_DRIFT: {
                final java.util.ArrayList<Photo.Spot> W = Photo.walk(l);
                if (W == null || W.isEmpty()) { Metro.toast(l, W == null ? "Still finding the spots" : "No photo spots within 2.5 km"); break; }
                String[] it = new String[W.size() + 1];
                it[0] = "Start the walk in Google Maps";
                for (int i = 0; i < W.size(); i++) { Photo.Spot s = W.get(i); it[i + 1] = s.name + (s.view ? " \u00b7 viewpoint" : "") + (s.photos > 0 ? " \u00b7 " + s.photos + " photos" : ""); }
                l.glass().list("Photo walk", String.format(java.util.Locale.US, "%.1f KM LOOP", Photo.walkKm), it, -1, new Glass.Pick() { public void on(int w) {
                    if (w == 0) Photo.open(l, W);
                    else { Photo.Spot s = W.get(w - 1); startIntent(new Intent(Intent.ACTION_VIEW, android.net.Uri.parse(String.format(java.util.Locale.US, "geo:%.6f,%.6f?q=%.6f,%.6f(%s)", s.lat, s.lon, s.lat, s.lon, android.net.Uri.encode(s.name))))); }
                } }).show();
                break;
            }
            case K_SEASON: { String fl = Season.fogLine(); if (fl != null && Season.fogPeak != null) startIntent(new Intent(l, PeakAct.class)); break; }
            case K_RECIPE: case K_ASSIGN: startIntent(new Intent(l, FujiAct.class)); break;
            case K_METER: startIntent(new Intent(l, MeterAct.class)); break;
            case K_GIG: {
                java.util.ArrayList<Gigs.Gig> G = Gigs.week(l); String[] it = new String[G.size()];
                for (int i = 0; i < it.length; i++) { Gigs.Gig x = G.get(i); it[i] = (x.done ? "\u2713 " : "") + x.text + "  " + Math.round(Math.min(x.have, x.need)) + "/" + Math.round(x.need) + " \u00b7 " + x.xp + " XP"; }
                l.glass().list("Gigs this week", "LEVEL " + Cyber.level(Cyber.xp(l)), it, -1, null).show();
                break;
            }
            case K_SHIFT: startIntent(new Intent(l, InsightAct.class).putExtra("page", 4)); break;
            case K_RAIN: { android.location.Location rf = Places.fix;                 // the radar of whoever measured it
                startIntent(new Intent(Intent.ACTION_VIEW, android.net.Uri.parse(rf != null && !Sky.germany(rf.getLatitude(), rf.getLongitude()) ? "https://www.yr.no/en" : "https://www.dwd.de/DE/leistungen/radarbild_film/radarbild_film.html"))); break; }
            case K_WINDOW: {                                      // go: record the walk
                if (!Tracker.manual) { Tracker.startManual(l); Metro.toast(l, "Recording the walk: tap the trail tile to end it"); refresh(); }
                else Metro.toast(l, "Already recording");
                break;
            }
            case K_WALKED: startIntent(new Intent(l, TracksAct.class)); break;
            case K_BRIEF: case K_SHUT: Day.done(l, kind == K_BRIEF); refresh();          // read: folds away for the day
                if (kind == K_SHUT) startIntent(new Intent(l, WindDownAct.class));   // the evening: a minute of breathing, then night mode
                break;
            case K_RECON: {                                       // their dossier (call, text from there); the tile folds for the day
                Bonds.Pick p = Bonds.pick(l);
                Bonds.markDone(l, p);
                if (p != null && p.key != null) People.open(l, android.provider.ContactsContract.Contacts.getLookupUri(0, p.key));
                refresh();
                break;
            }
            case K_VOCAB: startIntent(AskAct.open(l, "vocab", null)); refresh(); break;   // the cards; done for the day once picked
            case K_HOLIDAY: {                                     // the calendar on that day; the tile folds for the day
                Holidays.Off o = Holidays.next(l);
                Holidays.markDone(l);
                if (o != null) startIntent(new Intent(Intent.ACTION_VIEW, android.net.Uri.parse("content://com.android.calendar/time/" + o.start)));
                refresh();
                break;
            }
            case K_SOCIAL: {                                      // block the free evening; the tile folds for the day
                Intent bi = Social.block(l, Social.read(l));
                if (bi != null) startIntent(bi);
                refresh();
                break;
            }
            case K_YEAR: {                                        // the chronicle of that day
                Chronicle.Year y = Chronicle.yearAgo(l);
                Chronicle.markYear(l);
                if (y != null) startIntent(new Intent(l, ChronicleAct.class).putExtra("day", y.day));
                refresh();
                break;
            }
            case K_REPORT: startIntent(new Intent(l, InsightAct.class).putExtra("page", 5)); break;   // read: folds away for the day
            case K_WARN: {
                java.util.ArrayList<Object[]> W = Sky.warns; String[] it = new String[W.size()];
                for (int i = 0; i < it.length; i++) it[i] = W.get(i)[0] + " \u00b7 " + W.get(i)[1];
                if (it.length > 0) l.glass().list("Warnings here", "DWD \u00b7 NINA", it, -1, null).show();
                else startIntent(new Intent(Intent.ACTION_VIEW, android.net.Uri.parse("https://warnung.bund.de/meldungen")));
                break;
            }
            case K_ENERGY: {
                long[] al = Body.alertness(l);
                java.text.SimpleDateFormat hm = new java.text.SimpleDateFormat("HH:mm", java.util.Locale.getDefault());
                l.glass().message("Alertness", al == null ? "Needs five nights of learnt sleep first." : "A model of a typical day from your learnt bedtime and wake-up (two-process model: sleep pressure and the body clock), not a measurement.\n\nDip around " + hm.format(new java.util.Date(al[1])) + ".\nBest two hours from " + hm.format(new java.util.Date(al[2])) + ".\nDaylight today: " + Body.daylightToday(l) + " min.", new String[]{"OK"}, null).show();
                break;
            }
            case K_FLOOR: l.glass().message("Floor", "Floor " + Body.floor + " (from the barometer, against where it read when you arrived).\nFloors climbed today: " + Body.floorsToday(l) + ".", new String[]{"OK"}, null).show(); break;
            case K_SPEND: {
                Object[] st = sp.getBoolean("mindSpend", true) ? Spend.totals(l) : null;
                if (st != null) {                                          // the week's payments and the week by shop
                    String cu = (String) st[0];
                    java.util.ArrayList<String> it = new java.util.ArrayList<String>();
                    it.add(("TODAY " + Spend.money((Long) st[1], cu) + " \u00b7 MONTH " + Spend.money((Long) st[3], cu)).toUpperCase(java.util.Locale.getDefault()));
                    String f = Spend.facts(l);
                    if (f != null && f.contains("by shop:")) for (String s0 : f.substring(f.indexOf("by shop:") + 8).split(";")) if (!s0.trim().isEmpty()) it.add(s0.trim());
                    it.addAll(Spend.weekLines(l));
                    l.glass().list("This week " + Spend.money((Long) st[2], cu), "FROM PAYMENT NOTIFICATIONS", it.toArray(new String[0]), -1, null).show();
                    break;
                }
                java.util.ArrayList<Money.Pay> P = Money.week(l); Object[] ws = Money.weekSum(l);
                java.util.ArrayList<String> it = new java.util.ArrayList<String>();
                for (Object o : (java.util.ArrayList<?>) ws[1]) it.add(String.valueOf(o).toUpperCase(java.util.Locale.getDefault()));
                java.text.SimpleDateFormat df = new java.text.SimpleDateFormat("EEE", java.util.Locale.getDefault());
                for (Money.Pay p : P) it.add(df.format(new java.util.Date(p.at)) + "  " + p.shop + "  " + Money.eur(p.eur));
                l.glass().list("This week " + Money.eur((Float) ws[0]), "FROM PAYMENT NOTIFICATIONS", it.toArray(new String[0]), -1, null).show();
                break;
            }
            case K_SUBS: {
                java.util.ArrayList<Money.Sub> S = Money.subs(l); String[] it = new String[S.size()]; float mo = 0;
                java.text.SimpleDateFormat df = new java.text.SimpleDateFormat("d MMM", java.util.Locale.getDefault());
                for (int i = 0; i < it.length; i++) { Money.Sub s = S.get(i); it[i] = s.shop + "  " + Money.eur(s.eur) + (s.yearly ? " a year" : "") + "  next " + df.format(new java.util.Date(s.next)); if (!s.yearly) mo += s.eur; }
                l.glass().list("Subscriptions", Money.eur(mo).toUpperCase(java.util.Locale.ROOT) + " A MONTH", it, -1, null).show();
                break;
            }
            case K_PLANE: { Sky.Plane pl = Sky.plane; if (pl != null) startIntent(new Intent(Intent.ACTION_VIEW, android.net.Uri.parse("https://globe.adsbexchange.com/?icao=" + pl.hex))); break; }
            case K_TRAIL: {                                       // start or end a trail by hand
                if (Tracker.manual) { Tracker.stopManual(l); Metro.toast(l, "Trail saved"); }
                else { Tracker.startManual(l); Metro.toast(l, "Recording the trail: tap again to end it"); }
                refresh();
                break;
            }
            case K_PARK: { double[] pk = Life.parked(); if (pk != null) startIntent(Moments.navigate("car", new double[]{pk[0], pk[1]}, "walk")); break; }
            case K_SNOOP: startIntent(new Intent(l, InsightAct.class).putExtra("page", 1)); break;
            case K_SEC: startIntent(new Intent(android.provider.Settings.ACTION_SECURITY_SETTINGS)); break;   // the phone's security page
            case K_VITALS: openSys(); break;                       // the sys sheet has the detail
            case K_DAYLINE: startIntent(new Intent(Intent.ACTION_VIEW, android.provider.CalendarContract.CONTENT_URI.buildUpon().appendPath("time").appendPath(String.valueOf(System.currentTimeMillis())).build())); break;
            case K_UPDATES: case K_LOOPS: startIntent(new Intent(l, InsightAct.class).putExtra("page", kind == K_UPDATES ? 3 : 4)); break;
            case K_TRIP: case K_LOAD: case K_FOCUSWIN: startIntent(new Intent(l, InsightAct.class).putExtra("page", kind == K_TRIP ? 2 : 4)); break;
            case K_DEAD: Metro.toast(l, "Signal usually drops just ahead: load what you need now"); break;
            case K_ASK: {                                         // teach mode: today's question
                final String[] qq = Features.question(l);
                if (qq == null) break;
                final java.util.ArrayList<String> keys = new java.util.ArrayList<String>(), names = new java.util.ArrayList<String>();
                if ("morning".equals(qq[0])) for (HudLauncher.App a : l.apps) if (!l.hidden(a) && a.launches > 0) { keys.add(a.key); names.add(a.label); if (keys.size() >= 12) break; }
                final String[] opts = Features.options(l, qq[0], names);
                l.glass().list(qq[1], opts, -1, new Glass.Pick() { public void on(int w) { Features.answer(l, qq[0], opts[w], keys, w); Metro.toast(l, "Learnt"); refresh(); } }).show();
                break;
            }
            case K_SLOT: case K_REMIND: {                          // the to-dos, in full
                final java.util.ArrayList<String> td = kind == K_REMIND ? Flow.reminders : Tasks.open(l);
                final Flow.Slot sl = kind == K_SLOT ? Flow.slot(l, td) : null;
                if (!td.isEmpty()) l.glass().list(kind == K_REMIND ? "Here: to do" : "Free time: to do", sl == null ? null : "PICK ONE TO BLOCK THE SLOT", td.toArray(new String[0]), -1,
                        sl == null ? null : new Glass.Pick() { public void on(int w) { blockSlot(td.get(w), sl.from, Math.min(sl.to, sl.from + 90 * 60000L)); } }).show();
                break;
            }
            case K_DELAY: { Moments.Leave lv = Moments.leave(l, HudBus.data, carNow()); if (lv != null) startIntent(Moments.navigate(lv.place, lv.ll, "transit")); break; }
            case K_AWAY: l.openPanel(); Habits.awayShownUntil = 0; refresh(); break;   // read: the digest goes
            case K_ROUTINE: {
                sp.edit().putBoolean("lnAutoQuiet", true).putBoolean("lnAutoQuietAsked", true).apply();
                Habits.routineTick(l);
                Metro.toast(l, "TN-HUD will silence the phone here at this hour, and turn the sound back on when you leave");
                refresh();
                break;
            }
            case K_UNUSUAL:
            case K_WEEK: {                                        // the phone's own screen-time screen
                Intent wi = null;
                for (String pk : new String[]{"com.samsung.android.forest", "com.google.android.apps.wellbeing"}) { wi = l.getPackageManager().getLaunchIntentForPackage(pk); if (wi != null) break; }
                startIntent(wi != null ? wi : new Intent(android.provider.Settings.ACTION_SETTINGS));
                break;
            }
            case K_FOCUS: {                                       // focus on until the block ends, or off again
                Moments.Busy bz = Moments.busyNow(l);
                if (Moments.focusing(l)) { Moments.focus(l, 0); Metro.toast(l, "Focus off"); }
                else if (bz != null) {
                    if (Moments.focus(l, bz.end)) Metro.toast(l, "Focus until " + Compose.clock(bz.end));
                    else startIntent(new Intent(android.provider.Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS));
                }
                refresh();
                break;
            }
            case K_RAIL: { Moments.Rail rl = Moments.rail(); if (rl != null) openNote(rl.note); break; }
            case K_DRY: { HudRenderer.Data dd = HudBus.data; if (dd != null && dd.lkRain != null) Metro.toast(l, dd.lkRain.toLowerCase(Locale.getDefault())); break; }
            case K_TRAVEL: startIntent(new Intent(android.provider.AlarmClock.ACTION_SHOW_ALARMS)); break;
            case K_JOIN: { String u = dec(key).split("\\|", 2)[0]; startIntent(new Intent(Intent.ACTION_VIEW, android.net.Uri.parse(u))); break; }
            case K_CHAT: { for (int i = 0; i < Link.nKey.length; i++) if (Link.nKey[i].equals(key)) { openNote(i); break; } break; }
            case K_DEPART: { android.location.Location f = Places.fresh(l); if (f != null) { Transit.triedAt = 0; Transit.near(f.getLatitude(), f.getLongitude()); MetroFx.both(view, MetroFx.SWEEP); } break; }
            case K_DEVS: startIntent(new Intent(android.provider.Settings.ACTION_BLUETOOTH_SETTINGS)); break;
            case K_DOC: if (sysOpen) closeSys(); Cyber.ripperdoc(this); break;
            case K_BD: if (sysOpen) closeSys(); Cyber.braindance(this); break;
            default: if (kind >= K_WIND && kind < K_BATT) skyText(kind); break;   // the sky's kinds: the old text HUD readout
        }
    }

    /** a short pull at the top: fresh data from Link, the apps read again, and the home redrawn */
    void pullRefresh() {
        MetroFx.both(view, MetroFx.SWEEP);
        if (Link.installed(l)) Link.send(l, "refresh", null, 0);
        l.loadApps();
        if (homeView != null) homeView.refresh(true);
    }

    // ------------------------------------------------------------------ scroll container: pull down at the top, drag right for sys
    boolean pinch; float spread0;

    static float spread(MotionEvent e) { return e.getPointerCount() < 2 ? 0 : (float) Math.hypot(e.getX(0) - e.getX(1), e.getY(0) - e.getY(1)); }

    final class StartScroll extends ScrollView {
        float x0, y0; boolean atTop, hTrack; long t0;
        StartScroll(Context c) { super(c); }
        /** panorama motion: the readout scrolls at about a third of the speed of the home; the map fades as the home passes over it */
        @Override protected void onScrollChanged(int x, int y, int ox, int oy) {
            super.onScrollChanged(x, y, ox, oy);
            Topo.homeDim = y / (float) Math.max(1, getHeight());
            mapFade();                                            // the map fades by its view's alpha, not redrawn
            sub.setTranslationY(y * 0.36f);
        }
        float holdX, holdY;
        /** "hold empty space": the map at full strength for as long as you hold */
        final Runnable hold = new Runnable() { public void run() {
            if (homeView == null || revealing || homeBusy || !sp.getBoolean("msTopoHome", true)) return;
            int[] b = new int[2];
            homeView.getLocationOnScreen(b);
            if (homeView.emptyAt(holdX - b[0], holdY - b[1])) { performHapticFeedback(0); revealMap(true); }
        } };
        void cancelChildren(MotionEvent e) { MotionEvent c = MotionEvent.obtain(e); c.setAction(MotionEvent.ACTION_CANCEL); super.dispatchTouchEvent(c); c.recycle(); }
        @Override public boolean dispatchTouchEvent(MotionEvent e) {
            int act = e.getActionMasked();
            touchAt = SystemClock.uptimeMillis();
            boolean end = act == MotionEvent.ACTION_UP || act == MotionEvent.ACTION_CANCEL;
            if (mapLatched) {                                       // the map shown by a gesture: a touch brings the home back
                if (act == MotionEvent.ACTION_DOWN) { mapLatched = false; revealMap(false); }
                return true;
            }
            // two fingers spread apart: the map, until they lift
            if (act == MotionEvent.ACTION_POINTER_DOWN && e.getPointerCount() == 2 && !homeBusy) {
                cancelChildren(e);
                removeCallbacks(hold); hTrack = false; pinch = true; spread0 = spread(e);
                return true;
            }
            if (pinch) {
                if (act == MotionEvent.ACTION_MOVE && !revealing && e.getPointerCount() >= 2 && spread(e) - spread0 > 48 * dp && sp.getBoolean("msTopoHome", true)) revealMap(true);
                if (end) { pinch = false; if (revealing) revealMap(false); }
                return true;
            }
            if (revealing) { if (end) revealMap(false); return true; }   // held on empty space: the map until the finger lifts
            if (act == MotionEvent.ACTION_DOWN) {
                holdX = x0 = e.getRawX(); holdY = y0 = e.getRawY(); t0 = e.getEventTime(); atTop = getScrollY() == 0; hTrack = false;
                removeCallbacks(hold); postDelayed(hold, ViewConfiguration.getLongPressTimeout());
            }
            else if (act == MotionEvent.ACTION_MOVE) {
                float dx = e.getRawX() - x0, dy = e.getRawY() - y0, slop = ViewConfiguration.get(getContext()).getScaledTouchSlop();
                if (Math.hypot(dx, dy) > slop) removeCallbacks(hold);
                if (!hTrack && !homeBusy && dx > slop * 1.5f && dx > 1.6f * Math.abs(dy)) {   // a drag to the right: the sys sheet follows the finger (leftward is the home's own: clear a card)
                    hTrack = true;
                    cancelChildren(e);
                }
                if (hTrack) { sysProgress(Math.max(0, dx) / sysWidth()); return true; }
            }
            else if (end) {
                removeCallbacks(hold);
                float dx = e.getRawX() - x0, dy = e.getRawY() - y0;
                if (hTrack) {                                       // sys: open from where the finger left it, or settle back
                    hTrack = false;
                    float v = dx / Math.max(1, e.getEventTime() - t0) * 1000f / dp;      // dp per second
                    boolean go = act == MotionEvent.ACTION_UP && (dx > getWidth() * 0.22f || (v > 700 && dx > 24 * dp));
                    if (go || sysFrac > 0.35f) { openSys(); learnt(l, "hintN_swipe"); } else closeSys();
                    return true;
                }
                if (act == MotionEvent.ACTION_UP && !homeBusy) {
                    if (atTop && dy > 56 * dp && dy <= 120 * dp && dy > 1.4f * Math.abs(dx)) {   // a short pull at the top: refresh (a long one runs the gesture)
                        cancelChildren(e);
                        pullRefresh();
                        return true;
                    }
                    if (atTop && dy > 120 * dp && dy > 1.4f * Math.abs(dx)) {
                        cancelChildren(e);
                        l.run(x0 > getResources().getDisplayMetrics().widthPixels * 0.6f ? Gestures.DOWN_RIGHT : Gestures.DOWN_LEFT);
                        return true;
                    }
                }
            }
            return super.dispatchTouchEvent(e);
        }
    }

    // ================================================================== sys: a cyberpunk-meets-Metro side sheet
    //  Slides in over start from the edge set in settings (msSysEdge, msSysSize; swipe right on start, or tap "sys"): a neon edge, a shell prompt, and live
    //  readouts as rows with htop-style tick meters. Tap a row for its Android settings screen; tap outside, swipe
    //  left, back or home to close.
    FrameLayout sysLayer, sysPane;
    SysSheet sysSheet;
    ScrollView sysWrap;
    View sysScrim;
    boolean sysOpen;
    int sysEdge = -1, sysSize = -1;                                // built for: edge 0 left, 1 right, 2 top, 3 bottom; size 0 half, 1 wide, 2 full
    static final float[] SYS_FRAC = {0.5f, 0.84f, 1f};

    /** (re)build the sheet when it's closed and its edge or size pref has changed */
    void ensureSys() {
        int e = Math.max(0, Math.min(3, sp.getInt("msSysEdge", 0))), z = Math.max(0, Math.min(2, sp.getInt("msSysSize", 1)));
        if (sysLayer != null && (e != sysEdge || z != sysSize) && !sysOpen && sysLayer.getVisibility() != View.VISIBLE) {
            view.removeView(sysLayer); sysLayer = null;
            scroll.setTranslationX(0); scroll.setTranslationY(0);
        }
        if (sysLayer == null) { sysEdge = e; sysSize = z; buildSys(); }
    }

    boolean sysVert() { return sysEdge >= 2; }
    /** -1 when the sheet hides towards the left or top, +1 towards the right or bottom */
    float sysSign() { return sysEdge == 0 || sysEdge == 2 ? -1 : 1; }

    void buildSys() {
        sysLayer = new FrameLayout(l);
        sysLayer.setVisibility(View.GONE);
        sysScrim = new View(l);
        sysScrim.setBackgroundColor(0xB3000000);
        sysScrim.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { closeSys(); } });
        sysLayer.addView(sysScrim, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        sysSheet = new SysSheet(l);
        sysWrap = new ScrollView(l) {                               // the sheet scrolls when its rows run past its edge
            float iy;
            @Override public boolean onInterceptTouchEvent(MotionEvent e) {
                // a top or bottom sheet: a drag towards its edge closes it once the rows can't scroll that way
                if (e.getActionMasked() == MotionEvent.ACTION_DOWN) iy = e.getY();
                else if (e.getActionMasked() == MotionEvent.ACTION_MOVE && sysVert()) {
                    float dy = e.getY() - iy;
                    if (sysEdge == 2 && dy < 0 && !canScrollVertically(1)) return false;
                    if (sysEdge == 3 && dy > 0 && !canScrollVertically(-1)) return false;
                }
                return super.onInterceptTouchEvent(e);
            }
        };
        sysWrap.setVerticalScrollBarEnabled(false);
        sysWrap.setOverScrollMode(View.OVER_SCROLL_NEVER);
        sysWrap.addView(sysSheet, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        sysPane = new FrameLayout(l);
        sysPane.setBackgroundColor(0xF5000000);
        sysPane.addView(sysWrap, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        View edge = new View(l) {                                  // the neon line on the sheet's inner side
            final Paint ep = new Paint(Paint.ANTI_ALIAS_FLAG);
            @Override protected void onDraw(Canvas c) {
                float W = getWidth(), H = getHeight(), g = 3 * dp, t = 1.5f * dp;
                if (sysSize == 2) return;                           // full screen: no inner side
                RectF line = new RectF(), glow = new RectF();
                if (sysEdge == 0) { line.set(W - t, 0, W, H); glow.set(W - g, 0, W + g, H); }
                else if (sysEdge == 1) { line.set(0, 0, t, H); glow.set(-g, 0, g, H); }
                else if (sysEdge == 2) { line.set(0, H - t, W, H); glow.set(0, H - g, W, H + g); }
                else { line.set(0, 0, W, t); glow.set(0, -g, W, g); }
                if (cyber()) {
                    ep.setMaskFilter(new android.graphics.BlurMaskFilter(8 * dp, android.graphics.BlurMaskFilter.Blur.NORMAL));
                    ep.setColor(Metro.accent(0x99)); c.drawRect(glow, ep); ep.setMaskFilter(null);
                }
                ep.setColor(Metro.ACCENT); c.drawRect(line, ep);
            }
        };
        sysPane.addView(edge, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        int ext = Math.round(sysExt());
        FrameLayout.LayoutParams lp = sysVert()
            ? new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ext, sysEdge == 2 ? Gravity.TOP : Gravity.BOTTOM)
            : new FrameLayout.LayoutParams(ext, ViewGroup.LayoutParams.MATCH_PARENT, sysEdge == 0 ? Gravity.START : Gravity.END);
        sysLayer.addView(sysPane, lp);
        view.addView(sysLayer, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
    }

    float sysFrac;                                                 // 0 closed .. 1 open (follows the finger while dragging)

    /** the cyberpunk layer (pref msCyber, on by default): a soft halo on big type, the sys sheet's neon edge */
    boolean cyber() { return sp.getBoolean("msCyber", true); }

    /** the sheet's size along the axis it slides on */
    float sysExt() {
        android.util.DisplayMetrics m = l.getResources().getDisplayMetrics();
        float full = sysVert() ? (view.getHeight() > 0 ? view.getHeight() : m.heightPixels) : (view.getWidth() > 0 ? view.getWidth() : m.widthPixels);
        return Math.round(full * SYS_FRAC[Math.max(0, sysSize)]);
    }

    float sysWidth() { if (sysLayer == null) ensureSys(); return sysExt(); }

    /** place the sheet at f (0..1): it slides in from its edge, the dimming fades in, start drifts aside */
    void sysProgress(float f) {
        if (sysLayer == null || !sysOpen) ensureSys();
        f = Math.max(0, Math.min(1, f));
        sysFrac = f;
        float w = sysExt(), sg = sysSign();
        sysLayer.setVisibility(View.VISIBLE);
        sysPane.animate().cancel(); sysScrim.animate().cancel(); scroll.animate().cancel();
        if (sysVert()) { sysPane.setTranslationY(sg * w * (1 - f)); scroll.setTranslationY(-sg * w * 0.12f * f); }
        else { sysPane.setTranslationX(sg * w * (1 - f)); scroll.setTranslationX(-sg * w * 0.12f * f); }
        sysScrim.setAlpha(f);
    }

    void animSys(final float to, long dur) {
        float w = sysExt(), sg = sysSign();
        android.animation.TimeInterpolator ip = to > 0 ? new android.view.animation.DecelerateInterpolator(2f) : new android.view.animation.DecelerateInterpolator(1.4f);
        android.view.ViewPropertyAnimator a = sysPane.animate(), b = scroll.animate();
        if (sysVert()) { a.translationY(sg * w * (1 - to)); b.translationY(-sg * w * 0.12f * to); }
        else { a.translationX(sg * w * (1 - to)); b.translationX(-sg * w * 0.12f * to); }
        a.setDuration(dur).setInterpolator(ip).withEndAction(new Runnable() { public void run() {
            if (to <= 0) sysLayer.setVisibility(View.GONE);
        } }).start();
        b.setDuration(dur).setInterpolator(ip).start();
        sysScrim.animate().alpha(to).setDuration(dur).setInterpolator(ip).start();
        sysFrac = to;
    }

    void openSys() {
        if (sysLayer == null || !sysOpen) ensureSys();
        boolean fresh = !sysOpen;
        if (fresh && sysLayer.getVisibility() != View.VISIBLE) sysProgress(0);
        sysOpen = true;
        HudBus.fastSample = true;                                   // the wallpaper samples every second while it's open
        if (fresh) {
            MetroFx.both(view, MetroFx.SHEET); sysWrap.scrollTo(0, 0); sysSheet.openedAt = SystemClock.uptimeMillis();
        }
        animSys(1, Math.max(140, Math.round(300 * (1 - sysFrac))));
        sysSheet.invalidate();
    }

    void closeSys() {
        if (sysLayer == null) return;
        sysOpen = false;
        HudBus.fastSample = false;
        animSys(0, Math.max(120, Math.round(240 * sysFrac)));
    }

    final class SysSheet extends View {
        final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        final java.util.ArrayList<float[]> rowY = new java.util.ArrayList<float[]>();   // {top, bottom, kind}
        long openedAt;
        float x0, y0;
        final Runnable tick = new Runnable() { public void run() { invalidate(); } };

        SysSheet(Context c) { super(c); setClickable(true); }
        int contentH;

        @Override protected void onMeasure(int ws, int hs) {
            int screen = l.getResources().getDisplayMetrics().heightPixels;
            setMeasuredDimension(MeasureSpec.getSize(ws), Math.max(screen, contentH));
        }

        float sp(float v) { return v * sd; }

        void txt(Canvas c, String s, float x, float y, float size, Typeface tf, int col, Paint.Align a, boolean bold, boolean glow) {
            long age = SystemClock.uptimeMillis() - openedAt - (long) (y / Math.max(1, getHeight()) * 900);   // decodes in, top to bottom
            if (age < 520 && Metro.glitch(l)) { s = Metro.scramble(s, age / 520f, SystemClock.uptimeMillis() / 45 + (long) y); postInvalidateOnAnimation(); }
            p.setStyle(Paint.Style.FILL); p.setTypeface(tf); p.setTextSize(sp(size)); p.setColor(col); p.setTextAlign(a); p.setFakeBoldText(bold);
            tfit.fit(p, s, x, y, a, sp(size), Math.max(9 * dp, sp(size) * 0.75f), true); s = tfit.out;   // never into the text beside it
            if (glow && cyber()) p.setShadowLayer(2.5f * dp, 0, 0, (col & 0xFFFFFF) | 0x55000000);   // a tight halo
            c.drawText(s, x, y, p);
            p.clearShadowLayer(); p.setFakeBoldText(false); p.setTextAlign(Paint.Align.LEFT);
        }

        String dec(String s) { return s; }

        /** live wave meter: htop-style ticks that ease toward the value, and a light sweep across the lit ticks each
         *  time a new sample changes it */
        final java.util.HashMap<Integer, float[]> meters = new java.util.HashMap<Integer, float[]>();   // kind -> {shown, target, pulseAt}
        boolean moving;

        void meter(Canvas c, float x, float y, float w, float frac, int col, int key) {
            frac = Math.max(0, Math.min(1, frac));
            long up = SystemClock.uptimeMillis();
            float[] m = meters.get(key);
            if (m == null) { m = new float[]{0, frac, up}; meters.put(key, m); }
            if (Math.abs(m[1] - frac) > 0.002f) { m[1] = frac; m[2] = up; }
            m[0] += (m[1] - m[0]) * 0.16f;
            if (Math.abs(m[1] - m[0]) > 0.003f) moving = true; else m[0] = m[1];
            int n = 18;
            float g = 2 * dp, tw = (w - (n - 1) * g) / n, lit = m[0] * n;
            float sweep = (up - m[2]) / 700f;                        // 0..1 while the sweep runs
            if (sweep < 1) moving = true;
            for (int i = 0; i < n; i++) {
                float on = Math.max(0, Math.min(1, lit - i));        // the last tick fills partly
                int base = 0xFF1F2335;
                int cc = on <= 0 ? base : mix(base, col, on);
                if (sweep < 1 && on > 0) {                           // the sweep brightens the ticks it passes
                    float dist = Math.abs(i / (float) n - sweep * Math.max(0.05f, m[0]));
                    if (dist < 0.12f) cc = mix(cc, 0xFFFFFFFF, (0.12f - dist) / 0.12f * 0.55f);
                }
                p.setColor(cc);
                c.drawRect(x + i * (tw + g), y, x + i * (tw + g) + tw, y + 10 * dp, p);
            }
        }

        int mix(int a, int b, float t) {
            int ar = (a >> 16) & 255, ag = (a >> 8) & 255, ab = a & 255, br = (b >> 16) & 255, bg = (b >> 8) & 255, bb = b & 255;
            return 0xFF000000 | (Math.round(ar + (br - ar) * t) << 16) | (Math.round(ag + (bg - ag) * t) << 8) | Math.round(ab + (bb - ab) * t);
        }

        // ---- top apps today (UsageStats; needs "Usage access"): a ps-style list, refreshed at most every 30 s
        java.util.ArrayList<Object[]> topApps = new java.util.ArrayList<Object[]>();   // {label, uid, ms, pkg}
        long topAt;
        boolean usageOk;

        boolean usageAllowed() {
            try {
                android.app.AppOpsManager ao = (android.app.AppOpsManager) l.getSystemService(Context.APP_OPS_SERVICE);
                return ao.checkOpNoThrow("android:get_usage_stats", android.os.Process.myUid(), l.getPackageName()) == android.app.AppOpsManager.MODE_ALLOWED;
            } catch (Throwable t) { return false; }
        }

        void loadTop() {
            long now = System.currentTimeMillis();
            if (now - topAt < 30000) return;
            topAt = now;
            usageOk = usageAllowed();
            topApps.clear();
            if (!usageOk) return;
            try {
                android.app.usage.UsageStatsManager um = (android.app.usage.UsageStatsManager) l.getSystemService("usagestats");
                Calendar k = Calendar.getInstance(); k.set(Calendar.HOUR_OF_DAY, 0); k.set(Calendar.MINUTE, 0); k.set(Calendar.SECOND, 0);
                java.util.Map<String, android.app.usage.UsageStats> m = um.queryAndAggregateUsageStats(k.getTimeInMillis(), now);
                java.util.ArrayList<android.app.usage.UsageStats> L = new java.util.ArrayList<android.app.usage.UsageStats>(m.values());
                java.util.Collections.sort(L, new java.util.Comparator<android.app.usage.UsageStats>() {
                    public int compare(android.app.usage.UsageStats a, android.app.usage.UsageStats b) { return Long.compare(b.getTotalTimeInForeground(), a.getTotalTimeInForeground()); }
                });
                android.content.pm.PackageManager pm = l.getPackageManager();
                for (android.app.usage.UsageStats u : L) {
                    String pk = u.getPackageName();
                    if (u.getTotalTimeInForeground() < 60000 || pk.equals(l.getPackageName()) || pk.startsWith("com.android.systemui") || pk.contains("launcher")) continue;
                    try {
                        android.content.pm.ApplicationInfo ai = pm.getApplicationInfo(pk, 0);
                        topApps.add(new Object[]{String.valueOf(pm.getApplicationLabel(ai)).toLowerCase(Locale.getDefault()), ai.uid, u.getTotalTimeInForeground(), pk});
                    } catch (Exception ignored) { }
                    if (topApps.size() >= 5) break;
                }
            } catch (Throwable ignored) { }
        }

        void spark(Canvas c, float x, float y, float w, float h, float[] a, int len, int head, int col) {
            if (len < 2) return;
            float mx = 1;
            for (int i = 0; i < len; i++) mx = Math.max(mx, a[(head - len + i + a.length) % a.length]);
            android.graphics.Path path = new android.graphics.Path();
            for (int i = 0; i < len; i++) {
                float v = a[(head - len + i + a.length) % a.length];
                float px = x + w * i / (len - 1), py = y + h - v / mx * h;
                if (i == 0) path.moveTo(px, py); else path.lineTo(px, py);
            }
            p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(1.5f * dp); p.setColor(col); c.drawPath(path, p); p.setStyle(Paint.Style.FILL);
        }

        String logLast = ""; int logN; long logAt; boolean logBusy;

        /** the LOG row's newest line and today's count, read off the main thread at most every 20 seconds */
        void logRefresh() {
            long now = SystemClock.uptimeMillis();
            if (logBusy || now - logAt < 20000) return;
            logBusy = true; logAt = now;
            new Thread(new Runnable() { public void run() {
                final ArrayList<String> L = Incidents.lines(l, 1);
                final int n = Incidents.today(l);
                post(new Runnable() { public void run() { logLast = L.isEmpty() ? "" : L.get(0); logN = n; logBusy = false; invalidate(); } });
            } }).start();
        }

        String gb(double b) { return b >= 1e9 ? String.format(Locale.US, "%.1f G", b / 1073741824.0) : String.format(Locale.US, "%.0f M", b / 1048576.0); }
        /** Memory row of the sys sheet, tapped: ends the cached and background processes of the installed apps (Shizuku: Android's own
         *  `am kill-all`; else killBackgroundProcesses per app). What an app keeps in the foreground, a running service or the
         *  music playing stays. The toast says how much came free a moment later. */
        void clearMemory() {
            final android.app.ActivityManager am = (android.app.ActivityManager) l.getSystemService(Context.ACTIVITY_SERVICE);
            final android.app.ActivityManager.MemoryInfo mi = new android.app.ActivityManager.MemoryInfo();
            am.getMemoryInfo(mi);
            final long before = mi.availMem;
            final java.util.ArrayList<String> pk = new java.util.ArrayList<String>();
            for (HudLauncher.App a : l.apps) {
                String p = a.cn.getPackageName();
                if (!p.startsWith("com.tokyonight.hud") && !p.equals(Link.mPkg) && !pk.contains(p)) pk.add(p);
            }
            MetroFx.both(this, MetroFx.TICK);
            new Thread(new Runnable() { public void run() {
                if (Priv.ready()) Priv.run("am kill-all");
                else for (String p : pk) { try { am.killBackgroundProcesses(p); } catch (Throwable ignored) { } }
                try { Thread.sleep(1500); } catch (InterruptedException ignored) { }
                am.getMemoryInfo(mi);
                final long got = mi.availMem - before, now = mi.availMem;
                l.runOnUiThread(new Runnable() { public void run() {
                    Metro.toast(l, got > 50L * 1048576 ? "memory cleared: " + gb(got) + " freed, " + gb(now) + " free" : "memory: " + gb(now) + " free, nothing more to clear");
                    invalidate();
                } });
            } }).start();
        }
        String rate(float bps) { return bps >= 1e6f ? String.format(Locale.US, "%.1f MB/s", bps / 1e6f) : String.format(Locale.US, "%.0f kB/s", bps / 1e3f); }
        String dur(long ms) { return Ops.dur(ms); }                // one form everywhere (Ops.min)

        /** the largest size up to sz (sp) at which s fits in width w: values never run into the meters */
        float fit(String s, float sz, float w) {
            p.setTypeface(MetroShade.light);
            while (sz > 12) { p.setTextSize(sp(sz)); if (p.measureText(s) <= w) break; sz -= 1; }
            return sz;
        }

        void row(Canvas c, float top, int kind, String label, String value, String sub, float frac, int col, float[] spk) {
            float x = 20 * dp, w = getWidth() - 40 * dp, h = 66 * dp;
            rowY.add(new float[]{top, top + h, kind});
            txt(c, label, x, top + 16 * dp, 10, l.mono, Metro.DIM, Paint.Align.LEFT, true, false);
            txt(c, dec(value), x, top + 16 * dp + sp(26), fit(value, 24, frac >= 0 ? w * 0.52f - 10 * dp : w), MetroShade.light, Metro.TEXT, Paint.Align.LEFT, false, true);
            if (sub != null && sub.length() > 0) txt(c, sub, x + w, top + 16 * dp, 10, l.mono, Metro.SUB, Paint.Align.RIGHT, false, false);
            float mx = x + w * 0.52f, mw = w * 0.48f;
            if (frac >= 0) meter(c, mx, top + 32 * dp, mw, frac, col, kind);
            p.setColor(0xFF15161E); c.drawRect(x, top + h - 1, x + w, top + h, p);
        }

        final TextFit tfit = new TextFit();

        @Override protected void onDraw(Canvas c) {
            removeCallbacks(tick);
            float W = getWidth(), H = getHeight();
            tfit.begin(4 * dp, W - 4 * dp);
            // header: big light "sys" and a shell prompt
            float top = 64 * dp;
            txt(c, "sys", 18 * dp, top + sp(48), Metro.TITLE, MetroShade.light, Metro.TEXT, Paint.Align.LEFT, false, true);
            String model = Build.MODEL.toLowerCase(Locale.ROOT).replace(' ', '-');
            txt(c, "tn@" + model + ":~$ sys --live", 20 * dp, top + sp(48) + 24 * dp, 11, l.mono, Metro.ACCENT, Paint.Align.LEFT, false, false);
            if ((SystemClock.uptimeMillis() / 530) % 2 == 0) {        // blinking block cursor
                p.setTypeface(l.mono); p.setTextSize(sp(11));
                float cx = 20 * dp + p.measureText("tn@" + model + ":~$ sys --live ");
                p.setColor(Metro.ACCENT); c.drawRect(cx, top + sp(48) + 14 * dp, cx + 7 * dp, top + sp(48) + 26 * dp, p);
            }
            rowY.clear();
            HudRenderer.Data d = HudBus.data;
            float y = top + sp(48) + 44 * dp;
            if (d == null) txt(c, "waiting for the HUD\u2026", 20 * dp, y + 20 * dp, 14, l.mono, Metro.DIM, Paint.Align.LEFT, false, false);
            else {
                int bc = d.charging ? Metro.GREEN : d.battery <= 15 ? Metro.RED : d.battery <= 30 ? Metro.ORANGE : Metro.GREEN;
                row(c, y, K_BATT, "BATTERY", d.battery + "%" + (d.charging ? " +" : ""), (d.voltMv > 0 ? String.format(Locale.US, "%.2f V", d.voltMv / 1000f) : "")
                        + (Float.isNaN(d.tempC) ? "" : String.format(Locale.US, " \u00B7 %.0f\u00B0", d.tempC)), d.battery / 100f, bc, null); y += 66 * dp;
                row(c, y, K_POWER, "POWER", Float.isNaN(d.pwrW) ? "--" : String.format(Locale.US, "%.1f W", d.pwrW), d.pwrIn ? "in" : "out",
                        Float.isNaN(d.pwrW) ? 0 : d.pwrW / 12f, Metro.ACCENT, null); y += 66 * dp;
                row(c, y, K_RAM, "MEMORY", d.ramTotal > 0 ? String.format(Locale.US, "%.0f%%", d.ramPct) : "--", d.ramAvail >= 0 ? gb(d.ramAvail) + " free \u00b7 tap: clear" : "",
                        d.ramPct / 100f, d.ramPct > 85 ? Metro.RED : 0xFF7AA2F7, null); y += 66 * dp;
                row(c, y, K_DISK, "STORAGE", gb(d.free) + " free", "of " + gb(d.total), d.total > 0 ? 1f - d.free / (float) d.total : 0, Metro.PURPLE, null); y += 66 * dp;
                // network: sparkline of download speed
                String net = d.net == null ? "--" : d.net.toLowerCase(Locale.ROOT) + (d.carrier != null ? " \u00B7 " + d.carrier.toLowerCase(Locale.getDefault()) : "") + (d.vpn ? " \u00B7 vpn" : "");
                rowY.add(new float[]{y, y + 66 * dp, K_NET});
                txt(c, "NETWORK", 20 * dp, y + 16 * dp, 10, l.mono, Metro.DIM, Paint.Align.LEFT, true, false);
                long[] nt = Ops.netToday(l);                         // and the data used today
                txt(c, "\u2193 " + rate(d.rxBps) + "  \u2191 " + rate(d.txBps) + (nt == null ? "" : " \u00b7 today " + Ops.bytes(nt[0] + nt[1]).toLowerCase(Locale.ROOT)), getWidth() - 20 * dp, y + 16 * dp, 10, l.mono, Metro.SUB, Paint.Align.RIGHT, false, false);
                txt(c, dec(net), 20 * dp, y + 16 * dp + sp(26), fit(net, 20, (getWidth() - 40 * dp) * 0.52f - 10 * dp), MetroShade.light, Metro.TEXT, Paint.Align.LEFT, false, true);
                spark(c, 20 * dp + (getWidth() - 40 * dp) * 0.52f, y + 26 * dp, (getWidth() - 40 * dp) * 0.48f, 22 * dp, d.hRx, d.hLen, d.hHead, Metro.ACCENT);
                p.setColor(0xFF15161E); c.drawRect(20 * dp, y + 66 * dp - 1, getWidth() - 20 * dp, y + 66 * dp, p);
                y += 66 * dp;
                String bt = d.btN > 0 ? d.btN + (d.btN == 1 ? " device" : " devices") : (d.btState != null && d.btState.toLowerCase(Locale.ROOT).contains("off") ? "off" : "none");
                String btSub = d.btN > 0 && d.btName[0] != null ? d.btName[0].toLowerCase(Locale.getDefault()) + (d.btLvl[0] >= 0 ? " " + d.btLvl[0] + "%" : "") : "";
                row(c, y, K_BT, "BLUETOOTH", bt, btSub, d.btN > 0 && d.btLvl[0] >= 0 ? d.btLvl[0] / 100f : -1, 0xFF7AA2F7, null); y += 66 * dp;
                row(c, y, K_UP, "UPTIME", d.uptimeMs > 0 ? dur(d.uptimeMs) : "--", d.unlocks + " unlocks \u00B7 " + (d.steps < 0 ? "--" : d.steps) + " steps", -1, 0, null); y += 66 * dp;
                String os = d.os == null ? "--" : d.os.toLowerCase(Locale.ROOT).replace("android ", "android ");
                row(c, y, K_OS, "SYSTEM", os, d.patch != null ? "patch " + d.patch : "", -1, 0, null); y += 66 * dp;
                // security posture (Ops): the open issues, or secure and what is in force; tap: the phone's security page
                Ops.Sec sec = Ops.security(l, d);
                int ni = sec.issues.size();
                row(c, y, K_SEC, "SECURITY", ni == 0 ? "secure" : ni + (ni == 1 ? " open issue" : " open issues"),
                        (ni == 0 ? android.text.TextUtils.join(" \u00b7 ", sec.fine) : sec.issues.get(0) + (ni > 1 ? " +" + (ni - 1) : "")).toLowerCase(Locale.ROOT),
                        -1, 0, null); y += 66 * dp;
                logRefresh();
                row(c, y, K_LOG, "LOG", logLast.isEmpty() ? "--" : logLast, logN + " today", -1, 0, null); y += 66 * dp;
                if (Ask.on(l)) {                                     // Ask's cost: loaded or not, and what the last answer took
                    String sp = Ask.speed();
                    row(c, y, K_ASKSYS, "ASK", Ask.conn != null ? "loaded" : "asleep", sp == null ? "no answer yet" : sp.toLowerCase(Locale.ROOT), -1, 0, null); y += 66 * dp;
                }
            }
            // ---- deeper views: hardware health and the 24 h replay (the readouts above are the live state)
            y += 14 * dp;
            String[][] deep = {{"diagnostics \u203A", "battery wear \u00b7 cameras \u00b7 sensors \u00b7 display"}, {"replay \u203A", "the last 24 h"}};
            for (int k = 0; k < 2; k++) {
                rowY.add(new float[]{y - 22 * dp, y + 22 * dp, k == 0 ? K_DOC : K_BD});
                txt(c, deep[k][0], 20 * dp, y, 20, MetroShade.light, Metro.TEXT, Paint.Align.LEFT, false, false);
                txt(c, deep[k][1], 20 * dp, y + 17 * dp, 11, l.mono, Metro.SUB, Paint.Align.LEFT, false, false);
                y += 52 * dp;
            }
            // ---- ps-style list of today's busiest apps
            loadTop();
            y += 18 * dp;
            txt(c, "$ top -d today", 20 * dp, y, 11, l.mono, Metro.ACCENT, Paint.Align.LEFT, false, false);
            y += 22 * dp;
            if (!usageOk) {
                rowY.add(new float[]{y - 16 * dp, y + 14 * dp, -1});
                txt(c, "grant usage access \u203A", 20 * dp, y, 13, l.mono, Metro.SUB, Paint.Align.LEFT, false, false);
                y += 30 * dp;
            } else {
                txt(c, "UID     APP                 TIME", 20 * dp, y, 10, l.mono, Metro.DIM, Paint.Align.LEFT, true, false);
                y += 20 * dp;
                long mx = topApps.isEmpty() ? 1 : Math.max(1, (Long) topApps.get(0)[2]);
                for (int i = 0; i < topApps.size(); i++) {
                    Object[] a = topApps.get(i);
                    rowY.add(new float[]{y - 16 * dp, y + 10 * dp, -100 - i});
                    String lab = (String) a[0];
                    if (lab.length() > 16) lab = lab.substring(0, 15) + "\u2026";
                    txt(c, String.format(Locale.US, "%-7d %-18s", (Integer) a[1], lab), 20 * dp, y, 12, l.mono, Metro.TEXT, Paint.Align.LEFT, false, false);
                    txt(c, dur((Long) a[2]), getWidth() - 20 * dp, y, 12, l.mono, Metro.SUB, Paint.Align.RIGHT, false, false);
                    p.setColor(Metro.accent(0x99));
                    c.drawRect(20 * dp, y + 5 * dp, 20 * dp + (getWidth() - 40 * dp) * (Long) a[2] / (float) mx, y + 7 * dp, p);
                    y += 28 * dp;
                }
                if (topApps.isEmpty()) { txt(c, "nothing over a minute yet", 20 * dp, y, 12, l.mono, Metro.DIM, Paint.Align.LEFT, false, false); y += 28 * dp; }
            }
            int want = Math.round(y + 40 * dp);
            if (Math.abs(want - contentH) > 4 * dp) { contentH = want; requestLayout(); }
            long since = SystemClock.uptimeMillis() - openedAt;
            boolean anim = moving; moving = false;
            if (isShown() && sysOpen) postDelayed(tick, anim || since < 500 ? 16 : 1000);
        }

        boolean closing; long downT; float ry0;

        /** how far the finger has moved towards the sheet's own edge (positive = closing) */
        float outward(MotionEvent e) { return sysSign() * (sysVert() ? e.getRawY() - ry0 : e.getRawX() - x0); }

        @Override public boolean onTouchEvent(MotionEvent e) {
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN: x0 = e.getRawX(); y0 = e.getY(); ry0 = e.getRawY(); downT = e.getEventTime(); closing = false; return true;
                case MotionEvent.ACTION_MOVE: {                     // drag towards the sheet's edge: it follows the finger out
                    float out = outward(e), cross = sysVert() ? e.getRawX() - x0 : e.getRawY() - ry0;
                    if (!closing && out > ViewConfiguration.get(getContext()).getScaledTouchSlop() * 1.5f && Math.abs(out) > 1.4f * Math.abs(cross)) {
                        closing = true; getParent().requestDisallowInterceptTouchEvent(true);
                    }
                    if (closing) sysProgress(1 - Math.max(0, out) / sysWidth());
                    return true;
                }
                case MotionEvent.ACTION_CANCEL: if (closing) { closing = false; openSys(); } return true;
                case MotionEvent.ACTION_UP: {
                    float dx = e.getRawX() - x0, dy = e.getY() - y0;
                    if (closing) {
                        closing = false;
                        float v = outward(e) / Math.max(1, e.getEventTime() - downT) * 1000f / dp;
                        if (sysFrac < 0.65f || v > 700) closeSys(); else openSys();
                        return true;
                    }
                    if (Math.hypot(dx, dy) < 16 * dp)
                        for (float[] r : rowY) if (y0 >= r[0] && y0 < r[1]) {
                            MetroFx.both(this, MetroFx.TICK);
                            int k = (int) r[2];
                            if (k == -1) startIntent(new Intent(android.provider.Settings.ACTION_USAGE_ACCESS_SETTINGS));
                            else if (k <= -100) {                   // a top app: open it
                                int i = -100 - k;
                                if (i < topApps.size()) openPkg((String) topApps.get(i)[3]);
                            } else if (k == K_RAM) clearMemory();
                            else if (k == K_LOG) showLog();
                            else if (k == K_ASKSYS) l.startActivity(AskAct.open(l, "text", null));
                            else if (k == K_DISK || k == K_NET || k == K_BATT || k == K_POWER || k == K_UP || k == K_BT) sysMenu(k);
                            else tap(k, null);
                            break;
                        }
                    return true;
                }
                default: return true;
            }
        }
    }

    // ---- the header's condition, the ticker and the view bar (Condition, Incidents)
    long sectorAt;
    int tickN, tickWhat;
    boolean tickerOff;
    final ArrayList<Object[]> tickItems = new ArrayList<Object[]>();

    /** the home's refresh: the date under the title, the header's condition and ticker, and the content itself */
    void homeRefresh(HudRenderer.Data d) {
        String ds = new java.text.SimpleDateFormat("EEE d MMM", Locale.UK).format(new java.util.Date()).toUpperCase(Locale.UK);
        sub.setText(ds + (d == null || d.wxCity == null ? "" : " \u00b7 " + d.wxCity.replace(" \u00B7 LIVE", "").toUpperCase(Locale.getDefault())));
        fillTray();
        hud(d);
        if (homeView != null) homeView.refresh(false);
    }

    /** the condition at the right of the readout, and the views' counts (at most every eight seconds) */
    void hud(HudRenderer.Data d) {
        if (cond != null) {
            Condition.State s = Condition.of(l, d);
            String ct = "COND " + s.level + " \u00b7 " + Condition.WORD[s.level];
            if (!ct.contentEquals(cond.getText())) { cond.setText(ct); cond.setTextColor(Condition.colour(s.level)); }    // a setText relays out the row: only when it changed
            int cv = HomeViews.of(l) == HomeViews.OPS && dialHome() ? View.INVISIBLE : View.VISIBLE;   // the OPS dial's hero is the condition
            if (cond.getVisibility() != cv) cond.setVisibility(cv);
        }
        if (ticker != null && tickerOff && sp.getBoolean("msTicker", true)) { view.removeCallbacks(tickerRun); view.post(tickerRun); }   // switched back on
        long now = SystemClock.uptimeMillis();
        if (sector != null && now - sectorAt > 8000) {
            sectorAt = now;
            autoView(d);
            int[] nb = new int[HomeViews.NAMES.length];
            for (int i = 0; i < nb.length; i++) nb[i] = HomeViews.badge(l, d, i);
            if (!java.util.Arrays.equals(nb, homeBadge)) { homeBadge = nb; sector.invalidate(); }
        }
    }

    /** Views follow the situation (pref homeAuto): FOCUS in a busy calendar block or a focus session, OPS when the phone's
     *  condition is 2 or worse, WORLD when out (a fix from the last half hour, at no named place), else NOW. Never under
     *  the finger (a minute after the last touch), and a view picked by hand holds for 30 minutes. */
    void autoView(HudRenderer.Data d) {
        long t = System.currentTimeMillis();
        if (!sp.getBoolean("homeAuto", true) || t - viewManualAt < 30 * 60000L || SystemClock.uptimeMillis() - touchAt < 60000) return;
        int want = situView(d);
        if (want != HomeViews.of(l)) showView(want);
    }

    int situView(HudRenderer.Data d) {
        if (Moments.focusing(l) || FocusTimer.running(l) || Moments.busyNow(l) != null) return HomeViews.FOCUS;
        if (Condition.of(l, d).level <= 2) return HomeViews.OPS;
        android.location.Location f = Places.fix;
        if (f != null && System.currentTimeMillis() - f.getTime() < 30 * 60000L && Places.nowAt == null && Places.at(l, f) == null) return HomeViews.WORLD;
        return HomeViews.NOW;
    }

    void showCondition() {
        Condition.State s = Condition.of(l, HudBus.data);
        ArrayList<String> rows = new ArrayList<String>(s.why);
        if (rows.isEmpty()) rows.add("nothing needs a look");
        l.glass().list("condition " + s.level + " \u00b7 " + Condition.WORD[s.level].toLowerCase(Locale.ROOT), rows.toArray(new String[0]), -1, new Glass.Pick() { public void on(int w) { } }).show();
    }

    /** the ticker line: one thing at a time every five seconds, only while start is on screen */
    final Runnable tickerRun = new Runnable() { public void run() {
        if (view == null || ticker == null || view.getWindowVisibility() != View.VISIBLE) return;      // not on screen: stops until the window shows again
        if (!sp.getBoolean("msTicker", true)) { ticker.setVisibility(View.GONE); tickerOff = true; return; }
        tickerOff = false;
        tickerStep();
        ticker.setVisibility(tickItems.isEmpty() ? View.GONE : View.VISIBLE);   // nothing the view doesn't show already: no line
        view.postDelayed(this, 5000);
    } };

    /** whether the home's view on show already says ticker item k (0 next event, 1 rain, 2 chats, 3 the cell, 5 the sky):
     *  the ticker carries only what is outside the view */
    /** the home has the dial: the dial home, or the one home's hero */
    boolean dialHome() { int hs = sp.getInt("homeStyle", HOME_TIMELINE); return hs == HOME_DIAL || hs == HOME_ONE; }

    boolean inView(int k) {
        int v = HomeViews.of(l), hs = sp.getInt("homeStyle", HOME_TIMELINE);
        boolean tl = hs != HOME_TERMINAL && hs != HOME_DIAL && hs != HOME_ONE;   // the one home has the terminal's rows in its dock
        switch (k) {
            case 0: return v == HomeViews.NOW || v == HomeViews.FOCUS;
            case 1: return v == HomeViews.NOW || v == HomeViews.WORLD;
            case 2: return v == HomeViews.NOW || v == HomeViews.OPS || (v == HomeViews.FOCUS && !tl);
            case 3: return v == HomeViews.OPS || (v == HomeViews.NOW && !tl);
            case 5: return v == HomeViews.WORLD || (v == HomeViews.NOW && dialHome());
            default: return false;
        }
    }

    /** the ticker's next item; the condition is the header's own (COND), so it isn't here */
    void tickerStep() {
        HudRenderer.Data d = HudBus.data;
        long now = System.currentTimeMillis();
        tickItems.clear();
        if (!inView(0) && d != null && d.calN > 0 && d.calB[0] > now) tickItems.add(new Object[]{"NEXT " + Day.hm(d.calB[0]) + " " + (d.calT[0] == null ? "" : d.calT[0]) + " \u00b7 IN " + Ops.dur(d.calB[0] - now).toUpperCase(Locale.ROOT), 0});
        if (!inView(1) && Sky.rain != null && Sky.rain[0] > now) tickItems.add(new Object[]{"RAIN IN " + Ops.dur(Sky.rain[0] - now).toUpperCase(Locale.ROOT), 1});
        int w = Ops.waiting().size();
        if (!inView(2) && w > 0) tickItems.add(new Object[]{w + (w == 1 ? " CHAT WAITING" : " CHATS WAITING"), 2});
        if (!inView(3) && d != null) {
            if (d.charging) tickItems.add(new Object[]{"CHARGING " + d.battery + "%" + (d.fullInMs > 0 ? " \u00b7 FULL IN " + Ops.dur(d.fullInMs).toUpperCase(Locale.ROOT) : ""), 3});
            else if (d.battery <= 40) tickItems.add(new Object[]{"CELL " + d.battery + "%", 3});
        }
        if (!inView(5) && d != null && d.wxCity != null && !Float.isNaN(d.wxTemp)) tickItems.add(new Object[]{"SKY " + Math.round(d.wxTemp) + "\u00b0 " + d.wxCity.replace(" \u00b7 LIVE", "").toUpperCase(Locale.getDefault()), 5});
        if (tickItems.isEmpty()) return;
        tickN = (tickN + 1) % tickItems.size();
        Object[] it = tickItems.get(tickN);
        tickWhat = (Integer) it[1];
        Metro.decode(ticker, (String) it[0], 0);
    }

    /** the ticker tapped: what it shows, opened */
    void tickerOpen() {
        switch (tickWhat) {
            case 0: startIntent(new Intent(Intent.ACTION_VIEW, android.provider.CalendarContract.CONTENT_URI.buildUpon().appendPath("time").appendPath(String.valueOf(System.currentTimeMillis())).build())); break;
            case 1: case 5: setHomeView(HomeViews.WORLD); break;
            case 2: setHomeView(HomeViews.OPS); break;
            case 3: openSys(); break;
            case 4: showCondition(); break;
            default: tickerStep();
        }
    }

    /** the view bar: the home's views numbered ("01 NOW 02 WORLD 2"), the one showing bright, the count after a name being
     *  the things in it that want a look (red on OPS and WORLD); a tap shows that view */
    final class SectorBar extends View {
        final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        final ArrayList<float[]> zones = new ArrayList<float[]>();
        SectorBar(Context c) { super(c); p.setTypeface(l.mono); }

        @Override protected void onDraw(Canvas c) {
            zones.clear();
            p.setTextSize(10 * sd);
            p.setStyle(Paint.Style.FILL);
            float x = 0, y = getHeight() * 0.62f;
            int cur = HomeViews.of(l);
            for (int i = 0; i < HomeViews.NAMES.length; i++) {
                String s = String.format(Locale.US, "%02d ", i + 1) + HomeViews.NAMES[i];
                int n = i < homeBadge.length ? homeBadge[i] : 0;
                float w = p.measureText(s), cw = n > 0 ? p.measureText(" " + n) : 0;
                if (x + w + cw > getWidth()) break;
                p.setColor(i == cur ? Metro.ACCENT : Metro.DIM); c.drawText(s, x, y, p);
                if (n > 0) { p.setColor(i == HomeViews.OPS || i == HomeViews.WORLD ? Metro.RED : Metro.ACCENT); c.drawText(" " + n, x + w, y, p); }
                if (i == cur) { p.setColor(Metro.ACCENT); c.drawRect(x, y + 4 * dp, x + w, y + 5 * dp, p); }
                zones.add(new float[]{x, x + w + cw + 10 * dp, i});
                x += w + cw + 18 * dp;
            }
        }

        @Override public boolean onTouchEvent(MotionEvent e) {
            if (e.getActionMasked() == MotionEvent.ACTION_UP) for (float[] z : zones) if (e.getX() >= z[0] && e.getX() < z[1]) {
                performHapticFeedback(1);
                setHomeView((int) z[2]);
            }
            return true;
        }
    }

    /** the sys sheet's LOG row tapped: the newest incidents and today's calls */
    void showLog() {
        ArrayList<String> L = Incidents.lines(l, 40);
        if (L.isEmpty()) L.add("nothing logged yet");
        l.glass().list("incident log", L.toArray(new String[0]), -1, new Glass.Pick() { public void on(int w) { } }).show();
    }


    /** a sys row tapped: what can be done about it on the spot (storage: clear caches; network: Private DNS, the panel, VPN settings;
     *  battery and power: battery saver, battery usage). Without Shizuku or the secure-settings grant, Android's own page opens. */
    void sysMenu(final int k) {
        final ArrayList<String> items = new ArrayList<String>();
        final ArrayList<Runnable> acts = new ArrayList<Runnable>();
        String title;
        if (k == K_DISK) {
            title = "storage";
            items.add("clear caches"); acts.add(new Runnable() { public void run() { clearCaches(); } });
            items.add("storage settings"); acts.add(new Runnable() { public void run() { startIntent(new Intent(android.provider.Settings.ACTION_INTERNAL_STORAGE_SETTINGS)); } });
        } else if (k == K_NET) {
            title = "network";
            final String host = android.provider.Settings.Global.getString(l.getContentResolver(), "private_dns_specifier");
            final boolean dns = "hostname".equals(android.provider.Settings.Global.getString(l.getContentResolver(), "private_dns_mode"));
            if (host != null && !host.isEmpty()) { items.add("private dns " + (dns ? "off" : "on") + " \u00b7 " + host); acts.add(new Runnable() { public void run() {
                String to = dns ? "off" : "hostname";
                if (Toggles.canSecure(l)) android.provider.Settings.Global.putString(l.getContentResolver(), "private_dns_mode", to);
                else if (Priv.ready()) Priv.runAsync("settings put global private_dns_mode " + to, null);
                else { startIntent(new Intent(android.provider.Settings.ACTION_WIRELESS_SETTINGS)); return; }
                Metro.toast(l, "Private DNS " + (dns ? "off" : "on"));
            } }); }
            items.add("internet panel"); acts.add(new Runnable() { public void run() { startIntent(new Intent("android.settings.panel.action.INTERNET_CONNECTIVITY")); } });
            items.add("vpn settings"); acts.add(new Runnable() { public void run() { startIntent(new Intent("android.settings.VPN_SETTINGS")); } });
        } else if (k == K_UP) {
            title = "uptime";
            items.add("restart"); acts.add(new Runnable() { public void run() { power("restart the phone?", "svc power reboot"); } });
            items.add("power off"); acts.add(new Runnable() { public void run() { power("power the phone off?", "svc power shutdown"); } });
            items.add("steps \u00b7 health"); acts.add(new Runnable() { public void run() {
                if (byPkg("com.sec.android.app.shealth") != null) openPkg("com.sec.android.app.shealth");
                else startIntent(new Intent("androidx.health.ACTION_HEALTH_CONNECT_SETTINGS"));
            } });
            items.add("device info"); acts.add(new Runnable() { public void run() { startIntent(new Intent(android.provider.Settings.ACTION_DEVICE_INFO_SETTINGS)); } });
        } else if (k == K_BT) {
            title = "bluetooth";
            final boolean on = android.provider.Settings.Global.getInt(l.getContentResolver(), "bluetooth_on", 0) == 1;
            items.add("bluetooth " + (on ? "off" : "on")); acts.add(new Runnable() { public void run() {
                if (Priv.ready()) { Priv.runAsync("svc bluetooth " + (on ? "disable" : "enable"), null); Metro.toast(l, "Bluetooth " + (on ? "off" : "on")); }
                else startIntent(new Intent(android.provider.Settings.ACTION_BLUETOOTH_SETTINGS));   // Android won't let an app switch it
            } });
            items.add("bluetooth settings"); acts.add(new Runnable() { public void run() { startIntent(new Intent(android.provider.Settings.ACTION_BLUETOOTH_SETTINGS)); } });
        } else {
            title = "battery";
            final boolean on = Toggles.saver(l);
            items.add("battery saver " + (on ? "off" : "on")); acts.add(new Runnable() { public void run() {
                if (Toggles.canSecure(l)) Toggles.setSaver(l, !on);
                else if (Priv.ready()) Priv.runAsync("settings put global low_power " + (on ? 0 : 1), null);
                else { startIntent(new Intent(android.provider.Settings.ACTION_BATTERY_SAVER_SETTINGS)); return; }
                Metro.toast(l, "Battery saver " + (on ? "off" : "on"));
            } });
            items.add("battery usage"); acts.add(new Runnable() { public void run() { startIntent(new Intent(Intent.ACTION_POWER_USAGE_SUMMARY)); } });
        }
        l.glass().list(title, items.toArray(new String[0]), -1, new Glass.Pick() { public void on(int w) { acts.get(w).run(); } }).show();
    }

    /** restart or power off: asked first, and only with Shizuku (a shell command; an app can't do it itself) */
    void power(String ask, final String cmd) {
        if (!Priv.ready()) { Metro.toast(l, "Needs Shizuku"); return; }
        l.glass().list(ask, new String[]{"yes", "cancel"}, -1, new Glass.Pick() { public void on(int w) { if (w == 0) Priv.runAsync(cmd, null); } }).show();
    }

    /** storage: with Shizuku `pm trim-caches` asks Android for the space back (every app's cache that can go); else Android's own
     *  clear-caches dialog. The toast says how much came free. */
    void clearCaches() {
        if (!Priv.ready()) { startIntent(new Intent("android.os.storage.action.CLEAR_APP_CACHE")); return; }
        final String dir = android.os.Environment.getDataDirectory().getPath();
        final long before = new android.os.StatFs(dir).getAvailableBytes();
        Metro.toast(l, "Clearing caches\u2026");
        Priv.runAsync("pm trim-caches 999G", new Runnable() { public void run() {
            final long got = new android.os.StatFs(dir).getAvailableBytes() - before;
            l.runOnUiThread(new Runnable() { public void run() { Metro.toast(l, got > 1048576 ? "Caches cleared: " + String.format(Locale.US, "%.0f", got / 1048576.0) + " MB freed" : "Caches were already small"); } });
        } });
    }

    // ================================================================== data shards: new notifications drop in at the top
    //  Typewriter text in a chamfered black card; tap opens it, swipe up collects it (it stays in the feed), swipe sideways
    //  clears it. Leaves by itself after 6 s. Only while start is on screen (pref msShards).
    ShardView shard;
    long shardSeen = -1;

    /** start's shards come from the state pushes; when the pull-down service shows shards over every app (system
     *  pop-ups off), it shows them here too, so start stays out of it */
    void shards() {
        long newest = 0; int pick = -1;
        for (int i = 0; i < Link.nWhen.length && i < Link.nKey.length; i++) if (Link.nWhen[i] > newest) { newest = Link.nWhen[i]; pick = i; }
        boolean fresh = shardSeen >= 0 && newest > shardSeen;
        shardSeen = Math.max(shardSeen, newest);
        if (!fresh || pick < 0 || !sp.getBoolean("msShards", true) || view.getVisibility() != View.VISIBLE || !l.hasWindowFocus()) return;
        if (ShadeService.popsActive(l)) return;
        if (System.currentTimeMillis() - newest > 120000) return;  // an old one posted again
        String title = pick < Link.nTitle.length ? Link.nTitle[pick] : "", body = pick < Link.nText.length ? Link.nText[pick] : "";
        if (title.isEmpty() && body.isEmpty()) return;
        ShardView sv = new ShardView(l, shardHost, Link.nKey[pick], pick < Link.nApp.length ? Link.nApp[pick] : "", title, body, newest,
                pick < Link.nReply.length && Link.nReply[pick]);
        sv.col = ShardView.appColour(l, pick < Link.nPkg.length ? Link.nPkg[pick] : null);
        showShard(sv);
    }

    void showShard(ShardView s) {
        if (shard != null) view.removeView(shard);
        shard = s;
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, s.heightPx(), Gravity.TOP);
        lp.leftMargin = px(12); lp.rightMargin = px(12); lp.topMargin = px(6);
        view.addView(s, lp);
        s.drop();
    }

    final ShardView.Host shardHost = new ShardView.Host() {
        public void open(ShardView s) { for (int i = 0; i < Link.nKey.length; i++) if (s.key.equals(Link.nKey[i])) { openNote(i); break; } }
        public void clear(ShardView s) { if (!"breach".equals(s.key)) Link.send(l, "dismiss", s.key, 0); }
        public void reply(ShardView s, String text) { Link.reply(l, s.key, text); MetroFx.pattern(l, MetroFx.SENT); }
        public void gone(ShardView s) { view.removeView(s); if (shard == s) shard = null; }
    };

    /** breach log (BreachAdmin): failed unlock attempts since the last unlock, once, as a red shard */
    void breach() {
        int n = sp.getInt("brPendN", 0);
        if (n == 0) return;
        long at = sp.getLong("brPendAt", 0);
        sp.edit().remove("brPendN").remove("brPendAt").apply();
        ShardView s = new ShardView(l, shardHost, "breach", "FAILED UNLOCKS", n + " failed unlock attempt" + (n == 1 ? "" : "s"),
                "Last at " + Days.hm(at) + ". PIN, pattern or password only; fingerprint and face misses aren't counted.", at, false);
        s.col = Metro.RED;
        showShard(s);
        MetroFx.pattern(l, MetroFx.BREACH);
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
