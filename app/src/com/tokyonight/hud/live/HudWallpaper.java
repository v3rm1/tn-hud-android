package com.tokyonight.hud.live;

import android.app.ActivityManager;
import android.location.Address;
import android.location.Geocoder;
import android.location.Location;
import android.location.LocationListener;
import android.location.LocationManager;
import android.content.ComponentName;
import android.media.MediaMetadata;
import android.media.audiofx.Visualizer;
import android.media.session.MediaController;
import android.media.session.MediaSessionManager;
import android.media.session.PlaybackState;
import java.util.List;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.telephony.TelephonyManager;
import android.text.format.DateFormat;
import java.lang.reflect.Method;
import java.net.URL;
import org.json.JSONObject;
import android.app.AlarmManager;
import android.app.NotificationManager;
import android.media.AudioManager;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.TrafficStats;
import android.os.PowerManager;
import android.app.KeyguardManager;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.os.BatteryManager;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.os.StatFs;
import android.os.SystemClock;
import android.service.wallpaper.WallpaperService;
import android.view.Surface;
import android.view.SurfaceHolder;
import java.util.Calendar;
import java.util.Locale;

/**
 * State machine:
 *   keyguard showing           -> LOCKED     (20 fps, only while visible)
 *   keyguard dismissed         -> UNLOCKING  (60 fps, 1.4 s)
 *   afterwards / home screen   -> STATIC     (single frame; redrawn on visibility, minute tick, battery change)
 * Preview (system picker) loops lock -> unlock -> dashboard as a demo.
 */
public class HudWallpaper extends WallpaperService {
    @Override public Engine onCreateEngine() { return new HudEngine(); }

    class HudEngine extends Engine implements HudSampler.Host {
        HudSampler s;
        HudRenderer.Data d;

        // ---- HudSampler.Host: settings that only matter for drawing, and the HUD's own tab switching
        public void drawPrefs(SharedPreferences sp, float[] tsc) {
            cmdTap = sp.getBoolean("cmdTap", false);
            r.setTextScales(tsc[0], tsc[1]);
            vPage = Math.max(0, Math.min(2, sp.getInt("vPage", 0)));
            updatePaging();
        }
        public boolean launcherMode() { return launcherMode; }
        final Handler h = new Handler(Looper.getMainLooper());
        final HudRenderer r = new HudRenderer();
        final long t0 = SystemClock.uptimeMillis();
        KeyguardManager km;
        int mode = HudRenderer.STATIC;
        long unlockAt;
        boolean visible, ready, hw = true, registered;
        /** lock screen: motion alert (only after the phone has been still for 3 s), spectrum ring. */
        long lockLive(long now) {
            s.setSensors(visible && s.lockMotion);
            if (s.sensorsOn && (s.lastA[0] != 0 || s.lastA[1] != 0 || s.lastA[2] != 0)) {
                float a = (float) Math.sqrt(s.lastA[0] * s.lastA[0] + s.lastA[1] * s.lastA[1] + s.lastA[2] * s.lastA[2]);
                float dev = Math.abs(a - 9.81f);
                float w = (float) Math.sqrt(s.lastG[0] * s.lastG[0] + s.lastG[1] * s.lastG[1] + s.lastG[2] * s.lastG[2]);
                if (dev < 0.35f && w < 0.15f) { if (s.stillSince == 0) s.stillSince = now; }
                else if (dev > 1.2f || w > 0.8f) {
                    if (s.stillSince != 0 && now - s.stillSince > 3000) s.alertUntil = now + 2500;
                    s.stillSince = 0;
                }
            }
            d.alertLeft = Math.max(0, s.alertUntil - now);
            if (d.metroLock) return d.alertLeft > 0 ? 150 : Math.max(33, Math.min(1000, d.lockFrameMs));   // Metro: live tiles flip now and then
            return d.saver || (!d.charging && d.battery <= 20) ? 250 : 50;   // HUD lock: 20 fps, 4 fps on low battery
        }

        Paint redP;

        /** night mode (a muted slate; pref redMode): 0 off, 1 at night (sun < -6 deg), 2 aurora GO in the dark, 3 always */
        boolean redNow() {
            android.content.SharedPreferences rp = getSharedPreferences("hud", Context.MODE_PRIVATE);
            int m = rp.getInt("redMode", 0);
            if (m == 3) return true;
            if (d.metroLock && (MetroLock.situ == Situ.NIGHT || MetroLock.situ == Situ.AMBIENT)) return true;   // situational lock: the muted night look at night (ambient at home has its own look)
            if (m == 0 || Double.isNaN(d.obsLat)) return false;
            double sa = Astro.pos(Astro.SUN, System.currentTimeMillis(), d.obsLat, d.obsLon)[0];
            return m == 1 ? sa < -6 : d.aur == 2 && sa < -12;
        }

