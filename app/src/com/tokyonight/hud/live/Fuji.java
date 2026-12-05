package com.tokyonight.hud.live;

import android.content.Context;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.location.Location;
import android.provider.MediaStore;

import java.util.ArrayList;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * For a Fujifilm X-T50 (pref fjOn): a film-simulation recipe for
 * the light outside now (FujiAct, search "film recipe"), a light meter (MeterAct), firmware news from Fujifilm's
 * download page, a weekly photo assignment next to the side quest, and the camera kit on trip packing lists when you
 * have shot with it lately (its files, DSCF*.JPG / *.RAF or a FUJIFILM folder, in the photo library).
 *
 * The recipes are TN-HUD's own, for X-Trans V cameras (X-T50, X-S20, X100VI…: Reala Ace, Nostalgic Neg and the rest).
 */
final class Fuji {
    private Fuji() { }

    static final int NOTE_ID = 4798;

    static SharedPreferences sp(Context c) { return Prefs.of(c); }
    static boolean on(Context c) { return sp(c).getBoolean("fjOn", true); }
    static String model(Context c) { return "x-t50"; }                    // the camera's page name at Fujifilm
    static String modelName(Context c) { return model(c).toUpperCase(Locale.ROOT); }

    // ---------------------------------------------------------------- light

    static final String SUNNY = "sunny", PARTLY = "partly cloudy", OVERCAST = "overcast", RAIN = "rain", FOG = "fog", SNOW = "snow",
            GOLDEN = "low sun", BLUE = "blue hour", NIGHT = "night";

    /** the light now, from the sun's height (where you are) and the weather code (WMO) */
    static String light(int wmo, double sunAlt) {
        boolean dull = wmo == 3 || wmo == 45 || wmo == 48 || (wmo >= 51 && wmo <= 99);
        if (sunAlt < -6) return NIGHT;
        if (sunAlt < 0) return BLUE;
        if (sunAlt < 8 && !dull) return GOLDEN;
        if (wmo == 45 || wmo == 48) return FOG;
        if ((wmo >= 71 && wmo <= 77) || wmo == 85 || wmo == 86) return SNOW;
        if ((wmo >= 51 && wmo <= 67) || (wmo >= 80 && wmo <= 82) || wmo >= 95) return RAIN;
        if (wmo == 3) return OVERCAST;
        if (wmo == 2) return PARTLY;
        return SUNNY;
    }

    /** a rough EV100 for a light (sunny 16 and its cousins), for the meter tile before the phone meters */
    static double evGuess(String light) {
        return light.equals(SNOW) ? 16 : light.equals(SUNNY) ? 15 : light.equals(PARTLY) ? 14 : light.equals(GOLDEN) ? 12 : light.equals(OVERCAST) ? 12
                : light.equals(FOG) ? 12 : light.equals(RAIN) ? 11 : light.equals(BLUE) ? 8 : 5;
    }

