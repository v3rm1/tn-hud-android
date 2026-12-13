package com.tokyonight.hud.live;

import android.content.Context;
import android.content.Intent;
import android.net.Uri;

import java.util.ArrayList;

/**
 * Meeting Join + Quiet Guard: detects any calendar event with an online meeting link (Teams/Zoom/Meet/Jitsi)
 * starting within 2 minutes (or live within its first 10 minutes) so HomeDial and MetroLock can surface
 * a 1-tap "JOIN + QUIET" action that opens the call and silences the phone until the event ends.
 */
final class MeetingGuard {
    private MeetingGuard() { }

    static final long LEAD_MS = 2 * 60000L;
    static final long LATE_MS = 10 * 60000L;

    /** returns the imminent/live meeting event with a join URL, or null */
    static HomeData.Item imminent(ArrayList<HomeData.Item> events, long now) {
        if (events == null) return null;
        for (HomeData.Item e : events) {
            if (e == null || e.allDay || e.kind != HomeData.EVENT) continue;
            if (now < e.at - LEAD_MS || now > Math.min(e.end, e.at + LATE_MS)) continue;
            if (TimelineSwipe.meetingUrl(e) != null) return e;
        }
        return null;
    }

    static boolean joinAndQuiet(Context c, HomeData.Item e) {
        if (c == null || e == null) return false;
        String url = TimelineSwipe.meetingUrl(e);
        if (url == null) return false;
        long end = e.end > System.currentTimeMillis() + 60000L ? e.end : System.currentTimeMillis() + 30 * 60000L;
        QuietSheet.start(c, end);
        try {
            c.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            Metro.toast(c, "Joined · quiet until " + Day.hm(end));
            return true;
        } catch (Throwable t) {
            Metro.toast(c, "Could not open meeting link");
            return false;
        }
    }
}
