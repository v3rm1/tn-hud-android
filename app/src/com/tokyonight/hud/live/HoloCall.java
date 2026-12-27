package com.tokyonight.hud.live;

import android.content.Context;
import android.content.Intent;
import android.graphics.PixelFormat;
import android.os.SystemClock;
import android.telephony.TelephonyManager;
import android.view.Gravity;
import android.view.WindowManager;

/**
 * An incoming call of another phone app as a row of the thread (CallView), full screen over Android's own call screen (pref hcOn, off
 * by default). The pull-down service (an accessibility overlay, above everything) shows it while the phone rings. Answering hands over
 * to Android's call screen; declining ends the call. Needs READ_PHONE_STATE and ANSWER_PHONE_CALLS, asked for in Settings when it's
 * switched on. Who is calling comes from two places, whichever answers first: the phone-state broadcast's number (only with
 * READ_CALL_LOG, which Android may refuse to sideloaded apps) looked up in the contacts, and the dialer's own incoming-call
 * notification, passed on by TN-HUD Link (name and number as the dialer shows them).
 */
final class HoloCall extends CallView {
    static HoloCall shown;

    final ShadeService s; private String who, number, noteName;

    // the dialer notification's caller, kept for a few seconds in case it comes in before the ringing broadcast
    static String pendName, pendNum; static long pendAt;

    HoloCall(ShadeService s, String number) {
        super(s); this.s = s; this.number = number == null ? "" : number;
        if (SystemClock.uptimeMillis() - pendAt < 15000) { noteName = pendName; if (this.number.isEmpty() && pendNum != null) this.number = pendNum; }
        resolve();
    }

    /** name: the contact for the number, else what the dialer's notification calls them, else the number */
    void resolve() {
        String name = lookup(s, number);
        if (name == null && noteName != null && !noteName.equals(number)) name = noteName;
        who = name != null ? name : number.isEmpty() ? "unknown caller" : number;
        changed();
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

    static String lookup(Context c, String number) { return People.nameOf(c, number); }

    /** from the pull-down service's phone-state receiver */
    static void onState(ShadeService s, Intent i) {
        if (!Prefs.of(s).getBoolean("hcOn", false)) return;
        if (DialerAct.isDefault(s)) return;                       // TN-HUD is the phone app: CallAct shows the call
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

    @Override Now read() {
        Now n = new Now(); n.ringing = true; n.who = who; n.when = Day.hm(System.currentTimeMillis()); if (!number.isEmpty() && !number.equals(who)) n.known.add(number);
        String[] cx = Prefs.of(s).getBoolean("clContext", true) ? Caller.context(s, number, who) : new String[3]; n.col = "spam".equals(cx[2]) ? HomeData.RED : HomeData.GREEN;
        for (int i = 0; i < 2; i++) if (cx[i] != null) n.known.add(Calm.say(cx[i])); return n;
    }
    /** without the permission nothing happens here, and Android's call screen is underneath */
    @Override void answer() {
        android.telecom.TelecomManager t = (android.telecom.TelecomManager) s.getSystemService(Context.TELECOM_SERVICE);
        if (s.checkSelfPermission("android.permission.ANSWER_PHONE_CALLS") == 0) t.acceptRingingCall();
        hide();
    }
    @Override void decline() {
        android.telecom.TelecomManager t = (android.telecom.TelecomManager) s.getSystemService(Context.TELECOM_SERVICE);
        if (s.checkSelfPermission("android.permission.ANSWER_PHONE_CALLS") == 0) t.endCall();
        hide();
    }
    @Override void end() { decline(); }
}
