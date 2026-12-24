package com.tokyonight.hud.live;

import java.io.File;
import java.nio.file.Files;
import java.util.HashSet;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Every feature stays reachable: ids in Actions.ALL are unique and each has a case that runs or opens it; every Activity in the
 * manifest is either opened by an Actions entry or listed in app/test/access-allow.txt with its reason.
 */
public class AccessTest {
    static int fail;
    static String read(String p) throws Exception { return new String(Files.readAllBytes(new File(p).toPath()), "UTF-8"); }
    public static void main(String[] a) throws Exception {
        String act = read("app/src/com/tokyonight/hud/live/Actions.java"), man = read("app/AndroidManifest.xml");
        HashSet<String> ids = new HashSet<String>();
        Matcher m = Pattern.compile("new A\\((?:PAGE|DO), \"([a-z0-9_]+)\", \"([^\"]+)\", \"([^\"]+)\", \"([^\"]+)\"").matcher(act);
        int n = 0;
        while (m.find()) {
            n++;
            String id = m.group(1);
            if (!ids.add(id)) { fail++; System.out.println("FAIL duplicate id " + id); }
            if (m.group(3).length() < 12) { fail++; System.out.println("FAIL " + id + ": the sub line says too little"); }
            int uses = 0; Matcher u = Pattern.compile("\"" + id + "\"").matcher(act); while (u.find()) uses++;
            if (uses < 2) { fail++; System.out.println("FAIL " + id + ": nothing opens or runs it (no case \"" + id + "\")"); }
        }
        if (n < 60) { fail++; System.out.println("FAIL only " + n + " entries read from Actions.ALL"); }
        HashSet<String> allow = new HashSet<String>();
        List<String> lines = Files.readAllLines(new File("app/test/access-allow.txt").toPath(), java.nio.charset.StandardCharsets.UTF_8);
        for (String ln : lines) if (!ln.startsWith("#") && !ln.trim().isEmpty()) allow.add(ln.trim().split("\\s+")[0]);
        Matcher am = Pattern.compile("<activity[^>]*android:name=\"([^\"]+)\"").matcher(man);
        int acts = 0;
        while (am.find()) {
            acts++;
            String nm = am.group(1); nm = nm.substring(nm.lastIndexOf('.') + 1);
            if (!act.contains(nm + ".class") && !allow.contains(nm)) { fail++; System.out.println("FAIL " + nm + ": an Activity no Actions entry opens (add an entry, or list it in access-allow.txt with the reason)"); }
        }
        if (acts < 50) { fail++; System.out.println("FAIL only " + acts + " activities read from the manifest"); }
        System.out.println(fail == 0 ? "AccessTest ok (" + n + " entries, " + acts + " activities)" : "AccessTest " + fail + " failed");
        if (fail > 0) System.exit(1);
    }
}
