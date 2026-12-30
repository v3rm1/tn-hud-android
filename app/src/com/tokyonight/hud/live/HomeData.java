package com.tokyonight.hud.live;

import android.content.ContentUris;
import android.content.Context;
import android.content.Intent;
import android.database.Cursor;
import android.provider.CalendarContract;
import android.provider.CallLog;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.Comparator;
import java.util.Locale;

/**
 * What the two home screens show, as data. The timeline (HomeTimeline) is the day in time order: the calendar, the tasks and
 * bills, the sun and the rain, the conversations waiting, the day's calls; items carry what a tap opens and what clearing them
 * does. The terminal (HomeTerminal) is a list of rows, each a key, a value, a sparkline and, opened, its detail lines. Both
 * are built from what the rest of the app already knows (Link, Ops, Sky, Bills, the calendar and call log providers).
 */
final class HomeData {
    private HomeData() { }

    static final int EVENT = 0, TASK = 1, BILL = 2, RAIN = 3, SUN = 4, CHAT = 5, CALL = 6;
    static final int WX = 7, AURORA = 8, PASS = 9, TRANSIT = 10, SEC = 11, LOG = 12, FOCUS = 13;   // the world, ops and focus views' own kinds
    static final int LEAVE = 14, PLAN = 15;                       // DayPlan's: when to leave, a task fitted into a free gap (a ghost card)
    static final int PARCEL = 20;                                 // a parcel's delivery window today (Parcels)
    static final int COOK = 21;                                   // a running kitchen timer, dinner step, or ferment check (Kitchen.cues)
    static final int MOMENT = 19;                                 // a moment worth it now (the pivots' tiles: film recipe, photo assignment, peaks, skyline, golden hour)

    static final int LIVE = 23;                                   // something on its way, at the time it arrives (Live)
    static final int LATER = 24;                                  // a notification you put off, at the time it comes back (Snoozed)
    static final int SCRIPT = 25;                                 // a row a script in Termux put there (CtlDo)
    static final int GUESS = 26;                                  // what the forecast expects (Ghosts)
    static final int FOUND = 22;                                  // something that belongs to the thing the home is about (Gather)

    /** a slim line on the timeline (no card): the sun and the rain, the hours, the sky, the log */
    static boolean slim(int kind) { return kind == SUN || kind == RAIN || kind == AURORA || kind == PASS || kind == LOG || kind == LEAVE || kind == MOMENT; }
    static final int RED = 0xFFF7768E, ORANGE = 0xFFFF9E64, GREEN = 0xFF9ECE6A, YELLOW = 0xFFE0AF68, BLUE = 0xFF7AA2F7, CYAN = 0xFF7DCFFF, VIOLET = 0xFFBB9AF7;

    /** a moment of the day: its time, what it is, and what a tap and a clear do (either may be null) */
    static final class Item {
        long at; int kind; String title = "", sub = ""; int col; boolean done, due;
        long end, deadline, by; String loc; boolean allDay;           // an event's end, place and all-day flag; a task's deadline (0: none), and by when one laid into the day must be done
        long likely;                                              // when an event is usually over, where that is known and differs (Lengths); 0
        /** when it lets go of you: the later of planned and usual */
        long till() { return Math.max(end, likely); }
        long id;                                                  // an event's calendar id (0: not an event)
        String note; int noteCol;                                 // what a delay or a move does to it (Knock), or null
        String line() { return note == null ? sub : note + (sub.isEmpty() ? "" : " \u00b7 " + sub); }
        Runnable open, clear;
        String note0;                                             // a conversation's notification key
        String script;                                            // the name a script gave its row
        boolean invited;                                          // an invitation not answered yet
        String as;                                                // stands in for the row with this key (After)
        float sure = 1;                                           // how likely a guess is
        String when, side; Options.Opts own;                      // said by the thread and at the right in place of the time and how long until; its own options
    }

    /** a row of the terminal: key, value, right-hand note, a sparkline, and detail lines {text, Runnable or null} */
    static final class Row {
        String key, value = "", right = ""; int col = Metro.TEXT; boolean alert; float[] spark;
        int sure = -1;                                            // how certain the value is (Sure), -1: by its key
        float[] cone;                                             // the charge's next day (Sure.cone), drawn in place of the sparkline
        final ArrayList<Object[]> detail = new ArrayList<Object[]>();
        Runnable open;
        String shown;                                             // the key as shown, when it differs (a departure's line)
        boolean stage;                                            // what the phone is doing now (Stage): leads the dock
        String reason;                                            // the words of the rule that made a moment (Compose.reason), for the row menu's why
        float score = -1;                                         // a moment's rule (Compose) when it was made, for the ranking; -1 for a standing row
        String[] keys; Runnable[] keyRun;                         // buttons at the row's right (music): they act at once, also on the lock
        Row(String key) { this.key = key; }
        String label() { return shown != null ? shown : key; }
    }

