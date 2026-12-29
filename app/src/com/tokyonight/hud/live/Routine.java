package com.tokyonight.hud.live;

import android.content.Context;
import android.content.Intent;
import android.net.Uri;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.UnsupportedEncodingException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/**
 * A routine in Samsung's Modes and Routines from a sentence to Ask: "make a routine: on weekdays at 22:30 if I'm at home, wind down". It
 * becomes a routine file, the kind Samsung's app writes when you share one, and is opened with that app: it shows what it read, and
 * nothing exists until you save it there. Conditions: a time, sunrise or sunset, a span of hours, days, a place TN-HUD knows, charging.
 * Actions: what a rule can do (offered to Samsung as a shortcut, Offer), an app opened, Do Not Disturb, dark mode, Wi-Fi.
 *
 * The format is Samsung's own and not documented: a zip of a head of 512 bytes, the routine as JSON and a foot. It is written as version
 * 1.0, the plain one. On import Samsung empties "open an app or do an app action" on purpose, so that a shared file can't start apps
 * unseen: the action is there, which one is chosen by hand, and Ask says so. An update of theirs may stop reading it; then their app says so or shows nothing. A place goes into the file with its
 * position; the file stays in TN-HUD's cache, is readable by Samsung's app only, and the next one replaces it. parse, body and file are
 * pure (RoutineTest).
 */
final class Routine {
    private Routine() { }

    static final String PKG = Offer.SAMSUNG, TYPE = "application/vnd.samsung.routines";
    static final int WEEK = 0x7F;                                        // bit 0: Sunday ... bit 6: Saturday
    /** Samsung's number for each day, from Sunday */
    static final int[] DAY = {16777216, 1048576, 65536, 4096, 256, 16, 1};

    /** what a sentence says; times in minutes, -1: none */
    static final class Spec {
        int at = -1, from = -1, to = -1, days = WEEK, sun, off;          // sun: 1 at sunrise, 2 at sunset, off minutes from it
        boolean dayed, charging, leaving;
        String place;
        ArrayList<String> does = new ArrayList<String>();
        boolean any() { return at >= 0 || from >= 0 || sun > 0 || dayed || charging || place != null; }
    }

    /** one action as Samsung knows it */
    static final class Act { String tag, label; String[][] params; Act(String tag, String label, String[]... params) { this.tag = tag; this.label = label; this.params = params; } }

    // ---------------------------------------------------------------- the sentence (pure)

    private static final Pattern HEAD = Pattern.compile("(?i)^(?:please )?(?:make|create|add|set up|build|new)?(?: me)?(?: an?)?(?: new)?(?: samsung)? ?routine(?: that| to| which|:|,)? +(.+)$");
    private static final String T = "(\\d{1,2})(?:[:.](\\d\\d))? ?(am|pm)?(?! ?(?:min|h\\b|hour|km|%|\\d))", D = "(?:sun|mon|tues|wednes|thurs|fri|satur)days?";
    private static final String END = "(?=\\s*(?:$|,|;|\\u0001|\\b(?:and|then|if|when|while|after|before|at|on|every|between|from)\\b))", NAME = "((?:the |my )?\\p{L}[\\p{L}\\p{N}'-]*(?: \\p{L}[\\p{L}\\p{N}'-]*){0,2}?)";

    static String asked(String line) { Matcher m = HEAD.matcher(line.trim().replaceAll("[.!]+$", "")); return m.matches() ? m.group(1) : null; }

    private static Matcher find(StringBuilder s, String p) { Matcher m = Pattern.compile("(?i)" + p).matcher(s); return m.find() ? m : null; }
    private static void cut(StringBuilder s, Matcher m) { int a = m.start(), b = m.end(); s.replace(a, b, " \u0001 "); }

    private static int minute(String h, String m, String half) throws Trigger.No {
        int a = Integer.parseInt(h), b = m == null ? 0 : Integer.parseInt(m);
        if (half != null) a = a % 12 + (half.equalsIgnoreCase("pm") ? 12 : 0);
        if (a > 23 || b > 59) throw new Trigger.No("There is no time " + h + (m == null ? "" : ":" + m) + ".");
        return a * 60 + b;
    }

