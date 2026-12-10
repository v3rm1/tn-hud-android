package com.tokyonight.hud.live;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.Calendar;

/**
 * The moments' rules: rule(kind) scores how much a moment matters now, 0..1, with a one-line reason. The scores are plain
 * rules (time of day, weekday, home / work / out, situation, headphones, car, charging, battery, music, notifications,
 * the next event, darkness and aurora, steps, transit nearby, missing devices). The lock screen and the pull-down show
 * the winners (MetroLock); tick keeps the context they read.
 */
final class Compose {
    static String reason;                                         // set by rule() alongside its score
    static volatile long offset;                                  // rules asked about now + offset (0: now)
    static volatile boolean quiet;                                // night at home, nothing going on (tick)

    /** The context the rules read and what is learnt alongside it: quiet (the learnt sleep window, else 23-06, at home,
     *  no music, no situation), home's time zone (the travel moment), the battery curve, a focus past its end, and the
     *  accent for the situation (low battery, saving, quiet, away). Run on fresh data while start shows
     *  (MetroStart.dataIn); it used to run inside the now page's build. */
    static void tick(Context c, HudRenderer.Data d, int situ) {
        long now = System.currentTimeMillis();
        boolean lowBat = d != null && !d.charging && d.battery >= 0 && d.battery < 15;
        boolean saver = false;
        try { saver = ((android.os.PowerManager) c.getSystemService(Context.POWER_SERVICE)).isPowerSaveMode(); } catch (Exception ignored) { }
        boolean saving = saver || (d != null && !d.charging && d.battery >= 0 && d.battery <= 20);
        android.location.Location fx = Places.fix;
        boolean atHome = Situ.atHome() || (fx != null && "home".equals(Places.at(c, fx)));
        if (atHome) Moments.learnHome(c, d);                      // home's time zone, for the travel moment
        quiet = Learn.quiet(c, now) && atHome && !Link.mediaActive() && situ == 0;
        Learn.battery(c, d);
        Moments.focusExpire(c);                                   // a focus past its block's end: Do Not Disturb off again
        int sa = lowBat ? Metro.SA_LOWBAT : saving ? Metro.SA_SAVING : quiet ? Metro.SA_QUIET : Moments.away(c, d) ? Metro.SA_TRAVEL : 0;
        if (sa != Metro.situAcc) { Metro.situAcc = sa; Metro.loadAccent(Prefs.of(c)); }   // the accent follows the situation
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

    static String clock(long ms) { return Days.hm(ms); }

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
                if (offset != 0 || quiet) return r(0f, "");
                java.util.ArrayList<String> td = Tasks.open(c);
                Flow.Slot sl = Flow.slot(c, td);
                if (sl == null || td.isEmpty()) return r(0f, "");
                long in = (sl.from - now) / 60000;
                return in <= 30 ? r(0.6f, "free time coming, and " + td.size() + " things to do") : r(0.3f, "a gap later today");
            }
            case MetroStart.K_REMIND: {
                if (offset != 0) return r(0f, "");
                return !Flow.arrived(c, Tasks.open(c)).isEmpty() ? r(0.96f, "you're where a to-do belongs") : r(0f, "");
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
}