        Paint redPaint() {
            if (redP == null) {
                redP = new Paint();
                // night mode: everything as a dim, muted slate (white lands near #596185), easy on the eyes in the dark
                redP.setColorFilter(new android.graphics.ColorMatrixColorFilter(new android.graphics.ColorMatrix(new float[]{
                        0.0744f, 0.2503f, 0.0253f, 0, 0,   0.0808f, 0.2718f, 0.0274f, 0, 0,   0.1106f, 0.3719f, 0.0375f, 0, 0,   0, 0, 0, 1, 0})));
            }
            return redP;
        }

        /** light tick through the vibrator (EFFECT_TICK / EFFECT_CLICK on Android 10+, 12 ms pulse before) */
        void haptic(boolean click) {
            if (!getSharedPreferences("hud", Context.MODE_PRIVATE).getBoolean("haptic", true)) return;
            try {
                android.os.Vibrator v = (android.os.Vibrator) getSystemService(Context.VIBRATOR_SERVICE);
                if (v == null || !v.hasVibrator()) return;
                if (Build.VERSION.SDK_INT >= 29) {
                    Class<?> ve = Class.forName("android.os.VibrationEffect");
                    Object eff = ve.getMethod("createPredefined", int.class).invoke(null, click ? 0 : 2);
                    android.os.Vibrator.class.getMethod("vibrate", ve).invoke(v, eff);
                } else v.vibrate(12);
            } catch (Throwable ignored) { }
        }

        /** switch the virtual tab by context; a manual tab tap wins until the screen goes off */
        public void autoView() {
            if (s.avOverride || !d.splitPages || !d.virtualPages) return;
            SharedPreferences sp = getSharedPreferences("hud", Context.MODE_PRIVATE);
            int want = -1;
            if (want < 0 && sp.getBoolean("avHead", false) && s.headphones()) want = HudRenderer.MOD_MUSIC;
            if (want < 0 && sp.getBoolean("avCharge", false) && d.charging) want = HudRenderer.MOD_DEV;
            if (want < 0 && sp.getBoolean("avNight", false) && !Double.isNaN(d.obsLat)
                    && Astro.pos(Astro.SUN, System.currentTimeMillis(), d.obsLat, d.obsLon)[0] < -6) want = HudRenderer.MOD_SKY;
            if (want < 0 && sp.getBoolean("avMorning", false)) {
                int hr = Calendar.getInstance().get(Calendar.HOUR_OF_DAY);
                if (hr >= 5 && hr < 10) want = HudRenderer.MOD_CAL;
            }
            if (want < 0 || want == s.avLast) return;
            int[] vt = new int[3]; int nt = d.visibleTabs(vt);
            for (int i = 0; i < nt; i++) {
                if (d.mods[1 + vt[i]][want]) {
                    s.avLast = want;
                    if (i != vPage) {
                        vPage = i; sp.edit().putInt("vPage", vPage).apply();
                        pageAt = SystemClock.uptimeMillis(); updatePaging(); frame();
                    }
                    return;
                }
            }
        }

        final Runnable tick = new Runnable() { public void run() { frame(); } };

        final BroadcastReceiver rx = new BroadcastReceiver() {
            @Override public void onReceive(Context ctx, Intent i) {
                if (isPreview()) return;
                String a = i.getAction();
                if (Intent.ACTION_SCREEN_OFF.equals(a)) {
                    mode = HudRenderer.LOCKED; s.mode = mode; h.removeCallbacks(tick); s.avOverride = false; s.avLast = -1;
                } else if (Intent.ACTION_USER_PRESENT.equals(a)) {
                    s.countUnlock();
                    if (mode == HudRenderer.LOCKED) startUnlock();
                }
            }
        };
        /** new data from the sampler: redraw if this engine is on screen and not mid-animation */
        final Runnable onData = new Runnable() { public void run() { if (visible && mode == HudRenderer.STATIC) frame(); } };

