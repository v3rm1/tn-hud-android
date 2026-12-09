package com.tokyonight.hud.live;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.HashMap;

/**
 * The "now" page: built, not arranged. Every recompute (when it comes on screen, every minute while it shows, and as
 * soon as something changes: the situation, new data, notifications, a device) scores every tile TN-HUD has for the
 * moment and lays out the winners:
 *
 *   hero (wide)    what the moment is about: the situation (next turn, timer, walk, stop, meeting), else anything at
 *                  0.9 or more (music playing, an event within the hour, a missing device, a low battery, an aurora),
 *                  else the clock
 *   context row    the two best live tiles after it, with the clock among them when it isn't the hero
 *   apps           four apps you open at this time, place and with these devices (learnt; the last few you used weigh in);
 *                  the likeliest grows to medium once it is clearly the one
 *   more           up to four more live tiles that clear 0.3
 * Sizes follow importance: 0.85 and up wide, 0.55 and up medium, else small (the context row at least medium).
 *
 * The scores are plain rules (time of day, weekday, home / work / out, situation, headphones, car, charging, battery,
 * music, notifications, the next event, darkness and aurora, steps, transit nearby, missing devices) plus what you open
 * (Morph's learnt usage). A tile already on the page keeps its place unless a newcomer beats it by 0.15, so the page
 * doesn't flicker. "Always here" and "Never here" from a tile's menu (prefs nwPin, nwHide) override the rules.
 */
final class Compose {
    static final float STICK = 0.15f;

    static java.util.Set<String> set(SharedPreferences p, String k) {
        java.util.HashSet<String> S = new java.util.HashSet<String>();
        for (String x : p.getString(k, "").split("\n")) if (!x.isEmpty()) S.add(x);
        return S;
    }

    static void toggle(SharedPreferences p, String k, String v, boolean on) {
        java.util.Set<String> S = set(p, k);
        if (on) S.add(v); else S.remove(v);
        StringBuilder b = new StringBuilder(); for (String x : S) { if (b.length() > 0) b.append('\n'); b.append(x); }
        p.edit().putString(k, b.toString()).apply();
    }

    static final int[] LIVE = {MetroStart.K_CLOCK, MetroStart.K_WX, MetroStart.K_CAL, MetroStart.K_MUSIC, MetroStart.K_DEPART, MetroStart.K_DEVS,
            MetroStart.K_FEED, MetroStart.K_BATT, MetroStart.K_STEPS, MetroStart.K_AURORA, MetroStart.K_ISS, MetroStart.K_MOON, MetroStart.K_TIMER,
            MetroStart.K_MAP, MetroStart.K_PHOTOS, MetroStart.K_RINGER, MetroStart.K_NETW, MetroStart.K_DARK,
            MetroStart.K_BED, MetroStart.K_CODE, MetroStart.K_PARCEL, MetroStart.K_RAIL, MetroStart.K_DRY, MetroStart.K_TRAVEL,
            MetroStart.K_LEAVE, MetroStart.K_FLIGHT, MetroStart.K_CHARGE, MetroStart.K_UNANS, MetroStart.K_GOLDEN, MetroStart.K_WEEK, MetroStart.K_FOCUS, MetroStart.K_UNUSUAL, MetroStart.K_SEC, MetroStart.K_DAYLINE, MetroStart.K_AWAY, MetroStart.K_ROUTINE, MetroStart.K_GO, MetroStart.K_NAV, MetroStart.K_PATHS, MetroStart.K_SLOT, MetroStart.K_REMIND, MetroStart.K_DELAY, MetroStart.K_PARK, MetroStart.K_TRIP, MetroStart.K_LOAD, MetroStart.K_FOCUSWIN, MetroStart.K_SNOOP, MetroStart.K_UPDATES, MetroStart.K_ASK, MetroStart.K_DEAD, MetroStart.K_LOOPS, MetroStart.K_TRAIL, MetroStart.K_PEAKS, MetroStart.K_RAIN, MetroStart.K_WARN, MetroStart.K_ENERGY, MetroStart.K_SHIFT, MetroStart.K_FLOOR, MetroStart.K_SPEND, MetroStart.K_SUBS, MetroStart.K_PLANE, MetroStart.K_SKYLINE, MetroStart.K_EXPLORE, MetroStart.K_STORY, MetroStart.K_GIG, MetroStart.K_DRIFT, MetroStart.K_SEASON, MetroStart.K_WINDOW, MetroStart.K_WALKED, MetroStart.K_BRIEF, MetroStart.K_SHUT, MetroStart.K_REPORT, MetroStart.K_RECON, MetroStart.K_YEAR, MetroStart.K_SOCIAL, MetroStart.K_HOLIDAY, MetroStart.K_VOCAB};

    // why each tile is on the page (one line, for "why is this here") and the change of moment behind the last rebuild
    static final HashMap<String, String> why = new HashMap<String, String>();   // written by build under the Compose lock: read with whyOf
    static synchronized String whyOf(String key) { return why.get(key); }
    static volatile String cause, causeWas; static volatile long causeAt;
    static String reason;                                         // set by rule() alongside its score
    static volatile long offset;                                  // a peek: rules asked about now + offset
    static volatile boolean quiet, saving, learning;              // night at home; battery saving; this context still being learnt
    static final HashMap<String, Long> away = new HashMap<String, Long>();   // pulled off the page: context|key -> until (ms)
    static final int[] HEAVY = {MetroStart.K_MAP, MetroStart.K_ISS, MetroStart.K_MOON, MetroStart.K_DARK, MetroStart.K_NETW, MetroStart.K_PHOTOS};

    static boolean isAway(String cx0, String key) {
        Long u = away.get(cx0 + "|" + key);
        return u != null && u > System.currentTimeMillis();
    }

    static String day(int dow) { return new String[]{"", "Sunday", "Monday", "Tuesday", "Wednesday", "Thursday", "Friday", "Saturday"}[dow]; }

    /** minutes to rain from "RAIN IN 23 MIN" / "RAIN NOW", or -1 */
    static int rainIn(HudRenderer.Data d) {
        String r = d == null ? null : d.lkRain;
        if (r == null || r.startsWith("DRY")) return -1;
        if (r.endsWith("NOW")) return 0;
        try { return Integer.parseInt(r.replaceAll("[^0-9]", "")); } catch (NumberFormatException e) { return -1; }
    }

    /** strong wind, frost or heat: a short label, or null */
    static String extreme(HudRenderer.Data d) {
        if (d == null) return null;
        if (!Float.isNaN(d.wxWind) && d.wxWind >= 12) return "strong wind " + Math.round(d.wxWind) + " m/s";
        if (!Float.isNaN(d.wxTemp) && d.wxTemp <= -2) return "frost " + Math.round(d.wxTemp) + "\u00b0";
        if (!Float.isNaN(d.wxTemp) && d.wxTemp >= 28) return "heat " + Math.round(d.wxTemp) + "\u00b0";
        return null;
    }

    /** 0..1 for a live tile kind, by the rules; reason holds why */
    static float rule(Context c, int kind, HudRenderer.Data d, int situ, String[] cx) {
        reason = null;
        float v = rule0(c, kind, d, situ, cx);
        return v;
    }

    static float r(float v, String why) { reason = why; return v; }

