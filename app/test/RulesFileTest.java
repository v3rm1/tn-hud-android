package com.tokyonight.hud.live;

import java.util.Arrays;
import java.util.LinkedHashSet;

/** RulesFile: lines and rules, two sides laid together, and a file that keeps what is yours */
public class RulesFileTest {
    static void is(String what, Object got, Object want) { if (!want.equals(got)) { System.out.println("FAIL " + what + ": " + got); System.exit(1); } }
    static LinkedHashSet<String> set(String... s) { return new LinkedHashSet<String>(Arrays.asList(s)); }

    static final RulesFile.Names N = new RulesFile.Names() {
        public String when(String w) throws Trigger.No { String l = w.toLowerCase(); if (l.equals("when i plug in, wind down")) return "plugged\twind"; if (l.equals("when i arrive at home, radio")) return "arrive:home\tradio"; throw new Trigger.No("not a rule"); }
        public String say(String e, String a) { return e.equals("plugged") ? "I plug in, wind down" : e.equals("arrive:home") ? "I arrive at home, radio" : e + ", " + a; }
        public String pkg(String app) { return app.equalsIgnoreCase("YouTube") ? "com.yt" : app.equals("org.vlc") ? app : null; }
        public String label(String p) { return p.equals("com.yt") ? "YouTube" : p.equals("org.vlc") ? "Player" : p; }
        public boolean known(String a) { return a.equals("display:big") || a.equals("wind"); }
    };
    static final String PLUG = "when\tplugged\twind", HOME = "when\tarrive:home\tradio", ODD = "when\tbt:a, b\tdisplay:big", YT = "app\tcom.yt\t120,1,40,2", YT2 = "app\tcom.yt\t60,-1,-1,0", VLC = "app\torg.vlc\t-1,-1,-1,4";

    public static void main(String[] a) throws Exception {
        is("an app's rule in words", RulesFile.line(YT, N), "- YouTube: 120 Hz, rotate, volume 40, screen on");
        is("a name that leads elsewhere: the package", RulesFile.line(VLC, N), "- org.vlc: pop-ups wait");
        is("words that don't say it: as it is kept", RulesFile.line(ODD, N), "- when [bt:a, b], [display:big]");
        for (String r : new String[]{PLUG, HOME, ODD, YT, YT2, VLC}) is("there and back", RulesFile.read(RulesFile.line(r, N), N), r);

        String mine = "# Rules\n\nmy words: stay\n\n## When\n\n- when I plug in, wind down\n\n## Apps\n\n- YouTube: 60 Hz\n\nthe end\n";
        RulesFile.Read r = RulesFile.parse(mine + "- YouTube: 120 Hz\n- Nope: 60 Hz\n- YouTube 60\n- when pigs fly, wind down\n- when [plugged], [rm]\n", N);
        is("two rules read", r.rules, set(PLUG, YT2)); is("five lines not", r.bad.size(), 5);
        is("the head has no rule and no fault", RulesFile.parse(RulesFile.HEAD, N).rules.size() + RulesFile.parse(RulesFile.HEAD, N).bad.size(), 0);

        is("the first time: both", RulesFile.join(set(), set(PLUG), set(HOME), true), set(HOME, PLUG));
        is("taken out of the file", RulesFile.join(set(PLUG, HOME), set(HOME), set(PLUG, HOME), true), set(HOME));
        is("taken out on the phone", RulesFile.join(set(PLUG, HOME), set(PLUG, HOME), set(PLUG), true), set(PLUG));
        is("one new on each side", RulesFile.join(set(PLUG), set(PLUG, HOME), set(PLUG, VLC), true), set(PLUG, HOME, VLC));
        is("changed in the file", RulesFile.join(set(YT), set(YT2), set(YT), true), set(YT2));
        is("changed on the phone", RulesFile.join(set(YT), set(YT), set(YT2), true), set(YT2));
        is("changed on both: the file", RulesFile.join(set(VLC, YT), set(VLC, YT2), set(VLC, "app\tcom.yt\t-1,0,-1,0"), true), set(VLC, YT2));
        is("a slip in the file costs nothing", RulesFile.join(set(PLUG, HOME), set(HOME), set(PLUG, HOME), false), set(PLUG, HOME));

        is("nothing new, nothing written", RulesFile.write(mine, set(PLUG, YT2), N), mine);
        is("one goes, one comes", RulesFile.write(mine, set(HOME, YT2), N), mine.replace("- when I plug in, wind down\n", "").replace("## When\n", "## When\n- when I arrive at home, radio\n"));
        is("after the last of its kind", RulesFile.write(mine, set(PLUG, YT2, VLC), N), mine.replace("60 Hz\n", "60 Hz\n- org.vlc: pop-ups wait\n"));
        is("a file without the heading", RulesFile.write("notes\n", set(PLUG), N), "notes\n\n## When\n- when I plug in, wind down\n");
        is("what is written can be read", RulesFile.parse(RulesFile.write(RulesFile.HEAD, set(PLUG, HOME, ODD, YT, VLC), N), N).rules, set(PLUG, HOME, ODD, YT, VLC));
        System.out.println("RulesFileTest ok");
    }
}
