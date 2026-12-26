package com.tokyonight.hud.live;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.os.Bundle;
import android.os.SystemClock;
import android.telecom.Call;
import android.telecom.CallAudioState;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;

import java.util.Locale;

/**
 * The call screen while TN-HUD is the phone app, in the holo-call look: the caller decoding in with a chromatic split,
 * the state and timer, and Night City controls.
 * Ringing: ACCEPT / REJECT plates on a hold (a second call while one is active: accepting puts the first on hold).
 * Dialling and in a call: MUTE, SPEAKER, KEYPAD, HOLD and ADD chips, a DTMF keypad, and a red END plate (a tap).
 * The proximity sensor turns the screen off at the ear.
 */
public class CallAct extends Activity implements App.FullBleed {
    Face face;
    android.os.PowerManager.WakeLock prox;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED | WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON | WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        if (android.os.Build.VERSION.SDK_INT >= 27) { setShowWhenLocked(true); setTurnScreenOn(true); }
        getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_LAYOUT_STABLE | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION);
        face = new Face(this);
        setContentView(face);
        try { prox = ((android.os.PowerManager) getSystemService(Context.POWER_SERVICE)).newWakeLock(32 /* PROXIMITY_SCREEN_OFF_WAKE_LOCK */, "tnhud:call"); } catch (Throwable ignored) { }
    }

    final Runnable onChange = new Runnable() { public void run() { runOnUiThread(new Runnable() { public void run() { update(); } }); } };

    @Override protected void onResume() { super.onResume(); InCall.ui = onChange; update(); }

    @Override protected void onPause() { if (InCall.ui == onChange) InCall.ui = null; super.onPause(); }

    @Override protected void onDestroy() { proximity(false); super.onDestroy(); }

    void update() {
        Call c = InCall.primary();
        if (c == null) { proximity(false); finish(); return; }
        int st = c.getState();
        CallAudioState a = InCall.instance == null ? null : InCall.instance.getCallAudioState();
        boolean ear = a == null || a.getRoute() == CallAudioState.ROUTE_EARPIECE || a.getRoute() == CallAudioState.ROUTE_WIRED_HEADSET;
        proximity((st == Call.STATE_ACTIVE || st == Call.STATE_DIALING) && ear && a != null && a.getRoute() == CallAudioState.ROUTE_EARPIECE);
        face.invalidate();
    }

    void proximity(boolean on) {
        if (prox == null) return;
        try { if (on && !prox.isHeld()) prox.acquire(); else if (!on && prox.isHeld()) prox.release(); } catch (Throwable ignored) { }
    }

    @Override public void onBackPressed() { moveTaskToBack(true); }  // the call carries on; the notification brings it back

    final class Face extends View {
        final NcPlate np;
        final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        final float dp;
        final long t0 = SystemClock.uptimeMillis();
        final RectF[] plates = {new RectF(), new RectF()};
        final RectF[] chips = new RectF[5];
        final RectF[] keys = new RectF[12];
        final RectF[] later = {new RectF(), new RectF(), new RectF()};   // incoming: decline, "I'll call you back", remind me; from a stranger also: block
        String stranger = ""; boolean mayBlock; long blockAt;      // blockAt: the first of the two taps "block" takes
        static final String KEYS = "123456789*0#";
        boolean keypad; String dtmf = "";
        int holdBar = -1; long holdAt; boolean fired;

        Face(Context c) {
            super(c); np = new NcPlate(c); dp = c.getResources().getDisplayMetrics().density; setBackgroundColor(0xFF000000);
            for (int i = 0; i < chips.length; i++) chips[i] = new RectF();
            for (int i = 0; i < keys.length; i++) keys[i] = new RectF();
        }

        /** the network's caller-ID check (STIR/SHAKEN, Android 11+): " · VERIFIED", " · SPOOF RISK" or nothing */
        String verified(Call c) {
            try {
                if (android.os.Build.VERSION.SDK_INT < 30) return "";
                int v = c.getDetails().getCallerNumberVerificationStatus();
                return v == 1 ? "   \u00b7 VERIFIED" : v == 2 ? "   \u00b7 SPOOF RISK" : "";
            } catch (Throwable t) { return ""; }
        }

        /** a caller who is not in the contacts can be blocked from here; looked up once for a number */
        boolean blockable(String num) {
            if (!num.equals(stranger)) { stranger = num; blockAt = 0; mayBlock = Blocked.can(getContext(), num) && getContext().checkSelfPermission("android.permission.READ_CONTACTS") == 0 && People.nameOf(getContext(), num) == null; }
            return mayBlock;
        }
        boolean sure() { return blockAt > 0 && SystemClock.uptimeMillis() - blockAt < 3000; }

        Call ringing() { for (Call c : InCall.calls) if (c.getState() == Call.STATE_RINGING) return c; return null; }

        @Override protected void onDraw(Canvas c) {
            float W = getWidth(), H = getHeight(), x = 24 * dp;
            long t = SystemClock.uptimeMillis() - t0;
            Call call = InCall.primary();
            if (call == null) return;
            int st = call.getState();
            Call ring = ringing();
            boolean incoming = ring != null;
            int col = incoming ? Metro.ACCENT : st == Call.STATE_HOLDING ? Metro.ORANGE : Metro.GREEN;
            p.setStyle(Paint.Style.FILL);
            Call shown = incoming ? ring : call;
            int legs = shown.getChildren() == null ? 0 : shown.getChildren().size();
            String who = legs > 0 ? "conference \u00b7 " + (legs + 1) + " on the line" : InCall.name(getContext(), shown), num = legs > 0 ? "" : InCall.number(shown);
            np.text(c, incoming ? "incoming" : "link", x - 6 * dp, 150 * dp, 72, MetroShade.light, 0xFF1A1C26);
            String state = incoming ? (InCall.calls.size() > 1 ? "SECOND TRANSMISSION" : "INCOMING TRANSMISSION")
                    : st == Call.STATE_DIALING || st == Call.STATE_CONNECTING ? "ESTABLISHING LINK" : st == Call.STATE_HOLDING ? "LINK ON HOLD"
                    : st == Call.STATE_DISCONNECTING ? "SEVERING" : "LINK ACTIVE";
            np.text(c, state, x, 196 * dp, 12, MetroShade.semi, col);
            if (Sigil.named(who) && !who.equals(num)) Sigil.draw(c, new RectF(getWidth() - x - 64 * dp, 112 * dp, getWidth() - x, 176 * dp), who, Metro.colourFor(who), dp);   // the caller's sigil
            np.text(c, (num.isEmpty() ? "PRIVATE NUMBER" : num) + verified(shown), x, 214 * dp, 11, null, Metro.DIM);
            // the name, word-wrapped to the screen: up to three lines, the size coming down from 56 sp until it fits
            java.util.ArrayList<String> parts = new java.util.ArrayList<String>();
            float nsz = 56;
            Paint mp = new Paint(Paint.ANTI_ALIAS_FLAG); mp.setTypeface(MetroShade.light);
            String plain = who.toLowerCase(Locale.getDefault());
            for (; nsz >= 30; nsz -= 4) {
                mp.setTextSize(nsz * getResources().getDisplayMetrics().scaledDensity);
                parts.clear(); String line = ""; boolean fits = true;
                for (String wd : plain.split("\\s+")) {
                    String tryL = line.isEmpty() ? wd : line + " " + wd;
                    if (mp.measureText(tryL) <= W - 2 * x) line = tryL;
                    else { if (!line.isEmpty()) parts.add(line); line = wd; if (mp.measureText(wd) > W - 2 * x) fits = false; }
                }
                if (!line.isEmpty()) parts.add(line);
                if (fits && parts.size() <= 3) break;
            }
            float off = (float) (2.2 * dp * (0.5 + 0.5 * Math.sin(t / 260.0)));
            for (int i = 0; i < parts.size(); i++) {
                String pt = parts.get(i);
                float y = 276 * dp + i * nsz * dp;
                np.text(c, pt, x - off, y, nsz, MetroShade.light, 0x9900E5FF);
                np.text(c, pt, x + off, y, nsz, MetroShade.light, 0x99FF2A6D);
                np.text(c, pt, x, y, nsz, MetroShade.light, Metro.TEXT);
            }
            float sy = 276 * dp + (parts.size() - 1) * nsz * dp + 28 * dp;
            if (Prefs.of(CallAct.this).getBoolean("clContext", true)) {   // who this is to you: last message, a shared event, when you last spoke
                String[] cx = Caller.context(getContext(), num, who);
                float cy0 = sy + (incoming || st != Call.STATE_ACTIVE ? 0 : 26 * dp);
                Paint fp = new Paint(Paint.ANTI_ALIAS_FLAG); fp.setTypeface(MetroShade.mono(getContext())); fp.setTextSize(11 * getResources().getDisplayMetrics().scaledDensity);
                for (int i = 0; i < 2; i++) {
                    if (cx[i] == null) continue;
                    String s0 = cx[i];
                    while (s0.length() > 4 && fp.measureText(s0) > W - 2 * x) s0 = s0.substring(0, s0.length() - 2) + "\u2026";
                    np.text(c, s0, x, cy0, 11, null, i == 0 && "spam".equals(cx[2]) ? Metro.RED : i == 0 ? Metro.SUB : Metro.DIM);
                    cy0 += 18 * dp;
                }
            }
            if (!incoming && st == Call.STATE_ACTIVE) {
                long ct = 0; try { ct = call.getDetails().getConnectTimeMillis(); } catch (Throwable ignored) { }
                long s = ct > 0 ? (System.currentTimeMillis() - ct) / 1000 : 0;
                int lines = InCall.lines().size();
                Paint tp = new Paint(Paint.ANTI_ALIAS_FLAG);
                tp.setTypeface(MetroShade.mono(getContext()));
                tp.setTextSize(16 * getResources().getDisplayMetrics().scaledDensity);
                tp.setColor(Metro.GREEN);
                tp.setFontFeatureSettings("tnum");
                c.drawText(Calm.say(String.format(Locale.US, "%02d:%02d", s / 60, s % 60) + (lines > 1 ? "   \u00b7 " + (lines - 1) + " ON HOLD" : "")), x, sy, tp);
            }
            float ph = 92 * dp, gap = 14 * dp, bottom = H - 64 * dp;
            if (incoming) {
                plates[1].set(x - 4 * dp, bottom - ph, W - x + 4 * dp, bottom);
                plates[0].set(x - 4 * dp, bottom - 2 * ph - gap, W - x + 4 * dp, bottom - ph - gap);
                float prog = holdBar < 0 ? 0 : Math.min(1, (SystemClock.uptimeMillis() - holdAt) / 450f);
                np.draw(c, plates[0], Metro.GREEN, "ACCEPT", InCall.calls.size() > 1 ? "HOLD · THE OTHER LINK WAITS" : "HOLD · ESTABLISH LINK", holdBar == 0 ? prog : 0, t, 0);
                np.draw(c, plates[1], Metro.RED, "REJECT", "HOLD · SEVER CONNECTION", holdBar == 1 ? prog : 0, t, 1);
                if (prog >= 1 && !fired) { fired = true; act(holdBar, ring); }
                boolean blk = blockable(num); int ln = blk ? 3 : 2; if (!blk) later[2].setEmpty();
                float lw = (W - 2 * x - (ln - 1) * 8 * dp) / ln, ly = plates[0].top - 26 * dp - 48 * dp;
                for (int i = 0; i < ln; i++) { later[i].set(x + i * (lw + 8 * dp), ly, x + i * (lw + 8 * dp) + lw, ly + 48 * dp); if (i == 2) np.chip(c, later[i], Metro.RED, sure() ? "SURE?" : "BLOCK", sure()); else np.chip(c, later[i], Metro.ORANGE, (blk ? "IN " : "LATER \u00b7 ") + (i == 0 ? "30 MIN" : "1 H"), false); }
            } else {
                plates[1].set(x - 4 * dp, bottom - ph, W - x + 4 * dp, bottom);
                np.draw(c, plates[1], Metro.RED, "END", "TAP · SEVER CONNECTION", 0, t, 1);
                CallAudioState a = InCall.instance == null ? null : InCall.instance.getCallAudioState();
                boolean muted = a != null && a.isMuted(), spk = a != null && a.getRoute() == CallAudioState.ROUTE_SPEAKER, bt = a != null && a.getRoute() == CallAudioState.ROUTE_BLUETOOTH;
                boolean two = InCall.other(call) != null, merge = two && InCall.canMerge(call);   // a second line: swap between them, and merge when the network allows
                String[] lab = {"MUTE", bt ? "BT" : "SPEAKER", "KEYPAD", two ? "SWAP" : st == Call.STATE_HOLDING ? "RESUME" : "HOLD", merge ? "MERGE" : "ADD"};
                boolean[] on = {muted, spk || bt, keypad, st == Call.STATE_HOLDING, false};
                int[] kc = {Metro.ORANGE, Metro.ACCENT, Metro.ACCENT, Metro.ORANGE, Metro.PURPLE};
                float cw = (W - 2 * x - 4 * 8 * dp) / 5, cy = bottom - ph - 26 * dp - 48 * dp;
                for (int i = 0; i < 5; i++) { chips[i].set(x + i * (cw + 8 * dp), cy, x + i * (cw + 8 * dp) + cw, cy + 48 * dp); np.chip(c, chips[i], kc[i], lab[i], on[i]); }
                if (keypad) {
                    float kw = (W - 2 * x - 2 * 10 * dp) / 3, kh = 54 * dp, ky = cy - 4 * (kh + 8 * dp) - 8 * dp;
                    np.text(c, dtmf, x, ky - 14 * dp, 28, MetroShade.light, Metro.TEXT);
                    for (int i = 0; i < 12; i++) {
                        float kx = x + (i % 3) * (kw + 10 * dp), kyy = ky + (i / 3) * (kh + 8 * dp);
                        keys[i].set(kx, kyy, kx + kw, kyy + kh);
                        np.chip(c, keys[i], Metro.ACCENT, String.valueOf(KEYS.charAt(i)), false);
                    }
                }
            }
            postInvalidateDelayed(holdBar >= 0 ? 16 : 100);
        }

        boolean downRinging;                                      // this touch began on the ringing screen

        void act(int bar, Call c) {
            MetroFx.pattern(getContext(), bar == 0 ? MetroFx.HACK : MetroFx.BREACH);
            try {
                if (bar == 0) { for (Call o : InCall.calls) if (o != c && o.getState() == Call.STATE_ACTIVE) o.hold(); c.answer(0 /* VideoProfile.STATE_AUDIO_ONLY */); }
                else c.reject(false, null);
            } catch (Throwable ignored) { }
            holdBar = -1;
        }

        @Override public boolean onTouchEvent(MotionEvent e) {
            float x = e.getX(), y = e.getY();
            Call ring = ringing(), call = InCall.primary();
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    downRinging = ring != null;
                    if (ring != null) {
                        holdBar = plates[0].contains(x, y) ? 0 : plates[1].contains(x, y) ? 1 : -1;
                        if (holdBar >= 0) { holdAt = SystemClock.uptimeMillis(); fired = false; performHapticFeedback(1); }
                        return true;
                    }
                    if (keypad) for (int i = 0; i < 12; i++) if (keys[i].contains(x, y) && call != null) { call.playDtmfTone(KEYS.charAt(i)); dtmf += KEYS.charAt(i); performHapticFeedback(1); invalidate(); return true; }
                    return true;
                case MotionEvent.ACTION_MOVE:
                    if (holdBar >= 0 && !plates[holdBar].contains(x, y)) holdBar = -1;
                    return true;
                case MotionEvent.ACTION_UP:
                    if (downRinging && ring == null) { downRinging = false; holdBar = -1; return true; }   // the finger that answered lifts: not a tap on the call's chips (it put calls on hold)
                    if (ring != null) {
                        if (holdBar < 0 && later[2].contains(x, y)) {
                            if (!sure()) { blockAt = SystemClock.uptimeMillis(); performHapticFeedback(1); invalidate(); return true; }
                            MetroFx.pattern(getContext(), MetroFx.BREACH);
                            Blocked.set(getContext(), InCall.number(ring), true); ring.reject(false, null);
                            return true;
                        }
                        for (int i = 0; i < 2; i++) if (holdBar < 0 && later[i].contains(x, y)) {   // decline with "I'll call you back at …" and a reminder
                            MetroFx.pattern(getContext(), MetroFx.BREACH);
                            Caller.later(getContext(), ring, InCall.number(ring), InCall.name(getContext(), ring), i == 0 ? 30 : 60);
                            return true;
                        }
                        if (!fired) holdBar = -1; return true;
                    }
                    if (call == null) return true;
                    if (keypad) for (int i = 0; i < 12; i++) if (keys[i].contains(x, y)) { call.stopDtmfTone(); return true; }
                    if (plates[1].contains(x, y)) { MetroFx.pattern(getContext(), MetroFx.BREACH); call.disconnect(); return true; }
                    InCall ic = InCall.instance;
                    CallAudioState a = ic == null ? null : ic.getCallAudioState();
                    for (int i = 0; i < 5; i++) if (chips[i].contains(x, y)) {
                        performHapticFeedback(1);
                        if (i == 0 && ic != null) ic.setMuted(a == null || !a.isMuted());
                        else if (i == 1 && ic != null) {
                            int r = a == null ? CallAudioState.ROUTE_EARPIECE : a.getRoute(), sup = a == null ? 0 : a.getSupportedRouteMask();
                            int next = r == CallAudioState.ROUTE_SPEAKER ? ((sup & CallAudioState.ROUTE_BLUETOOTH) != 0 ? CallAudioState.ROUTE_BLUETOOTH : CallAudioState.ROUTE_WIRED_OR_EARPIECE)
                                    : r == CallAudioState.ROUTE_BLUETOOTH ? CallAudioState.ROUTE_WIRED_OR_EARPIECE : CallAudioState.ROUTE_SPEAKER;
                            ic.setAudioRoute(next);
                        }
                        else if (i == 2) keypad = !keypad;
                        else if (i == 3) { if (InCall.other(call) != null) InCall.swap(call); else if (call.getState() == Call.STATE_HOLDING) call.unhold(); else call.hold(); }
                        else if (InCall.other(call) != null && InCall.canMerge(call)) { if (InCall.merge(call)) MetroFx.pattern(getContext(), MetroFx.HACK); }
                        else startActivity(new Intent(getContext(), DialerAct.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                        invalidate();
                        return true;
                    }
                    return true;
                default:
                    if (!fired) holdBar = -1;
                    return true;
            }
        }
    }
}
