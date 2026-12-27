package com.tokyonight.hud.live;

import android.content.Context;
import android.content.Intent;
import android.database.Cursor;
import android.net.Uri;
import android.provider.CalendarContract;

import java.util.ArrayList;
import java.util.Locale;

/**
 * Two events at once. The row says with what, and offers a way out: one of your own moves to the next time it fits (between 08:00 and
 * 19:00, a quarter of an hour clear on both sides, within a week); for one someone else called, a mail to them, asking for that time or
 * saying you can't come. Nothing is sent or moved before you tap. with() is pure (TwiceTest).
 */
final class Twice {
    private Twice() { }

    /** the event this one runs into, the one with most of its time in common, or null; what only touches at the ends does not count */
    static HomeData.Item with(HomeData.Item e, ArrayList<HomeData.Item> day) {
        HomeData.Item best = null; long most = 0; if (e.allDay || e.kind != HomeData.EVENT) return null;
        for (HomeData.Item o : day) {
            if (o == e || o.kind != HomeData.EVENT || o.allDay || o.id == e.id && o.at == e.at || o.at == e.at && o.end == e.end && o.title.equals(e.title)) continue;
            long c = Math.min(e.end, o.end) - Math.max(e.at, o.at);
            if (c > most) { most = c; best = o; }
        }
        return best;
    }

    /** marks today's events; what a delay already says about one stays */
    static void mark(ArrayList<HomeData.Item> L) {
        long now = System.currentTimeMillis();
        for (HomeData.Item e : L) {
            if (e.kind != HomeData.EVENT || e.end <= now || e.note != null) continue;
            HomeData.Item o = with(e, L);
            if (o != null) { e.note = "same time as " + o.title; e.noteCol = HomeData.ORANGE; }
        }
    }

    /** the words for an event's row */
    static void offer(final MetroStart ms, final HomeData.Item e, Options.Opts o) {
        final Context c = ms.l;
        long now = System.currentTimeMillis();
        if (e.at <= now || e.allDay) return;
        java.util.Calendar k = java.util.Calendar.getInstance();
        k.setTimeInMillis(e.at);
        Days.midnight(k);
        final HomeData.Item two = with(e, HomeData.eventsOn(c, k.getTimeInMillis())); if (two == null) return;
        long from = Math.max(now + 30 * 60000L, k.getTimeInMillis()), to = from + 7 * 86400000L;
        ArrayList<long[]> S = Slots.find(others(Slots.read(c, from, to), e), Math.max(15, (int) ((e.end - e.at) / 60000L)), from, to, 1);
        final long[] at = S.isEmpty() ? null : S.get(0); final String host = host(c, e.id), when = at == null ? null : at[0] - k.getTimeInMillis() < 86400000L ? Day.hm(at[0]) : Slots.name(at[0]);
        if (host == null) {
            if (at != null) o.add("move to " + when, new Runnable() {
                public void run() { HomeDial d = HomeDial.last == null ? null : HomeDial.last.get(); if (d != null) d.doMove(e, at[0], at[1]); }
            });
            return;
        }
        final String day = new java.text.SimpleDateFormat("EEEE d MMMM 'at' HH:mm", Locale.UK).format(new java.util.Date(e.at));
        if (at != null) o.add("ask for " + when, mail(c, host, e.title, "Hello,\n\nI have something else on " + day + ". Would " + new java.text.SimpleDateFormat("EEEE d MMMM 'at' HH:mm", Locale.UK).format(new java.util.Date(at[0])) + " work instead?\n"));
        o.add("can't come", mail(c, host, e.title, "Hello,\n\nsorry, I can't make it on " + day + ".\n"));
    }
    private static Runnable mail(final Context c, final String to, final String about, final String text) {
        return new Runnable() {
            public void run() {
                Options.go(c, new Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:" + Uri.encode(to, "@"))).putExtra(Intent.EXTRA_SUBJECT, about).putExtra(Intent.EXTRA_TEXT, text));
            }
        };
    }

    /** the calendar without the event itself (pure) */
    static ArrayList<Tomorrow.Ev> others(ArrayList<Tomorrow.Ev> L, HomeData.Item e) {
        ArrayList<Tomorrow.Ev> r = new ArrayList<Tomorrow.Ev>();
        for (Tomorrow.Ev x : L) if (!(x.b == e.at && x.e == e.end && x.t.equals(e.title.trim()))) r.add(x);
        return r;
    }

    /** the mail address of who called it, or null when it is yours */
    private static String host(Context c, long id) {
        if (id == 0 || c.checkSelfPermission("android.permission.READ_CALENDAR") != 0) return null;
        try (Cursor q = c.getContentResolver().query(android.content.ContentUris.withAppendedId(CalendarContract.Events.CONTENT_URI, id), new String[]{CalendarContract.Events.ORGANIZER, CalendarContract.Events.OWNER_ACCOUNT, CalendarContract.Events.ACCOUNT_NAME, CalendarContract.Events.HAS_ATTENDEE_DATA}, null, null, null)) {
            if (q == null || !q.moveToFirst()) return null; String o = q.getString(0);
            return o == null || !o.contains("@") || o.endsWith("calendar.google.com") || o.equalsIgnoreCase(q.getString(1)) || o.equalsIgnoreCase(q.getString(2)) ? null : o;
        } catch (RuntimeException t) { Incidents.fail(c, "who called an event", t); return null; }
    }
}
