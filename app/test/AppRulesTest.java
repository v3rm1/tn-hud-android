package com.tokyonight.hud.live;

/** AppRules: how a rule is kept, and which window means another app is in front */
public class AppRulesTest {
    static void is(String what, Object got, Object want) { if (!got.equals(want)) { System.out.println("FAIL " + what + ": " + got); System.exit(1); } }

    public static void main(String[] a) {
        AppRules.Rule r = AppRules.parse("120,-1,40");
        is("a rule from before", r.hz + " " + r.vol + " " + r.more, "120 40 0");
        r.more |= AppRules.AWAKE | AppRules.OFFLINE;
        AppRules.Rule s = AppRules.parse(r.encode());
        is("kept", s.has(AppRules.AWAKE) && s.has(AppRules.OFFLINE) && !s.has(AppRules.HUSH), true);
        is("in words", AppRules.summary(s), "120 Hz \u00b7 Vol 40% \u00b7 Screen on \u00b7 No network");
        is("only one of the new ones is a rule too", AppRules.parse("-1,-1,-1,4").empty(), false);
        String own = "com.tokyonight.hud.live";
        is("another app", AppRules.front("org.videolan.vlc", "org.videolan.Main", own), true);
        is("the home", AppRules.front(own, "com.tokyonight.hud.live.HudLauncher", own), true);
        is("a panel over the app", AppRules.front(own, "android.widget.FrameLayout", own), false);
        is("a keyboard", AppRules.front("com.google.android.inputmethod.latin", "android.inputmethodservice.SoftInputWindow", own), false);
        System.out.println("AppRulesTest ok");
    }
}