    static String lightNow(Context c) {
        HudRenderer.Data d = HudBus.data;
        Location f = Places.fix;
        double alt = 30;
        if (f != null) try { alt = Astro.pos(Astro.SUN, System.currentTimeMillis(), f.getLatitude(), f.getLongitude())[0]; } catch (Throwable ignored) { }
        else { int h = java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY); alt = h >= 21 || h < 6 ? -10 : 30; }
        return light(d != null ? d.wxCode : 1, alt);
    }

    // ---------------------------------------------------------------- recipes

    /** name, the light it is for, why, then the settings in camera menu order (label, value) */
    static final String[][] RECIPES = {
            {"Hard Sun Chrome", SUNNY, "Classic Chrome tames midday contrast; warm shift and DR400 keep skin and sky.",
                    "Film simulation", "Classic Chrome", "Grain", "Weak, small", "Colour chrome effect", "Strong", "Colour chrome FX blue", "Weak",
                    "White balance", "Daylight, R +2 B −4", "Dynamic range", "DR400", "Highlight", "−1", "Shadow", "+1", "Colour", "+2",
                    "Sharpness", "0", "High ISO NR", "−4", "Clarity", "0", "ISO", "Auto, up to 6400", "Exposure", "+1/3"},
            {"Velvet Sky", SUNNY, "Deep blue skies and saturated foliage; for clear days and landscapes.",
                    "Film simulation", "Velvia", "Grain", "Off", "Colour chrome effect", "Weak", "Colour chrome FX blue", "Strong",
                    "White balance", "Auto, R 0 B −1", "Dynamic range", "DR200", "Highlight", "−1", "Shadow", "0", "Colour", "0",
                    "Sharpness", "+1", "High ISO NR", "−4", "Clarity", "+1", "ISO", "Auto, up to 3200", "Exposure", "0"},
            {"Soft Cloud", PARTLY, "Astia's gentle tones for broken cloud and changing light; kind to faces.",
                    "Film simulation", "Astia", "Grain", "Off", "Colour chrome effect", "Weak", "Colour chrome FX blue", "Weak",
                    "White balance", "Auto, R +1 B −1", "Dynamic range", "DR200", "Highlight", "−1", "Shadow", "−1", "Colour", "+1",
                    "Sharpness", "0", "High ISO NR", "−4", "Clarity", "0", "ISO", "Auto, up to 6400", "Exposure", "+1/3"},
            {"Grey Day Negative", OVERCAST, "Classic Negative adds bite and colour that flat grey light lacks.",
                    "Film simulation", "Classic Negative", "Grain", "Weak, large", "Colour chrome effect", "Strong", "Colour chrome FX blue", "Weak",
                    "White balance", "Auto, R +1 B −2", "Dynamic range", "DR400", "Highlight", "+1", "Shadow", "+2", "Colour", "+3",
                    "Sharpness", "−1", "High ISO NR", "−4", "Clarity", "−1", "ISO", "Auto, up to 6400", "Exposure", "+2/3"},
            {"Wet Streets", RAIN, "Nostalgic Neg's amber warmth against wet reflections; grain for the mood.",
                    "Film simulation", "Nostalgic Neg.", "Grain", "Strong, small", "Colour chrome effect", "Strong", "Colour chrome FX blue", "Off",
                    "White balance", "4800 K, R +1 B −3", "Dynamic range", "DR400", "Highlight", "−1", "Shadow", "+1", "Colour", "+1",
                    "Sharpness", "−2", "High ISO NR", "−4", "Clarity", "−2", "ISO", "Auto, up to 12800", "Exposure", "+1/3"},
            {"Fog Silver", FOG, "Black and white with the contrast pushed back up; fog becomes layers.",
                    "Film simulation", "Acros + Ye filter", "Grain", "Weak, small", "Monochromatic colour", "WC 0, MG 0", "Colour chrome effect", "Off",
                    "White balance", "Auto", "Dynamic range", "DR200", "Highlight", "+2", "Shadow", "+2", "Sharpness", "+1",
                    "High ISO NR", "−4", "Clarity", "+2", "ISO", "Auto, up to 6400", "Exposure", "+2/3"},
            {"Snow Blue", SNOW, "Clean whites with a hint of cold; expose up so snow isn't grey.",
                    "Film simulation", "Provia", "Grain", "Off", "Colour chrome effect", "Off", "Colour chrome FX blue", "Weak",
                    "White balance", "Auto white priority, R 0 B −1", "Dynamic range", "DR200", "Highlight", "−1", "Shadow", "0", "Colour", "+1",
                    "Sharpness", "0", "High ISO NR", "−4", "Clarity", "0", "ISO", "Auto, up to 3200", "Exposure", "+1"},
            {"Low Sun Gold", GOLDEN, "Reala Ace with a warm shift: long shadows and golden skin, highlights held.",
                    "Film simulation", "Reala Ace", "Grain", "Weak, small", "Colour chrome effect", "Weak", "Colour chrome FX blue", "Off",
                    "White balance", "Daylight, R +3 B −5", "Dynamic range", "DR400", "Highlight", "−2", "Shadow", "+1", "Colour", "+2",
                    "Sharpness", "0", "High ISO NR", "−4", "Clarity", "0", "ISO", "Auto, up to 6400", "Exposure", "−1/3"},
            {"Blue Hour Cine", BLUE, "Eterna's soft roll-off with a cool shift; city lights against a blue sky.",
                    "Film simulation", "Eterna", "Grain", "Weak, small", "Colour chrome effect", "Off", "Colour chrome FX blue", "Strong",
                    "White balance", "5200 K, R −2 B +2", "Dynamic range", "DR400", "Highlight", "0", "Shadow", "+1", "Colour", "+2",
                    "Sharpness", "−1", "High ISO NR", "−4", "Clarity", "−2", "ISO", "Auto, up to 12800", "Exposure", "0"},
            {"Neon Night", NIGHT, "Pro Neg Hi's punch and big grain for street lights and signs.",
                    "Film simulation", "Pro Neg. Hi", "Grain", "Strong, large", "Colour chrome effect", "Strong", "Colour chrome FX blue", "Weak",
                    "White balance", "Auto ambience priority, R +2 B −2", "Dynamic range", "DR100", "Highlight", "+1", "Shadow", "+2", "Colour", "+2",
                    "Sharpness", "−2", "High ISO NR", "−4", "Clarity", "0", "ISO", "Auto, up to 12800", "Exposure", "−1/3"},
            {"Rain Bypass", RAIN, "Eterna Bleach Bypass: desaturated and hard, for storms and grit.",
                    "Film simulation", "Eterna Bleach Bypass", "Grain", "Weak, large", "Colour chrome effect", "Strong", "Colour chrome FX blue", "Off",
                    "White balance", "Auto, R +1 B −1", "Dynamic range", "DR200", "Highlight", "0", "Shadow", "+1", "Colour", "0",
                    "Sharpness", "0", "High ISO NR", "−4", "Clarity", "+1", "ISO", "Auto, up to 6400", "Exposure", "0"},
            {"Overcast Mono", OVERCAST, "Acros with a red filter: grey skies turn dramatic, textures pop.",
                    "Film simulation", "Acros + R filter", "Grain", "Strong, small", "Monochromatic colour", "WC +1, MG 0", "Colour chrome effect", "Off",
                    "White balance", "Auto", "Dynamic range", "DR200", "Highlight", "+1", "Shadow", "+2", "Sharpness", "+1",
                    "High ISO NR", "−4", "Clarity", "+1", "ISO", "Auto, up to 6400", "Exposure", "+1/3"},
    };

    /** the recipes for a light (the first is today's), then the rest */
    static ArrayList<String[]> recipes(String light) {
        ArrayList<String[]> L = new ArrayList<String[]>();
        for (String[] r : RECIPES) if (r[1].equals(light)) L.add(r);
        if (light.equals(PARTLY)) for (String[] r : RECIPES) if (r[1].equals(SUNNY)) L.add(r);
        for (String[] r : RECIPES) if (!L.contains(r)) L.add(r);
        return L;
    }

    // ---------------------------------------------------------------- the camera lately

    /** photos from a Fujifilm camera in the last days (file names DSCF…, RAF files, a FUJIFILM folder) */
    static int recentShots(Context c, int days) {
        Cursor q = null;
        try {
            q = c.getContentResolver().query(MediaStore.Files.getContentUri("external"), new String[]{MediaStore.MediaColumns._ID},
                    "(" + MediaStore.MediaColumns.DISPLAY_NAME + " LIKE 'DSCF%' OR " + MediaStore.MediaColumns.DISPLAY_NAME + " LIKE '%.RAF' OR "
                            + MediaStore.MediaColumns.DATA + " LIKE '%FUJIFILM%') AND " + MediaStore.MediaColumns.DATE_ADDED + ">?",
                    new String[]{String.valueOf(System.currentTimeMillis() / 1000 - days * 86400L)}, null);
            return q == null ? 0 : q.getCount();
        } catch (Throwable t) { return 0; }
        finally { if (q != null) q.close(); }
    }

    /** the camera kit for a trip's packing list, when the camera was used in the last 60 days */
    static ArrayList<String> kit(Context c, int nights) {
        ArrayList<String> L = new ArrayList<String>();
        if (!on(c) || recentShots(c, 60) == 0) return L;
        String m = modelName(c);
        L.add(m + " and lens");
        L.add(m + " batteries (NP-W126S), charged" + (nights >= 3 ? ", plus a spare" : ""));
        L.add("USB-C cable or battery charger");
        L.add("SD cards, emptied");
        L.add("lens cloth" + (nights >= 4 ? " and blower" : ""));
        return L;
    }

    // ---------------------------------------------------------------- the weekly assignment

    static final String[] THEMES = {
            "reflections", "something red", "strangers' hands", "doors", "shadows longer than their owners", "one colour only",
            "through glass", "symmetry", "a stranger's portrait (ask first)", "texture up close", "lines leading in", "the colour blue",
            "frames inside the frame", "motion blur", "silhouettes", "the same place, three hours", "signs and letters", "rain or its traces",
            "light through leaves", "small among big", "stairs", "patterns broken", "from the hip", "triangles",
            "the oldest thing you can find", "street food", "bicycles", "a single tree", "contrast of old and new", "windows at night",
            "puddles", "minimalism: one subject, empty space", "hats", "numbers", "golden things", "people waiting",
            "upside down", "dogs and their people", "neon", "a whole story in three frames", "corners", "fog, steam or smoke",
            "markets", "green", "close to the ground", "from above", "hands at work", "black and white only",
            "the walk home", "curves", "a self-portrait without your face", "what you saw first today"};

    /** this week's assignment (ISO-ish: changes on Monday) */
    static String theme() {
        int wk = (Days.day(System.currentTimeMillis()) + 3) / 7;               // epoch day 0 was a Thursday
        return THEMES[Math.abs(wk) % THEMES.length];
    }

    // ---------------------------------------------------------------- firmware

    static final Pattern FW = Pattern.compile("accordion-title[^>]*>\\s*Ver\\.(\\d+\\.\\d+)\\s*</a>\\s*<div class=\"accordion-content\">(.*?)</div>", Pattern.DOTALL);
    static final Pattern FW_DATE = Pattern.compile("post-list__date\">([0-9.]+)</small>\\s*<span class=\"post-list__title\">[^<]*Ver\\.(\\d+\\.\\d+)");

    /** {version, date or "", notes} of the newest firmware on the page, or null */
    static String[] parseFirmware(String html) {
        Matcher m = FW.matcher(html);
        if (!m.find()) return null;
        String v = m.group(1);
        String notes = m.group(2).replaceAll("(?s)<[^>]+>", " ").replace("&nbsp;", " ").replace("&lt;", "<").replace("&gt;", ">").replace("&amp;", "&")
                .replaceAll("\\s+", " ").trim();
        String date = "";
        Matcher d = FW_DATE.matcher(html);
        while (d.find()) if (d.group(2).equals(v)) { date = d.group(1); break; }
        return new String[]{v, date, notes};
    }

    static String url(Context c) { return "https://www.fujifilm-x.com/global/support/download/firmware/cameras/" + model(c) + "/"; }

    /** every 3 days (AlertJob): new firmware on Fujifilm's page, told once per version */
    static void firmware(Context c) {
        if (!on(c)) return;
        SharedPreferences p = sp(c);
        if (System.currentTimeMillis() - p.getLong("fjFwAt", 0) < 3 * 86400000L) return;
        p.edit().putLong("fjFwAt", System.currentTimeMillis()).apply();
        String[] f;
        try { f = parseFirmware(Bins.get(url(c))); } catch (Throwable t) { return; }
        if (f == null) return;
        p.edit().putString("fjFwLatest", f[0] + "\t" + f[1] + "\t" + f[2]).apply();
        String seen = p.getString("fjFwSeen", "");
        if (f[0].equals(seen)) return;
        p.edit().putString("fjFwSeen", f[0]).apply();
        String what = summary(c, f[2], false);
        Alerts.notify(c, NOTE_ID, modelName(c) + " firmware Ver." + f[0] + (seen.isEmpty() ? " is the latest" : " is out"),
                (what.isEmpty() ? "" : what + " · ") + "your camera's version: hold DISP/BACK while switching it on",
                new android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(url(c))));
    }

    /** the notes in a line: the on-device model when it may run now, else the first sentence after the header */
    static String summary(Context c, String notes, boolean fg) {
        String plain = notes.replaceFirst("^The firmware update Ver\\.[0-9.]+ from [^:]+:\\s*", "");
        if (plain.length() > 140) plain = plain.substring(0, 137).replaceFirst("\\s+\\S*$", "") + "…";
        try {
            if (Ask.on(c) && (fg ? Mind.readyNow(c) : Mind.ready(c))) {
                org.json.JSONObject schema = new org.json.JSONObject().put("type", "object")
                        .put("properties", new org.json.JSONObject().put("line", new org.json.JSONObject().put("type", "string")))
                        .put("required", new org.json.JSONArray().put("line"));
                org.json.JSONArray m = new org.json.JSONArray()
                        .put(new org.json.JSONObject().put("role", "system").put("content", "Say what this camera firmware update changes in one plain line, at most 20 words. "
                                + "Only what the notes say. JSON only: line."))
                        .put(new org.json.JSONObject().put("role", "user").put("content", notes.length() > 1500 ? notes.substring(0, 1500) : notes));
                String s = new org.json.JSONObject(Ask.complete(c, m, schema, 60)).optString("line", "").trim();
                if (s.length() > 5 && s.length() < 200) return s;
            }
        } catch (Throwable ignored) { }
        return plain;
    }

    // ---------------------------------------------------------------- light meter

    /** EV at ISO 100 from illuminance (incident metering, C = 250) */
    static double ev100(double lux) { return Math.log(Math.max(lux, 0.01) * 100 / 250.0) / Math.log(2); }

    /** shutter time in seconds for an aperture and ISO (and ND stops) */
    static double shutter(double ev100, double f, int iso, int nd) { return f * f / (Math.pow(2, ev100) * iso / 100.0) * Math.pow(2, nd); }

    static final double[] SPEEDS = {1 / 32000.0, 1 / 25000.0, 1 / 20000.0, 1 / 16000.0, 1 / 12800.0, 1 / 10000.0, 1 / 8000.0, 1 / 6400.0, 1 / 5000.0,
            1 / 4000.0, 1 / 3200.0, 1 / 2500.0, 1 / 2000.0, 1 / 1600.0, 1 / 1250.0, 1 / 1000.0, 1 / 800.0, 1 / 640.0, 1 / 500.0, 1 / 400.0, 1 / 320.0,
            1 / 250.0, 1 / 200.0, 1 / 160.0, 1 / 125.0, 1 / 100.0, 1 / 80.0, 1 / 60.0, 1 / 50.0, 1 / 40.0, 1 / 30.0, 1 / 25.0, 1 / 20.0, 1 / 15.0,
            1 / 13.0, 1 / 10.0, 1 / 8.0, 1 / 6.0, 1 / 5.0, 1 / 4.0, 1 / 3.0, 1 / 2.5, 1 / 2.0, 1 / 1.6, 1 / 1.3, 1, 1.3, 1.6, 2, 2.5, 3.2, 4, 5, 6.5, 8, 10, 13, 15, 20, 25, 30};

    /** a shutter time as the camera shows it: 1/250, 0.8", 2.5", 1'20" */
    static String speed(double t) {
        if (t > 30) { long s = Math.round(t); return s >= 60 ? (s / 60) + "′" + (s % 60 > 0 ? String.format(Locale.US, "%02d″", s % 60) : "") : s + "″"; }
        double best = SPEEDS[0];
        for (double s : SPEEDS) if (Math.abs(Math.log(s / t)) < Math.abs(Math.log(best / t))) best = s;
        if (best >= 1) return (best == Math.rint(best) ? String.valueOf((int) best) : String.format(Locale.US, "%.1f", best)) + "″";
        if (best > 0.3) return String.format(Locale.US, "%.1f″", best);
        return "1/" + Math.round(1 / best);
    }
}
