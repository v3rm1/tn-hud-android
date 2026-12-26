package com.tokyonight.hud.live;

import android.content.Context;
import android.telecom.Call;
import android.telecom.CallScreeningService;

/**
 * A call from a number you keep refusing is stopped before the phone rings (pref spamDo: 0 only labelled on the call
 * screen, 1 silenced, 2 declined). Android asks the phone app first, so this works while TN-HUD is it, beside whatever
 * holds the spam role (Samsung's Smart Call keeps it). The call stays in the call log and its notification comes.
 */
@android.annotation.TargetApi(29)
public class Screening extends CallScreeningService {
    static final int LABEL = 0, SILENCE = 1, DECLINE = 2;

    /** a number is unwanted when you turned it down three times or more yourself (a call you only missed says nothing),
     *  never called it and never talked to it */
    static boolean unwanted(boolean known, int refused, int outgoing, int talked) { return !known && refused >= 3 && outgoing == 0 && talked == 0; }

    @Override public void onScreenCall(final Call.Details d) {
        final CallResponse pass = new CallResponse.Builder().build();
        final int does = Prefs.num(Prefs.of(this), "spamDo", SILENCE);
        final String num = d.getHandle() == null ? "" : d.getHandle().getSchemeSpecificPart();
        if (does == LABEL || num == null || num.isEmpty() || d.getCallDirection() != Call.Details.DIRECTION_INCOMING) { respondToCall(d, pass); return; }
        Bg.run(new Runnable() { public void run() {                // the contacts and the call log; Android waits five seconds at most
            CallResponse r = pass;
            try {
                if (unwanted(num, does)) r = does == DECLINE ? new CallResponse.Builder().setDisallowCall(true).setRejectCall(true).build() : new CallResponse.Builder().setSilenceCall(true).build();
            } catch (Throwable t) { Incidents.fail(Screening.this, "screening a call", t); }
            respondToCall(d, r);
        } });
    }

    private boolean unwanted(String num, int does) {
        Context c = this;
        if (c.checkSelfPermission("android.permission.READ_CONTACTS") != 0) return false;   // then a friend can't be told from a stranger
        if (People.nameOf(c, num) != null) return false;
        int[] h = Caller.history(c, Caller.digits(num));
        if (!unwanted(false, h[4], h[2], h[5])) return false;
        Incidents.log(c, "SPAM", num + (does == DECLINE ? " declined" : " silenced") + ", you refused it " + h[4] + " times");
        return true;
    }
}
