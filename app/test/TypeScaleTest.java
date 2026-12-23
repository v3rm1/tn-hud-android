package com.tokyonight.hud.live;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** The deck's type scale and touch targets, held in the source: no label of a view screen below 10 sp, and the chip no smaller than 44 dp. */
public class TypeScaleTest {
    static int failed;

    static void chk(boolean ok, String what) { if (!ok) { failed++; System.out.println("FAIL " + what); } }

    public static void main(String[] a) throws Exception {
        File dir = new File("app/src/com/tokyonight/hud/live");
        Pattern small = Pattern.compile("\\btv\\([^;\\n]*?, (?:[0-9](?:\\.[0-9]+)?f?),");
        for (String n : new String[]{"BatteryAct", "BriefAct", "FujiAct", "InboxAct", "NoteHistoryAct", "DialerAct", "InsightAct", "RoutinesAct"}) {
            String s = new String(Files.readAllBytes(new File(dir, n + ".java").toPath()), StandardCharsets.UTF_8);
            Matcher m = small.matcher(s);
            while (m.find()) chk(false, n + ": a label under 10 sp: " + m.group());
        }
        // anywhere in the app: no text under 10 sp (a size given as a plain number to text(), tv(), ctv(), bold() or setTextSize())
        Pattern[] tiny = {
            Pattern.compile("\\b(?:tv|ctv|bold)\\([^;()]*?, ([0-9](?:\\.[0-9]+)?)f?,"),
            Pattern.compile("setTextSize\\((?:TypedValue\\.COMPLEX_UNIT_SP, )?([0-9](?:\\.[0-9]+)?)f?(?: \\* \\w+)?\\)"),
            Pattern.compile("\\btext\\(c, [^;\\n]*?, ([0-9](?:\\.[0-9]+)?)f?, (?:Metro\\.[A-Z]+|HomeData\\.[A-Z]+|[a-z]\\w*|0x[0-9A-Fa-f]+|[A-Za-z.]+\\[[a-z]\\]), (?:Paint\\.Align\\.[A-Z]+|true|false|m\\.mono)")};
        File[] all = dir.listFiles();
        java.util.Arrays.sort(all);
        for (File f : all) {
            if (!f.getName().endsWith(".java")) continue;
            String s = new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8);
            for (Pattern t : tiny) {
                Matcher m = t.matcher(s);
                while (m.find()) if (Float.parseFloat(m.group(1)) < 10f) chk(false, f.getName() + ": text under 10 sp: " + m.group().trim());
            }
        }
        // one button shape: a page's own chip() is chamfered (Metro.chip or ncShape), never a plain rectangle
        for (File f : all) {
            if (!f.getName().endsWith(".java")) continue;
            String s = new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8);
            int i = s.indexOf("float chip(Canvas");
            if (i < 0) continue;
            int j = s.indexOf("\n        }", i);
            chk(j < 0 || !s.substring(i, j).contains("drawRect("), f.getName() + ": chip() draws a plain rectangle");
        }
        chk(Deck.T_LABEL >= 10f && Deck.T_BODY > Deck.T_LABEL && Deck.T_LEAD > Deck.T_BODY && Deck.T_TITLE > Deck.T_LEAD, "type scale ascending, label at least 10 sp");
        chk(Deck.TARGET_DP >= 44, "touch target at least 44 dp");
        System.out.println(failed == 0 ? "TypeScaleTest ok" : failed + " failed");
        if (failed > 0) System.exit(1);
    }
}