    static float rule0(Context c, int kind, HudRenderer.Data d, int situ, String[] cx) {
        Calendar k = Calendar.getInstance();
        k.setTimeInMillis(System.currentTimeMillis() + offset);
        int hr = k.get(Calendar.HOUR_OF_DAY);
        boolean weekend = k.get(Calendar.DAY_OF_WEEK) == Calendar.SATURDAY || k.get(Calendar.DAY_OF_WEEK) == Calendar.SUNDAY;
        boolean morning = hr >= 6 && hr < 10, evening = hr >= 18 && hr < 23, night = hr >= 23 || hr < 6;
        android.location.Location fx = Places.fix;
        String at = fx == null ? null : Places.at(c, fx);
        boolean home = "home".equals(at) || Situ.atHome(), out = at == null && !Situ.atHome() && fx != null;
        boolean dark = d != null && !MetroLock.isDay(d);
        boolean phones = Situ.headphones(), car = false;
        for (Devices.D dv : Devices.connected()) if (dv.kind == Devices.K_CAR) car = true;
        long now = System.currentTimeMillis() + offset;
        long nextEv = -1;
        if (d != null) for (int i = 0; i < Math.min(2, d.calN); i++) if (!d.calAll[i] && d.calB[i] > now) { nextEv = (d.calB[i] - now) / 60000; break; }
        int notes = Link.nKey.length;
        String leaving = offset != 0 ? null : Places.leavingSoon(c), arr = offset != 0 ? null : Places.justArrived();
        int rain = rainIn(d);
        String ext = extreme(d);
        switch (kind) {
            case MetroStart.K_CLOCK: return r(0.5f, "always near the top");
            case MetroStart.K_WX:
                if (rain >= 0 && rain <= 30 && !home) return r(0.95f, rain == 0 ? "raining now" : "rain in " + rain + " min");
                if (Habits.mode() == Habits.M_BIKE) return r(0.9f, "cycling: the weather");
                if (ext != null) return r(0.9f, ext);
                if (leaving != null) return r(0.85f, "you usually leave " + leaving + " about now");
                return morning ? r(0.8f, "morning") : out ? r(0.6f, "you're out") : evening && !weekend ? r(0.45f, "evening") : r(0.35f, "now and then");
            case MetroStart.K_CAL:
                if (nextEv >= 0 && nextEv <= 60) return r(0.95f, "next event in " + nextEv + " min");
                if ("work".equals(arr)) return r(0.9f, "just arrived at work");
                if (leaving != null) return r(0.8f, "leaving soon: your first event");
                return nextEv >= 0 && nextEv <= 180 ? r(0.7f, "event within three hours") : morning ? r(0.6f, "morning") : d != null && d.calN > 0 ? r(0.3f, "events later") : r(0.05f, "no events");
            case MetroStart.K_MUSIC:
                if (Link.mediaActive()) return r(0.95f, "something is playing");
                if (Habits.mode() == Habits.M_TRANSIT) return r(0.85f, "on a bus or train");
                if (car) return r(0.9f, "car connected");
                if (phones) return r(0.8f, "headphones on");
                if ("home".equals(arr)) return r(0.8f, "just home");
                return evening && home ? r(0.45f, "evening at home") : r(0.2f, "now and then");
            case MetroStart.K_DEPART:
                if (situ == Situ.TRANSIT) return r(1f, "you're at a stop");
                if (Commute.now(c) != null) return r(0.97f, "your commute: leave soon");
                if (leaving != null) return r(0.95f, "you usually leave " + leaving + " about now");   // departures shown even at home then
                return out && !car ? r(0.6f, "you're out") : r(0f, "at home or work");
            case MetroStart.K_DEVS: {
                if (!Devices.missingNow().isEmpty()) return r(1f, "something isn't with you");
                for (Devices.D dv : Devices.connected()) if (dv.battery >= 0 && dv.battery <= 20) return r(0.85f, Devices.shortName(dv.name) + " battery low");
                if ("home".equals(arr)) return r(0.6f, "just home");
                return phones ? r(0.45f, "headphones on") : r(0.1f, "now and then");
            }
            case MetroStart.K_FEED:
                if (Moments.focusing(c)) return r(0f, "focus: feeds hidden");
                if ("work".equals(arr)) return r(0.8f, "just arrived at work");
                return notes >= 3 ? r(Math.min(0.85f, 0.4f + 0.05f * notes), notes + " notifications") : r(0.15f, "few notifications");
            case MetroStart.K_BATT: return d != null && !d.charging && d.battery >= 0 && d.battery <= 20 ? r(0.92f, "battery " + d.battery + " %") : d != null && d.charging ? r(0.3f, "charging") : r(0.1f, "battery fine");
            case MetroStart.K_STEPS: return situ == Situ.MOVING ? r(0.9f, "you're walking") : evening ? r(0.4f, "the day's steps") : r(0.2f, "now and then");
            case MetroStart.K_AURORA: return dark && d != null && d.aur == 2 ? r(0.95f, "aurora likely") : dark && d != null && d.aur == 1 ? r(0.6f, "aurora possible") : r(0.02f, "no aurora");
            case MetroStart.K_ISS: return dark ? r(0.4f, "dark: passes visible") : r(0.05f, "daylight");
            case MetroStart.K_MOON: return dark && night ? r(0.3f, "night") : r(0.02f, "day");
            case MetroStart.K_DARK: return evening && !home ? r(0.2f, "evening out") : r(0.02f, "");
            case MetroStart.K_TIMER: return "home".equals(arr) ? r(0.5f, "just home") : evening && home ? r(0.35f, "evening at home") : r(0.12f, "now and then");
            case MetroStart.K_MAP: return car || Habits.mode() == Habits.M_CAR ? r(0.6f, "driving") : out && situ == Situ.MOVING ? r(0.5f, "walking out") : r(0.05f, "");
            case MetroStart.K_PHOTOS: return weekend ? r(0.3f, "weekend") : r(0.08f, "");
            case MetroStart.K_RINGER: return nextEv >= 0 && nextEv <= 15 ? r(0.7f, "event in " + nextEv + " min: silence?") : night ? r(0.4f, "night") : r(0.08f, "");
            case MetroStart.K_NETW: return out ? r(0.15f, "you're out") : r(0.05f, "");
            case MetroStart.K_BED: {
                long al = Moments.nextAlarm(c);
                if (al <= 0 || al - now > 14 * 3600000L || Day.shutTonight(c)) return r(0f, "");   // the shutdown carries it
                return (night || hr >= 22) && home ? r(0.8f, "late at home: your alarm and the sleep left") : r(0.02f, "");
            }
            case MetroStart.K_CODE: return offset == 0 && Moments.code() != null ? r(0.99f, "a sign-in code just arrived") : r(0f, "");
            case MetroStart.K_PARCEL: {
                int pi = Moments.parcel();
                if (pi >= 0 && Moments.pickupNote(pi)) return home ? r(0.6f, "a parcel waiting to be picked up") : r(0.9f, "a parcel to pick up while you're out");
                return pi >= 0 ? (home ? r(0.85f, "a parcel today, and you're home") : r(0.7f, "a parcel on its way today")) : r(0f, "");
            }
            case MetroStart.K_RAIL: {
                Moments.Rail rl = Moments.rail();
                if (rl == null) return r(0f, "");
                long m = rl.dep > 0 ? (rl.dep - now) / 60000 : -1;
                if (situ == Situ.TRANSIT) return r(1f, "at a stop, with a ticket");
                if (m >= 0 && m <= 30) return r(0.97f, "your train leaves in " + m + " min");
                return m < 0 || m <= 120 ? r(0.85f, "a trip within two hours") : r(0.15f, "a trip later");
            }
            case MetroStart.K_DRY:
                if (d == null || d.dryAt == 0) return r(0f, "");
                return !home || leaving != null ? r(0.88f, d.dryAt > 0 ? "raining: when it stops" : "raining for hours") : r(0.35f, "raining");
            case MetroStart.K_LEAVE: {
                Moments.Leave lv = offset != 0 ? null : Moments.leave(c, d, car);
                if (lv == null || now >= lv.start) return r(0f, "");
                long m = (lv.by - now) / 60000;
                return m <= 20 ? r(0.97f, "leave by " + clock(lv.by) + " for " + lv.title) : m <= 60 ? r(0.85f, "an event with a place within the hour") : m <= 120 ? r(0.5f, "an event with a place later") : r(0f, "");
            }
            case MetroStart.K_FLIGHT: {
                Moments.Flight fl = Moments.flight();
                if (fl == null) return r(0f, "");
                long t = fl.board > 0 ? fl.board : fl.dep;
                long m = t > 0 ? (t - now) / 60000 : -1;
                return m >= -30 && m <= 90 ? r(0.97f, "boarding within 90 min") : m >= 0 && m <= 360 ? r(0.9f, "a flight today") : r(0.6f, "a flight");
            }
            case MetroStart.K_CHARGE: {
                if (d == null || d.battery < 0) return r(0f, "");
                if (d.charging) return d.battery >= 99 ? r(0.1f, "") : r(0.7f, "charging: when it reaches 80 %");
                boolean plans = leaving != null || (nextEv >= 0 && nextEv <= 14 * 60);
                long until = Learn.batteryUntil(c, d);
                Calendar ev = Calendar.getInstance(); ev.set(Calendar.HOUR_OF_DAY, 22); ev.set(Calendar.MINUTE, 0);
                boolean short_ = until > 0 && until < ev.getTimeInMillis() && hr < 20;   // at this pace it won't last the evening
                if (short_ && (plans || !home)) return r(0.88f, "at your usual pace the battery runs out about " + clock(until));
                return d.battery <= 40 && morning && home && plans ? r(0.9f, "low battery before a day with plans") : r(0f, "");
            }
            case MetroStart.K_SKYLINE: {
                if (offset != 0) return r(0f, "");
                long[] su = Terrain.sun(c), mo = Terrain.moon(c); long nw = System.currentTimeMillis();
                if (su != null && su[1] > nw && su[1] - nw < 60 * 60000L && su[3] - su[1] >= 2 * 60000L) return r(0.45f, "the sun goes behind the hills soon");
                if (mo != null && mo[0] > nw && mo[0] - nw < 45 * 60000L && (evening || night)) return r(0.4f, "the moon comes over the hills soon");
                return r(0f, "");
            }
            case MetroStart.K_DRIFT: {
                if (offset != 0 || car || Sky.rainLine() != null) return r(0f, "");
                long[] gh = Moments.golden(d); long nw = System.currentTimeMillis();
                if (gh != null && gh[0] - nw > 20 * 60000L && gh[0] - nw < 2 * 3600000L && (weekend || evening || hr >= 14)) return r(0.5f, "golden hour soon: a photo walk");
                return r(0f, "");
            }
            case MetroStart.K_SEASON: {
                if (offset != 0) return r(0f, "");
                if (Season.fogLine() != null && hr >= 17) return r(0.6f, "a fog sea tomorrow morning");
                if (Season.fogLine() != null && hr < 10) return r(0.7f, "a fog sea now: go up");
                return morning && hr < 9 ? r(0.15f, "the day's light") : r(0f, "");
            }
            case MetroStart.K_WINDOW: {
                if (offset != 0 || car || night || quiet) return r(0f, "");
                Outside.Win w = Outside.window(c, d);
                if (w == null) return r(0f, "");
                long len = (w.to - w.from) / 60000, in = (w.from - now) / 60000;
                if (w.rainNow && in <= 30 && len >= 20) return r(0.75f, "a dry window opens soon");
                if (!w.rainNow && Sky.rain != null && len >= 20) return r(0.6f, "dry now, rain later: go now");
                if (!w.rainNow && "dark".equals(w.until) && len >= 20 && len <= 90 && (home || weekend)) return r(0.35f, "the light is running out");
                return r(0f, "");
            }
            case MetroStart.K_BRIEF: return offset == 0 && Day.briefing(c) ? r(0.93f, "the first unlock of the day") : r(0f, "");
            case MetroStart.K_RECON: {                                     // someone you're overdue with; Sunday evening, the week's drift
                if (offset != 0 || Bonds.doneToday(c) || Moments.focusing(c) || hr < 10 || hr >= 21) return r(0f, "");
                Bonds.Pick p = Bonds.pick(c);
                return p == null ? r(0f, "") : p.drift ? r(0.55f, "Sunday: who you were in touch with more and less")
                        : p.holiday ? r(0.6f, "a public holiday where they live") : r(0.45f, "overdue by your usual rhythm with them");
            }
            case MetroStart.K_VOCAB:                                       // the evening: words from the day's notifications to learn
                return offset == 0 && Ask.on(c) && hr >= 18 && hr < 22 && !quiet && Prefs.of(c).getInt("askVocabDay", -1) != Days.day(now)
                        ? r(0.3f, "words from your day, in " + Brain.lang(c)) : r(0f, "");
            case MetroStart.K_HOLIDAY: {                                   // a public holiday today, or a long weekend ahead
                if (offset != 0 || hr < 7 || hr >= 22 || Holidays.doneToday(c)) return r(0f, "");
                Holidays.Off o = Holidays.next(c);
                if (o == null) return r(0f, "");
                return o.today ? r(0.5f, "a public holiday today") : r(o.start - now < 3 * 86400000L ? 0.45f : 0.3f, "a long weekend ahead");
            }
            case MetroStart.K_SOCIAL: {                                    // a heavy week with people: keep an evening free
                if (offset != 0 || hr < 8 || hr >= 21 || Social.doneToday(c)) return r(0f, "");
                Social.Read so = Social.read(c);
                return so != null && so.battery <= 35 ? r(0.5f, "a heavier week with people than usual") : r(0f, "");
            }
            case MetroStart.K_YEAR: {                                      // what this date looked like in earlier years
                if (offset != 0 || hr < 6 || hr >= 12 || Chronicle.yearDone(c)) return r(0f, "");
                return Chronicle.yearAgo(c) != null ? r(0.5f, "this date in earlier years") : r(0f, "");
            }
            case MetroStart.K_REPORT: return offset == 0 && k.get(Calendar.DAY_OF_WEEK) == Calendar.SUNDAY && hr >= 16 ? r(0.6f, "Sunday: your week in review") : r(0f, "");
            case MetroStart.K_SHUT: return offset == 0 && Day.shutdown(c) ? r(0.7f, "evening at home: tomorrow, ready") : r(0f, "");
            case MetroStart.K_WALKED: {
                if (offset != 0 || !Tracker.on(c)) return r(0f, "");
                if (Outside.justPassed(c)) return r(0.6f, "a milestone on foot");
                return k.get(Calendar.DAY_OF_WEEK) == Calendar.SUNDAY && evening && Outside.walked(c) > 0 ? r(0.2f, "how far you've walked") : r(0f, "");
            }
            case MetroStart.K_EXPLORE: return offset == 0 && out && !car && Explore.newToday(c) > 0 ? r(0.25f, "new ground today") : r(0f, "");
            case MetroStart.K_STORY: return offset == 0 && Stories.story != null ? r(0.7f, "a story where you are") : r(0f, "");
            case MetroStart.K_RECIPE: {                                    // the light is worth a photo
                if (offset != 0 || !Fuji.on(c)) return r(0f, "");
                String lt = Fuji.lightNow(c);
                return lt.equals(Fuji.GOLDEN) || lt.equals(Fuji.BLUE) || lt.equals(Fuji.FOG) || lt.equals(Fuji.SNOW) ? r(0.6f, "good light for photos: " + lt) : lt.equals(Fuji.NIGHT) ? r(0.1f, "") : r(0.3f, "today's film recipe");
            }
            case MetroStart.K_ASSIGN: return offset == 0 && Fuji.on(c) ? r(weekend ? 0.45f : 0.2f, "this week's photo assignment") : r(0f, "");
            case MetroStart.K_METER: return offset == 0 && Fuji.on(c) ? r(0.1f, "light meter") : r(0f, "");
            case MetroStart.K_GIG: {
                if (offset != 0) return r(0f, "");
                for (Gigs.Gig x : Gigs.shown(c)) if (!x.done && x.have / Math.max(1e-6f, x.need) >= 0.75f) return r(0.35f, "a gig nearly done");
                return weekend && morning ? r(0.25f, "this week's gigs") : r(0f, "");
            }
            case MetroStart.K_PEAKS: return offset == 0 && out && !car && hr >= 8 && hr < 18 && Terrain.visibleCount() > 0 ? r(0.3f, "out with a view: name the peaks") : r(0f, "");
            case MetroStart.K_RAIN: {
                long[] rn = Sky.rain; String rl = Sky.rainLine();
                if (offset != 0 || rl == null) return r(0f, "");
                long dt = rn[0] - System.currentTimeMillis();
                return dt > 60000L ? r(dt < 30 * 60000L ? 0.9f : 0.5f, "rain coming") : r(0.45f, "raining: when it stops");
            }
            case MetroStart.K_WARN: {
                java.util.ArrayList<Object[]> W = Sky.warns;
                if (W.isEmpty()) return r(0f, "");
                int sv = (Integer) W.get(0)[2];
                return r(sv >= 3 ? 0.98f : sv == 2 ? 0.6f : 0.3f, "an official warning here");
            }
            case MetroStart.K_ENERGY: {
                long[] al = Body.alertness(c);
                if (offset != 0 || al == null || al[0] < 0) return r(0f, "");
                long nw = System.currentTimeMillis();
                if (Math.abs(nw - al[1]) < 30 * 60000L) return r(0.45f, "the afternoon dip");
                if (al[2] - nw > 0 && al[2] - nw < 30 * 60000L) return r(0.4f, "your best hours start soon");
                return r(0f, "");
            }
            case MetroStart.K_SHIFT: return Body.shift(c) != null ? r(0.3f, "a habit has shifted") : r(0f, "");
            case MetroStart.K_FLOOR: return offset == 0 && Body.floorAt != null && Body.floor != 0 ? r(0.3f, "upstairs") : r(0f, "");
            case MetroStart.K_SPEND: return (evening && weekend || k.get(Calendar.DAY_OF_WEEK) == Calendar.SUNDAY) && !Money.week(c).isEmpty() ? r(0.35f, "the week's spending") : r(0f, "");
            case MetroStart.K_SUBS: return Money.soon(c) != null ? r(0.6f, "a subscription renews soon") : r(0f, "");
            case MetroStart.K_PLANE: return offset == 0 && Sky.planeLine() != null ? r(0.35f, "a plane overhead") : r(0f, "");
            case MetroStart.K_TRAIL: {
                if (offset != 0) return r(0f, "");
                if (Tracker.manual) return r(0.97f, "recording your trail");
                if (Tracker.rec != null) return r(0.7f, "a walk being recorded");
                return out && !car && (weekend || evening) && Habits.mode() != Habits.M_CAR ? r(0.25f, "out and about: record a trail") : r(0f, "");
            }
            case MetroStart.K_PARK: return offset == 0 && Life.parked() != null && !car ? r(0.8f, "your car is parked near here") : r(0f, "");
            case MetroStart.K_TRIP: return offset == 0 && Life.trip(c) != null ? r(0.55f, "a trip: far from home") : r(0f, "");
            case MetroStart.K_LOAD: {
                if (offset != 0 || !morning) return r(0f, "");
                Life.Load ld = Life.load(c);
                return ld != null && (ld.hours >= 3 || ld.backToBack >= 2) ? r(0.75f, "a heavy meeting day ahead") : r(0f, "");
            }
            case MetroStart.K_FOCUSWIN: {
                long[] fw = offset == 0 ? Life.nextFocus(c) : null;
                return fw != null && fw[0] - now < 45 * 60000L && fw[0] - now > 0 && !quiet ? r(0.55f, "a stretch that is usually quiet starts soon") : r(0f, "");
            }
            case MetroStart.K_SNOOP: return offset == 0 && !Privacy.snooping(c).isEmpty() ? r(0.85f, "an app used the camera, microphone or location in the background") : r(0f, "");
            case MetroStart.K_DAYLINE: return offset == 0 ? r(0.5f, "the day at a glance") : r(0f, "");   // a standing tile on now
            case MetroStart.K_SEC: {                                  // an open security issue other than a sensing app (the privacy tile has those)
                if (offset != 0) return r(0f, "");
                Ops.Sec sc = Ops.security(c, HudBus.data);
                for (String is : sc.issues) if (!is.contains("SENSING")) return r(0.6f, is.toLowerCase(java.util.Locale.ROOT));
                return r(0f, "");
            }
            case MetroStart.K_UPDATES: {
                if (offset != 0) return r(0f, "");
                for (Care.Update u : Care.updates(c)) if (!u.added.isEmpty()) return r(0.6f, "an update asked for new permissions");
                return r(0f, "");
            }
            case MetroStart.K_ASK: return offset == 0 && Features.question(c) != null && !quiet ? r(0.65f, "teach mode: one question today") : r(0f, "");
            case MetroStart.K_DEAD: return offset == 0 && Senses.deadAhead(c) > 0 ? r(0.9f, "you usually lose signal just ahead") : r(0f, "");
            case MetroStart.K_LOOPS: {
                Life.Loops lp = offset == 0 && hr >= 12 ? Life.loops(c) : null;
                return lp != null && lp.top != null && lp.topN >= 10 && lp.topN >= lp.topUsual * 1.5f ? r(0.5f, "a lot of quick checks today") : r(0f, "");
            }
            case MetroStart.K_SLOT: {
                if (offset != 0 || quiet || MetroStart.self == null) return r(0f, "");
                java.util.ArrayList<String> td = MetroStart.self.todo();
                Flow.Slot sl = Flow.slot(c, td);
                if (sl == null || td.isEmpty()) return r(0f, "");
                long in = (sl.from - now) / 60000;
                return in <= 30 ? r(0.6f, "free time coming, and " + td.size() + " things to do") : r(0.3f, "a gap later today");
            }
            case MetroStart.K_REMIND: {
                if (offset != 0 || MetroStart.self == null) return r(0f, "");
                return !Flow.arrived(c, MetroStart.self.todo()).isEmpty() ? r(0.96f, "you're where a to-do belongs") : r(0f, "");
            }
            case MetroStart.K_DELAY: return offset == 0 && Flow.delay(c, Moments.leave(c, d, car)) != null ? r(0.95f, "your connection is running late") : r(0f, "");
            case MetroStart.K_GO: return offset == 0 && leaving != null && !(nextEv >= 0 && nextEv <= 120) ? r(0.8f, "you usually leave " + leaving + " about now: navigate") : r(0f, "");
            case MetroStart.K_NAV: return offset == 0 && Moments.navEta() != null ? r(0.97f, "navigating: when you arrive") : r(0f, "");
            case MetroStart.K_PATHS: {
                if (!Tracker.on(c)) return r(0f, "");
                java.util.ArrayList<Tracker.Track> wk = Tracker.week(c, 0);
                boolean fresh = !wk.isEmpty() && System.currentTimeMillis() - wk.get(0).end < 3 * 3600000L;
                boolean sunday = k.get(Calendar.DAY_OF_WEEK) == Calendar.SUNDAY && hr >= 16;
                return fresh ? r(0.75f, "your " + wk.get(0).kind.toLowerCase(java.util.Locale.ROOT) + " just now") : sunday ? r(0.5f, "the week's paths and climbing") : evening && !wk.isEmpty() ? r(0.3f, "this week's paths") : r(0f, "");
            }
            case MetroStart.K_AWAY: return offset == 0 && Habits.digest(c).size() >= 3 ? r(0.93f, "back after a while: what came in") : r(0f, "");
            case MetroStart.K_ROUTINE: {
                SharedPreferences pp = Prefs.of(c);
                return offset == 0 && !pp.getBoolean("lnAutoQuiet", false) && !pp.getBoolean("lnAutoQuietAsked", false) && Habits.routineHere(c)
                        ? r(0.8f, "you usually silence the phone here at this hour") : r(0f, "");
            }
            case MetroStart.K_UNUSUAL: {
                Learn.Unusual u = offset != 0 ? null : Learn.unusual(c);
                return u != null && hr >= 12 ? r(evening ? 0.6f : 0.45f, u.label + " far more than usual today") : r(0f, "");
            }
            case MetroStart.K_WEEK: {
                boolean sunday = k.get(Calendar.DAY_OF_WEEK) == Calendar.SUNDAY;
                if (!sunday || hr < 16) return r(0f, "");
                Moments.week(c, d);                                  // started early, ready by the time it shows
                return home ? r(0.7f, "Sunday evening: the week") : r(0.4f, "Sunday evening");
            }
            case MetroStart.K_FOCUS: {
                if (offset != 0) return r(0f, "");
                if (Moments.focusing(c)) return r(0.9f, "focus on until the block ends");
                return Moments.busyNow(c) != null ? r(0.85f, "a busy block in the calendar") : r(0f, "");
            }
            case MetroStart.K_UNANS: if (Moments.focusing(c)) return r(0f, "");
                return offset == 0 && Moments.unanswered(c) != null ? r(0.8f, "a starred contact waiting over 3 h") : r(0f, "");
            case MetroStart.K_GOLDEN: {
                long[] g = Moments.golden(d);
                if (g == null || now < g[0] - 30 * 60000L || now >= g[1]) return r(0f, "");
                double cl = Moments.cloudAt(d, g[1]);
                if (Double.isNaN(cl) || cl >= 40) return r(0f, "");
                return out ? r(0.75f, "golden hour, clear sky, and you're out") : r(0.5f, "golden hour, clear sky");
            }
            case MetroStart.K_TRAVEL: return Moments.away(c, d) ? r(0.8f, "a different time zone from home") : r(0f, "");
            default: return 0;
        }
    }

