package com.tokyonight.hud.live;

import java.nio.file.Files;
import java.nio.file.Paths;

/** Share and voice fixes: styled shared text is read, and leaving Ask ends the listening loops */
public class VoiceShareTest {
    static int fail;
    static void is(String what, Object got, Object want) { if (!String.valueOf(got).equals(String.valueOf(want))) { fail++; System.out.println("FAIL " + what + ": " + got + " (want " + want + ")"); } }
    static String src(String n) throws Exception { return new String(Files.readAllBytes(Paths.get("app/src/com/tokyonight/hud/live/" + n)), "UTF-8"); }
    public static void main(String[] a) throws Exception {
        is("styled text becomes a string", ShareAct.str(new CharSequence() { public int length() { return 4; } public char charAt(int i) { return "milk".charAt(i); } public CharSequence subSequence(int a, int b) { return "milk".subSequence(a, b); } public String toString() { return "milk"; } }), "milk");
        is("null stays null", ShareAct.str(null), "null");
        is("items drop bullets", ShareAct.items("- milk\n2) eggs\n\n").toString(), "[milk, eggs]");
        String ask = src("AskAct.java");
        is("onStop ends voice", ask.contains("protected void onStop() { endVoice();"), true);
        is("onDestroy ends voice", ask.contains("protected void onDestroy() { endVoice();"), true);
        is("endVoice clears both loops", ask.contains("void endVoice() { dumping = false; liveVoice = false; stopListening(); }"), true);
        for (String f : new String[]{"ShareAct.java", "AlignAct.java", "BuzzAct.java", "KitchenAct.java"})
            is(f + " reads EXTRA_TEXT as CharSequence", src(f).contains("getStringExtra(Intent.EXTRA_TEXT)"), false);
        is("Tracker weeks by calendar", src("Tracker.java").contains("back * 7 * 86400000L"), false);
        is("TracksAct weeks by calendar", src("TracksAct.java").contains("back * 7 * 86400000L"), false);
        for (String f : new String[]{"HomeDial.java", "HomeTimeline.java", "HomeOne.java", "HomeRows.java", "HomeNow.java", "TimelineSwipe.java", "Parcels.java"})
            is(f + " adds days by calendar", src(f).matches("(?s).*HomeData\\.dayStart\\(\\) *[-+] *[^;)]*86400000L.*"), false);
        if (fail > 0) { System.out.println(fail + " failed"); System.exit(1); }
        System.out.println("VoiceShareTest ok");
    }
}
