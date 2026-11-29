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

    @Override protected void onDraw(Canvas c) {
        float W = getWidth(), H = getHeight();
        long t = SystemClock.uptimeMillis() - t0;
        p.setShader(null); p.setStyle(Paint.Style.FILL);
        p.setColor(0xF5000000); c.drawRect(0, 0, W, H, p);
        // the scan band, slow, in the caller colour
        float by = (t % 3200) / 3200f * H;
        p.setShader(new LinearGradient(0, by - 120 * dp, 0, by, 0, (0x30 << 24) | (col & 0xFFFFFF), Shader.TileMode.CLAMP));
        c.drawRect(0, by - 120 * dp, W, by, p);
        p.setShader(null);
        float x = 24 * dp;
        text(c, "incoming", x - 6 * dp, 150 * dp, 72, MetroShade.light, 0xFF2A2C38);
        text(c, "HOLO CALL · " + (number.isEmpty() ? "PRIVATE" : number), x, 210 * dp, 12, null, col);
        String[] parts = who.toLowerCase(java.util.Locale.getDefault()).split(" ", 2);
        text(c, parts[0], x, 280 * dp, 56, MetroShade.light, Metro.TEXT);
        if (parts.length > 1) text(c, parts[1], x, 336 * dp, 56, MetroShade.light, Metro.TEXT);
        // a ring pulse beside the name
        float ph = (t % 1200) / 1200f;
        p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(2 * dp); p.setColor(((int) (255 * (1 - ph)) << 24) | (col & 0xFFFFFF));
        c.drawCircle(W - 60 * dp, 250 * dp, 18 * dp + 30 * dp * ph, p);
        p.setStyle(Paint.Style.FILL);
        // answer / decline bars
        float bh = 84 * dp, y1 = H - 2 * bh - 70 * dp;
        p.setColor(0xFF9ECE6A); c.drawRect(x, y1, W - x, y1 + bh, p);
        text(c, "answer", x + 20 * dp, y1 + bh / 2 + 12 * dp, 32, MetroShade.light, 0xFF000000);
        p.setColor(0xFFF7768E); c.drawRect(x, y1 + bh + 12 * dp, W - x, y1 + 2 * bh + 12 * dp, p);
        text(c, "decline", x + 20 * dp, y1 + bh * 1.5f + 24 * dp, 32, MetroShade.light, 0xFF000000);
        postInvalidateDelayed(33);
    }

    void text(Canvas c, String s0, float x, float y, float sp, android.graphics.Typeface tf, int colour) {
        p.setShader(null); p.setStyle(Paint.Style.FILL);
        p.setTypeface(tf != null ? tf : MetroShade.mono(s));
        p.setTextSize(sp * getResources().getDisplayMetrics().scaledDensity);
        p.setColor(colour);
        c.drawText(s0, x, y, p);
    }

    @Override public boolean onTouchEvent(MotionEvent e) {
        if (e.getActionMasked() != MotionEvent.ACTION_UP) return true;
        float H = getHeight(), bh = 84 * dp, y1 = H - 2 * bh - 70 * dp, y = e.getY();
        Object tm = s.getSystemService(Context.TELECOM_SERVICE);
        try {
            if (y >= y1 && y < y1 + bh) { tm.getClass().getMethod("acceptRingingCall").invoke(tm); hide(); }
            else if (y >= y1 + bh + 12 * dp && y < y1 + 2 * bh + 12 * dp) { tm.getClass().getMethod("endCall").invoke(tm); hide(); }
        } catch (Throwable t) { hide(); }                          // no permission: fall back to Android's call screen
        return true;
    }
}
