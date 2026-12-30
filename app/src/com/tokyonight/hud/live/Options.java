package com.tokyonight.hud.live;

import android.content.Context;
import android.content.Intent;
import android.graphics.Canvas;
import android.graphics.RectF;
import android.net.Uri;
import android.text.TextPaint;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.Locale;

/**
 * What can be done about a thing on the home's thread, as words under it, the likeliest first: a message by what it says (a code, a
 * missed call, a chat, a link, an address, the app's own buttons), an event by where and when it is, a task, a bill, a timer, a figure.
 * What doesn't fit the line is behind "more". kind(), event() and fit() are pure (OptionsTest).
 */
final class Options {
    private Options() { }

    /** words and what they do, in order */
    static final class Opts {
        final ArrayList<String> word = new ArrayList<String>(); final ArrayList<Runnable> does = new ArrayList<Runnable>();
        void add(String w, Runnable r) { if (w != null && r != null && !w.trim().isEmpty() && !word.contains(w)) { word.add(w); does.add(r); } }
        int size() { return word.size(); }
    }

    // ================================================================ a notification

    static final int CODE = 0, MISSED = 1, TALK = 2, OTHER = 3;
    /** what a notification is about (pure) */
    static int kind(boolean code, boolean missed, boolean replies) { return code ? CODE : missed ? MISSED : replies ? TALK : OTHER; }

    /** who a missed call was from: the part that isn't "missed call" (pure) */
    static String caller(String title, String text) { return title.toLowerCase(Locale.ROOT).matches(".*(missed|verpasst|anruf|call).*") && !text.trim().isEmpty() ? text.trim() : title; }
    /** enough digits for a number (pure) */
    static boolean digits(String s) { return s.replaceAll("[^0-9]", "").length() >= 5; }

    static int index(String key) { for (int i = 0; i < Link.nKey.length; i++) if (Link.nKey[i].equals(key)) return i; return -1; }

