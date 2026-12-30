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
 * tap is the trigger; a downward drag counts too where the system leaves it alone (e.g. with its shade open). The service reads a screen only when asked to, or for whose chat you write in (Written): the thread pulled out over an app (OverThread), Ask about a screen, a demonstration being recorded.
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

    final Link.Listener linkL = new Link.Listener() { public void onLink() { if (shade != null) shade.fill(); if (bar != null) bar.invalidate(); hh.post(popWatch); } };
    final SharedPreferences.OnSharedPreferenceChangeListener prefL = new SharedPreferences.OnSharedPreferenceChangeListener() {
        public void onSharedPreferenceChanged(SharedPreferences s, String k) {
            if ("shOn".equals(k) || "shEdge".equals(k) || "shShow".equals(k) || "msSysSize".equals(k)) { addStrip(); addBar(); }
            if ("sbOn".equals(k)) addBar();
            if ("wtTouch".equals(k) && !Watch.touchOn(s)) timeTouch(false);
            if ("flFlip".equals(k)) { if (s.getBoolean("flFlip", true)) Flow.startFlip(ShadeService.this); else Flow.stopFlip(ShadeService.this); }
            if ("deskGlance".equals(k)) DeskGlance.sync(ShadeService.this);
            if ("otOn".equals(k)) Carry.sync();
            if (k != null && (k.startsWith("tk") || "shOn".equals(k))) { Priv.takeovers(ShadeService.this); edgeSwipe(); if ("tkShade".equals(k)) addStrip(); }
        }
    };

    /** adb shell dumpsys activity service com.tokyonight.hud.live/.ShadeService: what OPS flags and why (Ops.dump). Only the
     *  shell and the system may call it (the DUMP permission), so nothing here is open to other apps. */
    @Override protected void dump(java.io.FileDescriptor fd, java.io.PrintWriter pw, String[] args) {
        try { Ops.dump(this, pw); } catch (Throwable t) { pw.println("ops dump failed: " + t); }
        pw.flush();
    }

    @Override protected void onServiceConnected() {
        Devices.start(this);                                       // device batteries, last seen, carry check
        WatchServer.start(this);                                   // Galaxy Watch 6 Bluetooth RFCOMM companion bridge
        Fences.arm(this);                                          // arrivals and departures as they happen
        Situ.watchSteps(this, true);                               // step cadence for the walking / running lock screen
        instance = this;
        wm = (WindowManager) getSystemService(Context.WINDOW_SERVICE);
        sp = Prefs.of(this);
        dp = getResources().getDisplayMetrics().density;
        mono = MetroShade.mono(this);
        sp.registerOnSharedPreferenceChangeListener(prefL);
        Link.listen(linkL, true);
        addStrip();
        android.content.IntentFilter f = new android.content.IntentFilter();
        f.addAction(Intent.ACTION_SCREEN_ON); f.addAction(Intent.ACTION_SCREEN_OFF); f.addAction(Intent.ACTION_USER_PRESENT);
        registerReceiver(screenRx, f);
        Carry.sync();
        Ask.start(this);                                          // the model loaded while the phone is in use
        Care.installCrashLog(this);                               // a crash is kept for Diagnostics
        Exits.look(getApplicationContext());                      // and why Android closed it, if it did
        Modes.watch(this);                                        // a mode ended in Android's quick settings ends here too
        Changes.start(this);                                      // the calendar, the calls and the contacts say when they change
        Senses.startPocket(this);
        Senses.startPickup(this, new Runnable() { public void run() {   // picked up: now and the app list's guesses get ready before the unlock
            if (sp.getBoolean("lkPeek", true)) { MetroLock.peekNewUntil = android.os.SystemClock.uptimeMillis() + 5000; MetroLock.kickNow(); }   // the newest notification types in again
            final MetroStart ms = MetroStart.self;
            if (ms != null) ms.view.post(new Runnable() { public void run() { try { ms.refresh(); } catch (Throwable ignored) { } } });
        } });
        lockLayer();
        android.content.IntentFilter g = new android.content.IntentFilter();   // the charger in the incident log
        g.addAction(Intent.ACTION_POWER_CONNECTED); g.addAction(Intent.ACTION_POWER_DISCONNECTED);
        g.addAction(android.telephony.TelephonyManager.ACTION_PHONE_STATE_CHANGED);   // holo call
        g.addAction(SPenSheet.ACTION_PEN);                                            // S24 Ultra S-Pen detach quick sheet
        registerReceiver(eventRx, g);
        android.content.IntentFilter pk = new android.content.IntentFilter(Intent.ACTION_PACKAGE_ADDED);   // the incident log: apps installed, updated and removed
        pk.addAction(Intent.ACTION_PACKAGE_REMOVED); pk.addAction(Intent.ACTION_PACKAGE_REPLACED); pk.addDataScheme("package");
        registerReceiver(packageRx, pk);
        Ntfy.start(this);                                         // messages from scripts and the PC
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
            if (Intent.ACTION_BATTERY_CHANGED.equals(a)) {
                BatteryGuard.checkThermal(ShadeService.this, i);
            } else if (android.media.AudioManager.RINGER_MODE_CHANGED_ACTION.equals(a)) {
                android.media.AudioManager am = (android.media.AudioManager) getSystemService(Context.AUDIO_SERVICE);
                if (am != null) { Habits.ringer(ShadeService.this, am.getRingerMode()); Spots.ringerChanged(ShadeService.this, am.getRingerMode()); }   // learnt quiet routines; a place's learnt ringer
            } else if (Intent.ACTION_TIME_TICK.equals(a)) {
                final Context cx = ShadeService.this;               // each minute task timed (CPU), for Insights › Phone
                // the minute tasks on their own thread (tnhud-minute), not the main thread that draws: they used to take
                // most of TN-HUD's main-thread CPU and made frames late; what shows a card stays here
                minuteH().post(new Runnable() { public void run() {
                Cost.run(cx, "quiet routines", new Runnable() { public void run() { Habits.routineTick(cx); } });
                Cost.run(cx, "paths and climbing", new Runnable() {
                    public void run() {
                        Tracker.tick(cx, minuteH());
                        TurnBack.tick(cx);
                        AutoFlight.tick(cx);
                        Below.flight(cx);
                        Signal.tick(cx);
                        if (((android.os.PowerManager) cx.getSystemService(POWER_SERVICE)).isInteractive()) Rooms.tick(cx);
                    }
                });
                Cost.run(cx, "self-healing", new Runnable() { public void run() { Care.heal(cx); } });
                try { LastUntil.tick(cx); } catch (Throwable e) { Incidents.fail(cx, "last until", e); }
                Cost.run(cx, "signal", new Runnable() { public void run() { Senses.signal(cx); } });
                Cost.run(cx, "rain, warnings, planes", new Runnable() { public void run() { Sky.tick(cx); } });
                Cost.run(cx, "daylight, floors, rhythm", new Runnable() { public void run() { Body.tick(cx); } });
                Cost.run(cx, "explorer, stories, gigs", new Runnable() {
                    public void run() {
                        Explore.tick(cx);
                        Geotag.log(cx);
                        Stories.tick(cx);
                        Season.tick(cx);
                        if (System.currentTimeMillis() / 60000 % 10 == 0) Gigs.tick(cx);
                    }
                });
                Cost.run(cx, "places", new Runnable() { public void run() { Life.dwell(cx); } });
                Cost.run(cx, "commute", new Runnable() { public void run() { Commute.tick(cx); LeaveBy.tick(cx); LiveUp.tick(cx); Smart.tick(cx); Extra.tick(cx); } });
                if (System.currentTimeMillis() / 60000 % 5 == 2) Cost.run(cx, "arrivals", new Runnable() { public void run() { Places.track(cx); } });   // arrivals without start on screen
                if (System.currentTimeMillis() / 60000 % 10 == 5) Cost.run(cx, "cell towers", new Runnable() { public void run() { Senses.learnCells(cx); } });
                if (System.currentTimeMillis() / 60000 % 10 == 0) Cost.run(cx, "Wi-Fi places", new Runnable() { public void run() { Flow.learnWifi(cx); } });
                Cost.run(cx, "Health Connect", new Runnable() { public void run() { Health.refresh(cx); } });
                } });
                Flow.startFlip(ShadeService.this);
                DeskGlance.sync(ShadeService.this);
                android.app.KeyguardManager km0 = (android.app.KeyguardManager) getSystemService(Context.KEYGUARD_SERVICE);
                if (km0 == null || !km0.isKeyguardLocked()) {
                    String[] hl = Flow.release(ShadeService.this, screenBack); screenBack = false;
                    if (hl != null) pop(new Intent().putExtra("key", "tnhud:held").putExtra("pkg", getPackageName()).putExtra("app", "TN-HUD")
                            .putExtra("title", hl[0]).putExtra("text", hl[1]).putExtra("when", System.currentTimeMillis()).putExtra("clear", true).putExtra("reply", false));
                }
                android.os.PowerManager on = (android.os.PowerManager) getSystemService(Context.POWER_SERVICE);
                if (popsActive(ShadeService.this) && win == null && !panelUp && on.isInteractive() && (km0 == null || !km0.isKeyguardLocked())) {
                    String[] w = Holds.due(java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY));
                    if (w != null) pop(new Intent().putExtra("key", "tnhud:holds").putExtra("pkg", getPackageName()).putExtra("app", "TN-HUD")
                            .putExtra("title", w[0]).putExtra("text", w[1]).putExtra("when", System.currentTimeMillis()).putExtra("clear", true).putExtra("reply", false));
                }
                if (Pause.over()) pauseSoon();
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
    void barVis() { Carry.sync(); if (bar != null) bar.setVisibility(fullscreen || panelUp || win != null ? View.GONE : View.VISIBLE); }
    static void panelShown(boolean up) { panelUp = up; if (up) Pause.seen(); ShadeService s = instance; if (s != null) s.barVis(); }

    // ---- app switcher (OverThread): over any app; from a sideways swipe on the pull-down strip or a launcher gesture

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

    static volatile String fgPkg = "";                          // the last app in front

    /** the open apps: the thread over apps, come out by itself (OverThread) */
    void showSwitcher() {
        android.app.KeyguardManager km = (android.app.KeyguardManager) getSystemService(Context.KEYGUARD_SERVICE);
        if (km != null && km.isKeyguardLocked()) return;          // locked: no apps on show (it would bypass the lock)
        if (ringing(this)) return;                                 // an alarm or a call is ringing: its own screen keeps every gesture
OverThread.open(this);
    }

    // ---- shards over every app, in place of the system pop-up: on while system pop-ups are off
    //      (Settings.Global heads_up_notifications_enabled = 0) and pref popShards is on. TN-HUD Link sends each
    //      notification that would have popped up (LINK_POP); the lock screen shows its own shard, and fullscreen
    //      apps are left alone when popFull is off. It does what Android's pop-up does: Peek (which), ShardView (how).
    /**
     * After an update Android may mark the pull-down service as crashed and leave it unbound (no panel, no status bar,
     * no takeovers). With WRITE_SECURE_SETTINGS, switch it off and on again in the accessibility list so it binds anew.
     */
    static void rebind(final Context c) {
        Bg.thread(new Runnable() { public void run() { rebindSync(c); } }).start();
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
    VolumeRail volRail;
    EdgePulse edgePulse;
    HudToast hudToast;
    final java.util.HashMap<String, Object[]> popData = new java.util.HashMap<String, Object[]>();   // key -> {PendingIntent, clearable}

    // waiting for the one that shows; swiped up: quiet for a minute
    private final java.util.ArrayList<Intent> popNext = new java.util.ArrayList<Intent>();
    private final java.util.HashMap<String, Long> popQuiet = new java.util.HashMap<String, Long>();
    private static final java.util.HashSet<String> MUST = new java.util.HashSet<String>(java.util.Arrays.asList("alarm", "reminder", "event", "call", "missed_call", "navigation"));      // what isn't held back as noise
    static final long POP_LEAST = 2500;

    void pop(Intent i) {
        if (!popsActive(this) || win != null || panelUp) return; String key = i.getStringExtra("key"), pkg = i.getStringExtra("pkg"), cat = i.getStringExtra("cat"); if (key == null) return;
        android.app.KeyguardManager km = (android.app.KeyguardManager) getSystemService(Context.KEYGUARD_SERVICE);
        android.os.PowerManager pm = (android.os.PowerManager) getSystemService(Context.POWER_SERVICE);
        // the lock screen has its own; an app over it (the camera, a map) has not
        if (pm != null && !pm.isInteractive()) return;
        boolean locked = km != null && km.isKeyguardLocked();
        if (locked) {
            String f = front();
            if (f == null || f.equals("com.android.systemui") || f.equals(getPackageName())) return;
            i.putExtra("locked", true);
        }
        if (fullscreen && !sp.getBoolean("popFull", true)) return;
        boolean own = key.startsWith("tnhud:"), must = cat != null && MUST.contains(cat) || i.getBooleanExtra("stays", false) || getPackageName().equals(pkg);
        if (!must && !own && AppRules.now.has(AppRules.HUSH) && !fgPkg.equals(pkg)) return;   // the app in front wants no pop-ups over it: they are in the panel
        if (!must && !own && Holds.hold(this, i)) return;          // it waits for its hour of the day
        Long q = popQuiet.get(pkg); if (q != null && q > System.currentTimeMillis() && !must) return;
        if (Learn.muted(this, pkg) || sp.getBoolean("lnNq_" + pkg, false) || !must && !own && Pops.stops(this, pkg, i.getStringExtra("title"), i.getBooleanExtra("reply", false))) return;          // from this sender, here and now, you nearly always swipe them away
        if (!must && Flow.hold(this, i)) return;                    // busy: it waits for the next break
        if (!must && !i.getBooleanExtra("reply", false) && !own && Prefs.of(this).getBoolean("lnNoteLearn", true) && Habits.junk(this, i.getStringExtra("title") + " " + i.getStringExtra("text")) > 0.9f) return;   // its words say noise
        if (!must && !own && Pause.hold(this, i)) return;           // it waits for a pause in what you are doing
        popLine(i);
    }
    /** what waited for a pause comes now */
    private final Runnable pauseOver = new Runnable() { public void run() {
        android.app.KeyguardManager km = (android.app.KeyguardManager) getSystemService(Context.KEYGUARD_SERVICE); android.os.PowerManager pm = (android.os.PowerManager) getSystemService(Context.POWER_SERVICE);
        if (Pause.waiting() == 0 || !popsActive(ShadeService.this) || win != null || panelUp || pm != null && !pm.isInteractive() || km != null && km.isKeyguardLocked() || Flow.busy(ShadeService.this) && Habits.mode() != Habits.M_WALK) return;
        for (Intent i : Pause.take(ShadeService.this)) popLine(i);
    } };
    void pauseSoon() { hh.removeCallbacks(pauseOver); hh.postDelayed(pauseOver, 900); }
    private void popLine(Intent i) {
        String key = i.getStringExtra("key");
        for (int k = popNext.size() - 1; k >= 0; k--) if (key.equals(popNext.get(k).getStringExtra("key"))) popNext.remove(k);
        if (popView != null && !popView.key.equals(key) && (popView.rings || popView.stays || popView.big || popView.busy || popView.shownFor() < POP_LEAST)) {
            popNext.add(i);
            if (popNext.size() > 4) popNext.remove(0);
            hh.removeCallbacks(popTurn);
            if (!popView.rings) hh.postDelayed(popTurn, POP_LEAST);
            return;
        }
        popShow(i);
    }
    /** the next one's turn: the one that shows had its time */
    private final Runnable popTurn = new Runnable() { public void run() {
        if (popView != null && (popView.rings || popView.stays || popView.big || popView.busy)) return;      // it comes when that one goes (gone)
        while (!popNext.isEmpty()) {
            Intent i = popNext.remove(0);
            String k = i.getStringExtra("key");
            if (!k.startsWith("tnhud:") && Options.index(k) < 0) continue;
            popShow(i);
            if (!popNext.isEmpty()) hh.postDelayed(this, POP_LEAST);
            return;
        }
    } };

    private void popShow(Intent i) {
        final String key = i.getStringExtra("key"), pkg = i.getStringExtra("pkg");
        boolean locked = i.getBooleanExtra("locked", false);
        int at = Options.index(key);
        String[] smart = i.getStringArrayExtra("smart");
        if (smart != null && smart.length > 0) Moments.popSmart.put(key, smart);
        else Moments.popSmart.remove(key);
        String title = i.getStringExtra("title"), text = i.getStringExtra("text");
        if (locked) { title = at < 0 ? i.getStringExtra("app") : Link.lockTitle(this, at); text = at < 0 ? "" : Link.lockText(this, at); }
        if (i.hasExtra("prog")) text = (text == null || text.isEmpty() ? "" : text + ", ") + i.getIntExtra("prog", 0) + " %";
        final ShardView s = new ShardView(this, popHost, key, i.getStringExtra("app"), title, text, i.getLongExtra("when", System.currentTimeMillis()));
        s.col = ShardView.appColour(this, pkg);
        s.stays = i.getBooleanExtra("stays", false);
        s.sealed = locked;
        String cat = i.getStringExtra("cat"); boolean must = cat != null && MUST.contains(cat) || s.stays || getPackageName().equals(pkg) || key.startsWith("tnhud:") || i.getBooleanExtra("reply", false) || OtpHelper.extract(title, text) != null;
        if (!must && !locked && (popView == null || !popView.key.equals(key))) s.size = Purse.buy(this, pkg); else if (!must && !locked) s.size = popView.size;                  // the same one again is not paid twice
        boolean clears = i.getBooleanExtra("clear", true);
        if (!locked) {
            String full = i.getStringExtra("full");
            if (full != null && full.trim().length() > s.body.length() && !i.hasExtra("prog")) s.full = full.replace('\n', ' ').trim();
            byte[] pic = i.getByteArrayExtra("pic");
            if (pic != null) s.pic = android.graphics.BitmapFactory.decodeByteArray(pic, 0, pic.length);
            s.own = i.getStringArrayExtra("actT");
            android.os.Parcelable[] a = i.getParcelableArrayExtra("actI");
            if (s.own != null && a != null && a.length == s.own.length) {
                s.its = new android.app.PendingIntent[a.length];
                for (int k = 0; k < a.length; k++) s.its[k] = a[k] instanceof android.app.PendingIntent ? (android.app.PendingIntent) a[k] : null;
            } else s.own = null;
            s.message(new Runnable() { public void run() { popAnswer(s); } }, i.getBooleanExtra("reply", false), clears && !key.startsWith("tnhud:"));
        }
        if (!pop(s, new Object[]{i.getParcelableExtra("intent"), i.hasExtra("auto") ? i.getBooleanExtra("auto", false) && clears : clears, pkg, i.getStringExtra("channel")})) return;
        Feel.pop(this, pkg);
        Pause.shown(this, i);
        if (locked) return;
        if (Prefs.bool(sp, "tkEdgePulse", false)) {
            if (edgePulse == null) edgePulse = new EdgePulse(this, wm);
            int c0 = MetroIcons.app(this, i.getStringExtra("pkg"));
            edgePulse.fire(c0 != 0 ? c0 : Metro.ACCENT);
        }    }

    /** under the status bar, as wide as the screen; data: what a tap opens, whether that clears it, its app and channel. False when it can't be shown */
    boolean pop(ShardView s, Object[] data) {
        final ShardView was = popView;
        boolean same = was != null && was.key.equals(s.key);
        popData.clear();
        popData.put(s.key, data);
        popView = s;
        if (was != null) { popClose(); try { wm.removeView(was); } catch (IllegalArgumentException e) { Incidents.fail(this, "pop-up", e); } }
        WindowManager.LayoutParams lp = new WindowManager.LayoutParams(WindowManager.LayoutParams.MATCH_PARENT, s.heightPx(), TYPE_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN | (s.rings ? WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON : 0), PixelFormat.TRANSLUCENT);
        lp.gravity = Gravity.TOP | Gravity.START; lp.y = fullscreen ? 0 : statusBarHeight(); coverBars(lp); s.setLayoutParams(lp);
        try { wm.addView(s, lp); } catch (RuntimeException e) { popView = null; Incidents.fail(this, "pop-up", e); return false; }
        if (same) s.stay(s.life());
        else s.drop();
        hh.removeCallbacks(popWatch);
        hh.postDelayed(popWatch, 1500);
        return true;
    }
    /** its notification changed or went (read on the watch, taken back by its app): so does the pop-up */
    private final Runnable popWatch = new Runnable() {
        public void run() {
            ShardView s = popView;
            if (s == null || s.rings || s.key.startsWith("tnhud:") || s.busy) return;
            int i = Options.index(s.key);
            if (i < 0 && Link.live()) s.leave(0, -1);
            else if (i >= 0 && !popData.isEmpty() && s.shownFor() > 1200 && !s.sealed) {
                int pc = i < Link.nProg.length ? Link.nProg[i] : -1;
                String x = Moments.str(Link.nText, i);
                s.update(Moments.str(Link.nTitle, i), pc < 0 ? x : (x.isEmpty() ? "" : x + ", ") + Math.round(pc / 10f) + " %");
            }
        }
    };

    // ---- an answer typed right under the pop-up
    private View popField;
    private void popClose() {
        if (popField == null) return;
        View f = popField;
        popField = null;
        if (popView != null) popView.busy = false;
        try { wm.removeView(f); } catch (IllegalArgumentException e) { Incidents.fail(this, "pop-up answer", e); }
    }
    void popAnswer(final ShardView s) {
        if (popView != s || popField != null) return;
        s.busy = true;
        Pause.acted(s.key);
        s.stay(0);
        final android.content.Context t = new android.view.ContextThemeWrapper(this, android.R.style.Theme_Material);
        final android.widget.EditText e = new android.widget.EditText(t);
        final android.widget.LinearLayout r = new android.widget.LinearLayout(t) {
            @Override public boolean dispatchKeyEvent(KeyEvent k) {
                if (k.getKeyCode() == KeyEvent.KEYCODE_BACK) { if (k.getAction() == KeyEvent.ACTION_UP) { popClose(); s.stay(4000); } return true; }
                return super.dispatchKeyEvent(k);
            }
        };
        r.setBackgroundColor(0xFF000000);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setPadding(Math.round((6 + Threaded.ROOM + Threaded.TIME) * dp), 0, Math.round(16 * dp), Math.round(10 * dp));
        e.setTypeface(MetroShade.regular);
        e.setTextColor(Metro.TEXT);
        e.setHintTextColor(Metro.DIM);
        e.setTextSize(16);
        e.setHint("reply to " + s.title);
        e.setText(ShadeExtras.getDraft(s.key));
        e.setSelection(e.length());
        e.setMaxLines(4);
        e.setBackground(new Motion.Rule(s.col, Math.max(1, Math.round(dp))));
        e.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_FLAG_CAP_SENTENCES | android.text.InputType.TYPE_TEXT_FLAG_AUTO_CORRECT);
        e.setHorizontallyScrolling(false);
        e.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_SEND | android.view.inputmethod.EditorInfo.IME_FLAG_NO_EXTRACT_UI);
        final Runnable send = new Runnable() {
            public void run() {
                String a = e.getText().toString().trim();
                if (a.isEmpty()) return;
                Link.reply(ShadeService.this, s.key, a);
                ShadeExtras.clearDraft(s.key);
                MetroFx.pattern(ShadeService.this, MetroFx.SENT);
                popClose();
                s.leave(0, -1);
            }
        };
        e.addTextChangedListener(new android.text.TextWatcher() {
            public void beforeTextChanged(CharSequence x, int a, int b, int n) { }
            public void onTextChanged(CharSequence x, int a, int b, int n) { }
            public void afterTextChanged(android.text.Editable x) { ShadeExtras.saveDraft(s.key, x.toString()); }
        });
        e.setOnEditorActionListener(new android.widget.TextView.OnEditorActionListener() {
            public boolean onEditorAction(android.widget.TextView v, int id, KeyEvent k) { send.run(); return true; }
        });
        r.addView(e, new android.widget.LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        android.widget.TextView go = new android.widget.TextView(t);
        go.setText("send");
        go.setTypeface(MetroShade.regular);
        go.setTextColor(s.col);
        go.setTextSize(16);
        go.setGravity(Gravity.CENTER);
        go.setPadding(Math.round(18 * dp), 0, 0, 0);
        go.setMinHeight(Math.round(48 * dp));
        go.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { send.run(); } });
        go.setOnLongClickListener(new View.OnLongClickListener() { public boolean onLongClick(View v) {
            String a = e.getText().toString().trim(); if (a.isEmpty()) return false;
            SendLater.of(ShadeService.this, s.key, a, new Runnable() { public void run() { ShadeExtras.clearDraft(s.key); popClose(); s.leave(0, -1); } });
            return true;
        } });
        r.addView(go);
        WindowManager.LayoutParams lp = new WindowManager.LayoutParams(WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.WRAP_CONTENT, TYPE_OVERLAY, WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN, PixelFormat.TRANSLUCENT);
        lp.gravity = Gravity.TOP | Gravity.START;
        lp.y = (fullscreen ? 0 : statusBarHeight()) + s.heightPx() - Math.round(14 * dp);
        lp.softInputMode = WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE | WindowManager.LayoutParams.SOFT_INPUT_ADJUST_NOTHING;
        coverBars(lp);
        try { wm.addView(r, lp); popField = r; } catch (RuntimeException x) { s.busy = false; Incidents.fail(this, "pop-up answer", x); return; }
        App.backOn(r, new Runnable() { public void run() { popClose(); s.stay(4000); } });
        e.post(new Runnable() { public void run() { e.requestFocus(); ((android.view.inputmethod.InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE)).showSoftInput(e, 0); } });
    }

    /** the screen stays on while an app's rule asks for it: a window of one pixel says so, and nothing in the settings changes */
    static void keepOn(final boolean on) {
        final ShadeService s = instance; if (s == null) return;
        s.hh.post(new Runnable() { public void run() {
            if (on == (s.awake != null)) return;
            try {
                if (!on) { s.wm.removeView(s.awake); s.awake = null; return; }
                android.view.View v = new android.view.View(s); WindowManager.LayoutParams lp = new WindowManager.LayoutParams(1, 1, TYPE_OVERLAY,
                        WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON | WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE, android.graphics.PixelFormat.TRANSPARENT);
                lp.gravity = android.view.Gravity.TOP | android.view.Gravity.START; s.wm.addView(v, lp); s.awake = v;
            } catch (RuntimeException t) { s.awake = null; Incidents.fail(s, "keeping the screen on", t); }
        } });
    }
    private android.view.View awake;

    /** the app in front, or null */
    String front() { android.view.accessibility.AccessibilityNodeInfo r = getRootInActiveWindow(); return r == null || r.getPackageName() == null ? null : r.getPackageName().toString(); }

    final ShardView.Host popHost = new ShardView.Host() {
        public void open(ShardView s) {
            Object[] o = popData.get(s.key); if (o == null) return;
            Pause.acted(s.key);
            try {
                Shade.open(ShadeService.this, (String) o[2], (Boolean) o[1], (android.app.PendingIntent) o[0]);
                Learn.noteOpen(ShadeService.this, (String) o[2], System.currentTimeMillis()); int at = Options.index(s.key); if (at >= 0 && at < Link.nWhen.length) Pops.went(ShadeService.this, (String) o[2], Link.nWhen[at], 1, 0);
                if ((Boolean) o[1]) Link.send(ShadeService.this, "dismiss", s.key, 0);
            } catch (Exception e) {
                Incidents.fail(ShadeService.this, "pop-up open", e);
            }
        }
        public void clear(ShardView s) { if (!s.key.startsWith("tnhud:")) Link.send(ShadeService.this, "dismiss", s.key, 0); }
        public void grow(ShardView s) {
            if (popView != s) return;
            WindowManager.LayoutParams lp = (WindowManager.LayoutParams) s.getLayoutParams();
            lp.height = s.heightPx();
            try { wm.updateViewLayout(s, lp); } catch (IllegalArgumentException e) { Incidents.fail(ShadeService.this, "pop-up", e); }
        }
        public void away(ShardView s) { Object[] o = popData.get(s.key); if (o != null && o[2] != null) popQuiet.put((String) o[2], System.currentTimeMillis() + 60000L); }
        public void settings(ShardView s) {
            Object[] o = popData.get(s.key);
            if (o == null || o[2] == null) return;
            boolean ch = o.length > 3 && o[3] != null;
            Intent i = new Intent(ch ? android.provider.Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS : android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(android.provider.Settings.EXTRA_APP_PACKAGE, (String) o[2]);
            if (ch) i.putExtra(android.provider.Settings.EXTRA_CHANNEL_ID, (String) o[3]);
            Options.go(ShadeService.this, i);
        }
        public void gone(ShardView s) {
            if (popView != s) return;
            popClose();
            popView = null;
            Pause.gone(ShadeService.this);
            try { wm.removeView(s); } catch (IllegalArgumentException e) { Incidents.fail(ShadeService.this, "pop-up", e); }
            hh.removeCallbacks(popTurn);
            hh.postDelayed(popTurn, 150);
        }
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

    final android.content.BroadcastReceiver eventRx = new android.content.BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) {
            if (android.telephony.TelephonyManager.ACTION_PHONE_STATE_CHANGED.equals(i.getAction())) { HoloCall.onState(ShadeService.this, i); return; }
            if (Intent.ACTION_POWER_DISCONNECTED.equals(i.getAction())) { Incidents.log(c, "CHARGER OUT", ""); return; }
            if (Intent.ACTION_POWER_CONNECTED.equals(i.getAction())) { Incidents.log(c, "CHARGER IN", ""); return; }
            if (SPenSheet.ACTION_PEN.equals(i.getAction()) && !i.getBooleanExtra("penInsert", true)) { SPenSheet.show(ShadeService.this); return; }
        }
    };

    // ---- Metro lock screen touch layer: a transparent window over the lock tiles (One UI doesn't pass lock-screen taps
    //      to the wallpaper). Tap a tile to flip it; tap the notification tile to open it after unlocking, swipe it to step
    //      through, hold it to dismiss; hold the weather tile to open the weather app. Everything else reaches the keyguard.
    View lockView;
    Runnable lockHold;                                           // the lock layer's pending long press: dropped with the layer
    final android.os.Handler hh = new android.os.Handler(android.os.Looper.getMainLooper());
    private long presentAt;                                       // when the phone was unlocked, 0 while it is off
    final android.content.BroadcastReceiver screenRx = new android.content.BroadcastReceiver() {
        public void onReceive(Context c, Intent i) {
            hh.removeCallbacks(retry); hh.postDelayed(retry, 300);
            try {                                                  // lock views and how they end (Glances)
                // and the vault: what changed on the Mac
                if (Intent.ACTION_USER_PRESENT.equals(i.getAction())) {
                    Glances.unlocked(ShadeService.this);
                    Vault.sync(ShadeService.this);
                    MetroFx.cue(ShadeService.this, MetroFx.UNLOCK);
                }
                else if (Intent.ACTION_SCREEN_OFF.equals(i.getAction())) Glances.off(ShadeService.this);
                else if (Intent.ACTION_SCREEN_ON.equals(i.getAction())) {
                    android.app.KeyguardManager km = (android.app.KeyguardManager) getSystemService(KEYGUARD_SERVICE);
                    if (km != null && km.isKeyguardLocked()) Glances.on(ShadeService.this);
                }
            } catch (Throwable ignored) { }
            // the morning briefing starts at the first unlock
            if (Intent.ACTION_USER_PRESENT.equals(i.getAction())) {
                Ask.screenOn(true);
                presentAt = System.currentTimeMillis();
                Density.unlocked(ShadeService.this);
                Reason.unlocked(ShadeService.this);
                Pause.moved();
                Carry.sync();
                MetroLock.markSeen(ShadeService.this);
                MetroLock.lockView = -1;
                MetroLock.peekRow = null;
                Incidents.log(ShadeService.this, "UNLOCK", "");
                Day.unlocked(ShadeService.this);
                FocusTimer.unlocked(ShadeService.this);
                Rooms.unlocked(ShadeService.this);
            }
            if (Intent.ACTION_SCREEN_OFF.equals(i.getAction())) {
                Ask.screenOff();
                Carry.sync();
                layersOffUntil = 0;
                Look.looked(ShadeService.this, presentAt, System.currentTimeMillis());
                Reason.ended(ShadeService.this, presentAt);
                Visit.ended(presentAt, System.currentTimeMillis());
                presentAt = 0;
                Learn.screen(ShadeService.this, false);
                Density.set(ShadeService.this);
                Senses.stopPocket(ShadeService.this);
                timeTouch(true);
            }
            // next wake: the layers are back
            if (Intent.ACTION_SCREEN_ON.equals(i.getAction())) {
                screenBack = true;
                Ask.screenOn(false);
                timeTouch(false);
                Senses.startPocket(ShadeService.this);
                Habits.back(Learn.sp(ShadeService.this).getLong("lnOffAt", 0));
                Learn.screen(ShadeService.this, true);
                Density.set(ShadeService.this);
            }
            // SystemUI may have dropped the takeovers; batched steps arrive
            if (Intent.ACTION_SCREEN_ON.equals(i.getAction())) {
                Priv.reapply(ShadeService.this);
                Debloat.afterUpdate(ShadeService.this);
                Situ.flushSteps(ShadeService.this);
                Places.loud(ShadeService.this);
            }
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
                && sp.getBoolean("lkTouch", true);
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
        if (lockView != null) { follow(lockView, lockLp, a); return; }
        lockView = new View(this);
        lockView.setOnTouchListener(new View.OnTouchListener() {
            float x0, y0; boolean longed, seeking; int seekSeg = -1;
            final Runnable hold = lockHold = new Runnable() { public void run() { longed = true; lockView.performHapticFeedback(0); onHold(x0, y0); } };
            public boolean onTouch(View v, MotionEvent e) {
                if (Senses.inPocket()) return true;                 // in a pocket: touches on the lock screen are ignored
                switch (e.getActionMasked()) {
                    case MotionEvent.ACTION_OUTSIDE: outside(); break;
                    case MotionEvent.ACTION_DOWN: {
                        x0 = e.getRawX(); y0 = e.getRawY(); longed = false; seeking = false; ownDownAt = android.os.SystemClock.uptimeMillis(); keepAwake();
                        MetroFx.cue(ShadeService.this, MetroFx.TOUCH);
                        android.graphics.RectF tr = MetroLock.track;                       // along the track's line: seek
                        if (tr != null && tr.contains(x0, y0)) { seeking = true; MetroLock.scrubF = along(tr, x0); MetroLock.kickNow(); }
                        hh.postDelayed(hold, 550);
                        break;
                    }
                    case MotionEvent.ACTION_MOVE:
                        if (seeking) { android.graphics.RectF tr = MetroLock.track; if (tr != null) { MetroLock.scrubF = along(tr, e.getRawX());
                            int sg0 = (int) (MetroLock.scrubF * 72); if (sg0 != seekSeg) { seekSeg = sg0; MetroFx.seek(ShadeService.this, MetroLock.scrubF); }   // a tick per segment of tape
                            MetroLock.kickNow(); } break; }
                        if (Math.hypot(e.getRawX() - x0, e.getRawY() - y0) > 16 * dp) hh.removeCallbacks(hold);
                        break;
                    case MotionEvent.ACTION_UP: {
                        hh.removeCallbacks(hold);
                        if (seeking) {
                            seeking = false;
                            if (MetroLock.scrubF >= 0) Stage.seek(ShadeService.this, MetroLock.scrubF);
                            MetroLock.scrubF = -1;
                            v.performHapticFeedback(1);
                            MetroLock.kickNow();
                            break;
                        }
                        if (longed) break;
                        float dx = e.getRawX() - x0, dy = e.getRawY() - y0;
                        if (dy < -90 * dp && Math.abs(dy) > 1.5f * Math.abs(dx) && !inNote(x0, y0)) { unlockSwipe(); break; }   // a swipe up anywhere on the layers: unlock
                        if (Math.abs(dx) > 48 * dp && Math.abs(dx) > 1.5f * Math.abs(dy)) {
                            if (MetroLock.homeLayout) { v.performHapticFeedback(1); MetroLock.stepView(ShadeService.this, dx < 0 ? 1 : -1); }   // the timeline, terminal or dial: the next view, on the lock only
                        }
                        else if (Math.abs(dy) > 48 * dp && Math.abs(dy) > 1.5f * Math.abs(dx) && inNote(x0, y0)) noteSwipe(dy < 0);
                        else if (Math.hypot(dx, dy) < 16 * dp) { v.performHapticFeedback(1); onTap(x0, y0); }
                        break;
                    }
                    case MotionEvent.ACTION_CANCEL: hh.removeCallbacks(hold); if (seeking) { seeking = false; MetroLock.scrubF = -1; MetroLock.kickNow(); } break;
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
        if (lockHold != null) { hh.removeCallbacks(lockHold); lockHold = null; }
        if (lockView != null) try { wm.removeView(lockView); } catch (Throwable ignored) { }
        lockView = null;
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

    // ---- the lower deck: the status line (tap: next readout) and the media deck (keys, drag the
    //      bar to scrub). No toggles down here: the fingerprint sensor is right below, so stray touches stay harmless


    static int hit(android.graphics.RectF[] rs, float x, float y) {
        for (int i = 0; i < rs.length; i++) { android.graphics.RectF r = rs[i]; if (r != null && r.contains(x, y)) return i; }
        return -1;
    }


    boolean inNote(float x, float y) {
        android.graphics.RectF r = MetroLock.noteR;
        return r != null && r.contains(x, y);
    }

    void onTap(float x, float y) {
        if (android.os.SystemClock.uptimeMillis() < MetroLock.cardUntil) { MetroLock.cardUntil = 0; MetroLock.kickNow(); return; }   // owner card: any tap closes it
        int hl = hit(MetroLock.homeR, x, y);                      // the timeline's or the terminal's line: what it opens, after the unlock
        if (hl >= 0) {
            MetroFx.sound(this, MetroFx.TICK);                     // a row, the centre or a dot on the lock: the tile sound
            int[] hk = MetroLock.homeKind;
            if (hl < hk.length && hk[hl] == MetroLock.H_PEEK) { MetroLock.peek(hl); return; }   // a terminal line: its detail here, no unlock needed
            Runnable[] ops = MetroLock.homeOpen;
            final Runnable r = hl < ops.length ? ops[hl] : null;
            if (hl < hk.length && hk[hl] == MetroLock.H_NOW) {             // a row's key (music): at once, no unlock
                if (r != null) { MetroFx.cue(this, MetroFx.KEY); try { r.run(); } catch (Throwable ignored) { } hh.postDelayed(new Runnable() { public void run() { MetroLock.kickNow(); } }, 400); }
                return;
            }
            if (r != null) UnlockAct.run(this, new Runnable() { public void run() { try { r.run(); } catch (Throwable ignored) { } MetroLock.kickNow(); } });
            return;
        }
        if (inNote(x, y)) {
            final int i = MetroLock.noteShown;
            if (i < 0) return;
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


    /** how far along a line a finger is, 0..1 */
    static float along(android.graphics.RectF r, float x) { return Math.max(0, Math.min(1, (x - r.left) / Math.max(1, r.width()))); }

    void onHold(float x, float y) {
        int hl = hit(MetroLock.homeR, x, y);                      // the new notification's row: mute, snooze, mark read
        String[] hk = MetroLock.homeKeys;
        if (hl >= 0 && hl < hk.length && "new".equals(hk[hl])) { MetroLock.hackUntil = android.os.SystemClock.uptimeMillis() + 8000; MetroLock.kickNow(); return; }
        android.graphics.RectF st = MetroLock.statusR;
        if (st != null && st.contains(x, y)) {                     // hold the status line: the owner card for 20 s
            MetroLock.cardUntil = android.os.SystemClock.uptimeMillis() + 20000;
            MetroLock.kickNow();
            return;
        }
    }

    private final Chord chord = new Chord();
    private final Runnable chordCheck = new Runnable() { public void run() {
        if (chord.ready(android.os.SystemClock.uptimeMillis(), 700)) {                  // both volume keys held: Ask listens, from anywhere
            MetroFx.pattern(ShadeService.this, MetroFx.ANSWER);
            try { startActivity(AskAct.open(ShadeService.this, "listen", null)); } catch (Throwable ex) { Incidents.fail(ShadeService.this, "volume chord", ex); }
        }
    } };

    @Override protected boolean onKeyEvent(android.view.KeyEvent e) {
        if (e == null) return false;
        int code0 = e.getKeyCode();
        if ((code0 == android.view.KeyEvent.KEYCODE_VOLUME_UP || code0 == android.view.KeyEvent.KEYCODE_VOLUME_DOWN) && Prefs.bool(sp, "vcChord", true)) {
            int ac = e.getAction();
            if (ac == android.view.KeyEvent.ACTION_DOWN && e.getRepeatCount() == 0 || ac == android.view.KeyEvent.ACTION_UP) {
                chord.key(code0 == android.view.KeyEvent.KEYCODE_VOLUME_UP, ac == android.view.KeyEvent.ACTION_DOWN, android.os.SystemClock.uptimeMillis());
                if (chord.both != 0) hh.postDelayed(chordCheck, 720);
            }
        }
        if (!Prefs.bool(sp, "tkVol", false)) return false;
        int code = e.getKeyCode();
        if (code != android.view.KeyEvent.KEYCODE_VOLUME_UP && code != android.view.KeyEvent.KEYCODE_VOLUME_DOWN) return false;
        android.os.PowerManager pm = (android.os.PowerManager) getSystemService(Context.POWER_SERVICE);
        if (pm != null && !pm.isInteractive()) return false;        // leave screen-off volume keys to Time-by-touch
        if (volRail == null) volRail = new VolumeRail(this, wm);
        return volRail.onVolumeKey(code, e.getAction());
    }

    void showHudToast(final String msg) {
        hh.post(new Runnable() { public void run() {
            if (hudToast == null) hudToast = new HudToast(ShadeService.this, wm);
            hudToast.show(msg, Metro.ACCENT);
        } });
    }

    @Override public void onAccessibilityEvent(AccessibilityEvent e) {
        if (e == null) return;
        int type = e.getEventType();
        if (type == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
            CharSequence p0 = e.getPackageName();
            if (p0 != null) {
                String pk = p0.toString();
                // the app in front: the switcher opens on the one before it
                if (!pk.equals("com.android.systemui") && !pk.contains("inputmethod") && !pk.equals(getPackageName()) && !pk.equals(fgPkg)) {
                    fgPkg = pk;
                    Pause.moved();
                    Ctl.event("app:" + pk);
                }
                FocusShield.intercept(this, pk);
                AppRules.onForegroundFast(this, pk, e.getClassName() == null ? null : e.getClassName().toString());
            }
            return;
        }
        if (type == AccessibilityEvent.TYPE_VIEW_CLICKED || type == AccessibilityEvent.TYPE_VIEW_TEXT_CHANGED) {   // a demonstration being recorded (Demo)
            if (Demo.recording && !e.isPassword() && e.getPackageName() != null && !sensitivePkg(e.getPackageName().toString())) {
                android.view.accessibility.AccessibilityNodeInfo n = e.getSource();
                if (n != null) {
                    CharSequence t = n.getText(), d = n.getContentDescription();
                    String lab = type == AccessibilityEvent.TYPE_VIEW_CLICKED ? (t != null && t.length() > 0 ? t.toString() : d != null ? d.toString() : "") : (d != null && d.length() > 0 ? d.toString() : n.getHintText() != null ? n.getHintText().toString() : n.getViewIdResourceName() == null ? "" : n.getViewIdResourceName().replaceAll("^.*/", ""));
                    if (type == AccessibilityEvent.TYPE_VIEW_TEXT_CHANGED) { CharSequence nt = n.getText(); Demo.event(e.getPackageName().toString(), "type", lab, nt == null ? "" : nt.toString()); }
                    else Demo.event(e.getPackageName().toString(), "tap", lab, "");
                    n.recycle();
                }
            }
            return;
        }
        if (type != AccessibilityEvent.TYPE_NOTIFICATION_STATE_CHANGED) return;
        if (!Prefs.bool(sp, "tkToast", false)) return;
        if (getPackageName().equals(String.valueOf(e.getPackageName()))) return;
        CharSequence cls = e.getClassName();
        if (cls == null || !cls.toString().contains("Toast")) return;
        java.util.List<CharSequence> txt = e.getText();
        if (txt == null || txt.isEmpty()) return;
        StringBuilder b = new StringBuilder();
        for (CharSequence cs : txt) if (cs != null && cs.length() > 0) { if (b.length() > 0) b.append(' '); b.append(cs); }
        if (b.length() == 0) return;
        if (hudToast == null) hudToast = new HudToast(this, wm);
        int col = e.getPackageName() == null ? Metro.ACCENT : MetroIcons.app(this, e.getPackageName().toString());
        hudToast.show(b.toString(), col != 0 ? col : Metro.ACCENT);
    }
    @Override public void onInterrupt() { }

    @Override public void onDestroy() {
        instance = null;
        Carry.sync();
        WatchServer.stop();
        PcHome.stop(); CtlDo.stop();
        Devices.stop(this);
        Situ.watchSteps(this, false); Tracker.disarm(this); AppRules.gone(this);
        Priv.listeners.remove(privL);
        if (swipe != null) swipe.stop();
        Priv.takeovers(this);                                      // without the panel, the shade goes back to One UI
        Link.listen(linkL, false);
        try { sp.unregisterOnSharedPreferenceChangeListener(prefL); } catch (Throwable ignored) { }
        removeStrip();
        removeLock();
        try { unregisterReceiver(screenRx); } catch (Throwable ignored) { }
        try { unregisterReceiver(eventRx); } catch (Throwable ignored) { }
        try { unregisterReceiver(packageRx); } catch (Throwable ignored) { }
        Ntfy.stop(this);
        if (win != null) try { wm.removeView(win); } catch (Throwable ignored) { }
        win = null; shade = null;
        if (fullDet != null) try { wm.removeView(fullDet); } catch (Throwable ignored) { }
        if (bar != null) { try { wm.removeView(bar); } catch (Throwable ignored) { } try { unregisterReceiver(barRx); } catch (Throwable ignored) { } }
        if (popView != null) try { wm.removeView(popView); } catch (Throwable ignored) { }
        if (volRail != null) volRail.hide();
        if (edgePulse != null) edgePulse.detach();
        if (hudToast != null) hudToast.hide();
        DeskGlance.stop();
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
    /** gesture navigation is on: a swipe in from either side edge is Back, so nothing of TN-HUD's may sit there */
    boolean gestureNav() {
        try { return android.provider.Settings.Secure.getInt(getContentResolver(), "navigation_mode", 0) == 2; } catch (Throwable t) { return false; }
    }

    void addSideStrip(final int side) {
        sideStrip = new View(this);
        if (sp.getBoolean("shShow", false)) sideStrip.setBackgroundColor(0x667DCFFF);
        sideStrip.setOnTouchListener(new View.OnTouchListener() {
            float x0, y0; long t0; boolean fired;
            public boolean onTouch(View v, MotionEvent e) {
                if (e.getActionMasked() == MotionEvent.ACTION_DOWN) { x0 = e.getRawX(); y0 = e.getRawY(); t0 = e.getEventTime(); fired = false; }
                else if (e.getActionMasked() == MotionEvent.ACTION_MOVE && !fired) {
                    // only a quick, clearly sideways swipe in (409): a scroll near the edge that drifts sideways no longer opens it
                    float dx = e.getRawX() - x0, dy = Math.abs(e.getRawY() - y0);
                    boolean in = side == 2 ? dx > 56 * dp : dx < -56 * dp;
                    if (in && Math.abs(dx) > 2.5f * dy && e.getEventTime() - t0 < 350) { fired = true; v.performHapticFeedback(1); open(); }
                    else if (dy > 24 * dp) fired = true;              // it went up or down: a scroll, not this
                }
                return true;
            }
        });
        int h = getResources().getDisplayMetrics().heightPixels;
        WindowManager.LayoutParams lp = new WindowManager.LayoutParams(Math.round(10 * dp), Math.round(h * 0.25f), TYPE_OVERLAY,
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
            final Runnable holdRun = new Runnable() { public void run() {
                if (fired) return;
                fired = true;
                strip.performHapticFeedback(0);
                int w = getResources().getDisplayMetrics().widthPixels;
                if (x0 >= w / 2f) PowerSheet.show(ShadeService.this);
                else ModeEngine.showSheet(ShadeService.this);
            } };
            public boolean onTouch(View v, MotionEvent e) {
                switch (e.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        x0 = e.getRawX(); y0 = e.getRawY(); t0 = e.getEventTime(); fired = false;
                        v.removeCallbacks(holdRun);
                        v.postDelayed(holdRun, 520L);
                        break;
                    case MotionEvent.ACTION_MOVE:
                        if (Math.hypot(e.getRawX() - x0, e.getRawY() - y0) > 16 * dp) v.removeCallbacks(holdRun);
                        if (!fired && e.getRawY() - y0 > 28 * dp) { fired = true; open(); }
                        else if (!fired && Math.abs(e.getRawX() - x0) > 40 * dp && Math.abs(e.getRawX() - x0) > 2 * Math.abs(e.getRawY() - y0)) {
                            fired = true; v.performHapticFeedback(1); showSwitcher();   // sideways along the status bar: the app switcher
                        }
                        break;
                    case MotionEvent.ACTION_UP:                       // a tap (the system never cancelled it)
                        v.removeCallbacks(holdRun);
                        if (!fired && Math.hypot(e.getRawX() - x0, e.getRawY() - y0) < 24 * dp && e.getEventTime() - t0 < 500) {
                            fired = true; v.performHapticFeedback(1);
                            if (bar != null && bar.isShown() && e.getRawX() > getResources().getDisplayMetrics().widthPixels - 72 * dp) bar.showTime();   // the battery figure: how long it lasts
                            else if (bar != null && bar.isShown() && e.getRawX() < 72 * dp && (Cyber.Netwatch.camActive || Cyber.Netwatch.micActive)) PrivacySheet.show(ShadeService.this);
                            else open();
                        }
                        break;
                    default:                                          // ACTION_CANCEL: Android's shade took the swipe
                        v.removeCallbacks(holdRun);
                        break;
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
        if (!gestureNav()) addSideStrip(2);                        // the panel comes from the left (411); with gesture navigation that edge is Back's   // with gesture navigation the side edges are Back's (410): the panel still slides in from that side, opened from the top
    }

    /** lay the window out over the status bar and the camera cutout */
    static void coverBars(WindowManager.LayoutParams lp) {
        if (android.os.Build.VERSION.SDK_INT >= 30) { lp.setFitInsetsTypes(0); lp.setFitInsetsIgnoringVisibility(true); }
        if (android.os.Build.VERSION.SDK_INT >= 28) lp.layoutInDisplayCutoutMode = android.os.Build.VERSION.SDK_INT >= 30
                ? WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS : WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
    }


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

    // ---------------------------------------------------------------- on-demand screen context & UI pilot for Ask
    static volatile String lastScreenText, lastScreenPkg;
    static volatile long lastScreenAt;

    static boolean sensitivePkg(String pkg) {
        if (pkg == null) return false;
        String p = pkg.toLowerCase(java.util.Locale.ROOT);
        return p.indexOf("1password") >= 0 || p.indexOf("bitwarden") >= 0 || p.indexOf("keepass") >= 0
                || p.indexOf("protonpass") >= 0 || p.indexOf("dashlane") >= 0 || p.indexOf("authenticator") >= 0
                || p.indexOf("authy") >= 0 || p.indexOf("revolut") >= 0 || p.indexOf("sparkasse") >= 0
                || p.indexOf("commerzbank") >= 0 || p.indexOf("paypal") >= 0 || p.indexOf("n26") >= 0
                || p.indexOf("ing.diba") >= 0 || p.indexOf("bank") >= 0;
    }

    /** Walks the active window's AccessibilityNodeInfo tree once (on-demand only; zero idle polling; skips password/banking screens). */
    static String captureScreenText() {
        ShadeService s = instance;
        if (s == null) return null;
        try {
            android.view.accessibility.AccessibilityNodeInfo root = s.getRootInActiveWindow();
            if (root == null) return null;
            String pkg = root.getPackageName() == null ? "" : root.getPackageName().toString();
            if (pkg.equals(s.getPackageName())) { root.recycle(); return lastScreenText; }
            if (sensitivePkg(pkg)) {
                root.recycle();
                lastScreenPkg = pkg;
                lastScreenText = "";
                lastScreenAt = 0L;
                return null;
            }
            StringBuilder sb = new StringBuilder();
            int[] count = {0};
            walkNode(root, sb, 0, count);
            root.recycle();
            String txt = sb.toString().trim();
            if (!txt.isEmpty()) {
                lastScreenPkg = pkg;
                lastScreenText = txt;
                lastScreenAt = System.currentTimeMillis();
            }
            return txt.isEmpty() ? null : ("App on screen: " + pkg + "\n" + txt);
        } catch (Throwable t) {
            return null;
        }
    }

    private static void walkNode(android.view.accessibility.AccessibilityNodeInfo n, StringBuilder sb, int depth, int[] count) {
        if (n == null || depth > 14 || count[0] > 140 || sb.length() > 2400 || n.isPassword()) return;
        count[0]++;
        CharSequence t = n.getText(), d = n.getContentDescription();
        String s = t != null && t.length() > 0 ? t.toString().trim() : d != null && d.length() > 0 ? d.toString().trim() : null;
        if (s != null && !s.isEmpty()) {
            if (sb.length() > 0) sb.append('\n');
            if (n.isClickable()) sb.append("[BTN] ");
            else if (n.isEditable()) sb.append("[INPUT] ");
            sb.append(s.length() > 180 ? s.substring(0, 179) + "\u2026" : s);
        }
        int ch = n.getChildCount();
        for (int i = 0; i < ch && sb.length() <= 2400; i++) {
            android.view.accessibility.AccessibilityNodeInfo c = n.getChild(i);
            if (c != null) { walkNode(c, sb, depth + 1, count); c.recycle(); }
        }
    }

    /** Executes one confirmed UI pilot step on the active window via AccessibilityService. */
    static String performUiAction(String action, String target, String text) {
        ShadeService s = instance;
        if (s == null) return "TN-HUD Accessibility service isn't enabled.";
        try {
            if ("back".equals(action)) { s.performGlobalAction(GLOBAL_ACTION_BACK); return "Pressed Back."; }
            if ("home".equals(action)) { s.performGlobalAction(GLOBAL_ACTION_HOME); return "Went Home."; }
            android.view.accessibility.AccessibilityNodeInfo root = s.getRootInActiveWindow();
            if (root == null) return "No active window available.";
            if ("scroll_down".equals(action) || "scroll_up".equals(action)) {
                boolean ok = scrollNode(root, "scroll_down".equals(action));
                root.recycle();
                return ok ? ("Scrolled " + ("scroll_down".equals(action) ? "down." : "up.")) : "No scrollable container found.";
            }
            if (target == null || target.trim().isEmpty()) { root.recycle(); return "No UI target specified."; }
            android.view.accessibility.AccessibilityNodeInfo hit = findNode(root, target.trim().toLowerCase(java.util.Locale.ROOT), 0);
            if (hit == null) { root.recycle(); return "Couldn't find \"" + target + "\" on screen."; }
            boolean ok;
            if ("type".equals(action)) {
                android.os.Bundle args = new android.os.Bundle();
                args.putCharSequence(android.view.accessibility.AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text == null ? "" : text);
                ok = hit.performAction(android.view.accessibility.AccessibilityNodeInfo.ACTION_SET_TEXT, args);
            } else {
                android.view.accessibility.AccessibilityNodeInfo clk = hit;
                while (clk != null && !clk.isClickable()) clk = clk.getParent();
                ok = (clk != null ? clk : hit).performAction(android.view.accessibility.AccessibilityNodeInfo.ACTION_CLICK);
            }
            root.recycle();
            return ok ? (("type".equals(action) ? "Typed into " : "Tapped ") + target + ".") : ("Action failed on " + target + ".");
        } catch (Throwable t) {
            return "UI action error: " + t.getMessage();
        }
    }

    private static android.view.accessibility.AccessibilityNodeInfo findNode(android.view.accessibility.AccessibilityNodeInfo n, String needle, int depth) {
        if (n == null || depth > 14) return null;
        CharSequence t = n.getText(), d = n.getContentDescription();
        if ((t != null && t.toString().toLowerCase(java.util.Locale.ROOT).indexOf(needle) >= 0)
                || (d != null && d.toString().toLowerCase(java.util.Locale.ROOT).indexOf(needle) >= 0)) return n;
        for (int i = 0; i < n.getChildCount(); i++) {
            android.view.accessibility.AccessibilityNodeInfo c = n.getChild(i);
            if (c == null) continue;
            android.view.accessibility.AccessibilityNodeInfo r = findNode(c, needle, depth + 1);
            if (r != null) { if (r != c) c.recycle(); return r; }
            c.recycle();
        }
        return null;
    }

    /** writes into the field of the app in front, the one with the focus or the first; false when there is none */
    static boolean write(String text) {
        ShadeService s = instance; android.view.accessibility.AccessibilityNodeInfo root = s == null ? null : s.getRootInActiveWindow(); if (root == null) return false;
        android.view.accessibility.AccessibilityNodeInfo f = root.findFocus(android.view.accessibility.AccessibilityNodeInfo.FOCUS_INPUT);
        if (f == null || !f.isEditable()) f = field(root, 0);
        if (f == null || f.isPassword()) return false;
        android.os.Bundle b = new android.os.Bundle();
        b.putCharSequence(android.view.accessibility.AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text);
        return f.performAction(android.view.accessibility.AccessibilityNodeInfo.ACTION_SET_TEXT, b);
    }
    private static android.view.accessibility.AccessibilityNodeInfo field(android.view.accessibility.AccessibilityNodeInfo n, int depth) {
        if (n == null || depth > 20) return null;
        if (n.isEditable()) return n;
        for (int i = 0; i < n.getChildCount(); i++) {
            android.view.accessibility.AccessibilityNodeInfo r = field(n.getChild(i), depth + 1);
            if (r != null) return r;
        }
        return null;
    }

    private static boolean scrollNode(android.view.accessibility.AccessibilityNodeInfo n, boolean down) {
        if (n == null) return false;
        if (n.isScrollable()) return n.performAction(down ? android.view.accessibility.AccessibilityNodeInfo.ACTION_SCROLL_FORWARD : android.view.accessibility.AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD);
        for (int i = 0; i < n.getChildCount(); i++) {
            android.view.accessibility.AccessibilityNodeInfo c = n.getChild(i);
            if (c == null) continue;
            boolean ok = scrollNode(c, down);
            c.recycle();
            if (ok) return true;
        }
        return false;
    }
}
