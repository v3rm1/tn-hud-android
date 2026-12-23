package com.tokyonight.hud.live;

import java.io.File;
import java.nio.file.Files;
import java.util.HashMap;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Ratchets over the source: no raw "new Thread(" (Bg names them and logs what they die of), and no file may hold more
 * empty "catch (... ignored) { }" blocks than app/test/hygiene-baseline.txt records. The numbers only go down: a new
 * failure path logs through Incidents.fail, or handles the failure, or the baseline is lowered in the same change.
 */
public class HygieneTest {
    static int fail;
    static final Pattern EMPTY = Pattern.compile("catch \\((?:Throwable|Exception|IOException|JSONException|RuntimeException|NumberFormatException|InterruptedException) \\w+\\)\\s*\\{\\s*\\}");

    static Map<String, Integer> count(File dir) throws Exception {
        Map<String, Integer> m = new HashMap<String, Integer>();
        for (File f : dir.listFiles()) {
            if (!f.getName().endsWith(".java")) continue;
            String s = new String(Files.readAllBytes(f.toPath()), "UTF-8");
            Matcher k = EMPTY.matcher(s); int n = 0; while (k.find()) n++;
            m.put(f.getName(), n);
            if (!f.getName().equals("Bg.java") && s.contains("new Thread(")) { fail++; System.out.println("FAIL " + f.getName() + ": new Thread( (use Bg.thread / Bg.run)"); }
        }
        return m;
    }

    public static void main(String[] a) throws Exception {
        Map<String, Integer> now = count(new File("app/src/com/tokyonight/hud/live"));
        Map<String, Integer> base = new HashMap<String, Integer>();
        for (String ln : Files.readAllLines(new File("app/test/hygiene-baseline.txt").toPath(), java.nio.charset.StandardCharsets.UTF_8)) {
            String[] p = ln.trim().split("\\s+"); if (p.length == 2) base.put(p[0], Integer.parseInt(p[1]));
        }
        int total = 0;
        for (Map.Entry<String, Integer> e : now.entrySet()) {
            total += e.getValue();
            int b = base.containsKey(e.getKey()) ? base.get(e.getKey()) : 0;
            if (e.getValue() > b) { fail++; System.out.println("FAIL " + e.getKey() + ": " + e.getValue() + " empty catches, baseline " + b); }
        }
        System.out.println(fail == 0 ? "HygieneTest ok (" + total + " empty catches left)" : fail + " failed");
        if (fail > 0) System.exit(1);
    }
}