        @Override public void onCreate(SurfaceHolder sh) {
            setTouchEventsEnabled(true);
            s = isPreview() ? new HudSampler(HudWallpaper.this, true) : HudSampler.get(HudWallpaper.this);
            d = s.d;
            if (isPreview()) s.host = this;
            try {
                java.io.InputStream in = getAssets().open("stars.bin");
                java.io.ByteArrayOutputStream bo = new java.io.ByteArrayOutputStream();
                byte[] buf = new byte[8192]; int n;
                while ((n = in.read(buf)) > 0) bo.write(buf, 0, n);
                in.close();
                r.setStars(bo.toByteArray());
            } catch (Exception ignored) { }
            try { r.setClockTypeface(android.graphics.Typeface.createFromAsset(getAssets(), "JetBrainsMono-Regular.ttf")); }
            catch (Exception ignored) { }
            r.lockPainter = MetroLock.create(HudWallpaper.this);
            if (!isPreview()) MetroLock.kick = new Runnable() { public void run() { h.post(new Runnable() { public void run() { if (visible) { h.removeCallbacks(tick); h.post(tick); } } }); } };
            super.onCreate(sh);
            km = (KeyguardManager) getSystemService(Context.KEYGUARD_SERVICE);
            IntentFilter f = new IntentFilter();
            f.addAction(Intent.ACTION_SCREEN_OFF);
            f.addAction(Intent.ACTION_USER_PRESENT);
            registerReceiver(rx, f);
            registered = true;
            s.listen(onData, true);
            if (!isPreview() && km != null && km.isKeyguardLocked()) { mode = HudRenderer.LOCKED; s.mode = mode; }
        }

        @Override public void onDestroy() {
            h.removeCallbacks(tick);
            s.listen(onData, false);
            s.release("wallpaper");
            if (registered) { try { unregisterReceiver(rx); } catch (Exception ignored) { } registered = false; }
            super.onDestroy();
        }

        void startUnlock() {
            mode = HudRenderer.UNLOCKING;
            unlockAt = SystemClock.uptimeMillis();
            s.refresh();
            s.sample();
            if (visible) frame();
        }

        @Override public void onVisibilityChanged(boolean v) {
            visible = v;
            if (v) { if (!isPreview()) s.host = this; s.acquire("wallpaper"); } else s.release("wallpaper");   // the data runs while this engine (the lock screen) shows
            if (!v && !isPreview()) HudBus.widget(null);
            if (!v) s.setPassive(false);                            // re-registered by prefs() on the next refresh
            if (v && zoom < 0.02f) drawerOpen = false;            // back on home after an app (launched from the drawer or not)
            if (!v) {
                h.removeCallbacks(tick);
                s.setSensors(false);
                s.setLab(false);
                s.setViz(false);
                if (mode == HudRenderer.UNLOCKING) mode = HudRenderer.STATIC;   // unlocked straight into an app
                return;
            }
            s.refresh();
            s.stillSince = 0; s.alertUntil = 0;
            if (!isPreview()) {
                boolean locked = km != null && km.isKeyguardLocked();
                if (locked) { if (mode != HudRenderer.UNLOCKING) mode = HudRenderer.LOCKED; }
                else if (mode == HudRenderer.LOCKED) { startUnlock(); return; }
            }
            frame();
        }

        @Override public Bundle onCommand(String action, int x, int y, int z, Bundle extras, boolean resultRequested) {
            // Earliest unlock signal where the platform sends it; USER_PRESENT and polling are the fallbacks.
            if (!isPreview() && "android.wallpaper.keyguardgoingaway".equals(action) && mode == HudRenderer.LOCKED) startUnlock();
            // TN-HUD launcher: it owns the touches and forwards them; while it is in front, raw touches are ignored
            if ("tnhud.launcher".equals(action)) {
                launcherMode = z == 1; launcherAt = System.currentTimeMillis(); d.launcherMode = launcherMode;
                SharedPreferences lsp = getSharedPreferences("hud", Context.MODE_PRIVATE);
                if (launcherMode) { drawerOpen = false; d.noDock = true; } else d.noDock = lsp.getBoolean("noDock", false);
                d.widgetLabel = lsp.getInt("wgId", -1) >= 0 ? lsp.getString("wgLabel", "WIDGET") : null;
                if (visible && mode == HudRenderer.STATIC) frame();
            }
            if ("tnhud.drawer".equals(action)) { boolean was = launcherDrawer; launcherDrawer = z == 1; if (was && !launcherDrawer && visible) frame(); }
            if ("tnhud.covered".equals(action)) { boolean was = launcherCovered; launcherCovered = z == 1; if (was && !launcherCovered && visible) frame(); }
            if ("tnhud.tap".equals(action) && mode == HudRenderer.STATIC && !launcherDrawer) { launcherAt = System.currentTimeMillis(); onTap(x, y); }
            if ("tnhud.page".equals(action) && mode == HudRenderer.STATIC && d.virtualPages) {
                int[] vt = new int[3]; int nt = d.visibleTabs(vt);
                if (nt > 1) {
                    vPage = ((vPage + z) % nt + nt) % nt; s.avOverride = true;
                    getSharedPreferences("hud", Context.MODE_PRIVATE).edit().putInt("vPage", vPage).apply();
                    pageAt = SystemClock.uptimeMillis(); updatePaging(); haptic(false); frame();
                }
            }
            if ("android.wallpaper.tap".equals(action)) {
                if (!cmdTap) { cmdTap = true; getSharedPreferences("hud", Context.MODE_PRIVATE).edit().putBoolean("cmdTap", true).apply(); }
                if (mode == HudRenderer.STATIC) onTap(x, y);
            }
            return super.onCommand(action, x, y, z, extras, resultRequested);
        }

