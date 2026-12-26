package com.tokyonight.hud.live;

/** Ring: when TN-HUD opens a call's own screen; and an app's colour in Tokyo Night's */
public class RingTest {
    static void is(String what, Object got, Object want) { if (!String.valueOf(want).equals(String.valueOf(got))) { System.out.println("FAIL " + what + ": " + got + ", not " + want); System.exit(1); } }
    static String t(int c) { return Integer.toHexString(MetroIcons.tokyo(c)); }
    public static void main(String[] a) {
        is("in use, pop-ups taken over", Ring.opens(false, true, false, false), true); is("Android's own pop-up shows it", Ring.opens(true, true, false, false), false); is("screen off: Android opens it", Ring.opens(false, false, true, false), false); is("on the lock Android opens it", Ring.opens(false, true, true, false), false); is("unless the app may not", Ring.opens(false, true, true, true), true);
        is("WhatsApp and Spotify", t(0xFF25D366) + " " + t(0xFF1DB954), "ff9ece6a ff9ece6a"); is("Telegram, Facebook", t(0xFF26A5E4) + " " + t(0xFF1877F2), "ff7dcfff ff7aa2f7"); is("YouTube, Instagram", t(0xFFFF0000) + " " + t(0xFFE1306C), "fff7768e fff7768e"); is("SoundCloud, Keep", t(0xFFFF5500) + " " + t(0xFFFBBC04), "ffff9e64 ffe0af68"); is("Twitch, Teal", t(0xFF9146FF) + " " + t(0xFF00BFA5), "ffbb9af7 ff73daca"); is("grey", t(0xFF888888) + " " + t(0xFF101010), "ffa9b1d6 ffa9b1d6");
        for (int i = 0; i < 360; i++) { double h = i * Math.PI / 180; int r = (int) (128 + 127 * Math.cos(h)), g = (int) (128 + 127 * Math.cos(h - 2.094)), b = (int) (128 + 127 * Math.cos(h + 2.094)); is("every hue can be read", MetroIcons.lum(MetroIcons.tokyo(0xFF000000 | r << 16 | g << 8 | b)) >= 0.36f, true); }
        System.out.println("RingTest ok");
    }
}
