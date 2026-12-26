package com.tokyonight.hud.live;

/** VolumeRail: the assistant's own volume only where Android has one */
public class VolumeRailTest {
    static void is(String what, int got, int want) { if (got != want) { System.out.println("FAIL " + what + ": " + got); System.exit(1); } }

    public static void main(String[] a) {
        is("Android 16", VolumeRail.streams(36).length, 4);
        is("Android 17", VolumeRail.streams(37).length, 5);
        is("the last is the assistant's", VolumeRail.streams(37)[4], VolumeRail.ASSISTANT);
        is("up a step", VolumeRail.nextIndex(3, 15, 1), 4);
        is("not past the top", VolumeRail.nextIndex(15, 15, 1), 15);
        System.out.println("VolumeRailTest ok");
    }
}
