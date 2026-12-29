package com.tokyonight.hud.live;

import android.content.Context;
import android.content.Intent;
import android.net.Uri;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Locale;

/**
 * A home for one thing: everything on the phone that has to do with an event, a message, a task, a parcel or a call, as rows of the thread
 * in place of the day (HomeTimeline.about). For an event: when to leave and the way there, the weather then, who is coming, what they wrote
 * last and how to reach them, tickets, files, notes, tasks and mails that name it, the apps used the last time, the way home. The words that
 * stand for it are the names of people and places in it and the rarer words of its title. Worked out once on a worker thread when it is
 * opened, from what the phone already holds; nothing is asked of any server. words(), names() and match() are pure (GatherTest).
 */
final class Gather {
    private Gather() { }

    static final class About {
        HomeData.Item of;
        ArrayList<HomeData.Item> rows = new ArrayList<HomeData.Item>();
        boolean looking = true;
        long at = System.currentTimeMillis();
        int links = Link.nKey.length;
    }

    // ================================================================ what stands for it (pure)

    private static final HashSet<String> COMMON = new HashSet<String>(Arrays.asList(("the and for with from this that your you are was has have not can will about into over out our his her its but all any new now then when what who where why how at in on of to is it a an or by as be we i he she they me my us do no so up "
            + "der die das und mit von f\u00fcr bei beim zum zur ein eine einen im am an auf aus nach ist nicht wir ich du er sie es oder den dem des dein mein uhr heute morgen "
            + "today tomorrow meeting call lunch dinner breakfast coffee drinks party appointment termin treffen essen fr\u00fchst\u00fcck mittagessen abendessen kaffee review weekly daily sync catch team time check task message missed open reply please thanks danke bitte still seven").split(" ")));

    /** the words of a title worth looking for: not the common ones, no numbers, three letters or more, the longest first */
    static ArrayList<String> words(String s) {
        ArrayList<String> L = new ArrayList<String>(); if (s == null) return L;
        for (String w : s.toLowerCase(Locale.ROOT).split("[^\\p{L}\\p{N}]+")) if (w.length() > 2 && !COMMON.contains(w) && !w.matches(".*\\d.*") && !L.contains(w)) L.add(w);
        Collections.sort(L, new Comparator<String>() { public int compare(String a, String b) { return b.length() - a.length(); } }); return L;
    }

    /** the people in it: first names of who is invited, and words of the title that are names of someone who writes to you. known: names, lower case */
    static ArrayList<String> names(String title, java.util.Collection<String> invited, java.util.Collection<String> known) {
        ArrayList<String> L = new ArrayList<String>();
        HashSet<String> first = new HashSet<String>();
        for (String k : known) { String f = k.trim().split("[\\s,]+")[0].toLowerCase(Locale.ROOT); if (f.length() > 1) first.add(f); }
        for (String w : (title == null ? "" : title).split("[^\\p{L}]+")) { String l = w.toLowerCase(Locale.ROOT); if (first.contains(l) && !COMMON.contains(l) && !L.contains(l)) L.add(l); }
        for (String i : invited) {
            String f = (i.indexOf('@') > 0 ? i.substring(0, i.indexOf('@')).split("[._-]")[0] : i.trim().split("[\\s,]+")[0]).toLowerCase(Locale.ROOT);
            if (f.length() > 1 && !L.contains(f) && L.size() < 5) L.add(f);
        }
        return L;
    }

    /** how well a text goes with it: 2 for a person as its sender, 1 for each of its words as a whole word or the start of one (four letters or more), 0 for none */
    static int match(String from, String text, java.util.Collection<String> names, java.util.Collection<String> words) {
        int n = 0;
        HashSet<String> f = new HashSet<String>(Arrays.asList(from.toLowerCase(Locale.ROOT).split("[^\\p{L}\\p{N}]+"))), all = new HashSet<String>(Arrays.asList(text.toLowerCase(Locale.ROOT).split("[^\\p{L}\\p{N}]+")));
        for (String x : names) if (f.contains(x)) { n += 2; break; } else if (all.contains(x)) n++;
        all.addAll(f); for (String w : words) for (String t : all) if (t.equals(w) || w.length() > 3 && t.startsWith(w)) { n++; break; } return n;
    }

    // ================================================================ gathering