        long pageAt = -100000, tapAt = -100000, lastTapUp, pendAt, pendArg;
        int lastTapX, lastTapY, pendAct = -1;
        boolean cmdTap, launcherMode, launcherDrawer, launcherCovered; long launcherAt;

        int offPages = 1, offPage, vPage;
        float tdx, tdy; long tdt;

        /** paging source: launcher offsets if it reports more than one page, else tappable tabs */
        void updatePaging() {
            int nt = d.visibleTabs(new int[3]);
            d.pages = Math.max(1, nt);
            if (offPages > 1) { d.page = Math.min(offPage, d.pages - 1); d.virtualPages = false; }
            else { d.page = Math.min(vPage, d.pages - 1); d.virtualPages = true; }
        }

        /** raw touches reach the wallpaper on most launchers; used for the tab bar only (icons may sit over other panels) */
        /**
         * Android hands the wallpaper every touch on a window that shows it, and One UI's app drawer does,
         * so a tap on an app in the drawer would also hit the HUD underneath. There is no "drawer open" API,
         * so follow the gestures: swipe up on home opens the drawer; swipe down, back (edge swipe), the home
         * gesture (from the bottom edge), leaving and returning to home, or the launcher zooming the
         * wallpaper back to 0 close it.
         */
        boolean drawerOpen; float zoom;
        float drawerScroll;                                      // estimated scroll of the vertical app list, px (0 = top)
        float vy; long lastMoveT; float lastMoveY;

        public void onZoomChanged(float z) {                     // no @Override: not in the android-23 compile jar           // API 30+: launchers zoom the wallpaper for drawer / recents
            zoom = z;
            if (z < 0.02f && drawerByZoom) { drawerOpen = false; drawerByZoom = false; }
            else if (z >= 0.02f) { drawerOpen = true; drawerByZoom = true; }
        }
        boolean drawerByZoom;

        @Override public void onTouchEvent(android.view.MotionEvent e) {
            if (mode != HudRenderer.STATIC || launcherMode) return;
            int a = e.getActionMasked();
            if (a == android.view.MotionEvent.ACTION_DOWN) { tdx = e.getX(); tdy = e.getY(); tdt = e.getEventTime(); vy = 0; lastMoveT = tdt; lastMoveY = tdy; }
            else if (a == android.view.MotionEvent.ACTION_MOVE) {
                long t = e.getEventTime();
                if (t > lastMoveT) { vy = 0.6f * vy + 0.4f * (e.getY() - lastMoveY) * 1000f / (t - lastMoveT); lastMoveT = t; lastMoveY = e.getY(); }
            }
            else if (a == android.view.MotionEvent.ACTION_UP) {
                float dn = getResources().getDisplayMetrics().density, slop = 12 * dn;
                float dx = e.getX() - tdx, dy = e.getY() - tdy;
                int sw = getResources().getDisplayMetrics().widthPixels, sh = getResources().getDisplayMetrics().heightPixels;
                boolean vertical = Math.abs(dy) > 60 * dn && Math.abs(dy) > 1.5f * Math.abs(dx);
                if (tdy > sh - 48 * dn && dy < -40 * dn) { drawerOpen = false; return; }              // home gesture
                if ((tdx < 24 * dn || tdx > sw - 24 * dn) && Math.abs(dx) > 40 * dn) { drawerOpen = false; return; }   // back gesture
                // vertical app drawer: the first swipe up opens it; later swipes scroll the list. Swipe down only closes it
                // when the list is (estimated to be) at the top: drag distance plus a fling allowance (~0.35 s of release speed)
                if (vertical) {
                    float travel = Math.abs(dy) + (Math.signum(vy) == Math.signum(dy) ? Math.abs(vy) * 0.35f : 0);
                    if (dy < 0) {
                        if (!drawerOpen) { drawerOpen = true; drawerScroll = 0; }
                        else drawerScroll += travel;
                    } else if (drawerOpen && !drawerByZoom) {
                        if (drawerScroll <= 8 * dn) drawerOpen = false;
                        else drawerScroll = Math.max(0, drawerScroll - travel);
                    }
                    return;
                }
                if (drawerOpen || zoom >= 0.02f) return;                                                // taps belong to the drawer
                if (!getSharedPreferences("hud", Context.MODE_PRIVATE).getBoolean("hudTaps", true)) return;
                if (e.getEventTime() - tdt < 350 && Math.hypot(dx, dy) < slop) {
                    int hitId = r.hit(e.getX(), e.getY());
                    boolean tab = hitId >= HudRenderer.HIT_TAB0 && hitId < HudRenderer.HIT_TAB0 + 3;
                    // launcher tap signal seen -> raw touches only for tabs (icons may cover other targets);
                    // never seen (One UI) -> raw touches are the only way in, so use them for everything
                    if (tab || (!cmdTap && hitId != HudRenderer.HIT_NONE)) onTap((int) e.getX(), (int) e.getY());
                }
            }
        }

