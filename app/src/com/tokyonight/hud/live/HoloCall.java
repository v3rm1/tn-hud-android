package com.tokyonight.hud.live;

import android.content.Context;
import android.content.Intent;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Shader;
import android.os.SystemClock;
import android.telephony.TelephonyManager;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;

/**
 * Holo call: an incoming call drawn full screen in the Metro look over Android's own call screen (pref hcOn, off by default).
 * The pull-down service (an accessibility overlay, above everything) shows it while the phone rings: the caller's name or
 * number big and light, a slow scan band in the caller colour, and two wide answer / decline bars. Answering hands over
 * to Android's call screen; declining ends the call. Needs READ_PHONE_STATE and ANSWER_PHONE_CALLS, asked for in Settings
 * when it's switched on. Who is calling comes from two places, whichever answers first: the phone-state broadcast's number
 * (only with READ_CALL_LOG, which Android may refuse to sideloaded apps) looked up in the contacts, and the dialer's own
 * incoming-call notification, passed on by TN-HUD Link (name and number as the dialer shows them).
 */
final class HoloCall extends View {
    static HoloCall shown;

    final ShadeService s;
    String who, number;
    int col;
    String noteName;

    // the dialer notification's caller, kept for a few seconds in case it comes in before the ringing broadcast
    static String pendName, pendNum; static long pendAt;
    final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    final float dp;
    final long t0 = SystemClock.uptimeMillis();

    HoloCall(ShadeService s, String number) {
        super(s);
        this.s = s; this.number = number == null ? "" : number;
        dp = s.getResources().getDisplayMetrics().density;
        MetroShade.fonts(s);
        if (SystemClock.uptimeMillis() - pendAt < 15000) { noteName = pendName; if (this.number.isEmpty() && pendNum != null) this.number = pendNum; }
        resolve();
    }

    /** name: the contact for the number, else what the dialer's notification calls them, else the number */
    void resolve() {
        String name = lookup(s, number);
        if (name == null && noteName != null && !noteName.equals(number)) name = noteName;
        who = name != null ? name : number.isEmpty() ? "unknown caller" : number;
        int[] cols = Metro.ACCENTS;
        col = cols[Math.abs(who.hashCode()) % cols.length];
        invalidate();
    }

    /** from TN-HUD Link: the incoming-call notification's caller */
    static void fromNote(Context c, String name, String num) {
        pendName = name; pendNum = num; pendAt = SystemClock.uptimeMillis();
        HoloCall v = shown;
        if (v == null) return;
        if (name != null) v.noteName = name;
        if (v.number.isEmpty() && num != null) v.number = num;
        v.resolve();
    }

    static String lookup(Context c, String number) {
        if (number == null || number.isEmpty() || c.checkSelfPermission("android.permission.READ_CONTACTS") != 0) return null;
        try {
            android.database.Cursor q = c.getContentResolver().query(android.net.Uri.withAppendedPath(android.provider.ContactsContract.PhoneLookup.CONTENT_FILTER_URI,
                    android.net.Uri.encode(number)), new String[]{android.provider.ContactsContract.PhoneLookup.DISPLAY_NAME}, null, null, null);
            if (q == null) return null;
            try { return q.moveToFirst() ? q.getString(0) : null; } finally { q.close(); }
        } catch (Throwable e) { return null; }
    }

    /** from the pull-down service's phone-state receiver */
    static void onState(ShadeService s, Intent i) {
        if (!s.getSharedPreferences("hud", Context.MODE_PRIVATE).getBoolean("hcOn", false)) return;
        String st = i.getStringExtra(TelephonyManager.EXTRA_STATE);
        if (TelephonyManager.EXTRA_STATE_RINGING.equals(st)) {
            String num = i.getStringExtra(TelephonyManager.EXTRA_INCOMING_NUMBER);
            if (shown != null && (num == null || num.equals(shown.number))) return;   // the second broadcast carries the number
            if (shown != null && shown.number.isEmpty()) { shown.number = num; shown.resolve(); return; }
            hide();
            show(s, num);
        } else { hide(); pendAt = 0; }
    }

    static void show(ShadeService s, String num) {
        HoloCall v = new HoloCall(s, num);
        WindowManager.LayoutParams lp = new WindowManager.LayoutParams(WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT,
                ShadeService.TYPE_OVERLAY, WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS
                | WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED | WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON, PixelFormat.TRANSLUCENT);
        lp.gravity = Gravity.TOP | Gravity.START;
        ShadeService.coverBars(lp);
        try { s.wm.addView(v, lp); shown = v; MetroFx.pattern(s, MetroFx.CALL); } catch (Throwable ignored) { }
    }

    static void hide() {
        HoloCall v = shown; shown = null;
        if (v != null) try { v.s.wm.removeView(v); } catch (Throwable ignored) { }
    }

