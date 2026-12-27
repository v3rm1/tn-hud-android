package com.tokyonight.hud.live;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * A message written now and sent later: at a time, or when you are at a place. At that moment it goes out through the reply of the
 * notification it answers, while that is still there. When the notification is gone, or they have written since, nothing is sent by
 * itself: a notification says so, and a tap opens the chat with the text. Until then it is a row on the thread, with "send now" and
 * "drop it". Kept on the phone in pref slList, twenty at most. The words (parse), the times and the list are pure (SendLaterTest).
 */
final class SendLater {
    private SendLater() { }
    static final long M = 60000L, H = 60 * M; private static final int MOST = 20, NOTE = 7600;

    static final class Msg {
        long made, at; String place = "", key = "", pkg = "", who = "", text = "";      // at 0: when at the place
        String keep() { return made + "\t" + at + "\t" + place + "\t" + key + "\t" + pkg + "\t" + who + "\t" + text; }
        static Msg read(String s) {
            String[] f = s.split("\t", -1); if (f.length != 7) return null;
            Msg m = new Msg();
            try { m.made = Long.parseLong(f[0]); m.at = Long.parseLong(f[1]); } catch (NumberFormatException e) { return null; }
            m.place = f[2]; m.key = f[3]; m.pkg = f[4]; m.who = f[5]; m.text = f[6];
            return m;
        }
        String when() { return at == 0 ? "when at " + place : Day.hm(at); }
    }

    static ArrayList<Msg> list(String s) { ArrayList<Msg> L = new ArrayList<Msg>(); for (String l : s.split("\n")) { Msg m = Msg.read(l); if (m != null) L.add(m); } return L; }

    // ---------------------------------------------------------------- what is asked for

    private static final Pattern AT = Pattern.compile("(?i)^(?:send|text|write|message|tell) (.{2,40}?) (tomorrow )?(?:at )?(\\d{1,2})[:.](\\d{2})( tomorrow)?[:,] ?(.+)$"),
            THERE = Pattern.compile("(?i)^(?:send|text|write|message|tell) (.{2,40}?) when i(?:'m| am| get| arrive)(?: at| to| in)?(?: the)? (.{2,30}?)[:,] ?(.+)$");

    /** "send Mia at 8:00: happy birthday", "text Tom when I'm at home: which one was it?"; null when it is neither */
    static Msg parse(String line, long now) {
        String l = line.trim(); Matcher m = AT.matcher(l); Msg r = new Msg(); r.made = now;
        if (m.find()) {
            int h = Integer.parseInt(m.group(3)), min = Integer.parseInt(m.group(4)); if (h > 23 || min > 59) return null;
            r.who = m.group(1).trim(); r.text = m.group(6).trim(); r.at = next(now, h, min, m.group(2) != null || m.group(5) != null); return r;
        }
        m = THERE.matcher(l); if (!m.find()) return null;
        r.who = m.group(1).trim(); r.place = m.group(2).trim().toLowerCase(Locale.ROOT); r.text = m.group(3).trim();
        return r;
    }

    /** the next time the clock says so; tomorrow: not today, even if that is still to come */
    static long next(long now, int h, int min, boolean tomorrow) {
        Calendar k = Calendar.getInstance(); k.setTimeInMillis(now); k.set(Calendar.HOUR_OF_DAY, h); k.set(Calendar.MINUTE, min); k.set(Calendar.SECOND, 0); k.set(Calendar.MILLISECOND, 0);
        if (tomorrow || k.getTimeInMillis() <= now) k.add(Calendar.DAY_OF_YEAR, 1);
        return k.getTimeInMillis();
    }

    /** the times on offer: {words, when} */
    static ArrayList<Object[]> times(long now) {
        ArrayList<Object[]> L = new ArrayList<Object[]>(); Calendar k = Calendar.getInstance(); k.setTimeInMillis(now); int h = k.get(Calendar.HOUR_OF_DAY);
        L.add(new Object[]{"in an hour", now + H});
        if (h < 8) L.add(new Object[]{"at 08:00", next(now, 8, 0, false)});
        if (h < 18) L.add(new Object[]{"this evening, 19:00", next(now, 19, 0, false)});
        L.add(new Object[]{"tomorrow, 08:00", next(now, 8, 0, true)}); L.add(new Object[]{"tomorrow, 12:00", next(now, 12, 0, true)});
        return L;
    }

    /** "9:30" or "tomorrow 9.30" typed into the sheet; 0 when it is no time */
    static long typed(String s, long now) {
        Matcher m = Pattern.compile("(?i)^\\s*(tomorrow )?(?:at )?(\\d{1,2})(?:[:.](\\d{2}))?\\s*$").matcher(s); if (!m.find()) return 0;
        int h = Integer.parseInt(m.group(2)), min = m.group(3) == null ? 0 : Integer.parseInt(m.group(3));
        return h > 23 || min > 59 ? 0 : next(now, h, min, m.group(1) != null);
    }

