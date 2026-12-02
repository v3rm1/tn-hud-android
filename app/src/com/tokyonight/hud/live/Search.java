package com.tokyonight.hud.live;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;

import java.util.ArrayList;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * One search: what a query finds besides apps, for both the app list's search field and the pop-up (Rofi).
 *   pages      TN-HUD's own screens by name (insights, paths, peak finder, settings)
 *   contacts   names in the address book (READ_CONTACTS): opens the contact
 *   events     calendar events in the next 60 days by title: opens the event
 *   units      "5 mi", "12 kg in lb", "20 c", "100 km/h": the other unit; enter copies
 *   currency   "200 eur", "50 usd to sek": into your home currency (or the one named), at the ECB rate from
 *              frankfurter.app, fetched once a day per currency (only the two currency codes are sent)
 *   settings   Android's settings pages by name
 * All of it is read on the phone except the exchange rate.
 */
final class Search {
    static final int MAX = 6;

    static final String[][] PAGES = {
            {"Insights", "where your time and battery go, privacy, habits"}, {"Paths", "where you walked, ran and rode"},
            {"Peak finder", "name the hills you look at"}, {"TN-HUD settings", "look, tiles, lock screen, permissions"}};

    /** rows for raw (apps not included); later runs when a slow source (the exchange rate) arrives */
    static ArrayList<Rofi.Row> rows(HudLauncher l, String raw, boolean settings, Runnable later) {
        ArrayList<Rofi.Row> out = new ArrayList<Rofi.Row>();
        String r = raw == null ? "" : raw.trim();
        if (r.isEmpty()) return out;
        String q = HudLauncher.norm(r);
        Rofi.Row cv = convert(r);
        if (cv != null) out.add(cv);
        Rofi.Row cu = currency(l, r, later);
        if (cu != null) out.add(cu);
        if (Calc.looksLike(r)) try { String v = Calc.format(Calc.eval(r)); out.add(new Rofi.Row(Rofi.Row.CALC, "= " + v, "enter copies", v, null)); } catch (Exception ignored) { }
        for (int i = 0; i < PAGES.length && out.size() < MAX; i++) if (HudLauncher.score(PAGES[i][0], q) >= 2) out.add(new Rofi.Row(Rofi.Row.PAGE, PAGES[i][0], PAGES[i][1], String.valueOf(i), null));
        if (q.length() >= 2) {
            contacts(l, r, out);
            events(l, r, out);
        }
        if (settings) for (String[] st : Rofi.SETTINGS) { if (out.size() >= MAX) break; if (HudLauncher.score(st[0], q) >= 2) out.add(new Rofi.Row(Rofi.Row.SETTING, st[0], "settings", st[1], null)); }
        return out;
    }

    static void contacts(Context c, String q, ArrayList<Rofi.Row> out) {
        if (c.checkSelfPermission(android.Manifest.permission.READ_CONTACTS) != 0) return;
        android.database.Cursor k = null;
        try {
            k = c.getContentResolver().query(android.provider.ContactsContract.Contacts.CONTENT_URI,
                    new String[]{android.provider.ContactsContract.Contacts._ID, android.provider.ContactsContract.Contacts.LOOKUP_KEY, android.provider.ContactsContract.Contacts.DISPLAY_NAME},
                    android.provider.ContactsContract.Contacts.DISPLAY_NAME + " LIKE ? OR " + android.provider.ContactsContract.Contacts.DISPLAY_NAME + " LIKE ?",
                    new String[]{q + "%", "% " + q + "%"}, android.provider.ContactsContract.Contacts.TIMES_CONTACTED + " DESC");
            int n = 0;
            while (k != null && k.moveToNext() && n < 3 && out.size() < MAX) {
                android.net.Uri u = android.provider.ContactsContract.Contacts.getLookupUri(k.getLong(0), k.getString(1));
                out.add(new Rofi.Row(Rofi.Row.CONTACT, k.getString(2), "contact", u.toString(), null)); n++;
            }
        } catch (Throwable ignored) { } finally { if (k != null) k.close(); }
    }

