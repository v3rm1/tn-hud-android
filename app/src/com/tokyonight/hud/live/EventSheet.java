package com.tokyonight.hud.live;

import android.content.ContentUris;
import android.content.Context;
import android.content.Intent;
import android.database.Cursor;
import android.net.Uri;
import android.provider.CalendarContract;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Direct Google Calendar Quick Sheet: tapping a calendar event on the timeline opens a Tokyo Night sheet with
 * attendees, location, JOIN link, GO directions, one-tap Reschedule (+15m/+1h/Tomorrow) via Cal.move,
 * Delete (with Undo), and Open in Google Calendar; plus dock "cal + <title> <HH:MM>" direct insert via Cal.insert.
 */
final class EventSheet {
    private EventSheet() { }

    static final Pattern QUICK_ADD = Pattern.compile("^(.+?)\\s+(\\d{1,2}):(\\d{2})(?:\\s+(\\d{1,3})m)?$");

    /** true when a location string looks like a physical place rather than a meeting URL (pure Java, testable) */
    static boolean isPhysicalLoc(String loc) {
        if (loc == null) return false;
        String s = loc.trim();
        return s.length() >= 2 && !s.contains("://") && !s.toLowerCase(Locale.ROOT).startsWith("www.");
    }

    static boolean isVenueChange(String prevLoc, String nextLoc) {
        return isPhysicalLoc(prevLoc) && isPhysicalLoc(nextLoc) && !prevLoc.trim().equalsIgnoreCase(nextLoc.trim());
    }

    static ArrayList<String> attendees(Context c, long eventId) {
        ArrayList<String> out = new ArrayList<String>();
        if (eventId <= 0) return out;
        try {
            Cursor cur = c.getContentResolver().query(
                    CalendarContract.Attendees.CONTENT_URI,
                    new String[]{CalendarContract.Attendees.ATTENDEE_NAME, CalendarContract.Attendees.ATTENDEE_EMAIL},
                    CalendarContract.Attendees.EVENT_ID + "=?",
                    new String[]{String.valueOf(eventId)}, null);
            if (cur != null) {
                try {
                    while (cur.moveToNext() && out.size() < 6) {
                        String nm = cur.getString(0), em = cur.getString(1);
                        String v = nm != null && !nm.trim().isEmpty() ? nm.trim() : em;
                        if (v != null && !v.trim().isEmpty()) out.add(v.trim());
                    }
                } finally { cur.close(); }
            }
        } catch (Throwable ignored) { }
        return out;
    }

    static void show(final MetroStart ms, final HomeData.Item it) {
        if (ms == null || it == null) return;
        final Context c = ms.l;
        final ArrayList<String> labels = new ArrayList<String>();
        final ArrayList<Runnable> acts = new ArrayList<Runnable>();

        final String url = TimelineSwipe.meetingUrl(it);
        if (url != null) {
            labels.add("Join meeting");
            acts.add(new Runnable() {
                public void run() {
                    try {
                        c.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                    } catch (Throwable ignored) { }
                }
            });
        }
        if (it.loc != null && !it.loc.trim().isEmpty()) {
            labels.add("Directions: " + it.loc.trim());
            acts.add(new Runnable() {
                public void run() {
                    try {
                        c.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0?q=" + Uri.encode(it.loc.trim()))).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                    } catch (Throwable ignored) { }
                }
            });
        }
        final String[] track = TrackLink.find(it.title, it.loc);
        if (track != null) {
            labels.add(track[0] + " (live)");
            acts.add(new Runnable() {
                public void run() {
                    try {
                        c.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(track[1])).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                    } catch (Throwable ignored) { }
                }
            });
            if (track[0].startsWith("Track ") && !track[0].startsWith("Track flight")) {
                final String code = track[0].substring(6).trim();
                labels.add("DB delay & platform: " + code);
                acts.add(new Runnable() { public void run() {
                    Metro.toast(c, "Checking DB live for " + code + "\u2026");
                    Bg.thread(new Runnable() { public void run() {
                        final String st = DbRail.trainStatus(code);
                        ms.view.post(new Runnable() { public void run() {
                            Metro.toast(c, st != null ? st : code + ": not in next 3h at Mannheim Hbf");
                        } });
                    } }).start();
                } });
            }
        }
        if (it.id > 0 && !it.allDay && it.end > it.at) {
            labels.add("Reschedule +15 min");
            acts.add(moveBy(ms, it, 15 * 60000L));
            labels.add("Reschedule +1 hour");
            acts.add(moveBy(ms, it, 60 * 60000L));
            labels.add("Move to tomorrow");
            acts.add(moveBy(ms, it, 86400000L));
        }
        labels.add("Open in Google Calendar");
        acts.add(new Runnable() { public void run() { openInCal(c, it); } });
        if (it.id > 0 && Cal.can(c)) {
            labels.add("Delete event");
            acts.add(new Runnable() { public void run() {
                try {
                    c.getContentResolver().delete(ContentUris.withAppendedId(CalendarContract.Events.CONTENT_URI, it.id), null, null);
                    HomeData.eventsChanged();
                    if (ms.homeView != null) ms.homeView.refresh(true);
                    Metro.toast(c, "Deleted: " + it.title);
                } catch (Throwable t) { Metro.toast(c, "Could not delete"); }
            } });
        }
        ArrayList<String> att = attendees(c, it.id);
        boolean venueChg = false;
        if (!it.allDay && isPhysicalLoc(it.loc)) {
            for (HomeData.Item ev : HomeData.events(c)) {
                if (ev.allDay || ev.id == it.id || ev.end > it.at + 60000L || it.at - ev.end > 4 * 3600000L) continue;
                if (isVenueChange(ev.loc, it.loc)) { venueChg = true; break; }
            }
        }
        if (venueChg) {
            labels.add("DB live departures (Mannheim Hbf)");
            acts.add(new Runnable() { public void run() {
                Metro.toast(c, "Fetching DB departures\u2026");
                Bg.thread(new Runnable() { public void run() {
                    final String res = DbRail.departures("");
                    ms.view.post(new Runnable() { public void run() {
                        new Glass(c, true, null).message("DB Live", res, new String[]{"OK"}, null).show();
                    } });
                } }).start();
            } });
        }
        String crumb = (it.allDay ? "ALL DAY" : Day.hm(it.at) + "-" + Day.hm(it.end))
                + (venueChg ? "  \u00b7  VENUE CHANGE" : "")
                + (att.isEmpty() ? "" : "  \u00b7  " + att.size() + " GUESTS");
        new Glass(c, true, null).list(it.title, crumb, labels.toArray(new String[0]), -1, new Glass.Pick() { public void on(int w) {
            if (w >= 0 && w < acts.size()) acts.get(w).run();
        } }).show();
    }

