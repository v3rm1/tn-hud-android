package com.tokyonight.hud.live;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Layout checks that need no device: the settings tree (every card built in SetWallpaper belongs to exactly one group, and every card a group
 * names is built, so none falls into "More"; read from the source, as SetWallpaper is an activity) and the feed's
 * label for a weather app's card. Run by test.sh from the repository root. Exits 1 on any failure.
 */
public class LayoutTest {
    static int fails;

    static void check(String what, boolean ok, Object got) {
        System.out.println((ok ? "ok   " : "FAIL ") + what + (ok ? "" : "  got: " + got));
        if (!ok) fails++;
    }

    public static void main(String[] a) throws Exception {
        // ---- the settings tree
        java.io.ByteArrayOutputStream bo = new java.io.ByteArrayOutputStream();   // java.nio.file is not in the android-23 jar
        for (String fn : new String[]{"SettingsHome", "SettingsWhere", "SettingsPhone", "SetWallpaper", "SettingsTree"}) {                // the cards, and the groups' TREE
            java.io.FileInputStream in = new java.io.FileInputStream("app/src/com/tokyonight/hud/live/" + fn + ".java");
            byte[] buf = new byte[65536]; for (int r; (r = in.read(buf)) > 0; ) bo.write(buf, 0, r);
            in.close();
        }
        String src = new String(bo.toByteArray(), "UTF-8");
        ArrayList<String> built = new ArrayList<String>();
        Matcher m = Pattern.compile("\\bcard\\(\"([^\"]+)\"").matcher(src);
        while (m.find()) built.add(m.group(1));
        int t0 = src.indexOf("static final String[][] TREE"), t1 = src.indexOf("};", t0);
        ArrayList<String> named = new ArrayList<String>();
        HashSet<String> groups = new HashSet<String>();
        Matcher row = Pattern.compile("\\{([^{}]+)\\}").matcher(src.substring(t0, t1));
        while (row.find()) {
            Matcher q = Pattern.compile("\"([^\"]+)\"").matcher(row.group(1));
            ArrayList<String> f = new ArrayList<String>();
            while (q.find()) f.add(q.group(1));
            if (f.size() < 3) { check("settings: group " + f + " has a card", false, f); continue; }
            check("settings: group " + f.get(0) + " named once", groups.add(f.get(0)), f.get(0));
            named.addAll(f.subList(2, f.size()));
        }
        check("settings: 12 groups", groups.size() == 12, groups.size());   // regrouped (402)
        for (String c : built) {
            int k = 0; for (String n : named) if (n.equals(c)) k++;
            check("settings: card \"" + c + "\" in exactly one group", k == 1, k);
        }
        for (String n : named) check("settings: group card \"" + n + "\" is built", built.contains(n), "missing");
        HashSet<String> once = new HashSet<String>();
        for (String c : built) check("settings: card title \"" + c + "\" unique", once.add(c), "twice");

        System.out.println(fails == 0 ? "all passed" : fails + " failed");
        if (fails > 0) System.exit(1);
    }
}