    // ---- layout: header, caller (chromatic split, decoded in), signal; two Night City action plates at the bottom.
    //      Plates act on a hold (an upload bar fills in 450 ms), so a pocket brush can't answer or end a call.
    static final long HOLD_MS = 450;
    static final int GREEN = 0xFF9ECE6A, RED = 0xFFF7768E;
    int holdBar = -1; long holdAt; boolean fired;
    final android.graphics.Path path = new android.graphics.Path();
    final android.graphics.RectF[] plates = {new android.graphics.RectF(), new android.graphics.RectF()};

    void layoutPlates(float W, float H) {
        float x = 20 * dp, ph = 92 * dp, gap = 14 * dp, bottom = H - 64 * dp;
        plates[1].set(x, bottom - ph, W - x, bottom);
        plates[0].set(x, bottom - 2 * ph - gap, W - x, bottom - ph - gap);
    }

    @Override protected void onDraw(Canvas c) {
        float W = getWidth(), H = getHeight();
        long t = SystemClock.uptimeMillis() - t0;
        p.setShader(null); p.setStyle(Paint.Style.FILL);
        p.setColor(0xF5000000); c.drawRect(0, 0, W, H, p);
        float by = (t % 3200) / 3200f * H;                        // the scan band, slow, in the caller colour
        p.setShader(new LinearGradient(0, by - 120 * dp, 0, by, 0, (0x30 << 24) | (col & 0xFFFFFF), Shader.TileMode.CLAMP));
        c.drawRect(0, by - 120 * dp, W, by, p);
        p.setShader(null);
        p.setColor(0x10000000);                                   // scanlines
        for (float y = 0; y < H; y += 3 * dp) c.drawRect(0, y, W, y + Math.max(1, dp * 0.6f), p);
        float x = 24 * dp;
        text(c, "incoming", x - 6 * dp, 150 * dp, 72, MetroShade.light, 0xFF2A2C38);
        text(c, "INCOMING TRANSMISSION", x, 196 * dp, 12, MetroShade.semi, col);
        text(c, (number.isEmpty() ? "PRIVATE NUMBER" : number) + "   ID " + String.format(java.util.Locale.US, "%04X", who.hashCode() & 0xFFFF), x, 214 * dp, 11, null, Metro.DIM);
        String[] parts = decode(who.toLowerCase(java.util.Locale.getDefault()), t).split(" ", 2);
        float off = (float) (2.2 * dp * (0.5 + 0.5 * Math.sin(t / 260.0)));   // chromatic split, breathing
        for (int i = 0; i < parts.length; i++) {
            float y = (276 + i * 56) * dp;
            text(c, parts[i], x - off, y, 56, MetroShade.light, 0x9900E5FF);
            text(c, parts[i], x + off, y, 56, MetroShade.light, 0x99FF2A6D);
            text(c, parts[i], x, y, 56, MetroShade.light, Metro.TEXT);
        }
        float sy = (parts.length > 1 ? 360 : 304) * dp;           // signal: five bars filling in turn, and a ring pulse
        for (int i = 0; i < 5; i++) {
            boolean on = i <= (t / 220) % 6;
            p.setColor(on ? col : 0xFF2A2C38);
            c.drawRect(x + i * 9 * dp, sy - (6 + i * 4) * dp, x + i * 9 * dp + 6 * dp, sy, p);
        }
        text(c, "SIGNAL \u00b7 ENCRYPTED", x + 54 * dp, sy, 11, null, Metro.DIM);
        float ph = (t % 1200) / 1200f;
        p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(2 * dp); p.setColor(((int) (255 * (1 - ph)) << 24) | (col & 0xFFFFFF));
        c.drawCircle(W - 60 * dp, 250 * dp, 18 * dp + 30 * dp * ph, p);
        p.setStyle(Paint.Style.FILL);
        layoutPlates(W, H);
        float prog = holdBar < 0 ? 0 : Math.min(1, (SystemClock.uptimeMillis() - holdAt) / (float) HOLD_MS);
        plate(c, plates[0], GREEN, "ACCEPT", "ESTABLISH LINK", holdBar == 0 ? prog : 0, t, true);
        plate(c, plates[1], RED, "REJECT", "SEVER CONNECTION", holdBar == 1 ? prog : 0, t, false);
        text(c, "HOLD A PLATE TO EXECUTE", x, H - 36 * dp, 10, null, Metro.DIM);
        if (prog >= 1 && !fired) { fired = true; act(holdBar); }
        postInvalidateDelayed(holdBar >= 0 ? 16 : 33);
    }