    /** the notification with this key; ms: the home it is on */
    static Opts note(final MetroStart ms, final String key) {
        final Opts o = new Opts(); final Context c = ms.l; final int i = index(key); if (i < 0) return o;
        final String title = Moments.str(Link.nTitle, i), text = Moments.str(Link.nText, i), pkg = Moments.str(Link.nPkg, i), all = (title + "\n" + text).trim(), who = People.msgSender(i) != null ? People.msgSender(i) : title;
        final String code = OtpHelper.extract(title, text);
        final boolean replies = i < Link.nReply.length && Link.nReply[i], clear = i < Link.nClear.length && Link.nClear[i];
        int k = kind(code != null, HudFrame.isMissedCall(pkg, title, text), replies);
        if (k == CODE) o.add("copy " + code, new Runnable() { public void run() { OtpHelper.copySensitive(c, code); } });
        if (k == MISSED) {                                                                // the number, or (a name only) the call list, where a tap calls
            final String from = caller(title, text); Runnable call = digits(from) ? dial(c, from) : null;
            o.add("call back", call != null ? call : go1(c, new Intent(c, DialerAct.class).putExtra("tab", "recent")));
            o.add("text back", new Runnable() { public void run() { Metro.toast(c, Integrations.write(c, from, "I'll call you right back.")); } });
        }
        if (replies) o.add("reply", new Runnable() { public void run() { int j = index(key); if (j >= 0) HomeOne.replySheet(ms, j); } });
        final Mind.Info mi = Mind.of(i); if (mi != null && mi.plan != null) o.add(Mind.planLabel(mi).toLowerCase(Locale.getDefault()), new Runnable() { public void run() { Mind.addPlan(c, mi); } });
        final Object[] q = Quadrate.find(c, all);
        final ArrayList<String[]> named = Named.in(c, all);
        final String own = q == null ? NoteExtract.findAddress(all) : null, addr = q == null && own == null ? Named.pick(named, Named.PLACE) : own;
        if (q != null) o.add("map " + q[0], new Runnable() { public void run() { go(c, Quadrate.mapIntent(q)); } }); else if (addr != null) o.add("route", view(c, "geo:0,0?q=" + Uri.encode(addr)));
        final String[] link = LinkExtract.find(title, text); if (link != null) o.add(link[0].toLowerCase(Locale.ROOT), view(c, link[1]));
        final String tel = k == CODE || k == MISSED ? null : Named.pick(named, Named.PHONE), fly = Named.pick(named, Named.FLIGHT), mail = replies ? null : Named.pick(named, Named.MAIL);
        if (tel != null) o.add("call " + tel, dial(c, tel)); if (fly != null) o.add("flight " + fly, go1(c, Named.flight(fly))); if (mail != null) o.add("write to " + mail, go1(c, Named.mail(mail)));
        if (i < Link.nActT.length) for (int a = 0; a < Link.nActT[i].length; a++) {       // the app's own buttons
            final android.app.PendingIntent pi = a < Link.nActI[i].length ? Link.nActI[i][a] : null; final boolean read = MetroShade.markRead(Link.nActT[i][a]); if (pi == null) continue;
            o.add(Link.nActT[i][a].toLowerCase(Locale.getDefault()), new Runnable() { public void run() {
                try { Shade.sendPending(c, pi); if (read) Link.send(c, "dismiss", key, 0); } catch (Throwable t) { Metro.toast(c, "That button no longer works"); }
                soon(ms);
            } });
        }
        for (int a = 0; a < Link.sgKey.length; a++) if (Link.sgKey[a].equals(key)) {      // what Android suggests
            final android.app.PendingIntent pi = Link.sgDoes[a];
            o.add(Link.sgWord[a].toLowerCase(Locale.getDefault()), new Runnable() {
                public void run() {
                    try { Shade.sendPending(c, pi); } catch (Throwable t) { Metro.toast(c, "That suggestion no longer works"); }
                    soon(ms);
                }
            });
        }
        if (k != TALK) o.add("open", new Runnable() { public void run() { int j = index(key); if (j >= 0) ms.openNote(j); } });
        o.add("later", new Runnable() { public void run() { later(ms, key, who); } });
        if (clear) o.add(k == TALK ? "clear" : "dismiss", new Runnable() { public void run() { Link.send(c, "dismiss", key, 0); soon(ms); } });
        if (k == TALK) o.add("open", new Runnable() { public void run() { int j = index(key); if (j >= 0) ms.openNote(j); } });
        o.add("make it a task", new Runnable() { public void run() { Tasks.add(c, k0(title, text)); Metro.toast(c, "Task added"); soon(ms); } });
        if (Ask.on(c)) o.add("explain", new Runnable() { public void run() { c.startActivity(AskAct.open(c, "explain", all)); } });
        if (k == TALK) {
            o.add("mute for an hour", new Runnable() {
                public void run() {
                    Integrations.muteThread(c, pkg + "|" + title, 3600000L);
                    if (clear) Link.send(c, "dismiss", key, 0);
                    Metro.toast(c, "Quiet for an hour");
                    soon(ms);
                }
            });
            final boolean vip = Vip.is(c, title);
            o.add(vip ? "no longer marked" : "mark this person", new Runnable() {
                public void run() { Vip.toggle(c, title); Metro.toast(c, vip ? "No longer marked" : "Marked: " + title); soon(ms); }
            });
        }
        return o;
    }
    private static String k0(String title, String text) {
        String s = title.isEmpty() ? text : text.isEmpty() ? title : title + ": " + text;
        return s.length() > 90 ? s.substring(0, 89) + "\u2026" : s;
    }

    /** back in an hour, this evening, tomorrow, or at a place */
    private static void later(final MetroStart ms, final String key, String who) {
        final Context c = ms.l; final ArrayList<Object[]> T = Later.times(Calendar.getInstance()); final ArrayList<String> P = new ArrayList<String>(), W = new ArrayList<String>();
        for (Object[] t : T) W.add(t[0].equals("1 H") ? "in an hour" : t[0].toString().toLowerCase(Locale.ROOT));
        for (String p : new String[]{"home", "work"}) if (Places.place(c, p) != null || Places.wifiOf(c, p) != null) { P.add(p); W.add("when at " + p); }
        ms.l.glass().list("Later: " + who, "LATER", W.toArray(new String[0]), -1, new Glass.Pick() { public void on(int w) {
            int i = index(key); if (w < 0 || i < 0) return;
            if (w < T.size()) { int min = (Integer) T.get(w)[1]; if (Later.snooze(c, i, min)) Metro.toast(c, "Back at " + Day.hm(System.currentTimeMillis() + min * 60000L)); }
            else {
                String p = P.get(w - T.size());
                Later.add(c, p, Moments.str(Link.nPkg, i), Moments.str(Link.nApp, i), Moments.str(Link.nTitle, i), Moments.str(Link.nText, i));
                if (i < Link.nClear.length && Link.nClear[i]) Link.send(c, "dismiss", key, 0);
                Metro.toast(c, "Back when you are at " + p);
            }
            soon(ms);
        } }).show();
    }

