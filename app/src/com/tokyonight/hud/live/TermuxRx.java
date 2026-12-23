package com.tokyonight.hud.live;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** result of a "$ command" run in Termux (see Termux); delivered on the main thread */
public class TermuxRx extends BroadcastReceiver {
    @Override public void onReceive(Context c, Intent i) {
        android.os.Bundle b = i.getBundleExtra("result");   // a command Termux could not run is told in the incident log, not only to whoever asked
        if (b != null && b.getString("errmsg") != null && !b.getString("errmsg").isEmpty())
            Incidents.log(c, "FAIL", "termux: " + b.getString("errmsg").trim().split("\n")[0]);
        Termux.deliver(i);
    }
}
