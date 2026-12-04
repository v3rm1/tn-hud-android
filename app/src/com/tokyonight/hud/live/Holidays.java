package com.tokyonight.hud.live;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.HashMap;
import java.util.Locale;

/**
 * Public holidays from Nager.Date (date.nager.at, no key): only a country code and a year are sent. National holidays
 * only (regional ones need a region we don't know). Kept per country and year, fetched again after 30 days, by
 * AlertJob once a day for your SIM's country and the countries of people you are in touch with (from the + prefix of
 * their numbers). Everything else here reads the kept lists:
 *   now        a public holiday today, or a long weekend (three or more days off in a row) in the next 10 days
 *   plan with  a holiday on a weekday is planned like a weekend day
 *   reconnect  on a public holiday where someone you're in touch with lives, they come first
 */
final class Holidays {
    private Holidays() { }

    static final class Day { final int y, m, d; final String name, local; Day(int y, int m, int d, String name, String local) { this.y = y; this.m = m; this.d = d; this.name = name; this.local = local; } }

    static SharedPreferences sp(Context c) { return Prefs.of(c); }

    static String home(Context c) { String cc = Moments.country(c, true); return cc == null ? null : cc.toUpperCase(Locale.ROOT); }

    // ---------------------------------------------------------------- the kept lists

    static final HashMap<String, ArrayList<Day>> mem = new HashMap<String, ArrayList<Day>>();

    /** the kept holidays of a country (upper-case ISO) and year; empty when not fetched (no network here) */
    static ArrayList<Day> of(Context c, String cc, int year) {
        String key = "hol_" + cc + "_" + year;
        synchronized (mem) {
            ArrayList<Day> L = mem.get(key);
            if (L != null) return L;
            L = parse(sp(c).getString(key, ""));
            mem.put(key, L);
            return L;
        }
    }

    static ArrayList<Day> parse(String js) {
        ArrayList<Day> L = new ArrayList<Day>();
        if (js == null || js.isEmpty()) return L;
        try {
            org.json.JSONArray a = new org.json.JSONArray(js);
            for (int i = 0; i < a.length(); i++) {
                org.json.JSONObject o = a.getJSONObject(i);
                if (!o.optBoolean("global", true)) continue;                 // regional: not for the whole country
                org.json.JSONArray ty = o.optJSONArray("types");
                if (ty != null && !ty.toString().contains("\"Public\"")) continue;   // observances and bank-only days aren't days off
                String[] d = o.optString("date").split("-");
                L.add(new Day(Integer.parseInt(d[0]), Integer.parseInt(d[1]), Integer.parseInt(d[2]), o.optString("name"), o.optString("localName")));
            }
        } catch (Throwable ignored) { }
        return L;
    }

    /** the public holiday where you are on a calendar day (national, or regional for your state, e.g. DE-BW), or null */
    static String here(Context c, String cc, String region, Calendar k) {
        if (cc == null) return null;
        String js = sp(c).getString("hol_" + cc + "_" + k.get(Calendar.YEAR), "");
        String ymd = String.format(Locale.US, "%04d-%02d-%02d", k.get(Calendar.YEAR), k.get(Calendar.MONTH) + 1, k.get(Calendar.DAY_OF_MONTH));
        try {
            org.json.JSONArray a = new org.json.JSONArray(js);
            for (int i = 0; i < a.length(); i++) {
                org.json.JSONObject o = a.getJSONObject(i);
                if (!ymd.equals(o.optString("date"))) continue;
                org.json.JSONArray ty = o.optJSONArray("types");
                if (ty != null && !ty.toString().contains("\"Public\"")) continue;
                org.json.JSONArray co = o.optJSONArray("counties");
                if (!o.optBoolean("global", true) && (region == null || co == null || !co.toString().contains("\"" + region + "\""))) continue;
                return o.optString("name");
            }
        } catch (Throwable ignored) { }
        return null;
    }

    /** the holiday on a calendar day in a country, or null */
    static Day on(Context c, String cc, Calendar k) {
        if (cc == null) return null;
        int y = k.get(Calendar.YEAR), m = k.get(Calendar.MONTH) + 1, d = k.get(Calendar.DAY_OF_MONTH);
        for (Day h : of(c, cc, y)) if (h.m == m && h.d == d) return h;
        return null;
    }

