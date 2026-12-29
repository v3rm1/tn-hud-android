package com.tokyonight.hud.live;

import java.util.Arrays;

/** More Wi-Fis and addresses: what is said about them. */
public class TrustTest {
    static int fails;
    static void is(String what, Object got, Object want) {
        if (String.valueOf(got).equals(String.valueOf(want))) return;
        System.out.println("FAIL " + what + ": got " + got + ", want " + want); fails++;
    }
    static String of(String l) { return Arrays.toString(Trust.parse(l)); }
    public static void main(String[] a) {
        is("in other words", of("add the current wifi to known wifis for the launcher") + of("add this wi-fi to trusted networks") + of("remember this wifi") + of("add this wifi as home"), "[wifi, , trusted][wifi, , trusted][wifi, , trusted][wifi, , home]");
        is("list", of("Trusted wifis?") + of("my trusted networks"), "[list][list]");
        is("this one", of("trust this wifi"), "[wifi, , trusted]");
        is("this one is home", of("This Wi-Fi is also my home."), "[wifi, , home]");
        is("this one is a place", of("this wifi is cabin"), "[wifi, , cabin]");
        is("by name, as written", of("wifi CabinNet 5G is home"), "[wifi, CabinNet 5G, home]");
        is("only trusted, by name", of("trust wifi eduroam"), "[wifi, eduroam, trusted]");
        is("an address", of("add Main street 5, Krakow as home"), "[address, Main street 5, Krakow, home]");
        is("an address of a new place", of("add Main street 5, Krakow as a place called Mum's"), "[address, Main street 5, Krakow, mum's]");
        is("forget", of("forget trusted 2"), "[forget, 2]");
        for (String l : new String[]{"wifi on", "turn off wifi", "is this wifi safe", "add milk", "add milk as home", "what wifi is this", "this wifi is slow today and I do not like it"}) is("not this: " + l, l.startsWith("this") ? "null" : of(l), "null");
        Spots.Spot s = new Spots.Spot(); s.name = "home"; s.ssid = "Net"; s.lat = Double.NaN;
        is("said", Trust.say(s), "Wi-Fi Net, counts as home");
        s.name = Trust.ONLY; is("said, only trusted", Trust.say(s), "Wi-Fi Net, only trusted");
        s.name = "work"; s.ssid = null; s.lat = 50; is("said, an address", Trust.say(s), "an address, counts as work");
        is("the line's operator", Motis.line("RNV 6") + "|" + Motis.line("ICE 9552") + "|" + Motis.line("M1"), "6|ICE 9552|M1");
        is("which planner", Transit.provider(52.23, 21.01) + " " + Transit.provider(49.48, 8.47) + " " + Transit.provider(58.15, 7.99) + " " + Transit.provider(48.86, 2.35) + " " + Transit.provider(Double.NaN, 0), "3 2 1 3 0");
        System.out.println(fails == 0 ? "TrustTest ok" : "TrustTest: " + fails + " failures");
        if (fails > 0) System.exit(1);
    }
}
