package com.tokyonight.hud.live;

/** ThreadLight: lights laid over each other, and its code asks only for what it is given */
public class ThreadLightTest {
    static void is(String what, Object got, Object want) { if (!String.valueOf(want).equals(String.valueOf(got))) { System.out.println("FAIL " + what + ": " + got + ", wanted " + want); System.exit(1); } }

    public static void main(String[] a) {
        is("nothing on nothing", ThreadLight.lay(0, 0xFFFFFFFF, 0), 0);
        is("one light", Integer.toHexString(ThreadLight.lay(0, 0xFF7AA2F7, 0.5f)), "807aa2f7");
        is("white over it, whole", Integer.toHexString(ThreadLight.lay(0x807AA2F7, 0xFFFFFFFF, 1)), "ffffffff");
        is("nothing over it", Integer.toHexString(ThreadLight.lay(0xFF7AA2F7, 0xFFFFFFFF, 0)), "ff7aa2f7");
        for (String u : new String[]{"hue", "lit", "at", "size"}) is(u, ThreadLight.CODE.matches("(?s).*uniform \\w+ " + u + ";.*"), true);
        System.out.println("ThreadLightTest ok");
    }
}
