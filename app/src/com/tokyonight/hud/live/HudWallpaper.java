package com.tokyonight.hud.live;

import android.content.SharedPreferences;
import android.media.AudioManager;
import android.app.KeyguardManager;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.service.wallpaper.WallpaperService;
import android.view.Surface;
import android.view.SurfaceHolder;
import java.util.Calendar;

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
            r.setTextScales(tsc[0], tsc[1]);
        }
        public boolean launcherMode() { return true; }             // TN-HUD's launcher is the home: the HUD dashboard is gone
        public void autoView() { }                                 // the dashboard's tabs are gone (403)
        final Handler h = new Handler(Looper.getMainLooper());
        final HudRenderer r = new HudRenderer();
        final long t0 = SystemClock.uptimeMillis();
        KeyguardManager km;
        int mode = HudRenderer.STATIC;
        long unlockAt;
        boolean visible, ready, hw = true, registered;
        /** lock screen: motion alert (only after the phone has been still for 3 s), spectrum ring. */
        long lockLive(long now) {
            s.setSensors(visible && s.lockMotion, false);
            if (s.sensorsOn && (s.lastA[0] != 0 || s.lastA[1] != 0 || s.lastA[2] != 0)) {
                float a = (float) Math.sqrt(s.lastA[0] * s.lastA[0] + s.lastA[1] * s.lastA[1] + s.lastA[2] * s.lastA[2]);
                float dev = Math.abs(a - 9.81f);
                float w = s.gyroOn ? (float) Math.sqrt(s.lastG[0] * s.lastG[0] + s.lastG[1] * s.lastG[1] + s.lastG[2] * s.lastG[2]) : 0;   // gravity alone on the lock screen
                if (dev < 0.35f && w < 0.15f) { if (s.stillSince == 0) s.stillSince = now; }
                else if (dev > 1.2f || w > 0.8f) {
                    if (s.stillSince != 0 && now - s.stillSince > 3000) s.alertUntil = now + 2500;
                    s.stillSince = 0;
                }
            }
            d.alertLeft = Math.max(0, s.alertUntil - now);
            return d.alertLeft > 0 ? 150 : Math.max(33, Math.min(1000, d.lockFrameMs));   // the one lock asks for its next frame
        }

        Paint redP;

        /** night mode (a muted slate; pref redMode): 0 off, 1 at night (sun < -6 deg), 2 aurora GO in the dark, 3 always */
        boolean redNow() {
            android.content.SharedPreferences rp = Prefs.of(HudWallpaper.this);
            int m = rp.getInt("redMode", 0);
            if (m == 3) return true;
            if ((MetroLock.situ == Situ.NIGHT || MetroLock.situ == Situ.AMBIENT)) return true;   // situational lock: the muted night look at night (ambient at home has its own look)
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
            if (!Prefs.of(HudWallpaper.this).getBoolean("msHaptics", true)) return;
            try {
                android.os.Vibrator v = (android.os.Vibrator) getSystemService(Context.VIBRATOR_SERVICE);
                if (v == null || !v.hasVibrator()) return;
                if (Build.VERSION.SDK_INT >= 29) {
                    v.vibrate(android.os.VibrationEffect.createPredefined(click ? android.os.VibrationEffect.EFFECT_CLICK : android.os.VibrationEffect.EFFECT_TICK));
                } else v.vibrate(12);
            } catch (Throwable ignored) { }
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
            return super.onCommand(action, x, y, z, extras, resultRequested);
        }

        long pageAt = -100000, tapAt = -100000, lastTapUp, pendAt, pendArg;
        int lastTapX, lastTapY, pendAct = -1;
        boolean cmdTap, launcherMode, launcherDrawer, launcherCovered; long launcherAt;

        int offPages = 1, offPage, vPage;
        float tdx, tdy; long tdt;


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

        boolean drawerByZoom;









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
                m = HudRenderer.LOCKED; delay = 50;                // the picker's preview: the lock, as it is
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
            if ((m != HudRenderer.STATIC && m != HudRenderer.LOCKED) || !visible) { s.setSensors(false); }
            if (m != HudRenderer.STATIC || !visible) s.setLab(false);
            render(m, now - t0, u);
            if (visible && delay >= 0) h.postDelayed(tick, delay);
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
                else backdrop(c);                                  // unlocked: home is the one home; the HUD dashboard is gone (403)
                if (red) c.restore();
            }
            finally {
                s.frameNs += System.nanoTime() - ft; s.frames++;
                try { if (usedHw) sf.unlockCanvasAndPost(c); else sh.unlockCanvasAndPost(c); }
                catch (Throwable ignored) { }
            }
        }
    }
}