    static void events(Context c, String q, ArrayList<Rofi.Row> out) {
        if (c.checkSelfPermission(android.Manifest.permission.READ_CALENDAR) != 0) return;
        android.database.Cursor k = null;
        try {
            long now = System.currentTimeMillis();
            android.net.Uri.Builder u = android.provider.CalendarContract.Instances.CONTENT_URI.buildUpon();
            android.content.ContentUris.appendId(u, now - 86400000L); android.content.ContentUris.appendId(u, now + 60 * 86400000L);
            k = c.getContentResolver().query(u.build(), new String[]{android.provider.CalendarContract.Instances.EVENT_ID, android.provider.CalendarContract.Instances.TITLE, android.provider.CalendarContract.Instances.BEGIN},
                    android.provider.CalendarContract.Instances.TITLE + " LIKE ?", new String[]{"%" + q + "%"}, android.provider.CalendarContract.Instances.BEGIN);
            java.text.SimpleDateFormat f = new java.text.SimpleDateFormat("EEE d MMM HH:mm", Locale.getDefault());
            int n = 0;
            while (k != null && k.moveToNext() && n < 2 && out.size() < MAX) {
                out.add(new Rofi.Row(Rofi.Row.EVENT, k.getString(1), "event · " + f.format(new java.util.Date(k.getLong(2))).toLowerCase(Locale.getDefault()), String.valueOf(k.getLong(0)), k.getLong(2))); n++;
            }
        } catch (Throwable ignored) { } finally { if (k != null) k.close(); }
    }

    // ---------------------------------------------------------------- units
    // {unit names (first is shown), the other unit, factor to it, offset}; temperatures are special
    static final Object[][] UNITS = {
            {new String[]{"km", "kilometre", "kilometres", "kilometer", "kilometers"}, "mi", 0.621371, 0.0},
            {new String[]{"mi", "mile", "miles"}, "km", 1.609344, 0.0},
            {new String[]{"m", "metre", "metres", "meter", "meters"}, "ft", 3.28084, 0.0},
            {new String[]{"ft", "foot", "feet"}, "m", 0.3048, 0.0},
            {new String[]{"cm"}, "in", 0.393701, 0.0},
            {new String[]{"in", "inch", "inches"}, "cm", 2.54, 0.0},
            {new String[]{"kg", "kilo", "kilos"}, "lb", 2.20462, 0.0},
            {new String[]{"lb", "lbs", "pound", "pounds"}, "kg", 0.453592, 0.0},
            {new String[]{"g", "gram", "grams"}, "oz", 0.035274, 0.0},
            {new String[]{"oz", "ounce", "ounces"}, "g", 28.3495, 0.0},
            {new String[]{"l", "litre", "litres", "liter", "liters"}, "gal", 0.264172, 0.0},
            {new String[]{"gal", "gallon", "gallons"}, "l", 3.78541, 0.0},
            {new String[]{"km/h", "kmh", "kph"}, "mph", 0.621371, 0.0},
            {new String[]{"mph"}, "km/h", 1.609344, 0.0},
            {new String[]{"m/s"}, "km/h", 3.6, 0.0},
            {new String[]{"c", "°c", "celsius"}, "°F", 1.8, 32.0},
            {new String[]{"f", "°f", "fahrenheit"}, "°C", 1 / 1.8, -32.0 / 1.8}};

    static final Pattern QTY = Pattern.compile("(?i)^\\s*(-?[0-9]+(?:[.,][0-9]+)?)\\s*([a-z°/]+)\\s*(?:(?:to|in|i|nach|til)\\s+([a-z°/]+))?\\s*$");

    static Rofi.Row convert(String r) {
        Matcher m = QTY.matcher(r);
        if (!m.find()) return null;
        double v = Double.parseDouble(m.group(1).replace(',', '.'));
        String u = m.group(2).toLowerCase(Locale.ROOT), to = m.group(3) == null ? null : m.group(3).toLowerCase(Locale.ROOT);
        for (Object[] U : UNITS) {
            for (String n : (String[]) U[0]) {
                if (!n.equals(u)) continue;
                String other = (String) U[1];
                if (to != null && !other.toLowerCase(Locale.ROOT).replace("°", "").equals(to.replace("°", ""))) return null;
                double out = v * (Double) U[2] + (Double) U[3];
                String s = fmt(out) + " " + other;
                return new Rofi.Row(Rofi.Row.CONVERT, fmt(v) + " " + ((String[]) U[0])[0] + " = " + s, "enter copies", fmt(out), null);
            }
        }
        return null;
    }

    static String fmt(double v) {
        double a = Math.abs(v);
        String s = a >= 100 ? String.format(Locale.US, "%.0f", v) : a >= 10 ? String.format(Locale.US, "%.1f", v) : String.format(Locale.US, "%.2f", v);
        return s.contains(".") ? s.replaceAll("0+$", "").replaceAll("\\.$", "") : s;
    }

