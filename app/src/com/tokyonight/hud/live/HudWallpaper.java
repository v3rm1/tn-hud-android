package com.tokyonight.hud.live;

import android.content.SharedPreferences;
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

/**
 * State machine:
 *   keyguard showing           -> LOCKED     (20 fps, only while visible)
 *   keyguard dismissed         -> UNLOCKING  (60 fps, 1.4 s)
 *   afterwards / home screen   -> STATIC     (single frame; redrawn on visibility, minute tick, battery change)
 * Preview (system picker) loops lock -> unlock -> dashboard as a demo.
 */
public class HudWallpaper extends WallpaperService {
    @Override public Engine onCreateEngine() { return new HudEngine(); }

    /** What Surface.lockHardwareCanvas does, with a renderer of our own, because ours can let go: a wallpaper keeps four full-screen buffers
     *  (70 MB) for as long as its surface lives, also behind an opaque home. Without a surface the renderer leaves it, and the
     *  buffers go, but for the one on the screen; the next frame takes it up again. */
    @android.annotation.TargetApi(29)
    static final class Painter {
        private android.graphics.HardwareRenderer hr; private android.graphics.RenderNode node; private Surface on;
        Canvas begin(Surface s, int w, int h) {
            if (hr == null) { node = new android.graphics.RenderNode("wallpaper"); node.setClipToBounds(false); hr = new android.graphics.HardwareRenderer(); hr.setContentRoot(node); hr.setOpaque(true); }
            if (on != s) { hr.setSurface(s); on = s; }
            node.setPosition(0, 0, w, h);
            return node.beginRecording(w, h);
        }
        void end() { node.endRecording(); hr.createRenderRequest().setVsyncTime(System.nanoTime()).syncAndDraw(); }
        void leave() { if (hr == null) return; hr.setSurface(null); hr.destroy(); hr = null; node = null; on = null; }
    }

    class HudEngine extends Engine implements HudSampler.Host {
        private final Painter painter = Build.VERSION.SDK_INT >= 29 ? new Painter() : null; private int sw, sh0;
        /** hidden for a moment: the buffers go back */
        private final Runnable rest = new Runnable() { public void run() { if (!visible && painter != null) painter.leave(); } };
        HudSampler s;
        HudRenderer.Data d;

        // ---- HudSampler.Host: settings that only matter for drawing, and the HUD's own tab switching
        public void drawPrefs(SharedPreferences sp, float[] tsc) {
            r.setTextScales(tsc[0], tsc[1]);
        }
        public void autoView() { }                                 // the dashboard's tabs are gone (403)
        final Handler h = new Handler(Looper.getMainLooper());
        final HudRenderer r = new HudRenderer();
        final long t0 = SystemClock.uptimeMillis();
        KeyguardManager km;
        int mode = HudRenderer.STATIC;
        long unlockAt;
        boolean visible, ready, hw = true, registered;
        Paint redP;

        /** night mode (a subtle cool slate tint; pref redMode): 0 off, 1 at night (sun < -6 deg), 2 aurora GO in the dark, 3 always */
        boolean redNow() {
            android.content.SharedPreferences rp = Prefs.of(HudWallpaper.this);
            int m = rp.getInt("redMode", 0);
            if (m == 3) return true;
            if (m == 0 || Double.isNaN(d.obsLat)) return false;
            double sa = Astro.pos(Astro.SUN, System.currentTimeMillis(), d.obsLat, d.obsLon)[0];
            return m == 1 ? sa < -6 : d.aur == 2 && sa < -12;
        }

        Paint redPaint() {
            if (redP == null) {
                redP = new Paint();
                // night mode: subtle cool Tokyo Night tint that preserves full home-like legibility (white lands near #CBD3F5)
                redP.setColorFilter(new android.graphics.ColorMatrixColorFilter(new android.graphics.ColorMatrix(new float[]{
                        0.80f, 0, 0, 0, 0,   0, 0.83f, 0, 0, 0,   0, 0, 0.96f, 0, 0,   0, 0, 0, 1, 0})));
            }
            return redP;
        }

        final Runnable tick = new Runnable() { public void run() { frame(); } };

        final BroadcastReceiver rx = new BroadcastReceiver() {
            @Override public void onReceive(Context ctx, Intent i) {
                if (isPreview()) return;
                String a = i.getAction();
                if (Intent.ACTION_SCREEN_OFF.equals(a)) {
                    mode = HudRenderer.LOCKED; s.mode = mode; h.removeCallbacks(tick);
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
            h.removeCallbacks(tick); h.removeCallbacks(rest);
            if (painter != null) painter.leave();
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
            h.removeCallbacks(rest); if (!v) h.postDelayed(rest, 1500);
            if (v) { if (!isPreview()) s.host = this; s.acquire("wallpaper"); } else s.release("wallpaper");   // the data runs while this engine (the lock screen) shows
            if (!v) s.setPassive(false);                            // re-registered by prefs() on the next refresh
            if (!v) {
                h.removeCallbacks(tick);
                if (mode == HudRenderer.UNLOCKING) mode = HudRenderer.STATIC;   // unlocked straight into an app
                return;
            }
            s.refresh();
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

        @Override public void onSurfaceChanged(SurfaceHolder sh, int format, int w, int hgt) {
            super.onSurfaceChanged(sh, format, w, hgt);
            if (painter != null) painter.leave();                  // the surface may be another one, or another size
            sw = w; sh0 = hgt; r.setSize(w, hgt); ready = true; frame();
        }

        @Override public void onSurfaceRedrawNeeded(SurfaceHolder sh) { frame(); }

        @Override public void onSurfaceDestroyed(SurfaceHolder sh) {
            ready = false; h.removeCallbacks(tick); h.removeCallbacks(rest);
            if (painter != null) painter.leave();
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
                delay = m == HudRenderer.LOCKED ? Math.max(33, Math.min(1000, d.lockFrameMs)) : -1;   // the lock asks for its next frame; the backdrop is one still frame
            }
            render(m, now - t0, u);
            if (visible && delay >= 0) h.postDelayed(tick, delay);
        }

        /** what the wallpaper shows when it's seen without the lock screen (One UI's app switcher draws it behind the cards,
         *  and the keyguard reveals it while unlocking): the Metro start's own black, with the accent glowing from the top */
        final Paint bp = new Paint();
        void backdrop(Canvas c) {
            int w = c.getWidth();
            c.drawColor(0xFF000000);
            bp.setShader(null);
            bp.setColor(Metro.ACCENT);
            c.drawRect(0, 0, w, Math.max(1f, getResources().getDisplayMetrics().density), bp);
        }

        void render(int m, long clock, float u) {
            SurfaceHolder sh = getSurfaceHolder();
            Surface sf = sh.getSurface();
            Canvas c = null;
            boolean usedHw = false;
            if (hw) {
                try { c = painter != null ? painter.begin(sf, sw, sh0) : sf.lockHardwareCanvas(); usedHw = c != null; }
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
                try { if (usedHw && painter != null) { painter.end(); if (!visible) { h.removeCallbacks(rest); h.postDelayed(rest, 1500); } } else if (usedHw) sf.unlockCanvasAndPost(c); else sh.unlockCanvasAndPost(c); }
                catch (Throwable ignored) { }
            }
        }
    }
}
