package com.tokyonight.hud.live;

import android.content.Context;
import android.database.ContentObserver;
import android.net.Uri;
import android.os.Handler;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * The calendar, the call log and the contacts say when they change (ContentObserver), so what was read from them holds
 * until then instead of being asked for every few seconds. Without the permission, or if a provider can't be watched,
 * its readers go back to reading on time.
 */
final class Changes {
    private Changes() { }

    static final int CAL = 0, CALLS = 1, PEOPLE = 2;
    static final long SETTLE = 700, HOLD = 15 * 60000L;            // a sync writes many rows: told once; read again after HOLD all the same
    private static final String[] NEED = {"android.permission.READ_CALENDAR", "android.permission.READ_CALL_LOG", "android.permission.READ_CONTACTS"};
    private static final boolean[] on = new boolean[3];
    private static final AtomicInteger[] gen = {new AtomicInteger(1), new AtomicInteger(1), new AtomicInteger(1)};

    /** how often this has changed so far */
    static int gen(int what) { return gen[what].get(); }
    static synchronized boolean watched(int what) { return on[what]; }

    /** whether something read at `at` (at change `seen`, right until `until`; 0 = no end) has to be read again */
    static boolean due(int what, int seen, long at, long until, long now, long untold) {
        return due(watched(what), gen(what), seen, at, until, now, untold);
    }

    static boolean due(boolean watched, int gen, int seen, long at, long until, long now, long untold) {
        if (at <= 0 || now < at || gen != seen) return true;       // never read, the clock was put back, changed since
        if (until > 0 && now >= until) return true;
        return now - at >= (watched ? HOLD : untold);
    }

    /** starts watching what may be read; called again it picks up a permission granted since */
    static synchronized void start(Context c0) {
        final Context c = c0.getApplicationContext();
        for (int i = 0; i < on.length; i++) if (!on[i] && c.checkSelfPermission(NEED[i]) == 0) on[i] = watch(c, i);
    }

    private static Uri uri(int what) {
        return what == CAL ? android.provider.CalendarContract.CONTENT_URI : what == CALLS ? android.provider.CallLog.CONTENT_URI : android.provider.ContactsContract.AUTHORITY_URI;
    }

    private static boolean watch(final Context c, final int what) {
        final Handler h = new Handler(android.os.Looper.getMainLooper());
        final Runnable tell = new Runnable() { public void run() { told(what); } };
        try {
            c.getContentResolver().registerContentObserver(uri(what), true, new ContentObserver(h) {
                @Override public void onChange(boolean self) { h.removeCallbacks(tell); h.postDelayed(tell, SETTLE); }
            });
            gen[what].incrementAndGet();                           // what was read before now may have changed unseen
            return true;
        } catch (Throwable t) { Incidents.fail(c, "watching " + NEED[what], t); return false; }
    }

    private static void told(int what) {
        gen[what].incrementAndGet();
        if (what == CAL) { Moments.busyAt = 0; Moments.weekAt = 0; Social.lastAt = 0; }
        else if (what == CALLS) { Moments.callsAt = 0; Social.lastAt = 0; }
        else { Moments.starAt = 0; return; }                       // a contact's sync shows nothing new by itself
        MetroStart ms = MetroStart.self;
        if (ms != null) ms.refresh();
    }
}
