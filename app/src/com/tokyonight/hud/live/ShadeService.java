package com.tokyonight.hud.live;

import android.accessibilityservice.AccessibilityService;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.PixelFormat;
import android.graphics.Typeface;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.view.accessibility.AccessibilityEvent;
import android.widget.FrameLayout;

/**
 * Optional pull-down over any app. An accessibility service is the one kind of ordinary app allowed to draw over
 * the status bar (TYPE_ACCESSIBILITY_OVERLAY); it puts a thin, invisible strip over part of the status bar and,
 * on a tap there, shows the HUD panel (Shade) as a full-screen overlay. A swipe down still opens Android's own
 * shade: One UI's status bar watches that gesture itself and takes it over (the strip only sees a cancel), so the
 * tap is the trigger; a downward drag counts too where the system leaves it alone (e.g. with its shade open). The service reads no screen content and reacts to no accessibility events.
 *
 * Prefs: shOn (strip on), shEdge (0 left half, 1 full width, 2 right half), shShow (tint the strip to see where it is).
 *
 * Since Android 11 an overlay window is laid out below the status bar unless it opts out of fitting the system
 * bars, and the camera cutout is excluded unless asked for; coverBars() does both, or the strip would sit just under
 * the status bar while Android's own shade kept the real top edge.
 */
public class ShadeService extends AccessibilityService {
    static final int TYPE_OVERLAY = 2032;                         // WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY
    static ShadeService instance;

    WindowManager wm;
    SharedPreferences sp;
    Typeface mono;
    View strip;
    FrameLayout win;
    Shade shade;
    PanelBox box;
    View sideStrip;                                                // swipe in from the left or right edge (shSide 2 / 3)
    float dp;

    final Link.Listener linkL = new Link.Listener() { public void onLink() { if (shade != null) shade.fill(); if (bar != null) bar.invalidate(); } };
    final SharedPreferences.OnSharedPreferenceChangeListener prefL = new SharedPreferences.OnSharedPreferenceChangeListener() {
        public void onSharedPreferenceChanged(SharedPreferences s, String k) {
            if ("shOn".equals(k) || "shEdge".equals(k) || "shShow".equals(k) || "shSide".equals(k)) { addStrip(); addBar(); }
            if ("sbOn".equals(k)) addBar();
            if ("wtTouch".equals(k) && !Watch.touchOn(s)) timeTouch(false);
            if ("flFlip".equals(k)) { if (s.getBoolean("flFlip", true)) Flow.startFlip(ShadeService.this); else Flow.stopFlip(ShadeService.this); }
            if (k != null && (k.startsWith("tk") || "shOn".equals(k))) { Priv.takeovers(ShadeService.this); edgeSwipe(); if ("tkShade".equals(k)) addStrip(); }
        }
    };

    @Override protected void onServiceConnected() {
        Devices.start(this);                                       // device batteries, last seen, carry check
        Fences.arm(this);                                          // arrivals and departures as they happen
        Situ.watchSteps(this, true);                               // step cadence for the walking / running lock screen
        instance = this;
        wm = (WindowManager) getSystemService(Context.WINDOW_SERVICE);
        sp = Prefs.of(this);
        dp = getResources().getDisplayMetrics().density;
        try { mono = Typeface.createFromAsset(getAssets(), "JetBrainsMono-Regular.ttf"); } catch (Exception e) { mono = Typeface.MONOSPACE; }
        sp.registerOnSharedPreferenceChangeListener(prefL);
        Link.listen(linkL, true);
        addStrip();
        android.content.IntentFilter f = new android.content.IntentFilter();
        f.addAction(Intent.ACTION_SCREEN_ON); f.addAction(Intent.ACTION_SCREEN_OFF); f.addAction(Intent.ACTION_USER_PRESENT);
        registerReceiver(screenRx, f);
        Care.installCrashLog(this);                               // a crash is kept for Diagnostics
        Senses.startPocket(this);
        Senses.startPickup(this, new Runnable() { public void run() {   // picked up: now and the app list's guesses get ready before the unlock
            if (sp.getBoolean("lkPeek", true)) { MetroLock.peekAt = android.os.SystemClock.uptimeMillis(); MetroLock.kickNow(); }   // the newest notification drops in
            final MetroStart ms = MetroStart.self;
            if (ms != null && ms.grid != null) ms.grid.post(new Runnable() { public void run() { try { ms.recompose(); } catch (Throwable ignored) { } } });
        } });
        lockLayer();
        android.content.IntentFilter g = new android.content.IntentFilter();   // daemon triggers
        g.addAction(Intent.ACTION_POWER_CONNECTED); g.addAction(Intent.ACTION_POWER_DISCONNECTED); g.addAction("android.net.conn.CONNECTIVITY_CHANGE");
        g.addAction(android.telephony.TelephonyManager.ACTION_PHONE_STATE_CHANGED);   // holo call
        registerReceiver(daemonRx, g);
        android.content.IntentFilter pk = new android.content.IntentFilter(Intent.ACTION_PACKAGE_ADDED);   // the incident log: apps installed, updated and removed
        pk.addAction(Intent.ACTION_PACKAGE_REMOVED); pk.addAction(Intent.ACTION_PACKAGE_REPLACED); pk.addDataScheme("package");
        registerReceiver(packageRx, pk);
        daemonH.postDelayed(daemonTick, 60000);
        addFullDetector();
        addBar();
        Priv.app = getApplicationContext();
        Priv.listeners.add(privL);
        Priv.takeovers(this);
        edgeSwipe();
    }

    final Runnable privL = new Runnable() { public void run() { hh.post(new Runnable() { public void run() { Priv.takeovers(ShadeService.this); edgeSwipe(); } }); } };

    // ---- swipe up and hold from the bottom: TN-HUD's switcher (takeover tkSwipe, Shizuku)
    EdgeSwipe swipe;

    void edgeSwipe() {
        boolean want = sp.getBoolean("tkSwipe", false) && Priv.ready();
        if (swipe == null) swipe = new EdgeSwipe(this);
        if (want && !swipe.running()) swipe.start();
        else if (!want && swipe.running()) swipe.stop();
    }

    // ---- time by touch (pref wtTouch, Shizuku): volume down twice with the screen off buzzes the time; keys read only while it is off
    Watch.Touch touch;
    void timeTouch(boolean off) {
        if (touch == null) touch = new Watch.Touch(this);
        if (off && Watch.touchOn(sp) && Priv.ready()) touch.start(); else touch.stop();
    }