    static HomeData.Item row(String when, long at, String title, String sub, int col) {
        HomeData.Item i = new HomeData.Item();
        i.kind = HomeData.FOUND;
        i.at = at;
        i.when = when;
        i.side = "";
        i.title = title;
        i.sub = sub == null ? "" : sub;
        i.col = col;
        i.own = new Options.Opts();
        return i;
    }
    static String when(long t, long now) {
        if (t <= 0) return "";
        long day = HomeData.dayStart();
        return t >= day && t < day + 86400000L ? Day.hm(t) : new java.text.SimpleDateFormat(Math.abs(t - now) < 6 * 86400000L ? "EEE" : "d MMM", Locale.UK).format(new java.util.Date(t));
    }

    /** begins to gather; done runs on the view's thread each time there is more */
    static About start(final MetroStart ms, final HomeTimeline tl, final HomeData.Item e, final Runnable done) {
        final About a = new About();
        a.of = e;
        final ArrayList<HomeData.Item> day = new ArrayList<HomeData.Item>(tl.items);
        final HudRenderer.Data d = HudBus.data;
        final Context c = ms.l;
        final boolean photo = Around.IS.equals(e.script);
        a.rows = photo ? new ArrayList<HomeData.Item>(Collections.singletonList(e)) : near(ms, e, day, d);
        Bg.thread(new Runnable() { public void run() {
            ArrayList<HomeData.Item> more = new ArrayList<HomeData.Item>(); try { more = photo ? Around.rows(c, e) : far(ms, e, d, a.rows); } catch (Throwable t) { Incidents.fail(c, "gather", t); }
            final ArrayList<HomeData.Item> R = more; tl.post(new Runnable() { public void run() { a.rows = R; a.looking = false; done.run(); } });
        } }, "tnhud-gather").start();
        return a;
    }

