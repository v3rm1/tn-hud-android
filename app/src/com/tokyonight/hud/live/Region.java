package com.tokyonight.hud.live;

import android.accessibilityservice.AccessibilityService;
import android.content.ClipData;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Point;
import android.graphics.Rect;
import android.graphics.RectF;
import android.text.TextPaint;
import android.view.HapticFeedbackConstants;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.WindowManager;
import android.view.accessibility.AccessibilityNodeInfo;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.util.ArrayList;

/**
 * A piece of the screen, picked with a finger: the screen stands still, a box is drawn on it, and its text can be copied, translated or
 * asked about, its picture copied, shared or (held) dragged into the app below. A touch in place of a box takes the colour there. The text
 * is what the app says stands there (the accessibility tree), not read off the picture; where an app says nothing, Termux can read the
 * picture. Password managers and banks are left alone, as everywhere. box(), words() and hex() are pure (RegionTest).
 */
final class Region {
    private Region() { }

    private static View up;

    /** a text on the screen and where it stands */
    static final class Bit { final String text; final int l, t, r, b; Bit(String text, int l, int t, int r, int b) { this.text = text; this.l = l; this.t = t; this.r = r; this.b = b; } }

    /** the box two points span, inside the screen: {left, top, right, bottom} */
    static int[] box(float x0, float y0, float x1, float y1, int w, int h) {
        return new int[]{Math.max(0, Math.round(Math.min(x0, x1))), Math.max(0, Math.round(Math.min(y0, y1))), Math.min(w, Math.round(Math.max(x0, x1))), Math.min(h, Math.round(Math.max(y0, y1)))};
    }

    /** what stands in the box: the texts with their middle in it, or that hold half the box or more; line by line from the top */
    static String words(ArrayList<Bit> all, int[] q) {
        ArrayList<Bit> in = new ArrayList<Bit>(); long area = Math.max(1, (long) (q[2] - q[0]) * (q[3] - q[1]));
        for (Bit x : all) {
            int cx = (x.l + x.r) / 2, cy = (x.t + x.b) / 2; long iw = Math.min(x.r, q[2]) - Math.max(x.l, q[0]), ih = Math.min(x.b, q[3]) - Math.max(x.t, q[1]);
            if (iw > 0 && ih > 0 && (cx >= q[0] && cx < q[2] && cy >= q[1] && cy < q[3] || iw * ih * 2 >= area)) in.add(x);
        }
        java.util.Collections.sort(in, new java.util.Comparator<Bit>() { public int compare(Bit a, Bit b) { return a.t != b.t ? a.t - b.t : a.l - b.l; } });
        StringBuilder s = new StringBuilder(); String last = null;
        for (Bit x : in) { if (x.text.equals(last)) continue; if (s.length() > 0) s.append('\n'); s.append(last = x.text); }
        return s.toString();
    }

    static String hex(int c) { return String.format(java.util.Locale.ROOT, "#%06x", c & 0xFFFFFF); }

    /** from anywhere; what is over the screen now gets a moment to go first */
    static String start() {
        final ShadeService s = ShadeService.instance;
        if (s == null) return "This needs the TN-HUD pull-down service (Settings, Permissions)";
        if (android.os.Build.VERSION.SDK_INT < 30) return "This needs Android 11";
        Ask.Main.H.postDelayed(new Runnable() { public void run() { shoot(s); } }, 600);
        return "";
    }

    private static void shoot(final ShadeService s) {
        if (up != null) return;
        final ArrayList<Bit> bits = new ArrayList<Bit>(); AccessibilityNodeInfo root = s.getRootInActiveWindow();
        if (root != null) {
            if (root.getPackageName() != null && ShadeService.sensitivePkg(root.getPackageName().toString())) { Metro.toast(s, "This app's screen isn't read"); return; }
            read(root, bits, 0);
        }
        s.takeScreenshot(android.view.Display.DEFAULT_DISPLAY, s.getMainExecutor(), new AccessibilityService.TakeScreenshotCallback() {
            @Override public void onSuccess(AccessibilityService.ScreenshotResult r) {
                Bitmap hard = Bitmap.wrapHardwareBuffer(r.getHardwareBuffer(), r.getColorSpace()), b = hard == null ? null : hard.copy(Bitmap.Config.ARGB_8888, false); r.getHardwareBuffer().close();
                if (b == null) { Metro.toast(s, "The screen could not be read"); return; }
                show(s, b, bits);
            }
            @Override public void onFailure(int code) {
                Incidents.log(s, "REGION", "no screenshot, code " + code);
                Metro.toast(s, code == 3 ? "Too soon after the last one: try again" : "Android refused a picture of this screen");
            }
        });
    }