    /** the routine in the words after "routine"; throws what can't be read */
    static Spec parse(String words) throws Trigger.No {
        Spec r = new Spec(); StringBuilder s = new StringBuilder(" " + words.trim() + " "); Matcher m;
        if ((m = find(s, "\\b(?:every ?day|daily|each day)\\b")) != null) { r.dayed = true; cut(s, m); }
        if ((m = find(s, "\\b(?:on |every )?(?:weekdays?|working days?)\\b")) != null) { r.dayed = true; r.days = 0x3E; cut(s, m); }
        if ((m = find(s, "\\b(?:on |every |at )?(?:the )?weekends?\\b")) != null) { r.dayed = true; r.days = 0x41; cut(s, m); }
        if ((m = find(s, "\\b(?:on|every) (" + D + "(?:(?:, and|,| and) " + D + ")*)\\b")) != null) {
            r.dayed = true;
            r.days = 0;
            for (int i = 0; i < 7; i++) if (m.group(1).toLowerCase(Locale.ROOT).contains(Show.DAYS[i])) r.days |= 1 << i;
            cut(s, m);
        }
        if ((m = find(s, "\\b(?:between|from) " + T + " (?:and|to|until|till) " + T)) != null) { r.from = minute(m.group(1), m.group(2), m.group(3)); r.to = minute(m.group(4), m.group(5), m.group(6)); cut(s, m); }
        if ((m = find(s, "(?:\\b(\\d{1,3}) ?(min(?:ute)?s?|h(?:ou)?rs?|h) (before|after) |\\bat )?\\b(sunrise|sunset)\\b")) != null) {
            r.sun = m.group(4).equalsIgnoreCase("sunrise") ? 1 : 2;
            if (m.group(1) != null) r.off = Integer.parseInt(m.group(1)) * (m.group(2).toLowerCase(Locale.ROOT).startsWith("h") ? 60 : 1) * (m.group(3).equalsIgnoreCase("before") ? -1 : 1);
            cut(s, m);
        }
        if ((m = find(s, "\\bafter " + T)) != null) { r.from = minute(m.group(1), m.group(2), m.group(3)); r.to = 24 * 60 - 1; cut(s, m); }
        if ((m = find(s, "\\bbefore " + T)) != null) { r.to = minute(m.group(1), m.group(2), m.group(3)); if (r.from < 0) r.from = 0; cut(s, m); }
        if ((m = find(s, "\\bat " + T)) != null) { r.at = minute(m.group(1), m.group(2), m.group(3)); cut(s, m); }
        if ((m = find(s, "\\b(?:when(?:ever)? |if |once |and )?i (?:arrive|get back|get|come back|come)(?: at| to| in)? " + NAME + END)) != null) { r.place = Trigger.placeWord(m.group(1).toLowerCase(Locale.ROOT)); cut(s, m); }
        else if ((m = find(s, "\\b(?:when(?:ever)? |if |once |and )?i (?:leave|go out of) " + NAME + END)) != null) { r.place = Trigger.placeWord(m.group(1).toLowerCase(Locale.ROOT)); r.leaving = true; cut(s, m); }
        else if ((m = find(s, "\\b(?:if|when|while|and) (?:i am|i'm|im) (?:at |in )?" + NAME + END)) != null) { r.place = Trigger.placeWord(m.group(1).toLowerCase(Locale.ROOT)); cut(s, m); }
        else if ((m = find(s, "\\b(?:if |while )?at (home|work)\\b")) != null) { r.place = m.group(1).toLowerCase(Locale.ROOT); cut(s, m); }
        if ((m = find(s, "\\b(?:when(?:ever)? |while |if |once |and )?(?:i plug (?:it |the phone |my phone )?in|(?:it is |it's |the phone is |my phone is )?charging)\\b")) != null) { r.charging = true; cut(s, m); }
        for (String p : s.toString().split("\u0001")) {
            String w = p.replaceAll("^(?i)(?:[\\s,:;.]|(?:and|then|do(?! not)|run|please)\\b)+", "").replaceAll("(?i)(?:[\\s,:;.]|\\b(?:and|then|if|when|while))+$", "").trim();
            if (w.isEmpty()) continue;
            if (w.matches("(?i)(?:when|whenever|if|while|once|unless)\\b.*")) throw new Trigger.No("\u201c" + w + "\u201d can't be put into a routine from here. Times, days, places and charging can; add the rest in Samsung's editor.");
            for (String a : w.split("(?i)\\s*(?:,? and then |,? then |;)\\s*")) if (!a.trim().isEmpty()) r.does.add(a.trim());
        }
        if (!r.any()) throw new Trigger.No("Say when: \u201cmake a routine: on weekdays at 22:30 if I'm at home, wind down\u201d.");
        if (r.does.isEmpty()) throw new Trigger.No("Say what it should do, after the time or the place.");
        if (r.at >= 0 && r.sun > 0) throw new Trigger.No("A routine starts at a time or at the sun's, not both.");
        return r;
    }