    // ---- HUD status bar (pref sbOn): HudBar over One UI's status bar, above the pull-down strip, taking no touches
    HudBar bar;
    final android.content.BroadcastReceiver barRx = new android.content.BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) {
            if (bar != null) bar.refresh();
            String a = i.getAction();
            if (android.media.AudioManager.RINGER_MODE_CHANGED_ACTION.equals(a)) {
                android.media.AudioManager am = (android.media.AudioManager) getSystemService(Context.AUDIO_SERVICE);
                if (am != null) { Habits.ringer(ShadeService.this, am.getRingerMode()); Spots.ringerChanged(ShadeService.this, am.getRingerMode()); }   // learnt quiet routines; a place's learnt ringer
            } else if (Intent.ACTION_TIME_TICK.equals(a)) {
                final Context cx = ShadeService.this;               // each minute task timed (CPU), for Insights › Phone
                // the minute tasks on their own thread (tnhud-minute), not the main thread that draws: they used to take
                // most of TN-HUD's main-thread CPU and made frames late; what shows a card stays here
                minuteH().post(new Runnable() { public void run() {
                Cost.run(cx, "quiet routines", new Runnable() { public void run() { Habits.routineTick(cx); } });
                Cost.run(cx, "paths and climbing", new Runnable() { public void run() { Tracker.tick(cx); TurnBack.tick(cx); AutoFlight.tick(cx); Below.flight(cx); Signal.tick(cx); if (((android.os.PowerManager) cx.getSystemService(POWER_SERVICE)).isInteractive()) Rooms.tick(cx); } });
                Cost.run(cx, "self-healing", new Runnable() { public void run() { Care.heal(cx); } });
                Cost.run(cx, "signal", new Runnable() { public void run() { Senses.signal(cx); } });
                Cost.run(cx, "rain, warnings, planes", new Runnable() { public void run() { Sky.tick(cx); } });
                Cost.run(cx, "daylight, floors, rhythm", new Runnable() { public void run() { Body.tick(cx); } });
                Cost.run(cx, "explorer, stories, gigs", new Runnable() { public void run() { Explore.tick(cx); Geotag.log(cx); Stories.tick(cx); Season.tick(cx); if (System.currentTimeMillis() / 60000 % 10 == 0) Gigs.tick(cx); } });
                Cost.run(cx, "places", new Runnable() { public void run() { Life.dwell(cx); } });
                Cost.run(cx, "commute", new Runnable() { public void run() { Commute.tick(cx); } });
                if (System.currentTimeMillis() / 60000 % 5 == 2) Cost.run(cx, "arrivals", new Runnable() { public void run() { Places.track(cx); } });   // arrivals without start on screen
                if (System.currentTimeMillis() / 60000 % 10 == 5) Cost.run(cx, "cell towers", new Runnable() { public void run() { Senses.learnCells(cx); } });
                if (System.currentTimeMillis() / 60000 % 10 == 0) Cost.run(cx, "Wi-Fi places", new Runnable() { public void run() { Flow.learnWifi(cx); } });
                Cost.run(cx, "Health Connect", new Runnable() { public void run() { Health.refresh(cx); } });
                } });
                Flow.startFlip(ShadeService.this);
                android.app.KeyguardManager km0 = (android.app.KeyguardManager) getSystemService(Context.KEYGUARD_SERVICE);
                if (km0 == null || !km0.isKeyguardLocked()) {
                    String[] hl = Flow.release(ShadeService.this, screenBack); screenBack = false;
                    if (hl != null) pop(new Intent().putExtra("key", "tnhud:held").putExtra("pkg", getPackageName()).putExtra("app", "TN-HUD")
                            .putExtra("title", hl[0]).putExtra("text", hl[1]).putExtra("when", System.currentTimeMillis()).putExtra("clear", true).putExtra("reply", false));
                }
                String[] sc = Habits.scroll(ShadeService.this);
                if (sc != null) {                                    // a nudge as a card over the app
                    Intent pi = new Intent().putExtra("key", "tnhud:scroll").putExtra("pkg", getPackageName()).putExtra("app", "TN-HUD")
                            .putExtra("title", sc[0]).putExtra("text", sc[1]).putExtra("when", System.currentTimeMillis()).putExtra("clear", true).putExtra("reply", false);
                    pop(pi);
                }
            }
        }
    };
    android.os.Handler minuteH;
    /** the minute tasks' thread, background priority, started on first use */
    android.os.Handler minuteH() {
        if (minuteH == null) {
            android.os.HandlerThread t = new android.os.HandlerThread("tnhud-minute", android.os.Process.THREAD_PRIORITY_BACKGROUND);
            t.start();
            minuteH = new android.os.Handler(t.getLooper());
        }
        return minuteH;
    }

    final Runnable barTick = new Runnable() { public void run() {   // a fallback: barRx (battery, ringer, Do Not Disturb, network, calls, the minute) and Link's updates already refresh the bar
        if (bar == null) return;
        android.os.PowerManager pm = (android.os.PowerManager) getSystemService(Context.POWER_SERVICE);
        if (pm == null || pm.isInteractive()) bar.refresh();           // a dozen binder calls: every 30 s, not every 3 (the data rate that wanted it is gone)
        hh.postDelayed(this, pm != null && !pm.isInteractive() ? 120000 : 30000);
    } };

    void addBar() {
        if (bar != null) { try { wm.removeView(bar); } catch (Throwable ignored) { } try { unregisterReceiver(barRx); } catch (Throwable ignored) { } hh.removeCallbacks(barTick); bar = null; }
        if (!sp.getBoolean("sbOn", true)) return;
        bar = new HudBar(this);
        int h = statusBarHeight();
        WindowManager.LayoutParams lp = new WindowManager.LayoutParams(WindowManager.LayoutParams.MATCH_PARENT, h, TYPE_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.OPAQUE);
        lp.gravity = Gravity.TOP | Gravity.START;
        coverBars(lp);
        try { wm.addView(bar, lp); } catch (Throwable t) { bar = null; return; }
        android.content.IntentFilter f = new android.content.IntentFilter();
        f.addAction(Intent.ACTION_TIME_TICK); f.addAction(Intent.ACTION_BATTERY_CHANGED); f.addAction(android.media.AudioManager.RINGER_MODE_CHANGED_ACTION);
        f.addAction("android.app.action.INTERRUPTION_FILTER_CHANGED"); f.addAction("android.net.conn.CONNECTIVITY_CHANGE");
        f.addAction(android.telephony.TelephonyManager.ACTION_PHONE_STATE_CHANGED); f.addAction(Intent.ACTION_TIME_CHANGED);
        registerReceiver(barRx, f);
        bar.refresh();
        barVis();
        hh.postDelayed(barTick, 30000);
    }

    /** the bar steps aside while an app is fullscreen and while a HUD panel is open (the panel has its own clock and status) */
    static volatile boolean panelUp;
    void barVis() { if (bar != null) bar.setVisibility(fullscreen || panelUp || win != null ? View.GONE : View.VISIBLE); }
    static void panelShown(boolean up) { panelUp = up; ShadeService s = instance; if (s != null) s.barVis(); }

    // ---- app switcher (Switcher): over any app; from a sideways swipe on the pull-down strip or a launcher gesture
    Switcher switcher;

    /** an alarm, a timer or a ringtone is sounding (any app: the audio system's active players), or a call is ringing */
    static boolean ringing(Context c) {
        try {
            android.media.AudioManager am = (android.media.AudioManager) c.getSystemService(Context.AUDIO_SERVICE);
            for (android.media.AudioPlaybackConfiguration o : am.getActivePlaybackConfigurations()) {
                int u = o.getAudioAttributes().getUsage();
                if (u == android.media.AudioAttributes.USAGE_ALARM || u == android.media.AudioAttributes.USAGE_NOTIFICATION_RINGTONE) return true;
            }
        } catch (Throwable ignored) { }
        try {
            android.telephony.TelephonyManager tm = (android.telephony.TelephonyManager) c.getSystemService(Context.TELEPHONY_SERVICE);
            if (tm != null && tm.getCallState() == android.telephony.TelephonyManager.CALL_STATE_RINGING) return true;
        } catch (Throwable ignored) { }
        return false;
    }

    void showSwitcher() {
        if (switcher != null) return;
        android.app.KeyguardManager km = (android.app.KeyguardManager) getSystemService(Context.KEYGUARD_SERVICE);
        if (km != null && km.isKeyguardLocked()) return;          // locked: no apps on show (it would bypass the lock)
        if (ringing(this)) return;                                 // an alarm or a call is ringing: its own screen keeps every gesture
        Switcher s = new Switcher(this, new Switcher.Host() { public void close(Switcher v) { try { wm.removeView(v); } catch (Throwable ignored) { } if (switcher == v) switcher = null; } });
        WindowManager.LayoutParams lp = new WindowManager.LayoutParams(WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT, TYPE_OVERLAY,
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS, PixelFormat.TRANSLUCENT);
        lp.gravity = Gravity.TOP | Gravity.START;
        coverBars(lp);
        try { wm.addView(s, lp); switcher = s; s.requestFocus(); MetroFx.both(s, MetroFx.SHEET); } catch (Throwable ignored) { return; }
        final Switcher sw = s;
        App.backOn(s, new Runnable() { public void run() { if (switcher == sw) { try { wm.removeView(sw); } catch (Throwable ignored) { } switcher = null; } } });
    }

    // ---- shards over every app, in place of the system pop-up: on while system pop-ups are off
    //      (Settings.Global heads_up_notifications_enabled = 0) and pref popShards is on. TN-HUD Link sends each
    //      notification that would have popped up (LINK_POP); the lock screen shows its own shard, and fullscreen
    //      apps are left alone unless popFull is on.
    /**
     * After an update Android may mark the pull-down service as crashed and leave it unbound (no panel, no status bar,
     * no takeovers). With WRITE_SECURE_SETTINGS, switch it off and on again in the accessibility list so it binds anew.
     */
    static void rebind(final Context c) {
        new Thread(new Runnable() { public void run() { rebindSync(c); } }).start();
    }

    /** blocking: off, a second, on again (call from a worker thread) */
    static void rebindSync(final Context c) {
        if (instance != null || c.checkSelfPermission("android.permission.WRITE_SECURE_SETTINGS") != 0) return;
        final android.content.ContentResolver cr = c.getContentResolver();
        final String me = c.getPackageName() + "/" + ShadeService.class.getName();
        final String list = android.provider.Settings.Secure.getString(cr, "enabled_accessibility_services");
        if (list == null || !list.contains(me)) return;          // not switched on by the user: leave it
        StringBuilder rest = new StringBuilder();
        for (String s : list.split(":")) if (!s.isEmpty() && !s.equals(me)) { if (rest.length() > 0) rest.append(':'); rest.append(s); }
        android.provider.Settings.Secure.putString(cr, "enabled_accessibility_services", rest.toString());
        try { Thread.sleep(1000); } catch (InterruptedException ignored) { }
        android.provider.Settings.Secure.putString(cr, "enabled_accessibility_services", list);
    }

    static boolean popsActive(Context c) {
        if (instance == null || !Prefs.of(c).getBoolean("popShards", true)) return false;
        try { return android.provider.Settings.Global.getInt(c.getContentResolver(), "heads_up_notifications_enabled", 1) == 0; }
        catch (Throwable t) { return false; }
    }

    volatile boolean screenBack;                                  // the screen came on: a break for held pop-ups
    ShardView popView;
    final java.util.HashMap<String, Object[]> popData = new java.util.HashMap<String, Object[]>();   // key -> {PendingIntent, clearable}

    void pop(Intent i) {
        if (!popsActive(this)) return;
        android.app.KeyguardManager km = (android.app.KeyguardManager) getSystemService(Context.KEYGUARD_SERVICE);
        android.os.PowerManager pm = (android.os.PowerManager) getSystemService(Context.POWER_SERVICE);
        if ((km != null && km.isKeyguardLocked()) || (pm != null && !pm.isInteractive())) return;   // the lock screen has its own shard
        if (fullscreen && !sp.getBoolean("popFull", false)) return;
        String key = i.getStringExtra("key");
        if (key == null) return;
        if (Learn.quietSender(this, i.getStringExtra("pkg"))) return;   // you nearly always swipe these away: no pop-up
        if (Flow.hold(this, i)) return;                           // busy: it waits for the next break
        if (!i.getBooleanExtra("reply", false) && !key.startsWith("tnhud:") && Prefs.of(this).getBoolean("lnNoteLearn", true)
                && Habits.junk(this, i.getStringExtra("title") + " " + i.getStringExtra("text")) > 0.9f) return;   // its words say noise
        popData.clear();
        popData.put(key, new Object[]{i.getParcelableExtra("intent"), i.getBooleanExtra("clear", true), i.getStringExtra("pkg")});
        if (popView != null) { try { wm.removeView(popView); } catch (Throwable ignored) { } popView = null; }
        String[] smart = i.getStringArrayExtra("smart");
        if (smart != null && smart.length > 0) Moments.popSmart.put(key, smart); else Moments.popSmart.remove(key);
        ShardView s = new ShardView(this, popHost, key, i.getStringExtra("app"), i.getStringExtra("title"), i.getStringExtra("text"),
                i.getLongExtra("when", System.currentTimeMillis()), i.getBooleanExtra("reply", false));
        s.col = ShardView.appColour(this, i.getStringExtra("pkg"));
        int sw = getResources().getDisplayMetrics().widthPixels;
        WindowManager.LayoutParams lp = new WindowManager.LayoutParams(sw - Math.round(24 * dp), s.heightPx(), TYPE_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT);
        lp.gravity = Gravity.TOP | Gravity.START;
        lp.x = Math.round(12 * dp); lp.y = statusBarHeight() + Math.round(4 * dp);
        coverBars(lp);
        try { wm.addView(s, lp); popView = s; s.drop(); } catch (Throwable ignored) { }
    }

    final ShardView.Host popHost = new ShardView.Host() {
        public void open(ShardView s) {
            Object[] o = popData.get(s.key);
            try {
                android.app.PendingIntent pi = o == null ? null : (android.app.PendingIntent) o[0];
                if (o != null) Shade.open(ShadeService.this, o.length > 2 ? (String) o[2] : null, (Boolean) o[1], pi);
                if (o != null && (Boolean) o[1]) Link.send(ShadeService.this, "dismiss", s.key, 0);
            } catch (Throwable ignored) { }
        }
        public void clear(ShardView s) { Link.send(ShadeService.this, "dismiss", s.key, 0); }
        public void reply(ShardView s, String text) { Link.reply(ShadeService.this, s.key, text); MetroFx.pattern(ShadeService.this, MetroFx.SENT); }
        public void gone(ShardView s) { try { wm.removeView(s); } catch (Throwable ignored) { } if (popView == s) popView = null; }
    };

    // fullscreen detector: an invisible 1 px column laid out under the system bars; when an app hides the status bar its
    // top inset drops to 0. Trusted only after it has once reported a real inset.
    View fullDet; boolean fullscreen, insetSeen;

    void addFullDetector() {
        try {
            fullDet = new View(this);
            fullDet.setOnApplyWindowInsetsListener(new View.OnApplyWindowInsetsListener() {
                public android.view.WindowInsets onApplyWindowInsets(View v, android.view.WindowInsets in) {
                    int top = in.getSystemWindowInsetTop();
                    if (top > 0) insetSeen = true;
                    boolean was = fullscreen;
                    fullscreen = insetSeen && top == 0;
                    if (was != fullscreen) barVis();
                    return in;
                }
            });
            WindowManager.LayoutParams lp = new WindowManager.LayoutParams(1, WindowManager.LayoutParams.MATCH_PARENT, TYPE_OVERLAY,
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
                            | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN | WindowManager.LayoutParams.FLAG_LAYOUT_INSET_DECOR, PixelFormat.TRANSLUCENT);
            lp.gravity = Gravity.TOP | Gravity.START;
            wm.addView(fullDet, lp);
        } catch (Throwable t) { fullDet = null; }
    }

    // ---- Termux daemons (TermuxKit scheduler): a minute timer, plus charging and Wi-Fi events
    final android.os.Handler daemonH = new android.os.Handler(android.os.Looper.getMainLooper());
    final Runnable daemonTick = new Runnable() { public void run() { TermuxKit.tick(ShadeService.this, 0); daemonH.postDelayed(this, 60000); } };
    /** an app installed, updated or removed: a line in the incident log (an update of a package already there is "UPDATED", the
     *  removal that goes with it is not logged) */
    final android.content.BroadcastReceiver packageRx = new android.content.BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) {
            String pkg = i.getData() == null ? null : i.getData().getSchemeSpecificPart();
            if (pkg == null) return;
            boolean replacing = i.getBooleanExtra(Intent.EXTRA_REPLACING, false);
            String a = i.getAction();
            if (Intent.ACTION_PACKAGE_REMOVED.equals(a) && replacing) return;
            if (Intent.ACTION_PACKAGE_ADDED.equals(a) && replacing) return;                // the REPLACED broadcast follows
            String what = Intent.ACTION_PACKAGE_REPLACED.equals(a) ? "APP UPDATED" : Intent.ACTION_PACKAGE_ADDED.equals(a) ? "APP INSTALLED" : "APP REMOVED";
            String label = pkg;
            try { label = c.getPackageManager().getApplicationLabel(c.getPackageManager().getApplicationInfo(pkg, 0)).toString(); } catch (Throwable ignored) { }
            Incidents.log(c, what, label);
        }
    };

    boolean wifiWas;
    final android.content.BroadcastReceiver daemonRx = new android.content.BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) {
            if (android.telephony.TelephonyManager.ACTION_PHONE_STATE_CHANGED.equals(i.getAction())) { HoloCall.onState(ShadeService.this, i); return; }
            if (Intent.ACTION_POWER_DISCONNECTED.equals(i.getAction())) { Incidents.log(c, "CHARGER OUT", ""); return; }
            if (Intent.ACTION_POWER_CONNECTED.equals(i.getAction())) { Incidents.log(c, "CHARGER IN", ""); TermuxKit.tick(c, 4); return; }
            boolean wifi = false;
            try {
                android.net.ConnectivityManager cm = (android.net.ConnectivityManager) getSystemService(Context.CONNECTIVITY_SERVICE);
                android.net.NetworkInfo ni = cm.getActiveNetworkInfo();
                wifi = ni != null && ni.isConnected() && ni.getType() == android.net.ConnectivityManager.TYPE_WIFI;
            } catch (Throwable ignored) { }
            if (wifi && !wifiWas) TermuxKit.tick(c, 5);
            wifiWas = wifi;
        }
    };

    // ---- Metro lock screen touch layer: a transparent window over the lock tiles (One UI doesn't pass lock-screen taps
    //      to the wallpaper). Tap a tile to flip it; tap the notification tile to open it after unlocking, swipe it to step
    //      through, hold it to dismiss; hold the weather tile to open the weather app. Everything else reaches the keyguard.
    View lockView;
    final android.os.Handler hh = new android.os.Handler(android.os.Looper.getMainLooper());
    final android.content.BroadcastReceiver screenRx = new android.content.BroadcastReceiver() {
        public void onReceive(Context c, Intent i) {
            hh.removeCallbacks(retry); hh.postDelayed(retry, 300);
            if (Intent.ACTION_USER_PRESENT.equals(i.getAction())) { Incidents.log(ShadeService.this, "UNLOCK", ""); Day.unlocked(ShadeService.this); FocusTimer.unlocked(ShadeService.this); Rooms.unlocked(ShadeService.this); }   // the morning briefing starts at the first unlock
            if (Intent.ACTION_SCREEN_OFF.equals(i.getAction())) { layersOffUntil = 0; Learn.screen(ShadeService.this, false); Senses.stopPocket(ShadeService.this); timeTouch(true); }
            if (Intent.ACTION_SCREEN_ON.equals(i.getAction())) { screenBack = true; timeTouch(false); Senses.startPocket(ShadeService.this); Habits.back(Learn.sp(ShadeService.this).getLong("lnOffAt", 0)); Learn.screen(ShadeService.this, true); }   // next wake: the layers are back
            if (Intent.ACTION_SCREEN_ON.equals(i.getAction())) { Priv.reapply(ShadeService.this); Debloat.afterUpdate(ShadeService.this); Situ.flushSteps(ShadeService.this); Places.loud(ShadeService.this); }   // SystemUI may have dropped the takeovers; batched steps arrive
        }
    };
    final Runnable retry = new Runnable() { public void run() { lockLayer(); } };

    boolean lockWanted() {
        android.app.KeyguardManager km = (android.app.KeyguardManager) getSystemService(Context.KEYGUARD_SERVICE);
        android.os.PowerManager pm = (android.os.PowerManager) getSystemService(Context.POWER_SERVICE);
        // face unlock can leave One UI's lock screen up while the keyguard already counts as unlocked: follow the
        // wallpaper instead (it draws the Metro lock screen at least once a second while it is on screen)
        boolean drawn = android.os.SystemClock.uptimeMillis() - MetroLock.lastDraw < 2500;
        return km != null && (km.isKeyguardLocked() || drawn) && drawn && pm != null && pm.isInteractive()
                && sp.getInt("lkLook", 1) == 1 && sp.getBoolean("lkTouch", true);
    }

    void lockLayer() {
        android.app.KeyguardManager km0 = (android.app.KeyguardManager) getSystemService(Context.KEYGUARD_SERVICE);
        android.os.PowerManager pm0 = (android.os.PowerManager) getSystemService(Context.POWER_SERVICE);
        if (!lockWanted()) {
            removeLock();
            // just woken: the wallpaper may not have drawn the lock screen yet, look again shortly
            // also covers a restart (app update) while the phone sits locked with the screen on: no SCREEN_ON comes then
            if (km0 != null && km0.isKeyguardLocked()) hh.postDelayed(retry, pm0 != null && pm0.isInteractive() ? 500 : 2000);
            return;
        }
        if (android.os.SystemClock.uptimeMillis() < layersOffUntil) { removeLock(); hh.removeCallbacks(retry); hh.postDelayed(retry, 1000); return; }   // the PIN pad is up
        android.graphics.RectF a = MetroLock.areaR;
        if (a == null) { hh.postDelayed(retry, 500); return; }    // the lock screen hasn't been drawn yet
        hh.removeCallbacks(retry); hh.postDelayed(retry, 1000);   // keep checking: gone with the lock screen
        lowLayer();
        if (lockView != null) { follow(lockView, lockLp, a); return; }
        lockView = new View(this);
        lockView.setOnTouchListener(new View.OnTouchListener() {
            float x0, y0; boolean longed;
            final Runnable hold = new Runnable() { public void run() { longed = true; lockView.performHapticFeedback(0); onHold(x0, y0); } };
            public boolean onTouch(View v, MotionEvent e) {
                if (Senses.inPocket()) return true;                 // in a pocket: touches on the lock screen are ignored
                switch (e.getActionMasked()) {
                    case MotionEvent.ACTION_OUTSIDE: outside(); break;
                    case MotionEvent.ACTION_DOWN: x0 = e.getRawX(); y0 = e.getRawY(); longed = false; ownDownAt = android.os.SystemClock.uptimeMillis(); hh.postDelayed(hold, 550); keepAwake(); break;
                    case MotionEvent.ACTION_MOVE: if (Math.hypot(e.getRawX() - x0, e.getRawY() - y0) > 16 * dp) hh.removeCallbacks(hold); break;
                    case MotionEvent.ACTION_UP: {
                        hh.removeCallbacks(hold);
                        if (longed) break;
                        float dx = e.getRawX() - x0, dy = e.getRawY() - y0;
                        if (dy < -90 * dp && Math.abs(dy) > 1.5f * Math.abs(dx) && !inNote(x0, y0)) { unlockSwipe(); break; }   // a swipe up anywhere on the layers: unlock
                        if (MetroLock.situ == Situ.LISTENING && MetroLock.focusR != null && MetroLock.focusR.contains(x0, y0)) { listenTouch(x0, y0, dx, dy); break; }
                        if (MetroLock.situ == Situ.MOVING && MetroLock.keysR != null && MetroLock.keysR.contains(x0, y0) && Math.hypot(dx, dy) < 16 * dp) {
                            android.graphics.RectF kr = MetroLock.keysR;
                            int key = Math.max(0, Math.min(2, (int) ((x0 - kr.left) / (kr.width() / 3))));
                            v.performHapticFeedback(key == 1 ? 0 : 1);
                            Link.send(ShadeService.this, "media", key == 0 ? "prev" : key == 1 ? "toggle" : "next", 0);
                            break;
                        }
                        if (Math.abs(dx) > 48 * dp && Math.abs(dx) > 1.5f * Math.abs(dy)) { if (inNote(x0, y0)) MetroLock.stepNote(dx < 0 ? 1 : -1); }
                        else if (Math.abs(dy) > 48 * dp && Math.abs(dy) > 1.5f * Math.abs(dx) && inNote(x0, y0)) noteSwipe(dy < 0);
                        else if (Math.hypot(dx, dy) < 16 * dp) { v.performHapticFeedback(1); onTap(x0, y0); }
                        break;
                    }
                    case MotionEvent.ACTION_CANCEL: hh.removeCallbacks(hold); break;
                    default: break;
                }
                return true;
            }
        });
        WindowManager.LayoutParams lp = new WindowManager.LayoutParams(Math.round(a.width()), Math.round(a.height()), TYPE_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS, PixelFormat.TRANSLUCENT);
        lp.flags |= WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH;   // a touch elsewhere (the unlock swipe, the PIN pad) is heard
        lp.gravity = Gravity.TOP | Gravity.START;
        lp.x = Math.round(a.left); lp.y = Math.round(a.top);
        coverBars(lp);
        lockLp = lp;
        int hold = sp.getInt("lkAwake", 30);                         // keep the lock screen on after it wakes (One UI's own timer is ~10 s)
        if (hold > 0) lp.flags |= WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON;
        try { wm.addView(lockView, lp); } catch (Throwable t) { lockView = null; }
        if (hold > 0) { hh.removeCallbacks(sleepOk); hh.postDelayed(sleepOk, hold * 1000L); }
    }

    // touches on this layer don't count as activity for One UI's lock screen, which then times out within seconds;
    // a touch keeps the screen on for another 10 s (FLAG_KEEP_SCREEN_ON on the layer, dropped again after that)
    WindowManager.LayoutParams lockLp;
    final Runnable sleepOk = new Runnable() { public void run() { setKeepOn(false); } };

    void keepAwake() {
        setKeepOn(true);
        hh.removeCallbacks(sleepOk);
        hh.postDelayed(sleepOk, Math.max(10, sp.getInt("lkAwake", 30)) * 1000L);   // every touch restarts the hold
    }

    void setKeepOn(boolean on) {
        if (lockView == null || lockLp == null) return;
        int f = WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON;
        if (on == ((lockLp.flags & f) != 0)) return;
        if (on) lockLp.flags |= f; else lockLp.flags &= ~f;
        try { wm.updateViewLayout(lockView, lockLp); } catch (Throwable ignored) { }
    }

    void removeLock() {
        hh.removeCallbacks(sleepOk);
        if (lockView != null) try { wm.removeView(lockView); } catch (Throwable ignored) { }
        lockView = null;
        if (lowView != null) try { wm.removeView(lowView); } catch (Throwable ignored) { }
        lowView = null;
        MetroLock.scrubF = -1;
    }

    /** move a layer when what it covers moved (a track started, the charging cells came) */
    void follow(View v, WindowManager.LayoutParams lp, android.graphics.RectF a) {
        int x = Math.round(a.left), y = Math.round(a.top), w = Math.round(a.width()), h = Math.round(a.height());
        if (lp.x == x && lp.y == y && lp.width == w && lp.height == h) return;
        lp.x = x; lp.y = y; lp.width = w; lp.height = h;
        try { wm.updateViewLayout(v, lp); } catch (Throwable ignored) { }
    }

    /** swipe the notification tile up: dismiss it; down: snooze it for an hour */
    void noteSwipe(boolean up) {
        int i = MetroLock.noteShown;
        if (i < 0 || i >= Link.nKey.length) return;
        String key = Link.nKey[i];
        boolean clear = i < Link.nClear.length && Link.nClear[i];
        if (up && !clear) { Metro.toast(this, "This one can't be dismissed"); return; }
        final String k0 = key; final boolean up0 = up;
        UnlockAct.run(this, new Runnable() { public void run() { if (up0) Link.send(ShadeService.this, "dismiss", k0, 0); else Link.send(ShadeService.this, "snooze", k0, 60); } });
        lockView.performHapticFeedback(1);
        MetroFx.pattern(this, MetroFx.HACK);
        MetroLock.kickNow();
    }

    // ---- the lower deck: the status line (tap: next readout; hold: the glyph pad) and the media deck (keys, drag the
    //      bar to scrub). No toggles down here: the fingerprint sensor is right below, so stray touches stay harmless
    View lowView;
    WindowManager.LayoutParams lowLp;

    void lowLayer() {
        android.graphics.RectF a = MetroLock.lowR;
        if (a == null) { if (lowView != null) { try { wm.removeView(lowView); } catch (Throwable ignored) { } lowView = null; } return; }
        if (lowView != null) { follow(lowView, lowLp, a); return; }
        lowView = new View(this);
        lowView.setOnTouchListener(new View.OnTouchListener() {
            float x0, y0; int btn = -1; boolean daemon, held;
            final Runnable hold = new Runnable() { public void run() { held = true; lowView.performHapticFeedback(0); GlyphPad.show(ShadeService.this); } };
            public boolean onTouch(View v, MotionEvent e) {
                float x = e.getRawX(), y = e.getRawY();
                switch (e.getActionMasked()) {
                    case MotionEvent.ACTION_OUTSIDE: outside(); break;
                    case MotionEvent.ACTION_DOWN: {
                        x0 = x; y0 = y; btn = -1; daemon = false; held = false; ownDownAt = android.os.SystemClock.uptimeMillis(); keepAwake();
                        android.graphics.RectF b = MetroLock.barR;
                        if (b != null && b.contains(x, y) && Link.mDur > 0) { MetroLock.scrubF = frac(b, x); MetroLock.kickNow(); break; }
                        btn = hit(MetroLock.deckBtnR, x, y);
                        if (btn < 0) { android.graphics.RectF dr = MetroLock.daemonR; daemon = dr != null && dr.contains(x, y); }
                        if (daemon) hh.postDelayed(hold, 550);
                        break;
                    }
                    case MotionEvent.ACTION_MOVE:
                        if (MetroLock.scrubF >= 0) { android.graphics.RectF b = MetroLock.barR; if (b != null) { MetroLock.scrubF = frac(b, x); MetroLock.kickNow(); } }
                        else if (Math.hypot(x - x0, y - y0) > 16 * dp) hh.removeCallbacks(hold);
                        break;
                    case MotionEvent.ACTION_UP: {
                        hh.removeCallbacks(hold);
                        if (MetroLock.scrubF >= 0) { Link.send(ShadeService.this, "media", "seek:" + (long) (MetroLock.scrubF * Link.mDur), 0); MetroLock.scrubF = -1; MetroLock.kickNow(); break; }
                        if (held || Math.hypot(x - x0, y - y0) > 16 * dp) break;
                        if (btn >= 0 && btn == hit(MetroLock.deckBtnR, x, y)) {
                            v.performHapticFeedback(1);
                            Link.send(ShadeService.this, "media", btn == 0 ? "prev" : btn == 1 ? "toggle" : "next", 0);
                            hh.postDelayed(new Runnable() { public void run() { MetroLock.kickNow(); } }, 400);
                        } else if (daemon) { v.performHapticFeedback(1); MetroLock.daemonMode++; MetroLock.kickNow(); }
                        break;
                    }
                    case MotionEvent.ACTION_CANCEL:
                        hh.removeCallbacks(hold); MetroLock.scrubF = -1; MetroLock.kickNow(); break;
                    default: break;
                }
                return true;
            }
        });
        WindowManager.LayoutParams lp = new WindowManager.LayoutParams(Math.round(a.width()), Math.round(a.height()), TYPE_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS, PixelFormat.TRANSLUCENT);
        lp.flags |= WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH;
        lp.gravity = Gravity.TOP | Gravity.START;
        lp.x = Math.round(a.left); lp.y = Math.round(a.top);
        coverBars(lp);
        lowLp = lp;
        try { wm.addView(lowView, lp); } catch (Throwable t) { lowView = null; }
    }

    static int hit(android.graphics.RectF[] rs, float x, float y) {
        for (int i = 0; i < rs.length; i++) { android.graphics.RectF r = rs[i]; if (r != null && r.contains(x, y)) return i; }
        return -1;
    }

    static float frac(android.graphics.RectF b, float x) { return Math.max(0, Math.min(1, (x - b.left) / b.width())); }

    boolean inNote(float x, float y) {
        android.graphics.RectF r = MetroLock.noteR;
        return r != null && r.contains(x, y);
    }

    int tileAt(float x, float y) {
        for (int i = 0; i < 4; i++) { android.graphics.RectF r = MetroLock.tileR[i]; if (r != null && r.contains(x, y)) return i; }
        return -1;
    }

    void onTap(float x, float y) {
        if (android.os.SystemClock.uptimeMillis() < MetroLock.cardUntil) { MetroLock.cardUntil = 0; MetroLock.kickNow(); return; }   // owner card: any tap closes it
        int ch = MetroLock.chipAt(x, y);
        if (ch >= 0 && inNote(x, y)) {                             // quick reply, straight from the lock screen
            int i = MetroLock.noteShown;
            String[] t = MetroLock.replyTxt;
            // anything that acts for you (a reply, a quickhack) waits for the unlock: a locked phone in someone else's hand
            // can't answer or clear your messages
            if (i >= 0 && i < Link.nKey.length && MetroLock.hacking(Link.nKey[i])) {   // a notification quickhack
                final String key = Link.nKey[i], pkg = i < Link.nPkg.length ? Link.nPkg[i] : "";
                final int c0 = ch;
                MetroLock.hackKey = null;
                UnlockAct.run(this, new Runnable() { public void run() {
                    if (c0 == 0) Prefs.of(ShadeService.this).edit().putLong("lkMute_" + pkg, System.currentTimeMillis() + 3600000L).apply();
                    else if (c0 == 1) Link.send(ShadeService.this, "snooze", key, 60);
                    else Link.send(ShadeService.this, "dismiss", key, 0);
                    MetroFx.pattern(ShadeService.this, MetroFx.HACK);
                    MetroLock.kickNow();
                } });
                MetroLock.kickNow();
                return;
            }
            if (i >= 0 && i < Link.nKey.length && ch < t.length) {
                final String key = Link.nKey[i], txt = t[ch];
                UnlockAct.run(this, new Runnable() { public void run() {
                    Link.reply(ShadeService.this, key, txt);
                    MetroFx.pattern(ShadeService.this, MetroFx.SENT);
                    MetroLock.sentTo = key; MetroLock.sentAt = android.os.SystemClock.uptimeMillis();
                    MetroLock.kickNow();
                } });
            }
            return;
        }
        android.graphics.RectF dg = MetroLock.digestR;
        if (dg != null && dg.contains(x, y)) { openOnStart("panel"); return; }   // the stack's digest line: every notification, in the panel
        if (inNote(x, y)) {
            final int i = MetroLock.noteShown;
            if (i < 0) return;
            if (i == MetroLock.digestRep && MetroLock.digestN > 1) { openOnStart("panel"); return; }   // the digest: every notification, in the panel
            final android.app.PendingIntent pi = i < Link.nIntent.length ? Link.nIntent[i] : null;
            final String pkg = i < Link.nPkg.length ? Link.nPkg[i] : null, key = i < Link.nKey.length ? Link.nKey[i] : null;
            final boolean clear = i < Link.nClear.length && Link.nClear[i];
            UnlockAct.run(this, new Runnable() { public void run() {
                try {
                    if (pi != null || Shade.clear(i)) Shade.open(ShadeService.this, Shade.pkg(i), Shade.clear(i), pi);
                    else if (pkg != null) startActivity(getPackageManager().getLaunchIntentForPackage(pkg).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                    if (clear && key != null) Link.send(ShadeService.this, "dismiss", key, 0);
                } catch (Throwable ignored) { }
            } });
            return;
        }
        int t = tileAt(x, y);
        if (t < 0) return;
        int kind = MetroLock.tileKind[t];
        if (kind >= MetroLock.MOMENT && sp.getBoolean("lkTapOpen", true)) { openOnStart("tile:" + (kind - MetroLock.MOMENT)); return; }   // a moment: its app or page, after the unlock
        MetroLock.tapTile(t);
    }

    /** after the unlock, start acts as if tapped: "tile:<kind>" or "panel" (the token keeps other apps from doing it) */
    void openOnStart(final String what) {
        UnlockAct.run(this, new Runnable() { public void run() {
            try { startActivity(new Intent(ShadeService.this, HudLauncher.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP).putExtra("tnhud.open", what).putExtra("tnhud.token", HudLauncher.TOKEN)); } catch (Throwable ignored) { }
        } });
    }

    // ---- the layers step aside for unlocking: a touch outside them (One UI's own unlock swipe, then the PIN pad, which
    //      opens above the lock screen but below these layers) takes them away for 30 s or until the screen goes off;
    //      a swipe up on them asks for the unlock itself
    long ownDownAt, layersOffUntil;

    void outside() {
        final long at = android.os.SystemClock.uptimeMillis();
        hh.postDelayed(new Runnable() { public void run() {
            if (Math.abs(ownDownAt - at) < 250) return;           // the touch was on our other layer
            layersOff();
        } }, 120);
    }

    void layersOff() {
        layersOffUntil = android.os.SystemClock.uptimeMillis() + 30000;
        removeLock();
        hh.removeCallbacks(retry); hh.postDelayed(retry, 30500);
    }

    void unlockSwipe() {
        layersOff();
        UnlockAct.run(this, new Runnable() { public void run() { } });   // One UI shows its PIN pad, or unlocks with the face or fingerprint
    }

    /** LISTENING: a tap on a band is previous / play-pause / next (volume: the phone's own keys) */
    void listenTouch(float x, float y, float dx, float dy) {
        if (Math.hypot(dx, dy) > 16 * dp) return;
        int band = MetroLock.bandH > 0 ? (int) ((y - MetroLock.bandTop) / MetroLock.bandH) : 1;
        band = Math.max(0, Math.min(2, band));
        lockView.performHapticFeedback(band == 1 ? 0 : 1);
        Link.send(this, "media", band == 0 ? "prev" : band == 1 ? "toggle" : "next", 0);
        hh.postDelayed(new Runnable() { public void run() { MetroLock.kickNow(); } }, 400);
    }

    void onHold(float x, float y) {
        android.graphics.RectF st = MetroLock.statusR;
        if (st != null && st.contains(x, y)) {                     // hold the status line: the owner card for 20 s
            MetroLock.cardUntil = android.os.SystemClock.uptimeMillis() + 20000;
            MetroLock.kickNow();
            return;
        }
        if (inNote(x, y)) {                                        // hold: quickhack chips for this notification (8 s)
            int i = MetroLock.noteShown;
            if (i >= 0 && i < Link.nKey.length) {
                MetroLock.hackKey = Link.nKey[i]; MetroLock.hackUntil = android.os.SystemClock.uptimeMillis() + 8000;
                MetroLock.noteSel = MetroLock.noteList != null ? Math.max(0, MetroLock.noteList.indexOf(i)) : 0;
                MetroLock.noteSelUntil = MetroLock.hackUntil;        // hold the tile still while the chips are up
                MetroLock.kickNow();
            }
            return;
        }
        int t = tileAt(x, y);
        if (t >= 0 && (MetroLock.tileKind[t] == MetroLock.T_WX || MetroLock.tileKind[t] == MetroLock.T_WIND)) {
            UnlockAct.run(this, new Runnable() { public void run() { MetroStart.openWeather(ShadeService.this); } });
        }
    }

    @Override public void onAccessibilityEvent(AccessibilityEvent e) { }
    @Override public void onInterrupt() { }

    @Override public void onDestroy() {
        instance = null;
        Devices.stop(this);
        Situ.watchSteps(this, false);
        Priv.listeners.remove(privL);
        if (swipe != null) swipe.stop();
        Priv.takeovers(this);                                      // without the panel, the shade goes back to One UI
        Link.listen(linkL, false);
        try { sp.unregisterOnSharedPreferenceChangeListener(prefL); } catch (Throwable ignored) { }
        removeStrip();
        removeLock();
        try { unregisterReceiver(screenRx); } catch (Throwable ignored) { }
        try { unregisterReceiver(daemonRx); } catch (Throwable ignored) { }
        try { unregisterReceiver(packageRx); } catch (Throwable ignored) { }
        daemonH.removeCallbacks(daemonTick);
        if (win != null) try { wm.removeView(win); } catch (Throwable ignored) { }
        win = null; shade = null;
        if (fullDet != null) try { wm.removeView(fullDet); } catch (Throwable ignored) { }
        if (bar != null) { try { wm.removeView(bar); } catch (Throwable ignored) { } try { unregisterReceiver(barRx); } catch (Throwable ignored) { } }
        if (switcher != null) try { wm.removeView(switcher); } catch (Throwable ignored) { }
        if (popView != null) try { wm.removeView(popView); } catch (Throwable ignored) { }
        super.onDestroy();
    }

    int statusBarHeight() {
        int id = getResources().getIdentifier("status_bar_height", "dimen", "android");
        return id > 0 ? getResources().getDimensionPixelSize(id) : Math.round(24 * dp);
    }

    void removeStrip() {
        if (strip != null) try { wm.removeView(strip); } catch (Throwable ignored) { }
        if (sideStrip != null) try { wm.removeView(sideStrip); } catch (Throwable ignored) { }
        strip = null; sideStrip = null;
    }

    /** a panel on the left or right also opens with a swipe in from that edge, on a short stretch of it
     *  (22-47% of the height), so Android's back gesture keeps the rest of the edge */
    void addSideStrip(final int side) {
        sideStrip = new View(this);
        if (sp.getBoolean("shShow", false)) sideStrip.setBackgroundColor(0x667DCFFF);
        sideStrip.setOnTouchListener(new View.OnTouchListener() {
            float x0; boolean fired;
            public boolean onTouch(View v, MotionEvent e) {
                if (e.getActionMasked() == MotionEvent.ACTION_DOWN) { x0 = e.getRawX(); fired = false; }
                else if (e.getActionMasked() == MotionEvent.ACTION_MOVE && !fired) {
                    float dx = e.getRawX() - x0;
                    if (side == 2 ? dx > 28 * dp : dx < -28 * dp) { fired = true; v.performHapticFeedback(1); open(); }
                }
                return true;
            }
        });
        int h = getResources().getDisplayMetrics().heightPixels;
        WindowManager.LayoutParams lp = new WindowManager.LayoutParams(Math.round(14 * dp), Math.round(h * 0.25f), TYPE_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
                PixelFormat.TRANSLUCENT);
        lp.gravity = Gravity.TOP | (side == 2 ? Gravity.START : Gravity.END);
        lp.y = Math.round(h * 0.22f);
        coverBars(lp);
        try { wm.addView(sideStrip, lp); } catch (Throwable t) { sideStrip = null; }
    }

    void addStrip() {
        removeStrip();
        if (!sp.getBoolean("shOn", true)) return;
        int edge = sp.getBoolean("tkShade", false) ? 1 : sp.getInt("shEdge", 0);   // One UI's shade taken over: the whole status bar pulls TN-HUD's panel
        strip = new View(this);
        if (sp.getBoolean("shShow", false)) strip.setBackgroundColor(0x667DCFFF);
        strip.setOnTouchListener(new View.OnTouchListener() {
            float x0, y0; long t0; boolean fired;
            public boolean onTouch(View v, MotionEvent e) {
                switch (e.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN: x0 = e.getRawX(); y0 = e.getRawY(); t0 = e.getEventTime(); fired = false; break;
                    case MotionEvent.ACTION_MOVE:
                        if (!fired && e.getRawY() - y0 > 28 * dp) { fired = true; open(); }
                        else if (!fired && Math.abs(e.getRawX() - x0) > 40 * dp && Math.abs(e.getRawX() - x0) > 2 * Math.abs(e.getRawY() - y0)) {
                            fired = true; v.performHapticFeedback(1); showSwitcher();   // sideways along the status bar: the app switcher
                        }
                        break;
                    case MotionEvent.ACTION_UP:                       // a tap (the system never cancelled it)
                        if (!fired && Math.hypot(e.getRawX() - x0, e.getRawY() - y0) < 24 * dp && e.getEventTime() - t0 < 500) {
                            fired = true; v.performHapticFeedback(1);
                            if (bar != null && bar.isShown() && e.getRawX() > getResources().getDisplayMetrics().widthPixels - 72 * dp) bar.showTime();   // the battery figure: how long it lasts
                            else open();
                        }
                        break;
                    default: break;                                   // ACTION_CANCEL: Android's shade took the swipe
                }
                return true;
            }
        });
        int w = getResources().getDisplayMetrics().widthPixels;
        WindowManager.LayoutParams lp = new WindowManager.LayoutParams(edge == 1 ? ViewGroup.LayoutParams.MATCH_PARENT : w / 2,
                statusBarHeight(), TYPE_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
                PixelFormat.TRANSLUCENT);
        lp.gravity = Gravity.TOP | (edge == 2 ? Gravity.END : Gravity.START);
        coverBars(lp);
        try { wm.addView(strip, lp); } catch (Throwable t) { strip = null; }
        int side = sp.getInt("shSide", 0);
        if (side >= 2) addSideStrip(side);
    }

    /** lay the window out over the status bar and the camera cutout */
    static void coverBars(WindowManager.LayoutParams lp) {
        if (android.os.Build.VERSION.SDK_INT >= 30) { lp.setFitInsetsTypes(0); lp.setFitInsetsIgnoringVisibility(true); }
        if (android.os.Build.VERSION.SDK_INT >= 28) lp.layoutInDisplayCutoutMode = android.os.Build.VERSION.SDK_INT >= 30
                ? WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS : WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
    }

    boolean isOpen() { return win != null; }

    void open() {
        if (win != null) return;
        win = new FrameLayout(this) {
            @Override public boolean dispatchKeyEvent(KeyEvent e) {
                if (e.getKeyCode() == KeyEvent.KEYCODE_BACK) { if (e.getAction() == KeyEvent.ACTION_UP) close(); return true; }
                return super.dispatchKeyEvent(e);
            }
        };
        Context themed = new android.view.ContextThemeWrapper(this, android.R.style.Theme_Material);
        shade = new Shade(themed, new Shade.Host() { public void closeShade() { close(); } }, mono, true);
        box = new PanelBox(themed, shade.view, new Runnable() { public void run() { close(); } }, true);
        win.addView(box.box, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        WindowManager.LayoutParams lp = new WindowManager.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT, TYPE_OVERLAY,
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS, PixelFormat.TRANSLUCENT);
        lp.softInputMode = WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE;
        coverBars(lp);
        if (Glass.blurAvailable(this)) {
            try {
                lp.flags |= 0x4;                                      // FLAG_BLUR_BEHIND: frost the app underneath
                if (android.os.Build.VERSION.SDK_INT >= 31) lp.setBlurBehindRadius(Math.round(32 * dp));
            } catch (Throwable ignored) { }
        }
        try { wm.addView(win, lp); } catch (Throwable t) { win = null; shade = null; return; }
        App.backOn(win, new Runnable() { public void run() { close(); } });
        if (Link.installed(this)) Link.send(this, "refresh", null, 0);
        shade.fill();
        box.slideIn();
        barVis();
    }

    void close() {
        final FrameLayout w = win;
        if (w == null) return;
        win = null;
        barVis();
        if (shade != null) shade.hideKeyboard(shade.view);
        shade = null;
        final PanelBox b = box;
        box = null;
        b.slideOut(new Runnable() {
            public void run() { try { wm.removeView(w); } catch (Throwable ignored) { } }
        });
    }
}