    /** running kitchen timers, dinner steps and ferment checks due in the next 12 hours, as timeline cards */
    static ArrayList<Item> cookItems(final Context c) {
        ArrayList<Item> out = new ArrayList<Item>();
        long now = System.currentTimeMillis();
        try {
            for (String[] f : Kitchen.cues(c)) {
                long at = Long.parseLong(f[1]);
                if (at < now - 1000L || at > now + 12 * 3600000L) continue;
                int id = Integer.parseInt(f[0]);
                String kind = f[2], label = f[3].replaceFirst("^fer#\\d+ ", "");
                Item it = new Item();
                it.kind = COOK; it.id = id; it.at = at; it.due = at - now < 5 * 60000L;
                it.col = "timer".equals(kind) ? CYAN : "step".equals(kind) ? GREEN : VIOLET;
                long left = Math.max(0, (at - now + 30000) / 60000);
                it.title = label;
                it.sub = (left == 0 ? "due now" : "in " + left + " min") + " \u00b7 " + kind;
                final boolean fer = "ferment".equals(kind);
                it.open = new Runnable() {
                    public void run() {
                        try {
                            c.startActivity(new Intent(c, fer ? FermentAct.class : KitchenAct.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                        } catch (Throwable ignored) { }
                    }
                };
                final int cid = id;
                it.clear = new Runnable() { public void run() { Kitchen.cancel(c, cid); } };
                out.add(it);
            }
        } catch (Throwable ignored) { }
        return out;
    }

    /** A notification worth a line on the home: conversations always, otherwise only notifications you can clear from apps. Status the
     *  phone keeps up (charging, "1 more notification", wireless debugging, a VPN connected, Termux's session count) is
     *  from System UI or Android itself, or can't be cleared; it filled the rows with no news. The pull-down
     *  still lists everything. */
    static boolean feedWorthy(int i) {
        if (i < Link.nConv.length && Link.nConv[i]) return true;
        String pkg = i < Link.nPkg.length && Link.nPkg[i] != null ? Link.nPkg[i] : "";
        if (pkg.equals("android") || pkg.equals("com.android.systemui") || pkg.startsWith("com.samsung.android.app.smartcapture")) return false;
        return i < Link.nClear.length && Link.nClear[i];
    }

    /** genuine messaging, mail, and call apps */
    static final java.util.HashSet<String> COMMS = new java.util.HashSet<String>(java.util.Arrays.asList(
            "com.whatsapp", "com.whatsapp.w4b", "org.telegram.messenger", "org.telegram.messenger.web",
            "org.thoughtcrime.securesms", "com.facebook.orca", "com.discord", "com.microsoft.teams",
            "com.microsoft.office.outlook", "com.google.android.gm", "ch.protonmail.android",
            "com.google.android.apps.messaging", "com.samsung.android.messaging",
            "com.samsung.android.dialer", "com.samsung.android.incallui", "com.android.server.telecom",
            "com.slack", "com.samsung.android.email.provider", "com.google.android.dialer"));

    /** social apps that only count as chat when the notification is an actual inline-reply DM */
    static final java.util.HashSet<String> DM_ONLY = new java.util.HashSet<String>(java.util.Arrays.asList(
            "com.instagram.android", "com.instagram.barcelona", "com.linkedin.android", "com.reddit.frontpage"));

    static boolean comms(int i) {
        String pkg = i < Link.nPkg.length && Link.nPkg[i] != null ? Link.nPkg[i] : "";
        if (pkg.isEmpty()) return false;
        if (COMMS.contains(pkg)) return true;
        boolean hasReply = i < Link.nReply.length && Link.nReply[i];
        if (DM_ONLY.contains(pkg)) return hasReply;
        // exclude ride/bank/weather/social-feed apps that abuse Android's conversation flag
        if (pkg.contains("uber") || pkg.contains("revolut") || pkg.contains("weather") || pkg.contains("wetter")
                || pkg.equals("com.facebook.katana") || pkg.contains("bank") || pkg.contains("delivery")
                || pkg.contains("bolt") || pkg.contains("wolt") || pkg.contains("lieferando")) return false;
        return hasReply;
    }

    static volatile long[] dayC = {0, 0, 0};                      // today's midnight, the next, when read (asked many times a frame; read again each minute for a zone change)

    /** local midnight n calendar days from today's: a day is 23 or 25 hours when the clocks change, so no n * 86400000L */
    static long dayAt(long n) {
        if (n == 0) return dayStart();
        Calendar k = Calendar.getInstance(); k.setTimeInMillis(dayStart()); k.add(Calendar.DAY_OF_YEAR, (int) n);
        return k.getTimeInMillis();
    }

    static long dayStart() {
        long now = System.currentTimeMillis();
        long[] dc = dayC;
        if (now >= dc[0] && now < dc[1] && now - dc[2] < 60000L) return dc[0];
        Calendar k = Calendar.getInstance();
        Days.midnight(k);
        long a = k.getTimeInMillis();
        k.add(Calendar.DAY_OF_YEAR, 1);
        dayC = new long[]{a, k.getTimeInMillis(), now};
        return a;
    }

    // ================================================================ the day

    private static ArrayList<Item> evC = new ArrayList<Item>();
    private static long evAt, evDay; private static int evGen;

    /** read the calendar again on the next call (an event was moved here) */
    static synchronized void eventsChanged() { evAt = 0; }

    /** today's calendar events (the provider asked again when the calendar says it changed) */
    static synchronized ArrayList<Item> events(final Context c) {
        long now = System.currentTimeMillis();
        if (dayStart() == evDay && !Changes.due(Changes.CAL, evGen, evAt, 0, now, 60000L)) return evC;
        int g = Changes.gen(Changes.CAL);
        ArrayList<Item> L = eventsOn(c, dayStart());
        evC = L; evAt = now; evDay = dayStart(); evGen = g;
        return L;
    }

    /** Android stores ALL_DAY instances as UTC midnights; shift to local midnight and verify overlap with [localDayStart, localDayStart + 24h) */
    static boolean allDayMatches(long beginUtc, long endUtc, long localDayStart) {
        java.util.TimeZone tz = java.util.TimeZone.getDefault();
        long bg = beginUtc - tz.getOffset(beginUtc);
        long en = endUtc - tz.getOffset(endUtc);
        return en > localDayStart && bg < localDayStart + 86400000L;
    }

    /** the calendar events of the day starting at a (local midnight) */
    static ArrayList<Item> eventsOn(final Context c, long a) {
        ArrayList<Item> L = new ArrayList<Item>();
        if (c.checkSelfPermission("android.permission.READ_CALENDAR") == 0) {
            long b = a + 86400000L;
            Cursor q = null;
            try {
                android.net.Uri.Builder bu = CalendarContract.Instances.CONTENT_URI.buildUpon();
                ContentUris.appendId(bu, a - 14 * 3600000L); ContentUris.appendId(bu, b + 14 * 3600000L);
                q = c.getContentResolver().query(bu.build(), new String[]{CalendarContract.Instances.EVENT_ID, CalendarContract.Instances.TITLE,
                        CalendarContract.Instances.BEGIN, CalendarContract.Instances.END, CalendarContract.Instances.ALL_DAY, CalendarContract.Instances.EVENT_LOCATION,
                        CalendarContract.Instances.DISPLAY_COLOR, CalendarContract.Instances.SELF_ATTENDEE_STATUS},
                        null, null, CalendarContract.Instances.BEGIN);
                while (q != null && q.moveToNext() && L.size() < 20) {
                    long bg = q.getLong(2), en = q.getLong(3);
                    boolean all = q.getInt(4) == 1;
                    if (all) {
                        if (!allDayMatches(bg, en, a)) continue;
                    } else if (en <= a || bg >= b) {
                        continue;
                    }
                    final long id = q.getLong(0);
                    Item it = new Item(); it.kind = EVENT;
                    int calCol = 0; try { calCol = q.getInt(6); } catch (Throwable ignored) { }
                    it.col = CalColor.nearest(calCol);
                    it.title = q.getString(1) == null || q.getString(1).isEmpty() ? "event" : q.getString(1);
                    it.at = bg;
                    String loc = q.getString(5);
                    it.end = en; it.loc = loc; it.allDay = all; it.id = id;
                    it.invited = !q.isNull(7) && q.getInt(7) == CalendarContract.Attendees.ATTENDEE_STATUS_INVITED;
                    if (it.invited) it.side = "invited";
                    if (all) { it.at = a + 7 * 3600000L; it.end = b; }    // an all-day event: a marker early in the morning
                    it.sub = (all ? "all day" : Day.hm(it.at) + "-" + Day.hm(en)) + (loc == null || loc.isEmpty() ? "" : " \u00b7 " + loc.replace('\n', ' '));
                    Lengths.tell(c, it);
                    final Item evIt = it;
                    it.open = new Runnable() { public void run() {
                        if (MetroStart.self != null) EventSheet.show(MetroStart.self, evIt);
                        else EventSheet.openInCal(c, evIt);
                    } };
                    L.add(it);
                }
            } catch (Throwable ignored) { } finally { if (q != null) q.close(); }
        }
        return L;
    }

    /** another day, off days from today (-1 yesterday, 1 tomorrow): its events and the open tasks due that day, in time order */
    static ArrayList<Item> dayOff(final Context c, int off) {
        Calendar k = Calendar.getInstance(); k.setTimeInMillis(dayStart()); k.add(Calendar.DAY_OF_YEAR, off);
        long a = k.getTimeInMillis(); k.add(Calendar.DAY_OF_YEAR, 1); long b = k.getTimeInMillis();
        ArrayList<Item> L = eventsOn(c, a);
        ArrayList<String[]> G = Tasks.all(c);
        for (int i = 0; i < G.size(); i++) {
            String[] g = G.get(i);
            long dl = 0; try { dl = Long.parseLong(g[1]); } catch (NumberFormatException ignored) { }
            if (dl < a || dl >= b || "1".equals(g[0])) continue;         // {done, deadline, text}
            Item it = new Item(); it.kind = TASK; it.col = CYAN; it.at = dl; it.deadline = dl; it.title = g[2]; it.sub = "due " + Day.hm(dl);
            L.add(it);
        }
        java.util.Collections.sort(L, new java.util.Comparator<Item>() { public int compare(Item x, Item y) { return Long.compare(x.at, y.at); } });
        return L;
    }

    private static ArrayList<Item> clC = new ArrayList<Item>(); private static long clAt, clDay; private static int clGen;

    /** today's calls, the last eight, since midnight a (read again when the call log says it changed) */
    static synchronized ArrayList<Item> calls(final Context c, long a) {
        long now = System.currentTimeMillis();
        if (a == clDay && !Changes.due(Changes.CALLS, clGen, clAt, 0, now, 5000L)) return clC;
        int g = Changes.gen(Changes.CALLS); ArrayList<Item> L = new ArrayList<Item>();
        if (c.checkSelfPermission("android.permission.READ_CALL_LOG") == 0) {
            Cursor q = null;
            try {
                q = c.getContentResolver().query(CallLog.Calls.CONTENT_URI, new String[]{CallLog.Calls.DATE, CallLog.Calls.TYPE, CallLog.Calls.CACHED_NAME, CallLog.Calls.NUMBER},
                        CallLog.Calls.DATE + ">=?", new String[]{String.valueOf(a)}, CallLog.Calls.DATE + " DESC LIMIT 8");
                while (q != null && q.moveToNext()) {
                    int ty = q.getInt(1);
                    String who = q.getString(2) != null && !q.getString(2).isEmpty() ? q.getString(2) : q.getString(3);
                    Item it = new Item(); it.kind = CALL; it.at = q.getLong(0); it.loc = q.getString(3);
                    it.title = (ty == CallLog.Calls.MISSED_TYPE ? "missed call" : ty == CallLog.Calls.OUTGOING_TYPE ? "you called" : "call") + " " + (who == null ? "" : who);
                    it.col = ty == CallLog.Calls.MISSED_TYPE ? RED : VIOLET;
                    it.open = new Runnable() {
                        public void run() {
                            try {
                                c.startActivity(new Intent(c, DialerAct.class).putExtra("tab", "recent").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                            } catch (Throwable ignored) { }
                        }
                    };
                    L.add(it);
                }
            } catch (Throwable ignored) { } finally { if (q != null) q.close(); }
        }
        clC = L; clAt = now; clDay = a; clGen = g;
        return L;
    }

    /** the whole day, in time order */
    static ArrayList<Item> day(final Context c, final MetroStart ms, HudRenderer.Data d) {
        ArrayList<Item> L = new ArrayList<Item>(events(c));
        long now = System.currentTimeMillis(), a = dayStart();
        // tasks: at their deadline, or late in the evening when they have none
        ArrayList<String[]> G = Tasks.all(c);
        for (int i = 0; i < G.size(); i++) {
            final int gi = i;
            String[] g = G.get(i);
            long dl = 0; try { dl = Long.parseLong(g[1]); } catch (NumberFormatException ignored) { }
            boolean done = "1".equals(g[0]);
            if (done && (dl <= 0 || dl < a)) continue;
            Item it = new Item(); it.kind = TASK; it.title = g[2]; it.done = done; it.deadline = dl;
            it.at = dl > 0 ? dl : a + 21 * 3600000L;
            it.sub = done ? "done" : dl > 0 ? "due " + Day.hm(dl) : "anytime";
            it.due = !done && dl > 0 && dl - now < 3600000L;
            it.col = it.due ? RED : CYAN;
            it.open = new Runnable() { public void run() { Tasks.toggle(c, gi); if (ms != null && ms.homeView != null) ms.homeView.refresh(true); } };
            L.add(it);
        }
        int today = Days.day(now);
        for (String[] b : Bills.list(c)) {
            try { if (Integer.parseInt(b[0]) != today) continue; } catch (NumberFormatException e) { continue; }
            Item it = new Item(); it.kind = BILL; it.at = a + 9 * 3600000L; it.title = "pay " + b[1]; it.sub = b[2]; it.col = RED; it.due = true;
            L.add(it);
        }
        long[] sn = Ops.sun(d);
        if (sn != null && sn[0] >= a && sn[0] < a + 86400000L) { Item it = new Item(); it.kind = SUN; it.at = sn[0]; it.title = "sunrise"; it.col = YELLOW; L.add(it); }
        if (sn != null && sn[1] >= a && sn[1] < a + 86400000L) { Item it = new Item(); it.kind = SUN; it.at = sn[1]; it.title = "sunset"; it.col = YELLOW; L.add(it); }
        long[] rn = Sky.rain;
        if (rn != null && rn[0] > 0 && rn[0] < a + 86400000L) {
            Item it = new Item(); it.kind = RAIN; it.at = rn[0]; it.title = "rain"; it.col = BLUE;
            it.sub = Day.hm(rn[0]) + (rn[1] > rn[0] ? "-" + Day.hm(rn[1]) : ""); L.add(it);
        }
        for (int i = 0; i < Link.nKey.length; i++) {                      // the conversations waiting, where they arrived
            if (!feedWorthy(i) || !comms(i)) continue;
            final String key = Link.nKey[i];
            Item it = new Item(); it.kind = CHAT; it.col = CYAN; it.note0 = key;
            it.at = Math.max(a, i < Link.nWhen.length ? Link.nWhen[i] : now);
            String who = People.msgSender(i);
            it.title = who != null ? who : i < Link.nTitle.length ? Link.nTitle[i] : "";
            it.sub = i < Link.nText.length ? Link.nText[i] : "";
            final boolean clearable = i < Link.nClear.length && Link.nClear[i];
            it.open = new Runnable() { public void run() {                // a tap: reply chips when it takes a reply, else it opens
                if (ms == null) return;
                for (int j = 0; j < Link.nKey.length; j++) if (Link.nKey[j].equals(key)) { if (j < Link.nReply.length && Link.nReply[j]) HomeOne.replySheet(ms, j); else ms.openNote(j); break; }
            } };
            it.clear = clearable ? new Runnable() { public void run() { Link.send(c, "dismiss", key, 0); } } : null;
            L.add(it);
        }
        L.addAll(calls(c, a));
        try { Knock.apply(c, d, L); } catch (Throwable e) { Incidents.fail(c, "knock-on", e); }
        try { DayPlan.apply(c, d, L); } catch (Throwable ignored) { }   // can't-make-it gaps, leave by, the tasks fitted into free time
        Twice.mark(L);
        if (Prefs.of(c).getBoolean("hmMoments", true)) try { L.addAll(moments(c, ms, d)); } catch (Throwable ignored) { }
        Collections.sort(L, new Comparator<Item>() { public int compare(Item x, Item y) { return Long.compare(x.at, y.at); } });
        return L;
    }

    // the moments the pivot launcher showed as tiles, now just below NOW when their rule says they matter (Compose)
    static final int[] MOMENT_KINDS = {MetroStart.K_RECIPE, MetroStart.K_ASSIGN, MetroStart.K_GOLDEN, MetroStart.K_PEAKS, MetroStart.K_SKYLINE};
    static ArrayList<Item> momC = new ArrayList<Item>(); static long momAt;

    static synchronized ArrayList<Item> moments(Context c, final MetroStart ms, HudRenderer.Data d) {
        long now = System.currentTimeMillis();
        if (now - momAt < 120000L) { for (Item it : momC) it.at = now + 60000L; return momC; }   // asked on every refresh: read every two minutes
        ArrayList<Item> L = new ArrayList<Item>();
        if (ms != null && Compose.offset == 0) {
            String[] cx = Morph.ctx(c, d);
            int situ = ms.startSitu(d, now);
            for (final int k : MOMENT_KINDS) {
                float v;
                try { v = Compose.rule(c, k, d, situ, cx); } catch (Throwable t) { continue; }
                if (v < 0.3f) continue;
                Item it = new Item(); it.kind = MOMENT; it.at = now + 60000L; it.col = k == MetroStart.K_PEAKS || k == MetroStart.K_SKYLINE ? GREEN : YELLOW;
                it.title = MetroStart.kindName(k).toLowerCase(Locale.getDefault());
                it.sub = Compose.reason == null ? "" : Compose.reason;
                it.open = new Runnable() { public void run() { ms.tap(k, null); } };
                L.add(it);
            }
        }
        momC = L; momAt = now;
        return L;
    }

    // ================================================================ the terminal's rows

    static ArrayList<Row> rows(final Context c, final MetroStart ms, HudRenderer.Data d) {
        ArrayList<Row> R = new ArrayList<Row>();
        long now = System.currentTimeMillis();

        Row sec = new Row("sec");
        try {
            Ops.Sec s = Ops.security(c, d);
            if (s.issues.isEmpty()) { sec.value = "secure"; sec.col = Metro.DIM; }
            else { sec.value = s.issues.size() + (s.issues.size() == 1 ? " open issue" : " open issues"); sec.col = RED; sec.alert = true; for (final String x : s.issues) { sec.detail.add(new Object[]{x,       // a tap opens where it is fixed; a swipe left marks it known for 30 days, with an undo
                    new Runnable() { public void run() { Ops.fix(ms, c, x); } },
                    new Runnable() { public void run() { Ops.ackWithUndo(ms, c, x); } }});
                // which apps, under their one issue
                if (x.contains("SENSING IN BACKGROUND")) try {
                    for (Privacy.Access a : Privacy.snooping(c)) sec.detail.add(new Object[]{"  " + a.pkg + "  " + (a.op == null ? "" : a.op.toLowerCase(Locale.ROOT).replace('_', ' ')), null});
                } catch (Throwable ignored) { }
            } }
        } catch (Throwable t) { sec.value = "--"; sec.col = Metro.DIM; }
        sec.open = new Runnable() { public void run() { if (ms != null) ms.startIntent(new Intent(android.provider.Settings.ACTION_SECURITY_SETTINGS)); } };
        R.add(sec);

        Row chats = new Row("chats");
        int w = 0;
        // an app with three or more waiting is one line (its count and who), so one busy chat doesn't fill the detail
        java.util.LinkedHashMap<String, ArrayList<Integer>> byApp = new java.util.LinkedHashMap<String, ArrayList<Integer>>();
        for (int i = 0; i < Link.nKey.length; i++) {
            if (!feedWorthy(i) || !comms(i)) continue;
            String app = i < Link.nApp.length && Link.nApp[i] != null && Link.nApp[i].length() > 0 ? Link.nApp[i] : i < Link.nPkg.length && Link.nPkg[i] != null ? Link.nPkg[i] : "";
            ArrayList<Integer> g = byApp.get(app); if (g == null) { g = new ArrayList<Integer>(); byApp.put(app, g); } g.add(i);
        }
        java.util.HashSet<Integer> grouped = new java.util.HashSet<Integer>();
        for (java.util.Map.Entry<String, ArrayList<Integer>> e : byApp.entrySet()) {
            final ArrayList<Integer> g = e.getValue();
            if (g.size() < 3 || e.getKey().isEmpty()) continue;
            grouped.addAll(g); w += g.size();
            java.util.LinkedHashSet<String> who = new java.util.LinkedHashSet<String>();
            final ArrayList<String> keys = new ArrayList<String>();
            for (int i : g) {
                String p = People.msgSender(i); if (p == null && i < Link.nTitle.length) p = Link.nTitle[i];
                if (p != null && !p.isEmpty()) who.add(p);
                if (i < Link.nClear.length && Link.nClear[i]) keys.add(Link.nKey[i]);
            }
            StringBuilder names = new StringBuilder(); int k = 0;
            for (String p : who) { if (k == 3) { names.append(", \u2026"); break; } if (k > 0) names.append(", "); names.append(p); k++; }
            final String first = Link.nKey[g.get(0)];
            chats.detail.add(new Object[]{e.getKey() + " \u00b7 " + g.size() + "  " + names,
                    new Runnable() { public void run() { if (ms == null) return; for (int j = 0; j < Link.nKey.length; j++) if (Link.nKey[j].equals(first)) { ms.openNote(j); break; } } },
                    keys.isEmpty() ? null : new Runnable() { public void run() { for (String key : keys) Link.send(c, "dismiss", key, 0); } }});
        }
        for (int i = 0; i < Link.nKey.length; i++) {
            if (!feedWorthy(i) || !comms(i) || grouped.contains(i)) continue;
            w++;
            final String key = Link.nKey[i];
            final boolean clearable = i < Link.nClear.length && Link.nClear[i];
            String who = People.msgSender(i);
            String head = who != null ? who : i < Link.nTitle.length ? Link.nTitle[i] : "";
            String text = i < Link.nText.length ? Link.nText[i] : "";
            Object[] line = new Object[]{head + "  " + text, new Runnable() { public void run() { if (ms == null) return; for (int j = 0; j < Link.nKey.length; j++) if (Link.nKey[j].equals(key)) { ms.openNote(j); break; } } },
                    clearable ? new Runnable() { public void run() { Link.send(c, "dismiss", key, 0); } } : null};
            Bonds.Pulse turn = who == null ? null : Bonds.pulseOf(c, who); float due = turn == null || turn.pending == 0 ? -1 : Answers.due(turn.mine, now - turn.pending);
            chats.detail.add(due < 0.5f ? line : new Object[]{line[0], line[1], line[2], due});                      // how long they wait, by how you usually answer (HomeClean, HomeRows)
        }
        chats.value = w == 0 ? "nothing waiting" : w + " waiting"; chats.col = w == 0 ? Metro.DIM : CYAN;
        try { ArrayList<String[]> wt = Ops.waiting(); if (!wt.isEmpty()) chats.right = "oldest " + wt.get(0)[1].toLowerCase(Locale.ROOT); } catch (Throwable ignored) { }
        R.add(chats);

        Row next = new Row("next");
        ArrayList<Item> ev = events(c);
        for (Item it : ev) {
            next.detail.add(new Object[]{Day.hm(it.at) + "  " + it.title, it.open});
        }
        Item nx = null;
        for (Item it : ev) if (it.at > now) { nx = it; break; }
        if (nx != null) { next.value = Day.hm(nx.at) + " " + nx.title; next.right = Ops.dur(nx.at - now); next.col = nx.at - now < 1800000L ? ORANGE : Metro.TEXT; }
        else { next.value = ev.isEmpty() ? "nothing today" : "nothing more today"; next.col = Metro.DIM; }
        next.open = new Runnable() {
            public void run() {
                if (ms != null) ms.startIntent(new Intent(Intent.ACTION_VIEW, CalendarContract.CONTENT_URI.buildUpon().appendPath("time").appendPath(String.valueOf(System.currentTimeMillis())).build()));
            }
        };
        R.add(next);

        Row rain = new Row("rain");
        long[] rn = Sky.rain;
        if (rn != null && rn[0] > 0 && rn[0] > now - 1800000L) {
            rain.value = Day.hm(rn[0]) + (rn[1] > rn[0] ? "-" + Day.hm(rn[1]) : "");
            rain.right = rn[0] > now ? Ops.dur(rn[0] - now) : "now";
            rain.col = BLUE;
        }
        else { rain.value = "dry"; rain.col = Metro.DIM; }
        R.add(rain);

        Row due = new Row("due");
        int open = 0; String first = null;
        ArrayList<String[]> G = Tasks.all(c);
        for (int i = 0; i < G.size(); i++) {
            final int gi = i;
            String[] g = G.get(i);
            boolean done = "1".equals(g[0]);
            if (!done) { open++; if (first == null) first = g[2]; }
            due.detail.add(new Object[]{
                (done ? "[x] " : "[ ] ") + g[2], new Runnable() {
                    public void run() { Tasks.toggle(c, gi); if (ms != null && ms.homeView != null) ms.homeView.refresh(true); }
                }
            });
        }
        int today = Days.day(now);
        for (String[] b : Bills.list(c)) {
            try {
                if (Integer.parseInt(b[0]) == today) {
                    open++;
                    if (first == null) first = "pay " + b[1];
                    due.detail.add(new Object[]{"pay " + b[1] + " " + b[2], null});
                }
            } catch (NumberFormatException ignored) { }
        }
        ArrayList<String> vt = Vault.todos(c);                  // the open to-dos in the vault's phone/Todos.md (ticked there on a tap)
        if (vt != null) for (final String v : vt) {
            open++;
            if (first == null) first = v;
            due.detail.add(new Object[]{
                "[ ] " + v + "  \u00b7 vault", new Runnable() {
                    public void run() { Vault.done(c, v); if (ms != null && ms.homeView != null) ms.homeView.refresh(true); }
                }
            });
        }
        due.value = open == 0 ? "nothing due" : first + (open > 1 ? "  +" + (open - 1) : ""); due.col = open == 0 ? Metro.DIM : RED; due.alert = open > 0;
        R.add(due);

        if (d != null) {
            Row cell = new Row("cell");
            cell.value = d.battery + "%" + (d.charging ? " charging" : Float.isNaN(d.pwrW) ? "" : String.format(Locale.US, " \u00b7 out %.1f W", d.pwrW));
            cell.col = d.battery <= 15 && !d.charging ? RED : d.battery <= 30 && !d.charging ? ORANGE : GREEN;
            cell.alert = d.battery <= 15 && !d.charging;
            cell.right = d.charging && d.fullInMs > 0 ? "full " + Ops.dur(d.fullInMs) : "";
            cell.spark = d.hPwr != null ? ring(d.hPwr, d.hLen, d.hHead, 20) : null;
            cell.cone = Depart.cone(c, d);
            cell.open = new Runnable() { public void run() { if (ms != null) ms.startIntent(new Intent(Intent.ACTION_POWER_USAGE_SUMMARY)); } };
            R.add(cell);

            Row mem = new Row("mem");
            mem.value = String.format(Locale.US, "%.0f%%", d.ramPct) + (d.ramAvail >= 0 ? " \u00b7 " + String.format(Locale.US, "%.1f G free", d.ramAvail / 1073741824.0) : "");
            mem.col = d.ramPct > 85 ? RED : Metro.TEXT; mem.alert = d.ramPct > 85;
            mem.spark = ring(d.hRam, d.hLen, d.hHead, 20);
            mem.open = new Runnable() { public void run() { if (ms != null) ms.openSys(); } };
            R.add(mem);

            Row net = new Row("net");
            net.value = (d.net == null ? "--" : d.net.toLowerCase(Locale.ROOT)) + (d.vpn ? " \u00b7 vpn" : "");
            net.col = "OFFLINE".equals(d.net) ? RED : Metro.TEXT; net.alert = "OFFLINE".equals(d.net);
            net.right = "\u2193 " + rate(d.rxBps);
            net.spark = ring(d.hRx, d.hLen, d.hHead, 20);
            net.open = new Runnable() { public void run() { if (ms != null) ms.startIntent(new Intent("android.settings.panel.action.INTERNET_CONNECTIVITY")); } };
            R.add(net);

            Row steps = new Row("steps");
            steps.value = d.steps < 0 ? "--" : String.format(Locale.US, "%,d", d.steps);
            steps.right = d.steps < 0 ? "" : Math.min(100, d.steps / 100) + "%";
            steps.col = GREEN;
            try {
                long gs = Smart.ghost(c, "smSteps");
                if (gs >= 0) steps.detail.add(new Object[]{"yesterday by now: " + String.format(Locale.US, "%,d", gs), null});
            } catch (Throwable ignored2) {
                steps.col = GREEN;
            }
            R.add(steps);
        }

        Row log = new Row("log");
        ArrayList<String> lg = Incidents.lines(c, 8);
        log.value = lg.isEmpty() ? "nothing logged" : lg.get(0); log.col = Metro.DIM;
        for (String ln : lg) log.detail.add(new Object[]{ln, null});
        R.add(log);

        { Row od = Odds.row(ev); if (od != null) R.add(0, od); }            // an event you may well be late for
        { Row sp = Spare.row(ev); if (sp != null) R.add(0, sp); }          // how much the day can take before a plan slips
        { Row kn = Knock.row(ev); if (kn != null) R.add(0, kn); }          // a late train, a moved event: what it does to the rest
        try { Row nxt = Learn.nextRow(c, ms); if (nxt != null) R.add(nxt); } catch (Throwable ignored) { }
        try { Row pr = Parcels.row(c, ms); if (pr != null) R.add(pr); } catch (Throwable ignored) { }
        try { Row sc = Budget.row(c, ms); if (sc != null) R.add(sc); } catch (Throwable ignored) { }

        try { everyday(c, d, R); } catch (Throwable ignored) { }
        try { Row fp = Flip.row(c, ms); if (fp != null) R.add(fp); } catch (Throwable ignored) { }   // what came in while the phone lay face down
        try { Row cr = Crashes.row(c, ms); if (cr != null) R.add(cr); } catch (Throwable ignored) { }   // what crashed in any app today (the event log through Shizuku)
        try { Row nt = Digest.row(c, ms); if (nt != null) R.add(nt); } catch (Throwable ignored) { }   // the night's messages, one line a person, in the morning
        try { R.addAll(momentRows(c, ms, d)); } catch (Throwable ignored) { }
        unique(R);
        return R;                                                 // the music row (with its keys) comes from Stage, ahead of these
    }

    /** the lock's chats row without who wrote or what (pref lkNames off): each app and how many are waiting from it */
    static void hideNames(ArrayList<Row> R) {
        for (Row x : R) {
            if (!x.key.equals("chats")) continue;
            java.util.LinkedHashMap<String, Integer> n = new java.util.LinkedHashMap<String, Integer>();
            for (int i = 0; i < Link.nKey.length; i++) {
                if (!feedWorthy(i) || !comms(i)) continue;
                String app = i < Link.nApp.length && Link.nApp[i] != null && Link.nApp[i].length() > 0 ? Link.nApp[i] : i < Link.nPkg.length && Link.nPkg[i] != null ? Link.nPkg[i] : "an app";
                Integer k = n.get(app); n.put(app, k == null ? 1 : k + 1);
            }
            x.detail.clear();
            for (java.util.Map.Entry<String, Integer> e : n.entrySet()) x.detail.add(new Object[]{e.getKey() + "  " + e.getValue() + " waiting", x.open});
        }
    }

    /** what the lock's lower deck and the side of its clock used to carry, as rows: what to wear (mornings), the bins
     *  (evenings), the day's hike, and the devices with you (a usual one missing first) */
    static void everyday(Context c, HudRenderer.Data d, ArrayList<Row> R) {
        android.content.SharedPreferences sp = Prefs.of(c);
        if (d != null && sp.getBoolean("lkWear", true) && Wear.morning()) {
            String w = Wear.line(d);
            if (w != null && !w.isEmpty()) { Row r = new Row("wear"); r.value = w; r.col = BLUE; R.add(r); }
        }
        String bins = Bins.tonight(c);
        if (bins != null) { Row r = new Row("bins"); r.value = bins; r.col = ORANGE; r.alert = true; R.add(r); }
        if (sp.getBoolean("lkHike", true)) {
            float[] hk = Topo.hikeToday(c);
            if (hk != null) {
                int mn = Math.round(hk[2] / 60000f);
                Row r = new Row("hike");
                r.value = String.format(Locale.US, "%.1f km \u00b7 \u2191 %d m", hk[0], Math.round(hk[1]));
                r.right = mn / 60 + ":" + (mn % 60 < 10 ? "0" : "") + mn % 60;
                r.col = GREEN;
                R.add(r);
            }
        }
        if (Devices.on(c)) {
            ArrayList<Devices.D> miss = Devices.missingNow(), con = Devices.connected();
            if (!miss.isEmpty() || !con.isEmpty()) {
                Row r = new Row("devices");
                if (!miss.isEmpty()) { r.value = "not with you: " + Devices.shortName(miss.get(0).name); r.col = RED; r.alert = true; }
                else {
                    StringBuilder b = new StringBuilder();
                    for (int i = 0; i < con.size() && i < 3; i++) {
                        Devices.D dv = con.get(i);
                        if (b.length() > 0) b.append("  ");
                        b.append(Devices.shortName(dv.name)).append(dv.battery >= 0 ? " " + dv.battery + "%" : "");
                    }
                    r.value = b.toString(); r.col = Metro.TEXT;
                    for (Devices.D dv : con) if (dv.battery >= 0 && dv.battery <= 15) { r.col = RED; break; }
                }
                for (Devices.D dv : miss) r.detail.add(new Object[]{"not with you: " + dv.name + " \u00b7 seen " + Devices.ago(dv.lastSeen) + (Devices.away(dv).isEmpty() ? "" : " \u00b7 " + Devices.away(dv)), null});
                for (Devices.D dv : con) r.detail.add(new Object[]{dv.name + (dv.battery >= 0 ? "  " + dv.battery + "%" : ""), null});
                R.add(r);
            }
        }
    }

    /** the moments the tiles used to show and the timeline doesn't, as rows ranked by their rules (Compose), best first:
     *  a to-do that belongs where you are, departures near you (not yet at the stop), a dry window, bedtime, a trail
     *  being recorded, what you have walked, a photo walk; and since 413 the pivots' other moments, which had no place on
     *  the one home: a sign-in code, the train, when to leave, a flight, a late connection, back after a while, the
     *  morning briefing, signal ahead, a parcel, the charge, a starred contact waiting, the parked car, the usual time to
     *  go, another time zone, the evening shut-down, a heavy day, a renewal, an update's permissions, teach mode, the
     *  week in review and ahead, who you're overdue with, a holiday, a busy week with people, this date in other years,
     *  the energy curve, the week's paths, quick checks, a shifted habit, gigs, aurora and silencing for an event; a trip
     *  far from home, an app used far more than usual, a focus or busy block, rain and when it stops, the floor you're on,
     *  new ground explored, a fog sea, the light meter and the evening's words to learn */
    static final int[] MOMENT_ROWS = {MetroStart.K_REMIND, MetroStart.K_DEPART, MetroStart.K_WINDOW, MetroStart.K_BED, MetroStart.K_TRAIL, MetroStart.K_WALKED, MetroStart.K_DRIFT,
            MetroStart.K_CODE, MetroStart.K_RAIL, MetroStart.K_LEAVE, MetroStart.K_FLIGHT, MetroStart.K_DELAY, MetroStart.K_AWAY, MetroStart.K_BRIEF, MetroStart.K_DEAD,
            MetroStart.K_PARCEL, MetroStart.K_CHARGE, MetroStart.K_UNANS, MetroStart.K_PARK, MetroStart.K_GO, MetroStart.K_TRAVEL,
            MetroStart.K_SHUT, MetroStart.K_LOAD, MetroStart.K_SUBS, MetroStart.K_UPDATES, MetroStart.K_ASK, MetroStart.K_REPORT, MetroStart.K_WEEK, MetroStart.K_RECON,
            MetroStart.K_HOLIDAY, MetroStart.K_SOCIAL, MetroStart.K_YEAR, MetroStart.K_ENERGY, MetroStart.K_PATHS, MetroStart.K_LOOPS, MetroStart.K_SHIFT, MetroStart.K_GIG,
            MetroStart.K_AURORA, MetroStart.K_RINGER,
            MetroStart.K_TRIP, MetroStart.K_UNUSUAL, MetroStart.K_FOCUS, MetroStart.K_DRY, MetroStart.K_FLOOR, MetroStart.K_EXPLORE, MetroStart.K_SEASON, MetroStart.K_METER, MetroStart.K_VOCAB};

    /** two rows with one key share their state (the dock decodes a changed value, keeps pins, hides and open lines by key), so a value that alternates
     *  between them is "changed" on every refresh and scrambles for ever; a repeated key gets a suffix, the label stays as it was */
    static void unique(ArrayList<Row> R) {
        java.util.HashSet<String> seen = new java.util.HashSet<String>();
        for (Row x : R) {
            if (seen.add(x.key)) continue;
            if (x.shown == null) x.shown = x.key;
            int n = 2; while (!seen.add(x.key + "~" + n)) n++;
            x.key = x.key + "~" + (n);
        }
    }

    /** the score a moment needs to be a row: 0.3, more where a rule's low scores are only a standing reason (silencing at
     *  night, the week's paths on any day), less where the rule never scores higher (new ground, the light meter) */
    static float momentMin(int k) {
        return k == MetroStart.K_RINGER ? 0.7f : k == MetroStart.K_PATHS ? 0.5f
                : k == MetroStart.K_EXPLORE ? 0.2f : k == MetroStart.K_METER ? 0.1f   // their rules top out at 0.25 and 0.1: ranked low, below what is pressing
                : 0.3f;
    }
    static volatile ArrayList<Row> momRowsC = new ArrayList<Row>(); static volatile long momRowsAt;
    static volatile String topMoment;                             // the best one, for the dial's sub line

    static synchronized ArrayList<Row> momentRows(Context c, final MetroStart ms, HudRenderer.Data d) {
        long now = System.currentTimeMillis();
        if (now - momRowsAt < 60000L) return momRowsC;
        momRowsAt = now;
        ArrayList<Object[]> got = new ArrayList<Object[]>();
        if (ms != null && d != null && Compose.offset == 0) {
            String[] cx = Morph.ctx(c, d);
            int situ = ms.startSitu(d, now);
            for (final int k : MOMENT_ROWS) {
                if (k == MetroStart.K_DEPART && Situ.mode(Prefs.of(c), d, now) == Situ.TRANSIT) continue;   // at the stop: the stage has them
                float v;
                String why;
                try { v = Compose.rule(c, k, d, situ, cx); why = Compose.reason; } catch (Throwable t) { continue; }
                if (v < momentMin(k)) continue;
                Row r;
                try { r = moment(c, ms, d, k, now, v, why); } catch (Throwable t) { r = null; }
                if (r != null) { r.score = v; r.reason = why; got.add(new Object[]{v, r}); }
            }
        }
        java.util.Collections.sort(got, new java.util.Comparator<Object[]>() { public int compare(Object[] a, Object[] b) { return Float.compare((Float) b[0], (Float) a[0]); } });
        ArrayList<Row> L = new ArrayList<Row>();
        for (Object[] o : got) L.add((Row) o[1]);
        topMoment = L.isEmpty() ? null : (L.get(0).value.trim().split("\\s+").length > 3 ? L.get(0).value : L.get(0).label() + " " + L.get(0).value)      /* a whole sentence needs no heading */.toUpperCase(Locale.getDefault());
        momRowsC = L;
        return L;
    }

    static Row moment(Context c, final MetroStart ms, HudRenderer.Data d, final int k, long now, float v, String why) {
        Row r = new Row(MetroStart.kindName(k).toLowerCase(Locale.getDefault()).replace(' ', '-'));
        r.open = new Runnable() { public void run() { if (ms != null) ms.tap(k, null); } };
        switch (k) {
            case MetroStart.K_REMIND: {
                ArrayList<String> T = Flow.arrived(c, Tasks.open(c));
                if (T == null || T.isEmpty()) return null;
                r.shown = "here"; r.value = T.get(0).replaceAll("\\s*@\\S+", "").trim(); r.right = T.size() > 1 ? "+" + (T.size() - 1) : ""; r.col = YELLOW; r.alert = true;
                for (String t : T) r.detail.add(new Object[]{t, null});
                return r;
            }
            case MetroStart.K_DEPART: {
                ArrayList<Transit.Dep> D = Transit.deps; String st = Transit.stop;
                ArrayList<Transit.Dep> cm = Commute.now(c);
                if (cm != null && !cm.isEmpty() && (st == null || D == null || D.isEmpty() || Transit.stopM > 300)) { D = cm; st = Commute.stop; }
                if (st == null || D == null || D.isEmpty()) return null;
                Transit.Dep a = D.get(0);
                r.shown = a.line;
                r.value = a.dest + (Transit.arrival(a).isEmpty() || D != Transit.deps ? " from " + st : " \u00b7 " + Transit.arrival(a));
                r.right = Math.max(0, (a.at - now) / 60000) + " min" + (a.live ? " \u00b7 live" : "");
                r.col = a.delay > 0 ? RED : BLUE;
                for (int i = 1; i < D.size() && i < 5; i++) r.detail.add(new Object[]{D.get(i).line + " " + D.get(i).dest + "  " + Math.max(0, (D.get(i).at - now) / 60000) + " min" + (D == Transit.deps && !Transit.arrival(D.get(i)).isEmpty() ? " \u00b7 " + Transit.arrival(D.get(i)) : ""), null});
                return r;
            }
            case MetroStart.K_WINDOW: {
                if (Sky.rainLine() != null) return null;
                Outside.Win w = Outside.window(c, d);
                if (w == null) return null;
                r.shown = "dry"; r.value = "until " + Day.hm(w.to); r.right = (w.to - w.from) / 60000 + " min"; r.col = GREEN;
                return r;
            }
            case MetroStart.K_BED: {
                long al = Moments.nextAlarm(c);
                if (al <= now) return null;
                long m = (al - now) / 60000;
                r.shown = "sleep"; r.value = "alarm " + Day.hm(al); r.right = m / 60 + "h" + (m % 60 < 10 ? "0" : "") + m % 60 + " if now"; r.col = VIOLET;
                return r;
            }
            case MetroStart.K_TRAIL: {
                ArrayList<double[]> rec = Tracker.rec;
                if (rec == null) return null;
                r.shown = "trail";
                r.value = String.format(Locale.US, "%.1f km recording", Tracker.length(new ArrayList<double[]>(rec)));
                r.right = Math.max(0, (now - Tracker.recStart) / 60000) + " min";
                r.col = GREEN;
                return r;
            }
            case MetroStart.K_WALKED: {
                float km = Outside.walked(c);
                if (km <= 0) return null;
                Outside.Mark nx = Outside.next(c, km);
                r.shown = "walked";
                r.value = String.format(Locale.US, km >= 100 ? "%.0f km on foot" : "%.1f km on foot", km);
                r.right = nx == null ? "" : Outside.pct(km, nx) + " " + nx.name;
                r.col = GREEN;
                return r;
            }
            case MetroStart.K_DRIFT: {
                ArrayList<Photo.Spot> W = Photo.walk(c);
                if (W == null || W.isEmpty()) return null;
                r.shown = "photo-walk"; r.value = String.format(Locale.US, "%.1f km", Photo.walkKm); r.right = W.size() + " spots"; r.col = ORANGE;
                return r;
            }
            case MetroStart.K_CODE: {                                     // never the code itself: the dock shows on the lock too
                if (Moments.code() == null) return null;
                r.shown = "code"; r.value = "sign-in code: tap to copy"; r.col = ORANGE; r.alert = true;
                return r;
            }
            case MetroStart.K_PARCEL:                                     // the parcels row has the newer reading
                try { if (Parcels.row(c, ms) != null) return null; } catch (Throwable ignored) { }
                return plain(r, k, v, why);
            default: return plain(r, k, v, why);
        }
    }

    /** a moment without a row of its own: its name, and the rule's reason as the value; an alert from 0.85 */
    static Row plain(Row r, int k, float v, String why) {
        if (why == null || why.trim().isEmpty()) return null;
        r.shown = MetroStart.kindName(k).toLowerCase(Locale.getDefault());
        r.value = why;
        r.alert = v >= 0.85f; r.col = v >= 0.85f ? ORANGE : v >= 0.6f ? YELLOW : Metro.SUB;
        return r;
    }

    /** the last n samples of a telemetry ring, oldest first */
    static float[] ring(float[] h, int len, int head, int n) {
        if (h == null || len <= 0) return null;
        n = Math.min(n, len);
        float[] o = new float[n];
        for (int i = 0; i < n; i++) o[i] = h[((head - n + i) % h.length + h.length) % h.length];
        return o;
    }

    static String rate(float bps) {
        float b = Math.max(0, bps);
        return b >= 1048576f ? String.format(Locale.US, "%.1f M", b / 1048576f) : b >= 1024f ? String.format(Locale.US, "%.0f K", b / 1024f) : String.format(Locale.US, "%.0f B", b);
    }
}