    static Runnable moveBy(final MetroStart ms, final HomeData.Item it, final long delta) {
        return new Runnable() { public void run() {
            final Context c = ms.l;
            final long ob = it.at, oe = it.end, nb = ob + delta, ne = oe + delta;
            String err = Cal.move(c, it.id, nb, ne);
            HomeData.eventsChanged();
            if (ms.homeView != null) ms.homeView.refresh(true);
            if (err != null) { Metro.toast(c, err); return; }
            Undo.offer(ms, it.title + " moved to " + Day.hm(nb), new Runnable() { public void run() {
                Cal.move(c, it.id, ob, oe);
                HomeData.eventsChanged();
                if (ms.homeView != null) ms.homeView.refresh(true);
            } });
        } };
    }

    static void openInCal(Context c, HomeData.Item it) {
        try {
            Uri u = it.id > 0 ? ContentUris.withAppendedId(CalendarContract.Events.CONTENT_URI, it.id)
                    : Uri.parse("content://com.android.calendar/time/" + it.at);
            c.startActivity(new Intent(Intent.ACTION_VIEW, u).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        } catch (Throwable t) { Metro.toast(c, "No calendar app"); }
    }

    /** dock "cal + dentist 15:30" or "cal + standup 09:00 30m": inserts directly into Google Calendar */
    static String quickAdd(Context c, String arg) {
        Matcher m = QUICK_ADD.matcher(arg == null ? "" : arg.trim());
        if (!m.find()) return "Usage: cal + <title> <HH:MM> [30m]";
        String title = m.group(1).trim();
        int hh = Integer.parseInt(m.group(2)), mm = Integer.parseInt(m.group(3));
        int dur = m.group(4) == null ? 60 : Math.max(5, Math.min(480, Integer.parseInt(m.group(4))));
        if (hh < 0 || hh > 23 || mm < 0 || mm > 59) return "Invalid time";
        Calendar cal = Calendar.getInstance();
        cal.set(Calendar.HOUR_OF_DAY, hh); cal.set(Calendar.MINUTE, mm); cal.set(Calendar.SECOND, 0); cal.set(Calendar.MILLISECOND, 0);
        if (cal.getTimeInMillis() < System.currentTimeMillis() - 60000L) cal.add(Calendar.DAY_OF_YEAR, 1);
        long start = cal.getTimeInMillis();
        if (!Cal.can(c)) {
            try { c.startActivity(Cal.screen(title, start, dur, "").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); return "Opened calendar for " + title; }
            catch (Throwable t) { return "No calendar app"; }
        }
        long id = Cal.insert(c, title, start, dur, "");
        if (id < 0) return "Calendar refused insert";
        HomeData.eventsChanged();
        return String.format(Locale.US, "Added %s at %02d:%02d (%d min)", title, hh, mm, dur);
    }
}
