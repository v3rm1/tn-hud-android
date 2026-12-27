package com.tokyonight.hud.live;

import android.content.Context;
import android.content.SharedPreferences;

import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Date;
import java.util.HashMap;
import java.util.Locale;
import java.util.TimeZone;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * What the keyboard's strip works out from the line being typed, with no model and nothing sent:
 *   - arithmetic after '=' ("=12*7" -> 84, "=sqrt(2)*3")
 *   - unit conversions ("5 km in miles", "180 c to f", "2 cups in ml", "250 g to oz")
 *   - date math ("today + 14d", "tomorrow + 2w", "today - 3m")
 *   - time-zone math ("18:00 cet to est", "09:30 pst in berlin")
 *   - cached ECB currency conversions ("45 usd to eur", using Search's cached fx_<pair> rates, zero network)
 *   - user text snippets (";key", via KbSnip)
 */
final class KbTools {
    private KbTools() { }

    static final class Hit { final int replace; final String text; Hit(int replace, String text) { this.replace = replace; this.text = text; } }

    // base units: metres, grams, millilitres, seconds, m/s, square metres
    static final HashMap<String, double[]> U = new HashMap<String, double[]>();   // unit -> {dimension, factor to base}
    static final int LEN = 1, MASS = 2, VOL = 3, TIME = 4, SPEED = 5, AREA = 6, TEMP = 7;
    static void u(int dim, double f, String... names) { for (String n : names) U.put(n, new double[]{dim, f}); }
    static {
        u(LEN, 0.001, "mm", "millimetre", "millimetres", "millimeter", "millimeters"); u(LEN, 0.01, "cm", "centimetre", "centimetres", "centimeter", "centimeters");
        u(LEN, 1, "m", "metre", "metres", "meter", "meters"); u(LEN, 1000, "km", "kilometre", "kilometres", "kilometer", "kilometers");
        u(LEN, 0.0254, "in", "inch", "inches"); u(LEN, 0.3048, "ft", "foot", "feet"); u(LEN, 0.9144, "yd", "yard", "yards"); u(LEN, 1609.344, "mi", "mile", "miles");
        u(MASS, 0.001, "mg");
        u(MASS, 1, "g", "gram", "grams", "gramm");
        u(MASS, 1000, "kg", "kilo", "kilos", "kilogram", "kilograms");
        u(MASS, 28.349523, "oz", "ounce", "ounces");
        u(MASS, 453.59237, "lb", "lbs", "pound", "pounds");
        u(VOL, 1, "ml", "millilitre", "millilitres", "milliliter", "milliliters"); u(VOL, 10, "cl"); u(VOL, 100, "dl"); u(VOL, 1000, "l", "litre", "litres", "liter", "liters");
        u(VOL, 5, "tsp", "teaspoon", "teaspoons", "tl"); u(VOL, 15, "tbsp", "tablespoon", "tablespoons", "el"); u(VOL, 240, "cup", "cups");
        u(VOL, 29.5735, "floz"); u(VOL, 473.176, "pt", "pint", "pints"); u(VOL, 946.353, "qt", "quart", "quarts"); u(VOL, 3785.41, "gal", "gallon", "gallons");
        u(TIME, 1, "s", "sec", "secs", "second", "seconds"); u(TIME, 60, "min", "mins", "minute", "minutes"); u(TIME, 3600, "h", "hr", "hrs", "hour", "hours"); u(TIME, 86400, "d", "day", "days");
        u(SPEED, 1 / 3.6, "kmh", "km/h", "kph"); u(SPEED, 0.44704, "mph", "mi/h"); u(SPEED, 1, "ms", "m/s"); u(SPEED, 0.514444, "kn", "kt", "knot", "knots");
        u(AREA, 1, "m2", "m\u00b2"); u(AREA, 10000, "ha", "hectare", "hectares"); u(AREA, 4046.856, "acre", "acres"); u(AREA, 1e6, "km2", "km\u00b2");
        u(TEMP, 1, "c", "\u00b0c", "celsius"); u(TEMP, 2, "f", "\u00b0f", "fahrenheit"); u(TEMP, 3, "k", "kelvin");
    }

    static final HashMap<String, String> TZ = new HashMap<String, String>();
    static {
        TZ.put("utc", "UTC"); TZ.put("gmt", "UTC"); TZ.put("london", "Europe/London"); TZ.put("bst", "Europe/London");
        TZ.put("cet", "Europe/Berlin"); TZ.put("cest", "Europe/Berlin"); TZ.put("berlin", "Europe/Berlin"); TZ.put("oslo", "Europe/Oslo"); TZ.put("paris", "Europe/Paris");
        TZ.put("eet", "Europe/Helsinki"); TZ.put("ist", "Asia/Kolkata"); TZ.put("india", "Asia/Kolkata");
        TZ.put("jst", "Asia/Tokyo"); TZ.put("tokyo", "Asia/Tokyo"); TZ.put("sydney", "Australia/Sydney"); TZ.put("aest", "Australia/Sydney");
        TZ.put("est", "America/New_York"); TZ.put("edt", "America/New_York"); TZ.put("ny", "America/New_York"); TZ.put("nyc", "America/New_York");
        TZ.put("cst", "America/Chicago"); TZ.put("cdt", "America/Chicago");
        TZ.put("mst", "America/Denver"); TZ.put("mdt", "America/Denver");
        TZ.put("pst", "America/Los_Angeles"); TZ.put("pdt", "America/Los_Angeles"); TZ.put("la", "America/Los_Angeles"); TZ.put("sf", "America/Los_Angeles");
    }

    static final Pattern CONV = Pattern.compile("(?i)(-?\\d+(?:[.,]\\d+)?)\\s*([a-z\u00b0\u00b2/0-9]{1,14})\\s+(?:in|to|into|nach|->|=>)\\s+([a-z\u00b0\u00b2/0-9]{1,14})\\s*$");
    static final Pattern EQ = Pattern.compile("=\\s*([-+*/^%().,\\d\\s a-zA-Z\u00d7\u00f7]{1,60})$");
    static final Pattern PCT = Pattern.compile("(?i)(-?\\d+(?:[.,]\\d+)?)\\s*([+-])\\s*(\\d+(?:[.,]\\d+)?)\\s*%");
    static final Pattern DATEMATH = Pattern.compile("(?i)(today|tomorrow|yesterday)\\s*([+-])\\s*(\\d{1,4})\\s*(d|days?|w|wks?|weeks?|m|mos?|months?)\\s*$");
    static final Pattern TZMATH = Pattern.compile("(?i)(\\d{1,2})(?::(\\d{2}))?\\s*([a-z]{2,7})\\s+(?:in|to|->|=>)\\s+([a-z]{2,7})\\s*$");
    static final Pattern FX = Pattern.compile("(?i)(\\d+(?:[.,]\\d+)?)\\s*([a-z]{3})\\s+(?:in|to|->|=>)\\s+([a-z]{3})\\s*$");

    static String fmt(double v) {
        if (Math.abs(v) >= 1000 || v == Math.rint(v)) return Calc.format(Math.round(v * 100) / 100.0);
        String s = String.format(Locale.US, "%.3f", v).replaceAll("0+$", "");
        return s.endsWith(".") ? s.substring(0, s.length() - 1) : s;
    }

    static Double convert(double v, String from, String to) {
        double[] a = U.get(from.toLowerCase(Locale.ROOT)), b = U.get(to.toLowerCase(Locale.ROOT));
        if (a == null || b == null || a[0] != b[0]) return null;
        if (a[0] == TEMP) {
            double c = a[1] == 1 ? v : a[1] == 2 ? (v - 32) * 5 / 9 : v - 273.15;
            return b[1] == 1 ? c : b[1] == 2 ? c * 9 / 5 + 32 : c + 273.15;
        }
        return v * a[1] / b[1];
    }

    static Hit dateMath(String line, long now) {
        Matcher m = DATEMATH.matcher(line);
        if (!m.find()) return null;
        Calendar cal = Calendar.getInstance(); cal.setTimeInMillis(now);
        String base = m.group(1).toLowerCase(Locale.ROOT);
        if ("tomorrow".equals(base)) cal.add(Calendar.DAY_OF_YEAR, 1);
        else if ("yesterday".equals(base)) cal.add(Calendar.DAY_OF_YEAR, -1);
        int sign = "-".equals(m.group(2)) ? -1 : 1;
        int n; try { n = Integer.parseInt(m.group(3)); } catch (NumberFormatException e) { return null; }
        String u = m.group(4).toLowerCase(Locale.ROOT);
        if (u.startsWith("w")) cal.add(Calendar.DAY_OF_YEAR, sign * n * 7);
        else if (u.startsWith("m")) cal.add(Calendar.MONTH, sign * n);
        else cal.add(Calendar.DAY_OF_YEAR, sign * n);
        String out = new SimpleDateFormat("EEE d MMM yyyy", Locale.UK).format(cal.getTime());
        return new Hit(m.group().length(), out);
    }

    static Hit tzMath(String line, long now) {
        Matcher m = TZMATH.matcher(line);
        if (!m.find()) return null;
        String fId = TZ.get(m.group(3).toLowerCase(Locale.ROOT)), tId = TZ.get(m.group(4).toLowerCase(Locale.ROOT));
        if (fId == null || tId == null) return null;
        int hh = Integer.parseInt(m.group(1)), mm = m.group(2) == null ? 0 : Integer.parseInt(m.group(2));
        if (hh < 0 || hh > 23 || mm < 0 || mm > 59) return null;
        TimeZone fz = TimeZone.getTimeZone(fId), tz = TimeZone.getTimeZone(tId);
        int diffMin = (tz.getOffset(now) - fz.getOffset(now)) / 60000;
        int total = hh * 60 + mm + diffMin;
        int dayDelta = 0;
        while (total < 0) { total += 1440; dayDelta--; }
        while (total >= 1440) { total -= 1440; dayDelta++; }
        String out = String.format(Locale.US, "%02d:%02d %s%s", total / 60, total % 60, m.group(4).toUpperCase(Locale.ROOT), dayDelta > 0 ? " (+1d)" : dayDelta < 0 ? " (-1d)" : "");
        return new Hit(m.group().length(), out);
    }

    static Hit currency(Context c, String line) {
        if (c == null) return null;
        Matcher m = FX.matcher(line);
        if (!m.find()) return null;
        String from = m.group(2).toUpperCase(Locale.ROOT), to = m.group(3).toUpperCase(Locale.ROOT);
        if (from.equals(to)) return null;
        SharedPreferences p = Prefs.of(c);
        float rate = Prefs.flt(p, "fx_" + from + to, -1f);
        if (rate <= 0) {
            float rev = Prefs.flt(p, "fx_" + to + from, -1f);
            if (rev > 0) rate = 1f / rev;
        }
        if (rate <= 0) return null;
        try {
            double v = Double.parseDouble(m.group(1).replace(',', '.'));
            return new Hit(m.group().length(), String.format(Locale.US, "%.2f %s", v * rate, to));
        } catch (NumberFormatException e) { return null; }
    }

    /** pure hit (no Context): arithmetic, unit conversion, date math, time-zone math */
    static Hit hit(String line) { return hit(line, System.currentTimeMillis()); }

    static Hit hit(String line, long now) {
        if (line == null) return null;
        Matcher m = EQ.matcher(line);
        if (m.find()) {
            String ex = m.group(1).trim();
            boolean each = ex.toLowerCase(Locale.ROOT).endsWith(" each") || ex.toLowerCase(Locale.ROOT).endsWith(" pp");
            if (each) ex = ex.replaceAll("(?i)\\s+(?:each|pp)$", "").trim();
            Matcher pm = PCT.matcher(ex);
            if (pm.matches()) {
                try {
                    double base = Double.parseDouble(pm.group(1).replace(',', '.')), pct = Double.parseDouble(pm.group(3).replace(',', '.'));
                    double v = "+".equals(pm.group(2)) ? base * (1.0 + pct / 100.0) : base * (1.0 - pct / 100.0);
                    return new Hit(m.group().length(), Calc.format(Math.round(v * 100.0) / 100.0) + (each ? " each" : ""));
                } catch (NumberFormatException ignored) { }
            }
            if (ex.length() >= 1 && ex.matches(".*\\d.*") && (Calc.looksLike(ex) || ex.matches("[\\d.,]+"))) {
                try {
                    double v = Calc.eval(ex);
                    if (!Double.isNaN(v) && !Double.isInfinite(v)) return new Hit(m.group().length(), Calc.format(v) + (each ? " each" : ""));
                } catch (Throwable ignored) { }
            }
        }
        Hit dm = dateMath(line, now);
        if (dm != null) return dm;
        Hit zm = tzMath(line, now);
        if (zm != null) return zm;
        m = CONV.matcher(line);
        if (m.find()) {
            try {
                Double r = convert(Double.parseDouble(m.group(1).replace(',', '.')), m.group(2), m.group(3));
                if (r != null) return new Hit(m.group().length(), fmt(r) + " " + m.group(3));
            } catch (NumberFormatException ignored) { }
        }
        return null;
    }

    /** full keyboard hit: pure tools + cached ECB currency + built-in ;slots/;date/;now + user ;snippets */
    static Hit hit(Context c, String line) {
        Hit h = hit(line);
        if (h != null) return h;
        Hit fx = currency(c, line);
        if (fx != null) return fx;
        if (c != null && line != null) {
            String lo = line.toLowerCase(Locale.ROOT);
            if (lo.endsWith(";slots")) {
                String slots = Integrations.freeSlots(c, "");
                if (slots != null && !slots.isEmpty()) return new Hit(6, slots);
            } else if (lo.endsWith(";date")) {
                return new Hit(5, new SimpleDateFormat("EEE d MMM yyyy", Locale.UK).format(new Date()));
            } else if (lo.endsWith(";now")) {
                return new Hit(4, new SimpleDateFormat("HH:mm", Locale.UK).format(new Date()));
            }
        }
        return KbSnip.match(c, line);
    }
}
