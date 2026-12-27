package com.tokyonight.hud.live;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.telecom.Call;
import android.telecom.CallAudioState;
import android.view.View;
import android.view.WindowManager;


/**
 * The call screen while TN-HUD is the phone app: the call as a row of the thread (CallView), from Telecom's calls (InCall). Answering a
 * second call puts the first on hold; with two lines "hold" is "swap" and "add someone" is "merge" where the network allows it. A
 * stranger can be blocked while it rings. The proximity sensor turns the screen off at the ear.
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
        face.changed();
    }

    void proximity(boolean on) {
        if (prox == null) return;
        try { if (on && !prox.isHeld()) prox.acquire(); else if (!on && prox.isHeld()) prox.release(); } catch (Throwable ignored) { }
    }

    @Override public void onBackPressed() { moveTaskToBack(true); }  // the call carries on; the notification brings it back

    final class Face extends CallView {
        private boolean keypad, mayBlock; private String typed = "", stranger = "";
        Face(Context c) { super(c); }

        private Call ringing() { for (Call c : InCall.calls) if (c.getState() == Call.STATE_RINGING) return c; return null; }

        /** a caller who is not in the contacts can be blocked from here; looked up once for a number */
        private boolean blockable(String num) {
            if (!num.equals(stranger)) {
                stranger = num;
                mayBlock = Blocked.can(getContext(), num) && getContext().checkSelfPermission("android.permission.READ_CONTACTS") == 0 && People.nameOf(getContext(), num) == null;
            }
            return mayBlock;
        }
        /** the network's check of the number (STIR/SHAKEN, Android 11) */
        private String checked(Call c) {
            int v = android.os.Build.VERSION.SDK_INT < 30 || c.getDetails() == null ? 0 : c.getDetails().getCallerNumberVerificationStatus();
            return v == 1 ? ", verified" : v == 2 ? ", may be faked" : "";
        }

        @Override Now read() {
            final Call ring = ringing(), call = ring != null ? ring : InCall.primary(); if (call == null) return null;
            Now n = new Now(); int st = call.getState(), legs = call.getChildren() == null ? 0 : call.getChildren().size(); final Call two = InCall.other(call);
            final String num = legs > 0 ? "" : InCall.number(call); n.who = legs > 0 ? "conference" : InCall.name(getContext(), call); n.ringing = ring != null; n.talking = st == Call.STATE_ACTIVE;
            long at = call.getDetails() == null ? 0 : call.getDetails().getConnectTimeMillis();
            n.seconds = at > 0 ? (System.currentTimeMillis() - at) / 1000 : 0;
            n.when = n.talking ? length(n.seconds) : Day.hm(System.currentTimeMillis());
            String[] cx = legs > 0 || !Prefs.of(getContext()).getBoolean("clContext", true) ? new String[3] : Caller.context(getContext(), num, n.who);
            n.col = "spam".equals(cx[2]) ? HomeData.RED : st == Call.STATE_HOLDING ? HomeData.ORANGE : blockable(num) ? HomeData.CYAN : HomeData.GREEN;
            if (legs > 0) n.known.add(legs + 1 + " on the line");
            if (st == Call.STATE_DIALING || st == Call.STATE_CONNECTING) n.known.add("calling");
            else if (st == Call.STATE_HOLDING) n.known.add("on hold");
            else if (st == Call.STATE_DISCONNECTING) n.known.add("ending");
            if (n.ringing && !num.isEmpty() && !num.equals(n.who)) n.known.add(num + checked(call)); else if (n.ringing && !checked(call).isEmpty()) n.known.add(checked(call).substring(2));
            for (int i = 0; i < 2; i++) if (cx[i] != null) n.known.add(Calm.say(cx[i]));
            if (two != null) n.known.add(n.ringing ? "answering puts " + InCall.name(getContext(), two) + " on hold" : InCall.name(getContext(), two) + " waits");
            if (n.ringing) {
                for (final int m : new int[]{30, 60}) n.low.add(new Word(m == 30 ? "in 30 min" : "in 1 h", "", HomeData.ORANGE, false, new Runnable() {
                    public void run() {
                        MetroFx.pattern(getContext(), MetroFx.BREACH);
                        Caller.later(getContext(), call, num, InCall.name(getContext(), call), m);
                    }
                }));
                if (blockable(num)) n.low.add(new Word("block", "", HomeData.RED, true, new Runnable() {
                    public void run() {
                        MetroFx.pattern(getContext(), MetroFx.BREACH);
                        Blocked.set(getContext(), num, true);
                        call.reject(false, null);
                    }
                }));
                return n;
            }
            n.keypad = keypad; n.typed = typed; if (!keypad) words(n, call, two, st); return n;
        }

        private void words(Now n, final Call call, final Call two, int st) {
            final InCall ic = InCall.instance;
            final CallAudioState a = ic == null ? null : ic.getCallAudioState();
            final boolean muted = a != null && a.isMuted(), held = st == Call.STATE_HOLDING;
            final int route = a == null ? CallAudioState.ROUTE_EARPIECE : a.getRoute(), may = a == null ? 0 : a.getSupportedRouteMask();
            n.words.add(new Word("mute", muted ? "on" : "", muted ? HomeData.ORANGE : Metro.TEXT, false, new Runnable() { public void run() { if (ic != null) ic.setMuted(!muted); } }));
            final boolean loud = route == CallAudioState.ROUTE_SPEAKER, bt = route == CallAudioState.ROUTE_BLUETOOTH;
            n.words.add(new Word("speaker", loud ? "on" : bt ? "bluetooth" : "", loud || bt ? HomeData.GREEN : Metro.TEXT, false, new Runnable() { public void run() {
                if (ic != null) ic.setAudioRoute(loud ? (may & CallAudioState.ROUTE_BLUETOOTH) != 0 ? CallAudioState.ROUTE_BLUETOOTH : CallAudioState.ROUTE_WIRED_OR_EARPIECE : bt ? CallAudioState.ROUTE_WIRED_OR_EARPIECE : CallAudioState.ROUTE_SPEAKER);
            } }));
            n.words.add(new Word("keypad", "", Metro.TEXT, false, new Runnable() { public void run() { keypad = true; } }));
            n.words.add(new Word(two != null ? "swap" : "hold", two == null && held ? "on" : "", two == null && held ? HomeData.ORANGE : Metro.TEXT, false, new Runnable() {
                public void run() { if (two != null) InCall.swap(call); else if (held) call.unhold(); else call.hold(); }
            }));
            final boolean merge = two != null && InCall.canMerge(call);
            n.words.add(new Word(merge ? "merge" : "add someone", "", Metro.TEXT, false, new Runnable() {
                public void run() {
                    if (!merge) startActivity(new Intent(getContext(), DialerAct.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                    else if (InCall.merge(call)) MetroFx.pattern(getContext(), MetroFx.HACK);
                }
            }));
        }

        @Override void answer() {
            Call r = ringing();
            if (r == null) return;
            for (Call o : InCall.calls) if (o != r && o.getState() == Call.STATE_ACTIVE) o.hold();
            r.answer(android.telecom.VideoProfile.STATE_AUDIO_ONLY);
        }
        @Override void decline() { Call r = ringing(); if (r != null) r.reject(false, null); }
        @Override void end() { Call c = InCall.primary(); if (c == null) return; MetroFx.pattern(getContext(), MetroFx.BREACH); c.disconnect(); }
        @Override void tone(char d, boolean on) { Call c = InCall.primary(); if (c == null) return; if (on) { c.playDtmfTone(d); typed += d; } else c.stopDtmfTone(); }
        @Override void back() { keypad = false; }
    }
}
