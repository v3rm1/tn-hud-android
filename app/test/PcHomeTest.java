package com.tokyonight.hud.live;

/** PcHome's protocol; the figures are the ones tools/tnhome/test_tnhome.py prints */
public class PcHomeTest {
    static int fail;
    static void is(String what, Object got, Object want) { if (!String.valueOf(got).equals(String.valueOf(want))) { fail++; System.out.println("FAIL " + what + ": " + got + " (want " + want + ")"); } }
    public static void main(String[] a) {
        String key = "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567", n = "00112233445566778899aabbccddeeff"; byte[] k = PcHome.read32(PcHome.shown(key).toLowerCase());
        is("the key typed with spaces", k.length + " " + PcHome.write32(k), "20 " + key);
        String sig = PcHome.sign(k, 1700000000000L, n);
        is("signed as the PC does", sig, "1646718b21e3405eec8fcc09cd91b5050e009006b76384c6621825d7ed604b5f");
        byte[] iv = new byte[16]; for (int i = 0; i < 16; i++) iv[i] = (byte) i;
        StringBuilder x = new StringBuilder(); for (int i = 0; i < 40; i++) x.append('x');
        is("sealed as the PC opens it", PcHome.hex(PcHome.seal(k, iv, n, "{\"rows\":\"caf\u00e9, " + x + "\"}")),
                "000102030405060708090a0b0c0d0e0f02558fd67f4b0607b1ec7a353975bb12296525aeec387dfb7341f19404d2317399e9bcc91e7cef7d979fdf11ff75e91dc4771d46b4491dbcaa285c565b0b241344a027dd7863199b9ab489049815b0e98f3a5865d56755ad7b5f");

        long t = 1700000000000L; PcHome.Door d = new PcHome.Door(k);
        is("the right question", d.open(t + 5000, "" + t, n, sig), true);
        is("the same again", d.open(t + 6000, "" + t, n, sig), false);
        String m = "ffeeddccbbaa99887766554433221100";
        is("an old one", d.open(t + 121000, "" + t, m, PcHome.sign(k, t, m)), false);
        is("another key's", d.open(t, "" + t, m, PcHome.sign(new byte[20], t, m)), false);
        is("nothing at all", d.open(t, null, null, null), false);
        for (int i = 0; i < 16; i++) d.open(t, "x", "y", "z");
        is("twenty wrong ones shut the door", d.open(t, "" + t, m, PcHome.sign(k, t, m)), false);
        is("for a minute", d.open(t + 61000, "" + (t + 61000), m, PcHome.sign(k, t + 61000, m)), true);

        is("the head's fields", PcHome.field("GET /rows HTTP/1.1\r\nHost: x\r\nx-time: 12\r\n\r\n", "X-Time") + " " + PcHome.field("GET / HTTP/1.1\r\n\r\n", "X-Auth"), "12 null");
        is("what stays here", PcHome.secret("sign-in-code") + " " + PcHome.secret("clip~2") + " " + PcHome.secret("cell"), "true true false");
        System.out.println(fail == 0 ? "PcHomeTest ok" : "PcHomeTest " + fail + " failed");
        if (fail > 0) System.exit(1);
    }
}