    // ---------------------------------------------------------------- the file (pure)

    static String quote(String s) {
        StringBuilder b = new StringBuilder("\"");
        for (char c : s.toCharArray()) if (c == '"' || c == '\\') b.append('\\').append(c); else if (c < 32) b.append(String.format("\\u%04x", (int) c)); else b.append(c);
        return b.append('"').toString();
    }

    private static String part(String tag, String label, long id, String[][] params) {
        StringBuilder b = new StringBuilder("{\"package\":").append(quote(PKG)).append(",\"tag\":").append(quote(tag)).append(",\"uuid\":").append(id);
        if (label != null) b.append(",\"label\":").append(quote(label));
        b.append(",\"intent_param\":[");
        for (int i = 0; i < params.length; i++) b.append(i == 0 ? "" : ",").append("{\"KEY\":").append(quote(params[i][0])).append(",\"TYPE\":").append(quote(params[i][1])).append(",\"VALUE\":").append(quote(params[i][2])).append('}');
        return b.append("],\"is_negative\":0}").toString();
    }
    static String[] text(String key, Object v) { return new String[]{key, "STRING", String.valueOf(v)}; }
    static String[] flag(String key, boolean v) { return new String[]{key, "BOOLEAN", String.valueOf(v)}; }

    static int days(int bits) { int n = 0; for (int i = 0; i < 7; i++) if ((bits >> i & 1) != 0) n |= DAY[i]; return n; }

    /** the routine as Samsung's app writes it; where: {latitude, longitude, radius in metres} of the place, or null */
    static String body(Spec r, String name, double[] where, List<Act> acts, long id) {
        ArrayList<String> C = new ArrayList<String>(), A = new ArrayList<String>(); int day = days(r.days); boolean moment = r.at >= 0 || r.sun > 0;
        if (moment) C.add(part("specific_time_v3", null, id + 1, new String[][]{text("checkedDay", day), text("hour", Math.max(0, r.at) / 60), text("minute", Math.max(0, r.at) % 60), text("atTimeType", r.sun), text("delayMin", r.off),
                flag("disableDuringHoliday", false), text("timerId", id % 1000000000L), text("repeatType", 1), text("checkedDate", "")}));
        if (r.from >= 0 || r.dayed && !moment) C.add(part("time_v3", null, id + 2, new String[][]{text("checkedDay", day), text("fromHour", Math.max(0, r.from) / 60), text("fromMinute", Math.max(0, r.from) % 60),
                text("toHour", Math.max(0, r.to) / 60), text("toMinute", Math.max(0, r.to) % 60), flag("isAllDayChecked", r.from < 0), text("atTimeType", 0), text("fromDelayMin", 0), text("toDelayMin", 0),
                flag("disableDuringHoliday", false), text("timerId", id % 1000000000L + 1), text("repeatType", 1), text("checkedDate", "")}));
        if (r.place != null) C.add(part("plugin_gps_location_v3", null, id + 3, new String[][]{text("latitude", where[0]), text("longitude", where[1]), text("radius", Math.round(where[2])), text("wifi_ssid", ""),
                text("address", r.place), text("place_type", 0), flag("is_leaving", r.leaving)}));
        if (r.charging) C.add(part("plugged_battery_v3", null, id + 4, new String[][]{text("charging_type", 4), flag("charger_connected", true)}));
        for (int i = 0; i < acts.size(); i++) A.add(part(acts.get(i).tag, acts.get(i).label, id + 10 + i, acts.get(i).params));
        return "{\"data_format_type\":\"SHARE\",\"version\":\"1.0.0\",\"uuid\":\"" + id + "\",\"name\":" + quote(name) + ",\"condition_combination_type\":\"AND\",\"conditions\":[" + join(C) + "],\"actions\":[" + join(A) + "],\"tag\":\"\"}";
    }
    private static String join(List<String> L) { StringBuilder b = new StringBuilder(); for (String s : L) b.append(b.length() == 0 ? "" : ",").append(s); return b.toString(); }

