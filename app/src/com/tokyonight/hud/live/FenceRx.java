package com.tokyonight.hud.live;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.location.Location;
import android.location.LocationManager;

/** A place's circle crossed (Fences): one fix, then the usual arrival and departure handling. */
public class FenceRx extends BroadcastReceiver {
    @Override public void onReceive(Context c, Intent i) {
        if (!Fences.ACTION.equals(i.getAction())) return;
        final Context app = c.getApplicationContext();
        final PendingResult pr = goAsync();
        Places.checkedAt = 0; Places.askedAt = 0;                    // a crossing: the next look asks again
        Places.now(app, new Places.Got() { public void on(Location l) {
            try { Places.track(app); MetroLock.kickNow(); } catch (Throwable ignored) { }
            pr.finish();
        } });
    }
}