        /** taps on empty home-screen areas (launcher sends WallpaperManager.COMMAND_TAP) */
        void onTap(int x, int y) {
            if ((drawerOpen && !launcherMode) || zoom >= 0.02f || !getSharedPreferences("hud", Context.MODE_PRIVATE).getBoolean("hudTaps", true)) return;
            long nowT = SystemClock.uptimeMillis();
            // the same physical tap can arrive twice (raw touch + launcher command): same place, within 150 ms
            if (nowT - lastTapUp < 150 && Math.abs(x - lastTapX) < 40 && Math.abs(y - lastTapY) < 40) return;
            int hitId = r.hit(x, y);
            if (hitId == HudRenderer.HIT_NONE) return;
            lastTapUp = nowT; lastTapX = x; lastTapY = y;
            SharedPreferences sp0 = getSharedPreferences("hud", Context.MODE_PRIVATE);
            if (HudRenderer.systemAction(hitId)) {               // 0 = off, 1 = single tap, 2 = double tap
                int mode = sp0.getInt("sysTaps", 2);
                if (mode == 0) return;
                if (mode == 2 && !(pendAct == hitId && pendArg == r.hitArg && nowT - pendAt < 600)) {
                    pendAct = hitId; pendArg = r.hitArg; pendAt = nowT; haptic(false);
                    d.tapHintUntil = System.currentTimeMillis() + 600; d.tapHintY0 = r.hitY0;
                    frame();
                    h.postDelayed(new Runnable() { public void run() { if (visible) frame(); } }, 650);
                    return;
                }
                pendAct = -1; d.tapHintUntil = 0;
            }
            if (hitId == HudRenderer.A_WX && !sp0.getBoolean("wxTap", false)) {      // weather app off: tap flips to the 12 h strip
                boolean show = d.wallMs >= d.wxHourlyUntil;
                d.wxHourlyUntil = show ? System.currentTimeMillis() + 20000L : 0;
                haptic(false); frame();
                if (show) h.postDelayed(new Runnable() { public void run() { if (visible) frame(); } }, 20100);
                return;
            }
            if (hitId == HudRenderer.A_SKYOBJ) {
                int b = (int) r.hitArg;
                boolean same = d.skySel == b && System.currentTimeMillis() < d.skySelUntil;
                d.skySel = same ? -1 : b; d.skySelUntil = same ? 0 : System.currentTimeMillis() + 15000L;
                haptic(false); frame();
                if (!same) h.postDelayed(new Runnable() { public void run() { if (visible) frame(); } }, 15100);
                return;
            }
            haptic(hitId != HudRenderer.A_SKYMODE && hitId != HudRenderer.A_UTC && hitId != HudRenderer.HIT_DIAL
                    && hitId != HudRenderer.A_CALVIEW && hitId != HudRenderer.HIT_MOTION && !(hitId >= HudRenderer.HIT_TAB0 && hitId < HudRenderer.HIT_TAB0 + 3));
            SharedPreferences sp = getSharedPreferences("hud", Context.MODE_PRIVATE);
            SharedPreferences.Editor e = sp.edit();
            if (hitId >= HudRenderer.HIT_TAB0 && hitId < HudRenderer.HIT_TAB0 + 3) {
                int pg = hitId - HudRenderer.HIT_TAB0;
                s.avOverride = true;
                if (d.virtualPages && pg != vPage) { vPage = pg; e.putInt("vPage", vPage); pageAt = nowT; updatePaging(); }
            }
            else if (hitId == HudRenderer.A_SKYMODE) { d.skyMode = (int) r.hitArg; e.putInt("skyMode", d.skyMode); }
            else if (hitId == HudRenderer.A_UTC) { d.clockUtc = !d.clockUtc; e.putBoolean("clockUtc", d.clockUtc); }
            else if (hitId == HudRenderer.HIT_DIAL) { d.dialMoon = !d.dialMoon; e.putBoolean("dialMoon", d.dialMoon); }
            else if (hitId == HudRenderer.A_CALVIEW) { d.calView = (int) r.hitArg; e.putInt("calView", d.calView); }
            else if (hitId == HudRenderer.HIT_MOTION) { d.motionWin = d.motionWin == 15 ? 60 : 15; d.clearMotion(); e.putInt("motionWin", d.motionWin); }
            else launchFor(hitId, r.hitArg, sp);
            e.apply();
            tapAt = SystemClock.uptimeMillis();
            frame();
        }