    /** at once: when to leave, the thing itself, the weather then */
    private static ArrayList<HomeData.Item> near(MetroStart ms, HomeData.Item e, ArrayList<HomeData.Item> day, HudRenderer.Data d) {
        ArrayList<HomeData.Item> R = new ArrayList<HomeData.Item>(); final Context c = ms.l; boolean leave = false; long now = System.currentTimeMillis();
        if (e.kind == HomeData.EVENT) for (HomeData.Item x : day) if (x.kind == HomeData.LEAVE && x.at < e.at && x.at > e.at - 3 * 3600000L) { R.add(x); leave = true; }
        if (!leave && e.kind == HomeData.EVENT && e.at > now && EventSheet.isPhysicalLoc(e.loc)) {
            HomeData.Item w = row("", e.at - 1, "the way there", e.loc.trim(), 0);
            w.own.add("route", route(c, e.loc));
            w.own.add("map", OverThread.go(c, new Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0?q=" + Uri.encode(e.loc.trim())))));
            R.add(w);
        }
        R.add(e);
        int h = e.at > now && !e.allDay ? HomeOne.hourAt(d, e.at) : -1;
        if (h >= 0) {
            int pop = HomeOne.popAt(d, e.at);
            R.add(plain(row(Day.hm(e.at), e.at + 1, Math.round(d.hrTemp[h]) + "\u00b0" + (pop >= 20 ? ", rain " + pop + " %" : ", dry") + " then", "", 0), HomeViews.app(c, "com.sec.android.daemonapp")));
        }
        return R;
    }
    private static HomeData.Item plain(HomeData.Item i, Runnable open) { i.open = open; i.own = null; return i; }
    private static Runnable route(Context c, String to) { return OverThread.go(c, new Intent(Intent.ACTION_VIEW, Uri.parse("google.navigation:q=" + Uri.encode(to.trim())))); }

    /** blocking: people, messages, everything that names it, the apps of last time, the way home */
    private static ArrayList<HomeData.Item> far(final MetroStart ms, final HomeData.Item e, HudRenderer.Data d, ArrayList<HomeData.Item> R0) {
        final Context c = ms.l; final long now = System.currentTimeMillis(); ArrayList<HomeData.Item> R = new ArrayList<HomeData.Item>(R0);
        String[] cost = e.kind == HomeData.EVENT && !e.allDay && e.at > now ? Toll.of(c, e.title, e.loc, e.at, e.end) : null;
        if (cost != null) { HomeData.Item i = row("", e.at + 2, cost[0], cost[1], 0); i.own = null; R.add(i); }
        ArrayList<String> known = new ArrayList<String>();
        synchronized (People.class) { for (String k : People.msgs(c).keySet()) known.add(k.substring(0, Math.max(0, k.indexOf('\u0001')))); }
        for (String t : Link.nTitle) if (t != null) known.add(People.sender(t));
        int own = Options.index(e.note0); String about = e.title + " " + (own >= 0 ? Moments.str(Link.nText, own) : e.kind == HomeData.EVENT ? "" : e.sub);
        ArrayList<String> names = names(about, e.kind == HomeData.EVENT ? EventSheet.attendees(c, e.id) : new ArrayList<String>(), known), words = words(about + " " + (e.loc == null || !EventSheet.isPhysicalLoc(e.loc) || e.kind == HomeData.CALL ? "" : e.loc.split(",")[0]));
        words.removeAll(names);
        while (words.size() > 6) words.remove(words.size() - 1);
        HashSet<String> had = new HashSet<String>(); had.add(e.title.toLowerCase(Locale.ROOT)); if (e.note0 != null) had.add(e.note0);

        // what waits from them, with its own options
        for (int i = 0; i < Link.nKey.length; i++) { String key = Link.nKey[i], t = Moments.str(Link.nTitle, i), x = Moments.str(Link.nText, i); if (had.contains(key) || i >= Link.nClear.length || !Link.nClear[i] || match(t, x, names, words) == 0) continue;
            HomeData.Item n = row(when(Link.nWhen[i], now), Link.nWhen[i], t, x, MetroIcons.app(c, Link.nPkg[i])); n.kind = HomeData.CHAT; n.note0 = key; n.own = null; had.add(key); had.add((t + x).toLowerCase(Locale.ROOT)); R.add(n); if (R.size() > 9) break; }
        // the people
        for (String n : names) {
            final String[] p = People.person(c, n);
            if (p == null) continue;
            final Uri u = Uri.withAppendedPath(android.provider.ContactsContract.Contacts.CONTENT_LOOKUP_URI, Uri.encode(p[0]));
            long last = 0;
            String app = "";
            for (People.Seen s : People.seenOf(c, p[1]).values()) if (s.last > last) { last = s.last; app = s.app; }
            HomeData.Item i = row("", now, p[1], last == 0 ? "" : "wrote " + People.ago(now - last) + (app == null || app.isEmpty() ? "" : ", " + app), 0); final String num = number(c, p[0]);
            if (num != null) {
                i.own.add("call", OverThread.go(c, new Intent(Intent.ACTION_DIAL, Uri.parse("tel:" + Uri.encode(num)))));
                i.own.add("message", new Runnable() { public void run() { Metro.toast(c, Integrations.write(c, num, "")); } });
                if (e.kind == HomeData.EVENT && e.at > now) i.own.add("say when you leave", new Runnable() {
                    public void run() { Metro.toast(c, Integrations.write(c, num, "Leaving now, see you at " + Day.hm(e.at) + ".")); }
                });
            }
            i.own.add("all about them", new Runnable() { public void run() { People.open(c, u); } }); R.add(i);
        }
        // tickets and saved codes
        for (final String[] q : QrWallet.load(c)) if (match("", q[0] + " " + q[1], names, words) > 0) {
            HomeData.Item i = row("", now, "ticket: " + q[0], "", 0);
            i.own.add("show the code", new Runnable() { public void run() { QrWallet.showCard(c, q[0], q[1]); } });
            R.add(i);
        }
        // files, by the rarest word
        if (!words.isEmpty()) try {
            int k = 0;
            for (final Downloads.Entry f : Downloads.recent(c, words.get(0), 2)) {
                HomeData.Item i = row(when(f.modified < 100000000000L ? f.modified * 1000 : f.modified, now), now, f.name, "file, " + Downloads.humanSize(f.size), 0);
                i.own.add("open", new Runnable() { public void run() { Downloads.open(c, f); } });
                R.add(i);
                if (++k == 2) break;
            }
        } catch (Throwable t) {
            Incidents.fail(c, "gather files", t);
        }
        // what came this week
        HashMap<String, Integer> per = new HashMap<String, Integer>(); int k = 0;
        for (String q : both(names, words)) for (final String[] n : NoteLog.find(c, q, 12)) {
            if (k >= 4 || match(n[2], n[3], names, words) == 0 || !had.add((n[2] + n[3]).toLowerCase(Locale.ROOT)) || n[3].isEmpty()) continue;
            Integer of = per.get(n[2]);
            if (of != null && of >= 2) continue;
            per.put(n[2], of == null ? 1 : of + 1);
            long t = Long.parseLong(n[0]);
            k++;
            HomeData.Item i = row(when(t, now), t, n[2].isEmpty() ? n[1] : n[2], n[3], 0);
            for (final HudLauncher.App b : new ArrayList<HudLauncher.App>(ms.l.apps)) if (b.label.equalsIgnoreCase(n[1])) {
                i.own.add("open " + b.label, new Runnable() { public void run() { ms.l.launch(b); } });
                break;
            }
            i.own.add("copy", new Runnable() { public void run() { Options.copy(c, n[3]).run(); } });
            R.add(i);
        }
        // everything else that names it: tasks, notes, other events, parcels, trips, the vault
        String q = e.title + " " + android.text.TextUtils.join(" ", names); int m = 0; boolean cold = Rag.cold();
        for (RagIndex.Hit h : Rag.related(c, q, 14)) {
            final RagIndex.Doc x = h.doc;
            if (m >= 5 || Arrays.asList("notifications", "contacts", "apps", "log", "learnt", "music", "shopping").contains(x.src) || match("", x.title + " " + x.text, names, words) == 0 || x.src.equals("calendar") && x.when == e.at || !had.add((x.src + x.title).toLowerCase(Locale.ROOT))) continue;
            m++;
            HomeData.Item i = row(x.when > 0 ? when(x.when, now) : "", x.when > 0 ? x.when : now, Rag.oneLine(x.title, 80), Rag.label(x.src) + (x.text.isEmpty() ? "" : ": " + Rag.oneLine(x.text, 160)), 0);
            i.own.add("copy", new Runnable() { public void run() { Options.copy(c, (x.title + "\n" + x.text).trim()).run(); } });
            if (Ask.on(c)) i.own.add("ask about it", OverThread.go(c, AskAct.open(c, "explain", x.title + "\n" + x.text))); R.add(i);
        }
        if (cold) Rag.release();                                    // it was not in memory before: it isn't kept for this
        // what you had open the last time
        if (e.kind == HomeData.EVENT && e.end > e.at) for (int w = 1; w < 10; w++) {
            long a = HomeData.dayAt(-w);
            HomeData.Item was = null;
            for (HomeData.Item x : HomeData.eventsOn(c, a)) if (!x.allDay && x.title.equalsIgnoreCase(e.title)) was = x;
            if (was == null) continue;
            ArrayList<String> apps = Kin.during(c, was.at - 600000L, was.end);
            if (apps.isEmpty()) break;
            HomeData.Item i = row("", now, "apps from " + when(was.at, now), "what you used the last time", 0);
            for (String s : apps) {
                final HudLauncher.App b = ms.byPkg(s);
                if (b != null) i.own.add(b.label, new Runnable() { public void run() { ms.l.launch(b); } });
            }
            if (i.own.size() > 0) R.add(i);
            break;
        }
        final double[] home = e.kind == HomeData.EVENT && EventSheet.isPhysicalLoc(e.loc) ? Places.near(c, "home", Places.fix) : null;
        if (home != null) {
            HomeData.Item i = row(Day.hm(e.end > e.at ? e.end : e.at), e.end, "home again", "", 0);
            i.own.add("by tram or bus", OverThread.go(c, new Intent(Intent.ACTION_VIEW, Uri.parse("https://www.google.com/maps/dir/?api=1&travelmode=transit&destination=" + home[0] + "," + home[1]))));
            i.own.add("route", route(c, home[0] + "," + home[1]));
            R.add(i);
        }
        return R;
    }
    private static ArrayList<String> both(ArrayList<String> a, ArrayList<String> b) { ArrayList<String> L = new ArrayList<String>(a); L.addAll(b); return L; }

    private static String number(Context c, String lookup) {
        if (c.checkSelfPermission("android.permission.READ_CONTACTS") != 0) return null; android.database.Cursor q = null;
        try {
            q = c.getContentResolver().query(android.provider.ContactsContract.CommonDataKinds.Phone.CONTENT_URI, new String[]{android.provider.ContactsContract.CommonDataKinds.Phone.NUMBER}, "lookup=?", new String[]{lookup}, "is_super_primary DESC");
            return q != null && q.moveToFirst() ? q.getString(0) : null;
        }
        catch (Throwable t) { return null; } finally { if (q != null) q.close(); }
    }
}
