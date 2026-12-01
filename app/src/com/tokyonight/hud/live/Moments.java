package com.tokyonight.hud.live;

import android.content.Context;

import java.util.Calendar;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Short-lived things "now" can show, found in notifications (TN-HUD Link), the alarm clock and the forecast:
 *
 *   sign-in code   a 4 to 8 digit code in a notification that says code, PIN, TAN, OTP and the like, for 5 minutes
 *   parcel         a delivery app's notification (or any that says "out for delivery", "wird heute zugestellt", ...)
 *   rail ticket    a notification from a rail or transit app: departure time, platform, delay, coach and seat
 *   bedtime        the next alarm (any clock app), and the hours of sleep if you went to bed now
 *   pickup         a parcel waiting at a Packstation, parcel shop or locker: its pickup code and station (the parcel tile)
 *   leave now      the next event within 3 h with a place: when to leave, from the straight-line distance (walk, transit, car)
 *   flight         an airline, travel or Wallet notification: boarding time, departure, gate, flight number, delay
 *   charge         while charging, when it reaches 80 % and full; a low battery on a morning with plans
 *   unanswered     a starred contact's message still unread after 3 h, or their missed call not returned
 *   week           Sunday evening: the week's steps, screen time against last week, the busiest day
 *   focus          during a calendar block marked busy: one tap sets Do Not Disturb (priority) and hides feeds until it ends
 *   golden hour    from half an hour before golden hour until sunset, when the sky is mostly clear
 *   travel         only when the time zone where you are (from the forecast for your location) differs from home's
 *                  (learnt as the forecast's time zone while you are at home; pref plHomeTz)
 *
 * Everything here is read on demand from what is already on the phone; only the travel tile's exchange rate goes out to
 * the network (frankfurter.app, ECB rates, once a day, and only while the travel tile would show).
 */
final class Moments {
    static final long CODE_MS = 5 * 60000L;

    // ---------------------------------------------------------------- sign-in codes
    static final Pattern CODE_KW = Pattern.compile("(?i)(code|otp|\\bpin\\b|\\btan\\b|passcode|verif|bestätigung|sicherheits|anmelde|login|kode|engangs)");
    static final Pattern CODE = Pattern.compile("(?<![\\d+.,:/-])(\\d{4,8})(?![\\d.,:/])");

    /** {code, app name} from the newest notification of the last 5 minutes that carries one, or null */
    static String[] code() {
        long now = System.currentTimeMillis(), best = 0;
        String[] out = null;
        for (int i = 0; i < Link.nKey.length && i < Link.nWhen.length; i++) {
            if (now - Link.nWhen[i] > CODE_MS || Link.nWhen[i] <= best) continue;
            String s = str(Link.nTitle, i) + " " + str(Link.nText, i);
            if (!CODE_KW.matcher(s).find() || pickupNote(i)) continue;
            Matcher m = CODE.matcher(s);
            String pick = null;
            while (m.find()) { String g = m.group(1); if (pick == null || g.length() == 6) pick = g; if (g.length() == 6) break; }
            if (pick == null || looksLikeYear(pick)) continue;
            best = Link.nWhen[i];
            out = new String[]{pick, str(Link.nApp, i)};
        }
        return out;
    }

    static boolean looksLikeYear(String s) { return s.length() == 4 && (s.startsWith("19") || s.startsWith("20")); }

    // ---------------------------------------------------------------- parcels
    static final String[] PARCEL_PKGS = {"de.dhl.", "com.dhl.", "de.deutschepost.", "de.hermes", "com.hermes", "de.dpd", "com.dpd", "com.ups.", "com.fedex.",
            "de.gls", "com.gls", "com.amazon.mshop", "com.amazon.windowshop", "no.posten", "com.postnord", "com.bring", "com.instabox", "nl.postnl"};
    static final Pattern PARCEL = Pattern.compile("(?i)(out for delivery|arriving today|arrives today|delivery today|delivered today|on (its|the) way to you"
            + "|wird heute zugestellt|heute zugestellt|in zustellung|zustellung heute|kommt heute|unterwegs zu dir|zustellfenster|zeitfenster"
            + "|leveres i dag|ute for levering|kommer i dag)");
    static final Pattern WINDOW = Pattern.compile("(\\d{1,2}[:.]\\d{2})\\s*(?:-|–|bis|to|til)\\s*(\\d{1,2}[:.]\\d{2})");

    static boolean pkgIn(String pkg, String[] L) {
        if (pkg == null) return false;
        String p = pkg.toLowerCase(Locale.ROOT);
        for (String x : L) if (p.startsWith(x)) return true;
        return false;
    }

    /** the notification about a parcel arriving, or -1 */
    static int parcel() {
        for (int i = 0; i < Link.nKey.length; i++)                // a parcel waiting to be picked up comes first
            if ((pkgIn(str(Link.nPkg, i), PARCEL_PKGS) || STATION.matcher(str(Link.nTitle, i) + " " + str(Link.nText, i)).find()) && pickupNote(i)) return i;
        for (int i = 0; i < Link.nKey.length; i++) {
            String s = str(Link.nTitle, i) + " " + str(Link.nText, i);
            if (PARCEL.matcher(s).find()) return i;
        }
        for (int i = 0; i < Link.nKey.length; i++) if (pkgIn(str(Link.nPkg, i), PARCEL_PKGS)) return i;
        return -1;
    }

    /** "12:00–14:00" from a parcel notification, or null */
    static String window(int i) {
        Matcher m = WINDOW.matcher(str(Link.nTitle, i) + " " + str(Link.nText, i));
        return m.find() ? m.group(1).replace('.', ':') + "–" + m.group(2).replace('.', ':') : null;
    }

    // ---------------------------------------------------------------- rail tickets
    static final String[] RAIL_PKGS = {"de.hafas.", "de.db.", "de.bahn", "com.bahn", "de.dbregio", "no.entur", "no.vy", "no.ruter", "no.skyss", "no.atb",
            "de.bwegt", "de.vvs", "de.kvv", "de.rnv", "de.swu", "de.naldo", "de.ding", "com.trainline", "com.thetrainline", "de.flix", "com.flixbus"};
    static final Pattern TIME = Pattern.compile("\\b([01]?\\d|2[0-3]):([0-5]\\d)\\b");
    static final Pattern PLATFORM = Pattern.compile("(?i)\\b(gleis|gl\\.|platform|plattform|spor|steig|bstg)\\s*([0-9]{1,2}[a-z]?)");
    static final Pattern DELAY = Pattern.compile("\\+\\s?(\\d{1,3})(?:\\s?min)?\\b");
    static final Pattern COACH = Pattern.compile("(?i)\\b(wagen|wg\\.|coach|car|vogn)\\s*(\\d{1,3})");
    static final Pattern SEAT = Pattern.compile("(?i)\\b(platz|pl\\.|seat|sete|plass)\\s*(\\d{1,3}[a-z]?)");

    static final class Rail { int note; long dep; String platform, coach, seat, title; int delay = -1; }

    /** the rail or transit app's notification about a trip, parsed; null when there is none */
    static Rail rail() {
        for (int i = 0; i < Link.nKey.length; i++) {
            if (!pkgIn(str(Link.nPkg, i), RAIL_PKGS)) continue;
            String s = str(Link.nTitle, i) + " \n" + str(Link.nText, i);
            Matcher tm = TIME.matcher(s), pm = PLATFORM.matcher(s);
            boolean hasTime = tm.find(), hasPl = pm.find();
            if (!hasTime && !hasPl) continue;
            Rail r = new Rail();
            r.note = i;
            r.title = str(Link.nTitle, i);
            if (hasTime) {
                Calendar k = Calendar.getInstance();
                k.set(Calendar.HOUR_OF_DAY, Integer.parseInt(tm.group(1))); k.set(Calendar.MINUTE, Integer.parseInt(tm.group(2))); k.set(Calendar.SECOND, 0);
                if (k.getTimeInMillis() < System.currentTimeMillis() - 3 * 3600000L) k.add(Calendar.DAY_OF_YEAR, 1);
                r.dep = k.getTimeInMillis();
            }
            if (hasPl) r.platform = pm.group(2);
            Matcher m = DELAY.matcher(s); if (m.find()) r.delay = Integer.parseInt(m.group(1));
            m = COACH.matcher(s); if (m.find()) r.coach = m.group(2);
            m = SEAT.matcher(s); if (m.find()) r.seat = m.group(2);
            return r;
        }
        return null;
    }

    // ---------------------------------------------------------------- bedtime
    /** the next wake-up alarm set in any clock app (ms), or 0. Samsung Clock registers its bedtime reminder as an alarm
     *  clock too (SCHEDULE_BEDTIME_NOTIFY, shown with a broadcast rather than an activity), so when that is next, the real
     *  alarm behind it comes from the alarm dump through Shizuku; without Shizuku there is no time rather than a wrong one */
    static long nextAlarm(Context c) {
        try {
            android.app.AlarmManager am = (android.app.AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
            android.app.AlarmManager.AlarmClockInfo a = am.getNextAlarmClock();
            if (a == null) return 0;
            if (!reminder(a)) return a.getTriggerTime();
            long now = System.currentTimeMillis();
            if (now - wakeAt > 15 * 60000L || (wake > 0 && wake < now)) { wakeAt = now; new Thread(new Runnable() { public void run() { wake = wakeFromDump(); } }).start(); }
            return wake > a.getTriggerTime() ? wake : 0;
        } catch (Throwable t) { return 0; }
    }

    static volatile long wake, wakeAt;

    /** an alarm clock entry that opens no screen (PendingIntent.isActivity, API 31) is a reminder, not an alarm */
    static boolean reminder(android.app.AlarmManager.AlarmClockInfo a) {
        android.app.PendingIntent pi = a.getShowIntent();
        if (pi == null) return false;
        try { return !(Boolean) pi.getClass().getMethod("isActivity").invoke(pi); } catch (Throwable t) { return false; }
    }

    static final Pattern TRIGGER = Pattern.compile("triggerTime=(\\d{4}-\\d\\d-\\d\\d \\d\\d:\\d\\d:\\d\\d)");

    /** the earliest future alarm clock in dumpsys alarm whose show intent opens an activity, or 0. Blocking. */
    static long wakeFromDump() {
        if (!Priv.ready()) return 0;
        String o = Priv.run("dumpsys alarm | grep -A2 'Alarm clock:'");
        if (o == null) return 0;
        java.text.SimpleDateFormat f = new java.text.SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.ROOT);
        long now = System.currentTimeMillis(), best = 0, t = 0;
        for (String l : o.split("\n")) {
            Matcher m = TRIGGER.matcher(l);
            if (m.find()) { try { t = f.parse(m.group(1)).getTime(); } catch (Throwable e) { t = 0; } continue; }
            if (l.contains("showIntent=") && l.contains("startActivity") && t > now && (best == 0 || t < best)) best = t;
        }
        return best;
    }

    // ---------------------------------------------------------------- travel
    /** home's time zone: learnt while at home, else the phone's own until then */
    static String homeTz(Context c) {
        String z = c.getSharedPreferences("hud", Context.MODE_PRIVATE).getString("plHomeTz", null);
        return z != null ? z : java.util.TimeZone.getDefault().getID();
    }

    /** at home: remember the forecast's time zone as home's */
    static void learnHome(Context c, HudRenderer.Data d) {
        if (d == null || d.locTz == null) return;
        android.content.SharedPreferences p = c.getSharedPreferences("hud", Context.MODE_PRIVATE);
        if (!d.locTz.equals(p.getString("plHomeTz", null))) p.edit().putString("plHomeTz", d.locTz).apply();
    }

    /** the time zone where you are differs from home's (compared by their offsets now, so same-offset zones count as home) */
    static boolean away(Context c, HudRenderer.Data d) {
        if (d == null || d.locTz == null || d.locOff == Integer.MIN_VALUE) return false;
        long now = System.currentTimeMillis();
        return java.util.TimeZone.getTimeZone(homeTz(c)).getOffset(now) / 1000 != d.locOff;
    }

    static String localCurrency(Context c) { return currencyOf(country(c, false)); }
    static String homeCurrency(Context c) { return currencyOf(country(c, true)); }

    /** the SIM's country (home) or the mobile network's (where you are), lower-case ISO, or null */
    static String country(Context c, boolean sim) {
        try {
            android.telephony.TelephonyManager tm = (android.telephony.TelephonyManager) c.getSystemService(Context.TELEPHONY_SERVICE);
            String s = sim ? tm.getSimCountryIso() : tm.getNetworkCountryIso();
            return s == null || s.isEmpty() ? null : s;
        } catch (Throwable t) { return null; }
    }

    static boolean roaming(Context c) {
        try { return ((android.telephony.TelephonyManager) c.getSystemService(Context.TELEPHONY_SERVICE)).isNetworkRoaming(); } catch (Throwable t) { return false; }
    }

    static String currencyOf(String cc) {
        if (cc == null) return null;
        try { return java.util.Currency.getInstance(new Locale("", cc.toUpperCase(Locale.ROOT))).getCurrencyCode(); } catch (Throwable t) { return null; }
    }

    static volatile float rate = Float.NaN; static volatile String rateFor; static volatile long rateAt;

    /** 1 home = rate local, fetched at most once a day while abroad; NaN until known or when both are the same */
    static float rate(Context c) {
        final String h = homeCurrency(c), l = localCurrency(c);
        if (h == null || l == null || h.equals(l)) return Float.NaN;
        final String key = h + ">" + l;
        if (key.equals(rateFor) && System.currentTimeMillis() - rateAt < 86400000L) return rate;
        if (System.currentTimeMillis() - rateAt < 600000L) return key.equals(rateFor) ? rate : Float.NaN;   // a failed fetch waits 10 min
        rateAt = System.currentTimeMillis();
        new Thread(new Runnable() { public void run() {
            try {
                org.json.JSONObject js = new org.json.JSONObject(SetWallpaper.get(new java.net.URL("https://api.frankfurter.app/latest?from=" + h + "&to=" + l)));
                rate = (float) js.getJSONObject("rates").getDouble(l); rateFor = key; rateAt = System.currentTimeMillis();
            } catch (Throwable ignored) { }
        } }).start();
        return Float.NaN;
    }

    // ---------------------------------------------------------------- parcel pickup (Packstation, parcel shop, locker)
    static final Pattern PICKUP = Pattern.compile("(?i)(packstation|paketshop|paketbox|postfiliale|abholbereit|zur abholung|abholen|liegt bereit|ready for (pick-?up|collection)"
            + "|pick-?up code|abholcode|abholnummer|parcel locker|hentekode|klar til henting|pakkeboks|hentested)");
    static final Pattern PICKUP_CODE = Pattern.compile("(?i)(abholcode|abhol-code|abholnummer|pick-?up code|collection code|hentekode|code|pin)\\D{0,15}(\\d{4,8})");
    static final Pattern STATION = Pattern.compile("(?i)(packstation|paketshop|postfiliale|parcel locker|pakkeboks|hentested)(\\s*(nr\\.?|no\\.?)?\\s*(\\d{2,4}))?");

    static boolean pickupNote(int i) { return PICKUP.matcher(str(Link.nTitle, i) + " " + str(Link.nText, i)).find(); }

    /** {pickup code or null, "PACKSTATION 123" or null} from a pickup notification */
    static String[] pickup(int i) {
        String s = str(Link.nTitle, i) + " " + str(Link.nText, i);
        Matcher m = PICKUP_CODE.matcher(s);
        String code = m.find() && !looksLikeYear(m.group(2)) ? m.group(2) : null;
        m = STATION.matcher(s);
        String st = m.find() ? (m.group(1) + (m.group(4) != null ? " " + m.group(4) : "")).toUpperCase(Locale.getDefault()) : null;
        return new String[]{code, st};
    }

    // ---------------------------------------------------------------- leave now: the next event with a place
    static final class Leave { String title, place, mode; long start, by; float km; int min; double[] ll; Trip trip; }
    static final java.util.Map<String, double[]> geo = new java.util.concurrent.ConcurrentHashMap<String, double[]>();
    static final double[] NOWHERE = new double[0];

    /** where an event's location is ({lat, lon}), looked up once on a worker thread; null until known or not found */
    static double[] geocode(final Context c, final String q) {
        double[] lk = mapsLink(q);                                 // a Google Maps link carries its own coordinates
        if (lk != null) return lk;
        double[] ll = geo.get(q);
        if (ll != null) return ll.length == 2 ? ll : null;
        if (!android.location.Geocoder.isPresent()) return null;
        geo.put(q, NOWHERE);                                   // one lookup per place (a miss stays a miss until restart)
        new Thread(new Runnable() { public void run() {
            try {
                java.util.List<android.location.Address> a = new android.location.Geocoder(c, Locale.getDefault()).getFromLocationName(q, 1);
                if (a != null && !a.isEmpty()) geo.put(q, new double[]{a.get(0).getLatitude(), a.get(0).getLongitude()});
            } catch (Throwable ignored) { }
        } }).start();
        return null;
    }

    static boolean placeLike(String s) {
        if (s == null || s.trim().length() < 3) return false;
        String l = s.toLowerCase(Locale.ROOT);
        if (mapsLink(s) != null || l.contains("maps.app.goo.gl") || l.contains("google.com/maps") || l.contains("goo.gl/maps")) return true;   // a Maps link is a place
        return !(l.contains("://") || l.contains("teams") || l.contains("zoom") || l.contains("meet.google") || l.contains("webex") || l.contains("online") || l.contains("skype"));
    }

    /** the next timed event within 3 h that has a place you aren't at: when to leave, walking under 1.5 km, else by
     *  transit (or by car while a car is connected), estimated from the straight-line distance; null when there is none */
    static Leave leave(Context c, HudRenderer.Data d, boolean car) {
        android.location.Location f = Places.fix;
        if (d == null || f == null) return null;
        long now = System.currentTimeMillis();
        for (int i = 0; i < Math.min(2, d.calN); i++) {
            if (d.calAll[i] || d.calB[i] <= now || d.calB[i] - now > 3 * 3600000L || !placeLike(d.calLoc[i])) continue;
            double[] ll = geocode(c, d.calLoc[i].trim());
            if (ll == null) continue;
            float[] res = new float[1];
            android.location.Location.distanceBetween(f.getLatitude(), f.getLongitude(), ll[0], ll[1], res);
            float km = res[0] / 1000f;
            if (km < 0.25f) return null;                           // there already
            if (km > 300) continue;                                // a geocoding miss, or not a trip to make now
            Leave lv = new Leave();
            lv.title = d.calT[i]; lv.place = d.calLoc[i].trim(); lv.start = d.calB[i]; lv.km = km;
            lv.ll = ll;
            int hm0 = Habits.mode();
            lv.mode = km <= 1.5f ? "walk" : car || hm0 == Habits.M_CAR ? "drive" : hm0 == Habits.M_BIKE && km < 15 ? "bike" : "transit";
            lv.min = (int) Math.ceil("walk".equals(lv.mode) ? km * 1.3f / 5f * 60f : "drive".equals(lv.mode) ? km * 1.3f / 40f * 60f + 5 : "bike".equals(lv.mode) ? km * 1.3f / 16f * 60f : km * 1.4f / 25f * 60f + 10);
            String to = null;                                      // home or work: the learnt trip time, when there is one
            for (String w : new String[]{"home", "work"}) {
                double[] pl = Places.place(c, w);
                if (pl != null && Places.metres(pl[0], pl[1], ll[0], ll[1]) < 300) to = w;
            }
            String from = Places.nowAt;
            if (to != null && from != null && !to.equals(from)) {
                int learnt = Learn.trip(c, from, to, lv.start - lv.min * 60000L);
                if (learnt > 0) { lv.min = learnt; lv.mode = "usual"; }
            }
            lv.by = lv.start - (lv.min + 5) * 60000L;
            if ("transit".equals(lv.mode)) {                        // the planner's real trip (arriving five minutes early)
                Trip tp = trip(f.getLatitude(), f.getLongitude(), ll[0], ll[1], lv.start - 5 * 60000L);
                if (tp != null && tp.leave > 0) { lv.trip = tp; lv.by = tp.leave; lv.min = (int) ((tp.arrive - tp.leave) / 60000); }
            }
            return lv;
        }
        return null;
    }

    // ---------------------------------------------------------------- flights
    static final String[] AIR_PKGS = {"com.lufthansa", "com.lh.", "com.eurowings", "com.ryanair", "com.easyjet", "com.klm", "com.airfrance", "com.afklm",
            "com.sas.", "no.sas", "se.sas", "com.norwegian", "no.norwegian", "com.wizzair", "com.condor", "com.ba.", "com.britishairways", "com.emirates",
            "com.qatarairways", "com.turkishairlines", "com.swiss", "com.austrian", "com.finnair", "no.wideroe", "com.wideroe", "com.tripit",
            "com.app.flighty", "com.flightaware", "com.google.android.apps.walletnfcrel", "com.google.android.apps.travel", "com.kayak", "com.skyscanner"};
    static final Pattern FLIGHT_KW = Pattern.compile("(?i)(flight|flug|\\bfly\\b|boarding|\\bgate\\b|flugsteig|abflug|departure|avgang|ombordstigning)");
    static final Pattern FLIGHT_NO = Pattern.compile("\\b([A-Z]{2}|[A-Z][0-9]|[0-9][A-Z])\\s?([0-9]{2,4})\\b");
    static final Pattern GATE = Pattern.compile("(?i)\\b(gate|flugsteig|utgang)\\s*:?\\s*([A-Z]?[0-9]{1,3}[A-Z]?)\\b");
    static final Pattern BOARD = Pattern.compile("(?i)(boarding|einstieg|ombordstigning)\\D{0,25}?([01]?\\d|2[0-3])[:.]([0-5]\\d)");
    static final Pattern DELAYED = Pattern.compile("(?i)(delayed|verspätet|verspätung|forsinket|new departure|neue abflugzeit)");

    static final class Flight { int note; String no, gate, title; long board, dep; boolean delayed; }

    /** a flight in an airline, travel or Wallet notification: boarding, departure, gate; null when there is none */
    static Flight flight() {
        for (int i = 0; i < Link.nKey.length; i++) {
            if (!pkgIn(str(Link.nPkg, i), AIR_PKGS)) continue;
            String s = str(Link.nTitle, i) + " \n" + str(Link.nText, i);
            if (!FLIGHT_KW.matcher(s).find()) continue;
            Flight fl = new Flight();
            fl.note = i; fl.title = str(Link.nTitle, i);
            Matcher m = BOARD.matcher(s);
            if (m.find()) fl.board = today(Integer.parseInt(m.group(2)), Integer.parseInt(m.group(3)));
            m = TIME.matcher(s);
            while (m.find()) {
                long t = today(Integer.parseInt(m.group(1)), Integer.parseInt(m.group(2)));
                if (t != fl.board) { fl.dep = t; break; }
            }
            m = GATE.matcher(s); if (m.find()) fl.gate = m.group(2).toUpperCase(Locale.ROOT);
            m = FLIGHT_NO.matcher(s); if (m.find()) fl.no = m.group(1) + " " + m.group(2);
            fl.delayed = DELAYED.matcher(s).find();
            if (fl.board == 0 && fl.dep == 0 && fl.gate == null) continue;
            return fl;
        }
        return null;
    }

    /** hh:mm as the next such time (today, or tomorrow when it was more than 3 h ago) */
    static long today(int h, int m) {
        Calendar k = Calendar.getInstance();
        k.set(Calendar.HOUR_OF_DAY, h); k.set(Calendar.MINUTE, m); k.set(Calendar.SECOND, 0); k.set(Calendar.MILLISECOND, 0);
        if (k.getTimeInMillis() < System.currentTimeMillis() - 3 * 3600000L) k.add(Calendar.DAY_OF_YEAR, 1);
        return k.getTimeInMillis();
    }

    // ---------------------------------------------------------------- charging
    static volatile int plugLvl = -1; static volatile long plugAt;

    /** time to a full charge as Android estimates it (ms), or -1 */
    static long toFull(Context c) {
        try {
            android.os.BatteryManager bm = (android.os.BatteryManager) c.getSystemService(Context.BATTERY_SERVICE);
            return (Long) bm.getClass().getMethod("computeChargeTimeRemaining").invoke(bm);
        } catch (Throwable t) { return -1; }
    }

    /** when the battery reaches 80 % (ms; 0 when it is past it, -1 when not charging or unknown): from the rate since
     *  plugging in once it has gained 2 %, else from Android's time-to-full */
    static long at80(Context c, HudRenderer.Data d) {
        long now = System.currentTimeMillis();
        if (d == null || !d.charging || d.battery < 0) { plugLvl = -1; return -1; }
        if (plugLvl < 0 || d.battery < plugLvl) { plugLvl = d.battery; plugAt = now; }
        if (d.battery >= 80) return 0;
        if (d.battery - plugLvl >= 2) return now + (long) ((80 - d.battery) * (double) (now - plugAt) / (d.battery - plugLvl));
        long full = toFull(c);
        return full > 0 ? now + full * (80 - d.battery) / Math.max(1, 100 - d.battery) : -1;
    }

    // ---------------------------------------------------------------- unanswered: a starred contact, over 3 hours
    static final String[] MSG_PKGS = {"com.whatsapp", "org.thoughtcrime.securesms", "org.telegram", "com.samsung.android.messaging", "com.google.android.apps.messaging",
            "ch.threema", "com.facebook.orca", "com.instagram.android", "com.discord", "com.microsoft.teams"};
    static final long UNANS_MS = 3 * 3600000L;

    static final class Unans { String name, how, text, number; long when; int note = -1; }
    static volatile java.util.Map<String, String> starred = new java.util.HashMap<String, String>();   // number tail -> name; "n:" + lower-case name -> name
    static volatile long starAt, callsAt; static volatile Unans call;

    static String tail(String n) { String s = n == null ? "" : n.replaceAll("[^0-9]", ""); return s.length() > 9 ? s.substring(s.length() - 9) : s; }

    static void loadStarred(final Context c) {
        if (System.currentTimeMillis() - starAt < 30 * 60000L) return;
        starAt = System.currentTimeMillis();
        if (c.checkSelfPermission(android.Manifest.permission.READ_CONTACTS) != 0) return;
        new Thread(new Runnable() { public void run() {
            java.util.Map<String, String> m = new java.util.HashMap<String, String>();
            android.database.Cursor q = null;
            try {
                q = c.getContentResolver().query(android.provider.ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                        new String[]{android.provider.ContactsContract.CommonDataKinds.Phone.NUMBER, android.provider.ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME},
                        android.provider.ContactsContract.CommonDataKinds.Phone.STARRED + "=1", null, null);
                while (q != null && q.moveToNext()) {
                    String name = q.getString(1);
                    if (name == null) continue;
                    String t = tail(q.getString(0));
                    if (t.length() >= 6) m.put(t, name);
                    m.put("n:" + name.toLowerCase(Locale.getDefault()), name);
                }
            } catch (Throwable ignored) { } finally { if (q != null) q.close(); }
            starred = m;
            callsAt = 0;                                       // the calls again, now that the names are known
        } }).start();
    }

    /** the latest call from a starred contact, missed more than 3 h (and under a day) ago and not called back since */
    static void loadCalls(final Context c) {
        if (System.currentTimeMillis() - callsAt < 5 * 60000L) return;
        callsAt = System.currentTimeMillis();
        if (c.checkSelfPermission(android.Manifest.permission.READ_CALL_LOG) != 0) return;
        new Thread(new Runnable() { public void run() {
            Unans best = null;
            java.util.Set<String> seen = new java.util.HashSet<String>();
            android.database.Cursor q = null;
            long now = System.currentTimeMillis();
            try {
                q = c.getContentResolver().query(android.provider.CallLog.Calls.CONTENT_URI,
                        new String[]{android.provider.CallLog.Calls.NUMBER, android.provider.CallLog.Calls.TYPE, android.provider.CallLog.Calls.DATE},
                        android.provider.CallLog.Calls.DATE + ">?", new String[]{String.valueOf(now - 86400000L)}, android.provider.CallLog.Calls.DATE + " DESC");
                while (q != null && q.moveToNext()) {
                    String num = q.getString(0), t = tail(num);
                    if (t.length() < 6 || !seen.add(t)) continue;                 // only each number's latest call counts
                    String name = starred.get(t);
                    if (name == null || q.getInt(1) != android.provider.CallLog.Calls.MISSED_TYPE) continue;
                    long when = q.getLong(2);
                    if (now - when < UNANS_MS) continue;
                    if (best == null || when > best.when) { best = new Unans(); best.name = name; best.how = "MISSED CALL"; best.number = num; best.when = when; }
                }
            } catch (Throwable ignored) { } finally { if (q != null) q.close(); }
            call = best;
        } }).start();
    }

    static final Pattern COUNT_SUFFIX = Pattern.compile("\\s*\\(\\d+[^)]*\\)\\s*$");

    /** a message from a starred contact still in the shade after 3 h (under a day), else their missed call; null when none */
    static Unans unanswered(Context c) {
        loadStarred(c); loadCalls(c);
        java.util.Map<String, String> st = starred;
        long now = System.currentTimeMillis();
        Unans best = null;
        for (int i = 0; i < Link.nKey.length && i < Link.nWhen.length; i++) {
            if (!pkgIn(str(Link.nPkg, i), MSG_PKGS)) continue;
            long age = now - Link.nWhen[i];
            if (age < UNANS_MS || age > 86400000L) continue;
            String who = COUNT_SUFFIX.matcher(str(Link.nTitle, i)).replaceAll("").trim();
            String name = st.get("n:" + who.toLowerCase(Locale.getDefault()));
            if (name == null) continue;
            if (best == null || Link.nWhen[i] > best.when) {
                best = new Unans(); best.name = name; best.how = str(Link.nApp, i).toUpperCase(Locale.getDefault()); best.when = Link.nWhen[i];
                best.text = str(Link.nText, i).replace('\n', ' '); best.note = i;
            }
        }
        return best != null ? best : call;
    }

    // ---------------------------------------------------------------- golden hour
    static volatile long[] gold; static volatile long goldAt;

    /** {golden hour start (the Sun down through 6 degrees), sunset (-0.83 degrees)} for this evening while sunset is
     *  ahead within 3 h; null otherwise or without a location */
    static long[] golden(HudRenderer.Data d) {
        long now = System.currentTimeMillis();
        if (d == null || Double.isNaN(d.obsLat)) return null;
        if (now - goldAt < 5 * 60000L) { long[] g = gold; return g != null && g[1] > now ? g : null; }
        goldAt = now;
        long gs = 0, ss = 0;
        double prev = Double.NaN;
        for (long t = now - 2 * 3600000L; t <= now + 3 * 3600000L; t += 120000L) {
            double alt = Astro.pos(Astro.SUN, t, d.obsLat, d.obsLon)[0];
            if (!Double.isNaN(prev)) {
                if (prev >= 6 && alt < 6) gs = t;
                if (prev >= -0.83 && alt < -0.83 && gs > 0) { ss = t; break; }
            }
            prev = alt;
        }
        gold = gs > 0 && ss > now ? new long[]{gs, ss} : null;
        return gold;
    }

    /** cloud cover (%) at time t from the hourly forecast, else now's; NaN when unknown */
    static double cloudAt(HudRenderer.Data d, long t) {
        if (d.cloudT != null && d.cloudV != null)
            for (int i = 0; i < d.cloudT.length && i < d.cloudV.length; i++) if (Math.abs(d.cloudT[i] - t) <= 1800000L) return d.cloudV[i];
        return d.cloud;
    }

    // ---------------------------------------------------------------- the week (Sunday evening)
    static final class Week { long steps; int stepDays; long screen, screenPrev; String busiest; int busiestN; }
    static volatile Week week; static volatile long weekAt;

    /** one day's step total, kept for 14 days (pref stepLog "dayKey:count,..."), written when the step counter rolls over */
    static void stepLog(android.content.SharedPreferences sp, int dayKey, long steps) {
        StringBuilder b = new StringBuilder(dayKey + ":" + steps);
        int n = 1;
        for (String e : sp.getString("stepLog", "").split(",")) {
            if (e.isEmpty() || e.startsWith(dayKey + ":") || n >= 14) continue;
            b.append(',').append(e); n++;
        }
        sp.edit().putString("stepLog", b.toString()).apply();
    }

    static int dayKey(Calendar k) { return k.get(Calendar.YEAR) * 1000 + k.get(Calendar.DAY_OF_YEAR); }

    /** Monday 00:00 of this week */
    static long weekStart() {
        Calendar k = Calendar.getInstance();
        k.set(Calendar.HOUR_OF_DAY, 0); k.set(Calendar.MINUTE, 0); k.set(Calendar.SECOND, 0); k.set(Calendar.MILLISECOND, 0);
        while (k.get(Calendar.DAY_OF_WEEK) != Calendar.MONDAY) k.add(Calendar.DAY_OF_YEAR, -1);
        return k.getTimeInMillis();
    }

    /** this week so far: steps (logged days plus today), screen time against the same span last week, the busiest day by
     *  timed events; worked out on a worker thread at most every 30 min, null until then */
    static Week week(final Context c, final HudRenderer.Data d) {
        if (System.currentTimeMillis() - weekAt < 30 * 60000L) return week;
        weekAt = System.currentTimeMillis();
        new Thread(new Runnable() { public void run() {
            Week w = new Week();
            long t0 = weekStart(), now = System.currentTimeMillis();
            android.content.SharedPreferences sp = c.getSharedPreferences("hud", Context.MODE_PRIVATE);
            java.util.HashSet<Integer> days = new java.util.HashSet<Integer>();
            Calendar k = Calendar.getInstance(); k.setTimeInMillis(t0);
            for (int i = 0; i < 7 && k.getTimeInMillis() < now; i++) { days.add(dayKey(k)); k.add(Calendar.DAY_OF_YEAR, 1); }
            int today = dayKey(Calendar.getInstance());
            for (String e : sp.getString("stepLog", "").split(",")) {
                int at = e.indexOf(':');
                if (at < 0) continue;
                try { int dk = Integer.parseInt(e.substring(0, at)); if (days.contains(dk) && dk != today) { w.steps += Long.parseLong(e.substring(at + 1)); w.stepDays++; } } catch (Exception ignored) { }
            }
            if (d != null && d.steps > 0) { w.steps += d.steps; w.stepDays++; }
            w.screen = screen(c, t0, now); w.screenPrev = screen(c, t0 - 7 * 86400000L, now - 7 * 86400000L);
            if (c.checkSelfPermission(android.Manifest.permission.READ_CALENDAR) == 0) {
                int[] per = new int[8];
                android.database.Cursor q = null;
                try {
                    android.net.Uri.Builder u = android.provider.CalendarContract.Instances.CONTENT_URI.buildUpon();
                    android.content.ContentUris.appendId(u, t0); android.content.ContentUris.appendId(u, t0 + 7 * 86400000L);
                    q = c.getContentResolver().query(u.build(), new String[]{android.provider.CalendarContract.Instances.BEGIN, android.provider.CalendarContract.Instances.ALL_DAY}, null, null, null);
                    Calendar e = Calendar.getInstance();
                    while (q != null && q.moveToNext()) { if (q.getInt(1) != 0) continue; e.setTimeInMillis(q.getLong(0)); per[e.get(Calendar.DAY_OF_WEEK)]++; }
                } catch (Throwable ignored) { } finally { if (q != null) q.close(); }
                int best = 0;
                for (int i = 1; i < 8; i++) if (per[i] > per[best]) best = i;
                if (per[best] > 0) {
                    Calendar e = Calendar.getInstance(); e.set(Calendar.DAY_OF_WEEK, best);
                    w.busiest = e.getDisplayName(Calendar.DAY_OF_WEEK, Calendar.SHORT, Locale.getDefault()).toUpperCase(Locale.getDefault());
                    w.busiestN = per[best];
                }
            }
            week = w;
        } }).start();
        return week;
    }

    /** time in the foreground of every app but the launcher between a and b (ms), from usage access; -1 without it */
    static long screen(Context c, long a, long b) {
        try {
            android.app.usage.UsageStatsManager um = (android.app.usage.UsageStatsManager) c.getSystemService(Context.USAGE_STATS_SERVICE);
            java.util.Map<String, android.app.usage.UsageStats> m = um.queryAndAggregateUsageStats(a, b);
            if (m == null || m.isEmpty()) return -1;
            long t = 0;
            for (java.util.Map.Entry<String, android.app.usage.UsageStats> e : m.entrySet())
                if (!e.getKey().equals(c.getPackageName()) && !e.getKey().contains("launcher")) t += e.getValue().getTotalTimeInForeground();
            return t;
        } catch (Throwable t) { return -1; }
    }

    // ---------------------------------------------------------------- focus: a busy calendar block
    static final class Busy { String title; long begin, end; }
    static volatile Busy busy; static volatile long busyAt;

    /** the timed event going on now that is marked busy, looked up at most every 2 min on a worker thread */
    static Busy busyNow(final Context c) {
        long now = System.currentTimeMillis();
        Busy b = busy;
        if (b != null && now >= b.end) busy = b = null;
        if (now - busyAt < 2 * 60000L) return b;
        busyAt = now;
        if (c.checkSelfPermission(android.Manifest.permission.READ_CALENDAR) != 0) return b;
        new Thread(new Runnable() { public void run() {
            Busy out = null;
            android.database.Cursor q = null;
            long t = System.currentTimeMillis();
            try {
                android.net.Uri.Builder u = android.provider.CalendarContract.Instances.CONTENT_URI.buildUpon();
                android.content.ContentUris.appendId(u, t - 12 * 3600000L); android.content.ContentUris.appendId(u, t + 60000L);
                q = c.getContentResolver().query(u.build(), new String[]{android.provider.CalendarContract.Instances.TITLE, android.provider.CalendarContract.Instances.BEGIN,
                        android.provider.CalendarContract.Instances.END, android.provider.CalendarContract.Instances.ALL_DAY, android.provider.CalendarContract.Instances.AVAILABILITY}, null, null, null);
                while (q != null && q.moveToNext()) {
                    if (q.getInt(3) != 0 || q.getInt(4) != android.provider.CalendarContract.Events.AVAILABILITY_BUSY) continue;
                    long b0 = q.getLong(1), b1 = q.getLong(2);
                    if (b0 > t || b1 <= t || b1 - b0 < 20 * 60000L) continue;        // on now, and at least 20 min long
                    if (out == null || b1 < out.end) { out = new Busy(); out.title = q.getString(0); out.begin = b0; out.end = b1; }
                }
            } catch (Throwable ignored) { } finally { if (q != null) q.close(); }
            busy = out;
        } }).start();
        return b;
    }

    /** focus on until (ms; pref fcUntil): Do Not Disturb (priority) set by TN-HUD, feeds hidden on now */
    static long focusUntil(Context c) { return c.getSharedPreferences("hud", Context.MODE_PRIVATE).getLong("fcUntil", 0); }
    static boolean focusing(Context c) { return focusUntil(c) > System.currentTimeMillis(); }

    /** focus on until end, or off (end 0): Do Not Disturb through Shizuku, else the app's own policy access, else that
     *  settings screen; false when it couldn't be set */
    static boolean focus(Context c, long end) {
        boolean on = end > System.currentTimeMillis();
        boolean done = false;
        if (Priv.ready()) { Priv.runAsync("cmd notification set_dnd " + (on ? "priority" : "off"), null); done = true; }
        else {
            android.app.NotificationManager nm = (android.app.NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
            if (nm != null && nm.isNotificationPolicyAccessGranted()) {
                nm.setInterruptionFilter(on ? android.app.NotificationManager.INTERRUPTION_FILTER_PRIORITY : android.app.NotificationManager.INTERRUPTION_FILTER_ALL);
                done = true;
            }
        }
        if (done) c.getSharedPreferences("hud", Context.MODE_PRIVATE).edit().putLong("fcUntil", on ? end : 0).apply();
        return done;
    }

    /** a focus TN-HUD set that has run past its end: Do Not Disturb off again */
    static void focusExpire(Context c) {
        long u = focusUntil(c);
        if (u > 0 && System.currentTimeMillis() >= u) focus(c, 0);
    }

    // ---------------------------------------------------------------- replies: what to offer under a message
    static final Pattern QUESTION = Pattern.compile("(?i)(\\?\\s*$|^(are|is|do|does|did|can|could|will|would|have|has|should|bist|hast|kannst|kommst|willst|magst|gehst|hast du|ist|sind|kommt|er du|har du|kan du|skal du)\\b)");
    static final Pattern WHERE = Pattern.compile("(?i)\\b(where are you|when (are|will) you|eta|how long|wo bist du|wann kommst|wann bist du|hvor er du|når kommer)\\b");
    static final Pattern THANKS = Pattern.compile("(?i)\\b(thanks|thank you|thx|danke|vielen dank|takk)\\b");
    static final Pattern CALLME = Pattern.compile("(?i)\\b(call me|ring me|ruf mich an|ruf an|kannst du anrufen|ring meg)\\b");
    static final Pattern GERMAN = Pattern.compile("(?i)\\b(ich|du|und|nicht|ist|bist|wir|heute|morgen|noch|schon|gerne?|kommst)\\b");
    static final Pattern NORSK = Pattern.compile("(?i)\\b(jeg|du|ikke|og|er|vi|i dag|kommer|hva|hvor)\\b");
    static final java.util.Map<String, String[]> popSmart = new java.util.concurrent.ConcurrentHashMap<String, String[]>();   // a pop-up's suggestions, by key

    static int indexOf(String key) { if (key != null) for (int i = 0; i < Link.nKey.length; i++) if (key.equals(Link.nKey[i])) return i; return -1; }

    /** up to four replies for notification i (or a pop-up's key): the app's and Android's suggestions first, then ones
     *  from the message (a question, where are you, thanks, call me) and from now (in a busy block, driving, on the way),
     *  in the message's language (English, German, Norwegian), then your own list (pref lkReplies) */
    static String[] replies(Context c, android.content.SharedPreferences p, int i, String key) {
        java.util.LinkedHashSet<String> out = new java.util.LinkedHashSet<String>();
        String[] sm = key != null ? popSmart.get(key) : null;
        if (sm == null && i >= 0 && i < Link.nSmart.length) sm = Link.nSmart[i];
        if (sm != null) for (String s : sm) if (s != null && !s.trim().isEmpty()) out.add(s.trim());
        String msg = i >= 0 ? str(Link.nText, i) : "";
        String[][] th = Link.nThread;
        if (i >= 0 && i < th.length && th[i].length > 0) { String last = th[i][th[i].length - 1]; int k = last.indexOf('\u0001'); msg = k >= 0 ? last.substring(k + 1) : last; }
        String tl = c != null ? Habits.language(c, msg) : null;   // Android's text classifier, when it has answered
        boolean de = tl != null ? tl.equals("de") : GERMAN.matcher(msg).find(), no = tl != null ? (tl.equals("nb") || tl.equals("no") || tl.equals("nn")) : !de && NORSK.matcher(msg).find();
        java.text.SimpleDateFormat hm = new java.text.SimpleDateFormat("HH:mm", Locale.getDefault());
        // now: a busy block, driving, on the way to an event
        Busy b = busy;
        if (b != null && b.end > System.currentTimeMillis()) out.add(de ? "Bin bis " + hm.format(new java.util.Date(b.end)) + " im Termin" : no ? "I møte til " + hm.format(new java.util.Date(b.end)) : "In a meeting until " + hm.format(new java.util.Date(b.end)));
        boolean car = false;
        try { for (Devices.D dv : Devices.connected()) if (dv.kind == Devices.K_CAR) car = true; } catch (Throwable ignored) { }
        if (car) out.add(de ? "Fahre gerade, melde mich gleich" : no ? "Kjører, svarer snart" : "Driving, I'll reply soon");
        Leave lv = null;
        try { if (c != null) lv = leave(c, HudBus.data, car); } catch (Throwable ignored) { }
        long[] nav = navEta();
        if (nav != null) out.add(de ? "Bin um " + hm.format(new java.util.Date(nav[0])) + " da" : no ? "Er der " + hm.format(new java.util.Date(nav[0])) : "There by " + hm.format(new java.util.Date(nav[0])));   // the navigation's arrival
        if (WHERE.matcher(msg).find()) {
            if (lv != null) out.add(de ? "Bin um " + hm.format(new java.util.Date(lv.start)) + " da" : no ? "Er der " + hm.format(new java.util.Date(lv.start)) : "There by " + hm.format(new java.util.Date(lv.start)));
            out.add(de ? "Bin unterwegs" : no ? "Er på vei" : "On my way");
        }
        if (CALLME.matcher(msg).find()) out.add(de ? "Rufe dich in 10 Min an" : no ? "Ringer deg om 10 min" : "I'll call you in 10 min");
        if (THANKS.matcher(msg).find()) out.add(de ? "Gern geschehen" : no ? "Bare hyggelig" : "You're welcome");
        if (QUESTION.matcher(msg.trim()).find()) {
            out.add(de ? "Ja" : no ? "Ja" : "Yes");
            out.add(de ? "Nein" : no ? "Nei" : "No");
        }
        String own = p == null ? "On my way|Call you later|OK" : p.getString("lkReplies", "On my way|Call you later|OK");
        for (String s : own.split("\\|")) if (!s.trim().isEmpty()) out.add(s.trim());
        java.util.ArrayList<String> L = new java.util.ArrayList<String>(out);
        return L.subList(0, Math.min(4, L.size())).toArray(new String[0]);
    }

    // ---------------------------------------------------------------- navigation: the arrival from the notification
    static final Pattern NAV_MIN = Pattern.compile("(?i)(\\d+)\\s*(h|std|t)\\b\\s*(\\d+)?\\s*min|(\\d+)\\s*min");
    static final Pattern NAV_KM = Pattern.compile("(?i)([\\d]+[.,]?\\d*)\\s*(km|mi)\\b");
    static final Pattern NAV_ETA = Pattern.compile("(?i)(?:eta|ankunft|arrival|ank\\.?|ankomst)?\\s*([01]?\\d|2[0-3]):([0-5]\\d)");

    /** {arrival ms, minutes left, metres} from a navigation app's notification (title, text and sub text); null without */
    static long[] navEta() {
        int i = Situ.nav();
        if (i < 0) return null;
        String s = str(Link.nTitle, i) + " \n" + str(Link.nText, i) + " \n" + str(Link.nSub, i);
        long eta = 0, min = -1, m = -1;
        Matcher x = NAV_MIN.matcher(str(Link.nSub, i) + " " + str(Link.nText, i));
        if (x.find()) min = x.group(4) != null ? Long.parseLong(x.group(4)) : Long.parseLong(x.group(1)) * 60 + (x.group(3) != null ? Long.parseLong(x.group(3)) : 0);
        x = NAV_KM.matcher(str(Link.nSub, i));
        if (x.find()) try { m = Math.round(Double.parseDouble(x.group(1).replace(',', '.')) * (x.group(2).equalsIgnoreCase("mi") ? 1609 : 1000)); } catch (NumberFormatException ignored) { }
        x = NAV_ETA.matcher(str(Link.nSub, i));
        if (x.find()) eta = today(Integer.parseInt(x.group(1)), Integer.parseInt(x.group(2)));
        if (eta == 0 && min >= 0) eta = System.currentTimeMillis() + min * 60000L;
        if (eta == 0) return null;
        if (min < 0) min = Math.max(0, (eta - System.currentTimeMillis()) / 60000);
        return new long[]{eta, min, m};
    }

    // ---------------------------------------------------------------- Maps links in an event's place
    static final Pattern LL = Pattern.compile("(?:[?&](?:q|query|ll|destination|daddr)=|@|/place/[^/]*/@|!3d)(-?\\d{1,2}\\.\\d+)(?:,|%2C|!4d)\\s*(-?\\d{1,3}\\.\\d+)");

    /** {lat, lon} written in a maps link, or null (a short maps.app.goo.gl link is followed once, on a worker thread) */
    static double[] mapsLink(final String q) {
        if (q == null || !(q.contains("google.") || q.contains("goo.gl") || q.contains("maps.app") || q.contains("geo:"))) return null;
        Matcher m = LL.matcher(q);
        if (m.find()) return new double[]{Double.parseDouble(m.group(1)), Double.parseDouble(m.group(2))};
        Matcher g = Pattern.compile("geo:(-?\\d{1,2}\\.\\d+),(-?\\d{1,3}\\.\\d+)").matcher(q);
        if (g.find()) return new double[]{Double.parseDouble(g.group(1)), Double.parseDouble(g.group(2))};
        final Matcher u = Pattern.compile("https?://(?:maps\\.app\\.goo\\.gl|goo\\.gl/maps)/\\S+").matcher(q);
        if (u.find() && !geo.containsKey("link:" + u.group())) {
            final String link = u.group();
            geo.put("link:" + link, NOWHERE);
            new Thread(new Runnable() { public void run() {
                try {
                    String at = link;
                    for (int k = 0; k < 4; k++) {                   // follow the redirects to the long link, read its coordinates
                        java.net.HttpURLConnection h = (java.net.HttpURLConnection) new java.net.URL(at).openConnection();
                        h.setInstanceFollowRedirects(false); h.setRequestMethod("HEAD"); h.setConnectTimeout(6000); h.setReadTimeout(6000);
                        String loc = h.getHeaderField("Location"); h.disconnect();
                        if (loc == null) break;
                        at = loc;
                        Matcher mm = LL.matcher(java.net.URLDecoder.decode(at, "UTF-8"));
                        if (mm.find()) { geo.put("link:" + link, new double[]{Double.parseDouble(mm.group(1)), Double.parseDouble(mm.group(2))}); break; }
                    }
                } catch (Throwable ignored) { }
            } }).start();
        }
        if (u.find(0)) { double[] r = geo.get("link:" + u.group()); return r != null && r.length == 2 ? r : null; }
        return null;
    }

    // ---------------------------------------------------------------- public transport: the trip itself (EFA, Baden-Württemberg)
    static final class Trip { long leave, arrive; String line, from, platform, summary; int delay; }
    static final java.util.Map<String, Trip> trips = new java.util.concurrent.ConcurrentHashMap<String, Trip>();
    static final java.util.Map<String, Long> tripAt = new java.util.concurrent.ConcurrentHashMap<String, Long>();

    static boolean inBW(double la, double lo) { return la > 47.4 && la < 49.9 && lo > 7.4 && lo < 10.6; }

    /** the public-transport trip to be there by `by` from the nwbw journey planner (free, no key), fetched at most every
     *  5 minutes per event on a worker thread; null until known or outside Baden-Württemberg */
    static Trip trip(final double la0, final double lo0, final double la1, final double lo1, final long by) {
        if (!inBW(la0, lo0) || !inBW(la1, lo1)) return null;
        final String key = String.format(Locale.US, "%.3f,%.3f>%.3f,%.3f@%d", la0, lo0, la1, lo1, by / 60000);
        Long at = tripAt.get(key);
        if (at == null || System.currentTimeMillis() - at > 5 * 60000L) {
            tripAt.put(key, System.currentTimeMillis());
            new Thread(new Runnable() { public void run() {
                try {
                    java.text.SimpleDateFormat dd = new java.text.SimpleDateFormat("yyyyMMdd", Locale.US), tt = new java.text.SimpleDateFormat("HHmm", Locale.US);
                    String u = "https://www.efa-bw.de/nvbw/XML_TRIP_REQUEST2?outputFormat=rapidJSON&coordOutputFormat=WGS84%5BDD.DDDDD%5D&useRealtime=1&calcNumberOfTrips=1"
                            + String.format(Locale.US, "&type_origin=coord&name_origin=%.5f:%.5f:WGS84%%5BDD.DDDDD%%5D&type_destination=coord&name_destination=%.5f:%.5f:WGS84%%5BDD.DDDDD%%5D", lo0, la0, lo1, la1)
                            + "&itdTripDateTimeDepArr=arr&itdDate=" + dd.format(new java.util.Date(by)) + "&itdTime=" + tt.format(new java.util.Date(by));
                    org.json.JSONObject js = new org.json.JSONObject(SetWallpaper.get(new java.net.URL(u)));
                    org.json.JSONArray legs = js.getJSONArray("journeys").getJSONObject(0).getJSONArray("legs");
                    Trip t = new Trip();
                    java.text.SimpleDateFormat iso = new java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US);
                    iso.setTimeZone(java.util.TimeZone.getTimeZone("UTC"));
                    org.json.JSONObject o0 = legs.getJSONObject(0).getJSONObject("origin"), dl = legs.getJSONObject(legs.length() - 1).getJSONObject("destination");
                    t.leave = iso.parse(o0.optString("departureTimeEstimated", o0.getString("departureTimePlanned"))).getTime();
                    t.arrive = iso.parse(dl.optString("arrivalTimeEstimated", dl.getString("arrivalTimePlanned"))).getTime();
                    StringBuilder sum = new StringBuilder();
                    for (int k = 0; k < legs.length(); k++) {
                        org.json.JSONObject lg = legs.getJSONObject(k), tr = lg.optJSONObject("transportation");
                        String nm = tr == null ? null : tr.optString("disassembledName", tr.optString("number", null));
                        if (nm == null || nm.isEmpty() || tr.optJSONObject("product") != null && "footpath".equals(tr.getJSONObject("product").optString("name"))) continue;
                        if (t.line == null) {
                            org.json.JSONObject o = lg.getJSONObject("origin");
                            t.line = nm; t.from = o.optString("name", "");
                            if (t.from.contains(",")) t.from = t.from.substring(t.from.lastIndexOf(',') + 1).trim();
                            t.platform = o.optString("disassembledName", null);
                            String pl0 = o.optString("departureTimePlanned", null), es0 = o.optString("departureTimeEstimated", null);
                            if (pl0 != null && es0 != null) t.delay = (int) Math.max(0, (iso.parse(es0).getTime() - iso.parse(pl0).getTime()) / 60000);
                            String dep = o.optString("departureTimeEstimated", o.optString("departureTimePlanned", null));
                            if (dep != null) { java.text.SimpleDateFormat hm = new java.text.SimpleDateFormat("HH:mm", Locale.getDefault()); sum.append(hm.format(iso.parse(dep))).append(' '); }
                        }
                        sum.append(sum.length() > 6 ? " › " : "").append(nm);
                    }
                    t.summary = sum.toString().trim();
                    trips.put(key, t);
                } catch (Throwable ignored) { }
            } }).start();
        }
        return trips.get(key);
    }

    /** navigation to a place in the mode that fits: Maps' turn-by-turn for walking, cycling and driving, its route for transit */
    static android.content.Intent navigate(String place, double[] ll, String mode) {
        String dest = ll != null ? ll[0] + "," + ll[1] : place;
        if ("transit".equals(mode)) return new android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse("https://www.google.com/maps/dir/?api=1&destination=" + android.net.Uri.encode(dest) + "&travelmode=transit"));
        String m = "walk".equals(mode) ? "w" : "bike".equals(mode) ? "b" : "d";
        android.content.Intent i = new android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse("google.navigation:q=" + android.net.Uri.encode(dest) + "&mode=" + m));
        i.setPackage("com.google.android.apps.maps");
        return i;
    }

    static String str(String[] a, int i) { return i < a.length && a[i] != null ? a[i] : ""; }
}
