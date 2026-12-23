package com.tokyonight.hud.live;

import java.io.File;
import java.nio.file.Files;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** a local midnight plus n * 86400000L is wrong on the two clock-change days (a day is 23 or 25 hours): add days by Calendar (HomeData.dayAt, Tracker.weekFrom) */
public class DayMathTest {
    public static void main(String[] a) throws Exception {
        Pattern p = Pattern.compile("(?:dayStart|weekStart|midnight|today0)\\([^)]*\\)\\s*[-+]\\s*[^;,)]*86400000");
        int bad = 0;
        for (File f : new File("app/src/com/tokyonight/hud/live").listFiles()) {
            if (!f.getName().endsWith(".java")) continue;
            String[] ls = new String(Files.readAllBytes(f.toPath()), "UTF-8").split("\n");
            for (int i = 0; i < ls.length; i++) {
                Matcher m = p.matcher(ls[i]);
                if (m.find() && !ls[i].contains("// ok: fixed length")) { bad++; System.out.println("FAIL " + f.getName() + ":" + (i + 1) + " " + m.group()); }
            }
        }
        if (bad > 0) System.exit(1);
        System.out.println("DayMathTest ok");
    }
}