    /** the page for now, on the calling thread with a snapshot of the app list taken here (the main thread only) */
    static ArrayList<MetroStart.Tile> build(MetroStart s, HudRenderer.Data d, int situ, ArrayList<MetroStart.Tile> prev) {
        return build(s, d, situ, prev, new ArrayList<HudLauncher.App>(s.l.apps));
    }

    /**
     * The page for now; prev is what is shown (for stickiness), all a snapshot of the app list. Safe off the main
     * thread: it reads the launcher only through all, and its shared maps (why, conf, confKey) are written under the
     * Compose lock, which readers take too.
     */
    static synchronized ArrayList<MetroStart.Tile> build(MetroStart s, HudRenderer.Data d, int situ, ArrayList<MetroStart.Tile> prev, ArrayList<HudLauncher.App> all) {
        Context c = s.l;
        long cpu0 = android.os.SystemClock.currentThreadTimeMillis();
        SharedPreferences p = Prefs.of(c);
        Morph.load(p); Morph.totals.clear();
        String[] cx = Morph.ctx(c, d);
        java.util.Set<String> pins = set(p, "nwPin"), hides = set(p, "nwHide");
        java.util.HashSet<String> was = new java.util.HashSet<String>();
        if (prev != null) for (MetroStart.Tile t : prev) was.add(Morph.key(t));
        final HashMap<Integer, Float> sc = new HashMap<Integer, Float>();
        long nowMs = System.currentTimeMillis() + offset;
        boolean lowBat = d != null && !d.charging && d.battery >= 0 && d.battery < 15;
        boolean saver = false;
        try { saver = ((android.os.PowerManager) c.getSystemService(Context.POWER_SERVICE)).isPowerSaveMode(); } catch (Exception ignored) { }
        saving = saver || (d != null && !d.charging && d.battery >= 0 && d.battery <= 20);
        learning = Morph.total(cx[0]) < 12;
        Calendar kq = Calendar.getInstance(); kq.setTimeInMillis(nowMs);
        int hq = kq.get(Calendar.HOUR_OF_DAY);
        android.location.Location fx = Places.fix;
        boolean atHome = Situ.atHome() || (fx != null && "home".equals(Places.at(c, fx)));
        if (atHome) Moments.learnHome(c, d);                      // home's time zone, for the travel tile
        int st = offset != 0 ? 0 : s.startSitu(d, nowMs);
        quiet = Learn.quiet(c, nowMs) && atHome && !Link.mediaActive() && st == 0;   // learnt sleep window, else 23-06
        if (offset == 0) Learn.battery(c, d);
        int sa = lowBat ? Metro.SA_LOWBAT : saving ? Metro.SA_SAVING : quiet ? Metro.SA_QUIET : Moments.away(c, d) ? Metro.SA_TRAVEL : 0;
        if (sa != Metro.situAcc) { Metro.situAcc = sa; Metro.loadAccent(p); }   // the accent follows the situation
        for (int k : LIVE) {
            String key = "k:" + k;
            if (hides.contains(key) || isAway(cx[0], key)) continue;
            boolean heavy = false;
            for (int h : HEAVY) if (h == k) heavy = true;
            if (saving && heavy) continue;                        // battery saving: no map, sky or scanning tiles
            float base = rule(c, k, d, situ, cx), use = Morph.usage(cx, key), less = Morph.usage(cx, "-" + key);
            float ch = Morph.chain(c, key), rh = Morph.rhythm(key);
            float learnt = 0.2f * use + 0.25f * Math.min(1, ch / 3f) + 0.2f * Math.min(1, rh / 4f);
            // nothing for it to show now (its rule says 0) and no habit behind it (a routine or a weekly rhythm): having
            // opened it here before does not bring it back on its own (it kept the spending tile on every day)
            if (base <= 0 && ch < 2 && rh < 2.5f) learnt = Math.min(learnt, 0.1f);
            float v = 0.8f * base + learnt - 0.35f * less;      // "less of this" here counts against it
            String rs = reason == null ? "" : reason;
            if (ch >= 2) rs += (rs.isEmpty() ? "" : " \u00b7 ") + "you often open it after " + label(all, Morph.lastKey);
            if (rh >= 2.5f) rs += (rs.isEmpty() ? "" : " \u00b7 ") + "you usually open it on " + day(kq.get(Calendar.DAY_OF_WEEK)) + "s about now";
            if (use >= 0.3f) rs += (rs.isEmpty() ? "" : " \u00b7 ") + "you open it " + Math.round(use * 100) + " % of the time like this";
            if (less >= 0.3f) rs += (rs.isEmpty() ? "" : " \u00b7 ") + "you asked for less of it here";
            if (pins.contains(key)) { v += 1; rs = "you keep it here"; }
            boolean sticky = was.contains(key);                   // stickiness after the learnt factor, and only for a tile that still earns a place
            conf.put(k, base >= 0.7f ? 1f : Features.confidence(cx));   // a strong rule is sure; a learnt guess as sure as its data
            if (conf.get(k) < 0.9f) rs += (rs.isEmpty() ? "" : " \u00b7 ") + Math.round(conf.get(k) * 100) + " % sure";
            float tf = Learn.tileFactor(c, cx[1], key);             // what taps and refusals here taught (Thompson sampling)
            if (tf > 1.1f) rs += (rs.isEmpty() ? "" : " \u00b7 ") + "you tend to use it here";
            v *= tf;
            if (sticky && v >= 0.2f) v += STICK;
            sc.put(k, v); why.put(key, rs);
        }
        ArrayList<MetroStart.Tile> L = new ArrayList<MetroStart.Tile>();
        L0 = L;
        java.util.HashSet<Integer> used = new java.util.HashSet<Integer>();
        boolean walking = situ == Situ.MOVING;
        int ctxN = walking ? 2 : lowBat ? 1 : 2, appN = walking || quiet ? 2 : lowBat ? 2 : 4, moreN = walking || lowBat || quiet ? 0 : saving ? 2 : 4;
        // the moment, named (for the banner when it changes)
        String leaving = offset != 0 ? null : Places.leavingSoon(c), arr = offset != 0 ? null : Places.justArrived();
        String moment = st != 0 ? Situ.NAME[st] : leaving != null ? "LEAVING " + leaving.toUpperCase(java.util.Locale.ROOT)
                : arr != null ? "ARRIVED " + arr.toUpperCase(java.util.Locale.ROOT) : lowBat ? "LOW BATTERY" : quiet ? "QUIET HOURS" : saving ? "SAVING BATTERY" : Situ.headphones() ? "HEADPHONES" : "";
        if (offset == 0 && !moment.equals(causeWas == null ? "" : causeWas)) { causeWas = moment; if (!moment.isEmpty()) { cause = moment; causeAt = android.os.SystemClock.uptimeMillis(); } }
        // hero: a meeting to join, the situation, a live conversation, else what scores 0.9, else the clock
        int join = -1;
        if (d != null) for (int i = 0; i < Math.min(2, d.calN); i++) if (d.calLink[i] != null && !d.calAll[i] && d.calB[i] - nowMs < 5 * 60000L && d.calE[i] > nowMs) { join = i; break; }
        Moments.focusExpire(c);                                   // a focus past its block's end: Do Not Disturb off again
        String chat = lowBat || offset != 0 || Moments.focusing(c) ? null : chatKey();
        if (join >= 0) { L.add(new MetroStart.Tile(MetroStart.K_JOIN, MetroStart.S_WIDE, MetroStart.enc(d.calLink[join] + "|" + (d.calT[join] == null ? "" : d.calT[join])))); why.put("k:" + MetroStart.K_JOIN, "a meeting with a link starts within 5 min"); }
        else if (st != 0 && st != Situ.TRANSIT) L.add(new MetroStart.Tile(MetroStart.K_SITU, MetroStart.S_WIDE, null));
        else {
            int hero = MetroStart.K_CLOCK; float hv = quiet ? 9f : 0.9f;   // quiet hours: the clock, unless a sign-in code arrives
            for (int k : new int[]{MetroStart.K_CODE, MetroStart.K_BRIEF, MetroStart.K_TRAIL, MetroStart.K_REMIND, MetroStart.K_DELAY, MetroStart.K_NAV, MetroStart.K_AWAY, MetroStart.K_FLIGHT, MetroStart.K_RAIL, MetroStart.K_LEAVE, MetroStart.K_DEPART, MetroStart.K_MUSIC, MetroStart.K_CAL, MetroStart.K_DEVS, MetroStart.K_BATT, MetroStart.K_AURORA, MetroStart.K_WX})
                if (sc.containsKey(k) && sc.get(k) - (was.contains("k:" + k) ? STICK : 0) >= hv) { hero = k; hv = sc.get(k); }
            if (quiet && sc.containsKey(MetroStart.K_CODE) && sc.get(MetroStart.K_CODE) >= 0.75f) hero = MetroStart.K_CODE;
            if (hides.contains("k:" + hero)) hero = MetroStart.K_CLOCK;
            L.add(new MetroStart.Tile(hero, MetroStart.allowedSize(hero, MetroStart.S_WIDE) ? MetroStart.S_WIDE : MetroStart.S_MEDIUM, null));
            used.add(hero);
        }
        if (chat != null) { L.add(new MetroStart.Tile(MetroStart.K_CHAT, MetroStart.S_WIDE, chat)); why.put("k:" + MetroStart.K_CHAT, "several messages from one person in the last 10 min"); }
        ArrayList<Integer> order = new ArrayList<Integer>(sc.keySet());
        java.util.Collections.sort(order, new java.util.Comparator<Integer>() { public int compare(Integer a, Integer b) { return Float.compare(sc.get(b), sc.get(a)); } });
        if (lowBat) { L.add(new MetroStart.Tile(MetroStart.K_BATT, MetroStart.S_MEDIUM, null)); used.add(MetroStart.K_BATT); }
        // context row (the clock first when it isn't the hero); fewer and larger while walking or on a low battery
        int ctx = 0;
        if (!used.contains(MetroStart.K_CLOCK) && !hides.contains("k:" + MetroStart.K_CLOCK)) { L.add(new MetroStart.Tile(MetroStart.K_CLOCK, MetroStart.S_MEDIUM, null)); used.add(MetroStart.K_CLOCK); ctx++; }
        if (Prefs.of(s.l).getBoolean("nowSpend", true) && !used.contains(MetroStart.K_SPEND)) {   // spending: always on now (Settings › Now › Spending tile)
            L.add(new MetroStart.Tile(MetroStart.K_SPEND, MetroStart.S_MEDIUM, null)); used.add(MetroStart.K_SPEND); why.put("k:" + MetroStart.K_SPEND, "pinned: spending"); ctx++;
        }
        if (quiet) {                                              // night at home: tomorrow's first event and a timer, then two apps
            order = new ArrayList<Integer>();
            for (int k : new int[]{MetroStart.K_SHUT, MetroStart.K_BED, MetroStart.K_CAL, MetroStart.K_TIMER}) if (sc.containsKey(k) && ((k != MetroStart.K_BED && k != MetroStart.K_SHUT) || sc.get(k) > 0.3f)) { order.add(k); sc.put(k, Math.max(0.6f, sc.get(k))); why.put("k:" + k, "quiet hours at home"); }
        }
        for (int k : order) {
            if (ctx >= ctxN) break;
            if (used.contains(k) || sc.get(k) < 0.25f) continue;
            L.add(new MetroStart.Tile(k, walking ? (MetroStart.allowedSize(k, MetroStart.S_WIDE) ? MetroStart.S_WIDE : MetroStart.S_MEDIUM) : size(k, sc.get(k), MetroStart.S_MEDIUM), null));
            used.add(k); ctx++;
        }
        // apps for now
        ArrayList<String> keys = new ArrayList<String>();
        for (HudLauncher.App a : all) if (!s.l.hidden(a) && !hides.contains("a:" + a.key) && !isAway(cx[0], "a:" + a.key)) keys.add(a.key);
        ArrayList<String> apps = new ArrayList<String>();
        java.util.HashSet<String> grow = new java.util.HashSet<String>();
        for (String k : pins) if (k.startsWith("a:") && keys.contains(k.substring(2))) { apps.add(k.substring(2)); why.put(k, "you keep it here"); }
        // routines: what you usually open after the last thing (it grows), then weekly habits for this hour
        String nx = null; float nb = 2f;
        for (String k : keys) { float v = Morph.chain(c, "a:" + k); if (v >= nb && !apps.contains(k)) { nb = v; nx = k; } }
        confKey.clear();
        float learntConf = Features.confidence(cx);
        if (nx != null) { apps.add(0, nx); grow.add(nx); confKey.put("a:" + nx, learntConf); why.put("a:" + nx, "you often open it after " + label(all, Morph.lastKey)); }
        String hb = null; float hbv = 2.5f;
        for (String k : keys) { float v = Morph.rhythm("a:" + k); if (v >= hbv && !apps.contains(k)) { hbv = v; hb = k; } }
        if (hb != null && apps.size() < appN) { apps.add(hb); confKey.put("a:" + hb, learntConf); why.put("a:" + hb, "you usually open it on " + day(kq.get(Calendar.DAY_OF_WEEK)) + "s about now"); }
        HudLauncher.App recent = null;
        for (HudLauncher.App a : all) if (keys.contains(a.key) && nowMs - a.last < 20 * 60000L && (recent == null || a.last > recent.last)) recent = a;
        if (recent != null && !apps.contains(recent.key)) { apps.add(recent.key); why.put("a:" + recent.key, "you used it in the last 20 min"); }
        for (String k : Morph.topApps(c, keys, 10)) {
            if (apps.size() >= appN) break;
            if (apps.contains(k) || Morph.usage(cx, "-a:" + k) >= 0.3f) continue;
            apps.add(k); confKey.put("a:" + k, learntConf); why.put("a:" + k, "you open it " + Math.round(Morph.usage(cx, "a:" + k) * 100) + " % of the time like this");
        }
        if (apps.size() < appN) {                                 // not learnt yet: the most frequent
            ArrayList<HudLauncher.App> fr = new ArrayList<HudLauncher.App>();
            for (HudLauncher.App a : all) if (keys.contains(a.key)) fr.add(a);
            final long t0 = nowMs;
            java.util.Collections.sort(fr, new java.util.Comparator<HudLauncher.App>() { public int compare(HudLauncher.App x, HudLauncher.App y) { return Float.compare(y.now(t0), x.now(t0)); } });
            for (HudLauncher.App a : fr) { if (apps.size() >= appN) break; if (!apps.contains(a.key)) { apps.add(a.key); why.put("a:" + a.key, "one of your most used apps"); } }
        }
        for (int i = 0; i < (MetroStart.appTiles(c) ? Math.min(appN, apps.size()) : 0); i++) {
            float u = Morph.usage(cx, "a:" + apps.get(i));
            L.add(new MetroStart.Tile(MetroStart.K_APP, walking || grow.contains(apps.get(i)) || (i == 0 && u >= 0.6f) ? MetroStart.S_MEDIUM : MetroStart.S_SMALL, apps.get(i)));
        }
        int more = 0;
        for (int k : order) {
            if (more >= moreN) break;
            if (used.contains(k) || sc.get(k) < 0.3f) continue;
            L.add(new MetroStart.Tile(k, size(k, sc.get(k), MetroStart.S_SMALL), null));
            used.add(k); more++;
        }
        L = gather(L, sc, true, true);                            // related tiles together; related widgets stacked
        boolean player = false;                                   // music playing: one tile for it, as big as its cover deserves
        for (MetroStart.Tile t : L) if (t.kind == MetroStart.K_MUSIC) { player = true; if (Link.mediaActive() && Link.mArt != null && !Link.mArt.isRecycled()) t.size = MetroStart.S_LARGE; }
        if (player && Link.mediaActive() && Link.mPkg != null)
            for (java.util.Iterator<MetroStart.Tile> it = L.iterator(); it.hasNext(); ) {
                MetroStart.Tile t = it.next();
                HudLauncher.App a = t.kind == MetroStart.K_APP ? find(all, t.key) : null;
                if (a != null && Link.mPkg.equals(a.cn.getPackageName())) it.remove();   // the playing app's own tile: the player is enough
            }
        boolean flying = false;                                   // a flight tile: the apps whose notifications say the same give way
        for (MetroStart.Tile t : L) if (t.kind == MetroStart.K_FLIGHT) flying = true;
        java.util.HashSet<String> air = flying ? Moments.flightPkgs(Moments.flight()) : null;
        if (air != null && !air.isEmpty())
            for (java.util.Iterator<MetroStart.Tile> it = L.iterator(); it.hasNext(); ) {
                MetroStart.Tile t = it.next();
                HudLauncher.App a = t.kind == MetroStart.K_APP && !pins.contains("a:" + t.key) ? find(all, t.key) : null;
                if (a != null && air.contains(a.cn.getPackageName())) it.remove();
            }
        L0 = L;
        stamp(L);                                                 // each tile knows how sure it is
        Cost.add(c, "now page", android.os.SystemClock.currentThreadTimeMillis() - cpu0);
        return L;
    }