    static byte[] file(String body) throws IOException {
        byte[] b = bytes(body), f = bytes("{\"resource_table\":[]}"), h = bytes("{\"version\":\"1.0\",\"valid_state\":\"\",\"body_size\":" + b.length + ",\"footer_size\":" + f.length + ",\"description\":\"TN-HUD\"}"), head = new byte[512];
        java.util.Arrays.fill(head, (byte) ' ');
        System.arraycopy(h, 0, head, 0, h.length);
        ByteArrayOutputStream o = new ByteArrayOutputStream(); ZipOutputStream z = new ZipOutputStream(o);
        z.putNextEntry(new ZipEntry("routine"));
        z.write(head);
        z.write(b);
        z.write(f);
        z.closeEntry();
        z.close();
        return o.toByteArray();
    }
    private static byte[] bytes(String s) throws UnsupportedEncodingException { return s.getBytes("UTF-8"); }

    /** when it runs, in words */
    static String say(Spec r) {
        ArrayList<String> w = new ArrayList<String>();
        if (r.dayed && r.days != WEEK) {
            StringBuilder b = new StringBuilder();
            for (int i = 1; i <= 7; i++) if ((r.days >> i % 7 & 1) != 0) b.append(b.length() == 0 ? "" : ", ").append(Character.toUpperCase(Show.DAYS[i % 7].charAt(0))).append(Show.DAYS[i % 7].substring(1, 3));
            w.add(r.days == 0x3E ? "Mon to Fri" : b.toString());
        }
        if (r.at >= 0) w.add("at " + Trace.clock(r.at));
        if (r.sun > 0) w.add((r.off == 0 ? "at " : Math.abs(r.off) + " min " + (r.off < 0 ? "before " : "after ")) + (r.sun == 1 ? "sunrise" : "sunset"));
        if (r.from >= 0) w.add(Trace.clock(r.from) + " to " + Trace.clock(r.to));
        if (r.place != null) w.add((r.leaving ? "leaving " : "at ") + r.place);
        if (r.charging) w.add("charging");
        StringBuilder b = new StringBuilder(); for (String s : w) b.append(b.length() == 0 ? "" : ", ").append(s);
        return b.length() == 0 ? "every day" : b.toString();
    }

    // ---------------------------------------------------------------- on the phone

    /** what some words do, as an action of Samsung's */
    private static Act act(Context c, String words) throws Trigger.No {
        String l = words.toLowerCase(Locale.ROOT).trim(); Matcher m;
        if (l.matches("(?:turn on |switch on )?(?:do not disturb|dnd)(?: on)?")) return new Act("dnd_mode_on_v3", null, text("dnd_intent_parameter", 1));
        if (l.matches("(?:turn on |switch on )?dark mode(?: on)?")) return new Act("dark_mode_v3", null, text("enable_dark_mode", 2));
        m = Pattern.compile("^(?:turn |switch )?(?:(on|off) )?(?:the )?wi-?fi(?: (on|off))?$").matcher(l);
        if (m.matches() && (m.group(1) != null || m.group(2) != null)) return new Act("wifi_on_sdk3", null, flag("toggle_value", "on".equals(m.group(1) != null ? m.group(1) : m.group(2))));
        m = Pattern.compile("^(?:open|launch|start) (.{2,30})$").matcher(l);
        String[] ap = m.matches() ? NetCut.app(c, m.group(1)) : null; Intent i = ap == null ? null : c.getPackageManager().getLaunchIntentForPackage(ap[0]);
        if (i != null && i.getComponent() != null) return new Act("launch_app_v3", ap[1], text("launch_type", 0), text("param_info", i.getComponent().flattenToShortString()), text("package_name", ap[0]), text("label", ap[1]));
        String id = Trigger.action(c, words), name = Offer.put(c, id);
        return new Act("launch_app_v3", name, text("launch_type", 2), text("param_info", IconShortcuts.id(id)), text("package_name", c.getPackageName()), text("label", name));
    }

