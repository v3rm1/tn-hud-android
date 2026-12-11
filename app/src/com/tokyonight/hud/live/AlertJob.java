package com.tokyonight.hud.live;

import android.app.job.JobParameters;
import android.app.job.JobService;

/** periodic (15 min) sky-alert check; work happens off the main thread */
public class AlertJob extends JobService {
    @Override public boolean onStartJob(final JobParameters p) {
        new Thread(new Runnable() { public void run() {
            Jobs.ran(getApplicationContext(), "hjAlertAt");
            try { Alerts.evaluate(getApplicationContext()); } catch (Throwable ignored) { }
            try { Updates.daily(getApplicationContext()); } catch (Throwable ignored) { }
            try { Holidays.refresh(getApplicationContext()); } catch (Throwable ignored) { }
            try { Gifts.daily(getApplicationContext()); } catch (Throwable ignored) { }
            try { Nudge.daily(getApplicationContext()); } catch (Throwable ignored) { }
            try { Bins.evening(getApplicationContext()); } catch (Throwable ignored) { }
            try { Bills.remind(getApplicationContext()); } catch (Throwable ignored) { }
            try { Returns.remind(getApplicationContext()); } catch (Throwable ignored) { }
            try { Shopping.closedNudge(getApplicationContext()); } catch (Throwable ignored) { }
            try { Quests.weekly(getApplicationContext()); } catch (Throwable ignored) { }
            try { Trips.daily(getApplicationContext()); } catch (Throwable ignored) { }
            try { Weekend.friday(getApplicationContext()); } catch (Throwable ignored) { }
            try { Radio.prepare(getApplicationContext()); } catch (Throwable ignored) { }
            try { WeekAhead.sunday(getApplicationContext()); } catch (Throwable ignored) { }
            try { SmartAlarm.tick(getApplicationContext()); } catch (Throwable ignored) { }
            try { Ask.keepUp(getApplicationContext()); } catch (Throwable ignored) { }
            try { if (System.currentTimeMillis() - Prefs.of(getApplicationContext()).getLong("gdScanAt", 0) > 6 * 3600000L) Guard.scan(getApplicationContext()); } catch (Throwable ignored) { }
            try { Guard.termux(getApplicationContext()); } catch (Throwable ignored) { }
            try { Postcard.afterTrip(getApplicationContext()); } catch (Throwable ignored) { }
            try { Fuji.firmware(getApplicationContext()); } catch (Throwable ignored) { }
            try { Fuji.astroNote(getApplicationContext()); } catch (Throwable ignored) { }
            try { Geotag.scan(getApplicationContext()); } catch (Throwable ignored) { }
            try { JetLag.tick(getApplicationContext()); } catch (Throwable ignored) { }
            try { Below.tick(getApplicationContext()); } catch (Throwable ignored) { }
            try { Summits.scan(getApplicationContext()); } catch (Throwable ignored) { }
            try { Quadrate.fetch(getApplicationContext()); } catch (Throwable ignored) { }
            try { InSeason.fetch(getApplicationContext()); } catch (Throwable ignored) { }
            try { Plays.weekly(getApplicationContext()); } catch (Throwable ignored) { }
            try { Pantry.nudge(getApplicationContext()); } catch (Throwable ignored) { }
            try { PathClean.backlog(getApplicationContext()); } catch (Throwable ignored) { }   // older paths, three a run
            try { Kitchen.rearm(getApplicationContext()); } catch (Throwable ignored) { }      // after a reboot: the timers, dinner steps and ferment checks
            jobFinished(p, false);
        } }).start();
        return true;
    }

    @Override public boolean onStopJob(JobParameters p) { return true; }
}