    // ================================================================ groups: related tiles sit together, the most relevant first;
    //      related widgets share one stack (swipe sideways for the rest), the most relevant on top
    static final int G_NONE = 0, G_TIME = 1, G_GO = 2, G_SKY = 3, G_NIGHT = 4, G_LAND = 5, G_TALK = 6, G_PHONE = 7, G_BODY = 8, G_MONEY = 9, G_MEDIA = 10;

    static int group(int k) {
        switch (k) {
            case MetroStart.K_CLOCK: case MetroStart.K_CAL: case MetroStart.K_WEEK: case MetroStart.K_LOAD: case MetroStart.K_SLOT: case MetroStart.K_FOCUSWIN: case MetroStart.K_FOCUS: case MetroStart.K_BED: case MetroStart.K_TIMER: case MetroStart.K_REMIND: case MetroStart.K_COUNT: case MetroStart.K_CHECK: case MetroStart.K_GIGS: case MetroStart.K_ROUTINE: case MetroStart.K_BRIEF: case MetroStart.K_SHUT: case MetroStart.K_REPORT: return G_TIME;
            case MetroStart.K_LEAVE: case MetroStart.K_DEPART: case MetroStart.K_DELAY: case MetroStart.K_NAV: case MetroStart.K_GO: case MetroStart.K_RAIL: case MetroStart.K_FLIGHT: case MetroStart.K_TRIP: case MetroStart.K_PARK: case MetroStart.K_AWAY: case MetroStart.K_PLACE: case MetroStart.K_MAP: case MetroStart.K_TRAVEL: return G_GO;
            case MetroStart.K_WX: case MetroStart.K_RAIN: case MetroStart.K_WARN: case MetroStart.K_WINDOW: case MetroStart.K_CLOUD: case MetroStart.K_WIND: case MetroStart.K_SEASON: case MetroStart.K_SKYLINE: case MetroStart.K_GOLDEN: return G_SKY;
            case MetroStart.K_AURORA: case MetroStart.K_BZ: case MetroStart.K_XRAY: case MetroStart.K_DARK: case MetroStart.K_MOON: case MetroStart.K_METEOR: case MetroStart.K_ISS: case MetroStart.K_CSS: case MetroStart.K_TRAIN: case MetroStart.K_PLANE: return G_NIGHT;
            case MetroStart.K_PEAKS: case MetroStart.K_FLOOR: case MetroStart.K_EXPLORE: case MetroStart.K_DRIFT: case MetroStart.K_STORY: case MetroStart.K_PATHS: case MetroStart.K_TRAIL: case MetroStart.K_WALKED: case MetroStart.K_GIG: case MetroStart.K_RECIPE: case MetroStart.K_ASSIGN: case MetroStart.K_METER: return G_LAND;
            case MetroStart.K_CHAT: case MetroStart.K_JOIN: case MetroStart.K_UNANS: case MetroStart.K_RECON: case MetroStart.K_FEED: case MetroStart.K_CONTACT: case MetroStart.K_CODE: case MetroStart.K_PARCEL: return G_TALK;
            case MetroStart.K_BATT: case MetroStart.K_CHARGE: case MetroStart.K_POWER: case MetroStart.K_TEMP: case MetroStart.K_RAM: case MetroStart.K_DISK: case MetroStart.K_NET: case MetroStart.K_NETW: case MetroStart.K_BT: case MetroStart.K_DEVS: case MetroStart.K_UP: case MetroStart.K_OS: case MetroStart.K_SYS: case MetroStart.K_SNOOP: case MetroStart.K_UPDATES: case MetroStart.K_DEAD: case MetroStart.K_LOOPS: case MetroStart.K_UNUSUAL: case MetroStart.K_RINGER: case MetroStart.K_THREAT: return G_PHONE;
            case MetroStart.K_STEPS: case MetroStart.K_ENERGY: case MetroStart.K_SHIFT: case MetroStart.K_SOCIAL: case MetroStart.K_HOLIDAY: case MetroStart.K_VOCAB: return G_BODY;
            case MetroStart.K_SPEND: case MetroStart.K_SUBS: return G_MONEY;
            case MetroStart.K_MUSIC: case MetroStart.K_PHOTOS: case MetroStart.K_YEAR: return G_MEDIA;
            default: return G_NONE;
        }
    }

