package com.tokyonight.hud.live;

import android.app.Notification;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.telecom.Call;
import android.telecom.CallAudioState;
import android.telecom.InCallService;

import java.util.ArrayList;

/**
 * TN-HUD as the phone app's in-call service (active while TN-HUD is the default phone app): keeps the list of calls,
 * opens the call screen (CallAct) for every new call, and keeps an ongoing notification so you can get back to a call.
 * Telecom rings and vibrates for incoming calls itself (no IN_CALL_SERVICE_RINGING), so a crash here never silences a call.
 */
public class InCall extends InCallService {
    static InCall instance;
    static final ArrayList<Call> calls = new ArrayList<Call>();
    static Runnable ui;                                          // the call screen, told about every change
    static final String CH = "tnCalls";
    static final int NOTE = 7201;

    static void changed() { Runnable r = ui; if (r != null) r.run(); }

    final Call.Callback cb = new Call.Callback() {
        @Override public void onStateChanged(Call c, int state) { changed(); note(); }
        @Override public void onDetailsChanged(Call c, Call.Details d) { changed(); }
    };

    @Override public void onCallAdded(Call c) {
        instance = this;
        calls.add(c);
        c.registerCallback(cb);
        try { int st = c.getState(); if (st == Call.STATE_DIALING || st == Call.STATE_CONNECTING || st == 9 /* SELECT_PHONE_ACCOUNT */) Caller.called(this, number(c)); } catch (Throwable ignored) { }   // speed dial learns
        try { if (c.getState() == Call.STATE_RINGING) People.call(this, null, number(c)); } catch (Throwable ignored) { }   // the caller's pager buzz
        changed(); note();
        try { startActivity(new Intent(this, CallAct.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); } catch (Throwable ignored) { }
    }

    @Override public void onCallRemoved(Call c) {
        calls.remove(c);
        if (calls.isEmpty()) Caller.cache.clear();
        try { c.unregisterCallback(cb); } catch (Throwable ignored) { }
        changed(); note();
    }

    @Override public void onCallAudioStateChanged(CallAudioState s) { changed(); }

    @Override public void onDestroy() { if (instance == this) instance = null; super.onDestroy(); }

    /** the call shown first: ringing beats active beats the rest; a conference's own legs are shown as the conference */
    static Call primary() {
        Call best = null;
        for (Call c : calls) {
            if (c.getParent() != null) continue;
            int s = c.getState();
            if (s == Call.STATE_RINGING) return c;
            if (best == null || s == Call.STATE_ACTIVE || (s == Call.STATE_DIALING && best.getState() != Call.STATE_ACTIVE)) best = c;
        }
        return best;
    }

    /** the calls you'd see as lines: a conference counts once, not once per person in it */
    static ArrayList<Call> lines() {
        ArrayList<Call> L = new ArrayList<Call>();
        for (Call c : calls) if (c.getParent() == null && c.getState() != Call.STATE_DISCONNECTED) L.add(c);
        return L;
    }

    /** the other line than c (held, or the one waiting), or null */
    static Call other(Call c) { for (Call o : lines()) if (o != c && o.getState() != Call.STATE_RINGING) return o; return null; }

    /** two lines into one conference, the way the network offers it: true when asked */
    static boolean merge(Call c) {
        Call o = other(c);
        if (o == null) return false;
        java.util.List<Call> can = c.getConferenceableCalls();
        if (can != null && can.contains(o)) { c.conference(o); return true; }
        java.util.List<Call> can2 = o.getConferenceableCalls();
        if (can2 != null && can2.contains(c)) { o.conference(c); return true; }
        if (c.getDetails().can(Call.Details.CAPABILITY_MERGE_CONFERENCE)) { c.mergeConference(); return true; }
        if (o.getDetails().can(Call.Details.CAPABILITY_MERGE_CONFERENCE)) { o.mergeConference(); return true; }
        if (can != null && !can.isEmpty()) { c.conference(can.get(0)); return true; }
        return false;
    }

    static boolean canMerge(Call c) {
        Call o = other(c);
        if (o == null) return false;
        java.util.List<Call> can = c.getConferenceableCalls(), can2 = o.getConferenceableCalls();
        return (can != null && !can.isEmpty()) || (can2 != null && !can2.isEmpty())
                || c.getDetails().can(Call.Details.CAPABILITY_MERGE_CONFERENCE) || o.getDetails().can(Call.Details.CAPABILITY_MERGE_CONFERENCE);
    }

    /** the held line comes back, this one goes on hold */
    static void swap(Call c) {
        if (c.getDetails().can(Call.Details.CAPABILITY_SWAP_CONFERENCE)) { c.swapConference(); return; }
        Call o = other(c);
        if (o == null) return;
        if (c.getState() == Call.STATE_ACTIVE) c.hold();
        o.unhold();
    }

    static String number(Call c) {
        try { android.net.Uri u = c.getDetails().getHandle(); return u == null ? "" : u.getSchemeSpecificPart(); } catch (Throwable t) { return ""; }
    }

    static String name(Context ctx, Call c) {
        String num = number(c);
        String n = HoloCall.lookup(ctx, num);
        if (n == null) try { n = c.getDetails().getCallerDisplayName(); } catch (Throwable ignored) { }
        return n != null && !n.isEmpty() ? n : num.isEmpty() ? "private number" : num;
    }

    void note() {
        NotificationManager nm = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
        Call c = primary();
        if (c == null) { nm.cancel(NOTE); return; }
        try {
            Class<?> ncl = Class.forName("android.app.NotificationChannel");
            Object ch = ncl.getConstructor(String.class, CharSequence.class, int.class).newInstance(CH, "Calls", 2 /* IMPORTANCE_LOW */);
            NotificationManager.class.getMethod("createNotificationChannel", ncl).invoke(nm, ch);
        } catch (Throwable ignored) { }
        Notification.Builder b;
        try { b = Notification.Builder.class.getConstructor(Context.class, String.class).newInstance(this, CH); } catch (Throwable t) { b = new Notification.Builder(this); }
        PendingIntent pi = PendingIntent.getActivity(this, NOTE, new Intent(this, CallAct.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        int st = c.getState();
        String what = st == Call.STATE_RINGING ? "Incoming call" : st == Call.STATE_DIALING || st == Call.STATE_CONNECTING ? "Dialling" : st == Call.STATE_HOLDING ? "On hold" : "In call";
        b.setSmallIcon(getResources().getIdentifier("ic_stat", "drawable", getPackageName())).setContentTitle(name(this, c)).setContentText(what)
                .setContentIntent(pi).setOngoing(true).setCategory(Notification.CATEGORY_CALL).setShowWhen(st == Call.STATE_ACTIVE);
        try { if (st == Call.STATE_ACTIVE) b.setUsesChronometer(true).setWhen(c.getDetails().getConnectTimeMillis()); } catch (Throwable ignored) { }
        try { nm.notify(NOTE, b.build()); } catch (Throwable ignored) { }
    }
}