    private static void read(AccessibilityNodeInfo n, ArrayList<Bit> out, int depth) {
        if (n == null || depth > 40 || out.size() > 600 || n.isPassword() || !n.isVisibleToUser()) return;
        CharSequence t = n.getText(); if (t == null || t.length() == 0) t = n.getChildCount() == 0 ? n.getContentDescription() : null;
        if (t != null && t.toString().trim().length() > 0) { Rect r = new Rect(); n.getBoundsInScreen(r); if (!r.isEmpty()) out.add(new Bit(t.toString().trim(), r.left, r.top, r.right, r.bottom)); }
        for (int i = 0; i < n.getChildCount(); i++) read(n.getChild(i), out, depth + 1);
    }

    private static void show(ShadeService s, Bitmap b, ArrayList<Bit> bits) {
        final Over v = new Over(s, b, bits);
        WindowManager.LayoutParams lp = new WindowManager.LayoutParams(WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT, ShadeService.TYPE_OVERLAY, WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS, PixelFormat.OPAQUE);
        ShadeService.coverBars(lp);
        try { s.wm.addView(v, lp); up = v; } catch (RuntimeException e) { Incidents.fail(s, "picking a region", e); return; }
        v.requestFocus(); App.backOn(v, new Runnable() { public void run() { v.shut(); } });
    }

    static final class Over extends View {
        private final Context c;
        private Bitmap shot;
        private final ArrayList<Bit> bits;
        private final float dp, sd;
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final TextPaint tp = new TextPaint(Paint.ANTI_ALIAS_FLAG);
        private int[] q;
        private String text = "";
        private int colour;
        private boolean point, drawing, taken, held;
        private float x0, y0;
        private final ArrayList<Object[]> does = new ArrayList<Object[]>(), hits = new ArrayList<Object[]>();
        private final Runnable hold = new Runnable() { public void run() { held = true; drag(); } }, over = new Runnable() { public void run() { shut(); } };

        Over(Context c, Bitmap shot, ArrayList<Bit> bits) {
            super(c); this.c = c; this.shot = shot; this.bits = bits; dp = c.getResources().getDisplayMetrics().density; sd = c.getResources().getDisplayMetrics().scaledDensity; MetroShade.fonts(c);
            setFocusableInTouchMode(true); setContentDescription("The screen, standing still. Draw a box to take a piece of it, or touch for a colour.");
        }
        void shut() {
            removeCallbacks(hold);
            removeCallbacks(over);
            if (up != this) return;
            up = null;
            try {
                ((WindowManager) c.getSystemService(Context.WINDOW_SERVICE)).removeView(this);
            } catch (IllegalArgumentException e) {
                Incidents.fail(c, "picking a region", e);
            }
            shot = null;
        }
        @Override public boolean dispatchKeyEvent(KeyEvent e) {
            if (e.getKeyCode() != KeyEvent.KEYCODE_BACK) return super.dispatchKeyEvent(e);
            if (e.getAction() == KeyEvent.ACTION_UP) shut();
            return true;
        }

        // ---- what can be done with it
        private void add(String word, Runnable r) { does.add(new Object[]{word, r}); }
        private Runnable then(final Runnable r) { return new Runnable() { public void run() { shut(); r.run(); } }; }
        private Runnable go(final Intent i) { return then(new Runnable() { public void run() { Options.go(c, i); } }); }