        // ---- widget-style shortcuts
        boolean launch(Intent i) {
            if (i == null) return false;
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED);
            try { startActivity(i); return true; } catch (Throwable t) { return false; }
        }

        Intent app(String pkg) {
            try { return pkg == null ? null : getPackageManager().getLaunchIntentForPackage(pkg); } catch (Throwable t) { return null; }
        }

        void launchFor(int act, long arg, SharedPreferences sp) {
            switch (act) {
                case HudRenderer.A_CLOCKAPP:
                    if (!launch(new Intent(android.provider.AlarmClock.ACTION_SHOW_ALARMS))) launch(app("com.sec.android.app.clockpackage"));
                    break;
                case HudRenderer.A_WX: {
                    String pk = sp.getString("wxApp", null);
                    if (launch(app(pk))) break;
                    launch(app("com.sec.android.daemonapp"));                                  // Samsung Weather; no web fallback
                    break;
                }
                case HudRenderer.A_BATT: launch(new Intent(Intent.ACTION_POWER_USAGE_SUMMARY)); break;
                case HudRenderer.A_STORAGE: launch(new Intent(android.provider.Settings.ACTION_INTERNAL_STORAGE_SETTINGS)); break;
                case HudRenderer.A_DEVCARE:
                    if (!launch(app("com.samsung.android.lool"))) launch(new Intent(android.provider.Settings.ACTION_DEVICE_INFO_SETTINGS));
                    break;
                case HudRenderer.A_BT: launch(new Intent(android.provider.Settings.ACTION_BLUETOOTH_SETTINGS)); break;
                case HudRenderer.A_NET:
                    if (Build.VERSION.SDK_INT < 29 || !launch(new Intent("android.settings.panel.action.INTERNET_CONNECTIVITY")))
                        launch(new Intent(android.provider.Settings.ACTION_WIRELESS_SETTINGS));
                    break;
                case HudRenderer.A_EVENT: {
                    int i = (int) arg;
                    if (i < 0 || i >= d.evN) break;
                    Intent v = new Intent(Intent.ACTION_VIEW, android.content.ContentUris.withAppendedId(android.provider.CalendarContract.Events.CONTENT_URI, d.evId[i]));
                    v.putExtra(android.provider.CalendarContract.EXTRA_EVENT_BEGIN_TIME, d.evB[i]);
                    v.putExtra(android.provider.CalendarContract.EXTRA_EVENT_END_TIME, d.evE[i]);
                    launch(v);
                    break;
                }
                case HudRenderer.A_DAY:
                    launch(new Intent(Intent.ACTION_VIEW, android.net.Uri.parse("content://com.android.calendar/time/" + arg)));
                    break;
                case HudRenderer.A_NEWEVENT: {
                    long t = (System.currentTimeMillis() / 3600000L + 1) * 3600000L;      // next full hour
                    Intent n = new Intent(Intent.ACTION_INSERT).setData(android.provider.CalendarContract.Events.CONTENT_URI);
                    n.putExtra(android.provider.CalendarContract.EXTRA_EVENT_BEGIN_TIME, t);
                    n.putExtra(android.provider.CalendarContract.EXTRA_EVENT_END_TIME, t + 3600000L);
                    launch(n);
                    break;
                }
                case HudRenderer.A_SEARCH:
                    if (!launch(new Intent("android.search.action.GLOBAL_SEARCH"))) launch(app("com.google.android.googlequicksearchbox"));
                    break;
                case HudRenderer.A_VOICE:
                    if (!launch(new Intent("android.speech.action.WEB_SEARCH"))) launch(new Intent("android.intent.action.VOICE_COMMAND"));
                    break;
                case HudRenderer.A_SHORTCUT: {
                    int i = (int) arg;
                    if (i < 0 || i >= s.scPkg.length || s.scPkg[i] == null) break;
                    if (Shortcuts.DIAL.equals(s.scPkg[i])) { if (!launch(new Intent(Intent.ACTION_DIAL))) launch(app("com.samsung.android.dialer")); }
                    else launch(app(s.scPkg[i]));
                    break;
                }
                case HudRenderer.A_MEMCLEAN:                     // only Device care can actually clear memory (Android 14+)
                    if (!launch(new Intent("com.samsung.android.sm.ACTION_RAM")) && !launch(app("com.samsung.android.lool")))
                        launch(new Intent(android.provider.Settings.ACTION_DEVICE_INFO_SETTINGS));
                    break;
                case HudRenderer.A_MEDIA_PREV:
                    if (Link.mediaActive()) Link.send(HudWallpaper.this, "media", "prev", 0); else mediaKey(android.view.KeyEvent.KEYCODE_MEDIA_PREVIOUS);
                    break;
                case HudRenderer.A_MEDIA_PLAY:
                    if (Link.mediaActive()) Link.send(HudWallpaper.this, "media", "toggle", 0); else mediaKey(android.view.KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE);
                    d.mPlaying = !d.mPlaying; break;
                case HudRenderer.A_MEDIA_NEXT:
                    if (Link.mediaActive()) Link.send(HudWallpaper.this, "media", "next", 0); else mediaKey(android.view.KeyEvent.KEYCODE_MEDIA_NEXT);
                    break;
                case HudRenderer.A_MUSIC_APP:
                    if (Link.mPkg != null && Link.live() && launch(app(Link.mPkg))) break;
                    if (!("SPOTIFY".equals(d.mApp) && launch(app("com.spotify.music")))) launch(app("com.sec.android.app.music"));
                    break;
                case HudRenderer.A_NOTE_NEW: shareTo("com.samsung.android.app.notes"); break;
                case HudRenderer.A_KEEP_NEW: shareTo("com.google.android.keep"); break;
                case HudRenderer.A_NOTES_APP: launch(app("com.samsung.android.app.notes")); break;
                case HudRenderer.A_KEEP_APP: launch(app("com.google.android.keep")); break;
            }
        }