    static boolean widget(int k) { for (int w : MetroStart.WIDGETS) if (w == k) return true; return false; }

    /** L with each group's tiles together where its first tile is, by score (kind to score) within the group; with
     *  stack, a group's widgets go into one stack under the best of them. keepFirst: the first tile (the hero) stays
     *  first and is never stacked; its group follows it */
    static ArrayList<MetroStart.Tile> gather(ArrayList<MetroStart.Tile> L, final java.util.Map<Integer, Float> sc, boolean stack, boolean keepFirst) {
        ArrayList<MetroStart.Tile> out = new ArrayList<MetroStart.Tile>();
        boolean[] done = new boolean[L.size()];
        for (int i = 0; i < L.size(); i++) {
            if (done[i]) continue;
            MetroStart.Tile t = L.get(i); int g = group(t.kind);
            done[i] = true;
            if (g == G_NONE) { out.add(t); continue; }
            ArrayList<MetroStart.Tile> mem = new ArrayList<MetroStart.Tile>();
            boolean hero = keepFirst && i == 0;
            if (!hero) mem.add(t); else out.add(t);
            for (int j = i + 1; j < L.size(); j++) if (!done[j] && group(L.get(j).kind) == g) { mem.add(L.get(j)); done[j] = true; }
            java.util.Collections.sort(mem, new java.util.Comparator<MetroStart.Tile>() { public int compare(MetroStart.Tile a, MetroStart.Tile b) {
                return Float.compare(score(sc, b.kind), score(sc, a.kind)); } });   // stable: ties keep their order
            if (stack) {
                MetroStart.Tile top = null;
                for (java.util.Iterator<MetroStart.Tile> it = mem.iterator(); it.hasNext(); ) {
                    MetroStart.Tile m = it.next();
                    if (!widget(m.kind) || m.stack != null || (top != null && !MetroStart.allowedSize(m.kind, top.size))) continue;
                    if (top == null) { top = m; continue; }
                    if (top.stack == null) top.stack = new ArrayList<MetroStart.Tile>();
                    m.size = top.size; top.stack.add(m); it.remove();
                }
            }
            out.addAll(mem);
        }
        return out;
    }

