package com.tokyonight.hud.live;

import java.util.Locale;

/**
 * Swipe up and hold from the bottom edge opens TN-HUD's switcher (takeover tkSwipe, with One UI's recents switched off).
 * Apps can't receive the system's navigation gestures, so with Shizuku TN-HUD reads the touchscreen's raw events as the
 * shell user ("getevent -l"): only coordinates, no content. The first finger is followed; a touch that starts in the
 * bottom 3.5 % of the screen, rises at least 8 % of it and then holds (nearly) still for 110 ms opens the switcher, once per
 * gesture; the same finger then goes on to choose on the switcher's arc, and letting go there jumps. One UI's own home gesture still works as before (a quick swipe up). Portrait only.
 */
final class EdgeSwipe {
    final ShadeService s;
    Priv.Stream st;
    boolean starting;   // looking for the touchscreen, before the stream exists
    float maxX = 4095, maxY = 4095;
    // first finger (slot 0)
    int slot, id0 = -1; float x, y, y0, lastX, lastY; long stillSince; boolean candidate, fired, dirty;

    EdgeSwipe(ShadeService s) { this.s = s; }

    /** a live stream (or one on its way); a stream whose process ended (Shizuku restarted, getevent died) doesn't count */
    boolean running() { return starting || (st != null && !st.ended); }

    /** check again in a few seconds: Shizuku may not be serving yet, or has just restarted */
    void retry() {
        s.hh.postDelayed(new Runnable() { public void run() { if (ShadeService.instance == s) s.edgeSwipe(); } }, 3000);
    }

    void start() {
        if (running()) return;
        st = null; starting = true;
        new Thread(new Runnable() { public void run() {
            // the touchscreen: a multi-touch device, preferring one named "touchscreen" (Samsung also lists a "sec_touchpad"
            // with the same axes, which isn't the screen)
            String dev = null; float bx = 4095, by = 4095; boolean named = false;
            String info = Priv.run("getevent -pl");
            if (info != null) {
                String cur = null, name = ""; float cx = -1, cy = -1;
                for (String ln : (info + "\nadd device /end").split("\n")) {
                    String t = ln.trim();
                    if (t.startsWith("add device")) {
                        if (cur != null && cx > 0 && cy > 0) {
                            boolean isScreen = name.contains("touchscreen");
                            if (dev == null || (isScreen && !named)) { dev = cur; bx = cx; by = cy; named = isScreen; }
                        }
                        cur = t.substring(t.indexOf('/')).trim(); name = ""; cx = -1; cy = -1;
                        continue;
                    }
                    if (t.startsWith("name:")) name = t.toLowerCase(Locale.ROOT);
                    else if (t.startsWith("ABS_MT_POSITION_X")) cx = max(t);
                    else if (t.startsWith("ABS_MT_POSITION_Y")) cy = max(t);
                }
            }
            maxX = bx; maxY = by;
            final String d = dev;
            s.hh.post(new Runnable() { public void run() {
                starting = false;
                if (d == null) { retry(); return; }
                if (st == null) st = Priv.stream("getevent -l " + d, new Priv.Line() { public void on(String ln) { line(ln); } },
                        new Runnable() { public void run() { retry(); } });
            } });
        } }).start();
    }

    void stop() { if (st != null) { st.destroy(); st = null; } }   // a pending retry then finds tkSwipe off and does nothing

    static float max(String t) {
        int i = t.indexOf("max ");
        if (i < 0) return 4095;
        String v = t.substring(i + 4).split("[ ,]")[0];
        try { return Float.parseFloat(v); } catch (NumberFormatException e) { return 4095; }
    }

    /** "EV_ABS ABS_MT_POSITION_Y 00000a3c" and friends */
    void line(String ln) {
        String[] f = ln.trim().split("\\s+");
        if (f.length < 3) return;
        String code = f[1], val = f[2];
        if ("ABS_MT_SLOT".equals(code)) { slot = (int) hex(val); return; }
        if (code.equals("SYN_REPORT")) { if (dirty) frame(); dirty = false; return; }
        if (slot != 0) return;
        if ("ABS_MT_TRACKING_ID".equals(code)) {
            if ("ffffffff".equals(val)) {
                if (fired) s.hh.post(new Runnable() { public void run() { Switcher w = s.switcher; if (w != null) w.release(true); } });   // lifted on the arc
                id0 = -1; candidate = false;
            }
            else { id0 = (int) hex(val); fired = false; candidate = false; stillSince = 0; y0 = -1; }
            dirty = true;
        } else if ("ABS_MT_POSITION_X".equals(code)) { x = hex(val); dirty = true; }
        else if ("ABS_MT_POSITION_Y".equals(code)) { y = hex(val); dirty = true; }
    }

    static long hex(String v) { try { return Long.parseLong(v, 16); } catch (NumberFormatException e) { return 0; } }

    void frame() {
        if (id0 < 0) return;
        if (fired) {                                              // the same finger, now choosing on the arc
            final float fx = x / maxX, fy = y / maxY;
            s.hh.post(new Runnable() { public void run() { Switcher w = s.switcher; if (w != null) w.hoverFrac(fx, fy); } });
            return;
        }
        long now = android.os.SystemClock.uptimeMillis();
        if (y0 < 0) { y0 = y; candidate = y0 > maxY * 0.965f; lastX = x; lastY = y; stillSince = now; return; }
        if (!candidate) return;
        if (Math.abs(x - lastX) > maxX * 0.02f || Math.abs(y - lastY) > maxY * 0.014f) { lastX = x; lastY = y; stillSince = now; return; }
        if (y0 - y > maxY * 0.08f && now - stillSince > 110) {
            fired = true;
            s.hh.post(new Runnable() { public void run() {
                android.view.WindowManager wm = s.wm;
                int rot = wm == null ? 0 : wm.getDefaultDisplay().getRotation();
                if (rot == android.view.Surface.ROTATION_0) s.showSwitcher();
            } });
        }
    }

    @Override public String toString() { return String.format(Locale.US, "EdgeSwipe(%s)", running() ? "on" : "off"); }
}