        /** media keys go to whichever session is active; no permission needed */
        void mediaKey(int code) {
            try {
                AudioManager au = (AudioManager) getSystemService(Context.AUDIO_SERVICE);
                au.dispatchMediaKeyEvent(new android.view.KeyEvent(android.view.KeyEvent.ACTION_DOWN, code));
                au.dispatchMediaKeyEvent(new android.view.KeyEvent(android.view.KeyEvent.ACTION_UP, code));
            } catch (Throwable ignored) { }
        }

        /** "new note": an empty text share opens the editor in Samsung Notes / Keep */
        void shareTo(String pkg) {
            Intent i = new Intent(Intent.ACTION_SEND).setType("text/plain").setPackage(pkg).putExtra(Intent.EXTRA_TEXT, "");
            if (!launch(i)) launch(app(pkg));
        }

        /** One UI / Launcher3 report the home page through wallpaper offsets; no step = single page or unsupported */
        @Override public void onOffsetsChanged(float xo, float yo, float xs, float ys, int xp, int yp) {
            int pages = xs > 0 && xs < 1 ? Math.round(1f / xs) + 1 : 1;
            int pg = pages > 1 ? Math.round(xo / xs) : 0;
            if (pages != offPages || pg != offPage) {
                boolean changed = pages > 1 && offPages > 1 && pg != offPage;
                offPages = pages; offPage = pg;
                updatePaging();
                if (changed) pageAt = SystemClock.uptimeMillis();
                if (visible && mode == HudRenderer.STATIC) frame();
            }
        }

        @Override public void onSurfaceChanged(SurfaceHolder sh, int format, int w, int hgt) {
            super.onSurfaceChanged(sh, format, w, hgt);
            r.setSize(w, hgt); ready = true; frame();
        }

        @Override public void onSurfaceRedrawNeeded(SurfaceHolder sh) { frame(); }

        @Override public void onSurfaceDestroyed(SurfaceHolder sh) {
            ready = false; h.removeCallbacks(tick);
            super.onSurfaceDestroyed(sh);
        }