    static boolean weekend(Calendar k) { int w = k.get(Calendar.DAY_OF_WEEK); return w == Calendar.SATURDAY || w == Calendar.SUNDAY; }

    // ---------------------------------------------------------------- fetching (AlertJob, once a day)

    static void refresh(Context c) {
        SharedPreferences p = sp(c);
        long now = System.currentTimeMillis();
        if (now - p.getLong("holChecked", 0) < 20 * 3600000L) return;
        p.edit().putLong("holChecked", now).apply();
        java.util.LinkedHashSet<String> want = new java.util.LinkedHashSet<String>();
        String h = home(c);
        if (h != null) want.add(h);
        want.addAll(abroad(c));
        Calendar k = Calendar.getInstance();
        int y = k.get(Calendar.YEAR);
        for (String cc : want) {
            fetch(c, cc, y);
            if (k.get(Calendar.MONTH) >= Calendar.NOVEMBER) fetch(c, cc, y + 1);   // the turn of the year is near
        }
    }

    static void fetch(Context c, String cc, int year) {
        SharedPreferences p = sp(c);
        String key = "hol_" + cc + "_" + year;
        if (p.contains(key) && System.currentTimeMillis() - p.getLong(key + "_t", 0) < 30 * 86400000L) return;
        try {
            java.net.HttpURLConnection con = (java.net.HttpURLConnection) new java.net.URL("https://date.nager.at/api/v3/PublicHolidays/" + year + "/" + cc).openConnection();
            con.setRequestProperty("User-Agent", "tn-hud-android/1.0");
            con.setConnectTimeout(10000); con.setReadTimeout(15000);
            int code = con.getResponseCode();
            String js = code == 200 ? Sky.read(con) : code == 204 || code == 404 ? "[]" : null;   // 204/404: a country Nager.Date doesn't know
            if (js == null) return;
            new org.json.JSONArray(js);                                       // only keep what parses
            p.edit().putString(key, js).putLong(key + "_t", System.currentTimeMillis()).apply();
            synchronized (mem) { mem.remove(key); }
        } catch (Throwable ignored) { }
    }

    /** the countries (not your own) of up to eight people you are in touch with, most in touch first */
    static ArrayList<String> abroad(Context c) {
        String h = home(c);
        HashMap<String, Integer> n = new HashMap<String, Integer>();
        for (Bonds.Who w : Bonds.touch(c).values()) {
            if (w.cc == null || w.cc.equals(h) || w.days.size() < 4) continue;
            n.put(w.cc, (n.containsKey(w.cc) ? n.get(w.cc) : 0) + w.days.size());
        }
        ArrayList<String> L = new ArrayList<String>(n.keySet());
        final HashMap<String, Integer> fn = n;
        java.util.Collections.sort(L, new java.util.Comparator<String>() { public int compare(String a, String b) { return fn.get(b) - fn.get(a); } });
        while (L.size() > 8) L.remove(L.size() - 1);
        return L;
    }

    // ---------------------------------------------------------------- a number's country

    static final String CODES = "1:US 7:RU 20:EG 27:ZA 30:GR 31:NL 32:BE 33:FR 34:ES 36:HU 39:IT 40:RO 41:CH 43:AT 44:GB 45:DK 46:SE 47:NO 48:PL 49:DE "
            + "51:PE 52:MX 53:CU 54:AR 55:BR 56:CL 57:CO 58:VE 60:MY 61:AU 62:ID 63:PH 64:NZ 65:SG 66:TH 81:JP 82:KR 84:VN 86:CN 90:TR 91:IN "
            + "92:PK 93:AF 94:LK 95:MM 98:IR 212:MA 213:DZ 216:TN 233:GH 234:NG 251:ET 254:KE 255:TZ 256:UG 263:ZW 351:PT 352:LU 353:IE 354:IS "
            + "355:AL 356:MT 357:CY 358:FI 359:BG 370:LT 371:LV 372:EE 373:MD 375:BY 376:AD 377:MC 380:UA 381:RS 382:ME 385:HR 386:SI 387:BA "
            + "389:MK 420:CZ 421:SK 423:LI 852:HK 853:MO 855:KH 880:BD 886:TW 960:MV 961:LB 962:JO 963:SY 964:IQ 965:KW 966:SA 968:OM 971:AE "
            + "972:IL 973:BH 974:QA 977:NP 994:AZ 995:GE 998:UZ";
    static HashMap<String, String> codes;