    // ---------------------------------------------------------------- currency
    static final String[] CCY = {"EUR", "USD", "GBP", "NOK", "SEK", "DKK", "CHF", "PLN", "CZK", "HUF", "JPY", "CNY", "INR", "AUD", "CAD", "NZD", "ISK", "TRY", "THB", "SGD", "HKD", "KRW", "MXN", "BRL", "ZAR"};
    static final Pattern MONEY = Pattern.compile("(?i)^\\s*([0-9]+(?:[.,][0-9]+)?)\\s*([a-z]{3})\\s*(?:(?:to|in|i|nach|til)\\s+([a-z]{3}))?\\s*$");
    static volatile boolean busy;

    static boolean ccy(String c) { for (String x : CCY) if (x.equals(c)) return true; return false; }

    static Rofi.Row currency(final Context c, String r, final Runnable later) {
        Matcher m = MONEY.matcher(r);
        if (!m.find()) return null;
        final String from = m.group(2).toUpperCase(Locale.ROOT);
        String to0 = m.group(3) == null ? null : m.group(3).toUpperCase(Locale.ROOT);
        if (to0 == null) { to0 = Moments.homeCurrency(c); if (to0 == null || to0.equals(from)) to0 = "EUR".equals(from) ? "USD" : "EUR"; }
        final String to = to0;
        if (!ccy(from) || !ccy(to) || from.equals(to)) return null;
        double v = Double.parseDouble(m.group(1).replace(',', '.'));
        final SharedPreferences p = c.getSharedPreferences("hud", Context.MODE_PRIVATE);
        final String key = "fx_" + from + to;
        int day = Moments.dayKey(java.util.Calendar.getInstance());
        float rate = p.getInt(key + "_d", 0) == day ? p.getFloat(key, -1) : -1;
        if (rate <= 0) {
            if (!busy) {
                busy = true;
                new Thread(new Runnable() { public void run() {
                    try {
                        org.json.JSONObject js = new org.json.JSONObject(SetWallpaper.get(new java.net.URL("https://api.frankfurter.app/latest?from=" + from + "&to=" + to)));
                        float fr = (float) js.getJSONObject("rates").getDouble(to);
                        p.edit().putFloat(key, fr).putInt(key + "_d", Moments.dayKey(java.util.Calendar.getInstance())).apply();
                    } catch (Throwable ignored) { } finally { busy = false; }
                    if (later != null) later.run();
                } }).start();
            }
            return new Rofi.Row(Rofi.Row.INFO, fmt(v) + " " + from + " in " + to, "fetching the rate…", null, null);
        }
        String out = String.format(Locale.US, "%.2f", v * rate);
        return new Rofi.Row(Rofi.Row.CONVERT, fmt(v) + " " + from + " = " + out + " " + to, "ECB rate today · enter copies", out, null);
    }

    // ---------------------------------------------------------------- doing it
    /** the rows only Search makes (and calculator / copy rows); true when handled */
    static boolean run(HudLauncher l, Rofi.Row r) {
        try {
            switch (r.kind) {
                case Rofi.Row.CALC: case Rofi.Row.CONVERT:
                    ((android.content.ClipboardManager) l.getSystemService(Context.CLIPBOARD_SERVICE)).setPrimaryClip(android.content.ClipData.newPlainText("result", r.arg));
                    l.toast("Copied " + r.arg);
                    return true;
                case Rofi.Row.CONTACT:
                    l.startActivity(new Intent(Intent.ACTION_VIEW, android.net.Uri.parse(r.arg)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                    return true;
                case Rofi.Row.EVENT: {
                    Intent i = new Intent(Intent.ACTION_VIEW, android.content.ContentUris.withAppendedId(android.provider.CalendarContract.Events.CONTENT_URI, Long.parseLong(r.arg)));
                    if (r.ref instanceof Long) i.putExtra(android.provider.CalendarContract.EXTRA_EVENT_BEGIN_TIME, (Long) r.ref);
                    l.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                    return true;
                }
                case Rofi.Row.PAGE: {
                    int k = Integer.parseInt(r.arg);
                    Class<?> a = k == 0 ? InsightAct.class : k == 1 ? TracksAct.class : k == 2 ? PeakAct.class : SetWallpaper.class;
                    l.startActivity(new Intent(l, a).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                    return true;
                }
                case Rofi.Row.SETTING:
                    try { l.startActivity(new Intent(r.arg).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); }
                    catch (Exception e) { l.startActivity(new Intent(android.provider.Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); }
                    return true;
                default: return false;
            }
        } catch (Throwable t) { return true; }
    }
}