    /** a chamfered plate: outline and glow in its colour, edge strip, title, mono sub line, chevrons, and the upload bar */
    void plate(Canvas c, android.graphics.RectF r, int k, String title, String sub, float prog, long t, boolean chev) {
        float cut = 18 * dp, nt = 7 * dp, nl = 64 * dp;
        path.reset();
        path.moveTo(r.left, r.top); path.lineTo(r.right - cut, r.top); path.lineTo(r.right, r.top + cut); path.lineTo(r.right, r.bottom);
        path.lineTo(r.left + nl + nt, r.bottom); path.lineTo(r.left + nl, r.bottom - nt); path.lineTo(r.left, r.bottom - nt); path.close();
        p.setShader(null); p.setStyle(Paint.Style.FILL); p.setColor((0x1C << 24) | (k & 0xFFFFFF)); c.drawPath(path, p);
        if (prog > 0) {                                           // upload: the plate fills from the left in its colour
            int sv = c.save(); c.clipPath(path);
            p.setColor((0xCC << 24) | (k & 0xFFFFFF)); c.drawRect(r.left, r.top, r.left + r.width() * prog, r.bottom, p);
            c.restoreToCount(sv);
        }
        p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(1.5f * dp); p.setColor(k); p.setShadowLayer(10 * dp, 0, 0, (0x99 << 24) | (k & 0xFFFFFF));
        c.drawPath(path, p); p.clearShadowLayer();
        p.setStyle(Paint.Style.FILL);
        c.drawRect(r.left, r.top + 14 * dp, r.left + 4 * dp, r.top + r.height() * 0.55f, p);   // edge strip
        int fg = prog > 0.5f ? 0xFF000000 : k;
        text(c, title, r.left + 22 * dp, r.top + 44 * dp, 30, MetroShade.semi, fg);
        text(c, (prog > 0 ? "UPLOADING " + Math.round(prog * 100) + "%" : "HOLD \u00b7 " + sub), r.left + 22 * dp, r.top + 66 * dp, 11, null, prog > 0.5f ? 0xFF000000 : Metro.DIM);
        if (chev) {                                               // chevrons running towards the edge
            for (int i = 0; i < 3; i++) {
                float a = ((t / 140 + i) % 3) / 3f;
                p.setColor(((int) (255 * (0.25f + 0.75f * a)) << 24) | (fg & 0xFFFFFF));
                text(c, "\u203a", r.right - (70 - i * 16) * dp, r.top + 52 * dp, 34, MetroShade.light, p.getColor());
            }
        } else text(c, "\u00d7", r.right - 44 * dp, r.top + 54 * dp, 34, MetroShade.light, fg);
        text(c, String.format(java.util.Locale.US, "0x%02X", title.hashCode() & 0xFF), r.right - 26 * dp, r.bottom - 10 * dp, 9, null, prog > 0.5f ? 0xFF000000 : Metro.LINE);
    }

    /** the name decodes in from glyphs over the first 0.7 s */
    static String decode(String s, long t) {
        if (t >= 700) return s;
        int shown = (int) (s.length() * t / 700f);
        StringBuilder b = new StringBuilder();
        String g = "01<>/[]#$%&*+=?";
        for (int i = 0; i < s.length(); i++) b.append(i < shown || s.charAt(i) == ' ' ? s.charAt(i) : g.charAt((int) ((t / 45 + i * 7) % g.length())));
        return b.toString();
    }

    void act(int bar) {
        MetroFx.pattern(s, bar == 0 ? MetroFx.HACK : MetroFx.BREACH);
        Object tm = s.getSystemService(Context.TELECOM_SERVICE);
        try { tm.getClass().getMethod(bar == 0 ? "acceptRingingCall" : "endCall").invoke(tm); } catch (Throwable ignored) { }   // no permission: Android's call screen is underneath
        hide();
    }

    void text(Canvas c, String s0, float x, float y, float sp, android.graphics.Typeface tf, int colour) {
        p.setShader(null); p.setStyle(Paint.Style.FILL);
        p.setTypeface(tf != null ? tf : MetroShade.mono(s));
        p.setTextSize(sp * getResources().getDisplayMetrics().scaledDensity);
        p.setColor(colour);
        c.drawText(s0, x, y, p);
    }

    @Override public boolean onTouchEvent(MotionEvent e) {
        float x = e.getX(), y = e.getY();
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                holdBar = plates[0].contains(x, y) ? 0 : plates[1].contains(x, y) ? 1 : -1;
                if (holdBar >= 0) { holdAt = SystemClock.uptimeMillis(); fired = false; performHapticFeedback(1); invalidate(); }
                return true;
            case MotionEvent.ACTION_MOVE:
                if (holdBar >= 0 && !plates[holdBar].contains(x, y)) { holdBar = -1; invalidate(); }   // slid off: cancelled
                return true;
            case MotionEvent.ACTION_UP: case MotionEvent.ACTION_CANCEL:
                if (!fired) holdBar = -1;                            // let go early: nothing happens
                invalidate();
                return true;
        }
        return true;
    }
}