    static float score(java.util.Map<Integer, Float> sc, int k) { Float f = sc.get(k); return f == null ? 0 : Math.round(f * 10) / 10f; }

    /** size by importance: 0.85 and up wide, 0.55 and up medium, else small; never below the slot's own floor (the
     *  context row stays at least medium) and only sizes the tile allows */
    static final HashMap<Integer, Float> conf = new HashMap<Integer, Float>();
    static ArrayList<MetroStart.Tile> L0;

    /** each live tile's confidence onto it, once the page is built */
    static final HashMap<String, Float> confKey = new HashMap<String, Float>();   // apps placed by a learnt guess: how sure
    static synchronized void stamp(ArrayList<MetroStart.Tile> L) { for (MetroStart.Tile t : L) { Float f = t.kind == MetroStart.K_APP ? confKey.get("a:" + t.key) : conf.get(t.kind); t.conf = f == null ? 1 : f; } }

    static String clock(long ms) { return Days.hm(ms); }

    static int size(int kind, float score, int floor) {
        int want = score >= 0.85f ? MetroStart.S_WIDE : score >= 0.55f ? MetroStart.S_MEDIUM : MetroStart.S_SMALL;
        if (floor == MetroStart.S_MEDIUM && want == MetroStart.S_SMALL) want = MetroStart.S_MEDIUM;
        for (int z : new int[]{want, MetroStart.S_MEDIUM, MetroStart.S_SMALL, MetroStart.S_WIDE}) if (MetroStart.allowedSize(kind, z)) return z;
        return MetroStart.S_SMALL;
    }