    // ---------------------------------------------------------------- on the phone

    private static ArrayList<Msg> read(Context c) { return list(Prefs.str(c, "slList", "")); }
    private static void keep(Context c, ArrayList<Msg> L) {
        StringBuilder b = new StringBuilder(); for (Msg m : L) b.append(m.keep()).append('\n');
        Prefs.of(c).edit().putString("slList", b.toString()).apply(); wake(c, L); Link.changed();
    }

    /** the notification that can carry an answer to them, or -1 */
    static int note(String key, String pkg, String who) {
        for (int i = 0; i < Link.nKey.length; i++) {
            if (i >= Link.nReply.length || !Link.nReply[i]) continue;
            if (key != null && !key.isEmpty() ? key.equals(Link.nKey[i]) : pkg.equals(Link.nPkg[i]) && who.equals(People.sender(Moments.str(Link.nTitle, i)))) return i;
        }
        return -1;
    }

    static synchronized void add(Context c, Msg m) {
        ArrayList<Msg> L = read(c); m.who = NoteLog.clean(m.who); m.text = NoteLog.clean(m.text);
        while (L.size() >= MOST) L.remove(0);
        L.add(m); keep(c, L);
        Metro.toast(c, "To " + m.who + " " + (m.at == 0 ? m.when() : (m.at < HomeData.dayAt(1) ? "at " : "tomorrow at ") + Day.hm(m.at)));
    }

    private static synchronized boolean take(Context c, Msg m) {
        ArrayList<Msg> L = read(c); boolean had = false;
        for (int i = L.size() - 1; i >= 0; i--) if (L.get(i).made == m.made) { L.remove(i); had = true; }
        if (had) keep(c, L);
        return had;
    }

    /** the sheet: when? then runs once a time or a place is picked */
    static void ask(final Context c, final String key, final String pkg, final String who, final String text, final Runnable then) {
        final long now = System.currentTimeMillis(); final ArrayList<Object[]> T = times(now); final ArrayList<String> says = new ArrayList<String>(), places = new ArrayList<String>();
        for (Object[] t : T) says.add((String) t[0]);
        for (String p : new String[]{"home", "work"}) if (!p.equals(Places.nowAt) && Places.place(c, p) != null) { places.add(p); says.add(p.equals("home") ? "when I'm home" : "when I'm at work"); }
        says.add("another time\u2026");
        new Glass(c, true, null).list("Send to " + who, says.toArray(new String[0]), -1, new Glass.Pick() { public void on(int w) {
            if (w < 0) return;
            Msg m = new Msg(); m.made = now; m.key = key == null ? "" : key; m.pkg = pkg; m.who = who; m.text = text;
            if (w < T.size()) m.at = (Long) T.get(w)[1]; else if (w < T.size() + places.size()) m.place = places.get(w - T.size()); else { other(c, m, then); return; }
            add(c, m); if (then != null) then.run();
        } }).show();
    }

    /** the same for an answer to a notification */
    static void of(Context c, String key, String text, Runnable then) {
        int i = Options.index(key); if (i < 0) { Metro.toast(c, "The message is gone"); return; }
        String who = People.sender(Moments.str(Link.nTitle, i)); ask(c, key, Moments.str(Link.nPkg, i), who == null ? Moments.str(Link.nTitle, i) : who, text, then);
    }

    private static void other(final Context c, final Msg m, final Runnable then) {
        final Glass g = new Glass(c, true, null); final android.widget.EditText e = g.field(""); e.setHint("9:30, or tomorrow 9:30");
        g.sheet("Send to " + m.who + " at", g.padded(e), new String[]{"Keep", "Cancel"}, new Glass.Pick() { public void on(int w) {
            if (w != 0) return;
            m.at = typed(e.getText().toString(), System.currentTimeMillis()); if (m.at == 0) { Metro.toast(c, "That is no time"); return; }
            add(c, m); if (then != null) then.run();
        } }).show();
    }

