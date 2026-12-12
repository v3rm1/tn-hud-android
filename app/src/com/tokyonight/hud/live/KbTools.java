package com.tokyonight.hud.live;

import java.util.HashMap;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * What the keyboard's strip works out from the line being typed, with no model and nothing sent: arithmetic after an equals sign ("=12*7" gives 84,
 * "=sqrt(2)*3"), and a unit conversion at the end of the line ("5 km in miles", "180 c to f", "2 cups in ml", "250 g to oz"). The strip offers the answer as a
 * chip; a tap replaces what was typed with it. Units: length (mm cm m km in ft yd mi), mass (mg g kg oz lb), volume (ml l tsp tbsp cup floz pt qt gal),
 * temperature (c f k), time (s min h d), speed (kmh mph ms kn) and area (m2 ha acre). The cups and spoons are the metric ones of the kitchen
 * (a cup is 240 ml, a tablespoon 15 ml, a teaspoon 5 ml).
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
        u(MASS, 0.001, "mg"); u(MASS, 1, "g", "gram", "grams", "gramm"); u(MASS, 1000, "kg", "kilo", "kilos", "kilogram", "kilograms"); u(MASS, 28.349523, "oz", "ounce", "ounces"); u(MASS, 453.59237, "lb", "lbs", "pound", "pounds");
        u(VOL, 1, "ml", "millilitre", "millilitres", "milliliter", "milliliters"); u(VOL, 10, "cl"); u(VOL, 100, "dl"); u(VOL, 1000, "l", "litre", "litres", "liter", "liters");
        u(VOL, 5, "tsp", "teaspoon", "teaspoons", "tl"); u(VOL, 15, "tbsp", "tablespoon", "tablespoons", "el"); u(VOL, 240, "cup", "cups");
        u(VOL, 29.5735, "floz"); u(VOL, 473.176, "pt", "pint", "pints"); u(VOL, 946.353, "qt", "quart", "quarts"); u(VOL, 3785.41, "gal", "gallon", "gallons");
        u(TIME, 1, "s", "sec", "secs", "second", "seconds"); u(TIME, 60, "min", "mins", "minute", "minutes"); u(TIME, 3600, "h", "hr", "hrs", "hour", "hours"); u(TIME, 86400, "d", "day", "days");
        u(SPEED, 1 / 3.6, "kmh", "km/h", "kph"); u(SPEED, 0.44704, "mph", "mi/h"); u(SPEED, 1, "ms", "m/s"); u(SPEED, 0.514444, "kn", "kt", "knot", "knots");
        u(AREA, 1, "m2", "m\u00b2"); u(AREA, 10000, "ha", "hectare", "hectares"); u(AREA, 4046.856, "acre", "acres"); u(AREA, 1e6, "km2", "km\u00b2");
        u(TEMP, 1, "c", "\u00b0c", "celsius"); u(TEMP, 2, "f", "\u00b0f", "fahrenheit"); u(TEMP, 3, "k", "kelvin");
    }

    static final Pattern CONV = Pattern.compile("(?i)(-?\\d+(?:[.,]\\d+)?)\\s*([a-z\u00b0\u00b2/0-9]{1,14})\\s+(?:in|to|into|nach|->|=>)\\s+([a-z\u00b0\u00b2/0-9]{1,14})\\s*$");
    static final Pattern EQ = Pattern.compile("=\\s*([-+*/^%().,\\d\\s a-zA-Z\u00d7\u00f7]{1,60})$");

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

    /** the answer for the end of a line, or null: "=2*21" gives {the typed length, "42"}; "5 km in mi" gives {length, "3.107 mi"} */
    static Hit hit(String line) {
        if (line == null) return null;
        Matcher m = EQ.matcher(line);
        if (m.find()) {
            String ex = m.group(1).trim();
            if (ex.length() >= 1 && ex.matches(".*\\d.*") && (Calc.looksLike(ex) || ex.matches("[\\d.,]+"))) {
                try { double v = Calc.eval(ex); if (!Double.isNaN(v) && !Double.isInfinite(v)) return new Hit(m.group().length(), Calc.format(v)); } catch (Throwable ignored) { }
            }
        }
        m = CONV.matcher(line);
        if (m.find()) {
            try {
                Double r = convert(Double.parseDouble(m.group(1).replace(',', '.')), m.group(2), m.group(3));
                if (r != null) return new Hit(m.group().length(), fmt(r) + " " + m.group(3));
            } catch (NumberFormatException ignored) { }
        }
        return null;
    }
}