        private void picked() {
            does.clear(); text = words(bits, q); final String s = text;
            if (!s.isEmpty()) {
                add("copy text", then(Options.copy(c, s)));
                if (Ask.on(c)) { add("translate", go(AskAct.open(c, "ask", "Translate this into English, only the translation: " + s))); add("ask", go(AskAct.open(c, "explain", s))); }
            } else if (Termux.installed(c) && Termux.allowed(c)) add("read it", new Runnable() { public void run() { File f = file(); shut(); if (f != null) Options.go(c, AskAct.open(c, "ocr", "").putExtra("file", f.getPath())); } });
            add("copy picture", new Runnable() {
                public void run() {
                    ClipData d = clip();
                    shut();
                    if (d == null) return;
                    ((android.content.ClipboardManager) c.getSystemService(Context.CLIPBOARD_SERVICE)).setPrimaryClip(d);
                    Metro.toast(c, "Copied");
                }
            });
            add("share", new Runnable() { public void run() {
                ClipData d = clip();
                shut();
                if (d == null) return;
                Intent i = new Intent(Intent.ACTION_SEND).setType("image/png").putExtra(Intent.EXTRA_STREAM, d.getItemAt(0).getUri()).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                i.setClipData(d);
                Options.go(c, Intent.createChooser(i, "Share the piece").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION));
            } });
            add("close", over); setContentDescription(s.isEmpty() ? "A piece of the screen. Hold it to drag it out." : s); invalidate();
        }
        private void touched(float x, float y) {
            does.clear();
            point = true;
            colour = shot.getPixel(Math.max(0, Math.min(shot.getWidth() - 1, Math.round(x * shot.getWidth() / getWidth()))), Math.max(0, Math.min(shot.getHeight() - 1, Math.round(y * shot.getHeight() / getHeight()))));
            text = hex(colour); q = null; add("copy", then(Options.copy(c, text))); add("close", over); setContentDescription("The colour " + text); invalidate();
        }

        private Bitmap piece() {
            float kx = shot.getWidth() / (float) getWidth(), ky = shot.getHeight() / (float) getHeight();
            int l = Math.round(q[0] * kx), t = Math.round(q[1] * ky);
            return Bitmap.createBitmap(shot, l, t, Math.max(1, Math.min(shot.getWidth() - l, Math.round((q[2] - q[0]) * kx))), Math.max(1, Math.min(shot.getHeight() - t, Math.round((q[3] - q[1]) * ky))));
        }
        private File file() {
            File d = new File(c.getCacheDir(), Gpx.DIR), f = new File(d, "screen-" + System.currentTimeMillis() + ".png"); d.mkdirs();
            File[] old = d.listFiles();
            if (old != null) for (File o : old) if (o.getName().startsWith("screen-") && System.currentTimeMillis() - o.lastModified() > 3600000L && !o.delete()) Incidents.log(c, "REGION", "an old piece stays: " + o.getName());
            try (FileOutputStream o = new FileOutputStream(f)) { piece().compress(Bitmap.CompressFormat.PNG, 100, o); return f; }
            catch (IOException e) { Incidents.fail(c, "a piece of the screen", e); Metro.toast(c, "The picture could not be kept"); return null; }
        }
        private ClipData clip() { File f = file(); return f == null ? null : ClipData.newUri(c.getContentResolver(), "A piece of the screen", Gpx.uri(f)); }

        /** the finger that holds it goes on into the app below, with the picture */
        private void drag() {
            ClipData d = clip();
            if (d == null) return;
            final Bitmap b = piece();
            final float k = Math.min(1, 160 * dp / Math.max(b.getWidth(), b.getHeight()));
            final int w = Math.max(1, Math.round(b.getWidth() * k)), h = Math.max(1, Math.round(b.getHeight() * k));
            DragShadowBuilder sh = new DragShadowBuilder(this) {
                @Override public void onProvideShadowMetrics(Point size, Point touch) { size.set(w, h); touch.set(w / 2, h); }
                @Override public void onDrawShadow(Canvas v) { v.drawBitmap(b, null, new Rect(0, 0, w, h), p); }
            };
            performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
            try { taken = startDragAndDrop(d, sh, null, DRAG_FLAG_GLOBAL | DRAG_FLAG_GLOBAL_URI_READ); } catch (RuntimeException e) { Incidents.fail(c, "drag out", e); }
            if (taken) { setVisibility(GONE); postDelayed(over, 30000); }
        }
        @Override public boolean onDragEvent(android.view.DragEvent e) {
            if (e.getAction() == android.view.DragEvent.ACTION_DRAG_ENDED && taken) post(over);
            return e.getAction() == android.view.DragEvent.ACTION_DRAG_STARTED && taken;
        }

