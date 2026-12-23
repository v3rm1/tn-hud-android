package com.tokyonight.hud.live;

import java.util.ArrayList;

/** Shopping.kind and friends: the list holds more than groceries, each thing under its kind */
public class ShoppingTest {
    static int fail;
    static void is(String what, Object got, Object want) { if (!String.valueOf(got).equals(String.valueOf(want))) { fail++; System.out.println("FAIL " + what + ": " + got + " (want " + want + ")"); } }
    public static void main(String[] a) {
        is("cups of flour in grams", RecipeVault.toMetric("2 cups flour, sifted"), "250 g flour, sifted");
        is("a cup of milk in ml", RecipeVault.toMetric("1 cup milk"), "240 ml milk");
        is("oven from F, with the fan figure", RecipeVault.toMetric("Bake at 400F for 20 min"), "Bake at 205\u00b0C (Umluft 185\u00b0C) for 20 min");
        is("fan already named stays", RecipeVault.toMetric("Heat to 200\u00b0C Umluft"), "Heat to 200\u00b0C Umluft");
        is("milk", Shopping.kind("milk"), "FOOD");
        is("unknown things stay groceries", Shopping.kind("2 lemons"), "FOOD");
        is("AA batteries", Shopping.kind("AA batteries"), "HOME");
        is("light bulb", Shopping.kind("light bulb"), "HOME");
        is("ibuprofen", Shopping.kind("ibuprofen 400"), "HEALTH");
        is("toothpaste", Shopping.kind("toothpaste"), "HEALTH");
        is("usb-c cable", Shopping.kind("USB-C cable"), "TECH");
        is("socks", Shopping.kind("wool socks"), "WEAR");
        is("birthday card", Shopping.kind("birthday card for Anna"), "GIFTS");
        is("german: Batterien", Shopping.kind("Batterien"), "HOME");
        is("german: Zahnpasta", Shopping.kind("Zahnpasta"), "HEALTH");
        String[] p = Shopping.prefixed("pharmacy: plasters");
        is("prefix kind", p[0], "HEALTH"); is("prefix item", p[1], "plasters");
        p = Shopping.prefixed("gift - wine for Tom");
        is("prefix gift", p[0], "GIFTS"); is("prefix gift item", p[1], "wine for Tom");
        is("no prefix", Shopping.prefixed("milk")[0], "null");
        is("filed kind wins", Shopping.kindOf(new String[]{"milk", "", "1", "HOME"}), "HOME");
        is("old 3-field entry derives", Shopping.kindOf(new String[]{"plasters", "", "1"}), "HEALTH");
        is("supermarket sells food", Shopping.kindsAt("supermarket").contains("FOOD"), true);
        is("supermarket sells household", Shopping.kindsAt("supermarket").contains("HOME"), true);
        is("supermarket is no pharmacy", Shopping.kindsAt("supermarket").contains("HEALTH"), false);
        is("chemist sells health", Shopping.kindsAt("chemist").contains("HEALTH"), true);
        is("diy store sells home only", Shopping.kindsAt("doityourself").toString(), "[HOME]");
        is("department store sells all", Shopping.kindsAt("department_store").size(), Shopping.KINDS.length);
        ArrayList<String[]> L = new ArrayList<String[]>();
        L.add(new String[]{"milk", "", "1"}); L.add(new String[]{"plasters", "", "1"}); L.add(new String[]{"AA batteries", "", "1"});
        is("at a supermarket: milk and batteries", Shopping.ofKinds(L, Shopping.kindsAt("supermarket")).size(), 2);
        is("at a chemist: plasters and batteries", Shopping.ofKinds(L, Shopping.kindsAt("chemist")).size(), 2);
        is("at an electronics shop: nothing", Shopping.ofKinds(L, Shopping.kindsAt("electronics")).size(), 0);
        is("label", Shopping.label("HEALTH"), "HEALTH & CARE");
        System.out.println(fail == 0 ? "ok" : fail + " failed");
        if (fail > 0) System.exit(1);
    }
}
