package com.tokyonight.hud.live;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/**
 * After TN-HUD is updated: switch the pull-down service off and on if Android left it marked crashed (ShadeService.rebind),
 * waiting for the update to settle first. Also clears what TN-HUD's own alarms (removed; Samsung Clock does alarms) left
 * behind: the scheduled wake-up and their prefs.
 */
public class UpdateRx extends BroadcastReceiver {
    @Override public void onReceive(Context c, Intent i) {
        if (!Intent.ACTION_MY_PACKAGE_REPLACED.equals(i.getAction())) return;
        final Context ac = c.getApplicationContext();
        try { Kitchen.rearm(ac); } catch (Throwable ignored) { }        // an update clears the alarms
        try {
            Intent wake = new Intent().setClassName(ac.getPackageName(), ac.getPackageName() + ".WakeAct");
            PendingIntent op = PendingIntent.getActivity(ac, 7101, wake, PendingIntent.FLAG_NO_CREATE | PendingIntent.FLAG_IMMUTABLE);
            if (op != null) { ((AlarmManager) ac.getSystemService(Context.ALARM_SERVICE)).cancel(op); op.cancel(); }
        } catch (Throwable ignored) { }
        Prefs.of(ac).edit().remove("tnAlarms").remove("tnTimerAt").remove("tnSnoozeAt").remove("tnSnoozeId").apply();
        final PendingResult pr = goAsync();                          // keep the receiver alive while the service is switched off and on
        new Thread(new Runnable() { public void run() {
            try { Thread.sleep(2500); } catch (InterruptedException ignored) { }   // let Android finish the update first
            ShadeService.rebindSync(ac); pr.finish();
        } }).start();
    }
}