    /** the country (upper-case ISO) of an international number ("+47…", "0047…"); null for a national one */
    static String country(String number) {
        if (number == null) return null;
        String s = number.replaceAll("[^0-9+]", "");
        if (s.startsWith("00")) s = "+" + s.substring(2);
        if (!s.startsWith("+") || s.length() < 6) return null;
        if (codes == null) {
            HashMap<String, String> m = new HashMap<String, String>();
            for (String e : CODES.split(" ")) { String[] f = e.split(":"); m.put(f[0], f[1]); }
            codes = m;
        }
        for (int len = 3; len >= 1; len--) { String cc = codes.get(s.substring(1, 1 + len)); if (cc != null) return cc; }
        return null;
    }

    static String countryName(String cc) { return new Locale("", cc).getDisplayCountry(Locale.UK); }

    // ---------------------------------------------------------------- now

    /** a public holiday today (where you live), or the next long weekend: {start ms, days, holiday}; null when neither */
    static final class Off { long start; int days; Day day; boolean today; }

    static Off next(Context c) {
        String cc = home(c);
        if (cc == null) return null;
        Calendar k = Calendar.getInstance();
        k.set(Calendar.HOUR_OF_DAY, 12); k.set(Calendar.MINUTE, 0); k.set(Calendar.SECOND, 0); k.set(Calendar.MILLISECOND, 0);
        Day td = on(c, cc, k);
        if (td != null && !weekend(k)) { Off o = new Off(); o.today = true; o.day = td; o.start = k.getTimeInMillis(); o.days = 1; return o; }
        // runs of days off (weekends and holidays) that hold a holiday: the one we are in, or one starting in the next 10 days
        Calendar r = (Calendar) k.clone();
        for (int i = 0; i <= 10; i++, r.add(Calendar.DAY_OF_YEAR, 1)) {
            Calendar prev = (Calendar) r.clone(); prev.add(Calendar.DAY_OF_YEAR, -1);
            boolean offPrev = weekend(prev) || on(c, cc, prev) != null;
            if (!(weekend(r) || on(c, cc, r) != null) || (offPrev && i > 0)) continue;     // today, or the first day of a run
            Calendar e = (Calendar) r.clone();
            int n = 0; Day h = null;
            while (n < 16 && (weekend(e) || on(c, cc, e) != null)) { Day x = on(c, cc, e); if (x != null && h == null) h = x; n++; e.add(Calendar.DAY_OF_YEAR, 1); }
            if (n >= 3 && h != null) { Off o = new Off(); o.start = r.getTimeInMillis(); o.days = n; o.day = h; return o; }
        }
        return null;
    }

    static boolean doneToday(Context c) { return sp(c).getInt("holDone", -1) == Days.day(System.currentTimeMillis()); }
    static void markDone(Context c) { sp(c).edit().putInt("holDone", Days.day(System.currentTimeMillis())).apply(); }

    // ---------------------------------------------------------------- plan with

    /** the starts (local midnight, ms) of weekdays in [a, b) that are public holidays where you live */
    static java.util.HashSet<Long> offDays(Context c, long a, long b) {
        java.util.HashSet<Long> out = new java.util.HashSet<Long>();
        String cc = home(c);
        if (cc == null) return out;
        Calendar k = Calendar.getInstance(); k.setTimeInMillis(a);
        k.set(Calendar.HOUR_OF_DAY, 0); k.set(Calendar.MINUTE, 0); k.set(Calendar.SECOND, 0); k.set(Calendar.MILLISECOND, 0);
        for (int i = 0; k.getTimeInMillis() < b && i < 31; i++, k.add(Calendar.DAY_OF_YEAR, 1))
            if (!weekend(k) && on(c, cc, k) != null) out.add(k.getTimeInMillis());
        return out;
    }
}
