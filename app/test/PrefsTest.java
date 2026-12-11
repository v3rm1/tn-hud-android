package com.tokyonight.hud.live;

import java.io.File;
import java.io.FileInputStream;
import java.util.HashMap;
import java.util.HashSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The settings keys, read from the source: a key that is read (getInt("x"...), getBoolean...) but never written,
 * removed or named anywhere else is a typo or a setting whose switch is gone; two keys that differ only in case are a
 * typo waiting to happen. KNOWN lists what was already so when this test was written (JSON field names read with the
 * same getString, keys built from a prefix, and old settings that are only read for their default); a new one fails.
 * Run by test.sh from the repository root. Exits 1 on any failure.
 */
public class PrefsTest {
    static final String[] KNOWN = {
            // JSON fields, not settings
            "arrivalTimePlanned", "errmsg", "exitCode", "pageid", "stderr", "stdout", "timestamp", "v", "id", "steamid", "access_token", "appid",
            // prefixes and names built at run time
            "gm_", "scOn", "scOn_", "plLeave_home_w",
            // settings without a switch any more, read only for their default
            "avCharge", "avHead", "avMorning", "avNight", "dlCalls", "hudTaps", "lkAmbFrom", "lkAmbTo", "lkNightFrom", "lkNightTo",
            "lkSituCar", "lnGlyphs", "lnIconFrame", "lnScrollMin", "lnSwipeDown", "lnTrail", "lockSpec", "motion", "msHeat", "msRain",
            "msSysEdge", "msSysSize", "noDock", "splitPages", "sysTaps", "textScaleDream", "wxTap"};
    // pairs that differ only in case on purpose (w: weekdays, W: weekends)
    static final String[] CASE_OK = {"lnwakew", "lnbedw", "lnsleepnw"};

    static int fails;

    static void check(String what, boolean ok, Object got) {
        System.out.println((ok ? "ok   " : "FAIL ") + what + (ok ? "" : "  got: " + got));
        if (!ok) fails++;
    }

    public static void main(String[] a) throws Exception {
        StringBuilder all = new StringBuilder();
        File[] fs = new File("app/src/com/tokyonight/hud/live").listFiles();
        for (File f : fs) {
            if (!f.getName().endsWith(".java")) continue;
            FileInputStream in = new FileInputStream(f);
            byte[] b = new byte[(int) f.length()]; int n = 0; while (n < b.length) { int r = in.read(b, n, b.length - n); if (r < 0) break; n += r; }
            in.close();
            all.append(new String(b, 0, n, "UTF-8")).append('\n');
        }
        String src = all.toString();
        HashMap<String, Integer> reads = new HashMap<String, Integer>(), lits = new HashMap<String, Integer>();
        HashSet<String> writes = new HashSet<String>();
        Matcher m = Pattern.compile("\\bget(?:String|Int|Long|Boolean|Float|StringSet)\\(\"([A-Za-z0-9_]+)\"").matcher(src);
        while (m.find()) reads.put(m.group(1), (reads.containsKey(m.group(1)) ? reads.get(m.group(1)) : 0) + 1);
        m = Pattern.compile("\\b(?:put(?:String|Int|Long|Boolean|Float|StringSet)|remove|contains)\\(\"([A-Za-z0-9_]+)\"").matcher(src);
        while (m.find()) writes.add(m.group(1));
        m = Pattern.compile("\"([A-Za-z][A-Za-z0-9_]{2,})\"").matcher(src);
        while (m.find()) lits.put(m.group(1), (lits.containsKey(m.group(1)) ? lits.get(m.group(1)) : 0) + 1);
        HashSet<String> known = new HashSet<String>(java.util.Arrays.asList(KNOWN));
        int orphans = 0;
        for (String k : reads.keySet()) {
            Integer lc = lits.get(k);
            boolean orphan = !writes.contains(k) && (lc == null || lc.intValue() == reads.get(k).intValue());
            if (orphan && !known.contains(k)) { check("prefs: \"" + k + "\" is read but never written (a typo?)", false, k); orphans++; }
        }
        check("prefs: every key read is also written or named elsewhere", orphans == 0, orphans);
        HashMap<String, String> lower = new HashMap<String, String>();
        HashSet<String> caseOk = new HashSet<String>(java.util.Arrays.asList(CASE_OK));
        int clashes = 0;
        HashSet<String> keys = new HashSet<String>(reads.keySet()); keys.addAll(writes);
        for (String k : keys) {
            String l = k.toLowerCase(java.util.Locale.ROOT);
            String o = lower.put(l, k);
            if (o != null && !o.equals(k) && !caseOk.contains(l)) { check("prefs: \"" + o + "\" and \"" + k + "\" differ only in case", false, k); clashes++; }
        }
        check("prefs: no two keys differ only in case", clashes == 0, clashes);
        int raw = 0;
        m = Pattern.compile("getSharedPreferences\\(\"hud\"").matcher(src);
        while (m.find()) raw++;
        check("prefs: reached through Prefs.of only (one in Prefs itself)", raw == 0, raw);
        // the one home is the only home and lock (396): the old style switches must not come back
        for (String gone : new String[]{"homeStyle", "lkLayout", "lkLook", "lkNotes", "lkDaemon", "lkOrder"}) {
            Matcher g = Pattern.compile("\\b(?:get|put)(?:String|Int|Long|Boolean)\\(\"" + gone + "\"").matcher(src);
            check("one home only: \"" + gone + "\" is not read or written", !g.find(), gone);
        }
        check("one home only: no lock tiles (tileR) or home style constants", !src.contains("tileR") && !src.contains("HOME_TERMINAL") && !src.contains("L_TILES"), "");
        System.out.println(fails == 0 ? "all passed" : fails + " failed");
        if (fails > 0) System.exit(1);
    }
}