        void frame() {
            h.removeCallbacks(tick);
            if (!ready) return;
            long now = SystemClock.uptimeMillis();
            d.wallMs = System.currentTimeMillis();
            int m; float u = 0; long delay = -1;
            if (isPreview()) {
                long k = (now - t0) % 6500;
                if (k < 2400) { m = HudRenderer.LOCKED; delay = 50; }
                else if (k < 2400 + HudRenderer.UNLOCK_MS) { m = HudRenderer.UNLOCKING; u = k - 2400; delay = 16; }
                else { m = HudRenderer.STATIC; s.sample(); delay = Math.min(live(now), 6500 - k); }
            } else {
                if (mode == HudRenderer.LOCKED && visible && km != null && !km.isKeyguardLocked()) { mode = HudRenderer.UNLOCKING; unlockAt = now; }
                if (mode == HudRenderer.UNLOCKING && now - unlockAt >= HudRenderer.UNLOCK_MS) mode = HudRenderer.STATIC;
                m = mode; u = now - unlockAt; s.mode = mode;
                if (m == HudRenderer.STATIC || m == HudRenderer.LOCKED) s.sample();
                if (m == HudRenderer.UNLOCKING) { mode = HudRenderer.STATIC; m = mode; s.mode = mode; }   // no HUD unlock reveal: straight to the backdrop
                delay = m == HudRenderer.LOCKED ? lockLive(now) : -1;   // the backdrop is one still frame
            }
            d.pageAnim = Math.min(1f, (now - pageAt) / 450f);
            d.tapAnim = Math.min(1f, (now - tapAt) / 250f);
            if (m == HudRenderer.STATIC && (d.pageAnim < 1f || d.tapAnim < 1f)) delay = 16;        // 60 fps only during transitions
            if ((m != HudRenderer.STATIC && m != HudRenderer.LOCKED) || !visible) { s.setSensors(false); s.setViz(false); }
            if (m != HudRenderer.STATIC || !visible) s.setLab(false);
            render(m, now - t0, u);
            if (visible && delay >= 0) h.postDelayed(tick, delay);
        }

        /** home-screen live mode: motion at 4 Hz if enabled, otherwise 1 Hz (clock seconds + telemetry). */
        long live(long now) {
            s.setSensors(visible && d.motionOn && d.labShown);
            s.setLab(visible && d.motionOn && d.labShown);
            s.labCompute();
            if (s.sensorsOn && now - s.lastMotion >= (d.motionWin == 60 ? 950 : 200)) {
                d.pushMotion(s.lastA[0], s.lastA[1], s.lastA[2], s.lastG[0], s.lastG[1], s.lastG[2]);
                s.lastMotion = now;
            }
            boolean playing = d.mActive && d.mPlaying;
            d.mPos = playing && s.mPosAt > 0 ? s.mPosBase + (long) ((SystemClock.elapsedRealtime() - s.mPosAt) * s.mSpeed) : s.mPosBase;
            return s.sensorsOn ? 250 : 1000;
        }

        /** what the wallpaper shows when it's seen without the lock screen (One UI's app switcher draws it behind the cards,
         *  and the keyguard reveals it while unlocking): the Metro start's own black, with the accent glowing from the top */
        final Paint bp = new Paint();
        void backdrop(Canvas c) {
            int w = c.getWidth(), h0 = c.getHeight();
            c.drawColor(0xFF000000);
            bp.setShader(new android.graphics.LinearGradient(0, 0, 0, h0 * 0.45f, (0x26 << 24) | (Metro.ACCENT & 0xFFFFFF), 0, android.graphics.Shader.TileMode.CLAMP));
            c.drawRect(0, 0, w, h0 * 0.45f, bp);
        }

        void render(int m, long clock, float u) {
            SurfaceHolder sh = getSurfaceHolder();
            Surface sf = sh.getSurface();
            Canvas c = null;
            boolean usedHw = false;
            if (hw) {
                try { c = sf.lockHardwareCanvas(); usedHw = c != null; }
                catch (Throwable e) { hw = false; c = null; }
            }
            if (c == null) { try { c = sh.lockCanvas(); } catch (Throwable e) { c = null; } }
            if (c == null) return;
            long ft = System.nanoTime();
            boolean red = redNow();
            try {
                if (red) c.saveLayer(null, redPaint());
                if (m == HudRenderer.LOCKED || isPreview()) r.draw(c, m, clock, u, d);
                else backdrop(c);                                  // unlocked: home is the Metro start; the HUD dashboard is retired
                if (red) c.restore();
                boolean show = m == HudRenderer.STATIC && r.wgShown && launcherMode && !isPreview();
                HudBus.widget(show ? new int[]{r.wgL, r.wgT, r.wgR, r.wgB} : null);
            }
            finally {
                s.frameNs += System.nanoTime() - ft; s.frames++;
                try { if (usedHw) sf.unlockCanvasAndPost(c); else sh.unlockCanvasAndPost(c); }
                catch (Throwable ignored) { }
            }
        }
    }
}