    /** Ask: finds whose chat it is and offers to keep it */
    static void run(final Context c, String line, Extra.Out o) {
        final Msg m = parse(line, System.currentTimeMillis()); if (m == null) { o.text("Say it like: send Mia at 8:00: happy birthday."); return; }
        for (int i = 0; i < Link.nKey.length; i++) {
            String who = People.sender(Moments.str(Link.nTitle, i)); if (who == null || i >= Link.nReply.length || !Link.nReply[i]) continue;
            if (who.equalsIgnoreCase(m.who) || who.toLowerCase(Locale.ROOT).startsWith(m.who.toLowerCase(Locale.ROOT) + " ")) { m.who = who; m.key = Link.nKey[i]; m.pkg = Link.nPkg[i]; break; }
        }
        if (m.pkg.isEmpty()) { String[] p = People.person(c, m.who); if (p == null) { o.text("No one called " + m.who + " among your contacts or chats."); return; } m.who = p[1]; m.pkg = "com.whatsapp"; }
        if (m.at == 0 && Places.place(c, m.place) == null && !Spots.places(c).contains(m.place)) { o.text("No place called " + m.place + "."); return; }
        o.text("To " + m.who + ", " + (m.at == 0 ? m.when() : (m.at < HomeData.dayAt(1) ? "today " : "tomorrow ") + Day.hm(m.at)) + ": \u201c" + m.text + "\u201d\n"
                + (m.key.isEmpty() ? "There is no message of theirs to answer, so the chat opens then with the text and you send it." : "Sent then as an answer to their last message, unless they write before."));
        o.plate("KEEP IT", new Runnable() { public void run() { add(c, m); } });
    }

    /** now: sent when their message is still there and nothing came after; force: you said so */
    private static void go(Context c, Msg m, boolean force) {
        if (!force && Link.at == 0 && System.currentTimeMillis() - m.at < 5 * M) return;    // just started: the notifications aren't known yet, the next minute looks again
        if (!take(c, m)) return;
        int i = note(m.key, m.pkg, m.who); boolean since = i >= 0 && i < Link.nWhen.length && Link.nWhen[i] > m.made && People.msgSender(i) != null;
        if (i >= 0 && (force || !since)) { Link.reply(c, Link.nKey[i], m.text); Alerts.notify(c, id(m), "Sent to " + m.who, m.text, new Intent(c, InboxAct.class)); return; }
        if (force) { Integrations.chat(c, m.pkg, m.who, m.text); return; }
        Alerts.notify(c, id(m), since ? m.who + " has written since" : "Not sent yet: " + m.who, (since ? "Not sent: " : "Tap to open the chat with it: ") + m.text, new Intent(c, ShareAct.class).setAction(OPEN).putExtra("pkg", m.pkg).putExtra("who", m.who).putExtra("text", m.text));
    }
    static final String OPEN = "com.tokyonight.hud.CHAT";
    private static int id(Msg m) { return NOTE + (int) (m.made % 50); }

    /** what is due goes; each minute, and by its own alarm */
    static void tick(Context c) { long now = System.currentTimeMillis(); for (Msg m : read(c)) if (m.at > 0 && m.at <= now) go(c, m, false); }
    static void arrived(Context c, String place) { for (Msg m : read(c)) if (m.at == 0 && m.place.equals(place)) go(c, m, false); }

    private static void wake(Context c, ArrayList<Msg> L) {
        long at = 0; for (Msg m : L) if (m.at > 0 && (at == 0 || m.at < at)) at = m.at;
        AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE); if (am == null) return;
        PendingIntent pi = PendingIntent.getBroadcast(c, NOTE, new Intent(c, Rx.class), PendingIntent.FLAG_UPDATE_CURRENT | 0x04000000);
        if (at == 0) { am.cancel(pi); return; }
        try { am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi); } catch (SecurityException noExact) { am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi); }
    }
    public static class Rx extends BroadcastReceiver { @Override public void onReceive(Context c, Intent i) { tick(c); wake(c, read(c)); } }

    static ArrayList<HomeData.Item> items(final Context c) {
        ArrayList<HomeData.Item> R = new ArrayList<HomeData.Item>(); long now = System.currentTimeMillis(), end = HomeData.dayAt(1);
        for (final Msg m : read(c)) {
            if (m.at >= end) continue;                                // tomorrow's row
            HomeData.Item e = new HomeData.Item(); e.kind = HomeData.SCRIPT; e.script = "later " + m.made; e.at = m.at > 0 ? m.at : Math.min(end - M, now + H); e.end = end - 1;
            e.col = MetroIcons.app(c, m.pkg); e.title = "to " + m.who; e.sub = "\u201c" + m.text + "\u201d"; if (m.at == 0) { e.when = ""; e.side = m.when(); }
            e.own = new Options.Opts(); e.own.add("send now", new Runnable() { public void run() { go(c, m, true); } });
            e.clear = new Runnable() { public void run() { if (take(c, m)) Metro.toast(c, "Dropped"); } }; e.own.add("drop it", e.clear); e.own.add("copy", Options.copy(c, m.text));
            R.add(e);
        }
        return R;
    }
}