        @Override public boolean onTouchEvent(MotionEvent e) {
            float x = e.getX(), y = e.getY(); if (shot == null || taken) return true;
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN: x0 = x;
                y0 = y;
                drawing = held = false;
                if (q != null && x >= q[0] && x < q[2] && y >= q[1] && y < q[3]) postDelayed(hold, ViewConfiguration.getLongPressTimeout());
                return true;
                case MotionEvent.ACTION_MOVE:
                    if (held) return true;
                    if (!drawing && Math.hypot(x - x0, y - y0) > ViewConfiguration.get(c).getScaledTouchSlop()) {
                        drawing = true;
                        removeCallbacks(hold);
                        point = false;
                        does.clear();
                    }
                    if (drawing) { q = box(x0, y0, x, y, getWidth(), getHeight()); invalidate(); } return true;
                case MotionEvent.ACTION_UP:
                    removeCallbacks(hold); if (held) return true;
                    if (drawing) {
                        drawing = false;
                        if (q[2] - q[0] < 8 * dp || q[3] - q[1] < 8 * dp) {
                            q = null;
                            invalidate();
                        } else {
                            performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                            picked();
                        }
                        return true;
                    }
                    for (Object[] h : hits) if (((RectF) h[0]).contains(x, y)) { ((Runnable) h[1]).run(); return true; }
                    if (q == null) touched(x, y); return true;
                default: removeCallbacks(hold); drawing = false; return true;
            }
        }

        @Override protected void onDraw(Canvas v) {
            if (shot == null) return; int W = getWidth(), H = getHeight(); RectF all = new RectF(0, 0, W, H); v.drawBitmap(shot, null, all, null); p.setStyle(Paint.Style.FILL); p.setColor(0x99000000);
            if (q == null) { if (!point) v.drawRect(all, p); }
            else {
                v.drawRect(0, 0, W, q[1], p); v.drawRect(0, q[3], W, H, p); v.drawRect(0, q[1], q[0], q[3], p); v.drawRect(q[2], q[1], W, q[3], p);
                p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(1.5f * dp); p.setColor(Metro.ACCENT); v.drawRect(q[0], q[1], q[2], q[3], p);
            }
            if (!drawing) foot(v, W, H);
        }
        /** what it is and what can be done, on black at the foot, or on top when the box is down there */
        private void foot(Canvas v, int W, int H) {
            hits.clear(); float X = 24 * dp, room = W - 2 * X, step = 48 * Math.max(dp, sd), says = 28 * sd; tp.setTypeface(MetroShade.regular); tp.setTextSize(17 * sd); int n = 1; float x = X;
            for (Object[] d : does) { float w = tp.measureText((String) d[0]); if (x > X && x + w > X + room) { n++; x = X; } x += w + 28 * dp; }
            float h = 20 * dp + says + (does.isEmpty() ? 0 : n * step) + 36 * dp; boolean top = q != null && q[3] > H - h && q[1] > h; float y = top ? 0 : H - h;
            p.setStyle(Paint.Style.FILL); p.setColor(0xFF000000); v.drawRect(0, y, W, y + h, p); y += (top ? 36 : 20) * dp;
            String s = does.isEmpty() ? "draw a box, or touch for a colour" : point ? text : text.isEmpty() ? "no text; hold the box to drag it out" : text.replace('\n', ' ');
            tp.setTextSize(15 * sd);
            tp.setColor(point ? MetroIcons.bright(colour | 0xFF000000) : Metro.SUB);
            v.drawText(String.valueOf(android.text.TextUtils.ellipsize(s, tp, room, android.text.TextUtils.TruncateAt.END)), X, Metro.mid(tp, y + says / 2), tp);
            y += says;
            tp.setTextSize(17 * sd); x = X; boolean first = true;
            for (Object[] d : does) {
                float w = tp.measureText((String) d[0]); if (x > X && x + w > X + room) { x = X; y += step; }
                tp.setColor(first ? Metro.ACCENT : Metro.TEXT);
                first = false;
                v.drawText((String) d[0], x, Metro.mid(tp, y + step / 2), tp);
                hits.add(new Object[]{new RectF(x - 14 * dp, y, x + w + 14 * dp, y + step), d[1]});
                x += w + 28 * dp;
            }
        }
    }
}
