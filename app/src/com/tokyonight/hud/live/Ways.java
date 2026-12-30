package com.tokyonight.hud.live;

import android.content.Context;
import android.content.Intent;
import android.database.Cursor;
import android.net.Uri;
import android.provider.CalendarContract;
import android.provider.ContactsContract;

import java.util.Locale;

/** What can be done at once with something the search bar found, without opening it first: an app's own shortcuts and its newest message, a person's call, message and next event, an event's way there, a file's share. In words, the likeliest first */
final class Ways {
    private Ways() { }

    /** whether something can be done with it, before it is known what */
    static boolean any(Object o) { return o instanceof HudLauncher.App || o instanceof Rofi.Row && (((Rofi.Row) o).kind == Rofi.Row.CONTACT || ((Rofi.Row) o).kind == Rofi.Row.EVENT || ((Rofi.Row) o).kind == Rofi.Row.FILE); }

    static Options.Opts of(final HudLauncher l, Object o) {
        Options.Opts w = new Options.Opts();
        if (o instanceof HudLauncher.App) { app(l, (HudLauncher.App) o, w); return w; }
        if (!(o instanceof Rofi.Row)) return w; final Rofi.Row r = (Rofi.Row) o;
        if (r.kind == Rofi.Row.CONTACT) person(l, r, w); else if (r.kind == Rofi.Row.EVENT) event(l, r, w);
        else if (r.kind == Rofi.Row.FILE) {
            final Files.Found f = (Files.Found) r.ref;
            w.add("share", new Runnable() { public void run() { Files.share(l, f); } });
            if (FileDrop.installed(l)) w.add("to the PC", new Runnable() { public void run() { FileDrop.send(l, java.util.Collections.singletonList(f)); } });
            if (f.mime != null && f.mime.startsWith("image/")) w.add("the moment", new Runnable() { public void run() { Metro.toast(l, Around.open(l, f.uri)); } });
            w.add("copy its name", Options.copy(l, f.name));
        }
        return w;
    }

    private static void app(final HudLauncher l, final HudLauncher.App a, Options.Opts w) {
        MetroStart ms = MetroStart.self; String pkg = a.cn.getPackageName(); int newest = -1;
        if (!a.work && a.pin == null) {
            for (int i = 0; i < Link.nKey.length; i++) if (pkg.equals(Link.nPkg[i]) && i < Link.nClear.length && Link.nClear[i] && !Link.isPlayerCard(i) && (newest < 0 || Link.nWhen[i] > Link.nWhen[newest])) newest = i;
            if (newest >= 0 && ms != null) {
                Options.Opts n = Options.note(ms, Link.nKey[newest]);
                String who = People.msgSender(newest);
                if (n.size() > 0 && (n.word.get(0).equals("reply") || n.word.get(0).startsWith("copy "))) w.add(n.word.get(0).equals("reply") && who != null ? "reply to " + who.split(" ")[0] : n.word.get(0), n.does.get(0));
            }
            int k = 0;
            for (final Object[] s : l.shortcuts(a)) if (k++ < 3) w.add(String.valueOf(s[0]).toLowerCase(Locale.getDefault()), new Runnable() {
                public void run() { l.startShortcut(s[1]); }
            });
        }
        w.add("more", new Runnable() { public void run() { l.appMenu(a); } });
    }

    private static void person(final HudLauncher l, Rofi.Row r, Options.Opts w) {
        final String num = number(l, Uri.parse(r.arg)), first = r.label.trim().split("\\s+")[0];
        if (num != null) {
            w.add("call", new Runnable() { public void run() { Options.go(l, new Intent(Intent.ACTION_DIAL, Uri.parse("tel:" + Uri.encode(num)))); } });
            w.add("message", new Runnable() { public void run() { String no = Integrations.write(l, num, ""); if (no != null) Metro.toast(l, no); } });
        }
        long now = System.currentTimeMillis();
        Tomorrow.Ev next = null;
        if (first.length() >= 3) for (Tomorrow.Ev e : Slots.read(l, now, now + 14 * 86400000L)) if (!e.allDay && e.b > now && names(e.t, first) && (next == null || e.b < next.b)) next = e;
        if (next == null) return; final long at = next.b;
        w.add(new java.text.SimpleDateFormat("EEE HH:mm", Locale.UK).format(new java.util.Date(at)) + " " + next.t, new Runnable() {
            public void run() {
                Options.go(l, new Intent(Intent.ACTION_VIEW, CalendarContract.CONTENT_URI.buildUpon().appendPath("time").appendPath(String.valueOf(at)).build()));
            }
        });
    }
    /** a name as a word of a title (pure) */
    static boolean names(String title, String first) {
        return title != null && java.util.regex.Pattern.compile("(?<!\\p{L})" + java.util.regex.Pattern.quote(first) + "(?!\\p{L})", java.util.regex.Pattern.CASE_INSENSITIVE | java.util.regex.Pattern.UNICODE_CASE).matcher(title).find();
    }

    /** the number to call someone on: the one marked as theirs, else a mobile one, else any */
    private static String number(Context c, Uri person) {
        if (c.checkSelfPermission("android.permission.READ_CONTACTS") != 0) return null; String best = null; int score = -1;
        try (Cursor k = c.getContentResolver().query(ContactsContract.CommonDataKinds.Phone.CONTENT_URI, new String[]{ContactsContract.CommonDataKinds.Phone.NUMBER, ContactsContract.CommonDataKinds.Phone.TYPE, ContactsContract.CommonDataKinds.Phone.IS_SUPER_PRIMARY},
                ContactsContract.CommonDataKinds.Phone.CONTACT_ID + "=?", new String[]{person.getLastPathSegment()}, null)) {
            while (k != null && k.moveToNext()) {
                int s = k.getInt(2) != 0 ? 2 : k.getInt(1) == ContactsContract.CommonDataKinds.Phone.TYPE_MOBILE ? 1 : 0;
                if (s > score && k.getString(0) != null) { score = s; best = k.getString(0); }
            }
        } catch (RuntimeException e) { Incidents.fail(c, "a number for the search bar", e); }
        return best;
    }

    private static void event(final HudLauncher l, Rofi.Row r, Options.Opts w) {
        if (!(r.ref instanceof Long)) return; java.util.Calendar k = java.util.Calendar.getInstance(); k.setTimeInMillis((Long) r.ref); Days.midnight(k);
        for (HomeData.Item e : HomeData.eventsOn(l, k.getTimeInMillis())) if (String.valueOf(e.id).equals(r.arg)) {
            final String url = TimelineSwipe.meetingUrl(e), loc = e.loc;
            if (url != null) w.add("join", new Runnable() { public void run() { Options.go(l, new Intent(Intent.ACTION_VIEW, Uri.parse(url))); } });
            if (EventSheet.isPhysicalLoc(loc)) w.add("route", new Runnable() {
                public void run() { Options.go(l, new Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0?q=" + Uri.encode(loc.trim())))); }
            });
            w.add("copy", Options.copy(l, Takeout.of(e))); return;
        }
    }
}