    /** "a:<app key>" or "k:<kind>" as a short name for the why line */
    static HudLauncher.App find(ArrayList<HudLauncher.App> all, String key) { for (HudLauncher.App a : all) if (a.key.equals(key)) return a; return null; }

    static String label(ArrayList<HudLauncher.App> all, String key) {
        if (key == null) return "that";
        if (key.startsWith("a:")) { HudLauncher.App a = find(all, key.substring(2)); return a == null ? "that app" : a.label; }
        try { return MetroStart.kindName(Integer.parseInt(key.substring(2).split(":")[0])).toLowerCase(java.util.Locale.getDefault()); } catch (Exception e) { return "that"; }
    }

    /** a conversation going on: three or more messages from one sender (same app and title) in the last 10 minutes,
     *  the newest one's notification key; null otherwise */
    static String chatKey() {
        long now = System.currentTimeMillis();
        HashMap<String, Integer> n = new HashMap<String, Integer>();
        String best = null; long bw = 0;
        for (int i = 0; i < Link.nKey.length && i < Link.nWhen.length; i++) {
            if (i >= Link.nReply.length || !Link.nReply[i] || now - Link.nWhen[i] > 10 * 60000L) continue;
            String who = Link.nPkg[i] + "|" + (i < Link.nTitle.length ? Link.nTitle[i] : "");
            Integer c0 = n.get(who); n.put(who, c0 == null ? 1 : c0 + 1);
        }
        for (int i = 0; i < Link.nKey.length && i < Link.nWhen.length; i++) {
            if (i >= Link.nReply.length || !Link.nReply[i]) continue;
            String who = Link.nPkg[i] + "|" + (i < Link.nTitle.length ? Link.nTitle[i] : "");
            Integer c0 = n.get(who);
            if (c0 != null && c0 >= 3 && Link.nWhen[i] > bw) { bw = Link.nWhen[i]; best = Link.nKey[i]; }
        }
        // Link folds a conversation into one notification with the messages in its text; count lines then
        if (best == null) for (int i = 0; i < Link.nKey.length && i < Link.nWhen.length; i++) {
            if (i >= Link.nReply.length || !Link.nReply[i] || now - Link.nWhen[i] > 10 * 60000L || i >= Link.nText.length || Link.nText[i] == null) continue;
            if (Link.nText[i].split("\n").length >= 3 && Link.nWhen[i] > bw) { bw = Link.nWhen[i]; best = Link.nKey[i]; }
        }
        return best;
    }

    /** same tiles in the same places and sizes */
    static boolean same(ArrayList<MetroStart.Tile> a, ArrayList<MetroStart.Tile> b) {
        if (a == null || b == null || a.size() != b.size()) return false;
        for (int i = 0; i < a.size(); i++) {
            if (!Morph.key(a.get(i)).equals(Morph.key(b.get(i))) || a.get(i).size != b.get(i).size) return false;
            int na = a.get(i).stack == null ? 0 : a.get(i).stack.size(), nb = b.get(i).stack == null ? 0 : b.get(i).stack.size();
            if (na != nb) return false;
            for (int j = 0; j < na; j++) if (!Morph.key(a.get(i).stack.get(j)).equals(Morph.key(b.get(i).stack.get(j)))) return false;
        }
        return true;
    }
}
