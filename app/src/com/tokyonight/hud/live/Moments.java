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
            if (!CODE_KW.matcher(s).find()) continue;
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

    static String str(String[] a, int i) { return i < a.length && a[i] != null ? a[i] : ""; }
}