    // ================================================================ a row of the day

    /** an event's words: join or route while it is ahead or on, what changes it, what readies you for it (pure) */
    static ArrayList<String> event(boolean link, boolean place, long toStart, long toEnd, boolean mine, boolean odds) {
        ArrayList<String> w = new ArrayList<String>(); boolean on = toStart <= 0 && toEnd > 0;
        if (toEnd <= 0) { w.add("open"); return w; }
        if (link) w.add(on || toStart <= 15 ? "join, quiet" : "join"); else if (place && !on) w.add("route");
        if (on && mine) w.add("15 min longer");
        if (!on && mine) w.add("move");
        if (!on && toStart > 20) w.add("alarm before");
        if (!on && toStart > 40) w.add("focus till then");
        if (odds) w.add("odds");
        if (link && place) w.add("route");
        w.add("open");
        return w;
    }

    static Opts item(final MetroStart ms, final HomeTimeline owner, final HomeData.Item e) {
        final Opts o = new Opts();
        final Context c = ms.l;
        final long now = System.currentTimeMillis();
        if (e.own != null) return e.own;
        if (e.note0 != null) return owner.about == null && owner.dayOff == 0 ? with(note(ms, e.note0), owner, e) : note(ms, e.note0);
        Opts r = Wont.sort(c, "o" + e.kind, item0(ms, owner, e, o, c, now));
        return owner.about == null && about(e.kind) ? with(r, owner, e) : r;
    }
    /** what the home can be about (Gather) */
    static boolean about(int kind) { return kind == HomeData.EVENT || kind == HomeData.TASK || kind == HomeData.PLAN || kind == HomeData.CALL || kind == HomeData.PARCEL || kind == HomeData.BILL; }
    private static Opts with(Opts o, final HomeTimeline tl, final HomeData.Item e) { o.add("all about it", new Runnable() { public void run() { tl.about(e); } }); return o; }
    private static Opts item0(final MetroStart ms, final HomeTimeline owner, final HomeData.Item e, final Opts o, final Context c, final long now) {
        switch (e.kind) {
            case HomeData.EVENT: {
                final String url = TimelineSwipe.meetingUrl(e); final boolean place = EventSheet.isPhysicalLoc(e.loc);
                if (e.invited && !e.allDay) o.add("what a yes costs", new Runnable() { public void run() { NewEvent.cost(ms, e); } });
                Twice.offer(ms, e, o);                                 // something else at the same time: the way out comes first
                for (final String w : event(url != null, place, (e.at - now) / 60000L, (e.end - now) / 60000L, e.id != 0, Odds.today.get(e.id) != null)) {
                    o.add(w.equals("odds") ? "odds " + Odds.say(Odds.today.get(e.id)) : w, w.equals("open") ? e.open : new Runnable() { public void run() {
                        if (w.equals("join")) go(c, new Intent(Intent.ACTION_VIEW, Uri.parse(url)));
                        else if (w.equals("join, quiet")) MeetingGuard.joinAndQuiet(c, e);
                        else if (w.equals("route")) go(c, new Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0?q=" + Uri.encode(e.loc.trim()))));
                        else if (w.equals("move")) owner.plain.move(e);
                        else if (w.equals("15 min longer")) { HomeDial d = HomeDial.last == null ? null : HomeDial.last.get(); if (d != null) d.doMove(e, e.at, e.end + 900000L); }
                        else if (w.equals("alarm before")) alarm(c, e.at - 15 * 60000L, e.title);
                        else if (w.equals("focus till then")) { focus(c, (int) Math.min(120, (e.at - System.currentTimeMillis()) / 60000L - 10)); soon(ms); }
                        else OddsView.show(e);
                    } });
                }
                return o;
            }
            case HomeData.TASK: case HomeData.PLAN:
                if (e.kind == HomeData.TASK) o.add(e.done ? "not done" : "done", e.open);
                if (!e.done) {
                    o.add("best hour", new Runnable() { public void run() { c.startActivity(AskAct.open(c, "text", "best hour for " + e.title)); } });
                    o.add("focus 25 min", new Runnable() { public void run() { focus(c, 25); soon(ms); } });
                    o.add("in an hour", new Runnable() { public void run() { TimelineSwipe.run(ms, owner, e, false); } });
                    o.add("tomorrow", new Runnable() { public void run() { TimelineSwipe.run(ms, owner, e, true); } });
                    if (e.kind == HomeData.PLAN) o.add("open", e.open);
                }
                return o;
            case HomeData.BILL: o.add("task for 18:00", new Runnable() {
                public void run() {
                    Tasks.add(c, e.title + (e.sub.isEmpty() ? "" : " " + e.sub), Math.max(now + 3600000L, HomeData.dayStart() + 18 * 3600000L));
                    Metro.toast(c, "Task added");
                    soon(ms);
                }
            });
            o.add("copy", copy(c, (e.title + " " + e.sub).trim()));
            break;
            case HomeData.CALL: o.add("call back", dial(c, e.loc));
            if (e.loc != null) {
                o.add("message", go1(c, new Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:" + e.loc))));
                o.add("task: call back", new Runnable() {
                    public void run() {
                        Tasks.add(c, "Call back " + e.title.replaceFirst("^(missed call|you called|call) ", ""));
                        Metro.toast(c, "Task added");
                        soon(ms);
                    }
                });
            }
            o.add("calls", e.open);
            if (Blocked.can(c, e.loc)) {
                boolean was = Blocked.is(c, e.loc);
                if (was || People.nameOf(c, e.loc) == null) o.add(was ? "unblock" : "block", Blocked.go(c, e.loc, !was));
            }
            return o;
            case HomeData.COOK: o.add("5 min more", new Runnable() { public void run() { TimelineSwipe.run(ms, owner, e, false); } });
            o.add("stop", new Runnable() { public void run() { Kitchen.cancel(c, (int) e.id); soon(ms); } });
            o.add("open", e.open);
            return o;
            case HomeData.LEAVE: o.add("alarm then", alarm1(c, e.at, e.title)); break;
            case HomeData.TRANSIT: if (e.at - now > 6 * 60000L) o.add("alarm 5 min before", alarm1(c, e.at - 5 * 60000L, e.title)); o.add("copy", copy(c, e.title + " " + Day.hm(e.at))); break;
            case HomeData.SUN: case HomeData.RAIN: case HomeData.PASS: case HomeData.AURORA: if (e.at - now > 20 * 60000L) o.add("alarm before", alarm1(c, e.at - 15 * 60000L, e.title));
            if (e.kind != HomeData.RAIN) o.add("plan it", new Runnable() { public void run() { NewEvent.show(ms, owner, e.at); } });
            break;
            case HomeData.SEC: o.add("fix", e.open); o.add("later", snooze(ms, owner, e)); return o;
            case HomeData.LOG: o.add("copy", copy(c, e.title + " " + Day.hm(e.at))); break;
            case HomeData.FOCUS: o.add("end it", e.open); return o;
            default:
        }
        o.add("open", e.open); if (!HomeData.slim(e.kind)) o.add("later", snooze(ms, owner, e)); return o;
    }

    // ================================================================ a figure that needs you

    static Opts row(final MetroStart ms, final HomeView owner, final HomeData.Row r) {
        final Opts o = new Opts();
        final Context c = ms.l;
        final android.content.SharedPreferences sp = Prefs.of(c);
        final int view = HomeViews.of(c);
        if (Said.is(r.key)) return Said.options(ms, r);
        if (r.key.equals("lasts")) return LastUntil.options(ms, HudBus.data);
        if (r.key.equals("chats")) {
            int newest = -1; for (int i = 0; i < Link.nKey.length; i++) if (HomeData.feedWorthy(i) && HomeData.comms(i) && (newest < 0 || Link.nWhen[i] > Link.nWhen[newest])) newest = i;
            if (newest >= 0) {
                final String k = Link.nKey[newest];
                if (newest < Link.nReply.length && Link.nReply[newest]) o.add("reply to " + short0(Moments.str(Link.nTitle, newest)), new Runnable() {
                    public void run() { int j = index(k); if (j >= 0) HomeOne.replySheet(ms, j); }
                });
            }
            o.add("all of them", new Runnable() { public void run() { ms.l.openPanel(); } });
        } else if (r.key.equals("cell") || r.key.equals("charging") || r.key.equals("battery")) { o.add("last until", new Runnable() { public void run() { LastUntil.ask(ms); } }); o.add("battery saver", go1(c, new Intent(android.provider.Settings.ACTION_BATTERY_SAVER_SETTINGS))); }
        else if (r.key.equals("due")) o.add("new task", new Runnable() {
            public void run() {
                HomeDial d = HomeDial.last == null ? null : HomeDial.last.get();
                if (d != null) d.openSchedAt((System.currentTimeMillis() + 3600000L) / 900000L * 900000L);
            }
        });
        else if (r.key.equals("rain")) { long[] n = Sky.rain; if (n != null && n[0] > System.currentTimeMillis() + 20 * 60000L) o.add("alarm before", alarm1(c, n[0] - 15 * 60000L, "rain")); }
        o.add(r.alert && r.key.equals("sec") ? "fix" : "open", r.open);
        o.add("later", new Runnable() { public void run() { HomeMenu.snoozeMenu(ms, owner, r.key, r.value, r.label()); } });
        if (Ask.on(c)) o.add("ask why", new Runnable() { public void run() { c.startActivity(AskAct.open(c, "explain", r.label() + ": " + r.value + (r.right.isEmpty() ? "" : ", " + r.right))); } });
        o.add("pin, hide", new Runnable() { public void run() { HomeMenu.row(ms, owner, r, view); } }); return o;
    }
    private static String short0(String s) { s = s.trim(); int sp = s.indexOf(' '); return sp > 2 && sp < 14 ? s.substring(0, sp) : s.length() > 14 ? s.substring(0, 13) + "\u2026" : s; }

    // ================================================================ on the line

    /** how many words of these widths fit a line so wide, the last place kept for "more" when not all do (pure) */
    static int fit(float[] w, float gap, float more, float room) {
        float x = 0; int n = 0; for (float a : w) x += a + (x > 0 ? gap : 0); if (x <= room) return w.length;
        x = 0; while (n < w.length && x + w[n] + gap + more <= room) { x += w[n] + gap; n++; } return n;
    }

    /** the words from x along a line; hits: {RectF, Runnable, false} are added, where a finger does what; more1: what "more" does */
    static void draw(Canvas c, TextPaint tp, final MetroStart ms, final String title, final Opts o, float x, float base, float room, float size, int first, int rest, int alpha, float dp, ArrayList<Object[]> hits, Runnable more1) {
        tp.setTypeface(MetroShade.regular);
        tp.setTextSize(size);
        tp.setTextAlign(android.graphics.Paint.Align.LEFT);
        float gap = 22 * dp;
        float[] w = new float[o.size()];
        for (int i = 0; i < w.length; i++) w[i] = tp.measureText(o.word.get(i));
        final int n = Math.min(4, fit(w, gap, tp.measureText("more"), room)); boolean more = n < w.length; float at = x;
        for (int i = 0; i < n + (more ? 1 : 0); i++) {
            String s = i < n ? o.word.get(i) : "more"; float sw = tp.measureText(s); tp.setColor(HomeTimeline.withA(i == 0 ? first : rest, alpha)); c.drawText(s, at, base, tp);
            Runnable r = i < n ? o.does.get(i) : more1 != null ? more1 : new Runnable() { public void run() { list(ms, title, o, n); } };
            hits.add(new Object[]{new RectF(at - gap / 2, base - 26 * dp, at + sw + gap / 2, base + 14 * dp), r, false}); at += sw + gap;
        }
    }

    static final int SOME = 5, STEP = 34;
    /** how many rows they take one under the other: the first few and "more", or (every) all */
    static int rows(Opts o, boolean every) { return every || o.size() <= SOME + 1 ? o.size() : SOME + 1; }
    /** one under the other, each STEP high, from top: what hangs off the thread (DayThread.Tree). grow: how much of it is out */
    static void down(Canvas c, TextPaint tp, Opts o, boolean every, float x, float top, float room, float size, float k, int first, int rest, int alpha, float grow, float dp, ArrayList<Object[]> hits, Runnable all) {
        int n = rows(o, every); tp.setTypeface(MetroShade.regular); tp.setTextSize(size); tp.setTextAlign(android.graphics.Paint.Align.LEFT);
        for (int i = 0; i < n; i++) {
            boolean more = n < o.size() && i == n - 1;
            float mid = top + (i + 0.5f) * STEP * k * dp, a = Math.max(0, Math.min(1, grow * (n + 1) - i));
            tp.setColor(HomeTimeline.withA(i == 0 ? first : more ? Metro.DIM : rest, Math.round(alpha * a)));
            c.drawText(Metro.shrink(tp, more ? o.size() - i + " more" : o.word.get(i), room), x, Metro.mid(tp, mid), tp);
            hits.add(new Object[]{new RectF(0, mid - STEP / 2f * k * dp, x + room, mid + STEP / 2f * k * dp), more ? all : o.does.get(i), false});
        }
    }

    private static void list(MetroStart ms, String title, final Opts o, final int from) {
        ms.l.glass().list(title, "MORE", o.word.subList(from, o.size()).toArray(new String[0]), -1, new Glass.Pick() { public void on(int w) { if (w >= 0) o.does.get(from + w).run(); } }).show();
    }

    // ================================================================ what they do

    private static void soon(final MetroStart ms) { ms.view.postDelayed(new Runnable() { public void run() { if (ms.homeView != null) ms.homeView.refresh(true); } }, 600); }
    static void go(Context c, Intent i) { try { c.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); } catch (Throwable t) { Metro.toast(c, "No app for that"); } }
    private static Runnable go1(final Context c, final Intent i) { return new Runnable() { public void run() { go(c, i); } }; }
    private static Runnable view(Context c, String uri) { return go1(c, new Intent(Intent.ACTION_VIEW, Uri.parse(uri))); }
    private static Runnable dial(Context c, String num) {
        String n = num == null ? "" : Integrations.cleanPhone(num);
        return n == null || n.isEmpty() ? null : go1(c, new Intent(Intent.ACTION_DIAL, Uri.parse("tel:" + Uri.encode(n))));
    }
    static Runnable copy(final Context c, final String s) {
        return new Runnable() {
            public void run() {
                ((android.content.ClipboardManager) c.getSystemService(Context.CLIPBOARD_SERVICE)).setPrimaryClip(android.content.ClipData.newPlainText("TN-HUD", s));
                Metro.toast(c, "Copied");
            }
        };
    }
    private static Runnable snooze(final MetroStart ms, final HomeView owner, final HomeData.Item e) {
        return new Runnable() { public void run() { HomeMenu.snoozeMenu(ms, owner, "it:" + HomeSeen.key(e), e.sub, e.title); } };
    }
    static void focus(Context c, int min) {
        Metro.toast(c, FocusTimer.start(c, Math.max(5, min)) ? "Focus until " + Day.hm(FocusTimer.until(c)) : "Focus needs the Do Not Disturb permission");
    }
    private static Runnable alarm1(final Context c, final long t, final String s) { return new Runnable() { public void run() { alarm(c, t, s); } }; }

    /** an alarm in the clock app, today or tomorrow */
    static void alarm(Context c, long t, String what) {
        Calendar k = Calendar.getInstance(); k.setTimeInMillis(t);
        try {
            c.startActivity(new Intent(android.provider.AlarmClock.ACTION_SET_ALARM).putExtra(android.provider.AlarmClock.EXTRA_HOUR, k.get(Calendar.HOUR_OF_DAY)).putExtra(android.provider.AlarmClock.EXTRA_MINUTES, k.get(Calendar.MINUTE)).putExtra(android.provider.AlarmClock.EXTRA_MESSAGE, what).putExtra(android.provider.AlarmClock.EXTRA_SKIP_UI, true).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            Metro.toast(c, "Alarm at " + Day.hm(t));
        }
        catch (Throwable e) { Metro.toast(c, "No clock app"); }
    }
}