    /** the actions of one piece; "wind down and dark mode" is two when it is no action as it stands */
    private static void acts(Context c, String words, ArrayList<Act> to) throws Trigger.No {
        try { to.add(act(c, words)); }
        catch (Trigger.No no) {
            String[] w = words.split("(?i),? and |, ");
            if (w.length < 2) throw no;
            for (String x : w) to.add(act(c, x));
        }
    }

    private static double[] where(Context c, String place) throws Trigger.No {
        double[] p = Places.place(c, place);
        if (p != null) return new double[]{p[0], p[1], 150};
        for (Spots.Spot s : Spots.all(c)) if (s.name.equalsIgnoreCase(place) && !Double.isNaN(s.lat)) return new double[]{s.lat, s.lon, Math.max(150, s.acc)};
        throw new Trigger.No("TN-HUD doesn't know where \u201c" + place + "\u201d is. Places are set in Settings, Paths & places.");
    }

    static void run(final Context c, String line, Extra.Out o) {
        try {
            if (!Assist.installed(c, PKG)) throw new Trigger.No("Samsung's Modes and Routines isn't on this phone.");
            Spec r = parse(asked(line)); ArrayList<Act> A = new ArrayList<Act>(); double[] at = r.place == null ? null : where(c, r.place); StringBuilder does = new StringBuilder();
            for (String w : r.does) acts(c, w, A);
            for (Act a : A) does.append(does.length() == 0 ? "" : ", then ").append(a.label != null ? a.label : a.tag.startsWith("dnd") ? "Do Not Disturb" : a.tag.startsWith("dark") ? "dark mode" : "Wi-Fi " + (a.params[0][2].equals("true") ? "on" : "off"));
            File d = new File(c.getCacheDir(), Gpx.DIR), f = new File(d, "routine.rtn");
            if (!d.isDirectory() && !d.mkdirs()) throw new IOException("no folder for it");
            String name = does.length() > 40 ? does.substring(0, 40) : does.toString();
            FileOutputStream w = new FileOutputStream(f);
            try { w.write(file(body(r, name, at, A, System.currentTimeMillis()))); } finally { w.close(); }
            String[] made = Prefs.str(c, "rtMade", "").split("\n"); StringBuilder k = new StringBuilder();
            for (int j = Math.max(0, made.length - 9); j < made.length; j++) if (!made[j].isEmpty()) k.append(made[j]).append('\n');
            Prefs.of(c).edit().putString("rtMade", k.append(System.currentTimeMillis()).append('\t').append(say(r)).append(": ").append(name).append('\n').toString()).apply();
            final Intent i = new Intent(Intent.ACTION_VIEW).setDataAndType(Gpx.uri(f), TYPE).setPackage(PKG).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            StringBuilder pick = new StringBuilder();                    // Samsung blanks app actions in a routine that comes from a file: you choose them there
            for (Act a : A) if (a.tag.equals("launch_app_v3")) pick.append(pick.length() == 0 ? "" : ", then ").append(a.params[0][2].equals("2") ? "TN-HUD Live, " + a.label : a.label);
            String hand = pick.length() == 0 ? "" : "\nSamsung leaves the app action empty in a routine from outside. Tap Edit, then \u201cOpen an app or do an app action\u201d, and choose " + pick + ".";
            if (Offer.off(c)) {
                o.text("If: " + say(r) + "\nThen: " + does + "\nSamsung's Modes and Routines is switched off on this phone; TN-HUD's debloat list did that. Switch it on and it opens with the routine." + hand);
                o.plate("SWITCH IT ON", new Runnable() { public void run() { Offer.on(c, new Runnable() { public void run() { Options.go(c, i); } }); } });
                return;
            }
            o.text("If: " + say(r) + "\nThen: " + does + "\nSamsung's Modes and Routines shows it now. Check it and tap Save there; until then nothing is made." + hand);
            o.plate("SHOW IT AGAIN", new Runnable() { public void run() { Options.go(c, i); } });
            Options.go(c, i);
        } catch (Trigger.No no) { o.text(no.getMessage()); }
        catch (IOException e) { Incidents.fail(c, "a routine's file", e); o.text("The routine's file couldn't be written."); }
    }
}
